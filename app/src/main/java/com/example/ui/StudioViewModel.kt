package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.model.MediaSelection
import com.example.data.model.PostArchiveEntity
import com.example.data.model.ProjectEntity
import com.example.data.model.SocialPlatform
import com.example.data.model.VoiceNote
import com.example.data.remote.FirestoreStudioRepository
import com.example.services.BackupManager
import com.example.services.GeminiAiService
import com.example.services.GitHubService
import com.example.services.NativeBridge
import com.example.services.VoiceRecorderManager
import com.example.firebase.AppCheckRuntimeState
import com.example.firebase.forceRefreshAppCheckToken
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "StudioViewModel"

enum class AppTab(val labelAr: String) {
    CREATE("الإنشاء"),
    PUBLISH("النشر"),
    PROJECTS("المشاريع"),
    ARCHIVE("الأرشيف"),
}

sealed interface StudioEvent {
    data class Toast(val message: String, val isError: Boolean = false) : StudioEvent
}

class StudioViewModel(
    private val appContext: Context,
    val currentUserId: String,
    private val firestoreRepo: FirestoreStudioRepository,
    private val settingsRepo: SettingsRepository,
    private val legacyDatabase: AppDatabase
) : ViewModel() {

    private val gitHubService = GitHubService()
    private val aiService = GeminiAiService()
    private val backupManager = BackupManager(appContext, firestoreRepo, settingsRepo)
    val voiceRecorder = VoiceRecorderManager(appContext)

    private val _events = MutableSharedFlow<StudioEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<StudioEvent> = _events.asSharedFlow()

    val projects: StateFlow<List<ProjectEntity>> = firestoreRepo.observeProjects()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.e(TAG, "Projects stream error", fsError ?: error)
            emitToast("تعذر مزامنة المشاريع: ${(fsError ?: error).localizedMessage.orEmpty()}", isError = true)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val archivePosts: StateFlow<List<PostArchiveEntity>> = firestoreRepo.observePosts()
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.e(TAG, "Posts stream error", fsError ?: error)
            emitToast("تعذر مزامنة الأرشيف: ${(fsError ?: error).localizedMessage.orEmpty()}", isError = true)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppSettings())

    private val _currentTab = MutableStateFlow(AppTab.CREATE)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    // Create Studio state
    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _ideaText = MutableStateFlow("")
    val ideaText: StateFlow<String> = _ideaText.asStateFlow()

    private val _selectedMedia = MutableStateFlow<MediaSelection?>(null)
    val selectedMedia: StateFlow<MediaSelection?> = _selectedMedia.asStateFlow()

    private val _videoKeyframes = MutableStateFlow<List<Bitmap>>(emptyList())
    val videoKeyframes: StateFlow<List<Bitmap>> = _videoKeyframes.asStateFlow()

    private val _isExtractingFrames = MutableStateFlow(false)
    val isExtractingFrames: StateFlow<Boolean> = _isExtractingFrames.asStateFlow()

    private val _voiceNote = MutableStateFlow<VoiceNote?>(null)
    val voiceNote: StateFlow<VoiceNote?> = _voiceNote.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _isFetchingCommits = MutableStateFlow(false)
    val isFetchingCommits: StateFlow<Boolean> = _isFetchingCommits.asStateFlow()

    private val _createError = MutableStateFlow<String?>(null)
    val createError: StateFlow<String?> = _createError.asStateFlow()

    // Publish Hub state
    private val _activePost = MutableStateFlow<PostArchiveEntity?>(null)
    val activePost: StateFlow<PostArchiveEntity?> = _activePost.asStateFlow()

    private val _selectedPlatform = MutableStateFlow(SocialPlatform.FACEBOOK)
    val selectedPlatform: StateFlow<SocialPlatform> = _selectedPlatform.asStateFlow()

    private val _isRewriting = MutableStateFlow(false)
    val isRewriting: StateFlow<Boolean> = _isRewriting.asStateFlow()

    // Projects state
    private val _syncingProjectId = MutableStateFlow<String?>(null)
    val syncingProjectId: StateFlow<String?> = _syncingProjectId.asStateFlow()

    // Diagnostics state
    private val _isCheckingAppCheck = MutableStateFlow(false)
    val isCheckingAppCheck: StateFlow<Boolean> = _isCheckingAppCheck.asStateFlow()

    private val _appCheckStatusMessage = MutableStateFlow<String?>(null)
    val appCheckStatusMessage: StateFlow<String?> = _appCheckStatusMessage.asStateFlow()

    private var postUpdateJob: Job? = null

    init {
        viewModelScope.launch {
            val savedSettings = settingsRepo.getSettings()
            if (savedSettings.lastProjectId.isNotBlank()) {
                _selectedProjectId.value = savedSettings.lastProjectId
            }
        }
        viewModelScope.launch {
            projects.collect { list ->
                val current = _selectedProjectId.value
                if (!current.isNullOrBlank() && list.none { it.id == current }) {
                    _selectedProjectId.value = list.firstOrNull()?.id
                } else if (current.isNullOrBlank() && list.isNotEmpty()) {
                    _selectedProjectId.value = list.first().id
                }
            }
        }
        // Non-destructive local Room -> Firestore migration check on first empty cloud load
        viewModelScope.launch {
            migrateLegacyLocalDataIfNeeded()
        }
    }

    private suspend fun migrateLegacyLocalDataIfNeeded() {
        try {
            val remoteProjects = firestoreRepo.getAllProjectsOnce().getOrNull() ?: return
            val remotePosts = firestoreRepo.getAllPostsOnce().getOrNull() ?: return
            if (remoteProjects.isNotEmpty() || remotePosts.isNotEmpty()) return

            val localProjects = legacyDatabase.legacyProjectDao().getAll()
            val localPosts = legacyDatabase.legacyPostDao().getAll()
            if (localProjects.isEmpty() && localPosts.isEmpty()) return

            val nameToNewId = mutableMapOf<String, String>()
            localProjects.forEach { lp ->
                val res = firestoreRepo.createProject(
                    ProjectEntity(
                        name = lp.name,
                        facebookUrl = lp.facebookUrl,
                        instagramUrl = lp.instagramUrl,
                        tiktokUrl = lp.tiktokUrl,
                        youtubeUrl = lp.youtubeUrl,
                        websiteUrl = lp.websiteUrl,
                        tone = lp.tone,
                        defaultHashtags = lp.defaultHashtags,
                        githubRepoUrl = lp.githubRepoUrl,
                        brandProfile = lp.brandProfile,
                        lastSyncedAtMs = lp.lastSyncedAt
                    )
                )
                res.getOrNull()?.let { newId -> nameToNewId[lp.name] = newId }
            }
            localPosts.forEach { post ->
                firestoreRepo.createPost(
                    PostArchiveEntity(
                        projectId = nameToNewId[post.projectName].orEmpty(),
                        projectName = post.projectName,
                        ideaText = post.ideaText,
                        mediaUriString = post.mediaUriString,
                        mediaName = post.mediaName,
                        mediaMimeType = post.mediaMimeType,
                        mediaSizeBytes = post.mediaSizeBytes,
                        facebookPost = post.facebookPost,
                        instagramPost = post.instagramPost,
                        tiktokPost = post.tiktokPost,
                        youtubeTitle = post.youtubeTitle,
                        youtubeDescription = post.youtubeDescription,
                        modelUsed = post.modelUsed,
                        voiceNoteAttached = post.hasVoiceNote
                    )
                )
            }
            emitToast("تمت مزامنة بياناتك المحلية السابقة مع حساب Google السحابي ✓")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Legacy local migration skipped", e)
        }
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun selectProject(projectId: String?) {
        _selectedProjectId.value = projectId
        viewModelScope.launch {
            settingsRepo.setLastProjectId(projectId.orEmpty())
        }
    }

    fun updateIdeaText(value: String) {
        _ideaText.value = value
        if (_createError.value != null) _createError.value = null
    }

    fun clearCreateError() {
        _createError.value = null
    }

    fun onMediaPicked(uri: Uri) {
        viewModelScope.launch {
            NativeBridge.tryPersistReadPermission(appContext, uri)
            clearKeyframes()
            _createError.value = null
            val meta = NativeBridge.inspectMedia(appContext, uri)
            _selectedMedia.value = meta

            if (meta.isVideo) {
                _isExtractingFrames.value = true
                try {
                    val frames = NativeBridge.extractVideoKeyframes(appContext, uri, count = 5)
                    _videoKeyframes.value = frames
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Keyframe extraction skipped", e)
                } finally {
                    _isExtractingFrames.value = false
                }
            }
        }
    }

    fun clearMedia() {
        _selectedMedia.value = null
        clearKeyframes()
    }

    private fun clearKeyframes() {
        val old = _videoKeyframes.value
        _videoKeyframes.value = emptyList()
        old.forEach { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun toggleVoiceRecording() {
        if (voiceRecorder.isRecording.value) {
            val recorded = voiceRecorder.stopRecording()
            if (recorded != null) {
                voiceRecorder.deleteVoiceFile(_voiceNote.value)
                _voiceNote.value = recorded
                emitToast("تم حفظ التسجيل الصوتي (${NativeBridge.formatDuration(recorded.durationMs)})")
            } else {
                emitToast("التسجيل قصير جدًا أو تعذر حفظه", isError = true)
            }
        } else {
            val result = voiceRecorder.startRecording(viewModelScope)
            result.onFailure {
                emitToast("تعذر بدء التسجيل الصوتي. تحقق من إذن الميكروفون.", isError = true)
            }
        }
    }

    fun discardVoiceNote() {
        voiceRecorder.deleteVoiceFile(_voiceNote.value)
        _voiceNote.value = null
    }

    fun fetchIdeaFromCommits() {
        val project = currentSelectedProject()
        if (project == null) {
            emitToast("اختر مشروعًا مرتبطًا بـ GitHub أولاً", isError = true)
            return
        }
        if (project.githubRepoUrl.isBlank()) {
            emitToast("أضف رابط GitHub لهذا المشروع في تبويب المشاريع", isError = true)
            return
        }

        viewModelScope.launch {
            _isFetchingCommits.value = true
            _createError.value = null
            try {
                val cfg = settingsRepo.getSettings()
                val commits = gitHubService.fetchLatestCommits(
                    rawUrl = project.githubRepoUrl,
                    token = cfg.githubToken,
                    limit = 10
                )
                if (commits.isEmpty()) {
                    emitToast("لا توجد Commits حديثة في هذا المستودع", isError = true)
                    return@launch
                }
                val suggestion = aiService.suggestIdeaFromCommits(
                    selectedModelId = cfg.selectedModelId,
                    project = project,
                    commits = commits
                )
                _ideaText.value = suggestion
                emitToast("تم توليد فكرة من آخر ${commits.size} تحديثات ✓")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Commit idea generation timed out", e)
                _createError.value = "انتهت مهلة الاتصال بالذكاء الاصطناعي. حاول مرة أخرى."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed fetching idea from commits", e)
                val msg = friendlyError(e, "تعذر جلب فكرة من GitHub")
                _createError.value = msg
                emitToast(msg, isError = true)
            } finally {
                _isFetchingCommits.value = false
            }
        }
    }

    fun generatePosts() {
        val media = _selectedMedia.value
        val idea = _ideaText.value.trim()
        val voice = _voiceNote.value
        if (media == null && idea.isBlank() && voice == null) {
            _createError.value = "أضف فكرة نصية، تسجيل صوتي، أو اختر فيديو/صورة أولاً."
            return
        }

        viewModelScope.launch {
            _isGenerating.value = true
            _createError.value = null
            try {
                val cfg = settingsRepo.getSettings()
                val project = currentSelectedProject()

                val bitmaps = mutableListOf<Bitmap>()
                var isVideoFrames = false
                if (media != null) {
                    if (media.isVideo) {
                        isVideoFrames = true
                        val cached = _videoKeyframes.value.filter { !it.isRecycled }
                        if (cached.isNotEmpty()) {
                            bitmaps.addAll(cached)
                        } else {
                            bitmaps.addAll(
                                NativeBridge.extractVideoKeyframes(appContext, media.uri, count = 5)
                            )
                        }
                    } else if (media.isImage && media.sizeBytes <= 20L * 1024L * 1024L) {
                        NativeBridge.loadScaledImageBitmap(appContext, media.uri)?.let {
                            bitmaps.add(it)
                        }
                    }
                }

                val audioBytes = voice?.let { voiceRecorder.readAudioBytes(it) }

                val (generated, usedModel) = aiService.generatePlatformPosts(
                    selectedModelId = cfg.selectedModelId,
                    project = project,
                    ideaText = idea,
                    mediaBitmaps = bitmaps,
                    isVideoFrames = isVideoFrames,
                    audioBytes = audioBytes
                )

                val entity = PostArchiveEntity(
                    userId = currentUserId,
                    projectId = project?.id.orEmpty(),
                    projectName = project?.name.orEmpty(),
                    ideaText = idea,
                    mediaUriString = media?.uri?.toString().orEmpty(),
                    mediaName = media?.name.orEmpty(),
                    mediaMimeType = media?.mimeType.orEmpty(),
                    mediaSizeBytes = media?.sizeBytes ?: 0L,
                    facebookPost = generated.facebook,
                    instagramPost = generated.instagram,
                    tiktokPost = generated.tiktok,
                    youtubeTitle = generated.youtubeTitle,
                    youtubeDescription = generated.youtubeDescription,
                    modelUsed = usedModel,
                    voiceNoteAttached = voice != null
                )

                val saveResult = firestoreRepo.createPost(entity)
                saveResult.onSuccess { newId ->
                    _activePost.value = entity.copy(id = newId)
                    _selectedPlatform.value = SocialPlatform.FACEBOOK
                    _currentTab.value = AppTab.PUBLISH
                    emitToast("تم توليد المنشورات وحفظها في السحابة ✓")
                }.onFailure { err ->
                    _activePost.value = entity
                    _selectedPlatform.value = SocialPlatform.FACEBOOK
                    _currentTab.value = AppTab.PUBLISH
                    emitToast("تم التوليد ولكن تعذر الحفظ السحابي: ${err.localizedMessage.orEmpty()}", isError = true)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Post generation timed out", e)
                val msg = "انتهت مهلة توليد المنشورات. تحقق من الاتصال وحاول مجددًا."
                _createError.value = msg
                emitToast(msg, isError = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Post generation failed", e)
                val msg = friendlyError(e, "فشل توليد المنشورات")
                _createError.value = msg
                emitToast(msg, isError = true)
            } finally {
                _isGenerating.value = false
            }
        }
    }

    // Publish Hub actions
    fun selectPlatform(platform: SocialPlatform) {
        _selectedPlatform.value = platform
    }

    fun reopenPost(post: PostArchiveEntity) {
        _activePost.value = post
        _selectedPlatform.value = SocialPlatform.FACEBOOK
        _currentTab.value = AppTab.PUBLISH
    }

    fun updateActivePostText(
        platform: SocialPlatform,
        newText: String,
        isYouTubeTitle: Boolean = false
    ) {
        val current = _activePost.value ?: return
        val updated = when (platform) {
            SocialPlatform.FACEBOOK -> current.copy(facebookPost = newText)
            SocialPlatform.INSTAGRAM -> current.copy(instagramPost = newText)
            SocialPlatform.TIKTOK -> current.copy(tiktokPost = newText)
            SocialPlatform.YOUTUBE -> if (isYouTubeTitle) {
                current.copy(youtubeTitle = newText)
            } else {
                current.copy(youtubeDescription = newText)
            }
        }
        _activePost.value = updated
        if (updated.id.isNotBlank()) {
            postUpdateJob?.cancel()
            postUpdateJob = viewModelScope.launch {
                delay(600L)
                firestoreRepo.updatePost(updated)
            }
        }
    }

    fun rewriteCurrentPlatform(instruction: String) {
        val current = _activePost.value ?: return
        val platform = _selectedPlatform.value
        val existingText = when (platform) {
            SocialPlatform.FACEBOOK -> current.facebookPost
            SocialPlatform.INSTAGRAM -> current.instagramPost
            SocialPlatform.TIKTOK -> current.tiktokPost
            SocialPlatform.YOUTUBE -> current.youtubeDescription
        }
        if (existingText.isBlank()) {
            emitToast("لا يوجد نص لإعادة صياغته", isError = true)
            return
        }

        viewModelScope.launch {
            _isRewriting.value = true
            try {
                val cfg = settingsRepo.getSettings()
                val project = projects.value.firstOrNull { it.id == current.projectId }
                val rewritten = aiService.rewritePlatformPost(
                    selectedModelId = cfg.selectedModelId,
                    platform = platform,
                    currentText = existingText,
                    instruction = instruction,
                    project = project
                )
                updateActivePostText(platform, rewritten, isYouTubeTitle = false)
                emitToast("تمت إعادة الصياغة وحفظها سحابيًا ✓")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Rewrite timed out", e)
                emitToast("انتهت مهلة إعادة الصياغة. حاول مجددًا.", isError = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Rewrite failed", e)
                emitToast(friendlyError(e, "تعذر إعادة الصياغة"), isError = true)
            } finally {
                _isRewriting.value = false
            }
        }
    }

    fun deleteArchivePost(id: String) {
        if (id.isBlank()) return
        viewModelScope.launch {
            firestoreRepo.deletePost(id)
                .onSuccess {
                    if (_activePost.value?.id == id) {
                        _activePost.value = null
                    }
                    emitToast("تم حذف المنشور من الأرشيف")
                }
                .onFailure { err ->
                    emitToast("تعذر حذف المنشور: ${err.localizedMessage.orEmpty()}", isError = true)
                }
        }
    }

    // Projects CRUD & GitHub Sync
    fun saveProject(project: ProjectEntity) {
        viewModelScope.launch {
            if (project.id.isBlank()) {
                firestoreRepo.createProject(project)
                    .onSuccess { newId ->
                        if (_selectedProjectId.value.isNullOrBlank()) {
                            selectProject(newId)
                        }
                        emitToast("تمت إضافة المشروع ومزامنته ✓")
                    }
                    .onFailure { err ->
                        emitToast("تعذر إضافة المشروع: ${err.localizedMessage.orEmpty()}", isError = true)
                    }
            } else {
                firestoreRepo.updateProject(project)
                    .onSuccess { emitToast("تم تحديث المشروع ✓") }
                    .onFailure { err ->
                        emitToast("تعذر تحديث المشروع: ${err.localizedMessage.orEmpty()}", isError = true)
                    }
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        if (project.id.isBlank()) return
        viewModelScope.launch {
            firestoreRepo.deleteProject(project.id)
                .onSuccess { emitToast("تم حذف المشروع") }
                .onFailure { err ->
                    emitToast("تعذر حذف المشروع: ${err.localizedMessage.orEmpty()}", isError = true)
                }
        }
    }

    fun syncProjectFromGitHub(project: ProjectEntity) {
        if (project.githubRepoUrl.isBlank()) {
            emitToast("أضف رابط مستودع GitHub للمشروع أولاً", isError = true)
            return
        }
        viewModelScope.launch {
            _syncingProjectId.value = project.id
            try {
                val cfg = settingsRepo.getSettings()
                val repoContext = gitHubService.fetchRepoContext(
                    rawUrl = project.githubRepoUrl,
                    token = cfg.githubToken
                )
                val profile = aiService.analyzeRepoBrandProfile(
                    selectedModelId = cfg.selectedModelId,
                    project = project,
                    repoContext = repoContext
                )
                firestoreRepo.updateProjectBrandProfile(
                    projectId = project.id,
                    brandProfile = profile,
                    websiteUrl = project.websiteUrl.ifBlank { repoContext.homepage },
                    syncedAtMs = System.currentTimeMillis()
                ).getOrThrow()
                emitToast("تم تحليل ${repoContext.fullName} وحفظ الملف التسويقي ✓")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "GitHub sync AI analysis timed out", e)
                emitToast("انتهت مهلة تحليل المستودع. حاول مجددًا.", isError = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "GitHub sync failed", e)
                emitToast(friendlyError(e, "فشل تحليل مستودع GitHub"), isError = true)
            } finally {
                _syncingProjectId.value = null
            }
        }
    }

    fun parseGitHubUrlPreview(rawUrl: String): String? =
        gitHubService.parseRepoUrl(rawUrl)?.let { "${it.owner}/${it.repo}" }

    // Settings & Backup
    fun setSelectedModel(modelId: String) {
        viewModelScope.launch {
            settingsRepo.setSelectedModel(modelId)
            emitToast("تم حفظ نموذج الذكاء الاصطناعي ✓")
        }
    }

    fun setGitHubToken(token: String) {
        viewModelScope.launch {
            settingsRepo.setGitHubToken(token)
            emitToast("تم حفظ GitHub Token محليًا بنجاح ✓")
        }
    }

    fun verifyAppCheck() {
        viewModelScope.launch {
            _isCheckingAppCheck.value = true
            _appCheckStatusMessage.value = null
            try {
                val res = forceRefreshAppCheckToken()
                res.onSuccess {
                    val provider = AppCheckRuntimeState.activeProviderLabel
                    val msg = "App Check يعمل بنجاح (${NativeBridge.ltrIsolate(provider)}) ✓"
                    _appCheckStatusMessage.value = msg
                    emitToast(msg)
                }.onFailure { err ->
                    val provider = AppCheckRuntimeState.activeProviderLabel
                    val detail = err.localizedMessage?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
                    val msg = "فشل تحديث App Check (${NativeBridge.ltrIsolate(provider)}): ${NativeBridge.ltrIsolate(detail)}"
                    _appCheckStatusMessage.value = msg
                    emitToast(msg, isError = true)
                }
            } finally {
                _isCheckingAppCheck.value = false
            }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupManager.exportToUri(uri) }
                .onSuccess { summary ->
                    emitToast("تم التصدير: ${summary.projectsCount} مشروع و${summary.postsCount} منشور ✓")
                }
                .onFailure { e ->
                    Log.e(TAG, "Export backup failed", e)
                    emitToast(e.localizedMessage ?: "فشل تصدير النسخة الاحتياطية", isError = true)
                }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            runCatching { backupManager.importFromUri(uri) }
                .onSuccess { summary ->
                    emitToast("تم الاستيراد إلى السحابة: ${summary.projectsCount} مشروع و${summary.postsCount} منشور ✓")
                }
                .onFailure { e ->
                    Log.e(TAG, "Import backup failed", e)
                    emitToast(e.localizedMessage ?: "فشل استيراد الملف (تحقق من صيغة JSON)", isError = true)
                }
        }
    }

    fun currentSelectedProject(): ProjectEntity? {
        val id = _selectedProjectId.value ?: return null
        return projects.value.firstOrNull { it.id == id }
    }

    fun projectForPost(post: PostArchiveEntity): ProjectEntity? =
        projects.value.firstOrNull { it.id == post.projectId && post.projectId.isNotBlank() }
            ?: projects.value.firstOrNull { it.name == post.projectName && post.projectName.isNotBlank() }

    private fun emitToast(message: String, isError: Boolean = false) {
        _events.tryEmit(StudioEvent.Toast(message = message, isError = isError))
    }

    private fun friendlyError(e: Throwable, prefix: String): String {
        val raw = e.localizedMessage.orEmpty()
        return if (raw.isNotBlank()) "$prefix: $raw" else "$prefix. حاول مرة أخرى."
    }

    override fun onCleared() {
        clearKeyframes()
        voiceRecorder.release()
        super.onCleared()
    }
}
