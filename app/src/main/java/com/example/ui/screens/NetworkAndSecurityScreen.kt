package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.signOut
import com.example.transport.NetworkStatus
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.SignalOnlineEmerald
import com.example.ui.viewmodel.CloudFamilyViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.ApkShareHelper

@Composable
fun NetworkAndSecurityScreen(
    cloudViewModel: CloudFamilyViewModel,
    networkStatus: NetworkStatus,
    queuedOutboxCount: Int,
    googleEmail: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileState by cloudViewModel.profileState.collectAsStateWithLifecycle()
    val statusMsg by cloudViewModel.statusMessage.collectAsStateWithLifecycle()

    val loadedProfile = (profileState as? UiState.Success)?.data
    var displayName by rememberSaveable(loadedProfile?.displayName) {
        mutableStateOf(loadedProfile?.displayName ?: "")
    }
    var phoneNumber by rememberSaveable(loadedProfile?.phoneNumber) {
        mutableStateOf(loadedProfile?.phoneNumber ?: "")
    }
    var statusNote by rememberSaveable(loadedProfile?.statusNote) {
        mutableStateOf(loadedProfile?.statusNote ?: "")
    }
    var shareFeedback by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Header
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WyoLogoBadge(size = 56.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text("WYO Connect", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = googleEmail.ifBlank { "Signed in with Google" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanPulse
                    )
                }
            }
        }

        // Phone & Gmail Contact Directory Registration
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("မိသားစု ဆက်သွယ်ရန် ဖုန်းနံပါတ်နှင့် အမည်", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "ဖုန်းနံပါတ်နှင့် Gmail ကို SHA-256 ကုဒ်အဖြစ်သာ သိမ်းဆည်းပေးထားပြီး မည်သူမျှ ခိုးယူကြည့်ရှု၍ မရပါ။",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone Number (e.g. 09... or +959...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_phone_input")
                )
                OutlinedTextField(
                    value = statusNote,
                    onValueChange = { statusNote = it },
                    label = { Text("Safety Status Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { cloudViewModel.saveProfile(displayName, phoneNumber, statusNote) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_profile_button")
                ) {
                    Text("Save Private Contact Hash")
                }

                if (statusMsg != null) {
                    Text(statusMsg ?: "", style = MaterialTheme.typography.bodyMedium, color = SignalOnlineEmerald)
                }
            }
        }

        // International & Satellite Gateway Status + Queue Sync
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SatelliteAlt, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("နိုင်ငံတကာ / ဂြိုလ်တု ကွန်ယက်နှင့် Auto-Sync", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "လက်ရှိအခြေအနေ: ${networkStatus.transportLabel}\n" +
                        "ဖုန်းတွင် Starlink / Wi-Fi / Cellular (သို့) Android 15+ Carrier Satellite ချိတ်ဆက်မိသည်နှင့် Offline စာများကို အလိုအလျောက် ပို့ပေးပါမည်။",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (queuedOutboxCount > 0) {
                    Button(
                        onClick = { cloudViewModel.flushQueuedMessages() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sync $queuedOutboxCount Queued Messages Now")
                    }
                }
            }
        }

        // Zero-Knowledge Privacy Shield
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ကိုယ်ရေးအချက်အလက် လုံးဝလျှို့ဝှက်ကာကွယ်မှု", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "• မိသားစုစာများကို ဖုန်းထဲတွင် AES-256-GCM ဖြင့် ကုဒ်ဝှက်ပြီးမှ ပို့ဆောင်သဖြင့် Server/App ပိုင်ရှင်မှ စာသားအစစ်ကို ဖတ်၍မရပါ။\n" +
                        "• ဖုန်းနံပါတ်နှင့် Gmail ရှာဖွေမှုကို SHA-256 Hash ဖြင့်သာ စစ်ဆေးသဖြင့် အခြားသူများ၏ ဖုန်းနံပါတ်စာရင်းကို မည်သူမျှ ခိုးယူ၍မရပါ။",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Share APK Offline & GitHub Workflow
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.share_apk_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "အင်တာနက်မရှိသော မိသားစုဖုန်းများသို့ ဤ APK ဖိုင် (WYO_Connect.apk) ကို Bluetooth / Nearby Share ဖြင့် တိုက်ရိုက်ပေးပို့နိုင်ပါသည်။\n" +
                        "GitHub သို့ Push လုပ်ပြီးပါက .github/workflows/build-apk.yml မှ WYO-Connect-v1.0.apk Direct Download Release ကို အလိုအလျောက် ထုတ်ပေးပါမည်။",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        val res = ApkShareHelper.shareInstalledApk(context)
                        shareFeedback = res.fold(
                            onSuccess = { "Opened offline APK share sheet" },
                            onFailure = { it.localizedMessage ?: "Failed to share APK" }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("share_apk_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.share_apk_button))
                }
                if (shareFeedback != null) {
                    Text(shareFeedback ?: "", style = MaterialTheme.typography.bodyMedium, color = CyanPulse)
                }
            }
        }

        // Sign Out
        OutlinedButton(
            onClick = { signOut(credentialManager, scope) },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
            border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("sign_out_button")
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out")
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
