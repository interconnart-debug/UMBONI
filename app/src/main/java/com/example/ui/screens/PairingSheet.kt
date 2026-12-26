package com.example.ui.screens

import com.example.ui.components.UmboniIcons

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.example.R
import com.example.data.model.ConnectionMethod
import com.example.data.model.PairInviteDoc
import com.example.ui.UmboniUiState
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
    onGenerateInvite: (ConnectionMethod) -> Unit,
    onLookupInvite: (String) -> Unit,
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
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) }
    var codeInput by remember { mutableStateOf("") }
    var hostIpInput by remember { mutableStateOf("") }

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
                            contentDescription = "Two equal nodes paired by encrypted golden lines",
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
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Automatic Connection Selection", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Transport: ${state.connectivity.activeTransport} • Best available: ${state.connectivity.recommendedMethod.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 4 Free Pairing Methods Selector
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val tabs = listOf(
                            UmboniIcons.OutlinedQrCode2 to "QR",
                            UmboniIcons.OutlinedWifi to "Wi-Fi",
                            UmboniIcons.OutlinedBluetooth to "BLE",
                            UmboniIcons.OutlinedRouter to "Hotspot"
                        )
                        tabs.forEachIndexed { idx, (icon, label) ->
                            SegmentedButton(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                                modifier = Modifier.testTag("pair_tab_${label.lowercase()}")
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }

                when (selectedTab) {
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
                                        Text("Generate Pairing QR & Code (Initiator)", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Short-lived, revocable code containing NO permanent password. Both partners must explicitly approve pairing.",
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
                                                onClick = { onGenerateInvite(ConnectionMethod.QR_CODE) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(50.dp)
                                                    .testTag("generate_invite_btn")
                                            ) {
                                                Icon(UmboniIcons.OutlinedQrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Generate QR & Code")
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            "Companion Pairing (Read-Only Receiver)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            "Ask the primary Initiator device to generate an invitation code or QR, then enter it below to approve pairing.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                                        )
                                    }
                                }
                            }
                        }

                        // Enter partner code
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
                                        onClick = { onLookupInvite(codeInput) },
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

                    1 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Wi-Fi Direct (Nearby Peer-to-Peer)", style = MaterialTheme.typography.titleMedium)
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

                    2 -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Bluetooth Low Energy (BLE)", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Status: ${state.connectivity.bleStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Broadcasts only your temporary invite code — never credentials or personal notes.",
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

                    else -> {
                        item {
                            Card(
                                shape = MaterialTheme.shapes.large,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Local Wi-Fi / Mobile Hotspot", style = MaterialTheme.typography.titleMedium)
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
                }

                // Looked-up invite mutual approval card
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
                                Text(
                                    "Partner: ${invite.creatorName} (${invite.creatorRole} view)\nCode: ${invite.inviteCode}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onRespondInvite(invite, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StatusAcceptedGreen),
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Approve Pair")
                                    }
                                    OutlinedButton(
                                        onClick = { onRespondInvite(invite, false) },
                                        modifier = Modifier.weight(1f).height(48.dp)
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
                                    OutlinedButton(onClick = { onLookupInvite(peer.detail) }) {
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
