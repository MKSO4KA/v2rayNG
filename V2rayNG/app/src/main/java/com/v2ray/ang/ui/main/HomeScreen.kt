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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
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
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.ui.compose.DpadBackController
import com.v2ray.ang.ui.compose.LocalDarkTheme
import com.v2ray.ang.ui.compose.colorFabActive
import com.v2ray.ang.ui.compose.colorFabInactiveDark
import com.v2ray.ang.ui.compose.colorFabInactiveLight
import com.v2ray.ang.ui.compose.dpadFocusable
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.ui.compose.dpadToggleKey
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.distinctUntilChanged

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
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    // Which elements of this screen hold the focus right now, by id. A map instead of the
    // counter of report 79 cannot drift when a focused element leaves the composition. The
    // start focus is only asked for while nobody has it, so a user navigating with the D-pad
    // keeps his position.
    val focusedItems = remember { mutableStateMapOf<String, Boolean>() }
    val onItemFocusChanged: (String, Boolean) -> Unit = { id, focused ->
        if (focused) focusedItems[id] = true else focusedItems.remove(id)
    }

    // Live decision for the watchdog: a state read outside the composition sees the current
    // value, so the watchdog stops as soon as the focus lands, the user takes it, or the
    // window loses it.
    fun startFocusWanted(elapsedMillis: Long): Boolean = shouldProbeStartFocus(
        isWindowFocused = windowInfo.isWindowFocused,
        hasAnyFocus = focusedItems.isNotEmpty(),
        elapsedMillis = elapsedMillis,
    )

    SideEffect {
        dpadBack.hasOverlay = false
        dpadBack.isDrawerOpen = false
        // BACK on this screen minimizes the task on the first press (no HOME key on a remote).
        dpadBack.isHomeScreen = true
        dpadBack.onFocusToggle = { runCatching { toggleFocusRequester.requestFocus() } }
    }

    // The start focus follows the window focus, not a delay (T11, defect D2, reports 76-80).
    // `FocusRequester.requestFocus()` of compose-ui 1.13 does not throw while its node is not
    // attached yet: it prints a warning and returns false, so `runCatching { … }.isSuccess`
    // counted the very first attempt as a success and the retry window of report 79 never ran
    // (report 80, scenario 1: a fresh install attaches its first frame later; scenario 3: the
    // returning window takes the focus later). The watchdog below therefore checks the result
    // of every request and keeps probing while the window has focus and nothing of the screen
    // holds it. Every transition of the window focus (`WindowInfo.isWindowFocused` is a
    // MutableState, updated on `onWindowFocusChanged`) and every return to the foreground
    // restart its window, which also covers the return from MainScreen (the screen is composed
    // anew and the composition starts with the current window focus) and the return from
    // minimize (Compose clears the focus when the window loses it and never restores it).
    var startFocusTicket by remember { mutableIntStateOf(0) }
    // Report 87, D87-1: one ok line per focus episode of this screen. The tickets below fire
    // several times per start (ON_START, ON_RESUME, the window focus), so the flag keeps the
    // ok line single; the episode ends when the window loses the focus (minimize), and the
    // next return writes its own single ok line.
    var startFocusOkLogged by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { windowInfo.isWindowFocused }
            .distinctUntilChanged()
            .collect { focused ->
                if (focused) {
                    startFocusTicket++
                } else {
                    startFocusOkLogged = false
                }
            }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { startFocusTicket++ }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { startFocusTicket++ }
    LaunchedEffect(startFocusTicket) {
        // Report 87, D87-1: this effect used to leave right away whenever the start focus was
        // already there (`if (!startFocusWanted(0L)) return@LaunchedEffect`). On the device the
        // focus is usually raised by the nudge of `MainActivity.onWindowFocusChanged(hasFocus =
        // true)` before this effect starts, so the `[HomeFocus] start focus ok` line was never
        // written. Only a window without focus skips the watchdog now; a focus that has already
        // landed makes the watchdog return without a probe and writes its ok line below.
        if (!windowInfo.isWindowFocused) return@LaunchedEffect
        val startedAt = System.currentTimeMillis()
        // Report 86, D2 scenarios 1 and 3: the `focusManager.clearFocus(force = true)` of report 82
        // is gone from here. In compose-ui 1.13 it ends in `FocusOwnerImpl.clearOwnerFocus()` ->
        // `AndroidComposeView.clearOwnerFocus()` -> `ViewGroup.clearFocus()`, which drops the Android
        // focus of the compose view itself — the very value the [HomeFocus] line prints as
        // `viewFocused` — and nothing gives it back (the probe below explains why).
        var stats = StartFocusStats()
        val probes = watchStartFocus(shouldProbe = ::startFocusWanted) {
            // The owner accepts a focus request of a node only while its Android view holds the
            // focus: `FocusTransactionsKt.performRequestFocus` asks the owner for it first
            // (`AndroidComposeView.requestOwnerFocus` = `isFocused()` or `super.requestFocus`), so a
            // view without the Android focus refuses every probe (report 85: requestAccepted=0,
            // focused=[], while the window was focused). compose-ui 1.13 with
            // `isBypassUnfocusableComposeViewEnabled` no longer takes the view focus from
            // `view.requestFocus()` (it only runs a compose focus search), therefore the request is
            // repeated here and `requestFocusFromTouch()` is the fallback — it also leaves the touch
            // mode of the window, where the framework refuses the focus of a view.
            if (shouldAskViewFocus(view.hasFocus(), windowInfo.isWindowFocused)) {
                stats = stats.plusViewFocusAsk()
                runCatching {
                    if (!view.isFocusable) view.isFocusable = true
                    if (!view.isFocusableInTouchMode) view.isFocusableInTouchMode = true
                    view.requestFocus()
                    if (!view.hasFocus()) view.requestFocusFromTouch()
                }
            }
            val outcome = probeStartFocus(
                requestFocus = {
                    runCatching { toggleFocusRequester.requestFocus(FocusDirection.Enter) }
                        .getOrDefault(false)
                },
                moveEnter = {
                    runCatching { focusManager.moveFocus(FocusDirection.Enter) }.getOrDefault(false)
                },
                moveNext = {
                    runCatching { focusManager.moveFocus(FocusDirection.Next) }.getOrDefault(false)
                },
            )
            stats = stats.plus(outcome)
            outcome != StartFocusOutcome.NONE
        }
        // One line for the /log ring (tag SmartPool, INFO): the timing of the start focus on
        // the device is otherwise invisible to the acceptance run (report 80, D2). Report 85,
        // observation O1: the line is written for a start focus that landed as well, so an
        // acceptance run can tell a success from the 81-probe failure in /log.
        val counters = stats.copy(probes = probes)
        val focused = focusedItems.keys.toList()
        val windowFocused = windowInfo.isWindowFocused
        val viewFocused = view.hasFocus()
        val viewSelfFocused = view.isFocused()
        val focusOwner = focusOwnerName(view.rootView.findFocus(), view)
        val elapsedMillis = System.currentTimeMillis() - startedAt
        // Report 87, D87-1: the line is decided by [startFocusLogOutcome] — the ok line is
        // written once per episode, the failure line of report 82 stays as it was.
        val outcome = startFocusLogOutcome(focused, startFocusOkLogged)
        if (outcome == StartFocusLogOutcome.OK) startFocusOkLogged = true
        startFocusOutcomeLogLine(
            outcome = outcome,
            stats = counters,
            focused = focused,
            windowFocused = windowFocused,
            viewFocused = viewFocused,
            elapsedMillis = elapsedMillis,
            viewSelfFocused = viewSelfFocused,
            focusOwner = focusOwner,
        )?.let { LogUtil.i(SmartPoolConstants.TAG, it) }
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
                            onItemFocusChanged("toggle", it.isFocused)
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
                                onFocusChanged = { focused ->
                                    onItemFocusChanged(option.guid, focused)
                                },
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
                        .onFocusChanged { onItemFocusChanged("open-app", it.isFocused) }
                ) {
                    Text(stringResource(R.string.home_open_app))
                }
                OutlinedButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .fillMaxWidth()
                        .dpadFocusRing()
                        .onFocusChanged { onItemFocusChanged("minimize-app", it.isFocused) }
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
