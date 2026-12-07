package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.PatternCategory
import com.example.data.model.PatternEvidence
import com.example.data.model.PatternValence
import com.example.ui.theme.AmberOchre
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CalmSage
import com.example.ui.theme.MutedTerracotta
import com.example.ui.theme.SereneCerulean
import com.example.ui.theme.SoftOchreBg
import com.example.ui.theme.SoftSageBg
import com.example.ui.theme.SoftSkyTint
import com.example.ui.theme.SoftTerracottaBg
import kotlin.math.roundToInt

@Composable
fun SyncStatusPill(
    isOnline: Boolean,
    pendingCount: Int,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, label, containerColor) = when {
        !isOnline -> Triple(
            Icons.Outlined.CloudOff,
            if (pendingCount > 0) "Offline Vault • $pendingCount queued" else "Offline Encrypted Vault",
            MaterialTheme.colorScheme.secondaryContainer
        )
        pendingCount > 0 -> Triple(
            Icons.Outlined.CloudSync,
            "Syncing $pendingCount encrypted…",
            MaterialTheme.colorScheme.tertiaryContainer
        )
        else -> Triple(
            Icons.Outlined.CloudDone,
            "E2EE Cloud Synced",
            MaterialTheme.colorScheme.primaryContainer
        )
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(50.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clickable(onClick = onSyncClick)
            .testTag("sync_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun HealthScoreRing(
    score: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    val clamped = score.coerceIn(0, 100)
    val animatedSweep by animateFloatAsState(
        targetValue = (clamped / 100f) * 270f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "health_ring_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val primaryArc = SereneCerulean
    val goldAccent = AntiqueGold

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(152.dp)
    ) {
        Canvas(modifier = Modifier.size(144.dp)) {
            val strokePx = 13.dp.toPx()
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)

            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(primaryArc, goldAccent, primaryArc)
                ),
                startAngle = 135f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$clamped",
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

data class TrendPoint(
    val dayLabel: String,
    val health: Int,
    val warmth: Int,
    val tension: Int
)

@Composable
fun SentimentTrendChart(
    analyses: List<DecryptedAnalysis>,
    modifier: Modifier = Modifier
) {
    val points: List<TrendPoint> = remember(analyses) {
        analyses
            .sortedBy { it.createdAtMillis }
            .groupBy { it.analyzedDay }
            .entries
            .toList()
            .takeLast(14)
            .map { (day, list) ->
                TrendPoint(
                    dayLabel = day.takeLast(5),
                    health = list.map { it.healthScore }.average().roundToInt(),
                    warmth = list.map { it.warmthScore }.average().roundToInt(),
                    tension = list.map { it.tensionScore }.average().roundToInt()
                )
            }
    }

    var selectedIndex by remember(points) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth()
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
                        text = "Tone & Sentiment Trajectory",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Drag across days to inspect Health, Warmth & Tension",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (points.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Run your first conversation check in Analyze to watch tone curves unfold here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                val activePoint = points.getOrNull(selectedIndex) ?: points.last()

                // Scrubber readout banner
                Surface(
                    color = MaterialTheme.colorScheme.secondary,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Date ${activePoint.dayLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LegendMetric("Health", activePoint.health, SereneCerulean)
                            LegendMetric("Warmth", activePoint.warmth, AntiqueGold)
                            LegendMetric("Tension", activePoint.tension, MutedTerracotta)
                        }
                    }
                }

                val gridColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                if (points.size > 1) {
                                    val idx = ((offset.x / size.width) * (points.size - 1))
                                        .roundToInt()
                                        .coerceIn(0, points.lastIndex)
                                    selectedIndex = idx
                                }
                            }
                        }
                        .pointerInput(points) {
                            detectDragGestures { change, _ ->
                                if (points.size > 1) {
                                    val idx = ((change.position.x / size.width) * (points.size - 1))
                                        .roundToInt()
                                        .coerceIn(0, points.lastIndex)
                                    selectedIndex = idx
                                }
                            }
                        }
                ) {
                    val padH = 14.dp.toPx()
                    val padV = 12.dp.toPx()
                    val chartW = (size.width - padH * 2).coerceAtLeast(1f)
                    val chartH = (size.height - padV * 2).coerceAtLeast(1f)

                    // Subtle horizontal guidelines
                    listOf(0.25f, 0.5f, 0.75f).forEach { ratio ->
                        val y = padV + chartH * ratio
                        drawLine(
                            color = gridColor,
                            start = Offset(padH, y),
                            end = Offset(padH + chartW, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    fun xFor(index: Int): Float =
                        if (points.size == 1) padH + chartW / 2f
                        else padH + (index.toFloat() / (points.size - 1)) * chartW

                    fun yFor(score: Int): Float =
                        padV + (1f - (score.coerceIn(0, 100) / 100f)) * chartH

                    fun buildSmoothPath(values: List<Int>): Path {
                        val path = Path()
                        values.forEachIndexed { idx, value ->
                            val pt = Offset(xFor(idx), yFor(value))
                            if (idx == 0) {
                                path.moveTo(pt.x, pt.y)
                            } else {
                                val prev = Offset(xFor(idx - 1), yFor(values[idx - 1]))
                                val midX = (prev.x + pt.x) / 2f
                                path.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                            }
                        }
                        return path
                    }

                    val healthValues = points.map { it.health }
                    val warmthValues = points.map { it.warmth }
                    val tensionValues = points.map { it.tension }

                    val healthPath = buildSmoothPath(healthValues)
                    val areaPath = Path().apply {
                        addPath(healthPath)
                        lineTo(xFor(points.lastIndex), padV + chartH)
                        lineTo(xFor(0), padV + chartH)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                SereneCerulean.copy(alpha = 0.25f),
                                Color.Transparent
                            )
                        )
                    )

                    drawPath(
                        path = buildSmoothPath(tensionValues),
                        color = MutedTerracotta.copy(alpha = 0.75f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = buildSmoothPath(warmthValues),
                        color = AntiqueGold,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = healthPath,
                        color = SereneCerulean,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Active scrubber line & dot
                    val activeX = xFor(selectedIndex)
                    val activeY = yFor(activePoint.health)
                    drawLine(
                        color = AntiqueGold.copy(alpha = 0.55f),
                        start = Offset(activeX, padV),
                        end = Offset(activeX, padV + chartH),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 7.dp.toPx(),
                        center = Offset(activeX, activeY)
                    )
                    drawCircle(
                        color = SereneCerulean,
                        radius = 4.5.dp.toPx(),
                        center = Offset(activeX, activeY)
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendMetric(label: String, value: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            color = color,
            shape = RoundedCornerShape(50.dp),
            modifier = Modifier.size(8.dp)
        ) {}
        Text(
            text = "$label $value",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondary
        )
    }
}

@Composable
fun PatternEvidenceCard(
    evidence: PatternEvidence,
    onPracticeClick: ((PatternCategory, String) -> Unit)? = null
) {
    val (badgeBg, badgeInk) = when (evidence.valence) {
        PatternValence.HEALTHY -> SoftSageBg to CalmSage
        PatternValence.FRICTION -> SoftOchreBg to AmberOchre
        PatternValence.RED_FLAG -> SoftTerracottaBg to MutedTerracotta
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = evidence.category.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text(
                        text = "${evidence.valence.label} • ${evidence.severity}",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeInk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (evidence.quotedExcerpt.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FormatQuote,
                            contentDescription = "Quoted message example",
                            tint = AntiqueGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "\"${evidence.quotedExcerpt}\"",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSecondary
                        )
                    }
                }
            }

            if (evidence.dynamicExplanation.isNotBlank()) {
                Text(
                    text = evidence.dynamicExplanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (evidence.constructiveShift.isNotBlank()) {
                Surface(
                    color = SoftSkyTint.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Habit Shift: ${evidence.constructiveShift}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (onPracticeClick != null && evidence.valence != PatternValence.HEALTHY) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .clickable { onPracticeClick(evidence.category, evidence.quotedExcerpt) }
                        .testTag("practice_pattern_${evidence.category.name}")
                ) {
                    Text(
                        text = "Practice Habit Exercise →",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AnalysisHistoryItemCard(
    analysis: DecryptedAnalysis,
    onPracticePattern: (PatternCategory, String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .testTag("history_card_${analysis.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${analysis.threadLabel} • ${analysis.primaryTone}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${analysis.analyzedDay} • ${analysis.inputSource.label}${if (analysis.pendingSync) " • Queued offline" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        Text(
                            text = "${analysis.healthScore}/100",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse details" else "Expand details"
                    )
                }
            }

            Text(
                text = analysis.payload.summaryFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (analysis.payload.rawMessageExcerpt.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Encrypted Excerpt:\n${analysis.payload.rawMessageExcerpt}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    analysis.payload.patternEvidences.forEach { evidence ->
                        PatternEvidenceCard(
                            evidence = evidence,
                            onPracticeClick = onPracticePattern
                        )
                    }
                }
            }
        }
    }
}
