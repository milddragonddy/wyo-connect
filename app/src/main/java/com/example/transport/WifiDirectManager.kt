package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

data class WifiDirectPeer(
    val deviceName: String,
    val deviceAddress: String,
    val statusLabel: String
)

data class WifiDirectState(
    val isSupported: Boolean = false,
    val isEnabled: Boolean = false,
    val isDiscovering: Boolean = false,
    val connectedPeerName: String? = null,
    val isGroupOwner: Boolean = false,
    val statusMessage: String = "Wi-Fi Direct ready",
    val peers: List<WifiDirectPeer> = emptyList()
)

class WifiDirectManager(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel: WifiP2pManager.Channel? = manager?.initialize(appContext, Looper.getMainLooper(), null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var activeWriter: PrintWriter? = null
    private var receiverRegistered = false

    private val _state = MutableStateFlow(
        WifiDirectState(
            isSupported = manager != null && channel != null,
            statusMessage = if (manager == null) "Wi-Fi Direct hardware unavailable" else "Tap Discover to find Wi-Fi Direct peers"
        )
    )
    val state: StateFlow<WifiDirectState> = _state.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<Pair<String, P2pPacket>>(extraBufferCapacity = 32)
    val incomingPackets: SharedFlow<Pair<String, P2pPacket>> = _incomingPackets.asSharedFlow()

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val mgr = manager ?: return
            val ch = channel ?: return
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val stateInt = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, WifiP2pManager.WIFI_P2P_STATE_DISABLED)
                    val enabled = stateInt == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.update { it.copy(isEnabled = enabled) }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasRequiredPermissions()) {
                        try {
                            mgr.requestPeers(ch) { peerList ->
                                val mapped = peerList.deviceList.map { dev ->
                                    WifiDirectPeer(
                                        deviceName = dev.deviceName.ifBlank { "Wi-Fi Direct Peer" },
                                        deviceAddress = dev.deviceAddress,
                                        statusLabel = statusToString(dev.status)
                                    )
                                }
                                _state.update {
                                    it.copy(
                                        peers = mapped,
                                        statusMessage = "Found ${mapped.size} Wi-Fi Direct peer(s)"
                                    )
                                }
                            }
                        } catch (_: SecurityException) {
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    mgr.requestConnectionInfo(ch) { info ->
                        if (info != null && info.groupFormed) {
                            val ownerHost = info.groupOwnerAddress?.hostAddress
                            _state.update {
                                it.copy(
                                    isGroupOwner = info.isGroupOwner,
                                    connectedPeerName = if (info.isGroupOwner) "Group Host (${ownerHost ?: "local"})" else "Peer ($ownerHost)",
                                    statusMessage = if (info.isGroupOwner) "Hosting Wi-Fi Direct group" else "Connected to Wi-Fi Direct host"
                                )
                            }
                            if (info.isGroupOwner) {
                                startGroupOwnerServer()
                            } else if (!ownerHost.isNullOrBlank()) {
                                connectClientSocket(ownerHost)
                            }
                        } else {
                            closeSockets()
                            _state.update {
                                it.copy(
                                    connectedPeerName = null,
                                    isGroupOwner = false,
                                    statusMessage = "Wi-Fi Direct idle"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        val mgr = manager
        val ch = channel
        if (mgr == null || ch == null) {
            _state.update { it.copy(isSupported = false, statusMessage = "Wi-Fi Direct unavailable on this device") }
            return
        }
        if (!hasRequiredPermissions()) {
            _state.update { it.copy(statusMessage = "Grant Wi-Fi Direct permission to discover peers") }
            return
        }
        registerReceiverIfNeeded()
        _state.update { it.copy(isDiscovering = true, statusMessage = "Searching Wi-Fi Direct peers...") }
        try {
            mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update { it.copy(isDiscovering = false, statusMessage = "Wi-Fi Direct discovery active") }
                }

                override fun onFailure(reason: Int) {
                    _state.update {
                        it.copy(
                            isDiscovering = false,
                            statusMessage = "Wi-Fi Direct discovery failed (code $reason) — enable Wi-Fi"
                        )
                    }
                }
            })
        } catch (e: SecurityException) {
            _state.update { it.copy(isDiscovering = false, statusMessage = "Wi-Fi Direct permission denied") }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String, deviceName: String) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasRequiredPermissions()) return

        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
        }
        _state.update { it.copy(statusMessage = "Connecting to $deviceName...") }
        try {
            mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update { it.copy(statusMessage = "Negotiating Wi-Fi Direct link with $deviceName") }
                }

                override fun onFailure(reason: Int) {
                    _state.update { it.copy(statusMessage = "Wi-Fi Direct connect failed (code $reason)") }
                }
            })
        } catch (e: SecurityException) {
            _state.update { it.copy(statusMessage = "Wi-Fi Direct connect permission denied") }
        }
    }

    private fun startGroupOwnerServer() {
        if (serverJob?.isActive == true) return
        serverJob = scope.launch {
            try {
                serverSocket = ServerSocket(PORT)
                while (isActive) {
                    val client = serverSocket?.accept() ?: break
                    attachSocket(client, "Wi-Fi Direct Peer")
                }
            } catch (e: Exception) {
                Log.d(TAG, "Wi-Fi Direct server closed: ${e.message}")
            }
        }
    }

    private fun connectClientSocket(hostAddress: String) {
        scope.launch {
            try {
                val socket = Socket()
                socket.connect(InetSocketAddress(hostAddress, PORT), 5000)
                attachSocket(socket, "Wi-Fi Direct Host")
            } catch (e: Exception) {
                Log.w(TAG, "Wi-Fi Direct socket connect error", e)
                _state.update { it.copy(statusMessage = "Socket error: ${e.localizedMessage}") }
            }
        }
    }

    private fun attachSocket(socket: Socket, label: String) {
        try { activeWriter?.close() } catch (_: Exception) {}
        try { activeSocket?.close() } catch (_: Exception) {}
        activeSocket = socket
        activeWriter = PrintWriter(socket.getOutputStream(), true)
        scope.launch {
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val packet = P2pPacket.fromJsonLine(line)
                    if (packet != null) {
                        _incomingPackets.emit(label to packet)
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Wi-Fi Direct read ended: ${e.message}")
            }
        }
    }

    fun sendPacket(packet: P2pPacket): Boolean {
        val writer = activeWriter ?: return false
        return try {
            writer.println(packet.toJsonLine())
            !writer.checkError()
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi Direct send failed", e)
            false
        }
    }

    fun disconnect() {
        closeSockets()
        val mgr = manager ?: return
        val ch = channel ?: return
        try {
            mgr.removeGroup(ch, null)
        } catch (_: Exception) {}
    }

    private fun closeSockets() {
        try { activeWriter?.close() } catch (_: Exception) {}
        try { activeSocket?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        serverJob?.cancel()
        activeWriter = null
        activeSocket = null
        serverSocket = null
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(appContext, p2pReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    fun release() {
        try {
            if (receiverRegistered) {
                appContext.unregisterReceiver(p2pReceiver)
                receiverRegistered = false
            }
        } catch (_: Exception) {}
        closeSockets()
    }

    private fun statusToString(status: Int): String = when (status) {
        WifiP2pDevice.CONNECTED -> "Connected"
        WifiP2pDevice.INVITED -> "Invited"
        WifiP2pDevice.FAILED -> "Failed"
        WifiP2pDevice.AVAILABLE -> "Available"
        WifiP2pDevice.UNAVAILABLE -> "Unavailable"
        else -> "Unknown"
    }

    private companion object {
        const val TAG = "WifiDirectMgr"
        const val PORT = 8988
    }
}
