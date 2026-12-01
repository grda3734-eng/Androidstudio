package com.codebloom.androidstudio.ui.screen.editor

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.Manifest

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Share
import com.codebloom.androidstudio.common.logger.BuildLogExporter
import com.codebloom.androidstudio.common.util.ShareHelper
import com.codebloom.androidstudio.ui.component.InstallDiagnosticsSheet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.domain.model.flatten
import com.codebloom.androidstudio.common.permission.NotificationPermission
import com.codebloom.androidstudio.ui.component.ConfirmDialog
import com.codebloom.androidstudio.ui.screen.editor.codeeditor.CodeEditorView
import com.codebloom.androidstudio.ui.screen.editor.component.BuildDialog
import com.codebloom.androidstudio.ui.screen.editor.component.BuildVariantMenu
import com.codebloom.androidstudio.ui.screen.editor.component.ConsolePanel
import com.codebloom.androidstudio.ui.screen.editor.component.DirectoryPickerDialog
import com.codebloom.androidstudio.ui.screen.editor.component.NotificationPermissionDialog
import com.codebloom.androidstudio.ui.screen.editor.component.FileAction
import com.codebloom.androidstudio.ui.screen.editor.component.FileTree
import com.codebloom.androidstudio.ui.screen.editor.component.SearchPanel
import com.codebloom.androidstudio.ui.screen.editor.tab.TabBar
import com.codebloom.androidstudio.ui.theme.*
import com.codebloom.androidstudio.ui.component.AppAlertDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    projectId: String = "",
    onBack: () -> Unit = {},
    onOpenProjectSettings: (String) -> Unit = {},
    viewModel: EditorViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val installDiag by viewModel.lastInstallDiagnostic.collectAsStateWithLifecycle()
    var showInstallDiag by remember { mutableStateOf(false) }

    // ═══ FileTree — ═══
    val configuration = LocalConfiguration.current
    val fileTreeWidth = if (configuration.screenWidthDp < 600) 240.dp else 360.dp
    // FIX-14: console height adapts to screen
    val consoleHeight = (configuration.screenHeightDp * 0.42f).dp

    // NOTE: Auto-open of FileTree on wide screens was REMOVED by user request.
    // The tree stays closed until the user taps the folder icon.

    // ═══ ═══
    val context = LocalContext.current
    var showPermissionDialog by remember { mutableStateOf(false) }
    var showVariantMenu by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        // FIX-BUG11: after grant, show variant menu (Debug/Release) instead of
        // immediately starting a DEBUG build. This preserves the user's choice.
        if (granted) { showVariantMenu = true }
    }

    LaunchedEffect(projectId) {
        if (projectId.isNotBlank()) viewModel.loadProject(projectId)
    }

    // [UX-BACK-DIALOG] Save/Discard/Cancel when unsaved changes exist.
    // Clean exit → no dialog (matches Android Studio behaviour).
    var exiting by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    fun requestExit() {
        if (state.dirtyFiles.isEmpty()) {
            exiting = true
            viewModel.saveAllAndExit { onBack() }
        } else {
            showExitDialog = true
        }
    }
    BackHandler(enabled = true) {
        if (exiting) return@BackHandler
        requestExit()
    }

    // P0-FIX-INSTALL-DIAG-EFFECT: bridge diagnostic flow into UI
    InstallDiagEffect(
        installDiag = installDiag,
        onShow = { showInstallDiag = true },
        onDismiss = { showInstallDiag = false }
    )

    if (state.showBuildDialog) {
        BuildDialog(state, { viewModel.cancelBuild() }, { viewModel.closeBuildDialog() })
    }

    // FIX-FEATURE8-CONFLICT-DIALOG: pre-build conflict dialog

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.projectName.ifBlank { "Editor" },
                            fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = TextPrimary, maxLines = 1
                        )
                        if (state.currentFile != null) {
                            Text(
                                text = state.currentFile!!.name + if (state.hasUnsavedChanges) " ●" else "",
                                fontSize = 10.sp,
                                color = if (state.hasUnsavedChanges) Warning else TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { requestExit() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    if (state.hasUnsavedChanges) {
                        IconButton(onClick = { viewModel.saveCurrentFile() }) {
                            Icon(Icons.Default.Save, "Save", tint = Accent)
                        }
                    }
                    // ═══════════════════════════════════════════════════
                    //  BUILD_UI_V2 — Build button in topBar
                    // ═══════════════════════════════════════════════════
                    Box {
                        IconButton(
                            onClick = {
                                if (NotificationPermission.hasAccess(context)) {
                                    showVariantMenu = true
                                } else {
                                    showPermissionDialog = true
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Build",
                                tint = if (state.isBuilding) Warning else Accent
                            )
                        }
                        BuildVariantMenu(
                            expanded = showVariantMenu,
                            onDismiss = { showVariantMenu = false },
                            onSelect = { variant ->
                                viewModel.startBuild(variant)
                            },
                            releaseEnabled = true
                        )
                    }
                    IconButton(onClick = { viewModel.toggleFileTree() }) {
                        Icon(
                            if (state.showFileTree) Icons.Default.FolderOpen else Icons.Default.Folder,
                            "Files",
                            tint = if (state.showFileTree) Accent else TextSecond
                        )
                    }
                    IconButton(onClick = { viewModel.toggleConsole() }) {
                        Icon(Icons.Default.Terminal, "Console",
                            tint = if (state.showConsole) Accent else TextSecond)
                    }
                    IconButton(onClick = { viewModel.openSearchPanel() }) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Search",
                            tint = if (state.search.isOpen) Accent else TextSecond
                        )
                    }
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = state.canUndo,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (state.canUndo) TextSecond else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = state.canRedo,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Redo",
                            tint = if (state.canRedo) TextSecond else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // FIX-12: disable when projectPath is blank
                    IconButton(
                        onClick = { onOpenProjectSettings(state.projectPath) },
                        enabled = state.projectPath.isNotBlank()
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Project Settings",
                            tint = if (state.projectPath.isNotBlank()) TextSecond else TextMuted
                        )
                    }
                    IconButton(onClick = { viewModel.launchInstalledApp() }) {
                        Icon(
                            Icons.Default.RocketLaunch,
                            contentDescription = "Launch installed app",
                            tint = Success
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgSurface)
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).background(BgMain)) {

            // ═══════════════════════════════════════════════
            //  Main area: FileTree + Editor
            // ═══════════════════════════════════════════════
            Row(Modifier.weight(1f)) {

                // ─── FileTree ───
                AnimatedVisibility(
                    visible = state.showFileTree,
                    // FIX-FILETREE-ANIM-V3: match console panel timing (200/120ms).
                    //  - expandHorizontally would resize Row every frame → Sora
                    //    Editor (AndroidView) relayouts constantly → visible stutter.
                    //  - full-width slideInHorizontally looks wrong for a panel
                    //    that is part of the layout (not a transient overlay).
                    //  - small slide (-it/8 = 12.5%) + fade → smooth, matches
                    //    the console panel's perceived open/close duration (200/120ms).
                    enter = slideInHorizontally(
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        initialOffsetX = { -it / 8 }
                    ) + fadeIn(tween(200, easing = FastOutSlowInEasing)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(120, easing = FastOutLinearInEasing),
                        targetOffsetX = { -it / 8 }
                    ) + fadeOut(tween(120, easing = FastOutLinearInEasing))
                ) {
                    Row {
                        Box(Modifier.width(fileTreeWidth).fillMaxHeight()) {
                            val fileTreeNodes by remember(state.rootNodes, state.expandedPaths) {
                                derivedStateOf { state.rootNodes.flatten(state.expandedPaths) }
                            }
                            FileTree(
                                nodes = fileTreeNodes,
                                expandedPaths = state.expandedPaths,
                                currentFile = state.currentFile,
                                dirtyFiles = state.dirtyFiles,
                                onNodeClick = { viewModel.toggleFolder(it) },
                                onExpandAll = { viewModel.expandAll() },
                                onCollapseAll = { viewModel.collapseAll() },
                                onRefresh = { viewModel.refreshFileTree() },
                                onFileAction = { action, node -> viewModel.onFileAction(action, node) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        VerticalDivider(color = DividerLine, thickness = 1.dp)
                    }
                }

                // ─── Editor ───
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (state.openFiles.isNotEmpty()) {
                        TabBar(
                            openFiles = state.openFiles,
                            activePath = state.activeFilePath,
                            onSelect = { viewModel.selectTab(it) },
                            onClose = { viewModel.closeTab(it) }
                        )
                        HorizontalDivider(color = DividerLine, thickness = 1.dp)
                    }

                    // FIX-UX-LOADING: three-way render.
                    //   1. currentFile != null  → editor (highest priority)
                    //   2. loading or pre-load  → loading indicator
                    //   3. otherwise            → "No file is open" empty state
                    //
                    // The loading case covers:
                    //   • The one frame before LaunchedEffect fires
                    //     (state.projectPath still "", but projectId is set)
                    //   • The window while FileNode.build() + session restore
                    //     are running (isLoadingProject = true)
                    //
                    // This completely eliminates the "empty state flash"
                    // that used to appear for 100–500ms on project entry.
                    if (state.currentFile != null) {
                        CodeEditorView(
                            file = state.currentFile,
                            content = state.currentContent,
                            contentVersion = state.editorContentVersion,
                            onContentChange = { viewModel.updateContent(it) },
                            onUndoRedoChanged = { cu, cr -> viewModel.onUndoRedoChanged(cu, cr) },
                            pendingJump = state.pendingJump,
                            onJumpHandled = { viewModel.clearPendingJump() },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    } else if (projectId.isNotBlank() &&
                               (state.isLoadingProject || state.projectPath.isBlank())) {
                        // Loading placeholder — same slot as editor, styled
                        // consistently with the rest of the app.
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(BgDeep),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(
                                    color = Accent,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "Loading project...",
                                    color = TextSecond,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    } else {
                        com.codebloom.androidstudio.ui.screen.editor.component.EditorEmptyState(
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }

            // ═══════════════════════════════════════════════
            //  Console Panel
            // ═══════════════════════════════════════════════
            AnimatedVisibility(
                visible = state.showConsole,
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = tween(200)
                ) + fadeIn(tween(100)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(120)
                ) + fadeOut(tween(100))
            ) {
                Column {
                    HorizontalDivider(color = DividerLine, thickness = 1.dp)
                    Box(Modifier.fillMaxWidth().height(consoleHeight)) {
                        ConsolePanel(
                            logs = state.buildLog,
                            problems = state.problems,
                            steps = state.buildSteps,
                            currentTab = state.consoleTab,
                            onTabChange = { viewModel.setConsoleTab(it) },
                            onClear = { viewModel.clearLog() },
                            onClearSteps = { viewModel.clearSteps() },
                            onClose = { viewModel.toggleConsole() },
                            onProblemClick = { viewModel.jumpToProblem(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // ═══════════════════════════════════════════════
            // Search & Replace Panel ← ← ←
            // ═══════════════════════════════════════════════
            AnimatedVisibility(
                visible = state.search.isOpen,
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = tween(120)
                ) + fadeIn(tween(120)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(100)
                ) + fadeOut(tween(100))
            ) {
                Column(Modifier.padding(bottom = 12.dp)) {
                    HorizontalDivider(color = DividerLine, thickness = 1.dp)
                    SearchPanel(
                        state = state.search,
                        onQueryChange = { viewModel.updateSearchQuery(it) },
                        onReplacementChange = { viewModel.updateSearchReplacement(it) },
                        onNext = { viewModel.findNext() },
                        onPrevious = { viewModel.findPrevious() },
                        onReplace = { viewModel.replaceCurrent() },
                        onReplaceAll = { viewModel.replaceAll() },
                        onToggleReplace = { viewModel.toggleSearchReplace() },
                        onToggleCase = { viewModel.toggleSearchCase() },
                        onClose = { viewModel.closeSearchPanel() }
                    )
                }
            }
        }
    }

    // ═══════════════════════════════════════════════════════
    //  File action dialogs
    // ═══════════════════════════════════════════════════════
    // ═══ Notification permission dialog ═══
    if (showPermissionDialog) {
        NotificationPermissionDialog(
            onDismiss = { showPermissionDialog = false },
            onConfirm = {
                showPermissionDialog = false
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        )
    }

    state.fileAction?.let { fa ->
        when (fa.action) {
            FileAction.COPY -> DirectoryPickerDialog(
                rootNode = state.rootNodes.firstOrNull(),
                excludePath = fa.node.path,
                actionLabel = "Copy Here",
                onDismiss = { viewModel.cancelFileAction() },
                onConfirm = { viewModel.confirmCopy(it) }
            )
            FileAction.MOVE -> DirectoryPickerDialog(
                rootNode = state.rootNodes.firstOrNull(),
                excludePath = fa.node.path,
                actionLabel = "Move Here",
                onDismiss = { viewModel.cancelFileAction() },
                onConfirm = { viewModel.confirmMove(it) }
            )
            FileAction.RENAME -> RenameDialog(
                currentName = fa.node.name,
                onDismiss = { viewModel.cancelFileAction() },
                onConfirm = { viewModel.confirmRename(it) }
            )
            FileAction.DELETE -> ConfirmDialog(
                title = "Delete ${if (fa.node.isDirectory) "folder" else "file"}",
                message = "Are you sure you want to delete \"${fa.node.name}\"?\n\nThis cannot be undone.",
                onConfirm = { viewModel.confirmDelete() },
                onDismiss = { viewModel.cancelFileAction() }
            )
            FileAction.NEW_FILE -> CreateItemDialog(
                title = "New File",
                label = "File name (e.g. Utils.java)",
                initialName = "untitled.txt",
                hint = "Inside: " + fa.node.name,
                onDismiss = { viewModel.cancelFileAction() },
                onConfirm = { viewModel.confirmCreateFile(it) }
            )
            FileAction.NEW_FOLDER -> CreateItemDialog(
                title = "New Folder",
                label = "Folder name",
                initialName = "new_folder",
                hint = "Inside: " + fa.node.name,
                onDismiss = { viewModel.cancelFileAction() },
                onConfirm = { viewModel.confirmCreateFolder(it) }
            )
        }
    }

    // P0-FIX-INSTALL-DIAG-SHEET: render diagnostics dialog when triggered
    if (showInstallDiag && installDiag != null) {
        InstallDiagnosticsSheet(
            diagnostic = installDiag,
            onDismiss = {
                showInstallDiag = false
                viewModel.clearInstallDiagnostic()
            },
            onRetry = {
                viewModel.launchInstalledApp()
            }
        )
    }

    // [UX-BACK-DIALOG]
    if (showExitDialog) {
        AppAlertDialog(
            onDismissRequest = { showExitDialog = false },
            containerColor = BgElevated,
            title = {
                Text("Unsaved changes", color = TextPrimary, fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    "${state.dirtyFiles.size} file(s) have unsaved changes. Save before leaving?",
                    color = TextSecond, fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    exiting = true
                    viewModel.saveAllAndExit { onBack() }
                }) {
                    Text("Save & Exit", color = Accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showExitDialog = false
                        exiting = true
                        viewModel.discardAllAndExit { onBack() }
                    }) { Text("Discard", color = ErrorRed) }
                    TextButton(onClick = { showExitDialog = false }) {
                        Text("Cancel", color = TextSecond)
                    }
                }
            }
        )
    }
}

@Composable
private fun RenameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentName) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = {
            Text(
                "Rename",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("New name") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = DividerLine,
                    focusedLabelColor = Accent,
                    unfocusedLabelColor = TextMuted
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank() && text.trim() != currentName
            ) {
                Text("Rename", color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond, fontSize = 15.sp)
            }
        }
    )
}

@Composable
private fun CreateItemDialog(
    title: String,
    label: String,
    initialName: String,
    hint: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialName) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = {
            Text(
                title,
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                if (hint.isNotBlank()) {
                    Text(hint, color = TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine,
                        focusedLabelColor = Accent,
                        unfocusedLabelColor = TextMuted
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank() && !text.contains('/') && !text.contains('\\')
            ) {
                Text("Create", color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond, fontSize = 15.sp)
            }
        }
    )
}

// ═══════════════ Install Diagnostics ═══════════════

@androidx.compose.runtime.Composable
private fun InstallDiagEffect(
    installDiag: com.codebloom.androidstudio.toolchain.installer.InstallDiagnostic?,
    onShow: () -> Unit,
    onDismiss: () -> Unit
) {
    // FIX-15: react to both transitions of installDiag
    androidx.compose.runtime.LaunchedEffect(installDiag) {
        if (installDiag != null) onShow() else onDismiss()
    }
}
