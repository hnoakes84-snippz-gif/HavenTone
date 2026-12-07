package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DecryptedThread
import com.example.data.model.InputSource
import com.example.data.model.PatternCategory
import com.example.data.model.PlanTier
import com.example.data.model.RelationshipType
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CalmSage
import com.example.ui.theme.SoftSageBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzeScreen(
    threads: List<DecryptedThread>,
    planTier: PlanTier,
    dailyUsedCount: Int,
    sharedDraftText: String,
    sharedInputSource: InputSource,
    sharedImageUri: Uri?,
    liveToneState: LiveToneState,
    analysisRunState: AnalysisRunState,
    onConsumeSharedDraft: () -> Unit,
    onConsumeSharedImageUri: () -> Unit,
    onTextChangedForLiveTone: (String) -> Unit,
    onCreateThread: (String, RelationshipType, (DecryptedThread?) -> Unit) -> Unit,
    onRunAnalysis: (String, List<Bitmap>, DecryptedThread?, InputSource) -> Unit,
    onUpgradeClick: () -> Unit,
    onPracticePattern: (PatternCategory, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var messageInput by remember { mutableStateOf("") }
    var currentSource by remember { mutableStateOf(InputSource.PASTE) }
    var selectedThreadId by remember(threads) { mutableStateOf(threads.firstOrNull()?.id) }
    var attachedScreenshots by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var showNewThreadDialog by remember { mutableStateOf(false) }

    LaunchedEffect(sharedDraftText) {
        if (sharedDraftText.isNotBlank()) {
            messageInput = sharedDraftText
            currentSource = sharedInputSource
            onTextChangedForLiveTone(sharedDraftText)
            onConsumeSharedDraft()
        }
    }

    LaunchedEffect(sharedImageUri) {
        val uri = sharedImageUri ?: return@LaunchedEffect
        val bmp = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri) }
        if (bmp != null) {
            attachedScreenshots = (attachedScreenshots + bmp).take(3)
            currentSource = InputSource.SHARE
        }
        onConsumeSharedImageUri()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val bitmaps = withContext(Dispatchers.IO) {
                    uris.mapNotNull { decodeScaledBitmap(context, it) }
                }
                if (bitmaps.isNotEmpty()) {
                    attachedScreenshots = (attachedScreenshots + bitmaps).take(3)
                    currentSource = InputSource.SCREENSHOT
                }
            }
        }
    }

    val fileImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        reader.readText().take(6000)
                    }
                }
                if (!text.isNullOrBlank()) {
                    messageInput = text
                    currentSource = InputSource.FILE
                    onTextChangedForLiveTone(text)
                }
            }
        }
    }

    val selectedThread = threads.firstOrNull { it.id == selectedThreadId } ?: threads.firstOrNull()

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Analyze Conversation",
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text(
                            text = if (planTier.isPro) "${planTier.displayName} • Unlimited encrypted checks"
                            else "Free Sanctuary: $dailyUsedCount/${planTier.dailyFreeQuota} daily checks used",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = "Local encryption active",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "AES-256",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }

                // Thread Selector Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    threads.forEach { thread ->
                        FilterChip(
                            selected = thread.id == selectedThread?.id,
                            onClick = { selectedThreadId = thread.id },
                            label = { Text("${thread.label} (${thread.relationshipType.label})") }
                        )
                    }
                    val threadLimitReached = threads.size >= planTier.maxThreads
                    OutlinedButton(
                        onClick = {
                            if (threadLimitReached) onUpgradeClick() else showNewThreadDialog = true
                        },
                        shape = RoundedCornerShape(50.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("add_thread_button")
                    ) {
                        Icon(
                            imageVector = if (threadLimitReached) Icons.Outlined.Lock else Icons.Outlined.Add,
                            contentDescription = "New relationship thread",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(
                            text = if (threadLimitReached) "More Threads (Pro)" else "New Thread",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // Input Card & Multi-Modal Dock
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = {
                            messageInput = it
                            if (attachedScreenshots.isEmpty()) currentSource = InputSource.PASTE
                            onTextChangedForLiveTone(it)
                        },
                        label = { Text("Conversation Messages") },
                        placeholder = { Text(stringResource(R.string.analyze_placeholder)) },
                        minLines = 5,
                        maxLines = 10,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("message_input_field")
                    )

                    // Screenshot thumbnails preview
                    if (attachedScreenshots.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            attachedScreenshots.forEachIndexed { idx, bmp ->
                                Box {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Attached chat screenshot ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(86.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                        shape = RoundedCornerShape(50.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                attachedScreenshots = attachedScreenshots.filterIndexed { i, _ -> i != idx }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Remove screenshot",
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!planTier.allowsFileImport) {
                                    onUpgradeClick()
                                } else {
                                    fileImportLauncher.launch(arrayOf("text/plain", "text/csv", "text/*"))
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_chat_file_button")
                        ) {
                            Icon(
                                imageVector = if (planTier.allowsFileImport) Icons.Outlined.Description else Icons.Outlined.Lock,
                                contentDescription = "Import chat export file",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (planTier.allowsFileImport) "Import .txt" else "Import .txt (Pro)",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (!planTier.allowsScreenshots) {
                                    onUpgradeClick()
                                } else {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_screenshot_button")
                        ) {
                            Icon(
                                imageVector = if (planTier.allowsScreenshots) Icons.Outlined.Image else Icons.Outlined.Lock,
                                contentDescription = "Pick conversation screenshots",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (planTier.allowsScreenshots) "Screenshots" else "Screenshots (Pro)",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    // Real-Time Streaming Sentiment Pill
                    AnimatedVisibility(visible = liveToneState !is LiveToneState.Idle) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = "Real-time sentiment pulse",
                                        tint = AntiqueGold,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Real-Time Sentiment Read",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondary
                                    )
                                }
                                when (liveToneState) {
                                    LiveToneState.StreamingStart -> {
                                        Text(
                                            text = "Sensing conversational tone…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is LiveToneState.Streaming -> {
                                        Text(
                                            text = liveToneState.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondary
                                        )
                                    }
                                    is LiveToneState.Error -> {
                                        Text(
                                            text = liveToneState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    LiveToneState.Idle -> Unit
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onRunAnalysis(
                                messageInput,
                                attachedScreenshots,
                                selectedThread,
                                currentSource
                            )
                        },
                        enabled = analysisRunState !is AnalysisRunState.Running,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("run_analysis_button")
                    ) {
                        if (analysisRunState is AnalysisRunState.Running) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Analyzing Tone & Patterns…")
                        } else {
                            Text("Analyze & Encrypt to Vault", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }

        // Analysis Results
        item {
            when (analysisRunState) {
                is AnalysisRunState.QuotaReached -> {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 700.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Unlock HavenTone Pro",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "You've reached your daily free allowance or selected Pro multimodal screenshot analysis. Upgrade for unlimited AI tone analysis, 90-day trend history, and vision reading.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Button(
                                onClick = onUpgradeClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("quota_upgrade_button")
                            ) {
                                Text("View Pro Plans")
                            }
                        }
                    }
                }

                is AnalysisRunState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 700.dp)
                    ) {
                        Text(
                            text = analysisRunState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                is AnalysisRunState.Completed -> {
                    val result = analysisRunState.analysis
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 700.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = result.primaryTone,
                                            style = MaterialTheme.typography.headlineMedium
                                        )
                                        Text(
                                            text = "${result.threadLabel} • Health ${result.healthScore}/100",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Surface(
                                        color = SoftSageBg,
                                        shape = RoundedCornerShape(50.dp)
                                    ) {
                                        Text(
                                            text = "Saved & Encrypted",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CalmSage,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                if (result.payload.toneTags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        result.payload.toneTags.forEach { tag ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(50.dp)
                                            ) {
                                                Text(
                                                    text = tag,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = result.payload.summaryFeedback,
                                    style = MaterialTheme.typography.bodyLarge
                                )

                                if (result.payload.recommendedCoachFocus.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Long-Term Habit Focus: ${result.payload.recommendedCoachFocus}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (result.payload.patternEvidences.isNotEmpty()) {
                            Text(
                                text = "Nuanced Patterns & Quoted Evidence",
                                style = MaterialTheme.typography.titleLarge
                            )
                            result.payload.patternEvidences.forEach { ev ->
                                PatternEvidenceCard(
                                    evidence = ev,
                                    onPracticeClick = onPracticePattern
                                )
                            }
                        }

                        if (result.payload.rephrasingScripts.isNotEmpty()) {
                            Text(
                                text = "Actionable Rephrasing Advice",
                                style = MaterialTheme.typography.titleLarge
                            )
                            result.payload.rephrasingScripts.forEach { script ->
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (script.originalSnippet.isNotBlank()) {
                                            Text(
                                                text = "Instead of: \"${script.originalSnippet}\"",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Text(
                                            text = "Try saying: \"${script.suggestedRewrite}\"",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondary
                                        )
                                        Text(
                                            text = script.whyItHelps,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }

    if (showNewThreadDialog) {
        NewThreadDialog(
            onDismiss = { showNewThreadDialog = false },
            onCreate = { name, type ->
                onCreateThread(name, type) { created ->
                    if (created != null) selectedThreadId = created.id
                }
                showNewThreadDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewThreadDialog(
    onDismiss: () -> Unit,
    onCreate: (String, RelationshipType) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(RelationshipType.PARTNER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Relationship Thread") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nickname (encrypted locally)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RelationshipType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onCreate(name, selectedType) },
                enabled = name.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxSide / sampleSize > 1280) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    } catch (_: Exception) {
        null
    }
}
