package com.qingtiao.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun GuideScreen(
    serviceEnabled: Boolean,
    batteryUnrestricted: Boolean,
    autoStartConfirmed: Boolean,
    expanded: Boolean,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAutoStartSettings: () -> Unit,
    onConfirmAutoStart: () -> Unit,
    onRequestScreenCapture: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var awaitingAutoStartReturn by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingAutoStartReturn) {
                onConfirmAutoStart()
                awaitingAutoStartReturn = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val baseTypography = MaterialTheme.typography
    val guideTypography = baseTypography.copy(
        bodySmall = baseTypography.bodySmall.copy(fontFamily = FontFamily.Default),
        bodyMedium = baseTypography.bodyMedium.copy(fontFamily = FontFamily.Default),
        labelSmall = baseTypography.labelSmall.copy(fontFamily = FontFamily.Default),
        labelMedium = baseTypography.labelMedium.copy(fontFamily = FontFamily.Default),
        labelLarge = baseTypography.labelLarge.copy(fontFamily = FontFamily.Default),
    )
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = guideTypography,
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (expanded) LayoutTokens.PageGutterExpanded else LayoutTokens.PageGutterCompact)
            .padding(
                top = if (expanded) LayoutTokens.PageTopExpanded else 16.dp,
                bottom = LayoutTokens.PageBottom,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            CloseCircleButton(onClick = onBack)
        }
        Spacer(Modifier.height(10.dp))
        Surface(shape = RoundedCornerShape(24.dp), color = Brown, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(24.dp)) {
                Text("让轻跳看见\n「跳过」按钮", style = MaterialTheme.typography.displayMedium, color = SurfaceWhite)
                Spacer(Modifier.height(10.dp))
                Text(if (serviceEnabled) "无障碍服务已开启，可前往系统设置检查状态。" else "系统权限只在本地生效，可随时关闭。", style = MaterialTheme.typography.bodySmall, color = OnDarkMuted)
            }
        }
        Spacer(Modifier.height(LayoutTokens.SectionGap))
        Text("按顺序完成这4步", style = MaterialTheme.typography.titleLarge, color = Ink, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(LayoutTokens.ContentGap))

        SetupStepCard(
            index = 1,
            iconRes = R.drawable.ic_heroicons_battery_100,
            title = "电池设置改成「无限制」",
            detail = "系统默认会对后台应用省电，轻跳被挂起后就收不到开屏事件，表现为完全没反应。\n" +
                "路径：设置 → 应用 → 轻跳 → 耗电管理（部分机型叫「电池」）→ 选择「无限制」，" +
                "并打开「允许后台活动」。",
            statusText = if (batteryUnrestricted) "已完成" else "待设置",
            done = batteryUnrestricted,
            actionText = "打开电池设置",
            onAction = onOpenBatterySettings,
        )
        Spacer(Modifier.height(LayoutTokens.ContentGap))

        SetupStepCard(
            index = 2,
            iconRes = R.drawable.ic_heroicons_rocket_launch,
            title = "允许自启动",
            detail = "应用被系统冻结后，即使无障碍服务已开启也不会执行。\n" +
                "小米 / Redmi：安全中心 → 应用管理 → 自启动；华为 / 荣耀：手机管家 → 启动管理；" +
                "OPPO / vivo / 一加：设置 → 应用 → 自启动。找不到就用下方按钮打开应用详情，再进「权限」。",
            statusText = if (autoStartConfirmed) "已完成" else "待确认",
            done = autoStartConfirmed,
            actionText = if (autoStartConfirmed) "再次打开自启动设置" else "打开自启动设置",
            confirmationActionText = if (autoStartConfirmed) null else "已经开启？标记为已完成",
            onConfirmationAction = onConfirmAutoStart,
            onAction = {
                if (!autoStartConfirmed) awaitingAutoStartReturn = true
                onOpenAutoStartSettings()
            },
        )
        Spacer(Modifier.height(LayoutTokens.ContentGap))

        SetupStepCard(
            index = 3,
            iconRes = R.drawable.ic_heroicons_shield_check,
            title = "开启无障碍服务",
            detail = "这是轻跳读取界面文字、点击「跳过」按钮的权限来源。\n" +
                "路径：设置 → 无障碍 → 已下载的应用 → 打开轻跳开关。",
            statusText = if (serviceEnabled) "已开启" else "未开启",
            done = serviceEnabled,
            showPrivacyInfo = true,
            actionText = "打开无障碍设置",
            onAction = onOpenAccessibilitySettings,
        )
        Spacer(Modifier.height(16.dp))

        SetupStepCard(
            index = 4,
            iconRes = R.drawable.ic_solar_lock_keyhole_minimalistic,
            title = "防止后台被系统清理",
            detail = "在多任务界面长按轻跳卡片并选择「锁定」。这一步能减少服务被系统清理。",
            statusText = "须手动设置",
            done = false,
            imageResources = listOf(
                R.drawable.guide_step4_1,
                R.drawable.guide_step4_2,
            ),
        )
    }
    }
}

/**
 * 一步授权卡片：编号 / 标题 / 详细路径 / 完成状态 / 跳转按钮。
 */
@Composable
private fun SetupStepCard(
    index: Int,
    iconRes: Int,
    title: String,
    detail: String,
    statusText: String,
    done: Boolean,
    showPrivacyInfo: Boolean = false,
    imageResources: List<Int> = emptyList(),
    actionText: String? = null,
    confirmationActionText: String? = null,
    onConfirmationAction: (() -> Unit)? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = androidx.compose.foundation.BorderStroke(0.6.dp, if (done) GreenSoft else Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (done) GreenSoft else AccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = if (done) GreenStrong else Brown,
                        modifier = Modifier.size(23.dp),
                    )
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "STEP $index",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = if (done) GreenStrong else Muted,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Pill(statusText, success = done)
            }
            Spacer(Modifier.height(10.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted)
            if (imageResources.isNotEmpty()) {
                Spacer(Modifier.height(LayoutTokens.ContentGap))
                imageResources.forEachIndexed { imageIndex, imageRes ->
                    val painter = painterResource(imageRes)
                    val intrinsic = painter.intrinsicSize
                    val imageRatio = if (intrinsic.width > 0f && intrinsic.height > 0f) {
                        intrinsic.width / intrinsic.height
                    } else {
                        1f
                    }
                    Image(
                        painter = painter,
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(imageRatio)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    if (imageIndex < imageResources.lastIndex) {
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            if (showPrivacyInfo) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = GreenPale,
                    border = androidx.compose.foundation.BorderStroke(0.6.dp, Green.copy(alpha = 0.22f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            painter = painterResource(R.drawable.ic_heroicons_shield_check_outline),
                            contentDescription = null,
                            tint = Green,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Column {
                            Text(
                                "只在屏幕中查找关键词",
                                style = MaterialTheme.typography.titleSmall,
                                color = GreenStrong,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "屏幕内容只在本机识别、不上传；本展示版不联网，也不包含账号、会员、支付或云端同步。\n关键词、白名单和跳过记录只保存在本机，不会保存屏幕画面或 OCR 文本。",
                                style = MaterialTheme.typography.bodySmall,
                                color = GreenStrong,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(LayoutTokens.ContentGap))
                SecondaryButton(actionText, Modifier.fillMaxWidth(), onClick = onAction)
            }
            if (!done && confirmationActionText != null && onConfirmationAction != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    confirmationActionText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onConfirmationAction)
                        .padding(vertical = 9.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Brown,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}


@Composable
fun AddKeywordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> String?,
) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val suggestions = listOf("关闭", "skip", "3 秒", "5 秒")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .34f)), contentAlignment = Alignment.BottomCenter) {
            Surface(
                modifier = Modifier.fillMaxWidth().imePadding().navigationBarsPadding(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = SurfaceWhite,
                shadowElevation = 24.dp,
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).width(58.dp).height(5.dp).clip(CircleShape).background(Color(0xFFD8D1C9)))
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text("添加识别关键词", style = MaterialTheme.typography.headlineSmall, color = Ink)
                        }
                        CloseCircleButton(onClick = onDismiss)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text("识别关键词", style = MaterialTheme.typography.labelSmall, color = Muted, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(7.dp))
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it.take(16); error = null },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = MaterialTheme.typography.bodyMedium.fontFamily,
                            fontSize = 14.sp,
                            color = Ink,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Brown),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val message = onConfirm(value)
                            if (message == null) onDismiss() else error = message
                            focusManager.clearFocus()
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        decorationBox = { inner ->
                            Box(
                                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(14.dp)).background(SurfaceAlt).border(0.8.dp, if (error == null) LineStrong else Coral, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 15.dp),
                            ) {
                                if (value.isEmpty()) Text("例如：跳过 3 秒", style = MaterialTheme.typography.bodyMedium, color = Faint)
                                inner()
                            }
                        },
                    )
                    Text(error ?: " ", style = MaterialTheme.typography.labelSmall, color = Coral, modifier = Modifier.height(20.dp).padding(top = 3.dp))
                    Text("常用建议", style = MaterialTheme.typography.labelSmall, color = Muted, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        suggestions.forEach { suggestion ->
                            KeywordChip(suggestion, onClick = { value = suggestion; error = null })
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GreenPale).border(0.6.dp, GreenSoft, RoundedCornerShape(14.dp)).padding(13.dp)) {
                        Text("i", style = MaterialTheme.typography.labelMedium, color = Green, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(9.dp))
                        Text("建议填写按钮的完整可见文本。过短的关键词可能误触普通页面内容。", style = MaterialTheme.typography.bodySmall, color = BodyInk)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton("取消", Modifier.weight(.55f), onClick = onDismiss)
                        PrimaryButton("添加关键词", Modifier.weight(1f), onClick = {
                            val message = onConfirm(value)
                            if (message == null) onDismiss() else error = message
                        })
                    }
                    Spacer(Modifier.height(9.dp))
                    Text("保存后立即生效，无需重启服务", style = MaterialTheme.typography.labelSmall, color = Faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

