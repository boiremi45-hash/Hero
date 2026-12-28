package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.HeroPreferences
import com.example.data.PermissionChecker
import com.example.ui.HeroViewModel
import com.example.ui.apps.LockedAppsScreen
import com.example.ui.components.HeroShieldLogo
import com.example.ui.components.HeroVaultBackdrop
import com.example.ui.components.NumericKeypad
import com.example.ui.components.PinDotsRow
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.lock.LockScreenActivity
import com.example.ui.logs.IntruderLogScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.permissions.PermissionChecklistCards
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.HeroDanger
import com.example.ui.theme.HeroGold
import com.example.ui.theme.HeroGoldContainer
import com.example.ui.theme.HeroIvory
import com.example.ui.theme.HeroMutedText
import com.example.ui.theme.HeroObsidian
import com.example.ui.theme.HeroTheme
import com.example.ui.theme.HeroVoidBlack

object HeroRoutes {
    const val DASHBOARD = "dashboard"
    const val APPS = "apps"
    const val INTRUDERS = "intruders"
    const val SETTINGS = "settings"
    const val PERMISSIONS = "permissions"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val mainTabs = listOf(
    NavTab(HeroRoutes.DASHBOARD, R.string.nav_dashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    NavTab(HeroRoutes.APPS, R.string.nav_apps, Icons.Filled.Apps, Icons.Outlined.Apps),
    NavTab(HeroRoutes.INTRUDERS, R.string.nav_log, Icons.Filled.History, Icons.Outlined.History),
    NavTab(HeroRoutes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : FragmentActivity() {

    private val viewModel: HeroViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            HeroTheme {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val permissions by viewModel.permissions.collectAsStateWithLifecycle()
                val serviceRunning by viewModel.serviceRunning.collectAsStateWithLifecycle()
                val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
                val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
                val lockedCount by viewModel.lockedCount.collectAsStateWithLifecycle()
                val intruderLogs by viewModel.intruderLogs.collectAsStateWithLifecycle()
                val trapCount by viewModel.trapCount.collectAsStateWithLifecycle()
                val totalAttempts by viewModel.totalAttempts.collectAsStateWithLifecycle()
                val debugLogs by viewModel.debugLogs.collectAsStateWithLifecycle()
                val ownerUnlocked by viewModel.sessionOwnerUnlocked.collectAsStateWithLifecycle()

                // Auto-refresh permission statuses every time user returns from Android Settings
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissions()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                when {
                    !settings.onboardingDone || !viewModel.hasRealPin() -> {
                        OnboardingScreen(
                            permissions = permissions,
                            onRefreshPermissions = viewModel::refreshPermissions,
                            onFinish = { pin, bioEnabled ->
                                viewModel.completeOnboarding(pin, bioEnabled)
                            }
                        )
                    }

                    !ownerUnlocked -> {
                        OwnerGateScreen(
                            pinLength = settings.realPinLength,
                            biometricEnabled = settings.biometricEnabled && PermissionChecker.isBiometricReady(this),
                            verifyPin = viewModel::verifyRealPin,
                            onUnlocked = viewModel::markOwnerAuthenticated,
                            onBiometricRequest = { launchOwnerBiometric() }
                        )
                    }

                    else -> {
                        HeroMainShell(
                            viewModel = viewModel,
                            settings = settings,
                            permissions = permissions,
                            serviceRunning = serviceRunning,
                            installedApps = installedApps,
                            appsLoading = appsLoading,
                            lockedCount = lockedCount,
                            intruderLogs = intruderLogs,
                            trapCount = trapCount,
                            totalAttempts = totalAttempts,
                            debugLogs = debugLogs,
                            onLaunchDummyTest = {
                                val intent = LockScreenActivity.createIntent(
                                    context = this,
                                    targetPackage = HeroPreferences.DUMMY_PACKAGE_NAME,
                                    isDummyTest = true
                                )
                                startActivity(intent)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun launchOwnerBiometric() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.markOwnerAuthenticated()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("HERO Vault")
            .setSubtitle("Authenticate to open HERO settings")
            .setNegativeButtonText("Use PIN")
            .build()
        runCatching { prompt.authenticate(info) }
    }
}

@Composable
private fun OwnerGateScreen(
    pinLength: Int,
    biometricEnabled: Boolean,
    verifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onBiometricRequest: () -> Unit
) {
    var entered by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    HeroVaultBackdrop {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 420.dp)
            ) {
                Spacer(Modifier.height(12.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HeroShieldLogo(size = 76.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "HERO Vault",
                        style = MaterialTheme.typography.headlineLarge,
                        color = HeroIvory
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isError) "Incorrect PIN. Try again." else "Enter owner PIN to continue",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isError) HeroDanger else HeroMutedText
                    )
                    Spacer(Modifier.height(26.dp))
                    PinDotsRow(
                        enteredCount = entered.length,
                        targetLength = pinLength,
                        isError = isError
                    )
                }

                NumericKeypad(
                    onDigit = { digit ->
                        isError = false
                        if (entered.length < pinLength) {
                            entered += digit
                            if (entered.length == pinLength) {
                                if (verifyPin(entered)) {
                                    onUnlocked()
                                } else {
                                    isError = true
                                    entered = ""
                                }
                            }
                        }
                    },
                    onDelete = {
                        isError = false
                        if (entered.isNotEmpty()) entered = entered.dropLast(1)
                    },
                    showBiometricButton = biometricEnabled,
                    onBiometricClick = onBiometricRequest
                )
            }
        }
    }
}

@Composable
private fun HeroMainShell(
    viewModel: HeroViewModel,
    settings: com.example.data.HeroSettingsSnapshot,
    permissions: com.example.data.PermissionStatus,
    serviceRunning: Boolean,
    installedApps: List<com.example.data.InstalledAppInfo>,
    appsLoading: Boolean,
    lockedCount: Int,
    intruderLogs: List<com.example.data.local.IntruderLogEntity>,
    trapCount: Int,
    totalAttempts: Int,
    debugLogs: List<com.example.data.local.TrapDebugLogEntity>,
    onLaunchDummyTest: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevel = currentDestination?.route in mainTabs.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(HeroVoidBlack)) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = HeroVoidBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && isTopLevel) {
                    NavigationBar(
                        containerColor = HeroObsidian,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HeroGold,
                                    selectedTextColor = HeroGold,
                                    unselectedIconColor = HeroMutedText,
                                    unselectedTextColor = HeroMutedText,
                                    indicatorColor = HeroGoldContainer
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && isTopLevel) {
                    NavigationRail(
                        containerColor = HeroObsidian,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(16.dp))
                        HeroShieldLogo(size = 40.dp, showGlowRing = false)
                        Spacer(Modifier.height(20.dp))
                        mainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = HeroGold,
                                    selectedTextColor = HeroGold,
                                    unselectedIconColor = HeroMutedText,
                                    unselectedTextColor = HeroMutedText,
                                    indicatorColor = HeroGoldContainer
                                )
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HeroRoutes.DASHBOARD,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                    ) {
                        composable(HeroRoutes.DASHBOARD) {
                            DashboardScreen(
                                settings = settings,
                                permissions = permissions,
                                serviceRunning = serviceRunning,
                                lockedCount = lockedCount,
                                totalAttempts = totalAttempts,
                                trapCount = trapCount,
                                onToggleProtection = viewModel::setProtectionEnabled,
                                onSetTrapAction = viewModel::setTrapAction,
                                verifyRealPin = viewModel::verifyRealPin,
                                onCancelPendingTrap = viewModel::cancelPendingTrapByOwner,
                                onOpenApps = { navController.navigate(HeroRoutes.APPS) },
                                onOpenPermissions = { navController.navigate(HeroRoutes.PERMISSIONS) },
                                onOpenLogs = { navController.navigate(HeroRoutes.INTRUDERS) },
                                onOpenTestTrap = {
                                    if (settings.safeTestModeEnabled) {
                                        onLaunchDummyTest()
                                    } else {
                                        navController.navigate(HeroRoutes.PERMISSIONS)
                                    }
                                }
                            )
                        }
                        composable(HeroRoutes.APPS) {
                            LockedAppsScreen(
                                apps = installedApps,
                                isLoading = appsLoading,
                                onToggleLock = viewModel::toggleAppLock,
                                onRefresh = viewModel::refreshApps
                            )
                        }
                        composable(HeroRoutes.INTRUDERS) {
                            IntruderLogScreen(
                                logs = intruderLogs,
                                debugLogs = debugLogs,
                                onClearLogs = viewModel::clearIntruderLogs,
                                onClearDebugLogs = viewModel::clearDebugLogs
                            )
                        }
                        composable(HeroRoutes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                permissions = permissions,
                                debugLogs = debugLogs,
                                verifyRealPin = viewModel::verifyRealPin,
                                onChangeRealPin = viewModel::changeRealPin,
                                onSetTrapPin = viewModel::setTrapPin,
                                onSetTrapKeyword = viewModel::setSecretTrapCode,
                                onToggleBiometric = viewModel::setBiometricEnabled,
                                onToggleRevealPinTrap = viewModel::setRevealPinTrapEnabled,
                                onToggleAutoClear = viewModel::setAutoClearDataEnabled,
                                onSetTrapAction = viewModel::setTrapAction,
                                onCancelPendingTrap = viewModel::cancelPendingTrapByOwner,
                                onToggleSafeTestMode = viewModel::setSafeTestModeEnabled,
                                onLaunchDummyTest = onLaunchDummyTest,
                                onRefillDummyData = viewModel::refillDummyVault,
                                onOpenPermissions = { navController.navigate(HeroRoutes.PERMISSIONS) },
                                onOpenIntruderLog = { navController.navigate(HeroRoutes.INTRUDERS) },
                                onClearDebugLogs = viewModel::clearDebugLogs
                            )
                        }
                        composable(HeroRoutes.PERMISSIONS) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { navController.popBackStack() },
                                        modifier = Modifier.testTag("permissions_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back",
                                            tint = HeroIvory
                                        )
                                    }
                                    Text(
                                        text = "Permissions",
                                        style = MaterialTheme.typography.headlineLarge,
                                        color = HeroIvory
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Grant system permissions below. Status refreshes automatically when you return.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HeroMutedText
                                )
                                Spacer(Modifier.height(16.dp))
                                PermissionChecklistCards(
                                    status = permissions,
                                    onRefresh = viewModel::refreshPermissions
                                )
                                Spacer(Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
