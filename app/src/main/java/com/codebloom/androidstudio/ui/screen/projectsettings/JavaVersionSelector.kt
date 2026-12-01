package com.codebloom.androidstudio.ui.screen.projectsettings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.domain.model.JavaVersion
import com.codebloom.androidstudio.ui.theme.*

/**
 * JavaVersionSelector — chip selector Java
 *   [ Java 8 ]  [ Java 11 ]
 * Java 11 minSdk < 33 desugar
 */
@Composable
fun JavaVersionSelector(
    selected: JavaVersion,
    minSdk: Int,
    enabled: Boolean = true,
    onSelect: (JavaVersion) -> Unit
) {
    Column {
        // ─── Chip Row ───
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            JavaVersion.SUPPORTED.forEach { version ->
                JavaVersionChip(
                    version = version,
                    isSelected = version == selected,
                    enabled = enabled,
                    onClick = { onSelect(version) }
                )
            }
        }

        // ─── Desugar Notice ───
        if (JavaVersion.needsDesugaring(selected, minSdk)) {
            Spacer(Modifier.height(8.dp))
            DesugarNotice(minSdk = minSdk)
        }
    }
}

@Composable
private fun JavaVersionChip(
    version: JavaVersion,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (isSelected) Accent else BgElevated,
        animationSpec = tween(200),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (isSelected) Color.White else TextSecond,
        animationSpec = tween(200),
        label = "chipFg"
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = version.displayName,
                color = fg,
                fontSize = 14.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = version.sourceLevel,
                color = if (isSelected) Color.White.copy(alpha = 0.8f)
                        else TextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun DesugarNotice(minSdk: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Warning.copy(alpha = 0.1f))
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = Warning,
            modifier = Modifier.size(14.dp).padding(top = 2.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                "Desugaring required",
                color = Warning,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "minSdk $minSdk < 33: Java 11 APIs will be desugared at build time. " +
                "This adds ~500KB to APK.",
                color = Warning.copy(alpha = 0.85f),
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
    }
}
