package com.v2ray.ang.ui.main

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Start screen of the remote (T11): layout plan and start focus (report 77, defects D1 and D2
 * of report 76). Pure JVM: [homeLayout] and [retryFocus] do not touch Compose or Android.
 */
class HomeLayoutFocusTest {

    // --- D1: the two bottom buttons must stay inside the window -------------------------------

    @Test
    fun `phone sized window of report 76 keeps the full toggle and reserves the bottom`() {
        // Report 76: window 2400 px at density 2.0685 = 1160 dp, system bar 108 px = 52.2 dp,
        // and the platform reported a zero navigation-bar inset.
        val layout = homeLayout(availableHeight = 1160.dp, reportedBottomInset = 0.dp)
        assertEquals(220f, layout.toggleSize.value, 0.01f)
        assertEquals(HomeBottomSafeInset.value, layout.bottomInset.value, 0.01f)
        // The reserve alone covers the observed system bar plus at least 8 dp of air.
        assertTrue(layout.bottomInset.value >= 52.2f + 8f)
    }

    @Test
    fun `a reported navigation bar inset never shrinks the reserve`() {
        val reported = 52.dp
        val layout = homeLayout(availableHeight = 1160.dp, reportedBottomInset = reported)
        assertEquals(HomeBottomSafeInset.value, layout.bottomInset.value, 0.01f)
        assertTrue(layout.bottomInset.value >= reported.value)
    }

    @Test
    fun `a bigger reported inset wins over the reserve`() {
        val layout = homeLayout(availableHeight = 1160.dp, reportedBottomInset = 96.dp)
        assertEquals(96f, layout.bottomInset.value, 0.01f)
    }

    @Test
    fun `a short window shrinks the toggle instead of pushing the buttons out`() {
        val layout = homeLayout(availableHeight = 400.dp, reportedBottomInset = 0.dp)
        assertEquals(HomeToggleMinSize.value, layout.toggleSize.value, 0.01f)
        assertTrue(layout.toggleSize.value <= HomeToggleMaxSize.value)
        // 400 * 0.22 = 88 dp would be below the minimum: the clamp keeps the cloud/shield readable.
        assertTrue(layout.toggleSize.value >= 140f)
    }

    @Test
    fun `a medium window scales the toggle between the minimum and the maximum`() {
        val layout = homeLayout(availableHeight = 720.dp, reportedBottomInset = 48.dp)
        assertEquals(720f * HomeToggleHeightFraction, layout.toggleSize.value, 0.01f)
        assertTrue(layout.toggleSize.value in HomeToggleMinSize.value..HomeToggleMaxSize.value)
        assertEquals(HomeBottomSafeInset.value, layout.bottomInset.value, 0.01f)
    }

    @Test
    fun `the cloud or shield keeps its share of the toggle`() {
        // Before the fix the icon was a fixed 150 dp inside the 220 dp toggle.
        assertEquals(150f, HomeToggleMaxSize.value * HomeToggleIconFraction, 0.01f)
        assertTrue(HomeToggleIconFraction < 1f)
    }

    // --- D2: the start focus is asked for more than once --------------------------------------

    @Test
    fun `focus succeeds on the first attempt and asks no more`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 5, delayMillis = 10L) {
                calls++
                true
            }
        }
        assertTrue(ok)
        assertEquals(1, calls)
    }

    @Test
    fun `focus retries after a not initialized requester`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 5, delayMillis = 10L) {
                calls++
                calls >= 3
            }
        }
        assertTrue(ok)
        assertEquals(3, calls)
    }

    @Test
    fun `focus gives up after the last attempt`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 4, delayMillis = 10L) {
                calls++
                false
            }
        }
        assertFalse(ok)
        assertEquals(4, calls)
    }

    @Test
    fun `no attempts means no calls`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 0, delayMillis = 10L) {
                calls++
                true
            }
        }
        assertFalse(ok)
        assertEquals(0, calls)
    }

    @Test
    fun `the start focus keeps trying long enough for the first frames`() {
        assertTrue(HomeStartFocusAttempts >= 3)
        assertTrue(HomeStartFocusRetryMillis in 1L..200L)
        // Report 76 lost the focus on a single swallowed attempt: the retry window must span the first frames.
        val window = (HomeStartFocusAttempts - 1) * HomeStartFocusRetryMillis
        assertTrue(window >= 200L)
    }

    // --- D2 (report 78): the start focus follows the window focus, the user keeps his own ---------

    @Test
    fun `the start focus is asked for only with a focused window and nothing focused`() {
        // Report 78, D2: the request runs when the window is focused and no element has the focus.
        assertTrue(shouldRequestStartFocus(isWindowFocused = true, hasAnyFocus = false))
        // Return from minimize with a pool row still focused (scenario 5): the toggle is not taken back.
        assertFalse(shouldRequestStartFocus(isWindowFocused = true, hasAnyFocus = true))
        // Background: a request while the window has no focus is lost again when it comes back.
        assertFalse(shouldRequestStartFocus(isWindowFocused = false, hasAnyFocus = false))
        assertFalse(shouldRequestStartFocus(isWindowFocused = false, hasAnyFocus = true))
    }

    @Test
    fun `the retry window covers the slow first start after a fresh install`() {
        // Report 78, scenario 1: a fresh install -r gave its first frame later than the 250 ms of report 77.
        val window = (HomeStartFocusAttempts - 1) * HomeStartFocusRetryMillis
        assertTrue(window >= 2000L, "window=$window")
        assertTrue(window <= 6000L, "window=$window")
        assertTrue(HomeStartFocusAttempts >= 20, "attempts=$HomeStartFocusAttempts")
    }

    @Test
    fun `no attempt is made while the window is not focused`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 5, delayMillis = 10L, shouldRetry = { false }) {
                calls++
                true
            }
        }
        assertFalse(ok)
        assertEquals(0, calls)
    }

    @Test
    fun `the loop stops as soon as the user takes the focus himself`() {
        var calls = 0
        var hasAnyFocus = false
        val ok = runBlocking {
            // The user walks to a pool row with the D-pad while the loop is still trying.
            retryFocus(maxAttempts = 20, delayMillis = 10L, shouldRetry = { !hasAnyFocus }) {
                calls++
                if (calls == 2) hasAnyFocus = true
                false
            }
        }
        assertFalse(ok)
        assertEquals(2, calls)
    }

    @Test
    fun `the loop stops on the first success and leaves the rest of the window unused`() {
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 30, delayMillis = 100L, shouldRetry = { true }) {
                calls++
                calls == 4
            }
        }
        assertTrue(ok)
        assertEquals(4, calls)
    }

    @Test
    fun `the loop gives up when the window loses its focus in the middle`() {
        var calls = 0
        var windowFocused = true
        val ok = runBlocking {
            retryFocus(maxAttempts = 20, delayMillis = 10L, shouldRetry = { windowFocused }) {
                calls++
                if (calls == 3) windowFocused = false
                false
            }
        }
        assertFalse(ok)
        assertEquals(3, calls)
    }

    @Test
    fun `the defaults of retryFocus are the start focus window`() {
        // Called without arguments the loop still stops on the first success: no extra requests.
        var calls = 0
        val ok = runBlocking {
            retryFocus {
                calls++
                true
            }
        }
        assertTrue(ok)
        assertEquals(1, calls)
    }

    // --- D2 (report 80): the watchdog keeps the start focus alive until it really lands ------

    @Test
    fun `a request that returns false without throwing is not a success`() {
        // compose-ui 1.13: FocusRequester.requestFocus() returns false and prints a warning
        // while its node is not attached — it does not throw. Report 79 wrapped it into
        // runCatching{}.isSuccess and stopped after the very first attempt (report 80, D2,
        // scenarios 1 and 3); the loop reads the boolean result of the request instead.
        var calls = 0
        val ok = runBlocking {
            retryFocus(maxAttempts = 5, delayMillis = 1L) {
                calls++
                runCatching { false }.getOrDefault(false)
            }
        }
        assertFalse(ok)
        assertEquals(5, calls)
    }

    @Test
    fun `the watchdog stops as soon as the focus lands`() {
        var hasFocus = false
        var probes = 0
        val made = runBlocking {
            watchStartFocus(shouldProbe = { !hasFocus }) {
                probes++
                if (probes == 3) hasFocus = true
                probes >= 3
            }
        }
        assertEquals(3, made)
        assertEquals(3, probes)
    }

    @Test
    fun `the watchdog keeps probing a slow cold start until the window of the watchdog ends`() {
        assertTrue(HomeStartFocusWatchdogMillis >= 10_000L)
        assertTrue(HomeStartFocusWatchdogStepMillis in 50L..500L)
        // A fresh install -r attaches its first frame well after the 30 attempts / 2.9 s window
        // of report 79: the watchdog goes on until the focus lands or its own window expires.
        var hasFocus = false
        var probes = 0
        val lateProbe = HomeStartFocusAttempts + 10
        val made = runBlocking {
            watchStartFocus(watchdogMillis = 500L, stepMillis = 1L, shouldProbe = { !hasFocus }) {
                probes++
                if (probes == lateProbe) hasFocus = true
                probes >= lateProbe
            }
        }
        assertEquals(lateProbe, made)
        assertTrue(hasFocus)
    }

    @Test
    fun `the watchdog window is bounded`() {
        val probes = runBlocking {
            watchStartFocus(watchdogMillis = 100L, stepMillis = 10L, shouldProbe = { true }) { false }
        }
        assertEquals(11, probes)
    }

    @Test
    fun `the watchdog makes no probe while the user holds the focus or the window is not focused`() {
        var probes = 0
        val made = runBlocking {
            watchStartFocus(watchdogMillis = 100L, stepMillis = 10L, shouldProbe = { elapsed ->
                shouldProbeStartFocus(isWindowFocused = true, hasAnyFocus = true, elapsedMillis = elapsed)
            }) {
                probes++
                true
            }
        }
        assertEquals(0, made)
        assertEquals(0, probes)
    }

    @Test
    fun `a watchdog probe needs a focused window, no focus on the screen and a fresh window`() {
        assertTrue(shouldProbeStartFocus(true, false, 0L))
        assertTrue(shouldProbeStartFocus(true, false, HomeStartFocusWatchdogMillis))
        assertFalse(shouldProbeStartFocus(true, false, HomeStartFocusWatchdogMillis + 1))
        assertFalse(shouldProbeStartFocus(isWindowFocused = false, hasAnyFocus = false, elapsedMillis = 0L))
        assertFalse(shouldProbeStartFocus(isWindowFocused = true, hasAnyFocus = true, elapsedMillis = 0L))
    }

    @Test
    fun `the watchdog gives up at its window and reports every probe it made`() {
        var probes = 0
        val made = runBlocking {
            watchStartFocus(
                watchdogMillis = 50L,
                stepMillis = 10L,
                shouldProbe = { elapsed ->
                    shouldProbeStartFocus(isWindowFocused = true, hasAnyFocus = false, elapsedMillis = elapsed)
                },
            ) {
                probes++
                false
            }
        }
        assertEquals(6, made)
        assertEquals(6, probes)
    }

    // --- report 82, D2 scenario 3: the probe and its counters in the [HomeFocus] line ---------

    @Test
    fun `a probe stops on the accepted requester and asks no fallback`() {
        var moveEnter = 0
        var moveNext = 0
        val outcome = probeStartFocus(
            requestFocus = { true },
            moveEnter = { moveEnter++; true },
            moveNext = { moveNext++; true },
        )
        assertEquals(StartFocusOutcome.REQUESTER, outcome)
        assertEquals(0, moveEnter)
        assertEquals(0, moveNext)
    }

    @Test
    fun `a refused requester falls back to the focus manager and reports where it landed`() {
        assertEquals(
            StartFocusOutcome.MOVE_ENTER,
            probeStartFocus(requestFocus = { false }, moveEnter = { true }, moveNext = { true }),
        )
        assertEquals(
            StartFocusOutcome.MOVE_NEXT,
            probeStartFocus(requestFocus = { false }, moveEnter = { false }, moveNext = { true }),
        )
        assertEquals(
            StartFocusOutcome.NONE,
            probeStartFocus(requestFocus = { false }, moveEnter = { false }, moveNext = { false }),
        )
    }

    @Test
    fun `the counters of the watchdog tell a refused request from a probe that landed`() {
        val refused = StartFocusStats().plus(StartFocusOutcome.NONE).plus(StartFocusOutcome.NONE)
        assertEquals(2, refused.probes)
        assertEquals(0, refused.requestAccepted)
        assertEquals(0, refused.moveFallbacks)

        val fallback = StartFocusStats().plus(StartFocusOutcome.MOVE_NEXT)
        assertEquals(1, fallback.probes)
        assertEquals(0, fallback.requestAccepted)
        assertEquals(1, fallback.moveFallbacks)

        val accepted = StartFocusStats().plus(StartFocusOutcome.REQUESTER)
        assertEquals(1, accepted.requestAccepted)
        assertEquals(0, accepted.moveFallbacks)
    }

    @Test
    fun `the HomeFocus line names the counters, the focused items and both focus states`() {
        val line = startFocusLogLine(
            stats = StartFocusStats(probes = 81, requestAccepted = 0, moveFallbacks = 81),
            focused = listOf("toggle"),
            windowFocused = true,
            viewFocused = false,
            elapsedMillis = 20225L,
        )
        assertTrue(line.startsWith("[HomeFocus] start focus: "), line)
        assertTrue(line.contains("probes=81"), line)
        assertTrue(line.contains("requestAccepted=0"), line)
        assertTrue(line.contains("moveFallbacks=81"), line)
        assertTrue(line.contains("focused=[toggle]"), line)
        assertTrue(line.contains("windowFocused=true"), line)
        assertTrue(line.contains("viewFocused=false"), line)
        assertTrue(line.contains("20225 ms since the request started"), line)
    }

    @Test
    fun `the HomeFocus line of an empty focus map is readable and not a map key set`() {
        val line = startFocusLogLine(
            stats = StartFocusStats(),
            focused = emptyList(),
            windowFocused = true,
            viewFocused = true,
            elapsedMillis = 3L,
        )
        assertTrue(line.contains("focused=[]"), line)
        assertFalse(line.contains("SnapshotMapKeySet"), line)
        assertTrue(line.contains("probes=0"), line)
    }

    @Test
    fun `the FAB retry window of the main screen is short but not empty`() {
        assertTrue(FabStartFocusAttempts >= 5)
        assertTrue(FabStartFocusRetryMillis in 50L..500L)
        val window = (FabStartFocusAttempts - 1) * FabStartFocusRetryMillis
        assertTrue(window >= 500L, "window=$window")
    }

    @Test
    fun `the FAB start focus keeps asking while the requester answers false and stops on success`() {
        var attempts = 0
        val accepted = runBlocking {
            retryFocus(
                maxAttempts = FabStartFocusAttempts,
                delayMillis = 1L,
                shouldRetry = { true },
            ) {
                attempts++
                runCatching { attempts >= 3 }.getOrDefault(false)
            }
        }
        assertTrue(accepted)
        assertEquals(3, attempts)
    }

    @Test
    fun `the FAB start focus stops as soon as the triangle holds the focus`() {
        var attempts = 0
        var toggleFocused = false
        val accepted = runBlocking {
            retryFocus(
                maxAttempts = FabStartFocusAttempts,
                delayMillis = 1L,
                shouldRetry = { !toggleFocused },
            ) {
                attempts++
                if (attempts == 2) toggleFocused = true
                false
            }
        }
        assertFalse(accepted)
        assertEquals(2, attempts)
    }

    // --- report 86, D2-ост: the Android focus of the compose view -----------------------------

    @Test
    fun `the view focus is asked for only while the window is focused and the view lost it`() {
        assertTrue(shouldAskViewFocus(viewHasFocus = false, windowFocused = true))
        assertFalse(shouldAskViewFocus(viewHasFocus = true, windowFocused = true))
        assertFalse(shouldAskViewFocus(viewHasFocus = false, windowFocused = false))
        assertFalse(shouldAskViewFocus(viewHasFocus = true, windowFocused = false))
    }

    @Test
    fun `the counters of the watchdog count the requests of the Android view focus`() {
        val base = StartFocusStats()
        assertEquals(0, base.viewFocusAsks)
        val asked = base.plusViewFocusAsk().plusViewFocusAsk().plus(StartFocusOutcome.NONE)
        assertEquals(2, asked.viewFocusAsks)
        assertEquals(1, asked.probes)
        assertEquals(0, asked.requestAccepted)
    }

    @Test
    fun `the HomeFocus line names the view focus requests, the self focus and the focus owner`() {
        val line = startFocusLogLine(
            stats = StartFocusStats(probes = 3, requestAccepted = 1, viewFocusAsks = 3),
            focused = listOf("toggle"),
            windowFocused = true,
            viewFocused = true,
            elapsedMillis = 420L,
            viewSelfFocused = true,
            focusOwner = "composeView",
        )
        assertTrue(line.startsWith("[HomeFocus] start focus: "), line)
        assertTrue(line.contains("probes=3"), line)
        assertTrue(line.contains("requestAccepted=1"), line)
        assertTrue(line.contains("viewFocusAsks=3"), line)
        assertTrue(line.contains("windowFocused=true"), line)
        assertTrue(line.contains("viewFocused=true"), line)
        assertTrue(line.contains("viewSelfFocused=true"), line)
        assertTrue(line.contains("focusOwner=composeView"), line)
        assertTrue(line.contains("420 ms since the request started"), line)
    }

    @Test
    fun `a start focus that landed has its own ok line with the same fields`() {
        val line = startFocusOkLogLine(
            stats = StartFocusStats(probes = 1, requestAccepted = 1, viewFocusAsks = 1),
            focused = listOf("toggle"),
            windowFocused = true,
            viewFocused = true,
            elapsedMillis = 15L,
            viewSelfFocused = true,
            focusOwner = "composeView",
        )
        assertTrue(line.startsWith("[HomeFocus] start focus ok: "), line)
        assertTrue(line.contains("probes=1"), line)
        assertTrue(line.contains("requestAccepted=1"), line)
        assertTrue(line.contains("moveFallbacks=0"), line)
        assertTrue(line.contains("viewFocusAsks=1"), line)
        assertTrue(line.contains("focused=[toggle]"), line)
        assertTrue(line.contains("windowFocused=true"), line)
        assertTrue(line.contains("viewFocused=true"), line)
        assertTrue(line.contains("15 ms since the request started"), line)
        assertFalse(line.contains("SnapshotMapKeySet"), line)
    }

    @Test
    fun `the focus owner name tells the compose view from no owner and from a foreign view`() {
        val compose = Any()
        assertEquals("composeView", focusOwnerName(compose, compose))
        assertEquals("none", focusOwnerName(null, compose))
        assertEquals("Object", focusOwnerName(Any(), compose))
    }

    // --- D87-1: the [HomeFocus] ok line of a start focus that the window nudge raised ----------

    @Test
    fun `a start focus that has landed writes exactly one ok line per episode`() {
        // Report 87, D87-1: the effect that owns the line left before writing it whenever the
        // focus was already there (the nudge of MainActivity raised it), so the ok line never
        // reached /log. The episode writes its ok line once and then stays silent.
        assertEquals(
            StartFocusLogOutcome.OK,
            startFocusLogOutcome(listOf("toggle"), okLogged = false)
        )
        assertEquals(
            StartFocusLogOutcome.NONE,
            startFocusLogOutcome(listOf("toggle"), okLogged = true)
        )
    }

    @Test
    fun `an episode without focus keeps the failure line of report 82`() {
        assertEquals(
            StartFocusLogOutcome.FAILURE,
            startFocusLogOutcome(emptyList(), okLogged = false)
        )
        assertEquals(
            StartFocusLogOutcome.FAILURE,
            startFocusLogOutcome(emptyList(), okLogged = true)
        )
    }

    @Test
    fun `the ok line of an episode raised by the window nudge names every field of report 85`() {
        // The nudge raised the focus before the watchdog made a single probe: no probes, no
        // fallback, the focus sits on the toggle and the compose view holds the window focus.
        val line = startFocusOutcomeLogLine(
            outcome = StartFocusLogOutcome.OK,
            stats = StartFocusStats(),
            focused = listOf("toggle"),
            windowFocused = true,
            viewFocused = true,
            elapsedMillis = 0L,
            viewSelfFocused = false,
            focusOwner = "composeView",
        )
        assertTrue(line!!.startsWith("[HomeFocus] start focus ok: "), line)
        assertTrue(line.contains("probes=0"), line)
        assertTrue(line.contains("requestAccepted=0"), line)
        assertTrue(line.contains("moveFallbacks=0"), line)
        assertTrue(line.contains("viewFocusAsks=0"), line)
        assertTrue(line.contains("focused=[toggle]"), line)
        assertTrue(line.contains("windowFocused=true"), line)
        assertTrue(line.contains("viewFocused=true"), line)
        assertTrue(line.contains("viewSelfFocused=false"), line)
        assertTrue(line.contains("focusOwner=composeView"), line)
        assertTrue(line.contains("0 ms since the request started"), line)
    }

    @Test
    fun `an episode whose focus never landed writes the failure line and not the ok line`() {
        val line = startFocusOutcomeLogLine(
            outcome = StartFocusLogOutcome.FAILURE,
            stats = StartFocusStats(probes = 81, requestAccepted = 0),
            focused = emptyList(),
            windowFocused = true,
            viewFocused = false,
            elapsedMillis = 20_000L,
            viewSelfFocused = false,
            focusOwner = "none",
        )
        assertTrue(line!!.startsWith("[HomeFocus] start focus: "), line)
        assertFalse(line.contains("start focus ok"), line)
        assertTrue(line.contains("probes=81"), line)
        assertTrue(line.contains("focused=[]"), line)
        assertTrue(line.contains("viewFocused=false"), line)
        assertTrue(line.contains("focusOwner=none"), line)
    }

    @Test
    fun `an episode that already wrote its ok line gets no second line`() {
        assertNull(
            startFocusOutcomeLogLine(
                outcome = StartFocusLogOutcome.NONE,
                stats = StartFocusStats(),
                focused = listOf("toggle"),
                windowFocused = true,
                viewFocused = true,
                elapsedMillis = 0L,
            )
        )
    }
}
