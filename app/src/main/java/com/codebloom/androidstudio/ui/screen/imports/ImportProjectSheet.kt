package com.codebloom.androidstudio.ui.screen.imports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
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
fun ImportProjectSheet(
    viewModel: ImportProjectViewModel,
    onProjectImported: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    
    val offsetY = remember { Animatable(screenHeightPx) }

    LaunchedEffect(Unit) {
        delay(100)
        offsetY.animateTo(0f, tween(450, easing = FastOutSlowInEasing))
    }

    val scrimAlpha = remember {
        androidx.compose.runtime.derivedStateOf {
            val progress = 1f - (offsetY.value / screenHeightPx)
            (progress * 0.6f).coerceIn(0f, 0.6f)
        }
    }

    // File Picker
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "project.caproj"
            viewModel.analyzeFile(uri, fileName)
        }
    }

    // If import is successful, close and callback
    LaunchedEffect(state.importedProjectPath) {
        val path = state.importedProjectPath // FIX: Save to local variable for Smart Cast
        if (path != null) {
            viewModel.resetState()
            onProjectImported(path)
        }
    }

    fun closeWithAnimation() {
        scope.launch {
            offsetY.animateTo(screenHeightPx, tween(250))
            viewModel.closeSheet()
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Scrim
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha.value))
                .clickable { closeWithAnimation() }
        )

        // Sheet
        val sheetHeightFraction = if (state.metadata == null) 0.45f else 0.85f
        
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(sheetHeightFraction)
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (offsetY.value > 150.dp.toPx()) closeWithAnimation()
                            else scope.launch { offsetY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch { offsetY.snapTo((offsetY.value + dragAmount).coerceAtLeast(0f)) }
                        }
                    )
                },
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = BgSurface,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Drag Handle
                Spacer(Modifier.height(12.dp))
                Box(Modifier.width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(TextMuted.copy(alpha = 0.4f)))
                Spacer(Modifier.height(24.dp))

                Text("Import Project", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("Bring your exported .caproj file back to life", fontSize = 13.sp, color = TextMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp))

                Spacer(Modifier.height(24.dp))

                if (state.metadata == null) {
                    // Initial state: Select File
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(100.dp).clip(RoundedCornerShape(24.dp)).background(Accent.copy(alpha = 0.1f)).clickable {
                                if (!state.isAnalyzing) filePickerLauncher.launch("*/*")
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isAnalyzing) {
                                CircularProgressIndicator(color = Accent)
                            } else {
                                Icon(Icons.Default.Archive, contentDescription = null, tint = Accent, modifier = Modifier.size(48.dp))
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("Select a .caproj package to import", color = TextSecond, fontSize = 14.sp, textAlign = TextAlign.Center)
                        
                        state.error?.let {
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(it, color = ErrorRed, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    // Preview State
                    val meta = state.metadata!!
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = BgDeep),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Success.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.CheckCircle, null, tint = Success, modifier = Modifier.size(24.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(meta.projectName, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        Text(meta.packageName, color = TextMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                    }
                                }
                                HorizontalDivider(color = DividerLine.copy(alpha = 0.3f), modifier = Modifier.padding(vertical = 12.dp))
                                
                                InfoRow("Min SDK", "${meta.minSdk}")
                                InfoRow("Target SDK", "${meta.targetSdk}")
                                InfoRow("Total Files", "${meta.fileCount}")
                                if (meta.author.isNotBlank()) InfoRow("Author", meta.author)
                                if (meta.description.isNotBlank()) InfoRow("Description", meta.description)
                            }
                        }

                        state.error?.let {
                            Spacer(Modifier.height(16.dp))
                            Text(it, color = ErrorRed, fontSize = 12.sp)
                        }

                        Spacer(Modifier.height(24.dp))
                        
                        Button(
                            onClick = { viewModel.confirmImport() },
                            enabled = !state.isImporting,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                        ) {
                            if (state.isImporting) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                                Text("Importing...", fontWeight = FontWeight.Bold)
                            } else {
                                Text("Import Project", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextMuted, fontSize = 13.sp)
        Text(value, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
