package com.example.ui.screens

import com.example.ui.components.UmboniIcons

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.export.OoxmlReportExporter
import com.example.data.export.ReportSummary
import com.example.data.model.ReportPeriod
import com.example.ui.components.EmptyHintCard
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusPendingYellow
import com.example.ui.theme.StatusWithdrawnOrange
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun ReportsScreen(
    advancesCount: Int,
    isReadOnlyCompanion: Boolean = false,
    buildReport: (ReportPeriod) -> ReportSummary,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var period by remember { mutableStateOf(ReportPeriod.MONTHLY) }
    val summary = remember(period, advancesCount, buildReport) { buildReport(period) }

    val saveDocxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    OoxmlReportExporter.writeDocx(summary, out)
                }
                onMessage("Word report (.docx) saved.")
            } catch (e: Exception) {
                onMessage("Export failed: ${e.localizedMessage}")
            }
        }
    }

    val saveXlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    OoxmlReportExporter.writeXlsx(summary, out)
                }
                onMessage("Excel report (.xlsx) saved.")
            } catch (e: Exception) {
                onMessage("Export failed: ${e.localizedMessage}")
            }
        }
    }

    fun shareReportFile(isExcel: Boolean) {
        try {
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val ext = if (isExcel) "xlsx" else "docx"
            val file = File(dir, "UMBONI_${summary.period.name}_${summary.endDateIso}.$ext")
            FileOutputStream(file).use { out ->
                if (isExcel) OoxmlReportExporter.writeXlsx(summary, out)
                else OoxmlReportExporter.writeDocx(summary, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = if (isExcel) {
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            } else {
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share UMBONI report"))
        } catch (e: Exception) {
            onMessage("Could not share report: ${e.localizedMessage}")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = if (isReadOnlyCompanion) "Shared Reports (Read-Only)" else "Reports & Analytics",
                style = MaterialTheme.typography.headlineLarge
            )
            Text(
                text = "${summary.startDateIso} to ${summary.endDateIso} • Authorized records only • Private notes excluded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ReportPeriod.entries.forEachIndexed { idx, p ->
                    SegmentedButton(
                        selected = period == p,
                        onClick = { period = p },
                        shape = SegmentedButtonDefaults.itemShape(idx, ReportPeriod.entries.size),
                        modifier = Modifier.testTag("report_period_${p.name.lowercase()}")
                    ) {
                        Text(p.label)
                    }
                }
            }
        }

        // Acceptance Ring & Breakdown Card
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AcceptanceRing(
                        percent = summary.overallAcceptancePercent.toFloat(),
                        modifier = Modifier.size(92.dp)
                    )
                    Spacer(modifier = Modifier.width(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Acceptance Rate", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = String.format(Locale.US, "%.1f%% overall", summary.overallAcceptancePercent),
                            style = MaterialTheme.typography.headlineMedium,
                            color = StatusAcceptedGreen
                        )
                        Text(
                            text = "${summary.partnerAName} responded: ${String.format(Locale.US, "%.0f%%", summary.partnerAAcceptancePercent)}\n" +
                                "${summary.partnerBName} responded: ${String.format(Locale.US, "%.0f%%", summary.partnerBAcceptancePercent)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Bar Chart: Outcomes
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Outcome Distribution", style = MaterialTheme.typography.titleMedium)
                    OutcomeBarChart(
                        items = listOf(
                            Triple("Accepted", summary.totalAccepted, StatusAcceptedGreen),
                            Triple("Declined", summary.totalDeclined, StatusDeclinedRed),
                            Triple("Pending", summary.totalPending, StatusPendingYellow),
                            Triple("Withdrawn", summary.totalWithdrawn, StatusWithdrawnOrange)
                        )
                    )
                }
            }
        }

        // Partner A vs Partner B Table
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Partner Breakdown (Unique IDs)", style = MaterialTheme.typography.titleMedium)
                    ReportStatRow("Total unique advances", "${summary.totalUniqueAdvances}")
                    ReportStatRow("Initiated by ${summary.partnerAName}", "${summary.initiatedByA}")
                    ReportStatRow("Initiated by ${summary.partnerBName}", "${summary.initiatedByB}")
                    ReportStatRow("Received by ${summary.partnerAName}", "${summary.receivedByA}")
                    ReportStatRow("Received by ${summary.partnerBName}", "${summary.receivedByB}")
                    ReportStatRow("Days without advances", "${summary.daysWithoutAdvances}")
                    ReportStatRow("Not-interested days", "${summary.notInterestedDays}")
                }
            }
        }

        // Export Buttons (.docx & .xlsx)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Export Shared Report", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { saveDocxLauncher.launch("UMBONI_${period.name}_${summary.endDateIso}.docx") },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_docx_btn")
                    ) {
                        Icon(UmboniIcons.OutlinedDescription, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.export_word), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { saveXlsxLauncher.launch("UMBONI_${period.name}_${summary.endDateIso}.xlsx") },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_xlsx_btn")
                    ) {
                        Icon(UmboniIcons.OutlinedTableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.export_excel), maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { shareReportFile(isExcel = false) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share .docx")
                    }
                    OutlinedButton(
                        onClick = { shareReportFile(isExcel = true) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share .xlsx")
                    }
                }
            }
        }

        item {
            Text("Transaction Ledger (${summary.rows.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (summary.rows.isEmpty()) {
            item {
                EmptyHintCard(
                    title = "No transactions in this period",
                    message = if (isReadOnlyCompanion) {
                        "Switch to a wider report period or wait for the Initiator to sync records."
                    } else {
                        "Switch to a wider report period or log an advance on the Record tab."
                    }
                )
            }
        } else {
            items(summary.rows, key = { it.recordId }) { row ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${row.initiatorName} → ${row.receiverName}", style = MaterialTheme.typography.titleSmall)
                            Text(row.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            "${row.dateIso} • ID ${row.recordId.takeLast(8)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (row.sharedNote.isNotBlank()) {
                            Text("Shared note: ${row.sharedNote}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (row.responseExplanation.isNotBlank()) {
                            Text("Response: ${row.responseExplanation}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ReportStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun AcceptanceRing(percent: Float, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round)
        drawArc(track, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = stroke)
        drawArc(
            color = StatusAcceptedGreen,
            startAngle = -90f,
            sweepAngle = (percent.coerceIn(0f, 100f) / 100f) * 360f,
            useCenter = false,
            style = stroke
        )
    }
}

@Composable
private fun OutcomeBarChart(items: List<Triple<String, Int, Color>>) {
    val maxVal = (items.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { (label, count, color) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(label, style = MaterialTheme.typography.bodySmall)
                    Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = color)
                }
                Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
                    drawRoundRect(
                        color = track,
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        size = size
                    )
                    val fraction = count.toFloat() / maxVal.toFloat()
                    if (fraction > 0f) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset.Zero,
                            size = Size(size.width * fraction, size.height),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}
