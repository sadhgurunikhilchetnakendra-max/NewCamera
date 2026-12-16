package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated

/**
 * 3-card minimalist dark onboarding flow featuring Vijay's View aperture-V launcher icon:
 * 1. Permissions & local-first privacy
 * 2. Hardware-adaptive 31 shots, 15 cinema video profiles & pro analyzers
 * 3. Optional Gemini AI Studio key setup with explicit Skip button
 */
@Composable
fun OnboardingFlow(
    hasSavedGeminiKey: Boolean,
    onSaveGeminiKey: (String) -> Unit,
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var apiKeyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .testTag("onboarding_root"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceCard)
                .border(0.75.dp, GlassHairline, RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Aperture-V Launcher Brand Emblem
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(CameraBlack)
                    .border(1.dp, AmberAccent.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "Vijay's View Aperture Icon",
                    modifier = Modifier.size(78.dp)
                )
            }

            // Step indicator dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { idx ->
                    Box(
                        modifier = Modifier
                            .size(width = if (idx == step) 22.dp else 7.dp, height = 7.dp)
                            .clip(CircleShape)
                            .background(if (idx == step) AmberAccent else GlassHairline)
                    )
                }
            }

            when (step) {
                0 -> {
                    OnboardingHeader(
                        badge = "LOCAL-FIRST PRIVACY",
                        title = "True Camera2 Hardware Control",
                        body = "Vijay's View profiles your real Camera2 sensor pipeline on-device. Photos and videos stay in Pictures/VijaysView and Movies/VijaysView using scoped storage — microphone access is requested only when recording video with sound."
                    )
                    OnboardingBullet(Icons.Outlined.Lock, "Zero broad storage permissions or background photo uploads")
                    OnboardingBullet(Icons.Outlined.CameraAlt, "Never fakes or hides real sensor limits — every control is verified")
                }

                1 -> {
                    OnboardingHeader(
                        badge = "PRO PHOTO & CINEMA ENGINE",
                        title = "36 Shots · 17 Video Profiles",
                        body = "Switch effortlessly between Auto, manual Pro controls, 36 photography presets with 8 conflict-aware modifiers, and 17 cinema video profiles including Flat Log & Dolly Zoom with 180° shutter guidance, RGB histogram, focus peaking, and pitch/roll level."
                    )
                    OnboardingBullet(Icons.Outlined.Tune, "Non-destructive RAW DNG & JPEG editing preserves originals")
                    OnboardingBullet(Icons.Outlined.AutoAwesome, "Smart hardware adaptation clamps ISO, shutter, and zoom safely")
                }

                else -> {
                    OnboardingHeader(
                        badge = "OPTIONAL AI SHOT COACH",
                        title = "Bring Your Gemini API Key",
                        body = "Optionally add a Google AI Studio key for Gemini 2.5 Flash coaching when hardware or exposure conflicts arise. Your key is encrypted with Android Keystore AES-256-GCM, and our offline math engine works anytime if you skip."
                    )

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        placeholder = {
                            Text(
                                text = if (hasSavedGeminiKey) "Key already saved — enter new to replace"
                                else "Optional Google AI Studio API key…",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.Key, null, tint = InkSecondary, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showKey) "Hide key" else "Show key",
                                    tint = InkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberAccent,
                            unfocusedBorderColor = GlassHairline,
                            focusedContainerColor = SurfaceElevated,
                            unfocusedContainerColor = SurfaceElevated,
                            focusedTextColor = InkPrimary,
                            unfocusedTextColor = InkPrimary,
                            cursorColor = AmberAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_gemini_key_input")
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Footer Navigation
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step < 2) {
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("onboarding_skip_early")
                    ) {
                        Text("Skip", color = InkMuted)
                    }
                    Button(
                        onClick = { step++ },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberAccent, contentColor = CameraBlack),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("onboarding_next_button")
                    ) {
                        Text("Continue", fontWeight = FontWeight.Medium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onFinish,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.42f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("onboarding_skip_button")
                    ) {
                        Text("Skip", color = InkSecondary)
                    }

                    Button(
                        onClick = {
                            val trimmed = apiKeyInput.trim()
                            if (trimmed.length >= 10) {
                                onSaveGeminiKey(trimmed)
                            }
                            onFinish()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberAccent, contentColor = CameraBlack),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.58f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("onboarding_start_button")
                    ) {
                        Text(
                            text = if (apiKeyInput.trim().length >= 10) "Save & Launch" else "Start Shooting",
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingHeader(
    badge: String,
    title: String,
    body: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(AmberGlow)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = AmberAccent
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium,
            color = InkPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun OnboardingBullet(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .border(0.5.dp, GlassHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AmberAccent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = InkPrimary
        )
    }
}
