package com.qingtiao.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private val OnboardingYellow = Color(0xFFFFE8A8)

private data class NewUserOnboardingPage(
    val imageRes: Int,
    val title: String,
    val body: String,
)

private val newUserOnboardingPages = listOf(
    NewUserOnboardingPage(
        imageRes = R.drawable.onboarding_page_1,
        title = "开屏广告，轻轻跳过",
        body = "打开常用 App 时，不用满屏找那个小小的「跳过」，也不用盯着倒计时。\n轻跳会替你找到它，顺手点掉。",
    ),
    NewUserOnboardingPage(
        imageRes = R.drawable.onboarding_page_2,
        title = "花式跳跃？！",
        body = "大多数 App 的跳过按钮为「跳过」；偶尔也会写成「关闭」或者「skip」。\n遇到不一样的说法，把它加进自定义关键词，轻跳会替你记住。",
    ),
    NewUserOnboardingPage(
        imageRes = R.drawable.onboarding_page_3,
        title = "起跳前做好热身",
        body = "轻跳会在每次打开 App 后的几秒内识别屏幕并自动点击。\n它需要无障碍服务看屏幕、点按钮，还得让系统别把它从后台清掉：电池无限制、允许自启动、防止后台清理。\n放心吧，在后台它几乎不耗电。",
    ),
    NewUserOnboardingPage(
        imageRes = R.drawable.onboarding_page_4,
        title = "担心隐私泄露？",
        body = "轻跳只在你打开第三方 App 后的检测时间里看屏幕，识别在本机完成，画面不会上传。\n关键词、白名单和跳过记录都只保存在本机；本展示版不联网，也不包含账号、会员或支付系统。\n你随时可以关掉无障碍服务，它就会立刻停手。",
    ),
)

@Composable
fun NewUserOnboardingScreen(onFinish: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { newUserOnboardingPages.size })
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OnboardingYellow)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { pageIndex ->
                val pageOffset = (
                    (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
                    ).absoluteValue.coerceIn(0f, 1f)
                OnboardingPage(
                    page = newUserOnboardingPages[pageIndex],
                    pageOffset = pageOffset,
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    repeat(newUserOnboardingPages.size) { index ->
                        val selected = pagerState.currentPage == index
                        val indicatorScale by animateFloatAsState(
                            targetValue = if (selected) 1f else 8f / 24f,
                            animationSpec = tween(240),
                            label = "onboarding-dot-scale",
                        )
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(8.dp)
                                .graphicsLayer { scaleX = indicatorScale }
                                .clip(CircleShape)
                                .background(if (selected) Brown else Brown.copy(alpha = 0.24f)),
                        )
                    }
                }

                if (pagerState.currentPage == newUserOnboardingPages.lastIndex) {
                    FinishOnboardingButton(onClick = onFinish)
                } else {
                    NextOnboardingButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingPage(page: NewUserOnboardingPage, pageOffset: Float) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val imageSize = minOf(maxWidth * 0.82f, maxHeight * 0.46f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .graphicsLayer {
                    alpha = 1f - pageOffset * 0.18f
                    translationY = pageOffset * 18.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            Image(
                painter = painterResource(page.imageRes),
                contentDescription = null,
                modifier = Modifier.size(imageSize),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                page.title,
                modifier = Modifier.fillMaxWidth(),
                color = Brown,
                fontSize = 34.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                page.body,
                modifier = Modifier.fillMaxWidth(),
                color = Brown.copy(alpha = 0.78f),
                fontSize = 17.sp,
                lineHeight = 27.sp,
            )
        }
    }
}

@Composable
private fun NextOnboardingButton(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "onboarding-next-scale",
    )
    Box(
        modifier = Modifier
            .size(62.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Brown)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_phosphor_arrow_arc_right),
            contentDescription = "下一页",
            tint = BrandAmber,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun FinishOnboardingButton(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 520f),
        label = "onboarding-finish-scale",
    )
    Box(
        modifier = Modifier
            .width(150.dp)
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFFFFE29A))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "起跳！",
            color = Brown,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

