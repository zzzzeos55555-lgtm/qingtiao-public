package com.qingtiao.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import com.qingtiao.app.core.model.SkipLog

@Entity(
    tableName = "skip_logs",
    primaryKeys = ["userId", "id"],
    indices = [
        Index(value = ["userId", "occurredAt"]),
        Index(value = ["userId", "clientEventId"]),
    ],
)
data class SkipLogEntity(
    val userId: String,
    val id: Long,
    val appName: String,
    val packageName: String,
    val keyword: String,
    val occurredAt: Long,
    val clientEventId: String,
)

fun SkipLogEntity.toDomain(): SkipLog = SkipLog(
    id = id,
    appName = appName,
    packageName = packageName,
    keyword = keyword,
    timestamp = occurredAt,
    clientEventId = clientEventId,
)

fun SkipLog.toEntity(userId: String): SkipLogEntity = SkipLogEntity(
    userId = userId,
    id = id,
    appName = appName,
    packageName = packageName,
    keyword = keyword,
    occurredAt = timestamp,
    clientEventId = clientEventId,
)
