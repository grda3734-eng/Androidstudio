package com.codebloom.androidstudio.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.*

private fun colorForName(name: String): Color {
    val palette = listOf(
        Color(0xFF4A9EFF), Color(0xFF06B6D4), Color(0xFF0EA5E9), Color(0xFF38BDF8),
        Color(0xFF0284C7), Color(0xFF0369A1), Color(0xFF22D3EE), Color(0xFF67E8F9),
        Color(0xFF10B981), Color(0xFF22C55E), Color(0xFF84CC16), Color(0xFF14B8A6),
        Color(0xFF059669), Color(0xFF16A34A), Color(0xFF65A30D), Color(0xFF0D9488),
        Color(0xFF8B5CF6), Color(0xFFA855F7), Color(0xFF7C3AED), Color(0xFF9333EA),
        Color(0xFF6366F1), Color(0xFF4F46E5), Color(0xFF818CF8), Color(0xFFC084FC),
        Color(0xFFEC4899), Color(0xFFF43F5E), Color(0xFFEF4444), Color(0xFFDB2777),
        Color(0xFFE11D48), Color(0xFFDC2626), Color(0xFFF472B6), Color(0xFFFB7185),
        Color(0xFFF59E0B), Color(0xFFF97316), Color(0xFFEA580C), Color(0xFFEAB308),
        Color(0xFFFB923C), Color(0xFFFBBF24), Color(0xFFD97706), Color(0xFFCA8A04),
        Color(0xFF78716C), Color(0xFF64748B), Color(0xFF475569), Color(0xFF0891B2)
    )
    val key = name.ifBlank { "?" }
    val index = (key.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[index]
}

private fun firstLetter(name: String): String {
    val t = name.trim()
    if (t.isBlank()) return "?"
    return t.substring(0, 1).uppercase()
}

@Composable
fun ProjectCard(
    name: String,
    packageName: String,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    shareInProgress: Boolean = false
) {
    val avatarColor = colorForName(name)
    val letter = firstLetter(name)
    var menuExpanded by remember { mutableStateOf(false) }

    // Card(onClick = ...) → ripple Card clip
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // ─── Avatar ───
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(avatarColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = letter,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(14.dp))

            // ─── ───
            Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(
                    text = name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = packageName,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // ─── More options (Export / Delete) ───
            Box {
                IconButton(
                    onClick = { if (!shareInProgress) menuExpanded = true },
                    enabled = !shareInProgress,
                    modifier = Modifier.size(40.dp)
                ) {
                    if (shareInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Accent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = TextSecond,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(BgElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Export", color = TextPrimary, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = null,
                                tint = Accent,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = ErrorRed, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = ErrorRed,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
