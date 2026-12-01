package com.codebloom.androidstudio.ui.screen.dependencies


import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.ui.screen.dependencies.component.*
import com.codebloom.androidstudio.ui.screen.dependencies.tree.DependencyTreeViewer
import com.codebloom.androidstudio.ui.screen.dependencies.tree.DependencyTreeBuilder
import androidx.compose.material.icons.filled.AccountTree
import com.codebloom.androidstudio.ui.theme.*
import com.codebloom.androidstudio.ui.component.AppAlertDialog

/**
 * DependenciesScreen — standalone wrapper (still used by any legacy
 * direct navigation). Embeds [DependenciesContent] with a simple top-bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DependenciesScreen(
    projectPath: String,
    onBack: () -> Unit = {},
    viewModel: DependencyViewModel = viewModel()
) {
    Scaffold(
        containerColor = BgMain,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Dependencies",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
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
        DependenciesContent(
            projectPath = projectPath,
            viewModel = viewModel,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
    }
}

/**
 * DependenciesContent — reusable content, embedded into the ProjectSettings
 * tab (Settings + Dependencies) as well as the standalone DependenciesScreen.
 *
 * Includes:
 *   • inline toolbar (tree toggle, refresh, cancel-download)
 *   • header card + download progress
 *   • repositories section
 *   • libraries list (with per-row insight dialog + pin/exclusion menus)
 *   • cache-info card
 *   • AddLibrary / AddRepository dialogs
 *   • floating "Add Library" button at bottom-end
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DependenciesContent(
    projectPath: String,
    viewModel: DependencyViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showTree by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    // ─── Notification permission (needed for FGS download progress) ───
    var pendingDownloadAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingDownloadAction
        pendingDownloadAction = null
        if (!granted) {
            android.widget.Toast.makeText(
                context,
                "Notifications disabled — download will run silently",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
        action?.invoke()
    }
    fun ensureNotificationThen(action: () -> Unit) {
        if (com.codebloom.androidstudio.common.permission.NotificationPermission.hasAccess(context)) {
            action()
        } else if (android.os.Build.VERSION.SDK_INT >= 33) {
            pendingDownloadAction = action
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    LaunchedEffect(projectPath) { viewModel.load(projectPath) }

    LaunchedEffect(state.errorMessage, state.successMessage) {
        val err = state.errorMessage
        val ok = state.successMessage
        when {
            err != null -> {
                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                viewModel.consumeMessages()
            }
            ok != null -> {
                Toast.makeText(context, ok, Toast.LENGTH_SHORT).show()
                viewModel.consumeMessages()
            }
        }
    }

    Box(modifier) {
        Column(Modifier.fillMaxSize()) {

            // ═══ Inline toolbar ═══
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgSurface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showTree = !showTree }) {
                    Icon(
                        Icons.Default.AccountTree,
                        contentDescription = if (showTree) "Show List" else "Show Tree",
                        tint = if (showTree) Accent else TextSecond
                    )
                }
                Spacer(Modifier.weight(1f))
                if (state.isDownloading) {
                    TextButton(onClick = { viewModel.cancelDownload() }) {
                        Icon(Icons.Default.Close, null, tint = ErrorRed,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancel", color = ErrorRed, fontSize = 13.sp)
                    }
                } else {
                    IconButton(
                        onClick = { ensureNotificationThen { viewModel.downloadAll() } },
                        enabled = state.roots.isNotEmpty()
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            "Refresh",
                            tint = if (state.roots.isNotEmpty()) Accent else TextMuted
                        )
                    }
                }
            }

            when {
                state.isLoading -> {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Accent)
                    }
                }
                showTree -> {
                    val resolvedByKey = state.rows.mapNotNull { row ->
                        row.resolved?.let { row.key to it }
                    }.toMap()
                    val treeNodes = DependencyTreeBuilder.fromRows(
                        roots = state.roots,
                        resolvedByKey = resolvedByKey,
                    )
                    DependencyTreeViewer(
                        nodes = treeNodes,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 100.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { HeaderCard(state) }

                        if (state.isDownloading) {
                            item { DownloadProgressCard(state) }
                        }

                        item {
                            RepositoriesSection(
                                repositories = state.repositories,
                                expanded = state.showRepoManager,
                                onToggle = { viewModel.toggleRepoManager() },
                                onAdd = { viewModel.showAddRepoDialog() },
                                onRemove = { viewModel.removeRepository(it) },
                                onToggleEnabled = { id, e -> viewModel.setRepoEnabled(id, e) },
                                onMoveUp = { viewModel.moveRepoUp(it) },
                                onMoveDown = { viewModel.moveRepoDown(it) },
                                onReset = { viewModel.resetReposToDefaults() }
                            )
                        }

                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Icon(Icons.Default.Extension, null, tint = Accent,
                                    modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Libraries", color = TextPrimary, fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                if (state.rows.isNotEmpty()) {
                                    Text("${state.rows.size}", color = TextMuted, fontSize = 12.sp)
                                }
                            }
                        }

                        if (state.rows.isEmpty()) {
                            item { EmptyLibraries() }
                        }

                        items(state.rows, key = { it.key }) { row ->
                            var insightRow by remember { mutableStateOf<DependencyRow?>(null) }
                            LibraryCard(
                                row = row,
                                removing = state.removingKey == row.key,
                                onRemove = { viewModel.removeLibrary(row.key) },
                                onForceVersion = { v -> viewModel.forceVersion(row.key, v) },
                                onClearForce = { viewModel.clearForcedVersion(row.key) },
                                onAddExclusion = { g, a -> viewModel.addExclusion(row.key, g, a) },
                                onShowInsight = { insightRow = row }
                            )
                            if (insightRow?.key == row.key) {
                                InsightDialog(
                                    projectPath = projectPath,
                                    query = row.request.key,
                                    onDismiss = { insightRow = null }
                                )
                            }
                        }

                        if (state.rows.isNotEmpty()) {
                            item { CacheInfoCard(onClear = { viewModel.clearCache() }) }
                        }
                    }
                }
            }
        }

        // ═══ FAB ═══
        if (!state.isDownloading) {
            ExtendedFloatingActionButton(
                onClick = { viewModel.showAddLibDialog() },
                icon = { Icon(Icons.Default.Add, null, tint = BgDeep) },
                text = { Text("Add Library", fontWeight = FontWeight.SemiBold,
                    color = BgDeep) },
                containerColor = Accent,
                contentColor = BgDeep,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }
    }

    // ═══ Dialogs ═══
    if (state.showAddLibDialog) {
        AddLibraryDialog(
            onDismiss = { viewModel.hideAddLibDialog() },
            onConfirm = { coord ->
                ensureNotificationThen { viewModel.addLibrary(coord) }
                true
            }
        )
    }

    if (state.showAddRepoDialog) {
        AddRepositoryDialog(
            onDismiss = { viewModel.hideAddRepoDialog() },
            onConfirm = { name, url -> viewModel.addRepository(name, url) }
        )
    }
}

// ═══════════════════════════════════════════════════════════════
//  Header Card
// ═══════════════════════════════════════════════════════════════

@Composable
private fun HeaderCard(state: DependencyUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(
                    Accent.copy(alpha = 0.85f),
                    Color(0xFF7C3AED).copy(alpha = 0.85f)
                )))
                .padding(20.dp)
        ) {
            Column {
                Text("Package Manager",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("${state.roots.size} librar${if (state.roots.size == 1) "y" else "ies"}",
                    color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Gradle-like resolution · Maven Central · Google Maven · JitPack",
                    color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Download Progress
// ═══════════════════════════════════════════════════════════════

@Composable
private fun DownloadProgressCard(state: DependencyUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Accent
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Downloading dependencies", color = TextPrimary,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (state.downloadPhase.isNotBlank()) {
                        Text(state.downloadPhase, color = TextSecond,
                            fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (state.downloadTotal > 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.downloadCurrent.toFloat() / state.downloadTotal },
                    modifier = Modifier.fillMaxWidth().height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = Accent,
                    trackColor = BgDeep
                )
                Spacer(Modifier.height(4.dp))
                Text("${state.downloadCurrent} / ${state.downloadTotal}",
                    color = TextMuted, fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Empty state
// ═══════════════════════════════════════════════════════════════

@Composable
private fun EmptyLibraries() {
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
            Icon(Icons.Default.ExtensionOff, null,
                tint = TextMuted.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("No libraries yet", color = TextSecond, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("Tap + to add your first dependency",
                color = TextMuted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text("e.g. com.google.code.gson:gson:2.10.1", color = Accent,
                fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Cache Info
// ═══════════════════════════════════════════════════════════════

@Composable
private fun CacheInfoCard(onClear: () -> Unit) {
    var showConfirm by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Storage, null, tint = TextMuted,
                modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Shared cache", color = TextPrimary, fontSize = 13.sp,
                    fontWeight = FontWeight.Medium)
                Text("Reused across all projects",
                    color = TextMuted, fontSize = 11.sp)
            }
            TextButton(onClick = { showConfirm = true }) {
                Text("Clear", color = ErrorRed, fontSize = 13.sp)
            }
        }
    }

    if (showConfirm) {
        AppAlertDialog(
            onDismissRequest = { showConfirm = false },
            containerColor = BgElevated,
            title = { Text("Clear dependency cache?", color = TextPrimary,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("All downloaded libraries will be removed. " +
                "You'll need to re-download on next build.",
                color = TextSecond, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = { showConfirm = false; onClear() }) {
                    Text("Clear", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text("Cancel", color = TextSecond)
                }
            }
        )
    }
}

// FIX-FEATURE7-INSIGHT: shows dependency insight as a dialog.
@androidx.compose.material3.ExperimentalMaterial3Api
@androidx.compose.runtime.Composable
private fun InsightDialog(
    projectPath: String,
    query: String,
    onDismiss: () -> Unit
) {
    val graph = com.codebloom.androidstudio.data.dependency.DependencyGraphCache.get(projectPath)
    val report = if (graph != null) {
        com.codebloom.androidstudio.data.dependency.DependencyInsight.analyze(
            nodes = graph.nodes,
            roots = graph.nodes.filter { it.depth == 0 }.map { it.request },
            query = query
        )
    } else null

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = { Text("Why $query?", color = TextPrimary) },
        text = {
            androidx.compose.foundation.layout.Column {
                if (graph == null) {
                    Text("Graph not available yet. Run a build first.",
                        color = TextMuted, fontSize = 13.sp)
                } else if (report == null || report.notFound) {
                    Text("No match found in dependency graph.",
                        color = TextMuted, fontSize = 13.sp)
                } else {
                    val pretty = report.pretty()
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(400.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDeep)
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(pretty, color = TextSecond, fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Close", color = Accent)
            }
        }
    )
}
