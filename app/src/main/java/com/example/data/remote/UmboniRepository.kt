package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AdvanceEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DailyActivityEntity
import com.example.data.local.OfflineSyncQueueEntity
import com.example.data.local.PairEntity
import com.example.data.local.UmboniDao
import com.example.data.model.AdvanceStatus
import com.example.data.model.ColorPaletteOption
import com.example.data.model.ConnectionMethod
import com.example.data.model.DailyActivityDoc
import com.example.data.model.DailyActivityType
import com.example.data.model.GenderOption
import com.example.data.model.InviteStatus
import com.example.data.model.PairConnectionDoc
import com.example.data.model.PairInviteDoc
import com.example.data.model.PairStatus
import com.example.data.model.PrivateNoteDoc
import com.example.data.model.RolePreference
import com.example.data.model.RoleTransferRequestDoc
import com.example.data.model.RoleTransferStatus
import com.example.data.model.SharedAdvanceDoc
import com.example.data.model.SyncStatus
import com.example.data.model.ThemeModeOption
import com.example.data.model.ThemePreset
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.security.SecureRandom
import java.time.LocalDate
import java.util.UUID

/**
 * Local-first, one-way Flo-style repository (Primary Initiator -> Read-Only Receiver)
 * backed by Room + Firebase Firestore.
 * Enforces:
 * - Single authoritative record ID per advance (never counted twice).
 * - Initiator-only writes for advances and shared daily logs; Receiver is strictly read-only.
 * - Strict isolation of private notes under /users/{uid}/privateNotes/{noteId}.
 * - Action-based status transitions and mutual-approval role transfers matching firestore.rules 1:1.
 * - Offline queueing and automatic sync replay.
 */
class UmboniRepository(
    private val db: FirebaseFirestore,
    private val dao: UmboniDao,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, dao: UmboniDao) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao
    )

    fun isCloudAuthenticated(): Boolean = auth.currentUser != null

    fun currentVerifiedEmail(): String? =
        auth.currentUser?.email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Optional email verification in Pairing is required for remote cloud sync.")
    }

    private fun isAuthoritativeInitiator(activePair: PairEntity?, myUid: String): Boolean {
        return if (activePair != null && activePair.status == PairStatus.ACTIVE.name) {
            activePair.resolvedInitiatorUid() == myUid
        } else {
            RolePreference.safeParse(BuildConfig.DEFAULT_ROLE) == RolePreference.INITIATOR
        }
    }

    private fun requireAuthoritativeInitiator(activePair: PairEntity?, myUid: String) {
        if (!isAuthoritativeInitiator(activePair, myUid)) {
            throw SecurityException("Read-only companion mode: only the Initiator can create, edit, or delete activity records.")
        }
    }

    // ---- Reactive local streams (instant offline-first UI) ----
    val localAdvances: Flow<List<AdvanceEntity>> = dao.observeAdvances()
    val localDailyActivities: Flow<List<DailyActivityEntity>> = dao.observeDailyActivities()
    val localPairs: Flow<List<PairEntity>> = dao.observePairs()
    val localChatMessages: Flow<List<ChatMessageEntity>> = dao.observeAllChatMessages()
    val pendingQueueCount: Flow<Int> = dao.observeQueue().map { it.size }

    suspend fun upsertChatMessage(message: ChatMessageEntity) {
        dao.upsertChatMessage(message)
    }

    suspend fun upsertChatMessages(messages: List<ChatMessageEntity>) {
        if (messages.isNotEmpty()) dao.upsertChatMessages(messages)
    }

    suspend fun getPendingChatMessages(): List<ChatMessageEntity> = dao.getPendingChatMessages()

    suspend fun updateChatDeliveryStatus(messageId: String, deliveryStatus: String, syncStatus: String) {
        dao.updateChatDeliveryStatus(messageId, deliveryStatus, syncStatus)
    }

    // ---- Reactive Firestore streams ----
    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeRemotePairs(userId: String): Flow<List<PairConnectionDoc>> = flow {
        val path = "pairs"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PairConnectionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRemoteAdvances(userId: String): Flow<List<SharedAdvanceDoc>> = flow {
        val path = "advances"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SharedAdvanceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRemoteDailyActivities(userId: String): Flow<List<DailyActivityDoc>> = flow {
        val path = "dailyActivities"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(DailyActivityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePrivateNotes(userId: String): Flow<List<PrivateNoteDoc>> = flow {
        val path = "users/$userId/privateNotes"
        emitAll(
            db.collection("users").document(userId).collection("privateNotes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PrivateNoteDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMyInvites(userId: String): Flow<List<PairInviteDoc>> = flow {
        val path = "pairInvites"
        emitAll(
            db.collection(path)
                .whereEqualTo("creatorUid", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PairInviteDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoleTransferRequests(userId: String): Flow<List<RoleTransferRequestDoc>> = flow {
        val path = "roleTransferRequests"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoleTransferRequestDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // ---- Sync incoming remote docs into local Room cache (one-way Initiator -> Receiver) ----
    suspend fun mergeRemotePairs(docs: List<PairConnectionDoc>) {
        val mapped = docs.map { doc ->
            PairEntity(
                pairId = doc.pairId,
                partnerAUid = doc.partnerAUid,
                partnerAName = doc.partnerAName,
                partnerARole = doc.partnerARole,
                partnerBUid = doc.partnerBUid,
                partnerBName = doc.partnerBName,
                partnerBRole = doc.partnerBRole,
                initiatorUid = doc.resolvedInitiatorUid(),
                receiverUid = doc.resolvedReceiverUid(),
                lastRoleTransferId = doc.lastRoleTransferId,
                status = doc.status,
                approvedByCsv = doc.approvedByUids.joinToString(","),
                connectionMethod = doc.connectionMethod,
                updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
            )
        }
        if (mapped.isNotEmpty()) dao.upsertPairs(mapped)
    }

    suspend fun mergeRemoteAdvances(docs: List<SharedAdvanceDoc>, privateNotesByTarget: Map<String, String>) {
        val merged = docs.map { doc ->
            val local = dao.getAdvanceById(doc.advanceId)
            val resolvedNote = privateNotesByTarget[doc.advanceId] ?: local?.privateNote
            val now = System.currentTimeMillis()
            AdvanceEntity(
                recordId = doc.advanceId,
                pairId = doc.pairId,
                initiatorUid = doc.initiatorUid,
                initiatorName = doc.initiatorName,
                receiverUid = doc.receiverUid,
                receiverName = doc.receiverName,
                status = doc.status,
                sharedNote = doc.sharedNote,
                privateNote = resolvedNote,
                responseExplanation = doc.responseExplanation,
                dateIso = doc.dateIso,
                eventTimeMillis = doc.eventTimeMillis,
                responseTimeMillis = doc.responseTimeMillis,
                updatedAtMillis = doc.updatedAt?.toDate()?.time ?: doc.eventTimeMillis,
                syncStatus = SyncStatus.SYNCED.name,
                lastSyncedAtMillis = now
            )
        }
        val remoteIds = docs.map { it.advanceId }.toSet()
        if (merged.isNotEmpty()) dao.upsertAdvances(merged)
        // Reconcile deletions pushed from the authoritative Initiator
        val existingLocal = dao.getAllAdvancesOnce()
        existingLocal.forEach { local ->
            if (local.pairId != "local_only" &&
                local.syncStatus == SyncStatus.SYNCED.name &&
                local.recordId !in remoteIds
            ) {
                dao.deleteAdvance(local.recordId)
            }
        }
    }

    suspend fun mergeRemoteDailyActivities(docs: List<DailyActivityDoc>, privateNotesByTarget: Map<String, String>) {
        val merged = docs.map { doc ->
            val local = dao.getDailyActivityById(doc.activityId)
            val resolvedNote = privateNotesByTarget[doc.activityId] ?: local?.privateNote
            DailyActivityEntity(
                recordId = doc.activityId,
                pairId = doc.pairId,
                ownerUid = doc.ownerUid,
                ownerName = doc.ownerName,
                dateIso = doc.dateIso,
                activityType = doc.activityType,
                shareWithPartner = doc.shareWithPartner,
                privateNote = resolvedNote,
                updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                syncStatus = SyncStatus.SYNCED.name
            )
        }
        val remoteIds = docs.map { it.activityId }.toSet()
        if (merged.isNotEmpty()) dao.upsertDailyActivities(merged)
        val existingLocal = dao.getAllDailyActivitiesOnce()
        existingLocal.forEach { local ->
            if (local.pairId != null &&
                local.syncStatus == SyncStatus.SYNCED.name &&
                local.recordId !in remoteIds
            ) {
                dao.deleteDailyActivity(local.recordId)
            }
        }
    }

    // ---- Profile mutations ----
    suspend fun ensureProfileExists(userId: String, defaultName: String): Result<UserProfile> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Account mismatch." }
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }
            val safeName = defaultName.trim().ifBlank { "Partner" }.take(60)
            val defaultRole = RolePreference.safeParse(BuildConfig.DEFAULT_ROLE).name
            val payload = mapOf(
                "userId" to uid,
                "displayName" to safeName,
                "gender" to GenderOption.PREFER_NOT_TO_SAY.name,
                "rolePreference" to defaultRole,
                "avatarIndex" to 0L,
                "themePreset" to ThemePreset.NEUTRAL.name,
                "colorPalette" to ColorPaletteOption.FOREST_GREEN.name,
                "themeMode" to ThemeModeOption.SYSTEM.name,
                "fontScale" to 1.0,
                "discreetNotifications" to true,
                "notifyPartnerAdvance" to true,
                "notifyResponse" to true,
                "notifyWithdraw" to true,
                "notifySync" to false,
                "notifyWeeklyReport" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(
                UserProfile(
                    docId = uid,
                    userId = uid,
                    displayName = safeName,
                    rolePreference = defaultRole
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileFields(fields: Map<String, Any?>): Result<Unit> {
        if (auth.currentUser == null) return Result.success(Unit)
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val sanitized = mutableMapOf<String, Any>()
            fields.forEach { (k, v) -> if (v != null) sanitized[k] = v }
            sanitized["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("users").document(uid).update(sanitized).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Pairing: Initiator generates invite; Receiver scans/enters & mutually approves ----
    suspend fun createPairInvite(
        displayName: String,
        rolePreference: RolePreference,
        method: ConnectionMethod = ConnectionMethod.QR_CODE,
        expectedPartnerEmail: String? = null
    ): Result<String> {
        var path = "pairInvites"
        return try {
            check(rolePreference == RolePreference.INITIATOR) {
                "Only the primary Initiator app can generate pairing invitations. Enter your partner's code here to pair."
            }
            val code = generateInviteCode()
            val normalizedTargetEmail = expectedPartnerEmail?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (method == ConnectionMethod.EMAIL_PAIRING) {
                require(normalizedTargetEmail != null && EMAIL_REGEX.matches(normalizedTargetEmail)) {
                    "Enter a valid email address to identify your partner."
                }
            }
            if (method == ConnectionMethod.GOOGLE_SIGN_IN && normalizedTargetEmail != null) {
                require(EMAIL_REGEX.matches(normalizedTargetEmail)) {
                    "Enter a valid partner Google email address, or leave blank."
                }
            }
            val needsCloudAuth = method == ConnectionMethod.EMAIL_PAIRING || method == ConnectionMethod.GOOGLE_SIGN_IN
            // Local-only mode: non-account methods generate a temporary offline pairing code/QR with zero login!
            if (auth.currentUser == null) {
                check(!needsCloudAuth) {
                    if (method == ConnectionMethod.GOOGLE_SIGN_IN) {
                        "Authenticate with Google inside the Google Sign-In pairing tab before creating a Google-verified invitation."
                    } else {
                        "Verify your email inside the Email ID pairing tab before creating an email-bound invitation."
                    }
                }
                return Result.success(code)
            }
            val uid = requireUserId()
            val myEmail = auth.currentUser?.email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && EMAIL_REGEX.matches(it) }
            if (needsCloudAuth) {
                require(myEmail != null && auth.currentUser?.isEmailVerified != false) {
                    "A verified Google account is required for ${method.label}."
                }
            }
            path = "pairInvites/$code"
            val expiresAt = System.currentTimeMillis() + INVITE_TTL_MILLIS
            val allowedMethod = when (method) {
                ConnectionMethod.REMOTE_CLOUD -> ConnectionMethod.QR_CODE.name
                else -> method.name
            }
            val payload = mutableMapOf<String, Any>(
                "creatorUid" to uid,
                "creatorName" to displayName.trim().ifBlank { "Partner" }.take(60),
                "creatorRole" to RolePreference.INITIATOR.name,
                "connectionMethod" to allowedMethod,
                "status" to InviteStatus.OPEN.name,
                "expiresAtMillis" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (needsCloudAuth && myEmail != null) {
                payload["creatorEmail"] = myEmail
            }
            if (normalizedTargetEmail != null && needsCloudAuth) {
                payload["targetEmail"] = normalizedTargetEmail
            }
            db.collection("pairInvites").document(code).set(payload).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun lookupInvite(
        rawCode: String,
        expectedCreatorEmail: String? = null
    ): Result<PairInviteDoc?> {
        val code = rawCode.trim().uppercase().replace(Regex("[^A-Z0-9\\-]"), "")
        if (code.length !in 4..32) return Result.failure(IllegalArgumentException("Enter a valid invitation code."))
        val path = "pairInvites/$code"
        return try {
            val uid = auth.currentUser?.uid
                ?: return Result.failure(
                    IllegalStateException(
                        "Offline code entered ($code). Use Bluetooth/Wi-Fi Direct/Hotspot directly nearby, or optionally verify your email in the Email tab for remote cloud pairing."
                    )
                )
            val snap = db.collection("pairInvites").document(code).get().await()
            if (!snap.exists()) return Result.success(null)
            val doc = snap.toObject(PairInviteDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.success(null)

            if (doc.creatorUid == uid) {
                return Result.failure(IllegalArgumentException("You cannot pair with your own invitation code."))
            }
            if (doc.status != InviteStatus.OPEN.name) {
                return Result.failure(IllegalStateException("This invitation code has already been used or closed."))
            }
            if (doc.expiresAtMillis < System.currentTimeMillis()) {
                return Result.failure(IllegalStateException("This temporary invitation code has expired. Generate a fresh code."))
            }
            val expectedFromUser = expectedCreatorEmail?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (expectedFromUser != null) {
                if (!EMAIL_REGEX.matches(expectedFromUser)) {
                    return Result.failure(IllegalArgumentException("Enter a valid partner email address."))
                }
                val actualCreatorEmail = doc.creatorEmail?.trim()?.lowercase()
                if (actualCreatorEmail == null || actualCreatorEmail != expectedFromUser) {
                    return Result.failure(
                        SecurityException("This invitation code does not match the partner email '$expectedFromUser'.")
                    )
                }
            }
            val targetEmail = doc.targetEmail?.trim()?.lowercase()
            if (!targetEmail.isNullOrEmpty() && doc.creatorUid != uid) {
                val myEmail = auth.currentUser?.email?.trim()?.lowercase()
                if (myEmail == null || myEmail != targetEmail) {
                    return Result.failure(
                        SecurityException("This invitation is reserved for $targetEmail. Verify that account inside Google Sign-In or Email ID pairing first.")
                    )
                }
            }
            Result.success(doc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun respondToInvite(
        invite: PairInviteDoc,
        accept: Boolean,
        myDisplayName: String,
        myRole: RolePreference
    ): Result<String?> {
        val inviteCode = invite.inviteCode
        return try {
            val uid = requireUserId()
            require(invite.creatorUid != uid) { "You cannot accept your own invitation." }
            require(invite.status == InviteStatus.OPEN.name) { "This invitation is no longer open." }
            val targetEmail = invite.targetEmail?.trim()?.lowercase()
            if (!targetEmail.isNullOrEmpty()) {
                val myEmail = auth.currentUser?.email?.trim()?.lowercase()
                require(myEmail != null && myEmail == targetEmail) {
                    "This email-verified invitation is restricted to $targetEmail."
                }
            }
            if (accept && invite.expiresAtMillis < System.currentTimeMillis()) {
                return Result.failure(IllegalStateException("This invitation code has expired. Generate a fresh code."))
            }
            if (accept) {
                val alreadyActive = dao.observePairs().first().any { it.status == PairStatus.ACTIVE.name }
                if (alreadyActive) {
                    return Result.failure(
                        IllegalStateException("An active pairing already exists. Disconnect or revoke your current pair first to prevent duplicate connections.")
                    )
                }
            }
            val safeMyName = myDisplayName.trim().ifBlank { "Partner" }.take(60)
            if (!accept) {
                db.collection("pairInvites").document(inviteCode).update(
                    mapOf(
                        "status" to InviteStatus.DECLINED.name,
                        "responderUid" to uid,
                        "responderName" to safeMyName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                return Result.success(null)
            }

            // Create mutually consented Flo-style pair record: creator is Initiator, responder is Read-Only Receiver
            val pairId = "pair_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val pairPayload = mapOf(
                "memberUids" to listOf(invite.creatorUid, uid),
                "partnerAUid" to invite.creatorUid,
                "partnerAName" to invite.creatorName.take(60),
                "partnerARole" to RolePreference.INITIATOR.name,
                "partnerBUid" to uid,
                "partnerBName" to safeMyName,
                "partnerBRole" to RolePreference.RECEIVER.name,
                "initiatorUid" to invite.creatorUid,
                "receiverUid" to uid,
                "status" to PairStatus.ACTIVE.name,
                "approvedByUids" to listOf(invite.creatorUid, uid),
                "connectionMethod" to invite.connectionMethod,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("pairs").document(pairId).set(pairPayload).await()
            db.collection("pairInvites").document(inviteCode).update(
                mapOf(
                    "status" to InviteStatus.ACCEPTED.name,
                    "responderUid" to uid,
                    "responderName" to safeMyName,
                    "pairId" to pairId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("users").document(uid).update(
                mapOf(
                    "activePairId" to pairId,
                    "rolePreference" to RolePreference.RECEIVER.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            dao.upsertPair(
                PairEntity(
                    pairId = pairId,
                    partnerAUid = invite.creatorUid,
                    partnerAName = invite.creatorName,
                    partnerARole = RolePreference.INITIATOR.name,
                    partnerBUid = uid,
                    partnerBName = safeMyName,
                    partnerBRole = RolePreference.RECEIVER.name,
                    initiatorUid = invite.creatorUid,
                    receiverUid = uid,
                    status = PairStatus.ACTIVE.name,
                    approvedByCsv = "${invite.creatorUid},$uid",
                    connectionMethod = invite.connectionMethod,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(pairId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "pairInvites/$inviteCode")
            Result.failure(e)
        }
    }

    suspend fun cancelInvite(inviteCode: String): Result<Unit> {
        val path = "pairInvites/$inviteCode"
        return try {
            if (auth.currentUser == null) return Result.success(Unit)
            requireUserId()
            db.collection("pairInvites").document(inviteCode).update(
                mapOf(
                    "status" to InviteStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePairStatus(pairId: String, newStatus: PairStatus): Result<Unit> {
        val path = "pairs/$pairId"
        return try {
            requireUserId()
            db.collection("pairs").document(pairId).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Secure Administrative Role Transfer (Mutual Approval + Atomic Swap) ----
    suspend fun createRoleTransferRequest(
        activePair: PairEntity,
        myUid: String,
        backupConfirmed: Boolean,
        reason: String?
    ): Result<String> {
        val requestId = "xfer_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "roleTransferRequests/$requestId"
        return try {
            val uid = requireUserId()
            check(uid == myUid) { "Account mismatch." }
            check(activePair.status == PairStatus.ACTIVE.name) { "Pair must be active to transfer roles." }
            require(backupConfirmed) { "Please export or confirm a backup snapshot before requesting role transfer." }
            val currentInitiator = activePair.resolvedInitiatorUid()
            val currentReceiver = activePair.resolvedReceiverUid()
            val payload = mutableMapOf<String, Any>(
                "pairId" to activePair.pairId,
                "memberUids" to listOf(activePair.partnerAUid, activePair.partnerBUid),
                "fromInitiatorUid" to currentInitiator,
                "toInitiatorUid" to currentReceiver,
                "requestedByUid" to uid,
                "status" to RoleTransferStatus.PENDING.name,
                "approvedByUids" to listOf(uid),
                "backupConfirmed" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            reason?.trim()?.takeIf { it.isNotEmpty() }?.take(300)?.let { payload["reason"] = it }
            db.collection("roleTransferRequests").document(requestId).set(payload).await()
            Result.success(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelOrDeclineRoleTransfer(request: RoleTransferRequestDoc, cancel: Boolean): Result<Unit> {
        val path = "roleTransferRequests/${request.requestId}"
        return try {
            requireUserId()
            val targetStatus = if (cancel) RoleTransferStatus.CANCELLED.name else RoleTransferStatus.DECLINED.name
            db.collection("roleTransferRequests").document(request.requestId).update(
                mapOf(
                    "status" to targetStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun approveAndCompleteRoleTransfer(
        activePair: PairEntity,
        request: RoleTransferRequestDoc,
        myUid: String
    ): Result<Unit> {
        val path = "roleTransferRequests/${request.requestId}"
        return try {
            val uid = requireUserId()
            check(uid == myUid)
            check(uid != request.requestedByUid) { "Both partners must approve the role transfer." }
            check(request.status == RoleTransferStatus.PENDING.name) { "This transfer request is no longer pending." }
            val newInitiatorUid = request.toInitiatorUid
            val newReceiverUid = request.fromInitiatorUid
            val newPartnerARole = if (activePair.partnerAUid == newInitiatorUid) RolePreference.INITIATOR.name else RolePreference.RECEIVER.name
            val newPartnerBRole = if (activePair.partnerBUid == newInitiatorUid) RolePreference.INITIATOR.name else RolePreference.RECEIVER.name

            val batch = db.batch()
            val reqRef = db.collection("roleTransferRequests").document(request.requestId)
            val pairRef = db.collection("pairs").document(activePair.pairId)

            batch.update(
                reqRef,
                mapOf(
                    "status" to RoleTransferStatus.COMPLETED.name,
                    "approvedByUids" to listOf(request.requestedByUid, uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                pairRef,
                mapOf(
                    "initiatorUid" to newInitiatorUid,
                    "receiverUid" to newReceiverUid,
                    "partnerARole" to newPartnerARole,
                    "partnerBRole" to newPartnerBRole,
                    "lastRoleTransferId" to request.requestId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            dao.upsertPair(
                activePair.copy(
                    initiatorUid = newInitiatorUid,
                    receiverUid = newReceiverUid,
                    partnerARole = newPartnerARole,
                    partnerBRole = newPartnerBRole,
                    lastRoleTransferId = request.requestId,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun buildBackupSnapshotJson(
        pair: PairEntity?,
        advances: List<AdvanceEntity>,
        dailyActivities: List<DailyActivityEntity>
    ): String {
        val root = JSONObject()
        root.put("exportedAtMillis", System.currentTimeMillis())
        pair?.let {
            root.put(
                "pair",
                JSONObject().apply {
                    put("pairId", it.pairId)
                    put("initiatorUid", it.resolvedInitiatorUid())
                    put("receiverUid", it.resolvedReceiverUid())
                    put("status", it.status)
                }
            )
        }
        val advArr = org.json.JSONArray()
        advances.forEach { a ->
            advArr.put(
                JSONObject().apply {
                    put("recordId", a.recordId)
                    put("dateIso", a.dateIso)
                    put("initiatorUid", a.initiatorUid)
                    put("receiverUid", a.receiverUid)
                    put("status", a.status)
                    put("sharedNote", a.sharedNote ?: "")
                    put("responseExplanation", a.responseExplanation ?: "")
                }
            )
        }
        root.put("advances", advArr)
        val dayArr = org.json.JSONArray()
        dailyActivities.forEach { d ->
            dayArr.put(
                JSONObject().apply {
                    put("recordId", d.recordId)
                    put("dateIso", d.dateIso)
                    put("activityType", d.activityType)
                    put("shareWithPartner", d.shareWithPartner)
                }
            )
        }
        root.put("dailyActivities", dayArr)
        return root.toString(2)
    }

    // ---- Advances (Flo-style: Authoritative Initiator ONLY; Receiver is Read-Only) ----
    suspend fun initiateAdvance(
        activePair: PairEntity?,
        myUid: String,
        myName: String,
        sharedNote: String?,
        privateNote: String?,
        dateIso: String = LocalDate.now().toString(),
        initialStatus: AdvanceStatus = AdvanceStatus.PENDING
    ): Result<AdvanceEntity> {
        try {
            requireAuthoritativeInitiator(activePair, myUid)
        } catch (e: SecurityException) {
            return Result.failure(e)
        }
        val recordId = "adv_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val now = System.currentTimeMillis()
        val partnerUid = if (activePair != null) {
            if (activePair.partnerAUid == myUid) activePair.partnerBUid else activePair.partnerAUid
        } else {
            "unpaired_local"
        }
        val partnerName = if (activePair != null) {
            if (activePair.partnerAUid == myUid) activePair.partnerBName else activePair.partnerAName
        } else {
            "Partner"
        }
        val pairId = activePair?.pairId ?: "local_only"
        val cleanShared = sharedNote?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
        val cleanPrivate = privateNote?.trim()?.takeIf { it.isNotEmpty() }?.take(1000)

        val localEntity = AdvanceEntity(
            recordId = recordId,
            pairId = pairId,
            initiatorUid = myUid,
            initiatorName = myName.take(60),
            receiverUid = partnerUid,
            receiverName = partnerName.take(60),
            status = initialStatus.name,
            sharedNote = cleanShared,
            privateNote = cleanPrivate,
            responseExplanation = null,
            dateIso = dateIso,
            eventTimeMillis = now,
            responseTimeMillis = null,
            updatedAtMillis = now,
            syncStatus = if (activePair == null) SyncStatus.LOCAL_ONLY.name else SyncStatus.PENDING_UPLOAD.name,
            lastSyncedAtMillis = null
        )
        dao.upsertAdvance(localEntity)

        if (activePair == null || activePair.status != PairStatus.ACTIVE.name || auth.currentUser == null) {
            if (cleanPrivate != null && auth.currentUser != null) {
                savePrivateNoteRemote(myUid, "ADVANCE", recordId, cleanPrivate)
            }
            return Result.success(localEntity)
        }

        return try {
            val uid = requireUserId()
            check(uid == myUid)
            val payload = mapOf(
                "pairId" to pairId,
                "memberUids" to listOf(uid, partnerUid),
                "initiatorUid" to uid,
                "initiatorName" to myName.trim().ifBlank { "Partner" }.take(60),
                "receiverUid" to partnerUid,
                "receiverName" to partnerName.trim().ifBlank { "Partner" }.take(60),
                "status" to initialStatus.name,
                "sharedNote" to cleanShared,
                "dateIso" to dateIso,
                "eventTimeMillis" to now,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("advances").document(recordId).set(payload).await()
            if (cleanPrivate != null) {
                savePrivateNoteRemote(uid, "ADVANCE", recordId, cleanPrivate)
            }
            val synced = localEntity.copy(
                syncStatus = SyncStatus.SYNCED.name,
                lastSyncedAtMillis = System.currentTimeMillis()
            )
            dao.upsertAdvance(synced)
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Offline or sync failed; queued advance $recordId locally", e)
            enqueueAdvanceCreate(localEntity)
            handleFirestoreError(e, OperationType.CREATE, "advances/$recordId")
            Result.success(localEntity)
        }
    }

    suspend fun respondToAdvance(
        activePair: PairEntity?,
        myUid: String,
        advance: AdvanceEntity,
        newStatus: AdvanceStatus,
        explanation: String?,
        editedSharedNote: String? = null,
        editedDateIso: String? = null
    ): Result<AdvanceEntity> {
        try {
            requireAuthoritativeInitiator(activePair, myUid)
        } catch (e: SecurityException) {
            return Result.failure(e)
        }
        val now = System.currentTimeMillis()
        val cleanExplanation = explanation?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
        val cleanSharedNote = editedSharedNote?.trim()?.take(500)
        val targetDate = editedDateIso?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) } ?: advance.dateIso
        val updatedLocal = advance.copy(
            status = newStatus.name,
            sharedNote = if (editedSharedNote != null) cleanSharedNote?.takeIf { it.isNotEmpty() } else advance.sharedNote,
            dateIso = targetDate,
            responseExplanation = cleanExplanation ?: advance.responseExplanation,
            responseTimeMillis = now,
            updatedAtMillis = now,
            syncStatus = if (advance.pairId == "local_only") SyncStatus.LOCAL_ONLY.name else SyncStatus.PENDING_UPLOAD.name
        )
        dao.upsertAdvance(updatedLocal)

        if (advance.pairId == "local_only" || auth.currentUser == null) {
            return Result.success(updatedLocal)
        }

        return try {
            requireUserId()
            val updateMap = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "dateIso" to targetDate,
                "responseTimeMillis" to now,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanExplanation != null) updateMap["responseExplanation"] = cleanExplanation
            if (editedSharedNote != null && !cleanSharedNote.isNullOrEmpty()) {
                updateMap["sharedNote"] = cleanSharedNote
            }
            db.collection("advances").document(advance.recordId).update(updateMap).await()
            val synced = updatedLocal.copy(
                syncStatus = SyncStatus.SYNCED.name,
                lastSyncedAtMillis = System.currentTimeMillis()
            )
            dao.upsertAdvance(synced)
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            enqueueAdvanceStatusUpdate(updatedLocal)
            handleFirestoreError(e, OperationType.UPDATE, "advances/${advance.recordId}")
            Result.success(updatedLocal)
        }
    }

    suspend fun deleteAdvance(
        activePair: PairEntity?,
        myUid: String,
        advance: AdvanceEntity
    ): Result<Unit> {
        return try {
            requireAuthoritativeInitiator(activePair, myUid)
            dao.deleteAdvance(advance.recordId)
            if (advance.pairId != "local_only" && auth.currentUser != null) {
                requireUserId()
                db.collection("advances").document(advance.recordId).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "advances/${advance.recordId}")
            Result.failure(e)
        }
    }

    // ---- Daily Activity Tracking (Authoritative Initiator ONLY; Receiver Read-Only) ----
    suspend fun logDailyActivity(
        myUid: String,
        myName: String,
        activePair: PairEntity?,
        dateIso: String,
        activityType: DailyActivityType,
        shareWithPartner: Boolean,
        privateNote: String?
    ): Result<DailyActivityEntity> {
        try {
            requireAuthoritativeInitiator(activePair, myUid)
        } catch (e: SecurityException) {
            return Result.failure(e)
        }
        val recordId = "day_${myUid.take(8)}_${dateIso.replace("-", "")}_${activityType.name.lowercase()}"
        val now = System.currentTimeMillis()
        val cleanPrivate = privateNote?.trim()?.takeIf { it.isNotEmpty() }?.take(1000)
        val hasActivePair = activePair != null && activePair.status == PairStatus.ACTIVE.name
        val canShare = shareWithPartner && hasActivePair
        val partnerUid = if (canShare && activePair != null) {
            if (activePair.partnerAUid == myUid) activePair.partnerBUid else activePair.partnerAUid
        } else null
        val memberUids = if (canShare && partnerUid != null) listOf(myUid, partnerUid) else listOf(myUid)

        val isLocalOnly = auth.currentUser == null || !hasActivePair
        val localEntity = DailyActivityEntity(
            recordId = recordId,
            pairId = if (hasActivePair) activePair?.pairId else null,
            ownerUid = myUid,
            ownerName = myName.take(60),
            dateIso = dateIso,
            activityType = activityType.name,
            shareWithPartner = canShare,
            privateNote = cleanPrivate,
            updatedAtMillis = now,
            syncStatus = if (isLocalOnly) SyncStatus.LOCAL_ONLY.name else SyncStatus.PENDING_UPLOAD.name
        )
        dao.upsertDailyActivity(localEntity)

        if (auth.currentUser == null) {
            return Result.success(localEntity)
        }

        return try {
            val uid = requireUserId()
            val ref = db.collection("dailyActivities").document(recordId)
            val snap = ref.get().await()
            if (snap.exists()) {
                val updateMap = mapOf(
                    "pairId" to localEntity.pairId,
                    "memberUids" to memberUids,
                    "dateIso" to dateIso,
                    "activityType" to activityType.name,
                    "shareWithPartner" to canShare,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.update(updateMap).await()
            } else {
                val createMap = mapOf(
                    "ownerUid" to uid,
                    "ownerName" to myName.trim().ifBlank { "Partner" }.take(60),
                    "pairId" to localEntity.pairId,
                    "memberUids" to memberUids,
                    "dateIso" to dateIso,
                    "activityType" to activityType.name,
                    "shareWithPartner" to canShare,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(createMap).await()
            }
            if (cleanPrivate != null) {
                savePrivateNoteRemote(uid, "DAILY", recordId, cleanPrivate)
            }
            val synced = localEntity.copy(syncStatus = SyncStatus.SYNCED.name)
            dao.upsertDailyActivity(synced)
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            enqueueDailyActivity(localEntity, memberUids)
            handleFirestoreError(e, OperationType.WRITE, "dailyActivities/$recordId")
            Result.success(localEntity)
        }
    }

    suspend fun deleteDailyActivity(
        activePair: PairEntity?,
        myUid: String,
        activity: DailyActivityEntity
    ): Result<Unit> {
        return try {
            requireAuthoritativeInitiator(activePair, myUid)
            dao.deleteDailyActivity(activity.recordId)
            if (activity.pairId != null && auth.currentUser != null) {
                requireUserId()
                db.collection("dailyActivities").document(activity.recordId).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "dailyActivities/${activity.recordId}")
            Result.failure(e)
        }
    }

    // ---- Private notes strictly stored under /users/{uid}/privateNotes ----
    suspend fun savePrivateNoteRemote(ownerUid: String, targetType: String, targetId: String, content: String): Result<Unit> {
        val noteId = "note_${targetType.lowercase()}_$targetId"
        val path = "users/$ownerUid/privateNotes/$noteId"
        return try {
            val uid = requireUserId()
            check(uid == ownerUid)
            val ref = db.collection("users").document(uid).collection("privateNotes").document(noteId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "content" to content.take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "targetType" to targetType,
                        "targetId" to targetId,
                        "content" to content.take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // ---- Offline Queue Replay (One-way: Initiator pushes writes; Receiver is read-only) ----
    suspend fun flushOfflineQueue(activePair: PairEntity? = null): Int {
        val uid = auth.currentUser?.uid ?: return 0
        if (!isAuthoritativeInitiator(activePair, uid)) {
            return 0
        }
        val pending = dao.getPendingQueue()
        if (pending.isEmpty()) return 0
        var syncedCount = 0

        for (item in pending) {
            try {
                val json = JSONObject(item.payloadJson)
                when (item.entityType) {
                    "ADVANCE" -> {
                        if (item.operation == "CREATE") {
                            val map = mutableMapOf<String, Any>(
                                "pairId" to json.getString("pairId"),
                                "memberUids" to listOf(json.getString("initiatorUid"), json.getString("receiverUid")),
                                "initiatorUid" to json.getString("initiatorUid"),
                                "initiatorName" to json.getString("initiatorName"),
                                "receiverUid" to json.getString("receiverUid"),
                                "receiverName" to json.getString("receiverName"),
                                "status" to json.getString("status"),
                                "dateIso" to json.getString("dateIso"),
                                "eventTimeMillis" to json.getLong("eventTimeMillis"),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            json.optString("sharedNote").takeIf { it.isNotBlank() }?.let { map["sharedNote"] = it }
                            db.collection("advances").document(item.entityId).set(map).await()
                        } else {
                            val map = mutableMapOf<String, Any>(
                                "status" to json.getString("status"),
                                "responseTimeMillis" to json.getLong("responseTimeMillis"),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            json.optString("responseExplanation").takeIf { it.isNotBlank() }?.let {
                                map["responseExplanation"] = it
                            }
                            db.collection("advances").document(item.entityId).update(map).await()
                        }
                        dao.getAdvanceById(item.entityId)?.let { local ->
                            dao.upsertAdvance(
                                local.copy(
                                    syncStatus = SyncStatus.SYNCED.name,
                                    lastSyncedAtMillis = System.currentTimeMillis()
                                )
                            )
                        }
                    }

                    "DAILY" -> {
                        val ref = db.collection("dailyActivities").document(item.entityId)
                        val members = mutableListOf(uid)
                        json.optString("partnerUid").takeIf { it.isNotBlank() }?.let { members.add(it) }
                        val snap = ref.get().await()
                        val data = mutableMapOf<String, Any>(
                            "memberUids" to members,
                            "dateIso" to json.getString("dateIso"),
                            "activityType" to json.getString("activityType"),
                            "shareWithPartner" to json.getBoolean("shareWithPartner"),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        json.optString("pairId").takeIf { it.isNotBlank() }?.let { data["pairId"] = it }
                        if (snap.exists()) {
                            ref.update(data).await()
                        } else {
                            data["ownerUid"] = uid
                            data["ownerName"] = json.getString("ownerName")
                            data["createdAt"] = FieldValue.serverTimestamp()
                            ref.set(data).await()
                        }
                        dao.getDailyActivityById(item.entityId)?.let { local ->
                            dao.upsertDailyActivity(local.copy(syncStatus = SyncStatus.SYNCED.name))
                        }
                    }
                }
                dao.removeFromQueue(item.queueId)
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Queue replay failed for ${item.queueId}; keeping for retry", e)
                dao.incrementRetry(item.queueId)
            }
        }
        return syncedCount
    }

    private suspend fun enqueueAdvanceCreate(entity: AdvanceEntity) {
        val json = JSONObject().apply {
            put("pairId", entity.pairId)
            put("initiatorUid", entity.initiatorUid)
            put("initiatorName", entity.initiatorName)
            put("receiverUid", entity.receiverUid)
            put("receiverName", entity.receiverName)
            put("status", entity.status)
            put("dateIso", entity.dateIso)
            put("eventTimeMillis", entity.eventTimeMillis)
            entity.sharedNote?.let { put("sharedNote", it) }
        }
        dao.enqueue(
            OfflineSyncQueueEntity(
                queueId = "q_adv_c_${entity.recordId}",
                entityType = "ADVANCE",
                entityId = entity.recordId,
                operation = "CREATE",
                payloadJson = json.toString(),
                createdAtMillis = System.currentTimeMillis(),
                retryCount = 0
            )
        )
    }

    private suspend fun enqueueAdvanceStatusUpdate(entity: AdvanceEntity) {
        val json = JSONObject().apply {
            put("status", entity.status)
            put("responseTimeMillis", entity.responseTimeMillis ?: System.currentTimeMillis())
            entity.responseExplanation?.let { put("responseExplanation", it) }
        }
        dao.enqueue(
            OfflineSyncQueueEntity(
                queueId = "q_adv_u_${entity.recordId}_${System.currentTimeMillis()}",
                entityType = "ADVANCE",
                entityId = entity.recordId,
                operation = "UPDATE",
                payloadJson = json.toString(),
                createdAtMillis = System.currentTimeMillis(),
                retryCount = 0
            )
        )
    }

    private suspend fun enqueueDailyActivity(entity: DailyActivityEntity, memberUids: List<String>) {
        val partnerUid = memberUids.firstOrNull { it != entity.ownerUid }
        val json = JSONObject().apply {
            put("ownerName", entity.ownerName)
            put("dateIso", entity.dateIso)
            put("activityType", entity.activityType)
            put("shareWithPartner", entity.shareWithPartner)
            entity.pairId?.let { put("pairId", it) }
            partnerUid?.let { put("partnerUid", it) }
        }
        dao.enqueue(
            OfflineSyncQueueEntity(
                queueId = "q_day_${entity.recordId}",
                entityType = "DAILY",
                entityId = entity.recordId,
                operation = "UPSERT",
                payloadJson = json.toString(),
                createdAtMillis = System.currentTimeMillis(),
                retryCount = 0
            )
        )
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        val p1 = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
        val p2 = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return "UMB-$p1-$p2"
    }

    /**
     * Copies any records created in local-only mode into an optionally connected cloud account's
     * Room database so existing history is never lost when a user enables Email Pairing later.
     */
    suspend fun migrateLocalRecordsFrom(localDao: UmboniDao, targetUid: String) {
        val localAdvances = localDao.getAllAdvancesOnce()
        val existingAdvIds = dao.getAllAdvancesOnce().map { it.recordId }.toSet()
        localAdvances.forEach { adv ->
            if (adv.recordId !in existingAdvIds) {
                dao.upsertAdvance(
                    if (adv.pairId == "local_only") adv.copy(initiatorUid = targetUid) else adv
                )
            }
        }
        val localDays = localDao.getAllDailyActivitiesOnce()
        val existingDayIds = dao.getAllDailyActivitiesOnce().map { it.recordId }.toSet()
        localDays.forEach { day ->
            if (day.recordId !in existingDayIds) {
                dao.upsertDailyActivity(
                    if (day.pairId == null) day.copy(ownerUid = targetUid) else day
                )
            }
        }
    }

    private companion object {
        const val TAG = "UmboniRepo"
        const val INVITE_TTL_MILLIS = 60L * 60L * 1000L // 1 hour temporary expiring pairing credential
        val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
