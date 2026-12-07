package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.WeeklySentimentEntity
import com.example.data.local.WeeklySentimentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface WeeklySentimentUiState {
    data object Loading : WeeklySentimentUiState
    data class Success(
        val weeks: List<WeeklySentimentEntity>,
        val latestScore: Float?,
        val weekOverWeekDelta: Float?,
        val multiWeekAverage: Float?
    ) : WeeklySentimentUiState

    data class Error(val message: String) : WeeklySentimentUiState
}

enum class WeeklySeriesMode(val label: String) {
    SENTIMENT_AND_WARMTH("Sentiment & Warmth"),
    SENTIMENT_ONLY("Sentiment Only")
}

class WeeklySentimentViewModel(
    private val repository: WeeklySentimentRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _seriesMode = MutableStateFlow(WeeklySeriesMode.SENTIMENT_AND_WARMTH)
    val seriesMode: StateFlow<WeeklySeriesMode> = _seriesMode.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    val uiState: StateFlow<WeeklySentimentUiState> = repository
        .observeWeeklySentiments(currentUserId)
        .map<List<WeeklySentimentEntity>, WeeklySentimentUiState> { weeks ->
            val ordered = weeks.sortedBy { it.weekStartMillis }.takeLast(12)
            val latest = ordered.lastOrNull()?.averageSentimentScore
            val previous = if (ordered.size >= 2) ordered[ordered.size - 2].averageSentimentScore else null
            val delta = if (latest != null && previous != null) latest - previous else null
            val avgAll = if (ordered.isNotEmpty()) {
                ordered.map { it.averageSentimentScore.toDouble() }.average().toFloat()
            } else {
                null
            }
            WeeklySentimentUiState.Success(
                weeks = ordered,
                latestScore = latest,
                weekOverWeekDelta = delta,
                multiWeekAverage = avgAll
            )
        }
        .catch { err ->
            if (err is CancellationException) throw err
            emit(WeeklySentimentUiState.Error(err.localizedMessage ?: "Unable to load weekly sentiment scores."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = WeeklySentimentUiState.Loading
        )

    init {
        viewModelScope.launch {
            repository.observeAnalysesForSync(currentUserId)
                .catch { err ->
                    if (err is CancellationException) throw err
                }
                .collectLatest {
                    repository.syncWeeksFromAnalyses(currentUserId)
                }
        }
    }

    fun setSeriesMode(mode: WeeklySeriesMode) {
        _seriesMode.value = mode
    }

    fun logWeeklyCheckIn(
        sentimentScore: Float,
        warmthScore: Float,
        tensionScore: Float,
        weeksAgo: Int,
        dominantTone: String
    ) {
        viewModelScope.launch {
            try {
                val saved = repository.recordWeeklyCheckIn(
                    userId = currentUserId,
                    weeksAgo = weeksAgo,
                    sentimentScore = sentimentScore,
                    warmthScore = warmthScore,
                    tensionScore = tensionScore,
                    dominantTone = dominantTone
                )
                _actionMessage.value = "Saved weekly score (${saved.averageSentimentScore.toInt()}/100) for ${saved.weekLabel}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionMessage.value = e.localizedMessage ?: "Failed to record weekly check-in."
            }
        }
    }

    fun deleteWeekEntry(weekKey: String) {
        viewModelScope.launch {
            try {
                repository.deleteWeekScore(currentUserId, weekKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionMessage.value = e.localizedMessage ?: "Could not delete weekly entry."
            }
        }
    }

    fun refreshFromAnalyses() {
        viewModelScope.launch {
            try {
                repository.syncWeeksFromAnalyses(currentUserId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionMessage.value = e.localizedMessage ?: "Refresh failed."
            }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5000L
    }
}
