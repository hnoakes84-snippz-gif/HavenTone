package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.DecryptedCoachingSession
import com.example.data.model.DecryptedDailySummary
import com.example.data.model.PatternCategory
import com.example.data.model.PlanTier
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CalmSage
import com.example.ui.theme.SoftSageBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DailyDigestAndCoachScreen(
    analyses: List<DecryptedAnalysis>,
    dailySummaries: List<DecryptedDailySummary>,
    recommendations: List<RankedCoachingRecommendation>,
    coachingSessions: List<DecryptedCoachingSession>,
    planTier: PlanTier,
    digestRunState: DigestRunState,
    coachingRunState: CoachingRunState,
    preselectedCoachPattern: PatternCategory?,
    preselectedCoachQuote: String,
    onConsumePreselectedCoach: () -> Unit,
    onGenerateDailyDigest: (String) -> Unit,
    onSubmitCoachingPractice: (RankedCoachingRecommendation, String) -> Unit,
    onResetCoachingState: () -> Unit,
    onExportReflectionReport: () -> Unit,
    onUpgradeClick: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(if (preselectedCoachPattern != null) 1 else 0) }
    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val availableDays = remember(analyses, dailySummaries, todayKey) {
        (analyses.map { it.analyzedDay } + dailySummaries.map { it.dayKey } + listOf(todayKey))
            .distinct()
            .sortedDescending()
    }
    var selectedDay by remember(availableDays) { mutableStateOf(availableDays.firstOrNull() ?: todayKey) }

    LaunchedEffect(preselectedCoachPattern) {
        if (preselectedCoachPattern != null) {
            activeTab = 1
        }
    }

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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (activeTab == 0) "Daily Relationship Digest" else "Personalized Habit Coach",
                    style = MaterialTheme.typography.headlineLarge
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("tab_daily_digest")
                    ) {
                        Text("Daily Summaries")
                    }
                    SegmentedButton(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("tab_habit_coach")
                    ) {
                        Text("Habit Coaching")
                    }
                }
            }
        }

        if (activeTab == 0) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 700.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableDays.forEach { day ->
                            FilterChip(
                                selected = selectedDay == day,
                                onClick = { selectedDay = day },
                                label = { Text(if (day == todayKey) "Today ($day)" else day) }
                            )
                        }
                    }

                    val dayAnalyses = analyses.filter { it.analyzedDay == selectedDay }
                    val existingSummary = dailySummaries.firstOrNull { it.dayKey == selectedDay }

                    Button(
                        onClick = {
                            if (planTier.allowsDailyDigest) onGenerateDailyDigest(selectedDay) else onUpgradeClick()
                        },
                        enabled = digestRunState !is DigestRunState.Generating && (!planTier.allowsDailyDigest || dayAnalyses.isNotEmpty()),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_daily_summary_button")
                    ) {
                        if (digestRunState is DigestRunState.Generating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Synthesizing Daily Reflection…")
                        } else if (!planTier.allowsDailyDigest) {
                            Icon(imageVector = Icons.Outlined.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Unlock Daily Summaries (Pro)")
                        } else {
                            Icon(imageVector = Icons.Outlined.WbSunny, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                if (existingSummary == null) "Generate Summary (${dayAnalyses.size} chats)"
                                else "Refresh Daily Summary (${dayAnalyses.size} chats)"
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (planTier.allowsReportExport) onExportReflectionReport() else onUpgradeClick()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_reflection_report_button")
                    ) {
                        Icon(
                            imageVector = if (planTier.allowsReportExport) Icons.Outlined.Download else Icons.Outlined.Lock,
                            contentDescription = "Export decrypted reflection report"
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            if (planTier.allowsReportExport) "Export Decrypted Reflection Report"
                            else "Export Therapy-Prep Report (Plus)"
                        )
                    }

                    if (digestRunState is DigestRunState.Error) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = digestRunState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (existingSummary != null) {
                        DailySummaryEditorialCard(existingSummary)
                    } else {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (dayAnalyses.isEmpty()) "No conversations analyzed on $selectedDay"
                                    else "${dayAnalyses.size} conversation(s) ready to synthesize",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (dayAnalyses.isEmpty()) {
                                        "Analyze conversations in the Analyze tab to generate an encrypted end-of-day relationship summary."
                                    } else {
                                        "Tap Generate Summary above to combine today's warmth, red flags, and habit experiments into an offline-accessible digest."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 700.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Psychology,
                            contentDescription = "Personalized coaching",
                            tint = AntiqueGold,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = "Tailored to Your Communication Patterns",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Exercises automatically prioritize friction or misunderstanding loops spotted in your encrypted history.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(recommendations, key = { it.template.exerciseType }) { rec ->
                val isHighlighted = preselectedCoachPattern != null &&
                    rec.template.targetedCategories.contains(preselectedCoachPattern)
                Column(modifier = Modifier.widthIn(max = 700.dp)) {
                    CoachingExerciseCard(
                        recommendation = rec,
                        allowsAiEval = planTier.allowsAiCoachingEval,
                        initiallyExpanded = isHighlighted,
                        overrideQuote = if (isHighlighted && preselectedCoachQuote.isNotBlank()) preselectedCoachQuote else "",
                        coachingRunState = coachingRunState,
                        onSubmitPractice = { draft ->
                            onConsumePreselectedCoach()
                            onSubmitCoachingPractice(rec, draft)
                        },
                        onUpgradeClick = onUpgradeClick,
                        onResetState = onResetCoachingState
                    )
                }
            }

            if (coachingSessions.isNotEmpty()) {
                item {
                    Text(
                        text = "Completed Practice Reflections",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 700.dp)
                            .padding(top = 6.dp)
                    )
                }
                items(coachingSessions, key = { it.id }) { session ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 700.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Completed coaching practice",
                                    tint = CalmSage,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${session.notes.exerciseTitle} • ${session.targetPattern.title}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text(
                                text = "Your practice draft: \"${session.notes.userDraftResponse}\"",
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = session.notes.aiCoachFeedback,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailySummaryEditorialCard(summary: DecryptedDailySummary) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = summary.digest.emotionalWeather,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "${summary.dayKey} • ${summary.entryCount} analyzed • Avg ${summary.averageScore}/100",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (summary.pendingSync) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = summary.digest.narrativeSummary,
                style = MaterialTheme.typography.bodyLarge
            )

            if (summary.digest.strengthsObserved.isNotEmpty()) {
                Surface(
                    color = SoftSageBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Communication Strengths",
                            style = MaterialTheme.typography.labelLarge,
                            color = CalmSage
                        )
                        summary.digest.strengthsObserved.forEach { item ->
                            Text("• $item", style = MaterialTheme.typography.bodySmall, color = CalmSage)
                        }
                    }
                }
            }

            if (summary.digest.watchPatterns.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Patterns to Gently Watch",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        summary.digest.watchPatterns.forEach { item ->
                            Text("• $item", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (summary.digest.habitActionStep.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Tomorrow's Habit Experiment",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = summary.digest.habitActionStep,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachingExerciseCard(
    recommendation: RankedCoachingRecommendation,
    allowsAiEval: Boolean,
    initiallyExpanded: Boolean,
    overrideQuote: String,
    coachingRunState: CoachingRunState,
    onSubmitPractice: (String) -> Unit,
    onUpgradeClick: () -> Unit,
    onResetState: () -> Unit
) {
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var draftText by remember { mutableStateOf("") }
    val quoteToShow = overrideQuote.ifBlank { recommendation.sampleQuoteFromHistory }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (recommendation.matchCount > 0) 1.5.dp else 1.dp,
            color = if (recommendation.matchCount > 0) AntiqueGold else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                expanded = !expanded
                if (expanded) onResetState()
            }
            .testTag("coaching_card_${recommendation.template.exerciseType}")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (recommendation.matchCount > 0 && recommendation.matchedPattern != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(50.dp),
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Text(
                                text = "Recommended • ${recommendation.matchedPattern.title} (${recommendation.matchCount}x in history)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = recommendation.template.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = recommendation.template.durationLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = recommendation.template.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (quoteToShow.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "From your message history: \"$quoteToShow\"",
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Guided Steps",
                            style = MaterialTheme.typography.titleSmall
                        )
                        recommendation.template.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Example Script: \"${recommendation.template.exampleScript}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    Text(
                        text = recommendation.template.practicePrompt,
                        style = MaterialTheme.typography.labelLarge
                    )

                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        label = { Text("Draft your practice response") },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("coaching_draft_${recommendation.template.exerciseType}")
                    )

                    Button(
                        onClick = {
                            if (allowsAiEval) onSubmitPractice(draftText) else onUpgradeClick()
                        },
                        enabled = coachingRunState !is CoachingRunState.Evaluating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("submit_coaching_${recommendation.template.exerciseType}")
                    ) {
                        if (coachingRunState is CoachingRunState.Evaluating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Reviewing with AI Coach…")
                        } else if (!allowsAiEval) {
                            Icon(imageVector = Icons.Outlined.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Unlock AI Coach Evaluation (Pro)")
                        } else {
                            Icon(imageVector = Icons.Outlined.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Get AI Coach Feedback")
                        }
                    }

                    if (coachingRunState is CoachingRunState.FeedbackReady) {
                        Surface(
                            color = SoftSageBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = coachingRunState.feedback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CalmSage,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else if (coachingRunState is CoachingRunState.Error) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = coachingRunState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
