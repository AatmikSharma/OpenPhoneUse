package com.phoneuse.ui.glass

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.HopePersonalityEngine
import com.phoneuse.live.HopeLiveBridge
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import kotlinx.coroutines.delay

/**
 * HOPE v24 Fullscreen Pure-Black In-App Live Mode Stage + Embedded Live Search Deck.
 * - Recreated 3D volumetric holographic neural sphere matching the reference video.
 * - Built-in "Search Deck" live toggle (exclusively active in Live Mode).
 * - Displays HOPE's live reactive emotion state & exact live clock.
 * - 1-tap "Read Screen" quick command + zero-blur, zero-kick in-app operation.
 */
@Composable
fun HopeLiveHumanoidStage(
    audioLevel: Float,
    statusText: String,
    onStartLiveSession: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialShowSearchDeck: Boolean = false,
    onReadScreenCommand: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val liveRunning by HopeLiveBridge.running.collectAsState()
    val bridgeLevel by HopeLiveBridge.audioLevel.collectAsState()
    val bridgeStatus by HopeLiveBridge.status.collectAsState()
    val speaking by HopeLiveBridge.speaking.collectAsState()
    val micMuted by HopeLiveBridge.micMuted.collectAsState()
    val lastError by HopeLiveBridge.lastError.collectAsState()
    val mood by HopePersonalityEngine.mood.collectAsState()

    var hasMicPerm by remember { mutableStateOf(HopeLiveBridge.hasRecordAudioPermission(context)) }
    var showSearchDeck by remember { mutableStateOf(initialShowSearchDeck) }
    var clockText by remember { mutableStateOf(HopePersonalityEngine.formatCompactClock()) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPerm = granted
        if (granted) {
            HopeLiveBridge.clearError()
            HopeLiveBridge.startLiveSafely(context = context, inAppOnly = true)
        } else {
            HopeLiveBridge.reportError("Microphone permission denied. Tap Start to retry.")
        }
    }

    LaunchedEffect(Unit) {
        HopePersonalityEngine.activateRuntimeMode()
        hasMicPerm = HopeLiveBridge.hasRecordAudioPermission(context)
        if (hasMicPerm && !liveRunning) {
            HopeLiveBridge.startLiveSafely(context = context, inAppOnly = true)
        }
        while (true) {
            clockText = HopePersonalityEngine.formatCompactClock()
            delay(15_000L)
        }
    }

    val accent = Color(mood.accentHex)

    if (showSearchDeck) {
        HopeSearchDeckOverlay(
            liveActive = liveRunning || hasMicPerm,
            onActivateLive = {
                if (!hasMicPerm) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    HopeLiveBridge.startLiveSafely(context = context, inAppOnly = true)
                }
            },
            onSwitchToOrb = { showSearchDeck = false },
            onReadScreenNow = {
                showSearchDeck = false
                if (onReadScreenCommand != null) {
                    onReadScreenCommand()
                } else {
                    HopeLiveBridge.setInAppOnly(false)
                    onStartLiveSession()
                }
            },
            onClose = {
                HopeSearchDeckEngine.stopNarration()
                HopeLiveBridge.stopLiveSafely(context)
                onDismiss()
            },
            modifier = modifier,
        )
        return
    }

    val effectiveLevel = if (liveRunning) {
        maxOf(bridgeLevel, if (speaking) 0.52f else 0.16f)
    } else {
        audioLevel.coerceIn(0f, 0.22f)
    }

    val displayStatus = when {
        !lastError.isNullOrBlank() -> lastError!!
        liveRunning && speaking -> "HOPE is speaking"
        liveRunning && micMuted -> "Microphone muted"
        liveRunning -> bridgeStatus.ifBlank { "Listening…" }
        !hasMicPerm -> "Microphone access needed"
        else -> statusText.ifBlank { "Tap Start to begin Live" }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF000000)),
    ) {
        // Minimal OLED Top Bar with Orb | Search Deck switcher + Emotion & Clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(0.6.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (liveRunning) accent else Color(0xFF64748B)),
                    )
                    Text(
                        text = if (liveRunning) "LIVE · ${mood.badgeText}" else "LIVE · STANDBY",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFE2E8F0),
                    )
                }

                // Live-Only Search Deck Toggle Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(0.7.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .clickable { showSearchDeck = true }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = PuIcons.Search,
                        contentDescription = "Search Deck",
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Search Deck",
                        fontFamily = PuSans,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = clockText,
                    fontFamily = PuMono,
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable {
                            HopeSearchDeckEngine.stopNarration()
                            HopeLiveBridge.stopLiveSafely(context)
                            onDismiss()
                        },
                ) {
                    Icon(
                        imageVector = PuIcons.Close,
                        contentDescription = "Close Live",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Centerpiece Recreated 3D Volumetric Holographic Neural Sphere
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp),
        ) {
            HopeVoiceOrb(
                audioLevel = effectiveLevel,
                active = liveRunning,
                size = 256.dp,
                oledMode = true,
                moodAccent = accent,
                modifier = Modifier.clickable {
                    if (!hasMicPerm) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (!liveRunning) {
                        HopeLiveBridge.startLiveSafely(context = context, inAppOnly = true)
                    } else {
                        HopeLiveBridge.toggleMic()
                    }
                },
            )

            Spacer(Modifier.height(24.dp))

            Text(
                text = displayStatus,
                fontFamily = PuSans,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFF8FAFC),
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = if (liveRunning) "Zero nakhre · Zero blur · Tap Search Deck for live visual panels" else "Full-duplex voice with Gemini Live",
                fontFamily = PuSans,
                fontSize = 12.sp,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
            )

            AnimatedVisibility(
                visible = !lastError.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Text(
                    text = "Tip: verify your Gemini API key in Settings if session ends immediately.",
                    fontFamily = PuMono,
                    fontSize = 10.sp,
                    color = Color(0xFF7DD3FC),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        // Minimal Bottom OLED Glass Control Pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp, start = 20.dp, end = 20.dp)
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF0A0D14).copy(alpha = 0.90f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // Mic Mute / Unmute
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (micMuted) Color(0xFFEF4444).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                    .clickable {
                        if (!hasMicPerm) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            HopeLiveBridge.toggleMic()
                        }
                    },
            ) {
                Icon(
                    imageVector = if (micMuted) PuIcons.MicOff else PuIcons.Mic,
                    contentDescription = "Mute",
                    tint = if (micMuted) Color(0xFFFCA5A5) else Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }

            // Primary Start / End Live Action
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (liveRunning) Color(0xFFEF4444).copy(alpha = 0.22f)
                        else accent.copy(alpha = 0.22f),
                    )
                    .border(
                        width = 0.8.dp,
                        color = if (liveRunning) Color(0xFFF87171).copy(alpha = 0.5f) else accent.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .clickable {
                        if (liveRunning) {
                            HopeLiveBridge.stopLiveSafely(context)
                        } else if (!hasMicPerm) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            HopeLiveBridge.startLiveSafely(context = context, inAppOnly = true)
                        }
                    }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (liveRunning) "End Live" else "Start Live",
                    fontFamily = PuSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (liveRunning) Color(0xFFFECACA) else Color(0xFFE0F2FE),
                )
            }

            // Open Search Deck directly
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .clickable { showSearchDeck = true },
            ) {
                Icon(
                    imageVector = PuIcons.Search,
                    contentDescription = "Open Search Deck",
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }

            // Opt-in Float / Live Overlay Control
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable {
                        HopeLiveBridge.setInAppOnly(false)
                        onStartLiveSession()
                    },
            ) {
                Icon(
                    imageVector = PuIcons.Expand,
                    contentDescription = "Float Overlay",
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
