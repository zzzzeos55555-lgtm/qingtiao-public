package com.qingtiao.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.qingtiao.app.data.local.entity.KeywordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface KeywordDao {
    @Query("SELECT * FROM custom_keywords WHERE userId = :userId ORDER BY sortOrder ASC")
    fun observe(userId: String): Flow<List<KeywordEntity>>

    @Query("SELECT * FROM custom_keywords WHERE userId = :userId ORDER BY sortOrder ASC")
    suspend fun getAll(userId: String): List<KeywordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(keywords: List<KeywordEntity>)

    @Query("DELETE FROM custom_keywords WHERE userId = :userId")
    suspend fun clear(userId: String)

    @Query("DELETE FROM custom_keywords WHERE userId = :userId AND id = :keywordId")
    suspend fun delete(userId: String, keywordId: String)

    @Query(
        """
        UPDATE custom_keywords
        SET enabled = CASE WHEN enabled = 1 THEN 0 ELSE 1 END,
            updatedAt = :updatedAt
        WHERE userId = :userId AND id = :keywordId
        """,
    )
    suspend fun toggle(userId: String, keywordId: String, updatedAt: Long)
}
