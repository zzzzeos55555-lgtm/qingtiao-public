package com.qingtiao.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.qingtiao.app.core.model.CustomKeyword
import com.qingtiao.app.core.model.SkipLog
import com.qingtiao.app.data.migration.LegacyPreferencesMigrator
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import com.qingtiao.app.domain.repository.SkipLogStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyPreferencesMigratorTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefsName = "qingtiao_account_migration-test"
    private lateinit var skipLogs: RecordingSkipLogRepository
    private lateinit var keywords: RecordingKeywordRepository

    @Before
    fun setUp() {
        context.deleteSharedPreferences(prefsName)
        skipLogs = RecordingSkipLogRepository()
        keywords = RecordingKeywordRepository()
    }

    @After
    fun tearDown() {
        context.deleteSharedPreferences(prefsName)
    }

    @Test
    fun legacyJsonIsCopiedOnceWithoutDuplicates() = runBlocking {
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString(
                "skip_logs",
                """[{"id":101,"appName":"Legacy","packageName":"com.legacy","keyword":"跳过","timestamp":101,"client_event_id":"event-1"}]""",
            )
            .putString(
                "custom_keywords",
                """[{"id":"kw-1","text":"关闭","enabled":true}]""",
            )
            .commit()

        val migrator = LegacyPreferencesMigrator(context, skipLogs, keywords)
        migrator.migrate()
        migrator.migrate()

        assertEquals(1, skipLogs.inserted.size)
        assertEquals("migration-test", skipLogs.inserted.single().first)
        assertEquals("event-1", skipLogs.inserted.single().second.clientEventId)
        assertEquals(1, keywords.inserted.size)
        assertEquals("关闭", keywords.inserted.single().second.text)
    }
}

private class RecordingSkipLogRepository : SkipLogRepository {
    val inserted = mutableListOf<Pair<String, SkipLog>>()

    override fun observeLogs(userId: String, limit: Int): Flow<List<SkipLog>> = MutableStateFlow(emptyList())
    override fun observeStats(userId: String, monthStart: Long): Flow<SkipLogStats> = MutableStateFlow(SkipLogStats(0, 0))
    override fun currentLogs(userId: String, limit: Int): List<SkipLog> = emptyList()

    override suspend fun insert(userId: String, log: SkipLog) {
        inserted += userId to log
    }

    override suspend fun insertAll(userId: String, logs: List<SkipLog>) {
        logs.forEach { inserted += userId to it }
    }

    override suspend fun clear(userId: String) = Unit
}

private class RecordingKeywordRepository : KeywordRepository {
    val inserted = mutableListOf<Pair<String, CustomKeyword>>()

    override fun observe(userId: String): Flow<List<CustomKeyword>> = MutableStateFlow(emptyList())
    override fun current(userId: String): List<CustomKeyword> = emptyList()

    override suspend fun replaceAll(userId: String, keywords: List<CustomKeyword>) {
        keywords.forEach { inserted += userId to it }
    }

    override suspend fun add(userId: String, keyword: CustomKeyword) = Unit
    override suspend fun delete(userId: String, keywordId: String) = Unit
    override suspend fun toggle(userId: String, keywordId: String) = Unit
    override suspend fun clear(userId: String) = Unit
}
