package com.v2ray.ang.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.v2ray.ang.R
import com.v2ray.ang.extension.toast
import com.v2ray.ang.ui.base.HelperBaseComponentActivity
import kotlinx.coroutines.launch

/**
 * The Nearby sharing screen of `clean-core`: Compose screen, state in
 * [NearbySharingViewModel], and the Nearby Connections transport this activity owns.
 *
 * The transport is the one `master` used — `P2P_STAR` under
 * [NearbySharingProtocol.SERVICE_ID], the sender advertises its six character pairing token and
 * shows it as a QR code, the receiver scans that QR code and looks for the advertisement under
 * that name. What the two devices exchange is the gzipped package of
 * [com.v2ray.ang.handler.NearbyPackageCodec], one BYTES payload.
 *
 * The Google Play Services client is created on the first tap, never when the screen opens, so a
 * device without Play Services can still open the screen.
 */
class NearbySharingActivity : HelperBaseComponentActivity() {

    private val viewModel: NearbySharingViewModel by viewModels()
    private val connectionsClient: ConnectionsClient by lazy { Nearby.getConnectionsClient(this) }
    private var transportStarted = false
    private var pendingAction: (() -> Unit)? = null

    private val nearbyPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val action = pendingAction
            pendingAction = null
            if (action != null && grants.isNotEmpty() && grants.values.all { it }) {
                action()
            } else {
                toast(R.string.nearby_permission_denied)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) viewModel.reset()
    }

    @Composable
    override fun ScreenContent() {
        BackHandler { finish() }
        NearbySharingScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
            onSendClick = ::startSending,
            onReceiveClick = ::startReceiving,
            onConfirmImport = { lifecycleScope.launch { viewModel.confirmImport() } },
            onCancelReceive = { viewModel.reset() }
        )
    }

    override fun onStop() {
        super.onStop()
        stopNearby()
        viewModel.onScreenStopped()
    }

    private fun startSending() {
        withNearbyPermissions {
            lifecycleScope.launch {
                if (viewModel.prepareOutgoing() != null) advertise()
            }
        }
    }

    private fun startReceiving() {
        withNearbyPermissions {
            launchQRCodeScanner { scanResult ->
                if (viewModel.onReceiveTokenScanned(scanResult) != null) discover()
            }
        }
    }

    private fun withNearbyPermissions(action: () -> Unit) {
        val missing = nearbyPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            action()
            return
        }
        pendingAction = action
        nearbyPermissionLauncher.launch(missing.toTypedArray())
    }

    private fun nearbyPermissions(): List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }

    private fun advertise() {
        stopNearby()
        val options = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
        transportStarted = true
        connectionsClient.startAdvertising(
            viewModel.state.value.pairingToken,
            NearbySharingProtocol.SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnFailureListener { error ->
            stopNearby()
            viewModel.onTransportFailed(error.message)
        }
    }

    private fun discover() {
        stopNearby()
        val options = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
        transportStarted = true
        connectionsClient.startDiscovery(
            NearbySharingProtocol.SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnFailureListener { error ->
            stopNearby()
            viewModel.onTransportFailed(error.message)
        }
    }

    private fun sendIfSender(endpointId: String) {
        val payload = viewModel.outgoingPayload() ?: return
        viewModel.onTransferring()
        connectionsClient.sendPayload(endpointId, Payload.fromBytes(payload))
            .addOnFailureListener { error ->
                stopNearby()
                viewModel.onTransportFailed(error.message)
            }
    }

    private fun stopNearby() {
        if (!transportStarted) return
        transportStarted = false
        connectionsClient.stopAllEndpoints()
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.endpointName != viewModel.state.value.pairingToken) return
            viewModel.onConnecting()
            connectionsClient.requestConnection(Build.MODEL, endpointId, connectionLifecycleCallback)
        }

        override fun onEndpointLost(endpointId: String) = Unit
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            viewModel.onConnecting()
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (!result.status.isSuccess) {
                stopNearby()
                viewModel.onTransportFailed(result.status.statusMessage)
                return
            }
            sendIfSender(endpointId)
        }

        override fun onDisconnected(endpointId: String) {
            stopNearby()
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            lifecycleScope.launch { viewModel.onPayloadReceived(bytes) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status != PayloadTransferUpdate.Status.SUCCESS) return
            if (viewModel.state.value.role != NearbyRole.Sender) return
            stopNearby()
            viewModel.onTransferFinished()
        }
    }
}
