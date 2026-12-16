package com.example.data

import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class VideoCategory(val key: String, val labelResId: Int) {
    ALL("all", R.string.cat_all),
    VLOG("vlog", R.string.cat_vlog),
    EDUCATION("education", R.string.cat_education),
    ENTERTAINMENT("entertainment", R.string.cat_entertainment),
    TECH("tech", R.string.cat_tech),
    MUSIC("music", R.string.cat_music),
    GAMING("gaming", R.string.cat_gaming),
    SHORTS("shorts", R.string.cat_shorts),
    OTHER("other", R.string.cat_other);

    companion object {
        fun uploadableCategories(): List<VideoCategory> =
            entries.filter { it != ALL }

        fun fromKey(raw: String?): VideoCategory =
            entries.firstOrNull { it.key == raw } ?: OTHER
    }
}

enum class OptimizationPreset(
    val key: String,
    val titleBn: String,
    val subtitleBn: String,
    val targetHeight: Int
) {
    HD_720(
        key = "720p",
        titleBn = "৭২০পি স্ট্যান্ডার্ড",
        subtitleBn = "দ্রুত প্রসেসিং ও ভারসাম্যপূর্ণ মান",
        targetHeight = 720
    ),
    FHD_1080(
        key = "1080p",
        titleBn = "১০৮০পি ফুল এইচডি",
        subtitleBn = "সর্বোচ্চ ভিডিও গুণমান",
        targetHeight = 1080
    ),
    DATA_SAVER_480(
        key = "480p",
        titleBn = "৪৮০পি ডেটা-সেভার",
        subtitleBn = "সর্বোচ্চ কম্প্রেশন ও কম ফাইল সাইজ",
        targetHeight = 480
    )
}

enum class ReactionType(val key: String) {
    LIKE("like"),
    DISLIKE("dislike"),
    NONE("");

    companion object {
        fun fromKey(raw: String?): ReactionType = when (raw) {
            "like" -> LIKE
            "dislike" -> DISLIKE
            else -> NONE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class VideoItem(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = VideoCategory.OTHER.key,
    val visibility: String = "public",
    val localFileName: String = "",
    val thumbnailBase64: String = "",
    val durationMs: Long = 0L,
    val originalSizeBytes: Long = 0L,
    val optimizedSizeBytes: Long = 0L,
    val resolution: String = "",
    val codec: String = "H.264 / AAC",
    val optimizationPreset: String = OptimizationPreset.HD_720.key,
    val likeCount: Long = 0L,
    val dislikeCount: Long = 0L,
    val commentCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val savingsPercent: Int
        get() {
            if (originalSizeBytes <= 0L || optimizedSizeBytes <= 0L) return 0
            if (optimizedSizeBytes >= originalSizeBytes) return 0
            return (((originalSizeBytes - optimizedSizeBytes).toDouble() / originalSizeBytes) * 100.0)
                .toInt()
                .coerceIn(0, 99)
        }
}

@Keep
@IgnoreExtraProperties
data class VideoComment(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val text: String = "",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
