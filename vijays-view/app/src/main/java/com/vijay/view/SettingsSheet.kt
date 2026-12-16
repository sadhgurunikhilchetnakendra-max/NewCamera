package com.vijay.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings sheet: the optional Gemini key (stored encrypted, never logged) plus RAW capture.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    hasApiKey: Boolean,
    rawEnabled: Boolean,
    canShootRaw: Boolean,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onToggleRaw: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var keyText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF20B0B0C),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Settings", fontWeight = FontWeight.Medium, fontSize = 18.sp)

            Text(
                "Gemini key (optional)",
                color = Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                "Get a free key at aistudio.google.com. It is stored with EncryptedSharedPreferences and never logged.",
                color = MutedText,
                fontSize = 12.sp
            )

            OutlinedTextField(
                value = keyText,
                onValueChange = { keyText = it },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                placeholder = { Text("Paste your key", color = MutedText) },
                shape = RoundedCornerShape(14.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = GlassPanel,
                    unfocusedContainerColor = GlassPanel,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        onSaveKey(keyText)
                        keyText = ""
                    },
                    enabled = keyText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                    shape = RoundedCornerShape(50)
                ) { Text("Save key") }

                TextButton(onClick = onClearKey, enabled = hasApiKey) {
                    Text("Clear key", color = if (hasApiKey) MutedText else PanelStroke)
                }
            }

            Text(
                if (hasApiKey) "A key is saved." else "No key saved - using the offline coach.",
                color = if (hasApiKey) Accent else MutedText,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Capture RAW / DNG", fontSize = 14.sp)
                    Text(
                        if (canShootRaw) "Saves a .dng next to each JPEG." else "Not supported by this camera.",
                        color = MutedText,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = rawEnabled,
                    onCheckedChange = onToggleRaw,
                    enabled = canShootRaw,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Ink,
                        checkedTrackColor = Accent
                    )
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}
