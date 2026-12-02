package com.qingtiao.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.qingtiao.app.data.local.entity.KeywordEntity
import com.qingtiao.app.data.local.entity.SkipLogEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QingtiaoDatabaseTest {
    private lateinit var database: QingtiaoDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, QingtiaoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun skipLogsAreIsolatedByUserAndStatsAreCalculated() = runBlocking {
        val dao = database.skipLogDao()
        dao.insertAll(
            listOf(
                SkipLogEntity("user-a", 1L, "A", "com.a", "跳过", 1_000L, "a-1"),
                SkipLogEntity("user-a", 2L, "A", "com.a", "跳过", 2_000L, "a-2"),
                SkipLogEntity("user-b", 3L, "B", "com.b", "跳过", 3_000L, "b-1"),
            ),
        )

        val recent = dao.getRecent("user-a", 50)
        val stats = dao.observeStats("user-a", 1_500L).first()

        assertEquals(listOf(2L, 1L), recent.map { it.id })
        assertEquals(2, stats.total)
        assertEquals(1, stats.monthly)
    }

    @Test
    fun keywordsCanBeToggledAndDeletedPerUser() = runBlocking {
        val dao = database.keywordDao()
        dao.insertAll(
            listOf(
                KeywordEntity("user-a", "kw-1", "关闭", true, 0, 1L),
                KeywordEntity("user-b", "kw-2", "skip", true, 0, 1L),
            ),
        )

        dao.toggle("user-a", "kw-1", 2L)

        assertEquals(false, dao.getAll("user-a").single().enabled)
        assertEquals(true, dao.getAll("user-b").single().enabled)

        dao.delete("user-a", "kw-1")

        assertEquals(emptyList<KeywordEntity>(), dao.getAll("user-a"))
        assertEquals(1, dao.getAll("user-b").size)
    }
}
