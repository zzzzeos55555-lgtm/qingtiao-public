package com.qingtiao.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.qingtiao.app.data.local.entity.SkipLogEntity
import kotlinx.coroutines.flow.Flow

data class SkipLogStatsRow(
    val total: Int,
    val monthly: Int,
)

@Dao
interface SkipLogDao {
    @Query("SELECT * FROM skip_logs WHERE userId = :userId ORDER BY occurredAt DESC LIMIT :limit")
    fun observeRecent(userId: String, limit: Int): Flow<List<SkipLogEntity>>

    @Query("SELECT * FROM skip_logs WHERE userId = :userId ORDER BY occurredAt DESC LIMIT :limit")
    suspend fun getRecent(userId: String, limit: Int): List<SkipLogEntity>

    @Query(
        """
        SELECT COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN occurredAt >= :monthStart THEN 1 ELSE 0 END), 0) AS monthly
        FROM skip_logs
        WHERE userId = :userId
        """,
    )
    fun observeStats(userId: String, monthStart: Long): Flow<SkipLogStatsRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(logs: List<SkipLogEntity>)

    @Query("DELETE FROM skip_logs WHERE userId = :userId")
    suspend fun clear(userId: String)
}
