package com.jarvis.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jarvis.app.core.weather.WeatherService
import com.jarvis.app.core.weather.WeatherSummary
import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.delay
import kotlin.math.*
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
    val context = LocalContext.current
    var battery by remember { mutableIntStateOf(0) }
    var network by remember { mutableStateOf("—") }
    var weather by remember { mutableStateOf<WeatherSummary?>(null) }
    var weatherMessage by remember { mutableStateOf("ACTIVER") }
    val scope = rememberCoroutineScope()
    fun refreshWeather() {
        scope.launch {
            weatherMessage = "…"
            weather = WeatherService.current(context)
            weatherMessage = if (weather == null) "INDISPONIBLE" else weather!!.compact
        }
    }
    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) refreshWeather() else weatherMessage = "REFUSÉ"
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                refreshWeather()
            }
            delay(30 * 60 * 1000L)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            battery = if (level >= 0 && scale > 0) (level * 100) / scale else 0
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            network = when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WI-FI"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "MOBILE"
                else -> "OFFLINE"
            }
            delay(15000)
        }
    }

    Surface(color = background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF071522), background, Color(0xFF02060B)))
            ).padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("J.A.R.V.I.S.", color = cyan, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Text(connectionStatus.replace("● ", ""), color = Color(0xFF7895A8), fontSize = 11.sp, letterSpacing = 1.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clock, color = Color(0xFFD8F7FF), fontSize = 20.sp, fontWeight = FontWeight.Light)
                    IconButton(onClick = onSettingsClicked) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = cyan)
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                when (orbState) {
                    VoiceOrbState.IDLE -> "SYSTEM STANDBY"
                    VoiceOrbState.LISTENING -> "LISTENING"
                    VoiceOrbState.THINKING -> "PROCESSING"
                    VoiceOrbState.SPEAKING -> "RESPONDING"
                },
                color = Color(0xFF35DFFF).copy(alpha = 0.85f),
                fontSize = 11.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(330.dp),
                contentAlignment = Alignment.Center
            ) {
                GlowingOrb(state = orbState, onMicClicked = onMicClicked)
                HologramReadout("BATTERIE", if (battery > 0) "$battery%" else "—",
                    Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 10.dp))
                HologramReadout("RÉSEAU", network,
                    Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 10.dp), end = true)
                HologramReadout("MÉTÉO", weather?.compact ?: weatherMessage,
                    Modifier.align(Alignment.BottomStart).padding(start = 2.dp, bottom = 10.dp),
                    subtitle = weather?.description, onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            refreshWeather()
                        } else {
                            locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    })
                HologramReadout("DATE", SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date()).uppercase(),
                    Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 10.dp), end = true)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                when (orbState) {
                    VoiceOrbState.IDLE -> "Touchez la sphère pour parler"
                    VoiceOrbState.LISTENING -> "Je vous écoute…"
                    VoiceOrbState.THINKING -> "Je réfléchis…"
                    VoiceOrbState.SPEAKING -> "Je vous réponds…"
                },
                color = Color(0xFF9AB8C8), fontSize = 14.sp, letterSpacing = 0.5.sp
            )
            Spacer(Modifier.weight(1f))
            if (!latestReply.isNullOrBlank()) {
                Text(
                    latestReply, color = Color(0xFFB9D4E0), fontSize = 13.sp,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text("VOICE INTERFACE  •  JARVIS", color = Color(0xFF466273), fontSize = 9.sp, letterSpacing = 2.sp)
        }
    }
}

private data class Particle(val x: Float, val y: Float, val z: Float)

private val sphereParticles: List<Particle> = run {
    val count = 180
    val goldenAngle = PI * (3.0 - sqrt(5.0))
    List(count) { i ->
        val y = 1.0 - (i.toDouble() / (count - 1)) * 2.0
        val radius = sqrt(1.0 - y * y)
        val theta = goldenAngle * i
        Particle((cos(theta) * radius).toFloat(), y.toFloat(), (sin(theta) * radius).toFloat())
    }
}

@Composable
fun GlowingOrb(state: VoiceOrbState, onMicClicked: () -> Unit) {
    val infinite = rememberInfiniteTransition(label = "particle-sphere")
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing)),
        label = "sphere-rotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.97f, targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            tween(if (state == VoiceOrbState.LISTENING) 550 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sphere-pulse"
    )
    val accent = when (state) {
        VoiceOrbState.IDLE -> Color(0xFF28DFFF)
        VoiceOrbState.LISTENING -> Color(0xFF50F5C2)
        VoiceOrbState.THINKING -> Color(0xFFFFC857)
        VoiceOrbState.SPEAKING -> Color(0xFF68AFFF)
    }

    Box(
        Modifier.size(260.dp).scale(if (state == VoiceOrbState.IDLE) 1f else pulse).clickable(onClick = onMicClicked),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = size.minDimension * 0.43f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0.045f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(cx, cy),
                    radius = radius * 1.35f
                ),
                radius = radius * 1.35f,
                center = androidx.compose.ui.geometry.Offset(cx, cy)
            )
            drawCircle(accent.copy(alpha = 0.22f), radius * 1.10f, androidx.compose.ui.geometry.Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawCircle(accent.copy(alpha = 0.34f), radius * 0.98f, androidx.compose.ui.geometry.Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(0.7.dp.toPx()))

            val cosR = cos(rotation)
            val sinR = sin(rotation)
            sphereParticles.forEachIndexed { index, p ->
                val x = p.x * cosR - p.z * sinR
                val z = p.x * sinR + p.z * cosR
                val tilt = 0.20f
                val y = p.y * cos(tilt) - z * sin(tilt)
                val depth = p.y * sin(tilt) + z * cos(tilt)
                val perspective = 1f / (1.22f - depth * 0.25f)
                val px = cx + x * radius * perspective
                val py = cy + y * radius * perspective
                val front = ((depth + 1f) / 2f).coerceIn(0f, 1f)
                val twinkle = 0.72f + 0.28f * sin(rotation * 2f + index * 0.37f)
                val alpha = (0.18f + front * 0.82f) * twinkle
                val dotRadius = (0.65f + front * 1.45f) * density
                drawCircle(accent.copy(alpha = alpha.coerceIn(0.08f, 1f)), dotRadius, androidx.compose.ui.geometry.Offset(px, py))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "JARVIS",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 7.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when (state) {
                    VoiceOrbState.IDLE -> "ONLINE"
                    VoiceOrbState.LISTENING -> "LISTENING"
                    VoiceOrbState.THINKING -> "THINKING"
                    VoiceOrbState.SPEAKING -> "SPEAKING"
                },
                color = accent.copy(alpha = 0.9f),
                fontSize = 8.sp,
                letterSpacing = 3.sp
            )
        }
    }
}


@Composable
private fun HologramReadout(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    end: Boolean = false,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .widthIn(max = 104.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalAlignment = if (end) Alignment.End else Alignment.Start
    ) {
        Text(label, color = Color(0xFF4F9DB7), fontSize = 8.sp, letterSpacing = 1.6.sp)
        Text(value, color = Color(0xFFD2F7FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = Color(0xFF7895A8), fontSize = 8.sp, maxLines = 1)
        }
    }
}
