package com.qingtiao.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun KeywordsScreen(
    snapshot: AppSnapshot,
    expanded: Boolean,
    onToggleKeyword: (String) -> Unit,
    onDeleteKeyword: (String) -> Unit,
    onAddKeyword: () -> Unit,
    onScanDurationChange: (Int) -> Unit,
    onOpenWhitelist: () -> Unit,
) {
    val pageScrollState = rememberScrollState()
    val contentModifier = Modifier
        .fillMaxSize()
        .verticalScroll(pageScrollState)
        .padding(horizontal = if (expanded) LayoutTokens.PageGutterExpanded else LayoutTokens.PageGutterCompact)
        .padding(
            top = if (expanded) LayoutTokens.PageTopExpanded else LayoutTokens.PageTopCompact,
            bottom = LayoutTokens.PageBottom,
        )

    Column(contentModifier) {
        Text(
            "工具",
            style = MaterialTheme.typography.headlineLarge,
            color = Ink,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(LayoutTokens.ColumnGap))

        if (expanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LayoutTokens.ColumnGap), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1.12f)) {
                    KeywordManagementCard(snapshot, onToggleKeyword, onDeleteKeyword, onAddKeyword)
                }
                Column(Modifier.weight(0.88f)) {
                    RecognitionControlsCard(snapshot, onScanDurationChange, onOpenWhitelist)
                }
            }
        } else {
            KeywordManagementCard(snapshot, onToggleKeyword, onDeleteKeyword, onAddKeyword)
            Spacer(Modifier.height(LayoutTokens.SectionGap))
            RecognitionControlsCard(snapshot, onScanDurationChange, onOpenWhitelist)
        }
    }
}


@Composable
private fun KeywordManagementCard(
    snapshot: AppSnapshot,
    onToggleKeyword: (String) -> Unit,
    onDeleteKeyword: (String) -> Unit,
    onAddKeyword: () -> Unit,
) {
    CardShell {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "识别关键词",
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                fontWeight = FontWeight.SemiBold,
            )
            DetailButton("命中文本，就会尝试点击。默认关键词始终启用；短词更容易误触，建议填写完整按钮文案，而不是单个字。")
        }
        Spacer(Modifier.height(7.dp))
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("跳过", style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Pill("默认", success = false)
        }
        HorizontalDivider(color = Line)
        snapshot.customKeywords.forEachIndexed { index, keyword ->
            Row(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(keyword.text, style = MaterialTheme.typography.titleMedium, color = if (keyword.enabled) Ink else Faint, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(if (keyword.enabled) "自定义" else "已停用", style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.width(10.dp))
                ToggleSwitch(keyword.enabled, contentDescription = "关键词：${keyword.text}") { onToggleKeyword(keyword.id) }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(CoralSoft).clickable { onDeleteKeyword(keyword.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", style = MaterialTheme.typography.titleMedium, color = Coral, fontWeight = FontWeight.SemiBold)
                }
            }
            if (index < snapshot.customKeywords.lastIndex) HorizontalDivider(color = Line)
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton("添加关键词", Modifier.fillMaxWidth(), onAddKeyword)
    }
}

@Composable
private fun RecognitionControlsCard(
    snapshot: AppSnapshot,
    onScanDurationChange: (Int) -> Unit,
    onOpenWhitelist: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceAlt,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            DetectionSettingsContent(snapshot.scanWindowMs, onScanDurationChange)
            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = Line)
            Spacer(Modifier.height(18.dp))
            WhitelistSettingsContent(snapshot.whitelistedPackages.size, onOpenWhitelist)
        }
    }
}

@Composable
private fun CardShell(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, Line),
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}
