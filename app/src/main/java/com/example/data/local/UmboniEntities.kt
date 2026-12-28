package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "advances")
data class AdvanceEntity(
    @PrimaryKey val recordId: String,
    val pairId: String,
    val initiatorUid: String,
    val initiatorName: String,
    val receiverUid: String,
    val receiverName: String,
    val status: String,
    val sharedNote: String?,
    val privateNote: String?,
    val responseExplanation: String?,
    val dateIso: String,
    val eventTimeMillis: Long,
    val responseTimeMillis: Long?,
    val updatedAtMillis: Long,
    val syncStatus: String,
    val lastSyncedAtMillis: Long?
)

@Entity(tableName = "daily_activities")
data class DailyActivityEntity(
    @PrimaryKey val recordId: String,
    val pairId: String?,
    val ownerUid: String,
    val ownerName: String,
    val dateIso: String,
    val activityType: String,
    val shareWithPartner: Boolean,
    val privateNote: String?,
    val updatedAtMillis: Long,
    val syncStatus: String
)

@Entity(tableName = "offline_sync_queue")
data class OfflineSyncQueueEntity(
    @PrimaryKey val queueId: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payloadJson: String,
    val createdAtMillis: Long,
    val retryCount: Int
)

@Entity(tableName = "pair_connections")
data class PairEntity(
    @PrimaryKey val pairId: String,
    val partnerAUid: String,
    val partnerAName: String,
    val partnerARole: String,
    val partnerBUid: String,
    val partnerBName: String,
    val partnerBRole: String,
    val initiatorUid: String = "",
    val receiverUid: String = "",
    val lastRoleTransferId: String? = null,
    val status: String,
    val approvedByCsv: String,
    val connectionMethod: String,
    val updatedAtMillis: Long
) {
    fun resolvedInitiatorUid(): String =
        initiatorUid.ifBlank {
            if (partnerARole == "INITIATOR") partnerAUid else partnerBUid
        }

    fun resolvedReceiverUid(): String =
        receiverUid.ifBlank {
            if (partnerARole == "INITIATOR") partnerBUid else partnerAUid
        }
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val messageId: String,
    val pairId: String,
    val senderUid: String,
    val senderName: String,
    val body: String,
    val linkedRecordId: String? = null,
    val linkedRecordLabel: String? = null,
    val sentAtMillis: Long,
    val deliveryStatus: String,
    val syncStatus: String,
    val isFromMe: Boolean
)

