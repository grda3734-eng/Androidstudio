package com.codebloom.androidstudio


import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.codebloom.androidstudio.di.ServiceLocator
import com.codebloom.androidstudio.navigation.AppNavHost
import com.codebloom.androidstudio.ui.theme.AndroidStudioTheme
import com.codebloom.androidstudio.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FIX-BUG20: handle .caproj VIEW intents from file manager
        handleIncomingIntent(intent)

        // P0-FIX: initial bar style is theme-aware (was hard-coded dark → invisible in Light)
        applyBarStyle()

        setContent {
            val themeModeInt by ServiceLocator.settingsRepository.themeModeFlow.collectAsStateWithLifecycle()
            val themeMode = ThemeMode.fromInt(themeModeInt)

            // P0-FIX: re-apply bar style when user switches theme
            LaunchedEffect(themeMode) {
                applyBarStyle()
            }

            // [SPLASH-MIN-DURATION] Deterministic splash visibility:
            //   showSplash = !((initReady && minSplashElapsed) || forcedDone)
            //
            //   • initReady        : App.onCreate finished (data loaded, tools ready)
            //   • minSplashElapsed : at least 700ms elapsed since composition
            //   • forcedDone       : hard 5s cap (never stuck on splash)
            //
            // The 700ms floor prevents "flash of splash" — on modern devices
            // the data layer warms up in ~100-300ms, so without a floor the
            // custom splash is rendered for 1-2 frames and perceptually invisible.
            // 700ms is the recommended minimum per Material Design 3.
            val initReady by com.codebloom.androidstudio.ui.screen.AppInitState.isReady
                .collectAsStateWithLifecycle()

            val minSplashElapsed = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            val forcedDone = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(700L)
                minSplashElapsed.value = true
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(5000L)
                forcedDone.value = true
            }
            val showSplash = !((initReady && minSplashElapsed.value) || forcedDone.value)

            AndroidStudioTheme(mode = themeMode) {
                if (showSplash) {
                    com.codebloom.androidstudio.ui.screen.SplashScreen()
                } else {
                    AppNavHost()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val i = intent ?: return
        if (i.action == Intent.ACTION_VIEW) {
            val uri = i.data ?: return
            // FIX-BUG29: prefer uri.path?.endsWith() over toString().contains().
            // `contains(".caproj")` would also match e.g. "/data/file.caproj.bak"
            // or a URL query string like "?name=x.caproj&other=1" that isn't
            // actually a .caproj file. Manifest intent-filter restricts the
            // MIME type, but defense-in-depth: check the actual path suffix.
            val path = uri.path ?: uri.toString()
            val lcPath = path.lowercase()
            val isCaproj = lcPath.endsWith(".caproj") ||
                           lcPath.endsWith(".caproj/") ||
                           // Last-resort: check last path segment
                           (uri.lastPathSegment?.lowercase()?.endsWith(".caproj") == true)
            if (isCaproj) {
                // FIX-BUG05: store the FULL URI string (with scheme), not
                // uri.path. For content:// schemes uri.path returns
                // "/document/..." which loses the "content" scheme. Dashboard
                // then calls Uri.parse(s) and passes the result to
                // contentResolver.openInputStream() — that only works when
                // the scheme survives.
                AppState.setPendingImportUri(uri.toString())
            }
        }
    }

    private fun applyBarStyle() {
        val mode = ThemeMode.fromInt(ServiceLocator.settingsRepository.themeMode)
        val isDark = when (mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val nightMask = resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK
                nightMask == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
        val barStyle = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
    }
}
