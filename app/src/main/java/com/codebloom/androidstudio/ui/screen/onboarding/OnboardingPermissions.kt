package com.codebloom.androidstudio.ui.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.*

@Composable
fun OnboardingPermissionsSlide() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgMain)
            .padding(20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text("Required Permissions", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("To build and install apps seamlessly, we need the following:", color = TextSecond, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(20.dp))

        PermissionItem(
            icon = Icons.Default.Folder,
            title = "Files and Media",
            desc = "To save your source code, build outputs, and cache.",
            color = Color(0xFFFBBF24)
        )
        PermissionItem(
            icon = Icons.Default.InstallMobile,
            title = "Install Unknown Apps",
            desc = "To install the APKs you build directly from the IDE.",
            color = Color(0xFF4ADE80)
        )
        PermissionItem(
            icon = Icons.Default.Notifications,
            title = "Notifications",
            desc = "To show build progress and completion status.",
            color = Color(0xFF4A9EFF)
        )
        PermissionItem(
            icon = Icons.Default.Storage,
            title = "All Files Access",
            desc = "To manage projects in external storage (Android 11+).",
            color = Color(0xFFF87171)
        )
    }
}

@Composable
private fun PermissionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    color: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(desc, color = TextSecond, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
