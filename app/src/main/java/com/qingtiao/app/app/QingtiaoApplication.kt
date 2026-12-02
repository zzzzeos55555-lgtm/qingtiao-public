package com.qingtiao.app.app

import android.app.Application

class QingtiaoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.migrateLegacyData()
    }
}
