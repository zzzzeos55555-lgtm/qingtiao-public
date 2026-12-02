package com.qingtiao.app.app

import android.content.Context
import androidx.room.Room
import com.qingtiao.app.data.local.QingtiaoDatabase
import com.qingtiao.app.data.migration.LegacyPreferencesMigrator
import com.qingtiao.app.data.repository.KeywordRepositoryImpl
import com.qingtiao.app.data.repository.SkipLogRepositoryImpl
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: QingtiaoDatabase = Room.databaseBuilder(
        appContext,
        QingtiaoDatabase::class.java,
        DATABASE_NAME,
    ).build()

    val skipLogRepository: SkipLogRepository = SkipLogRepositoryImpl(database.skipLogDao())
    val keywordRepository: KeywordRepository = KeywordRepositoryImpl(database.keywordDao())

    fun migrateLegacyData() {
        runBlocking(Dispatchers.IO) {
            LegacyPreferencesMigrator(
                context = appContext,
                skipLogRepository = skipLogRepository,
                keywordRepository = keywordRepository,
            ).migrate()
        }
    }

    private companion object {
        const val DATABASE_NAME = "qingtiao.db"
    }
}
