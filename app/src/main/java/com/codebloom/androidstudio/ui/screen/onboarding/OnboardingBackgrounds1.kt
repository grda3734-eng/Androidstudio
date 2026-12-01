package com.codebloom.androidstudio.ui.screen.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
fun MockEditorView() {
    Column(modifier = Modifier.fillMaxSize().background(BgDeep)) {
        // ─── ───
        Row(
            modifier = Modifier.fillMaxWidth().background(BgSurface),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.background(BgElevated).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFFBBF24)))
                    Spacer(Modifier.width(6.dp))
                    Text("NoteRepository.java", color = TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
            Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Note.java", color = TextMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        HorizontalDivider(color = DividerLine, thickness = 1.dp)

        // ─── ───
        Column(Modifier.padding(top = 12.dp, start = 12.dp)) {
            CodeLine(1, "package com.example.notes;", Color(0xFFCC7832))
            CodeLine(2, "", TextPrimary)
            CodeLine(3, "import java.util.List;", Color(0xFFCC7832))
            CodeLine(4, "import java.util.stream.Collectors;", Color(0xFFCC7832))
            CodeLine(5, "", TextPrimary)
            CodeLine(6, "public class NoteRepository {", Color(0xFFCC7832))
            CodeLine(7, "    private final List<Note> notes;", TextPrimary)
            CodeLine(8, "", TextPrimary)
            CodeLine(9, "    public List<Note> pinned() {", Color(0xFFCC7832))
            CodeLine(10, "        return notes.stream()", Color(0xFFCC7832))
            CodeLine(11, "            .filter(n -> n.isPinned())", TextPrimary)
            CodeLine(12, "            .collect(Collectors.toList());", TextPrimary)
            CodeLine(13, "    }", Color(0xFFCC7832))
            CodeLine(14, "}", Color(0xFFCC7832))
        }
        Spacer(Modifier.weight(1f))

        // ─── ───
        Row(Modifier.fillMaxWidth().background(BgElevated).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("<", ">", "=", ";", "(", ")", "{", "}", "Tab").forEach {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).background(BgSurface).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(it, color = TextSecond, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun CodeLine(lineNum: Int, code: String, color: Color) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "$lineNum",
            color = TextMuted.copy(alpha = 0.4f),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(28.dp)
        )
        Text(
            text = code,
            color = color,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun MockDependenciesView() {
    Column(Modifier.fillMaxSize().background(BgDeep).padding(16.dp)) {
        // ─── Search Bar ───
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, DividerLine, RoundedCornerShape(8.dp)).padding(10.dp)) {
            Text("Search dependencies...", color = TextMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))

        // ─── Repos ───
        Text("Repositories", color = TextSecond, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RepoChip("Maven Central")
            RepoChip("Google Maven")
            RepoChip("JitPack")
        }

        Spacer(Modifier.height(20.dp))

        // ─── Libraries ───
        Text("Libraries", color = TextSecond, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
        DepRow("com.google.code.gson:gson:2.10.1")
        Spacer(Modifier.height(8.dp))
        DepRow("com.squareup.okhttp3:okhttp:4.12.0")
        Spacer(Modifier.height(8.dp))
        DepRow("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    }
}

@Composable
private fun RepoChip(name: String) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(BgSurface).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(name, color = TextMuted, fontSize = 10.sp)
    }
}

@Composable
private fun DepRow(name: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BgSurface).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(BgElevated), contentAlignment = Alignment.Center) {
                Text("J", color = Color(0xFFFBBF24), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Text(name, color = TextSecond, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
