package com.qingtiao.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.qingtiao.app.core.model.CustomKeyword

@Entity(
    tableName = "custom_keywords",
    primaryKeys = ["userId", "id"],
    indices = [Index(value = ["userId", "sortOrder"])],
)
data class KeywordEntity(
    val userId: String,
    val id: String,
    val text: String,
    val enabled: Boolean,
    val sortOrder: Int,
    val updatedAt: Long,
)

fun KeywordEntity.toDomain(): CustomKeyword = CustomKeyword(
    id = id,
    text = text,
    enabled = enabled,
)

fun CustomKeyword.toEntity(userId: String, sortOrder: Int, updatedAt: Long): KeywordEntity = KeywordEntity(
    userId = userId,
    id = id,
    text = text,
    enabled = enabled,
    sortOrder = sortOrder,
    updatedAt = updatedAt,
)
