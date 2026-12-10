package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CachedBulletinEntity
import com.example.data.local.LocalDao
import com.example.data.local.LocalP2pMessageEntity
import com.example.security.CryptoEngine
import com.example.security.LocalKeyVault
import com.example.transport.BluetoothMeshManager
import com.example.transport.BluetoothMeshState
import com.example.transport.NetworkMonitor
import com.example.transport.NetworkStatus
import com.example.transport.P2pPacket
import com.example.transport.WifiDirectManager
import com.example.transport.WifiDirectState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class OfflineMeshViewModel(
    private val localDao: LocalDao,
    private val keyVault: LocalKeyVault,
    networkMonitor: NetworkMonitor,
    private val bluetoothManager: BluetoothMeshManager,
    private val wifiDirectManager: WifiDirectManager
) : ViewModel() {

    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.observeNetworkStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NetworkStatus())

    val bluetoothState: StateFlow<BluetoothMeshState> = bluetoothManager.state
    val wifiDirectState: StateFlow<WifiDirectState> = wifiDirectManager.state

    val p2pMessages: StateFlow<List<LocalP2pMessageEntity>> = localDao.observeP2pMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cachedBulletins: StateFlow<List<CachedBulletinEntity>> = localDao.observeCachedBulletins()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val queuedOutboxCount: StateFlow<Int> = localDao.observeQueuedMessages()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    private val _localAlias = MutableStateFlow(keyVault.getLocalAlias())
    val localAlias: StateFlow<String> = _localAlias.asStateFlow()

    private val _p2pPassphrase = MutableStateFlow(keyVault.getChannelPassphrase(P2P_SHARED_KEY_ID) ?: "")
    val p2pPassphrase: StateFlow<String> = _p2pPassphrase.asStateFlow()

    private val _actionBanner = MutableStateFlow<String?>(null)
    val actionBanner: StateFlow<String?> = _actionBanner.asStateFlow()

    init {
        bluetoothManager.refreshStateAndBondedDevices()

        viewModelScope.launch {
            bluetoothManager.incomingPackets.collect { (peer, packet) ->
                handleIncomingPacket(peer.address, peer.name, "BLUETOOTH", packet)
            }
        }

        viewModelScope.launch {
            wifiDirectManager.incomingPackets.collect { (peerName, packet) ->
                handleIncomingPacket("wifi_direct", peerName, "WIFI_DIRECT", packet)
            }
        }
    }

    private suspend fun handleIncomingPacket(
        peerAddress: String,
        peerName: String,
        transport: String,
        packet: P2pPacket
    ) {
        val currentPass = _p2pPassphrase.value
        val displayBody = if (packet.encrypted) {
            if (currentPass.isBlank()) {
                "🔒 Encrypted P2P message (Enter shared P2P key to unlock)"
            } else {
                CryptoEngine.decryptAesGcm(packet.payload, packet.iv, currentPass)
                    ?: "🔒 Encrypted P2P message (Passphrase mismatch)"
            }
        } else {
            packet.payload
        }

        if (packet.type == P2pPacket.TYPE_BULLETIN_RELAY && !packet.encrypted) {
            localDao.upsertBulletin(
                CachedBulletinEntity(
                    id = packet.packetId,
                    authorName = packet.senderName,
                    title = packet.title.ifBlank { "Offline Relay Alert" },
                    body = displayBody,
                    region = packet.region.ifBlank { "Nearby" },
                    category = packet.category,
                    source = "P2P_RELAY",
                    timestampMs = packet.timestampMs
                )
            )
        }

        localDao.insertP2pMessage(
            LocalP2pMessageEntity(
                id = packet.packetId,
                peerAddress = peerAddress,
                peerName = peerName,
                senderName = packet.senderName,
                body = displayBody,
                transport = transport,
                packetType = packet.type,
                isIncoming = true,
                isEncrypted = packet.encrypted,
                timestampMs = packet.timestampMs
            )
        )
    }

    fun updateIdentity(alias: String, phone: String) {
        val cleanAlias = alias.trim().ifBlank { "WYO User" }
        keyVault.saveLocalAlias(cleanAlias)
        keyVault.saveLocalPhone(phone)
        _localAlias.value = cleanAlias
    }

    fun updateP2pPassphrase(passphrase: String) {
        _p2pPassphrase.value = passphrase.trim()
        if (passphrase.isNotBlank()) {
            keyVault.saveChannelPassphrase(P2P_SHARED_KEY_ID, passphrase.trim())
        }
    }

    fun startBluetoothScanAndListen() {
        bluetoothManager.startDiscoveryAndServer()
    }

    fun connectBluetoothPeer(address: String) {
        bluetoothManager.connectToPeer(address)
    }

    fun disconnectBluetooth() {
        bluetoothManager.disconnectPeer()
    }

    fun discoverWifiDirectPeers() {
        wifiDirectManager.discoverPeers()
    }

    fun connectWifiDirectPeer(address: String, name: String) {
        wifiDirectManager.connectToPeer(address, name)
    }

    fun disconnectWifiDirect() {
        wifiDirectManager.disconnect()
    }

    fun sendP2pMessage(text: String, preferredTransport: String, isSos: Boolean = false) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val pass = _p2pPassphrase.value
        val useEncryption = pass.isNotBlank()
        val encryptedPayload = if (useEncryption) CryptoEngine.encryptAesGcm(trimmed, pass) else null

        val packet = P2pPacket(
            packetId = UUID.randomUUID().toString(),
            type = if (isSos) P2pPacket.TYPE_SOS_BEACON else P2pPacket.TYPE_CHAT,
            senderName = _localAlias.value,
            senderPhoneHint = keyVault.getLocalPhone().takeLast(4),
            payload = encryptedPayload?.ciphertextBase64 ?: trimmed,
            iv = encryptedPayload?.ivBase64 ?: "",
            encrypted = useEncryption,
            timestampMs = System.currentTimeMillis()
        )

        viewModelScope.launch {
            val sentViaBt = if (preferredTransport == "BLUETOOTH" || preferredTransport == "AUTO") {
                bluetoothManager.sendPacket(packet)
            } else false

            val sentViaWifi = if (preferredTransport == "WIFI_DIRECT" || (preferredTransport == "AUTO" && !sentViaBt)) {
                wifiDirectManager.sendPacket(packet)
            } else false

            val actualTransport = when {
                sentViaBt -> "BLUETOOTH"
                sentViaWifi -> "WIFI_DIRECT"
                else -> {
                    _actionBanner.value = "Connect to a Bluetooth or Wi-Fi Direct peer first before sending."
                    return@launch
                }
            }

            localDao.insertP2pMessage(
                LocalP2pMessageEntity(
                    id = packet.packetId,
                    peerAddress = "local_self",
                    peerName = if (actualTransport == "BLUETOOTH") {
                        bluetoothState.value.connectedPeerName ?: "Bluetooth Peer"
                    } else {
                        wifiDirectState.value.connectedPeerName ?: "Wi-Fi Direct Peer"
                    },
                    senderName = _localAlias.value,
                    body = trimmed,
                    transport = actualTransport,
                    packetType = packet.type,
                    isIncoming = false,
                    isEncrypted = useEncryption,
                    timestampMs = packet.timestampMs
                )
            )
        }
    }

    fun relayBulletinOffline(bulletin: CachedBulletinEntity) {
        val packet = P2pPacket(
            packetId = bulletin.id,
            type = P2pPacket.TYPE_BULLETIN_RELAY,
            senderName = bulletin.authorName,
            title = bulletin.title,
            payload = bulletin.body,
            region = bulletin.region,
            category = bulletin.category,
            encrypted = false,
            timestampMs = bulletin.timestampMs
        )
        val sent = bluetoothManager.sendPacket(packet) || wifiDirectManager.sendPacket(packet)
        _actionBanner.value = if (sent) {
            "Relayed \"${bulletin.title}\" to connected offline peer"
        } else {
            "Connect a Bluetooth or Wi-Fi Direct peer to relay this news bulletin"
        }
    }

    fun clearBanner() {
        _actionBanner.value = null
    }

    override fun onCleared() {
        super.onCleared()
        bluetoothManager.release()
        wifiDirectManager.release()
    }

    private companion object {
        const val P2P_SHARED_KEY_ID = "p2p_mesh_default"
    }
}
