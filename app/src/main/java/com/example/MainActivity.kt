package com.example

import com.example.ui.components.UmboniIcons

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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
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
import com.example.ui.auth.signOutUser
import com.example.ui.components.PinLockOverlay
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.ChatScreen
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

/**
 * Local-first entry point:
 * - NO email sign-in or registration screen is ever presented on launch.
 * - Existing Firebase-signed-in installations keep their exact UID, history, pairs, and settings.
 * - New/unauthenticated installations open straight into the app under a persistent local ID,
 *   protected by optional local PIN, password, or biometric unlock.
 * - Optional email verification is available strictly inside the Pairing screen.
 */
@Composable
private fun UmboniRoot() {
    val context = LocalContext.current
    val localScopeId = remember(context) { UmboniSecurityManager.getOrCreateLocalUserId(context) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var showPairing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    val activeScopeId = user?.uid ?: localScopeId

    key(activeScopeId) {
        val vm: UmboniViewModel = viewModel(
            key = activeScopeId,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val firestore = FirebaseFirestore.getInstance(databaseId)
                    val roomDb = UmboniDatabase.getInstance(app, activeScopeId)
                    val repository = UmboniRepository(firestore, roomDb.umboniDao())
                    val security = UmboniSecurityManager(app, activeScopeId)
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
                        currentUserId = activeScopeId,
                        initialDisplayName = user?.displayName
                            ?: user?.email?.substringBefore("@")
                            ?: "Partner"
                    ).also { vmRef = it }
                }
            }
        )

        // When a local-only user optionally verifies email inside Pairing, copy any local records over.
        LaunchedEffect(user?.uid) {
            val uid = user?.uid
            if (uid != null && uid != localScopeId) {
                val app = context.applicationContext
                val localDb = UmboniDatabase.getInstance(app, localScopeId)
                val targetDb = UmboniDatabase.getInstance(app, uid)
                val dbId = app.getString(R.string.firestore_database_id)
                val repo = UmboniRepository(FirebaseFirestore.getInstance(dbId), targetDb.umboniDao())
                repo.migrateLocalRecordsFrom(localDb.umboniDao(), uid)
            }
        }

        UmboniAppScaffold(
            viewModel = vm,
            showPairing = showPairing,
            onShowPairingChange = { showPairing = it },
            onEmailAuthStateChanged = { currentUser = Firebase.auth.currentUser }
        )
    }
}

private data class NavItemSpec(
    val tab: UmboniTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
private fun UmboniAppScaffold(
    viewModel: UmboniViewModel,
    showPairing: Boolean,
    onShowPairingChange: (Boolean) -> Unit,
    onEmailAuthStateChanged: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(UmboniTab.HOME) }
    var recordInitialMode by remember { mutableIntStateOf(0) }
    var showChat by remember { mutableStateOf(false) }
    var chatLinkedRecordId by remember { mutableStateOf<String?>(null) }
    var chatLinkedRecordLabel by remember { mutableStateOf<String?>(null) }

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

    LaunchedEffect(state.isAuthoritativeInitiator) {
        if (!state.isAuthoritativeInitiator && currentTab == UmboniTab.RECORD) {
            currentTab = UmboniTab.HOME
        }
    }

    if (currentTab != UmboniTab.HOME && !showPairing && !showChat) {
        BackHandler { currentTab = UmboniTab.HOME }
    }

    val allNavItems = remember {
        listOf(
            NavItemSpec(UmboniTab.HOME, Icons.Filled.Home, Icons.Outlined.Home),
            NavItemSpec(UmboniTab.CALENDAR, UmboniIcons.FilledCalendarMonth, UmboniIcons.OutlinedCalendarMonth),
            NavItemSpec(UmboniTab.RECORD, Icons.Filled.AddCircle, UmboniIcons.OutlinedAddCircleOutline),
            NavItemSpec(UmboniTab.REPORTS, UmboniIcons.FilledAssessment, UmboniIcons.OutlinedAssessment),
            NavItemSpec(UmboniTab.SETTINGS, Icons.Filled.Settings, Icons.Outlined.Settings)
        )
    }
    val navItems = remember(state.isAuthoritativeInitiator) {
        val visible = UmboniTab.visibleTabs(state.isAuthoritativeInitiator).toSet()
        allNavItems.filter { it.tab in visible }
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
                lockType = state.localLockType,
                onVerifyPin = viewModel::unlockWithPin,
                onRequestBiometric = { ctx, onErr -> viewModel.unlockWithBiometric(ctx, onErr) }
            )
        } else if (showPairing) {
            PairingScreen(
                state = state,
                blePermissions = viewModel.blePermissions(),
                wifiPermissions = viewModel.wifiDirectPermissions(),
                hasPermissions = viewModel::hasPermissions,
                onGenerateInvite = { method, targetEmail -> viewModel.generateInvite(method, targetEmail) },
                onLookupInvite = { code, creatorEmail -> viewModel.lookupInvite(code, creatorEmail) },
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
                onEmailVerificationComplete = onEmailAuthStateChanged,
                onDisconnectEmail = {
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = scope,
                        onBeforeSignOut = { viewModel.cancelListeners() },
                        onSignOutComplete = onEmailAuthStateChanged
                    )
                },
                onStartAutoPair = viewModel::startAutoPairing,
                onStopAutoPair = viewModel::stopAutoPairing,
                onClose = { onShowPairingChange(false) }
            )
        } else if (showChat) {
            ChatScreen(
                state = state,
                initialLinkedRecordId = chatLinkedRecordId,
                initialLinkedRecordLabel = chatLinkedRecordLabel,
                onSendMessage = { body, recId, recLabel, peerIp ->
                    viewModel.sendChatMessage(body, recId, recLabel, peerIp)
                },
                onSyncNow = { viewModel.flushQueueNow(silent = false) },
                onOpenPairing = {
                    showChat = false
                    onShowPairingChange(true)
                },
                onClose = {
                    showChat = false
                    chatLinkedRecordId = null
                    chatLinkedRecordLabel = null
                }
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
                                            if (state.isAuthoritativeInitiator) {
                                                recordInitialMode = mode
                                                currentTab = UmboniTab.RECORD
                                            }
                                        },
                                        onOpenPairing = { onShowPairingChange(true) },
                                        onRespondAdvance = { adv, status, exp, note, date ->
                                            viewModel.respondToAdvance(adv, status, exp, note, date)
                                        },
                                        onDeleteAdvance = viewModel::deleteAdvance,
                                        onRespondRoleTransfer = viewModel::respondToRoleTransfer,
                                        onSyncNow = { viewModel.flushQueueNow(silent = false) },
                                        onOpenChat = { recId, recLabel ->
                                            chatLinkedRecordId = recId
                                            chatLinkedRecordLabel = recLabel
                                            showChat = true
                                        }
                                    )

                                    UmboniTab.CALENDAR -> CalendarScreen(
                                        state = state,
                                        onEditAdvance = { adv, status, exp, note, date ->
                                            viewModel.respondToAdvance(adv, status, exp, note, date)
                                        },
                                        onDeleteAdvance = viewModel::deleteAdvance,
                                        onDeleteDailyActivity = viewModel::deleteDailyActivity
                                    )

                                    UmboniTab.RECORD -> {
                                        if (state.isAuthoritativeInitiator) {
                                            RecordScreen(
                                                state = state,
                                                initialMode = recordInitialMode,
                                                onInitiateAdvance = { shared, priv, dateIso, status ->
                                                    viewModel.initiateAdvance(shared, priv, dateIso, status)
                                                },
                                                onLogDailyActivity = viewModel::logDailyActivity
                                            )
                                        } else {
                                            HomeScreen(
                                                state = state,
                                                onNavigateToRecord = {},
                                                onOpenPairing = { onShowPairingChange(true) },
                                                onRespondAdvance = { _, _, _, _, _ -> },
                                                onDeleteAdvance = {},
                                                onRespondRoleTransfer = viewModel::respondToRoleTransfer,
                                                onSyncNow = { viewModel.flushQueueNow(silent = false) },
                                                onOpenChat = { recId, recLabel ->
                                                    chatLinkedRecordId = recId
                                                    chatLinkedRecordLabel = recLabel
                                                    showChat = true
                                                }
                                            )
                                        }
                                    }

                                    UmboniTab.REPORTS -> ReportsScreen(
                                        advancesCount = state.advances.size + state.dailyActivities.size,
                                        isReadOnlyCompanion = !state.isAuthoritativeInitiator,
                                        buildReport = viewModel::buildReport,
                                        onMessage = { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    )

                                    UmboniTab.SETTINGS -> SettingsScreen(
                                        state = state,
                                        onOpenPairing = { onShowPairingChange(true) },
                                        onUpdateDisplayName = viewModel::updateDisplayName,
                                        onUpdateGender = viewModel::updateGender,
                                        onUpdateAvatar = viewModel::updateAvatar,
                                        onUpdateThemePreset = viewModel::updateThemePreset,
                                        onUpdatePalette = viewModel::updateColorPalette,
                                        onUpdateThemeMode = viewModel::updateThemeMode,
                                        onUpdateCustomColors = viewModel::updateCustomColors,
                                        onUpdateFontScale = viewModel::updateFontScale,
                                        onUpdateNotifications = viewModel::updateNotificationPrefs,
                                        onEnablePin = viewModel::enablePin,
                                        onEnablePassword = viewModel::enablePassword,
                                        onDisablePin = viewModel::disablePin,
                                        onToggleBiometric = viewModel::toggleBiometric,
                                        onLockNow = viewModel::lockNow,
                                        onSyncNow = { viewModel.flushQueueNow(silent = false) },
                                        onBuildBackupJson = viewModel::buildBackupSnapshotJson,
                                        onRequestRoleTransfer = viewModel::requestRoleTransfer,
                                        onRespondRoleTransfer = viewModel::respondToRoleTransfer,
                                        onMessage = { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        },
                                        onCheckSupabaseHealth = viewModel::checkSupabaseHealth,
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onBeforeSignOut = { viewModel.cancelListeners() },
                                                onSignOutComplete = onEmailAuthStateChanged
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
