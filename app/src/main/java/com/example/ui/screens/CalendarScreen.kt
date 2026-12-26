package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.AdvanceEntity
import com.example.data.local.DailyActivityEntity
import com.example.data.model.AdvanceStatus
import com.example.data.model.CalendarFilter
import com.example.data.model.DailyActivityType
import com.example.ui.UmboniUiState
import com.example.ui.components.EmptyHintCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.advanceStatusColor
import com.example.ui.components.dailyActivityColor
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusInitiatedBlue
import com.example.ui.theme.StatusNoAdvanceGrey
import com.example.ui.theme.StatusNotInterestedPurple
import com.example.ui.theme.StatusPendingYellow
import com.example.ui.theme.StatusWithdrawnOrange
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton

private enum class CalendarViewMode(val label: String) {
    DAILY("Day"),
    WEEKLY("Week"),
    MONTHLY("Month"),
    ANNUAL("Year")
}

@Composable
fun CalendarScreen(
    state: UmboniUiState,
    onEditAdvance: (AdvanceEntity, AdvanceStatus, String?, String?, String?) -> Unit = { _, _, _, _, _ -> },
    onDeleteAdvance: (AdvanceEntity) -> Unit = {},
    onDeleteDailyActivity: (DailyActivityEntity) -> Unit = {}
) {
    val isInitiator = state.isAuthoritativeInitiator
    var mode by remember { mutableStateOf(CalendarViewMode.MONTHLY) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var visibleMonth by remember { mutableStateOf(YearMonth.now()) }
    var visibleYear by remember { mutableStateOf(LocalDate.now().year) }
    var activeFilter by remember { mutableStateOf(CalendarFilter.ALL) }
    var editTarget by remember { mutableStateOf<AdvanceEntity?>(null) }

    val filteredAdvances = remember(state.advances, activeFilter, state.userId) {
        state.advances.filter { adv ->
            when (activeFilter) {
                CalendarFilter.ALL -> true
                CalendarFilter.MY_ADVANCES -> adv.initiatorUid == state.userId
                CalendarFilter.PARTNER_ADVANCES -> adv.initiatorUid != state.userId
                CalendarFilter.ACCEPTED -> adv.status == AdvanceStatus.ACCEPTED.name
                CalendarFilter.DECLINED -> adv.status == AdvanceStatus.DECLINED.name
                CalendarFilter.PENDING -> adv.status == AdvanceStatus.PENDING.name || adv.status == AdvanceStatus.ADVANCED.name
                CalendarFilter.WITHDRAWN -> adv.status == AdvanceStatus.WITHDRAWN.name
            }
        }
    }

    val advByDate = remember(filteredAdvances) { filteredAdvances.groupBy { it.dateIso } }
    val dailyByDate = remember(state.dailyActivities) { state.dailyActivities.groupBy { it.dateIso } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isInitiator) "Relationship Calendar" else "Shared Calendar (Read-Only)",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (isInitiator) {
                    "Runs indefinitely across months and years. Select a record to edit status or delete."
                } else {
                    "Synced one-way from the Initiator. Companion calendar is read-only."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // View mode switcher: Daily / Weekly / Monthly / Annual
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                CalendarViewMode.entries.forEachIndexed { idx, vm ->
                    SegmentedButton(
                        selected = mode == vm,
                        onClick = { mode = vm },
                        shape = SegmentedButtonDefaults.itemShape(idx, CalendarViewMode.entries.size),
                        modifier = Modifier.testTag("calendar_mode_${vm.name.lowercase()}")
                    ) {
                        Text(vm.label, maxLines = 1)
                    }
                }
            }
        }

        // Filter chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CalendarFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("calendar_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Calendar body
        item {
            when (mode) {
                CalendarViewMode.DAILY -> {
                    PeriodNavigator(
                        title = selectedDate.format(DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")),
                        onPrev = { selectedDate = selectedDate.minusDays(1) },
                        onNext = { selectedDate = selectedDate.plusDays(1) }
                    )
                }

                CalendarViewMode.WEEKLY -> {
                    val startOfWeek = selectedDate.with(DayOfWeek.MONDAY)
                    PeriodNavigator(
                        title = "${startOfWeek.format(DateTimeFormatter.ofPattern("MMM d"))} – ${
                            startOfWeek.plusDays(6).format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
                        }",
                        onPrev = { selectedDate = selectedDate.minusWeeks(1) },
                        onNext = { selectedDate = selectedDate.plusWeeks(1) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (0..6).forEach { offset ->
                            val d = startOfWeek.plusDays(offset.toLong())
                            val dots = dayIndicatorColors(advByDate[d.toString()], dailyByDate[d.toString()])
                            DayCell(
                                dayText = d.dayOfMonth.toString(),
                                subLabel = d.dayOfWeek.name.take(3),
                                isSelected = d == selectedDate,
                                isToday = d == LocalDate.now(),
                                dotColors = dots,
                                onClick = { selectedDate = d },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                CalendarViewMode.MONTHLY -> {
                    PeriodNavigator(
                        title = visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                        onPrev = { visibleMonth = visibleMonth.minusMonths(1) },
                        onNext = { visibleMonth = visibleMonth.plusMonths(1) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    MonthGrid(
                        yearMonth = visibleMonth,
                        selectedDate = selectedDate,
                        advByDate = advByDate,
                        dailyByDate = dailyByDate,
                        onSelectDate = { selectedDate = it }
                    )
                }

                CalendarViewMode.ANNUAL -> {
                    PeriodNavigator(
                        title = visibleYear.toString(),
                        onPrev = { visibleYear-- },
                        onNext = { visibleYear++ }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AnnualOverviewGrid(
                        year = visibleYear,
                        filteredAdvances = filteredAdvances,
                        dailyActivities = state.dailyActivities,
                        onSelectMonth = { ym ->
                            visibleMonth = ym
                            selectedDate = ym.atDay(1)
                            mode = CalendarViewMode.MONTHLY
                        }
                    )
                }
            }
        }

        // Color legend (exact Part 8 indicators)
        item {
            CalendarLegend()
        }

        // Selected day details
        item {
            Text(
                text = "Records for ${selectedDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        val dayAdvances = advByDate[selectedDate.toString()].orEmpty()
        val dayActivities = dailyByDate[selectedDate.toString()].orEmpty()

        if (dayAdvances.isEmpty() && dayActivities.isEmpty()) {
            item {
                EmptyHintCard(
                    title = "No entries on this day",
                    message = if (isInitiator) {
                        "Select another date or switch to Record to log an advance or daily status."
                    } else {
                        "No shared records were synced for this date."
                    }
                )
            }
        } else {
            items(dayAdvances, key = { "cal_adv_${it.recordId}" }) { adv ->
                CalendarAdvanceDetailCard(
                    advance = adv,
                    myUid = state.userId,
                    isInitiator = isInitiator,
                    onEdit = { editTarget = adv },
                    onDelete = { onDeleteAdvance(adv) }
                )
            }
            items(dayActivities, key = { "cal_day_${it.recordId}" }) { act ->
                CalendarDailyDetailCard(
                    activity = act,
                    isInitiator = isInitiator,
                    onDelete = { onDeleteDailyActivity(act) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (isInitiator) {
        editTarget?.let { adv ->
            var status by remember(adv.recordId) { mutableStateOf(AdvanceStatus.safeParse(adv.status)) }
            var sharedNote by remember(adv.recordId) { mutableStateOf(adv.sharedNote.orEmpty()) }
            var explanation by remember(adv.recordId) { mutableStateOf(adv.responseExplanation.orEmpty()) }
            var dateIso by remember(adv.recordId) { mutableStateOf(adv.dateIso) }

            AlertDialog(
                onDismissRequest = { editTarget = null },
                title = { Text("Edit Record") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            label = { Text("Status explanation") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        onEditAdvance(adv, status, explanation.ifBlank { null }, sharedNote, dateIso)
                        editTarget = null
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { editTarget = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun PeriodNavigator(
    title: String,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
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
            IconButton(onClick = onPrev) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous period")
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = onNext) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next period")
            }
        }
    }
}

@Composable
private fun MonthGrid(
    yearMonth: YearMonth,
    selectedDate: LocalDate,
    advByDate: Map<String, List<AdvanceEntity>>,
    dailyByDate: Map<String, List<DailyActivityEntity>>,
    onSelectDate: (LocalDate) -> Unit
) {
    val firstDay = yearMonth.atDay(1)
    val startOffset = (firstDay.dayOfWeek.value - 1) // Monday = 0
    val daysInMonth = yearMonth.lengthOfMonth()
    val totalCells = ((startOffset + daysInMonth + 6) / 7) * 7
    val headers = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                headers.forEach { h ->
                    Text(
                        text = h,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            for (row in 0 until (totalCells / 7)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0..6) {
                        val cellIdx = row * 7 + col
                        val dayNum = cellIdx - startOffset + 1
                        if (dayNum in 1..daysInMonth) {
                            val date = yearMonth.atDay(dayNum)
                            val dots = dayIndicatorColors(advByDate[date.toString()], dailyByDate[date.toString()])
                            DayCell(
                                dayText = dayNum.toString(),
                                subLabel = null,
                                isSelected = date == selectedDate,
                                isToday = date == LocalDate.now(),
                                dotColors = dots,
                                onClick = { onSelectDate(date) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    dayText: String,
    subLabel: String?,
    isSelected: Boolean,
    isToday: Boolean,
    dotColors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val fg = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .aspectRatio(if (subLabel != null) 0.85f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .then(
                if (isToday && !isSelected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                } else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) fg.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = dayText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
                ),
                color = fg
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                dotColors.take(3).forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Color.White else c)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnnualOverviewGrid(
    year: Int,
    filteredAdvances: List<AdvanceEntity>,
    dailyActivities: List<DailyActivityEntity>,
    onSelectMonth: (YearMonth) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0..3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (col in 0..2) {
                    val monthNum = row * 3 + col + 1
                    val ym = YearMonth.of(year, monthNum)
                    val prefix = ym.toString()
                    val mAdvs = filteredAdvances.filter { it.dateIso.startsWith(prefix) }
                    val mAccepted = mAdvs.count { it.status == AdvanceStatus.ACCEPTED.name }
                    val mDeclined = mAdvs.count { it.status == AdvanceStatus.DECLINED.name }
                    val mDaily = dailyActivities.count { it.dateIso.startsWith(prefix) }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectMonth(ym) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${mAdvs.size} adv • $mDaily log",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (mAccepted > 0) MiniCountDot(mAccepted, StatusAcceptedGreen)
                                if (mDeclined > 0) MiniCountDot(mDeclined, StatusDeclinedRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCountDot(count: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(modifier = Modifier.width(2.dp))
        Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun CalendarLegend() {
    val entries = listOf(
        "Accepted" to StatusAcceptedGreen,
        "Declined" to StatusDeclinedRed,
        "Pending" to StatusPendingYellow,
        "Initiated" to StatusInitiatedBlue,
        "Not interested" to StatusNotInterestedPurple,
        "No advance" to StatusNoAdvanceGrey,
        "Withdrawn" to StatusWithdrawnOrange
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        entries.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CalendarAdvanceDetailCard(
    advance: AdvanceEntity,
    myUid: String,
    isInitiator: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val st = AdvanceStatus.safeParse(advance.status)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (advance.initiatorUid == myUid) "You → ${advance.receiverName}"
                    else "${advance.initiatorName} → ${advance.receiverName}",
                    style = MaterialTheme.typography.titleSmall
                )
                StatusBadge(st.label, advanceStatusColor(st))
            }
            Text(
                text = formatTimestamp(advance.eventTimeMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!advance.sharedNote.isNullOrBlank()) {
                Text("Shared note: ${advance.sharedNote}", style = MaterialTheme.typography.bodySmall)
            }
            if (!advance.responseExplanation.isNullOrBlank()) {
                Text("Response note: ${advance.responseExplanation}", style = MaterialTheme.typography.bodySmall)
            }
            if (!advance.privateNote.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Private (only you): ${advance.privateNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (isInitiator) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onEdit) { Text("Edit") }
                    TextButton(onClick = onDelete) { Text("Delete", color = StatusDeclinedRed) }
                }
            }
        }
    }
}

@Composable
private fun CalendarDailyDetailCard(
    activity: DailyActivityEntity,
    isInitiator: Boolean,
    onDelete: () -> Unit
) {
    val type = DailyActivityType.safeParse(activity.activityType)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${activity.ownerName} • Daily Log", style = MaterialTheme.typography.titleSmall)
                StatusBadge(type.label, dailyActivityColor(type))
            }
            Text(
                text = if (activity.shareWithPartner) "Shared with companion" else "Private daily record",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!activity.privateNote.isNullOrBlank()) {
                Text(
                    text = "Private note: ${activity.privateNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (isInitiator) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDelete) { Text("Delete", color = StatusDeclinedRed) }
                }
            }
        }
    }
}

private fun dayIndicatorColors(
    advances: List<AdvanceEntity>?,
    activities: List<DailyActivityEntity>?
): List<Color> {
    val colors = mutableListOf<Color>()
    advances?.forEach { colors.add(advanceStatusColor(AdvanceStatus.safeParse(it.status))) }
    activities?.forEach { colors.add(dailyActivityColor(DailyActivityType.safeParse(it.activityType))) }
    return colors.distinct()
}
