package com.example.data.export

import com.example.data.local.AdvanceEntity
import com.example.data.local.DailyActivityEntity
import com.example.data.model.AdvanceStatus
import com.example.data.model.DailyActivityType
import com.example.data.model.ReportPeriod
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class SharedTransactionRow(
    val recordId: String,
    val dateIso: String,
    val initiatorName: String,
    val receiverName: String,
    val status: String,
    val sharedNote: String,
    val responseExplanation: String
)

data class ReportSummary(
    val period: ReportPeriod,
    val startDateIso: String,
    val endDateIso: String,
    val partnerAName: String,
    val partnerBName: String,
    val initiatedByA: Int,
    val initiatedByB: Int,
    val receivedByA: Int,
    val receivedByB: Int,
    val totalUniqueAdvances: Int,
    val totalAccepted: Int,
    val totalDeclined: Int,
    val totalPending: Int,
    val totalWithdrawn: Int,
    val daysWithoutAdvances: Int,
    val notInterestedDays: Int,
    val overallAcceptancePercent: Double,
    val partnerAAcceptancePercent: Double,
    val partnerBAcceptancePercent: Double,
    val rows: List<SharedTransactionRow>
)

/**
 * Pure analytics engine guaranteeing:
 * - Zero duplicate counting (deduplicated strictly by unique recordId).
 * - Clear separation of Partner A vs Partner B initiation and receipt.
 * - Strict exclusion of private notes from shared report outputs.
 */
object ReportAnalytics {
    fun buildSummary(
        period: ReportPeriod,
        anchorDate: LocalDate,
        myUid: String,
        myName: String,
        partnerUid: String?,
        partnerName: String?,
        advances: List<AdvanceEntity>,
        dailyActivities: List<DailyActivityEntity>
    ): ReportSummary {
        val (startDate, endDate) = when (period) {
            ReportPeriod.WEEKLY -> anchorDate.minusDays(6) to anchorDate
            ReportPeriod.MONTHLY -> anchorDate.withDayOfMonth(1) to anchorDate.withDayOfMonth(anchorDate.lengthOfMonth())
            ReportPeriod.ANNUAL -> anchorDate.withDayOfYear(1) to anchorDate.withDayOfYear(anchorDate.lengthOfYear())
        }

        val effectivePartnerName = partnerName?.takeIf { it.isNotBlank() } ?: "Partner"
        // Deduplicate strictly by unique recordId
        val uniqueAdvances = advances
            .distinctBy { it.recordId }
            .filter { adv ->
                val d = parseDateSafe(adv.dateIso) ?: return@filter false
                !d.isBefore(startDate) && !d.isAfter(endDate)
            }
            .sortedByDescending { it.eventTimeMillis }

        val periodDays = ChronoUnit.DAYS.between(startDate, endDate).toInt() + 1
        val advanceDates = uniqueAdvances.map { it.dateIso }.toSet()

        val notInterestedDates = dailyActivities
            .filter { act ->
                val d = parseDateSafe(act.dateIso) ?: return@filter false
                !d.isBefore(startDate) && !d.isAfter(endDate) &&
                    act.activityType == DailyActivityType.NOT_INTERESTED.name
            }
            .map { it.dateIso }
            .toSet()

        val initiatedByA = uniqueAdvances.count { it.initiatorUid == myUid }
        val initiatedByB = uniqueAdvances.count { it.initiatorUid != myUid }
        val receivedByA = uniqueAdvances.count { it.receiverUid == myUid }
        val receivedByB = uniqueAdvances.count {
            if (partnerUid != null) it.receiverUid == partnerUid else it.receiverUid != myUid
        }

        val totalAccepted = uniqueAdvances.count { it.status == AdvanceStatus.ACCEPTED.name }
        val totalDeclined = uniqueAdvances.count { it.status == AdvanceStatus.DECLINED.name }
        val totalPending = uniqueAdvances.count {
            it.status == AdvanceStatus.PENDING.name || it.status == AdvanceStatus.ADVANCED.name
        }
        val totalWithdrawn = uniqueAdvances.count { it.status == AdvanceStatus.WITHDRAWN.name }

        val totalResponded = totalAccepted + totalDeclined
        val overallPct = if (totalResponded > 0) (totalAccepted * 100.0 / totalResponded) else 0.0

        val aReceived = uniqueAdvances.filter { it.receiverUid == myUid }
        val aAcc = aReceived.count { it.status == AdvanceStatus.ACCEPTED.name }
        val aDec = aReceived.count { it.status == AdvanceStatus.DECLINED.name }
        val aPct = if (aAcc + aDec > 0) (aAcc * 100.0 / (aAcc + aDec)) else 0.0

        val bReceived = uniqueAdvances.filter { it.receiverUid != myUid }
        val bAcc = bReceived.count { it.status == AdvanceStatus.ACCEPTED.name }
        val bDec = bReceived.count { it.status == AdvanceStatus.DECLINED.name }
        val bPct = if (bAcc + bDec > 0) (bAcc * 100.0 / (bAcc + bDec)) else 0.0

        val rows = uniqueAdvances.map { adv ->
            // STRICT PRIVACY GUARANTEE: privateNote is NEVER mapped into SharedTransactionRow
            SharedTransactionRow(
                recordId = adv.recordId,
                dateIso = adv.dateIso,
                initiatorName = adv.initiatorName,
                receiverName = adv.receiverName,
                status = AdvanceStatus.safeParse(adv.status).label,
                sharedNote = adv.sharedNote.orEmpty(),
                responseExplanation = adv.responseExplanation.orEmpty()
            )
        }

        return ReportSummary(
            period = period,
            startDateIso = startDate.toString(),
            endDateIso = endDate.toString(),
            partnerAName = myName,
            partnerBName = effectivePartnerName,
            initiatedByA = initiatedByA,
            initiatedByB = initiatedByB,
            receivedByA = receivedByA,
            receivedByB = receivedByB,
            totalUniqueAdvances = uniqueAdvances.size,
            totalAccepted = totalAccepted,
            totalDeclined = totalDeclined,
            totalPending = totalPending,
            totalWithdrawn = totalWithdrawn,
            daysWithoutAdvances = (periodDays - advanceDates.size).coerceAtLeast(0),
            notInterestedDays = notInterestedDates.size,
            overallAcceptancePercent = overallPct,
            partnerAAcceptancePercent = aPct,
            partnerBAcceptancePercent = bPct,
            rows = rows
        )
    }

    private fun parseDateSafe(raw: String): LocalDate? =
        try { LocalDate.parse(raw) } catch (_: Exception) { null }
}
