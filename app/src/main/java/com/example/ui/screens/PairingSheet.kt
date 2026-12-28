package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.ui.components.UmboniIcons
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusPendingYellow
import kotlin.math.max

/**
 * Dedicated PAIR DEVICE screen exposing all 7 pairing options:
 * 1. Bluetooth / BLE          (no account or email required)
 * 2. QR Code                  (no account or email required)
 * 3. Wi-Fi Network / Hotspot  (no account or email required)
 * 4. Wi-Fi Direct             (no account or email required)
 * 5. Google Sign-In           (identity verification only; mutual approval required)
 * 6. Invitation Code          (temporary 1-hour expiring code; no account required)
 * 7. Email Identification     (identify intended partner only; no email login on app launch)
 */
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
    onStartAutoPair: () -> Unit,
    onStopAutoPair: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var codeInput by remember { mutableStateOf("") }
    var hostIpInput by remember { mutableStateOf("") }

    // Google Sign-In pairing tab state (strictly optional, identity verification only)
    var googlePartnerEmail by remember { mutableStateOf("") }
    var googleInviteCodeInput by remember { mutableStateOf("") }
    var googleAuthLoading by remember { mutableStateOf(false) }
    var googleAuthError by remember { mutableStateOf<String?>(null) }
    var showGoogleBrowserFallback by remember { mutableStateOf(false) }

    // Email Identification pairing tab state (strictly optional, never required at launch)
    var partnerEmailToInvite by remember { mutableStateOf("") }
    var initiatorEmailToVerify by remember { mutableStateOf("") }
    var emailInviteCodeInput by remember { mutableStateOf("") }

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
    var selectedQrImageUri by remember { mutableStateOf<Uri?>(null) }
    val qrGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedQrImageUri = uri
            selectedTab = 5
            Toast.makeText(
                context,
                "QR image selected. Offline QR decoding is not bundled to keep APKs compact — enter the printed code under Invitation Code.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val bannerPainter = painterResource(R.drawable.img_pairing_banner)

    val methodTabs = remember {
        listOf(
            "Bluetooth / BLE",
            "QR Code",
            "Wi-Fi Network",
            "Wi-Fi Direct",
            "Google Sign-In",
            "Invitation Code",
            "Email ID"
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Pair Device") },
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

                // Active Connection Card (Disconnect / Revoke)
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
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("disconnect_pair_btn")
                                    ) { Text("Disconnect") }
                                    Button(
                                        onClick = { onDisconnectPair(pair.pairId, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StatusDeclinedRed),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("revoke_pair_btn")
                                    ) { Text("Revoke Access") }
                                }
                            }
                        }
                    }
                }

                // Header explaining freedom of choice & security
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("7 Ways to Pair — Choose Any Method", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Bluetooth, QR Code, Wi-Fi Network, Wi-Fi Direct, and Invitation Code work without email or Google login. Every method requires mutual confirmation and temporary expiring credentials.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Automatic 3-Attempt-Per-Method Pairing Card
                item {
                    val auto = state.autoPairStatus
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = if (auto.isRunning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        ),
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
                                Text("Automatic Pairing (3 Retries Each)", style = MaterialTheme.typography.titleSmall)
                                if (auto.isRunning && auto.currentMethod != null) {
                                    StatusBadge(
                                        "${auto.attemptNumber}/${auto.maxAttemptsPerMethod}",
                                        StatusPendingYellow
                                    )
                                } else if (auto.stoppedBecausePaired) {
                                    StatusBadge("Paired", StatusAcceptedGreen)
                                }
                            }
                            Text(
                                auto.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Cycles BLE → Wi-Fi Direct → Local Wi-Fi → QR Code → Invite Code → Google Sign-In, stopping immediately once verified.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (auto.attemptLog.isNotEmpty()) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        auto.attemptLog.takeLast(4).forEach { entry ->
                                            Text(entry, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onStartAutoPair,
                                    enabled = !auto.isRunning && state.activePair == null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("start_auto_pair_btn")
                                ) {
                                    Text(if (auto.isRunning) "Cycling…" else "Start Auto-Pair")
                                }
                                if (auto.isRunning) {
                                    OutlinedButton(
                                        onClick = onStopAutoPair,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("stop_auto_pair_btn")
                                    ) {
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }
                }

                // All 7 selectable pairing methods
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        methodTabs.forEachIndexed { idx, label ->
                            FilterChip(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                label = { Text(label, maxLines = 1) },
                                leadingIcon = when (idx) {
                                    0 -> { { Icon(UmboniIcons.OutlinedBluetooth, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    1 -> { { Icon(UmboniIcons.OutlinedQrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    2 -> { { Icon(UmboniIcons.OutlinedRouter, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    3 -> { { Icon(UmboniIcons.OutlinedWifi, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    4 -> { { Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    5 -> { { Icon(UmboniIcons.OutlinedLink, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    6 -> { { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(16.dp)) } }
                                    else -> null
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pair_tab_${label.lowercase().replace(" / ", "_").replace(" ", "_").replace("-", "_")}")
                            )
                        }
                    }
                }

                when (selectedTab) {
                    // 0 = Bluetooth / BLE (direct offline, no email/Google)
                    0 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("1. Bluetooth / BLE Pairing", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Status: ${state.connectivity.bleStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Discovers nearby partner devices offline using Android-native BLE. Shares only a temporary expiring code — never emails, passwords, or private notes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (hasPermissions(blePermissions)) onStartBle()
                                                else blePermLauncher.launch(blePermissions)
                                            },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("start_ble_btn")
                                        ) { Text("Discover & Pair") }
                                        OutlinedButton(
                                            onClick = onStopBle,
                                            modifier = Modifier.height(48.dp)
                                        ) { Text("Stop") }
                                    }
                                }
                            }
                        }
                    }

                    // 1 = QR Code (no email/Google)
                    1 -> {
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
                                        Text("2. QR Code Pairing", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Generates a secure, temporary QR code (expires in 1 hour). Contains no permanent credentials and never requires email or Google login.",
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
                                                                "Connect to my UMBONI Initiator as Read-Only Companion with this temporary code (expires in 1 hour): $activeCode"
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
                                    title = "2. QR Code Pairing (Companion)",
                                    message = "Ask the Initiator device to generate a QR code, then pick the QR image from Gallery (zero storage permission) or enter the temporary code under Invitation Code."
                                )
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
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Import QR from Gallery", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Uses Android's zero-permission Photo Picker (no broad storage permission requested).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selectedQrImageUri != null) {
                                        Text(
                                            "Selected image ready — enter the code shown on the QR under Invitation Code.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                qrGalleryLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("qr_pick_gallery_btn")
                                        ) {
                                            Text("Pick QR Image")
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 5 },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("Enter Code")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2 = Wi-Fi Network / Mobile Hotspot (no email/Google)
                    2 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("3. Wi-Fi Network / Mobile Hotspot", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Your Local IP: ${state.connectivity.localIpAddress ?: "Connect both phones to the same Wi-Fi or hotspot"}\nServer: ${state.connectivity.hotspotServerStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Direct local LAN handshake with no internet, no paid server, and no email account required.",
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
                                    ) { Text("Connect Over Wi-Fi Network") }
                                }
                            }
                        }
                    }

                    // 3 = Wi-Fi Direct (no router, no internet, no email/Google)
                    3 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("4. Wi-Fi Direct Pairing", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Status: ${state.connectivity.wifiDirectStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Peer-to-peer direct radio link between compatible Android devices — no router, no internet, and no account required.",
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

                    // 4 = Google Sign-In (identity verification ONLY; inside Pair Device only!)
                    4 -> {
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
                                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("5. Google Sign-In (Identity Verification)", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        "Authenticates your Google account strictly to verify your identity during pairing. Google Sign-In alone never connects devices, never grants access automatically, and does not itself transmit messages or records.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (!state.isCloudSignedIn) {
                                        if (googleAuthError != null) {
                                            Text(
                                                text = googleAuthError.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                googleAuthError = null
                                                showGoogleBrowserFallback = false
                                                googleAuthLoading = true
                                                onGoogleSignInClicked(
                                                    context = context,
                                                    credentialManager = credentialManager,
                                                    onAuthSuccess = {
                                                        googleAuthLoading = false
                                                        onEmailVerificationComplete()
                                                    },
                                                    onAuthError = { msg, canBrowser ->
                                                        googleAuthLoading = false
                                                        googleAuthError = msg
                                                        showGoogleBrowserFallback = canBrowser
                                                    },
                                                    scope = scope,
                                                    onAuthCancelled = { googleAuthLoading = false }
                                                )
                                            },
                                            enabled = !googleAuthLoading,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag("google_pair_signin_btn")
                                        ) {
                                            if (googleAuthLoading) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text("Verify with Google Account")
                                            }
                                        }
                                        if (showGoogleBrowserFallback) {
                                            OutlinedButton(
                                                onClick = {
                                                    googleAuthError = null
                                                    googleAuthLoading = true
                                                    onGoogleBrowserSignInClicked(
                                                        context = context,
                                                        onAuthSuccess = {
                                                            googleAuthLoading = false
                                                            onEmailVerificationComplete()
                                                        },
                                                        onAuthError = { msg ->
                                                            googleAuthLoading = false
                                                            googleAuthError = msg
                                                        },
                                                        scope = scope,
                                                        onAuthCancelled = { googleAuthLoading = false }
                                                    )
                                                },
                                                enabled = !googleAuthLoading,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("google_pair_browser_btn")
                                            ) {
                                                Text("Continue in Browser (Google)")
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Google verified: ${state.verifiedEmail ?: "Verified account"}",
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
                                                value = googlePartnerEmail,
                                                onValueChange = { googlePartnerEmail = it },
                                                label = { Text("Intended Partner Google Email (optional)") },
                                                placeholder = { Text("partner@gmail.com") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Button(
                                                onClick = {
                                                    onGenerateInvite(
                                                        ConnectionMethod.GOOGLE_SIGN_IN,
                                                        googlePartnerEmail.trim().ifBlank { null }
                                                    )
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("google_pair_generate_btn")
                                            ) {
                                                Text("Create Google-Verified Invite")
                                            }
                                            state.activeInviteCode?.let { activeCode ->
                                                Text(
                                                    "Share temporary code (1 hr expiry) with your partner: $activeCode",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            OutlinedTextField(
                                                value = googleInviteCodeInput,
                                                onValueChange = { googleInviteCodeInput = it.uppercase() },
                                                label = { Text("Partner's Temporary Invite Code") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Button(
                                                onClick = { onLookupInvite(googleInviteCodeInput, null) },
                                                enabled = googleInviteCodeInput.trim().length >= 4,
                                                modifier = Modifier.fillMaxWidth().height(48.dp)
                                            ) {
                                                Text("Review Partner Identity & Code")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5 = Invitation Code (temporary 1-hour expiring code; no email/Google)
                    5 -> {
                        if (state.isAuthoritativeInitiator) {
                            item {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("6. Invitation Code (Expiring)", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            if (state.isCloudSignedIn) {
                                                "Generates a cryptographically random temporary code that expires in 1 hour. Both partners must explicitly approve."
                                            } else {
                                                "Local mode: generates a temporary 1-hour pairing code for nearby BLE, Wi-Fi Direct, or Wi-Fi Network pairing — zero account needed."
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
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(
                                                                Intent.EXTRA_TEXT,
                                                                "UMBONI temporary pairing code (expires in 1 hour): $activeCode"
                                                            )
                                                        }
                                                        context.startActivity(Intent.createChooser(intent, "Share Pairing Code"))
                                                    },
                                                    modifier = Modifier.weight(1f).height(48.dp)
                                                ) { Text("Share Code") }
                                                OutlinedButton(
                                                    onClick = { onCancelInvite(activeCode) },
                                                    modifier = Modifier.height(48.dp)
                                                ) { Text("Cancel") }
                                            }
                                        } else {
                                            Button(
                                                onClick = { onGenerateInvite(ConnectionMethod.INVITE_CODE, null) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("generate_text_invite_btn")
                                            ) { Text("Generate Temporary Code") }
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

                    // 6 = Email Identification (strictly partner ID during pairing, never app login)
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
                                        Text("7. Email Identification", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        "Uses an email address strictly to identify the intended partner during pairing — never required to open or use UMBONI, and email identification alone never grants access.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            "No paid email API or subscription gateway is used. Automated email delivery requires a self-hosted SMTP server; otherwise verify ownership via the Google Sign-In tab and share the temporary code directly.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }

                                    if (!state.isCloudSignedIn) {
                                        Text(
                                            "To bind a remote invitation strictly to a verified email address, verify your identity in the Google Sign-In pairing tab first — or use any of the 5 offline methods above without an account.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(
                                            onClick = { selectedTab = 4 },
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("goto_google_verify_btn")
                                        ) {
                                            Text("Open Google Identity Verification")
                                        }
                                    } else {
                                        Text(
                                            "Verified email: ${state.verifiedEmail ?: "Connected account"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusAcceptedGreen
                                        )
                                        if (state.isAuthoritativeInitiator) {
                                            OutlinedTextField(
                                                value = partnerEmailToInvite,
                                                onValueChange = { partnerEmailToInvite = it },
                                                label = { Text("Partner's Email Address") },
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
                                                    "Share this temporary code privately with your partner: $activeCode",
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
                                                label = { Text("Temporary Invitation Code") },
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

                // Looked-up invite mutual approval card (displays partner identity before approval)
                state.lookedUpInvite?.let { invite ->
                    item {
                        val remainingMins = max(0L, (invite.expiresAtMillis - System.currentTimeMillis()) / 60_000L)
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
                                    Text("Confirm Partner Identity", style = MaterialTheme.typography.titleMedium)
                                    StatusBadge(invite.status, StatusPendingYellow)
                                }
                                val emailInfo = buildString {
                                    if (!invite.creatorEmail.isNullOrBlank()) append("\nVerified initiator: ${invite.creatorEmail}")
                                    if (!invite.targetEmail.isNullOrBlank()) append("\nIntended partner: ${invite.targetEmail}")
                                }
                                Text(
                                    "Partner: ${invite.creatorName} (${invite.creatorRole})\nMethod: ${ConnectionMethod.safeParse(invite.connectionMethod).label}\nCode: ${invite.inviteCode} (expires in ~${remainingMins} min)$emailInfo",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "Both partners must explicitly approve before pairing activates. Decline if you do not recognize this identity.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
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

                // Free technology & hosting transparency note
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "Free tech note: Bluetooth/BLE, Wi-Fi Direct, and Local Wi-Fi operate directly offline with zero server fees. Google Sign-In and Email ID authenticate identity only — remote sync uses the free-tier Firebase backend (or an independently hostable server).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
