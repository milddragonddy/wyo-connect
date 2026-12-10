package com.example.data.cloud

import android.content.Context
import com.example.R
import com.example.security.CryptoEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
    }

    fun observeOwnProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveProfileAndDirectory(
        displayName: String,
        email: String?,
        phoneNumber: String?,
        statusNote: String?
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            requireUserId()
            val cleanName = displayName.trim().ifBlank { "WYO User" }.take(60)
            val cleanEmail = email?.let { CryptoEngine.normalizeEmail(it) }?.takeIf { it.isNotBlank() }?.take(120)
            val cleanPhone = phoneNumber?.let { CryptoEngine.normalizePhone(it) }?.takeIf { it.length >= 6 }?.take(30)
            val emailHash = cleanEmail?.let { CryptoEngine.emailLookupHash(it) }
            val phoneHash = cleanPhone?.let { CryptoEngine.phoneLookupHash(it) }
            val cleanStatus = statusNote?.trim()?.take(200)

            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "email" to cleanEmail,
                    "phoneNumber" to cleanPhone,
                    "phoneHash" to phoneHash,
                    "emailHash" to emailHash,
                    "statusNote" to cleanStatus,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "displayName" to cleanName,
                    "email" to cleanEmail,
                    "phoneNumber" to cleanPhone,
                    "phoneHash" to phoneHash,
                    "emailHash" to emailHash,
                    "statusNote" to cleanStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updateMap).await()
            }

            if (phoneHash != null) {
                upsertDirectoryHash(phoneHash, uid, cleanName, "PHONE")
            }
            if (emailHash != null) {
                upsertDirectoryHash(emailHash, uid, cleanName, "EMAIL")
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertDirectoryHash(
        hash: String,
        uid: String,
        displayName: String,
        lookupType: String
    ) {
        val dirRef = db.collection("contact_directory").document(hash)
        val snap = dirRef.get().await()
        if (!snap.exists()) {
            dirRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "displayName" to displayName,
                    "lookupType" to lookupType,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else if (snap.getString("ownerUid") == uid) {
            dirRef.update(
                mapOf(
                    "displayName" to displayName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun lookupContactByPhoneOrEmail(query: String): Result<ContactDirectoryEntry?> {
        val trimmed = query.trim()
        val hash = if (trimmed.contains("@")) {
            CryptoEngine.emailLookupHash(trimmed)
        } else {
            CryptoEngine.phoneLookupHash(trimmed)
        } ?: return Result.failure(IllegalArgumentException("Enter a valid phone number (e.g. +959... / 09...) or Gmail"))

        val path = "contact_directory/$hash"
        return try {
            requireUserId()
            val snap = db.collection("contact_directory").document(hash).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(ContactDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observeChannels(userId: String): Flow<List<FamilyChannel>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "channels"
        emitAll(
            db.collection("channels")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(FamilyChannel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun createChannel(
        channelName: String,
        memberUids: List<String>,
        passphrase: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("channels").document()
        return try {
            requireUserId()
            val cleanName = channelName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Channel name required" }
            val distinctMembers = (listOf(uid) + memberUids).distinct().take(20)
            val fingerprint = CryptoEngine.deriveChannelFingerprint(passphrase)

            val payload = mapOf(
                "ownerId" to uid,
                "channelName" to cleanName,
                "keyFingerprint" to fingerprint,
                "memberUids" to distinctMembers,
                "lastMessagePreview" to "E2E Encrypted Channel",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addMemberToChannel(channelId: String, currentMembers: List<String>, newMemberUid: String): Result<Unit> {
        val path = "channels/$channelId"
        return try {
            requireUserId()
            require(channelId.isNotBlank() && newMemberUid.isNotBlank())
            val updatedMembers = (currentMembers + newMemberUid).distinct().take(20)
            db.collection("channels").document(channelId)
                .update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeChannelMessages(channelId: String, userId: String): Flow<List<ChannelMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "channels/$channelId/messages"
        emitAll(
            db.collection("channels").document(channelId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChannelMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun sendEncryptedMessage(
        channelId: String,
        senderName: String,
        ciphertext: String,
        iv: String,
        memberUids: List<String>,
        transportMode: TransportMode = TransportMode.CLOUD,
        messageId: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val msgRef = if (messageId.isNullOrBlank()) {
            db.collection("channels").document(channelId).collection("messages").document()
        } else {
            db.collection("channels").document(channelId).collection("messages").document(messageId)
        }
        return try {
            requireUserId()
            require(channelId.isNotBlank() && ciphertext.isNotBlank() && iv.isNotBlank())
            val cleanSenderName = senderName.trim().ifBlank { "WYO User" }.take(60)
            val safeMembers = (memberUids + uid).distinct().take(20)

            val payload = mapOf(
                "senderUid" to uid,
                "senderName" to cleanSenderName,
                "ciphertext" to ciphertext.take(8192),
                "iv" to iv.take(64),
                "transportMode" to transportMode.name,
                "memberUids" to safeMembers,
                "createdAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(payload).await()

            db.collection("channels").document(channelId)
                .update(
                    mapOf(
                        "lastMessagePreview" to "Encrypted message",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    fun observeCommunityBulletins(userId: String): Flow<List<CommunityBulletin>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "bulletins"
        emitAll(
            db.collection("bulletins")
                .whereEqualTo("visibility", "COMMUNITY")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CommunityBulletin::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun postBulletin(
        authorName: String,
        title: String,
        body: String,
        region: String,
        category: BulletinCategory
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("bulletins").document()
        return try {
            requireUserId()
            val cleanTitle = title.trim().take(120)
            val cleanBody = body.trim().take(1500)
            val cleanRegion = region.trim().ifBlank { "General" }.take(60)
            val cleanAuthor = authorName.trim().ifBlank { "WYO Reporter" }.take(60)
            require(cleanTitle.isNotEmpty() && cleanBody.isNotEmpty()) { "Title and details are required" }

            val payload = mapOf(
                "authorUid" to uid,
                "authorName" to cleanAuthor,
                "title" to cleanTitle,
                "body" to cleanBody,
                "region" to cleanRegion,
                "category" to category.name,
                "visibility" to "COMMUNITY",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteBulletin(bulletinId: String): Result<Unit> {
        val path = "bulletins/$bulletinId"
        return try {
            requireUserId()
            require(bulletinId.isNotBlank())
            db.collection("bulletins").document(bulletinId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
