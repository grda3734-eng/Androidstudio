package com.codebloom.androidstudio.ui.screen.export

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.domain.usecase.export.ExportFormat
import com.codebloom.androidstudio.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportProjectScreen(
    projectPath: String,
    onBack: () -> Unit,
    onExportSuccess: () -> Unit,
    viewModel: ExportProjectViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(projectPath) { viewModel.loadProject(projectPath) }
    LaunchedEffect(state.exportedFile) { if (state.exportedFile != null) onExportSuccess() }

    Scaffold(
        containerColor = BgMain,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Export project", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Share or backup your work", fontSize = 12.sp, color = TextMuted)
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ─── Format Section ───
            Card(
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Format", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FormatOption(
                            title = "Gradle project",
                            icon = Icons.Default.Folder,
                            selected = state.format == ExportFormat.GRADLE_PROJECT,
                            modifier = Modifier.weight(1f)
                        ) { viewModel.setFormat(ExportFormat.GRADLE_PROJECT) }
                        
                        FormatOption(
                            title = "Custom package",
                            icon = Icons.Default.Android,
                            selected = state.format == ExportFormat.CUSTOM_PACKAGE,
                            modifier = Modifier.weight(1f)
                        ) { viewModel.setFormat(ExportFormat.CUSTOM_PACKAGE) }
                    }

                    Spacer(Modifier.height(12.dp))
                    
                    // Explanatory Text
                    val explanation = if (state.format == ExportFormat.GRADLE_PROJECT) {
                        "A .zip file containing your sources and generated Gradle build files. You can open it in Android Studio or build it with gradle on a PC."
                    } else {
                        "A .caproj file that anyone with this IDE can import. It includes your project structure, metadata, and optional offline dependencies."
                    }
                    
                    Surface(
                        color = Accent.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Accent.copy(alpha = 0.2f))
                    ) {
                        Text(
                            text = explanation,
                            color = TextSecond,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // ─── Details Section (Only for Custom Package) ───
            if (state.format == ExportFormat.CUSTOM_PACKAGE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BgSurface),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Package Details", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("This info will be shown to whoever imports your project.", fontSize = 11.sp, color = TextMuted)
                        Spacer(Modifier.height(16.dp))
                        
                        OutlinedTextField(
                            value = state.author,
                            onValueChange = viewModel::setAuthor,
                            label = { Text("Author (optional)") },
                            placeholder = { Text("e.g. John Doe") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = BgDeep, unfocusedContainerColor = BgDeep,
                                focusedBorderColor = Accent, unfocusedBorderColor = DividerLine
                            )
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = state.description,
                            onValueChange = viewModel::setDescription,
                            label = { Text("Description (optional)") },
                            placeholder = { Text("Brief summary of your project...") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = BgDeep, unfocusedContainerColor = BgDeep,
                                focusedBorderColor = Accent, unfocusedBorderColor = DividerLine
                            )
                        )
                    }
                }
            }

            // ─── Options Section ───
            Card(
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                shape = RoundedCornerShape(14.dp),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Options", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    
                    Row(
                        Modifier.fillMaxWidth().clickable { viewModel.setBundleDeps(!state.bundleDependencies) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(
                            checked = state.bundleDependencies,
                            onCheckedChange = { viewModel.setBundleDeps(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Accent)
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Bundle dependencies", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Text("Include downloaded libraries so the project can be imported and built completely offline. (Makes the file larger)", color = TextMuted, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }

            // ─── Error Message ───
            state.error?.let {
                Text(it, color = ErrorRed, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }

            Spacer(Modifier.weight(1f)) // Push button to bottom if space allows

            // ─── Export Button ───
            Button(
                onClick = { viewModel.startExport() },
                enabled = !state.isExporting,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
            ) {
                if (state.isExporting) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Exporting...", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                } else {
                    Text("Export Project", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FormatOption(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (selected) Accent.copy(alpha = 0.15f) else BgDeep
    val borderColor = if (selected) Accent else DividerLine
    val contentColor = if (selected) Accent else TextSecond

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = contentColor, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
