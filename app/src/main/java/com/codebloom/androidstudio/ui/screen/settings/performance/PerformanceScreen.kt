package com.codebloom.androidstudio.ui.screen.settings.performance


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.toolchain.ReleaseKeystoreManager
import com.codebloom.androidstudio.ui.screen.settings.SettingsViewModel
import com.codebloom.androidstudio.ui.screen.settings.formatBytes
import com.codebloom.androidstudio.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.codebloom.androidstudio.ui.component.AppAlertDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceScreen(
    onBack: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearConfirm by remember { mutableStateOf(false) }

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
                        Text("Performance", fontSize = 17.sp,
                            fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Signing & cache",
                            fontSize = 11.sp, color = TextMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshAll() }) {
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
            SectionLabel("Release Signing")
            KeystoreCard(
                status = state.keystoreStatus,
                error = state.keystoreError,
                onRefresh = { viewModel.refreshKeystore() },
                onClearCustom = { viewModel.clearCustomKeystoreCredentials() },
                onSaveCustom = { a, p -> viewModel.saveCustomKeystoreCredentials(a, p) },
                instructionsProvider = { viewModel.instructions() }
            )

            Spacer(Modifier.height(4.dp))
            SectionLabel("Cache")
            CacheCard(
                sizeBytes = state.cacheSizeBytes,
                count = state.cacheArtifactCount,
                onClear = { showClearConfirm = true }
            )

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showClearConfirm) {
        AppAlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text("Clear dependency cache?",
                    color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    "All downloaded libraries will be removed. " +
                    "You'll need to re-download on next build.",
                    color = TextSecond, fontSize = 13.sp, lineHeight = 18.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    viewModel.clearDependencyCache()
                }) {
                    Text("Clear", color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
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
            modifier = Modifier
                .size(3.dp, 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Accent)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun KeystoreCard(
    status: ReleaseKeystoreManager.Status?,
    error: String?,
    onRefresh: () -> Unit,
    onClearCustom: () -> Unit,
    onSaveCustom: (String, String) -> Unit,
    instructionsProvider: () -> String
) {
    var showEditDialog by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            val (icon, color, label) = when {
                error != null -> Triple(Icons.Default.Error, ErrorRed, "Error")
                status == null -> Triple(Icons.AutoMirrored.Outlined.HelpOutline, TextMuted, "Unknown")
                !status.available -> Triple(Icons.Default.Warning, Warning, "Not Found")
                status.alias == null -> Triple(Icons.Default.Warning, Warning, "Credentials Unknown")
                else -> Triple(Icons.Default.CheckCircle, Success, "Ready")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Release Keystore", color = TextPrimary,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(14.dp))

            when {
                error != null -> InfoBox(error, ErrorRed)
                status == null -> InfoBox("No status available", TextMuted)
                !status.available -> {
                    InfoBox(status.message, Warning)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        instructionsProvider(),
                        color = TextSecond, fontSize = 11.sp,
                        lineHeight = 16.sp, fontFamily = FontFamily.Monospace
                    )
                }
                else -> {
                    DetailRow("File", status.file?.name ?: "—")
                    DetailRow("Size", "${status.sizeBytes / 1024} KB")
                    DetailRow("Alias", status.alias ?: "—")
                    DetailRow("Source", when (status.source) {
                        ReleaseKeystoreManager.Source.ASSETS -> "assets"
                        ReleaseKeystoreManager.Source.LOCAL_JSON -> "local override"
                        ReleaseKeystoreManager.Source.NONE -> "—"
                    })
                    status.validUntil?.let { until ->
                        Spacer(Modifier.height(4.dp))
                        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                        val expired = until < System.currentTimeMillis()
                        DetailRow(
                            "Valid until",
                            fmt.format(Date(until)) + if (expired) "  (EXPIRED)" else ""
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test", fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { showEditDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Credentials", fontSize = 12.sp)
                }
                if (status?.source == ReleaseKeystoreManager.Source.LOCAL_JSON) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onClearCustom) {
                        Text("Reset", color = ErrorRed, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        KeystoreCredentialsDialog(
            initialAlias = status?.alias ?: "",
            initialPassword = status?.password ?: "",
            onDismiss = { showEditDialog = false },
            onConfirm = { a, p ->
                showEditDialog = false
                onSaveCustom(a, p)
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(90.dp))
        Text(value, color = TextSecond, fontSize = 11.sp,
            fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InfoBox(text: String, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.1f))
            .padding(12.dp)
    ) {
        Text(text, color = color, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun CacheCard(sizeBytes: Long, count: Int, onClear: () -> Unit) {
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
                    .background(Warning.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Cached, null, tint = Warning, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Dependency cache", color = TextPrimary,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text("$count artifacts · ${formatBytes(sizeBytes)}",
                    color = TextMuted, fontSize = 11.sp)
            }
            TextButton(onClick = onClear) {
                Text("Clear", color = ErrorRed, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun KeystoreCredentialsDialog(
    initialAlias: String,
    initialPassword: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var alias by remember { mutableStateOf(initialAlias) }
    var password by remember { mutableStateOf(initialPassword) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text("Keystore Credentials", color = TextPrimary,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column {
                Text("Alias & password stored locally on this device only.",
                    color = TextSecond, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("Alias") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(alias.trim(), password.trim()) },
                enabled = alias.isNotBlank() && password.isNotBlank()
            ) {
                Text("Save", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond)
            }
        }
    )
}
