package com.qingtiao.app.domain.repository

import com.qingtiao.app.core.model.SkipLog
import kotlinx.coroutines.flow.Flow

data class SkipLogStats(
    val total: Int,
    val monthly: Int,
)

interface SkipLogRepository {
    fun observeLogs(userId: String, limit: Int = 50): Flow<List<SkipLog>>
    fun observeStats(userId: String, monthStart: Long): Flow<SkipLogStats>
    fun currentLogs(userId: String, limit: Int = 50): List<SkipLog>
    suspend fun insert(userId: String, log: SkipLog)
    suspend fun insertAll(userId: String, logs: List<SkipLog>)
    suspend fun clear(userId: String)
}
