package com.example.data.connectivity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.example.data.model.ConnectionMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import android.util.Base64
import java.util.UUID

data class LocalChatPayload(
    val messageId: String,
    val pairId: String,
    val senderUid: String,
    val senderName: String,
    val linkedRecordId: String?,
    val linkedRecordLabel: String?,
    val sentAtMillis: Long,
    val body: String
)

data class NearbyPeer(
    val id: String,
    val name: String,
    val method: ConnectionMethod,
    val detail: String
)

data class ConnectivityStatus(
    val isOnline: Boolean = true,
    val activeTransport: String = "Checking…",
    val recommendedMethod: ConnectionMethod = ConnectionMethod.QR_CODE,
    val localIpAddress: String? = null,
    val bleStatus: String = "Ready",
    val wifiDirectStatus: String = "Ready",
    val hotspotServerStatus: String = "Stopped"
)

/**
 * Coordinates all four free pairing methods using native Android APIs:
 * 1. QR Code / Invitation Code
 * 2. Bluetooth Low Energy (BLE)
 * 3. Wi-Fi Direct (WifiP2pManager)
 * 4. Local Wi-Fi / Mobile Hotspot TCP socket exchange
 * Also monitors network recovery to trigger automatic offline sync replay.
 */
class PairingManager(
    context: Context,
    private val onNetworkRestored: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _status = MutableStateFlow(ConnectivityStatus(isOnline = checkOnline()))
    val status: StateFlow<ConnectivityStatus> = _status.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<NearbyPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<NearbyPeer>> = _discoveredPeers.asStateFlow()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var bleAdvertiseCallback: AdvertiseCallback? = null
    private var bleScanCallback: ScanCallback? = null
    private var wifiP2pManager: WifiP2pManager? = null
    private var wifiP2pChannel: WifiP2pManager.Channel? = null
    private var wifiP2pReceiver: BroadcastReceiver? = null
    private var localServerSocket: ServerSocket? = null
    private var localChatServerSocket: ServerSocket? = null
    @Volatile
    private var lastConnectedPeerIp: String? = null

    private val serviceUuid: ParcelUuid =
        ParcelUuid(UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"))

    fun startNetworkMonitoring() {
        updateLocalIp()
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val ip = findLocalIpv4()
                val recommended = recommendMethod(isOnline = true, hasLocalWifi = ip != null)
                _status.value = _status.value.copy(
                    isOnline = true,
                    activeTransport = if (ip != null) "Wi-Fi / Cloud" else "Mobile / Cloud",
                    localIpAddress = ip,
                    recommendedMethod = recommended
                )
                onNetworkRestored()
            }

            override fun onLost(network: Network) {
                val ip = findLocalIpv4()
                _status.value = _status.value.copy(
                    isOnline = false,
                    activeTransport = if (ip != null) "Offline (Local LAN)" else "Offline (Queued)",
                    localIpAddress = ip,
                    recommendedMethod = if (ip != null) ConnectionMethod.LOCAL_HOTSPOT else ConnectionMethod.BLE
                )
            }
        }
        networkCallback = callback
        try {
            connectivityManager.registerNetworkCallback(req, callback)
        } catch (_: Exception) {
            // Safe fallback on restricted environments
        }
    }

    fun checkOnline(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun requiredBlePermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_ADVERTISE,
                android.Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun requiredWifiDirectPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(android.Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(perms: Array<String>): Boolean =
        perms.all { ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED }

    // ---- 2. Bluetooth Low Energy Pairing ----
    @SuppressLint("MissingPermission")
    fun startBleDiscoveryAndAdvertise(inviteCode: String) {
        if (!hasPermissions(requiredBlePermissions())) {
            _status.value = _status.value.copy(bleStatus = "Permission required")
            return
        }
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _status.value = _status.value.copy(bleStatus = "Bluetooth unavailable or turned off")
            return
        }

        // Advertise short ephemeral invite code only (never permanent passwords)
        val advertiser = adapter.bluetoothLeAdvertiser
        if (advertiser != null) {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(false)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(serviceUuid)
                .addServiceData(serviceUuid, inviteCode.take(12).toByteArray(Charsets.UTF_8))
                .build()
            val advCb = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                    _status.value = _status.value.copy(bleStatus = "Advertising & scanning nearby…")
                }

                override fun onStartFailure(errorCode: Int) {
                    _status.value = _status.value.copy(bleStatus = "BLE advertise limited (code $errorCode)")
                }
            }
            bleAdvertiseCallback = advCb
            try {
                advertiser.startAdvertising(settings, data, advCb)
            } catch (_: Exception) {
                _status.value = _status.value.copy(bleStatus = "BLE advertising not supported on this device")
            }
        } else {
            _status.value = _status.value.copy(bleStatus = "Scanning nearby (peripheral mode unsupported)")
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner != null) {
            val scanCb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val serviceBytes = result.scanRecord?.getServiceData(serviceUuid) ?: return
                    val code = String(serviceBytes, Charsets.UTF_8)
                    val peer = NearbyPeer(
                        id = result.device.address,
                        name = "Nearby UMBONI ($code)",
                        method = ConnectionMethod.BLE,
                        detail = code
                    )
                    upsertPeer(peer)
                }
            }
            bleScanCallback = scanCb
            try {
                scanner.startScan(scanCb)
            } catch (_: Exception) {
                _status.value = _status.value.copy(bleStatus = "BLE scan unavailable")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBle() {
        try {
            val adapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            bleAdvertiseCallback?.let { adapter?.bluetoothLeAdvertiser?.stopAdvertising(it) }
            bleScanCallback?.let { adapter?.bluetoothLeScanner?.stopScan(it) }
        } catch (_: Exception) {
            // Safe cleanup
        }
        bleAdvertiseCallback = null
        bleScanCallback = null
        _status.value = _status.value.copy(bleStatus = "Stopped")
    }

    // ---- 3. Wi-Fi Direct Pairing ----
    @SuppressLint("MissingPermission")
    fun startWifiDirectDiscovery() {
        if (!hasPermissions(requiredWifiDirectPermissions())) {
            _status.value = _status.value.copy(wifiDirectStatus = "Nearby Wi-Fi permission required")
            return
        }
        val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        if (manager == null) {
            _status.value = _status.value.copy(wifiDirectStatus = "Wi-Fi Direct not supported on this device")
            return
        }
        wifiP2pManager = manager
        wifiP2pChannel = manager.initialize(appContext, Looper.getMainLooper(), null)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION) {
                    val ch = wifiP2pChannel ?: return
                    try {
                        manager.requestPeers(ch) { peers ->
                            peers.deviceList.forEach { device: WifiP2pDevice ->
                                upsertPeer(
                                    NearbyPeer(
                                        id = device.deviceAddress,
                                        name = device.deviceName.ifBlank { "Wi-Fi Direct Device" },
                                        method = ConnectionMethod.WIFI_DIRECT,
                                        detail = device.deviceAddress
                                    )
                                )
                            }
                        }
                    } catch (_: Exception) {
                        // Safe guard
                    }
                }
            }
        }
        wifiP2pReceiver = receiver
        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        appContext.registerReceiver(receiver, filter)

        try {
            manager.discoverPeers(wifiP2pChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _status.value = _status.value.copy(wifiDirectStatus = "Discovering Wi-Fi Direct peers…")
                }

                override fun onFailure(reason: Int) {
                    _status.value = _status.value.copy(wifiDirectStatus = "Wi-Fi Direct unavailable (reason $reason)")
                }
            })
        } catch (_: Exception) {
            _status.value = _status.value.copy(wifiDirectStatus = "Wi-Fi Direct discovery unavailable")
        }
    }

    fun stopWifiDirect() {
        try {
            wifiP2pReceiver?.let { appContext.unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        wifiP2pReceiver = null
        _status.value = _status.value.copy(wifiDirectStatus = "Stopped")
    }

    // ---- 4. Local Wi-Fi / Mobile Hotspot Socket Pairing ----
    suspend fun hostLocalHotspotHandshake(
        inviteCode: String,
        displayName: String,
        onReceivedCode: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        try {
            stopHotspotServer()
            val ip = findLocalIpv4()
            val server = ServerSocket(LOCAL_PAIR_PORT)
            localServerSocket = server
            _status.value = _status.value.copy(
                localIpAddress = ip,
                hotspotServerStatus = if (ip != null) "Listening on $ip:$LOCAL_PAIR_PORT" else "Listening on port $LOCAL_PAIR_PORT"
            )
            server.use { srv ->
                val client = srv.accept()
                client.use { sock ->
                    lastConnectedPeerIp = sock.inetAddress?.hostAddress
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val writer = PrintWriter(sock.getOutputStream(), true)
                    writer.println("UMBONI_PAIR|$inviteCode|$displayName")
                    val line = reader.readLine()
                    if (line != null && line.startsWith("UMBONI_PAIR|")) {
                        val parts = line.split("|")
                        if (parts.size >= 2) {
                            onReceivedCode(parts[1])
                        }
                    }
                }
            }
            _status.value = _status.value.copy(hotspotServerStatus = "Handshake completed")
        } catch (e: Exception) {
            _status.value = _status.value.copy(hotspotServerStatus = "Stopped (${e.localizedMessage ?: "closed"})")
        }
    }

    suspend fun connectLocalHotspotPeer(
        hostIp: String,
        myInviteCode: String,
        myName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanIp = hostIp.trim().substringBefore(":")
            require(cleanIp.isNotBlank()) { "Enter the partner's local IP address." }
            Socket(cleanIp, LOCAL_PAIR_PORT).use { sock ->
                sock.soTimeout = 6000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = PrintWriter(sock.getOutputStream(), true)
                val greeting = reader.readLine() ?: return@withContext Result.failure(
                    IllegalStateException("No UMBONI greeting received.")
                )
                writer.println("UMBONI_PAIR|$myInviteCode|$myName")
                if (greeting.startsWith("UMBONI_PAIR|")) {
                    val parts = greeting.split("|")
                    if (parts.size >= 2) {
                        lastConnectedPeerIp = cleanIp
                        return@withContext Result.success(parts[1])
                    }
                }
                Result.failure(IllegalStateException("Unexpected pairing payload."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun stopHotspotServer() {
        try {
            localServerSocket?.close()
        } catch (_: Exception) {
        }
        localServerSocket = null
        _status.value = _status.value.copy(hotspotServerStatus = "Stopped")
    }

    // ---- 5. Local Wi-Fi / Hotspot Private Chat Relay (offline, no internet required) ----
    suspend fun startLocalChatServer(
        expectedPairId: String?,
        onMessageReceived: (LocalChatPayload) -> Unit
    ) = withContext(Dispatchers.IO) {
        stopLocalChatServer()
        try {
            val server = ServerSocket(LOCAL_CHAT_PORT)
            localChatServerSocket = server
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                client.use { sock ->
                    sock.soTimeout = 5000
                    lastConnectedPeerIp = sock.inetAddress?.hostAddress
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                    val writer = PrintWriter(sock.getOutputStream(), true)
                    val line = reader.readLine()
                    if (line != null && line.startsWith("UMBONI_CHAT|")) {
                        val parsed = decodeChatFrame(line)
                        if (parsed != null && (expectedPairId == null || parsed.pairId == expectedPairId)) {
                            onMessageReceived(parsed)
                            writer.println("ACK|${parsed.messageId}")
                        } else {
                            writer.println("REJECT")
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Closed cleanly on release/stop
        }
    }

    suspend fun sendLocalChatMessage(
        payload: LocalChatPayload,
        explicitPeerIp: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val targetIp = (explicitPeerIp?.trim()?.takeIf { it.isNotBlank() } ?: lastConnectedPeerIp)
            ?: return@withContext Result.failure(IllegalStateException("No LAN peer IP known yet."))
        try {
            val frame = encodeChatFrame(payload)
            Socket(targetIp.substringBefore(":"), LOCAL_CHAT_PORT).use { sock ->
                sock.soTimeout = 5000
                val writer = PrintWriter(sock.getOutputStream(), true)
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                writer.println(frame)
                val ack = reader.readLine()
                if (ack == "ACK|${payload.messageId}") {
                    lastConnectedPeerIp = targetIp.substringBefore(":")
                    Result.success(true)
                } else {
                    Result.failure(IllegalStateException("Peer did not acknowledge message."))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun setPeerIpForLocalChat(ip: String?) {
        lastConnectedPeerIp = ip?.trim()?.substringBefore(":")?.takeIf { it.isNotBlank() }
    }

    fun stopLocalChatServer() {
        try {
            localChatServerSocket?.close()
        } catch (_: Exception) {
        }
        localChatServerSocket = null
    }

    private fun encodeChatFrame(payload: LocalChatPayload): String {
        fun b64(s: String): String = Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return listOf(
            "UMBONI_CHAT",
            b64(payload.messageId),
            b64(payload.pairId),
            b64(payload.senderUid),
            b64(payload.senderName),
            b64(payload.linkedRecordId.orEmpty()),
            b64(payload.linkedRecordLabel.orEmpty()),
            payload.sentAtMillis.toString(),
            b64(payload.body)
        ).joinToString("|")
    }

    private fun decodeChatFrame(line: String): LocalChatPayload? {
        return try {
            val parts = line.split("|")
            if (parts.size != 9 || parts[0] != "UMBONI_CHAT") return null
            fun unb64(s: String): String = String(Base64.decode(s, Base64.NO_WRAP), Charsets.UTF_8)
            val linkedId = unb64(parts[5]).takeIf { it.isNotBlank() }
            val linkedLabel = unb64(parts[6]).takeIf { it.isNotBlank() }
            LocalChatPayload(
                messageId = unb64(parts[1]),
                pairId = unb64(parts[2]),
                senderUid = unb64(parts[3]),
                senderName = unb64(parts[4]),
                linkedRecordId = linkedId,
                linkedRecordLabel = linkedLabel,
                sentAtMillis = parts[7].toLong(),
                body = unb64(parts[8])
            )
        } catch (_: Exception) {
            null
        }
    }

    fun updateLocalIp() {
        val ip = findLocalIpv4()
        val online = checkOnline()
        _status.value = _status.value.copy(
            isOnline = online,
            localIpAddress = ip,
            activeTransport = when {
                online && ip != null -> "Wi-Fi / Cloud"
                online -> "Mobile / Cloud"
                ip != null -> "Offline (Local LAN)"
                else -> "Offline (Queued)"
            },
            recommendedMethod = recommendMethod(online, ip != null)
        )
    }

    private fun recommendMethod(isOnline: Boolean, hasLocalWifi: Boolean): ConnectionMethod = when {
        isOnline -> ConnectionMethod.QR_CODE
        hasLocalWifi -> ConnectionMethod.LOCAL_HOTSPOT
        else -> ConnectionMethod.BLE
    }

    private fun upsertPeer(peer: NearbyPeer) {
        val current = _discoveredPeers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == peer.id }
        if (idx >= 0) current[idx] = peer else current.add(peer)
        _discoveredPeers.value = current
    }

    private fun findLocalIpv4(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    fun release() {
        stopBle()
        stopWifiDirect()
        stopHotspotServer()
        stopLocalChatServer()
        networkCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        networkCallback = null
    }

    companion object {
        const val LOCAL_PAIR_PORT = 47832
        const val LOCAL_CHAT_PORT = 47833
    }
}
