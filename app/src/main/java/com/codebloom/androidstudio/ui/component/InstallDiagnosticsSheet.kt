package com.codebloom.androidstudio.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.common.util.ShareHelper
import com.codebloom.androidstudio.toolchain.installer.ApkAnalyzer
import com.codebloom.androidstudio.toolchain.installer.ApkVerificationResult
import com.codebloom.androidstudio.toolchain.installer.DiagnosticExporter
import com.codebloom.androidstudio.toolchain.installer.InstallDiagnostic
import com.codebloom.androidstudio.ui.theme.*
import com.codebloom.androidstudio.ui.component.AppAlertDialog

/**
 * InstallDiagnosticsSheet —
 * 1. Summary)
 * 2. APK (Analysis)
 * 3. Fix)
 * 4. History)
 * 5. Raw)
 */
@Composable
fun InstallDiagnosticsSheet(
    diagnostic: InstallDiagnostic?,
    verifyResult: ApkVerificationResult? = null,
    analysis: ApkAnalyzer.Analysis? = analysisFromVerify(verifyResult),
    history: List<com.codebloom.androidstudio.toolchain.installer.DiagnosticHistory.Record> = emptyList(),
    onDismiss: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onUninstall: (() -> Unit)? = null,
    onOpenPlayProtect: (() -> Unit)? = null
) {
    if (diagnostic == null && verifyResult == null) return
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Summary", "APK", "Fix", "History", "Raw")

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        shape = RoundedCornerShape(18.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, color) = when (diagnostic?.severity) {
                    InstallDiagnostic.Severity.SUCCESS -> Icons.Default.CheckCircle to Success
                    InstallDiagnostic.Severity.WARNING -> Icons.Default.Warning to Warning
                    InstallDiagnostic.Severity.ERROR -> Icons.Default.Error to ErrorRed
                    else -> Icons.Default.Info to Accent
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        diagnostic?.title ?: "APK Self-Verify",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
                    )
                    diagnostic?.let {
                        Text(
                            "${it.category} · ${it.code}",
                            color = TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                // ─── Tab Row ───
                SecondaryTabRow(
                    selectedTabIndex = tab,
                    containerColor = BgElevated,
                    contentColor = Accent
                ) {
                    tabs.forEachIndexed { i, label ->
                        Tab(
                            selected = tab == i,
                            onClick = { tab = i },
                            text = {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when (tab) {
                        0 -> SummaryTab(diagnostic, verifyResult)
                        1 -> AnalysisTab(analysis)
                        2 -> FixTab(diagnostic)
                        3 -> HistoryTab(history)
                        4 -> RawTab(diagnostic, verifyResult)
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    val report = DiagnosticExporter.export(
                        context,
                        DiagnosticExporter.Input(
                            diagnostic = diagnostic,
                            verification = verifyResult,
                            analysis = analysis,
                            history = history
                        ),
                        DiagnosticExporter.Format.MARKDOWN
                    )
                    val text = report.file.readText()
                    ShareHelper.copyToClipboard(context, text, "InstallDiagnostic")
                }) {
                    Icon(Icons.Default.ContentCopy, null, tint = Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy", color = Accent, fontSize = 13.sp)
                }

                // Retry
                if (onRetry != null) {
                    TextButton(onClick = { onRetry(); onDismiss() }) {
                        Text("Retry", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                } else if (onOpenSettings != null) {
                    TextButton(onClick = { onOpenSettings(); onDismiss() }) {
                        Text("Settings", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = onDismiss) {
                        Text("OK", color = Accent)
                    }
                }
            }
        },
        dismissButton = {
            Row {
                if (onUninstall != null && diagnostic?.code?.contains("ALREADY_EXISTS") == true) {
                    TextButton(onClick = { onUninstall(); onDismiss() }) {
                        Text("Uninstall", color = ErrorRed)
                    }
                }
                if (onOpenPlayProtect != null && diagnostic?.code?.contains("PLAY_PROTECT") == true) {
                    TextButton(onClick = { onOpenPlayProtect(); onDismiss() }) {
                        Text("Play Protect", color = Accent)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = TextSecond)
                }
            }
        }
    )
}

// ─── Tab Contents ───

@Composable
private fun SummaryTab(d: InstallDiagnostic?, v: ApkVerificationResult?) {
    Column(Modifier.fillMaxWidth()) {
        d?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeverityBadge(it.severity)
                Spacer(Modifier.width(8.dp))
                CategoryBadge(it.category.name)
                Spacer(Modifier.weight(1f))
                Text(it.code, color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(12.dp))
            Text(it.description, color = TextSecond, fontSize = 13.sp, lineHeight = 19.sp)

            if (it.relatedCodes.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Related:", color = TextMuted, fontSize = 11.sp)
                it.relatedCodes.forEach { c -> Text("  • $c", color = TextSecond, fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
            }
        }
        if (v != null && v.errors.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Verify Errors (${v.errors.size})", color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            v.errors.take(10).forEach { Text("✗ $it", color = ErrorRed, fontSize = 11.sp, lineHeight = 16.sp) }
        }
    }
}

@Composable
private fun AnalysisTab(a: ApkAnalyzer.Analysis?) {
    if (a == null) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("APK analysis not available", color = TextMuted, fontSize = 13.sp)
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        SectionHeader("Identifier")
        KV("Package", a.packageName)
        KV("Version", "${a.versionName} (${a.versionCode})")
        KV("Min SDK", "${a.minSdk}")
        KV("Target SDK", "${a.targetSdk}")

        SectionHeader("Structure")
        KV("Size", "${a.sizeBytes / 1024} KB")
        KV("Dex files", "${a.dexFiles.size}")
        KV("Resources", "${a.resourcesCount}")
        KV("Assets", "${a.assetsCount}")
        if (a.nativeLibs.isNotEmpty()) {
            KV("ABIs", a.nativeLibs.entries.joinToString(", ") { "${it.key}(${it.value})" })
        }
        KV("Signature", a.signature.scheme.name)

        SectionHeader("Flags")
        KV("Debuggable", a.debuggable.toString(), warn = a.debuggable)
        KV("allowBackup", a.allowBackup.toString())
        KV("Cleartext", a.usesCleartextTraffic.toString(), warn = a.usesCleartextTraffic)

        if (a.permissions.isNotEmpty()) {
            SectionHeader("Permissions (${a.permissions.size})")
            a.permissions.take(20).forEach { p ->
                Text("• ${p.removePrefix("android.permission.")}", color = TextSecond, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
            }
            if (a.permissions.size > 20) Text("...(+${a.permissions.size - 20})", color = TextMuted, fontSize = 10.sp)
        }

        if (a.activities.isNotEmpty()) {
            SectionHeader("Activities (${a.activities.size})")
            a.activities.take(10).forEach { p ->
                Text("• ${p.substringAfterLast('.')}", color = TextSecond, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            if (a.activities.size > 10) Text("...(+${a.activities.size - 10})", color = TextMuted, fontSize = 10.sp)
        }

        if (a.signature.fingerprints.isNotEmpty()) {
            SectionHeader("Signer SHA-256")
            a.signature.fingerprints.forEach { fp ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgDeep)
                        .padding(8.dp)
                ) {
                    Text(fp, color = Success, fontSize = 9.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun FixTab(d: InstallDiagnostic?) {
    Column(Modifier.fillMaxWidth()) {
        if (d?.suggestion.isNullOrBlank() && d?.actions.isNullOrEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No specific fix recorded for this error", color = TextMuted, fontSize = 13.sp)
            }
            return
        }
        d.suggestion?.let {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Accent.copy(alpha = 0.1f))
                    .border(1.dp, Accent.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lightbulb, null, tint = Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Suggested Fix", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = TextPrimary, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
        if (!d.actions.isNullOrEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Available Actions:", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            d.actions.forEach { a ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgDeep)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(a.title, color = TextPrimary, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(a.label.name, color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(h: List<com.codebloom.androidstudio.toolchain.installer.DiagnosticHistory.Record>) {
    Column(Modifier.fillMaxWidth()) {
        if (h.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No history recorded", color = TextMuted, fontSize = 13.sp)
            }
            return
        }
        h.take(30).forEach { r ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(BgDeep)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val color = when (r.severity) {
                    "ERROR" -> ErrorRed
                    "WARNING" -> Warning
                    "SUCCESS" -> Success
                    else -> TextMuted
                }
                Box(modifier = Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                    Text(r.code, color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                }
                Text(
                    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(r.timestamp)),
                    color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun RawTab(d: InstallDiagnostic?, v: ApkVerificationResult?) {
    Column(Modifier.fillMaxWidth()) {
        d?.rawError?.let {
            Text("Raw Error:", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(BgDeep).padding(10.dp)
            ) {
                Text(it, color = ErrorRed, fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp)
            }
        }
        v?.let {
            Spacer(Modifier.height(10.dp))
            Text("Verify Summary:", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(BgDeep).padding(10.dp)
            ) {
                Text(it.summary(), color = TextSecond, fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
            }
        }
    }
}

// ─── Helpers ───

@Composable
private fun SectionHeader(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(3.dp, 12.dp).clip(RoundedCornerShape(2.dp)).background(Accent))
        Spacer(Modifier.width(6.dp))
        Text(text, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = DividerLine.copy(alpha = 0.4f), thickness = 0.5.dp)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun KV(k: String, v: String, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(k, color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(100.dp))
        Text(
            v,
            color = if (warn) Warning else TextSecond,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SeverityBadge(s: InstallDiagnostic.Severity) {
    val (bg, fg) = when (s) {
        InstallDiagnostic.Severity.SUCCESS -> Success.copy(alpha = 0.2f) to Success
        InstallDiagnostic.Severity.WARNING -> Warning.copy(alpha = 0.2f) to Warning
        InstallDiagnostic.Severity.ERROR -> ErrorRed.copy(alpha = 0.2f) to ErrorRed
        else -> Accent.copy(alpha = 0.2f) to Accent
    }
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(s.name, color = fg, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun CategoryBadge(name: String) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(BgDeep).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(name, color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
    }
}

/**
 * verifyResult analysis
 */
private fun analysisFromVerify(v: ApkVerificationResult?): ApkAnalyzer.Analysis? = v?.analysis

// Visible DiagnosticExporter
@Suppress("unused")
private fun buildReportString(
    d: InstallDiagnostic?,
    v: ApkVerificationResult?
): String = buildString {
    appendLine("=== Install Diagnostics ===")
    d?.let {
        appendLine(it.pretty())
        appendLine()
    }
    v?.let {
        appendLine("=== APK Self-Verify ===")
        appendLine(it.summary())
    }
}
