package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.LocalP2pMessageEntity
import com.example.transport.P2pPacket
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RelayOfflineAmber
import com.example.ui.theme.SignalOnlineEmerald
import com.example.ui.viewmodel.OfflineMeshViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OfflineMeshScreen(
    viewModel: OfflineMeshViewModel,
    showBackToSignIn: Boolean = false,
    onBackToSignIn: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (showBackToSignIn) {
        BackHandler(onBack = onBackToSignIn)
    }

    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiDirectState.collectAsStateWithLifecycle()
    val messages by viewModel.p2pMessages.collectAsStateWithLifecycle()
    val p2pPassphrase by viewModel.p2pPassphrase.collectAsStateWithLifecycle()
    val banner by viewModel.actionBanner.collectAsStateWithLifecycle()

    var selectedTransport by rememberSaveable { mutableStateOf("BLUETOOTH") }
    var messageDraft by rememberSaveable { mutableStateOf("") }
    var passphraseDraft by rememberSaveable(p2pPassphrase) { mutableStateOf(p2pPassphrase) }
    var showKeyPanel by rememberSaveable { mutableStateOf(false) }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        if (allGranted) {
            if (selectedTransport == "BLUETOOTH") {
                viewModel.startBluetoothScanAndListen()
            } else {
                viewModel.discoverWifiDirectPeers()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showBackToSignIn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBackToSignIn,
                    modifier = Modifier.testTag("offline_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to sign in")
                }
                Text(
                    text = "Offline Bluetooth / Wi-Fi Direct",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        if (banner != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RelayOfflineAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, RelayOfflineAmber.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = banner ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { viewModel.clearBanner() }) {
                        Text("OK")
                    }
                }
            }
        }

        // Transport Toggle + Encryption Key Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedTransport == "BLUETOOTH",
                onClick = { selectedTransport = "BLUETOOTH" },
                label = { Text("Bluetooth") },
                leadingIcon = { Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_bluetooth")
            )
            FilterChip(
                selected = selectedTransport == "WIFI_DIRECT",
                onClick = { selectedTransport = "WIFI_DIRECT" },
                label = { Text("Wi-Fi Direct") },
                leadingIcon = { Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_wifi_direct")
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
                onClick = { showKeyPanel = !showKeyPanel },
                modifier = Modifier.testTag("toggle_p2p_key")
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Set P2P encryption key",
                    tint = if (p2pPassphrase.isNotBlank()) SignalOnlineEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (showKeyPanel) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = passphraseDraft,
                        onValueChange = { passphraseDraft = it },
                        label = { Text("Shared P2P Secret Key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            viewModel.updateP2pPassphrase(passphraseDraft)
                            showKeyPanel = false
                        }
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        // Hardware & Peer Discovery Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selectedTransport == "BLUETOOTH") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = btState.connectedPeerName?.let { "Connected: $it" } ?: "Bluetooth P2P Mesh",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = btState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (btState.connectedPeerName != null) {
                            OutlinedButton(onClick = { viewModel.disconnectBluetooth() }) {
                                Text("Disconnect")
                            }
                        } else {
                            Button(
                                onClick = { permissionLauncher.launch(requiredPermissions) },
                                modifier = Modifier.testTag("scan_bluetooth_button")
                            ) {
                                Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan & Listen")
                            }
                        }
                    }

                    if (btState.peers.isNotEmpty() && btState.connectedPeerName == null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            btState.peers.take(4).forEach { peer ->
                                Surface(
                                    onClick = { viewModel.connectBluetoothPeer(peer.address) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(peer.name, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = if (peer.isBonded) "Paired • ${peer.address}" else peer.address,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text("Connect", color = CyanPulse, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = wifiState.connectedPeerName?.let { "Connected: $it" } ?: "Wi-Fi Direct P2P",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = wifiState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (wifiState.connectedPeerName != null) {
                            OutlinedButton(onClick = { viewModel.disconnectWifiDirect() }) {
                                Text("Disconnect")
                            }
                        } else {
                            Button(
                                onClick = { permissionLauncher.launch(requiredPermissions) },
                                modifier = Modifier.testTag("discover_wifi_direct_button")
                            ) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Discover")
                            }
                        }
                    }

                    if (wifiState.peers.isNotEmpty() && wifiState.connectedPeerName == null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            wifiState.peers.take(4).forEach { peer ->
                                Surface(
                                    onClick = { viewModel.connectWifiDirectPeer(peer.deviceAddress, peer.deviceName) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(peer.deviceName, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = "${peer.statusLabel} • ${peer.deviceAddress}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text("Connect", color = CyanPulse, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Safety & SOS Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    viewModel.sendP2pMessage("ကျွန်တော်/မ ဘေးကင်းပါတယ် (I am safe)", selectedTransport)
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("p2p_safe_button")
            ) {
                Text("ဘေးကင်းကြောင်းပို့မည်")
            }
            Button(
                onClick = {
                    viewModel.sendP2pMessage("SOS: အရေးပေါ် အကူအညီလိုအပ်နေပါသည်", selectedTransport, isSos = true)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("p2p_sos_button")
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("SOS")
            }
        }

        // Message Feed
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(36.dp))
                            Text(
                                text = "အနီးနားရှိ WYO Connect အသုံးပြုသူများနှင့် ချိတ်ဆက်ရန် Scan / Discover ကို နှိပ်ပါ။",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    P2pMessageBubble(msg)
                }
            }
        }

        // Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = messageDraft,
                onValueChange = { messageDraft = it },
                placeholder = { Text("Offline စာရိုက်ထည့်ပါ...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("p2p_message_input"),
                maxLines = 3
            )
            Button(
                onClick = {
                    viewModel.sendP2pMessage(messageDraft, selectedTransport)
                    messageDraft = ""
                },
                enabled = messageDraft.isNotBlank(),
                modifier = Modifier
                    .height(54.dp)
                    .testTag("p2p_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
private fun P2pMessageBubble(msg: LocalP2pMessageEntity) {
    val timeText = remember(msg.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    }
    val isSos = msg.packetType == P2pPacket.TYPE_SOS_BEACON
    val containerColor = when {
        isSos -> AlertCrimson.copy(alpha = 0.22f)
        msg.isIncoming -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.isIncoming) Arrangement.Start else Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            border = if (isSos) BorderStroke(1.dp, AlertCrimson) else null,
            modifier = Modifier.fillMaxWidth(0.86f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${msg.senderName} • ${msg.transport}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSos) AlertCrimson else CyanPulse
                    )
                    Text(
                        text = (if (msg.isEncrypted) "🔒 " else "") + timeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = msg.body,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}
