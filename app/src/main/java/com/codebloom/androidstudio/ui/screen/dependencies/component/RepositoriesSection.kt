package com.codebloom.androidstudio.ui.screen.dependencies.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.dependency.Repository
import com.codebloom.androidstudio.ui.theme.*

/**
 * Repositories
 * - repopriority badge
 * - toggle /
 * - up/down priority
 * -
 * - repo
 * - reset
 */
@Composable
fun RepositoriesSection(
    repositories: List<Repository>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onReset: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            // ─── Header (toggle) ───
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Storage,
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Repositories",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${repositories.count { it.enabled }}/${repositories.size} enabled",
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess
                    else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = TextSecond
                )
            }

            // ─── Body ───
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(180)) + fadeIn(tween(120)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(100))
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    HorizontalDivider(color = DividerLine.copy(alpha = 0.5f))
                    Spacer(Modifier.height(8.dp))

                    repositories.forEach { repo ->
                        RepoRow(
                            repo = repo,
                            onToggle = { onToggleEnabled(repo.id, it) },
                            onRemove = { onRemove(repo.id) },
                            onMoveUp = { onMoveUp(repo.id) },
                            onMoveDown = { onMoveDown(repo.id) }
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onAdd,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Accent
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Add Repo", fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onReset) {
                            Text("Reset", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun RepoRow(
    repo: Repository,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val isDefault = repo.id in setOf("maven-central", "google-maven", "jitpack")

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // ─── priority badge ───
        Box(
            modifier = Modifier.size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(BgDeep),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "${repo.priority}",
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(Modifier.weight(1f)) {
            Text(
                repo.name,
                color = if (repo.enabled) TextPrimary else TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                repo.url,
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // ─── Up / Down ───
        IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Default.KeyboardArrowUp,
                contentDescription = "Move up",
                tint = TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = "Move down",
                tint = TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }

        // ─── Enable toggle ───
        Switch(
            checked = repo.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Accent,
                checkedTrackColor = Accent.copy(alpha = 0.4f)
            ),
            modifier = Modifier.scale(0.7f)
        )

        // ─── Remove (repo───
        if (!isDefault) {
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Remove",
                    tint = ErrorRed,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
