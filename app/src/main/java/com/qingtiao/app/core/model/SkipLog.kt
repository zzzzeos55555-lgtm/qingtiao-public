package com.qingtiao.app.core.model

data class SkipLog(
    val id: Long,
    val appName: String,
    val packageName: String,
    val keyword: String,
    val timestamp: Long,
    val clientEventId: String = "",
)
