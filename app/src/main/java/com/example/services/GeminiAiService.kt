package com.example.services

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiModelOption
import com.example.data.model.GeneratedPosts
import com.example.data.model.GitHubCommitSummary
import com.example.data.model.GitHubRepoContext
import com.example.data.model.ProjectEntity
import com.example.data.model.SocialPlatform
import com.example.firebase.AppCheckRuntimeState
import com.example.firebase.forceRefreshAppCheckToken
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val postsSchema = Schema.obj(
    properties = mapOf(
        "facebook" to Schema.string(description = "منشور فيسبوك جذاب ومناسب للجمهور العربي مع هاشتاجات"),
        "instagram" to Schema.string(description = "كابشن إنستغرام مختصر وجذاب مع إيموجي وهاشتاجات"),
        "tiktok" to Schema.string(description = "وصف تيك توك سريع وخاطف للانتباه مع هوك قوي وهاشتاجات"),
        "youtube_title" to Schema.string(description = "عنوان فيديو يوتيوب جذاب ومحفز للنقر أقل من 90 حرف"),
        "youtube_description" to Schema.string(description = "وصف فيديو يوتيوب تفصيلي ومنظم مع كلمات مفتاحية وهاشتاجات")
    )
)

/**
 * Gemini AI service powered exclusively by Firebase AI Logic with App Check attestation,
 * explicit thinking levels, streaming structured JSON output, and transient-only failover.
 */
class GeminiAiService {

    private fun thinkingLevelFor(modelId: String): ThinkingLevel =
        if (modelId == AiModelOption.GEMINI_3_5_FLASH_LITE.modelId) {
            ThinkingLevel.MINIMAL
        } else {
            // gemini-4-hydrogen and gemini-3.8-flash reject MINIMAL with HTTP 400.
            ThinkingLevel.LOW
        }

    private fun buildTextModel(modelId: String, maxTokens: Int = 4096): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(modelId)
                }
            }
        )

    private fun buildStructuredPostsModel(modelId: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = postsSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(modelId)
                }
            }
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isAppCheckFailure(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { err ->
            val msg = err.message.orEmpty().lowercase()
            "app check" in msg || "appcheck" in msg || "attestation" in msg
        }

    private fun appCheckErrorMessage(original: Throwable): IllegalStateException {
        val detail = AppCheckRuntimeState.lastTokenError
            ?.takeIf { it.isNotBlank() }
            ?: original.localizedMessage.orEmpty()
        val provider = AppCheckRuntimeState.activeProviderLabel
        return IllegalStateException(
            "تعذر التحقق من رمز App Check (${NativeBridge.ltrIsolate(provider)}). فعّل وضع Debug Token من الإعدادات أو تحقق من إعداد reCAPTCHA.\nالتفاصيل: ${NativeBridge.ltrIsolate(detail)}",
            original
        )
    }

    private suspend fun <T> runWithFallback(
        selectedModelId: String,
        modelFactory: (String) -> GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        val primaryId = selectedModelId.ifBlank { AiModelOption.GEMINI_4_HYDROGEN.modelId }
        val fallbackId = AiModelOption.GEMINI_3_5_FLASH_LITE.modelId

        suspend fun executeWithAppCheckRetry(modelId: String, timeoutMs: Long): T {
            val model = modelFactory(modelId)
            return try {
                withTimeout(timeoutMs) { block(model, modelId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isAppCheckFailure(e)) throw e
                Log.w(TAG, "App Check token rejected on $modelId; forcing token refresh and retrying once", e)
                val refreshed = forceRefreshAppCheckToken()
                if (refreshed.isFailure) {
                    throw appCheckErrorMessage(e)
                }
                try {
                    withTimeout(timeoutMs) { block(modelFactory(modelId), modelId) }
                } catch (retryErr: CancellationException) {
                    throw retryErr
                } catch (retryErr: Exception) {
                    if (isAppCheckFailure(retryErr)) {
                        throw appCheckErrorMessage(retryErr)
                    }
                    throw retryErr
                }
            }
        }

        if (primaryId == fallbackId) {
            return executeWithAppCheckRetry(primaryId, FALLBACK_TIMEOUT_MS)
        }

        try {
            return executeWithAppCheckRetry(primaryId, PRIMARY_TIMEOUT_MS)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryId timed out; falling back to $fallbackId", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $primaryId hit transient failure; falling back to $fallbackId", e)
        }

        return executeWithAppCheckRetry(fallbackId, FALLBACK_TIMEOUT_MS)
    }

    suspend fun generatePlatformPosts(
        selectedModelId: String,
        project: ProjectEntity?,
        ideaText: String,
        mediaBitmaps: List<Bitmap>,
        isVideoFrames: Boolean,
        audioBytes: ByteArray?,
        audioMimeType: String = "audio/mp4"
    ): Pair<GeneratedPosts, String> {
        val promptText = buildString {
            appendLine("أنت خبير تسويق رقمي وصانع محتوى عربي محترف.")
            appendLine("المطلوب: توليد منشورات تسويقية مخصصة لـ 4 منصات تواصل اجتماعي بصيغة JSON مطابقة للمخطط.")
            appendLine()
            if (project != null) {
                appendLine("=== بيانات المشروع ===")
                appendLine("اسم المشروع: ${project.name}")
                appendLine("نبرة المحتوى المطلوبة: ${project.tone}")
                if (project.defaultHashtags.isNotBlank()) {
                    appendLine("الهاشتاجات الافتراضية (ادمجها بذكاء): ${project.defaultHashtags}")
                }
                if (project.websiteUrl.isNotBlank()) {
                    appendLine("الموقع الإلكتروني: ${project.websiteUrl}")
                }
                if (project.brandProfile.isNotBlank()) {
                    appendLine("الملف التسويقي للعلامة التجارية:\n${project.brandProfile}")
                }
                appendLine()
            }
            if (ideaText.isNotBlank()) {
                appendLine("=== فكرة المنشور ===")
                appendLine(ideaText.trim())
                appendLine()
            }
            if (mediaBitmaps.isNotEmpty()) {
                if (isVideoFrames) {
                    appendLine("مرفق ${mediaBitmaps.size} لقطات مفتاحية من الفيديو (من البداية للنهاية). استند إليها لوصف المحتوى البصري بدقة.")
                } else {
                    appendLine("مرفق صورة المنشور. استند إليها لصياغة وصف بصري متناسق.")
                }
            }
            if (audioBytes != null && audioBytes.isNotEmpty()) {
                appendLine("مرفق تسجيل صوتي للفكرة باللهجة العربية/المصرية. استمع له بدقة والتقط كل التفاصيل المهمة.")
            }
            appendLine()
            appendLine("القواعد:")
            appendLine("- facebook: منشور واضح وتفاعلي ينتهي بسؤال أو CTA قوي + هاشتاجات.")
            appendLine("- instagram: كابشن أنيق وسهل القراءة + إيموجي متوازنة + هاشتاجات.")
            appendLine("- tiktok: بداية خاطفة (Hook) سريعة + سطرين قويين + هاشتاجات ترند مناسبة.")
            appendLine("- youtube_title: عنوان قوي ومحفز للنقر (أقل من 90 حرف).")
            appendLine("- youtube_description: وصف كامل ومنظم مع نقاط رئيسية وCTA وهاشتاجات.")
        }

        val inputContent: Content = content {
            mediaBitmaps.forEach { bitmap ->
                image(bitmap)
            }
            if (audioBytes != null && audioBytes.isNotEmpty()) {
                inlineData(audioBytes, audioMimeType)
            }
            text(promptText)
        }

        val (rawJson, usedModel) = runWithFallback(
            selectedModelId = selectedModelId,
            modelFactory = ::buildStructuredPostsModel
        ) { model, modelId ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString() to modelId
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("أعاد النموذج استجابة فارغة. حاول مرة أخرى.")
        }

        val json = JSONObject(rawJson)
        val generated = GeneratedPosts(
            facebook = json.optString("facebook").trim(),
            instagram = json.optString("instagram").trim(),
            tiktok = json.optString("tiktok").trim(),
            youtubeTitle = json.optString("youtube_title").trim(),
            youtubeDescription = json.optString("youtube_description").trim()
        )
        return generated to usedModel
    }

    suspend fun rewritePlatformPost(
        selectedModelId: String,
        platform: SocialPlatform,
        currentText: String,
        instruction: String,
        project: ProjectEntity?
    ): String {
        val prompt = buildString {
            appendLine("أعد صياغة هذا المنشور لمنصة ${platform.labelAr} (${platform.labelEn}) بالعربية الطبيعية.")
            if (project != null) {
                appendLine("المشروع: ${project.name} | النبرة: ${project.tone}")
            }
            if (instruction.isNotBlank()) {
                appendLine("التوجيه المطلوب: $instruction")
            } else {
                appendLine("اجعله أكثر جاذبية ووضوحًا وتفاعلاً مع الجمهور مع الحفاظ على الفكرة الأساسية.")
            }
            appendLine("أعد النص النهائي فقط بدون مقدمات أو علامات اقتباس أو شرح.")
            appendLine()
            appendLine("النص الحالي:")
            appendLine(currentText)
        }

        return runWithFallback(
            selectedModelId = selectedModelId,
            modelFactory = { id -> buildTextModel(id, maxTokens = 2048) }
        ) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            val result = buffer.toString().trim()
            if (result.isBlank()) throw IllegalStateException("لم يتم إرجاع نص جديد.")
            result
        }
    }

    suspend fun analyzeRepoBrandProfile(
        selectedModelId: String,
        project: ProjectEntity,
        repoContext: GitHubRepoContext
    ): String {
        val prompt = buildString {
            appendLine("أنت خبير استراتيجي للعلامات التجارية والتسويق الرقمي.")
            appendLine("حلّل بيانات مستودع GitHub التالية وأنشئ ملفًا تسويقيًا (Brand Profile) موجزًا وعمليًا باللغة العربية يُستخدم لاحقًا لتوليد منشورات منصات التواصل الاجتماعي.")
            appendLine("اكتب في نقاط قصيرة واضحة: (1) وصف المنتج، (2) الجمهور المستهدف، (3) المزايا التنافسية، (4) رسائل التسويق الأساسية، (5) نبرة الصوت المقترحة.")
            appendLine()
            appendLine("اسم المشروع: ${project.name}")
            appendLine("المستودع: ${repoContext.fullName}")
            if (repoContext.description.isNotBlank()) appendLine("الوصف: ${repoContext.description}")
            if (repoContext.language.isNotBlank()) appendLine("اللغة الأساسية: ${repoContext.language}")
            if (repoContext.topics.isNotEmpty()) appendLine("الوسوم: ${repoContext.topics.joinToString(", ")}")
            if (repoContext.homepage.isNotBlank()) appendLine("الموقع: ${repoContext.homepage}")
            if (repoContext.readmeContent.isNotBlank()) {
                appendLine("\n=== مقتطف README.md ===")
                appendLine(repoContext.readmeContent.take(6000))
            }
        }

        return runWithFallback(
            selectedModelId = selectedModelId,
            modelFactory = { id -> buildTextModel(id, maxTokens = 2048) }
        ) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            val result = buffer.toString().trim()
            if (result.isBlank()) throw IllegalStateException("تعذر توليد الملف التسويقي.")
            result
        }
    }

    suspend fun suggestIdeaFromCommits(
        selectedModelId: String,
        project: ProjectEntity,
        commits: List<GitHubCommitSummary>
    ): String {
        val commitsText = commits.joinToString("\n") { c ->
            "- [${c.date}] (${c.sha}) ${c.message}"
        }
        val prompt = buildString {
            appendLine("أنت مدير محتوى لمنتج تقني اسمه: ${project.name}.")
            appendLine("هذه آخر تحديثات (Commits) من GitHub:")
            appendLine(commitsText)
            appendLine()
            appendLine("حوّل أهم هذه التحديثات إلى فكرة بوست جذابة وواضحة للمستخدم العادي (بدون مصطلحات برمجية معقدة) باللغة العربية لتُستخدم فورًا في توليد منشورات منصات التواصل.")
            appendLine("أعد الفكرة مباشرة في 3 إلى 5 سطور فقط.")
        }

        return runWithFallback(
            selectedModelId = selectedModelId,
            modelFactory = { id -> buildTextModel(id, maxTokens = 1024) }
        ) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            val result = buffer.toString().trim()
            if (result.isBlank()) throw IllegalStateException("تعذر استخلاص فكرة من التحديثات.")
            result
        }
    }
}
