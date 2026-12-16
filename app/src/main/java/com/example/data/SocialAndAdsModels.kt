package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val visibility: String = "public",
    val online: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val participantIds: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val lastMessage: String = "",
    val lastSenderId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val participantIds: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val attachedVideoTitle: String = "",
    val attachedLocalFileName: String = "",
    val attachedThumbBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val participantIds: List<String> = emptyList(),
    val callType: String = "audio",
    val status: String = "ringing",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdRequest(
    @DocumentId val id: String = "",
    val advertiserId: String = "",
    val advertiserName: String = "",
    val brandName: String = "",
    val title: String = "",
    val description: String = "",
    val contactNote: String = "",
    val budgetNote: String = "",
    val videoTitle: String = "",
    val localFileName: String = "",
    val thumbnailBase64: String = "",
    val durationMs: Long = 0L,
    val status: String = "pending",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdChatThread(
    @DocumentId val id: String = "",
    val advertiserId: String = "",
    val advertiserName: String = "",
    val adTitle: String = "",
    val lastMessage: String = "",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdChatMessage(
    @DocumentId val id: String = "",
    val threadId: String = "",
    val advertiserId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val fromAdmin: Boolean = false,
    val text: String = "",
    val videoTitle: String = "",
    val localFileName: String = "",
    val thumbnailBase64: String = "",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomizePublicConfig(
    @DocumentId val id: String = "",
    val featuredBannerText: String = "",
    val adsEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
