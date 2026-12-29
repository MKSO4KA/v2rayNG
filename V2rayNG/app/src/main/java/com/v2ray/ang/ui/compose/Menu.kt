package com.v2ray.ang.ui.compose

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay

/**
 * Dropdown menu items. [firstItemFocusRequester] puts the D-pad focus on the
 * first entry: a popup window is a separate window, so the focus is requested
 * after it has been attached (short delay), never read from the menu state.
 */
@Composable
fun <T> AppDropdownMenuItems(
    items: List<T>,
    labelRes: (T) -> Int,
    onSelected: (T) -> Unit,
    firstItemFocusRequester: FocusRequester? = null,
) {
    LaunchedEffect(firstItemFocusRequester) {
        if (firstItemFocusRequester != null) {
            delay(100)
            runCatching { firstItemFocusRequester.requestFocus() }
        }
    }
    items.forEachIndexed { index, item ->
        DropdownMenuItem(
            text = { Text(stringResource(labelRes(item))) },
            onClick = { onSelected(item) },
            modifier = if (index == 0 && firstItemFocusRequester != null) {
                Modifier
                    .focusRequester(firstItemFocusRequester)
                    .dpadFocusRing()
            } else {
                Modifier
            }
        )
    }
}
