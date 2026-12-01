package com.codebloom.androidstudio.ui.screen.editor.tab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.common.FileIconResolver
import com.codebloom.androidstudio.ui.screen.editor.OpenFile
import com.codebloom.androidstudio.ui.theme.*

@Composable
fun TabBar(
    openFiles: List<OpenFile>,
    activePath: String?,
    onSelect: (OpenFile) -> Unit,
    onClose: (OpenFile) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    // Keep active tab visible when tabs are opened/closed rapidly
    LaunchedEffect(activePath, openFiles.size) {
        val idx = openFiles.indexOfFirst { it.path == activePath }
        if (idx >= 0 && scrollState.maxValue > 0 && openFiles.size > 1) {
            val fraction = idx.toFloat() / (openFiles.size - 1).coerceAtLeast(1)
            val targetScroll = (scrollState.maxValue * fraction).toInt()
                .coerceIn(0, scrollState.maxValue)
            scrollState.animateScrollTo(targetScroll)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(BgSurface)
            .horizontalScroll(scrollState)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        openFiles.forEach { file ->
            key(file.path) {
                val currentFile by rememberUpdatedState(file)
                val currentOnSelect by rememberUpdatedState(onSelect)
                val currentOnClose by rememberUpdatedState(onClose)

                var tabVisible by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { tabVisible = true }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = tabVisible,
                        enter = slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = spring(dampingRatio = 0.75f, stiffness = 350f)
                        ) + expandHorizontally(
                            expandFrom = Alignment.End,
                            animationSpec = tween(200)
                        ) + fadeIn(animationSpec = tween(180)),
                        exit = slideOutHorizontally(
                            targetOffsetX = { it },
                            animationSpec = tween(180)
                        ) + shrinkHorizontally(
                            shrinkTowards = Alignment.End,
                            animationSpec = tween(180)
                        ) + fadeOut(animationSpec = tween(150))
                    ) {
                        TabItem(
                            file = currentFile,
                            isActive = currentFile.path == activePath,
                            onSelect = { currentOnSelect(currentFile) },
                            onClose = { currentOnClose(currentFile) }
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
}

@Composable
private fun TabItem(
    file: OpenFile,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            isActive && AppThemeColors.dark -> Color(0xFF35373C)
            isActive && !AppThemeColors.dark -> Color(0xFFE0E0EA)
            else -> Color.Transparent
        },
        animationSpec = tween(220),
        label = "tabBg"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isActive) Accent.copy(alpha = 0.5f) else Color.Transparent,
        animationSpec = tween(220),
        label = "tabBorder"
    )

    val textColor by animateColorAsState(
        targetValue = if (isActive) TextPrimary else TextSecond,
        animationSpec = tween(220),
        label = "tabText"
    )

    val fileColor = FileIconResolver.colorFor(file.name)
    val iconTint by animateColorAsState(
        targetValue = if (isActive) fileColor else fileColor.copy(alpha = 0.55f),
        animationSpec = tween(220),
        label = "tabIcon"
    )

    val scale by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.97f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "tabScale"
    )

    val accentAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(220),
        label = "accentAlpha"
    )

    Box(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .then(
                if (isActive) Modifier.background(borderColor.copy(alpha = 0.1f))
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onSelect)
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = FileIconResolver.iconFor(file.name),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = file.name,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )

            AnimatedVisibility(
                visible = file.isDirty,
                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
            ) {
                Row {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Warning)
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = if (isActive) TextSecond else TextMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        if (accentAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.75f)
                    .height(2.dp)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Accent.copy(alpha = accentAlpha))
            )
        }
    }
}
