package com.codebloom.androidstudio.ui.screen.editor.component


import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.Accent
import com.codebloom.androidstudio.ui.theme.BgElevated
import com.codebloom.androidstudio.ui.theme.TextPrimary
import com.codebloom.androidstudio.ui.theme.TextSecond
import com.codebloom.androidstudio.ui.component.AppAlertDialog

@Composable
fun NotificationPermissionDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        title = {
            Text(
                text = "Notification Permission Required",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                text = "Android Studio needs notification permission to show build progress and results.\n\nWithout it, builds cannot run.",
                color = TextSecond,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Grant", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond)
            }
        }
    )
}
