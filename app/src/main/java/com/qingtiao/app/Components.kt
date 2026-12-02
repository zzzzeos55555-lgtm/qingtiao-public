package com.qingtiao.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppScreen { HOME, KEYWORDS, SETTINGS, GUIDE }
enum class NavKind { HOME, KEYWORDS, SETTINGS }

internal object LayoutTokens {
    val PageGutterCompact = 20.dp
    val PageGutterExpanded = 38.dp
    val PageTopCompact = 20.dp
    val PageTopExpanded = 32.dp
    val PageBottom = 32.dp
    val SectionGap = 20.dp
    val ColumnGap = 24.dp
    val ContentGap = 16.dp
}

@Composable
fun AppMark(size: Int = 38, inverted: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.3f).dp))
            .background(if (inverted) Accent else Brown),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_tabler_ad_circle_off),
            contentDescription = null,
            tint = if (inverted) Brown else Accent,
            modifier = Modifier.size((size * 0.62f).dp),
        )
    }
}

@Composable
fun Pill(text: String, success: Boolean = true, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (success) GreenSoft else AccentSoft)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (success) GreenStrong else Brown,
            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun CloseCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = "关闭" }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_solar_close_circle),
            contentDescription = null,
            tint = if (enabled) Brown else Faint,
            modifier = Modifier.size(25.dp),
        )
    }
}
@Composable
fun ToggleSwitch(
    checked: Boolean,
    contentDescription: String,
    onCheckedChange: (Boolean) -> Unit?,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Green else Color(0xFFCFC9C2),
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "toggle-track-color",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "toggle-thumb-offset",
    )
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Switch
                stateDescription = if (checked) "已开启" else "已关闭"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(trackColor),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .padding(start = 3.dp)
                    .size(20.dp)
                    .graphicsLayer { translationX = thumbOffset.toPx() }
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
fun BrandBar() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Paper)
            .border(width = 0.dp, color = Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("轻跳 · 技术展示版", style = MaterialTheme.typography.headlineSmall, color = Ink)
            Text("开屏广告，轻轻跳过", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
fun BottomNavigation(selected: AppScreen, onSelect: (AppScreen) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .border(width = 0.5.dp, color = Line)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        listOf(
            Triple(AppScreen.HOME, NavKind.HOME, "首页"),
            Triple(AppScreen.KEYWORDS, NavKind.KEYWORDS, "功能"),
            Triple(AppScreen.SETTINGS, NavKind.SETTINGS, "设置"),
        ).forEach { (screen, icon, label) ->
            val active = selected == screen
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(screen) }
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NavIcon(icon, if (active) Brown else Muted, Modifier.size(21.dp))
                Spacer(Modifier.height(2.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = if (active) Brown else Muted,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
fun DesktopRail(selected: AppScreen, onSelect: (AppScreen) -> Unit) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .fillMaxHeight()
            .background(Brown)
            .padding(top = 28.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppMark(42, inverted = true)
        Spacer(Modifier.height(34.dp))
        listOf(
            Triple(AppScreen.HOME, NavKind.HOME, "首页"),
            Triple(AppScreen.KEYWORDS, NavKind.KEYWORDS, "功能"),
            Triple(AppScreen.SETTINGS, NavKind.SETTINGS, "设置"),
        ).forEach { (screen, icon, label) ->
            val active = selected == screen
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (active) Accent else Color.Transparent)
                    .clickable { onSelect(screen) }
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NavIcon(icon, if (active) Brown else OnDarkMuted, Modifier.size(22.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = if (active) Brown else OnDarkMuted,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun NavIcon(kind: NavKind, color: Color, modifier: Modifier = Modifier) {
    val iconRes = when (kind) {
        NavKind.HOME -> R.drawable.ic_heroicons_home
        NavKind.KEYWORDS -> R.drawable.ic_heroicons_adjustments_vertical
        NavKind.SETTINGS -> R.drawable.ic_heroicons_cog_6_tooth
    }
    Icon(
        painter = painterResource(iconRes),
        contentDescription = null,
        tint = color,
        modifier = modifier,
    )
}
@Composable
fun DetailButton(
    detail: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = true }
                .semantics { contentDescription = "查看详情" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_hugeicons_info),
                contentDescription = null,
                tint = Brown,
                modifier = Modifier.size(21.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(14.dp),
            containerColor = SurfaceWhite,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
        ) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = BodyInk,
                modifier = Modifier.widthIn(max = 260.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
fun SectionHeading(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, fontWeight = FontWeight.SemiBold)
        if (action != null && onAction != null) {
            Box(
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    action,
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = Brown,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brown)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = SurfaceWhite, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val bg = if (danger) CoralSoft else SurfaceAlt
    val fg = if (danger) Coral else BodyInk
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .border(0.5.dp, if (danger) Color.Transparent else Line, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun KeywordChip(text: String, tint: Color = Brown, background: Color = AccentSoft, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    if (onClick == null) {
        Box(
            modifier = modifier
                .clip(CircleShape)
                .background(background)
                .padding(horizontal = 13.dp, vertical = 7.dp),
        ) {
            Text(text, color = tint, style = MaterialTheme.typography.labelMedium)
        }
    } else {
        Box(
            modifier = modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(background)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text(text, color = tint, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun CheckMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val p = Path().apply {
            moveTo(size.width * .12f, size.height * .52f)
            lineTo(size.width * .4f, size.height * .78f)
            lineTo(size.width * .9f, size.height * .2f)
        }
        drawPath(p, color, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SmallRoundIcon(icon: String, tint: Color = Brown, background: Color = AccentSoft, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(38.dp).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(icon, color = tint, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}
@Composable
fun LockMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "已锁定" }) {
        val w = size.width
        val h = size.height
        val stroke = (w * 0.11f).coerceAtLeast(1.4.dp.toPx())
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.25f, h * 0.08f),
            size = androidx.compose.ui.geometry.Size(w * 0.5f, h * 0.5f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.16f, h * 0.43f),
            size = androidx.compose.ui.geometry.Size(w * 0.68f, h * 0.48f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.1f),
        )
        drawCircle(color = Color.White, radius = w * 0.055f, center = Offset(w * 0.5f, h * 0.63f))
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.47f, h * 0.63f),
            size = androidx.compose.ui.geometry.Size(w * 0.06f, h * 0.14f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.03f),
        )
    }
}

