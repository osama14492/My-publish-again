package com.example.services

import android.content.Context
import android.net.Uri
import com.example.data.local.SettingsRepository
import com.example.data.model.PostArchiveEntity
import com.example.data.model.ProjectEntity
import com.example.data.remote.FirestoreStudioRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val projectsCount: Int,
    val postsCount: Int
)

class BackupManager(
    private val context: Context,
    private val firestoreRepo: FirestoreStudioRepository,
    private val settingsRepository: SettingsRepository
) {

    suspend fun exportToUri(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val projects = firestoreRepo.getAllProjectsOnce().getOrThrow()
        val posts = firestoreRepo.getAllPostsOnce().getOrThrow()
        val settings = settingsRepository.getSettings()

        val root = JSONObject().apply {
            put("app", "MyPublishAgain")
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("selectedModelId", settings.selectedModelId)

            val projectsJson = JSONArray()
            projects.forEach { p ->
                projectsJson.put(JSONObject().apply {
                    put("name", p.name)
                    put("facebookUrl", p.facebookUrl)
                    put("instagramUrl", p.instagramUrl)
                    put("tiktokUrl", p.tiktokUrl)
                    put("youtubeUrl", p.youtubeUrl)
                    put("websiteUrl", p.websiteUrl)
                    put("tone", p.tone)
                    put("defaultHashtags", p.defaultHashtags)
                    put("githubRepoUrl", p.githubRepoUrl)
                    put("brandProfile", p.brandProfile)
                    put("lastSyncedAtMs", p.lastSyncedAtMs)
                })
            }
            put("projects", projectsJson)

            val postsJson = JSONArray()
            posts.forEach { post ->
                postsJson.put(JSONObject().apply {
                    put("projectName", post.projectName)
                    put("ideaText", post.ideaText)
                    put("mediaName", post.mediaName)
                    put("mediaMimeType", post.mediaMimeType)
                    put("mediaSizeBytes", post.mediaSizeBytes)
                    put("facebookPost", post.facebookPost)
                    put("instagramPost", post.instagramPost)
                    put("tiktokPost", post.tiktokPost)
                    put("youtubeTitle", post.youtubeTitle)
                    put("youtubeDescription", post.youtubeDescription)
                    put("modelUsed", post.modelUsed)
                    put("voiceNoteAttached", post.voiceNoteAttached)
                })
            }
            put("archive", postsJson)
        }

        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(root.toString(2).toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("تعذر الكتابة إلى ملف النسخ الاحتياطي")

        BackupSummary(projectsCount = projects.size, postsCount = posts.size)
    }

    suspend fun importFromUri(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        } ?: throw IllegalStateException("تعذر قراءة ملف النسخ الاحتياطي")

        val root = JSONObject(raw)
        val projectsArray = root.optJSONArray("projects") ?: JSONArray()
        val archiveArray = root.optJSONArray("archive") ?: JSONArray()

        val existingProjects = firestoreRepo.getAllProjectsOnce().getOrDefault(emptyList())
            .associateBy { it.name.trim() }
            .toMutableMap()

        var importedProjects = 0
        for (i in 0 until projectsArray.length()) {
            val obj = projectsArray.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue
            val existing = existingProjects[name]
            val syncedMs = if (obj.has("lastSyncedAtMs")) {
                obj.optLong("lastSyncedAtMs", 0L)
            } else {
                obj.optLong("lastSyncedAt", 0L)
            }
            val model = ProjectEntity(
                id = existing?.id.orEmpty(),
                name = name,
                facebookUrl = obj.optString("facebookUrl"),
                instagramUrl = obj.optString("instagramUrl"),
                tiktokUrl = obj.optString("tiktokUrl"),
                youtubeUrl = obj.optString("youtubeUrl"),
                websiteUrl = obj.optString("websiteUrl"),
                tone = obj.optString("tone", "ودي وإبداعي بالعامية المصرية"),
                defaultHashtags = obj.optString("defaultHashtags"),
                githubRepoUrl = obj.optString("githubRepoUrl"),
                brandProfile = obj.optString("brandProfile"),
                lastSyncedAtMs = syncedMs
            )
            if (existing != null) {
                firestoreRepo.updateProject(model).getOrThrow()
                existingProjects[name] = model
            } else {
                val createdId = firestoreRepo.createProject(model).getOrThrow()
                existingProjects[name] = model.copy(id = createdId)
            }
            importedProjects++
        }

        var importedPosts = 0
        for (i in 0 until archiveArray.length()) {
            val obj = archiveArray.optJSONObject(i) ?: continue
            val projectName = obj.optString("projectName")
            val voiceAttached = if (obj.has("voiceNoteAttached")) {
                obj.optBoolean("voiceNoteAttached", false)
            } else {
                obj.optBoolean("hasVoiceNote", false)
            }
            val entity = PostArchiveEntity(
                projectId = existingProjects[projectName.trim()]?.id.orEmpty(),
                projectName = projectName,
                ideaText = obj.optString("ideaText"),
                mediaName = obj.optString("mediaName"),
                mediaMimeType = obj.optString("mediaMimeType"),
                mediaSizeBytes = obj.optLong("mediaSizeBytes", 0L),
                facebookPost = obj.optString("facebookPost"),
                instagramPost = obj.optString("instagramPost"),
                tiktokPost = obj.optString("tiktokPost"),
                youtubeTitle = obj.optString("youtubeTitle"),
                youtubeDescription = obj.optString("youtubeDescription"),
                modelUsed = obj.optString("modelUsed"),
                voiceNoteAttached = voiceAttached
            )
            firestoreRepo.createPost(entity).getOrThrow()
            importedPosts++
        }

        val modelId = root.optString("selectedModelId")
        if (modelId.isNotBlank()) {
            settingsRepository.setSelectedModel(modelId)
        }

        BackupSummary(projectsCount = importedProjects, postsCount = importedPosts)
    }
}
