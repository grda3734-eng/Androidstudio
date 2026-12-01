package com.codebloom.androidstudio.ui.screen.projectsettings

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.*
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.ui.screen.dependencies.DependenciesContent
import com.codebloom.androidstudio.domain.build.pipeline.ViewBindingGenerator
import com.codebloom.androidstudio.common.util.ShareHelper
import androidx.compose.material.icons.filled.ContentCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.codebloom.androidstudio.ui.theme.*

/**
 * ProjectSettingsScreen — now with a top TabRow.
 *  Tab 0 → Settings form (name, package, versions, SDK, Java)
 *  Tab 1 → Dependencies (embedded DependenciesContent)
 *
 * The old separate "Dependencies" button + navigation route is retired
 * (see ProjectSettingsScreenGuarded for how the back-button guard works).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSettingsScreen(
    projectPath: String,
    onBack: () -> Unit = {},
    onSaved: () -> Unit = {},
    viewModel: ProjectSettingsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(projectPath) {
        viewModel.loadProject(projectPath)
    }

    LaunchedEffect(state.saveSuccess) {
        if (state.saveSuccess) {
            Toast.makeText(
                context,
                state.lastReport?.summary()?.let { "✓ Saved: " + it }
                    ?: "✓ Settings saved successfully",
                Toast.LENGTH_LONG
            ).show()
            onSaved()
            viewModel.consumeSuccess()
        }
    }

    LaunchedEffect(state.error) {
        val err = state.error
        if (!err.isNullOrBlank()) {
            Toast.makeText(context, "Error: $err", Toast.LENGTH_LONG).show()
            viewModel.consumeError()
        }
    }

    Scaffold(
        containerColor = BgMain,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Project Settings",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        if (state.project != null) {
                            Text(
                                state.name.ifBlank { state.originalName },
                                fontSize = 11.sp,
                                color = TextMuted
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !state.isSaving) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = if (state.isSaving) TextMuted else TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BgSurface
                )
            )
        }
    ) { padding ->

        Column(Modifier.fillMaxSize().padding(padding)) {

            // ═══ Tab Row ═══
            SecondaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = BgSurface,
                contentColor = Accent
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Settings, null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Settings",
                                fontSize = 13.sp,
                                fontWeight = if (selectedTab == 0)
                                    FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Extension, null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Dependencies",
                                fontSize = 13.sp,
                                fontWeight = if (selectedTab == 1)
                                    FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Build, null,
                                modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Features",
                                fontSize = 13.sp,
                                fontWeight = if (selectedTab == 2)
                                    FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                )
            }

            // ═══ Tab Content — smooth fade + slide between tabs ═══
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            initialOffsetX = { it / 10 }
                        )) togetherWith
                    (fadeOut(tween(140, easing = FastOutLinearInEasing)) +
                        slideOutHorizontally(
                            animationSpec = tween(160, easing = FastOutLinearInEasing),
                            targetOffsetX = { -it / 10 }
                        ))
                },
                label = "settingsTab",
                modifier = Modifier.fillMaxSize()
            ) { tab ->
                when (tab) {
                    0 -> SettingsFormContent(
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                    1 -> DependenciesContent(
                        projectPath = projectPath,
                        modifier = Modifier.fillMaxSize()
                    )
                    2 -> BuildFeaturesContent(
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Tab 0 — Settings Form
// ═══════════════════════════════════════════════════════════════

@Composable
private fun SettingsFormContent(
    viewModel: ProjectSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    if (state.isLoading) {
        Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Accent)
        }
        return
    }

    if (state.project == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "Project not found",
                color = ErrorRed,
                fontSize = 15.sp
            )
        }
        return
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        HeaderCard(
            name = state.name.ifBlank { state.originalName },
            packageName = state.packageName.ifBlank { state.originalPackage }
        )

        SectionCard("App Name", "Name shown on the launcher") {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                singleLine = true,
                enabled = !state.isSaving,
                placeholder = { Text("e.g. MyApp", color = TextMuted, fontSize = 14.sp) },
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
        }

        SectionCard(
            title = "Package Name",
            subtitle = if (state.willChangePackage) {
                "⚠ Rewrites all Java/XML files in app + all modules"
            } else {
                "Unique app identifier (com.example.myapp)"
            },
            isWarning = state.willChangePackage
        ) {
            OutlinedTextField(
                value = state.packageName,
                onValueChange = viewModel::onPackageChange,
                singleLine = true,
                enabled = !state.isSaving,
                placeholder = {
                    Text("e.g. com.myapp.demo", color = TextMuted, fontSize = 14.sp)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = if (state.willChangePackage) Warning else Accent,
                    unfocusedBorderColor = DividerLine,
                    focusedContainerColor = BgDeep,
                    unfocusedContainerColor = BgDeep,
                    cursorColor = Accent
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (state.willChangePackage) {
                Spacer(Modifier.height(10.dp))
                PackageChangeWarning()
            }
        }

        SectionCard(
            title = "App Version",
            subtitle = "Version shown in Settings → App info & Play Store"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = if (state.versionCode > 0) state.versionCode.toString() else "",
                    onValueChange = { input ->
                        val digits = input.filter { ch -> ch.isDigit() }.take(10)
                        val n = digits.toLongOrNull()
                            ?.takeIf { it in 1L..2_100_000_000L }
                            ?.toInt() ?: 0
                        viewModel.onVersionCodeChange(n)
                    },
                    label = { Text("Version Code", fontSize = 12.sp) },
                    placeholder = { Text("1", color = TextMuted, fontSize = 12.sp) },
                    singleLine = true,
                    enabled = !state.isSaving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine,
                        focusedContainerColor = BgDeep,
                        unfocusedContainerColor = BgDeep,
                        cursorColor = Accent
                    ),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = state.versionName,
                    onValueChange = viewModel::onVersionNameChange,
                    label = { Text("Version Name", fontSize = 12.sp) },
                    placeholder = { Text("1.0", color = TextMuted, fontSize = 12.sp) },
                    singleLine = true,
                    enabled = !state.isSaving,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine,
                        focusedContainerColor = BgDeep,
                        unfocusedContainerColor = BgDeep,
                        cursorColor = Accent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Version Code: positive integer, increases with each release. " +
                "Version Name: human-readable (e.g. 1.0.0).",
                color = TextMuted,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }

        SectionCard(
            title = "Minimum SDK",
            subtitle = "Minimum Android version supported"
        ) {
            SdkChipRows(
                selected = state.minSdk,
                onSelect = viewModel::onMinSdkChange,
                options = listOf(
                    listOf(21, 23, 24, 26),
                    listOf(28, 29, 30, 31)
                ),
                enabled = !state.isSaving
            )
        }

        SectionCard(
            title = "Target SDK",
            subtitle = "Build target version"
        ) {
            SdkChipRows(
                selected = state.targetSdk,
                onSelect = viewModel::onTargetSdkChange,
                options = listOf(listOf(33, 34)),
                enabled = !state.isSaving
            )
        }

        Spacer(Modifier.height(4.dp))

        SectionCard(
            title = "Java Version",
            subtitle = if (state.javaVersion.isAtLeast11) {
                "Java 17: records, sealed classes, pattern matching, text blocks"
            } else {
                "Maximum compatibility · no desugaring"
            }
        ) {
            JavaVersionSelector(
                selected = state.javaVersion,
                minSdk = state.minSdk,
                enabled = !state.isSaving,
                onSelect = viewModel::onJavaVersionChange
            )
        }

        SaveButton(
            isSaving = state.isSaving,
            enabled = state.hasChanges && !state.isSaving,
            hasChanges = state.hasChanges,
            onClick = { viewModel.save() }
        )

        Spacer(Modifier.height(24.dp))
    }
}

// ═══════════════════════════════════════════════════════════════
//  Reusable sub-composables (unchanged from original)
// ═══════════════════════════════════════════════════════════════

@Composable
private fun HeaderCard(name: String, packageName: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Accent.copy(alpha = 0.85f),
                            Color(0xFF7C3AED).copy(alpha = 0.85f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column {
                Text(
                    "Current Project",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    name.ifBlank { "Unnamed" },
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    packageName,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    isWarning: Boolean = false,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isWarning) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = Warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                color = if (isWarning) Warning else TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SdkChipRows(
    selected: Int,
    onSelect: (Int) -> Unit,
    options: List<List<Int>>,
    enabled: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { api ->
                    val isSelected = api == selected
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) Accent else BgElevated,
                        animationSpec = tween(200),
                        label = "chipBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) Color.White else TextSecond,
                        animationSpec = tween(200),
                        label = "chipFg"
                    )

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .clickable(enabled = enabled) { onSelect(api) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "API $api",
                            color = fg,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveButton(
    isSaving: Boolean,
    enabled: Boolean,
    hasChanges: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Accent,
            contentColor = Color.White,
            disabledContainerColor = BgSurface,
            disabledContentColor = TextMuted
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "Saving...",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        } else if (hasChanges) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "Save Changes",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            Text(
                "No changes",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun PackageChangeWarning(
    hasMultipleModules: Boolean = false,
    moduleCount: Int = 1,
    libModuleCount: Int = 0
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Warning.copy(alpha = 0.12f))
            .border(
                1.dp,
                Warning.copy(alpha = 0.4f),
                RoundedCornerShape(10.dp)
            )
            .padding(12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = Warning,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Package name will be rewritten",
                    color = Warning,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                "All Java and XML files referencing the old package will be " +
                "updated. Import statements, R class references, and " +
                "manifest entries are all affected.",
                color = Warning.copy(alpha = 0.9f),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )

            if (hasMultipleModules && libModuleCount > 0) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(
                    color = Warning.copy(alpha = 0.3f),
                    thickness = 0.5.dp
                )
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Extension,
                        contentDescription = null,
                        tint = Warning,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Multi-module impact",
                        color = Warning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    "This project has " + moduleCount + " modules (" +
                    libModuleCount +
                    (if (libModuleCount == 1) " library" else " libraries") +
                    "):",
                    color = Warning.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                Spacer(Modifier.height(4.dp))

                listOf(
                    "Rewrite code in every module",
                    "Invalidate all module caches",
                    "Force a full project rebuild"
                ).forEach { item ->
                    Row(
                        modifier = Modifier.padding(start = 4.dp, top = 3.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            "•",
                            color = Warning.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            modifier = Modifier.width(10.dp)
                        )
                        Text(
                            item,
                            color = Warning.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "If modules depend on each other, they must be rebuilt " +
                    "in dependency order — this may take significantly " +
                    "longer than a normal build.",
                    color = Warning.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }
}


// ═══════════════════════════════════════════════════════════════
//  Tab 2 — Build Features
// ═══════════════════════════════════════════════════════════════

@Composable
private fun BuildFeaturesContent(
    viewModel: ProjectSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var availableBindings by remember {
        mutableStateOf<List<ViewBindingGenerator.BindingInfo>>(emptyList())
    }
    var loadingBindings by remember { mutableStateOf(false) }

    // Load bindings whenever project changes
    LaunchedEffect(state.project?.path, state.project?.packageName) {
        val pp = state.project?.path
        val pn = state.project?.packageName
        if (pp.isNullOrBlank() || pn.isNullOrBlank()) {
            availableBindings = emptyList()
            loadingBindings = false
            return@LaunchedEffect
        }
        loadingBindings = true
        try {
            availableBindings = withContext(Dispatchers.IO) {
                ViewBindingGenerator.listAvailableBindings(java.io.File(pp), pn)
            }
        } catch (_: Exception) {
            availableBindings = emptyList()
        } finally {
            loadingBindings = false
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Turn build features on per module. Each feature is applied on the next build.",
            color = TextMuted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )

        // ─── ViewBinding card ───
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = BgSurface),
            elevation = CardDefaults.cardElevation(0.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {

                // Toggle row
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = state.viewBindingEnabled,
                        onCheckedChange = viewModel::onViewBindingChange,
                        enabled = !state.isSaving,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Success
                        )
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "View Binding",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Generates a type-safe binding class for each XML layout. " +
                            "Replaces findViewById with direct field access.",
                            color = TextSecond,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                if (state.viewBindingEnabled) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = DividerLine.copy(alpha = 0.4f))
                    Spacer(Modifier.height(12.dp))

                    // ─── Import hint (dynamic) ───
                    Text(
                        "How to use in your Java code",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Add this import at the top of any file that uses a binding:",
                        color = TextSecond,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))

                    val pkgName = state.project?.packageName ?: "com.example.app"
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDeep)
                            .padding(10.dp)
                    ) {
                        Text(
                            "import $pkgName.databinding.<LayoutName>Binding;",
                            color = Accent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // ─── Available bindings list ───
                    Text(
                        if (loadingBindings) "Available bindings (loading...)"
                        else "Available bindings (${availableBindings.size})",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Tap copy icon to copy the import line",
                        color = TextMuted,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(8.dp))

                    when {
                        loadingBindings -> {
                            Box(
                                Modifier.fillMaxWidth().padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        availableBindings.isEmpty() -> {
                            Text(
                                "No layouts found in res/layout/",
                                color = TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        else -> {
                            availableBindings.forEach { info ->
                                BindingRow(
                                    info = info,
                                    onCopy = {
                                        ShareHelper.copyToClipboard(
                                            context,
                                            "import ${info.fullImportPath};",
                                            "ViewBinding"
                                        )
                                        Toast.makeText(
                                            context,
                                            "Copied: ${info.bindingClassName}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = DividerLine.copy(alpha = 0.4f))
                    Spacer(Modifier.height(10.dp))

                    // ─── Limitations ───
                    Text(
                        "⚠ Limitations",
                        color = Warning,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Not supported: <include>, <merge>, <fragment>, <ViewStub>, " +
                        "and layout-* qualifier directories. Use findViewById for those cases.",
                        color = Warning.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        // ─── Save button ───
        if (state.hasChanges) {
            Button(
                onClick = { viewModel.save() },
                enabled = !state.isSaving,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent,
                    contentColor = Color.White,
                    disabledContainerColor = BgSurface,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Saving...", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Save Changes", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BindingRow(
    info: ViewBindingGenerator.BindingInfo,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(BgDeep)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                info.bindingClassName,
                color = if (info.supported) Accent else TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "from ${info.layoutFileName}",
                color = TextMuted,
                fontSize = 10.sp
            )
            if (!info.supported && !info.skipReason.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "⚠ ${info.skipReason}",
                    color = Warning.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        if (info.supported) {
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy import",
                    tint = Accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
