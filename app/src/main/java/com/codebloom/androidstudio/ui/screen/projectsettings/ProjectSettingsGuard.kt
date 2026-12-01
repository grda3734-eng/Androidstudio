package com.codebloom.androidstudio.ui.screen.projectsettings


import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codebloom.androidstudio.ui.theme.Accent
import com.codebloom.androidstudio.ui.theme.BgElevated
import com.codebloom.androidstudio.ui.theme.ErrorRed
import com.codebloom.androidstudio.ui.theme.TextPrimary
import com.codebloom.androidstudio.ui.theme.TextSecond
import com.codebloom.androidstudio.ui.component.AppAlertDialog

@Composable
fun ProjectSettingsScreenGuarded(
    projectPath: String,
    onBack: () -> Unit = {},
    onSaved: () -> Unit = {}
) {
    val viewModel: ProjectSettingsViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showDiscardDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = state.isSaving || state.hasChanges || showDiscardDialog) {
        when {
            // FIX-BUG14: when the discard dialog is already visible, Back
            // must dismiss it — not toggle it. Previously `state.hasChanges`
            // was tested BEFORE `showDiscardDialog`, so Back kept
            // re-assigning `showDiscardDialog = true` and the dialog
            // could never be closed with the Back button.
            showDiscardDialog -> showDiscardDialog = false
            state.isSaving -> Toast.makeText(context,
                "Saving in progress — please wait", Toast.LENGTH_SHORT).show()
            state.hasChanges -> showDiscardDialog = true
            else -> onBack()
        }
    }

    Box(Modifier.fillMaxSize()) {
        ProjectSettingsScreen(
            projectPath = projectPath,
            onBack = {
                when {
                    state.isSaving -> Toast.makeText(context,
                        "Saving in progress — please wait", Toast.LENGTH_SHORT).show()
                    state.hasChanges -> showDiscardDialog = true
                    else -> onBack()
                }
            },
            onSaved = onSaved,
            viewModel = viewModel
        )

        AnimatedVisibility(
            visible = state.isSaving,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) { SavingBanner() }
    }

    if (showDiscardDialog) {
        AppAlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Unsaved Changes", color = TextPrimary,
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("You have unsaved changes. Leave anyway?",
                color = TextSecond, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { showDiscardDialog = false; onBack() }) {
                    Text("Discard", color = ErrorRed, fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Editing", color = Accent, fontSize = 15.sp)
                }
            }
        )
    }
}

@Composable
private fun SavingBanner() {
    Surface(
        color = Accent, shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp, color = Color.White)
            Spacer(Modifier.width(10.dp))
            Text("Saving... please don't close the app",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}
