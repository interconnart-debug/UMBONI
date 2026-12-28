package com.example.data.remote

import com.example.BuildConfig
import com.example.data.local.AdvanceEntity
import com.example.data.local.ChatMessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class SupabaseConfigState(
    val isConfigured: Boolean,
    val isSafePublicKey: Boolean,
    val statusLabel: String
)

/**
 * Lightweight, zero-bloat Supabase PostgREST client using Android built-in HttpURLConnection.
 *
 * SECURITY:
 * - Reads ONLY public Project URL and Publishable/Anon Key from BuildConfig.
 * - NEVER embeds or accepts Supabase Secret (`sb_secret_*`) or Service Role keys.
 * - Fails gracefully when unconfigured so local offline pairing & chat work uninterrupted.
 */
class SupabaseSyncClient(
    private val projectUrl: String = BuildConfig.SUPABASE_URL.trim().trimEnd('/'),
    private val publishableKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()
) {

    fun inspectConfig(): SupabaseConfigState {
        if (projectUrl.isBlank() || publishableKey.isBlank()) {
            return SupabaseConfigState(
                isConfigured = false,
                isSafePublicKey = true,
                statusLabel = "Not configured — local offline mode active"
            )
        }
        val validUrl = projectUrl.startsWith("https://") &&
            !projectUrl.contains("YOUR_PROJECT_ID", ignoreCase = true)
        val safeKey = isSafePublishableKey(publishableKey)
        return when {
            !validUrl -> SupabaseConfigState(
                isConfigured = false,
                isSafePublicKey = safeKey,
                statusLabel = "Invalid SUPABASE_URL (HTTPS required)"
            )
            !safeKey -> SupabaseConfigState(
                isConfigured = false,
                isSafePublicKey = false,
                statusLabel = "Blocked: Secret/Service-Role key detected — use Publishable key only"
            )
            else -> SupabaseConfigState(
                isConfigured = true,
                isSafePublicKey = true,
                statusLabel = "Ready (${projectUrl.removePrefix("https://")})"
            )
        }
    }

    fun isConfigured(): Boolean = inspectConfig().isConfigured

    suspend fun checkHealth(accessToken: String? = null): Result<String> = withContext(Dispatchers.IO) {
        val state = inspectConfig()
        if (!state.isConfigured) {
            return@withContext Result.failure(IllegalStateException(state.statusLabel))
        }
        executeRequest(
            method = "GET",
            path = "/rest/v1/umboni_pairs?select=pair_id&limit=1",
            body = null,
            accessToken = accessToken
        ).map { "Supabase reachable (HTTP OK)" }
    }

    /** Upserts an advance with merge-duplicates to prevent duplicate records. Initiator-only via RLS. */
    suspend fun pushAdvance(
        entity: AdvanceEntity,
        accessToken: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
        val json = JSONObject().apply {
            put("record_id", entity.recordId)
            put("pair_id", entity.pairId)
            put("initiator_uid", entity.initiatorUid)
            put("initiator_name", entity.initiatorName)
            put("receiver_uid", entity.receiverUid)
            put("receiver_name", entity.receiverName)
            put("status", entity.status)
            entity.sharedNote?.let { put("shared_note", it) }
            entity.responseExplanation?.let { put("response_explanation", it) }
            put("date_iso", entity.dateIso)
            put("event_time_millis", entity.eventTimeMillis)
            entity.responseTimeMillis?.let { put("response_time_millis", it) }
        }
        executeRequest(
            method = "POST",
            path = "/rest/v1/umboni_advances?on_conflict=record_id",
            body = json.toString(),
            accessToken = accessToken,
            prefer = "resolution=merge-duplicates,return=minimal"
        ).map { }
    }

    /** Upserts a private chat message idempotently by message_id to prevent duplicate messages. */
    suspend fun pushChatMessage(
        message: ChatMessageEntity,
        accessToken: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
        val json = JSONObject().apply {
            put("message_id", message.messageId)
            put("pair_id", message.pairId)
            put("sender_uid", message.senderUid)
            put("sender_name", message.senderName)
            put("body", message.body)
            message.linkedRecordId?.let { put("linked_record_id", it) }
            message.linkedRecordLabel?.let { put("linked_record_label", it) }
            put("delivery_status", "SENT")
            put("sent_at_millis", message.sentAtMillis)
        }
        executeRequest(
            method = "POST",
            path = "/rest/v1/umboni_chat_messages?on_conflict=message_id",
            body = json.toString(),
            accessToken = accessToken,
            prefer = "resolution=merge-duplicates,return=minimal"
        ).map { }
    }

    suspend fun fetchChatMessages(
        pairId: String,
        myUserId: String,
        accessToken: String?
    ): Result<List<ChatMessageEntity>> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
        val encodedPairId = java.net.URLEncoder.encode(pairId, "UTF-8")
        executeRequest(
            method = "GET",
            path = "/rest/v1/umboni_chat_messages?pair_id=eq.$encodedPairId&order=sent_at_millis.asc&limit=200",
            body = null,
            accessToken = accessToken
        ).map { raw ->
            val arr = JSONArray(raw.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val senderUid = o.optString("sender_uid")
                    add(
                        ChatMessageEntity(
                            messageId = o.getString("message_id"),
                            pairId = o.getString("pair_id"),
                            senderUid = senderUid,
                            senderName = o.optString("sender_name", "Partner"),
                            body = o.optString("body"),
                            linkedRecordId = o.optString("linked_record_id").takeIf { it.isNotBlank() && it != "null" },
                            linkedRecordLabel = o.optString("linked_record_label").takeIf { it.isNotBlank() && it != "null" },
                            sentAtMillis = o.optLong("sent_at_millis", System.currentTimeMillis()),
                            deliveryStatus = o.optString("delivery_status", "DELIVERED"),
                            syncStatus = "SYNCED",
                            isFromMe = senderUid == myUserId
                        )
                    )
                }
            }
        }
    }

    private fun executeRequest(
        method: String,
        path: String,
        body: String?,
        accessToken: String?,
        prefer: String? = null
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$projectUrl$path")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("apikey", publishableKey)
                setRequestProperty("Authorization", "Bearer ${accessToken?.takeIf { it.isNotBlank() } ?: publishableKey}")
                setRequestProperty("Accept", "application/json")
                if (prefer != null) setRequestProperty("Prefer", prefer)
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code in 200..299) {
                Result.success(text)
            } else {
                Result.failure(IllegalStateException("Supabase HTTP $code: ${text.take(200)}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val MAX_SAFE_KEY_ERROR = "Secret or service_role keys are never permitted in Android APKs."

        /** Guardrail ensuring secret or service_role keys are never accepted or embedded. */
        fun isSafePublishableKey(key: String): Boolean {
            val normalized = key.trim().lowercase()
            if (normalized.isBlank()) return true
            if (normalized.startsWith("sb_secret_")) return false
            if (normalized.contains("service_role")) return false
            if (normalized.contains("your_supabase_")) return false
            return true
        }
    }
}
