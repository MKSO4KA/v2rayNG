package com.v2ray.ang.ui.main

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
 * Start screen for the remote control (T11-8): one big animated triangle that
 * switches the VPN, and the SmartPool selector below it.
 *
 * Touch and mouse work exactly as well: the triangle and the rows are ordinary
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
    val triangleFocusRequester = remember { FocusRequester() }
    val options = remember(profiles) { smartPoolOptions(profiles) }

    SideEffect {
        dpadBack.hasOverlay = false
        dpadBack.isDrawerOpen = false
        // BACK on this screen minimizes the task on the first press (no HOME key on a remote).
        dpadBack.isHomeScreen = true
        dpadBack.onFocusToggle = { runCatching { triangleFocusRequester.requestFocus() } }
    }

    LaunchedEffect(Unit) {
        runCatching { triangleFocusRequester.requestFocus() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HomeTriangle(
                isRunning = isRunning,
                isDarkTheme = isDarkTheme,
                modifier = Modifier
                    .focusRequester(triangleFocusRequester)
                    .onFocusChanged { dpadBack.isFocusOnToggle = it.isFocused },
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
            ) {
                Text(stringResource(R.string.home_open_app))
            }
            OutlinedButton(
                onClick = onMinimize,
                modifier = Modifier
                    .fillMaxWidth()
                    .dpadFocusRing()
            ) {
                Text(stringResource(R.string.home_minimize))
            }
        }
    }
}

@Composable
private fun HomeTriangle(
    isRunning: Boolean,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "home-triangle")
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
    val triangleColor = if (isRunning) colorFabActive
    else if (isDarkTheme) colorFabInactiveDark
    else colorFabInactiveLight
    val accent = MaterialTheme.colorScheme.secondary
    val surfaceColor = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier
            .size(220.dp)
            .dpadToggleKey(onToggle = onClick)
            .dpadFocusable(
                shape = CircleShape,
                color = accent,
                background = surfaceColor,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(200.dp)
                .scale(if (isRunning) pulse else 1f)
        ) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            if (isRunning) {
                drawCircle(
                    color = accent.copy(alpha = glow),
                    radius = radius * 0.96f,
                    style = Stroke(width = radius * 0.06f)
                )
            }
            drawCircle(
                color = accent.copy(alpha = 0.18f),
                radius = radius * 0.82f
            )
            val path = Path().apply {
                moveTo(size.width * 0.34f, size.height * 0.24f)
                lineTo(size.width * 0.80f, size.height * 0.50f)
                lineTo(size.width * 0.34f, size.height * 0.76f)
                close()
            }
            drawPath(path, color = triangleColor)
            if (isRunning) {
                drawCircle(
                    color = accent,
                    radius = radius * 0.98f,
                    style = Stroke(width = radius * 0.03f)
                )
            }
        }
    }
}

@Composable
private fun HomePoolRow(
    remarks: String,
    selected: Boolean,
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
            .padding(horizontal = 12.dp, vertical = 12.dp)
    )
}
