package com.v2ray.ang.ui.main

import android.app.Application
import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NearbyPackageCodec
import com.v2ray.ang.handler.NearbyPackageImporter
import com.v2ray.ang.handler.NearbyPackageImportPlan
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.QRCodeDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * State and the non-UI work of the Nearby screen.
 *
 * The screen itself only draws [state] and forwards taps; everything that touches storage or
 * bytes runs here, off the main thread, inside `runCatching`:
 * - the sender side assembles this device with [NearbyPackageImporter.collect], compresses it
 *   through [NearbyPackageCodec.encode] — the only place the wire format is built — and keeps the
 *   bytes for the transport until the connection comes up;
 * - the receiver side decodes the payload, shows what the import would do and, once the user
 *   confirms, writes it through [NearbyPackageImporter.import].
 *
 * The transport (Nearby Connections callbacks, permissions, the QR scanner) belongs to
 * `NearbySharingActivity`: it calls the `on…` methods below, which only move [NearbySharingState].
 * The methods that do the work are `suspend` and switch to [Dispatchers.IO] themselves, so the
 * state machine is exercised by plain JVM tests without an Android main dispatcher.
 */
class NearbySharingViewModel(application: Application) : BaseViewModel(application) {

    private val _state = MutableStateFlow(NearbySharingState())
    val state: StateFlow<NearbySharingState> = _state.asStateFlow()

    /** The encoded package the sender hands to Nearby. */
    private var outgoing: ByteArray? = null

    /** The decoded package between "received" and "confirmed". */
    private var incoming: NearbyPackageDto? = null

    /** The payload the transport has to send, or `null` when the sender has nothing packed. */
    fun outgoingPayload(): ByteArray? = outgoing

    /**
     * Packs this device for the sender role: [NearbyPackageImporter.collect] →
     * [NearbyPackageCodec.encode], then the pairing token as a QR code for the other device to
     * scan. Returns the bytes to send, or `null` when [NearbySharingState.failure] says why not.
     */
    suspend fun prepareOutgoing(): ByteArray? = withContext(Dispatchers.IO) {
        val includeGist = _state.value.shareGistConfigs
        val token = NearbyPairingToken.generate()
        _state.value = NearbySharingState(
            role = NearbyRole.Sender,
            stage = NearbyStage.Preparing,
            pairingToken = token,
            shareGistConfigs = includeGist,
        )

        var failure: NearbyFailure? = null
        val bytes = runCatching {
            // The package carries Gist settings only while the screen's toggle is on
            // (T11-б); with it off the settings map stays empty, as it always was.
            val dto = NearbyPackageImporter.collect()?.let { collected ->
                collected.copy(
                    settings = NearbyGistFilter.outgoingSettings(
                        NearbyGistFilter.loadLocalGistSettings(),
                        includeGist,
                    )
                )
            }
            when {
                dto == null -> {
                    failure = NearbyFailure.PackagingFailed
                    null
                }
                !dto.carriesAnything() -> {
                    failure = NearbyFailure.NothingToSend
                    null
                }
                else -> NearbyPackageCodec.encode(dto)
            }
        }.getOrNull()

        if (bytes == null) {
            outgoing = null
            _state.update { it.copy(stage = NearbyStage.Failed, failure = failure ?: NearbyFailure.PackagingFailed) }
            return@withContext null
        }
        if (!NearbySharingProtocol.fitsPayload(bytes.size)) {
            outgoing = null
            _state.update {
                it.copy(stage = NearbyStage.Failed, failure = NearbyFailure.PayloadTooLarge(bytes.size))
            }
            return@withContext null
        }

        outgoing = bytes
        val qrCode = withContext(Dispatchers.Default) {
            runCatching { QRCodeDecoder.createQRCode(token, QR_CODE_SIZE) }.getOrNull()
        }
        _state.update { it.copy(stage = NearbyStage.Advertising, qrCode = qrCode, payloadBytes = bytes.size) }
        bytes
    }

    /**
     * The receiver scanned a QR code. Returns the pairing token to look for, or `null` when there
     * is none to look for: a cancelled scan is reported as such, and so is a QR code that carries
     * no token at all.
     */
    fun onReceiveTokenScanned(token: String?): String? {
        if (token == null) {
            _state.value = NearbySharingState(
                role = NearbyRole.Receiver,
                stage = NearbyStage.Failed,
                failure = NearbyFailure.ScanCancelled,
            )
            return null
        }
        val scanned = token.trim()
        if (scanned.isEmpty()) {
            _state.value = NearbySharingState(
                role = NearbyRole.Receiver,
                stage = NearbyStage.Failed,
                failure = NearbyFailure.BlankToken,
            )
            return null
        }
        _state.value = NearbySharingState(
            role = NearbyRole.Receiver,
            stage = NearbyStage.Discovering,
            pairingToken = scanned,
        )
        return scanned
    }

    fun onConnecting() {
        _state.update { it.copy(stage = NearbyStage.Connecting, failure = null) }
    }

    fun onTransferring() {
        _state.update { it.copy(stage = NearbyStage.Transferring, failure = null) }
    }

    /** The sender's payload left the device. */
    fun onTransferFinished() {
        _state.update { it.copy(stage = NearbyStage.Completed, report = null, failure = null) }
    }

    fun onTransportFailed(detail: String?) {
        _state.update { it.copy(stage = NearbyStage.Failed, failure = NearbyFailure.TransportFailed(detail)) }
    }

    /**
     * A payload arrived: decode it and show what importing it would do, without writing anything
     * yet. Bytes that are not a package, and a package whose entries this build cannot read
     * (a `null` inside a section would fail the plan), end in [NearbyFailure.UnusablePackage]
     * instead of an exception out of the screen.
     */
    suspend fun onPayloadReceived(payload: ByteArray?) = withContext(Dispatchers.IO) {
        val decoded = runCatching { NearbyPackageCodec.decode(payload) }.getOrNull()
        val preview = decoded?.let { readPreview(it) }
        if (decoded == null || preview == null) {
            incoming = null
            _state.update {
                it.copy(
                    role = NearbyRole.Receiver,
                    stage = NearbyStage.Failed,
                    preview = null,
                    failure = NearbyFailure.UnusablePackage,
                )
            }
            return@withContext
        }
        incoming = decoded.dto
        _state.update {
            it.copy(
                role = NearbyRole.Receiver,
                stage = NearbyStage.AwaitingConfirmation,
                preview = preview,
                failure = null,
            )
        }
    }

    /**
     * Writes the received package through [NearbyPackageImporter.import] and reports what it did.
     * The import goes through `runCatching`: a package with a `null` inside a section would throw
     * from the plan, and that becomes a failure of the screen, not of the process.
     */
    suspend fun confirmImport() = withContext(Dispatchers.IO) {
        val dto = incoming ?: return@withContext
        _state.update { it.copy(stage = NearbyStage.Importing, failure = null) }

        val outcome = runCatching { NearbyPackageImporter.import(dto) }
        incoming = null
        val report = outcome.getOrNull()
        if (report == null) {
            val detail = outcome.exceptionOrNull()?.message
            _state.update {
                it.copy(
                    stage = NearbyStage.Failed,
                    preview = null,
                    failure = if (detail.isNullOrBlank()) {
                        NearbyFailure.ImportUnavailable
                    } else {
                        NearbyFailure.ImportFailed(detail)
                    },
                )
            }
            return@withContext
        }
        _state.update {
            it.copy(stage = NearbyStage.Completed, preview = null, report = report, failure = null)
        }
    }

    /** Back to the first screen: no token, no package, no result. */
    fun reset() {
        incoming = null
        outgoing = null
        _state.value = NearbySharingState()
    }

    /** The "Share Gist configs" toggle: whether the outgoing package carries the Gist settings. */
    fun setShareGistConfigs(enabled: Boolean) {
        _state.update { it.copy(shareGistConfigs = enabled) }
    }

    /**
     * The screen left the foreground and the transport with it: a transfer that was still being
     * set up or sent is over. A received package waiting for confirmation is kept.
     */
    fun onScreenStopped() {
        outgoing = null
        _state.update { if (it.stage in LIVE_TRANSPORT_STAGES) NearbySharingState() else it }
    }

    private fun readPreview(decoded: NearbyPackageCodec.Decoded): NearbyImportPreview? = runCatching {
        NearbyImportPreview.of(
            NearbyPackageImportPlan.plan(decoded.dto, localSnapshot(decoded.dto)),
            unreadableProfiles = decoded.droppedProfiles,
        )
    }.getOrNull()

    /**
     * The local state [NearbyPackageImportPlan] compares a package against, read the way
     * [NearbyPackageImporter] reads its own (private) snapshot: the preview has to count what the
     * write that follows will do. Empty until storage is initialised.
     */
    private fun localSnapshot(dto: NearbyPackageDto): NearbyPackageImportPlan.Snapshot {
        if (!MmkvManager.isInitialized) return NearbyPackageImportPlan.Snapshot()
        return NearbyPackageImportPlan.Snapshot(
            profiles = MmkvManager.decodeAllServerList().mapNotNull { MmkvManager.decodeServerConfig(it) },
            subscriptionIds = MmkvManager.decodeSubscriptions().mapTo(HashSet()) { it.guid },
            settings = dto.settings.orEmpty().keys.associateWith { MmkvManager.decodeSettingsString(it) },
            mimicryPresetNames = MmkvManager.decodeMimicryPresets().mapTo(HashSet()) { it.name },
        )
    }

    private companion object {
        /** Side of the QR code the sender shows; the pairing token is six characters. */
        const val QR_CODE_SIZE = 512

        /** Stages a screen leaving the foreground puts to an end. */
        val LIVE_TRANSPORT_STAGES = setOf(
            NearbyStage.Preparing,
            NearbyStage.Advertising,
            NearbyStage.Discovering,
            NearbyStage.Connecting,
            NearbyStage.Transferring,
        )
    }
}
