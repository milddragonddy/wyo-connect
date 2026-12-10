package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cloud.BulletinCategory
import com.example.data.local.CachedBulletinEntity
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.RelayOfflineAmber
import com.example.ui.theme.SignalOnlineEmerald
import com.example.ui.viewmodel.CloudFamilyViewModel
import com.example.ui.viewmodel.OfflineMeshViewModel
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsBulletinsScreen(
    cloudViewModel: CloudFamilyViewModel,
    offlineViewModel: OfflineMeshViewModel,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val cloudBulletinsState by cloudViewModel.bulletinsState.collectAsStateWithLifecycle()
    val cachedBulletins by offlineViewModel.cachedBulletins.collectAsStateWithLifecycle()
    val relayBanner by offlineViewModel.actionBanner.collectAsStateWithLifecycle()

    var selectedCategory by rememberSaveable { mutableStateOf<String?>("ALL") }
    var showPostDialog by rememberSaveable { mutableStateOf(false) }

    val displayBulletins = remember(cloudBulletinsState, cachedBulletins, selectedCategory) {
        val source = (cloudBulletinsState as? UiState.Success)?.data ?: cachedBulletins
        if (selectedCategory == null || selectedCategory == "ALL") source
        else source.filter { it.category == selectedCategory }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (isOnline) {
                FloatingActionButton(
                    onClick = { showPostDialog = true },
                    containerColor = CyanPulse,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("post_bulletin_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Post community update")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (relayBanner != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RelayOfflineAmber.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, RelayOfflineAmber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(relayBanner ?: "", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { offlineViewModel.clearBanner() }) { Text("OK") }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == "ALL",
                    onClick = { selectedCategory = "ALL" },
                    label = { Text("အားလုံး") }
                )
                BulletinCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat.name,
                        onClick = { selectedCategory = cat.name },
                        label = { Text(cat.labelMm) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (displayBulletins.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Newspaper, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(36.dp))
                                Text(
                                    text = "ဒေသတွင်း ကွန်ယက်နှင့် လုံခြုံရေးသတင်းများ မရှိသေးပါ။",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(displayBulletins, key = { it.id }) { item ->
                        BulletinCard(
                            bulletin = item,
                            onRelayOffline = { offlineViewModel.relayBulletinOffline(item) }
                        )
                    }
                }
            }
        }
    }

    if (showPostDialog) {
        PostBulletinDialog(
            onDismiss = { showPostDialog = false },
            onSubmit = { title, body, region, category ->
                cloudViewModel.postCommunityBulletin(title, body, region, category)
                showPostDialog = false
            }
        )
    }
}

@Composable
private fun BulletinCard(
    bulletin: CachedBulletinEntity,
    onRelayOffline: () -> Unit
) {
    val badgeColor = when (bulletin.category) {
        BulletinCategory.SAFETY.name -> AlertCrimson
        BulletinCategory.NETWORK.name -> CyanPulse
        BulletinCategory.SUPPLY.name -> SignalOnlineEmerald
        else -> RelayOfflineAmber
    }
    val dateStr = remember(bulletin.timestampMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(bulletin.timestampMs))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${bulletin.category} • ${bulletin.region}",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "${bulletin.source} • $dateStr",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(bulletin.title, style = MaterialTheme.typography.titleMedium)
            Text(bulletin.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "By ${bulletin.authorName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRelayOffline,
                    modifier = Modifier.testTag("relay_bulletin_${bulletin.id}")
                ) {
                    Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Relay Offline")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostBulletinDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, BulletinCategory) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(BulletinCategory.NETWORK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("သတင်း / ကွန်ယက်အခြေအနေ မျှဝေရန်") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BulletinCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.labelMm) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("ခေါင်းစဉ် (Title)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = region,
                    onValueChange = { region = it },
                    label = { Text("မြို့နယ် / ဒေသ (Region)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("အသေးစိတ် (Details)") },
                    minLines = 3,
                    maxLines = 5
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(title, body, region, category) },
                enabled = title.isNotBlank() && body.isNotBlank()
            ) {
                Text("Publish")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
