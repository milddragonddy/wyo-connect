package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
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
import java.util.UUID

data class DiscoveredBluetoothPeer(
    val name: String,
    val address: String,
    val isBonded: Boolean
)

data class BluetoothMeshState(
    val isHardwareSupported: Boolean = false,
    val isEnabled: Boolean = false,
    val isScanning: Boolean = false,
    val isListening: Boolean = false,
    val connectedPeerName: String? = null,
    val connectedPeerAddress: String? = null,
    val statusMessage: String = "Bluetooth ready",
    val peers: List<DiscoveredBluetoothPeer> = emptyList()
)

class BluetoothMeshManager(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var serverJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var activeSocket: BluetoothSocket? = null
    private var activeWriter: PrintWriter? = null
    private var receiverRegistered = false

    private val _state = MutableStateFlow(
        BluetoothMeshState(
            isHardwareSupported = adapter != null,
            isEnabled = adapter?.isEnabled == true,
            statusMessage = if (adapter == null) "Bluetooth hardware unavailable on this device" else "Tap Scan or Listen to connect nearby"
        )
    )
    val state: StateFlow<BluetoothMeshState> = _state.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<Pair<DiscoveredBluetoothPeer, P2pPacket>>(extraBufferCapacity = 32)
    val incomingPackets: SharedFlow<Pair<DiscoveredBluetoothPeer, P2pPacket>> = _incomingPackets.asSharedFlow()

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && hasConnectPermission()) {
                        val name = try { device.name ?: "Nearby Device" } catch (_: SecurityException) { "Nearby Device" }
                        val addr = device.address ?: return
                        val bonded = try { device.bondState == BluetoothDevice.BOND_BONDED } catch (_: SecurityException) { false }
                        val peer = DiscoveredBluetoothPeer(name = name, address = addr, isBonded = bonded)
                        _state.update { current ->
                            val updated = (current.peers.filterNot { it.address == addr } + peer)
                                .sortedByDescending { it.isBonded }
                            current.copy(peers = updated)
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _state.update { it.copy(isScanning = false, statusMessage = "Scan complete (${it.peers.size} devices)") }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    _state.update { it.copy(isEnabled = adapter?.isEnabled == true) }
                }
            }
        }
    }

    fun hasRequiredPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshStateAndBondedDevices() {
        val btAdapter = adapter
        if (btAdapter == null) {
            _state.update { it.copy(isHardwareSupported = false, isEnabled = false, statusMessage = "Bluetooth hardware unavailable") }
            return
        }
        if (!hasRequiredPermissions()) {
            _state.update { it.copy(isHardwareSupported = true, isEnabled = btAdapter.isEnabled, statusMessage = "Bluetooth permission required") }
            return
        }
        val bondedList = try {
            btAdapter.bondedDevices.orEmpty().map { dev ->
                DiscoveredBluetoothPeer(
                    name = dev.name ?: "Paired Device",
                    address = dev.address,
                    isBonded = true
                )
            }
        } catch (e: SecurityException) {
            emptyList()
        }
        _state.update { current ->
            val merged = (current.peers + bondedList).distinctBy { it.address }.sortedByDescending { it.isBonded }
            current.copy(
                isHardwareSupported = true,
                isEnabled = btAdapter.isEnabled,
                peers = merged
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscoveryAndServer() {
        val btAdapter = adapter ?: return
        if (!hasRequiredPermissions()) {
            _state.update { it.copy(statusMessage = "Grant Bluetooth permissions to scan") }
            return
        }
        if (!btAdapter.isEnabled) {
            _state.update { it.copy(isEnabled = false, statusMessage = "Turn on Bluetooth in system settings") }
            return
        }
        registerReceiverIfNeeded()
        refreshStateAndBondedDevices()
        startServerListener()

        try {
            if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
            val started = btAdapter.startDiscovery()
            _state.update {
                it.copy(
                    isScanning = started,
                    statusMessage = if (started) "Scanning nearby Bluetooth devices..." else "Listening for incoming Bluetooth peers"
                )
            }
        } catch (e: SecurityException) {
            _state.update { it.copy(isScanning = false, statusMessage = "Bluetooth scan permission denied") }
        }
    }

    @SuppressLint("MissingPermission")
    fun startServerListener() {
        val btAdapter = adapter ?: return
        if (!hasConnectPermission() || !btAdapter.isEnabled) return
        if (serverJob?.isActive == true) return

        serverJob = scope.launch {
            try {
                serverSocket = btAdapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                _state.update { it.copy(isListening = true) }
                while (isActive) {
                    val socket = serverSocket?.accept() ?: break
                    handleConnectedSocket(socket)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Bluetooth server stopped: ${e.message}")
            } finally {
                _state.update { it.copy(isListening = false) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(address: String) {
        val btAdapter = adapter ?: return
        if (!hasConnectPermission()) {
            _state.update { it.copy(statusMessage = "Bluetooth connect permission required") }
            return
        }
        scope.launch {
            try {
                _state.update { it.copy(statusMessage = "Connecting via Bluetooth...") }
                if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
                val device = btAdapter.getRemoteDevice(address)
                val socket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
                socket.connect()
                handleConnectedSocket(socket)
            } catch (e: Exception) {
                Log.w(TAG, "Bluetooth connect failed", e)
                _state.update {
                    it.copy(
                        connectedPeerName = null,
                        connectedPeerAddress = null,
                        statusMessage = "Could not connect: ${e.localizedMessage ?: "Ensure peer also opened WYO Connect"}"
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleConnectedSocket(socket: BluetoothSocket) {
        closeActiveSocket()
        activeSocket = socket
        val peerName = try {
            if (hasConnectPermission()) socket.remoteDevice.name ?: "Bluetooth Peer" else "Bluetooth Peer"
        } catch (_: SecurityException) {
            "Bluetooth Peer"
        }
        val peerAddr = socket.remoteDevice.address ?: "unknown"
        val peer = DiscoveredBluetoothPeer(name = peerName, address = peerAddr, isBonded = true)

        try {
            activeWriter = PrintWriter(socket.outputStream, true)
            _state.update {
                it.copy(
                    connectedPeerName = peerName,
                    connectedPeerAddress = peerAddr,
                    statusMessage = "Connected to $peerName via Bluetooth"
                )
            }
            scope.launch {
                try {
                    val reader = BufferedReader(InputStreamReader(socket.inputStream))
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        val packet = P2pPacket.fromJsonLine(line)
                        if (packet != null) {
                            _incomingPackets.emit(peer to packet)
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "Bluetooth read loop ended: ${e.message}")
                } finally {
                    _state.update {
                        it.copy(
                            connectedPeerName = null,
                            connectedPeerAddress = null,
                            statusMessage = "Bluetooth peer disconnected"
                        )
                    }
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(statusMessage = "Bluetooth stream error: ${e.message}") }
        }
    }

    fun sendPacket(packet: P2pPacket): Boolean {
        val writer = activeWriter ?: return false
        return try {
            writer.println(packet.toJsonLine())
            !writer.checkError()
        } catch (e: Exception) {
            Log.w(TAG, "Bluetooth send failed", e)
            false
        }
    }

    fun disconnectPeer() {
        closeActiveSocket()
        _state.update {
            it.copy(
                connectedPeerName = null,
                connectedPeerAddress = null,
                statusMessage = "Bluetooth disconnected"
            )
        }
    }

    private fun closeActiveSocket() {
        try { activeWriter?.close() } catch (_: Exception) {}
        try { activeSocket?.close() } catch (_: Exception) {}
        activeWriter = null
        activeSocket = null
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(appContext, discoveryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    fun release() {
        try {
            if (receiverRegistered) {
                appContext.unregisterReceiver(discoveryReceiver)
                receiverRegistered = false
            }
        } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        serverJob?.cancel()
        closeActiveSocket()
    }

    private companion object {
        const val TAG = "BluetoothMesh"
        const val SERVICE_NAME = "WYOConnectMesh"
        val SERVICE_UUID: UUID = UUID.fromString("8f3a1c4e-6b2d-4f8a-9c5e-1a2b3c4d5e6f")
    }
}
