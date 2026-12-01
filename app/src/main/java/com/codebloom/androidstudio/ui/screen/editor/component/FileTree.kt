package com.codebloom.androidstudio.ui.screen.editor.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.model.FileNode
import com.codebloom.androidstudio.ui.common.FileIconCache
import com.codebloom.androidstudio.ui.common.FileIconResolver
import com.codebloom.androidstudio.ui.theme.*
import java.io.File

enum class FileAction { COPY, MOVE, RENAME, DELETE, NEW_FOLDER, NEW_FILE }

@Composable
fun FileTree(
    nodes: List<FileNode>,
    expandedPaths: Set<String>,
    currentFile: File?,
    dirtyFiles: Set<String>,
    onNodeClick: (FileNode) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onRefresh: () -> Unit,
    onFileAction: (FileAction, FileNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    Column(modifier = modifier.background(BgMain)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.FolderOpen, null, tint = Accent,
                modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(10.dp))
            Text("Files", color = TextSecond, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onExpandAll, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.UnfoldMore, "Expand All", tint = TextMuted,
                    modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onCollapseAll, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.UnfoldLess, "Collapse All", tint = TextMuted,
                    modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Refresh, "Refresh", tint = TextMuted,
                    modifier = Modifier.size(19.dp))
            }
        }
        HorizontalDivider(color = DividerLine.copy(alpha = 0.5f), thickness = 0.5.dp)

        if (nodes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.FolderOff, null,
                        tint = TextMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Empty project", color = TextMuted, fontSize = 14.sp)
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(nodes, key = { it.path }) { node ->
                    FileTreeRow(
                        node = node,
                        isExpanded = node.path in expandedPaths,
                        isSelected = node.file == currentFile,
                        isDirty = node.path in dirtyFiles,
                        onClick = { onNodeClick(node) },
                        onFileAction = onFileAction
                    )
                }
            }
        }
    }
}

@Composable
private fun FileTreeRow(
    node: FileNode,
    isExpanded: Boolean,
    isSelected: Boolean,
    isDirty: Boolean,
    onClick: () -> Unit,
    onFileAction: (FileAction, FileNode) -> Unit
) {
    val bg = if (isSelected) Accent.copy(alpha = 0.15f) else Color.Transparent
    val indentDp = (6 + node.depth * 6).dp

    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = tween(150),
        label = "chevron"
    )

    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(start = indentDp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (node.isDirectory) {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(14.dp).rotate(rotation)
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                tint = if (isExpanded) IconFolderOpen else IconFolder,
                modifier = Modifier.size(14.dp)
            )
        } else {
            Spacer(Modifier.width(22.dp))
            // FIX-ICON-CACHE: avoid re-resolving icon on every recompose
            val iconSpec = remember(node.name) { FileIconCache.get(node.name) }
            Icon(
                imageVector = iconSpec.icon,
                contentDescription = null,
                tint = iconSpec.tint,
                modifier = Modifier.size(14.dp)
            )
        }

        Spacer(Modifier.width(10.dp))

        Text(
            text = node.name,
            color = when {
                isSelected -> Accent
                node.isDirectory -> TextPrimary
                else -> TextSecond
            },
            fontSize = 15.sp,
            fontWeight = if (node.isDirectory) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )

        if (isDirty) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Warning)
            )
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Actions",
                    tint = TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(BgElevated)
            ) {
                if (node.isDirectory) {
                    DropdownMenuItem(
                        text = { Text("New File", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.NoteAdd, null,
                                tint = Success, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onFileAction(FileAction.NEW_FILE, node)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New Folder", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.CreateNewFolder, null,
                                tint = Success, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onFileAction(FileAction.NEW_FOLDER, node)
                        }
                    )
                    HorizontalDivider(color = DividerLine.copy(alpha = 0.5f))
                }

                DropdownMenuItem(
                    text = { Text("Copy", color = TextPrimary, fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.ContentCopy, null,
                            tint = TextSecond, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        menuExpanded = false
                        onFileAction(FileAction.COPY, node)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Move", color = TextPrimary, fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, null,
                            tint = TextSecond, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        menuExpanded = false
                        onFileAction(FileAction.MOVE, node)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Rename", color = TextPrimary, fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Edit, null,
                            tint = TextSecond, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        menuExpanded = false
                        onFileAction(FileAction.RENAME, node)
                    }
                )
                HorizontalDivider(color = DividerLine.copy(alpha = 0.5f))
                DropdownMenuItem(
                    text = { Text("Delete", color = ErrorRed, fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Delete, null,
                            tint = ErrorRed, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        menuExpanded = false
                        onFileAction(FileAction.DELETE, node)
                    }
                )
            }
        }
    }
}
