package com.codebloom.androidstudio.ui.screen.editor.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.codebloom.androidstudio.ui.screen.editor.BuildPhase
import com.codebloom.androidstudio.ui.screen.editor.EditorState
import com.codebloom.androidstudio.ui.screen.editor.LogLevel
import com.codebloom.androidstudio.ui.theme.*

@Composable
fun BuildDialog(
    state: EditorState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    // ═══ smooth progress bar ═══
    val animatedProgress by animateFloatAsState(
        targetValue = state.buildProgress,
        animationSpec = tween(
            durationMillis = 500,
            easing = FastOutSlowInEasing
        ),
        label = "buildProgressAnim"
    )

    Dialog(onDismissRequest = { if (!state.isBuilding) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = BgElevated,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // ═══ Header ═══
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when (state.buildPhase) {
                                    BuildPhase.DONE -> Success.copy(alpha = 0.15f)
                                    BuildPhase.FAILED -> ErrorRed.copy(alpha = 0.15f)
                                    else -> Accent.copy(alpha = 0.15f)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (state.buildPhase) {
                                BuildPhase.DONE -> Icons.Default.CheckCircle
                                BuildPhase.FAILED -> Icons.Default.Error
                                else -> Icons.Default.PlayArrow
                            },
                            contentDescription = null,
                            tint = when (state.buildPhase) {
                                BuildPhase.DONE -> Success
                                BuildPhase.FAILED -> ErrorRed
                                else -> Accent
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (state.buildPhase) {
                                BuildPhase.DONE -> "Build Success"
                                BuildPhase.FAILED -> "Build Failed"
                                else -> "Building..."
                            },
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = state.buildStepLabel,
                            color = TextSecond,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ═══ Progress Bar ═══
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = when (state.buildPhase) {
                        BuildPhase.DONE -> Success
                        BuildPhase.FAILED -> ErrorRed
                        else -> Accent
                    },
                    trackColor = BgSurface
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "${(animatedProgress * 100).toInt()}%",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(Modifier.height(16.dp))

                // ═══ Live Log ═══
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgDeep)
                        .padding(10.dp)
                ) {
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                    ) {
                        state.buildLog.takeLast(20).forEach { entry ->
                            Text(
                                text = "[${entry.time}] ${entry.message}",
                                color = when (entry.level) {
                                    LogLevel.SUCCESS -> Success
                                    LogLevel.WARNING -> Warning
                                    LogLevel.ERROR -> ErrorRed
                                    LogLevel.INFO -> TextSecond
                                },
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ═══ Buttons ═══
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (state.isBuilding) {
                        val canCancel = state.buildPhase != BuildPhase.FAILED &&
                                        state.buildPhase != BuildPhase.DONE
                        TextButton(
                            onClick = { if (canCancel) onCancel() },
                            enabled = canCancel
                        ) {
                            Text(
                                if (canCancel) "Cancel" else "Cancelling…",
                                color = if (canCancel) ErrorRed else TextMuted
                            )
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Accent,
                                contentColor = BgDeep
                            )
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
