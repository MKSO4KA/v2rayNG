package com.v2ray.ang.ui.compose

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Two-step BACK policy of the main screen (T11-6, owner decision Q-1):
 * overlay -> drawer -> focus the triangle -> minimize the task.
 */
class DpadBackPolicyTest {

    @Test
    fun `open dialog or search closes the overlay first`() {
        assertEquals(
            BackAction.CloseOverlay,
            resolveBack(BackContext(hasOverlay = true, isDrawerOpen = false, isFocusOnToggle = true))
        )
    }

    @Test
    fun `overlay wins over an open drawer and over a lost focus`() {
        assertEquals(
            BackAction.CloseOverlay,
            resolveBack(BackContext(hasOverlay = true, isDrawerOpen = true, isFocusOnToggle = false))
        )
    }

    @Test
    fun `open drawer closes the drawer`() {
        assertEquals(
            BackAction.CloseDrawer,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = true, isFocusOnToggle = true))
        )
    }

    @Test
    fun `drawer wins over focus that sits on a drawer item`() {
        assertEquals(
            BackAction.CloseDrawer,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = true, isFocusOnToggle = false))
        )
    }

    @Test
    fun `focus away from the triangle returns focus to it`() {
        assertEquals(
            BackAction.FocusToggle,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = false, isFocusOnToggle = false))
        )
    }

    @Test
    fun `root with focus on the triangle minimizes the task`() {
        assertEquals(
            BackAction.MoveTaskToBack,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = false, isFocusOnToggle = true))
        )
    }

    @Test
    fun `default context is the root with focus on the triangle`() {
        assertEquals(BackContext(), BackContext(hasOverlay = false, isDrawerOpen = false, isFocusOnToggle = true))
        assertEquals(BackAction.MoveTaskToBack, resolveBack(BackContext()))
    }

    @Test
    fun `two presses walk from overlay to minimized task`() {
        // 1st BACK: close the drawer, focus is on a drawer item
        assertEquals(
            BackAction.CloseDrawer,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = true, isFocusOnToggle = false))
        )
        // 2nd BACK: drawer is closed, focus has not returned yet -> back to the triangle
        assertEquals(
            BackAction.FocusToggle,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = false, isFocusOnToggle = false))
        )
        // 3rd BACK: on the triangle -> minimize
        assertEquals(
            BackAction.MoveTaskToBack,
            resolveBack(BackContext(hasOverlay = false, isDrawerOpen = false, isFocusOnToggle = true))
        )
    }

    @Test
    fun `start screen minimizes on the first back even with focus off the triangle`() {
        // A remote has no HOME key: on HomeScreen BACK is the only way out and the focus
        // may sit on a pool row or on one of the two buttons.
        assertEquals(
            BackAction.MoveTaskToBack,
            resolveBack(
                BackContext(
                    hasOverlay = false,
                    isDrawerOpen = false,
                    isFocusOnToggle = false,
                    isHomeScreen = true,
                )
            )
        )
    }

    @Test
    fun `start screen minimizes on the first back with focus on the triangle`() {
        assertEquals(
            BackAction.MoveTaskToBack,
            resolveBack(
                BackContext(
                    hasOverlay = false,
                    isDrawerOpen = false,
                    isFocusOnToggle = true,
                    isHomeScreen = true,
                )
            )
        )
    }

    @Test
    fun `start screen closes an overlay before minimizing`() {
        assertEquals(
            BackAction.CloseOverlay,
            resolveBack(
                BackContext(
                    hasOverlay = true,
                    isDrawerOpen = false,
                    isFocusOnToggle = false,
                    isHomeScreen = true,
                )
            )
        )
    }

    @Test
    fun `the regular main screen keeps its two step policy`() {
        // isHomeScreen = false is the default and must not change the main screen policy.
        assertEquals(
            BackAction.FocusToggle,
            resolveBack(BackContext(isFocusOnToggle = false))
        )
        assertEquals(
            BackAction.MoveTaskToBack,
            resolveBack(BackContext(isFocusOnToggle = true))
        )
        assertEquals(false, BackContext().isHomeScreen)
    }
}
