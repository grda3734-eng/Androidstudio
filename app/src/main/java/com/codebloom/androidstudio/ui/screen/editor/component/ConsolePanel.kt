package com.codebloom.androidstudio.ui.screen.editor.component


import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.common.util.ShareHelper
import com.codebloom.androidstudio.domain.build.BuildError
import com.codebloom.androidstudio.ui.screen.editor.*
// AutoFixEngine import removed
import com.codebloom.androidstudio.ui.screen.editor.problems.ErrorConsoleV3
import com.codebloom.androidstudio.ui.theme.*

@Composable
fun ConsolePanel(
    logs: List<LogEntry>,
    problems: List<ProblemItem>,
    steps: List<BuildStep>,
    currentTab: Int,
    onTabChange: (Int) -> Unit,
    onClear: () -> Unit,
    onClearSteps: () -> Unit,
    onClose: () -> Unit,
    onProblemClick: (ProblemItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current

    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = info.totalItemsCount
            total == 0 || lastVisible >= total - 3
        }
    }
    LaunchedEffect(logs.size, currentTab) {
        if (currentTab == 0 && logs.isNotEmpty() && isNearBottom) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    val clearAction: () -> Unit = when (currentTab) {
        0 -> onClear
        1 -> onClearSteps
        else -> onClear
    }

    fun buildTabText(): String = buildString {
        val ts = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        appendLine("═══════════════════════════════════════════")
        when (currentTab) {
            0 -> {
                appendLine("  Console Log — $ts")
                appendLine("═══════════════════════════════════════════")
                logs.forEach { e ->
                    appendLine("[${e.time}] [${e.level.name}] ${e.message}")
                }
            }
            1 -> {
                appendLine("  Build Steps — $ts")
                appendLine("═══════════════════════════════════════════")
                steps.forEach { s ->
                    appendLine("[${s.status}] ${s.index}/${s.total} ${s.name}")
                }
            }
            2 -> {
                appendLine("  Problems — $ts")
                appendLine("═══════════════════════════════════════════")
                val stats = ErrorConsoleV3.stats(problems)
                appendLine("Summary: ${stats.summary()}")
                appendLine()
                problems.forEach { p ->
                    val fileName = p.file.substringAfterLast('/')
                    appendLine("[${p.severity}] ${fileName}:${p.line} — ${p.message}")
                }
            }
            3 -> {
                appendLine("  Stats — $ts")
                appendLine("═══════════════════════════════════════════")
                val s = ErrorConsoleV3.stats(problems)
                appendLine("Errors:   ${s.errors}")
                appendLine("Warnings: ${s.warnings}")
                appendLine("Infos:    ${s.infos}")
                appendLine("Files:    ${s.filesAffected}")
                appendLine()
                appendLine("By Category:")
                s.byCategory.forEach { (c, n) -> appendLine("  $c: $n") }
            }
        }
    }

    Column(modifier = modifier.background(BgMain)) {
        // ═══ Toolbar ═══
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgSurface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ConsoleTab("Console", Icons.Default.Terminal, currentTab == 0, logs.size) { onTabChange(0) }
            Spacer(Modifier.width(4.dp))
            ConsoleTab(
                "Steps", Icons.Default.Checklist, currentTab == 1, steps.size,
                hasRunning = steps.any { it.status == StepStatus.RUNNING }
            ) { onTabChange(1) }
            Spacer(Modifier.width(4.dp))
            ConsoleTab(
                "Problems", Icons.Default.BugReport, currentTab == 2, problems.size,
                hasError = problems.any { it.severity == ProblemSeverity.ERROR }
            ) { onTabChange(2) }
            Spacer(Modifier.width(4.dp))
            ConsoleTab("Stats", Icons.Default.Analytics, currentTab == 3, 0) { onTabChange(3) }

            Spacer(Modifier.weight(1f))

            ActionBtn(Icons.Default.ContentCopy, "Copy") {
                ShareHelper.copyToClipboard(context, buildTabText(), "Build")
            }
            ActionBtn(Icons.Default.Share, "Share") {
                ShareHelper.shareAsFile(context, buildTabText(), "build")
            }
            ActionBtn(Icons.Default.DeleteSweep, "Clear", clearAction)
            ActionBtn(Icons.Default.Close, "Close", onClose)
        }

        when (currentTab) {
            0 -> LogsContent(logs, listState)
            1 -> StepsContent(steps)
            2 -> ProblemsContent(problems, onProblemClick)
            3 -> StatsContent(problems)
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Tab
// ═══════════════════════════════════════════════════════════════

@Composable
private fun ConsoleTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    count: Int,
    hasError: Boolean = false,
    hasRunning: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = when {
        hasError -> ErrorRed
        hasRunning -> Warning
        selected -> Accent
        else -> TextMuted
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) BgDeep else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = contentColor, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = if (selected) TextPrimary else TextMuted,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
        if (count > 0) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.2f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    if (count > 999) "999+" else count.toString(),
                    color = contentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ActionBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, desc, tint = TextMuted, modifier = Modifier.size(20.dp))
    }
}

// ═══════════════════════════════════════════════════════════════
//  Logs
// ═══════════════════════════════════════════════════════════════

@Composable
private fun LogsContent(logs: List<LogEntry>, listState: androidx.compose.foundation.lazy.LazyListState) {
    if (logs.isEmpty()) {
        EmptyHint("Console is empty", "Press Build to start")
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(BgDeep).padding(8.dp)
        ) {
            items(logs) { e ->
                Row(modifier = Modifier.padding(vertical = 2.dp)) {
                    Text(
                        "[${e.time}]",
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        e.message,
                        color = when (e.level) {
                            LogLevel.SUCCESS -> Success
                            LogLevel.WARNING -> Warning
                            LogLevel.ERROR -> ErrorRed
                            LogLevel.INFO -> TextSecond
                        },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Steps
// ═══════════════════════════════════════════════════════════════

@Composable
private fun StepsContent(steps: List<BuildStep>) {
    if (steps.isEmpty()) {
        EmptyHint("No build steps yet", "Press Build to start")
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(BgDeep).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(steps, key = { it.index }) { StepCard(it) }
        }
    }
}

@Composable
private fun StepCard(step: BuildStep) {
    val color: Color = when (step.status) {
        StepStatus.DONE -> Success
        StepStatus.FAILED -> ErrorRed
        StepStatus.RUNNING -> Accent
        StepStatus.SKIPPED -> Warning
        StepStatus.PENDING -> TextMuted.copy(alpha = 0.5f)
    }
    val icon: ImageVector = when (step.status) {
        StepStatus.DONE -> Icons.Default.CheckCircle
        StepStatus.FAILED -> Icons.Default.Cancel
        StepStatus.RUNNING -> Icons.Default.PlayCircle
        StepStatus.SKIPPED -> Icons.Default.Bolt
        StepStatus.PENDING -> Icons.Default.RadioButtonUnchecked
    }
    val statusLabel = when (step.status) {
        StepStatus.DONE -> "DONE"
        StepStatus.FAILED -> "FAILED"
        StepStatus.RUNNING -> "RUNNING"
        StepStatus.SKIPPED -> "CACHED"
        StepStatus.PENDING -> "PENDING"
    }
    // FIX-BUG06: only run InfiniteTransition for RUNNING steps. Previously
    // EVERY StepCard (up to 17 of them, DONE/FAILED/PENDING) ran a 60fps
    // infinite animation — wasting ~2% CPU each, ~34% total for a full
    // build view. Animatable + LaunchedEffect avoids the slot-table issue
    // the original FIX-01 comment was working around: when status changes,
    // LaunchedEffect restarts (cancelling the old coroutine).
    val pulseAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(step.status) {
        if (step.status == StepStatus.RUNNING) {
            while (true) {
                pulseAnim.animateTo(
                    1.15f,
                    androidx.compose.animation.core.tween(600, easing = androidx.compose.animation.core.LinearEasing)
                )
                pulseAnim.animateTo(
                    1f,
                    androidx.compose.animation.core.tween(600, easing = androidx.compose.animation.core.LinearEasing)
                )
            }
        } else {
            pulseAnim.snapTo(1f)
        }
    }
    val pulse = pulseAnim.value

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when (step.status) {
                    StepStatus.RUNNING -> Accent.copy(alpha = 0.08f)
                    StepStatus.FAILED -> ErrorRed.copy(alpha = 0.08f)
                    StepStatus.DONE -> Success.copy(alpha = 0.05f)
                    else -> BgElevated.copy(alpha = 0.4f)
                }
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                step.name,
                color = if (step.status == StepStatus.PENDING) TextMuted else TextPrimary,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "[${step.index}/${step.total}]",
                    color = TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                )
                if (step.durationMs > 0) {
                    Text(
                        " · ${step.durationMs}ms",
                        color = TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.15f))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                statusLabel, color = color, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Problems (grouped by file)
// ═══════════════════════════════════════════════════════════════

@Composable
private fun ProblemsContent(problems: List<ProblemItem>, onProblemClick: (ProblemItem) -> Unit) {
    if (problems.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.CheckCircle, null, tint = Success.copy(alpha = 0.5f), modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("No problems found", color = Success, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        return
    }

    val groups = remember(problems) {
        com.codebloom.androidstudio.ui.screen.editor.problems.ErrorStatsAggregator.groupForUi(problems)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.file }) { group ->
            Column {
                // ─── File header ───
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(BgElevated)
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Description, null, tint = Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        group.shortName,
                        color = TextPrimary, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                    )
                    if (group.errorCount > 0) {
                        CountBadge(group.errorCount, ErrorRed)
                        Spacer(Modifier.width(4.dp))
                    }
                    if (group.warningCount > 0) {
                        CountBadge(group.warningCount, Warning)
                    }
                }
                Spacer(Modifier.height(4.dp))
                group.problems.forEach { p ->
                    ProblemCard(p) { onProblemClick(p) }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun CountBadge(n: Int, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.2f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(n.toString(), color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProblemCard(problem: ProblemItem, onClick: () -> Unit) {
    val color = if (problem.severity == ProblemSeverity.ERROR) ErrorRed else Warning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                if (problem.severity == ProblemSeverity.ERROR) Icons.Default.Error else Icons.Default.Warning,
                null, tint = color, modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    problem.message,
                    color = color, fontSize = 12.sp,
                    fontWeight = FontWeight.Medium, lineHeight = 17.sp
                )
                if (problem.line > 0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Line ${problem.line}" + if (problem.column > 0) ", column ${problem.column}" else "",
                        color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Stats (new)
// ═══════════════════════════════════════════════════════════════

@Composable
private fun StatsContent(problems: List<ProblemItem>) {
    val stats = remember(problems) { ErrorConsoleV3.stats(problems) }
    val aggregated = remember(problems) {
        com.codebloom.androidstudio.ui.screen.editor.problems.ErrorStatsAggregator.aggregate(problems)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BgDeep).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = BgSurface),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Summary", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatBlock("Errors", stats.errors, ErrorRed, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        StatBlock("Warnings", stats.warnings, Warning, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        StatBlock("Files", stats.filesAffected, Accent, Modifier.weight(1f))
                    }
                }
            }
        }

        if (stats.byCategory.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = BgSurface),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("By Category", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        stats.byCategory.entries
                            .sortedByDescending { it.value }
                            .forEach { (cat, n) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text(cat.name, color = TextSecond, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(n.toString(), color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                    }
                }
            }
        }

        if (aggregated.topFingerprints.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = BgSurface),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("Most Frequent", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        aggregated.topFingerprints.forEach { fp ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ErrorRed.copy(alpha = 0.15f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("×${fp.count}", color = ErrorRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    fp.message,
                                    color = TextSecond, fontSize = 11.sp,
                                    maxLines = 2, lineHeight = 15.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: Int, accent: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.1f))
            .padding(10.dp)
    ) {
        Column {
            Text(label, color = TextMuted, fontSize = 10.sp)
            Spacer(Modifier.height(2.dp))
            Text(value.toString(), color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Helpers
// ═══════════════════════════════════════════════════════════════

@Composable
private fun EmptyHint(main: String, sub: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Terminal, null, tint = TextMuted.copy(alpha = 0.3f), modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(12.dp))
            Text(main, color = TextMuted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(sub, color = TextMuted.copy(alpha = 0.6f), fontSize = 12.sp)
        }
    }
}
