package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.cloud.CloudRepository
import com.example.data.local.WyoLocalDatabase
import com.example.security.LocalKeyVault
import com.example.transport.BluetoothMeshManager
import com.example.transport.NetworkMonitor
import com.example.transport.WifiDirectManager
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ConnectionStatusStrip
import com.example.ui.screens.MainAppScreen
import com.example.ui.screens.OfflineMeshScreen
import com.example.ui.theme.WyoConnectTheme
import com.example.ui.viewmodel.CloudFamilyViewModel
import com.example.ui.viewmodel.OfflineMeshViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WyoConnectTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val firebaseAvailable = androidx.compose.runtime.remember(context) {
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }
    var currentUser by rememberSaveable {
        mutableStateOf(if (firebaseAvailable) Firebase.auth.currentUser?.uid else null)
    }
    var activeFirebaseUser by androidx.compose.runtime.remember {
        mutableStateOf(if (firebaseAvailable) Firebase.auth.currentUser else null)
    }
    var offlineGuestMode by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(firebaseAvailable) {
        if (!firebaseAvailable) {
            onDispose {}
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                activeFirebaseUser = auth.currentUser
                currentUser = auth.currentUser?.uid
                if (auth.currentUser != null) {
                    offlineGuestMode = false
                }
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    val offlineViewModel: OfflineMeshViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = WyoLocalDatabase.getInstance(app)
                OfflineMeshViewModel(
                    localDao = db.localDao(),
                    keyVault = LocalKeyVault(app),
                    networkMonitor = NetworkMonitor(app),
                    bluetoothManager = BluetoothMeshManager(app),
                    wifiDirectManager = WifiDirectManager(app)
                )
            }
        }
    )

    val networkStatus by offlineViewModel.networkStatus.collectAsStateWithLifecycle()
    val btState by offlineViewModel.bluetoothState.collectAsStateWithLifecycle()
    val wifiState by offlineViewModel.wifiDirectState.collectAsStateWithLifecycle()
    val queuedCount by offlineViewModel.queuedOutboxCount.collectAsStateWithLifecycle()

    val user = activeFirebaseUser
    if (user == null) {
        if (offlineGuestMode) {
            Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    ConnectionStatusStrip(
                        networkStatus = networkStatus,
                        bluetoothState = btState,
                        wifiDirectState = wifiState,
                        queuedOutboxCount = queuedCount,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    OfflineMeshScreen(
                        viewModel = offlineViewModel,
                        showBackToSignIn = true,
                        onBackToSignIn = { offlineGuestMode = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            AuthScreen(
                networkStatus = networkStatus,
                onAuthSuccess = {
                    activeFirebaseUser = Firebase.auth.currentUser
                    currentUser = Firebase.auth.currentUser?.uid
                },
                onOpenOfflineMode = { offlineGuestMode = true }
            )
        }
    } else {
        val uid = user.uid
        val email = user.email ?: ""
        val displayName = user.displayName ?: ""
        key(uid) {
            val cloudViewModel: CloudFamilyViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val firestore = FirebaseFirestore.getInstance(databaseId)
                        val localDb = WyoLocalDatabase.getInstance(app)
                        CloudFamilyViewModel(
                            repository = CloudRepository(firestore),
                            localDao = localDb.localDao(),
                            keyVault = LocalKeyVault(app),
                            networkMonitor = NetworkMonitor(app),
                            currentUserId = uid,
                            googleDisplayName = displayName,
                            googleEmail = email
                        )
                    }
                }
            )
            MainAppScreen(
                cloudViewModel = cloudViewModel,
                offlineViewModel = offlineViewModel,
                googleEmail = email
            )
        }
    }
}
