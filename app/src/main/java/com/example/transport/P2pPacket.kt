package com.example.transport

import org.json.JSONObject
import java.util.UUID

data class P2pPacket(
    val packetId: String = UUID.randomUUID().toString(),
    val type: String = TYPE_CHAT,
    val senderName: String = "WYO User",
    val senderPhoneHint: String = "",
    val payload: String = "",
    val iv: String = "",
    val encrypted: Boolean = false,
    val region: String = "",
    val title: String = "",
    val category: String = "NEWS",
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun toJsonLine(): String {
        return JSONObject().apply {
            put("packetId", packetId)
            put("type", type)
            put("senderName", senderName)
            put("senderPhoneHint", senderPhoneHint)
            put("payload", payload)
            put("iv", iv)
            put("encrypted", encrypted)
            put("region", region)
            put("title", title)
            put("category", category)
            put("timestampMs", timestampMs)
        }.toString()
    }

    companion object {
        const val TYPE_CHAT = "CHAT"
        const val TYPE_SOS_BEACON = "SOS_BEACON"
        const val TYPE_BULLETIN_RELAY = "BULLETIN_RELAY"

        fun fromJsonLine(line: String): P2pPacket? {
            return try {
                val obj = JSONObject(line.trim())
                P2pPacket(
                    packetId = obj.optString("packetId", UUID.randomUUID().toString()),
                    type = obj.optString("type", TYPE_CHAT),
                    senderName = obj.optString("senderName", "Peer"),
                    senderPhoneHint = obj.optString("senderPhoneHint", ""),
                    payload = obj.optString("payload", ""),
                    iv = obj.optString("iv", ""),
                    encrypted = obj.optBoolean("encrypted", false),
                    region = obj.optString("region", ""),
                    title = obj.optString("title", ""),
                    category = obj.optString("category", "NEWS"),
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
