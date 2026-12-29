package com.v2ray.ang.ui.compose

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * D-pad / remote control primitives (T11).
 *
 * Only the standard Compose focus and key APIs are used: no leanback, no XML
 * layouts, no new dependencies. Touch, mouse and keyboard behaviour of the
 * elements stays exactly as before — [dpadFocusable] keeps `clickable`
 * semantics and only adds the focus ring.
 */

/** What a remote / keyboard key means for our UI. */
enum class DpadIntent { Toggle, Up, Down, Left, Right, Ok, Back, None }

/**
 * Pure mapping of an Android key code to a [DpadIntent].
 *
 * [isToggleSurface] is true when the focused element is the VPN toggle
 * ("triangle") and OK means "toggle the service". Without it OK stays a plain
 * [DpadIntent.Ok].
 */
fun dpadKeyToIntent(keyCode: Int?, isToggleSurface: Boolean = false): DpadIntent = when (keyCode) {
    KeyEvent.KEYCODE_DPAD_UP -> DpadIntent.Up
    KeyEvent.KEYCODE_DPAD_DOWN -> DpadIntent.Down
    KeyEvent.KEYCODE_DPAD_LEFT -> DpadIntent.Left
    KeyEvent.KEYCODE_DPAD_RIGHT -> DpadIntent.Right
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
        if (isToggleSurface) DpadIntent.Toggle else DpadIntent.Ok
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B -> DpadIntent.Back
    else -> DpadIntent.None
}

/** Width of the focus ring drawn around a focused (D-pad) element. */
val DpadFocusBorderWidth: Dp = 2.dp

val DpadFocusShape: Shape = RoundedCornerShape(8.dp)

@Composable
private fun dpadFocusColor(): Color = MaterialTheme.colorScheme.secondary

/**
 * Adds a focus ring to an element that is already focusable on its own
 * (`IconButton`, `Tab`, `NavigationDrawerItem`, `Modifier.clickable`, ...).
 * Does not change click or touch behaviour.
 */
@Composable
fun Modifier.dpadFocusRing(
    shape: Shape = DpadFocusShape,
    color: Color = dpadFocusColor(),
    width: Dp = DpadFocusBorderWidth,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .border(width = width, color = if (focused) color else Color.Transparent, shape = shape)
        .onFocusChanged { focused = it.isFocused }
}

/**
 * Focusable + clickable element with a visible focus ring: one activation
 * behaviour for touch, mouse, Enter and D-pad center.
 */
@Composable
fun Modifier.dpadFocusable(
    enabled: Boolean = true,
    shape: Shape = DpadFocusShape,
    color: Color = dpadFocusColor(),
    background: Color = Color.Transparent,
    role: Role? = null,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .border(width = DpadFocusBorderWidth, color = if (focused) color else Color.Transparent, shape = shape)
        .background(color = background, shape = shape)
        .onFocusChanged { focused = it.isFocused }
        .clickable(
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
}

/**
 * Activates [onActivate] exactly once per D-pad center / Enter press and
 * consumes the key so the element's own `clickable` does not fire twice.
 * Applied to an already focusable element (`Modifier.dpadActivateKey(...)`)
 * or used through [Modifier.dpadToggleKey].
 */
fun Modifier.dpadActivateKey(enabled: Boolean = true, onActivate: () -> Unit): Modifier =
    this.onPreviewKeyEvent { event ->
        if (!enabled) return@onPreviewKeyEvent false
        val intent = dpadKeyToIntent(event.nativeKeyEvent?.keyCode)
        if (intent != DpadIntent.Ok && intent != DpadIntent.Toggle) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) onActivate()
        true
    }

/** [dpadActivateKey] for the VPN toggle: OK means "toggle the service". */
fun Modifier.dpadToggleKey(enabled: Boolean = true, onToggle: () -> Unit): Modifier =
    this.onPreviewKeyEvent { event ->
        if (!enabled) return@onPreviewKeyEvent false
        val intent = dpadKeyToIntent(event.nativeKeyEvent?.keyCode, isToggleSurface = true)
        if (intent != DpadIntent.Toggle) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) onToggle()
        true
    }

/**
 * A [FocusRequester] that asks for focus once when [key] changes (and after
 * [delayMillis] for elements of a popup window). `requestFocus` may throw when
 * the node is not attached yet — that is expected on the first frame and is
 * swallowed on purpose.
 */
@Composable
fun rememberDpadFocusRequester(key: Any? = Unit, delayMillis: Long = 0L): FocusRequester {
    val requester = remember(key) { FocusRequester() }
    LaunchedEffect(key) {
        if (delayMillis > 0L) delay(delayMillis)
        runCatching { requester.requestFocus() }
    }
    return requester
}

/** Attaches a [FocusRequester] and asks for focus when [requestFocusOnAppear]. */
fun Modifier.dpadFocusRequester(requester: FocusRequester): Modifier =
    this.focusRequester(requester)

/** Marks a visual container as not focusable while keeping its tap action. */
fun Modifier.dpadNotFocusable(): Modifier = this.focusProperties { canFocus = false }
