package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.example.data.model.AdvanceStatus
import com.example.data.model.DailyActivityType
import com.example.ui.UmboniUiState
import com.example.ui.components.ConsentBanner
import com.example.ui.components.EmptyHintCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.dailyActivityColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun RecordScreen(
    state: UmboniUiState,
    initialMode: Int = 0,
    onInitiateAdvance: (sharedNote: String, privateNote: String, dateIso: String, status: AdvanceStatus) -> Unit,
    onLogDailyActivity: (dateIso: String, DailyActivityType, shareWithPartner: Boolean, privateNote: String) -> Unit
) {
    if (!state.isAuthoritativeInitiator) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.Center
        ) {
            EmptyHintCard(
                title = "Read-Only Companion Mode",
                message = "Only the primary Initiator can create or edit activity records."
            )
        }
        return
    }

    var tabMode by remember(initialMode) { mutableStateOf(initialMode.coerceIn(0, 1)) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var sharedNote by remember { mutableStateOf("") }
    var privateNote by remember { mutableStateOf("") }
    var initialStatus by remember { mutableStateOf(AdvanceStatus.PENDING) }
    var selectedActivity by remember { mutableStateOf(DailyActivityType.NOT_INTERESTED) }
    var shareDaily by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Record Activity",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Authoritative primary entry. Authorized shared records sync one-way to the Receiver companion.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = tabMode == 0,
                    onClick = { tabMode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("record_mode_advance")
                ) {
                    Text("Record Advance")
                }
                SegmentedButton(
                    selected = tabMode == 1,
                    onClick = { tabMode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.testTag("record_mode_daily")
                ) {
                    Text("Daily Activity")
                }
            }
        }

        // Date selector
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { date = date.minusDays(1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous day")
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = date.format(DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (date == LocalDate.now()) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = { date = date.plusDays(1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next day")
                    }
                }
            }
        }

        if (tabMode == 0) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Record Advance",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = state.activePair?.let {
                                "Authoritative entry synced one-way to ${state.partnerName}'s read-only companion."
                            } ?: "Not yet paired — saved locally until you pair your companion.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Outcome status", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AdvanceStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = initialStatus == st,
                                    onClick = { initialStatus = st },
                                    label = { Text(st.label) },
                                    modifier = Modifier.testTag("record_status_${st.name.lowercase()}")
                                )
                            }
                        }
                        OutlinedTextField(
                            value = sharedNote,
                            onValueChange = { if (it.length <= 500) sharedNote = it },
                            label = { Text("Optional shared note (synced to companion)") },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("advance_shared_note_input")
                        )
                        OutlinedTextField(
                            value = privateNote,
                            onValueChange = { if (it.length <= 1000) privateNote = it },
                            label = { Text("Optional private note (ONLY visible to you)") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            supportingText = {
                                Text("Stored privately in your account and excluded from companion sync and reports.")
                            },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("advance_private_note_input")
                        )
                        Button(
                            onClick = {
                                onInitiateAdvance(sharedNote, privateNote, date.toString(), initialStatus)
                                sharedNote = ""
                                privateNote = ""
                                initialStatus = AdvanceStatus.PENDING
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("submit_advance_button")
                        ) {
                            Text("Save & Sync Advance")
                        }
                    }
                }
            }
            item { ConsentBanner() }
        } else {
            item {
                Text(
                    text = "Select your daily status",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(DailyActivityType.entries, key = { it.name }) { type ->
                val isSelected = selectedActivity == type
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface,
                    tonalElevation = if (isSelected) 2.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedActivity = type }
                        .testTag("daily_option_${type.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { selectedActivity = type }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(type.label, style = MaterialTheme.typography.titleSmall)
                                StatusBadge(type.label, dailyActivityColor(type))
                            }
                            Text(
                                text = type.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Share with partner", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Off by default. Your private note is never shared.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = shareDaily,
                                onCheckedChange = { shareDaily = it },
                                enabled = state.activePair != null
                            )
                        }
                        OutlinedTextField(
                            value = privateNote,
                            onValueChange = { if (it.length <= 1000) privateNote = it },
                            label = { Text("Private reflection (owner only)") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onLogDailyActivity(date.toString(), selectedActivity, shareDaily, privateNote)
                                privateNote = ""
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("submit_daily_activity_button")
                        ) {
                            Text("Save Daily Activity")
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
