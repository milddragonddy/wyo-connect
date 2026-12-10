package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BulletinCategory(val labelMm: String) {
    SAFETY("လုံခြုံရေး"),
    NETWORK("ကွန်ယက်အခြေအနေ"),
    SUPPLY("အကူအညီ/ရိက္ခာ"),
    NEWS("သတင်းတို")
}

enum class TransportMode {
    CLOUD,
    RELAY_FROM_BLUETOOTH,
    RELAY_FROM_WIFI_DIRECT
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    val emailHash: String = "",
    val statusNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContactDirectoryEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val displayName: String = "",
    val lookupType: String = "PHONE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FamilyChannel(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val channelName: String = "",
    val keyFingerprint: String = "",
    val memberUids: List<String> = emptyList(),
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChannelMessage(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val ciphertext: String = "",
    val iv: String = "",
    val transportMode: String = TransportMode.CLOUD.name,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityBulletin(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val title: String = "",
    val body: String = "",
    val region: String = "",
    val category: String = BulletinCategory.NEWS.name,
    val visibility: String = "COMMUNITY",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
