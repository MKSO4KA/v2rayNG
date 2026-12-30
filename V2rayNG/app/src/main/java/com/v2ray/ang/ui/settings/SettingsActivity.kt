package com.v2ray.ang.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.VPN
import com.v2ray.ang.R
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.ui.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.compose.verticalScrollbar
import com.v2ray.ang.ui.main.retryFocus
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.launch

class SettingsActivity : BaseComponentActivity() {
    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.refreshSystemVpnSettingsAvailability()
            }
        }
    }

    /**
     * «Настройки» с пульта (report 87, C13). The same nudge as [com.v2ray.ang.ui.main.MainActivity]:
     * the framework gives the focus to the first focusable view only on the first traversal of a
     * window and refuses a focus request in touch mode, so the start focus of the screen has to
     * leave the touch mode and give the composition view its Android focus first. Asked for only
     * while no view of the window holds the focus, so the focus of the user is never taken.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val content = window?.decorView?.findViewById<View>(android.R.id.content) ?: return
        content.post {
            if (content.hasFocus()) return@post
            runCatching {
                content.requestFocusFromTouch()
                if (!content.hasFocus()) content.requestFocus()
            }
        }
    }

    private fun openSystemVpnSettings() {
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (error: ActivityNotFoundException) {
            LogUtil.e(AppConfig.TAG, "Cannot open system VPN settings", error)
            toastError(R.string.toast_system_vpn_settings_unavailable)
        } catch (error: SecurityException) {
            LogUtil.e(AppConfig.TAG, "Cannot open system VPN settings", error)
            toastError(R.string.toast_system_vpn_settings_unavailable)
        }
    }

    @Composable
    override fun ScreenContent() {
        SettingsScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
            onModeHelpClicked = { Utils.openUri(this, AppConfig.APP_WIKI_MODE) },
            onSystemVpnSettingsClicked = ::openSystemVpnSettings
        )
    }
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onModeHelpClicked: () -> Unit,
    onSystemVpnSettingsClicked: () -> Unit
) {
    val scrollState = rememberScrollState()
    val startFocusRequester = remember { FocusRequester() }
    // Whether anything of the settings list holds the focus right now: a screen the user
    // already navigated is not taken back to its first header.
    var hasAnyFocus by remember { mutableStateOf(false) }
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val systemVpnSettingsAvailable by viewModel.systemVpnSettingsAvailable.collectAsStateWithLifecycle()
    val quickTileAutoUpdateIntervalText by viewModel.quickTileAutoUpdateIntervalText.collectAsStateWithLifecycle()
    val quickTileApplyResult by viewModel.quickTileApplyResult.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var uiSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    var vpnSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    var coreSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    var advancedSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    var modeSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    var gistSettingsExpanded by rememberSaveable { mutableStateOf(true) }
    val mode = MmkvManager.decodeSettingsString(AppConfig.PREF_MODE, VPN)
    val isVpn = mode == VPN

    // «Настройки» с пульта (report 87, C13): the screen had no start focus at all, so a remote
    // that had not touched the screen had nothing to move the D-pad from. The header of the
    // first group takes the start focus; `down` from there walks the rows of the screen. The
    // request is retried like the one of the start screen (report 80, D2: an unattached node
    // answers `false` without throwing) and stops as soon as the screen holds a focus — the
    // user who already walked somewhere keeps his position.
    LaunchedEffect(Unit) {
        retryFocus(shouldRetry = { !hasAnyFocus }) {
            runCatching { startFocusRequester.requestFocus() }.getOrDefault(false)
        }
    }

    LaunchedEffect(quickTileApplyResult) {
        when (quickTileApplyResult) {
            QuickTileApplyResult.APPLIED -> {
                context.toastSuccess(R.string.toast_success)
                viewModel.consumeQuickTileApplyResult()
            }
            QuickTileApplyResult.INVALID_AUTO_UPDATE_INTERVAL -> {
                context.toastError(R.string.toast_invalid_update_interval)
                viewModel.consumeQuickTileApplyResult()
            }
            null -> Unit
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(title = stringResource(R.string.title_settings), onBackClick = onBackClick, isLoading = isLoading)
        }
    ) { innerPadding ->
        Column(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScrollbar(scrollState)
            .verticalScroll(scrollState)
            .onFocusChanged { hasAnyFocus = it.hasFocus }) {
            UiSettingsGroup(
                expanded = uiSettingsExpanded,
                onExpandedChange = { uiSettingsExpanded = it },
                quickTileAutoUpdateIntervalText = quickTileAutoUpdateIntervalText,
                onQuickTileAutoUpdateIntervalChange = { viewModel.onQuickTileAutoUpdateIntervalChanged(it) },
                onApplyQuickTile = { viewModel.applyQuickTileSettings(it) },
                modifier = Modifier.focusRequester(startFocusRequester)
            )
            VpnSettingsGroup(vpnSettingsExpanded, { vpnSettingsExpanded = it }, isVpn)
            CoreSettingsGroup(coreSettingsExpanded) { coreSettingsExpanded = it }
            AdvancedSettingsGroup(advancedSettingsExpanded, { advancedSettingsExpanded = it }, systemVpnSettingsAvailable, onSystemVpnSettingsClicked)
            GistSettingsGroup(gistSettingsExpanded) { gistSettingsExpanded = it }
            ModeSettingsGroup(modeSettingsExpanded, { modeSettingsExpanded = it }, onModeHelpClicked)
            Spacer(modifier = Modifier.height(24.dp))
            NavigationBarsSpacer()
        }
    }
}

