package com.v2ray.ang.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.AppDivider
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.ui.compose.dpadNotFocusable
import com.v2ray.ang.ui.compose.dpadToggleKey
import com.v2ray.ang.ui.compose.colorFabActive
import com.v2ray.ang.ui.compose.colorFabInactiveDark
import com.v2ray.ang.ui.compose.colorFabInactiveLight
import kotlinx.coroutines.launch

@Composable
fun MainBottomBar(
    displayText: String,
    isRunning: Boolean,
    isDarkTheme: Boolean,
    onAction: (MainAction) -> Unit,
    focusRequester: FocusRequester,
    onToggleFocusChange: (Boolean) -> Unit = {},
    requestInitialFocus: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val rotationAnim = remember { Animatable(0f) }
    var toggleFocused by remember { mutableStateOf(false) }
    val view = LocalView.current

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            rotationAnim.snapTo(0f)
        }
    }

    // The triangle is the first stop of the remote (owner requirement: VPN on/off from the remote).
    // The result of the request is checked and the request is repeated: `requestFocus()` of
    // compose-ui 1.13 answers false instead of throwing while its node is not attached yet, so
    // the single unchecked request of report 81 left a fresh install with no start focus at all
    // (report 82, Н4). The loop ends as soon as the triangle holds the focus, the user walks on
    // with the D-pad, or the window of the retries is over.
    LaunchedEffect(Unit) {
        if (!requestInitialFocus) return@LaunchedEffect
        retryFocus(
            maxAttempts = FabStartFocusAttempts,
            delayMillis = FabStartFocusRetryMillis,
            shouldRetry = { !toggleFocused },
        ) {
            // T11, Н4 (report 85: the FAB without a focus ring after `install -r` and after
            // `am force-stop`): a request of a node is refused while the compose view has no
            // Android focus of its own (`FocusTransactionsKt.performRequestFocus` asks the owner
            // for it first), and the framework refuses that focus in touch mode — the window of a
            // phone that was just touched stays there. `requestFocusFromTouch()` leaves the touch
            // mode, so the request below can take the focus of the view and of the FAB.
            if (!view.hasFocus()) {
                runCatching {
                    if (!view.isFocusable) view.isFocusable = true
                    if (!view.isFocusableInTouchMode) view.isFocusableInTouchMode = true
                    view.requestFocusFromTouch()
                }
            }
            runCatching { focusRequester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)
        }
    }

    val toggleService: () -> Unit = {
        if (!isRunning) {
            scope.launch {
                rotationAnim.animateTo(
                    targetValue = 720f,
                    animationSpec = tween(durationMillis = 3000)
                )
            }
        }
        onAction(MainAction.ToggleService)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClick = { onAction(MainAction.TestCurrentServer) })
                // Tap/mouse keeps working; the remote skips this strip instead of stopping on it.
                .dpadNotFocusable()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            AppDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics {
                        contentDescription = displayText
                    }
                )
            }
        }
        FloatingActionButton(
            onClick = toggleService,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 24.dp)
                .offset(y = (-28).dp)
                .navigationBarsPadding()
                .focusRequester(focusRequester)
                .onFocusChanged {
                    toggleFocused = it.isFocused
                    onToggleFocusChange(it.isFocused)
                }
                .dpadToggleKey(onToggle = toggleService)
                .dpadFocusRing(shape = CircleShape, color = colorFabActive),
            containerColor = if (isRunning) colorFabActive
            else if (isDarkTheme) colorFabInactiveDark
            else colorFabInactiveLight
        ) {
            Icon(
                painter = if (isRunning) painterResource(R.drawable.ic_stop_24dp)
                else painterResource(R.drawable.ic_play_24dp),
                contentDescription = stringResource(
                    if (isRunning) R.string.acc_stop else R.string.acc_start
                ),
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { rotationZ = rotationAnim.value }
            )
        }
    }
}
