package com.vijay.view

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** First-run onboarding: three cards, skippable, shown over the near-black background. */
@Composable
fun Onboarding(onSkip: () -> Unit) {
    val pages = listOf(
        OnboardPage(
            title = "Camera access",
            body = "Vijay's View needs the camera to show a live viewfinder and save photos. Nothing leaves your phone unless you add a Gemini key."
        ),
        OnboardPage(
            title = "Shots, not settings",
            body = "Pick a look - Birds in Flight, Milky Way, Food - and the app configures the sensor for you. Add modifiers like Tripod or Flash to refine it."
        ),
        OnboardPage(
            title = "Optional AI coach",
            body = "Paste a free Google AI Studio key in Settings to get tailored tips when your hardware can't do a shot. Skip it any time."
        )
    )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "Vijay's View logo",
            modifier = Modifier.size(96.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("Vijay's View", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { index ->
            val page = pages[index]
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(page.title, color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(14.dp))
                Text(page.body, color = MutedText, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(pages.size) { index ->
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (index == pagerState.currentPage) Accent else PanelStroke)
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                if (pagerState.currentPage < pages.lastIndex) {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                } else {
                    onSkip()
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (pagerState.currentPage < pages.lastIndex) "Next" else "Start shooting")
        }

        TextButton(onClick = onSkip) {
            Text("Skip", color = MutedText)
        }
    }
}

private data class OnboardPage(val title: String, val body: String)
