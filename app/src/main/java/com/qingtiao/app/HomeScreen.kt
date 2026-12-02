package com.qingtiao.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val SECONDS_SAVED_PER_AD = 5L

@Composable
fun HomeScreen(
    snapshot: AppSnapshot,
    expanded: Boolean,
    now: Long,
    onServiceToggle: () -> Unit,
    onOpenGuide: () -> Unit,
    onManageKeywords: () -> Unit,
) {
    var showAllLogs by rememberSaveable { mutableStateOf(false) }
    val pageScrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(pageScrollState)
            .padding(horizontal = if (expanded) LayoutTokens.PageGutterExpanded else LayoutTokens.PageGutterCompact)
            .padding(
                top = if (expanded) LayoutTokens.PageTopExpanded else LayoutTokens.PageTopCompact,
                bottom = LayoutTokens.PageBottom,
            ),
    ) {
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("早上好，轻跳正在守护", style = MaterialTheme.typography.headlineLarge, color = Ink)
                Pill(if (snapshot.serviceEnabled) "● 运行中" else "待开启", success = snapshot.serviceEnabled)
            }
            Spacer(Modifier.height(LayoutTokens.ColumnGap))
        }

        if (expanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LayoutTokens.ColumnGap), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    ServiceHero(snapshot, now, onServiceToggle, onOpenGuide)
                    Spacer(Modifier.height(12.dp))
                    SkipMetricsRow(snapshot)
                }
                Column(Modifier.weight(1f)) {
                    KeywordSummary(snapshot, onManageKeywords)
                    Spacer(Modifier.height(LayoutTokens.SectionGap))
                    RecentActivitySection(snapshot, onViewAll = { showAllLogs = true })
                }
            }
        } else {
            ServiceHero(snapshot, now, onServiceToggle, onOpenGuide)
            Spacer(Modifier.height(12.dp))
            SkipMetricsRow(snapshot)
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            RecentActivitySection(snapshot, onViewAll = { showAllLogs = true })
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            KeywordSummary(snapshot, onManageKeywords)
        }
    }

    if (showAllLogs) {
        SkipHistoryDialog(logs = snapshot.logs, onDismiss = { showAllLogs = false })
    }
}

@Composable
private fun ServiceHero(
    snapshot: AppSnapshot,
    now: Long,
    onToggle: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val active = snapshot.serviceEnabled
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = if (active) Brown else SurfaceWhite,
        border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, Line),
        shadowElevation = 5.dp,
    ) {
        Box {
            Image(
                painterResource(R.drawable.nosh_bg_star),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(if (active) Color.White.copy(alpha = 0.08f) else Brown.copy(alpha = 0.04f)),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 8.dp).size(150.dp),
            )
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Pill(if (active) "运行中" else "待开启", success = active)
                    ToggleSwitch(active, contentDescription = "自动跳过服务") { onToggle() }
                }
                Spacer(Modifier.height(11.dp))
                Text(
                    if (active) "自动跳过已开启" else "开启无障碍，开始自动跳过",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (active) SurfaceWhite else Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (active) "检测到第三方应用打开时，会自动识别并点击跳过按钮。" else "轻跳只在检测到第三方应用启动时工作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) OnDarkMuted else Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.88f),
                )
                if (!active) {
                    Spacer(Modifier.height(11.dp))
                    PrimaryButton("去开启无障碍服务 →", Modifier.fillMaxWidth(), onOpenGuide)
                }

            }
        }
    }
}
@Composable
private fun SkipMetricsRow(snapshot: AppSnapshot) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MetricCard(
            title = "总计已跳过",
            background = SurfaceWhite,
            titleColor = Muted,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)) {
                        append(snapshot.totalSkips.toString())
                    }
                    withStyle(SpanStyle(color = Muted, fontSize = 10.sp)) { append(" 次") }
                },
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                maxLines = 1,
            )
        }
        MetricCard(
            title = "已为您节省",
            background = SurfaceWhite,
            titleColor = Brown,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            SavedTimeValue(
                savedSeconds = snapshot.totalSkips.toLong() * SECONDS_SAVED_PER_AD,
                numberColor = AccentDeep,
                unitColor = Brown,
            )
        }
    }
}

@Composable
private fun MetricCard(
    title: String,
    background: Color,
    titleColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = background,
        shadowElevation = 5.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = titleColor, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SavedTimeValue(savedSeconds: Long, numberColor: Color, unitColor: Color, modifier: Modifier = Modifier) {
    val parts = savedTimeParts(savedSeconds)
    val text = buildAnnotatedString {
        parts.forEachIndexed { index, part ->
            val numberSize = if (part.second == "秒") 21.sp else 24.sp
            withStyle(SpanStyle(color = numberColor, fontSize = numberSize, fontWeight = FontWeight.Bold)) {
                append(part.first.toString())
            }
            withStyle(SpanStyle(color = unitColor, fontSize = 10.sp)) { append(part.second) }
            if (index != parts.lastIndex) append(" ")
        }
    }
    Text(text = text, style = MaterialTheme.typography.bodyMedium.tabularNumbers(), maxLines = 1, modifier = modifier)
}

private fun savedTimeParts(totalSeconds: Long): List<Pair<Long, String>> {
    val safeSeconds = totalSeconds.coerceAtLeast(0L)
    val hours = safeSeconds / 3600L
    val minutes = (safeSeconds % 3600L) / 60L
    val seconds = safeSeconds % 60L
    val parts = buildList {
        if (hours > 0L) add(hours to "小时")
        if (minutes > 0L) add(minutes to "分")
        if (seconds > 0L || isEmpty()) add(seconds to "秒")
    }
    return parts
}
@Composable
private fun RecentActivitySection(snapshot: AppSnapshot, onViewAll: () -> Unit) {
    val previewLogs = snapshot.logs.take(2)
    Column {
        SectionHeading("最近跳过", "查看全部 ›", onViewAll)
        Spacer(Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = SurfaceWhite,
            border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        ) {
            if (previewLogs.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(AccentSoft), contentAlignment = Alignment.Center) {
                        Text("轻", style = MaterialTheme.typography.titleMedium, color = Brown, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("还没有跳过记录", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
                        Text("开启服务后，识别成功的广告会显示在这里。", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            } else {
                Column {
                    previewLogs.forEachIndexed { index, log ->
                        SkipLogRow(log = log, index = index)
                        if (index < previewLogs.lastIndex) {
                            HorizontalDivider(color = Line, modifier = Modifier.padding(start = 72.dp, end = 14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkipLogRow(log: SkipLogEntry, index: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val avatarBg = listOf(BlueSoft, CoralSoft, GreenSoft, AccentSoft)[index % 4]
        val avatarFg = listOf(Blue, Coral, Green, Brown)[index % 4]
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(avatarBg), contentAlignment = Alignment.Center) {
            Text(log.appName.take(1), style = MaterialTheme.typography.titleMedium, color = avatarFg, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(log.appName, style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("匹配「${log.keyword}」 · ${formatSkipTime(log.timestamp)}", style = MaterialTheme.typography.bodySmall.tabularNumbers(), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Pill("已跳过", success = true)
    }
}

@Composable
private fun SkipHistoryDialog(logs: List<SkipLogEntry>, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.82f).widthIn(max = 620.dp),
                shape = RoundedCornerShape(26.dp),
                color = SurfaceWhite,
                shadowElevation = 24.dp,
            ) {
                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text("全部跳过记录", style = MaterialTheme.typography.headlineSmall, color = Ink, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (logs.isEmpty()) "暂无记录" else "共 ${logs.size} 条 · 上下滑动查看更多",
                                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                color = Muted,
                            )
                        }
                        CloseCircleButton(onClick = onDismiss)
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = Line)
                    if (logs.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("还没有跳过记录", style = MaterialTheme.typography.bodyMedium, color = Muted)
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            itemsIndexed(logs, key = { _, log -> log.id }) { index, log ->
                                SkipLogRow(log = log, index = index)
                                if (index < logs.lastIndex) {
                                    HorizontalDivider(color = Line, modifier = Modifier.padding(start = 72.dp, end = 14.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("记录仅保存在本机", style = MaterialTheme.typography.labelSmall, color = Faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun KeywordSummary(snapshot: AppSnapshot, onManage: () -> Unit) {
    Column {
        SectionHeading("识别关键词", "管理全部 ›", onManage)
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            snapshot.defaultKeywords.forEach { keyword ->
                KeywordChip(keyword, background = AccentSoft, tint = Brown)
            }
            snapshot.customKeywords.filter { it.enabled }.forEach { keyword ->
                KeywordChip(
                    keyword.text,
                    background = SurfaceWhite,
                    modifier = Modifier.border(0.6.dp, Line, CircleShape),
                )
            }
        }
    }
}

@Composable
fun PrivacyCard(large: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceAlt)
            .border(0.6.dp, Line, RoundedCornerShape(18.dp))
            .padding(if (large) 18.dp else 15.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(GreenSoft), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_heroicons_shield_check_outline),
                contentDescription = null,
                tint = Green,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column {
            Text("只在屏幕中查找关键词", style = MaterialTheme.typography.titleSmall, color = Ink, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "屏幕内容、关键词、白名单和跳过记录都只保存在本机；技术展示版不联网，也不包含账号、支付或云端同步。",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}


private fun formatSkipTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000} 分钟前"
        diff < 7_200_000 -> "1 小时前"
        else -> java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
    }
}


