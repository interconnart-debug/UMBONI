package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import com.example.data.connectivity.PairingManager
import com.example.data.local.UmboniDatabase
import com.example.data.remote.UmboniRepository
import com.example.data.security.UmboniSecurityManager
import com.example.notifications.UmboniNotifier
import com.example.ui.UmboniTab
import com.example.ui.UmboniViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.PinLockOverlay
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.screens.RecordScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.UmboniTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UmboniRoot()
        }
    }
}

@Composable
private fun UmboniRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        UmboniTheme {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
            }
        }
    } else {
        key(user.uid) {
            val vm: UmboniViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val firestore = FirebaseFirestore.getInstance(databaseId)
                        val roomDb = UmboniDatabase.getInstance(app, user.uid)
                        val repository = UmboniRepository(firestore, roomDb.umboniDao())
                        val security = UmboniSecurityManager(app, user.uid)
                        val notifier = UmboniNotifier(app)
                        var vmRef: UmboniViewModel? = null
                        val pairingManager = PairingManager(
                            context = app,
                            onNetworkRestored = { vmRef?.flushQueueNow(silent = true) }
                        )
                        UmboniViewModel(
                            repository = repository,
                            security = security,
                            pairingManager = pairingManager,
                            notifier = notifier,
                            currentUserId = user.uid,
                            initialDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Partner"
                        ).also { vmRef = it }
                    }
                }
            )
            UmboniAuthenticatedApp(
                viewModel = vm,
                onSignOutCompleted = { currentUser = Firebase.auth.currentUser }
            )
        }
    }
}

private data class NavItemSpec(
    val tab: UmboniTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
private fun UmboniAuthenticatedApp(
    viewModel: UmboniViewModel,
    onSignOutCompleted: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(UmboniTab.HOME) }
    var recordInitialMode by remember { mutableIntStateOf(0) }
    var showPairing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearError()
        }
    }

    if (currentTab != UmboniTab.HOME && !showPairing) {
        BackHandler { currentTab = UmboniTab.HOME }
    }

    val navItems = remember {
        listOf(
            NavItemSpec(UmboniTab.HOME, Icons.Filled.Home, Icons.Outlined.Home),
            NavItemSpec(UmboniTab.CALENDAR, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
            NavItemSpec(UmboniTab.RECORD, Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline),
            NavItemSpec(UmboniTab.REPORTS, Icons.Filled.Assessment, Icons.Outlined.Assessment),
            NavItemSpec(UmboniTab.SETTINGS, Icons.Filled.Settings, Icons.Outlined.Settings)
        )
    }

    UmboniTheme(
        themePreset = state.themePreset,
        colorPalette = state.colorPalette,
        themeMode = state.themeMode,
        customAccentHex = state.profile.customAccentHex,
        customBgHex = state.profile.customBgHex,
        fontScale = state.profile.fontScale.toFloat()
    ) {
        if (state.isLocked) {
            PinLockOverlay(
                biometricEnabled = state.isBiometricEnabled,
                onVerifyPin = viewModel::unlockWithPin,
                onRequestBiometric = { ctx, onErr -> viewModel.unlockWithBiometric(ctx, onErr) }
            )
        } else if (showPairing) {
            PairingScreen(
                state = state,
                blePermissions = viewModel.blePermissions(),
                wifiPermissions = viewModel.wifiDirectPermissions(),
                hasPermissions = viewModel::hasPermissions,
                onGenerateInvite = viewModel::generateInvite,
                onLookupInvite = viewModel::lookupInvite,
                onRespondInvite = viewModel::respondToInvite,
                onCancelInvite = viewModel::cancelInvite,
                onDisconnectPair = viewModel::disconnectOrRevokePair,
                onStartBle = viewModel::startBlePairing,
                onStopBle = viewModel::stopBlePairing,
                onStartWifiDirect = viewModel::startWifiDirectPairing,
                onStopWifiDirect = viewModel::stopWifiDirectPairing,
                onStartHotspotHost = viewModel::startHotspotHost,
                onStopHotspotHost = viewModel::stopHotspotHost,
                onConnectHotspotPeer = viewModel::connectHotspotPeer,
                onClose = { showPairing = false }
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 840.dp
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                navItems.forEach { item ->
                                    val selected = currentTab == item.tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = item.tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.tab.label
                                            )
                                        },
                                        label = { Text(item.tab.label, maxLines = 1) },
                                        modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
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
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                navItems.forEach { item ->
                                    val selected = currentTab == item.tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = item.tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.tab.label
                                            )
                                        },
                                        label = { Text(item.tab.label) },
                                        modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 720.dp)
                                    .fillMaxSize()
                            ) {
                                when (currentTab) {
                                    UmboniTab.HOME -> HomeScreen(
                                        state = state,
                                        onNavigateToRecord = { mode ->
                                            recordInitialMode = mode
                                            currentTab = UmboniTab.RECORD
                                        },
                                        onOpenPairing = { showPairing = true },
                                        onRespondAdvance = viewModel::respondToAdvance,
                                        onSyncNow = { viewModel.flushQueueNow(silent = false) }
                                    )

                                    UmboniTab.CALENDAR -> CalendarScreen(state = state)

                                    UmboniTab.RECORD -> RecordScreen(
                                        state = state,
                                        initialMode = recordInitialMode,
                                        onInitiateAdvance = { shared, priv, dateIso ->
                                            viewModel.initiateAdvance(shared, priv, dateIso)
                                        },
                                        onLogDailyActivity = viewModel::logDailyActivity
                                    )

                                    UmboniTab.REPORTS -> ReportsScreen(
                                        advancesCount = state.advances.size + state.dailyActivities.size,
                                        buildReport = viewModel::buildReport,
                                        onMessage = { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    )

                                    UmboniTab.SETTINGS -> SettingsScreen(
                                        state = state,
                                        onOpenPairing = { showPairing = true },
                                        onUpdateDisplayName = viewModel::updateDisplayName,
                                        onUpdateGender = viewModel::updateGender,
                                        onUpdateRole = viewModel::updateRolePreference,
                                        onUpdateAvatar = viewModel::updateAvatar,
                                        onUpdateThemePreset = viewModel::updateThemePreset,
                                        onUpdatePalette = viewModel::updateColorPalette,
                                        onUpdateThemeMode = viewModel::updateThemeMode,
                                        onUpdateCustomColors = viewModel::updateCustomColors,
                                        onUpdateFontScale = viewModel::updateFontScale,
                                        onUpdateNotifications = viewModel::updateNotificationPrefs,
                                        onEnablePin = viewModel::enablePin,
                                        onDisablePin = viewModel::disablePin,
                                        onToggleBiometric = viewModel::toggleBiometric,
                                        onLockNow = viewModel::lockNow,
                                        onSyncNow = { viewModel.flushQueueNow(silent = false) },
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onBeforeSignOut = { viewModel.cancelListeners() },
                                                onSignOutComplete = onSignOutCompleted
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
