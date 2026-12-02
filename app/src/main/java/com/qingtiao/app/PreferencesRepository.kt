package com.qingtiao.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager
import androidx.core.content.edit
import com.qingtiao.app.app.QingtiaoApplication
import com.qingtiao.app.core.model.CustomKeyword
import com.qingtiao.app.core.model.SkipLog
import com.qingtiao.app.core.state.AppStateStore
import com.qingtiao.app.domain.repository.KeywordRepository
import com.qingtiao.app.domain.repository.SkipLogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

typealias SkipLogEntry = SkipLog

data class MatchRules(
    val exactTextFirst: Boolean = true,
    val ignoreCase: Boolean = true,
)

data class RecognitionDiagnostic(
    val packageName: String,
    val timestamp: Long,
    val snapshot: String,
)

data class SessionDebugSnapshot(
    val phase: String = "IDLE",
    val packageName: String = "",
    val appName: String = "",
    val event: String = "",
    val allowedNext: List<String> = emptyList(),
    val foreground: Boolean = false,
    val ocrInFlight: Boolean = false,
    val screenshotRequestInFlight: Boolean = false,
    val scanExpired: Boolean = false,
    val consumed: Boolean = false,
    val clickClaimed: Boolean = false,
    val updatedAt: Long = 0L,
)

data class AppSnapshot(
    val serviceEnabled: Boolean,
    val customKeywords: List<CustomKeyword>,
    val rules: MatchRules,
    val logs: List<SkipLogEntry>,
    val monthlySkips: Int,
    val totalSkips: Int = 0,
    val scanWindowMs: Long = 3000L,
    val lastDiagnostic: RecognitionDiagnostic? = null,
    val sessionDebug: SessionDebugSnapshot = SessionDebugSnapshot(),
    val batteryUnrestricted: Boolean = false,
    val autoStartConfirmed: Boolean = false,
    val whitelistedPackages: Set<String> = emptySet(),
) {
    val defaultKeywords: List<String> = PreferencesRepository.DEFAULT_KEYWORDS
    val enabledKeywords: List<String>
        get() = defaultKeywords + customKeywords.filter { it.enabled }.map { it.text }
}

class PreferencesRepository(context: Context) {
    private val appContext = context.applicationContext
    private val container = (appContext as? QingtiaoApplication)?.container
        ?: error("QingtiaoApplication must be initialized before PreferencesRepository")
    private val skipLogRepository: SkipLogRepository = container.skipLogRepository
    private val keywordRepository: KeywordRepository = container.keywordRepository
    private val devicePrefs = appContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
    private val prefs: SharedPreferences
        get() = accountPreferences(appContext) ?: devicePrefs
    private val lock = Any()

    fun load(): AppSnapshot = synchronized(lock) {
        ensureMonthBucket()
        val logs = readLogs()
        val monthlySkips = prefs.getInt(KEY_MONTHLY_SKIPS, 0)
        AppSnapshot(
            serviceEnabled = AccessibilityUtils.isServiceEnabled(appContext),
            customKeywords = readCustomKeywords(),
            rules = readRules(),
            logs = logs,
            monthlySkips = monthlySkips,
            totalSkips = readTotalSkips(monthlySkips, logs.size),
            scanWindowMs = readScanWindowMs(),
            lastDiagnostic = readDiagnostic(),
            sessionDebug = readSessionDebug(),
            batteryUnrestricted = DeviceBackgroundSettings.isIgnoringBatteryOptimizations(appContext),
            autoStartConfirmed = devicePrefs.getBoolean(KEY_AUTO_START_CONFIRMED, false),
            whitelistedPackages = appWhitelist(),
        )
    }

    fun addCustomKeyword(text: String): Result<CustomKeyword> = synchronized(lock) {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("请输入一个识别关键词"))
        if (clean.length > 16) return Result.failure(IllegalArgumentException("关键词不能超过 16 个字符"))
        val current = readCustomKeywords()
        val existing = DEFAULT_KEYWORDS + current.map { it.text }
        if (existing.any { it.equals(clean, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("这个关键词已经存在"))
        }
        if (current.size >= MAX_CUSTOM_KEYWORDS) return Result.failure(IllegalArgumentException("最多添加 12 个自定义关键词"))
        val item = CustomKeyword(id = "kw-${System.currentTimeMillis()}", text = clean)
        val userId = currentAccountKey()
        runBlocking(Dispatchers.IO) { keywordRepository.add(userId, item) }
        writeCustomKeywords(current + item)
        markSettingsDirty()
        invalidateCache()
        AppStateStore.notifyChanged()
        Result.success(item)
    }

    fun deleteCustomKeyword(id: String) = synchronized(lock) {
        val current = readCustomKeywords()
        val userId = currentAccountKey()
        runBlocking(Dispatchers.IO) { keywordRepository.delete(userId, id) }
        writeCustomKeywords(current.filterNot { it.id == id })
        markSettingsDirty()
        invalidateCache()
        AppStateStore.notifyChanged()
    }

    fun toggleCustomKeyword(id: String) = synchronized(lock) {
        val current = readCustomKeywords()
        val userId = currentAccountKey()
        runBlocking(Dispatchers.IO) { keywordRepository.toggle(userId, id) }
        writeCustomKeywords(current.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
        markSettingsDirty()
        invalidateCache()
        AppStateStore.notifyChanged()
    }

    fun setRules(rules: MatchRules) = synchronized(lock) {
        prefs.edit()
            .putBoolean(KEY_EXACT_FIRST, rules.exactTextFirst)
            .putBoolean(KEY_IGNORE_CASE, rules.ignoreCase)
            .apply()
        markSettingsDirty()
        invalidateCache()
        AppStateStore.notifyChanged()
    }

    fun appWhitelist(): Set<String> = synchronized(lock) {
        prefs.getStringSet(KEY_APP_WHITELIST, emptySet())?.toSet().orEmpty()
    }

    fun isAppWhitelisted(packageName: String): Boolean {
        return packageName.isNotBlank() && packageName in appWhitelist()
    }

    fun setAppWhitelisted(packageName: String, enabled: Boolean) = synchronized(lock) {
        if (packageName.isBlank()) return@synchronized
        val next = appWhitelist().toMutableSet().apply {
            if (enabled) add(packageName) else remove(packageName)
        }
        prefs.edit().putStringSet(KEY_APP_WHITELIST, next).apply()
        markSettingsDirty()
        AppStateStore.notifyChanged()
    }
    fun clearLogs() = synchronized(lock) {
        runBlocking(Dispatchers.IO) { skipLogRepository.clear(currentAccountKey()) }
        prefs.edit()
            .putString(KEY_LOGS, "[]")
            .putLong(KEY_LAST_SEEN_LOG_ID, 0L)
            .apply()
        AppStateStore.notifyChanged()
    }
    fun setScanDurationSeconds(seconds: Int) = synchronized(lock) {
        prefs.edit {
            putInt(
                KEY_SCAN_WINDOW_SECONDS,
                seconds.coerceIn(MIN_SCAN_WINDOW_SECONDS, MAX_SCAN_WINDOW_SECONDS),
            )
        }
        markSettingsDirty()
        AppStateStore.notifyChanged()
    }

    /** 无障碍服务在每次判断窗口和调度 OCR 时都会重新读取，修改后立即生效。 */
    fun scanWindowMs(): Long = readScanWindowMs()

    private fun readScanWindowMs(): Long {
        val seconds = prefs.getInt(KEY_SCAN_WINDOW_SECONDS, DEFAULT_SCAN_WINDOW_SECONDS)
            .coerceIn(MIN_SCAN_WINDOW_SECONDS, MAX_SCAN_WINDOW_SECONDS)
        return seconds * 1000L
    }

    fun lastSeenLogId(): Long = prefs.getLong(KEY_LAST_SEEN_LOG_ID, 0L)

    fun markLogsSeen(logId: Long) {
        prefs.edit().putLong(KEY_LAST_SEEN_LOG_ID, logId).apply()
    }

    fun saveDiagnostic(packageName: String, snapshot: String) {
        devicePrefs.edit()
            .putString(KEY_DIAGNOSTIC_PACKAGE, packageName)
            .putLong(KEY_DIAGNOSTIC_TIME, System.currentTimeMillis())
            .putString(KEY_DIAGNOSTIC_SNAPSHOT, snapshot.take(16_000))
            .apply()
    }

    fun saveSessionDebug(snapshot: SessionDebugSnapshot) {
        val allowed = JSONArray().apply {
            snapshot.allowedNext.forEach(::put)
        }
        val json = JSONObject()
            .put("phase", snapshot.phase)
            .put("package_name", snapshot.packageName)
            .put("app_name", snapshot.appName)
            .put("event", snapshot.event)
            .put("allowed_next", allowed)
            .put("foreground", snapshot.foreground)
            .put("ocr_in_flight", snapshot.ocrInFlight)
            .put("screenshot_in_flight", snapshot.screenshotRequestInFlight)
            .put("scan_expired", snapshot.scanExpired)
            .put("consumed", snapshot.consumed)
            .put("click_claimed", snapshot.clickClaimed)
            .put("updated_at", snapshot.updatedAt)
        devicePrefs.edit().putString(KEY_SESSION_DEBUG, json.toString()).apply()
    }

    fun loadSessionDebug(): SessionDebugSnapshot = synchronized(lock) {
        readSessionDebug()
    }

    private fun readSessionDebug(): SessionDebugSnapshot {
        val raw = devicePrefs.getString(KEY_SESSION_DEBUG, null) ?: return SessionDebugSnapshot()
        return runCatching {
            val json = JSONObject(raw)
            val allowedArray = json.optJSONArray("allowed_next")
            val allowedNext = buildList {
                if (allowedArray != null) {
                    for (index in 0 until allowedArray.length()) {
                        allowedArray.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            }
            SessionDebugSnapshot(
                phase = json.optString("phase", "IDLE"),
                packageName = json.optString("package_name"),
                appName = json.optString("app_name"),
                event = json.optString("event"),
                allowedNext = allowedNext,
                foreground = json.optBoolean("foreground", false),
                ocrInFlight = json.optBoolean("ocr_in_flight", false),
                screenshotRequestInFlight = json.optBoolean("screenshot_in_flight", false),
                scanExpired = json.optBoolean("scan_expired", false),
                consumed = json.optBoolean("consumed", false),
                clickClaimed = json.optBoolean("click_claimed", false),
                updatedAt = json.optLong("updated_at", 0L),
            )
        }.getOrDefault(SessionDebugSnapshot())
    }

    private fun readTotalSkips(monthlySkips: Int, retainedLogCount: Int): Int {
        val stored = prefs.getInt(KEY_TOTAL_SKIPS, -1)
        if (stored >= 0) return stored
        return maxOf(monthlySkips, retainedLogCount)
    }

    private fun readDiagnostic(): RecognitionDiagnostic? {
        val packageName = devicePrefs.getString(KEY_DIAGNOSTIC_PACKAGE, null) ?: return null
        val snapshot = devicePrefs.getString(KEY_DIAGNOSTIC_SNAPSHOT, null) ?: return null
        return RecognitionDiagnostic(packageName, devicePrefs.getLong(KEY_DIAGNOSTIC_TIME, 0L), snapshot)
    }

    fun resetAll() = synchronized(lock) {
        val userId = currentAccountKey()
        runBlocking(Dispatchers.IO) {
            skipLogRepository.clear(userId)
            keywordRepository.clear(userId)
        }
        prefs.edit().clear().apply()
        invalidateCache()
        AppStateStore.notifyChanged()
    }

    fun recordSkip(packageName: String, keyword: String) = synchronized(lock) {
        ensureMonthBucket()
        val now = System.currentTimeMillis()
        val clientEventId = UUID.randomUUID().toString()
        val entry = SkipLogEntry(
            id = now,
            appName = friendlyAppName(packageName),
            packageName = packageName,
            keyword = keyword,
            timestamp = now,
            clientEventId = clientEventId,
        )
        val existingLogs = readLogs()
        val monthlySkips = prefs.getInt(KEY_MONTHLY_SKIPS, 0)
        val totalSkips = readTotalSkips(monthlySkips, existingLogs.size)
        val logs = (listOf(entry) + existingLogs).take(MAX_LOGS)
        runBlocking(Dispatchers.IO) { skipLogRepository.insert(currentAccountKey(), entry) }
        prefs.edit()
            .putString(KEY_LOGS, logsToJson(logs).toString())
            .putInt(KEY_MONTHLY_SKIPS, monthlySkips + 1)
            .putInt(KEY_TOTAL_SKIPS, totalSkips + 1)
            .apply()
        AppStateStore.notifyChanged()
    }

    /**
     * 关键词列表。扫描时会被反复调用（每次 L1 / 每次 OCR），所以保留缓存。
     *
     * 但缓存是否可用由「关键词版本号」决定：每次增删启停关键词都会把版本号 +1，
     * 这里先比对版本号，不一致就重建。这样缓存既保留了性能，
     * 又保证停用/删除后立刻生效，不会残留。
     */
    fun serviceKeywords(): List<String> {
        val accountKey = currentAccountKey()
        val revision = prefs.getLong(KEY_MATCH_REVISION, 0L)
        if (cachedAccountKey != accountKey) {
            cachedKeywords = null
            cachedRules = null
            cachedAccountKey = accountKey
            cachedRevision = -1L
        }
        cachedKeywords?.let { if (cachedRevision == revision) return it }
        val custom = readCustomKeywords().filter { it.enabled }.map { it.text }
        val ordered = orderKeywords(DEFAULT_KEYWORDS + custom)
        cachedKeywords = ordered
        cachedRevision = revision
        return ordered
    }

    fun serviceRules(): MatchRules {
        val accountKey = currentAccountKey()
        if (cachedAccountKey != accountKey) {
            cachedKeywords = null
            cachedRules = null
            cachedAccountKey = accountKey
            cachedRevision = -1L
        }
        cachedRules?.let { return it }
        return readRules().also { cachedRules = it }
    }

    /** 某个关键词当前是否仍然生效（用于点击前二次校验）。 */
    fun isKeywordActive(keyword: String): Boolean {
        if (keyword.isBlank()) return false
        return serviceKeywords().any { it.equals(keyword, ignoreCase = true) }
    }



    fun setAutoStartConfirmed() {
        devicePrefs.edit { putBoolean(KEY_AUTO_START_CONFIRMED, true) }
        AppStateStore.notifyChanged()
    }

    private fun markSettingsDirty() {
        val next = prefs.getLong(KEY_MATCH_REVISION, 0L) + 1L
        prefs.edit().putLong(KEY_MATCH_REVISION, next).apply()
    }


    private fun currentAccountKey(): String = currentUserId(appContext)
    private fun invalidateCache() {
        cachedKeywords = null
        cachedRules = null
        cachedAccountKey = null
        cachedRevision = -1L
        // 版本号 +1：任何持有旧缓存的地方（包括另一个仓库实例、另一个线程）
        // 下次读取时都会发现版本变了，从而重新构建，不会再用到过期关键词。
        val next = prefs.getLong(KEY_MATCH_REVISION, 0L) + 1
        prefs.edit().putLong(KEY_MATCH_REVISION, next).apply()
    }

    fun weeklyCount(): Int {
        val start = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        return readLogs().count { it.timestamp >= start }
    }

    fun formatTime(timestamp: Long): String {
        val minutes = ((System.currentTimeMillis() - timestamp) / 60_000L).coerceAtLeast(0)
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "${minutes} 分钟前"
            else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
        }
    }

    private fun ensureMonthBucket() {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        val currentBucket = "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.MONTH) + 1}"
        if (prefs.getString(KEY_MONTH_BUCKET, null) != currentBucket) {
            prefs.edit().putString(KEY_MONTH_BUCKET, currentBucket).putInt(KEY_MONTHLY_SKIPS, 0).apply()
        }
    }

    private fun readCustomKeywords(
        userId: String = currentAccountKey(),
        target: SharedPreferences = prefs,
    ): List<CustomKeyword> {
        val roomKeywords = runCatching { keywordRepository.current(userId) }.getOrDefault(emptyList())
        if (roomKeywords.isNotEmpty()) return roomKeywords
        return readLegacyCustomKeywords(target)
    }

    private fun readLegacyCustomKeywords(target: SharedPreferences): List<CustomKeyword> {
        val raw = target.getString(KEY_CUSTOM_KEYWORDS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(CustomKeyword(
                        id = item.optString("id", "kw-$i"),
                        text = item.optString("text"),
                        enabled = item.optBoolean("enabled", true),
                    ))
                }
            }.filter { it.text.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun writeCustomKeywords(items: List<CustomKeyword>, target: SharedPreferences = prefs) {
        target.edit().putString(KEY_CUSTOM_KEYWORDS, customKeywordsToJson(items).toString()).apply()
    }

    private fun customKeywordsToJson(items: List<CustomKeyword>): JSONArray {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("text", item.text)
                put("enabled", item.enabled)
            })
        }
        return array
    }

    private fun readRules() = MatchRules(
        exactTextFirst = prefs.getBoolean(KEY_EXACT_FIRST, true),
        ignoreCase = prefs.getBoolean(KEY_IGNORE_CASE, true),
    )

    private fun readLogs(
        userId: String = currentAccountKey(),
        target: SharedPreferences = prefs,
    ): List<SkipLogEntry> {
        val roomLogs = runCatching { skipLogRepository.currentLogs(userId, MAX_LOGS) }
            .getOrDefault(emptyList())
        if (roomLogs.isNotEmpty()) return roomLogs
        return readLegacyLogs(target)
    }

    private fun readLegacyLogs(target: SharedPreferences): List<SkipLogEntry> {
        val raw = target.getString(KEY_LOGS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(SkipLogEntry(
                        id = item.optLong("id", i.toLong()),
                        appName = item.optString("appName", "第三方应用"),
                        packageName = item.optString("packageName"),
                        keyword = item.optString("keyword", "跳过"),
                        timestamp = item.optLong("timestamp", System.currentTimeMillis()),
                        clientEventId = item.optString("client_event_id").ifBlank {
                            item.optString("clientEventId")
                        },
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun logsToJson(logs: List<SkipLogEntry>): JSONArray {
        val array = JSONArray()
        logs.forEach { entry ->
            array.put(JSONObject().apply {
                put("id", entry.id)
                put("appName", entry.appName)
                put("packageName", entry.packageName)
                put("keyword", entry.keyword)
                put("timestamp", entry.timestamp)
                put("client_event_id", entry.clientEventId)
            })
        }
        return array
    }

    private fun friendlyAppName(packageName: String): String {
        return runCatching {
            val info: ApplicationInfo = appContext.packageManager.getApplicationInfo(packageName, 0)
            appContext.packageManager.getApplicationLabel(info).toString()
        }.getOrElse {
            when (packageName) {
                "com.qingtiao.adsdemo" -> "测试开屏广告"
                else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            }
        }
    }

    companion object {
        const val PREFS_NAME = "qingtiao_prefs"
        private const val DEVICE_PREFS_NAME = "qingtiao_device_prefs"
        private const val ACCOUNT_PREFS_PREFIX = "qingtiao_local_"
        const val LOCAL_USER_ID = "local-user"

        fun currentUserId(context: Context): String = LOCAL_USER_ID

        fun accountPreferences(context: Context): SharedPreferences {
            return context.applicationContext.getSharedPreferences(
                ACCOUNT_PREFS_PREFIX + currentUserId(context),
                Context.MODE_PRIVATE,
            )
        }

        fun accountPreferencesFor(context: Context, userId: String): SharedPreferences {
            return context.applicationContext.getSharedPreferences(
                ACCOUNT_PREFS_PREFIX + userId,
                Context.MODE_PRIVATE,
            )
        }

        fun devicePreferences(context: Context): SharedPreferences {
            return context.applicationContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
        }
        // 关键词与规则缓存必须放在伴生对象里（整个进程共用一份），
        // cache key 仍需保留，以免未来扩展本地配置时错误复用旧缓存。
        @Volatile
        private var cachedAccountKey: String? = null

        @Volatile
        private var cachedKeywords: List<String>? = null

        @Volatile
        private var cachedRules: MatchRules? = null

        // 缓存对应的「关键词版本号」。每次改关键词都会在 SharedPreferences 里 +1，
        // 读取时先比对版本号，不一致就重建缓存。
        @Volatile
        private var cachedRevision: Long = -1L

        // 默认关键词只保留中文简体的「跳过」。
        // 之前的「skip」会命中英文界面里的普通 skip 按钮，
        // 「关闭 / 關閉」在弹窗里太常见，都容易误点，所以改成只留最准的一个。
        val DEFAULT_KEYWORDS = listOf("跳过")

        // 匹配优先级：排在前面的先比较。
        private val PRIORITY_KEYWORDS = listOf("跳过")

        /** 把关键词排成「高优先级在前，其次更长的优先」的顺序。 */
        fun orderKeywords(keywords: List<String>): List<String> {
            return keywords
                .filter { it.isNotBlank() }
                .distinct()
                .sortedWith(
                    compareBy<String> { keyword ->
                        PRIORITY_KEYWORDS.indexOf(keyword).let { if (it >= 0) it else Int.MAX_VALUE }
                    }.thenByDescending { it.length },
                )
        }

        const val MIN_SCAN_WINDOW_SECONDS = 2
        const val MAX_SCAN_WINDOW_SECONDS = 5
        const val DEFAULT_SCAN_WINDOW_SECONDS = 3
        const val KEY_SCAN_WINDOW_SECONDS = "scan_window_seconds"

        private const val MAX_CUSTOM_KEYWORDS = 12
        private const val MAX_LOGS = 50
        private const val KEY_CUSTOM_KEYWORDS = "custom_keywords"
        private const val KEY_APP_WHITELIST = "app_whitelist"
        private const val KEY_EXACT_FIRST = "exact_first"
        private const val KEY_IGNORE_CASE = "ignore_case"
        private const val KEY_LOGS = "skip_logs"
        private const val KEY_MONTHLY_SKIPS = "monthly_skips"
        private const val KEY_TOTAL_SKIPS = "total_skips"
        private const val KEY_MONTH_BUCKET = "month_bucket"
        private const val KEY_LAST_SEEN_LOG_ID = "last_seen_log_id"
        private const val KEY_DIAGNOSTIC_PACKAGE = "diagnostic_package"
        private const val KEY_DIAGNOSTIC_TIME = "diagnostic_time"
        private const val KEY_DIAGNOSTIC_SNAPSHOT = "diagnostic_snapshot"
        private const val KEY_SESSION_DEBUG = "session_debug_v1"
        private const val KEY_AUTO_START_CONFIRMED = "auto_start_confirmed"
        private const val KEY_MATCH_REVISION = "match_revision"

        /** Clear process-wide keyword and rule caches. */
        fun clearRuntimeCache() {
            cachedAccountKey = null
            cachedKeywords = null
            cachedRules = null
            cachedRevision = -1L
        }
    }
}

object AccessibilityUtils {
    fun isServiceEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo?.serviceInfo?.packageName == context.packageName }
    }
}







