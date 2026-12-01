package com.codebloom.androidstudio.ui.screen.dependencies.tree


import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.dependency.DependencyRequest
import com.codebloom.androidstudio.domain.dependency.VersionConflict
import com.codebloom.androidstudio.ui.theme.*

data class DepTreeNode(
    val request: DependencyRequest,
    val depth: Int,
    val children: List<DepTreeNode> = emptyList(),
    val conflict: VersionConflict? = null,
    val fromCache: Boolean = false,
    val sizeBytes: Long = 0L,
    val type: String = "JAR"
) {
    val key: String get() = "${request.key}@${request.version}"
    val coordinate: String get() = request.coordinate
    val isRoot: Boolean get() = depth == 0
    val hasChildren: Boolean get() = children.isNotEmpty()
    val hasConflict: Boolean get() = conflict != null
}

object DependencyTreeBuilder {

    fun fromRows(
        roots: List<DependencyRequest>,
        resolvedByKey: Map<String, com.codebloom.androidstudio.domain.dependency.ResolvedArtifact> = emptyMap(),
        conflicts: List<VersionConflict> = emptyList(),
        artifactMeta: Map<String, Triple<Long, String, Boolean>> = emptyMap()
    ): List<DepTreeNode> {
        val conflictByKey = conflicts.associateBy { it.artifactKey }
        // FIX21: build children from transitiveDeps so tree is expandable
        fun build(req: DependencyRequest, depth: Int, visited: MutableSet<String>): DepTreeNode {
            if (!visited.add(req.key) || depth > 30) {
                return DepTreeNode(request = req, depth = depth)
            }
            val conflict = conflictByKey[req.key]
            val meta = artifactMeta[req.key]
            val resolved = resolvedByKey[req.key]
            val children = resolved?.transitiveDeps
                ?.map { build(it, depth + 1, visited) }
                ?: emptyList()
            return DepTreeNode(
                request = req,
                depth = depth,
                children = children,
                conflict = conflict,
                fromCache = meta?.third ?: false,
                sizeBytes = meta?.first ?: 0L,
                type = meta?.second ?: "JAR"
            )
        }
        return roots.map { build(it, 0, mutableSetOf()) }
    }

    fun flatten(nodes: List<DepTreeNode>, expanded: Set<String>): List<DepTreeNode> {
        val out = mutableListOf<DepTreeNode>()
        fun walk(list: List<DepTreeNode>) {
            for (n in list) {
                out.add(n)
                if (n.key in expanded && n.children.isNotEmpty()) walk(n.children)
            }
        }
        walk(nodes)
        return out
    }

    fun count(nodes: List<DepTreeNode>): Int {
        var c = 0
        fun walk(list: List<DepTreeNode>) {
            for (n in list) { c++; walk(n.children) }
        }
        walk(nodes)
        return c
    }
}

@Composable
fun DependencyTreeViewer(
    nodes: List<DepTreeNode>,
    modifier: Modifier = Modifier
) {
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    // FIX22: derived state — key size changes miss value-only changes
    val expandedSet by remember {
        androidx.compose.runtime.derivedStateOf {
            expanded.filterValues { it }.keys.toSet()
        }
    }

    if (nodes.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No dependencies", color = TextMuted, fontSize = 13.sp)
        }
        return
    }

    val flat = remember(nodes, expandedSet) { DependencyTreeBuilder.flatten(nodes, expandedSet) }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(BgDeep),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        // FIX-BUG27: use itemsIndexed + composite key. A shared transitive
        // dep appears under multiple roots with the SAME key, crashing
        // LazyColumn's "Duplicate key" check.
        itemsIndexed(
            items = flat,
            key = { idx, node -> "${node.key}#$idx" }
        ) { _, node ->
            DepTreeRow(
                node = node,
                isExpanded = expanded[node.key] == true,
                onToggle = {
                    if (node.hasChildren) expanded[node.key] = !(expanded[node.key] ?: false)
                }
            )
        }
    }
}

@Composable
private fun DepTreeRow(
    node: DepTreeNode,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = tween(180),
        label = "chev"
    )
    val indent = (8 + node.depth * 14).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (node.hasConflict) Warning.copy(alpha = 0.06f) else BgDeep)
            .clickable(enabled = node.hasChildren, onClick = onToggle)
            .padding(start = indent, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (node.hasChildren) {
            Icon(Icons.Default.ChevronRight, null, tint = TextMuted,
                modifier = Modifier.size(14.dp).rotate(rotation))
            Spacer(Modifier.width(6.dp))
        } else {
            Spacer(Modifier.width(20.dp))
        }

        val (icon, color) = when {
            node.hasConflict -> Icons.Default.Warning to Warning
            node.fromCache -> Icons.Default.CheckCircle to Success
            else -> Icons.Default.CheckCircle to TextMuted
        }
        Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(8.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = node.request.groupId + ":" + node.request.artifactId,
                    color = if (node.hasConflict) Warning else TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = if (node.isRoot) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        .background(BgElevated)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(node.request.version, color = Accent, fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }
            if (node.hasConflict) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "→ ${node.conflict?.selectedVersion ?: "?"} " +
                            "(${node.conflict?.winnerReason ?: "conflict"})",
                    color = Warning.copy(alpha = 0.8f),
                    fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (node.sizeBytes > 0) {
            Text(formatSize(node.sizeBytes), color = TextMuted,
                fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(6.dp))
        }
        Text(node.type, color = TextMuted.copy(alpha = 0.6f),
            fontSize = 9.sp, fontFamily = FontFamily.Monospace)
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.0fK", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1fM", bytes / (1024.0 * 1024))
}
