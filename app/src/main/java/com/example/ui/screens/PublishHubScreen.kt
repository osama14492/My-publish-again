package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.SocialPlatform
import com.example.services.NativeBridge
import com.example.ui.AppTab
import com.example.ui.StudioViewModel
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.brandColor
import com.example.ui.theme.CyanSpark
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun PublishHubScreen(
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activePost by viewModel.activePost.collectAsStateWithLifecycle()
    val selectedPlatform by viewModel.selectedPlatform.collectAsStateWithLifecycle()
    val isRewriting by viewModel.isRewriting.collectAsStateWithLifecycle()
    var showRewriteDialog by remember { mutableStateOf(false) }

    val post = activePost
    if (post == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StudioEmptyState(
                icon = Icons.Rounded.Share,
                title = "لا يوجد منشور جاهز للنشر بعد",
                subtitle = "انتقل إلى استوديو الإنشاء لتوليد منشورات 4 منصات بالذكاء الاصطناعي أو افتح منشورًا من الأرشيف.",
                action = {
                    GradientPrimaryButton(
                        text = "الانتقال إلى الإنشاء",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = { viewModel.selectTab(AppTab.CREATE) },
                        modifier = Modifier.widthIn(max = 260.dp),
                        testTag = "go_to_create_button"
                    )
                }
            )
        }
        return
    }

    val linkedProject = remember(post) { viewModel.projectForPost(post) }
    val platformUrl = linkedProject?.urlFor(selectedPlatform).orEmpty()

    val currentShareText = when (selectedPlatform) {
        SocialPlatform.FACEBOOK -> post.facebookPost
        SocialPlatform.INSTAGRAM -> post.instagramPost
        SocialPlatform.TIKTOK -> post.tiktokPost
        SocialPlatform.YOUTUBE -> buildString {
            if (post.youtubeTitle.isNotBlank()) appendLine(post.youtubeTitle)
            if (post.youtubeTitle.isNotBlank() && post.youtubeDescription.isNotBlank()) appendLine()
            append(post.youtubeDescription)
        }.trim()
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "مركز النشر",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (post.projectName.isNotBlank()) {
                                "المشروع: ${post.projectName}"
                            } else {
                                "منشور عام — جاهز للنسخ والمشاركة"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (post.modelUsed.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = post.modelUsed,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = CyanSpark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Attached media pill preview
            if (post.mediaName.isNotBlank()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isImg = post.mediaMimeType.startsWith("image/")
                            if (isImg && post.mediaUriString.isNotBlank()) {
                                AsyncImage(
                                    model = Uri.parse(post.mediaUriString),
                                    contentDescription = "صورة مرفقة",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = CyanSpark,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = NativeBridge.ltrIsolate(post.mediaName),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = NativeBridge.formatFileSize(post.mediaSizeBytes),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Platform sub-tabs (Facebook | Instagram | TikTok | YouTube)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SocialPlatform.entries.forEach { platform ->
                        val isSelected = selectedPlatform == platform
                        val accent = platform.brandColor()
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { viewModel.selectPlatform(platform) }
                                .testTag("platform_tab_${platform.name.lowercase()}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) accent else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    text = platform.labelEn,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Editor Card
            item {
                val accent = selectedPlatform.brandColor()
                StudioCard(borderColor = accent.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(accent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "محتوى ${selectedPlatform.labelAr}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        TextButton(
                            onClick = { showRewriteDialog = true },
                            enabled = !isRewriting,
                            modifier = Modifier.testTag("rewrite_post_button")
                        ) {
                            if (isRewriting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text("إعادة صياغة")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (selectedPlatform == SocialPlatform.YOUTUBE) {
                        // Separate YouTube Title & Description with individual copy buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "عنوان الفيديو (${post.youtubeTitle.length}/100)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = { NativeBridge.copyText(context, post.youtubeTitle) },
                                modifier = Modifier.testTag("copy_youtube_title_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "نسخ عنوان يوتيوب",
                                    tint = CyanSpark,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = post.youtubeTitle,
                            onValueChange = {
                                viewModel.updateActivePostText(
                                    SocialPlatform.YOUTUBE,
                                    it,
                                    isYouTubeTitle = true
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("youtube_title_input"),
                            singleLine = false,
                            maxLines = 3,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "وصف الفيديو (${post.youtubeDescription.length} حرف)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = { NativeBridge.copyText(context, post.youtubeDescription) },
                                modifier = Modifier.testTag("copy_youtube_description_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "نسخ وصف يوتيوب",
                                    tint = CyanSpark,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = post.youtubeDescription,
                            onValueChange = {
                                viewModel.updateActivePostText(
                                    SocialPlatform.YOUTUBE,
                                    it,
                                    isYouTubeTitle = false
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("youtube_description_input"),
                            minLines = 7,
                            maxLines = 16,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        )
                    } else {
                        val value = when (selectedPlatform) {
                            SocialPlatform.FACEBOOK -> post.facebookPost
                            SocialPlatform.INSTAGRAM -> post.instagramPost
                            SocialPlatform.TIKTOK -> post.tiktokPost
                            SocialPlatform.YOUTUBE -> ""
                        }
                        OutlinedTextField(
                            value = value,
                            onValueChange = { viewModel.updateActivePostText(selectedPlatform, it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("platform_post_textarea"),
                            minLines = 8,
                            maxLines = 18,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "يُحفظ تعديلك تلقائيًا في الأرشيف",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${value.length} حرف",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Primary Action: Direct Share to Selected Platform App
            item {
                val hasMedia = post.mediaUriString.isNotBlank()
                val platformLabel = NativeBridge.ltrIsolate(selectedPlatform.labelEn)
                GradientPrimaryButton(
                    text = if (hasMedia) {
                        "نسخ النص ومشاركة إلى $platformLabel مباشرة"
                    } else {
                        "نسخ ومشاركة إلى $platformLabel مباشرة"
                    },
                    icon = Icons.Rounded.Share,
                    onClick = {
                        NativeBridge.shareMedia(
                            context = context,
                            text = currentShareText,
                            mediaUriString = post.mediaUriString,
                            mimeType = post.mediaMimeType,
                            mediaName = post.mediaName,
                            targetPlatform = selectedPlatform,
                            youtubeTitle = if (selectedPlatform == SocialPlatform.YOUTUBE) {
                                post.youtubeTitle
                            } else {
                                null
                            }
                        )
                    },
                    testTag = "copy_and_share_button"
                )
            }

            // Facebook Pages shortcut when Meta Business Suite is installed
            if (selectedPlatform == SocialPlatform.FACEBOOK) {
                item {
                    val hasBusinessSuite = remember(context, post.mediaMimeType) {
                        NativeBridge.isPackageShareSupported(
                            context = context,
                            packageName = NativeBridge.META_BUSINESS_SUITE_PACKAGE,
                            mimeType = post.mediaMimeType
                        )
                    }
                    if (hasBusinessSuite) {
                        OutlinedButton(
                            onClick = {
                                NativeBridge.shareMedia(
                                    context = context,
                                    text = currentShareText,
                                    mediaUriString = post.mediaUriString,
                                    mimeType = post.mediaMimeType,
                                    mediaName = post.mediaName,
                                    targetPlatform = SocialPlatform.FACEBOOK,
                                    preferredPackage = NativeBridge.META_BUSINESS_SUITE_PACKAGE
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("share_meta_business_suite_button"),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, selectedPlatform.brandColor().copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = selectedPlatform.brandColor(),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("نشر مباشر على صفحة (Meta Business Suite)")
                        }
                    }
                }
            }

            // Secondary Actions: Copy Only & Choose Another App
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { NativeBridge.copyText(context, currentShareText) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_only_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("نسخ النص فقط", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            NativeBridge.shareMedia(
                                context = context,
                                text = currentShareText,
                                mediaUriString = post.mediaUriString,
                                mimeType = post.mediaMimeType,
                                mediaName = post.mediaName,
                                forceChooser = true
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_other_app_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تطبيق آخر", maxLines = 1)
                    }
                }
            }

            // Open Linked Project Page
            item {
                OutlinedButton(
                    onClick = { NativeBridge.openUrl(context, platformUrl) },
                    enabled = platformUrl.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_project_page_button"),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (platformUrl.isNotBlank()) {
                            "فتح صفحة ${selectedPlatform.labelAr} للمشروع"
                        } else {
                            "أضف رابط ${selectedPlatform.labelAr} في المشاريع"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Helpful clarification on direct publishing
            item {
                Text(
                    text = "ينسخ التطبيق النص ويفتح ${NativeBridge.ltrIsolate(selectedPlatform.labelEn)} مباشرةً مع إرفاق الوسائط — الصق النص واختر صفحتك للنشر.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    if (showRewriteDialog) {
        RewriteDialog(
            platform = selectedPlatform,
            onDismiss = { showRewriteDialog = false },
            onConfirm = { instruction ->
                showRewriteDialog = false
                viewModel.rewriteCurrentPlatform(instruction)
            }
        )
    }
}

@Composable
private fun RewriteDialog(
    platform: SocialPlatform,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var instruction by remember { mutableStateOf("") }
    val presets = listOf(
        "أكثر تشويقًا",
        "أقصر وأسرع",
        "بالعامية المصرية",
        "احترافي ورسمي",
        "ركّز على الـ CTA"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = "إعادة صياغة لمنصة ${platform.labelAr}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "اختر توجيهًا سريعًا أو اكتب طلبك المخصص:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(presets) { preset ->
                        FilterChip(
                            selected = instruction == preset,
                            onClick = { instruction = preset },
                            label = { Text(preset) }
                        )
                    }
                }
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("مثال: اجعله بنبرة حماسية مع سؤال في النهاية") },
                    minLines = 2,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(instruction) }) {
                Text("إعادة الصياغة الآن")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
