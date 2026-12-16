package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.OptimizationPreset
import com.example.data.ReactionType
import com.example.data.UiState
import com.example.data.VideoCategory
import com.example.data.VideoComment
import com.example.data.VideoItem
import com.example.data.VideoRepository
import com.example.media.ProcessedVideoResult
import com.example.media.ProcessingStage
import com.example.media.VideoInspection
import com.example.media.VideoProcessor
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UploadUiState(
    val selectedUri: Uri? = null,
    val inspection: VideoInspection? = null,
    val isInspecting: Boolean = false,
    val stage: ProcessingStage = ProcessingStage.IDLE,
    val progressPercent: Int = 0,
    val processedResult: ProcessedVideoResult? = null,
    val publishedVideoId: String? = null,
    val errorMessage: String? = null
) {
    val isBusy: Boolean
        get() = isInspecting ||
            stage == ProcessingStage.ANALYZING ||
            stage == ProcessingStage.OPTIMIZING ||
            stage == ProcessingStage.THUMBNAIL ||
            stage == ProcessingStage.PUBLISHING
}

class VideoHubViewModel(
    private val repository: VideoRepository,
    val currentUserId: String,
    val currentUserName: String
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow(VideoCategory.ALL)
    val selectedCategory: StateFlow<VideoCategory> = _selectedCategory.asStateFlow()

    private val _showMyVideosOnly = MutableStateFlow(false)
    val showMyVideosOnly: StateFlow<Boolean> = _showMyVideosOnly.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _uploadState = MutableStateFlow(UploadUiState())
    val uploadState: StateFlow<UploadUiState> = _uploadState.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    val rawVideosState: StateFlow<UiState<List<VideoItem>>> = repository.observePublicVideos()
        .map<List<VideoItem>, UiState<List<VideoItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing public videos", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "ভিডিও ফিড লোড করা যায়নি।"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val filteredVideosState: StateFlow<UiState<List<VideoItem>>> = combine(
        rawVideosState,
        _selectedCategory,
        _showMyVideosOnly,
        _searchQuery
    ) { state, category, myOnly, query ->
        when (state) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> state
            is UiState.Success -> {
                val trimmedQuery = query.trim().lowercase()
                val filtered = state.data.filter { video ->
                    val matchesCategory = category == VideoCategory.ALL || video.category == category.key
                    val matchesOwner = !myOnly || video.authorId == currentUserId
                    val matchesSearch = trimmedQuery.isEmpty() ||
                        video.title.lowercase().contains(trimmedQuery) ||
                        video.description.lowercase().contains(trimmedQuery) ||
                        video.authorName.lowercase().contains(trimmedQuery)
                    matchesCategory && matchesOwner && matchesSearch
                }
                UiState.Success(filtered)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    fun selectCategory(category: VideoCategory) {
        _selectedCategory.value = category
    }

    fun setShowMyVideosOnly(myOnly: Boolean) {
        _showMyVideosOnly.value = myOnly
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun observeVideoDetail(videoId: String): Flow<UiState<VideoItem?>> =
        repository.observeVideo(videoId)
            .map<VideoItem?, UiState<VideoItem?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing video detail", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "ভিডিও তথ্য লোড করা যায়নি।"))
            }

    fun observeUserReaction(videoId: String): Flow<ReactionType> =
        repository.observeUserReaction(videoId, currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(ReactionType.NONE)
            }

    fun observeComments(videoId: String): Flow<UiState<List<VideoComment>>> =
        repository.observeComments(videoId)
            .map<List<VideoComment>, UiState<List<VideoComment>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing comments", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "কমেন্ট লোড করা যায়নি।"))
            }

    fun onVideoUriSelected(uri: Uri, processor: VideoProcessor) {
        _uploadState.value = UploadUiState(
            selectedUri = uri,
            isInspecting = true,
            stage = ProcessingStage.ANALYZING
        )
        viewModelScope.launch {
            try {
                val info = processor.inspectVideo(uri)
                _uploadState.update {
                    it.copy(
                        inspection = info,
                        isInspecting = false,
                        stage = ProcessingStage.IDLE,
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uploadState.update {
                    it.copy(
                        isInspecting = false,
                        stage = ProcessingStage.FAILED,
                        errorMessage = e.localizedMessage ?: "ভিডিও ফাইলটি বিশ্লেষণ করা যায়নি।"
                    )
                }
            }
        }
    }

    fun startUploadAndOptimize(
        processor: VideoProcessor,
        title: String,
        description: String,
        category: VideoCategory,
        preset: OptimizationPreset
    ) {
        val current = _uploadState.value
        val uri = current.selectedUri ?: return
        val inspection = current.inspection ?: return
        if (current.isBusy) return

        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            _uploadState.update { it.copy(errorMessage = "অনুগ্রহ করে ভিডিওর শিরোনাম লিখুন।") }
            return
        }

        _uploadState.update {
            it.copy(
                stage = ProcessingStage.OPTIMIZING,
                progressPercent = 2,
                errorMessage = null,
                publishedVideoId = null
            )
        }

        viewModelScope.launch {
            try {
                val processed = processor.processAndOptimize(
                    uri = uri,
                    inspection = inspection,
                    preset = preset,
                    onStageChanged = { stage, pct ->
                        _uploadState.update { it.copy(stage = stage, progressPercent = pct) }
                    }
                )

                _uploadState.update {
                    it.copy(
                        stage = ProcessingStage.PUBLISHING,
                        progressPercent = 96,
                        processedResult = processed
                    )
                }

                val publishResult = repository.publishVideo(
                    title = cleanTitle,
                    description = description,
                    category = category,
                    localFileName = processed.localFileName,
                    thumbnailBase64 = processed.thumbnailBase64,
                    durationMs = processed.durationMs,
                    originalSizeBytes = processed.originalSizeBytes,
                    optimizedSizeBytes = processed.optimizedSizeBytes,
                    resolution = processed.resolution,
                    codec = processed.codec,
                    preset = preset
                )

                publishResult.fold(
                    onSuccess = { videoId ->
                        _uploadState.update {
                            it.copy(
                                stage = ProcessingStage.COMPLETED,
                                progressPercent = 100,
                                publishedVideoId = videoId,
                                errorMessage = null
                            )
                        }
                    },
                    onFailure = { error ->
                        _uploadState.update {
                            it.copy(
                                stage = ProcessingStage.FAILED,
                                errorMessage = error.localizedMessage ?: "ভিডিও প্রকাশ করতে সমস্যা হয়েছে।"
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uploadState.update {
                    it.copy(
                        stage = ProcessingStage.FAILED,
                        errorMessage = e.localizedMessage ?: "ভিডিও অপ্টিমাইজ করতে সমস্যা হয়েছে।"
                    )
                }
            }
        }
    }

    fun cancelUpload(processor: VideoProcessor) {
        processor.cancelActive()
        _uploadState.update {
            it.copy(
                stage = ProcessingStage.IDLE,
                progressPercent = 0,
                errorMessage = "প্রসেসিং বাতিল করা হয়েছে।"
            )
        }
    }

    fun resetUploadState() {
        _uploadState.value = UploadUiState()
    }

    fun toggleReaction(videoId: String, type: ReactionType) {
        viewModelScope.launch {
            val result = repository.toggleReaction(videoId, type)
            result.onFailure { error ->
                _actionMessage.value = error.localizedMessage ?: "রিঅ্যাকশন আপডেট করা যায়নি।"
            }
        }
    }

    fun submitComment(videoId: String, text: String, onSuccess: () -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            _actionMessage.value = "অনুগ্রহ করে কমেন্ট লিখুন।"
            return
        }
        viewModelScope.launch {
            val result = repository.addComment(videoId, clean)
            result.fold(
                onSuccess = { onSuccess() },
                onFailure = { error ->
                    _actionMessage.value = error.localizedMessage ?: "কমেন্ট পাঠানো যায়নি।"
                }
            )
        }
    }

    fun deleteComment(videoId: String, commentId: String) {
        viewModelScope.launch {
            val result = repository.deleteComment(videoId, commentId)
            result.onFailure { error ->
                _actionMessage.value = error.localizedMessage ?: "কমেন্ট মুছা যায়নি।"
            }
        }
    }

    fun deleteVideo(videoId: String, localFile: File?, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = repository.deleteVideo(videoId, localFile)
            result.fold(
                onSuccess = {
                    _actionMessage.value = "ভিডিওটি মুছে ফেলা হয়েছে।"
                    onDeleted()
                },
                onFailure = { error ->
                    _actionMessage.value = error.localizedMessage ?: "ভিডিওটি মুছা যায়নি।"
                }
            )
        }
    }

    private companion object {
        const val TAG = "VideoHubVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
