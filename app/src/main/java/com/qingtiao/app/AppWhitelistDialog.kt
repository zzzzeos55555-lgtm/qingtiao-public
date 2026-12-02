package com.qingtiao.app

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InstalledAppEntry(
    val label: String,
    val packageName: String,
)

@Composable
fun AppWhitelistDialog(
    whitelistedPackages: Set<String>,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val apps by produceState<List<InstalledAppEntry>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val packageManager = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                .mapNotNull { resolved ->
                    val packageName = resolved.activityInfo?.packageName ?: return@mapNotNull null
                    if (packageName == context.packageName) return@mapNotNull null
                    val applicationInfo = resolved.activityInfo.applicationInfo
                    InstalledAppEntry(
                        label = packageManager.getApplicationLabel(applicationInfo).toString(),
                        packageName = packageName,
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    val filteredApps = apps.orEmpty().filter { app ->
        query.isBlank() ||
            app.label.contains(query, ignoreCase = true) ||
            app.packageName.contains(query, ignoreCase = true)
    }
    val filteredWhitelist = filteredApps.filter { it.packageName in whitelistedPackages }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .fillMaxHeight(0.84f),
                shape = RoundedCornerShape(26.dp),
                color = Paper,
                shadowElevation = 24.dp,
            ) {
                Column(Modifier.fillMaxSize().padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "应用白名单",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Ink,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "已加入 ${whitelistedPackages.size} 个应用 · 打开时不识别、不点击",
                                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                color = Muted,
                            )
                        }
                        CloseCircleButton(onClick = onDismiss)
                    }
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    ) {
                        val allSelected = pagerState.currentPage == 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(if (allSelected) Brown else AccentSoft)
                                .clickable { scope.launch { pagerState.animateScrollToPage(0) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "应用列表",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (allSelected) AccentSoft else Brown,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        val whitelistSelected = pagerState.currentPage == 1
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(if (whitelistSelected) Brown else AccentSoft)
                                .clickable { scope.launch { pagerState.animateScrollToPage(1) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "白名单应用",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (whitelistSelected) AccentSoft else Brown,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(40) },
                        label = { Text("搜索应用名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    ) { page ->
                        val pageApps = if (page == 0) filteredApps else filteredWhitelist
                        when {
                            apps == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = Brown,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "正在读取已安装应用…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                }
                            }
                            pageApps.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    when {
                                        query.isNotBlank() -> "没有匹配的应用"
                                        page == 1 -> "白名单中还没有应用"
                                        else -> "没有可加入白名单的应用"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Muted,
                                )
                            }
                            else -> LazyColumn(Modifier.fillMaxSize()) {
                                itemsIndexed(pageApps, key = { _, app -> app.packageName }) { index, app ->
                                    WhitelistAppRow(
                                        app = app,
                                        index = index,
                                        checked = app.packageName in whitelistedPackages,
                                        onToggle = onToggle,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WhitelistAppRow(
    app: InstalledAppEntry,
    index: Int,
    checked: Boolean,
    onToggle: (String, Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(listOf(BlueSoft, CoralSoft, GreenSoft, AccentSoft)[index % 4], RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                app.label.take(1).ifBlank { "A" },
                color = listOf(Blue, Coral, Green, Brown)[index % 4],
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = MaterialTheme.typography.titleSmall,
                color = Ink,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ToggleSwitch(checked, contentDescription = "应用白名单：${app.label}") { enabled ->
            onToggle(app.packageName, enabled)
        }
    }
}
