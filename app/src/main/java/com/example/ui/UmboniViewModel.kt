package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.connectivity.AutoPairOrchestrator
import com.example.data.connectivity.AutoPairStatus
import com.example.data.connectivity.ConnectivityStatus
import com.example.data.connectivity.LocalChatPayload
import com.example.data.connectivity.NearbyPeer
import com.example.data.connectivity.PairingManager
import com.example.data.export.ReportAnalytics
import com.example.data.export.ReportSummary
import com.example.data.local.AdvanceEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DailyActivityEntity
import com.example.data.local.PairEntity
import com.example.data.model.AdvanceStatus
import com.example.data.model.ColorPaletteOption
import com.example.data.model.ConnectionMethod
import com.example.data.model.DailyActivityType
import com.example.data.model.GenderOption
import com.example.data.model.PairInviteDoc
import com.example.data.model.PairStatus
import com.example.data.model.ReportPeriod
import com.example.data.model.RolePreference
import com.example.data.model.RoleTransferRequestDoc
import com.example.data.model.RoleTransferStatus
import com.example.data.model.ThemeModeOption
import com.example.data.model.ThemePreset
import com.example.data.model.UserProfile
import com.example.data.remote.SupabaseConfigState
import com.example.data.remote.SupabaseSyncClient
import com.example.data.remote.UmboniRepository
import com.example.data.security.LocalLockType
import com.example.data.security.UmboniSecurityManager
import com.example.notifications.UmboniNotifier
import java.util.UUID
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class UmboniTab(val label: String) {
    HOME("Home"),
    CALENDAR("Calendar"),
    RECORD("Record"),
    REPORTS("Reports"),
    SETTINGS("Settings");

    companion object {
        fun visibleTabs(isAuthoritativeInitiator: Boolean): List<UmboniTab> =
            if (isAuthoritativeInitiator) entries.toList()
            else listOf(HOME, CALENDAR, REPORTS, SETTINGS)
    }
}

data class UmboniUiState(
    val userId: String = "",
    val profile: UserProfile = UserProfile(),
    val activePair: PairEntity? = null,
    val allPairs: List<PairEntity> = emptyList(),
    val advances: List<AdvanceEntity> = emptyList(),
    val dailyActivities: List<DailyActivityEntity> = emptyList(),
    val myInvites: List<PairInviteDoc> = emptyList(),
    val roleTransferRequests: List<RoleTransferRequestDoc> = emptyList(),
    val pendingSyncCount: Int = 0,
    val connectivity: ConnectivityStatus = ConnectivityStatus(),
    val nearbyPeers: List<NearbyPeer> = emptyList(),
    val isLocked: Boolean = false,
    val isPinEnabled: Boolean = false,
    val localLockType: LocalLockType = LocalLockType.NONE,
    val isBiometricEnabled: Boolean = false,
    val isCloudSignedIn: Boolean = false,
    val verifiedEmail: String? = null,
    val activeInviteCode: String? = null,
    val lookedUpInvite: PairInviteDoc? = null,
    val isSyncing: Boolean = false,
    val lastSyncMessage: String? = null,
    val lastSyncedAtMillis: Long? = null,
    val errorMessage: String? = null,
    val chatMessages: List<ChatMessageEntity> = emptyList(),
    val autoPairStatus: AutoPairStatus = AutoPairStatus(),
    val supabaseConfig: SupabaseConfigState = SupabaseConfigState(
        isConfigured = false,
        isSafePublicKey = true,
        statusLabel = "Not configured — local offline mode active"
    ),
    val supabaseHealthNote: String? = null
) {
    /**
     * Authoritative role enforcement (Flo-style):
     * - When paired (ACTIVE), strictly derived from pairs/{pairId}.initiatorUid == userId.
     * - When unpaired, strictly derived from BuildConfig.DEFAULT_ROLE (variant identity).
     * Never controlled by a mutable UI toggle or gender setting.
     */
    val authoritativeRole: RolePreference
        get() = if (activePair != null && activePair.status == PairStatus.ACTIVE.name) {
            if (activePair.resolvedInitiatorUid() == userId) RolePreference.INITIATOR else RolePreference.RECEIVER
        } else {
            RolePreference.safeParse(BuildConfig.DEFAULT_ROLE)
        }

    val isAuthoritativeInitiator: Boolean
        get() = authoritativeRole == RolePreference.INITIATOR

    val rolePreference: RolePreference
        get() = authoritativeRole

    val genderOption: GenderOption
        get() = GenderOption.safeParse(profile.gender)

    val themePreset: ThemePreset
        get() = ThemePreset.safeParse(profile.themePreset)

    val colorPalette: ColorPaletteOption
        get() = ColorPaletteOption.safeParse(profile.colorPalette)

    val themeMode: ThemeModeOption
        get() = ThemeModeOption.safeParse(profile.themeMode)

    val partnerUid: String?
        get() = activePair?.let { if (it.partnerAUid == userId) it.partnerBUid else it.partnerAUid }

    val partnerName: String?
        get() = activePair?.let { if (it.partnerAUid == userId) it.partnerBName else it.partnerAName }

    val partnerRole: RolePreference?
        get() = activePair?.let {
            if (it.resolvedInitiatorUid() == userId) RolePreference.RECEIVER else RolePreference.INITIATOR
        }

    val pendingRoleTransfer: RoleTransferRequestDoc?
        get() = roleTransferRequests.firstOrNull { it.status == RoleTransferStatus.PENDING.name }
}

class UmboniViewModel(
    private val repository: UmboniRepository,
    private val security: UmboniSecurityManager,
    private val pairingManager: PairingManager,
    private val notifier: UmboniNotifier,
    private val currentUserId: String,
    private val initialDisplayName: String
) : ViewModel() {

    private val isCloudMode: Boolean = repository.isCloudAuthenticated()
    private val verifiedCloudEmail: String? = repository.currentVerifiedEmail()

    private val _profile = MutableStateFlow(
        security.loadLocalProfile(initialDisplayName.ifBlank { "Partner" })
    )
    private val _privateNotesMap = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _myInvites = MutableStateFlow<List<PairInviteDoc>>(emptyList())
    private val _roleTransferRequests = MutableStateFlow<List<RoleTransferRequestDoc>>(emptyList())
    private val _localLockType = MutableStateFlow(security.activeLockType())
    private val _isLocked = MutableStateFlow(security.isLockEnabled())
    private val _isPinEnabled = MutableStateFlow(security.isLockEnabled())
    private val _isBiometricEnabled = MutableStateFlow(security.isBiometricEnabled())
    private val _activeInviteCode = MutableStateFlow<String?>(null)
    private val _lookedUpInvite = MutableStateFlow<PairInviteDoc?>(null)
    private val _isSyncing = MutableStateFlow(false)
    private val _lastSyncMessage = MutableStateFlow<String?>(null)
    private val _lastSyncedAtMillis = MutableStateFlow<Long?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val supabaseClient = SupabaseSyncClient()
    private val autoPairOrchestrator = AutoPairOrchestrator()
    private val _supabaseHealthNote = MutableStateFlow<String?>(null)
    private var autoPairJob: Job? = null
    private var localChatServerJob: Job? = null

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val listenerJobs = mutableListOf<Job>()
    private var lastKnownAdvanceStatuses = mutableMapOf<String, String>()
    private var hasLoadedInitialAdvances = false

    val uiState: StateFlow<UmboniUiState> = combine(
        combine(_profile, repository.localPairs, repository.localAdvances, repository.localDailyActivities, repository.pendingQueueCount) { p, pairs, advs, days, q ->
            Quint(p, pairs, advs, days, q)
        },
        combine(_myInvites, pairingManager.status, pairingManager.discoveredPeers, _isLocked, _isPinEnabled) { inv, conn, peers, locked, pinOn ->
            Quint(inv, conn, peers, locked, pinOn)
        },
        combine(_isBiometricEnabled, _activeInviteCode, _lookedUpInvite, _isSyncing, _lastSyncMessage) { bio, code, looked, syncing, msg ->
            Quint(bio, code, looked, syncing, msg)
        },
        combine(_roleTransferRequests, _lastSyncedAtMillis, _errorMessage, _localLockType) { xfers, lastTs, err, lockType ->
            Quad(xfers, lastTs, err, lockType)
        },
        combine(repository.localChatMessages, autoPairOrchestrator.state, _supabaseHealthNote) { chat, autoPair, supaNote ->
            Triple(chat, autoPair, supaNote)
        }
    ) { a, b, c, d, e ->
        val activePair = a.second.firstOrNull { it.status == PairStatus.ACTIVE.name }
        val filteredChat = if (activePair != null) {
            e.first.filter { it.pairId == activePair.pairId || it.pairId == "local_only" }
        } else {
            e.first
        }
        UmboniUiState(
            userId = currentUserId,
            profile = a.first,
            activePair = activePair,
            allPairs = a.second,
            advances = a.third,
            dailyActivities = a.fourth,
            pendingSyncCount = a.fifth,
            myInvites = b.first,
            connectivity = b.second,
            nearbyPeers = b.third,
            isLocked = b.fourth,
            isPinEnabled = b.fifth,
            localLockType = d.fourth,
            isBiometricEnabled = c.first,
            isCloudSignedIn = isCloudMode,
            verifiedEmail = verifiedCloudEmail,
            activeInviteCode = c.second,
            lookedUpInvite = c.third,
            isSyncing = c.fourth,
            lastSyncMessage = c.fifth,
            roleTransferRequests = d.first,
            lastSyncedAtMillis = d.second,
            errorMessage = d.third,
            chatMessages = filteredChat,
            autoPairStatus = e.second,
            supabaseConfig = supabaseClient.inspectConfig(),
            supabaseHealthNote = e.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UmboniUiState(
            userId = currentUserId,
            profile = _profile.value,
            isLocked = _isLocked.value,
            isPinEnabled = _isPinEnabled.value,
            localLockType = _localLockType.value,
            isBiometricEnabled = _isBiometricEnabled.value,
            isCloudSignedIn = isCloudMode,
            verifiedEmail = verifiedCloudEmail,
            supabaseConfig = supabaseClient.inspectConfig()
        )
    )

    init {
        pairingManager.startNetworkMonitoring()
        bootstrapProfileAndListeners()
        startLocalChatListener()
        viewModelScope.launch {
            repository.localPairs.collect { pairs ->
                if (pairs.any { it.status == PairStatus.ACTIVE.name } && autoPairOrchestrator.state.value.isRunning) {
                    stopAutoPairing()
                }
            }
        }
    }

    private fun bootstrapProfileAndListeners() {
        viewModelScope.launch {
            if (!isCloudMode) {
                // Local-only entry: zero email sign-in or Firestore call required!
                _profile.value = security.loadLocalProfile(initialDisplayName)
                return@launch
            }
            val profileResult = repository.ensureProfileExists(currentUserId, initialDisplayName)
            profileResult.onSuccess { remote ->
                _profile.value = remote
                security.saveLocalProfileFields(
                    mapOf(
                        "displayName" to remote.displayName,
                        "gender" to remote.gender,
                        "avatarIndex" to remote.avatarIndex,
                        "themePreset" to remote.themePreset,
                        "colorPalette" to remote.colorPalette,
                        "themeMode" to remote.themeMode,
                        "customAccentHex" to remote.customAccentHex,
                        "customBgHex" to remote.customBgHex,
                        "fontScale" to remote.fontScale,
                        "discreetNotifications" to remote.discreetNotifications,
                        "notifyPartnerAdvance" to remote.notifyPartnerAdvance,
                        "notifyResponse" to remote.notifyResponse,
                        "notifyWithdraw" to remote.notifyWithdraw,
                        "notifySync" to remote.notifySync,
                        "notifyWeeklyReport" to remote.notifyWeeklyReport
                    )
                )
            }
            profileResult.onFailure { Log.w(TAG, "Profile bootstrap failed", it) }
            startCloudListeners()
            flushQueueNow(silent = true)
        }
    }

    private fun startCloudListeners() {
        cancelListeners()
        // 1. Profile
        listenerJobs += viewModelScope.launch {
            repository.observeProfile(currentUserId)
                .catch { handleStreamError("profile", it) }
                .collect { remote ->
                    if (remote != null) _profile.value = remote
                }
        }
        // 2. Private notes (strictly owner-only)
        listenerJobs += viewModelScope.launch {
            repository.observePrivateNotes(currentUserId)
                .catch { handleStreamError("private notes", it) }
                .collect { notes ->
                    _privateNotesMap.value = notes.associate { it.targetId to it.content }
                }
        }
        // 3. Pairs
        listenerJobs += viewModelScope.launch {
            repository.observeRemotePairs(currentUserId)
                .catch { handleStreamError("pairs", it) }
                .collect { pairs ->
                    repository.mergeRemotePairs(pairs)
                }
        }
        // 4. Shared advances (one-way: Initiator -> Receiver)
        listenerJobs += viewModelScope.launch {
            repository.observeRemoteAdvances(currentUserId)
                .catch { handleStreamError("advances", it) }
                .collect { docs ->
                    if (hasLoadedInitialAdvances) {
                        val p = _profile.value
                        docs.forEach { doc ->
                            val prev = lastKnownAdvanceStatuses[doc.advanceId]
                            if (prev == null && doc.receiverUid == currentUserId && p.notifyPartnerAdvance) {
                                notifier.showDiscreetNotification(
                                    doc.advanceId.hashCode(),
                                    "UMBONI",
                                    "${doc.initiatorName} shared a new activity update.",
                                    p.discreetNotifications
                                )
                            } else if (prev != null && prev != doc.status) {
                                when {
                                    doc.status == AdvanceStatus.ACCEPTED.name && p.notifyResponse ->
                                        notifier.showDiscreetNotification(
                                            doc.advanceId.hashCode(),
                                            "UMBONI",
                                            "Shared record updated: Accepted.",
                                            p.discreetNotifications
                                        )
                                    doc.status == AdvanceStatus.DECLINED.name && p.notifyResponse ->
                                        notifier.showDiscreetNotification(
                                            doc.advanceId.hashCode(),
                                            "UMBONI",
                                            "Shared record updated: Declined.",
                                            p.discreetNotifications
                                        )
                                    doc.status == AdvanceStatus.WITHDRAWN.name && p.notifyWithdraw ->
                                        notifier.showDiscreetNotification(
                                            doc.advanceId.hashCode(),
                                            "UMBONI",
                                            "Shared record updated: Withdrawn.",
                                            p.discreetNotifications
                                        )
                                }
                            }
                        }
                    }
                    lastKnownAdvanceStatuses = docs.associate { it.advanceId to it.status }.toMutableMap()
                    hasLoadedInitialAdvances = true
                    repository.mergeRemoteAdvances(docs, _privateNotesMap.value)
                    _lastSyncedAtMillis.value = System.currentTimeMillis()
                }
        }
        // 5. Daily activities (Receiver receives shared items only)
        listenerJobs += viewModelScope.launch {
            repository.observeRemoteDailyActivities(currentUserId)
                .catch { handleStreamError("daily activities", it) }
                .collect { docs ->
                    repository.mergeRemoteDailyActivities(docs, _privateNotesMap.value)
                    _lastSyncedAtMillis.value = System.currentTimeMillis()
                }
        }
        // 6. My invites
        listenerJobs += viewModelScope.launch {
            repository.observeMyInvites(currentUserId)
                .catch { handleStreamError("invites", it) }
                .collect { invites ->
                    _myInvites.value = invites
                }
        }
        // 7. Administrative role transfer requests
        listenerJobs += viewModelScope.launch {
            repository.observeRoleTransferRequests(currentUserId)
                .catch { handleStreamError("role transfers", it) }
                .collect { requests ->
                    _roleTransferRequests.value = requests
                }
        }
    }

    private fun handleStreamError(label: String, error: Throwable) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val msg = (fsError ?: error).message ?: "Unable to sync $label"
        Log.w(TAG, "Stream error on $label: $msg", fsError ?: error)
        _errorMessage.value = msg
    }

    fun cancelListeners() {
        listenerJobs.forEach { it.cancel() }
        listenerJobs.clear()
    }

    fun clearError() {
        _errorMessage.value = null
    }

    // ---- Sync ----
    fun flushQueueNow(silent: Boolean = false) {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                val activePair = uiState.value.activePair
                val flushed = repository.flushOfflineQueue(activePair)
                val chatSynced = syncPendingChatWithSupabase(activePair)
                pairingManager.updateLocalIp()
                _lastSyncedAtMillis.value = System.currentTimeMillis()
                val totalSynced = flushed + chatSynced
                if (totalSynced > 0) {
                    val msg = "Synchronized $totalSynced offline item(s)."
                    _lastSyncMessage.value = msg
                    _snackbarEvents.tryEmit(msg)
                    if (_profile.value.notifySync) {
                        notifier.showDiscreetNotification(101, "UMBONI", msg, _profile.value.discreetNotifications)
                    }
                } else if (!silent) {
                    val msg = if (uiState.value.isAuthoritativeInitiator) {
                        "All records synchronized."
                    } else {
                        "Companion view is up to date (read-only)."
                    }
                    _lastSyncMessage.value = msg
                    _snackbarEvents.tryEmit(msg)
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    // ---- Automatic 3-Attempt-Per-Method Pairing ----
    fun startAutoPairing() {
        if (uiState.value.activePair != null) {
            _snackbarEvents.tryEmit("Already paired — duplicate pairing prevented.")
            return
        }
        autoPairJob?.cancel()
        autoPairJob = viewModelScope.launch {
            val connectedMethod = autoPairOrchestrator.runUntilPaired(
                isAlreadyPaired = { uiState.value.activePair != null },
                tryMethodOnce = { method, _ ->
                    when (method) {
                        ConnectionMethod.BLE -> {
                            if (pairingManager.hasPermissions(pairingManager.requiredBlePermissions())) {
                                startBlePairing()
                            }
                            uiState.value.activePair != null
                        }
                        ConnectionMethod.WIFI_DIRECT -> {
                            if (pairingManager.hasPermissions(pairingManager.requiredWifiDirectPermissions())) {
                                startWifiDirectPairing()
                            }
                            uiState.value.activePair != null
                        }
                        ConnectionMethod.LOCAL_HOTSPOT -> {
                            pairingManager.updateLocalIp()
                            if (pairingManager.status.value.localIpAddress != null) {
                                startHotspotHost()
                            }
                            uiState.value.activePair != null
                        }
                        ConnectionMethod.QR_CODE -> {
                            if (uiState.value.isAuthoritativeInitiator && _activeInviteCode.value == null) {
                                generateInvite(ConnectionMethod.QR_CODE, null)
                            }
                            uiState.value.activePair != null
                        }
                        ConnectionMethod.INVITE_CODE -> {
                            if (uiState.value.isAuthoritativeInitiator && _activeInviteCode.value == null) {
                                generateInvite(ConnectionMethod.INVITE_CODE, null)
                            }
                            uiState.value.activePair != null
                        }
                        ConnectionMethod.GOOGLE_SIGN_IN,
                        ConnectionMethod.EMAIL_PAIRING,
                        ConnectionMethod.REMOTE_CLOUD -> {
                            uiState.value.activePair != null
                        }
                    }
                },
                maxCycles = 1
            )
            if (connectedMethod != null || uiState.value.activePair != null) {
                stopBlePairing()
                stopWifiDirectPairing()
                stopHotspotHost()
                _snackbarEvents.tryEmit("Pairing verified — alternative discovery methods stopped.")
            }
        }
    }

    fun stopAutoPairing() {
        autoPairJob?.cancel()
        autoPairJob = null
        autoPairOrchestrator.stop()
        stopBlePairing()
        stopWifiDirectPairing()
        stopHotspotHost()
    }

    // ---- Private Chat (Offline LAN + Optional Supabase Sync) ----
    private fun startLocalChatListener() {
        localChatServerJob?.cancel()
        localChatServerJob = viewModelScope.launch {
            pairingManager.startLocalChatServer(expectedPairId = null) { payload ->
                val activePairId = uiState.value.activePair?.pairId
                if (activePairId != null && payload.pairId != activePairId && payload.pairId != "local_only") {
                    return@startLocalChatServer
                }
                viewModelScope.launch {
                    val entity = ChatMessageEntity(
                        messageId = payload.messageId,
                        pairId = payload.pairId,
                        senderUid = payload.senderUid,
                        senderName = payload.senderName,
                        body = payload.body,
                        linkedRecordId = payload.linkedRecordId,
                        linkedRecordLabel = payload.linkedRecordLabel,
                        sentAtMillis = payload.sentAtMillis,
                        deliveryStatus = "DELIVERED",
                        syncStatus = "SYNCED",
                        isFromMe = payload.senderUid == currentUserId
                    )
                    repository.upsertChatMessage(entity)
                    if (_profile.value.notifyPartnerAdvance) {
                        notifier.showDiscreetNotification(
                            payload.messageId.hashCode(),
                            "UMBONI",
                            "New private message from ${payload.senderName}.",
                            _profile.value.discreetNotifications
                        )
                    }
                }
            }
        }
    }

    fun sendChatMessage(
        body: String,
        linkedRecordId: String? = null,
        linkedRecordLabel: String? = null,
        peerIpOverride: String? = null
    ) {
        val cleanBody = body.trim().take(1500)
        if (cleanBody.isEmpty()) return
        val state = uiState.value
        val pairId = state.activePair?.pairId ?: "local_only"
        val messageId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val now = System.currentTimeMillis()
        val initial = ChatMessageEntity(
            messageId = messageId,
            pairId = pairId,
            senderUid = currentUserId,
            senderName = state.profile.displayName,
            body = cleanBody,
            linkedRecordId = linkedRecordId,
            linkedRecordLabel = linkedRecordLabel,
            sentAtMillis = now,
            deliveryStatus = "QUEUED",
            syncStatus = "PENDING_UPLOAD",
            isFromMe = true
        )
        viewModelScope.launch {
            repository.upsertChatMessage(initial)

            var delivered = false
            // 1. Try direct offline Wi-Fi/Hotspot LAN relay first (zero internet required)
            val lanResult = pairingManager.sendLocalChatMessage(
                LocalChatPayload(
                    messageId = messageId,
                    pairId = pairId,
                    senderUid = currentUserId,
                    senderName = state.profile.displayName,
                    linkedRecordId = linkedRecordId,
                    linkedRecordLabel = linkedRecordLabel,
                    sentAtMillis = now,
                    body = cleanBody
                ),
                explicitPeerIp = peerIpOverride
            )
            if (lanResult.isSuccess) {
                repository.updateChatDeliveryStatus(messageId, "DELIVERED", "SYNCED")
                delivered = true
            }

            // 2. Also attempt optional Supabase sync when configured & online
            if (supabaseClient.isConfigured() && pairingManager.checkOnline() && pairId != "local_only") {
                val supaRes = supabaseClient.pushChatMessage(initial, accessToken = null)
                if (supaRes.isSuccess) {
                    if (!delivered) {
                        repository.updateChatDeliveryStatus(messageId, "SENT", "SYNCED")
                    }
                }
            }
        }
    }

    private suspend fun syncPendingChatWithSupabase(activePair: PairEntity?): Int {
        if (!supabaseClient.isConfigured() || activePair == null || !pairingManager.checkOnline()) return 0
        var count = 0
        val pending = repository.getPendingChatMessages()
        for (msg in pending) {
            if (msg.pairId != activePair.pairId) continue
            val res = supabaseClient.pushChatMessage(msg, accessToken = null)
            if (res.isSuccess) {
                repository.updateChatDeliveryStatus(msg.messageId, "SENT", "SYNCED")
                count++
            }
        }
        val remote = supabaseClient.fetchChatMessages(activePair.pairId, currentUserId, accessToken = null)
        remote.onSuccess { list -> repository.upsertChatMessages(list) }
        return count
    }

    fun checkSupabaseHealth() {
        viewModelScope.launch {
            val res = supabaseClient.checkHealth(accessToken = null)
            _supabaseHealthNote.value = res.getOrElse { it.localizedMessage ?: "Supabase unreachable" }
            _snackbarEvents.tryEmit(_supabaseHealthNote.value.orEmpty())
        }
    }

    // ---- Advances (Flo-style: Authoritative Initiator ONLY) ----
    fun initiateAdvance(
        sharedNote: String,
        privateNote: String,
        dateIso: String = LocalDate.now().toString(),
        initialStatus: AdvanceStatus = AdvanceStatus.PENDING
    ) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Read-only companion mode: only the Initiator can record advances.")
            return
        }
        viewModelScope.launch {
            val result = repository.initiateAdvance(
                activePair = state.activePair,
                myUid = currentUserId,
                myName = state.profile.displayName,
                sharedNote = sharedNote,
                privateNote = privateNote,
                dateIso = dateIso,
                initialStatus = initialStatus
            )
            result.onSuccess {
                val msg = if (state.activePair == null) {
                    "Advance saved locally. Pair with your companion to sync."
                } else {
                    "Advance recorded and synced to companion."
                }
                _lastSyncedAtMillis.value = System.currentTimeMillis()
                _snackbarEvents.tryEmit(msg)
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to record advance.")
            }
        }
    }

    fun respondToAdvance(
        advance: AdvanceEntity,
        newStatus: AdvanceStatus,
        explanation: String?,
        editedSharedNote: String? = null,
        editedDateIso: String? = null
    ) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Read-only companion mode: cannot modify records.")
            return
        }
        viewModelScope.launch {
            val result = repository.respondToAdvance(
                activePair = state.activePair,
                myUid = currentUserId,
                advance = advance,
                newStatus = newStatus,
                explanation = explanation,
                editedSharedNote = editedSharedNote,
                editedDateIso = editedDateIso
            )
            result.onSuccess {
                val label = when (newStatus) {
                    AdvanceStatus.ACCEPTED -> "Record updated: Accepted."
                    AdvanceStatus.DECLINED -> "Record updated: Declined."
                    AdvanceStatus.WITHDRAWN -> "Record updated: Withdrawn (preserved in history)."
                    AdvanceStatus.PENDING -> "Record updated: Pending."
                    AdvanceStatus.ADVANCED -> "Record updated."
                }
                _lastSyncedAtMillis.value = System.currentTimeMillis()
                _snackbarEvents.tryEmit(label)
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not update advance.")
            }
        }
    }

    fun deleteAdvance(advance: AdvanceEntity) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Read-only companion mode: cannot delete records.")
            return
        }
        viewModelScope.launch {
            repository.deleteAdvance(state.activePair, currentUserId, advance)
                .onSuccess { _snackbarEvents.tryEmit("Advance record deleted.") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not delete advance.") }
        }
    }

    // ---- Daily Activity (Authoritative Initiator ONLY) ----
    fun logDailyActivity(
        dateIso: String,
        activityType: DailyActivityType,
        shareWithPartner: Boolean,
        privateNote: String
    ) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Read-only companion mode: only the Initiator can log daily activity.")
            return
        }
        viewModelScope.launch {
            val result = repository.logDailyActivity(
                myUid = currentUserId,
                myName = state.profile.displayName,
                activePair = state.activePair,
                dateIso = dateIso,
                activityType = activityType,
                shareWithPartner = shareWithPartner,
                privateNote = privateNote
            )
            result.onSuccess {
                _lastSyncedAtMillis.value = System.currentTimeMillis()
                _snackbarEvents.tryEmit("${activityType.label} logged for $dateIso.")
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to save daily activity.")
            }
        }
    }

    fun deleteDailyActivity(activity: DailyActivityEntity) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Read-only companion mode: cannot delete records.")
            return
        }
        viewModelScope.launch {
            repository.deleteDailyActivity(state.activePair, currentUserId, activity)
                .onSuccess { _snackbarEvents.tryEmit("Daily record deleted.") }
                .onFailure { _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not delete daily record.") }
        }
    }

    // ---- Administrative Role Transfer (Mutual Approval) ----
    fun buildBackupSnapshotJson(): String {
        val state = uiState.value
        return repository.buildBackupSnapshotJson(state.activePair, state.advances, state.dailyActivities)
    }

    fun requestRoleTransfer(backupConfirmed: Boolean, reason: String) {
        val state = uiState.value
        val pair = state.activePair ?: run {
            _snackbarEvents.tryEmit("Pair with your partner first before transferring roles.")
            return
        }
        viewModelScope.launch {
            repository.createRoleTransferRequest(pair, currentUserId, backupConfirmed, reason)
                .onSuccess {
                    _snackbarEvents.tryEmit("Role transfer request sent. Partner must explicitly approve.")
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not create role transfer request.")
                }
        }
    }

    fun respondToRoleTransfer(request: RoleTransferRequestDoc, approve: Boolean) {
        val state = uiState.value
        val pair = state.activePair ?: return
        viewModelScope.launch {
            if (approve) {
                repository.approveAndCompleteRoleTransfer(pair, request, currentUserId)
                    .onSuccess {
                        _snackbarEvents.tryEmit("Role transfer approved! History and attribution preserved.")
                    }
                    .onFailure {
                        _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not complete role transfer.")
                    }
            } else {
                val isRequester = request.requestedByUid == currentUserId
                repository.cancelOrDeclineRoleTransfer(request, cancel = isRequester)
                    .onSuccess {
                        _snackbarEvents.tryEmit(if (isRequester) "Role transfer cancelled." else "Role transfer declined.")
                    }
                    .onFailure {
                        _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not update role transfer.")
                    }
            }
        }
    }

    // ---- Pairing ----
    fun generateInvite(
        method: ConnectionMethod = ConnectionMethod.QR_CODE,
        expectedPartnerEmail: String? = null
    ) {
        val state = uiState.value
        if (!state.isAuthoritativeInitiator) {
            _snackbarEvents.tryEmit("Enter the Initiator's invitation code here to pair as Receiver companion.")
            return
        }
        viewModelScope.launch {
            repository.createPairInvite(state.profile.displayName, RolePreference.INITIATOR, method, expectedPartnerEmail)
                .onSuccess { code ->
                    _activeInviteCode.value = code
                    val msg = when {
                        method == ConnectionMethod.EMAIL_PAIRING ->
                            "Email-bound invite $code ready for ${expectedPartnerEmail?.trim()?.lowercase()} (expires in 1 hour)."
                        method == ConnectionMethod.GOOGLE_SIGN_IN ->
                            "Google-verified invite $code ready (expires in 1 hour; mutual approval required)."
                        !isCloudMode ->
                            "Local temporary pairing code $code ready (expires in 1 hour, no account required)."
                        else ->
                            "Temporary invitation code $code ready (expires in 1 hour)."
                    }
                    _snackbarEvents.tryEmit(msg)
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not create invite.")
                }
        }
    }

    fun lookupInvite(code: String, expectedCreatorEmail: String? = null) {
        viewModelScope.launch {
            repository.lookupInvite(code, expectedCreatorEmail)
                .onSuccess { doc ->
                    _lookedUpInvite.value = doc
                    if (doc == null) {
                        _snackbarEvents.tryEmit("No open invitation found for that code.")
                    }
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Invalid code.")
                }
        }
    }

    fun clearLookedUpInvite() {
        _lookedUpInvite.value = null
    }

    fun respondToInvite(invite: PairInviteDoc, accept: Boolean) {
        val state = uiState.value
        viewModelScope.launch {
            repository.respondToInvite(invite, accept, state.profile.displayName, state.rolePreference)
                .onSuccess {
                    _lookedUpInvite.value = null
                    _snackbarEvents.tryEmit(if (accept) "Paired with ${invite.creatorName}!" else "Invitation declined.")
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not update invitation.")
                }
        }
    }

    fun cancelInvite(code: String) {
        viewModelScope.launch {
            repository.cancelInvite(code)
                .onSuccess {
                    if (_activeInviteCode.value == code) _activeInviteCode.value = null
                    _snackbarEvents.tryEmit("Invitation cancelled.")
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not cancel invitation.")
                }
        }
    }

    fun disconnectOrRevokePair(pairId: String, revoke: Boolean) {
        viewModelScope.launch {
            val target = if (revoke) PairStatus.REVOKED else PairStatus.DISCONNECTED
            repository.updatePairStatus(pairId, target)
                .onSuccess {
                    _snackbarEvents.tryEmit(if (revoke) "Access revoked." else "Partner disconnected.")
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Failed to update connection.")
                }
        }
    }

    fun startBlePairing() {
        viewModelScope.launch {
            val code = if (uiState.value.isAuthoritativeInitiator) {
                _activeInviteCode.value ?: run {
                    val res = repository.createPairInvite(
                        _profile.value.displayName,
                        RolePreference.INITIATOR,
                        ConnectionMethod.BLE
                    )
                    res.getOrNull()?.also { _activeInviteCode.value = it } ?: "UMB-LOCAL"
                }
            } else {
                "UMB-RECV"
            }
            pairingManager.startBleDiscoveryAndAdvertise(code)
        }
    }

    fun stopBlePairing() = pairingManager.stopBle()

    fun startWifiDirectPairing() = pairingManager.startWifiDirectDiscovery()

    fun stopWifiDirectPairing() = pairingManager.stopWifiDirect()

    fun startHotspotHost() {
        viewModelScope.launch {
            val code = if (uiState.value.isAuthoritativeInitiator) {
                _activeInviteCode.value ?: run {
                    val res = repository.createPairInvite(
                        _profile.value.displayName,
                        RolePreference.INITIATOR,
                        ConnectionMethod.LOCAL_HOTSPOT
                    )
                    res.getOrNull()?.also { _activeInviteCode.value = it } ?: "UMB-LAN"
                }
            } else {
                "UMB-RECV"
            }
            pairingManager.hostLocalHotspotHandshake(code, _profile.value.displayName) { partnerCode ->
                lookupInvite(partnerCode)
            }
        }
    }

    fun connectHotspotPeer(ipAddress: String) {
        viewModelScope.launch {
            val myCode = _activeInviteCode.value ?: "UMB-LAN"
            pairingManager.connectLocalHotspotPeer(ipAddress, myCode, _profile.value.displayName)
                .onSuccess { partnerCode ->
                    _snackbarEvents.tryEmit("Received partner code $partnerCode via Local Wi-Fi.")
                    lookupInvite(partnerCode)
                }
                .onFailure {
                    _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not connect to local IP.")
                }
        }
    }

    fun stopHotspotHost() = pairingManager.stopHotspotServer()

    fun blePermissions() = pairingManager.requiredBlePermissions()
    fun wifiDirectPermissions() = pairingManager.requiredWifiDirectPermissions()
    fun hasPermissions(perms: Array<String>) = pairingManager.hasPermissions(perms)

    // ---- Profile, Theme & Notifications (persisted locally + synced when cloud pairing is active) ----
    private fun saveProfileChange(fields: Map<String, Any?>) {
        security.saveLocalProfileFields(fields)
        if (isCloudMode) {
            viewModelScope.launch { repository.updateProfileFields(fields) }
        }
    }

    fun updateDisplayName(name: String) {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return
        _profile.value = _profile.value.copy(displayName = clean)
        saveProfileChange(mapOf("displayName" to clean))
    }

    fun updateGender(gender: GenderOption) {
        _profile.value = _profile.value.copy(gender = gender.name)
        saveProfileChange(mapOf("gender" to gender.name))
    }

    fun updateRolePreference(@Suppress("UNUSED_PARAMETER") role: RolePreference) {
        _snackbarEvents.tryEmit(
            "Role authority is enforced by the paired record. Use Role Transfer below for mutual-approval changes."
        )
    }

    fun updateAvatar(index: Int) {
        val safe = index.coerceIn(0, 5)
        _profile.value = _profile.value.copy(avatarIndex = safe.toLong())
        saveProfileChange(mapOf("avatarIndex" to safe.toLong()))
    }

    fun updateThemePreset(preset: ThemePreset) {
        _profile.value = _profile.value.copy(themePreset = preset.name)
        saveProfileChange(mapOf("themePreset" to preset.name))
    }

    fun updateColorPalette(palette: ColorPaletteOption) {
        _profile.value = _profile.value.copy(colorPalette = palette.name)
        saveProfileChange(mapOf("colorPalette" to palette.name))
    }

    fun updateThemeMode(mode: ThemeModeOption) {
        _profile.value = _profile.value.copy(themeMode = mode.name)
        saveProfileChange(mapOf("themeMode" to mode.name))
    }

    fun updateCustomColors(accentHex: String?, bgHex: String?) {
        val validAccent = accentHex?.takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) }
        val validBg = bgHex?.takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) }
        _profile.value = _profile.value.copy(
            themePreset = ThemePreset.CUSTOM.name,
            colorPalette = ColorPaletteOption.CUSTOM.name,
            customAccentHex = validAccent ?: _profile.value.customAccentHex,
            customBgHex = validBg ?: _profile.value.customBgHex
        )
        val map = mutableMapOf<String, Any?>(
            "themePreset" to ThemePreset.CUSTOM.name,
            "colorPalette" to ColorPaletteOption.CUSTOM.name
        )
        validAccent?.let { map["customAccentHex"] = it }
        validBg?.let { map["customBgHex"] = it }
        saveProfileChange(map)
    }

    fun updateFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.35f)
        _profile.value = _profile.value.copy(fontScale = clamped.toDouble())
        saveProfileChange(mapOf("fontScale" to clamped.toDouble()))
    }

    fun updateNotificationPrefs(
        discreet: Boolean = _profile.value.discreetNotifications,
        partnerAdvance: Boolean = _profile.value.notifyPartnerAdvance,
        response: Boolean = _profile.value.notifyResponse,
        withdraw: Boolean = _profile.value.notifyWithdraw,
        sync: Boolean = _profile.value.notifySync,
        weeklyReport: Boolean = _profile.value.notifyWeeklyReport
    ) {
        _profile.value = _profile.value.copy(
            discreetNotifications = discreet,
            notifyPartnerAdvance = partnerAdvance,
            notifyResponse = response,
            notifyWithdraw = withdraw,
            notifySync = sync,
            notifyWeeklyReport = weeklyReport
        )
        saveProfileChange(
            mapOf(
                "discreetNotifications" to discreet,
                "notifyPartnerAdvance" to partnerAdvance,
                "notifyResponse" to response,
                "notifyWithdraw" to withdraw,
                "notifySync" to sync,
                "notifyWeeklyReport" to weeklyReport
            )
        )
    }

    // ---- Local PIN, Password & Biometric Security ----
    fun enablePin(pin: String): Boolean {
        return try {
            security.setPin(pin)
            _localLockType.value = LocalLockType.PIN
            _isPinEnabled.value = true
            _snackbarEvents.tryEmit("PIN lock enabled.")
            true
        } catch (e: Exception) {
            _snackbarEvents.tryEmit(e.localizedMessage ?: "Invalid PIN.")
            false
        }
    }

    fun enablePassword(password: String): Boolean {
        return try {
            security.setPassword(password)
            _localLockType.value = LocalLockType.PASSWORD
            _isPinEnabled.value = true
            _snackbarEvents.tryEmit("Password lock enabled.")
            true
        } catch (e: Exception) {
            _snackbarEvents.tryEmit(e.localizedMessage ?: "Password must be 6 to 64 characters.")
            false
        }
    }

    fun disablePin() {
        security.clearPin()
        _localLockType.value = LocalLockType.NONE
        _isPinEnabled.value = false
        _isBiometricEnabled.value = false
        _isLocked.value = false
        _snackbarEvents.tryEmit("Local lock removed.")
    }

    fun toggleBiometric(enabled: Boolean) {
        if (!_isPinEnabled.value && enabled) {
            _snackbarEvents.tryEmit("Set a PIN or password first as your secure fallback.")
            return
        }
        security.setBiometricEnabled(enabled)
        _isBiometricEnabled.value = enabled
    }

    fun unlockWithPin(secret: String): Boolean {
        val ok = security.verifyCredential(secret)
        if (ok) _isLocked.value = false
        return ok
    }

    fun unlockWithBiometric(activityContext: android.content.Context, onError: (String) -> Unit) {
        security.promptBiometricUnlock(
            activityContext = activityContext,
            onSuccess = { _isLocked.value = false },
            onError = onError
        )
    }

    fun lockNow() {
        if (_isPinEnabled.value) _isLocked.value = true
    }

    // ---- Reports ----
    fun buildReport(period: ReportPeriod, anchorDate: LocalDate = LocalDate.now()): ReportSummary {
        val s = uiState.value
        return ReportAnalytics.buildSummary(
            period = period,
            anchorDate = anchorDate,
            myUid = currentUserId,
            myName = s.profile.displayName,
            partnerUid = s.partnerUid,
            partnerName = s.partnerName,
            advances = s.advances,
            dailyActivities = s.dailyActivities
        )
    }

    override fun onCleared() {
        super.onCleared()
        autoPairJob?.cancel()
        localChatServerJob?.cancel()
        cancelListeners()
        pairingManager.release()
    }

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private data class Quint<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private companion object {
        const val TAG = "UmboniVM"
    }
}
