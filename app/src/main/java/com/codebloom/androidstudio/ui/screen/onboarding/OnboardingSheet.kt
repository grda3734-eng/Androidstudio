package com.codebloom.androidstudio.ui.screen.onboarding

import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun OnboardingSheet(
    onDismiss: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { ONBOARDING_PAGES.size })
    val scope = rememberCoroutineScope()

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    // ─── ───
    val offsetY = remember { Animatable(screenHeightPx) }

    // ─── ───
    LaunchedEffect(Unit) {
        delay(100)
        offsetY.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
        )
    }

    // ─── ───
    val scrimAlpha = remember {
        derivedStateOf {
            val progress = 1f - (offsetY.value / screenHeightPx)
            (progress * 0.6f).coerceIn(0f, 0.6f)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // ─── Scrim) ───
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha.value))
                .clickable {
                    scope.launch {
                        offsetY.animateTo(screenHeightPx, tween(250))
                        onDismiss()
                    }
                }
        )

        // ─── ───
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (offsetY.value > 150.dp.toPx()) {
                                scope.launch {
                                    offsetY.animateTo(screenHeightPx, tween(250))
                                    onDismiss()
                                }
                            } else {
                                scope.launch {
                                    offsetY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f))
                                }
                            }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                val newValue = (offsetY.value + dragAmount).coerceAtLeast(0f)
                                offsetY.snapTo(newValue)
                            }
                        }
                    )
                },
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = BgSurface,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                // ─── Drag Handle ───
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(TextMuted.copy(alpha = 0.4f))
                )

                Spacer(Modifier.height(16.dp))

                // ─── Indicators ───
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    repeat(ONBOARDING_PAGES.size) { index ->
                        val isActive = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .height(4.dp)
                                .width(if (isActive) 32.dp else 16.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isActive) Accent else TextMuted.copy(alpha = 0.3f))
                        )
                    }
                }

                // ─── IDE (+ Carousel) ───
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = true,
                        pageSpacing = 16.dp
                    ) { page ->
                        // ─── ───
                        val pageOffset = kotlin.math.abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        val scale = lerp(start = 0.85f, stop = 1f, fraction = 1f - pageOffset.coerceIn(0f, 1f))
                        val alpha = lerp(start = 0.3f, stop = 1f, fraction = 1f - pageOffset.coerceIn(0f, 1f))

                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                }
                        ) {
                            when (ONBOARDING_PAGES[page].type) {
                                OnboardingType.EDITOR -> MockEditorView()
                                OnboardingType.DEPENDENCIES -> MockDependenciesView()
                                OnboardingType.JAVA -> MockJavaView()
                                OnboardingType.CACHE -> MockCacheView()
                                OnboardingType.PERMISSIONS -> OnboardingPermissionsSlide()
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // ─── ───
                AnimatedContent(
                    targetState = pagerState.currentPage,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { -it / 2 } + fadeOut())
                    },
                    label = "textAnim",
                    modifier = Modifier.fillMaxWidth()
                ) { targetPage ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = ONBOARDING_PAGES[targetPage].title,
                            color = TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = ONBOARDING_PAGES[targetPage].subtitle,
                            color = TextSecond,
                            fontSize = 15.sp,
                            lineHeight = 24.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(0.1f))  //

                // ─── ───
                Button(
                    onClick = {
                        if (pagerState.currentPage < ONBOARDING_PAGES.size - 1) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        } else {
                            scope.launch {
                                offsetY.animateTo(screenHeightPx, tween(250))
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .height(56.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        contentColor = BgDeep
                    )
                ) {
                    Text(
                        text = if (pagerState.currentPage == ONBOARDING_PAGES.size - 1) "Get Started" else "Continue",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // ─── ───
                if (pagerState.currentPage < ONBOARDING_PAGES.size - 1) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                offsetY.animateTo(screenHeightPx, tween(250))
                                onDismiss()
                            }
                        },
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Text("Skip for now", color = TextMuted, fontSize = 13.sp)
                    }
                } else {
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}
