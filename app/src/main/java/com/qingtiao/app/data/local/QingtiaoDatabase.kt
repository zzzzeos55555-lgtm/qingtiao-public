package com.qingtiao.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.qingtiao.app.data.local.dao.KeywordDao
import com.qingtiao.app.data.local.dao.SkipLogDao
import com.qingtiao.app.data.local.entity.KeywordEntity
import com.qingtiao.app.data.local.entity.SkipLogEntity

@Database(
    entities = [SkipLogEntity::class, KeywordEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class QingtiaoDatabase : RoomDatabase() {
    abstract fun skipLogDao(): SkipLogDao
    abstract fun keywordDao(): KeywordDao
}
