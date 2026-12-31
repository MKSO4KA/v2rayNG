package com.v2ray.ang.ui.main

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.PermissionType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.smartpool.SmartPoolManager
import com.v2ray.ang.ui.AboutActivity
import com.v2ray.ang.ui.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.compose.DpadBackController
import com.v2ray.ang.ui.server.ProfileEditorResult
import com.v2ray.ang.ui.server.ServerCustomConfigActivity
import com.v2ray.ang.ui.server.ServerSmartPoolActivity
import com.v2ray.ang.ui.server.ServerHttpActivity
import com.v2ray.ang.ui.server.ServerHysteria2Activity
import com.v2ray.ang.ui.server.ServerMasqueActivity
import com.v2ray.ang.ui.server.ServerShadowsocksActivity
import com.v2ray.ang.ui.server.ServerSocksActivity
import com.v2ray.ang.ui.server.ServerTrojanActivity
import com.v2ray.ang.ui.server.ServerVlessActivity
import com.v2ray.ang.ui.server.ServerVmessActivity
import com.v2ray.ang.ui.server.ServerWireguardActivity
import com.v2ray.ang.ui.settings.SettingsActivity
import com.v2ray.ang.ui.subscription.SubSettingActivity
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : HelperBaseComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application, MainRepository(application as AngApplication))
    }

    /** Two-step BACK policy for the remote and KEYCODE_BUTTON_B (one code path). */
    private val dpadBack = DpadBackController()

    /** Start screen for the remote (T11-8), re-read from MMKV whenever the activity resumes. */
    private var homeScreenEnabled by mutableStateOf(false)

    /** SmartPool entries of the start screen; re-read on resume, never in the composition. */
    private var smartPoolProfiles by mutableStateOf<List<StoredProfile>>(emptyList())

    /**
     * Upstream 9c71c260 по смыслу: импорт из intent (UrlSchemeActivity) идёт асинхронно и
     * заканчивается уже после открытия этого экрана, поэтому список перечитывается по extra
     * (MainActivity объявлена с launchMode="singleTask").
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppConfig.EXTRA_REFRESH_AFTER_IMPORT, false)) {
            mainViewModel.onAction(MainAction.RefreshGroups)
        }
    }

    /**
     * "Open app" of the start screen: the regular screen is shown on top of it.
     * In the TV build the start screen is the gate of both builds, so BACK on the root
     * of the regular screen returns here (T11, defect D1).
     */
    private var openMainList by mutableStateOf(false)


    private val requestVpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) startV2Ray()
        }

    private val profileEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val action = data.getStringExtra(ProfileEditorResult.EXTRA_ACTION)
                ?: return@registerForActivityResult
            if (action != ProfileEditorResult.ACTION_SAVED &&
                action != ProfileEditorResult.ACTION_DELETED
            ) return@registerForActivityResult
            val restartService = data.getBooleanExtra(
                ProfileEditorResult.EXTRA_RESTART_SERVICE, false
            )
            val selectedProfileSaved = action == ProfileEditorResult.ACTION_SAVED &&
                    data.getStringExtra(ProfileEditorResult.EXTRA_GUID) == mainViewModel.uiState.value.selectedGuid
            mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService || selectedProfileSaved) LauncherManager.restartService(this)
        }

    private val settingsActivityLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val restartService = SettingsChangeManager.consumeRestartService()
            val refreshGroups = SettingsChangeManager.consumeSetupGroupTab()
            mainViewModel.refreshUiSettings()
            if (refreshGroups) mainViewModel.onAction(MainAction.RefreshGroups)
            if (restartService) LauncherManager.restartService(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dpadBack.onMoveTaskToBack = { moveTaskToBack(false) }
        dpadBack.onReturnHome = { openMainList = false }
        homeScreenEnabled = HomeGate.isHomeScreenEnabled()
        dpadBack.canReturnHome = BuildConfig.TV_BUILD || homeScreenEnabled
        mainViewModel.onAction(MainAction.Initialize)
        mainViewModel.setupGroupTab(true)

        checkAndRequestPermission(PermissionType.POST_NOTIFICATIONS) {}
    }

    override fun onResume() {
        super.onResume()
        homeScreenEnabled = HomeGate.isHomeScreenEnabled()
        dpadBack.canReturnHome = BuildConfig.TV_BUILD || homeScreenEnabled
        lifecycleScope.launch(Dispatchers.IO) {
            val profiles = loadSmartPoolProfiles()
            withContext(Dispatchers.Main) { smartPoolProfiles = profiles }
        }
    }

    /**
     * T11, defect D2 (report 85, scenarios 1 and 3; report 86): the window comes back and Compose
     * sees the window focus, but the view of the composition has no Android focus of its own
     * (`viewFocused=false` in the `[HomeFocus]` line) — the framework gives the focus to the first
     * focusable view only on the first traversal of a window, and in touch mode it refuses a focus
     * request of the compose view. This callback is the moment the window gains the focus, so the
     * request is repeated here: `requestFocusFromTouch()` also leaves the touch mode of the window,
     * and the request for the focus of the content view then finds the compose view. The focus is
     * asked for only while no view of the window holds it, so the focus of the user is never taken.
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

    @Composable
    override fun ScreenContent() {
        BackHandler { dpadBack.handleBack() }
        val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
        if (shouldShowHome(
                homeScreenEnabled = homeScreenEnabled,
                hasOverlay = false,
                isRunning = uiState.isRunning,
                tvBuild = BuildConfig.TV_BUILD,
                openMainList = openMainList,
            )
        ) {
            HomeScreen(
                isRunning = uiState.isRunning,
                statusText = mainViewModel.formatStatus(uiState.status),
                selectedGuid = uiState.selectedGuid,
                profiles = smartPoolProfiles,
                dpadBack = dpadBack,
                onToggleService = { handleFabAction() },
                onSelectServer = { guid -> setSelectServer(guid) },
                onOpenApp = { openMainList = true },
                onMinimize = { moveTaskToBack(true) },
            )
        } else {
            MainScreen(
                mainViewModel = mainViewModel,
                dpadBack = dpadBack,
                onAction = { action ->
                    when (action) {
                        MainAction.ToggleService -> handleFabAction()
                        MainAction.TestCurrentServer -> handleLayoutTestClick()
                        MainAction.ImportQRcode -> importQRcode()
                        MainAction.ImportClipboard -> importClipboard()
                        MainAction.ImportConfigLocal -> importConfigLocal()
                        MainAction.OpenNearbyShare -> openNearbyShare()
                        is MainAction.ImportManually -> importManually(action.type)
                        MainAction.RestartService -> LauncherManager.restartServiceOrStart(this, ::requestServiceStart)
                        MainAction.LocateSelectedServer -> mainViewModel.triggerLocateSelectedServer()
                        is MainAction.SelectServer -> setSelectServer(action.guid)
                        is MainAction.EditServer -> editServer(action.guid, action.profile)
                        is MainAction.ShareClipboard -> shareToClipboard(action.guid)
                        is MainAction.ShareFullContent -> shareFullContentAsync(action.guid)
                        else -> mainViewModel.onAction(action)
                    }
                },
                onNavigate = { route -> navigateTo(route) },
                showHomeReturn = shouldOfferHomeScreenReturn(
                    tvBuild = BuildConfig.TV_BUILD,
                    homeScreenEnabled = homeScreenEnabled,
                ),
                onReturnHome = { openMainList = false },
            )
        }
    }

    private fun shareToClipboard(guid: String): Boolean =
        AngConfigManager.share2Clipboard(this, guid) == 0

    private fun shareFullContentAsync(guid: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = AngConfigManager.shareFullContent2Clipboard(this@MainActivity, guid)
            withContext(Dispatchers.Main) {
                if (result == 0) toastSuccess(R.string.toast_success)
                else toastError(R.string.toast_failure)
            }
        }
    }

    private fun navigateTo(destination: MainDestination) {
        val intent = when (destination) {
            MainDestination.Subscriptions -> Intent(this, SubSettingActivity::class.java)
            MainDestination.Settings -> Intent(this, SettingsActivity::class.java)
            MainDestination.About -> Intent(this, AboutActivity::class.java)
            MainDestination.Promotion -> {
                Utils.openUri(
                    this,
                    "${Utils.decode(AppConfig.APP_PROMOTION_URL)}?t=${System.currentTimeMillis()}"
                )
                return
            }
        }
        settingsActivityLauncher.launch(intent)
    }

    private fun handleFabAction() {
        if (mainViewModel.uiState.value.isRunning) {
            LauncherManager.stopService(this)
        } else {
            requestServiceStart()
        }
    }

    private fun requestServiceStart() {
        if (!SettingsManager.isVpnMode()) {
            startV2Ray()
            return
        }
        val intent = VpnService.prepare(this)
        if (intent == null) startV2Ray() else requestVpnPermission.launch(intent)
    }

    private fun handleLayoutTestClick() {
        if (mainViewModel.uiState.value.isRunning) {
            mainViewModel.testCurrentServerRealPing()
        }
    }

    private fun startV2Ray() {
        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty()) {
            toast(R.string.title_file_chooser)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
        ) {
            checkAndRequestPermission(PermissionType.ACCESS_LOCAL_NETWORK) {}
        }
        LauncherManager.startService(this)
    }

    private fun importManually(createConfigType: Int) {
        val intent = when (createConfigType) {
            EConfigType.SMART_POOL.value -> Intent(this, ServerSmartPoolActivity::class.java)
            EConfigType.VMESS.value -> Intent(this, ServerVmessActivity::class.java)
            EConfigType.VLESS.value -> Intent(this, ServerVlessActivity::class.java)
            EConfigType.SHADOWSOCKS.value -> Intent(this, ServerShadowsocksActivity::class.java)
            EConfigType.SOCKS.value -> Intent(this, ServerSocksActivity::class.java)
            EConfigType.HTTP.value -> Intent(this, ServerHttpActivity::class.java)
            EConfigType.TROJAN.value -> Intent(this, ServerTrojanActivity::class.java)
            EConfigType.WIREGUARD.value -> Intent(this, ServerWireguardActivity::class.java)
            EConfigType.HYSTERIA2.value -> Intent(this, ServerHysteria2Activity::class.java)
            EConfigType.MASQUE.value -> Intent(this, ServerMasqueActivity::class.java)
            else -> Intent(this, ServerHttpActivity::class.java).apply {
                putExtra("createConfigType", createConfigType)
            }
        }.apply {
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun importQRcode() {
        launchQRCodeScanner { scanResult ->
            if (scanResult != null) {
                mainViewModel.onAction(MainAction.ImportBatchConfig(scanResult))
            }
        }
    }

    private fun importClipboard() {
        try {
            val text = Utils.getClipboard(this)
            mainViewModel.onAction(MainAction.ImportBatchConfig(text))
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to import config from clipboard", e)
        }
    }

    private fun importConfigLocal() {
        launchFileChooser { uri ->
            if (uri == null) return@launchFileChooser
            try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    mainViewModel.onAction(MainAction.ImportBatchConfig(reader.readText()))
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to read content from URI", e)
            }
        }
    }

    private fun openNearbyShare() {
        settingsActivityLauncher.launch(Intent(this, NearbySharingActivity::class.java))
    }

    private fun editServer(guid: String, profile: ProfileItem) {
        val activityClass = when (profile.configType) {
            EConfigType.SMART_POOL -> ServerSmartPoolActivity::class.java
            EConfigType.CUSTOM, EConfigType.CUSTOM_OUTBOUND -> ServerCustomConfigActivity::class.java
            EConfigType.VMESS -> ServerVmessActivity::class.java
            EConfigType.VLESS -> ServerVlessActivity::class.java
            EConfigType.SHADOWSOCKS -> ServerShadowsocksActivity::class.java
            EConfigType.SOCKS -> ServerSocksActivity::class.java
            EConfigType.HTTP -> ServerHttpActivity::class.java
            EConfigType.TROJAN -> ServerTrojanActivity::class.java
            EConfigType.WIREGUARD -> ServerWireguardActivity::class.java
            EConfigType.HYSTERIA2 -> ServerHysteria2Activity::class.java
            EConfigType.MASQUE -> ServerMasqueActivity::class.java
            else -> ServerHttpActivity::class.java
        }
        val intent = Intent(this, activityClass).apply {
            putExtra("guid", guid)
            putExtra("isRunning", mainViewModel.uiState.value.isRunning)
            putExtra("createConfigType", profile.configType.value)
            putExtra("subscriptionId", mainViewModel.uiState.value.selectedGroupId)
        }
        profileEditorLauncher.launch(intent)
    }

    private fun setSelectServer(guid: String) {
        val selected = mainViewModel.uiState.value.selectedGuid
        if (guid != selected) {
            mainViewModel.updateSelectedGuid(guid)
            LauncherManager.restartService(this)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            dpadBack.handleBack()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
