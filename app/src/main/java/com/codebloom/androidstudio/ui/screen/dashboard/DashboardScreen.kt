package com.codebloom.androidstudio.ui.screen.dashboard

import android.content.Context
import androidx.compose.foundation.background
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.codebloom.androidstudio.common.permission.StoragePermission
import com.codebloom.androidstudio.ui.component.ConfirmDialog
import com.codebloom.androidstudio.ui.component.AppAlertDialog
import com.codebloom.androidstudio.ui.component.LoadingIndicator
import com.codebloom.androidstudio.ui.component.ProjectCard
import com.codebloom.androidstudio.ui.screen.dashboard.component.RecentBuildsSection
import com.codebloom.androidstudio.ui.screen.onboarding.OnboardingSheet
import com.codebloom.androidstudio.ui.screen.imports.ImportProjectSheet
import com.codebloom.androidstudio.ui.screen.imports.ImportProjectViewModel
import com.codebloom.androidstudio.ui.theme.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material.icons.filled.Error
import com.codebloom.androidstudio.ui.component.ProjectSearchBar
import com.codebloom.androidstudio.ui.component.SearchEmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenProject: (String) -> Unit = {},
    onNewProject: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onExportProject: (String) -> Unit = {},
    viewModel: DashboardViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    var hasPermission by remember { mutableStateOf(StoragePermission.hasAccess(context)) }

    // ═══ Onboarding Bottom Sheet ═══
    val settingsRepo = com.codebloom.androidstudio.di.ServiceLocator.settingsRepository
    var showOnboarding by remember { mutableStateOf(!settingsRepo.onboardingCompleted) }

    // ═══ ═══
    // ═══ Launcher READ/WRITE (Android 6-9) ═══
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.all { it }
        hasPermission = granted
        if (granted) {
            viewModel.loadProjects()
        }
    }

    // ═══ — ═══
    LaunchedEffect(showOnboarding) {
        if (showOnboarding) return@LaunchedEffect

        // [PERF-STATE-FLOW] Skip reload if App.onCreate already populated from disk
        if (state.projects.isNotEmpty()) {
            hasPermission = StoragePermission.hasAccess(context)
            return@LaunchedEffect
        }

        when {
            StoragePermission.hasAccess(context) -> {
                hasPermission = true
                viewModel.loadProjects(silent = false)
            }
            StoragePermission.requiresAllFilesAccess() -> {
                StoragePermission.openSettings(context)
            }
            StoragePermission.requiresRuntimeReadWrite() -> {
                storagePermissionLauncher.launch(StoragePermission.runtimePermissions())
            }
            else -> {
                hasPermission = true
                viewModel.loadProjects()
            }
        }
    }

    // FIX23: toast share error — don't break main UI
    LaunchedEffect(state.shareError) {
        state.shareError?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            // FIX-10: clear so a repeated identical error fires again
            viewModel.clearShareError()
        }
    }

    // [PERF-STATE-FLOW] Removed ON_RESUME reload — repo.projects StateFlow handles it.
    // Keeping only a lightweight permission re-check (no disk I/O).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasPermission = StoragePermission.hasAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val importViewModel: ImportProjectViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val importState by importViewModel.state.collectAsStateWithLifecycle()

    // FIX-BUG20: consume pending .caproj intent from MainActivity
    val pendingImportUri by com.codebloom.androidstudio.AppState
        .pendingImportUriFlow.collectAsStateWithLifecycle()
    LaunchedEffect(pendingImportUri) {
        val s = pendingImportUri ?: return@LaunchedEffect
        try {
            val uri = android.net.Uri.parse(s)
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "project.caproj"
            importViewModel.openSheet()
            importViewModel.analyzeFile(uri, fileName)
        } catch (_: Exception) { }
        com.codebloom.androidstudio.AppState.setPendingImportUri(null)
    }

    Scaffold(
        containerColor = BgMain,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // App logo
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF69F0AE), Color(0xFF00E676), Color(0xFF00A843))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Android,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                "Android Studio",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                if (state.projects.isEmpty()) "No projects"
                                else "${state.projects.size} project" + (if (state.projects.size == 1) "" else "s"),
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { focusManager.clearFocus(); importViewModel.openSheet() }) {
                        Icon(
                            Icons.Default.Inventory2,
                            contentDescription = "Import Project",
                            tint = TextSecond
                        )
                    }
                    IconButton(onClick = { focusManager.clearFocus(); onOpenSettings() }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = TextSecond
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgSurface)
            )
        },
        floatingActionButton = {
            if (hasPermission) {
                ExtendedFloatingActionButton(
                    onClick = { focusManager.clearFocus(); onNewProject() },
                    icon = {
                        Icon(Icons.Default.Add, contentDescription = null, tint = BgDeep)
                    },
                    text = {
                        Text(
                            "New Project",
                            fontWeight = FontWeight.SemiBold,
                            color = BgDeep
                        )
                    },
                    containerColor = Accent,
                    contentColor = BgDeep
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!hasPermission) {
                PermissionScreen(context) {
                    hasPermission = StoragePermission.hasAccess(context)
                }
            } else {
                when {
                    state.isLoading -> LoadingIndicator()

                    state.error != null -> {
                        ErrorScreen(state.error ?: "Unknown error") {
                            viewModel.loadProjects()
                        }
                    }

                    state.projects.isEmpty() -> EmptyProjectScreen()

                    else -> {
                        Column(Modifier.fillMaxSize()) {
                            ProjectSearchBar(
                                query = state.searchQuery,
                                onQueryChange = { viewModel.setSearchQuery(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                            )

                            if (state.searchQuery.isBlank() && state.buildRecords.isNotEmpty()) {
                                RecentBuildsSection(
                                    records = state.buildRecords,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                                )
                            }

                            if (state.filteredProjects.isEmpty() && state.searchQuery.isNotBlank()) {
                                SearchEmptyState(
                                    query = state.searchQuery,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp, end = 16.dp,
                                    top = 12.dp, bottom = 100.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.filteredProjects, key = { it.id }) { project ->
                                    ProjectCard(
                                        name = project.name,
                                        packageName = project.packageName,
                                        onClick = { focusManager.clearFocus(); onOpenProject(project.path) },
                                        onExport = { focusManager.clearFocus(); onExportProject(project.path) },
                                        onDelete = { focusManager.clearFocus(); viewModel.askDelete(project) },
                                        shareInProgress = state.shareInProgressId == project.id
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ═══ Show Onboarding Custom Bottom Sheet ═══
    if (importState.isSheetOpen) {
        ImportProjectSheet(
            viewModel = importViewModel,
            onProjectImported = { newProjectPath ->
                importViewModel.resetState()
                // [PERF-STATE-FLOW] ImportProjectUseCase.commit() already refreshes repo
                onOpenProject(newProjectPath)
            }
        )
    }

    if (showOnboarding) {
        OnboardingSheet(
            onDismiss = {
                settingsRepo.onboardingCompleted = true
                showOnboarding = false
            }
        )
    }

    state.projectToDelete?.let { project ->
        if (project.id in state.deletingProjectIds) {
            DeletingProjectDialog(
                projectName = project.name,
                onDismiss = { viewModel.cancelDelete() }
            )
        } else {
            ConfirmDialog(
                title = "Delete Project",
                message = "Are you sure you want to delete \"${project.name}\"?",
                onConfirm = { viewModel.confirmDelete() },
                onDismiss = { viewModel.cancelDelete() }
            )
        }
    }
}

@Composable
private fun PermissionScreen(context: Context, onRetry: () -> Unit) {
    val sdk = android.os.Build.VERSION.SDK_INT
    val isDeclared = StoragePermission.isManageExternalStorageDeclared(context)
    val isProblemRom = StoragePermission.isProblematicRom()
    val isGranted = StoragePermission.hasAccess(context)
    val manufacturer = android.os.Build.MANUFACTURER ?: "?"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ─── Warning icon ───
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Warning.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = Warning,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Storage Access Required",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "To create and manage projects, please grant all-files access.",
            textAlign = TextAlign.Center,
            color = TextSecond,
            fontSize = 13.sp
        )

        // ─── CRITICAL: installed APK missing the permission? ───
        if (!isDeclared && sdk >= 30) {
            Spacer(Modifier.height(14.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = ErrorRed.copy(alpha = 0.12f)
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, ErrorRed.copy(alpha = 0.5f)
                ),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Error, null, tint = ErrorRed,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Permission missing from installed APK",
                            color = ErrorRed, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Your APK does not declare MANAGE_EXTERNAL_STORAGE. " +
                        "The toggle will not appear in Settings until you rebuild and reinstall.",
                        color = ErrorRed.copy(alpha = 0.9f),
                        fontSize = 11.sp, lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Run:  ./gradlew clean :app:assembleDebug",
                        color = ErrorRed, fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Then reinstall the APK.",
                        color = ErrorRed.copy(alpha = 0.9f),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // ─── Step-by-step guide ───
        Spacer(Modifier.height(14.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = BgSurface),
            elevation = CardDefaults.cardElevation(0.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(
                    "How to grant:",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                GuideStep("1", "Tap \"Open App Settings\" below")
                GuideStep("2", "Go to: Permissions → Files and media (or Special access)")
                GuideStep("3", "Enable: \"Allow management of all files\"")
                GuideStep("4", "Return here and tap \"Check Again\"")

                if (isProblemRom) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(
                        color = DividerLine.copy(alpha = 0.4f),
                        thickness = 0.5.dp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Detected ROM: $manufacturer",
                        color = TextMuted, fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "On HyperOS / MIUI / ColorOS, the toggle may be under:\n" +
                        "  Settings → Privacy → Special permissions →\n" +
                        "    All files access → Android Studio → Allow\n" +
                        "Or tap \"Open Global List\" below.",
                        color = TextSecond, fontSize = 11.sp, lineHeight = 16.sp
                    )
                }
            }
        }

        // ─── Buttons ───
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { StoragePermission.openSettings(context) },
            colors = ButtonDefaults.buttonColors(
                containerColor = Accent,
                contentColor = BgDeep
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open App Settings", fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                val ok = StoragePermission.openAllFilesAccessList(context)
                if (!ok) {
                    android.widget.Toast.makeText(
                        context,
                        "Global list not available on this device",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open Global All-Files List", color = Accent)
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onRetry() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Check Again", color = TextSecond)
        }

        // ─── Diagnostic footer ───
        Spacer(Modifier.height(14.dp))
        Text(
            "SDK: $sdk  ·  declared: $isDeclared  ·  granted: $isGranted",
            color = TextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GuideStep(num: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                num,
                color = Accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = TextSecond,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ErrorScreen(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Error: $message", color = ErrorRed)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) {
            Text("Retry")
        }
    }
}

@Composable
private fun EmptyProjectScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Accent.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Android,
                contentDescription = null,
                tint = Accent.copy(alpha = 0.7f),
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "No projects yet",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap the + button to create\nyour first project",
            fontSize = 13.sp,
            color = TextMuted,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )
    }
}


@androidx.compose.runtime.Composable
private fun DeletingProjectDialog(
    projectName: String,
    onDismiss: () -> Unit
) {
    com.codebloom.androidstudio.ui.component.AppAlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = Accent,
                    modifier = Modifier.size(56.dp),
                    strokeWidth = 4.dp
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    "Deleting \"$projectName\"...",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "You can close this dialog \u2014 deletion continues in the background.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
            }
        },
        confirmButton = {}
    )
}
