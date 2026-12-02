package com.qingtiao.app.domain.repository

import com.qingtiao.app.core.model.CustomKeyword
import kotlinx.coroutines.flow.Flow

interface KeywordRepository {
    fun observe(userId: String): Flow<List<CustomKeyword>>
    fun current(userId: String): List<CustomKeyword>
    suspend fun replaceAll(userId: String, keywords: List<CustomKeyword>)
    suspend fun add(userId: String, keyword: CustomKeyword)
    suspend fun delete(userId: String, keywordId: String)
    suspend fun toggle(userId: String, keywordId: String)
    suspend fun clear(userId: String)
}
