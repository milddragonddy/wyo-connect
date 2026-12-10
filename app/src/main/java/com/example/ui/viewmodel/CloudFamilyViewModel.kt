package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.BulletinCategory
import com.example.data.cloud.ChannelMessage
import com.example.data.cloud.CloudRepository
import com.example.data.cloud.ContactDirectoryEntry
import com.example.data.cloud.FamilyChannel
import com.example.data.cloud.TransportMode
import com.example.data.cloud.UserProfile
import com.example.data.local.CachedBulletinEntity
import com.example.data.local.LocalDao
import com.example.data.local.QueuedCloudMessageEntity
import com.example.security.CryptoEngine
import com.example.security.LocalKeyVault
import com.example.transport.NetworkMonitor
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class DecryptedChannelMessage(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val text: String,
    val isDecrypted: Boolean,
    val transportMode: String,
    val timestampMs: Long,
    val isQueuedOffline: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class CloudFamilyViewModel(
    private val repository: CloudRepository,
    private val localDao: LocalDao,
    private val keyVault: LocalKeyVault,
    private val networkMonitor: NetworkMonitor,
    val currentUserId: String,
    private val googleDisplayName: String,
    private val googleEmail: String
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeOwnProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { profile ->
            if (profile != null) {
                keyVault.saveLocalAlias(profile.displayName)
                if (profile.phoneNumber.isNotBlank()) keyVault.saveLocalPhone(profile.phoneNumber)
            }
            UiState.Success(profile)
        }
        .catch { error ->
            emit(UiState.Error(unwrapFirestoreError(error, "Failed to load profile")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val channelsState: StateFlow<UiState<List<FamilyChannel>>> = repository.observeChannels(currentUserId)
        .map<List<FamilyChannel>, UiState<List<FamilyChannel>>> { UiState.Success(it) }
        .catch { error ->
            emit(UiState.Error(unwrapFirestoreError(error, "Failed to load family channels")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val bulletinsState: StateFlow<UiState<List<CachedBulletinEntity>>> = repository.observeCommunityBulletins(currentUserId)
        .map<List<com.example.data.cloud.CommunityBulletin>, UiState<List<CachedBulletinEntity>>> { list ->
            val mapped = list.map { b ->
                CachedBulletinEntity(
                    id = b.id,
                    authorName = b.authorName,
                    title = b.title,
                    body = b.body,
                    region = b.region,
                    category = b.category,
                    source = "CLOUD",
                    timestampMs = (b.createdAt ?: b.updatedAt ?: Timestamp.now()).toDate().time
                )
            }
            localDao.upsertBulletins(mapped)
            UiState.Success(mapped)
        }
        .catch { error ->
            emit(UiState.Error(unwrapFirestoreError(error, "Failed to load news bulletins")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val _selectedChannel = MutableStateFlow<FamilyChannel?>(null)
    val selectedChannel: StateFlow<FamilyChannel?> = _selectedChannel.asStateFlow()

    private val _channelKeyVersion = MutableStateFlow(0)

    val messagesState: StateFlow<UiState<List<DecryptedChannelMessage>>> =
        _selectedChannel.flatMapLatest { channel ->
            if (channel == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                _channelKeyVersion.flatMapLatest {
                    repository.observeChannelMessages(channel.id, currentUserId)
                        .map<List<ChannelMessage>, UiState<List<DecryptedChannelMessage>>> { rawList ->
                            val pass = keyVault.getChannelPassphrase(channel.id)
                            val decrypted = rawList.map { msg ->
                                val plain = if (!pass.isNullOrBlank()) {
                                    CryptoEngine.decryptAesGcm(msg.ciphertext, msg.iv, pass)
                                } else null
                                DecryptedChannelMessage(
                                    id = msg.id,
                                    senderUid = msg.senderUid,
                                    senderName = msg.senderName,
                                    text = plain ?: "🔒 Encrypted message (Enter channel secret key to read)",
                                    isDecrypted = plain != null,
                                    transportMode = msg.transportMode,
                                    timestampMs = (msg.createdAt ?: Timestamp.now()).toDate().time
                                )
                            }
                            UiState.Success(decrypted)
                        }
                        .catch { error ->
                            emit(UiState.Error(unwrapFirestoreError(error, "Failed to observe messages")))
                        }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    val queuedForSelectedChannel: StateFlow<List<QueuedCloudMessageEntity>> = localDao.observeQueuedMessages()
        .map { list ->
            val chId = _selectedChannel.value?.id
            if (chId == null) emptyList() else list.filter { it.channelId == chId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _lookupResult = MutableStateFlow<ContactLookupUiState>(ContactLookupUiState.Idle)
    val lookupResult: StateFlow<ContactLookupUiState> = _lookupResult.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        // Auto-register Gmail hash and profile upon sign-in so contacts can find user automatically
        viewModelScope.launch {
            val savedPhone = keyVault.getLocalPhone().takeIf { it.isNotBlank() }
            val fallbackName = googleDisplayName.ifBlank { googleEmail.substringBefore("@").ifBlank { "WYO User" } }
            repository.saveProfileAndDirectory(
                displayName = fallbackName,
                email = googleEmail.takeIf { it.isNotBlank() },
                phoneNumber = savedPhone,
                statusNote = "Ready on WYO Connect"
            )
        }

        // Automatically flush queued offline messages whenever internet/satellite gateway reconnects
        viewModelScope.launch {
            networkMonitor.observeNetworkStatus().collect { status ->
                if (status.isOnline) {
                    flushQueuedMessages()
                }
            }
        }
    }

    fun selectChannel(channel: FamilyChannel?) {
        _selectedChannel.value = channel
    }

    fun getSavedChannelKey(channelId: String): String {
        return keyVault.getChannelPassphrase(channelId) ?: ""
    }

    fun saveChannelKey(channelId: String, passphrase: String) {
        if (passphrase.isBlank()) return
        keyVault.saveChannelPassphrase(channelId, passphrase.trim())
        _channelKeyVersion.value += 1
        _statusMessage.value = "Channel encryption key saved locally"
    }

    fun saveProfile(displayName: String, phoneNumber: String, statusNote: String) {
        viewModelScope.launch {
            val res = repository.saveProfileAndDirectory(
                displayName = displayName,
                email = googleEmail.takeIf { it.isNotBlank() },
                phoneNumber = phoneNumber,
                statusNote = statusNote
            )
            _statusMessage.value = if (res.isSuccess) {
                keyVault.saveLocalAlias(displayName)
                keyVault.saveLocalPhone(phoneNumber)
                "Profile & private hash directory updated"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to save profile"
            }
        }
    }

    fun lookupFamilyContact(query: String) {
        if (query.isBlank()) {
            _lookupResult.value = ContactLookupUiState.Error("Enter a phone number or Gmail address")
            return
        }
        viewModelScope.launch {
            _lookupResult.value = ContactLookupUiState.Searching
            val res = repository.lookupContactByPhoneOrEmail(query)
            _lookupResult.value = res.fold(
                onSuccess = { entry ->
                    if (entry == null) ContactLookupUiState.NotFound
                    else ContactLookupUiState.Found(entry)
                },
                onFailure = { err ->
                    ContactLookupUiState.Error(err.localizedMessage ?: "Lookup failed")
                }
            )
        }
    }

    fun clearLookup() {
        _lookupResult.value = ContactLookupUiState.Idle
    }

    fun createFamilyChannel(channelName: String, memberUids: List<String>, passphrase: String) {
        if (channelName.isBlank() || passphrase.isBlank()) {
            _statusMessage.value = "Channel name and secret passphrase are required"
            return
        }
        viewModelScope.launch {
            val res = repository.createChannel(channelName, memberUids, passphrase)
            res.onSuccess { newId ->
                keyVault.saveChannelPassphrase(newId, passphrase.trim())
                _statusMessage.value = "Encrypted family channel created"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to create channel"
            }
        }
    }

    fun addContactToSelectedChannel(contactUid: String) {
        val channel = _selectedChannel.value ?: return
        viewModelScope.launch {
            val res = repository.addMemberToChannel(channel.id, channel.memberUids, contactUid)
            _statusMessage.value = if (res.isSuccess) {
                "Family member added to ${channel.channelName}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Could not add member"
            }
        }
    }

    fun sendFamilyMessage(plaintext: String, isOnline: Boolean) {
        val channel = _selectedChannel.value ?: return
        val cleanText = plaintext.trim()
        if (cleanText.isEmpty()) return

        val pass = keyVault.getChannelPassphrase(channel.id)
        if (pass.isNullOrBlank()) {
            _statusMessage.value = "Set this channel's secret passphrase first to encrypt messages"
            return
        }

        val senderName = (profileState.value as? UiState.Success)?.data?.displayName
            ?: googleDisplayName.ifBlank { keyVault.getLocalAlias() }
        val encrypted = CryptoEngine.encryptAesGcm(cleanText, pass)
        val msgId = UUID.randomUUID().toString().replace("-", "").take(24)

        viewModelScope.launch {
            if (!isOnline) {
                localDao.enqueueCloudMessage(
                    QueuedCloudMessageEntity(
                        id = msgId,
                        channelId = channel.id,
                        senderUid = currentUserId,
                        senderName = senderName,
                        ciphertext = encrypted.ciphertextBase64,
                        iv = encrypted.ivBase64,
                        memberUidsCsv = channel.memberUids.joinToString(","),
                        transportMode = TransportMode.CLOUD.name,
                        createdAtMs = System.currentTimeMillis(),
                        status = "QUEUED"
                    )
                )
                _statusMessage.value = "Offline: Message encrypted & queued for auto-sync"
                return@launch
            }

            val res = repository.sendEncryptedMessage(
                channelId = channel.id,
                senderName = senderName,
                ciphertext = encrypted.ciphertextBase64,
                iv = encrypted.ivBase64,
                memberUids = channel.memberUids,
                transportMode = TransportMode.CLOUD,
                messageId = msgId
            )
            if (res.isFailure) {
                localDao.enqueueCloudMessage(
                    QueuedCloudMessageEntity(
                        id = msgId,
                        channelId = channel.id,
                        senderUid = currentUserId,
                        senderName = senderName,
                        ciphertext = encrypted.ciphertextBase64,
                        iv = encrypted.ivBase64,
                        memberUidsCsv = channel.memberUids.joinToString(","),
                        transportMode = TransportMode.CLOUD.name,
                        createdAtMs = System.currentTimeMillis(),
                        status = "QUEUED"
                    )
                )
                _statusMessage.value = "Network unreachable: Queued encrypted message for retry"
            }
        }
    }

    fun flushQueuedMessages() {
        viewModelScope.launch {
            val queued = localDao.getQueuedMessagesForUser(currentUserId)
            for (item in queued) {
                val members = item.memberUidsCsv.split(",").filter { it.isNotBlank() }
                val res = repository.sendEncryptedMessage(
                    channelId = item.channelId,
                    senderName = item.senderName,
                    ciphertext = item.ciphertext,
                    iv = item.iv,
                    memberUids = members,
                    transportMode = TransportMode.CLOUD,
                    messageId = item.id
                )
                if (res.isSuccess) {
                    localDao.deleteQueuedMessage(item.id)
                }
            }
        }
    }

    fun postCommunityBulletin(title: String, body: String, region: String, category: BulletinCategory) {
        val senderName = (profileState.value as? UiState.Success)?.data?.displayName
            ?: googleDisplayName.ifBlank { keyVault.getLocalAlias() }
        viewModelScope.launch {
            val res = repository.postBulletin(senderName, title, body, region, category)
            _statusMessage.value = if (res.isSuccess) {
                "News & safety update published"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to publish update"
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun unwrapFirestoreError(error: Throwable, fallback: String): String {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallback, rootError)
        return rootError.localizedMessage ?: fallback
    }

    private companion object {
        const val TAG = "CloudFamilyVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}

sealed interface ContactLookupUiState {
    data object Idle : ContactLookupUiState
    data object Searching : ContactLookupUiState
    data object NotFound : ContactLookupUiState
    data class Found(val entry: ContactDirectoryEntry) : ContactLookupUiState
    data class Error(val message: String) : ContactLookupUiState
}
