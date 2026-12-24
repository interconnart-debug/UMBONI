package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AdvanceEntity
import com.example.data.model.AdvanceStatus
import com.example.data.model.RolePreference
import com.example.ui.UmboniUiState
import com.example.ui.components.AvatarGlyph
import com.example.ui.components.ConsentBanner
import com.example.ui.components.EmptyHintCard
import com.example.ui.components.RoleBadge
import com.example.ui.components.StatusBadge
import com.example.ui.components.SyncStatusPill
import com.example.ui.components.advanceStatusColor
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
    onRespondAdvance: (AdvanceEntity, AdvanceStatus, String?) -> Unit,
    onSyncNow: () -> Unit
) {
    var declineDialogAdvance by remember { mutableStateOf<AdvanceEntity?>(null) }
    var withdrawDialogAdvance by remember { mutableStateOf<AdvanceEntity?>(null) }

    val awaitingMyResponse = remember(state.advances, state.userId) {
        state.advances.filter {
            it.receiverUid == state.userId &&
                (it.status == AdvanceStatus.PENDING.name || it.status == AdvanceStatus.ADVANCED.name)
        }
    }
    val myActiveSent = remember(state.advances, state.userId) {
        state.advances.filter {
            it.initiatorUid == state.userId &&
                (it.status == AdvanceStatus.PENDING.name ||
                    it.status == AdvanceStatus.ADVANCED.name ||
                    it.status == AdvanceStatus.ACCEPTED.name)
        }
    }
    val recentHistory = remember(state.advances) {
        state.advances.take(6)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Welcome Header Hero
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
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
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
                                        text = state.activePair?.let { "Paired with ${state.partnerName}" }
                                            ?: "Not paired yet — local-first mode",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
                                    )
                                }
                            }
                            SyncStatusPill(
                                isOnline = state.connectivity.isOnline,
                                pendingCount = state.pendingSyncCount,
                                isSyncing = state.isSyncing
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoleBadge(state.rolePreference)
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "Equal two-way rights",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Quick equal primary actions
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
                                    Icons.Outlined.AddCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Advance",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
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
                                    Icons.Outlined.EditCalendar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Daily Log",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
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
                                text = "Pair with your partner",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Use QR/invite code, Wi-Fi Direct, BLE, or Local Hotspot with mutual consent.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onOpenPairing,
                            modifier = Modifier.testTag("home_pair_partner_btn")
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pair")
                        }
                    }
                }
            }
        }

        // Role-adaptive ordering: RECEIVER sees incoming requests first; INITIATOR sees outgoing/status first.
        // Both roles retain 100% identical buttons and capabilities!
        val sectionsOrder = if (state.rolePreference == RolePreference.RECEIVER) {
            listOf("incoming", "outgoing")
        } else {
            listOf("outgoing", "incoming")
        }

        sectionsOrder.forEach { section ->
            if (section == "incoming" && awaitingMyResponse.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Awaiting Your Response (${awaitingMyResponse.size})",
                        subtitle = stringResource(R.string.decline_respect_note)
                    )
                }
                items(awaitingMyResponse, key = { "in_${it.recordId}" }) { adv ->
                    IncomingAdvanceCard(
                        advance = adv,
                        onAccept = { onRespondAdvance(adv, AdvanceStatus.ACCEPTED, null) },
                        onDecline = { declineDialogAdvance = adv },
                        onLeavePending = { onRespondAdvance(adv, AdvanceStatus.PENDING, null) }
                    )
                }
            }

            if (section == "outgoing" && myActiveSent.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Your Active Advances (${myActiveSent.size})",
                        subtitle = "You may withdraw an advance or consent at any time."
                    )
                }
                items(myActiveSent, key = { "out_${it.recordId}" }) { adv ->
                    OutgoingAdvanceCard(
                        advance = adv,
                        onWithdraw = { withdrawDialogAdvance = adv }
                    )
                }
            }
        }

        // Quick summary strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Total Records",
                    value = state.advances.size.toString(),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Accepted",
                    value = state.advances.count { it.status == AdvanceStatus.ACCEPTED.name }.toString(),
                    accent = StatusAcceptedGreen,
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
            }
        }

        // Consent reminder
        item {
            ConsentBanner()
        }

        // Recent Activity
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Shared Activity",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = onSyncNow,
                    modifier = Modifier.testTag("home_sync_now_btn")
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sync")
                }
            }
        }

        if (recentHistory.isEmpty()) {
            item {
                EmptyHintCard(
                    title = "No records yet",
                    message = "Tap Advance to send a respectful two-way advance, or Daily Log to record your day."
                )
            }
        } else {
            items(recentHistory, key = { "rec_${it.recordId}" }) { adv ->
                CompactAdvanceRow(advance = adv, myUid = state.userId)
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    // Optional decline explanation dialog
    declineDialogAdvance?.let { adv ->
        var explanation by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { declineDialogAdvance = null },
            title = { Text("Decline advance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.decline_respect_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = explanation,
                        onValueChange = { if (it.length <= 500) explanation = it },
                        label = { Text("Optional explanation") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRespondAdvance(adv, AdvanceStatus.DECLINED, explanation.ifBlank { null })
                        declineDialogAdvance = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusDeclinedRed)
                ) {
                    Text("Decline")
                }
            },
            dismissButton = {
                TextButton(onClick = { declineDialogAdvance = null }) { Text("Cancel") }
            }
        )
    }

    // Withdraw confirmation dialog
    withdrawDialogAdvance?.let { adv ->
        var reason by remember { mutableStateOf("") }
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
                        onRespondAdvance(adv, AdvanceStatus.WITHDRAWN, reason.ifBlank { null })
                        withdrawDialogAdvance = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusWithdrawnOrange)
                ) {
                    Text("Withdraw")
                }
            },
            dismissButton = {
                TextButton(onClick = { withdrawDialogAdvance = null }) { Text("Cancel") }
            }
        )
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
private fun IncomingAdvanceCard(
    advance: AdvanceEntity,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onLeavePending: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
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
                Text(
                    text = "From ${advance.initiatorName}",
                    style = MaterialTheme.typography.titleMedium
                )
                StatusBadge("Pending", StatusPendingYellow)
            }
            Text(
                text = formatTimestamp(advance.eventTimeMillis),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = StatusAcceptedGreen),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("accept_advance_btn")
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Accept")
                }
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("decline_advance_btn")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Decline")
                }
            }
            TextButton(
                onClick = onLeavePending,
                modifier = Modifier.align(Alignment.End)
            ) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Leave pending for later")
            }
        }
    }
}

@Composable
private fun OutgoingAdvanceCard(
    advance: AdvanceEntity,
    onWithdraw: () -> Unit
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "To ${advance.receiverName}",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                StatusBadge(st.label, advanceStatusColor(st))
            }
            Text(
                text = formatTimestamp(advance.eventTimeMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AnimatedVisibility(visible = !advance.privateNote.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = "Private note",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Private note saved (only visible to you)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = onWithdraw,
                modifier = Modifier
                    .align(Alignment.End)
                    .height(48.dp)
                    .testTag("withdraw_advance_btn")
            ) {
                Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (st == AdvanceStatus.ACCEPTED) "Withdraw consent" else "Withdraw")
            }
        }
    }
}

@Composable
private fun CompactAdvanceRow(advance: AdvanceEntity, myUid: String) {
    val st = AdvanceStatus.safeParse(advance.status)
    val badgeColor = advanceStatusColor(st)
    val direction = if (advance.initiatorUid == myUid) {
        "You → ${advance.receiverName}"
    } else {
        "${advance.initiatorName} → You"
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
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
