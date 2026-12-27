package com.example.ui.screens

import com.example.ui.components.UmboniIcons

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.model.ConnectionMethod
import com.example.data.model.PairInviteDoc
import com.example.ui.UmboniUiState
import com.example.ui.auth.onGoogleBrowserSignInClicked
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.components.QrCodeCanvas
import com.example.ui.components.StatusBadge
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusPendingYellow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    state: UmboniUiState,
    blePermissions: Array<String>,
    wifiPermissions: Array<String>,
    hasPermissions: (Array<String>) -> Boolean,
    onGenerateInvite: (ConnectionMethod, String?) -> Unit,
    onLookupInvite: (String, String?) -> Unit,
    onRespondInvite: (PairInviteDoc, Boolean) -> Unit,
    onCancelInvite: (String) -> Unit,
    onDisconnectPair: (String, Boolean) -> Unit,
    onStartBle: () -> Unit,
    onStopBle: () -> Unit,
    onStartWifiDirect: () -> Unit,
    onStopWifiDirect: () -> Unit,
    onStartHotspotHost: () -> Unit,
    onStopHotspotHost: () -> Unit,
    onConnectHotspotPeer: (String) -> Unit,
    onEmailVerificationComplete: () -> Unit,
    onDisconnectEmail: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var selectedTab by remember { mutableStateOf(0) }
    var codeInput by remember { mutableStateOf("") }
    var hostIpInput by remember { mutableStateOf("") }

    // Optional Email Pairing state (isolated to tab 5; never mandatory for any other method)
    var partnerEmailToInvite by remember { mutableStateOf("") }
    var initiatorEmailToVerify by remember { mutableStateOf("") }
    var emailInviteCodeInput by remember { mutableStateOf("") }
    var emailAuthLoading by remember { mutableStateOf(false) }
    var emailAuthError by remember { mutableStateOf<String?>(null) }
    var showBrowserFallback by remember { mutableStateOf(false) }

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) onStartBle()
    }
    val wifiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) onStartWifiDirect()
    }

    val bannerPainter = painterResource(R.drawable.img_pairing_banner)

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Pair Partner") },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("pairing_close_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            painter = bannerPainter,
                            contentDescription = "Two paired devices connected with mutual consent",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    }
                }

                // Active Connection Card
                state.activePair?.let { pair ->
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Connected to ${state.partnerName}", style = MaterialTheme.typography.titleMedium)
                                    StatusBadge("Active", StatusAcceptedGreen)
                                }
                                Text(
                                    "Method: ${ConnectionMethod.safeParse(pair.connectionMethod).label} • Recommended now: ${state.connectivity.recommendedMethod.label}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onDisconnectPair(pair.pairId, false) },
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) { Text("Disconnect") }
                                    Button(
                                        onClick = { onDisconnectPair(pair.pairId, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StatusDeclinedRed),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) { Text("Revoke Access") }
                                }
                            }
                        }
                    }
                }

                // Auto transport recommendation
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Choose Any Pairing Method", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Email is optional and never required for QR, Invitation Code, Wi-Fi Direct, Bluetooth/BLE, or Hotspot pairing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // All 6 Pairing Methods (Email is strictly optional)
                item {
                    val methods = listOf(
                        "QR Code",
                        "Invite Code",
                        "Wi-Fi Direct",
                        "BLE",
                        "Hotspot",
                        "Email (Optional)"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        methods.forEachIndexed { idx, label ->
                            FilterChip(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                label = { Text(label, maxLines = 1) },
                                leadingIcon = when (idx) {
                                    0 -> { { Icon(UmboniIcons.OutlinedQrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    2 -> { { Icon(UmboniIcons.OutlinedWifi, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    3 -> { { Icon(UmboniIcons.OutlinedBluetooth, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    4 -> { { Icon(UmboniIcons.OutlinedRouter, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    5 -> { { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    else -> null
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pair_tab_${label.lowercase().replace(" ", "_").replace("(", "").replace(")", "")}")
                            )
                        }
                    }
                }

                when (selectedTab) {
                    // 0 = QR Code (no email required)
                    0 -> {
                        if (state.isAuthoritativeInitiator) {
                            item {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text("QR Code Pairing (No Email Required)", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Short-lived, revocable QR code containing no permanent password. Both partners must explicitly approve pairing.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val activeCode = state.activeInviteCode
                                        if (activeCode != null) {
                                            QrCodeCanvas(payload = "UMBONI|$activeCode", sizeDp = 196.dp)
                                            Text(
                                                text = activeCode,
                                                style = MaterialTheme.typography.headlineMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(
                                                                Intent.EXTRA_TEXT,
                                                                "Connect to my UMBONI Initiator as Read-Only Companion with this temporary code: $activeCode"
                                                            )
                                                        }
                                                        context.startActivity(Intent.createChooser(intent, "Share Pairing Code"))
                                                    },
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Share Code")
                                                }
                                                OutlinedButton(
                                                    onClick = { onCancelInvite(activeCode) },
                                                    modifier = Modifier.height(48.dp)
                                                ) {
                                                    Icon(UmboniIcons.OutlinedCancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Cancel")
                                                }
                                            }
                                        } else {
                                            Button(
                                                onClick = { onGenerateInvite(ConnectionMethod.QR_CODE, null) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(50.dp)
                                                    .testTag("generate_invite_btn")
                                            ) {
                                                Icon(UmboniIcons.OutlinedQrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Generate QR Code")
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                CompanionPairingNoticeCard(
                                    title = "QR Pairing (Read-Only Receiver)",
                                    message = "Ask the Initiator device to generate a QR code, then enter or verify the code under Invitation Code."
                                )
                            }
                        }
                    }

                    // 1 = Invitation Code (no email required)
                    1 -> {
                        if (state.isAuthoritativeInitiator) {
                            item {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Generate Invitation Code (No Email Required)", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            if (state.isCloudSignedIn) {
                                                "Creates a temporary code for remote or local pairing. Mutual approval is always required."
                                            } else {
                                                "Local mode: generates a temporary offline pairing code for nearby BLE, Wi-Fi Direct, or Hotspot pairing — no account needed."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val activeCode = state.activeInviteCode
                                        if (activeCode != null) {
                                            Text(
                                                text = activeCode,
                                                style = MaterialTheme.typography.headlineMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            OutlinedButton(
                                                onClick = { onCancelInvite(activeCode) },
                                                modifier = Modifier.height(48.dp)
                                            ) { Text("Cancel Code") }
                                        } else {
                                            Button(
                                                onClick = { onGenerateInvite(ConnectionMethod.INVITE_CODE, null) },
                                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_text_invite_btn")
                                            ) { Text("Generate Invitation Code") }
                                        }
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
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Enter Partner's Invitation Code", style = MaterialTheme.typography.titleMedium)
                                    OutlinedTextField(
                                        value = codeInput,
                                        onValueChange = { codeInput = it.uppercase() },
                                        label = { Text("e.g. UMB-8K4P-29QR") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("invite_code_input")
                                    )
                                    Button(
                                        onClick = { onLookupInvite(codeInput, null) },
                                        enabled = codeInput.trim().length >= 4,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("lookup_invite_btn")
                                    ) {
                                        Text("Verify Invitation")
                                    }
                                }
                            }
                        }
                    }

                    // 2 = Wi-Fi Direct (no email required)
                    2 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Wi-Fi Direct (No Email Required)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Status: ${state.connectivity.wifiDirectStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (hasPermissions(wifiPermissions)) onStartWifiDirect()
                                                else wifiPermLauncher.launch(wifiPermissions)
                                            },
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("Discover Peers") }
                                        OutlinedButton(
                                            onClick = onStopWifiDirect,
                                            modifier = Modifier.height(48.dp)
                                        ) { Text("Stop") }
                                    }
                                }
                            }
                        }
                    }

                    // 3 = Bluetooth / BLE (no email required)
                    3 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Bluetooth Low Energy (No Email Required)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Status: ${state.connectivity.bleStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Broadcasts only your temporary invite code — never email addresses, credentials, or personal notes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (hasPermissions(blePermissions)) onStartBle()
                                                else blePermLauncher.launch(blePermissions)
                                            },
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("Start BLE Pairing") }
                                        OutlinedButton(
                                            onClick = onStopBle,
                                            modifier = Modifier.height(48.dp)
                                        ) { Text("Stop") }
                                    }
                                }
                            }
                        }
                    }

                    // 4 = Local Wi-Fi / Mobile Hotspot (no email required)
                    4 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Local Wi-Fi / Hotspot (No Email Required)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Your IP: ${state.connectivity.localIpAddress ?: "Connect to Wi-Fi or Hotspot"}\nServer: ${state.connectivity.hotspotServerStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onStartHotspotHost,
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("Host Handshake") }
                                        OutlinedButton(
                                            onClick = onStopHotspotHost,
                                            modifier = Modifier.height(48.dp)
                                        ) { Text("Stop") }
                                    }
                                    OutlinedTextField(
                                        value = hostIpInput,
                                        onValueChange = { hostIpInput = it },
                                        label = { Text("Partner's Local IP (e.g. 192.168.43.1)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedButton(
                                        onClick = { onConnectHotspotPeer(hostIpInput) },
                                        enabled = hostIpInput.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) { Text("Connect Over Local Wi-Fi") }
                                }
                            }
                        }
                    }

                    // 5 = Optional Email Pairing (only place email exists in the entire app!)
                    else -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("Optional Email Pairing", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        "Use email strictly to identify and verify the intended partner for remote pairing. Pairing never auto-grants access — both partners must confirm the pairing code and explicitly approve.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            "Free verification note: uses Google OAuth (no paid email API or subscription gateway). Automated email sending requires your own self-hosted SMTP server if desired; share the generated pairing code directly with your partner.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }

                                    if (!state.isCloudSignedIn) {
                                        if (emailAuthError != null) {
                                            Text(
                                                text = emailAuthError.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                emailAuthError = null
                                                showBrowserFallback = false
                                                emailAuthLoading = true
                                                onGoogleSignInClicked(
                                                    context = context,
                                                    credentialManager = credentialManager,
                                                    onAuthSuccess = {
                                                        emailAuthLoading = false
                                                        onEmailVerificationComplete()
                                                    },
                                                    onAuthError = { msg, canBrowser ->
                                                        emailAuthLoading = false
                                                        emailAuthError = msg
                                                        showBrowserFallback = canBrowser
                                                    },
                                                    scope = scope,
                                                    onAuthCancelled = { emailAuthLoading = false }
                                                )
                                            },
                                            enabled = !emailAuthLoading,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag("verify_email_pairing_btn")
                                        ) {
                                            if (emailAuthLoading) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text("Verify My Email (Optional)")
                                            }
                                        }
                                        if (showBrowserFallback) {
                                            OutlinedButton(
                                                onClick = {
                                                    emailAuthError = null
                                                    emailAuthLoading = true
                                                    onGoogleBrowserSignInClicked(
                                                        context = context,
                                                        onAuthSuccess = {
                                                            emailAuthLoading = false
                                                            onEmailVerificationComplete()
                                                        },
                                                        onAuthError = { msg ->
                                                            emailAuthLoading = false
                                                            emailAuthError = msg
                                                        },
                                                        scope = scope,
                                                        onAuthCancelled = { emailAuthLoading = false }
                                                    )
                                                },
                                                enabled = !emailAuthLoading,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("verify_email_browser_btn")
                                            ) {
                                                Text("Verify via Browser (Google)")
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Verified: ${state.verifiedEmail ?: "Connected account"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = StatusAcceptedGreen,
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedButton(
                                                onClick = onDisconnectEmail,
                                                modifier = Modifier.height(48.dp)
                                            ) { Text("Disconnect") }
                                        }

                                        if (state.isAuthoritativeInitiator) {
                                            OutlinedTextField(
                                                value = partnerEmailToInvite,
                                                onValueChange = { partnerEmailToInvite = it },
                                                label = { Text("Partner's Verified Email Address") },
                                                placeholder = { Text("partner@example.com") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("email_pair_target_input")
                                            )
                                            Button(
                                                onClick = {
                                                    onGenerateInvite(
                                                        ConnectionMethod.EMAIL_PAIRING,
                                                        partnerEmailToInvite
                                                    )
                                                },
                                                enabled = partnerEmailToInvite.contains("@") && partnerEmailToInvite.contains("."),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("email_pair_generate_btn")
                                            ) {
                                                Text("Create Email-Bound Invitation")
                                            }
                                            state.activeInviteCode?.let { activeCode ->
                                                Text(
                                                    "Share this pairing code privately with your partner: $activeCode",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            OutlinedTextField(
                                                value = initiatorEmailToVerify,
                                                onValueChange = { initiatorEmailToVerify = it },
                                                label = { Text("Initiator Partner's Email Address") },
                                                placeholder = { Text("partner@example.com") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("email_pair_creator_input")
                                            )
                                            OutlinedTextField(
                                                value = emailInviteCodeInput,
                                                onValueChange = { emailInviteCodeInput = it.uppercase() },
                                                label = { Text("Invitation Code (e.g. UMB-8K4P-29QR)") },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("email_pair_code_input")
                                            )
                                            Button(
                                                onClick = {
                                                    onLookupInvite(emailInviteCodeInput, initiatorEmailToVerify)
                                                },
                                                enabled = initiatorEmailToVerify.contains("@") && emailInviteCodeInput.trim().length >= 4,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("email_pair_verify_btn")
                                            ) {
                                                Text("Verify Partner Email & Code")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Looked-up invite mutual approval card (applies to ALL pairing methods)
                state.lookedUpInvite?.let { invite ->
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Mutual Approval Required", style = MaterialTheme.typography.titleMedium)
                                    StatusBadge(invite.status, StatusPendingYellow)
                                }
                                val emailInfo = buildString {
                                    if (!invite.creatorEmail.isNullOrBlank()) append("\nInitiator email: ${invite.creatorEmail}")
                                    if (!invite.targetEmail.isNullOrBlank()) append("\nIntended partner: ${invite.targetEmail}")
                                }
                                Text(
                                    "Partner: ${invite.creatorName} (${invite.creatorRole} view)\nCode: ${invite.inviteCode}$emailInfo",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onRespondInvite(invite, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StatusAcceptedGreen),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("approve_pair_btn")
                                    ) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Approve Pair")
                                    }
                                    OutlinedButton(
                                        onClick = { onRespondInvite(invite, false) },
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("decline_pair_btn")
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Decline")
                                    }
                                }
                            }
                        }
                    }
                }

                // Nearby discovered peers
                if (state.nearbyPeers.isNotEmpty()) {
                    item {
                        Text("Discovered Nearby Devices", style = MaterialTheme.typography.titleMedium)
                    }
                    items(state.nearbyPeers, key = { it.id }) { peer ->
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
                                    Text(peer.name, style = MaterialTheme.typography.titleSmall)
                                    Text("${peer.method.label} • ${peer.detail}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (peer.method == ConnectionMethod.BLE) {
                                    OutlinedButton(
                                        onClick = { onLookupInvite(peer.detail, null) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Verify")
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun CompanionPairingNoticeCard(title: String, message: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
            )
        }
    }
}
