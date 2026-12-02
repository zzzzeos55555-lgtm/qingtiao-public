package com.qingtiao.app.data.migration

import android.content.Context
import android.content.SharedPreferences
import com.qingtiao.app.core.model.CustomKeyword
import com.qingtiao.app.core.model.SkipLog
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import java.io.File
import org.json.JSONArray

/**
 * One-time copy from the legacy SharedPreferences JSON stores into Room.
 *
 * The legacy values are intentionally left in place. That makes this migration
 * idempotent and gives the app a read-only rollback path while the new data layer
 * is being rolled out.
 */
class LegacyPreferencesMigrator(
    private val context: Context,
    private val skipLogRepository: SkipLogRepository,
    private val keywordRepository: KeywordRepository,
) {
    suspend fun migrate() {
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        val files = prefsDir.listFiles()
            ?.filter { it.extension == "xml" }
            ?.sortedBy { it.name }
            .orEmpty()

        files.forEach { file ->
            val prefsName = file.nameWithoutExtension
            if (!isQingtiaoStore(prefsName)) return@forEach
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            migrateStore(prefs, userIdForStore(prefsName))
        }
    }

    private suspend fun migrateStore(prefs: SharedPreferences, userId: String) {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return

        val logs = parseLogs(prefs.getString(KEY_LOGS, "[]").orEmpty())
        val keywords = parseKeywords(prefs.getString(KEY_CUSTOM_KEYWORDS, "[]").orEmpty())

        skipLogRepository.insertAll(userId, logs)
        if (keywords.isNotEmpty()) {
            keywordRepository.replaceAll(userId, keywords)
        }
        prefs.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    private fun parseLogs(raw: String): List<SkipLog> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val timestamp = item.optLong("timestamp", 0L)
                if (timestamp <= 0L) continue
                add(
                    SkipLog(
                        id = item.optLong("id", timestamp),
                        appName = item.optString("appName", "第三方应用"),
                        packageName = item.optString("packageName"),
                        keyword = item.optString("keyword", "跳过"),
                        timestamp = timestamp,
                        clientEventId = item.optString("client_event_id")
                            .ifBlank { item.optString("clientEventId") },
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun parseKeywords(raw: String): List<CustomKeyword> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val text = item.optString("text").trim()
                if (text.isBlank()) continue
                add(
                    CustomKeyword(
                        id = item.optString("id", "kw-$index"),
                        text = text,
                        enabled = item.optBoolean("enabled", true),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun isQingtiaoStore(name: String): Boolean =
        name == LEGACY_PREFS_NAME ||
            name == DEVICE_PREFS_NAME ||
            name.startsWith(ACCOUNT_PREFS_PREFIX)

    private fun userIdForStore(name: String): String =
        if (name.startsWith(ACCOUNT_PREFS_PREFIX)) {
            name.removePrefix(ACCOUNT_PREFS_PREFIX).ifBlank { ANONYMOUS_USER }
        } else {
            ANONYMOUS_USER
        }

    private companion object {
        const val LEGACY_PREFS_NAME = "qingtiao_prefs"
        const val DEVICE_PREFS_NAME = "qingtiao_device_prefs"
        const val ACCOUNT_PREFS_PREFIX = "qingtiao_account_"
        const val ANONYMOUS_USER = "anonymous"
        const val KEY_MIGRATED = "room_migrated_v1"
        const val KEY_LOGS = "skip_logs"
        const val KEY_CUSTOM_KEYWORDS = "custom_keywords"
    }
}
