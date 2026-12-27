package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.model.AiModelOption
import com.example.data.model.PostArchiveEntity
import com.example.firebase.AppCheckRuntimeState
import com.example.firebase.disableManualDebugToken
import com.example.firebase.enableManualDebugToken
import com.example.firebase.getManualAppCheckConfig
import com.example.firebase.restartAppProcess
import com.example.firebase.signOutUser
import com.example.services.NativeBridge
import com.example.ui.StudioViewModel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.theme.CyanSpark
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ArchiveSettingsScreen(
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Archive, 1 = Settings
    val archivePosts by viewModel.archivePosts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isCheckingAppCheck by viewModel.isCheckingAppCheck.collectAsStateWithLifecycle()
    val appCheckStatusMessage by viewModel.appCheckStatusMessage.collectAsStateWithLifecycle()
    var searchQuery by remember { mutableStateOf("") }
    var postToDelete by remember { mutableStateOf<PostArchiveEntity?>(null) }

    val filteredPosts = remember(archivePosts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) archivePosts
        else archivePosts.filter { post ->
            post.projectName.lowercase().contains(q) ||
                post.ideaText.lowercase().contains(q) ||
                post.facebookPost.lowercase().contains(q) ||
                post.instagramPost.lowercase().contains(q) ||
                post.tiktokPost.lowercase().contains(q) ||
                post.youtubeTitle.lowercase().contains(q)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "الأرشيف والإعدادات",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ابحث في سجل منشوراتك أو اضبط النموذج ومفتاح GitHub والنسخ الاحتياطي",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Segmented Switcher
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SegmentButton(
                            text = "الأرشيف (${archivePosts.size})",
                            icon = Icons.Rounded.History,
                            selected = selectedSection == 0,
                            onClick = { selectedSection = 0 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("segment_archive")
                        )
                        SegmentButton(
                            text = "الإعدادات",
                            icon = Icons.Rounded.Settings,
                            selected = selectedSection == 1,
                            onClick = { selectedSection = 1 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("segment_settings")
                        )
                    }
                }
            }

            if (selectedSection == 0) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("archive_search_input"),
                        placeholder = { Text("ابحث باسم المشروع أو نص المنشور…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "بحث"
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "مسح البحث"
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                        )
                    )
                }

                if (filteredPosts.isEmpty()) {
                    item {
                        StudioEmptyState(
                            icon = Icons.Rounded.History,
                            title = if (searchQuery.isBlank()) {
                                "الأرشيف فارغ حاليًا"
                            } else {
                                "لا توجد نتائج مطابقة"
                            },
                            subtitle = if (searchQuery.isBlank()) {
                                "كل منشور تولّده في تبويب الإنشاء سيُحفظ هنا تلقائيًا لإعادة فتحه أو تعديله في أي وقت."
                            } else {
                                "جرّب كلمة بحث مختلفة أو امسح البحث لعرض جميع المنشورات."
                            }
                        )
                    }
                } else {
                    items(filteredPosts, key = { it.id }) { post ->
                        ArchivePostCard(
                            post = post,
                            onReopen = { viewModel.reopenPost(post) },
                            onDelete = { postToDelete = post }
                        )
                    }
                }
            } else {
                // Settings Section: Signed-in Google Account Card
                item {
                    val context = LocalContext.current
                    val scope = rememberCoroutineScope()
                    val credentialManager = remember(context) { CredentialManager.create(context) }
                    val user = Firebase.auth.currentUser
                    StudioCard(borderColor = CyanSpark.copy(alpha = 0.35f)) {
                        SectionHeader(
                            title = "حساب Google السحابي",
                            icon = Icons.Rounded.AccountCircle
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = user?.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم Google",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!user?.email.isNullOrBlank()) {
                            Text(
                                text = NativeBridge.ltrIsolate(user?.email.orEmpty()),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = CyanSpark
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                // Settings Section: Firebase AI Logic Status & Live App Check Diagnostics
                item {
                    StudioCard(borderColor = EmeraldSuccess.copy(alpha = 0.45f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Firebase AI Logic مُفعّل وآمن",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = EmeraldSuccess
                                )
                                Text(
                                    text = "مزود التحقق: ${NativeBridge.ltrIsolate(AppCheckRuntimeState.activeProviderLabel)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = CyanSpark
                                )
                                Text(
                                    text = "يعمل Gemini مباشرة عبر Firebase App Check بدون الحاجة لإدخال أي Gemini API Key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!appCheckStatusMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = appCheckStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (appCheckStatusMessage.orEmpty().contains("✓")) {
                                    EmeraldSuccess
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = viewModel::verifyAppCheck,
                            enabled = !isCheckingAppCheck,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("verify_app_check_button"),
                            border = BorderStroke(1.dp, CyanSpark.copy(alpha = 0.5f))
                        ) {
                            if (isCheckingAppCheck) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("جاري فحص وتحديث الرمز…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = CyanSpark,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فحص وتحديث App Check", color = CyanSpark)
                            }
                        }
                        if (BuildConfig.DEBUG) {
                            Spacer(modifier = Modifier.height(12.dp))
                            ManualAppCheckDebugSection()
                        }
                    }
                }

                // Model Selector Card
                item {
                    StudioCard {
                        SectionHeader(
                            title = "نموذج الذكاء الاصطناعي",
                            icon = Icons.Rounded.AutoAwesome
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiModelOption.entries.forEach { option ->
                                val selected = settings.selectedModelId == option.modelId
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.setSelectedModel(option.modelId) }
                                        .testTag("model_option_${option.modelId}"),
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selected,
                                            onClick = { viewModel.setSelectedModel(option.modelId) }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = option.displayNameAr,
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = option.modelId,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = CyanSpark
                                            )
                                            Text(
                                                text = option.subtitleAr,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // GitHub Personal Access Token Card
                item {
                    GitHubTokenCard(
                        savedToken = settings.githubToken,
                        onSaveToken = viewModel::setGitHubToken
                    )
                }

                // JSON Export / Import Backup Card
                item {
                    StudioCard {
                        SectionHeader(
                            title = "النسخ الاحتياطي (JSON)",
                            icon = Icons.Rounded.Upload
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "صدّر جميع المشاريع وأرشيف المنشورات إلى ملف JSON أو استعدها في أي وقت. لا يمس إعدادات Firebase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
                                        .format(Date())
                                    exportLauncher.launch("my_publish_again_backup_$stamp.json")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("export_backup_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Upload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تصدير JSON")
                            }
                            OutlinedButton(
                                onClick = {
                                    importLauncher.launch(arrayOf("application/json", "text/*"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_backup_button"),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("استيراد JSON")
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingDelete = postToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { postToDelete = null },
            title = { Text("حذف المنشور من الأرشيف؟") },
            text = { Text("هل تريد بالتأكيد حذف هذا المنشور المحفوظ نهائيًا من حسابك؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteArchivePost(pendingDelete.id)
                        postToDelete = null
                    }
                ) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { postToDelete = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun SegmentButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ArchivePostCard(
    post: PostArchiveEntity,
    onReopen: () -> Unit,
    onDelete: () -> Unit
) {
    val dateText = remember(post.createdAtMs) {
        if (post.createdAtMs > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(post.createdAtMs))
        } else {
            "الآن"
        }
    }
    val preview = remember(post) {
        NativeBridge.clipPreview(
            post.facebookPost
                .ifBlank { post.instagramPost }
                .ifBlank { post.tiktokPost }
                .ifBlank { post.youtubeTitle }
                .ifBlank { post.ideaText }
        )
    }

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = post.projectName.ifBlank { "منشور عام" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = NativeBridge.ltrIsolate(dateText),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (post.modelUsed.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = NativeBridge.ltrIsolate(post.modelUsed),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = CyanSpark,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        if (preview.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = preview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onReopen,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("reopen_post_${post.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInBrowser,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("إعادة فتح")
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_archive_${post.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "حذف من الأرشيف",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun GitHubTokenCard(
    savedToken: String,
    onSaveToken: (String) -> Unit
) {
    var draftToken by remember(savedToken) { mutableStateOf(savedToken) }
    var visible by remember { mutableStateOf(false) }

    StudioCard {
        SectionHeader(
            title = "GitHub Personal Access Token",
            icon = Icons.Rounded.Key,
            trailing = {
                if (savedToken.isNotBlank()) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "تم الحفظ",
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "اختياري للمستودعات الخاصة (Private repos) ولرفع حد طلبات GitHub API. يُحفظ محليًا على جهازك فقط.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = draftToken,
            onValueChange = { draftToken = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("github_token_input"),
            singleLine = true,
            placeholder = { Text("ghp_xxxxxxxxxxxxxxxxxxxx") },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (visible) "إخفاء الرمز" else "إظهار الرمز"
                    )
                }
            },
            shape = MaterialTheme.shapes.medium
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onSaveToken(draftToken) },
                enabled = draftToken.trim() != savedToken.trim(),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("save_github_token_button")
            ) {
                Text("حفظ Token")
            }
            if (savedToken.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        draftToken = ""
                        onSaveToken("")
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("مسح", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ManualAppCheckDebugSection() {
    val context = LocalContext.current
    val initialConfig = remember(context) { getManualAppCheckConfig(context) }
    var manualEnabled by remember { mutableStateOf(initialConfig.first) }
    var tokenInput by remember { mutableStateOf(initialConfig.second) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var needsRestart by remember { mutableStateOf(false) }

    val consoleUrl = "https://console.firebase.google.com/project/gen-lang-client-0347889252/appcheck/apps"

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "حل دائم لـ APK المثبّت خارج Google Play (Debug Token)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "إذا ظهر 403 App attestation failed من reCAPTCHA Enterprise: فعّل الوضع، انسخ التوكن، وأضفه مرة واحدة في Firebase Console ← App Check ← Apps ← Manage debug tokens ثم أعد تشغيل التطبيق.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it
                    feedback = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_debug_token_input"),
                singleLine = true,
                placeholder = { Text("اتركه فارغًا لتوليد UUID تلقائيًا") },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily
                ),
                trailingIcon = {
                    if (tokenInput.isNotBlank()) {
                        IconButton(
                            onClick = {
                                NativeBridge.copyText(
                                    context = context,
                                    text = tokenInput.trim(),
                                    showToast = false
                                )
                                feedbackIsError = false
                                feedback = "تم نسخ Debug Token ✓"
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "نسخ التوكن"
                            )
                        }
                    }
                },
                shape = MaterialTheme.shapes.medium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        enableManualDebugToken(context, tokenInput.ifBlank { null })
                            .onSuccess { finalToken ->
                                tokenInput = finalToken
                                manualEnabled = true
                                needsRestart = !AppCheckRuntimeState.isManualDebugActive
                                feedbackIsError = false
                                feedback = "تم تفعيل Debug Token ✓ انسخه وأضفه في Firebase Console ثم أعد التشغيل."
                            }
                            .onFailure { err ->
                                feedbackIsError = true
                                feedback = err.localizedMessage ?: "تعذر حفظ التوكن"
                            }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("enable_debug_token_button")
                ) {
                    Text(if (manualEnabled) "حفظ وتحديث التوكن" else "تفعيل Debug Token")
                }
                if (manualEnabled) {
                    OutlinedButton(
                        onClick = {
                            disableManualDebugToken(context)
                            manualEnabled = false
                            needsRestart = AppCheckRuntimeState.isManualDebugActive
                            feedbackIsError = false
                            feedback = "تم الرجوع إلى reCAPTCHA Enterprise. أعد تشغيل التطبيق."
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("إيقاف", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (tokenInput.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            NativeBridge.copyText(
                                context = context,
                                text = tokenInput.trim(),
                                showToast = false
                            )
                            feedbackIsError = false
                            feedback = "تم نسخ Debug Token ✓"
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("نسخ")
                    }
                    OutlinedButton(
                        onClick = { NativeBridge.openUrl(context, consoleUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Firebase Console")
                    }
                }
            }

            if (needsRestart) {
                Button(
                    onClick = { restartAppProcess(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("restart_app_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إعادة تشغيل التطبيق لتطبيق الوضع")
                }
            }

            if (!feedback.isNullOrBlank()) {
                Text(
                    text = feedback.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackIsError) MaterialTheme.colorScheme.error else EmeraldSuccess
                )
            }
        }
    }
}
