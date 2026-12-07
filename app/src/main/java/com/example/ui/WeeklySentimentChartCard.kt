package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingFlat
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.WeeklyBucketHelper
import com.example.data.local.WeeklySentimentEntity
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.CalmSage
import com.example.ui.theme.MutedTerracotta
import com.example.ui.theme.SereneCerulean
import com.example.ui.theme.SoftSageBg
import com.example.ui.theme.SoftTerracottaBg
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.common.data.ExtraStore
import kotlin.math.roundToInt

private val WeekLabelsExtraKey = ExtraStore.Key<List<String>>()

@Composable
fun WeeklySentimentChartCard(
    uiState: WeeklySentimentUiState,
    seriesMode: WeeklySeriesMode,
    onSelectSeriesMode: (WeeklySeriesMode) -> Unit,
    onLogWeeklyCheckIn: (
        sentimentScore: Float,
        warmthScore: Float,
        tensionScore: Float,
        weeksAgo: Int,
        dominantTone: String
    ) -> Unit,
    onDeleteWeekEntry: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCheckInDialog by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_sentiment_chart_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Weekly Sentiment Scores",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Room-backed weekly trajectory via Vico",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("refresh_weekly_sentiment_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Sync weekly scores from conversation history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { showCheckInDialog = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_weekly_checkin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddChart,
                            contentDescription = "Log weekly sentiment check-in",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Check-In")
                    }
                }
            }

            when (uiState) {
                is WeeklySentimentUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = SereneCerulean,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                is WeeklySentimentUiState.Error -> {
                    Surface(
                        color = SoftTerracottaBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedTerracotta,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                is WeeklySentimentUiState.Success -> {
                    if (uiState.weeks.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No weekly sentiment points recorded yet.",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondary
                                )
                                Text(
                                    text = "Analyzed conversations automatically populate each week here, or you can log a weekly reflection check-in right now.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { showCheckInDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("empty_weekly_checkin_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AddChart,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Record Weekly Score")
                                }
                            }
                        }
                    } else {
                        WeeklyKpiRow(
                            latestScore = uiState.latestScore,
                            delta = uiState.weekOverWeekDelta,
                            multiWeekAverage = uiState.multiWeekAverage
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WeeklySeriesMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = seriesMode == mode,
                                    onClick = { onSelectSeriesMode(mode) },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("weekly_mode_${mode.name}")
                                )
                            }
                        }

                        VicoWeeklyLineChart(
                            weeks = uiState.weeks,
                            showWarmthLine = seriesMode == WeeklySeriesMode.SENTIMENT_AND_WARMTH,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                                .testTag("vico_weekly_line_chart")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WeeklySeriesLegendItem("Sentiment", SereneCerulean)
                            if (seriesMode == WeeklySeriesMode.SENTIMENT_AND_WARMTH) {
                                WeeklySeriesLegendItem("Warmth", AntiqueGold)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.weeks.forEach { week ->
                                WeeklyBreakdownChip(
                                    week = week,
                                    onDelete = if (week.isManualCheckIn) {
                                        { onDeleteWeekEntry(week.weekKey) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCheckInDialog) {
        WeeklyCheckInDialog(
            onDismiss = { showCheckInDialog = false },
            onSave = { sentiment, warmth, tension, weeksAgo, tone ->
                onLogWeeklyCheckIn(sentiment, warmth, tension, weeksAgo, tone)
                showCheckInDialog = false
            }
        )
    }
}

@Composable
private fun VicoWeeklyLineChart(
    weeks: List<WeeklySentimentEntity>,
    showWarmthLine: Boolean,
    modifier: Modifier = Modifier
) {
    val modelProducer = remember { CartesianChartModelProducer() }
    val weekLabels = remember(weeks) { weeks.map { it.weekLabel } }

    LaunchedEffect(weeks, showWarmthLine) {
        if (weeks.isEmpty()) return@LaunchedEffect
        val xValues = weeks.indices.map { it.toFloat() }
        val sentimentY = weeks.map { it.averageSentimentScore }
        val warmthY = weeks.map { it.averageWarmthScore }

        modelProducer.runTransaction {
            lineSeries {
                series(x = xValues, y = sentimentY)
                if (showWarmthLine) {
                    series(x = xValues, y = warmthY)
                }
            }
            extras { store ->
                store[WeekLabelsExtraKey] = weekLabels
            }
        }
    }

    val bottomValueFormatter = remember {
        CartesianValueFormatter { context, x, _ ->
            val labels = context.model.extraStore.getOrNull(WeekLabelsExtraKey).orEmpty()
            labels.getOrElse(x.roundToInt()) { "" }
        }
    }

    val startValueFormatter = remember {
        CartesianValueFormatter { _, value, _ ->
            "${value.roundToInt()}"
        }
    }

    val sentimentLine = LineCartesianLayer.rememberLine(
        fill = LineCartesianLayer.LineFill.single(fill(SereneCerulean)),
        areaFill = LineCartesianLayer.AreaFill.single(fill(SereneCerulean.copy(alpha = 0.16f)))
    )
    val warmthLine = LineCartesianLayer.rememberLine(
        fill = LineCartesianLayer.LineFill.single(fill(AntiqueGold))
    )

    val lineLayer = rememberLineCartesianLayer(
        lineProvider = if (showWarmthLine) {
            LineCartesianLayer.LineProvider.series(sentimentLine, warmthLine)
        } else {
            LineCartesianLayer.LineProvider.series(sentimentLine)
        },
        rangeProvider = remember { CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = 100.0) }
    )

    CartesianChartHost(
        chart = rememberCartesianChart(
            lineLayer,
            startAxis = VerticalAxis.rememberStart(
                valueFormatter = startValueFormatter
            ),
            bottomAxis = HorizontalAxis.rememberBottom(
                valueFormatter = bottomValueFormatter
            )
        ),
        modelProducer = modelProducer,
        modifier = modifier
    )
}

@Composable
private fun WeeklyKpiRow(
    latestScore: Float?,
    delta: Float?,
    multiWeekAverage: Float?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondary,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "Latest Week",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = latestScore?.let { "${it.roundToInt()}/100" } ?: "--",
                    style = MaterialTheme.typography.titleMedium,
                    color = SereneCerulean
                )
            }
        }

        val (deltaBg, deltaInk, deltaIcon) = when {
            delta == null -> Triple(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Outlined.TrendingFlat)
            delta >= 0.5f -> Triple(SoftSageBg, CalmSage, Icons.Outlined.TrendingUp)
            delta <= -0.5f -> Triple(SoftTerracottaBg, MutedTerracotta, Icons.Outlined.TrendingDown)
            else -> Triple(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Outlined.TrendingFlat)
        }

        Surface(
            color = deltaBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "Week Delta",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = deltaIcon,
                        contentDescription = null,
                        tint = deltaInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = delta?.let {
                            val rounded = it.roundToInt()
                            if (rounded > 0) "+$rounded" else "$rounded"
                        } ?: "Baseline",
                        style = MaterialTheme.typography.titleMedium,
                        color = deltaInk
                    )
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.secondary,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "Avg Score",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = multiWeekAverage?.let { "${it.roundToInt()}/100" } ?: "--",
                    style = MaterialTheme.typography.titleMedium,
                    color = AntiqueGold
                )
            }
        }
    }
}

@Composable
private fun WeeklySeriesLegendItem(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            color = color,
            shape = RoundedCornerShape(50.dp),
            modifier = Modifier.size(10.dp)
        ) {}
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WeeklyBreakdownChip(
    week: WeeklySentimentEntity,
    onDelete: (() -> Unit)?
) {
    Surface(
        color = MaterialTheme.colorScheme.secondary,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = if (onDelete != null) 4.dp else 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column {
                Text(
                    text = "${week.weekLabel} • ${week.averageSentimentScore.roundToInt()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondary
                )
                Text(
                    text = if (week.isManualCheckIn) "${week.dominantTone} • Check-in" else "${week.conversationCount} chat(s) • ${week.dominantTone}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Remove ${week.weekLabel} check-in",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyCheckInDialog(
    onDismiss: () -> Unit,
    onSave: (sentiment: Float, warmth: Float, tension: Float, weeksAgo: Int, tone: String) -> Unit
) {
    var sentiment by remember { mutableFloatStateOf(78f) }
    var warmth by remember { mutableFloatStateOf(80f) }
    var tension by remember { mutableFloatStateOf(24f) }
    var weeksAgo by remember { mutableIntStateOf(0) }
    var toneLabel by remember { mutableStateOf("Calm & Connected") }

    val weekOptions = remember {
        listOf(0, 1, 2, 3).map { offset ->
            val info = WeeklyBucketHelper.bucketForWeeksAgo(offset)
            offset to (if (offset == 0) "This Week (${info.weekLabel})" else "-${offset}w (${info.weekLabel})")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Weekly Sentiment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select week",
                    style = MaterialTheme.typography.labelMedium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    weekOptions.forEach { (offset, label) ->
                        FilterChip(
                            selected = weeksAgo == offset,
                            onClick = { weeksAgo = offset },
                            label = { Text(label) }
                        )
                    }
                }

                Text(
                    text = "Sentiment Score: ${sentiment.roundToInt()}/100",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = sentiment,
                    onValueChange = { sentiment = it },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = SereneCerulean,
                        activeTrackColor = SereneCerulean
                    ),
                    modifier = Modifier.testTag("weekly_sentiment_slider")
                )

                Text(
                    text = "Warmth Score: ${warmth.roundToInt()}/100",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = warmth,
                    onValueChange = { warmth = it },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = AntiqueGold,
                        activeTrackColor = AntiqueGold
                    )
                )

                OutlinedTextField(
                    value = toneLabel,
                    onValueChange = { toneLabel = it },
                    label = { Text("Dominant Tone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(sentiment, warmth, tension, weeksAgo, toneLabel) },
                modifier = Modifier.testTag("save_weekly_checkin_button")
            ) {
                Text("Save to Room")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
