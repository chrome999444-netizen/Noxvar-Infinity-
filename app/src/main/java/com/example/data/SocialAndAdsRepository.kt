package com.example.data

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
import java.security.MessageDigest

class SocialAndAdsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    companion object {
        const val ADMIN_EMAIL = "chrome999444@gmail.com"
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google বা ফোন নম্বর দিয়ে সাইন ইন করুন।")

    private fun requireUserName(): String {
        val user = auth.currentUser
        val name = user?.displayName?.trim()
        val phone = user?.phoneNumber?.trim()
        val emailPrefix = user?.email?.substringBefore('@')?.trim()
        return when {
            !name.isNullOrBlank() -> name.take(80)
            !phone.isNullOrBlank() -> phone.take(80)
            !emailPrefix.isNullOrBlank() -> emailPrefix.take(80)
            else -> "ব্যবহারকারী"
        }
    }

    fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.email?.equals(ADMIN_EMAIL, ignoreCase = true) == true && user.isEmailVerified
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // --- USER DIRECTORY ---
    suspend fun upsertCurrentUserProfile(online: Boolean = true): Result<Unit> {
        var docPath = "users"
        return try {
            val uid = requireUserId()
            val name = requireUserName()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to name,
                        "visibility" to "public",
                        "online" to online,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "uid" to uid,
                        "displayName" to name,
                        "visibility" to "public",
                        "online" to online,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observePublicUsers(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { it.uid != uid }
                        .sortedBy { it.displayName.lowercase() }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    // --- 1-ON-1 CHATS ---
    fun observeMyChats(uid: String): Flow<List<ChatThread>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun getOrCreateChat(peerUid: String, peerName: String): Result<String> {
        var docPath = "chats"
        return try {
            val uid = requireUserId()
            val myName = requireUserName()
            val sorted = listOf(uid, peerUid).sorted()
            val chatId = sanitizeId("${sorted[0]}_${sorted[1]}")
            val chatRef = db.collection("chats").document(chatId)
            docPath = chatRef.path
            val snap = chatRef.get().await()
            if (!snap.exists()) {
                chatRef.set(
                    mapOf(
                        "participantIds" to sorted,
                        "participantNames" to mapOf(uid to myName, peerUid to peerName.take(80)),
                        "lastMessage" to "",
                        "lastSenderId" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeChatMessages(chatId: String, uid: String): Flow<List<ChatMessage>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId)
                .collection("messages")
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun sendChatMessage(
        chatId: String,
        participantIds: List<String>,
        text: String,
        attachedVideoTitle: String? = null,
        attachedLocalFileName: String? = null,
        attachedThumbBase64: String? = null
    ): Result<Unit> {
        val docPath = "chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val myName = requireUserName()
            val cleanText = text.trim().take(1000)
            require(cleanText.isNotEmpty() || !attachedVideoTitle.isNullOrBlank()) {
                "মেসেজ বা ভিডিও নির্বাচন করুন।"
            }
            val chatRef = db.collection("chats").document(chatId)
            val msgRef = chatRef.collection("messages").document()

            val msgPayload = mapOf(
                "chatId" to chatId,
                "participantIds" to participantIds,
                "senderId" to uid,
                "senderName" to myName,
                "text" to cleanText,
                "attachedVideoTitle" to attachedVideoTitle?.take(120)?.takeIf { it.isNotBlank() },
                "attachedLocalFileName" to attachedLocalFileName?.take(200)?.takeIf { it.isNotBlank() },
                "attachedThumbBase64" to attachedThumbBase64?.takeIf { it.isNotBlank() && it.length <= 120000 },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val summary = if (!attachedVideoTitle.isNullOrBlank()) {
                "ভিডিও: ${attachedVideoTitle.take(80)}"
            } else {
                cleanText.take(120)
            }

            db.runBatch { batch ->
                batch.set(msgRef, msgPayload)
                batch.update(
                    chatRef,
                    mapOf(
                        "lastMessage" to summary,
                        "lastSenderId" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- AUDIO & VIDEO CALL SIGNALING ---
    fun observeMyCalls(uid: String): Flow<List<CallSession>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "calls"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantIds", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeCall(callId: String): Flow<CallSession?> = flow {
        val uid = requireUserId()
        val path = "calls/$callId"
        emitAll(
            db.collection("calls").document(callId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            CallSession::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error -> unwrapFlowError(error, OperationType.GET, path, uid) }
        )
    }

    suspend fun startCall(calleeUid: String, calleeName: String, callType: String): Result<String> {
        var docPath = "calls"
        return try {
            val uid = requireUserId()
            val myName = requireUserName()
            require(callType == "audio" || callType == "video")
            val docRef = db.collection("calls").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "callerId" to uid,
                    "callerName" to myName,
                    "calleeId" to calleeUid,
                    "calleeName" to calleeName.take(80),
                    "participantIds" to listOf(uid, calleeUid).sorted(),
                    "callType" to callType,
                    "status" to "ringing",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(callId: String, status: String): Result<Unit> {
        val docPath = "calls/$callId"
        return try {
            requireUserId()
            require(status in listOf("connected", "ended", "declined"))
            db.collection("calls").document(callId)
                .update(
                    mapOf(
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- ADS REQUESTS & SPONSORED ADS ---
    fun observeApprovedAds(): Flow<List<AdRequest>> = flow {
        val uid = requireUserId()
        val path = "ad_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("status", "approved")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeMyAdRequests(uid: String): Flow<List<AdRequest>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "ad_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("advertiserId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeAllAdRequestsForAdmin(): Flow<List<AdRequest>> = flow {
        val uid = requireUserId()
        val path = "ad_requests"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdRequest::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun submitAdRequestAndOpenThread(
        brandName: String,
        title: String,
        description: String,
        contactNote: String,
        budgetNote: String,
        videoTitle: String? = null,
        localFileName: String? = null,
        thumbnailBase64: String? = null,
        durationMs: Long = 0L
    ): Result<String> {
        var docPath = "ad_requests"
        return try {
            val uid = requireUserId()
            val myName = requireUserName()
            val cleanBrand = brandName.trim().take(80)
            val cleanTitle = title.trim().take(120)
            val cleanDesc = description.trim().take(1000)
            val cleanContact = contactNote.trim().take(200)
            require(cleanBrand.isNotEmpty() && cleanTitle.isNotEmpty() && cleanDesc.isNotEmpty() && cleanContact.isNotEmpty()) {
                "ব্র্যান্ড, শিরোনাম, বিবরণ ও যোগাযোগের তথ্য পূরণ করুন।"
            }

            val adRef = db.collection("ad_requests").document()
            docPath = adRef.path
            val threadId = sanitizeId(uid)
            val threadRef = db.collection("ad_chats").document(threadId)
            val msgRef = threadRef.collection("messages").document()

            val adPayload = mapOf(
                "advertiserId" to uid,
                "advertiserName" to myName,
                "brandName" to cleanBrand,
                "title" to cleanTitle,
                "description" to cleanDesc,
                "contactNote" to cleanContact,
                "budgetNote" to budgetNote.trim().take(120).takeIf { it.isNotEmpty() },
                "videoTitle" to videoTitle?.take(120)?.takeIf { it.isNotBlank() },
                "localFileName" to localFileName?.take(200)?.takeIf { it.isNotBlank() },
                "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() && it.length <= 120000 },
                "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
                "status" to "pending",
                "visibility" to "public",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val existingThread = threadRef.get().await()
            val msgSummary = "নতুন বিজ্ঞাপনের অনুরোধ: $cleanTitle ($cleanBrand)"

            db.runBatch { batch ->
                batch.set(adRef, adPayload)
                if (existingThread.exists()) {
                    batch.update(
                        threadRef,
                        mapOf(
                            "adTitle" to cleanTitle,
                            "lastMessage" to msgSummary.take(500),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        threadRef,
                        mapOf(
                            "advertiserId" to uid,
                            "advertiserName" to myName,
                            "adTitle" to cleanTitle,
                            "lastMessage" to msgSummary.take(500),
                            "visibility" to "public",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                val msgPayload = mapOf(
                    "threadId" to threadId,
                    "advertiserId" to uid,
                    "senderId" to uid,
                    "senderName" to myName,
                    "fromAdmin" to false,
                    "text" to "$msgSummary\nযোগাযোগ: $cleanContact",
                    "videoTitle" to videoTitle?.take(120)?.takeIf { it.isNotBlank() },
                    "localFileName" to localFileName?.take(200)?.takeIf { it.isNotBlank() },
                    "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() && it.length <= 120000 },
                    "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(msgRef, msgPayload)
            }.await()

            Result.success(adRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAdStatus(adId: String, newStatus: String): Result<Unit> {
        val docPath = "ad_requests/$adId"
        return try {
            requireUserId()
            require(newStatus in listOf("approved", "rejected", "pending"))
            db.collection("ad_requests").document(adId)
                .update(
                    mapOf(
                        "status" to newStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- ADS INQUIRY CHATS ---
    fun observeAllAdChatsForAdmin(): Flow<List<AdChatThread>> = flow {
        val uid = requireUserId()
        val path = "ad_chats"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdChatThread::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeAdChatMessages(threadId: String): Flow<List<AdChatMessage>> = flow {
        val uid = requireUserId()
        val path = "ad_chats/$threadId/messages"
        emitAll(
            db.collection("ad_chats").document(threadId)
                .collection("messages")
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> unwrapFlowError(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun sendAdChatMessage(
        threadId: String,
        advertiserId: String,
        advertiserName: String,
        adTitle: String,
        text: String,
        fromAdmin: Boolean,
        videoTitle: String? = null,
        localFileName: String? = null,
        thumbnailBase64: String? = null
    ): Result<Unit> {
        val docPath = "ad_chats/$threadId/messages"
        return try {
            val uid = requireUserId()
            val myName = requireUserName()
            val cleanText = text.trim().take(1000)
            require(cleanText.isNotEmpty() || !videoTitle.isNullOrBlank()) {
                "মেসেজ লিখুন বা ভিডিও পাঠান।"
            }

            val threadRef = db.collection("ad_chats").document(threadId)
            val msgRef = threadRef.collection("messages").document()
            val existing = threadRef.get().await()

            val summary = if (!videoTitle.isNullOrBlank()) {
                "অ্যাড ভিডিও: ${videoTitle.take(80)}"
            } else {
                cleanText.take(120)
            }

            val msgPayload = mapOf(
                "threadId" to threadId,
                "advertiserId" to advertiserId,
                "senderId" to uid,
                "senderName" to myName,
                "fromAdmin" to fromAdmin,
                "text" to cleanText,
                "videoTitle" to videoTitle?.take(120)?.takeIf { it.isNotBlank() },
                "localFileName" to localFileName?.take(200)?.takeIf { it.isNotBlank() },
                "thumbnailBase64" to thumbnailBase64?.takeIf { it.isNotBlank() && it.length <= 120000 },
                "visibility" to "public",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.runBatch { batch ->
                if (existing.exists()) {
                    batch.update(
                        threadRef,
                        mapOf(
                            "adTitle" to adTitle.take(120).ifBlank { "বিজ্ঞাপন আলোচনা" },
                            "lastMessage" to summary,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        threadRef,
                        mapOf(
                            "advertiserId" to advertiserId,
                            "advertiserName" to advertiserName.take(80).ifBlank { "বিজ্ঞাপনদাতা" },
                            "adTitle" to adTitle.take(120).ifBlank { "বিজ্ঞাপন আলোচনা" },
                            "lastMessage" to summary,
                            "visibility" to "public",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.set(msgRef, msgPayload)
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- ADMIN CUSTOMIZE PASSWORD & SETTINGS ---
    suspend fun isAdminPasswordConfigured(): Boolean {
        if (!isCurrentUserAdmin()) return false
        return try {
            val snap = db.collection("app_config").document("admin_settings").get().await()
            !snap.getString("passwordHash").isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun verifyOrConfigureAdminPassword(password: String): Result<Boolean> {
        val docPath = "app_config/admin_settings"
        return try {
            requireUserId()
            if (!isCurrentUserAdmin()) {
                return Result.failure(
                    IllegalAccessException("শুধুমাত্র অ্যাডমিন অ্যাকাউন্ট ($ADMIN_EMAIL) কাস্টমাইজ প্যানেলে প্রবেশ করতে পারবে।")
                )
            }
            val clean = password.trim()
            require(clean.length >= 4) { "কমপক্ষে ৪ অক্ষরের পাসওয়ার্ড দিন।" }
            val hash = sha256(clean)
            val docRef = db.collection("app_config").document("admin_settings")
            val snap = docRef.get().await()
            val storedHash = snap.getString("passwordHash")
            if (storedHash.isNullOrBlank()) {
                docRef.set(
                    mapOf(
                        "passwordHash" to hash,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(true)
            } else {
                Result.success(storedHash == hash)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAdminPassword(newPassword: String): Result<Unit> {
        val docPath = "app_config/admin_settings"
        return try {
            requireUserId()
            val clean = newPassword.trim()
            require(clean.length >= 4) { "কমপক্ষে ৪ অক্ষরের পাসওয়ার্ড দিন।" }
            db.collection("app_config").document("admin_settings")
                .set(
                    mapOf(
                        "passwordHash" to sha256(clean),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeCustomizePublic(): Flow<CustomizePublicConfig> = flow {
        val uid = requireUserId()
        val path = "app_config/customize_public"
        emitAll(
            db.collection("app_config").document("customize_public")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            CustomizePublicConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: CustomizePublicConfig()
                    } else {
                        CustomizePublicConfig()
                    }
                }
                .catch { error -> unwrapFlowError(error, OperationType.GET, path, uid) }
        )
    }

    suspend fun updateCustomizePublic(bannerText: String, adsEnabled: Boolean): Result<Unit> {
        val docPath = "app_config/customize_public"
        return try {
            requireUserId()
            db.collection("app_config").document("customize_public")
                .set(
                    mapOf(
                        "featuredBannerText" to bannerText.trim().take(140),
                        "adsEnabled" to adsEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun unwrapFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }
}
