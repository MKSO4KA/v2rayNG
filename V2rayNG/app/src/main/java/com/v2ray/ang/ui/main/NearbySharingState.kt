package com.v2ray.ang.ui.main

import android.graphics.Bitmap
import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.handler.NearbyPackageImportPlan
import com.v2ray.ang.handler.NearbyPackageImporter
import java.util.UUID

/**
 * The wire contract of the Nearby transfer: the service id both devices advertise and discover
 * under, and the size a single Nearby Connections payload can carry.
 *
 * The service id is the one `master` used, so a device on either build finds the other.
 */
object NearbySharingProtocol {
    const val SERVICE_ID = "com.v2ray.ang.NEARBY_SYNC"

    /** Nearby Connections accepts at most 32 KB in one [com.google.android.gms.nearby.connection.Payload.Type.BYTES] payload. */
    const val BYTES_PAYLOAD_MAX = 32 * 1024

    /** Whether [sizeBytes] fits into one BYTES payload; an empty payload is never sent. */
    fun fitsPayload(sizeBytes: Int): Boolean = sizeBytes in 1..BYTES_PAYLOAD_MAX
}

/** The side of the transfer this device is on. */
enum class NearbyRole { Sender, Receiver }

/** What the screen is doing, from the user's point of view. */
enum class NearbyStage {
    Idle,
    Preparing,
    Advertising,
    Discovering,
    Connecting,
    Transferring,
    AwaitingConfirmation,
    Importing,
    Completed,
    Failed,
}

/** Why a transfer or an import did not finish. */
sealed interface NearbyFailure {
    data object NothingToSend : NearbyFailure
    data class PayloadTooLarge(val sizeBytes: Int) : NearbyFailure
    data object PackagingFailed : NearbyFailure
    data object ScanCancelled : NearbyFailure
    data object BlankToken : NearbyFailure
    data object UnusablePackage : NearbyFailure
    data object ImportUnavailable : NearbyFailure
    data class ImportFailed(val detail: String?) : NearbyFailure
    data class TransportFailed(val detail: String?) : NearbyFailure
}

/**
 * What importing a received package would do, shown before the user confirms it: how many
 * entries of each section would be added, how many this device already has, which profiles lose
 * an unknown subscription, and how many profiles the package carried that this build cannot read.
 *
 * The counts are the ones [NearbyPackageImportPlan] decides with, so the preview and the import
 * that follows it agree; the import itself still goes through [NearbyPackageImporter.import], which
 * reads its own snapshot and reports the counts it actually wrote.
 */
data class NearbyImportPreview(
    val addedProfiles: Int,
    val addedSubscriptions: Int,
    val addedSettings: Int,
    val addedMimicryPresets: Int,
    val skippedProfiles: Int,
    val skippedSubscriptions: Int,
    val skippedSettings: Int,
    val skippedMimicryPresets: Int,
    val reassignedProfiles: Int,
    val unreadableProfiles: Int,
) {
    val added: Int
        get() = addedProfiles + addedSubscriptions + addedSettings + addedMimicryPresets

    val skipped: Int
        get() = skippedProfiles + skippedSubscriptions + skippedSettings + skippedMimicryPresets

    companion object {
        fun of(plan: NearbyPackageImportPlan.Plan, unreadableProfiles: Int = 0) = NearbyImportPreview(
            addedProfiles = plan.profiles.size,
            addedSubscriptions = plan.subscriptions.size,
            addedSettings = plan.settings.size,
            addedMimicryPresets = plan.mimicryPresets.size,
            skippedProfiles = plan.skippedProfiles,
            skippedSubscriptions = plan.skippedSubscriptions,
            skippedSettings = plan.skippedSettings,
            skippedMimicryPresets = plan.skippedMimicryPresets,
            reassignedProfiles = plan.reassignedProfiles,
            unreadableProfiles = unreadableProfiles,
        )
    }
}

/**
 * The whole state of the Nearby screen. [qrCode] is the pairing token rendered for the sender,
 * built off the main thread by the ViewModel; [preview] is the received package while the user
 * decides; [report] is what the import actually wrote.
 */
data class NearbySharingState(
    val role: NearbyRole? = null,
    val stage: NearbyStage = NearbyStage.Idle,
    val pairingToken: String = "",
    val qrCode: Bitmap? = null,
    val payloadBytes: Int = 0,
    val preview: NearbyImportPreview? = null,
    val report: NearbyPackageImporter.Result? = null,
    val failure: NearbyFailure? = null,
    /**
     * The "Share Gist configs" toggle of the screen (T11-б): whether the outgoing package
     * carries the Gist settings. Off by default, which is the package `master` sent (no
     * settings at all); `NearbyGistFilter` decides what the toggle includes.
     */
    val shareGistConfigs: Boolean = false,
)

/**
 * The pairing token the sender advertises and the receiver looks for: the first six characters
 * of a UUID in upper case, as the master screen generated it.
 */
object NearbyPairingToken {
    const val LENGTH = 6

    fun fromUuid(uuid: UUID): String = uuid.toString().take(LENGTH).uppercase()

    fun generate(): String = fromUuid(UUID.randomUUID())
}

/** A package with no profiles, no subscriptions and no presets is not worth a transfer. */
fun NearbyPackageDto.carriesAnything(): Boolean =
    !profiles.isNullOrEmpty() || !subscriptions.isNullOrEmpty() || !mimicryPresets.isNullOrEmpty()
