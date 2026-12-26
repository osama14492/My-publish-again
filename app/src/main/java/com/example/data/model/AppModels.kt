package com.example.data.model

import android.net.Uri
import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SocialPlatform(val labelAr: String, val labelEn: String) {
    FACEBOOK("فيسبوك", "Facebook"),
    INSTAGRAM("إنستغرام", "Instagram"),
    TIKTOK("تيك توك", "TikTok"),
    YOUTUBE("يوتيوب", "YouTube"),
}

enum class AiModelOption(
    val modelId: String,
    val displayNameAr: String,
    val subtitleAr: String
) {
    GEMINI_4_HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayNameAr = "Gemini 4 Hydrogen (الافتراضي)",
        subtitleAr = "الأفضل للتوازن بين السرعة وجودة الكتابة وتحليل الوسائط"
    ),
    GEMINI_3_8_FLASH(
        modelId = "gemini-3.8-flash",
        displayNameAr = "Gemini 3.8 Flash",
        subtitleAr = "بديل قوي للتحليل المتعدد الوسائط والصياغة التسويقية"
    ),
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayNameAr = "Gemini 3.5 Flash-Lite (فائق السرعة)",
        subtitleAr = "الأسرع للمهام الخفيفة وإعادة الصياغة الفورية"
    );

    companion object {
        fun fromId(id: String): AiModelOption =
            entries.firstOrNull { it.modelId == id } ?: GEMINI_4_HYDROGEN
    }
}

// Firestore cloud model for /users/{userId}/projects/{projectId}
@Keep
@IgnoreExtraProperties
data class ProjectEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val tiktokUrl: String = "",
    val youtubeUrl: String = "",
    val websiteUrl: String = "",
    val tone: String = "ودي وإبداعي بالعامية المصرية",
    val defaultHashtags: String = "",
    val githubRepoUrl: String = "",
    val brandProfile: String = "",
    val lastSyncedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun urlFor(platform: SocialPlatform): String = when (platform) {
        SocialPlatform.FACEBOOK -> facebookUrl
        SocialPlatform.INSTAGRAM -> instagramUrl
        SocialPlatform.TIKTOK -> tiktokUrl
        SocialPlatform.YOUTUBE -> youtubeUrl
    }.ifBlank { websiteUrl }

    val createdAtMs: Long get() = createdAt?.toDate()?.time ?: 0L
}

// Firestore cloud model for /users/{userId}/posts/{postId}
@Keep
@IgnoreExtraProperties
data class PostArchiveEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val projectName: String = "",
    val ideaText: String = "",
    val mediaUriString: String = "",
    val mediaName: String = "",
    val mediaMimeType: String = "",
    val mediaSizeBytes: Long = 0L,
    val facebookPost: String = "",
    val instagramPost: String = "",
    val tiktokPost: String = "",
    val youtubeTitle: String = "",
    val youtubeDescription: String = "",
    val modelUsed: String = "",
    val voiceNoteAttached: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val createdAtMs: Long get() = createdAt?.toDate()?.time ?: 0L
}

// Legacy Room table models preserved intact so existing local records are never lost
@Entity(tableName = "projects")
data class LocalProjectRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val facebookUrl: String = "",
    val instagramUrl: String = "",
    val tiktokUrl: String = "",
    val youtubeUrl: String = "",
    val websiteUrl: String = "",
    val tone: String = "ودي وإبداعي بالعامية المصرية",
    val defaultHashtags: String = "",
    val githubRepoUrl: String = "",
    val brandProfile: String = "",
    val lastSyncedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "post_archive")
data class LocalPostArchiveRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: Long = 0L,
    val projectName: String = "",
    val ideaText: String = "",
    val mediaUriString: String = "",
    val mediaName: String = "",
    val mediaMimeType: String = "",
    val mediaSizeBytes: Long = 0L,
    val facebookPost: String = "",
    val instagramPost: String = "",
    val tiktokPost: String = "",
    val youtubeTitle: String = "",
    val youtubeDescription: String = "",
    val modelUsed: String = "",
    val hasVoiceNote: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class MediaSelection(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long = 0L
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)
}

data class VoiceNote(
    val filePath: String,
    val durationMs: Long
)

data class GeneratedPosts(
    val facebook: String,
    val instagram: String,
    val tiktok: String,
    val youtubeTitle: String,
    val youtubeDescription: String
)

data class GitHubRepoCoordinates(
    val owner: String,
    val repo: String
)

data class GitHubRepoContext(
    val fullName: String,
    val description: String,
    val language: String,
    val topics: List<String>,
    val homepage: String,
    val stars: Int,
    val readmeContent: String
)

data class GitHubCommitSummary(
    val sha: String,
    val message: String,
    val author: String,
    val date: String
)
