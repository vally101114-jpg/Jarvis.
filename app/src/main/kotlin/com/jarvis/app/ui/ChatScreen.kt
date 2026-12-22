package com.jarvis.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: MessageSender,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class MessageSender { USER, JARVIS, SYSTEM }
enum class VoiceOrbState { IDLE, LISTENING, THINKING, SPEAKING }

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    orbState: VoiceOrbState,
    connectionStatus: String,
    onSendMessage: (String) -> Unit,
    onMicClicked: () -> Unit,
    onSettingsClicked: () -> Unit = {}
) {
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clock = formatter.format(Date())
            delay(1000)
        }
    }

    val background = Color(0xFF050B13)
    val cyan = Color(0xFF35DFFF)
    val latestReply = messages.lastOrNull { it.sender == MessageSender.JARVIS }?.text

    Surface(color = background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF071522), background, Color(0xFF02060B))
                    )
                )
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "J.A.R.V.I.S.",
                        color = cyan,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp
                    )
                    Text(
                        connectionStatus.replace("● ", ""),
                        color = Color(0xFF7895A8),
                        fontSize = 11.sp,
                        letterSpacing = 1.sp
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clock, color = Color(0xFFD8F7FF), fontSize = 20.sp, fontWeight = FontWeight.Light)
                    IconButton(onClick = onSettingsClicked) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = cyan)
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                when (orbState) {
                    VoiceOrbState.IDLE -> "SYSTEM STANDBY"
                    VoiceOrbState.LISTENING -> "LISTENING"
                    VoiceOrbState.THINKING -> "PROCESSING"
                    VoiceOrbState.SPEAKING -> "RESPONDING"
                },
                color = cyan.copy(alpha = 0.8f),
                fontSize = 11.sp,
                letterSpacing = 4.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(28.dp))
            GlowingOrb(state = orbState, onMicClicked = onMicClicked)
            Spacer(modifier = Modifier.height(26.dp))

            Text(
                when (orbState) {
                    VoiceOrbState.IDLE -> "Touchez le réacteur pour parler"
                    VoiceOrbState.LISTENING -> "Je vous écoute…"
                    VoiceOrbState.THINKING -> "Je réfléchis…"
                    VoiceOrbState.SPEAKING -> "Je vous réponds…"
                },
                color = Color(0xFF9AB8C8),
                fontSize = 14.sp,
                letterSpacing = 0.5.sp
            )

            Spacer(modifier = Modifier.weight(1f))

            if (!latestReply.isNullOrBlank()) {
                Text(
                    latestReply,
                    color = Color(0xFFB9D4E0),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                "VOICE INTERFACE  •  JARVIS",
                color = Color(0xFF466273),
                fontSize = 9.sp,
                letterSpacing = 2.sp
            )
        }
    }
}

@Composable
fun GlowingOrb(state: VoiceOrbState, onMicClicked: () -> Unit) {
    val infinite = rememberInfiniteTransition(label = "reactor")
    val pulse by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == VoiceOrbState.LISTENING) 650 else 1800,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)),
        label = "rotation"
    )

    val accent = when (state) {
        VoiceOrbState.IDLE -> Color(0xFF28DFFF)
        VoiceOrbState.LISTENING -> Color(0xFF50F5C2)
        VoiceOrbState.THINKING -> Color(0xFFFFC857)
        VoiceOrbState.SPEAKING -> Color(0xFF68AFFF)
    }

    Box(
        modifier = Modifier
            .size(250.dp)
            .scale(if (state == VoiceOrbState.IDLE) 1f else pulse)
            .clickable(onClick = onMicClicked),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(244.dp)
                .border(1.dp, accent.copy(alpha = 0.22f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(214.dp)
                .border(2.dp, accent.copy(alpha = 0.38f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(184.dp)
                .border(1.dp, accent.copy(alpha = 0.7f), CircleShape)
                .padding(10.dp)
                .border(1.dp, accent.copy(alpha = 0.28f), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(142.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.42f),
                            Color(0xFF0A2638).copy(alpha = 0.96f),
                            Color(0xFF06111D)
                        )
                    )
                )
                .border(2.dp, accent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Talk to JARVIS",
                tint = Color.White,
                modifier = Modifier.size(48.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(250.dp)
                .border(1.dp, accent.copy(alpha = 0.10f), CircleShape)
        )
    }
}
