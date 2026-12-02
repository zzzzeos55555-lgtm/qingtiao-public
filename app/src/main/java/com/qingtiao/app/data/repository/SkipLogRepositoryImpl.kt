package com.qingtiao.app.data.repository

import com.qingtiao.app.core.model.SkipLog
import com.qingtiao.app.data.local.dao.SkipLogDao
import com.qingtiao.app.data.local.entity.toDomain
import com.qingtiao.app.data.local.entity.toEntity
import com.qingtiao.app.domain.repository.SkipLogRepository
import com.qingtiao.app.domain.repository.SkipLogStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

class SkipLogRepositoryImpl(
    private val dao: SkipLogDao,
) : SkipLogRepository {
    override fun observeLogs(userId: String, limit: Int): Flow<List<SkipLog>> =
        dao.observeRecent(userId, limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeStats(userId: String, monthStart: Long): Flow<SkipLogStats> =
        dao.observeStats(userId, monthStart).map { row -> SkipLogStats(total = row.total, monthly = row.monthly) }

    override fun currentLogs(userId: String, limit: Int): List<SkipLog> = runBlocking(Dispatchers.IO) {
        dao.getRecent(userId, limit).map { it.toDomain() }
    }

    override suspend fun insert(userId: String, log: SkipLog) {
        dao.insertAll(listOf(log.toEntity(userId)))
    }

    override suspend fun insertAll(userId: String, logs: List<SkipLog>) {
        if (logs.isEmpty()) return
        dao.insertAll(logs.map { it.toEntity(userId) })
    }

    override suspend fun clear(userId: String) {
        dao.clear(userId)
    }
}
