package com.example.data

import android.content.Context
import com.example.R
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
import java.io.File

class VideoRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("ভিডিও কার্যক্রম চালাতে Google সাইন ইন প্রয়োজন।")
    }

    private fun requireUserName(): String {
        val user = auth.currentUser
        val name = user?.displayName?.trim()
        return if (!name.isNullOrBlank()) {
            name.take(80)
        } else {
            user?.email?.substringBefore('@')?.take(80)?.ifBlank { "ব্যবহারকারী" } ?: "ব্যবহারকারী"
        }
    }

    fun observePublicVideos(): Flow<List<VideoItem>> = flow {
        val uid = requireUserId()
        val path = "videos"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVideo(videoId: String): Flow<VideoItem?> = flow {
        val uid = requireUserId()
        val path = "videos/$videoId"
        emitAll(
            db.collection("videos").document(videoId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            VideoItem::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserReaction(videoId: String, userId: String): Flow<ReactionType> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed." }
        val path = "videos/$videoId/reactions/$userId"
        emitAll(
            db.collection("videos").document(videoId)
                .collection("reactions").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        ReactionType.fromKey(snapshot.getString("type"))
                    } else {
                        ReactionType.NONE
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeComments(videoId: String): Flow<List<VideoComment>> = flow {
        val uid = requireUserId()
        val path = "videos/$videoId/comments"
        emitAll(
            db.collection("videos").document(videoId)
                .collection("comments")
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoComment::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun publishVideo(
        title: String,
        description: String,
        category: VideoCategory,
        localFileName: String,
        thumbnailBase64: String,
        durationMs: Long,
        originalSizeBytes: Long,
        optimizedSizeBytes: Long,
        resolution: String,
        codec: String,
        preset: OptimizationPreset
    ): Result<String> {
        var docPath = "videos"
        return try {
            val uid = requireUserId()
            val authorName = requireUserName()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "ভিডিওর শিরোনাম খালি রাখা যাবে না।" }
            val cleanDescription = description.trim().take(1000).takeIf { it.isNotEmpty() }
            val cleanThumb = thumbnailBase64.takeIf { it.isNotEmpty() && it.length <= 120000 }
            require(localFileName.isNotBlank()) { "অপ্টিমাইজড ভিডিও ফাইল পাওয়া যায়নি।" }

            val docRef = db.collection("videos").document()
            docPath = docRef.path

            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName,
                "title" to cleanTitle,
                "description" to cleanDescription,
                "category" to category.key,
                "visibility" to "public",
                "localFileName" to localFileName.take(200),
                "thumbnailBase64" to cleanThumb,
                "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
                "originalSizeBytes" to originalSizeBytes.coerceAtLeast(0L),
                "optimizedSizeBytes" to optimizedSizeBytes.coerceAtLeast(0L),
                "resolution" to resolution.ifBlank { "Auto" }.take(40),
                "codec" to codec.ifBlank { "H.264 / AAC" }.take(60),
                "optimizationPreset" to preset.key.take(30),
                "likeCount" to 0L,
                "dislikeCount" to 0L,
                "commentCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(videoId: String, targetType: ReactionType): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            require(targetType == ReactionType.LIKE || targetType == ReactionType.DISLIKE)
            require(videoId.isNotBlank())
            val uid = requireUserId()
            val videoRef = db.collection("videos").document(videoId)
            val reactionRef = videoRef.collection("reactions").document(uid)

            db.runTransaction { transaction ->
                val videoSnap = transaction.get(videoRef)
                if (!videoSnap.exists()) {
                    throw IllegalStateException("ভিডিওটি পাওয়া যায়নি।")
                }
                val currentLikes = (videoSnap.getLong("likeCount") ?: 0L).coerceAtLeast(0L)
                val currentDislikes = (videoSnap.getLong("dislikeCount") ?: 0L).coerceAtLeast(0L)

                val reactionSnap = transaction.get(reactionRef)
                val currentType = if (reactionSnap.exists()) {
                    ReactionType.fromKey(reactionSnap.getString("type"))
                } else {
                    ReactionType.NONE
                }

                var newLikes = currentLikes
                var newDislikes = currentDislikes

                when (currentType) {
                    targetType -> {
                        // Remove existing reaction
                        transaction.delete(reactionRef)
                        if (targetType == ReactionType.LIKE) {
                            newLikes = (currentLikes - 1L).coerceAtLeast(0L)
                        } else {
                            newDislikes = (currentDislikes - 1L).coerceAtLeast(0L)
                        }
                    }

                    ReactionType.NONE -> {
                        // Create new reaction
                        transaction.set(
                            reactionRef,
                            mapOf(
                                "userId" to uid,
                                "type" to targetType.key,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (targetType == ReactionType.LIKE) {
                            newLikes = currentLikes + 1L
                        } else {
                            newDislikes = currentDislikes + 1L
                        }
                    }

                    else -> {
                        // Switch reaction between LIKE and DISLIKE
                        transaction.update(
                            reactionRef,
                            mapOf(
                                "type" to targetType.key,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (targetType == ReactionType.LIKE) {
                            newLikes = currentLikes + 1L
                            newDislikes = (currentDislikes - 1L).coerceAtLeast(0L)
                        } else {
                            newDislikes = currentDislikes + 1L
                            newLikes = (currentLikes - 1L).coerceAtLeast(0L)
                        }
                    }
                }

                transaction.update(
                    videoRef,
                    mapOf(
                        "likeCount" to newLikes,
                        "dislikeCount" to newDislikes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addComment(videoId: String, rawText: String): Result<Unit> {
        val docPath = "videos/$videoId/comments"
        return try {
            val uid = requireUserId()
            val authorName = requireUserName()
            val cleanText = rawText.trim().take(500)
            require(videoId.isNotBlank())
            require(cleanText.isNotEmpty()) { "কমেন্ট খালি রাখা যাবে না।" }

            val videoRef = db.collection("videos").document(videoId)
            val commentRef = videoRef.collection("comments").document()

            db.runTransaction { transaction ->
                val videoSnap = transaction.get(videoRef)
                if (!videoSnap.exists()) {
                    throw IllegalStateException("ভিডিওটি পাওয়া যায়নি।")
                }
                val currentCount = (videoSnap.getLong("commentCount") ?: 0L).coerceAtLeast(0L)

                transaction.set(
                    commentRef,
                    mapOf(
                        "videoId" to videoId,
                        "authorId" to uid,
                        "authorName" to authorName,
                        "text" to cleanText,
                        "visibility" to "public",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    videoRef,
                    mapOf(
                        "commentCount" to currentCount + 1L,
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

    suspend fun deleteComment(videoId: String, commentId: String): Result<Unit> {
        val docPath = "videos/$videoId/comments/$commentId"
        return try {
            requireUserId()
            require(videoId.isNotBlank() && commentId.isNotBlank())

            val videoRef = db.collection("videos").document(videoId)
            val commentRef = videoRef.collection("comments").document(commentId)

            db.runTransaction { transaction ->
                val videoSnap = transaction.get(videoRef)
                val commentSnap = transaction.get(commentRef)
                if (!commentSnap.exists()) return@runTransaction

                transaction.delete(commentRef)
                if (videoSnap.exists()) {
                    val currentCount = (videoSnap.getLong("commentCount") ?: 0L).coerceAtLeast(0L)
                    transaction.update(
                        videoRef,
                        mapOf(
                            "commentCount" to (currentCount - 1L).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(videoId: String, localFile: File?): Result<Unit> {
        val docPath = "videos/$videoId"
        return try {
            requireUserId()
            require(videoId.isNotBlank())
            db.collection("videos").document(videoId).delete().await()
            if (localFile != null && localFile.exists()) {
                localFile.delete()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
