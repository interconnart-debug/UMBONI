package com.example.ui.screens

import com.example.ui.components.UmboniIcons

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ColorPaletteOption
import com.example.data.model.GenderOption
import com.example.data.model.RolePreference
import com.example.data.model.ThemeModeOption
import com.example.data.model.ThemePreset
import com.example.ui.UmboniUiState
import com.example.ui.components.AvatarGlyph
import androidx.compose.material3.Checkbox
import com.example.data.model.RoleTransferRequestDoc
import com.example.ui.components.RoleBadge
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.parseHexColor

@Composable
fun SettingsScreen(
    state: UmboniUiState,
    onOpenPairing: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onUpdateGender: (GenderOption) -> Unit,
    onUpdateAvatar: (Int) -> Unit,
    onUpdateThemePreset: (ThemePreset) -> Unit,
    onUpdatePalette: (ColorPaletteOption) -> Unit,
    onUpdateThemeMode: (ThemeModeOption) -> Unit,
    onUpdateCustomColors: (String?, String?) -> Unit,
    onUpdateFontScale: (Float) -> Unit,
    onUpdateNotifications: (
        discreet: Boolean,
        partnerAdvance: Boolean,
        response: Boolean,
        withdraw: Boolean,
        sync: Boolean,
        weeklyReport: Boolean
    ) -> Unit,
    onEnablePin: (String) -> Boolean,
    onEnablePassword: (String) -> Boolean,
    onDisablePin: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onLockNow: () -> Unit,
    onSyncNow: () -> Unit,
    onBuildBackupJson: () -> String,
    onRequestRoleTransfer: (backupConfirmed: Boolean, reason: String) -> Unit,
    onRespondRoleTransfer: (RoleTransferRequestDoc, Boolean) -> Unit,
    onMessage: (String) -> Unit,
    onCheckSupabaseHealth: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var nameDraft by remember(state.profile.displayName) { mutableStateOf(state.profile.displayName) }
    var customAccentDraft by remember(state.profile.customAccentHex) {
        mutableStateOf(state.profile.customAccentHex ?: "#1B4332")
    }
    var customBgDraft by remember(state.profile.customBgHex) {
        mutableStateOf(state.profile.customBgHex ?: "#FAF8F4")
    }
    var showPinDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showRoleTransferDialog by remember { mutableStateOf(false) }
    var backupExportedThisSession by remember { mutableStateOf(false) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = onBuildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                backupExportedThisSession = true
                onMessage("Backup snapshot saved.")
            } catch (e: Exception) {
                onMessage("Backup failed: ${e.localizedMessage}")
            }
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Personalization stays strictly on your device and never changes your partner's theme or permissions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 1. Profile & Equal Role Preference
        item {
            SettingsCard(icon = Icons.Outlined.Person, title = "Profile & Role Presentation") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    (0..5).forEach { idx ->
                        val selected = state.profile.avatarIndex.toInt() == idx
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onUpdateAvatar(idx) }
                                .padding(3.dp)
                        ) {
                            AvatarGlyph(idx, size = 44.dp)
                        }
                    }
                }
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { if (it.length <= 60) nameDraft = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(onClick = { onUpdateDisplayName(nameDraft) }) {
                            Text("Save")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Optional gender (personalization only)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GenderOption.entries.forEach { g ->
                        FilterChip(
                            selected = state.genderOption == g,
                            onClick = { onUpdateGender(g) },
                            label = { Text(g.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Authoritative Role", style = MaterialTheme.typography.labelMedium)
                    RoleBadge(state.authoritativeRole)
                }
                Text(
                    stringResource(R.string.role_gender_neutral_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Administrative Role Transfer (optional, mutual approval required)
        if (state.activePair != null) {
            item {
                SettingsCard(icon = UmboniIcons.OutlinedBalance, title = "Role Transfer (Mutual Approval)") {
                    val pending = state.pendingRoleTransfer
                    if (pending != null) {
                        val iRequested = pending.requestedByUid == state.userId
                        Text(
                            text = if (iRequested) {
                                "Your role transfer request is waiting for your partner's explicit approval."
                            } else {
                                "Your partner requested to transfer Initiator authority. Approving preserves all history and original attribution."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!iRequested) {
                                Button(
                                    onClick = { onRespondRoleTransfer(pending, true) },
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                        containerColor = StatusAcceptedGreen
                                    ),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("Approve") }
                            }
                            OutlinedButton(
                                onClick = { onRespondRoleTransfer(pending, false) },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text(if (iRequested) "Cancel" else "Decline") }
                        }
                    } else {
                        Text(
                            text = "Optional administrative operation to swap Initiator and Receiver roles. Requires backup confirmation and explicit approval from both accounts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { saveBackupLauncher.launch("UMBONI_backup_${System.currentTimeMillis()}.json") },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Backup JSON") }
                            Button(
                                onClick = { showRoleTransferDialog = true },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("settings_role_transfer_btn")
                            ) { Text("Transfer Role") }
                        }
                    }
                }
            }
        }

        // 2. Pairing & Devices
        item {
            SettingsCard(icon = UmboniIcons.OutlinedLink, title = "Pairing & Connection") {
                Text(
                    state.activePair?.let {
                        "Paired with ${state.partnerName} (${it.status})"
                    } ?: "No active partner paired yet.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Recommended: ${state.connectivity.recommendedMethod.label} • Queued offline: ${state.pendingSyncCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenPairing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_open_pairing_btn")
                    ) {
                        Text("Pair Device")
                    }
                    OutlinedButton(
                        onClick = onSyncNow,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(UmboniIcons.OutlinedSync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync")
                    }
                }
                Text(
                    "Supabase cloud sync: ${state.supabaseConfig.statusLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.supabaseHealthNote?.let { note ->
                    Text(
                        "Last check: $note",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedButton(
                    onClick = onCheckSupabaseHealth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_check_supabase_btn")
                ) {
                    Text("Check Supabase Connection")
                }
            }
        }

        // 3. Theme & Personalization
        item {
            SettingsCard(icon = UmboniIcons.OutlinedPalette, title = "Theme & Personalisation") {
                Text("Preset style", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.themePreset == preset,
                            onClick = { onUpdateThemePreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                Text("Appearance", style = MaterialTheme.typography.labelMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeModeOption.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = state.themeMode == mode,
                            onClick = { onUpdateThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(idx, ThemeModeOption.entries.size)
                        ) {
                            Text(mode.label)
                        }
                    }
                }

                Text("Color palette", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ColorPaletteOption.entries.forEach { option ->
                        val selected = state.colorPalette == option
                        val swatch = parseHexColor(option.hexPreview, MaterialTheme.colorScheme.primary)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable { onUpdatePalette(option) }
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.3f),
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = option.label.substringBefore(" "),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                if (state.colorPalette == ColorPaletteOption.CUSTOM || state.themePreset == ThemePreset.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customAccentDraft,
                            onValueChange = { customAccentDraft = it },
                            label = { Text("Accent #HEX") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customBgDraft,
                            onValueChange = { customBgDraft = it },
                            label = { Text("Bg #HEX") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedButton(
                        onClick = { onUpdateCustomColors(customAccentDraft, customBgDraft) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Apply Custom Colors") }
                }

                Text(
                    "Font size: ${(state.profile.fontScale * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = state.profile.fontScale.toFloat(),
                    onValueChange = onUpdateFontScale,
                    valueRange = 0.85f..1.30f,
                    steps = 8
                )
            }
        }

        // 4. Discreet Notifications
        item {
            SettingsCard(icon = Icons.Outlined.Notifications, title = "Notifications") {
                val p = state.profile
                ToggleRow("Discreet lock-screen text", "Hide details on locked screen", p.discreetNotifications) {
                    onUpdateNotifications(it, p.notifyPartnerAdvance, p.notifyResponse, p.notifyWithdraw, p.notifySync, p.notifyWeeklyReport)
                }
                ToggleRow("Partner initiated an advance", "Calm, non-pressuring alert", p.notifyPartnerAdvance) {
                    if (it && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onUpdateNotifications(p.discreetNotifications, it, p.notifyResponse, p.notifyWithdraw, p.notifySync, p.notifyWeeklyReport)
                }
                ToggleRow("Responses (accepted / declined)", "Notify when partner replies", p.notifyResponse) {
                    onUpdateNotifications(p.discreetNotifications, p.notifyPartnerAdvance, it, p.notifyWithdraw, p.notifySync, p.notifyWeeklyReport)
                }
                ToggleRow("Withdrawn advance", "Alert if an advance is withdrawn", p.notifyWithdraw) {
                    onUpdateNotifications(p.discreetNotifications, p.notifyPartnerAdvance, p.notifyResponse, it, p.notifySync, p.notifyWeeklyReport)
                }
                ToggleRow("Sync completed", "Confirm offline uploads", p.notifySync) {
                    onUpdateNotifications(p.discreetNotifications, p.notifyPartnerAdvance, p.notifyResponse, p.notifyWithdraw, it, p.notifyWeeklyReport)
                }
                ToggleRow("Weekly report ready", "Weekly relationship summary", p.notifyWeeklyReport) {
                    onUpdateNotifications(p.discreetNotifications, p.notifyPartnerAdvance, p.notifyResponse, p.notifyWithdraw, p.notifySync, it)
                }
            }
        }

        // 5. Privacy & Security (Local PIN, Password & Biometrics — no email required)
        item {
            SettingsCard(icon = Icons.Outlined.Lock, title = "Privacy & Security") {
                Text(
                    "Active app-entry lock: ${state.localLockType.label} (local only — no email required).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showPinDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("set_pin_btn")
                    ) {
                        Text(if (state.localLockType.name == "PIN") "Change PIN" else "Set PIN")
                    }
                    OutlinedButton(
                        onClick = { showPasswordDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("set_password_btn")
                    ) {
                        Text(if (state.localLockType.name == "PASSWORD") "Change Pass" else "Set Password")
                    }
                }
                if (state.isPinEnabled) {
                    OutlinedButton(
                        onClick = onDisablePin,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("remove_lock_btn")
                    ) { Text("Remove Local Lock") }
                }
                ToggleRow(
                    "Biometric unlock",
                    "Optional fingerprint or face unlock",
                    state.isBiometricEnabled
                ) { onToggleBiometric(it) }
                if (state.isPinEnabled) {
                    OutlinedButton(
                        onClick = onLockNow,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Lock App Now") }
                }
            }
        }

        // 6. Dual-APK Info
        item {
            SettingsCard(icon = UmboniIcons.OutlinedDevices, title = "Installation Info") {
                val accessLabel = if (state.isAuthoritativeInitiator) {
                    "Primary Initiator (full write & export)"
                } else {
                    "Spouse Companion (strict read-only, one-way sync)"
                }
                Text(
                    "Package ID: ${context.packageName}\nActive Role: $accessLabel\nCompanion builds: UMBONI-INITIATOR.apk (com.umboni.initiator) & UMBONI-RECEIVER.apk (com.umboni.receiver).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Optional Cloud Email Disconnect (only shown when user opted into Email Pairing)
        item {
            if (state.isCloudSignedIn) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Optional Email Pairing connected: ${state.verifiedEmail ?: "Verified account"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("sign_out_button")
                    ) {
                        Icon(UmboniIcons.AutoMirroredOutlinedLogout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Disconnect Optional Email")
                    }
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No email account required to use UMBONI. Email is strictly optional inside the Pairing screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set App Lock PIN") },
            text = {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = {
                        if (it.length <= 8 && it.all { ch -> ch.isDigit() }) {
                            newPin = it
                            pinError = null
                        }
                    },
                    label = { Text("4–8 digits") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = pinError != null,
                    supportingText = pinError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (onEnablePin(newPin)) showPinDialog = false
                    else pinError = "Enter 4 to 8 digits."
                }) { Text("Save PIN") }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showPasswordDialog) {
        var newPass by remember { mutableStateOf("") }
        var passError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("Set Local App Password") },
            text = {
                OutlinedTextField(
                    value = newPass,
                    onValueChange = {
                        if (it.length <= 64) {
                            newPass = it
                            passError = null
                        }
                    },
                    label = { Text("6–64 characters (no email required)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = passError != null,
                    supportingText = passError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth().testTag("local_password_input")
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (onEnablePassword(newPass)) showPasswordDialog = false
                    else passError = "Enter 6 to 64 characters."
                }) { Text("Save Password") }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRoleTransferDialog) {
        var reason by remember { mutableStateOf("") }
        var confirmBackup by remember { mutableStateOf(backupExportedThisSession) }
        AlertDialog(
            onDismissRequest = { showRoleTransferDialog = false },
            title = { Text("Request Role Transfer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Transferring roles moves Primary Initiator authority to the other partner while preserving all historical records and original attribution. Both partners must approve.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { if (it.length <= 300) reason = it },
                        label = { Text("Optional reason") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = confirmBackup,
                            onCheckedChange = { confirmBackup = it }
                        )
                        Text(
                            "I confirm a backup snapshot has been saved or is acknowledged.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = confirmBackup,
                    onClick = {
                        onRequestRoleTransfer(confirmBackup, reason)
                        showRoleTransferDialog = false
                    }
                ) { Text("Send Request") }
            },
            dismissButton = {
                TextButton(onClick = { showRoleTransferDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
