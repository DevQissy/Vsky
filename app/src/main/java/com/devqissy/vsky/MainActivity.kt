package com.devqissy.vsky

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.devqissy.vsky.model.AppLanguage
import com.devqissy.vsky.service.VSkyVpnService
import com.devqissy.vsky.ui.VSkyViewModel
import com.devqissy.vsky.ui.components.CosmicHorizonBackground
import com.devqissy.vsky.ui.components.VSkyGlassDrawerSheet
import com.devqissy.vsky.ui.screens.AppPickerScreen
import com.devqissy.vsky.ui.screens.ConfigsScreen
import com.devqissy.vsky.ui.screens.DnsGuardScreen
import com.devqissy.vsky.ui.screens.HomeScreen
import com.devqissy.vsky.ui.screens.LogsScreen
import com.devqissy.vsky.ui.screens.SettingsScreen
import com.devqissy.vsky.ui.theme.VSkyTheme
import com.devqissy.vsky.util.LocaleHelper
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: VSkyViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startVpnForCurrentMode(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        requestNotificationPermissionIfNeeded()

        if (intent?.getBooleanExtra(EXTRA_AUTO_CONNECT, false) == true) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            prepareAndStartVpn()
        }

        setContent {
            VSkyTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    VSkyMainScaffold(
                        viewModel = viewModel,
                        onRequestVpnConnect = { prepareAndStartVpn() },
                        onChangeLanguage = { lang ->
                            if (lang != LocaleHelper.getSavedLanguage(this)) {
                                LocaleHelper.saveLanguage(this, lang)
                                viewModel.updateSettings { it.copy(appLanguage = lang) }
                                recreate()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false)) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            prepareAndStartVpn()
        }
    }

    private fun prepareAndStartVpn() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            viewModel.startVpnForCurrentMode(this)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_AUTO_CONNECT = "com.devqissy.vsky.EXTRA_AUTO_CONNECT"
    }
}

@Composable
private fun VSkyMainScaffold(
    viewModel: VSkyViewModel,
    onRequestVpnConnect: () -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var currentTab by remember { mutableIntStateOf(0) }
    var showAppPickerScreen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profiles by viewModel.profiles.collectAsState()
    val subscriptions by viewModel.subscriptions.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val selectedProfileId by viewModel.selectedProfileId.collectAsState()
    val vpnState by viewModel.vpnState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val dnsReport by viewModel.dnsReport.collectAsState()
    val isScanningDns by viewModel.isScanningDns.collectAsState()
    val isBatchPinging by viewModel.isBatchPinging.collectAsState()
    val pingProgress by viewModel.pingProgress.collectAsState()
    val isUpdatingSub by viewModel.isUpdatingSub.collectAsState()
    val cleanIpResults by viewModel.cleanIpResults.collectAsState()
    val isScanningCleanIps by viewModel.isScanningCleanIps.collectAsState()
    val cleanIpProgress by viewModel.cleanIpProgress.collectAsState()
    val quickPingState by viewModel.quickPingState.collectAsState()
    val showIspNotice by viewModel.showIspNotice.collectAsState()
    val message by viewModel.message.collectAsState()

    // Back button behavior:
    // 1. If drawer is open -> close drawer
    // 2. If on App Picker screen -> return to Settings
    // 3. If on Configs, DNS Guard, Settings, or Logs -> return to Connect (Home) screen
    // 4. If on Connect (Home) screen -> allow default system Back to close the app
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
    BackHandler(enabled = !drawerState.isOpen && showAppPickerScreen) {
        showAppPickerScreen = false
    }
    BackHandler(enabled = !drawerState.isOpen && !showAppPickerScreen && currentTab != 0) {
        currentTab = 0
    }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val exclusiveProfiles = remember(profiles) {
        profiles.filterNot { it.isFreePool }
    }
    val selectedProfile = remember(exclusiveProfiles, selectedProfileId) {
        exclusiveProfiles.firstOrNull { it.id == selectedProfileId } ?: exclusiveProfiles.firstOrNull()
    }

    val openDrawer: () -> Unit = {
        scope.launch { drawerState.open() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CosmicHorizonBackground(status = vpnState.status)

        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color(0x99040714),
            drawerContent = {
                VSkyGlassDrawerSheet(
                    currentTab = currentTab,
                    settings = settings,
                    dnsReport = dnsReport,
                    coreVersion = vpnState.coreVersion,
                    onSelectTab = { tab ->
                        showAppPickerScreen = false
                        currentTab = tab
                        scope.launch { drawerState.close() }
                    }
                )
            }
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showAppPickerScreen) {
                        AppPickerScreen(
                            selectedPackages = settings.selectedPackages,
                            onTogglePackage = { pkg, isChecked ->
                                viewModel.updateSettings { s ->
                                    val next = if (isChecked) s.selectedPackages + pkg else s.selectedPackages - pkg
                                    s.copy(selectedPackages = next)
                                }
                            },
                            onBack = { showAppPickerScreen = false }
                        )
                    } else when (currentTab) {
                        0 -> HomeScreen(
                            vpnState = vpnState,
                            selectedProfile = selectedProfile,
                            connectionMode = settings.connectionMode,
                            quickPingState = quickPingState,
                            showIspNotice = showIspNotice,
                            onDismissIspNotice = { dontShowAgain -> viewModel.dismissIspNotice(dontShowAgain) },
                            onSlideToConnect = { viewModel.connectForCurrentMode(context, onRequestVpnConnect) },
                            onSlideToDisconnect = { VSkyVpnService.disconnect(context) },
                            onQuickRealPing = { viewModel.runQuickRealPing() },
                            onToggleConnectionMode = { viewModel.toggleConnectionMode(context) },
                            onOpenDrawer = openDrawer,
                            onOpenConfigs = { currentTab = 1 }
                        )
                        1 -> ConfigsScreen(
                            profiles = exclusiveProfiles,
                            subscriptions = subscriptions,
                            selectedProfileId = selectedProfile?.id,
                            isBatchPinging = isBatchPinging,
                            pingProgress = pingProgress,
                            isUpdatingSub = isUpdatingSub,
                            connectionMode = settings.connectionMode,
                            autoSwitchEnabled = settings.autoSwitchEnabled,
                            onToggleAutoSwitch = { viewModel.toggleExclusiveAutoSwitch() },
                            onOpenDrawer = openDrawer,
                            onSelectProfile = { viewModel.selectProfile(it) },
                            onImportText = { viewModel.importFromText(it) },
                            onAddSubscription = { n, u -> viewModel.addSubscription(n, u) },
                            onRefreshSubscription = { viewModel.refreshSubscription(it) },
                            onRefreshAllSubscriptions = { viewModel.refreshAllSubscriptions() },
                            onDeleteSubscription = { viewModel.deleteSubscription(it) },
                            onPingSingle = { viewModel.pingSingle(it) },
                            onPingAll = { viewModel.pingAllProfiles() },
                            onTestAndDeleteInvalid = { viewModel.testAndRemoveInvalidProfiles() },
                            onDeleteProfile = { viewModel.deleteProfile(it) }
                        )
                        2 -> DnsGuardScreen(
                            settings = settings,
                            report = dnsReport,
                            isScanning = isScanningDns,
                            onOpenDrawer = openDrawer,
                            onRunScan = { viewModel.runDnsScan(context) },
                            onAutoFix = { viewModel.autoFixPoisonedDns() },
                            onUpdateSettings = { viewModel.updateSettings(it) }
                        )
                        3 -> SettingsScreen(
                            settings = settings,
                            cleanIpResults = cleanIpResults,
                            isScanningCleanIps = isScanningCleanIps,
                            cleanIpProgress = cleanIpProgress,
                            onOpenDrawer = openDrawer,
                            onScanCleanIps = { viewModel.scanCleanIps() },
                            onSelectCleanIp = { viewModel.selectCleanIp(it) },
                            onChangeLanguage = onChangeLanguage,
                            onToggleHotspotSharing = { enabled -> viewModel.toggleHotspotSharing(context, enabled) },
                            onHotspotAddressCopied = { viewModel.notifyHotspotCopied() },
                            onOpenAppPicker = { showAppPickerScreen = true },
                            onUpdateSettings = { viewModel.updateSettings(it) }
                        )
                        4 -> LogsScreen(
                            logs = logs,
                            onOpenDrawer = openDrawer,
                            onClearLogs = { viewModel.clearLogs() },
                            onLogsCopied = { viewModel.notifyLogsCopied() }
                        )
                    }
                }
            }
        }
    }
}
