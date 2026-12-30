package com.v2ray.ang.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.smartpool.SmartPoolConstants
import com.v2ray.ang.ui.compose.AppDivider
import com.v2ray.ang.ui.compose.LocalDarkTheme
import com.v2ray.ang.ui.compose.dpadFocusRing
import com.v2ray.ang.ui.compose.verticalScrollbar
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

enum class MainDestination(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Subscriptions(R.drawable.ic_subscriptions_24dp, R.string.title_sub_setting),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
    Promotion(R.drawable.ic_promotion_24dp, R.string.title_pref_promotion),
    About(R.drawable.ic_about_24dp, R.string.title_about)
}

private val primaryDrawerItems = listOf(
    MainDestination.Subscriptions,
    MainDestination.Settings
)

private val drawerItems = primaryDrawerItems + listOf(
    MainDestination.Promotion,
    MainDestination.About
)


@Composable
fun MainDrawerContent(
    drawerState: DrawerState,
    onNavigate: (MainDestination) -> Unit,
    onOpenNearby: () -> Unit = {},
    showHomeReturn: Boolean = false,
    onReturnHome: () -> Unit = {},
) {
    val drawerScrollState = rememberScrollState()
    val firstItemFocusRequester = remember { FocusRequester() }
    // While the drawer is closed its items must not be focusable: they stay in the composition
    // (`ModalDrawerSheet` is always composed) and a D-pad walk over the screen behind the closed
    // drawer would otherwise stop on an item nobody sees (report 81, §6).
    val drawerOpen = drawerState.targetValue == DrawerValue.Open
    // The last focusable entry of the drawer — the nearby entry, or the start-screen entry
    // when it is offered (report 84) — is where the focus search must not leave the list
    // downwards; upwards it stops on the first item (report 82, Н2).
    val drawerEntryCount = drawerItems.size + 1 + if (showHomeReturn) 1 else 0
    // Which items of the drawer hold the focus right now, by id. The focus request of the
    // first item stops as soon as the user walks through the items with the D-pad.
    val focusedItems = remember { mutableStateMapOf<String, Boolean>() }
    val onItemFocusChanged: (String, Boolean) -> Unit = { id, focused ->
        if (focused) focusedItems[id] = true else focusedItems.remove(id)
    }

    // The remote enters the drawer on its first item WHEN THE DRAWER OPENS (report 80, D4).
    // The sheet is in the composition from the start while the drawer is closed, so the
    // one-shot request of the first composition fired once at startup, found no attached node
    // (FocusRequester.requestFocus() returns false instead of throwing: see HomeGate.kt) and
    // left the start focus to the FAB — the opened drawer never got a focus at all.
    LaunchedEffect(Unit) {
        snapshotFlow { drawerState.targetValue == DrawerValue.Open }
            .distinctUntilChanged()
            .collectLatest { open ->
                if (!open) return@collectLatest
                val startedAt = System.currentTimeMillis()
                val accepted = retryFocus(
                    maxAttempts = DrawerStartFocusAttempts,
                    delayMillis = DrawerStartFocusRetryMillis,
                    shouldRetry = {
                        shouldRequestDrawerFocus(
                            isOpen = drawerState.targetValue == DrawerValue.Open,
                            hasAnyFocus = focusedItems.isNotEmpty(),
                        )
                    },
                ) {
                    runCatching { firstItemFocusRequester.requestFocus(FocusDirection.Enter) }
                        .getOrDefault(false)
                }
                LogUtil.i(
                    SmartPoolConstants.TAG,
                    "[DrawerFocus] drawer opened: focus accepted=$accepted, " +
                        // The names of the items, not the key set of the snapshot map: its
                        // toString() printed `SnapshotMapKeySet@d206c43` (report 82, Н3).
                        "focused=${focusedItems.keys.toList()}, " +
                        "${System.currentTimeMillis() - startedAt} ms"
                )
            }
    }

    ModalDrawerSheet(
        drawerState = drawerState,
        modifier = Modifier.fillMaxWidth(0.75f),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(drawerScrollState)
                .verticalScrollbar(drawerScrollState)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val isDarkTheme = LocalDarkTheme.current
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.size(120.dp),
                        colorFilter = if (isDarkTheme) {
                            ColorFilter.tint(Color.White, BlendMode.SrcIn)
                        } else {
                            null
                        }
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            drawerItems.forEachIndexed { index, item ->
                if (index == primaryDrawerItems.size) AppDivider()
                val boundary = drawerItemBoundary(index, drawerEntryCount)
                NavigationDrawerItem(
                    label = { Text(stringResource(item.labelRes)) },
                    selected = false,
                    onClick = { onNavigate(item) },
                    icon = { Icon(painterResource(item.iconRes), contentDescription = null) },
                    modifier = Modifier
                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                        .focusProperties {
                            canFocus = drawerOpen
                            if (boundary.cancelUp) up = FocusRequester.Cancel
                            if (boundary.cancelDown) down = FocusRequester.Cancel
                        }
                        .then(
                            if (index == 0) Modifier.focusRequester(firstItemFocusRequester)
                            else Modifier
                        )
                        .onFocusChanged { onItemFocusChanged(item.name, it.isFocused) }
                        .dpadFocusRing()
                )
            }
            // Nearby has no popup window here: reachable from the remote without the "+" menu.
            val nearbyBoundary = drawerItemBoundary(drawerItems.size, drawerEntryCount)
            NavigationDrawerItem(
                label = { Text(stringResource(R.string.title_nearby_share)) },
                selected = false,
                onClick = onOpenNearby,
                icon = { Icon(painterResource(R.drawable.ic_share_24dp), contentDescription = null) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .focusProperties {
                        canFocus = drawerOpen
                        if (nearbyBoundary.cancelUp) up = FocusRequester.Cancel
                        if (nearbyBoundary.cancelDown) down = FocusRequester.Cancel
                    }
                    .onFocusChanged { onItemFocusChanged("nearby", it.isFocused) }
                    .dpadFocusRing()
            )
            // Return to the start screen for the remote (T11, report 84): the regular screen has
            // no way back, only the hidden BACK on its root (BackContext.canReturnHome). The
            // entry is the last one of the drawer, so the first D-pad item stays "Groups"
            // (report 82, D4) and the focus search stops on it downwards (Н2).
            if (showHomeReturn) {
                val homeBoundary = drawerItemBoundary(drawerItems.size + 1, drawerEntryCount)
                NavigationDrawerItem(
                    label = { Text(stringResource(R.string.menu_home_screen)) },
                    selected = false,
                    onClick = onReturnHome,
                    icon = { Icon(painterResource(R.drawable.ic_home_cloud_24dp), contentDescription = null) },
                    modifier = Modifier
                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                        .focusProperties {
                            canFocus = drawerOpen
                            if (homeBoundary.cancelUp) up = FocusRequester.Cancel
                            if (homeBoundary.cancelDown) down = FocusRequester.Cancel
                        }
                        .onFocusChanged { onItemFocusChanged("home-return", it.isFocused) }
                        .dpadFocusRing()
                )
            }
        }
    }
}
