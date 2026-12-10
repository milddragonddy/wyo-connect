package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.FamilyChannel
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RelayOfflineAmber
import com.example.ui.theme.SignalOnlineEmerald
import com.example.ui.viewmodel.CloudFamilyViewModel
import com.example.ui.viewmodel.ContactLookupUiState
import com.example.ui.viewmodel.DecryptedChannelMessage
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FamilyChannelsScreen(
    viewModel: CloudFamilyViewModel,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val selectedChannel by viewModel.selectedChannel.collectAsStateWithLifecycle()
    val lookupState by viewModel.lookupResult.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var prefillMemberUid by rememberSaveable { mutableStateOf<String?>(null) }
    var prefillChannelTitle by rememberSaveable { mutableStateOf("") }

    if (selectedChannel != null) {
        ChannelChatView(
            channel = selectedChannel!!,
            viewModel = viewModel,
            isOnline = isOnline,
            onBack = { viewModel.selectChannel(null) },
            modifier = modifier
        )
        return
    }

    var contactQuery by rememberSaveable { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    prefillMemberUid = null
                    prefillChannelTitle = ""
                    showCreateDialog = true
                },
                containerColor = CyanPulse,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("create_channel_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create encrypted family channel")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (statusMsg != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CyanPulse.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(statusMsg ?: "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.clearStatusMessage() }) { Text("OK") }
                    }
                }
            }

            // Phone / Gmail Contact Lookup Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PersonSearch, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ဖုန်းနံပါတ် / Gmail ဖြင့် မိသားစုရှာရန်", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = contactQuery,
                            onValueChange = { contactQuery = it },
                            placeholder = { Text("09... / +959... / name@gmail.com") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contact_lookup_input")
                        )
                        Button(
                            onClick = { viewModel.lookupFamilyContact(contactQuery) },
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("contact_lookup_button")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    }

                    when (val state = lookupState) {
                        is ContactLookupUiState.Searching -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Searching private SHA-256 index...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is ContactLookupUiState.Found -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SignalOnlineEmerald.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, SignalOnlineEmerald.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Found: ${state.entry.displayName}", style = MaterialTheme.typography.labelLarge)
                                        Text("Matched via ${state.entry.lookupType}", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Button(
                                        onClick = {
                                            prefillMemberUid = state.entry.ownerUid
                                            prefillChannelTitle = state.entry.displayName
                                            showCreateDialog = true
                                            viewModel.clearLookup()
                                        },
                                        modifier = Modifier.testTag("start_chat_with_found_button")
                                    ) {
                                        Text("Connect")
                                    }
                                }
                            }
                        }
                        is ContactLookupUiState.NotFound -> {
                            Text(
                                text = "မတွေ့ရှိသေးပါ — မိသားစုဝင်အား WYO Connect တွင် ဖုန်း/Gmail ချိတ်ဆက်ခိုင်းပါ။",
                                style = MaterialTheme.typography.bodyMedium,
                                color = RelayOfflineAmber
                            )
                        }
                        is ContactLookupUiState.Error -> {
                            Text(state.message, style = MaterialTheme.typography.bodyMedium, color = AlertCrimson)
                        }
                        ContactLookupUiState.Idle -> Unit
                    }
                }
            }

            Text("မိသားစု ကုဒ်ဝှက်စာပို့ခန်းများ", style = MaterialTheme.typography.titleLarge)

            when (val chState = channelsState) {
                is UiState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Text(chState.message, color = AlertCrimson, style = MaterialTheme.typography.bodyMedium)
                }
                is UiState.Success -> {
                    if (chState.data.isEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("မိသားစုစာပို့ခန်း မရှိသေးပါ", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "ညာဘက်အောက်ခြေ '+' ခလုတ်ကို နှိပ်၍ မိသားစုစာပို့ခန်းအသစ် ဖန်တီးပါ (သို့) အပေါ်တွင် ဖုန်း/Gmail ဖြင့် ရှာဖွေချိတ်ဆက်ပါ။",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(chState.data, key = { it.id }) { channel ->
                                ChannelListCard(
                                    channel = channel,
                                    onClick = { viewModel.selectChannel(channel) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateChannelDialog(
            initialName = prefillChannelTitle,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, passphrase ->
                val members = listOfNotNull(prefillMemberUid)
                viewModel.createFamilyChannel(name, members, passphrase)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun ChannelListCard(
    channel: FamilyChannel,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("channel_card_${channel.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = channel.channelName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = channel.lastMessagePreview.ifBlank { "AES-256-GCM Encrypted" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${channel.memberUids.size} members",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPulse
                )
                Text(
                    text = "Key: ${channel.keyFingerprint.take(8)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ChannelChatView(
    channel: FamilyChannel,
    viewModel: CloudFamilyViewModel,
    isOnline: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val queuedMessages by viewModel.queuedForSelectedChannel.collectAsStateWithLifecycle()
    val lookupState by viewModel.lookupResult.collectAsStateWithLifecycle()

    var draft by rememberSaveable { mutableStateOf("") }
    var showKeyDialog by rememberSaveable { mutableStateOf(false) }
    var showAddMemberDialog by rememberSaveable { mutableStateOf(false) }
    val hasSavedKey = remember(channel.id, messagesState) { viewModel.getSavedChannelKey(channel.id).isNotBlank() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(channel.channelName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "Key FP: ${channel.keyFingerprint.take(8)} • ${channel.memberUids.size} members",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse
                    )
                }
            }
            if (channel.ownerId == viewModel.currentUserId) {
                IconButton(
                    onClick = { showAddMemberDialog = true },
                    modifier = Modifier.testTag("add_member_button")
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = "Add family member")
                }
            }
            IconButton(
                onClick = { showKeyDialog = true },
                modifier = Modifier.testTag("channel_key_button")
            ) {
                Icon(
                    Icons.Default.Key,
                    contentDescription = "Set encryption passphrase",
                    tint = if (hasSavedKey) SignalOnlineEmerald else RelayOfflineAmber
                )
            }
        }

        if (!hasSavedKey) {
            Surface(
                onClick = { showKeyDialog = true },
                shape = RoundedCornerShape(12.dp),
                color = RelayOfflineAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, RelayOfflineAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "ဤအခန်း၏ Secret Key ထည့်ရန် ဤနေရာကိုနှိပ်ပါ (Tap to enter shared E2E passphrase)",
                    style = MaterialTheme.typography.labelLarge,
                    color = RelayOfflineAmber,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.sendFamilyMessage("ကျွန်တော်/မ ဘေးကင်းပါတယ် (I am safe)", isOnline) },
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("ဘေးကင်းကြောင်းပို့မည်")
            }
            Button(
                onClick = { viewModel.sendFamilyMessage("SOS: အရေးပေါ် အကူအညီလိုအပ်နေပါသည်", isOnline) },
                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("SOS")
            }
        }

        val combinedMessages = remember(messagesState, queuedMessages) {
            val cloud = (messagesState as? UiState.Success)?.data ?: emptyList()
            val queued = queuedMessages.map { q ->
                DecryptedChannelMessage(
                    id = "q_${q.id}",
                    senderUid = q.senderUid,
                    senderName = q.senderName,
                    text = "⏳ Offline Queued (Encrypted • Auto-sends when internet returns)",
                    isDecrypted = true,
                    transportMode = q.transportMode,
                    timestampMs = q.createdAtMs,
                    isQueuedOffline = true
                )
            }
            (cloud + queued).sortedBy { it.timestampMs }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messagesState is UiState.Loading) {
                item {
                    CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                }
            } else if (messagesState is UiState.Error) {
                item {
                    Text(
                        text = (messagesState as UiState.Error).message,
                        color = AlertCrimson,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            items(combinedMessages, key = { it.id }) { msg ->
                val isSelf = msg.senderUid == viewModel.currentUserId
                val timeStr = remember(msg.timestampMs) {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            msg.isQueuedOffline -> RelayOfflineAmber.copy(alpha = 0.2f)
                            isSelf -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.fillMaxWidth(0.84f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(msg.senderName, style = MaterialTheme.typography.labelMedium, color = CyanPulse)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (msg.isQueuedOffline) {
                                        Icon(Icons.Default.Schedule, contentDescription = null, tint = RelayOfflineAmber, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(timeStr, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(msg.text, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text(if (isOnline) "စာရိုက်ထည့်ပါ..." else "Offline: Auto-queue encrypted...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("family_message_input"),
                maxLines = 3
            )
            Button(
                onClick = {
                    viewModel.sendFamilyMessage(draft, isOnline)
                    draft = ""
                },
                enabled = draft.isNotBlank(),
                modifier = Modifier
                    .height(54.dp)
                    .testTag("family_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }

    if (showKeyDialog) {
        var keyDraft by rememberSaveable { mutableStateOf(viewModel.getSavedChannelKey(channel.id)) }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("Channel Secret Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ဤလျှို့ဝှက်စကားလုံးကို မိသားစုဝင်များအကြား မျှဝေပါ။ စာများကို ဖုန်းထဲတွင်သာ AES-256-GCM ဖြင့် ကုဒ်ဝှက်/ပြန်ဖော်ပေးပါမည်။",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text("Secret Key") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveChannelKey(channel.id, keyDraft)
                    showKeyDialog = false
                }) { Text("Save Key") }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddMemberDialog) {
        var memberQuery by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                viewModel.clearLookup()
                showAddMemberDialog = false
            },
            title = { Text("Add Family Member") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = memberQuery,
                        onValueChange = { memberQuery = it },
                        label = { Text("Phone (+959...) or Gmail") },
                        singleLine = true
                    )
                    Button(onClick = { viewModel.lookupFamilyContact(memberQuery) }) {
                        Text("Find Contact")
                    }
                    when (val st = lookupState) {
                        is ContactLookupUiState.Found -> {
                            Text("Found: ${st.entry.displayName}", color = SignalOnlineEmerald)
                            Button(onClick = {
                                viewModel.addContactToSelectedChannel(st.entry.ownerUid)
                                viewModel.clearLookup()
                                showAddMemberDialog = false
                            }) {
                                Text("Add to Channel")
                            }
                        }
                        is ContactLookupUiState.NotFound -> Text("Contact not found", color = RelayOfflineAmber)
                        is ContactLookupUiState.Error -> Text(st.message, color = AlertCrimson)
                        else -> Unit
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearLookup()
                    showAddMemberDialog = false
                }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun CreateChannelDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialName.ifBlank { "Family Safe Room" }) }
    var passphrase by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("မိသားစု ကုဒ်ဝှက်စာပို့ခန်း ဖန်တီးရန်") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Channel Name") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_channel_name_input")
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("E2E Secret Key (Passphrase)") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_channel_key_input")
                )
                Text(
                    text = "Note: Secret Key ကို Cloud Server ပေါ်သို့ မပို့ပါ။ မိသားစုဝင်များထံ လူချင်း (သို့) ဖုန်းဖြင့် ပြောပြပါ။",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, passphrase) },
                enabled = name.isNotBlank() && passphrase.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_channel_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
