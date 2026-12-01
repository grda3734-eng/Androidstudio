package com.codebloom.androidstudio.ui.screen.editor.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.model.FileNode
import com.codebloom.androidstudio.ui.theme.*
import java.io.File
import com.codebloom.androidstudio.ui.component.AppAlertDialog

/**
 * —
 */
@Composable
fun DirectoryPickerDialog(
    rootNode: FileNode?,
    excludePath: String?,
    actionLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (File) -> Unit
) {
    var expandedPaths by remember {
        mutableStateOf(setOfNotNull(rootNode?.path))
    }
    var selectedPath by remember {
        mutableStateOf(rootNode?.path)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = {
            Text(
                "Select Destination",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            if (rootNode == null) {
                Text("No project loaded", color = TextMuted, fontSize = 14.sp)
            } else {
                Column {
                    val selectedName = selectedPath
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "None"

                    Text(
                        "Destination: $selectedName",
                        color = TextSecond,
                        fontSize = 12.sp,
                        maxLines = 1
                    )

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = DividerLine)

                    val rows = remember(rootNode, expandedPaths) {
                        buildFolderRows(rootNode, expandedPaths)
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .padding(vertical = 4.dp)
                    ) {
                        items(rows, key = { it.first.path }) { pair ->
                            val (node, depth) = pair
                            FolderPickerRow(
                                node = node,
                                depth = depth,
                                isExpanded = node.path in expandedPaths,
                                isSelected = selectedPath == node.path,
                                isExcluded = node.path == excludePath,
                                onClick = {
                                    if (node.path == excludePath) return@FolderPickerRow
                                    selectedPath = node.path
                                    val hasSub = node.children.any { it.isDirectory }
                                    if (hasSub) {
                                        expandedPaths = if (node.path in expandedPaths)
                                            expandedPaths - node.path
                                        else
                                            expandedPaths + node.path
                                    }
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = DividerLine)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val path = selectedPath ?: return@TextButton
                    onConfirm(File(path))
                },
                enabled = selectedPath != null
            ) {
                Text(actionLabel, color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond, fontSize = 15.sp)
            }
        }
    )
}

/**
 */
private fun buildFolderRows(
    root: FileNode,
    expanded: Set<String>
): List<Pair<FileNode, Int>> {
    val result = mutableListOf<Pair<FileNode, Int>>()
    fun walk(node: FileNode, depth: Int) {
        if (!node.isDirectory) return
        result.add(node to depth)
        if (node.path in expanded) {
            node.children
                .filter { it.isDirectory }
                .forEach { walk(it, depth + 1) }
        }
    }
    walk(root, 0)
    return result
}

@Composable
private fun FolderPickerRow(
    node: FileNode,
    depth: Int,
    isExpanded: Boolean,
    isSelected: Boolean,
    isExcluded: Boolean,
    onClick: () -> Unit
) {
    val indentDp = (8 + depth * 18).dp
    val hasChildren = node.children.any { it.isDirectory }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isSelected) Accent.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(enabled = !isExcluded, onClick = onClick)
            .padding(start = indentDp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasChildren) {
            Icon(
                if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (isExcluded) TextMuted.copy(alpha = 0.4f) else TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(22.dp))
        }

        Icon(
            if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
            contentDescription = null,
            tint = when {
                isExcluded -> TextMuted.copy(alpha = 0.4f)
                isSelected -> Accent
                else -> IconFolder
            },
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))

        Text(
            node.name,
            color = when {
                isExcluded -> TextMuted.copy(alpha = 0.4f)
                isSelected -> Accent
                else -> TextPrimary
            },
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )

        if (isSelected) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
