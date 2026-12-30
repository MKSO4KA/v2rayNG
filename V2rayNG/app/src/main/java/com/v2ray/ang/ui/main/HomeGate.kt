package com.v2ray.ang.ui.main

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.delay

/**
 * Start screen of the remote/TV use case (T11-8, owner decision Q-2, option "b"):
 * a big animated "triangle" (VPN on/off) plus a SmartPool selector, drawn inside
 * [MainActivity] behind the [AppConfig.PREF_HOME_SCREEN_ENABLED] flag (off by default).
 *
 * The separate TV build (`tv` product flavor, `BuildConfig.TV_BUILD`) shows the same
 * screen as its only start screen: the flag is ignored there.
 */
enum class HomeGateScreen { Home, Main }

/**
 * Icon of the VPN toggle of the start screen (T11, owner: "как иконка Облака, а при
 * включении — иконку щита"): a cloud while the service is off, a shield while it runs.
 */
enum class HomeVpnIcon { CLOUD, SHIELD }

/** Pure mapping service state → home toggle icon. */
fun homeVpnIcon(isRunning: Boolean): HomeVpnIcon =
    if (isRunning) HomeVpnIcon.SHIELD else HomeVpnIcon.CLOUD

/**
 * Pure gate: the start screen is shown when the owner enabled it (or this is the TV
 * build, where it is always the start screen) and no overlay of the main screen is
 * open. [isRunning] does not change the screen: both states of the service are shown
 * on the start screen.
 *
 * [openMainList] is the "Open app" button of the start screen (T11, defect D1): once it
 * is set, the regular screen is shown — in the TV build too, where [tvBuild] would
 * otherwise always keep the start screen. `true` therefore always turns the start
 * screen off.
 */
fun shouldShowHome(
    homeScreenEnabled: Boolean,
    hasOverlay: Boolean,
    isRunning: Boolean,
    tvBuild: Boolean = false,
    openMainList: Boolean = false,
): Boolean = !openMainList && (tvBuild || homeScreenEnabled) && !hasOverlay

/**
 * Pure visibility of the "start screen" entry of the main screen drawer (T11, report 84):
 * the entry returns to [HomeScreen], so it is offered exactly when that screen can be
 * shown — always in the TV build, and in the regular build only with the
 * [AppConfig.PREF_HOME_SCREEN_ENABLED] flag on. Without the flag the regular build has
 * no start screen to return to, so the entry stays hidden.
 */
fun shouldOfferHomeScreenReturn(tvBuild: Boolean, homeScreenEnabled: Boolean): Boolean =
    tvBuild || homeScreenEnabled

/** One entry of the SmartPool selector of the start screen (domain ID + label). */
data class SmartPoolOption(val guid: String, val remarks: String)

/** A stored profile with its domain ID (a profile is addressed by the GUID key, not by an index). */
data class StoredProfile(val guid: String, val profile: ProfileItem)

/** Label of a selector entry: the remarks, or a stable readable fallback when they are blank. */
fun smartPoolLabel(remarks: String, guid: String): String =
    remarks.ifBlank { "SmartPool ${guid.take(4)}" }

/**
 * Profiles of the SmartPool selector: every stored profile of type [EConfigType.SMART_POOL]
 * — both the pools of the Gist group and the ones created by hand — in storage order,
 * de-duplicated by GUID (a profile that appears in two lists is one entry).
 */
fun smartPoolOptions(profiles: List<StoredProfile>): List<SmartPoolOption> {
    val seen = HashSet<String>()
    return profiles
        .filter { it.profile.configType == EConfigType.SMART_POOL && seen.add(it.guid) }
        .map { SmartPoolOption(guid = it.guid, remarks = smartPoolLabel(it.profile.remarks, it.guid)) }
}

/** True when the selector has nothing to offer and must show its placeholder. */
fun isSmartPoolPlaceholderVisible(options: List<SmartPoolOption>): Boolean = options.isEmpty()

/** Full diameter of the VPN toggle of the start screen (a phone-sized window). */
val HomeToggleMaxSize: Dp = 220.dp

/** Smallest diameter of the VPN toggle: a very short window shrinks the toggle, not the buttons. */
val HomeToggleMinSize: Dp = 140.dp

/** Share of the window height the toggle may take; the status, the pools and the buttons need the rest. */
const val HomeToggleHeightFraction = 0.22f

/** Share of the toggle diameter taken by the cloud / shield icon (150 of 220 dp). */
const val HomeToggleIconFraction = 150f / 220f

/**
 * Bottom reserve of the start screen. The platform reports the navigation bar through
 * `WindowInsets.navigationBars`, but the edge-to-edge window of the TV build reported a
 * zero inset while the system bar still occupied the bottom 52 dp (report 76, D1): the last
 * button ended at 2374 px of 2400 and a tap on it landed at [0,0]. The reserve therefore is
 * never smaller than this value, whatever the platform reports.
 */
val HomeBottomSafeInset: Dp = 64.dp

/**
 * Pure layout decision of the start screen: how big the VPN toggle is and how much of the
 * bottom edge is kept free for the system bar. Both buttons "Open app" and "Minimize app"
 * must stay inside the window whatever the reported insets are (T11, defect D1, report 76).
 */
data class HomeLayout(val toggleSize: Dp, val bottomInset: Dp)

fun homeLayout(availableHeight: Dp, reportedBottomInset: Dp): HomeLayout = HomeLayout(
    toggleSize = (availableHeight * HomeToggleHeightFraction)
        .coerceIn(HomeToggleMinSize, HomeToggleMaxSize),
    bottomInset = maxOf(reportedBottomInset, HomeBottomSafeInset),
)

/**
 * How many times the start focus is asked for before giving up. Report 77 stopped after
 * 250 ms, which the first start after `adb install -r` missed (report 78, D2, scenario 1:
 * the composition of the freshly installed build attaches later than that), so the window
 * now spans (30 - 1) × 100 ms = 2.9 s.
 */
const val HomeStartFocusAttempts = 30

/** Pause between two start-focus attempts, ms. */
const val HomeStartFocusRetryMillis = 100L

/**
 * Watchdog window of the start focus, ms. Report 79 relied on a 2.9 s retry window and did
 * not get the focus back at all (report 80, D2, scenarios 1 and 3): the retry loop made a
 * single attempt, because `FocusRequester.requestFocus()` of compose-ui 1.13 returns false
 * instead of throwing when its node is not attached yet. While the screen is shown the
 * watchdog now probes until the focus really lands, and stops on its own as soon as the
 * window is focused and something of the screen holds the focus.
 */
const val HomeStartFocusWatchdogMillis = 20_000L

/** Pause between two watchdog probes, ms. */
const val HomeStartFocusWatchdogStepMillis = 250L

/**
 * Pure decision: the start focus is asked for only while the window itself has focus and
 * nothing of the start screen has focus. A user who already walked to a pool row or to one
 * of the two buttons with the D-pad keeps that focus — the toggle is not taken back from
 * under him (report 78, D2, scenario 5: the pool row keeps the focus).
 */
fun shouldRequestStartFocus(isWindowFocused: Boolean, hasAnyFocus: Boolean): Boolean =
    isWindowFocused && !hasAnyFocus

/**
 * Pure decision of one watchdog probe: ask for the start focus again while the window has
 * focus, nothing of the start screen holds it, and the watchdog window has not expired.
 * [elapsedMillis] is the time since the watchdog started, ms.
 */
fun shouldProbeStartFocus(
    isWindowFocused: Boolean,
    hasAnyFocus: Boolean,
    elapsedMillis: Long,
    watchdogMillis: Long = HomeStartFocusWatchdogMillis,
): Boolean = isWindowFocused && !hasAnyFocus && elapsedMillis <= watchdogMillis

/**
 * Which strategy of one start-focus probe took the focus (report 82, D2 scenario 3). The
 * FocusRequester of the VPN toggle is tried first; the focus manager is the fallback, because
 * `FocusRequester.requestFocus()` of compose-ui 1.13 answers false without throwing while the
 * request is refused, and simply asking for the focus again then never succeeds.
 */
enum class StartFocusOutcome { REQUESTER, MOVE_ENTER, MOVE_NEXT, NONE }

/**
 * One probe of the start focus: the FocusRequester of the toggle first, then the focus manager
 * of the screen in the Enter and Next directions. The strategies are short-circuited, so a
 * request that is accepted costs one call; the fallbacks are only asked when the request was
 * refused. A probe reports [StartFocusOutcome.NONE] when all three were refused, which tells
 * the `[HomeFocus]` line of /log apart from a probe that was accepted but did not land.
 */
fun probeStartFocus(
    requestFocus: () -> Boolean,
    moveEnter: () -> Boolean,
    moveNext: () -> Boolean,
): StartFocusOutcome = when {
    requestFocus() -> StartFocusOutcome.REQUESTER
    moveEnter() -> StartFocusOutcome.MOVE_ENTER
    moveNext() -> StartFocusOutcome.MOVE_NEXT
    else -> StartFocusOutcome.NONE
}

/** Counters of the start-focus watchdog, printed in the single `[HomeFocus]` line of /log. */
data class StartFocusStats(
    val probes: Int = 0,
    val requestAccepted: Int = 0,
    val moveFallbacks: Int = 0,
    val viewFocusAsks: Int = 0,
)

/** Adds the outcome of one probe to the counters. */
fun StartFocusStats.plus(outcome: StartFocusOutcome): StartFocusStats = copy(
    probes = probes + 1,
    requestAccepted = requestAccepted + if (outcome == StartFocusOutcome.REQUESTER) 1 else 0,
    moveFallbacks = moveFallbacks +
        if (outcome == StartFocusOutcome.MOVE_ENTER || outcome == StartFocusOutcome.MOVE_NEXT) 1
        else 0,
)

/** Counts one request of the Android focus of the compose view (`AndroidComposeView`). */
fun StartFocusStats.plusViewFocusAsk(): StartFocusStats = copy(viewFocusAsks = viewFocusAsks + 1)

/**
 * Pure decision: ask the Android view of the composition for its Android focus.
 *
 * Report 85, D2 scenarios 1 and 3: `windowFocused=true`, but `viewFocused=false` — the window had
 * the focus while `AndroidComposeView` had lost its own (`View.hasFocus()`). In compose-ui 1.13
 * `ComposeUiFlags.isBypassUnfocusableComposeViewEnabled` is on, so `AndroidComposeView.requestFocus`
 * is `requestFocusBypassUnfocusableComposeView`: it only runs a compose focus search and does not
 * take the Android view focus by itself. The Android focus is asked for only while the window has
 * the focus — a view of a window that is not focused cannot take it.
 */
fun shouldAskViewFocus(viewHasFocus: Boolean, windowFocused: Boolean): Boolean =
    windowFocused && !viewHasFocus

/**
 * The single `[HomeFocus]` line of the /log ring (report 82, D2 scenario 3): the watchdog of
 * report 81 printed `probes=81, focused=false, windowFocused=true` and proved that no request
 * was accepted, but not **why** — the counters of [StartFocusStats] now separate "the
 * FocusRequester answered false" from "the request was accepted and the focus did not land",
 * and the Android view focus names the refused owner focus of `AndroidComposeView`.
 *
 * Report 86: the line also names how many times the Android focus of the view was asked for
 * ([StartFocusStats.viewFocusAsks]), whether the view itself is focused (`view.isFocused()`, as
 * opposed to [viewFocused] = `view.hasFocus()`) and which Android view of the window does hold
 * the focus (`view.rootView.findFocus()`), so the next acceptance run can tell a lost view focus
 * from a focus that another view of the window took.
 */
fun startFocusLogLine(
    stats: StartFocusStats,
    focused: Collection<String>,
    windowFocused: Boolean,
    viewFocused: Boolean,
    elapsedMillis: Long,
    viewSelfFocused: Boolean = false,
    focusOwner: String = "",
): String =
    "[HomeFocus] start focus: probes=${stats.probes}, " +
        "requestAccepted=${stats.requestAccepted}, moveFallbacks=${stats.moveFallbacks}, " +
        "viewFocusAsks=${stats.viewFocusAsks}, " +
        "focused=${focused.toList()}, windowFocused=$windowFocused, " +
        "viewFocused=$viewFocused, viewSelfFocused=$viewSelfFocused, " +
        "focusOwner=$focusOwner, " +
        "$elapsedMillis ms since the request started"

/**
 * The `[HomeFocus]` line of a start focus that landed (report 85, observation O1): the watchdog
 * used to print only its failures, so an acceptance run could not confirm the counters, the view
 * focus and the focus owner of a successful start. The fields are the ones of
 * [startFocusLogLine]; the outcome `ok` in the prefix tells the two lines apart in /log.
 */
fun startFocusOkLogLine(
    stats: StartFocusStats,
    focused: Collection<String>,
    windowFocused: Boolean,
    viewFocused: Boolean,
    elapsedMillis: Long,
    viewSelfFocused: Boolean = false,
    focusOwner: String = "",
): String =
    "[HomeFocus] start focus ok: probes=${stats.probes}, " +
        "requestAccepted=${stats.requestAccepted}, moveFallbacks=${stats.moveFallbacks}, " +
        "viewFocusAsks=${stats.viewFocusAsks}, " +
        "focused=${focused.toList()}, windowFocused=$windowFocused, " +
        "viewFocused=$viewFocused, viewSelfFocused=$viewSelfFocused, " +
        "focusOwner=$focusOwner, " +
        "$elapsedMillis ms since the request started"

/**
 * Which `[HomeFocus]` line one episode of the start focus writes to /log, if any
 * (report 87, D87-1).
 */
enum class StartFocusLogOutcome { OK, FAILURE, NONE }

/**
 * Pure decision: the line of one start-focus episode.
 *
 * Report 87 (D87-1): the ok line was never written on the device. The effect that owns it
 * left on its very first line whenever the start focus was already there
 * (`if (!startFocusWanted(0L)) return@LaunchedEffect`), and on the device the focus is
 * usually raised by the nudge of `MainActivity.onWindowFocusChanged(hasFocus = true)`
 * before that effect gets to run. The effect now skips only a window without focus, and the
 * line itself is decided here: an episode that has focus writes its ok line once — [okLogged]
 * tells an ok line that was already written in this episode apart, so the repeated tickets of
 * one start (ON_START, ON_RESUME, the window focus) do not spam /log — and an episode that
 * never got the focus keeps the failure line of report 82.
 */
fun startFocusLogOutcome(focused: Collection<String>, okLogged: Boolean): StartFocusLogOutcome =
    when {
        focused.isEmpty() -> StartFocusLogOutcome.FAILURE
        okLogged -> StartFocusLogOutcome.NONE
        else -> StartFocusLogOutcome.OK
    }

/** The `[HomeFocus]` line [outcome] names, or `null` when the episode writes no line at all. */
fun startFocusOutcomeLogLine(
    outcome: StartFocusLogOutcome,
    stats: StartFocusStats,
    focused: Collection<String>,
    windowFocused: Boolean,
    viewFocused: Boolean,
    elapsedMillis: Long,
    viewSelfFocused: Boolean = false,
    focusOwner: String = "",
): String? = when (outcome) {
    StartFocusLogOutcome.OK -> startFocusOkLogLine(
        stats = stats,
        focused = focused,
        windowFocused = windowFocused,
        viewFocused = viewFocused,
        elapsedMillis = elapsedMillis,
        viewSelfFocused = viewSelfFocused,
        focusOwner = focusOwner,
    )

    StartFocusLogOutcome.FAILURE -> startFocusLogLine(
        stats = stats,
        focused = focused,
        windowFocused = windowFocused,
        viewFocused = viewFocused,
        elapsedMillis = elapsedMillis,
        viewSelfFocused = viewSelfFocused,
        focusOwner = focusOwner,
    )

    StartFocusLogOutcome.NONE -> null
}

/**
 * Name of the Android view that holds the focus of the window, for the `[HomeFocus]` line: the
 * simple class name of [focusOwner], or `none` when no view of the window holds the focus. The
 * Compose view itself is named `composeView` (its own class name is an implementation detail).
 */
fun focusOwnerName(focusOwner: Any?, composeView: Any?): String = when {
    focusOwner == null -> "none"
    focusOwner === composeView -> "composeView"
    else -> focusOwner.javaClass.simpleName
}

/**
 * Asks for the start focus up to [maxAttempts] times, sleeping [delayMillis] between the
 * attempts, and returns true as soon as [focus] reports success.
 *
 * [focus] must report the result of the request itself: `FocusRequester.requestFocus()` of
 * compose-ui 1.13 returns Boolean and does **not** throw while its node is not attached —
 * it prints `FocusRequester is not initialized` to stdout and returns false. "No exception"
 * is therefore no success: with `runCatching { … }.isSuccess` the start focus of report 79
 * stopped after its very first attempt (report 80, D2, scenarios 1 and 3), so the caller
 * passes `runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)`.
 * [shouldRetry] is checked before every attempt: the loop stops as soon as the window is no
 * longer focused or the user has navigated away from the start position.
 */
suspend fun retryFocus(
    maxAttempts: Int = HomeStartFocusAttempts,
    delayMillis: Long = HomeStartFocusRetryMillis,
    shouldRetry: () -> Boolean = { true },
    focus: () -> Boolean,
): Boolean {
    if (maxAttempts <= 0) return false
    repeat(maxAttempts) { attempt ->
        if (!shouldRetry()) return false
        if (focus()) return true
        if (attempt < maxAttempts - 1) delay(delayMillis)
    }
    return false
}

/**
 * Watchdog of the start focus: probes [focus] every [stepMillis] for up to [watchdogMillis]
 * and returns the number of probes made. It never decides on its own that the focus has
 * arrived — it stops when [shouldProbe] says the request is no longer wanted, which is the
 * case once something of the screen holds the focus (the watchdog's own successful request
 * or the user), once the window lost its focus, or when the window of [watchdogMillis] has
 * expired. [shouldProbe] gets the time since the watchdog started, ms.
 */
suspend fun watchStartFocus(
    watchdogMillis: Long = HomeStartFocusWatchdogMillis,
    stepMillis: Long = HomeStartFocusWatchdogStepMillis,
    shouldProbe: (elapsedMillis: Long) -> Boolean,
    focus: () -> Boolean,
): Int {
    if (watchdogMillis < 0L || stepMillis <= 0L) return 0
    var elapsed = 0L
    var probes = 0
    while (elapsed <= watchdogMillis) {
        if (!shouldProbe(elapsed)) return probes
        probes++
        focus()
        if (elapsed + stepMillis > watchdogMillis) return probes
        delay(stepMillis)
        elapsed += stepMillis
    }
    return probes
}

/** Attempts of the start focus of the FAB of the main screen, report 82, Н4. */
const val FabStartFocusAttempts = 20

/** Pause between two FAB start-focus attempts, ms. */
const val FabStartFocusRetryMillis = 100L

/** Attempts of the drawer focus request when the drawer opens. */
const val DrawerStartFocusAttempts = 20

/** Pause between two drawer focus attempts, ms. */
const val DrawerStartFocusRetryMillis = 100L

/**
 * Focus boundary of one entry of the open drawer: which D-pad directions the focus search must
 * not leave the list in. Report 82, Н2: the fifth `dpad_down` of the open drawer left no item
 * focused at all, and `dpad_up`/`dpad_center` did not bring the focus back.
 */
data class DrawerFocusBoundary(val cancelUp: Boolean, val cancelDown: Boolean)

/**
 * Pure boundary of the entry [index] of [itemCount] focusable drawer entries: the list stops
 * upwards on its first entry and downwards on its last one.
 */
fun drawerItemBoundary(index: Int, itemCount: Int): DrawerFocusBoundary = DrawerFocusBoundary(
    cancelUp = index == 0,
    cancelDown = index == itemCount - 1,
)

/**
 * Pure decision: the drawer asks for the focus of its first item only while it is open and
 * nothing in it holds the focus yet. A user who already walks through the items with the
 * D-pad keeps his position (report 80, D4).
 */
fun shouldRequestDrawerFocus(isOpen: Boolean, hasAnyFocus: Boolean): Boolean =
    isOpen && !hasAnyFocus

/**
 * Pure decision: the FAB gets the focus back only when the drawer has just closed. At the
 * first composition the drawer is closed as well, and there the FAB asks for the start
 * focus itself (report 80, D4: the drawer sheet is in the composition from the start).
 */
fun shouldReturnFocusAfterDrawerClose(wasOpen: Boolean, isOpen: Boolean): Boolean =
    wasOpen && !isOpen

object HomeGate {
    /** Whether the start screen is enabled (MMKV, off by default). */
    fun isHomeScreenEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_HOME_SCREEN_ENABLED, false)
}

/**
 * Reads the stored SmartPool profiles for the start screen: every guid of
 * [MmkvManager.decodeAllServerList] (the default list, every group and every
 * subscription, de-duplicated), then their configs. Called off the composition
 * (from the activity on resume), never on every recomposition.
 */
fun loadSmartPoolProfiles(): List<StoredProfile> {
    val seen = HashSet<String>()
    return MmkvManager.decodeAllServerList()
        .filter { seen.add(it) }
        .mapNotNull { guid ->
            MmkvManager.decodeServerConfig(guid)?.let { StoredProfile(guid, it) }
        }
}
