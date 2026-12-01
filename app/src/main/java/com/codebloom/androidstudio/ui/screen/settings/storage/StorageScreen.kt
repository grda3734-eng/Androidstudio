package com.codebloom.androidstudio.ui.screen.settings.storage


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.ui.screen.settings.formatBytes
import com.codebloom.androidstudio.ui.theme.*
import java.util.Locale
import com.codebloom.androidstudio.ui.component.AppAlertDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    onBack: () -> Unit = {},
    viewModel: StorageViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showClearFontsConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        containerColor = BgMain,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Storage", fontSize = 17.sp,
                            fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Projects · libraries · fonts",
                            fontSize = 11.sp, color = TextMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = TextSecond)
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ─── Total Summary ───
            TotalSummaryCard(state)

            // ─── Library Cache ───
            SectionLabel("Library Cache")
            StorageRowCard(
                icon = Icons.Default.Cached,
                iconTint = Warning,
                title = "Dependency cache",
                subtitle = "${state.cacheArtifactCount} artifacts · ${formatBytes(state.cacheSizeBytes)}",
                actionText = "Clear",
                actionColor = ErrorRed,
                onAction = { showClearCacheConfirm = true }
            )

            // ─── Fonts ───
            SectionLabel("Downloaded Fonts")
            StorageRowCard(
                icon = Icons.Default.TextFields,
                iconTint = Color(0xFF8B5CF6),
                title = "Code fonts",
                subtitle = "${state.fontsCount} font(s) · ${formatBytes(state.fontsSizeBytes)}",
                actionText = if (state.fontsCount > 0) "Clear" else null,
                actionColor = ErrorRed,
                onAction = { showClearFontsConfirm = true }
            )

            // ─── Projects ───
            SectionLabel("Projects (${state.projects.size})")
            if (state.projects.isEmpty()) {
                EmptyProjectsCard()
            } else {
                state.projects.forEach { info ->
                    ProjectStorageCard(info)
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showClearCacheConfirm) {
        AppAlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Clear library cache?", color = TextPrimary,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("All downloaded libraries will be removed. " +
                "You'll need to re-download on next build.",
                color = TextSecond, fontSize = 13.sp, lineHeight = 18.sp) },
            confirmButton = {
                TextButton(onClick = {
                    showClearCacheConfirm = false
                    viewModel.clearDependencyCache()
                }) { Text("Clear", color = ErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) {
                    Text("Cancel", color = TextSecond)
                }
            }
        )
    }

    if (showClearFontsConfirm) {
        AppAlertDialog(
            onDismissRequest = { showClearFontsConfirm = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Clear downloaded fonts?", color = TextPrimary,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("All downloaded fonts will be removed. " +
                "Editor will revert to system monospace.",
                color = TextSecond, fontSize = 13.sp, lineHeight = 18.sp) },
            confirmButton = {
                TextButton(onClick = {
                    showClearFontsConfirm = false
                    viewModel.clearFonts()
                }) { Text("Clear", color = ErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearFontsConfirm = false }) {
                    Text("Cancel", color = TextSecond)
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(3.dp, 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Accent)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TotalSummaryCard(state: StorageState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(listOf(
                    Color(0xFF10B981),
                    Color(0xFF059669)
                ))
            )
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, null,
                    tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Total App Storage", color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(8.dp))
            Text(formatBytes(state.grandTotalBytes), color = Color.White,
                fontSize = 28.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(8.dp))
            Row {
                MiniStatChip("Projects", formatBytes(state.totalProjectsBytes))
                Spacer(Modifier.width(8.dp))
                MiniStatChip("Cache", formatBytes(state.cacheSizeBytes))
                Spacer(Modifier.width(8.dp))
                MiniStatChip("Fonts", formatBytes(state.fontsSizeBytes))
            }
        }
    }
}

@Composable
private fun MiniStatChip(label: String, value: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text("$label $value", color = Color.White,
            fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StorageRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    actionText: String?,
    actionColor: Color,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = TextMuted, fontSize = 11.sp)
            }
            if (actionText != null) {
                TextButton(onClick = onAction) {
                    Text(actionText, color = actionColor, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun ProjectStorageCard(info: ProjectStorageInfo) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (info.exists) Icons.Default.Folder else Icons.Default.FolderOff,
                    null, tint = if (info.exists) Accent else TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(info.name, color = TextPrimary,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(info.path, color = TextMuted,
                    fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(formatBytes(info.sizeBytes), color = Success,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace)
                Text("${info.fileCount} files", color = TextMuted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun EmptyProjectsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.FolderOff, null, tint = TextMuted.copy(alpha = 0.5f),
                modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(8.dp))
            Text("No projects yet", color = TextMuted, fontSize = 13.sp)
        }
    }
}
