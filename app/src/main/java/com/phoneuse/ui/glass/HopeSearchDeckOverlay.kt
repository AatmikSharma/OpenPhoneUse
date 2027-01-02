package com.phoneuse.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.HopePersonalityEngine
import com.phoneuse.agent.HopeWebIntelTurboEngine
import com.phoneuse.live.HopeLiveBridge
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * HOPE v24 Live-Mode-Only "Search Deck" Spatial Multi-Window Canvas.
 * Matches the pure-black multi-panel holographic research canvas from the reference video:
 *  - Pure #000000 pitch-black backdrop
 *  - Multi-side spatial windows (Left Brief & Big Stat | Center Featured Photo | Right Gallery & Advice)
 *  - Zero-wait progressive streaming: panels open & narration starts immediately while real images load in background
 *  - Strictly gated to Live Mode when opened standalone
 */
@Composable
fun HopeSearchDeckOverlay(
    liveActive: Boolean,
    onActivateLive: () -> Unit,
    onSwitchToOrb: () -> Unit,
    onReadScreenNow: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dossier by HopeSearchDeckEngine.dossier.collectAsState()
    val loading by HopeSearchDeckEngine.loading.collectAsState()
    val narration by HopeSearchDeckEngine.narrationLine.collectAsState()
    val bitmaps by HopeSearchDeckEngine.bitmaps.collectAsState()
    val selectedImgIdx by HopeSearchDeckEngine.selectedImageIdx.collectAsState()
    val mood by HopePersonalityEngine.mood.collectAsState()
    val liveLevel by HopeLiveBridge.audioLevel.collectAsState()
    val speaking by HopeLiveBridge.speaking.collectAsState()

    var queryInput by remember { mutableStateOf("") }
    var clockText by remember { mutableStateOf(HopePersonalityEngine.formatCompactClock()) }

    LaunchedEffect(Unit) {
        HopeSearchDeckEngine.ensureTts(context)
        while (true) {
            clockText = HopePersonalityEngine.formatCompactClock()
            delay(15_000L)
        }
    }

    val accent = Color(mood.accentHex)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF000000)),
    ) {
        if (!liveActive) {
            // Strictly Live-Mode-Only Gate
            SearchDeckLiveOnlyGate(
                onActivateLive = onActivateLive,
                onClose = onClose,
            )
            return@Box
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            val isLandscapeTablet = maxWidth >= 700.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Sleek OLED Top Bar (Search Deck badge · Live Clock · Mood · Orb toggle · Close)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DeckPill(
                            text = "SEARCH DECK · LIVE",
                            dotColor = accent,
                            borderColor = accent.copy(alpha = 0.45f),
                        )
                        DeckPill(
                            text = clockText,
                            dotColor = null,
                            borderColor = Color.White.copy(alpha = 0.12f),
                        )
                        if (isLandscapeTablet) {
                            DeckPill(
                                text = mood.badgeText,
                                dotColor = accent,
                                borderColor = accent.copy(alpha = 0.35f),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Instant Read Screen shortcut
                        DeckActionChip(
                            icon = PuIcons.Screen,
                            label = "Read Screen",
                            accent = accent,
                            onClick = onReadScreenNow,
                        )
                        // Switch back to Orb view while keeping Live active
                        DeckActionChip(
                            icon = PuIcons.Spark,
                            label = "Orb",
                            accent = Color(0xFF94A3B8),
                            onClick = onSwitchToOrb,
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                .clickable(onClick = onClose),
                        ) {
                            Icon(
                                imageVector = PuIcons.Close,
                                contentDescription = "Close Search Deck",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                // 2. Main Spatial Canvas Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    val activeDossier = dossier
                    if (activeDossier == null) {
                        // Idle pure-black void with 3D Neural Orb (exact Video 00:00-00:02 look!)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            HopeVoiceOrb(
                                audioLevel = maxOf(liveLevel, if (speaking) 0.5f else 0.16f),
                                active = true,
                                size = if (isLandscapeTablet) 236.dp else 196.dp,
                                oledMode = true,
                                moodAccent = accent,
                            )
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "Ask anything — windows bloom live",
                                fontFamily = PuSans,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFF1F5F9),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Photos, facts & live updates stream in background while HOPE talks",
                                fontFamily = PuSans,
                                fontSize = 12.sp,
                                color = Color(0xFF94A3B8),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(
                                    "Bruce Wayne",
                                    "Today's date & time",
                                    "Latest AI news",
                                    "Quantum computing",
                                ).forEach { sample ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White.copy(alpha = 0.06f))
                                            .border(0.6.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(999.dp))
                                            .clickable {
                                                HopeSearchDeckEngine.triggerLiveSearch(context, sample, speakLocally = true)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = sample,
                                            fontFamily = PuSans,
                                            fontSize = 12.sp,
                                            color = Color(0xFFE2E8F0),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Spatial Multi-Window Research Layout (Video 00:07-00:45)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = true,
                            enter = fadeIn() + scaleIn(
                                initialScale = 0.96f,
                                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                            ),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (isLandscapeTablet) {
                                // Wide 3-Column Spatial Canvas (Left Brief + Stat | Center Photo Window | Right Gallery & Advisor)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    LeftBriefingPanel(
                                        dossier = activeDossier,
                                        loading = loading,
                                        accent = accent,
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .fillMaxHeight(),
                                    )
                                    CenterVisualPanel(
                                        dossier = activeDossier,
                                        bitmaps = bitmaps,
                                        selectedIdx = selectedImgIdx,
                                        loading = loading,
                                        accent = accent,
                                        onSelectIdx = { HopeSearchDeckEngine.selectImage(it) },
                                        modifier = Modifier
                                            .weight(1.25f)
                                            .fillMaxHeight(),
                                    )
                                    RightGalleryAndAdvisorPanel(
                                        dossier = activeDossier,
                                        bitmaps = bitmaps,
                                        selectedIdx = selectedImgIdx,
                                        accent = accent,
                                        onSelectIdx = { HopeSearchDeckEngine.selectImage(it) },
                                        onFollowTopic = { nextTopic ->
                                            HopeSearchDeckEngine.triggerLiveSearch(context, nextTopic, speakLocally = true)
                                        },
                                        modifier = Modifier
                                            .weight(1.0f)
                                            .fillMaxHeight(),
                                    )
                                }
                            } else {
                                // Portrait 2-Tier Spatial Stack
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    CenterVisualPanel(
                                        dossier = activeDossier,
                                        bitmaps = bitmaps,
                                        selectedIdx = selectedImgIdx,
                                        loading = loading,
                                        accent = accent,
                                        onSelectIdx = { HopeSearchDeckEngine.selectImage(it) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(250.dp),
                                    )
                                    LeftBriefingPanel(
                                        dossier = activeDossier,
                                        loading = loading,
                                        accent = accent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(310.dp),
                                    )
                                    RightGalleryAndAdvisorPanel(
                                        dossier = activeDossier,
                                        bitmaps = bitmaps,
                                        selectedIdx = selectedImgIdx,
                                        accent = accent,
                                        onSelectIdx = { HopeSearchDeckEngine.selectImage(it) },
                                        onFollowTopic = { nextTopic ->
                                            HopeSearchDeckEngine.triggerLiveSearch(context, nextTopic, speakLocally = true)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(340.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Bottom Narration + Instant Query Dock
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0A0E16).copy(alpha = 0.94f))
                        .border(0.75.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    HopeVoiceOrb(
                        audioLevel = maxOf(liveLevel, if (loading || speaking) 0.52f else 0.14f),
                        active = true,
                        size = 38.dp,
                        oledMode = true,
                        moodAccent = accent,
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = narration,
                            fontFamily = PuMono,
                            fontSize = 10.sp,
                            color = accent.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (queryInput.isEmpty()) {
                                Text(
                                    text = "Ask HOPE anything in Live Search Deck…",
                                    fontFamily = PuSans,
                                    fontSize = 13.sp,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                value = queryInput,
                                onValueChange = { queryInput = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = PuSans,
                                    fontSize = 13.sp,
                                    color = Color.White,
                                ),
                                cursorBrush = SolidColor(accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    if (dossier != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { HopeSearchDeckEngine.clearDeck() },
                        ) {
                            Icon(
                                imageVector = PuIcons.Trash,
                                contentDescription = "Clear Deck",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .clickable {
                                val q = queryInput.trim()
                                if (q.isNotEmpty()) {
                                    queryInput = ""
                                    HopeSearchDeckEngine.triggerLiveSearch(context, q, speakLocally = true)
                                }
                            },
                    ) {
                        Icon(
                            imageVector = PuIcons.Send,
                            contentDescription = "Search",
                            tint = Color(0xFF000000),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchDeckLiveOnlyGate(
    onActivateLive: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(onClick = onClose),
        ) {
            Icon(
                imageVector = PuIcons.Close,
                contentDescription = "Close",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 460.dp),
        ) {
            HopeVoiceOrb(
                audioLevel = 0.18f,
                active = true,
                size = 188.dp,
                oledMode = true,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = "SEARCH DECK",
                fontFamily = PuMono,
                fontSize = 11.sp,
                color = HopeIceAccent,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Live Mode Exclusive Spatial Canvas",
                fontFamily = PuSans,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Search Deck opens real-time visual & intel windows automatically while HOPE talks with you in Live Mode.",
                fontFamily = PuSans,
                fontSize = 13.sp,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(HopeIceAccent)
                    .clickable(onClick = onActivateLive)
                    .padding(horizontal = 28.dp, vertical = 13.dp),
            ) {
                Text(
                    text = "Start Live & Open Search Deck",
                    fontFamily = PuSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF000000),
                )
            }
        }
    }
}

@Composable
private fun LeftBriefingPanel(
    dossier: HopeWebIntelTurboEngine.RichSearchDossier,
    loading: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    SpatialWindowCard(
        windowTitle = "INTEL BRIEFING",
        statusTag = if (loading) "STREAMING" else "${dossier.elapsedMs}ms",
        accent = accent,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.verticalScroll(rememberScrollState()),
        ) {
            // Bold stat callout matching the video's "1939" hero callout!
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.08f))
                    .border(0.6.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dossier.heroStatLabel,
                        fontFamily = PuMono,
                        fontSize = 9.sp,
                        color = accent,
                    )
                    Text(
                        text = dossier.heroStat,
                        fontFamily = PuMono,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                Text(
                    text = dossier.sources.take(2).joinToString(" · "),
                    fontFamily = PuMono,
                    fontSize = 9.sp,
                    color = Color(0xFF94A3B8),
                    maxLines = 1,
                )
            }

            Text(
                text = dossier.title,
                fontFamily = PuSans,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            if (dossier.subtitle.isNotBlank()) {
                Text(
                    text = dossier.subtitle,
                    fontFamily = PuSans,
                    fontSize = 11.sp,
                    color = accent.copy(alpha = 0.85f),
                )
            }
            Text(
                text = dossier.summary,
                fontFamily = PuSans,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Color(0xFFCBD5E1),
            )

            if (dossier.keyFacts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "VERIFIED POINTS",
                        fontFamily = PuMono,
                        fontSize = 9.sp,
                        color = Color(0xFF94A3B8),
                    )
                    dossier.keyFacts.take(5).forEach { fact ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Text(
                                text = fact,
                                fontFamily = PuSans,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterVisualPanel(
    dossier: HopeWebIntelTurboEngine.RichSearchDossier,
    bitmaps: Map<String, androidx.compose.ui.graphics.ImageBitmap>,
    selectedIdx: Int,
    loading: Boolean,
    accent: Color,
    onSelectIdx: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val images = dossier.images
    val safeIdx = if (images.isEmpty()) 0 else selectedIdx.coerceIn(0, images.lastIndex)
    val currentCard = images.getOrNull(safeIdx)
    val currentBmp = currentCard?.let { bitmaps[it.imageUrl] }

    SpatialWindowCard(
        windowTitle = currentCard?.title?.uppercase(Locale.ROOT)?.take(28) ?: "VISUAL DISPLAY",
        statusTag = if (images.isNotEmpty()) "${safeIdx + 1}/${images.size}" else if (loading) "FETCHING" else "LIVE",
        accent = accent,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF060A12)),
        ) {
            if (currentBmp != null) {
                Image(
                    bitmap = currentBmp,
                    contentDescription = currentCard?.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // Soft bottom scrim for crisp caption readability
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                            ),
                        )
                        .padding(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = currentCard?.title.orEmpty(),
                            fontFamily = PuSans,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = currentCard?.caption?.ifBlank { currentCard.source }.orEmpty(),
                            fontFamily = PuMono,
                            fontSize = 10.sp,
                            color = Color(0xFFCBD5E1),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                // Zero-blocking background image placeholder — shows sleek 3D orb while image downloads
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(20.dp),
                ) {
                    HopeVoiceOrb(
                        audioLevel = if (loading) 0.45f else 0.2f,
                        active = true,
                        size = 112.dp,
                        oledMode = true,
                        moodAccent = accent,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (currentCard != null) "Rendering visual frame in background…" else "Live knowledge canvas active",
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (images.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                ) {
                    images.indices.forEach { i ->
                        Box(
                            modifier = Modifier
                                .size(if (i == safeIdx) 20.dp else 8.dp, 8.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (i == safeIdx) accent else Color.White.copy(alpha = 0.35f))
                                .clickable { onSelectIdx(i) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RightGalleryAndAdvisorPanel(
    dossier: HopeWebIntelTurboEngine.RichSearchDossier,
    bitmaps: Map<String, androidx.compose.ui.graphics.ImageBitmap>,
    selectedIdx: Int,
    accent: Color,
    onSelectIdx: (Int) -> Unit,
    onFollowTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier,
    ) {
        // Upper Right Window: Secondary Visual Strip + Live Headlines
        SpatialWindowCard(
            windowTitle = "MEDIA & LIVE UPDATES",
            statusTag = "${dossier.images.size} IMG · ${dossier.news.size} NEWS",
            accent = accent,
            modifier = Modifier.weight(1.1f),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                if (dossier.images.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        dossier.images.forEachIndexed { idx, card ->
                            val bmp = bitmaps[card.imageUrl]
                            Box(
                                modifier = Modifier
                                    .size(width = 104.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF0A101C))
                                    .border(
                                        width = if (idx == selectedIdx) 1.2.dp else 0.6.dp,
                                        color = if (idx == selectedIdx) accent else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectIdx(idx) },
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = card.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = "IMG ${idx + 1}",
                                        fontFamily = PuMono,
                                        fontSize = 9.sp,
                                        color = Color(0xFF64748B),
                                        modifier = Modifier.align(Alignment.Center),
                                    )
                                }
                            }
                        }
                    }
                }

                if (dossier.news.isNotEmpty()) {
                    dossier.news.take(3).forEach { n ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .padding(10.dp),
                        ) {
                            Text(
                                text = n.title,
                                fontFamily = PuSans,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFF1F5F9),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOf(n.source, n.pubDate).filter { it.isNotBlank() }.joinToString(" · "),
                                fontFamily = PuMono,
                                fontSize = 9.sp,
                                color = accent.copy(alpha = 0.8f),
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (dossier.relatedTopics.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        dossier.relatedTopics.forEach { rel ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent.copy(alpha = 0.1f))
                                    .border(0.6.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                    .clickable { onFollowTopic(rel) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = rel,
                                    fontFamily = PuSans,
                                    fontSize = 11.sp,
                                    color = Color(0xFFE0F2FE),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Lower Right Window: HOPE's Proactive Advisor Panel
        SpatialWindowCard(
            windowTitle = "HOPE ADVISOR",
            statusTag = HopePersonalityEngine.mood.collectAsState().value.badgeText,
            accent = accent,
            modifier = Modifier.weight(0.55f),
        ) {
            Text(
                text = dossier.advisorTake.ifBlank {
                    "Ask me to compare, summarize, or act on this — zero nakhre, instant execution."
                },
                fontFamily = PuSans,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Color(0xFFE2E8F0),
            )
        }
    }
}

@Composable
private fun SpatialWindowCard(
    windowTitle: String,
    statusTag: String,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF070A10).copy(alpha = 0.94f))
            .border(0.75.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = windowTitle,
                    fontFamily = PuMono,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE2E8F0),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = statusTag,
                fontFamily = PuMono,
                fontSize = 9.sp,
                color = accent.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun DeckPill(
    text: String,
    dotColor: Color?,
    borderColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF0A0E16))
            .border(0.65.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = text,
            fontFamily = PuMono,
            fontSize = 10.sp,
            color = Color(0xFFE2E8F0),
            maxLines = 1,
        )
    }
}

@Composable
private fun DeckActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(0.65.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            fontFamily = PuSans,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
        )
    }
}
