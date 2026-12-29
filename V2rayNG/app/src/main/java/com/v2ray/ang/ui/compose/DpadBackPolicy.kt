package com.v2ray.ang.ui.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * State of the main screen that decides what a BACK press from a remote (or
 * KEYCODE_BUTTON_B on a gamepad) must do.
 *
 * Pure data: the policy below stays testable on the JVM, while the Compose
 * side ([DpadBackController]) owns the actual callbacks.
 */
data class BackContext(
    /** A dialog, the search field or another overlay of our own is open. */
    val hasOverlay: Boolean = false,
    /** The navigation drawer is open (or animating open). */
    val isDrawerOpen: Boolean = false,
    /** Keyboard/D-pad focus currently sits on the VPN toggle ("triangle"). */
    val isFocusOnToggle: Boolean = true,
    /**
     * The start screen ([com.v2ray.ang.ui.main.HomeScreen]) is shown. It has no drawer
     * and no two-step policy: with nothing to close, BACK minimizes the task right away,
     * wherever the focus sits (a remote has no HOME key, so BACK is the only way out).
     */
    val isHomeScreen: Boolean = false,
    /**
     * The main screen was opened from the start screen ("Open app" button): the start
     * screen is its parent (TV build, or the start-screen flag is on in the regular
     * build). At the root of the main screen BACK then returns to the start screen
     * instead of minimizing the task (T11, defect D1).
     */
    val canReturnHome: Boolean = false,
)

enum class BackAction {
    /** Close the dialog/search/menu first. */
    CloseOverlay,

    /** Close the navigation drawer. */
    CloseDrawer,

    /** Bring focus back to the VPN toggle. */
    FocusToggle,

    /** Nothing left to close: leave the screen (`moveTaskToBack(false)`). */
    MoveTaskToBack,

    /** Back to the start screen ("Open app" was used to get here). */
    ReturnHome,
}

/**
 * Two-step BACK policy of the main screen (owner decision Q-1):
 * overlay -> drawer -> focus the triangle -> minimize the task.
 *
 * On the start screen (T11-б) the policy is one step: overlay -> minimize the task.
 * On the main screen that was opened from the start screen ([BackContext.canReturnHome])
 * the root step returns to the start screen, and a BACK on the start screen minimizes
 * the task on the first press.
 */
fun resolveBack(context: BackContext): BackAction = when {
    context.hasOverlay -> BackAction.CloseOverlay
    context.isDrawerOpen -> BackAction.CloseDrawer
    context.isHomeScreen -> BackAction.MoveTaskToBack
    !context.isFocusOnToggle -> BackAction.FocusToggle
    context.canReturnHome -> BackAction.ReturnHome
    else -> BackAction.MoveTaskToBack
}

/**
 * Compose-side holder of the [BackContext] and of the callbacks that execute a
 * [BackAction]. It is the single place BACK (remote, keyboard) and
 * `KEYCODE_BUTTON_B` go through, so both behave the same way.
 */
class DpadBackController {

    var hasOverlay by mutableStateOf(false)
    var isDrawerOpen by mutableStateOf(false)
    var isFocusOnToggle by mutableStateOf(true)
    var isHomeScreen by mutableStateOf(false)
    var canReturnHome by mutableStateOf(false)

    var onCloseOverlay: (() -> Unit)? = null
    var onCloseDrawer: (() -> Unit)? = null
    var onFocusToggle: (() -> Unit)? = null
    var onMoveTaskToBack: (() -> Unit)? = null
    var onReturnHome: (() -> Unit)? = null

    fun context(): BackContext = BackContext(
        hasOverlay = hasOverlay,
        isDrawerOpen = isDrawerOpen,
        isFocusOnToggle = isFocusOnToggle,
        isHomeScreen = isHomeScreen,
        canReturnHome = canReturnHome,
    )

    /** Resolves and performs the BACK action. Returns what was chosen. */
    fun handleBack(): BackAction {
        val action = resolveBack(context())
        when (action) {
            BackAction.CloseOverlay -> onCloseOverlay?.invoke()
            BackAction.CloseDrawer -> onCloseDrawer?.invoke()
            BackAction.FocusToggle -> onFocusToggle?.invoke()
            BackAction.MoveTaskToBack -> onMoveTaskToBack?.invoke()
            BackAction.ReturnHome -> onReturnHome?.invoke()
        }
        return action
    }
}
