package com.codebloom.androidstudio.ui.screen.dependencies.component

import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.dependency.ArtifactType
import com.codebloom.androidstudio.ui.screen.dependencies.DependencyRow
import com.codebloom.androidstudio.ui.theme.*
import com.codebloom.androidstudio.ui.component.AppAlertDialog

/**
 *
 * - +
 * - cache (downloaded / not)
 * - JAR / AAR)
 */
@Composable
fun LibraryCard(
    row: DependencyRow,
    removing: Boolean,
    onRemove: () -> Unit,
    onForceVersion: ((String) -> Unit)? = null,
    onClearForce: (() -> Unit)? = null,
    onAddExclusion: ((String, String) -> Unit)? = null,
    onShowInsight: (() -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showExclDialog by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // ─── Status badge ───
                Box(
                    modifier = Modifier.size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (row.isCached) Success.copy(alpha = 0.15f)
                            else Warning.copy(alpha = 0.15f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (row.isCached) Icons.Default.CheckCircle
                        else Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = if (row.isCached) Success else Warning,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${row.request.groupId}:${row.request.artifactId}",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(BgDeep)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                row.request.version,
                                color = Accent,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (row.isCached) formatSize(row.sizeBytes)
                            else "Not downloaded",
                            color = if (row.isCached) Success else TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                // FIX-FEATURE6-FORCE-EXCL: overflow menu with pin/exclusion
                Box {
                    IconButton(onClick = { showMenu = true },
                        modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.MoreVert, "More",
                            tint = TextSecond, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(BgElevated)) {
                        if (row.request.strictly.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Pin version...", color = TextPrimary) },
                                onClick = { showMenu = false; showPinDialog = true }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Pinned: ${row.request.strictly}", color = Accent) },
                                onClick = { showMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear pin", color = Warning) },
                                onClick = { showMenu = false; onClearForce?.invoke() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Add exclusion...", color = TextPrimary) },
                            onClick = { showMenu = false; showExclDialog = true }
                        )
                        if (onShowInsight != null) {
                            DropdownMenuItem(
                                text = { Text("Why this version?", color = TextPrimary) },
                                onClick = { showMenu = false; onShowInsight.invoke() }
                            )
                        }
                    }
                }

                // ─── Remove button ───
                IconButton(
                    onClick = onRemove,
                    enabled = !removing,
                    modifier = Modifier.size(36.dp)
                ) {
                    if (removing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ErrorRed
                        )
                    } else {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Remove",
                            tint = ErrorRed.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // ─── Info bar (cache ───
            // FIX: render pin/exclusion dialogs
            if (showPinDialog) {
                PinVersionDialog(
                    current = row.request.strictly,
                    onDismiss = { showPinDialog = false },
                    onConfirm = { v -> onForceVersion?.invoke(v); showPinDialog = false }
                )
            }
            if (showExclDialog) {
                AddExclusionDialog(
                    onDismiss = { showExclDialog = false },
                    onConfirm = { g, a -> onAddExclusion?.invoke(g, a); showExclDialog = false }
                )
            }

            if (row.isCached) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = DividerLine.copy(alpha = 0.5f))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Storage,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Cached", color = TextMuted, fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        when (row.resolved?.type) {
                            ArtifactType.AAR -> "AAR"
                            ArtifactType.JAR -> "JAR"
                            else -> ""
                        },
                        color = TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun PinVersionDialog(
    current: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(current ?: "") }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = { Text("Pin version", color = TextPrimary) },
        text = {
            Column {
                Text("Force this dependency to a specific version. " +
                    "Higher transitive versions will be overridden.",
                    color = TextSecond, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("e.g. 2.10.1", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()) {
                Text("Pin", color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecond) }
        }
    )
}

@androidx.compose.runtime.Composable
private fun AddExclusionDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var g by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = { Text("Exclude transitive dependency", color = TextPrimary) },
        text = {
            Column {
                Text("Prevents this dep's transitive children from being pulled in.",
                    color = TextSecond, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = g, onValueChange = { g = it },
                    label = { Text("Group ID") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = a, onValueChange = { a = it },
                    label = { Text("Artifact ID") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(g.trim(), a.trim()) },
                enabled = g.isNotBlank() && a.isNotBlank()) {
                Text("Exclude", color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecond) }
        }
    )
}

// FIX-FEATURE6-FORCE-EXCL: dialogs wired from LibraryCard
@androidx.compose.runtime.Composable
private fun LibraryCardDialogsHost(
    row: DependencyRow,
    showPin: Boolean,
    showExcl: Boolean,
    onDismissPin: () -> Unit,
    onDismissExcl: () -> Unit,
    onForceVersion: ((String) -> Unit)?,
    onAddExclusion: ((String, String) -> Unit)?
) {
    if (showPin) {
        PinVersionDialog(
            current = row.request.strictly,
            onDismiss = onDismissPin,
            onConfirm = { v -> onForceVersion?.invoke(v); onDismissPin() }
        )
    }
    if (showExcl) {
        AddExclusionDialog(
            onDismiss = onDismissExcl,
            onConfirm = { g, a -> onAddExclusion?.invoke(g, a); onDismissExcl() }
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(
        java.util.Locale.US, "%.1f KB", bytes / 1024.0
    )
    else -> String.format(
        java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024)
    )
}
