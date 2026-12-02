package com.qingtiao.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.qingtiao.app.AppSnapshot
import com.qingtiao.app.core.state.AppStateStore
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val loadSnapshot: () -> AppSnapshot,
    private val skipLogRepository: SkipLogRepository,
    private val keywordRepository: KeywordRepository,
    private val userId: String,
    monthStartFlow: Flow<Long> = currentMonthStarts(),
    revision: Flow<Long> = AppStateStore.revision,
) : ViewModel() {
    private val stats = monthStartFlow.flatMapLatest { monthStart ->
        skipLogRepository.observeStats(userId, monthStart)
    }

    val uiState = combine(
        revision,
        skipLogRepository.observeLogs(userId, MAX_LOGS),
        stats,
        keywordRepository.observe(userId),
    ) { _, logs, stats, keywords ->
        runCatching {
            val snapshot = loadSnapshot().copy(
                customKeywords = keywords,
                logs = logs,
                monthlySkips = stats.monthly,
                totalSkips = stats.total,
            )
            HomeUiState(isLoading = false, snapshot = snapshot)
        }.getOrElse { error ->
            HomeUiState(
                isLoading = false,
                snapshot = null,
                errorMessage = error.message ?: "读取本地数据失败",
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = runCatching {
            HomeUiState(isLoading = true, snapshot = loadSnapshot())
        }.getOrElse { error ->
            HomeUiState(
                isLoading = true,
                snapshot = null,
                errorMessage = error.message ?: "读取本地数据失败",
            )
        },
    )

    fun refresh() {
        AppStateStore.notifyChanged()
    }

    class Factory(
        private val loadSnapshot: () -> AppSnapshot,
        private val skipLogRepository: SkipLogRepository,
        private val keywordRepository: KeywordRepository,
        private val userId: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(HomeViewModel::class.java)) {
                "Unsupported ViewModel: ${modelClass.name}"
            }
            return HomeViewModel(
                loadSnapshot = loadSnapshot,
                skipLogRepository = skipLogRepository,
                keywordRepository = keywordRepository,
                userId = userId,
            ) as T
        }
    }

    private companion object {
        const val MAX_LOGS = 50

        fun currentMonthStarts(): Flow<Long> = flow {
            while (true) {
                emit(startOfCurrentMonthMillis())
                delay(60_000L)
            }
        }

        fun startOfCurrentMonthMillis(): Long {
            val calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")).apply {
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return calendar.timeInMillis
        }
    }
}
