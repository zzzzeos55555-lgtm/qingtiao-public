package com.qingtiao.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.qingtiao.app.core.state.ClickCandidateGate
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.min

class AdSkipAccessibilityService : AccessibilityService() {
    private enum class SessionPhase {
        IDLE,             // 没有活动会话
        SCANNING,         // 正在扫描
        CANDIDATE_FOUND,  // 找到候选关键词
        CLICKING,         // 正在执行安全检查或点击
        CLICKED,          // 已经点击过
        PAUSED,           // 目标 App 离开前台或屏幕关闭
        EXPIRED           // 检测时间结束
    }
    private enum class SessionLogLevel {
        DEBUG,
        INFO,
        WARN,
    }

    private val repository by lazy { PreferencesRepository(this) }
    private val handler = Handler(Looper.getMainLooper())

    // 点击专用：recordSkip 会清空主 handler 上的所有任务，点击派发不能挂在同一个 handler 上
    private val tapHandler = Handler(Looper.getMainLooper())
    private val screenshotExecutor = Executor { runnable -> handler.post(runnable) }
    private val ocrPrepExecutor = Executors.newSingleThreadExecutor()
    private var textRecognizer: TextRecognizer? = null
    private var scanGeneration = 0
    private var registeredAccountPrefs: SharedPreferences? = null
    private var currentSession: AppSession? = null
    private var appLeftPackage = ""
    private var appLeftAt = 0L

    /**
     * 锁屏 / 解锁监听。
     *
     * 锁屏时前台会变成锁屏界面（系统包），旧代码不会把当前应用标记为「已离开」，
     * 于是解锁回到同一个应用时仍复用过期的会话，导致解锁后弹出的广告完全不被扫描。
     */
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> handleScreenOff()
                Intent.ACTION_USER_PRESENT -> handleUserPresent()
            }
        }
    }

    private val scanWindowPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PreferencesRepository.KEY_SCAN_WINDOW_SECONDS) {
            val session = currentSession
            if (session != null) {
                handler.post {
                    val active = activeSession(session.token) ?: return@post
                    trace(active, "scan window changed to ${repository.scanWindowMs()}ms")
                    runL1(active.packageName, active.token, "scan-window-change")
                    runOcrTick(active.token)
                    scheduleScanExpiry(active.token)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        textRecognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        warmUpOcr()
        registerScreenStateReceiver()
        bindScanWindowPreferenceListener()
        Log.i(TAG, "accessibility service connected; OCR match is required before any tap")
    }

    /**
     * Listen to the active local preferences.
     */
    private fun bindScanWindowPreferenceListener() {
        val current = PreferencesRepository.accountPreferences(this)
        if (registeredAccountPrefs === current) return
        registeredAccountPrefs?.unregisterOnSharedPreferenceChangeListener(scanWindowPreferenceListener)
        registeredAccountPrefs = current
        current.registerOnSharedPreferenceChangeListener(scanWindowPreferenceListener)
    }

    private fun registerScreenStateReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenStateReceiver, filter)
            }
            Log.i(TAG, "screen state receiver registered")
        }.onFailure { Log.w(TAG, "register screen state receiver failed", it) }
    }

    /** 锁屏：把当前应用记为「已离开」，并记住包名，供解锁时重开会话。 */
    private fun handleScreenOff() {
        val session = currentSession ?: return
        trace(session, "screen off")
        markAppLeft("screen-off")
    }

    /**
     * 解锁：如果锁屏前停在第三方应用上，重新开一个会话，
     * 让它获得完整的 5 秒扫描窗口，覆盖解锁后弹出的广告。
     */
    private fun handleUserPresent() {
        val packageName = appLeftPackage
        if (packageName.isBlank()) return
        if (!isThirdPartyApp(packageName)) return
        // 稍微延迟，等解锁动画结束、应用窗口真正回到前台再判断
        handler.postDelayed({
            val active = rootInActiveWindow?.packageName?.toString()
            if (active.isNullOrBlank() || active == packageName) {
                Log.i(TAG, "User present; restarting session for $packageName")
                startSession(packageName)
            } else {
                Log.i(TAG, "User present but foreground is $active; skip session for $packageName")
            }
        }, USER_PRESENT_SESSION_DELAY_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        bindScanWindowPreferenceListener()
        val packageName = event.packageName?.toString().orEmpty()
        if (packageName.isBlank()) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindowStateChanged(packageName)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> handleWindowContentChanged(packageName)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenStateReceiver) }
        registeredAccountPrefs?.unregisterOnSharedPreferenceChangeListener(scanWindowPreferenceListener)
        registeredAccountPrefs = null
        scanGeneration += 1
        currentSession = null
        handler.removeCallbacksAndMessages(null)
        tapHandler.removeCallbacksAndMessages(null)
        textRecognizer?.close()
        ocrPrepExecutor.shutdownNow()
        textRecognizer = null
        super.onDestroy()
    }

    private fun handleWindowStateChanged(packageName: String) {
        if (packageName == applicationContext.packageName) {
            markAppLeft(packageName)
            return
        }

        if (!isThirdPartyApp(packageName)) {
            // 只有「回到桌面」或「回到轻跳自己」才算离开当前应用。
            // 输入法、厂商权限弹窗、文件选择器、系统设置这些包如果也判定为离开，
            // 会把正在进行的开屏扫描直接掐断——很多应用不触发就是这个原因。
            if (isHomeLauncher(packageName) || packageName == applicationContext.packageName) {
                markAppLeft(packageName)
            }
            return
        }

        val now = SystemClock.uptimeMillis()
        val returningToPreviouslyLeftApp = appLeftPackage == packageName && now - appLeftAt >= RETURN_SESSION_MIN_GAP_MS
        val session = currentSession
        if (returningToPreviouslyLeftApp || session == null || session.packageName != packageName) {
            startSession(packageName)
            return
        }

        if (session.consumed) {
            Log.d(TAG, "Ignoring same-launch window change after skip package=$packageName")
            return
        }

        runL1(packageName, session.token, "window-state")
    }

    private fun handleWindowContentChanged(packageName: String) {
        val session = currentSession ?: return
        if (packageName != session.packageName || session.consumed || !session.foreground) return
        if (!withinSessionScanWindow(session)) return
        scheduleL1(session.token, CONTENT_CHANGE_L1_DELAY_MS)
    }

    private fun startSession(packageName: String) {
        if (repository.isAppWhitelisted(packageName)) {
            persistTrace(currentSession, "whitelisted $packageName")
            handler.removeCallbacksAndMessages(null)
            scanGeneration += 1
            currentSession = null
            appLeftPackage = ""
            appLeftAt = 0L
            Log.i(TAG, "Whitelisted app ignored package=$packageName")
            return
        }
        persistTrace(currentSession, "replaced by $packageName")
        handler.removeCallbacksAndMessages(null)
        val token = ++scanGeneration
        val session = AppSession(
            token = token,
            packageName = packageName,
            appName = appLabel(packageName),
            startedAtUptime = SystemClock.uptimeMillis(),
            startedAtWall = System.currentTimeMillis(),
        )
        currentSession = session
        appLeftPackage = ""
        appLeftAt = 0L
        transitionTo(session, SessionPhase.SCANNING, "session-start")
        logSessionState(session, "session-active label=${session.appName}")
        runL1(packageName, token, "launch")
        scheduleL1(token, 60L)
        scheduleL1(token, 140L)
        scheduleL1(token, 260L)
        scheduleL1(token, 450L)
        scheduleL1(token, 700L)
        scheduleL1(token, 1_050L)
        scheduleL1(token, 1_500L)
        scheduleL1(token, 2_050L)
        scheduleL1(token, 2_650L)
        scheduleL1(token, 3_300L)
        scheduleL1(token, 4_050L)
        scheduleL1(token, 4_750L)
        startOcrLoop(token)
        scheduleScanExpiry(token)
    }

    /**
     * 第三方应用打开后连续 OCR，时长由设置中的 2–5 秒窗口决定。
     *
     * 采用固定节拍 + 单帧在途：每 100ms 尝试一次；上一帧仍在识别时自动跳过，
     * 命中关键词后 recordSkip() 会清空 handler，立即结束本次全部检测。
     */
    private fun startOcrLoop(token: Int) {
        handler.postDelayed({ runOcrTick(token) }, OCR_FIRST_DELAY_MS)
    }

    private fun runOcrTick(token: Int) {
        val session = activeSession(token) ?: return
        if (!withinOcrWindow(session) || session.clickClaimed) return

        val age = SystemClock.uptimeMillis() - session.startedAtUptime
        requestOcr(token, "continuous-${age}ms")

        val remaining = repository.scanWindowMs() - age
        if (remaining > 0 && activeSession(token) != null && !session.clickClaimed) {
            handler.postDelayed(
                { runOcrTick(token) },
                minOf(OCR_TICK_INTERVAL_MS, remaining),
            )
        }
    }

    private fun markAppLeft(packageName: String) {
        val session = currentSession ?: return
        if (session.phase != SessionPhase.PAUSED &&
            session.phase != SessionPhase.CLICKED &&
            session.phase != SessionPhase.EXPIRED
        ) {
            transitionTo(session, SessionPhase.PAUSED, "app-left")
        }
        session.foreground = false
        logSessionState(session, "foreground-left:$packageName")
        persistTrace(session, "left for $packageName")
        appLeftPackage = session.packageName
        appLeftAt = SystemClock.uptimeMillis()
    }

    private fun trace(session: AppSession, line: String) {
        if (session.trace.length > 6_000) return
        session.trace.append(SystemClock.uptimeMillis() - session.startedAtUptime)
            .append("ms  ").append(line).append('\n')
    }

    /**
     * 统一日志入口：phase 只表示会话阶段，foreground、OCR、截图和点击标志
     * 仍然是独立并发状态，日志时一起观察，但不合并进 SessionPhase。
     */
    private fun publishSessionDebug(session: AppSession, event: String) {
        repository.saveSessionDebug(
            SessionDebugSnapshot(
                phase = session.phase.name,
                packageName = session.packageName,
                appName = session.appName,
                event = event,
                allowedNext = allowedTransitions[session.phase].orEmpty().map { it.name }.sorted(),
                foreground = session.foreground,
                ocrInFlight = session.ocrInFlight,
                screenshotRequestInFlight = session.screenshotRequestInFlight,
                scanExpired = session.scanExpired,
                consumed = session.consumed,
                clickClaimed = session.clickClaimed,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun logSessionState(
        session: AppSession,
        event: String,
        level: SessionLogLevel = SessionLogLevel.INFO,
    ) {
        val line = "$event token=${session.token} pkg=${session.packageName} ${session.stateSummary()}"
        trace(session, line)
        publishSessionDebug(session, event)
        when (level) {
            SessionLogLevel.DEBUG -> Log.d(TAG, line)
            SessionLogLevel.INFO -> Log.i(TAG, line)
            SessionLogLevel.WARN -> Log.w(TAG, line)
        }
    }

    /** 把本次启动轨迹写进诊断槽，设置页可以直接复制。 */
    private fun persistTrace(session: AppSession?, note: String) {
        val target = session ?: return
        if (target.trace.isEmpty()) return
        val text = buildString {
            appendLine("launch trace pkg=${target.packageName} note=$note")
            append(target.trace)
        }
        repository.saveDiagnostic(target.packageName, text)
    }

    private fun activeSession(token: Int): AppSession? {
        val session = currentSession ?: return null
        return session.takeIf { it.token == token && it.foreground && !it.consumed && !it.scanExpired }
    }

    private fun withinSessionScanWindow(session: AppSession): Boolean {
        return !session.scanExpired && SystemClock.uptimeMillis() - session.startedAtUptime <= repository.scanWindowMs()
    }

    /** 开屏 OCR 在用户设置的 2–5 秒窗口内持续进行。 */
    private fun withinOcrWindow(session: AppSession): Boolean {
        return !session.scanExpired && SystemClock.uptimeMillis() - session.startedAtUptime <= repository.scanWindowMs()
    }

    private fun transitionTo(
        session: AppSession,
        next: SessionPhase,
        event: String,
    ): Boolean {
        val current = session.phase
        val allowed = allowedTransitions[current].orEmpty()
        if (next !in allowed) {
            logSessionState(
                session,
                "ILLEGAL_STATE $current --$event--> $next",
                level = SessionLogLevel.WARN,
            )
            return false
        }
        session.phase = next
        logSessionState(
            session,
            "STATE $current --$event--> $next",
            level = SessionLogLevel.DEBUG,
        )
        return true
    }

    /** 到点后硬关闭本次会话，任何迟到的 L1、OCR 或点击回调都不能再动作。 */
    private fun scheduleScanExpiry(token: Int) {
        val session = currentSession?.takeIf { it.token == token } ?: return
        if (session.scanExpired || session.consumed) return
        val elapsed = SystemClock.uptimeMillis() - session.startedAtUptime
        val remaining = repository.scanWindowMs() - elapsed
        if (remaining <= 0L) {
            expireSession(token)
            return
        }
        handler.postDelayed({ scheduleScanExpiry(token) }, remaining.coerceAtLeast(1L))
    }

    private fun expireSession(token: Int) {
        val session = currentSession?.takeIf { it.token == token } ?: return
        if (session.scanExpired || session.consumed) return
        transitionTo(session, SessionPhase.EXPIRED, "scan-window-expired")
        session.scanExpired = true
        session.ocrInFlight = false
        session.screenshotRequestInFlight = false
        handler.removeCallbacksAndMessages(null)
        logSessionState(session, "scan-window-elapsed")
        persistTrace(session, "scan window elapsed")
    }

    private fun maxOcrAttempts(): Int {
        val windowMs = repository.scanWindowMs()
        return (windowMs / OCR_TICK_INTERVAL_MS).toInt().coerceAtLeast(1)
    }

    private fun scheduleL1(token: Int, delayMs: Long) {
        handler.postDelayed({
            val session = activeSession(token) ?: return@postDelayed
            runL1(session.packageName, token, "retry-${delayMs}ms")
        }, delayMs)
    }

    private fun runL1(packageName: String, token: Int, source: String) {
        val session = activeSession(token) ?: return
        if (repository.isAppWhitelisted(packageName)) return
        if (!withinSessionScanWindow(session)) return
        if (session.clickClaimed) return

        val now = SystemClock.uptimeMillis()
        if (now - session.lastL1At < MIN_L1_INTERVAL_MS) return
        session.lastL1At = now

        val startedAt = SystemClock.uptimeMillis()
        val rules = repository.serviceRules()
        val matcher = KeywordMatcher(repository.serviceKeywords(), PreferencesRepository.DEFAULT_KEYWORDS, rules.ignoreCase)
        val roots = matchingRoots(packageName)
        try {
            val match = roots.firstNotNullOfOrNull { root -> findMatchingNode(root, matcher) }

            val matchDetails = match?.let {
                "match=${it.keyword} text=${it.matchedText} from=${it.matchedFrom} " +
                    "class=${it.node.className} viewId=${it.node.viewIdResourceName.orEmpty()}"
            } ?: "match=none"
            trace(session, "L1 result $matchDetails roots=${roots.size} ${session.stateSummary()}")
            val found = match ?: return
            val foundBounds = Rect()
            found.node.getBoundsInScreen(foundBounds)
            val stable = session.clickCandidateGate.onDetected(
                keyword = found.keyword,
                x = foundBounds.exactCenterX(),
                y = foundBounds.exactCenterY(),
                now = SystemClock.uptimeMillis(),
            )
            if (!stable) {
                trace(
                    session,
                    "L1 candidate stabilizing keyword=${found.keyword} " +
                        "at=(${foundBounds.exactCenterX()},${foundBounds.exactCenterY()})",
                )
                return
            }
            if (!transitionTo(session, SessionPhase.CANDIDATE_FOUND, "candidate-found:l1:${found.keyword}")) return
            trace(session, "L1 candidate found keyword=${found.keyword} ${session.stateSummary()}")
            // 点击前再确认一次：扫描过程中用户可能刚好停用了这个词，
            // 此时必须立刻放弃，不能因为已经匹配上就继续点。
            if (!repository.isKeywordActive(found.keyword)) {
                transitionTo(session, SessionPhase.SCANNING, "keyword-disabled:l1")
                trace(session, "keyword disabled before tap: ${found.keyword} ${session.stateSummary()}")
                Log.i(TAG, "Keyword disabled before tap: ${found.keyword}")
                return
            }
            val proof = ClickTargetProof(
                keyword = found.keyword,
                x = foundBounds.exactCenterX(),
                y = foundBounds.exactCenterY(),
                source = "L1-accessibility:$source",
            )
            if (!claimClick(token)) {
                if (session.phase == SessionPhase.CANDIDATE_FOUND && !session.consumed && !session.scanExpired) {
                    transitionTo(session, SessionPhase.SCANNING, "click-rejected:l1")
                }
                return
            }
            val clickStarted = clickNodeOrTap(found.node) {
                val elapsed = SystemClock.uptimeMillis() - startedAt
                Log.i(TAG, "L1 matched keyword=${found.keyword} package=$packageName in ${elapsed}ms source=$source")
                scheduleClickVerification(
                    session = session,
                    proof = proof.copy(source = "L1-accessibility:$source:${elapsed}ms"),
                    attempt = session.clickAttempts,
                )
            }
            if (!clickStarted) {
                session.clickClaimed = false
                transitionTo(session, SessionPhase.SCANNING, "no-safe-click-target:l1")
                Log.w(TAG, "L1 matched keyword=${found.keyword} but no safe click target package=$packageName ${session.stateSummary()}")
            }
        } finally {
            recycleRoots(roots)
        }
    }

    private fun matchingRoots(packageName: String): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            windows.forEach { window ->
                window.root?.let { root ->
                    val nodePackage = root.packageName?.toString()
                    if (nodePackage == packageName || nodePackage.isNullOrBlank()) roots += root
                }
            }
        }
        rootInActiveWindow?.let { active ->
            val nodePackage = active.packageName?.toString()
            if (nodePackage == packageName || nodePackage.isNullOrBlank()) roots += active
        }
        return roots.distinctBy { it.windowId }
    }

    private fun findMatchingNode(
        root: AccessibilityNodeInfo,
        matcher: KeywordMatcher,
    ): AccessibilityMatch? {
        var visited = 0
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited += 1
            if (node.isVisibleToUser) {
                val match = nodeTextCandidates(node).firstNotNullOfOrNull { candidate ->
                    matcher.match(candidate.value, candidate.semantic)?.let { keyword ->
                        AccessibilityMatch(node, keyword, candidate.value, candidate.source)
                    }
                }
                if (match != null) return match
                for (index in 0 until node.childCount) {
                    node.getChild(index)?.let(queue::addLast)
                }
            }
        }
        return null
    }

    /**
     * 关键词匹配器。
     *
     * 关键词在构造时统一归一化，匹配时只归一化一次候选文本，
     * 避免「有几个关键词就把同一段文字正则+转小写几遍」。
     * 关键词顺序由 PreferencesRepository.orderKeywords 决定：
     * 「跳过 / 关闭」在最前，其余更长的优先。
     */
    private class KeywordMatcher(
        keywords: List<String>,
        defaultKeywords: List<String>,
        private val ignoreCase: Boolean,
    ) {
        private class Entry(
            val original: String,
            val normalized: String,
            val compact: String,
            val isDefault: Boolean,
        )

        private val defaultEntries = defaultKeywords
            .filter { it.isNotBlank() }
            .map { normalize(it, ignoreCase) }
            .toSet()

        private val entries: List<Entry> = keywords
            .filter { it.isNotBlank() }
            .map { keyword ->
                val normalized = normalize(keyword, ignoreCase)
                Entry(
                    original = keyword,
                    normalized = normalized,
                    compact = normalized.replace(" ", ""),
                    isDefault = normalized in defaultEntries,
                )
            }

        /**
         * 默认关键词「跳过」允许包含式模糊匹配，以提高开屏广告召回；
         * 自定义关键词只允许完整匹配（仅容忍字符间空格），避免无关页面误点击。
         *
         * contentDescription 只允许用于默认关键词，因为很多图标按钮会把
         * 「关闭」等语义写在无障碍描述里，但屏幕上并没有对应文字。
         */
        fun match(candidateRaw: String, semantic: Boolean): String? {
            val normalized = normalize(candidateRaw, ignoreCase)
            if (normalized.isBlank()) return null
            val compact = normalized.replace(" ", "")
            for (entry in entries) {
                if (semantic && !entry.isDefault) continue
                if (normalized == entry.normalized || compact == entry.compact) {
                    return entry.original
                }
                if (entry.isDefault && (normalized.contains(entry.normalized) || compact.contains(entry.compact))) {
                    val nonActionable = NON_ACTIONABLE_SKIP_PHRASES.any {
                        normalized.contains(it) || compact.contains(it.replace(" ", ""))
                    }
                    if (!nonActionable) return entry.original
                }
            }
            return null
        }

        companion object {
            private val whitespace = Regex("\\s+")

            fun normalize(value: String, ignoreCase: Boolean): String {
                val trimmed = value.trim().replace(whitespace, " ")
                return if (ignoreCase) trimmed.lowercase() else trimmed
            }
        }
    }

    /**
     * L1 收集可见 text 和 contentDescription，但由 KeywordMatcher 决定是否允许使用。
     *
     * 默认「跳过」可以使用 contentDescription 和模糊匹配；
     * 自定义关键词只能匹配 text 且必须是完整文字，避免图标名称「关闭」误触发。
     * hintText、paneTitle 不参与点击判断。
     */
    private fun nodeTextCandidates(node: AccessibilityNodeInfo): List<NodeTextCandidate> {
        return buildList {
            node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
                add(NodeTextCandidate(it, "text", semantic = false))
            }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
                add(NodeTextCandidate(it, "contentDescription", semantic = true))
            }
        }.distinctBy { it.source to it.value }
    }

    private fun nodeText(node: AccessibilityNodeInfo): String =
        nodeTextCandidates(node).joinToString(" ") { it.value }.trim()

    /**
     * 命中文字后的点击。
     *
     * 旧实现会从文字节点往上爬 6 层父节点找可点击控件，结果往往点到
     * 外层「广告容器」——直接把广告点开了，而不是跳过。
     * 现在优先按人手指的方式点击文字中心，其次才尝试节点自身的 ACTION_CLICK。
     */
    private fun clickNodeOrTap(node: AccessibilityNodeInfo, onFinished: () -> Unit = {}): Boolean {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        // 优先尝试文字节点自身或紧凑的可点击父节点。B 站等 App 的“跳过”
        // 经常只有父容器可点击，单纯按文字中心 dispatchGesture 会命中但页面不动。
        if (node.isEnabled && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Log.i(TAG, "L1 click path=self text=${nodeText(node)}")
            onFinished()
            return true
        }
        findSafeClickableAncestor(node, bounds)?.let { ancestor ->
            if (ancestor.isEnabled && ancestor.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                Log.i(TAG, "L1 click path=ancestor bounds=${boundsLabel(bounds)}")
                onFinished()
                return true
            }
        }

        if (!bounds.isEmpty) {
            val dispatched = dispatchTap(bounds.exactCenterX(), bounds.exactCenterY(), onFinished)
            if (dispatched) {
                Log.i(TAG, "L1 click path=gesture bounds=${boundsLabel(bounds)}")
                return true
            }
        }
        return false
    }

    private fun findSafeClickableAncestor(node: AccessibilityNodeInfo, sourceBounds: Rect): AccessibilityNodeInfo? {
        var current = node.parent
        repeat(MAX_CLICKABLE_ANCESTOR_DEPTH) {
            val candidate = current ?: return null
            if (candidate.isVisibleToUser && candidate.isEnabled && candidate.isClickable) {
                val candidateBounds = Rect()
                candidate.getBoundsInScreen(candidateBounds)
                val sourceArea = sourceBounds.width().coerceAtLeast(1) * sourceBounds.height().coerceAtLeast(1)
                val candidateArea = candidateBounds.width().coerceAtLeast(1) * candidateBounds.height().coerceAtLeast(1)
                val containsCenter = candidateBounds.contains(
                    sourceBounds.exactCenterX().toInt(),
                    sourceBounds.exactCenterY().toInt(),
                )
                val compactEnough = candidateArea <= sourceArea * MAX_CLICKABLE_ANCESTOR_AREA_RATIO
                if (containsCenter && compactEnough) return candidate
            }
            current = candidate.parent
        }
        return null
    }

    private fun dispatchTap(x: Float, y: Float, onFinished: () -> Unit): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
            .build()
        return runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        onFinished()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        Log.w(TAG, "Tap gesture cancelled")
                    }
                },
                null,
            )
        }.getOrDefault(false)
    }

    private fun boundsLabel(bounds: Rect): String =
        "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}"

    private fun requestOcr(token: Int, reason: String) {
        val session = activeSession(token) ?: return
        if (repository.isAppWhitelisted(session.packageName)) return
        if (!withinOcrWindow(session) || session.clickClaimed) return
        if (session.ocrInFlight || session.ocrAttempts >= maxOcrAttempts()) return

        val sessionAge = SystemClock.uptimeMillis() - session.startedAtUptime
        if (sessionAge < MIN_OCR_START_MS) {
            handler.postDelayed(
                { requestOcr(token, "$reason-wait-render") },
                (MIN_OCR_START_MS - sessionAge).coerceAtLeast(80L),
            )
            return
        }
        val activePackage = rootInActiveWindow?.packageName?.toString()
        if (!activePackage.isNullOrBlank() && activePackage != session.packageName) {
            handler.postDelayed({ requestOcr(token, "$reason-wait-foreground") }, FOREGROUND_POLL_DELAY_MS)
            return
        }

        session.lastOcrAt = SystemClock.uptimeMillis()
        trace(session, "ocr start #${session.ocrAttempts + 1} reason=$reason")
        publishSessionDebug(session, "ocr-request:$reason")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestAccessibilityScreenshot(session, reason)
        } else {
            useProjectionFrame(session, reason)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun requestAccessibilityScreenshot(session: AppSession, reason: String) {
        if (session.screenshotRequestInFlight) return
        session.screenshotRequestInFlight = true
        publishSessionDebug(session, "screenshot-request-started")
        val startedAt = SystemClock.uptimeMillis()
        runCatching {
            takeScreenshot(Display.DEFAULT_DISPLAY, screenshotExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    session.screenshotRequestInFlight = false
                    publishSessionDebug(session, "screenshot-ready")
                    val buffer = result.hardwareBuffer
                    val sourceBitmap = try {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    } catch (error: Exception) {
                        Log.w(TAG, "Accessibility screenshot conversion failed", error)
                        null
                    } finally {
                        buffer.close()
                    }
                    if (sourceBitmap != null && activeSession(session.token) != null) {
                        session.ocrAttempts += 1
                        session.ocrInFlight = true
                        publishSessionDebug(session, "ocr-frame-ready")
                        analyzeBitmap(session, sourceBitmap, startedAt, reason)
                    } else {
                        sourceBitmap?.recycle()
                        useProjectionFrame(session, "$reason-after-screenshot")
                    }
                }

                override fun onFailure(errorCode: Int) {
                    session.screenshotRequestInFlight = false
                    Log.w(TAG, "Accessibility screenshot failed package=${session.packageName} code=$errorCode")
                    trace(session, "screenshot FAILED code=$errorCode")
                    publishSessionDebug(session, "screenshot-failed:$errorCode")
                    useProjectionFrame(session, "$reason-after-screenshot-failure")
                }
            })
        }.onFailure { error ->
            session.screenshotRequestInFlight = false
            Log.w(TAG, "Accessibility screenshot request failed package=${session.packageName}", error)
            useProjectionFrame(session, "$reason-after-screenshot-error")
        }
    }

    private fun useProjectionFrame(session: AppSession, reason: String) {
        if (activeSession(session.token) == null || session.ocrInFlight) return
        val maxFrameAge = OCR_FRAME_MAX_AGE_MS
        val frame = ScreenCaptureBridge.snapshotSince(session.startedAtWall, maxFrameAge)
        if (frame == null) {
            session.framePollAttempts += 1
            if (session.framePollAttempts <= MAX_FRAME_POLLS && session.ocrAttempts < maxOcrAttempts()) {
                handler.postDelayed({ requestOcr(session.token, "$reason-frame-wait") }, FRAME_POLL_DELAY_MS)
            } else {
                Log.i(TAG, "No fresh OCR frame available package=${session.packageName}; no tap performed")
            }
            return
        }
        session.ocrInFlight = true
        session.ocrAttempts += 1
        publishSessionDebug(session, "ocr-projection-frame-ready")
        analyzeBitmap(session, frame, SystemClock.uptimeMillis(), reason)
        Log.i(TAG, "L2 using MediaProjection frame package=${session.packageName} reason=$reason")
    }

    private fun analyzeBitmap(session: AppSession, sourceBitmap: Bitmap, ocrStartedAt: Long, reason: String) {
        if (activeSession(session.token) == null) {
            sourceBitmap.recycle()
            session.ocrInFlight = false
            return
        }

        // 前两轮使用 480px 快速帧；每第三轮回到 720px 完整帧兜底。
        val targetWidth = if (session.ocrAttempts >= 3 && session.ocrAttempts % 3 == 0) {
            OCR_FULL_WIDTH
        } else {
            OCR_FAST_WIDTH
        }

        runCatching {
            ocrPrepExecutor.execute {
                val frame = createOcrFrame(sourceBitmap, targetWidth)
                sourceBitmap.recycle()
                handler.post {
                    if (frame == null || activeSession(session.token) == null) {
                        frame?.bitmap?.recycle()
                        session.ocrInFlight = false
                        return@post
                    }
                    val recognizer = textRecognizer ?: TextRecognition.getClient(
                        ChineseTextRecognizerOptions.Builder().build(),
                    ).also { textRecognizer = it }
                    recognizer.process(InputImage.fromBitmap(frame.bitmap, 0))
                        .addOnSuccessListener { text ->
                            processOcrText(session, frame, ocrStartedAt, reason, text)
                        }
                        .addOnFailureListener { error ->
                            session.ocrInFlight = false
                            publishSessionDebug(session, "ocr-failed")
                            Log.w(TAG, "L2 OCR failed package=${session.packageName}", error)
                        }
                        .addOnCompleteListener {
                            frame.bitmap.recycle()
                            if (activeSession(session.token) != null) {
                                session.ocrInFlight = false
                                publishSessionDebug(session, "ocr-complete")
                            }
                        }
                }
            }
        }.onFailure { error ->
            sourceBitmap.recycle()
            session.ocrInFlight = false
            Log.w(TAG, "OCR preprocessing rejected package=${session.packageName}", error)
        }
    }
    /**
     * 整屏识别：默认缩到 480px 快速识别，每三轮使用 720px 完整帧兜底。
     *
     * 旧实现只裁四个角，导致「跳过」落在底部居中、屏幕中部或偏离角落一点的广告
     * 完全识别不到——这正是微博（右下角）能用、其他 App 不灵的原因。
     * 整屏识别没有死角，代价是每帧多识别一些区域。
     */
    private fun createOcrFrame(source: Bitmap, targetWidth: Int): OcrFrame? {
        if (source.width < 120 || source.height < 160) return null
        val scale = min(1f, targetWidth.toFloat() / source.width)
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (width == source.width && height == source.height) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            Bitmap.createScaledBitmap(source, width, height, true)
        }
        return OcrFrame(scaled, scale, source.width, source.height)
    }
    private fun processOcrText(
        session: AppSession,
        frame: OcrFrame,
        ocrStartedAt: Long,
        reason: String,
        text: Text,
    ) {
        if (activeSession(session.token) == null || !withinOcrWindow(session)) return
        val ocrMs = SystemClock.uptimeMillis() - ocrStartedAt
        val rules = repository.serviceRules()
        val matcher = KeywordMatcher(repository.serviceKeywords(), PreferencesRepository.DEFAULT_KEYWORDS, rules.ignoreCase)

        val candidates = mutableListOf<OcrMatch>()
        for (line in text.textBlocks.flatMap { it.lines }) {
            val box = line.boundingBox ?: continue
            val lineText = line.text.trim()
            if (lineText.isBlank()) continue
            val keyword = matcher.match(lineText, semantic = false) ?: continue
            // 归一化回原图坐标（整屏是按 OCR_MAX_WIDTH 等比缩过的）
            val sourceX = box.exactCenterX() / frame.scale
            val sourceY = box.exactCenterY() / frame.scale
            val relY = sourceY / frame.sourceHeight.coerceAtLeast(1)
            candidates += OcrMatch(
                keyword = keyword,
                sourceX = sourceX,
                sourceY = sourceY,
                lineText = lineText,
                relY = relY,
            )
        }

        candidates.sortWith(
            // 开屏「跳过」基本贴在上下边缘，优先点这些位置，避免误点屏幕中间的内容
            compareBy<OcrMatch> { if (it.relY <= 0.35f || it.relY >= 0.65f) 0 else 1 }
                .thenByDescending { it.keyword.length },
        )
        val match = candidates.firstOrNull()
        trace(
            session,
            "ocr result match=${match?.keyword ?: "none"} lines=${text.textBlocks.sumOf { it.lines.size }} " +
                "text=${text.text.replace('\n', ' ').take(80)} ${session.stateSummary()}",
        )
        if (match != null) {
            val stable = session.clickCandidateGate.onDetected(
                keyword = match.keyword,
                x = match.sourceX,
                y = match.sourceY,
                now = SystemClock.uptimeMillis(),
            )
            if (!stable) {
                trace(session, "ocr candidate stabilizing keyword=${match.keyword} at=(${match.sourceX},${match.sourceY})")
                session.ocrInFlight = false
                publishSessionDebug(session, "ocr-candidate-waiting")
                return
            }
            if (!transitionTo(session, SessionPhase.CANDIDATE_FOUND, "candidate-found:ocr:${match.keyword}")) return
            Log.i(
                TAG,
                "L2 OCR matched keyword=${match.keyword} line=${match.lineText} y=${(match.relY * 100).toInt()}% " +
                    "package=${session.packageName} in ${ocrMs}ms source=$reason ${session.stateSummary()}",
            )
            dispatchOcrTapAndRecord(session, match, frame, ocrMs, reason)
            return
        }

        val now = SystemClock.uptimeMillis()
        if (now - session.lastDiagnosticAt >= OCR_DIAGNOSTIC_INTERVAL_MS) {
            session.lastDiagnosticAt = now
            saveOcrDiagnostic(session.packageName, frame, text.text, ocrMs, reason)
        }
        Log.i(
            TAG,
            "L2 OCR found no skip text attempt=${session.ocrAttempts} " +
                "package=${session.packageName}; no tap performed",
        )
        session.ocrInFlight = false
        publishSessionDebug(session, "ocr-no-match")
    }

    private fun dispatchOcrTapAndRecord(
        session: AppSession,
        match: OcrMatch,
        frame: OcrFrame,
        ocrMs: Long,
        reason: String,
    ) {
        // 同 L1：识别结果可能已经过时，落点击前再次确认关键词仍生效
        if (!repository.isKeywordActive(match.keyword)) {
            transitionTo(session, SessionPhase.SCANNING, "keyword-disabled:ocr")
            Log.i(TAG, "Keyword disabled before OCR tap: ${match.keyword} ${session.stateSummary()}")
            return
        }
        if (!claimClick(session.token)) {
            if (session.phase == SessionPhase.CANDIDATE_FOUND && !session.consumed && !session.scanExpired) {
                transitionTo(session, SessionPhase.SCANNING, "click-rejected:ocr")
            }
            return
        }
        // Accessibility screenshot 和 dispatchGesture 使用同一套屏幕像素坐标。
        // 再乘一次 displayMetrics 会在状态栏/导航栏或分屏尺寸不一致时造成落点偏移。
        val x = match.sourceX
        val y = match.sourceY
        Log.i(
            TAG,
            "OCR tap center=($x,$y) frame=${frame.sourceWidth}x${frame.sourceHeight} " +
                "text=${match.lineText} y=${(match.relY * 100).toInt()}% repeat=$TAP_REPEAT_COUNT",
        )
        val proof = ClickTargetProof(
            keyword = match.keyword,
            x = x,
            y = y,
            source = "L2-ocr:$ocrMs:$reason",
        )
        tapRepeatedly(
            x = x,
            y = y,
            onFinished = {
                scheduleClickVerification(
                    session = session,
                    proof = proof,
                    attempt = session.clickAttempts,
                )
            },
            onFailed = { failure ->
                recoverUnconfirmedOcrTap(session, failure)
            },
        )
    }

    private fun scheduleClickVerification(
        session: AppSession,
        proof: ClickTargetProof,
        attempt: Int,
    ) {
        if (session.consumed || session.scanExpired) return
        trace(session, "click attempt=$attempt dispatched; verification scheduled")
        publishSessionDebug(session, "click-verification-scheduled:$attempt")
        handler.postDelayed({
            val current = currentSession?.takeIf { it.token == session.token } ?: return@postDelayed
            if (current.consumed || current.scanExpired) return@postDelayed
            if (attempt >= MAX_CLICK_ATTEMPTS) {
                trace(current, "rapid recognition limit reached after click=$attempt keyword=${proof.keyword}")
                recordSkip(
                    token = current.token,
                    keyword = proof.keyword,
                    source = "${proof.source}:max-clicks:$attempt",
                )
                return@postDelayed
            }
            verifyClickResult(current, proof, attempt)
        }, CLICK_VERIFY_DELAY_MS)
    }

    private fun verifyClickResult(
        session: AppSession,
        proof: ClickTargetProof,
        attempt: Int,
    ) {
        val remainingBounds = findVisibleCandidateBounds(
            packageName = session.packageName,
            keyword = proof.keyword,
            expectedX = proof.x,
            expectedY = proof.y,
        )
        if (remainingBounds == null) {
            trace(session, "rapid recognition=${attempt + 1} no keyword; ending after click=$attempt")
            recordSkip(
                token = session.token,
                keyword = proof.keyword,
                source = "${proof.source}:verified:$attempt",
            )
            return
        }

        val retryProof = proof.copy(
            x = remainingBounds.exactCenterX(),
            y = remainingBounds.exactCenterY(),
        )
        if (attempt < MAX_CLICK_ATTEMPTS) {
            trace(
                session,
                "rapid recognition=${attempt + 1} keyword visible; clicking again at " +
                    "(${retryProof.x},${retryProof.y})",
            )
            performVerificationRetry(session, retryProof, attempt + 1)
        } else {
            finishUnconfirmedClick(session, proof.keyword, attempt)
        }
    }

    private fun findVisibleCandidateBounds(
        packageName: String,
        keyword: String,
        expectedX: Float,
        expectedY: Float,
    ): Rect? {
        val matcher = KeywordMatcher(
            keywords = listOf(keyword),
            defaultKeywords = listOf(keyword),
            ignoreCase = true,
        )
        val roots = matchingRoots(packageName)
        return try {
            val match = roots.firstNotNullOfOrNull { root -> findMatchingNode(root, matcher) } ?: return null
            val bounds = Rect()
            match.node.getBoundsInScreen(bounds)
            if (bounds.isEmpty) return null
            val distanceX = kotlin.math.abs(bounds.exactCenterX() - expectedX)
            val distanceY = kotlin.math.abs(bounds.exactCenterY() - expectedY)
            bounds.takeIf { distanceX <= CLICK_VERIFY_MAX_DISTANCE_PX && distanceY <= CLICK_VERIFY_MAX_DISTANCE_PX }
        } finally {
            recycleRoots(roots)
        }
    }

    private fun performVerificationRetry(
        session: AppSession,
        proof: ClickTargetProof,
        attempt: Int,
    ) {
        if (session.consumed || session.scanExpired || !session.foreground) return
        if (repository.isAppWhitelisted(session.packageName)) return
        if (!withinSessionScanWindow(session)) {
            trace(session, "retry unavailable: scan window elapsed attempt=$attempt")
            finishUnconfirmedClick(session, proof.keyword, attempt - 1)
            return
        }
        val activePackage = rootInActiveWindow?.packageName?.toString()
        if (!activePackage.isNullOrBlank() && activePackage != session.packageName) {
            trace(session, "retry unavailable: foreground=$activePackage attempt=$attempt")
            finishUnconfirmedClick(session, proof.keyword, attempt - 1)
            return
        }

        session.clickClaimed = false
        session.clickAttempts += 1
        session.clickClaimed = true
        trace(session, "rapid click attempt=$attempt keyword=${proof.keyword}")
        logSessionState(session, "retry-tap-claimed")
        tapRepeatedly(
            x = proof.x,
            y = proof.y,
            onFinished = {
                scheduleClickVerification(session, proof, attempt)
            },
            onFailed = { failure ->
                trace(session, "retry tap failed attempt=$attempt reason=$failure")
                finishUnconfirmedClick(session, proof.keyword, attempt)
            },
        )
    }

    private fun finishUnconfirmedClick(
        session: AppSession,
        keyword: String,
        attempts: Int,
    ) {
        if (session.consumed) return
        transitionTo(session, SessionPhase.CLICKED, "skip-unconfirmed")
        session.consumed = true
        session.foreground = false
        session.clickClaimed = true
        scanGeneration += 1
        handler.removeCallbacksAndMessages(null)
        tapHandler.removeCallbacksAndMessages(null)
        trace(session, "skip still visible after $attempts attempt(s) keyword=$keyword")
        persistTrace(session, "skip remained after $attempts attempt(s)")
        publishSessionDebug(session, "click-unconfirmed:$attempts")
        Log.w(TAG, "Skip remained after $attempts attempt(s) keyword=$keyword package=${session.packageName}")
    }
    private fun recoverUnconfirmedOcrTap(session: AppSession, reason: String) {
        val active = activeSession(session.token) ?: return
        if (active.consumed || active.scanExpired) return
        tapHandler.removeCallbacksAndMessages(null)
        active.clickClaimed = false
        if (!transitionTo(active, SessionPhase.SCANNING, "ocr-tap-failed:$reason")) return
        trace(active, "ocr tap not dispatched: $reason; resuming OCR")
        if (withinOcrWindow(active)) {
            handler.postDelayed({ runOcrTick(active.token) }, TAP_RETRY_SCAN_DELAY_MS)
        }
    }

    /**
     * 派发点击；当前 TAP_REPEAT_COUNT = 1。
     *
     * 只有 GestureResultCallback.onCompleted 才算点击成功。dispatchGesture
     * 返回 false 或 onCancelled 时只重试“手势注入”，不会重复累计一次成功点击。
     */
    private fun tapRepeatedly(
        x: Float,
        y: Float,
        times: Int = TAP_REPEAT_COUNT,
        onFinished: () -> Unit = {},
        onFailed: (String) -> Unit = {},
    ) {
        var confirmedTaps = 0
        var dispatchAttempts = 0

        var fire: () -> Unit = {}

        fun retryOrFail(reason: String) {
            if (dispatchAttempts < TAP_DISPATCH_ATTEMPTS) {
                Log.w(TAG, "OCR tap $reason; retry attempt=${dispatchAttempts + 1}/$TAP_DISPATCH_ATTEMPTS")
                tapHandler.postDelayed({ fire() }, TAP_REPEAT_INTERVAL_MS)
            } else {
                Log.w(TAG, "OCR tap failed after $dispatchAttempts attempts: $reason")
                onFailed(reason)
            }
        }

        fire = {
            dispatchAttempts += 1
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
                .build()
            val accepted = runCatching {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            confirmedTaps += 1
                            if (confirmedTaps >= times) {
                                onFinished()
                            } else {
                                tapHandler.postDelayed({ fire() }, TAP_REPEAT_INTERVAL_MS)
                            }
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            retryOrFail("cancelled")
                        }
                    },
                    null,
                )
            }.getOrDefault(false)
            if (!accepted) {
                retryOrFail("dispatch-rejected")
            }
        }
        fire()
    }

    private fun claimClick(token: Int): Boolean {
        val session = activeSession(token) ?: return false
        if (repository.isAppWhitelisted(session.packageName)) {
            Log.i(TAG, "Tap withheld: whitelisted package=${session.packageName}")
            return false
        }
        if (!withinSessionScanWindow(session)) {
            Log.i(TAG, "Tap withheld after session scan window package=${session.packageName}")
            return false
        }
        if (session.clickClaimed) return false
        val activePackage = rootInActiveWindow?.packageName?.toString()
        if (!activePackage.isNullOrBlank() && activePackage != session.packageName) {
            Log.i(TAG, "Tap withheld because foreground is $activePackage package=${session.packageName}")
            return false
        }
        if (!transitionTo(session, SessionPhase.CLICKING, "click-safety-passed")) return false
        session.clickClaimed = true
        session.clickAttempts += 1
        logSessionState(session, "tap-claimed")
        return true
    }

    private fun recordSkip(token: Int, keyword: String, source: String) {
        val session = currentSession ?: return
        if (session.token != token || session.consumed) return
        if (!withinSessionScanWindow(session)) {
            Log.i(TAG, "Skip callback ignored after scan window package=${session.packageName}")
            return
        }
        transitionTo(session, SessionPhase.CLICKED, "skip-recorded")
        session.consumed = true
        session.foreground = false
        logSessionState(session, "skip-recorded keyword=$keyword source=$source")
        persistTrace(session, "skipped $keyword via $source")
        scanGeneration += 1
        handler.removeCallbacksAndMessages(null)
        repository.recordSkip(session.packageName, keyword)
        Log.i(TAG, "Same-launch scans stopped after skip keyword=$keyword package=${session.packageName}")
    }

    private fun saveOcrDiagnostic(
        packageName: String,
        frame: OcrFrame,
        fullText: String,
        ocrMs: Long,
        reason: String,
    ) {
        val snapshot = buildString {
            appendLine("package=$packageName")
            appendLine("full-screen OCR (scaled)")
            appendLine("reason=$reason latency=${ocrMs}ms")
            appendLine("OCR text:")
            append(fullText.take(12_000))
        }
        repository.saveDiagnostic(packageName, snapshot)
    }

    private fun recycleRoots(roots: List<AccessibilityNodeInfo>) {
        roots.forEach { root ->
            @Suppress("DEPRECATION")
            runCatching { root.recycle() }
        }
    }

    private fun appLabel(packageName: String): String {
        return runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    /**
     * 判断是不是「需要扫描的第三方应用」。
     *
     * 旧实现用 FLAG_SYSTEM 判断，会把厂商预装的微博、B站等直接排除掉，
     * 导致会话根本不建立、一次都不尝试。这里改成：
     *   1) 排除本应用、系统界面、桌面、权限弹窗等固定包；
     *   2) 必须有启动器入口（用户能点开的 App）；
     *   3) 预装应用只要有启动入口就照常扫描。
     */
    private fun isThirdPartyApp(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == applicationContext.packageName) return false
        if (packageName in TRANSIENT_SYSTEM_PACKAGES) return false
        if (packageName in ALWAYS_IGNORED_PACKAGES) return false
        if (isHomeLauncher(packageName)) return false
        return runCatching {
            if (packageManager.getLaunchIntentForPackage(packageName) != null) {
                // 有启动入口 = 用户能点开的普通应用（含厂商预装的微博/B站）
                return@runCatching true
            }
            // 没有启动入口但能查到应用信息：可见的系统/后台应用，不扫描
            packageManager.getApplicationInfo(packageName, 0)
            false
        }.getOrElse {
            // 什么都查不到，通常是 Android 11+ 包可见性受限；
            // 宁可多扫一个页面（没有「跳过」文字就不会点），也不能漏扫导致功能失效
            true
        }
    }

    /** 当前桌面（Launcher）不扫描，避免在负一屏、抽屉里反复触发。 */
    private fun isHomeLauncher(packageName: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName == packageName
        }.getOrDefault(false)
    }

    private fun warmUpOcr() {
        val recognizer = textRecognizer ?: return
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.BLACK)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
            }
            drawText("跳过", 12f, 44f, paint)
        }
        val startedAt = SystemClock.uptimeMillis()
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnCompleteListener {
                bitmap.recycle()
                Log.i(TAG, "OCR warm-up completed in ${SystemClock.uptimeMillis() - startedAt}ms")
            }
    }

    private data class NodeTextCandidate(val value: String, val source: String, val semantic: Boolean)

    private data class AccessibilityMatch(
        val node: AccessibilityNodeInfo,
        val keyword: String,
        val matchedText: String,
        val matchedFrom: String,
    )

    private data class ClickTargetProof(
        val keyword: String,
        val x: Float,
        val y: Float,
        val source: String,
    )

    private data class OcrMatch(
        val keyword: String,
        val sourceX: Float,
        val sourceY: Float,
        val lineText: String,
        /** 命中行中心在整屏中的相对高度，0=顶部 1=底部，用于判断是否贴近边缘 */
        val relY: Float,
    )

    private data class OcrFrame(
        val bitmap: Bitmap,
        val scale: Float,
        val sourceWidth: Int,
        val sourceHeight: Int,
    )

    private class AppSession(
        val token: Int,
        val packageName: String,
        val appName: String,
        val startedAtUptime: Long,
        val startedAtWall: Long,
    ) {
        var phase = SessionPhase.IDLE

        var foreground = true
        var scanExpired = false
        var consumed = false
        var clickClaimed = false
        var ocrInFlight = false
        var screenshotRequestInFlight = false
        var ocrAttempts = 0
        var framePollAttempts = 0
        var lastL1At = 0L
        var lastOcrAt = 0L
        var lastDiagnosticAt = 0L
        var clickAttempts = 0
        val clickCandidateGate = ClickCandidateGate(
            settleMs = CLICK_CANDIDATE_SETTLE_MS,
            maxDistancePx = CLICK_CANDIDATE_MAX_DISTANCE_PX,
        )

        /** 本次启动的关键步骤记录，用于事后诊断 */
        val trace = StringBuilder()

        /** 渐进式状态机迁移期，同时输出新 phase 和旧布尔状态。 */
        fun stateSummary(): String =
            "phase=$phase fg=$foreground scanExpired=$scanExpired consumed=$consumed " +
                "clickClaimed=$clickClaimed clickAttempts=$clickAttempts ocrInFlight=$ocrInFlight " +
                "screenshotInFlight=$screenshotRequestInFlight"
    }

    companion object {
        private const val TAG = "QingtiaoAccessibility"
        private val NON_ACTIONABLE_SKIP_PHRASES = listOf("不可跳过", "无法跳过", "不能跳过")
        private val allowedTransitions: Map<SessionPhase, Set<SessionPhase>> = mapOf(
            SessionPhase.IDLE to setOf(
                SessionPhase.SCANNING,
            ),
            SessionPhase.SCANNING to setOf(
                SessionPhase.CANDIDATE_FOUND,
                SessionPhase.PAUSED,
                SessionPhase.EXPIRED,
            ),
            SessionPhase.CANDIDATE_FOUND to setOf(
                SessionPhase.CLICKING,
                SessionPhase.SCANNING,
                SessionPhase.PAUSED,
                SessionPhase.EXPIRED,
            ),
            SessionPhase.CLICKING to setOf(
                SessionPhase.CLICKED,
                SessionPhase.SCANNING,
                SessionPhase.PAUSED,
                SessionPhase.EXPIRED,
            ),
            SessionPhase.CLICKED to setOf(
                SessionPhase.IDLE,
            ),
            SessionPhase.PAUSED to setOf(
                SessionPhase.SCANNING,
                SessionPhase.EXPIRED,
            ),
            SessionPhase.EXPIRED to setOf(
                SessionPhase.IDLE,
            ),
        )
        private const val MAX_NODES = 900
        private const val MAX_CLICKABLE_ANCESTOR_DEPTH = 4
        private const val MAX_CLICKABLE_ANCESTOR_AREA_RATIO = 20L

        private const val RETURN_SESSION_MIN_GAP_MS = 350L

        // 解锁后稍等一下再确认前台，避开锁屏动画期间窗口还没切回来的情况
        private const val USER_PRESENT_SESSION_DELAY_MS = 350L
        private const val MIN_L1_INTERVAL_MS = 45L
        private const val CONTENT_CHANGE_L1_DELAY_MS = 20L

        // OCR 连续检测：首帧稍等界面稳定，之后每 100ms 尝试一次。
        private const val OCR_FIRST_DELAY_MS = 100L
        private const val OCR_TICK_INTERVAL_MS = 100L
        private const val MIN_OCR_START_MS = 100L
        private const val FOREGROUND_POLL_DELAY_MS = 120L

        private const val FRAME_POLL_DELAY_MS = 160L

        // 防止极端设备无限堆任务；正常情况由 2–5 秒时间窗口先结束。
        private const val MAX_FRAME_POLLS = 30
        private const val OCR_DIAGNOSTIC_INTERVAL_MS = 750L
        // 最多进行 3 次快速识别；每次仍有关键词就点击一次，无关键词立即结束
        private const val TAP_REPEAT_COUNT = 1
        private const val TAP_REPEAT_INTERVAL_MS = 80L
        private const val TAP_DURATION_MS = 100L
        private const val CLICK_CANDIDATE_SETTLE_MS = 200L
        private const val CLICK_CANDIDATE_MAX_DISTANCE_PX = 40f
        private const val CLICK_VERIFY_DELAY_MS = 200L
        private const val CLICK_VERIFY_MAX_DISTANCE_PX = 100f
        private const val MAX_CLICK_ATTEMPTS = 3
        private const val TAP_DISPATCH_ATTEMPTS = 2
        private const val TAP_RETRY_SCAN_DELAY_MS = 120L


        private const val OCR_FRAME_MAX_AGE_MS = 1_500L

        // 整屏 OCR 的缩放宽度：720 足够认出手指的「跳过」文字，又不会太慢
        private const val OCR_FAST_WIDTH = 480
        private const val OCR_FULL_WIDTH = 720

        // 这些包即使有启动入口也永远不扫描
        private val ALWAYS_IGNORED_PACKAGES = setOf(
            "com.android.settings",
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.phone",
            "com.android.incallui",
            "com.android.inputmethod.latin",
        )

        private val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )
    }
}
