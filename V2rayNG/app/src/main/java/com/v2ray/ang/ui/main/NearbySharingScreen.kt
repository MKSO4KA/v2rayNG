package com.v2ray.ang.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.ui.compose.verticalScrollbar

/**
 * The Nearby screen: send the package of this device or receive one from another device.
 *
 * Nothing here touches storage, the codec or the transport — the screen renders
 * [NearbySharingViewModel.state] and reports taps.
 */
@Composable
fun NearbySharingScreen(
    viewModel: NearbySharingViewModel,
    onBackClick: () -> Unit,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit,
    onConfirmImport: () -> Unit,
    onCancelReceive: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val sendFocusRequester = remember { FocusRequester() }
    val idle = state.stage == NearbyStage.Idle ||
        state.stage == NearbyStage.Completed ||
        state.stage == NearbyStage.Failed

    // The first control the remote can reach: a D-pad user must not have to hunt for the buttons.
    LaunchedEffect(Unit) {
        runCatching { sendFocusRequester.requestFocus() }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(title = stringResource(R.string.title_nearby_share), onBackClick = onBackClick)
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            NearbyStatusText(state)

            if (state.role == NearbyRole.Sender && state.pairingToken.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.nearby_token_label, state.pairingToken),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                state.qrCode?.let { qrCode ->
                    Image(
                        bitmap = qrCode.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(240.dp)
                    )
                }
            }

            Button(
                onClick = onSendClick,
                enabled = idle,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(sendFocusRequester)
                    .dpadFocusRing()
            ) {
                Text(text = stringResource(R.string.nearby_send))
            }
            Button(
                onClick = onReceiveClick,
                enabled = idle,
                modifier = Modifier
                    .fillMaxWidth()
                    .dpadFocusRing()
            ) {
                Text(text = stringResource(R.string.nearby_receive))
            }
            NearbyGistToggle(
                checked = state.shareGistConfigs,
                enabled = idle,
                onCheckedChange = { viewModel.setShareGistConfigs(it) }
            )

            state.preview?.let { preview ->
                NearbyPreviewBlock(
                    preview = preview,
                    enabled = state.stage == NearbyStage.AwaitingConfirmation,
                    onConfirmImport = onConfirmImport,
                    onCancelReceive = onCancelReceive
                )
            }

            state.report?.let { report ->
                Text(
                    text = stringResource(R.string.nearby_result_added, report.added),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(R.string.nearby_result_skipped, report.skipped),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(R.string.nearby_result_reassigned, report.reassignedProfiles),
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            NavigationBarsSpacer()
        }
    }
}

@Composable
private fun NearbyPreviewBlock(
    preview: NearbyImportPreview,
    enabled: Boolean,
    onConfirmImport: () -> Unit,
    onCancelReceive: () -> Unit,
) {
    Text(
        text = stringResource(R.string.nearby_preview_title),
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center
    )
    Text(
        text = stringResource(R.string.nearby_preview_added, preview.added),
        style = MaterialTheme.typography.bodyLarge
    )
    Text(
        text = stringResource(R.string.nearby_preview_skipped, preview.skipped),
        style = MaterialTheme.typography.bodyLarge
    )
    Text(
        text = stringResource(R.string.nearby_preview_reassigned, preview.reassignedProfiles),
        style = MaterialTheme.typography.bodyLarge
    )
    Text(
        text = stringResource(R.string.nearby_preview_unreadable, preview.unreadableProfiles),
        style = MaterialTheme.typography.bodyLarge
    )
    Button(
        onClick = onConfirmImport,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusRing()
    ) {
        Text(text = stringResource(R.string.nearby_action_import))
    }
    TextButton(onClick = onCancelReceive, enabled = enabled, modifier = Modifier.dpadFocusRing()) {
        Text(text = stringResource(R.string.action_cancel))
    }
}

/**
 * The "Share Gist configs" switch (T11-б): whether the outgoing package carries the Gist
 * settings ([NearbyGistFilter]). Reachable with the D-pad, tappable as before.
 */
@Composable
private fun NearbyGistToggle(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.nearby_share_gist),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = stringResource(R.string.nearby_share_gist_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.dpadFocusRing()
        )
    }
}

@Composable
private fun NearbyStatusText(state: NearbySharingState) {
    val text = when (state.stage) {
        NearbyStage.Idle -> stringResource(R.string.nearby_status_idle)
        NearbyStage.Preparing -> stringResource(R.string.nearby_status_preparing)
        NearbyStage.Advertising -> stringResource(R.string.nearby_status_advertising)
        NearbyStage.Discovering -> stringResource(R.string.nearby_status_discovering)
        NearbyStage.Connecting -> stringResource(R.string.nearby_status_connecting)
        NearbyStage.Transferring -> stringResource(R.string.nearby_status_transferring)
        NearbyStage.AwaitingConfirmation -> stringResource(R.string.nearby_status_awaiting_confirmation)
        NearbyStage.Importing -> stringResource(R.string.nearby_status_importing)
        NearbyStage.Completed -> if (state.report != null) {
            stringResource(R.string.nearby_result_title)
        } else {
            stringResource(R.string.nearby_status_sent)
        }
        NearbyStage.Failed -> stringResource(R.string.nearby_status_failed, nearbyFailureText(state.failure))
    }
    Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

@Composable
private fun nearbyFailureText(failure: NearbyFailure?): String = when (failure) {
    NearbyFailure.NothingToSend -> stringResource(R.string.nearby_failure_nothing_to_send)
    NearbyFailure.PackagingFailed -> stringResource(R.string.nearby_failure_packaging_failed)
    NearbyFailure.ScanCancelled -> stringResource(R.string.nearby_failure_scan_cancelled)
    NearbyFailure.BlankToken -> stringResource(R.string.nearby_failure_blank_token)
    NearbyFailure.UnusablePackage -> stringResource(R.string.nearby_failure_unusable_package)
    NearbyFailure.ImportUnavailable -> stringResource(R.string.nearby_failure_import_unavailable)
    is NearbyFailure.PayloadTooLarge -> stringResource(
        R.string.nearby_failure_payload_too_large,
        failure.sizeBytes,
        NearbySharingProtocol.BYTES_PAYLOAD_MAX
    )
    is NearbyFailure.ImportFailed -> stringResource(R.string.nearby_failure_import_failed, failure.detail.orEmpty())
    is NearbyFailure.TransportFailed -> stringResource(R.string.nearby_failure_transport_failed, failure.detail.orEmpty())
    null -> stringResource(R.string.nearby_failure_unknown)
}
