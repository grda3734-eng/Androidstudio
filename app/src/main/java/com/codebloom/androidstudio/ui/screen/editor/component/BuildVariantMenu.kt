package com.codebloom.androidstudio.ui.screen.editor.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.model.BuildVariant
import com.codebloom.androidstudio.ui.theme.*

/**
 * Popup menu build
 * ─── ───
 * FAB "Build" → menu
 * → Debug Release → build
 */
@Composable
fun BuildVariantMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onSelect: (BuildVariant) -> Unit,
    releaseEnabled: Boolean = true,
    releaseDisabledReason: String? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .background(BgElevated)
            .width(260.dp)
    ) {
        VariantMenuItem(
            variant = BuildVariant.DEBUG,
            icon = Icons.Default.BugReport,
            title = "Debug",
            subtitle = "Fast build · no shrink · debuggable",
            accent = Accent,
            enabled = true,
            onClick = {
                onDismiss()
                onSelect(BuildVariant.DEBUG)
            }
        )

        HorizontalDivider(color = DividerLine.copy(alpha = 0.4f), thickness = 0.5.dp)

        VariantMenuItem(
            variant = BuildVariant.RELEASE,
            icon = Icons.Default.RocketLaunch,
            title = "Release",
            subtitle = if (releaseEnabled) {
                "Optimized · signed · Play-ready"
            } else {
                releaseDisabledReason ?: "Release keystore required"
            },
            accent = Success,
            enabled = releaseEnabled,
            onClick = {
                if (releaseEnabled) {
                    onDismiss()
                    onSelect(BuildVariant.RELEASE)
                }
            }
        )
    }
}

@Composable
private fun VariantMenuItem(
    variant: BuildVariant,
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (enabled) accent.copy(alpha = 0.15f)
                            else TextMuted.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) accent else TextMuted.copy(alpha = 0.5f),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) TextPrimary else TextMuted,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = if (enabled) TextSecond else TextMuted.copy(alpha = 0.6f),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
