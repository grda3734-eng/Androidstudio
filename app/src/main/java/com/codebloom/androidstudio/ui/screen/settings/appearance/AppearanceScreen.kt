package com.codebloom.androidstudio.ui.screen.settings.appearance

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.common.fonts.FontManager
import com.codebloom.androidstudio.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit = {},
    viewModel: AppearanceViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeError()
        }
    }

    Scaffold(
        containerColor = BgMain,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Appearance", fontSize = 17.sp,
                            fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("Theme, code font & size",
                            fontSize = 11.sp, color = TextMuted)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgSurface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ─── Live Preview ───
            SectionLabel("Live Preview")
            CodePreviewCard(
                fontId = state.codeFontId,
                fontSize = state.codeFontSize
            )

            // ─── Theme ───
            SectionLabel("Theme")
            ThemeSelector(
                currentMode = state.themeMode,
                onSelect = { viewModel.setThemeMode(it) }
            )

            // ─── Code Font ───
            SectionLabel("Code Font")
            Text(
                "Font used inside the code editor",
                color = TextMuted,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(4.dp))

            state.fonts.forEach { spec ->
                FontCard(
                    spec = spec,
                    isSelected = state.codeFontId == spec.id,
                    isDownloaded = spec.id in state.downloadedFonts,
                    isDownloading = state.downloadingFontId == spec.id,
                    isBundled = spec.id in state.bundledFonts,
                    onSelect = { viewModel.selectFont(spec.id) },
                    onDownload = { viewModel.downloadFont(spec.id) },
                    onDelete = { viewModel.deleteFont(spec.id) }
                )
            }

            // ─── Font Size ───
            Spacer(Modifier.height(4.dp))
            SectionLabel("Font Size")
            FontSizeSlider(
                size = state.codeFontSize,
                onSizeChange = { viewModel.setFontSize(it) }
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  Components
// ══════════════════════════════════════════════════════════════

@Composable
private fun SectionLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(3.dp, 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Accent)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ThemeSelector(currentMode: Int, onSelect: (Int) -> Unit) {
    val modes = listOf(
        Triple(0, "Follow System", Icons.Default.SettingsBrightness),
        Triple(1, "Light", Icons.Default.LightMode),
        Triple(2, "Dark", Icons.Default.DarkMode)
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        modes.forEach { (value, label, icon) ->
            val selected = currentMode == value
            Card(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) Accent.copy(alpha = 0.18f) else BgSurface
                ),
                border = if (selected) BorderStroke(1.5.dp, Accent) else null,
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (selected) Accent else TextSecond,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        label,
                        color = if (selected) Accent else TextSecond,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun FontCard(
    spec: FontManager.FontSpec,
    isSelected: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isBundled: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val typeface = remember(spec.id, isDownloaded) {
        if (spec.url == null) Typeface.MONOSPACE
        else FontManager.getTypeface(context, spec.id) ?: Typeface.MONOSPACE
    }

    Card(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Accent.copy(alpha = 0.12f) else BgSurface
        ),
        border = if (isSelected) BorderStroke(1.5.dp, Accent) else null,
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Font preview letter
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) Accent.copy(alpha = 0.25f)
                            else BgDeep
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            android.widget.TextView(ctx).apply {
                                text = "Aa"
                                setTextColor(
                                    if (isSelected) Accent.toArgb()
                                    else TextPrimary.toArgb()
                                )
                                setTextSize(
                                    android.util.TypedValue.COMPLEX_UNIT_SP,
                                    18f
                                )
                            }
                        },
                        update = { tv ->
                            tv.typeface = typeface
                            tv.setTextColor(
                                if (isSelected) Accent.toArgb()
                                else TextPrimary.toArgb()
                            )
                        }
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            spec.displayName,
                            color = if (isSelected) Accent else TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        spec.description,
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                    if (spec.url != null && !isDownloaded && !isBundled) {
                        Text(
                            "≈ ${spec.approxSizeKb} KB download",
                            color = Warning.copy(alpha = 0.8f),
                            fontSize = 10.sp
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                when {
                    isDownloading -> CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = Accent
                    )
                    spec.url == null -> {
                        // System font - always available
                    }
                    !isDownloaded -> {
                        IconButton(
                            onClick = onDownload,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = "Download",
                                tint = Accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    isBundled -> {
                        // FIX-OFFLINE: bundled font — bundled»
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Success.copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "bundled",
                                color = Success,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    isDownloaded -> {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = ErrorRed.copy(alpha = 0.8f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Sample preview line for downloaded fonts
            if (isDownloaded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = DividerLine.copy(alpha = 0.4f))
                Spacer(Modifier.height(8.dp))
                AndroidView(
                    factory = { ctx ->
                        android.widget.TextView(ctx).apply {
                            text = "func main() { return 42 } // Sample"
                            setTextColor(TextSecond.toArgb())
                            setTextSize(
                                android.util.TypedValue.COMPLEX_UNIT_SP,
                                13f
                            )
                            setSingleLine(true)
                            setPadding(0, 4, 0, 4)
                        }
                    },
                    update = { tv ->
                        tv.typeface = typeface
                        tv.setTextColor(TextSecond.toArgb())
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun FontSizeSlider(size: Int, onSizeChange: (Int) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = BgSurface),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Editor text size",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(BgDeep)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        "${size}sp",
                        color = Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Slider(
                value = size.toFloat(),
                onValueChange = { onSizeChange(it.toInt()) },
                valueRange = 10f..24f,
                steps = 13,
                colors = SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = Accent,
                    inactiveTrackColor = BgDeep
                )
            )
        }
    }
}

@Composable
private fun CodePreviewCard(fontId: String, fontSize: Int) {
    val context = LocalContext.current
    val isDark = AppThemeColors.dark
    val typeface = remember(fontId) {
        if (fontId == "system") Typeface.MONOSPACE
        else FontManager.getTypeface(context, fontId) ?: Typeface.MONOSPACE
    }
    val bgColor = if (isDark) Color(0xFF1A1B1E) else Color(0xFFF8F8FA)
    val textColor = if (isDark) Color(0xFFA9B7C6) else Color(0xFF1C1B1F)
    val accentColor = if (isDark) Color(0xFFCC7832) else Color(0xFF0033B3)
    val stringColor = if (isDark) Color(0xFF6A8759) else Color(0xFF067D17)

    val sample = "fun greet(name: String): String {\n    val msg = \"Hello, \$name!\"\n    return msg\n}"
    // Simple syntax highlight via Spannable
    val spannable = remember(sample, accentColor, stringColor, textColor) {
        android.text.SpannableString(sample).apply {
            highlightKeyword(this, "fun", accentColor.toArgb())
            highlightKeyword(this, "val", accentColor.toArgb())
            highlightKeyword(this, "return", accentColor.toArgb())
            highlightKeyword(this, "String", accentColor.toArgb())
            // String literal
            val idx = sample.indexOf("\"Hello")
            if (idx >= 0) {
                val end = sample.indexOf("\"", idx + 1).let { if (it > 0) it + 1 else sample.length }
                setSpan(
                    android.text.style.ForegroundColorSpan(stringColor.toArgb()),
                    idx, end,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        AndroidView(
            factory = { ctx ->
                android.widget.TextView(ctx).apply {
                    setPadding(40, 40, 40, 40)
                    setLineSpacing(0f, 1.4f)
                }
            },
            update = { tv ->
                tv.typeface = typeface
                tv.textSize = fontSize.toFloat()
                tv.setTextColor(textColor.toArgb())
                tv.text = spannable
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun highlightKeyword(spannable: android.text.SpannableString, kw: String, color: Int) {
    var start = 0
    while (true) {
        val idx = spannable.toString().indexOf(kw, start)
        if (idx < 0) break
        // word boundary check
        val before = if (idx > 0) spannable[idx - 1] else ' '
        val after = if (idx + kw.length < spannable.length) spannable[idx + kw.length] else ' '
        if (!before.isLetterOrDigit() && !after.isLetterOrDigit()) {
            spannable.setSpan(
                android.text.style.ForegroundColorSpan(color),
                idx, idx + kw.length,
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        start = idx + kw.length
    }
}
