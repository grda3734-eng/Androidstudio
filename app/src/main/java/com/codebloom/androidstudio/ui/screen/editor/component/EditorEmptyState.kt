package com.codebloom.androidstudio.ui.screen.editor.component


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.Accent
import com.codebloom.androidstudio.ui.theme.BgDeep
import com.codebloom.androidstudio.ui.theme.BgSurface
import com.codebloom.androidstudio.ui.theme.Success
import com.codebloom.androidstudio.ui.theme.TextMuted
import com.codebloom.androidstudio.ui.theme.TextPrimary
import com.codebloom.androidstudio.ui.theme.TextSecond
import com.codebloom.androidstudio.ui.theme.Warning

/**
 * EditorEmptyState — shown when no file is open.
 *
 * Design:
 *   - Large icon inside a rounded, accent-tinted square
 *   - Clear primary title + secondary subtitle
 *   - Feature hint list with colored icons
 */
@Composable
fun EditorEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeep)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ─── Big icon container ───
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Accent.copy(alpha = 0.08f))
                .border(1.5.dp, Accent.copy(alpha = 0.22f), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                tint = Accent.copy(alpha = 0.75f),
                modifier = Modifier.size(54.dp)
            )
        }

        Spacer(Modifier.height(24.dp))

        Text(
            "No file is open",
            color = TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Select or edit a file to get started",
            color = TextSecond,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )

        Spacer(Modifier.height(32.dp))

        // ─── Feature hints ───
        Column(
            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HintRow(
                icon = Icons.Default.Search,
                accent = Accent,
                title = "Search in files",
                subtitle = "Find and replace text across the project"
            )
            HintRow(
                icon = Icons.Default.FolderOpen,
                accent = Color(0xFFFBBF24),
                title = "Select files",
                subtitle = "Browse and open files from the file tree"
            )
            HintRow(
                icon = Icons.Default.PlayArrow,
                accent = Success,
                title = "Build project",
                subtitle = "Compile and sign your app into an APK"
            )
            HintRow(
                icon = Icons.Default.Settings,
                accent = Color(0xFF8B5CF6),
                title = "Project settings",
                subtitle = "Configure package, SDK, and dependencies"
            )
            HintRow(
                icon = Icons.Default.RocketLaunch,
                accent = Warning,
                title = "Run app",
                subtitle = "Launch the installed app on your device"
            )
        }
    }
}

@Composable
private fun HintRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextMuted, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}
