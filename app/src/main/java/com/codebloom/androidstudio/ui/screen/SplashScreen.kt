package com.codebloom.androidstudio.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.Accent
import com.codebloom.androidstudio.ui.theme.BgMain
import com.codebloom.androidstudio.ui.theme.TextSecond
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// [INIT-READY]
/**
 * AppInitState — signals when App.onCreate() has finished critical init
 * (projects loaded, ABI tools ready, cache healed).
 *
 * MainActivity observes this flow and shows SplashScreen until true.
 * App.onCreate() calls markReady() from a single consolidated coroutine
 * with a hard timeout (Script 10).
 *
 * Safe-by-design: if markReady() is never called, MainActivity has its own
 * forced-ready fallback (Script 11) after 5s so the app is never stuck.
 */
object AppInitState {
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady

    internal fun markReady() {
        _isReady.value = true
    }

    fun current(): Boolean = _isReady.value
}

@Composable
fun SplashScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(BgMain),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(
                color = Accent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Starting Android Studio\u2026",
                color = TextSecond,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
