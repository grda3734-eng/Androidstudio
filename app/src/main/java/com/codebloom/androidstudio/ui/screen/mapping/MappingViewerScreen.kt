package com.codebloom.androidstudio.ui.screen.mapping


import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.common.util.ShareHelper
import com.codebloom.androidstudio.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MappingViewerScreen(
    projectPath: String,
    onBack: () -> Unit = {},
    viewModel: MappingViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(projectPath) { viewModel.load(projectPath) }

    Scaffold(
        containerColor = BgMain,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Mapping Viewer", fontSize = 17.sp,
                            fontWeight = FontWeight.Bold, color = TextPrimary)
                        if (state.projectName.isNotBlank()) {
                            Text(state.projectName, fontSize = 11.sp, color = TextMuted)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgSurface)
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            return@Scaffold
        }

        if (!state.hasMapping) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Info, null, tint = Warning.copy(alpha = 0.6f),
                        modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("No mapping file", color = TextPrimary,
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(state.error ?: "Build a Release APK first",
                        color = TextSecond, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Success.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.CheckCircle, null,
                                tint = Success, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mapping loaded", color = TextPrimary,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(state.mappingFile?.name ?: "",
                                color = TextMuted, fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatItem("Classes", "${state.totalClasses}", Modifier.weight(1f))
                        Spacer(Modifier.width(10.dp))
                        StatItem("Methods", "${state.totalMethods}", Modifier.weight(1f))
                    }
                }
            }

            Text("Search class", color = TextSecond, fontSize = 12.sp,
                fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = { viewModel.updateQuery(it) },
                        placeholder = {
                            Text("com.example.MainActivity  or  a.b.c",
                                color = TextMuted, fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace)
                        },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = Accent) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Search
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = Accent,
                            unfocusedBorderColor = DividerLine,
                            focusedContainerColor = BgDeep,
                            unfocusedContainerColor = BgDeep,
                            cursorColor = Accent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(visible = state.searchResult != null) {
                        state.searchResult?.let { entry ->
                            Column(Modifier.padding(top = 14.dp)) {
                                ResultRow("Original", entry.originalName, Success)
                                Spacer(Modifier.height(4.dp))
                                ResultRow("Obfuscated", entry.obfuscatedName, Warning)
                                if (entry.methods.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text("Methods (${entry.methods.size})",
                                        color = TextPrimary, fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp))
                                    entry.methods.entries.take(20).forEach { (obf, orig) ->
                                        Text("$orig  ->  $obf", color = TextSecond,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 14.sp)
                                    }
                                    if (entry.methods.size > 20) {
                                        Text("...and ${entry.methods.size - 20} more",
                                            color = TextMuted, fontSize = 10.sp,
                                            modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = state.searchNotFound) {
                        Text("No match found for \"${state.query}\"",
                            color = Warning, fontSize = 12.sp,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.BugReport, null, tint = Accent,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Deobfuscate stacktrace", color = TextPrimary,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Paste a crash log to translate",
                                color = TextMuted, fontSize = 11.sp)
                        }
                        TextButton(onClick = { viewModel.toggleDeobfuscator() }) {
                            Text(if (state.showDeobfuscator) "Hide" else "Show",
                                color = Accent, fontSize = 12.sp)
                        }
                    }

                    AnimatedVisibility(visible = state.showDeobfuscator) {
                        Column(Modifier.padding(top = 14.dp)) {
                            OutlinedTextField(
                                value = state.stacktraceInput,
                                onValueChange = { viewModel.updateStacktraceInput(it) },
                                placeholder = {
                                    Text("at a.b.c.a(SourceFile:42)",
                                        color = TextMuted, fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace)
                                },
                                minLines = 4,
                                maxLines = 8,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedBorderColor = Accent,
                                    unfocusedBorderColor = DividerLine,
                                    focusedContainerColor = BgDeep,
                                    unfocusedContainerColor = BgDeep,
                                    cursorColor = Accent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { viewModel.deobfuscate() },
                                    enabled = state.canDeobfuscate,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Accent,
                                        contentColor = BgDeep
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AutoFixHigh, null,
                                        modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Deobfuscate", fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = { viewModel.clearStacktrace() },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = TextSecond
                                    )
                                ) {
                                    Text("Clear", fontSize = 12.sp)
                                }
                            }

                            if (state.stacktraceOutput.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Result", color = TextPrimary,
                                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            ShareHelper.copyToClipboard(
                                                context, state.stacktraceOutput,
                                                "Deobfuscated stacktrace"
                                            )
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, "Copy",
                                            tint = Accent, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BgDeep)
                                        .padding(12.dp)
                                ) {
                                    Text(state.stacktraceOutput,
                                        color = Success, fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 15.sp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = BgDeep),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(label, color = TextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Accent, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextMuted, fontSize = 11.sp,
            modifier = Modifier.width(80.dp))
        Text(value, color = accent, fontSize = 12.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f))
    }
}
