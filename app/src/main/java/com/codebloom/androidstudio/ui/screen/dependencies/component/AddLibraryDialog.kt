package com.codebloom.androidstudio.ui.screen.dependencies.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codebloom.androidstudio.ui.theme.*
import com.codebloom.androidstudio.ui.component.AppAlertDialog

/**
 * Maven `groupId:artifactId:version`
 * `onConfirm`
 * - true →
 * - false →
 */
@Composable
fun AddLibraryDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean
) {
    var text by remember { mutableStateOf("") }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Add Library",
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Text(
                    "Enter Maven coordinates:",
                    color = TextSecond,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            "group:artifact:version",
                            color = TextMuted,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = DividerLine,
                        focusedContainerColor = BgDeep,
                        unfocusedContainerColor = BgDeep,
                        cursorColor = Accent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    "Examples:",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))

                listOf(
                    "com.google.code.gson:gson:2.10.1",
                    "com.squareup.okhttp3:okhttp:4.12.0",
                    "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3"
                ).forEach { ex ->
                    Text(
                        "• $ex",
                        color = TextSecond,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.trim().contains(":") && text.count { it == ':' } >= 2
            ) {
                Text(
                    "Add & Download",
                    color = Accent,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecond, fontSize = 14.sp)
            }
        }
    )
}
