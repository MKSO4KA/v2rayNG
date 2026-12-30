package com.v2ray.ang.ui.main

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.DpadBackController
import com.v2ray.ang.ui.compose.LocalDarkTheme
import com.v2ray.ang.ui.compose.colorFabActive
import com.v2ray.ang.ui.compose.colorFabInactiveDark
import com.v2ray.ang.ui.compose.colorFabInactiveLight
import com.v2ray.ang.ui.compose.dpadFocusable
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.ui.compose.dpadToggleKey

/**
 * Start screen for the remote control (T11-8): one big animated icon that switches
 * the VPN — a cloud while the service is off, a shield while it runs — and the
 * SmartPool selector below it.
 *
 * Touch and mouse work exactly as well: the toggle and the rows are ordinary
 * clickable elements with an extra focus ring for the D-pad.
 */
@Composable
fun HomeScreen(
    isRunning: Boolean,
    statusText: String,
    selectedGuid: String?,
    profiles: List<StoredProfile>,
    dpadBack: DpadBackController,
    onToggleService: () -> Unit,
    onSelectServer: (String) -> Unit,
    onOpenApp: () -> Unit,
    onMinimize: () -> Unit,
) {
    val isDarkTheme = LocalDarkTheme.current
    val toggleFocusRequester = remember { FocusRequester() }
    val options = remember(profiles) { smartPoolOptions(profiles) }
    val windowInfo = LocalWindowInfo.current
    val isWindowFocused = windowInfo.isWindowFocused
    // How many elements of this screen hold the focus right now. The start focus is only
    // asked for while nobody has it, so a user navigating with the D-pad keeps his position.
    var focusedItems by remember { mutableIntStateOf(0) }
    val onItemFocusChanged: (Boolean) -> Unit = { focused ->
        focusedItems = (focusedItems + if (focused) 1 else -1).coerceAtLeast(0)
    }

    // Live decision for the retry loop: a state read outside the composition sees the
    // current value, so the loop stops as soon as the user takes the focus or the window
    // loses it.
    fun startFocusWanted(): Boolean =
        shouldRequestStartFocus(windowInfo.isWindowFocused, focusedItems > 0)

    SideEffect {
        dpadBack.hasOverlay = false
        dpadBack.isDrawerOpen = false
        // BACK on this screen minimizes the task on the first press (no HOME key on a remote).
        dpadBack.isHomeScreen = true
        dpadBack.onFocusToggle = { runCatching { toggleFocusRequester.requestFocus() } }
    }

    // The start focus follows the window focus, not a fixed delay (T11, defect D2, report 78):
    // the first start after `install -r` showed its first frame later than the 250 ms of
    // report 77, and the window coming back from the background drops the focus it had
    // (Compose clears it when the window loses focus and never restores it). Asking again
    // whenever the window becomes focused and nothing has focus covers the cold start, the
    // return from MainScreen (the screen is composed anew) and the return from minimize.
    LaunchedEffect(isWindowFocused) {
        if (!startFocusWanted()) return@LaunchedEffect
        retryFocus(shouldRetry = { startFocusWanted() }) {
            runCatching { toggleFocusRequester.requestFocus() }.isSuccess
        }
    }

    // Lifecycle fallback for a device where the window focus event does not arrive again:
    // the same guarded request while the window has focus and nobody else took the focus.
    val focusScope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (startFocusWanted()) {
            focusScope.launch {
                retryFocus(shouldRetry = { startFocusWanted() }) {
                    runCatching { toggleFocusRequester.requestFocus() }.isSuccess
                }
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Defect D1 of report 76: the edge-to-edge window of the TV build reported a zero
            // navigation-bar inset while the system bar still took the bottom 52 dp, so the two
            // bottom buttons were drawn under it and a tap on them landed at [0,0].
            // homeLayout() keeps a bottom reserve whatever the platform reports and shrinks the
            // toggle on a short window instead of pushing the buttons out of the window.
            val layout = homeLayout(
                availableHeight = maxHeight,
                reportedBottomInset = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding(),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .padding(bottom = layout.bottomInset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HomeVpnButton(
                    isRunning = isRunning,
                    isDarkTheme = isDarkTheme,
                    diameter = layout.toggleSize,
                    modifier = Modifier
                        .focusRequester(toggleFocusRequester)
                        .onFocusChanged {
                            dpadBack.isFocusOnToggle = it.isFocused
                            onItemFocusChanged(it.isFocused)
                        },
                    onClick = onToggleService,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (options.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_no_smart_pool),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    // Keeps the two buttons at the bottom of the window, like the list does.
                    Spacer(modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(items = options, key = { it.guid }) { option ->
                            val selected = option.guid == selectedGuid
                            HomePoolRow(
                                remarks = option.remarks,
                                selected = selected,
                                onFocusChanged = onItemFocusChanged,
                                onClick = { onSelectServer(option.guid) }
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onOpenApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusRing()
                        .onFocusChanged { onItemFocusChanged(it.isFocused) }
                ) {
                    Text(stringResource(R.string.home_open_app))
                }
                OutlinedButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusRing()
                        .onFocusChanged { onItemFocusChanged(it.isFocused) }
                ) {
                    Text(stringResource(R.string.home_minimize))
                }
            }
        }
    }
}

@Composable
private fun HomeVpnButton(
    isRunning: Boolean,
    isDarkTheme: Boolean,
    diameter: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "home-vpn")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val glow by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )
    val icon = homeVpnIcon(isRunning)
    val iconColor = if (isRunning) colorFabActive
    else if (isDarkTheme) colorFabInactiveDark
    else colorFabInactiveLight
    val accent = MaterialTheme.colorScheme.secondary
    val surfaceColor = MaterialTheme.colorScheme.surface
    // The description is the only text of this button: it names the state for a remote
    // user and lets the UI harness find the button and tell the cloud from the shield.
    val description = stringResource(
        when (icon) {
            HomeVpnIcon.SHIELD -> R.string.home_vpn_toggle_on
            HomeVpnIcon.CLOUD -> R.string.home_vpn_toggle_off
        }
    )

    Box(
        modifier = modifier
            .size(diameter)
            .semantics { contentDescription = description }
            .dpadToggleKey(onToggle = onClick)
            .dpadFocusable(
                shape = CircleShape,
                color = accent,
                background = surfaceColor,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            val radius = size.minDimension / 2f
            drawCircle(
                color = accent.copy(alpha = 0.18f),
                radius = radius * 0.82f
            )
            if (isRunning) {
                drawCircle(
                    color = accent.copy(alpha = glow),
                    radius = radius * 0.94f,
                    style = Stroke(width = radius * 0.06f)
                )
            }
            drawCircle(
                color = accent.copy(alpha = if (isRunning) 0.85f else 0.35f),
                radius = radius * 0.98f,
                style = Stroke(width = radius * 0.03f)
            )
        }
        // Cloud while the service is off, shield while it runs; the switch is a short
        // crossfade and the running icon pulses softly.
        Crossfade(
            targetState = icon,
            animationSpec = tween(durationMillis = 220),
            label = "home-vpn-icon"
        ) { shown ->
            Icon(
                painter = painterResource(
                    when (shown) {
                        HomeVpnIcon.SHIELD -> R.drawable.ic_home_shield_24dp
                        HomeVpnIcon.CLOUD -> R.drawable.ic_home_cloud_24dp
                    }
                ),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier
                    // The pulse is a draw-only scale: it does not grow the layout bounds.
                    .size(diameter * HomeToggleIconFraction)
                    .scale(if (isRunning) pulse else 1f)
            )
        }
    }
}

@Composable
private fun HomePoolRow(
    remarks: String,
    selected: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val container = if (selected) MaterialTheme.colorScheme.secondaryContainer
    else Color.Transparent
    Text(
        // The mark makes the current pool visible to a remote user and in a UI dump.
        text = if (selected) "\u2713 $remarks" else remarks,
        style = MaterialTheme.typography.bodyLarge,
        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .dpadFocusable(
                shape = MaterialTheme.shapes.small,
                background = container,
                onClick = onClick
            )
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .padding(horizontal = 12.dp, vertical = 12.dp)
    )
}
