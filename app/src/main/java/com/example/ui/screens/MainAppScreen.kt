package com.example.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.viewmodel.CloudFamilyViewModel
import com.example.ui.viewmodel.OfflineMeshViewModel

enum class MainTab(val route: String, val labelRes: Int, val icon: ImageVector) {
    FAMILY("family", R.string.nav_family, Icons.Default.Forum),
    MESH("mesh", R.string.nav_mesh, Icons.Default.BluetoothSearching),
    NEWS("news", R.string.nav_news, Icons.Default.Newspaper),
    NETWORK("network", R.string.nav_network, Icons.Default.Security)
}

@Composable
fun MainAppScreen(
    cloudViewModel: CloudFamilyViewModel,
    offlineViewModel: OfflineMeshViewModel,
    googleEmail: String
) {
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.FAMILY) }

    val networkStatus by offlineViewModel.networkStatus.collectAsStateWithLifecycle()
    val btState by offlineViewModel.bluetoothState.collectAsStateWithLifecycle()
    val wifiState by offlineViewModel.wifiDirectState.collectAsStateWithLifecycle()
    val queuedCount by offlineViewModel.queuedOutboxCount.collectAsStateWithLifecycle()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        if (useNavRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    MainTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag("nav_${tab.route}")
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ConnectionStatusStrip(
                        networkStatus = networkStatus,
                        bluetoothState = btState,
                        wifiDirectState = wifiState,
                        queuedOutboxCount = queuedCount,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                    TabContent(
                        selectedTab = selectedTab,
                        cloudViewModel = cloudViewModel,
                        offlineViewModel = offlineViewModel,
                        isOnline = networkStatus.isOnline,
                        networkStatus = networkStatus,
                        queuedCount = queuedCount,
                        googleEmail = googleEmail,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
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
                    TabContent(
                        selectedTab = selectedTab,
                        cloudViewModel = cloudViewModel,
                        offlineViewModel = offlineViewModel,
                        isOnline = networkStatus.isOnline,
                        networkStatus = networkStatus,
                        queuedCount = queuedCount,
                        googleEmail = googleEmail,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    selectedTab: MainTab,
    cloudViewModel: CloudFamilyViewModel,
    offlineViewModel: OfflineMeshViewModel,
    isOnline: Boolean,
    networkStatus: com.example.transport.NetworkStatus,
    queuedCount: Int,
    googleEmail: String,
    modifier: Modifier = Modifier
) {
    when (selectedTab) {
        MainTab.FAMILY -> FamilyChannelsScreen(
            viewModel = cloudViewModel,
            isOnline = isOnline,
            modifier = modifier
        )
        MainTab.MESH -> OfflineMeshScreen(
            viewModel = offlineViewModel,
            showBackToSignIn = false,
            modifier = modifier
        )
        MainTab.NEWS -> NewsBulletinsScreen(
            cloudViewModel = cloudViewModel,
            offlineViewModel = offlineViewModel,
            isOnline = isOnline,
            modifier = modifier
        )
        MainTab.NETWORK -> NetworkAndSecurityScreen(
            cloudViewModel = cloudViewModel,
            networkStatus = networkStatus,
            queuedOutboxCount = queuedCount,
            googleEmail = googleEmail,
            modifier = modifier
        )
    }
}
