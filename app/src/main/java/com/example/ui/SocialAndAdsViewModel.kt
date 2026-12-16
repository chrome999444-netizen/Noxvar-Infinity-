package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdChatMessage
import com.example.data.AdChatThread
import com.example.data.AdRequest
import com.example.data.CallSession
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.CustomizePublicConfig
import com.example.data.OptimizationPreset
import com.example.data.SocialAndAdsRepository
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.VideoProcessor
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SocialAndAdsViewModel(
    private val repository: SocialAndAdsRepository,
    val currentUserId: String,
    val currentUserName: String
) : ViewModel() {

    val isAdminUser: Boolean = repository.isCurrentUserAdmin()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isProcessingAdVideo = MutableStateFlow(false)
    val isProcessingAdVideo: StateFlow<Boolean> = _isProcessingAdVideo.asStateFlow()

    private val _isAdminUnlocked = MutableStateFlow(false)
    val isAdminUnlocked: StateFlow<Boolean> = _isAdminUnlocked.asStateFlow()

    init {
        viewModelScope.launch {
            repository.upsertCurrentUserProfile(online = true)
        }
    }

    val publicUsersState: StateFlow<UiState<List<UserProfile>>> = repository.observePublicUsers()
        .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToUiError(error, "ব্যবহারকারী তালিকা লোড করা যায়নি।")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myChatsState: StateFlow<UiState<List<ChatThread>>> = repository.observeMyChats(currentUserId)
        .map<List<ChatThread>, UiState<List<ChatThread>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToUiError(error, "চ্যাট তালিকা লোড করা যায়নি।")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val activeCallsState: StateFlow<List<CallSession>> = repository.observeMyCalls(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val approvedAdsState: StateFlow<UiState<List<AdRequest>>> = repository.observeApprovedAds()
        .map<List<AdRequest>, UiState<List<AdRequest>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToUiError(error, "বিজ্ঞাপন লোড করা যায়নি।")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myAdRequestsState: StateFlow<UiState<List<AdRequest>>> = repository.observeMyAdRequests(currentUserId)
        .map<List<AdRequest>, UiState<List<AdRequest>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapToUiError(error, "আপনার অ্যাড অনুরোধ লোড করা যায়নি।")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val customizePublicState: StateFlow<CustomizePublicConfig> = repository.observeCustomizePublic()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(CustomizePublicConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CustomizePublicConfig())

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun observeChatMessages(chatId: String): Flow<UiState<List<ChatMessage>>> =
        repository.observeChatMessages(chatId, currentUserId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToUiError(error, "মেসেজ লোড করা যায়নি।")) }

    fun observeCallSession(callId: String): Flow<CallSession?> =
        repository.observeCall(callId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(null)
            }

    fun observeAdChatMessages(threadId: String): Flow<UiState<List<AdChatMessage>>> =
        repository.observeAdChatMessages(threadId)
            .map<List<AdChatMessage>, UiState<List<AdChatMessage>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToUiError(error, "অ্যাড চ্যাট লোড করা যায়নি।")) }

    fun observeAdminAdRequests(): Flow<UiState<List<AdRequest>>> =
        repository.observeAllAdRequestsForAdmin()
            .map<List<AdRequest>, UiState<List<AdRequest>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToUiError(error, "অ্যাড অনুরোধ লোড করা যায়নি।")) }

    fun observeAdminAdChats(): Flow<UiState<List<AdChatThread>>> =
        repository.observeAllAdChatsForAdmin()
            .map<List<AdChatThread>, UiState<List<AdChatThread>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToUiError(error, "অ্যাড চ্যাট থ্রেড লোড করা যায়নি।")) }

    fun openOrCreateChat(peerUid: String, peerName: String, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            repository.getOrCreateChat(peerUid, peerName).fold(
                onSuccess = onOpened,
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "চ্যাট শুরু করা যায়নি।" }
            )
        }
    }

    fun sendChatMessage(
        chatId: String,
        participantIds: List<String>,
        text: String,
        onSent: () -> Unit
    ) {
        viewModelScope.launch {
            repository.sendChatMessage(chatId, participantIds, text).fold(
                onSuccess = { onSent() },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "মেসেজ পাঠানো যায়নি।" }
            )
        }
    }

    fun sendVideoInChat(
        chatId: String,
        participantIds: List<String>,
        videoUri: Uri,
        processor: VideoProcessor
    ) {
        viewModelScope.launch {
            _isProcessingAdVideo.value = true
            try {
                val info = processor.inspectVideo(videoUri)
                val result = processor.processAndOptimize(
                    uri = videoUri,
                    inspection = info,
                    preset = OptimizationPreset.DATA_SAVER_480,
                    onStageChanged = { _, _ -> }
                )
                repository.sendChatMessage(
                    chatId = chatId,
                    participantIds = participantIds,
                    text = "অপ্টিমাইজড ভিডিও পাঠানো হয়েছে",
                    attachedVideoTitle = info.displayName,
                    attachedLocalFileName = result.localFileName,
                    attachedThumbBase64 = result.thumbnailBase64
                ).onFailure {
                    _feedbackMessage.value = it.localizedMessage ?: "ভিডিও পাঠানো যায়নি।"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedbackMessage.value = e.localizedMessage ?: "ভিডিও প্রসেস করা যায়নি।"
            } finally {
                _isProcessingAdVideo.value = false
            }
        }
    }

    fun startCall(calleeUid: String, calleeName: String, callType: String, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            repository.startCall(calleeUid, calleeName, callType).fold(
                onSuccess = onStarted,
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "কল শুরু করা যায়নি।" }
            )
        }
    }

    fun updateCallStatus(callId: String, status: String) {
        viewModelScope.launch {
            repository.updateCallStatus(callId, status)
        }
    }

    fun submitAdWithOptionalVideo(
        brandName: String,
        title: String,
        description: String,
        contactNote: String,
        budgetNote: String,
        videoUri: Uri?,
        processor: VideoProcessor,
        onSubmitted: () -> Unit
    ) {
        viewModelScope.launch {
            _isProcessingAdVideo.value = true
            try {
                var videoTitle: String? = null
                var localFile: String? = null
                var thumbBase64: String? = null
                var durationMs = 0L

                if (videoUri != null) {
                    val info = processor.inspectVideo(videoUri)
                    val processed = processor.processAndOptimize(
                        uri = videoUri,
                        inspection = info,
                        preset = OptimizationPreset.HD_720,
                        onStageChanged = { _, _ -> }
                    )
                    videoTitle = info.displayName
                    localFile = processed.localFileName
                    thumbBase64 = processed.thumbnailBase64
                    durationMs = processed.durationMs
                }

                repository.submitAdRequestAndOpenThread(
                    brandName = brandName,
                    title = title,
                    description = description,
                    contactNote = contactNote,
                    budgetNote = budgetNote,
                    videoTitle = videoTitle,
                    localFileName = localFile,
                    thumbnailBase64 = thumbBase64,
                    durationMs = durationMs
                ).fold(
                    onSuccess = {
                        _feedbackMessage.value = "বিজ্ঞাপনের অনুরোধ পাঠানো হয়েছে এবং অ্যাডমিনের সাথে চ্যাট চালু হয়েছে!"
                        onSubmitted()
                    },
                    onFailure = {
                        _feedbackMessage.value = it.localizedMessage ?: "বিজ্ঞাপন জমা দেওয়া যায়নি।"
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedbackMessage.value = e.localizedMessage ?: "অ্যাড ভিডিও প্রসেসিং ব্যর্থ হয়েছে।"
            } finally {
                _isProcessingAdVideo.value = false
            }
        }
    }

    fun sendAdMessage(
        threadId: String,
        advertiserId: String,
        advertiserName: String,
        adTitle: String,
        text: String,
        fromAdmin: Boolean,
        videoUri: Uri? = null,
        processor: VideoProcessor? = null,
        onSent: () -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                var videoTitle: String? = null
                var localFile: String? = null
                var thumb: String? = null
                if (videoUri != null && processor != null) {
                    _isProcessingAdVideo.value = true
                    val info = processor.inspectVideo(videoUri)
                    val processed = processor.processAndOptimize(
                        uri = videoUri,
                        inspection = info,
                        preset = OptimizationPreset.DATA_SAVER_480,
                        onStageChanged = { _, _ -> }
                    )
                    videoTitle = info.displayName
                    localFile = processed.localFileName
                    thumb = processed.thumbnailBase64
                }

                repository.sendAdChatMessage(
                    threadId = threadId,
                    advertiserId = advertiserId,
                    advertiserName = advertiserName,
                    adTitle = adTitle,
                    text = text,
                    fromAdmin = fromAdmin,
                    videoTitle = videoTitle,
                    localFileName = localFile,
                    thumbnailBase64 = thumb
                ).fold(
                    onSuccess = { onSent() },
                    onFailure = { _feedbackMessage.value = it.localizedMessage ?: "মেসেজ পাঠানো যায়নি।" }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedbackMessage.value = e.localizedMessage ?: "ভিডিও পাঠানো যায়নি।"
            } finally {
                _isProcessingAdVideo.value = false
            }
        }
    }

    fun updateAdStatus(adId: String, status: String) {
        viewModelScope.launch {
            repository.updateAdStatus(adId, status).fold(
                onSuccess = {
                    val label = when (status) {
                        "approved" -> "অনুমোদিত হয়েছে"
                        "rejected" -> "বাতিল করা হয়েছে"
                        else -> "আপডেট হয়েছে"
                    }
                    _feedbackMessage.value = "বিজ্ঞাপন $label।"
                },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "স্ট্যাটাস আপডেট করা যায়নি।" }
            )
        }
    }

    suspend fun isAdminPasswordConfigured(): Boolean = repository.isAdminPasswordConfigured()

    fun unlockAdminCustomize(password: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            repository.verifyOrConfigureAdminPassword(password).fold(
                onSuccess = { ok ->
                    if (ok) {
                        _isAdminUnlocked.value = true
                        onResult(true, null)
                    } else {
                        onResult(false, "ভুল পাসওয়ার্ড! অনুগ্রহ করে সঠিক পাসওয়ার্ড দিন।")
                    }
                },
                onFailure = { error ->
                    onResult(false, error.localizedMessage ?: "অ্যাক্সেস যাচাই করা যায়নি।")
                }
            )
        }
    }

    fun lockAdminCustomize() {
        _isAdminUnlocked.value = false
    }

    fun updateAdminPassword(newPassword: String) {
        viewModelScope.launch {
            repository.updateAdminPassword(newPassword).fold(
                onSuccess = { _feedbackMessage.value = "কাস্টমাইজ পাসওয়ার্ড আপডেট হয়েছে।" },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "পাসওয়ার্ড আপডেট হয়নি।" }
            )
        }
    }

    fun updateCustomizePublic(bannerText: String, adsEnabled: Boolean) {
        viewModelScope.launch {
            repository.updateCustomizePublic(bannerText, adsEnabled).fold(
                onSuccess = { _feedbackMessage.value = "অ্যাপ কাস্টমাইজেশন সেভ হয়েছে।" },
                onFailure = { _feedbackMessage.value = it.localizedMessage ?: "সেভ করা যায়নি।" }
            )
        }
    }

    private fun <T> unwrapToUiError(error: Throwable, fallback: String): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w("SocialAndAdsVM", fallback, rootError)
        return UiState.Error(rootError.localizedMessage ?: fallback)
    }
}
