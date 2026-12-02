package com.qingtiao.app.data.repository

import com.qingtiao.app.core.model.CustomKeyword
import com.qingtiao.app.data.local.dao.KeywordDao
import com.qingtiao.app.data.local.entity.toDomain
import com.qingtiao.app.data.local.entity.toEntity
import com.qingtiao.app.domain.repository.KeywordRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

class KeywordRepositoryImpl(
    private val dao: KeywordDao,
) : KeywordRepository {
    override fun observe(userId: String): Flow<List<CustomKeyword>> =
        dao.observe(userId).map { rows -> rows.map { it.toDomain() } }

    override fun current(userId: String): List<CustomKeyword> = runBlocking(Dispatchers.IO) {
        dao.getAll(userId).map { it.toDomain() }
    }

    override suspend fun replaceAll(userId: String, keywords: List<CustomKeyword>) {
        dao.clear(userId)
        if (keywords.isNotEmpty()) {
            val now = System.currentTimeMillis()
            dao.insertAll(keywords.mapIndexed { index, keyword -> keyword.toEntity(userId, index, now) })
        }
    }

    override suspend fun add(userId: String, keyword: CustomKeyword) {
        val nextOrder = dao.getAll(userId).size
        dao.insertAll(listOf(keyword.toEntity(userId, nextOrder, System.currentTimeMillis())))
    }

    override suspend fun delete(userId: String, keywordId: String) {
        dao.delete(userId, keywordId)
    }

    override suspend fun toggle(userId: String, keywordId: String) {
        dao.toggle(userId, keywordId, System.currentTimeMillis())
    }

    override suspend fun clear(userId: String) {
        dao.clear(userId)
    }
}
