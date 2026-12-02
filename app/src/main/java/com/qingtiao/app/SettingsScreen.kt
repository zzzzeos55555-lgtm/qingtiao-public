package com.qingtiao.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    snapshot: AppSnapshot,
    expanded: Boolean,
    now: Long,
    onOpenGuide: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyDiagnostic: () -> Unit,
) {
    var showSkipLogs by rememberSaveable { mutableStateOf(false) }
    var developerMode by rememberSaveable { mutableStateOf(false) }
    var versionTapCount by rememberSaveable { mutableIntStateOf(0) }
    val pageScrollState = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val contentWidth = minOf(maxWidth, 760.dp)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(contentWidth)
                .fillMaxSize()
                .verticalScroll(pageScrollState)
                .padding(horizontal = if (expanded) LayoutTokens.PageGutterExpanded else LayoutTokens.PageGutterCompact)
                .padding(
                    top = if (expanded) LayoutTokens.PageTopExpanded else LayoutTokens.PageTopCompact,
                    bottom = LayoutTokens.PageBottom,
                ),
        ) {
            Text("设置", style = MaterialTheme.typography.headlineLarge, color = Ink)
            Spacer(Modifier.height(LayoutTokens.ColumnGap))

            SetupProgressCard(snapshot, onOpenGuide)
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            LocalEditionCard()
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            DataSettingsCard(snapshot, onOpenLogs = { showSkipLogs = true })
            snapshot.lastDiagnostic?.let {
                Spacer(Modifier.height(LayoutTokens.SectionGap))
                DiagnosticCard(it, onCopyDiagnostic)
            }
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            PrivacyCard(large = true)
            if (developerMode) {
                Spacer(Modifier.height(LayoutTokens.SectionGap))
                SessionDebugCard(snapshot.sessionDebug)
            }
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            AboutCard(onVersionTap = {
                versionTapCount += 1
                if (versionTapCount >= 7) {
                    developerMode = !developerMode
                    versionTapCount = 0
                }
            })
        }
    }

    if (showSkipLogs) {
        SkipLogsDialog(
            logs = snapshot.logs,
            onDismiss = { showSkipLogs = false },
            onClear = {
                onClearLogs()
                showSkipLogs = false
            },
        )
    }

}

@Composable
private fun SkipLogsDialog(
    logs: List<SkipLogEntry>,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f),
                shape = RoundedCornerShape(24.dp),
                color = SurfaceWhite,
                shadowElevation = 24.dp,
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("跳过记录", style = MaterialTheme.typography.headlineSmall, color = Ink, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (logs.isEmpty()) "暂无记录" else "共 ${logs.size} 条记录",
                                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                color = Muted,
                            )
                        }
                        CloseCircleButton(onClick = onDismiss)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (logs.isEmpty()) {
                        Text("还没有跳过记录", style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(vertical = 24.dp))
                    } else {
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            logs.forEachIndexed { index, log ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                                    Text(log.appName, style = MaterialTheme.typography.titleSmall, color = Ink, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "匹配「${log.keyword}」 · ${SimpleDateFormat("MM-dd HH:mm", locale).format(Date(log.timestamp))}",
                                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                        color = Muted,
                                    )
                                }
                                if (index < logs.lastIndex) HorizontalDivider(color = Line)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton("清空全部记录", Modifier.fillMaxWidth(), danger = true, onClick = onClear)
                }
            }
        }
    }
}
@Composable
private fun LocalEditionCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("本地技术展示版", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
                Pill("功能全开", success = true)
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "不登录、不联网、不收款。关键词、白名单和跳过记录都只保存在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}

@Composable
private fun SetupProgressCard(snapshot: AppSnapshot, onOpenGuide: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Brown,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                "授权状态",
                style = MaterialTheme.typography.labelSmall,
                color = Accent,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "4步缺一不可",
                style = MaterialTheme.typography.titleMedium,
                color = SurfaceWhite,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "少做任何一步，开屏时都可能完全没有反应。",
                style = MaterialTheme.typography.bodySmall,
                color = OnDarkMuted,
            )
            Spacer(Modifier.height(12.dp))
            SetupStatusRow(
                "1. 电池设置为「无限制」",
                if (snapshot.batteryUnrestricted) "已完成" else "待设置",
                snapshot.batteryUnrestricted,
            )
            SetupStatusRow("2. 允许自启动", if (snapshot.autoStartConfirmed) "已完成" else "请手动确认", snapshot.autoStartConfirmed)
            SetupStatusRow(
                "3. 无障碍服务",
                if (snapshot.serviceEnabled) "已开启" else "未开启",
                snapshot.serviceEnabled,
            )
            SetupStatusRow(
                "4. 防止后台被系统清理",
                "须手动设置",
                false,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent)
                    .clickable(onClick = onOpenGuide)
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    "查看4步授权教程 →",
                    style = MaterialTheme.typography.titleSmall,
                    color = Brown,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun SetupStatusRow(label: String, status: String, done: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = SurfaceWhite, modifier = Modifier.weight(1f))
        Text(
            status,
            style = MaterialTheme.typography.labelSmall,
            color = if (done) Accent else OnDarkMuted,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DetectionSettingsContent(scanWindowMs: Long, onDurationChange: (Int) -> Unit) {
    val currentSeconds = (scanWindowMs / 1000L).toInt()
        .coerceIn(
            PreferencesRepository.MIN_SCAN_WINDOW_SECONDS,
            PreferencesRepository.MAX_SCAN_WINDOW_SECONDS,
        )
    var sliderSeconds by remember(currentSeconds) { mutableFloatStateOf(currentSeconds.toFloat()) }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("检测时长", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
            DetailButton("第三方应用启动后持续识别屏幕的总时长。")
        }
        Spacer(Modifier.height(8.dp))
        DurationSlider(
            value = sliderSeconds.roundToInt(),
            onValueChange = { nextSeconds ->
                if (nextSeconds != sliderSeconds.roundToInt()) {
                    sliderSeconds = nextSeconds.toFloat()
                    onDurationChange(nextSeconds)
                }
            },
        )
    }
}

@Composable
private fun DurationSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minSeconds = PreferencesRepository.MIN_SCAN_WINDOW_SECONDS
    val maxSeconds = PreferencesRepository.MAX_SCAN_WINDOW_SECONDS
    val sideInset = 20.dp
    val thumbSize = 32.dp
    val labelWidth = 40.dp
    val density = LocalDensity.current
    val currentOnChange by rememberUpdatedState(onValueChange)
    var sliderValue by remember(value) { mutableFloatStateOf(value.toFloat()) }

    fun reportFromX(xPx: Float, widthPx: Int) {
        val insetPx = with(density) { sideInset.toPx() }
        val usablePx = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        val fraction = ((xPx - insetPx) / usablePx).coerceIn(0f, 1f)
        val snapped = (minSeconds + fraction * (maxSeconds - minSeconds))
            .roundToInt()
            .coerceIn(minSeconds, maxSeconds)
        if (snapped != sliderValue.roundToInt()) {
            sliderValue = snapped.toFloat()
            currentOnChange(snapped)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .pointerInput(minSeconds, maxSeconds) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val insetPx = sideInset.toPx()
                    val usablePx = (size.width - insetPx * 2f).coerceAtLeast(1f)
                    val valueFraction = (sliderValue - minSeconds) / (maxSeconds - minSeconds).toFloat()
                    val thumbCenterX = insetPx + usablePx * valueFraction.coerceIn(0f, 1f)
                    val thumbCenterY = 24.dp.toPx()
                    val hitHalfWidth = thumbSize.toPx()
                    val hitHalfHeight = 28.dp.toPx()
                    val hitsThumb = abs(down.position.x - thumbCenterX) <= hitHalfWidth &&
                        abs(down.position.y - thumbCenterY) <= hitHalfHeight
                    if (!hitsThumb) return@awaitEachGesture

                    down.consume()
                    drag(down.id) { change ->
                        change.consume()
                        reportFromX(change.position.x, size.width)
                    }
                }
            }
            .semantics {
                contentDescription = "检测时长"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = sliderValue,
                    range = minSeconds.toFloat()..maxSeconds.toFloat(),
                    steps = maxSeconds - minSeconds - 1,
                )
                setProgress { target ->
                    val snapped = target.roundToInt().coerceIn(minSeconds, maxSeconds)
                    if (snapped != sliderValue.roundToInt()) {
                        sliderValue = snapped.toFloat()
                        currentOnChange(snapped)
                    }
                    true
                }
            },
    ) {
        val usableWidth = maxWidth - sideInset * 2
        fun nodeX(seconds: Int): Dp {
            val fraction = (seconds - minSeconds).toFloat() / (maxSeconds - minSeconds).toFloat()
            return sideInset + usableWidth * fraction
        }

        Canvas(Modifier.fillMaxSize()) {
            val centerY = 24.dp.toPx()
            val startX = sideInset.toPx()
            val endX = size.width - sideInset.toPx()
            val thumbX = startX + (endX - startX) * sliderValue.coerceIn(minSeconds.toFloat(), maxSeconds.toFloat())
                .let { (it - minSeconds) / (maxSeconds - minSeconds).toFloat() }
            val trackWidth = 8.dp.toPx()

            drawLine(
                color = Brown.copy(alpha = 0.10f),
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = 12.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = LineStrong,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackWidth,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Brown,
                start = Offset(startX, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackWidth,
                cap = StrokeCap.Round,
            )

            for (seconds in minSeconds..maxSeconds) {
                val nodeFraction = (seconds - minSeconds).toFloat() / (maxSeconds - minSeconds).toFloat()
                val nodeX = startX + (endX - startX) * nodeFraction
                drawCircle(
                    color = SurfaceWhite,
                    radius = 2.8.dp.toPx(),
                    center = Offset(nodeX, centerY),
                )
                drawCircle(
                    color = Brown.copy(alpha = 0.24f),
                    radius = 2.8.dp.toPx(),
                    center = Offset(nodeX, centerY),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
        }

        Image(
            painter = painterResource(R.drawable.ic_phosphor_radio_button),
            contentDescription = null,
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (nodeX(sliderValue.roundToInt()) - thumbSize / 2).roundToPx(),
                        y = 8.dp.roundToPx(),
                    )
                }
                .size(thumbSize)
                .clip(CircleShape),
        )

        for (seconds in minSeconds..maxSeconds) {
            val selected = seconds == sliderValue.roundToInt()
            Box(
                modifier = Modifier
                    .offset(x = nodeX(seconds) - labelWidth / 2, y = 40.dp)
                    .width(labelWidth),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    "${seconds}s",
                    style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                    color = if (selected) Brown else Muted,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
@Composable
private fun SessionDebugCard(debug: SessionDebugSnapshot) {
    val locale = LocalLocale.current.platformLocale
    val phaseLabel = when (debug.phase) {
        "IDLE" -> "空闲"
        "SCANNING" -> "正在扫描"
        "CANDIDATE_FOUND" -> "发现候选按钮"
        "CLICKING" -> "安全检查中"
        "CLICKED" -> "已跳过"
        "PAUSED" -> "已暂停"
        "EXPIRED" -> "本次检测已结束"
        else -> debug.phase
    }
    val phaseColor = when (debug.phase) {
        "SCANNING", "CLICKING" -> AccentDeep
        "CANDIDATE_FOUND" -> Brown
        "CLICKED" -> Blue
        "EXPIRED" -> Coral
        else -> Muted
    }
    val target = when {
        debug.appName.isNotBlank() && debug.packageName.isNotBlank() -> "${debug.appName} · ${debug.packageName}"
        debug.appName.isNotBlank() -> debug.appName
        debug.packageName.isNotBlank() -> debug.packageName
        else -> "暂无"
    }
    val updated = if (debug.updatedAt > 0L) {
        SimpleDateFormat("HH:mm:ss", locale).format(Date(debug.updatedAt))
    } else {
        "暂无"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "状态机调试",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(phaseColor.copy(alpha = 0.11f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        phaseLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = phaseColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            DebugInfoLine("当前状态", "$phaseLabel (${debug.phase})")
            DebugInfoLine("目标应用", target)
            DebugInfoLine("最近事件", debug.event.ifBlank { "暂无" })
            Text(
                "下一步允许：${debug.allowedNext.joinToString(" / ").ifBlank { "无" }}",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DebugStatusChip(
                    label = "OCR",
                    value = if (debug.ocrInFlight) "正在识别" else "空闲",
                    active = debug.ocrInFlight,
                    modifier = Modifier.weight(1f),
                )
                DebugStatusChip(
                    label = "截图",
                    value = if (debug.screenshotRequestInFlight) "请求中" else "空闲",
                    active = debug.screenshotRequestInFlight,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "前台：${if (debug.foreground) "是" else "否"} · " +
                    "已点击：${if (debug.clickClaimed) "是" else "否"} · " +
                    "已过期：${if (debug.scanExpired) "是" else "否"}",
                style = MaterialTheme.typography.labelSmall,
                color = Faint,
            )
            Text(
                "更新时间：$updated · 仅保存在本机",
                style = MaterialTheme.typography.labelSmall,
                color = Faint,
            )
        }
    }
}

@Composable
private fun DebugInfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.width(64.dp))
        Text(value, style = MaterialTheme.typography.bodySmall.tabularNumbers(), color = Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DebugStatusChip(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) AccentSoft else SurfaceAlt)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$label  ", style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(
            value,
            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
            color = if (active) Brown else BodyInk,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun WhitelistSettingsContent(count: Int, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("应用白名单", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
                DetailButton("白名单应用打开后，不触发文字识别或自动点击。")
            }
            Pill(if (count == 0) "未设置" else "$count 个", success = false)
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton("管理白名单", Modifier.fillMaxWidth(), onClick = onOpen)
    }
}
@Composable
private fun DataSettingsCard(snapshot: AppSnapshot, onOpenLogs: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("本地数据", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("跳过记录", style = MaterialTheme.typography.titleSmall, color = Ink, fontWeight = FontWeight.SemiBold)
                    Text(if (snapshot.logs.isEmpty()) "暂无记录" else "已保留 ${snapshot.logs.size} 条记录", style = MaterialTheme.typography.bodySmall.tabularNumbers(), color = Muted)
                }
                SecondaryButton("查看", Modifier.width(66.dp), onClick = onOpenLogs)
            }

        }
    }
}

@Composable
private fun DiagnosticCard(diagnostic: RecognitionDiagnostic, onCopy: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("最近识别诊断", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
                Pill("本地保存", success = false)
            }
            Spacer(Modifier.height(6.dp))
            Text(diagnostic.packageName, style = MaterialTheme.typography.bodySmall, color = Brown)
            Text(diagnostic.snapshot.lineSequence().take(4).joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 4)
            Spacer(Modifier.height(10.dp))
            SecondaryButton("复制诊断信息", Modifier.fillMaxWidth(), onClick = onCopy)
        }
    }
}

@Composable
private fun AboutCard(onVersionTap: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brown)
            .clickable(onClick = onVersionTap)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark(40, inverted = true)
        Spacer(Modifier.width(13.dp))
        Column {
            Text("轻跳 · 技术展示版", style = MaterialTheme.typography.titleSmall, color = SurfaceWhite, fontWeight = FontWeight.SemiBold)
            Text("本地版 · 隐私说明", style = MaterialTheme.typography.bodySmall.tabularNumbers(), color = OnDarkMuted)
        }
    }
}


