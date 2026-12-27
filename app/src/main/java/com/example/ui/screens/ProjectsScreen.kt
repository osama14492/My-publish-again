package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ProjectEntity
import com.example.services.NativeBridge
import com.example.ui.StudioViewModel
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.theme.CyanSpark
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.FacebookBlue
import com.example.ui.theme.InstagramPink
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.YouTubeRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsScreen(
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val syncingProjectId by viewModel.syncingProjectId.collectAsStateWithLifecycle()

    var editingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var showSheet by remember { mutableStateOf(false) }
    var projectToDelete by remember { mutableStateOf<ProjectEntity?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "المشاريع ومزامنة GitHub",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "أضف صفحاتك ورابط المستودع لتحليل العلامة التجارية وتوحيد نبرة المنشورات",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (projects.isEmpty()) {
                    item {
                        StudioEmptyState(
                            icon = Icons.Rounded.FolderSpecial,
                            title = "لا توجد مشاريع بعد",
                            subtitle = "أضف أول مشروع لك لتخصيص الروابط والنبرة والهاشتاجات ومزامنة GitHub README تلقائيًا.",
                            action = {
                                Button(
                                    onClick = {
                                        editingProject = null
                                        showSheet = true
                                    },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("empty_add_project_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("إضافة مشروع جديد")
                                }
                            }
                        )
                    }
                } else {
                    items(projects, key = { it.id }) { project ->
                        ProjectItemCard(
                            project = project,
                            parsedRepo = remember(project.githubRepoUrl) {
                                viewModel.parseGitHubUrlPreview(project.githubRepoUrl)
                            },
                            isSyncing = syncingProjectId == project.id,
                            onSync = { viewModel.syncProjectFromGitHub(project) },
                            onEdit = {
                                editingProject = project
                                showSheet = true
                            },
                            onDelete = { projectToDelete = project }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingProject = null
                showSheet = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
                .testTag("add_project_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "إضافة مشروع جديد"
            )
        }
    }

    if (showSheet) {
        ProjectEditorSheet(
            initial = editingProject,
            parseRepoPreview = viewModel::parseGitHubUrlPreview,
            onDismiss = { showSheet = false },
            onSave = { updated ->
                showSheet = false
                viewModel.saveProject(updated)
            }
        )
    }

    val pendingDelete = projectToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            title = { Text("حذف المشروع؟") },
            text = { Text("سيتم حذف \"${pendingDelete.name}\" من قائمة المشاريع. لن تُحذف منشورات الأرشيف السابقة.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProject(pendingDelete)
                        projectToDelete = null
                    }
                ) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectToDelete = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun ProjectItemCard(
    project: ProjectEntity,
    parsedRepo: String?,
    isSyncing: Boolean,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var profileExpanded by remember { mutableStateOf(false) }

    StudioCard(
        borderColor = if (project.brandProfile.isNotBlank()) {
            EmeraldSuccess.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.outline
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = project.tone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_project_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تعديل المشروع",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_project_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف المشروع",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Platform link dots
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (project.facebookUrl.isNotBlank()) PlatformBadge("FB", FacebookBlue)
            if (project.instagramUrl.isNotBlank()) PlatformBadge("IG", InstagramPink)
            if (project.tiktokUrl.isNotBlank()) PlatformBadge("TT", TikTokCyan)
            if (project.youtubeUrl.isNotBlank()) PlatformBadge("YT", YouTubeRed)
            if (parsedRepo != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = CyanSpark,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = NativeBridge.ltrIsolate(parsedRepo),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Brand profile preview toggle
        if (project.brandProfile.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = "الملف التسويقي جاهز",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = EmeraldSuccess
                                )
                                if (project.lastSyncedAtMs > 0L) {
                                    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                                    Text(
                                        text = "آخر تحليل: ${NativeBridge.ltrIsolate(fmt.format(Date(project.lastSyncedAtMs)))}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { profileExpanded = !profileExpanded }) {
                            Icon(
                                imageVector = if (profileExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (profileExpanded) "إخفاء الملف التسويقي" else "عرض الملف التسويقي",
                                tint = EmeraldSuccess
                            )
                        }
                    }
                    AnimatedVisibility(visible = profileExpanded) {
                        Text(
                            text = project.brandProfile,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        // Sync button
        if (project.githubRepoUrl.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onSync,
                enabled = !isSyncing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("sync_project_${project.id}"),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, CyanSpark.copy(alpha = 0.5f))
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("جاري تحليل README بالذكاء الاصطناعي…")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = CyanSpark,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "تحليل المشروع من الريبو (Sync)",
                        color = CyanSpark
                    )
                }
            }
        }
    }
}

@Composable
private fun PlatformBadge(label: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = JetBrainsMonoFontFamily
            ),
            color = color
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectEditorSheet(
    initial: ProjectEntity?,
    parseRepoPreview: (String) -> String?,
    onDismiss: () -> Unit,
    onSave: (ProjectEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var tone by remember { mutableStateOf(initial?.tone ?: "ودي وإبداعي بالعامية المصرية") }
    var hashtags by remember { mutableStateOf(initial?.defaultHashtags.orEmpty()) }
    var githubUrl by remember { mutableStateOf(initial?.githubRepoUrl.orEmpty()) }
    var websiteUrl by remember { mutableStateOf(initial?.websiteUrl.orEmpty()) }
    var facebookUrl by remember { mutableStateOf(initial?.facebookUrl.orEmpty()) }
    var instagramUrl by remember { mutableStateOf(initial?.instagramUrl.orEmpty()) }
    var tiktokUrl by remember { mutableStateOf(initial?.tiktokUrl.orEmpty()) }
    var youtubeUrl by remember { mutableStateOf(initial?.youtubeUrl.orEmpty()) }

    val parsedRepo = remember(githubUrl) { parseRepoPreview(githubUrl) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (initial == null) "إضافة مشروع جديد" else "تعديل المشروع",
                style = MaterialTheme.typography.headlineSmall
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("اسم المشروع *") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_name_input")
            )
            OutlinedTextField(
                value = tone,
                onValueChange = { tone = it },
                label = { Text("نبرة المحتوى (Tone)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = hashtags,
                onValueChange = { hashtags = it },
                label = { Text("الهاشتاجات الافتراضية") },
                placeholder = { Text("#برمجة #ذكاء_اصطناعي") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = githubUrl,
                onValueChange = { githubUrl = it },
                label = { Text("رابط مستودع GitHub (عام أو خاص)") },
                placeholder = { Text("https://github.com/owner/repo") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = {
                    if (githubUrl.isNotBlank()) {
                        Text(
                            text = if (parsedRepo != null) {
                                "المستودع المستخرج: ${NativeBridge.ltrIsolate(parsedRepo)}"
                            } else {
                                "صيغة الرابط غير صالحة"
                            },
                            color = if (parsedRepo != null) EmeraldSuccess else MaterialTheme.colorScheme.error
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_github_input")
            )
            OutlinedTextField(
                value = websiteUrl,
                onValueChange = { websiteUrl = it },
                label = { Text("رابط الموقع الإلكتروني") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = facebookUrl,
                onValueChange = { facebookUrl = it },
                label = { Text("رابط صفحة Facebook") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = instagramUrl,
                onValueChange = { instagramUrl = it },
                label = { Text("رابط حساب Instagram") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = tiktokUrl,
                onValueChange = { tiktokUrl = it },
                label = { Text("رابط حساب TikTok") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = youtubeUrl,
                onValueChange = { youtubeUrl = it },
                label = { Text("رابط قناة YouTube") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("إلغاء")
                }
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        if (trimmedName.isNotEmpty()) {
                            val entity = (initial ?: ProjectEntity(name = trimmedName)).copy(
                                name = trimmedName,
                                tone = tone.trim().ifBlank { "ودي وإبداعي بالعامية المصرية" },
                                defaultHashtags = hashtags.trim(),
                                githubRepoUrl = githubUrl.trim(),
                                websiteUrl = websiteUrl.trim(),
                                facebookUrl = facebookUrl.trim(),
                                instagramUrl = instagramUrl.trim(),
                                tiktokUrl = tiktokUrl.trim(),
                                youtubeUrl = youtubeUrl.trim()
                            )
                            onSave(entity)
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_project_button")
                ) {
                    Text("حفظ المشروع")
                }
            }
        }
    }
}
