package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class RolePreference(val label: String) {
    INITIATOR("Initiator"),
    RECEIVER("Receiver");

    companion object {
        fun safeParse(raw: String?): RolePreference =
            entries.firstOrNull { it.name == raw } ?: INITIATOR
    }
}

enum class GenderOption(val label: String) {
    UNSPECIFIED("Not specified"),
    FEMALE("Female"),
    MALE("Male"),
    PREFER_NOT_TO_SAY("Prefer not to say");

    companion object {
        fun safeParse(raw: String?): GenderOption =
            entries.firstOrNull { it.name == raw } ?: PREFER_NOT_TO_SAY
    }
}

enum class AdvanceStatus(val label: String) {
    ADVANCED("Advanced"),
    ACCEPTED("Accepted"),
    DECLINED("Declined"),
    PENDING("Pending"),
    WITHDRAWN("Withdrawn");

    companion object {
        fun safeParse(raw: String?): AdvanceStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class DailyActivityType(val label: String, val description: String) {
    ADVANCED("Advanced", "You initiated an advance"),
    NOT_INTERESTED("Not Interested", "Not interested in initiating today"),
    NO_ADVANCE("No Advance", "No advance initiated or recorded today"),
    RECEIVED("Received", "You received an advance from your partner"),
    ACCEPTED("Accepted", "You accepted an advance"),
    DECLINED("Declined", "You declined an advance"),
    PENDING("Pending", "An advance remains unanswered");

    companion object {
        fun safeParse(raw: String?): DailyActivityType =
            entries.firstOrNull { it.name == raw } ?: NO_ADVANCE
    }
}

enum class SyncStatus(val label: String) {
    SYNCED("Synced"),
    PENDING_UPLOAD("Queued offline"),
    LOCAL_ONLY("Local only"),
    CONFLICT("Needs review");

    companion object {
        fun safeParse(raw: String?): SyncStatus =
            entries.firstOrNull { it.name == raw } ?: LOCAL_ONLY
    }
}

enum class ThemePreset(val label: String) {
    NEUTRAL("Neutral"),
    MASCULINE("Masculine-inspired"),
    FEMININE("Feminine-inspired"),
    CUSTOM("Custom");

    companion object {
        fun safeParse(raw: String?): ThemePreset =
            entries.firstOrNull { it.name == raw } ?: NEUTRAL
    }
}

enum class ColorPaletteOption(val label: String, val hexPreview: String) {
    FOREST_GREEN("Forest Green", "#1B4332"),
    BLUE("Blue", "#1D4E89"),
    PURPLE("Purple", "#5B3F7A"),
    ROSE("Rose", "#A44A64"),
    TEAL("Teal", "#1B6B6B"),
    CHARCOAL("Black / Charcoal", "#23272A"),
    IVORY("White / Ivory", "#E8E2D5"),
    GOLD("Gold", "#C5A059"),
    CUSTOM("Custom", "#2D6A4F");

    companion object {
        fun safeParse(raw: String?): ColorPaletteOption =
            entries.firstOrNull { it.name == raw } ?: FOREST_GREEN
    }
}

enum class ThemeModeOption(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun safeParse(raw: String?): ThemeModeOption =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class ConnectionMethod(val label: String) {
    BLE("Bluetooth / BLE"),
    QR_CODE("QR Code"),
    LOCAL_HOTSPOT("Wi-Fi Network / Hotspot"),
    WIFI_DIRECT("Wi-Fi Direct"),
    GOOGLE_SIGN_IN("Google Sign-In"),
    INVITE_CODE("Invitation Code"),
    EMAIL_PAIRING("Email Identification"),
    REMOTE_CLOUD("Secure Cloud Sync");

    companion object {
        fun safeParse(raw: String?): ConnectionMethod =
            entries.firstOrNull { it.name == raw } ?: QR_CODE
    }
}

enum class PairStatus(val label: String) {
    PENDING_APPROVAL("Awaiting mutual approval"),
    ACTIVE("Connected"),
    DISCONNECTED("Disconnected"),
    REVOKED("Access revoked");

    companion object {
        fun safeParse(raw: String?): PairStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_APPROVAL
    }
}

enum class InviteStatus(val label: String) {
    OPEN("Open"),
    ACCEPTED("Accepted"),
    DECLINED("Declined"),
    CANCELLED("Cancelled");

    companion object {
        fun safeParse(raw: String?): InviteStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

enum class CalendarFilter(val label: String) {
    ALL("All"),
    MY_ADVANCES("My Advances"),
    PARTNER_ADVANCES("Partner's"),
    ACCEPTED("Accepted"),
    DECLINED("Declined"),
    PENDING("Pending"),
    WITHDRAWN("Withdrawn")
}

enum class ReportPeriod(val label: String) {
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    ANNUAL("Annual")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val displayName: String = "Partner",
    val gender: String = GenderOption.PREFER_NOT_TO_SAY.name,
    val rolePreference: String = RolePreference.INITIATOR.name,
    val avatarIndex: Long = 0L,
    val themePreset: String = ThemePreset.NEUTRAL.name,
    val colorPalette: String = ColorPaletteOption.FOREST_GREEN.name,
    val themeMode: String = ThemeModeOption.SYSTEM.name,
    val customAccentHex: String? = null,
    val customBgHex: String? = null,
    val fontScale: Double = 1.0,
    val discreetNotifications: Boolean = true,
    val notifyPartnerAdvance: Boolean = true,
    val notifyResponse: Boolean = true,
    val notifyWithdraw: Boolean = true,
    val notifySync: Boolean = false,
    val notifyWeeklyReport: Boolean = true,
    val activePairId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairInviteDoc(
    @DocumentId val inviteCode: String = "",
    val creatorUid: String = "",
    val creatorName: String = "",
    val creatorRole: String = RolePreference.INITIATOR.name,
    val creatorEmail: String? = null,
    val targetEmail: String? = null,
    val connectionMethod: String = ConnectionMethod.QR_CODE.name,
    val status: String = InviteStatus.OPEN.name,
    val responderUid: String? = null,
    val responderName: String? = null,
    val pairId: String? = null,
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairConnectionDoc(
    @DocumentId val pairId: String = "",
    val memberUids: List<String> = emptyList(),
    val partnerAUid: String = "",
    val partnerAName: String = "",
    val partnerARole: String = RolePreference.INITIATOR.name,
    val partnerBUid: String = "",
    val partnerBName: String = "",
    val partnerBRole: String = RolePreference.RECEIVER.name,
    val initiatorUid: String = "",
    val receiverUid: String = "",
    val lastRoleTransferId: String? = null,
    val status: String = PairStatus.PENDING_APPROVAL.name,
    val approvedByUids: List<String> = emptyList(),
    val connectionMethod: String = ConnectionMethod.QR_CODE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /** Resolves authoritative Initiator UID, supporting legacy v1.x pair records gracefully. */
    fun resolvedInitiatorUid(): String =
        initiatorUid.ifBlank {
            if (partnerARole == RolePreference.INITIATOR.name) partnerAUid else partnerBUid
        }

    /** Resolves read-only Receiver UID, supporting legacy v1.x pair records gracefully. */
    fun resolvedReceiverUid(): String =
        receiverUid.ifBlank {
            if (partnerARole == RolePreference.INITIATOR.name) partnerBUid else partnerAUid
        }
}

enum class RoleTransferStatus(val label: String) {
    PENDING("Awaiting Partner Approval"),
    DECLINED("Declined"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    companion object {
        fun safeParse(raw: String?): RoleTransferStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class RoleTransferRequestDoc(
    @DocumentId val requestId: String = "",
    val pairId: String = "",
    val memberUids: List<String> = emptyList(),
    val fromInitiatorUid: String = "",
    val toInitiatorUid: String = "",
    val requestedByUid: String = "",
    val status: String = RoleTransferStatus.PENDING.name,
    val approvedByUids: List<String> = emptyList(),
    val backupConfirmed: Boolean = false,
    val reason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedAdvanceDoc(
    @DocumentId val advanceId: String = "",
    val pairId: String = "",
    val memberUids: List<String> = emptyList(),
    val initiatorUid: String = "",
    val initiatorName: String = "",
    val receiverUid: String = "",
    val receiverName: String = "",
    val status: String = AdvanceStatus.PENDING.name,
    val sharedNote: String? = null,
    val responseExplanation: String? = null,
    val dateIso: String = "",
    val eventTimeMillis: Long = 0L,
    val responseTimeMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyActivityDoc(
    @DocumentId val activityId: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val pairId: String? = null,
    val memberUids: List<String> = emptyList(),
    val dateIso: String = "",
    val activityType: String = DailyActivityType.NO_ADVANCE.name,
    val shareWithPartner: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PrivateNoteDoc(
    @DocumentId val noteId: String = "",
    val targetType: String = "ADVANCE",
    val targetId: String = "",
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
