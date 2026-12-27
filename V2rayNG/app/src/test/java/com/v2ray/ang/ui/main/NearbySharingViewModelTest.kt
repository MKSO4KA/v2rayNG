package com.v2ray.ang.ui.main

import android.app.Application
import com.v2ray.ang.dto.NearbyPackageDto
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.NearbyPackageCodec
import com.v2ray.ang.util.GzipUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

/**
 * The state machine of the Nearby screen without a device: no Google Play Services, no MMKV
 * (unit tests never initialize it, so the storage side answers "not available") and no Android
 * main dispatcher — the ViewModel does its work on [Dispatchers.IO] and is awaited with
 * [runBlocking].
 */
class NearbySharingViewModelTest {

    private fun viewModel() = NearbySharingViewModel(mock<Application>())

    private fun profile(
        remarks: String = "node-1",
        server: String = "node1.example.com",
    ): ProfileItem = ProfileItem(
        configType = EConfigType.VLESS,
        remarks = remarks,
        server = server,
        serverPort = "443",
        password = "secret-value",
    )

    private fun payload(dto: NearbyPackageDto): ByteArray = requireNotNull(NearbyPackageCodec.encode(dto))

    @Test
    fun theScreenStartsIdle() {
        val state = viewModel().state.value

        assertEquals(NearbyStage.Idle, state.stage)
        assertNull(state.role)
        assertEquals("", state.pairingToken)
        assertNull(state.qrCode)
        assertEquals(0, state.payloadBytes)
        assertNull(state.preview)
        assertNull(state.report)
        assertNull(state.failure)
    }

    @Test
    fun aCancelledQrScanIsReportedAsCancelled() {
        val viewModel = viewModel()

        assertNull(viewModel.onReceiveTokenScanned(null))
        assertEquals(NearbyRole.Receiver, viewModel.state.value.role)
        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.ScanCancelled, viewModel.state.value.failure)
    }

    @Test
    fun aQrCodeWithoutATokenIsNotAToken() {
        val viewModel = viewModel()

        assertNull(viewModel.onReceiveTokenScanned("   "))
        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.BlankToken, viewModel.state.value.failure)
        assertEquals("", viewModel.state.value.pairingToken)
    }

    @Test
    fun aScannedTokenStartsDiscoveryUnderThatToken() {
        val viewModel = viewModel()

        assertEquals("AB12CD", viewModel.onReceiveTokenScanned("  AB12CD  "))
        val state = viewModel.state.value
        assertEquals(NearbyRole.Receiver, state.role)
        assertEquals(NearbyStage.Discovering, state.stage)
        assertEquals("AB12CD", state.pairingToken)
        assertNull(state.failure)
    }

    @Test
    fun aReceivedPackageShowsWhatTheImportWouldDo() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()
        val dto = NearbyPackageDto(
            profiles = listOf(profile(), profile(remarks = "node-2", server = "node2.example.com")),
            subscriptions = null,
            settings = mapOf("pref_language" to "ru"),
            mimicryPresets = null
        )

        viewModel.onPayloadReceived(payload(dto))

        val state = viewModel.state.value
        assertEquals(NearbyRole.Receiver, state.role)
        assertEquals(NearbyStage.AwaitingConfirmation, state.stage)
        assertNull(state.failure)
        assertNull(state.report)
        val preview = requireNotNull(state.preview)
        // storage is not initialized in unit tests, so this device is empty: everything is new
        assertEquals(2, preview.addedProfiles)
        assertEquals(0, preview.skippedProfiles)
        assertEquals(1, preview.addedSettings)
        assertEquals(3, preview.added)
        assertEquals(0, preview.skipped)
        assertEquals(0, preview.reassignedProfiles)
        assertEquals(0, preview.unreadableProfiles)
    }

    @Test
    fun bytesThatAreNotAPackageEndInAFailureInsteadOfACrash() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()

        viewModel.onPayloadReceived("not a package at all".toByteArray(Charsets.UTF_8))

        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.UnusablePackage, viewModel.state.value.failure)
        assertNull(viewModel.state.value.preview)
    }

    @Test
    fun aPayloadOfAnUnknownProfileTypeKeepsTheRestOfThePackage() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()
        val json = """
            {"profiles": [{"configType": "TUIC"}, {"configType": "VLESS", "remarks": "node-1", "server": "node1.example.com", "serverPort": "443", "subscriptionId": ""}]}
        """.trimIndent()

        viewModel.onPayloadReceived(GzipUtil.compress(json.toByteArray(Charsets.UTF_8)))

        val state = viewModel.state.value
        assertEquals(NearbyStage.AwaitingConfirmation, state.stage)
        val preview = requireNotNull(state.preview)
        assertEquals(1, preview.addedProfiles)
        assertEquals(1, preview.unreadableProfiles)
    }

    @Test
    fun aPackageWithANullFieldInAProfileIsReportedInsteadOfCrashing() = runBlocking(Dispatchers.IO) {
        // R1 приёмки P7: Gson кладёт null в non-null поле, когда ключа нет вовсе;
        // экран отвечает отказом, а не падением
        val json = """{"profiles": [{"configType": "VLESS", "server": "node1.example.com", "serverPort": "443"}]}"""

        val viewModel = viewModel()
        viewModel.onPayloadReceived(GzipUtil.compress(json.toByteArray(Charsets.UTF_8)))

        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.UnusablePackage, viewModel.state.value.failure)
    }

    @Test
    fun aPackageWithANullEntryIsReportedInsteadOfCrashingTheImport() = runBlocking(Dispatchers.IO) {
        // R1 приёмки P7: decodeJson чистит только profiles, null внутри subscriptions роняет plan()
        val json = """{"profiles": [], "subscriptions": [null], "settings": {}, "mimicryPresets": []}"""

        val viewModel = viewModel()
        viewModel.onPayloadReceived(GzipUtil.compress(json.toByteArray(Charsets.UTF_8)))

        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.UnusablePackage, viewModel.state.value.failure)
        assertNull(viewModel.state.value.preview)
    }

    @Test
    fun confirmingWithoutAReceivedPackageChangesNothing() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()

        viewModel.confirmImport()

        assertEquals(NearbyStage.Idle, viewModel.state.value.stage)
        assertNull(viewModel.state.value.failure)
        assertNull(viewModel.state.value.report)
    }

    @Test
    fun confirmingAPackageWithoutStorageReportsThatTheImportIsUnavailable() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()
        viewModel.onPayloadReceived(payload(NearbyPackageDto(listOf(profile()), null, null, null)))

        viewModel.confirmImport()

        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.ImportUnavailable, viewModel.state.value.failure)
        assertNull(viewModel.state.value.preview)
        assertNull(viewModel.state.value.report)
    }

    @Test
    fun packingWithoutStorageFailsInsteadOfSendingAnEmptyPayload() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()

        assertNull(viewModel.prepareOutgoing())

        val state = viewModel.state.value
        assertEquals(NearbyRole.Sender, state.role)
        assertEquals(NearbyStage.Failed, state.stage)
        assertEquals(NearbyFailure.PackagingFailed, state.failure)
        assertEquals(NearbyPairingToken.LENGTH, state.pairingToken.length)
        assertNull(state.qrCode)
        assertEquals(0, state.payloadBytes)
        assertNull(viewModel.outgoingPayload())
    }

    @Test
    fun aTransportFailureIsShownWithTheDetailItCameWith() {
        val viewModel = viewModel()
        viewModel.onConnecting()

        viewModel.onTransportFailed("boom")

        assertEquals(NearbyStage.Failed, viewModel.state.value.stage)
        assertEquals(NearbyFailure.TransportFailed("boom"), viewModel.state.value.failure)
    }

    @Test
    fun aFailedTransportDoesNotKeepThePayload() {
        val viewModel = viewModel()
        viewModel.onTransferring()

        viewModel.onTransportFailed(null)

        assertEquals(NearbyFailure.TransportFailed(null), viewModel.state.value.failure)
    }

    @Test
    fun aSentPayloadCompletesTheSenderWithoutAReport() {
        val viewModel = viewModel()
        viewModel.onTransferring()

        viewModel.onTransferFinished()

        assertEquals(NearbyStage.Completed, viewModel.state.value.stage)
        assertNull(viewModel.state.value.report)
        assertNull(viewModel.state.value.failure)
    }

    @Test
    fun leavingTheScreenEndsALiveTransferButKeepsAReceivedPackage() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()
        viewModel.onReceiveTokenScanned("AB12CD")
        assertEquals(NearbyStage.Discovering, viewModel.state.value.stage)

        viewModel.onScreenStopped()
        assertEquals(NearbyStage.Idle, viewModel.state.value.stage)

        viewModel.onPayloadReceived(payload(NearbyPackageDto(listOf(profile()), null, null, null)))
        viewModel.onScreenStopped()
        assertEquals(NearbyStage.AwaitingConfirmation, viewModel.state.value.stage)
        assertNotNull(viewModel.state.value.preview)
    }

    @Test
    fun resetClearsTheTokenThePackageAndTheFailure() = runBlocking(Dispatchers.IO) {
        val viewModel = viewModel()
        viewModel.onReceiveTokenScanned("AB12CD")

        viewModel.reset()

        val state = viewModel.state.value
        assertEquals(NearbyStage.Idle, state.stage)
        assertNull(state.role)
        assertEquals("", state.pairingToken)
        assertNull(state.preview)
        assertNull(state.failure)
        assertNull(viewModel.outgoingPayload())
    }
}
