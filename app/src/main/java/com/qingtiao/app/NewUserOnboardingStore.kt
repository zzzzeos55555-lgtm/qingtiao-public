package com.qingtiao.app

import android.content.Context

/** Local onboarding state. */
object NewUserOnboardingStore {
    private const val PREFS_NAME = "new_user_onboarding"
    private const val KEY_PREFIX = "pending_v2_"

    fun markPending(context: Context, userId: String?) {
        if (userId.isNullOrBlank()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PREFIX + userId, true)
            .apply()
    }

    fun isPending(context: Context, userId: String?): Boolean {
        if (userId.isNullOrBlank()) return false
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PREFIX + userId, false)
    }

    fun complete(context: Context, userId: String?) {
        if (userId.isNullOrBlank()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PREFIX + userId)
            .apply()
    }
}
