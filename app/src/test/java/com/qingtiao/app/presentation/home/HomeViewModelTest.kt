package com.qingtiao.app.presentation.home

import com.qingtiao.app.AppSnapshot
import com.qingtiao.app.MatchRules
import com.qingtiao.app.core.model.CustomKeyword
import com.qingtiao.app.core.model.SkipLog
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import com.qingtiao.app.domain.repository.SkipLogStats
import com.qingtiao.app.testsupport.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun roomLogsAndKeywordsOverrideLegacySnapshotData() = runTest {
        val roomLog = SkipLog(
            id = 2L,
            appName = "Room App",
            packageName = "com.room.app",
            keyword = "跳过",
            timestamp = 200L,
        )
        val roomKeyword = CustomKeyword(id = "kw-room", text = "关闭", enabled = false)
        val skipRepository = FakeSkipLogRepository(
            logs = listOf(roomLog),
            stats = SkipLogStats(total = 8, monthly = 3),
        )
        val keywordRepository = FakeKeywordRepository(listOf(roomKeyword))
        val viewModel = HomeViewModel(
            loadSnapshot = { legacySnapshot() },
            skipLogRepository = skipRepository,
            keywordRepository = keywordRepository,
            userId = "user-1",
            monthStartFlow = flowOf(100L),
            revision = MutableStateFlow(1L),
        )

        val state = viewModel.uiState.first { !it.isLoading }

        assertEquals(8, state.snapshot?.totalSkips)
        assertEquals(3, state.snapshot?.monthlySkips)
        assertEquals(listOf(roomLog), state.snapshot?.logs)
        assertEquals(listOf(roomKeyword), state.snapshot?.customKeywords)
    }

    @Test
    fun repositoryFailureBecomesUiErrorInsteadOfCrashing() = runTest {
        val viewModel = HomeViewModel(
            loadSnapshot = { error("database unavailable") },
            skipLogRepository = FakeSkipLogRepository(),
            keywordRepository = FakeKeywordRepository(),
            userId = "user-1",
            monthStartFlow = flowOf(100L),
            revision = MutableStateFlow(1L),
        )

        val state = viewModel.uiState.first { !it.isLoading }

        assertEquals("database unavailable", state.errorMessage)
        assertEquals(null, state.snapshot)
    }

    private fun legacySnapshot() = AppSnapshot(
        serviceEnabled = true,
        customKeywords = listOf(CustomKeyword(id = "legacy", text = "旧关键词")),
        rules = MatchRules(),
        logs = listOf(
            SkipLog(
                id = 1L,
                appName = "Legacy App",
                packageName = "com.legacy.app",
                keyword = "跳过",
                timestamp = 100L,
            ),
        ),
        monthlySkips = 1,
        totalSkips = 1,
    )
}

private class FakeSkipLogRepository(
    logs: List<SkipLog> = emptyList(),
    stats: SkipLogStats = SkipLogStats(total = 0, monthly = 0),
) : SkipLogRepository {
    private val logs = MutableStateFlow(logs)
    private val stats = MutableStateFlow(stats)

    override fun observeLogs(userId: String, limit: Int): Flow<List<SkipLog>> = logs
    override fun observeStats(userId: String, monthStart: Long): Flow<SkipLogStats> = stats
    override fun currentLogs(userId: String, limit: Int): List<SkipLog> = logs.value

    override suspend fun insert(userId: String, log: SkipLog) {
        logs.value = listOf(log) + logs.value
        stats.value = stats.value.copy(total = stats.value.total + 1, monthly = stats.value.monthly + 1)
    }

    override suspend fun insertAll(userId: String, logs: List<SkipLog>) {
        this.logs.value = logs + this.logs.value
    }

    override suspend fun clear(userId: String) {
        logs.value = emptyList()
        stats.value = SkipLogStats(0, 0)
    }
}

private class FakeKeywordRepository(
    initial: List<CustomKeyword> = emptyList(),
) : KeywordRepository {
    private val keywords = MutableStateFlow(initial)

    override fun observe(userId: String): Flow<List<CustomKeyword>> = keywords
    override fun current(userId: String): List<CustomKeyword> = keywords.value

    override suspend fun replaceAll(userId: String, keywords: List<CustomKeyword>) {
        this.keywords.value = keywords
    }

    override suspend fun add(userId: String, keyword: CustomKeyword) {
        keywords.value = keywords.value + keyword
    }

    override suspend fun delete(userId: String, keywordId: String) {
        keywords.value = keywords.value.filterNot { it.id == keywordId }
    }

    override suspend fun toggle(userId: String, keywordId: String) {
        keywords.value = keywords.value.map {
            if (it.id == keywordId) it.copy(enabled = !it.enabled) else it
        }
    }

    override suspend fun clear(userId: String) {
        keywords.value = emptyList()
    }
}


