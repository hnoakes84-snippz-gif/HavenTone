package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.DecryptedThread
import com.example.data.model.PatternCategory
import com.example.data.model.PatternEvidence
import com.example.data.model.PatternValence
import com.example.data.model.PlanTier
import com.example.ui.theme.AmberOchre
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CalmSage
import com.example.ui.theme.MutedTerracotta
import kotlin.math.roundToInt

@Composable
fun PulseDashboardScreen(
    threads: List<DecryptedThread>,
    analyses: List<DecryptedAnalysis>,
    weeklySentimentState: WeeklySentimentUiState,
    weeklySeriesMode: WeeklySeriesMode,
    selectedThreadFilterId: String?,
    selectedRangeDays: Int,
    planTier: PlanTier,
    isOnline: Boolean,
    onSelectThreadFilter: (String?) -> Unit,
    onSelectRangeDays: (Int) -> Unit,
    onSelectWeeklySeriesMode: (WeeklySeriesMode) -> Unit,
    onLogWeeklyCheckIn: (Float, Float, Float, Int, String) -> Unit,
    onDeleteWeeklyEntry: (String) -> Unit,
    onRefreshWeeklySentiment: () -> Unit,
    onSyncNow: () -> Unit,
    onNavigateToAnalyze: () -> Unit,
    onNavigateToPro: () -> Unit,
    onPracticePattern: (PatternCategory, String) -> Unit
) {
    val cutoffMillis = remember(selectedRangeDays) {
        System.currentTimeMillis() - selectedRangeDays.toLong() * 86_400_000L
    }

    val filteredAnalyses = remember(analyses, selectedThreadFilterId, cutoffMillis) {
        analyses.filter { entry ->
            (selectedThreadFilterId == null || entry.threadId == selectedThreadFilterId) &&
                entry.createdAtMillis >= cutoffMillis
        }
    }

    val pendingCount = remember(threads, analyses) {
        threads.count { it.pendingSync } + analyses.count { it.pendingSync }
    }

    val avgHealth = remember(filteredAnalyses) {
        if (filteredAnalyses.isEmpty()) 0 else filteredAnalyses.map { it.healthScore }.average().roundToInt()
    }
    val avgWarmth = remember(filteredAnalyses) {
        if (filteredAnalyses.isEmpty()) 0 else filteredAnalyses.map { it.warmthScore }.average().roundToInt()
    }
    val avgClarity = remember(filteredAnalyses) {
        if (filteredAnalyses.isEmpty()) 0 else filteredAnalyses.map { it.clarityScore }.average().roundToInt()
    }
    val avgTension = remember(filteredAnalyses) {
        if (filteredAnalyses.isEmpty()) 0 else filteredAnalyses.map { it.tensionScore }.average().roundToInt()
    }

    val patternBreakdown = remember(filteredAnalyses) {
        val grouped = mutableMapOf<PatternCategory, MutableList<Pair<DecryptedAnalysis, PatternEvidence>>>()
        filteredAnalyses.forEach { entry ->
            entry.payload.patternEvidences.forEach { ev ->
                grouped.getOrPut(ev.category) { mutableListOf() }.add(entry to ev)
            }
        }
        grouped.entries.sortedByDescending { it.value.size }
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Relationship Pulse",
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text(
                            text = "Encrypted longitudinal clarity & tone trends",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SyncStatusPill(
                        isOnline = isOnline,
                        pendingCount = pendingCount,
                        onSyncClick = onSyncNow
                    )
                }

                // Thread Filter Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedThreadFilterId == null,
                        onClick = { onSelectThreadFilter(null) },
                        label = { Text("All Conversations") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("filter_all_threads")
                    )
                    threads.forEach { thread ->
                        FilterChip(
                            selected = selectedThreadFilterId == thread.id,
                            onClick = { onSelectThreadFilter(thread.id) },
                            label = { Text(thread.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }

                // Time Range Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(7, 30, 90, 365).forEach { days ->
                        val locked = when (days) {
                            90 -> !planTier.isPro
                            365 -> !planTier.isPlus
                            else -> false
                        }
                        FilterChip(
                            selected = selectedRangeDays == days,
                            onClick = {
                                if (locked) onNavigateToPro() else onSelectRangeDays(days)
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(if (days == 365) "365D Deep-Dive" else "${days}D")
                                    if (locked) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = if (days == 365) "Plus tier feature" else "Pro tier feature",
                                            modifier = Modifier.height(14.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.testTag("range_${days}d_chip")
                        )
                    }
                }
            }
        }

        // Hero Health Ring Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
            ) {
                if (filteredAnalyses.isEmpty()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HealthScoreRing(score = 0, label = "Awaiting Entry")
                        Text(
                            text = "Your private sanctuary is ready",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Analyze a pasted chat, shared message, or screenshot to establish your baseline warmth, clarity, and pattern tracker.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onNavigateToAnalyze,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.testTag("empty_state_analyze_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddComment,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                            Text("Analyze First Conversation")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        HealthScoreRing(
                            score = avgHealth,
                            label = "Health Index"
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricMiniBar("Warmth & Care", avgWarmth, AntiqueGold)
                            MetricMiniBar("Clarity & Directness", avgClarity, CalmSage)
                            MetricMiniBar("Friction & Tension", avgTension, MutedTerracotta)
                        }
                    }
                }
            }
        }

        // Weekly Sentiment Score Line Chart (Room + Vico)
        item {
            WeeklySentimentChartCard(
                uiState = weeklySentimentState,
                seriesMode = weeklySeriesMode,
                onSelectSeriesMode = onSelectWeeklySeriesMode,
                onLogWeeklyCheckIn = onLogWeeklyCheckIn,
                onDeleteWeekEntry = onDeleteWeeklyEntry,
                onRefresh = onRefreshWeeklySentiment,
                modifier = Modifier.widthIn(max = 700.dp)
            )
        }

        // Interactive Canvas Trajectory Chart
        item {
            SentimentTrendChart(
                analyses = filteredAnalyses,
                modifier = Modifier.widthIn(max = 700.dp)
            )
        }

        // Historical Deep-Dive Analysis Card (Pro / Plus)
        item {
            HistoricalDeepDiveCard(
                analyses = filteredAnalyses,
                planTier = planTier,
                onUpgradeClick = onNavigateToPro,
                modifier = Modifier.widthIn(max = 700.dp)
            )
        }

        // Nuanced Pattern Breakdown with Categorized Message Examples
        if (patternBreakdown.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 700.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Communication Patterns Detected",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (planTier.allowsFullPatternEvidence) {
                                "Nuanced dynamics spotted across your message history with verbatim examples."
                            } else {
                                "Top 2 patterns shown on Free Sanctuary. Upgrade to Pro for full taxonomy & verbatim quotes."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val maxCount = patternBreakdown.maxOf { it.value.size }.coerceAtLeast(1)
                        val visiblePatterns = if (planTier.allowsFullPatternEvidence) {
                            patternBreakdown.take(6)
                        } else {
                            patternBreakdown.take(2)
                        }
                        visiblePatterns.forEach { (category, instances) ->
                            val barColor = when (category.defaultValence) {
                                PatternValence.HEALTHY -> CalmSage
                                PatternValence.FRICTION -> AmberOchre
                                PatternValence.RED_FLAG -> MutedTerracotta
                            }
                            val latestSample = instances.firstOrNull()?.second
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${category.title} (${category.defaultValence.label})",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "${instances.size}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = barColor
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { instances.size.toFloat() / maxCount.toFloat() },
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50.dp))
                                )
                                if (latestSample != null && latestSample.quotedExcerpt.isNotBlank()) {
                                    Text(
                                        text = "Example: \"${latestSample.quotedExcerpt}\"",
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

        // Recent Encrypted Analyses History
        if (filteredAnalyses.isNotEmpty()) {
            item {
                Text(
                    text = "Encrypted Conversation History",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 700.dp)
                        .padding(top = 4.dp)
                )
            }
            items(filteredAnalyses, key = { it.id }) { item ->
                Column(modifier = Modifier.widthIn(max = 700.dp)) {
                    AnalysisHistoryItemCard(
                        analysis = item,
                        onPracticePattern = onPracticePattern
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoricalDeepDiveCard(
    analyses: List<DecryptedAnalysis>,
    planTier: PlanTier,
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (planTier.allowsHistoricalDeepDive) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.tertiaryContainer
        ),
        border = BorderStroke(
            1.dp,
            if (planTier.allowsHistoricalDeepDive) MaterialTheme.colorScheme.outline else AntiqueGold
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("historical_deep_dive_card")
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
                Text(
                    text = "Historical Deep-Dive Analysis",
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text(
                        text = if (planTier.isPlus) "Plus 365D" else if (planTier.isPro) "Pro 90D" else "Pro / Plus",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!planTier.allowsHistoricalDeepDive) {
                Text(
                    text = "Unlock longitudinal baseline shifts (early vs. recent warmth, tension trajectory, and recurring trigger patterns) across 90 to 365 days.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Button(
                    onClick = onUpgradeClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("deep_dive_upgrade_button")
                ) {
                    Text("Unlock Deep-Dive History")
                }
            } else if (analyses.size < 2) {
                Text(
                    text = "Analyze at least 2 conversations in this date window to compare baseline warmth and tension shifts over time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val chronological = analyses.sortedBy { it.createdAtMillis }
                val mid = (chronological.size / 2).coerceAtLeast(1)
                val earlier = chronological.take(mid)
                val recent = chronological.drop(mid)
                val warmthDelta = (recent.map { it.warmthScore }.average() - earlier.map { it.warmthScore }.average()).roundToInt()
                val tensionDelta = (recent.map { it.tensionScore }.average() - earlier.map { it.tensionScore }.average()).roundToInt()
                val warmthSign = if (warmthDelta >= 0) "+$warmthDelta" else "$warmthDelta"
                val tensionSign = if (tensionDelta >= 0) "+$tensionDelta" else "$tensionDelta"
                Text(
                    text = "Comparing earlier (${earlier.size}) vs. recent (${recent.size}) conversations: Warmth shifted $warmthSign pts and Tension shifted $tensionSign pts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetricMiniBar(label: String, value: Int, color: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            Text(text = "$value%", style = MaterialTheme.typography.labelSmall, color = color)
        }
        LinearProgressIndicator(
            progress = { (value / 100f).coerceIn(0f, 1f) },
            color = color,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50.dp))
        )
    }
}
