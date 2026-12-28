package com.example.ui.screens

import com.example.ui.components.UmboniIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AdvanceEntity
import com.example.data.model.AdvanceStatus
import com.example.data.model.DailyActivityType
import com.example.data.model.RoleTransferRequestDoc
import com.example.ui.UmboniUiState
import com.example.ui.components.AvatarGlyph
import com.example.ui.components.ConsentBanner
import com.example.ui.components.EmptyHintCard
import com.example.ui.components.RoleBadge
import com.example.ui.components.StatusBadge
import com.example.ui.components.SyncStatusPill
import com.example.ui.components.advanceStatusColor
import com.example.ui.components.dailyActivityColor
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusPendingYellow
import com.example.ui.theme.StatusWithdrawnOrange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    state: UmboniUiState,
    onNavigateToRecord: (Int) -> Unit,
    onOpenPairing: () -> Unit,
    onRespondAdvance: (AdvanceEntity, AdvanceStatus, String?, String?, String?) -> Unit,
    onDeleteAdvance: (AdvanceEntity) -> Unit,
    onRespondRoleTransfer: (RoleTransferRequestDoc, Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onOpenChat: (linkedRecordId: String?, linkedRecordLabel: String?) -> Unit
) {
    val isInitiator = state.isAuthoritativeInitiator
    var editDialogAdvance by remember { mutableStateOf<AdvanceEntity?>(null) }
    var deleteDialogAdvance by remember { mutableStateOf<AdvanceEntity?>(null) }
    var withdrawDialogAdvance by remember { mutableStateOf<AdvanceEntity?>(null) }

    val activeRecords = remember(state.advances) {
        state.advances.filter {
            it.status == AdvanceStatus.PENDING.name ||
                it.status == AdvanceStatus.ADVANCED.name ||
                it.status == AdvanceStatus.ACCEPTED.name
        }
    }
    val recentHistory = remember(state.advances) { state.advances.take(8) }
    val latestDaily = remember(state.dailyActivities) { state.dailyActivities.firstOrNull() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Header (adapts cleanly for Initiator vs Read-Only Spouse Companion)
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                AvatarGlyph(
                                    index = state.profile.avatarIndex.toInt(),
                                    size = 46.dp,
                                    containerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Hello, ${state.profile.displayName}",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = state.activePair?.let {
                                            if (isInitiator) "Primary Initiator • Synced with ${state.partnerName}"
                                            else "Companion view • Synced from ${state.partnerName}"
                                        } ?: if (isInitiator) {
                                            "Not paired yet — local primary mode"
                                        } else {
                                            "Not paired yet — enter Initiator's invite code"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            SyncStatusPill(
                                isOnline = state.connectivity.isOnline,
                                pendingCount = if (isInitiator) state.pendingSyncCount else 0,
                                isSyncing = state.isSyncing
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoleBadge(state.authoritativeRole)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    if (!isInitiator) {
                                        Icon(
                                            Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = if (isInitiator) "Primary data entry" else "Read-only companion",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }

                        if (isInitiator) {
                            // Initiator primary data-entry buttons ONLY shown to authoritative Initiator
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onNavigateToRecord(0) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("home_initiate_advance_btn")
                                ) {
                                    Icon(
                                        UmboniIcons.OutlinedAddCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Advance", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onNavigateToRecord(1) },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("home_log_activity_btn")
                                ) {
                                    Icon(
                                        UmboniIcons.OutlinedEditCalendar,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Daily Log", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }
                        } else {
                            // Read-only Companion sync bar (zero data-entry controls)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "One-way automatic sync",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Text(
                                            text = state.lastSyncedAtMillis?.let {
                                                "Updated ${formatTimestamp(it)}"
                                            } ?: "Waiting for Initiator updates",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                        )
                                    }
                                    TextButton(
                                        onClick = onSyncNow,
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("companion_refresh_btn")
                                    ) {
                                        Icon(UmboniIcons.OutlinedSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Refresh")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pending mutual-approval Role Transfer alert
        state.pendingRoleTransfer?.let { xfer ->
            item {
                val iRequested = xfer.requestedByUid == state.userId
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (iRequested) "Role Transfer Pending Partner Approval"
                            else "Partner Requested a Role Transfer",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = "Switching Initiator authority preserves all historical records and original attribution.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        if (!xfer.reason.isNullOrBlank()) {
                            Text(
                                text = "Reason: ${xfer.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!iRequested) {
                                Button(
                                    onClick = { onRespondRoleTransfer(xfer, true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusAcceptedGreen),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Approve Transfer")
                                }
                            }
                            OutlinedButton(
                                onClick = { onRespondRoleTransfer(xfer, false) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text(if (iRequested) "Cancel Request" else "Decline")
                            }
                        }
                    }
                }
            }
        }

        // Pairing banner if not connected
        if (state.activePair == null) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isInitiator) "Pair your companion" else "Connect to Initiator",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isInitiator) {
                                    "Generate a QR/invite code or use Wi-Fi Direct, BLE, or Hotspot."
                                } else {
                                    "Enter the Initiator's invitation code to sync authorized records read-only."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onOpenPairing,
                            modifier = Modifier.testTag("home_pair_partner_btn")
                        ) {
                            Icon(UmboniIcons.OutlinedLink, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pair")
                        }
                    }
                }
            }
        }

        // Private Chat quick entry card
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Private Partner Chat",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (state.chatMessages.isEmpty()) {
                                "Offline LAN & optional Supabase cloud sync"
                            } else {
                                "${state.chatMessages.size} message(s) saved privately"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { onOpenChat(null, null) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("home_open_chat_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Chat")
                    }
                }
            }
        }

        // Quick 4-status summary strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = "Accepted",
                    value = state.advances.count { it.status == AdvanceStatus.ACCEPTED.name }.toString(),
                    accent = StatusAcceptedGreen,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Declined",
                    value = state.advances.count { it.status == AdvanceStatus.DECLINED.name }.toString(),
                    accent = StatusDeclinedRed,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Pending",
                    value = state.advances.count {
                        it.status == AdvanceStatus.PENDING.name || it.status == AdvanceStatus.ADVANCED.name
                    }.toString(),
                    accent = StatusPendingYellow,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Withdrawn",
                    value = state.advances.count { it.status == AdvanceStatus.WITHDRAWN.name }.toString(),
                    accent = StatusWithdrawnOrange,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Latest shared daily status card
        latestDaily?.let { daily ->
            item {
                val type = DailyActivityType.safeParse(daily.activityType)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Latest Daily Status (${daily.dateIso})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (daily.shareWithPartner) "Shared from ${daily.ownerName}" else "Private daily log",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusBadge(type.label, dailyActivityColor(type))
                    }
                }
            }
        }

        // Active records management (Initiator gets full controls; Receiver gets read-only cards)
        if (isInitiator && activeRecords.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Manage Active Records (${activeRecords.size})",
                    subtitle = "Record outcomes (Accepted, Declined, Pending, Withdrawn), edit, or delete authorized entries."
                )
            }
            items(activeRecords, key = { "mgr_${it.recordId}" }) { adv ->
                InitiatorAdvanceCard(
                    advance = adv,
                    onSetStatus = { st -> onRespondAdvance(adv, st, null, null, null) },
                    onEdit = { editDialogAdvance = adv },
                    onWithdraw = { withdrawDialogAdvance = adv },
                    onDelete = { deleteDialogAdvance = adv },
                    onChatAbout = {
                        onOpenChat(
                            adv.recordId,
                            "${adv.dateIso} • ${AdvanceStatus.safeParse(adv.status).label}"
                        )
                    }
                )
            }
        }

        // Consent reminder
        item { ConsentBanner() }

        // Recent Shared Activity
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isInitiator) "Recent Activity (${state.advances.size})"
                    else "Synced Activity Updates (${state.advances.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = onSyncNow,
                    modifier = Modifier.testTag("home_sync_now_btn")
                ) {
                    Icon(UmboniIcons.OutlinedSync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sync")
                }
            }
        }

        if (recentHistory.isEmpty()) {
            item {
                EmptyHintCard(
                    title = if (isInitiator) "No records yet" else "No shared records yet",
                    message = if (isInitiator) {
                        "Tap Advance to record an advance, or Daily Log to record your day."
                    } else {
                        "Records saved by your partner in the Initiator app will automatically appear here in read-only mode."
                    }
                )
            }
        } else {
            items(recentHistory, key = { "rec_${it.recordId}" }) { adv ->
                CompactAdvanceRow(
                    advance = adv,
                    myUid = state.userId,
                    isInitiator = isInitiator,
                    onEdit = if (isInitiator) ({ editDialogAdvance = adv }) else null,
                    onDelete = if (isInitiator) ({ deleteDialogAdvance = adv }) else null,
                    onChatAbout = {
                        onOpenChat(
                            adv.recordId,
                            "${adv.dateIso} • ${AdvanceStatus.safeParse(adv.status).label}"
                        )
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    // Initiator-only Edit / Update Status Dialog
    if (isInitiator) {
        editDialogAdvance?.let { adv ->
            var status by remember(adv.recordId) { mutableStateOf(AdvanceStatus.safeParse(adv.status)) }
            var sharedNote by remember(adv.recordId) { mutableStateOf(adv.sharedNote.orEmpty()) }
            var explanation by remember(adv.recordId) { mutableStateOf(adv.responseExplanation.orEmpty()) }
            var dateIso by remember(adv.recordId) { mutableStateOf(adv.dateIso) }

            AlertDialog(
                onDismissRequest = { editDialogAdvance = null },
                title = { Text("Edit Advance Record") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Status", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AdvanceStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = status == st,
                                    onClick = { status = st },
                                    label = { Text(st.label) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = dateIso,
                            onValueChange = { if (it.length <= 10) dateIso = it },
                            label = { Text("Date (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sharedNote,
                            onValueChange = { if (it.length <= 500) sharedNote = it },
                            label = { Text("Shared note") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = explanation,
                            onValueChange = { if (it.length <= 500) explanation = it },
                            label = { Text("Optional status explanation") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        onRespondAdvance(adv, status, explanation.ifBlank { null }, sharedNote, dateIso)
                        editDialogAdvance = null
                    }) { Text("Save Changes") }
                },
                dismissButton = {
                    TextButton(onClick = { editDialogAdvance = null }) { Text("Cancel") }
                }
            )
        }

        withdrawDialogAdvance?.let { adv ->
            var reason by remember(adv.recordId) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { withdrawDialogAdvance = null },
                title = { Text("Withdraw advance") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "The record will be preserved as Withdrawn so history remains clear and transparent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { if (it.length <= 500) reason = it },
                            label = { Text("Optional note") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onRespondAdvance(adv, AdvanceStatus.WITHDRAWN, reason.ifBlank { null }, null, null)
                            withdrawDialogAdvance = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusWithdrawnOrange)
                    ) { Text("Withdraw") }
                },
                dismissButton = {
                    TextButton(onClick = { withdrawDialogAdvance = null }) { Text("Cancel") }
                }
            )
        }

        deleteDialogAdvance?.let { adv ->
            AlertDialog(
                onDismissRequest = { deleteDialogAdvance = null },
                title = { Text("Delete record?") },
                text = {
                    Text(
                        "This permanently removes record ID ${adv.recordId.takeLast(6)} from both the Initiator and synced Companion view."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDeleteAdvance(adv)
                            deleteDialogAdvance = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusDeclinedRed)
                    ) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { deleteDialogAdvance = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InitiatorAdvanceCard(
    advance: AdvanceEntity,
    onSetStatus: (AdvanceStatus) -> Unit,
    onEdit: () -> Unit,
    onWithdraw: () -> Unit,
    onDelete: () -> Unit,
    onChatAbout: () -> Unit
) {
    val st = AdvanceStatus.safeParse(advance.status)
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${advance.initiatorName} → ${advance.receiverName}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusBadge(st.label, advanceStatusColor(st))
            }
            Text(
                text = "${advance.dateIso} • ${formatTimestamp(advance.eventTimeMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!advance.sharedNote.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = advance.sharedNote,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            AnimatedVisibility(visible = !advance.privateNote.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, contentDescription = "Private note", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Private note saved (never synced to Receiver)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (st == AdvanceStatus.PENDING || st == AdvanceStatus.ADVANCED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSetStatus(AdvanceStatus.ACCEPTED) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusAcceptedGreen),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("accept_advance_btn")
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Accept")
                    }
                    OutlinedButton(
                        onClick = { onSetStatus(AdvanceStatus.DECLINED) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("decline_advance_btn")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Decline")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onChatAbout) {
                    Text("Chat")
                }
                TextButton(onClick = onEdit, modifier = Modifier.testTag("edit_advance_btn")) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }
                TextButton(onClick = onWithdraw, modifier = Modifier.testTag("withdraw_advance_btn")) {
                    Icon(UmboniIcons.OutlinedUndo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Withdraw")
                }
                TextButton(onClick = onDelete, modifier = Modifier.testTag("delete_advance_btn")) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, tint = StatusDeclinedRed, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete", color = StatusDeclinedRed)
                }
            }
        }
    }
}

@Composable
private fun CompactAdvanceRow(
    advance: AdvanceEntity,
    myUid: String,
    isInitiator: Boolean,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onChatAbout: () -> Unit
) {
    val st = AdvanceStatus.safeParse(advance.status)
    val badgeColor = advanceStatusColor(st)
    val direction = if (advance.initiatorUid == myUid) {
        "You → ${advance.receiverName}"
    } else {
        "${advance.initiatorName} → ${advance.receiverName}"
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = direction,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${advance.dateIso} • ID ${advance.recordId.takeLast(6)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusBadge(st.label, badgeColor)
            }
            if (!advance.sharedNote.isNullOrBlank()) {
                Text(
                    text = advance.sharedNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!advance.responseExplanation.isNullOrBlank()) {
                Text(
                    text = "Note: ${advance.responseExplanation}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onChatAbout) { Text("Chat") }
                if (isInitiator) {
                    onEdit?.let {
                        TextButton(onClick = it) { Text("Edit") }
                    }
                    onDelete?.let {
                        TextButton(onClick = it) { Text("Delete", color = StatusDeclinedRed) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

fun formatTimestamp(millis: Long): String {
    return try {
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        dt.format(DateTimeFormatter.ofPattern("MMM d, yyyy • HH:mm"))
    } catch (_: Exception) {
        "Recorded"
    }
}
