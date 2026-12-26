package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.PostArchiveEntity
import com.example.data.model.ProjectEntity
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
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

/**
 * Authenticated Firestore repository targeting the provisioned named database ONLY.
 * Strictly mirrors /firestore.rules paths, required keys, optional bounds, and timestamps.
 */
class FirestoreStudioRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("يجب تسجيل الدخول عبر Google للوصول إلى السحابة.")

    private fun projectsRef(uid: String) =
        db.collection("users").document(uid).collection("projects")

    private fun postsRef(uid: String) =
        db.collection("users").document(uid).collection("posts")

    fun observeProjects(): Flow<List<ProjectEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/projects"
        emitAll(
            projectsRef(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ProjectEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAtMs }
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

    fun observePosts(): Flow<List<PostArchiveEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/posts"
        emitAll(
            postsRef(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PostArchiveEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAtMs }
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

    suspend fun getAllProjectsOnce(): Result<List<ProjectEntity>> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            path = "users/$uid/projects"
            val snap = projectsRef(uid).get().await()
            val list = snap.toObjects(
                ProjectEntity::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.createdAtMs }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun getAllPostsOnce(): Result<List<PostArchiveEntity>> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/posts"
        return try {
            val uid = requireUserId()
            path = "users/$uid/posts"
            val snap = postsRef(uid).get().await()
            val list = snap.toObjects(
                PostArchiveEntity::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.createdAtMs }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun createProject(project: ProjectEntity): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val name = project.name.trim().take(120)
            require(name.isNotEmpty()) { "اسم المشروع مطلوب" }
            val tone = project.tone.trim().ifBlank { "ودي وإبداعي بالعامية المصرية" }.take(200)

            val docRef = projectsRef(uid).document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "name" to name,
                "facebookUrl" to project.facebookUrl.trim().take(500),
                "instagramUrl" to project.instagramUrl.trim().take(500),
                "tiktokUrl" to project.tiktokUrl.trim().take(500),
                "youtubeUrl" to project.youtubeUrl.trim().take(500),
                "websiteUrl" to project.websiteUrl.trim().take(500),
                "tone" to tone,
                "defaultHashtags" to project.defaultHashtags.trim().take(500),
                "githubRepoUrl" to project.githubRepoUrl.trim().take(500),
                "brandProfile" to project.brandProfile.trim().take(10000),
                "lastSyncedAtMs" to project.lastSyncedAtMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProject(project: ProjectEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/${project.id}"
        return try {
            val uid = requireUserId()
            require(project.id.isNotBlank()) { "معرف المشروع غير صالح" }
            val name = project.name.trim().take(120)
            require(name.isNotEmpty()) { "اسم المشروع مطلوب" }
            val tone = project.tone.trim().ifBlank { "ودي وإبداعي بالعامية المصرية" }.take(200)

            val docRef = projectsRef(uid).document(project.id)
            docPath = docRef.path

            val updates = mapOf(
                "name" to name,
                "facebookUrl" to project.facebookUrl.trim().take(500),
                "instagramUrl" to project.instagramUrl.trim().take(500),
                "tiktokUrl" to project.tiktokUrl.trim().take(500),
                "youtubeUrl" to project.youtubeUrl.trim().take(500),
                "websiteUrl" to project.websiteUrl.trim().take(500),
                "tone" to tone,
                "defaultHashtags" to project.defaultHashtags.trim().take(500),
                "githubRepoUrl" to project.githubRepoUrl.trim().take(500),
                "brandProfile" to project.brandProfile.trim().take(10000),
                "lastSyncedAtMs" to project.lastSyncedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectBrandProfile(
        projectId: String,
        brandProfile: String,
        websiteUrl: String,
        syncedAtMs: Long
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "معرف المشروع غير صالح" }
            val docRef = projectsRef(uid).document(projectId)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "brandProfile" to brandProfile.trim().take(10000),
                    "websiteUrl" to websiteUrl.trim().take(500),
                    "lastSyncedAtMs" to syncedAtMs.coerceAtLeast(0L),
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

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "معرف المشروع غير صالح" }
            val docRef = projectsRef(uid).document(projectId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createPost(post: PostArchiveEntity): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/posts"
        return try {
            val uid = requireUserId()
            val docRef = postsRef(uid).document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "projectId" to post.projectId.take(128),
                "projectName" to post.projectName.take(120),
                "ideaText" to post.ideaText.take(5000),
                "mediaUriString" to post.mediaUriString.take(1000),
                "mediaName" to post.mediaName.take(300),
                "mediaMimeType" to post.mediaMimeType.take(120),
                "mediaSizeBytes" to post.mediaSizeBytes.coerceAtLeast(0L),
                "facebookPost" to post.facebookPost.take(10000),
                "instagramPost" to post.instagramPost.take(10000),
                "tiktokPost" to post.tiktokPost.take(10000),
                "youtubeTitle" to post.youtubeTitle.take(200),
                "youtubeDescription" to post.youtubeDescription.take(15000),
                "modelUsed" to post.modelUsed.take(100),
                "voiceNoteAttached" to post.voiceNoteAttached,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePost(post: PostArchiveEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/posts/${post.id}"
        return try {
            val uid = requireUserId()
            require(post.id.isNotBlank()) { "معرف المنشور غير صالح" }
            val docRef = postsRef(uid).document(post.id)
            docPath = docRef.path

            val updates = mapOf(
                "facebookPost" to post.facebookPost.take(10000),
                "instagramPost" to post.instagramPost.take(10000),
                "tiktokPost" to post.tiktokPost.take(10000),
                "youtubeTitle" to post.youtubeTitle.take(200),
                "youtubeDescription" to post.youtubeDescription.take(15000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/posts/$postId"
        return try {
            val uid = requireUserId()
            require(postId.isNotBlank()) { "معرف المنشور غير صالح" }
            val docRef = postsRef(uid).document(postId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
