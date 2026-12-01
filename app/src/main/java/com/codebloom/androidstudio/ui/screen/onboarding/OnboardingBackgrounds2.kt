package com.codebloom.androidstudio.ui.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.*

@Composable
fun MockJavaView() {
    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        // ─── Build Progress Header ───
        Column(Modifier.fillMaxWidth().background(BgSurface).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF4ADE80).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Build Success", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Compiled in 4.2s", color = Color(0xFF4ADE80), fontSize = 11.sp)
                }
            }
        }
        HorizontalDivider(color = DividerLine, thickness = 1.dp)
        
        // ─── Logs ───
        Column(Modifier.padding(16.dp)) {
            LogLine("PREP", "Checking environment...", Color(0xFFA9B7C6))
            LogLine("RES ", "Merging 14 resources...", Color(0xFFA9B7C6))
            LogLine("ECJ ", "Compiling 12 Java files (Java 11)", Color(0xFF4A9EFF))
            LogLine("D8  ", "Desugaring StringConcatFactory...", Color(0xFFFBBF24))
            LogLine("D8  ", "Dexing 341 classes...", Color(0xFFFBBF24))
            LogLine("PKG ", "Packaging & Signing APK...", Color(0xFFA9B7C6))
            LogLine("OK  ", "Finished in 4.2s (0 errors)", Color(0xFF4ADE80))
        }
    }
}

@Composable
private fun LogLine(tag: String, msg: String, tagColor: Color) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("[$tag] ", color = tagColor, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text(msg, color = TextSecond, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun MockCacheView() {
    Column(Modifier.fillMaxSize().background(BgDeep)) {
        // ─── Cache Overview ───
        Row(Modifier.fillMaxWidth().background(BgSurface).padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            CacheStat("Total Size", "12.4 MB", Color(0xFF4A9EFF))
            CacheStat("Hit Rate", "94%", Color(0xFF4ADE80))
            CacheStat("Saved Time", "2.1s", Color(0xFFFBBF24))
        }
        HorizontalDivider(color = DividerLine, thickness = 1.dp)
        
        // ─── Detailed Caches ───
        Column(Modifier.padding(16.dp)) {
            CacheItem("aapt2 compile", "12 files cached", true)
            Spacer(Modifier.height(8.dp))
            CacheItem("ecj compiler", "0 files changed", true)
            Spacer(Modifier.height(8.dp))
            CacheItem("d8 dexing", "Hit! (4ms)", true)
            Spacer(Modifier.height(8.dp))
            CacheItem("apk package", "Skipped (cached)", true)
        }
    }
}

@Composable
private fun CacheStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = TextMuted, fontSize = 10.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun CacheItem(name: String, detail: String, isHit: Boolean) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(BgSurface).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.CheckCircle, 
                contentDescription = null, 
                tint = if (isHit) Color(0xFF4ADE80) else TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(name, color = TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
            Text(detail, color = if (isHit) Color(0xFFD4FF3F) else TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
