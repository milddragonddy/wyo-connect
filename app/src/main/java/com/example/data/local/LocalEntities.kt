package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_p2p_messages")
data class LocalP2pMessageEntity(
    @PrimaryKey val id: String,
    val peerAddress: String,
    val peerName: String,
    val senderName: String,
    val body: String,
    val transport: String, // "BLUETOOTH" or "WIFI_DIRECT"
    val packetType: String, // "CHAT", "SOS_BEACON", "BULLETIN_RELAY"
    val isIncoming: Boolean,
    val isEncrypted: Boolean,
    val timestampMs: Long
)

@Entity(tableName = "queued_cloud_messages")
data class QueuedCloudMessageEntity(
    @PrimaryKey val id: String,
    val channelId: String,
    val senderUid: String,
    val senderName: String,
    val ciphertext: String,
    val iv: String,
    val memberUidsCsv: String,
    val transportMode: String,
    val createdAtMs: Long,
    val status: String // "QUEUED" or "FAILED"
)

@Entity(tableName = "cached_bulletins")
data class CachedBulletinEntity(
    @PrimaryKey val id: String,
    val authorName: String,
    val title: String,
    val body: String,
    val region: String,
    val category: String,
    val source: String, // "CLOUD" or "P2P_RELAY"
    val timestampMs: Long
)
