package com.v2ray.ang.ui.main

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
}
