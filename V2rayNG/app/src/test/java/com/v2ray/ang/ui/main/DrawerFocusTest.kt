package com.v2ray.ang.ui.main

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Drawer of the main screen (T11, report 80, defect D4): the remote gets the focus of the
 * first drawer item when the drawer opens, the user keeps his own focus while he walks
 * through the items, and the FAB gets the focus back when the drawer closes.
 *
 * Pure JVM: the decisions and the retry loop do not touch Compose or Android.
 */
class DrawerFocusTest {

    @Test
    fun `the drawer asks for the focus of its first item only while it is open`() {
        assertTrue(shouldRequestDrawerFocus(isOpen = true, hasAnyFocus = false))
        // The sheet is in the composition from the start while the drawer is closed: no request.
        assertFalse(shouldRequestDrawerFocus(isOpen = false, hasAnyFocus = false))
        // The user already walks through the items with the D-pad: his focus is not taken back.
        assertFalse(shouldRequestDrawerFocus(isOpen = true, hasAnyFocus = true))
        assertFalse(shouldRequestDrawerFocus(isOpen = false, hasAnyFocus = true))
    }

    @Test
    fun `the drawer focus request stops on the first accepted request`() {
        var attempts = 0
        val accepted = runBlocking {
            retryFocus(
                maxAttempts = DrawerStartFocusAttempts,
                delayMillis = 1L,
                shouldRetry = { shouldRequestDrawerFocus(isOpen = true, hasAnyFocus = false) },
            ) {
                attempts++
                runCatching { attempts >= 3 }.getOrDefault(false)
            }
        }
        assertTrue(accepted)
        assertEquals(3, attempts)
    }

    @Test
    fun `a request that returns false without throwing keeps the drawer retrying`() {
        // compose-ui 1.13: FocusRequester.requestFocus() returns false instead of throwing while
        // its node is not attached — "no exception" is not a success (report 80, D4).
        var attempts = 0
        val accepted = runBlocking {
            retryFocus(maxAttempts = 5, delayMillis = 1L) {
                attempts++
                runCatching { false }.getOrDefault(false)
            }
        }
        assertFalse(accepted)
        assertEquals(5, attempts)
    }

    @Test
    fun `the drawer focus request stops when the drawer closes`() {
        var attempts = 0
        var isOpen = true
        val accepted = runBlocking {
            retryFocus(maxAttempts = 20, delayMillis = 1L, shouldRetry = {
                shouldRequestDrawerFocus(isOpen = isOpen, hasAnyFocus = false)
            }) {
                attempts++
                if (attempts == 2) isOpen = false
                false
            }
        }
        assertFalse(accepted)
        assertEquals(2, attempts)
    }

    @Test
    fun `the drawer focus request stops as soon as the user takes the focus himself`() {
        var attempts = 0
        var hasAnyFocus = false
        val accepted = runBlocking {
            retryFocus(maxAttempts = 20, delayMillis = 1L, shouldRetry = {
                shouldRequestDrawerFocus(isOpen = true, hasAnyFocus = hasAnyFocus)
            }) {
                attempts++
                if (attempts == 1) hasAnyFocus = true
                false
            }
        }
        assertFalse(accepted)
        assertEquals(1, attempts)
    }

    @Test
    fun `the retry window of the drawer focus is short but not empty`() {
        assertTrue(DrawerStartFocusAttempts >= 5)
        assertTrue(DrawerStartFocusRetryMillis in 50L..500L)
        val window = (DrawerStartFocusAttempts - 1) * DrawerStartFocusRetryMillis
        assertTrue(window >= 500L, "window=$window")
    }

    @Test
    fun `the FAB gets the focus back only after the drawer has closed`() {
        // First composition: the drawer is closed and the FAB asks for the start focus itself.
        assertFalse(shouldReturnFocusAfterDrawerClose(wasOpen = false, isOpen = false))
        assertFalse(shouldReturnFocusAfterDrawerClose(wasOpen = false, isOpen = true))
        assertFalse(shouldReturnFocusAfterDrawerClose(wasOpen = true, isOpen = true))
        assertTrue(shouldReturnFocusAfterDrawerClose(wasOpen = true, isOpen = false))
    }

    // --- report 82, Н2: the focus does not walk out of the open drawer -----------------------

    @Test
    fun `the focus search of the drawer is cancelled on both ends of the list`() {
        val count = 5
        // Upwards the list stops on its first entry, downwards on its last one.
        assertEquals(DrawerFocusBoundary(cancelUp = true, cancelDown = false), drawerItemBoundary(0, count))
        assertEquals(DrawerFocusBoundary(cancelUp = false, cancelDown = false), drawerItemBoundary(1, count))
        assertEquals(DrawerFocusBoundary(cancelUp = false, cancelDown = false), drawerItemBoundary(3, count))
        assertEquals(DrawerFocusBoundary(cancelUp = false, cancelDown = true), drawerItemBoundary(4, count))
    }

    @Test
    fun `a single entry drawer cancels the focus search in both directions`() {
        assertEquals(
            DrawerFocusBoundary(cancelUp = true, cancelDown = true),
            drawerItemBoundary(index = 0, itemCount = 1),
        )
    }

    @Test
    fun `the drawer entries of the main screen keep their own boundary`() {
        // Four destinations of the navigation list plus the nearby entry (report 82, D4):
        // the boundary of the middle entries cancels nothing, so the D-pad walks freely.
        val count = 5
        (1 until count - 1).forEach { index ->
            assertEquals(
                DrawerFocusBoundary(cancelUp = false, cancelDown = false),
                drawerItemBoundary(index, count),
                "index=$index",
            )
        }
    }

    // --- report 84: the entry back to the start screen is the last one of the drawer ------

    @Test
    fun `the start screen entry closes the downward end of the drawer`() {
        // 4 destinations + nearby + the start screen entry (report 84): the new last entry
        // carries the downward boundary, the nearby entry before it no longer does, and the
        // first entry still carries the upward one — the first focus stays on "Groups".
        val count = 6
        assertEquals(DrawerFocusBoundary(cancelUp = true, cancelDown = false), drawerItemBoundary(0, count))
        assertEquals(DrawerFocusBoundary(cancelUp = false, cancelDown = false), drawerItemBoundary(4, count))
        assertEquals(DrawerFocusBoundary(cancelUp = false, cancelDown = true), drawerItemBoundary(5, count))
    }
}
