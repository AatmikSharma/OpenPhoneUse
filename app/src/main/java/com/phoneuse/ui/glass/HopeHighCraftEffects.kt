package com.phoneuse.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

val HopeIceAccent: Color = Color(0xFF38BDF8)

private data class SphereNode(val x: Float, val y: Float, val z: Float, val layer: Int)

private val HOLOGRAM_SPHERE_NODES: List<SphereNode> = buildList {
    val goldenAngle = PI * (3.0 - sqrt(5.0))
    // Outer high-precision Fibonacci particle lattice (130 nodes)
    val outerCount = 130
    for (i in 0 until outerCount) {
        val y = 1f - (i.toFloat() / (outerCount - 1).toFloat()) * 2f
        val r = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = (goldenAngle * i).toFloat()
        add(SphereNode(cos(theta) * r, y, sin(theta) * r, layer = 1))
    }
    // Inner dense luminous core lattice (54 nodes at 0.56 radius)
    val innerCount = 54
    for (i in 0 until innerCount) {
        val y = 1f - (i.toFloat() / (innerCount - 1).toFloat()) * 2f
        val r = sqrt((1f - y * y).coerceAtLeast(0f)) * 0.58f
        val theta = (goldenAngle * i * 1.37).toFloat()
        add(SphereNode(cos(theta) * r, y * 0.58f, sin(theta) * r, layer = 0))
    }
}

/**
 * 1. RECREATED 3D Volumetric Holographic Neural Sphere Orb (Matches reference video 00:00–00:02).
 * Zero jagged polygon outlines, zero crude wire loops:
 *  - True 3D perspective-projected Fibonacci neural particle sphere with z-depth luminescence
 *  - Soft multi-layer volumetric cyan/cobalt atmospheric glow
 *  - Emotion-aware subtle tinting ([moodAccent]) & smooth spring audio reactivity
 */
@Composable
fun HopeVoiceOrb(
    audioLevel: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 188.dp,
    oledMode: Boolean = false,
    moodAccent: Color = HopeIceAccent,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val spin = if (frozen) 0.4f else {
        val tr = rememberInfiniteTransition(label = "neural_orb_spin")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (active) 11_000 else 18_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_rad",
        )
        p
    }

    val pulse = if (frozen) 0.5f else {
        val tr = rememberInfiniteTransition(label = "neural_orb_pulse")
        val b by tr.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse_f",
        )
        b
    }

    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "neural_orb_amp",
    )

    val coreColor = when {
        oledMode || active -> moodAccent
        colors.dark -> Color(0xFF7DD3FC)
        else -> Color(0xFF0284C7)
    }
    val deepColor = when {
        oledMode || active -> Color(0xFF0369A1)
        colors.dark -> Color(0xFF1E3A5F)
        else -> Color(0xFF334155)
    }
    val specularWhite = if (oledMode || colors.dark) Color(0xFFE0F2FE) else Color(0xFF0F172A)

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val maxR = minOf(cx, cy)
        val sphereR = maxR * (0.64f + pulse * 0.025f + smoothLevel * 0.09f)

        // 1. Deep volumetric atmospheric bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreColor.copy(alpha = if (oledMode || active) 0.34f else 0.20f),
                    deepColor.copy(alpha = if (oledMode || active) 0.16f else 0.08f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = maxR * 1.05f,
            ),
            radius = maxR * 1.05f,
            center = Offset(cx, cy),
        )

        // 2. Luminous dense neural core
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    specularWhite.copy(alpha = if (oledMode || active) 0.42f else 0.22f),
                    coreColor.copy(alpha = if (oledMode || active) 0.24f else 0.10f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = sphereR * 0.62f,
            ),
            radius = sphereR * 0.62f,
            center = Offset(cx, cy),
        )

        // 3. 3D perspective-projected neural sphere particle lattice
        val cosY = cos(spin)
        val sinY = sin(spin)
        val tiltX = 0.26f + sin(spin * 0.5f) * 0.10f
        val cosX = cos(tiltX)
        val sinX = sin(tiltX)
        val camDist = 3.1f
        val dotScaleBase = (maxR / 90f).coerceIn(0.45f, 1.55f)

        // Keep light-weight projected front nodes for subtle neighbor filaments (no messy rings!)
        val frontPts = ArrayList<Offset>(32)

        for (i in HOLOGRAM_SPHERE_NODES.indices) {
            val n = HOLOGRAM_SPHERE_NODES[i]
            // Subtle breathing displacement per node based on audio level
            val radialBoost = if (frozen) 1f else {
                1f + smoothLevel * 0.14f * sin(spin * 2f + i * 0.35f)
            }
            val nx = n.x * radialBoost
            val ny = n.y * radialBoost
            val nz = n.z * radialBoost

            // Rotate around Y then X
            val rx = nx * cosY - nz * sinY
            val rz1 = nx * sinY + nz * cosY
            val ry = ny * cosX - rz1 * sinX
            val rz = ny * sinX + rz1 * cosX

            val perspective = camDist / (camDist - rz)
            val px = cx + rx * sphereR * perspective
            val py = cy + ry * sphereR * perspective

            // Depth normalized [0..1] where 1 = closest to viewer
            val depth = ((rz + 1.05f) / 2.1f).coerceIn(0f, 1f)
            val dotAlpha = (0.14f + depth * 0.84f) * (if (n.layer == 0) 0.85f else 1f)
            val dotRadius = (1.15f + depth * 2.15f) * dotScaleBase * (if (n.layer == 0) 0.82f else 1f)

            val ptColor = when {
                depth > 0.78f -> specularWhite.copy(alpha = dotAlpha.coerceIn(0f, 1f))
                depth > 0.42f -> coreColor.copy(alpha = dotAlpha.coerceIn(0f, 1f))
                else -> deepColor.copy(alpha = (dotAlpha * 0.75f).coerceIn(0f, 1f))
            }

            if (depth > 0.72f && n.layer == 1 && frontPts.size < 28) {
                frontPts.add(Offset(px, py))
            }

            // Soft micro-glow for brightest front particles
            if (depth > 0.82f && maxR > 36f) {
                drawCircle(
                    color = coreColor.copy(alpha = 0.22f),
                    radius = dotRadius * 2.3f,
                    center = Offset(px, py),
                )
            }
            drawCircle(
                color = ptColor,
                radius = dotRadius,
                center = Offset(px, py),
            )
        }

        // 4. Delicate short synaptic micro-filaments ONLY between close front nodes (crisp, airy, never ugly)
        if (maxR > 48f && frontPts.size >= 2) {
            val maxLinkDistSq = (sphereR * 0.38f) * (sphereR * 0.38f)
            val linkColor = coreColor.copy(alpha = 0.16f + smoothLevel * 0.14f)
            val linkStroke = 0.85f * dotScaleBase
            for (a in 0 until frontPts.size) {
                val p1 = frontPts[a]
                for (b in a + 1 until frontPts.size) {
                    val p2 = frontPts[b]
                    val dx = p1.x - p2.x
                    val dy = p1.y - p2.y
                    if (dx * dx + dy * dy < maxLinkDistSq) {
                        drawLine(
                            color = linkColor,
                            start = p1,
                            end = p2,
                            strokeWidth = linkStroke,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2. Minimal Status Dot Pill.
 */
@Composable
fun DynamicDotStatusPill(
    label: String,
    searching: Boolean,
    modifier: Modifier = Modifier,
    liveActive: Boolean = false,
    accentOverride: Color? = null,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val pulse = if (frozen) 1f else {
        val tr = rememberInfiniteTransition(label = "status_dot")
        val a by tr.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (searching || liveActive) 900 else 2200),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_alpha",
        )
        a
    }

    val dotColor = accentOverride ?: when {
        liveActive || searching -> HopeIceAccent
        colors.dark -> Color(0xFFE2E8F0)
        else -> Color(0xFF0F172A)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .liquidGlass(cornerRadius = 999.dp)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = pulse)),
        )
        Text(
            text = label,
            fontFamily = PuSans,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 3. VisionOS Segmented Glass Navigation Pill.
 */
@Composable
fun SegmentedGlassNav(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val selectedBg = if (colors.dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .liquidGlass(cornerRadius = 999.dp)
            .padding(4.dp),
    ) {
        items.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (selected) selectedBg else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = title,
                    fontFamily = PuSans,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.text else colors.textSub,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 4. Compact Frosted Utility Card.
 */
@Composable
fun QuietUtilityCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val iconTint = if (active) HopeIceAccent else colors.text2

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .liquidGlass(cornerRadius = 20.dp, strong = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (active) HopeIceAccent.copy(alpha = 0.14f)
                    else if (colors.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f),
                ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontFamily = PuSans,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontFamily = PuMono,
                fontSize = 10.sp,
                color = if (active) HopeIceAccent else colors.textSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 5. VisionOS Floating Glass Dock.
 */
@Composable
fun FloatingGlassDock(
    query: String,
    onQueryChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onOpenLive: () -> Unit,
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit,
    liveRunning: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val plusRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "plus_rot",
    )
    val hasText = query.trim().isNotEmpty()
    val subtlePillBg = if (colors.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .liquidGlass(cornerRadius = 999.dp, elevated = true)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (menuExpanded) HopeIceAccent.copy(alpha = 0.18f) else subtlePillBg)
                .clickable(onClick = onToggleMenu),
        ) {
            Icon(
                imageVector = PuIcons.Plus,
                contentDescription = "Tools",
                tint = if (menuExpanded) HopeIceAccent else colors.text,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(plusRotation),
            )
        }

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Ask HOPE anything…",
                    fontFamily = PuSans,
                    fontSize = 14.sp,
                    color = colors.textSub,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = PuSans,
                    fontSize = 14.sp,
                    color = colors.text,
                ),
                cursorBrush = SolidColor(HopeIceAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (hasText) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (colors.dark) Color.White else Color(0xFF0F172A))
                    .clickable {
                        val trimmed = query.trim()
                        if (trimmed.isNotEmpty()) {
                            onSend(trimmed)
                            onQueryChange("")
                        }
                    },
            ) {
                Icon(
                    imageVector = PuIcons.Send,
                    contentDescription = "Send",
                    tint = if (colors.dark) Color(0xFF05070A) else Color.White,
                    modifier = Modifier.size(17.dp),
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (liveRunning) HopeIceAccent.copy(alpha = 0.22f)
                        else if (colors.dark) Color.White else Color(0xFF0F172A),
                    )
                    .border(
                        width = if (liveRunning) 1.dp else 0.dp,
                        color = if (liveRunning) HopeIceAccent.copy(alpha = 0.55f) else Color.Transparent,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .clickable(onClick = onOpenLive)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = PuIcons.Mic,
                    contentDescription = "Live",
                    tint = if (liveRunning) HopeIceAccent else if (colors.dark) Color(0xFF05070A) else Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (liveRunning) "Live On" else "Live",
                    fontFamily = PuSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (liveRunning) HopeIceAccent else if (colors.dark) Color(0xFF05070A) else Color.White,
                )
            }
        }
    }
}

// ============================================================================
// Clean backwards-compatible wrappers (zero ugly lines or rainbow artifacts)
// ============================================================================

fun Modifier.borderBeam(
    cornerRadius: Dp = 20.dp,
    strokeWidth: Dp = 0.75.dp,
    enabled: Boolean = true,
): Modifier = composed {
    // Clean no-clutter pass-through (liquidGlass already renders crisp top-down specular edge)
    this
}

@Composable
fun FluidPlasmaVoiceRing(
    audioLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
) {
    HopeVoiceOrb(audioLevel = audioLevel, active = audioLevel > 0.12f, modifier = modifier, size = size)
}

@Composable
fun VoiceAuroraGlowCard(
    caption: String,
    modeLabel: String,
    onMicClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 20.dp, elevated = true)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = caption, fontFamily = PuSans, fontSize = 13.sp, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = modeLabel, fontFamily = PuMono, fontSize = 10.sp, color = colors.textSub)
        }
        LiquidMetalActionButton(label = "LIVE", onClick = onMicClick)
    }
}

@Composable
fun LiquidMetalActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .liquidGlass(cornerRadius = 999.dp, strong = true)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text = label, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
    }
}

data class AccordionTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val accent: Color,
)

@Composable
fun HopeModuleAccordion(
    tiles: List<AccordionTile>,
    onSelect: (AccordionTile) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeIdx by remember { mutableIntStateOf(0) }
    val colors = pu
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth().height(84.dp)) {
        tiles.forEachIndexed { idx, tile ->
            val selected = idx == activeIdx
            Box(
                modifier = Modifier
                    .weight(if (selected) 2.2f else 1f)
                    .fillMaxSize()
                    .liquidGlass(cornerRadius = 16.dp, strong = selected)
                    .clickable {
                        activeIdx = idx
                        onSelect(tile)
                    }
                    .padding(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
                    Text(text = tile.title, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1)
                    if (selected) {
                        Text(text = tile.subtitle, fontFamily = PuSans, fontSize = 11.sp, color = colors.textSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun MorphingCreateMenu(
    items: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val colors = pu
    val width by animateDpAsState(targetValue = if (open) 200.dp else 96.dp, label = "morph_w")
    Column(
        modifier = modifier
            .width(width)
            .liquidGlass(cornerRadius = 16.dp, elevated = open)
            .clickable { open = !open }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = if (open) "Close" else "+ Actions", fontFamily = PuSans, fontSize = 12.sp, color = colors.text)
        AnimatedVisibility(visible = open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { (label, action) ->
                    Text(
                        text = label,
                        fontFamily = PuSans,
                        fontSize = 12.sp,
                        color = colors.text2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                open = false
                                action()
                            }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun GooeyMeltStatusPair(leftLabel: String, rightLabel: String, merged: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = pu
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.clickable(onClick = onToggle)) {
        Text(text = "$leftLabel · $rightLabel", fontFamily = PuMono, fontSize = 10.sp, color = colors.textSub)
    }
}

@Composable
fun ElasticPerformanceSlider(leftTitle: String, rightTitle: String, modifier: Modifier = Modifier) {
    val colors = pu
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 14.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text = leftTitle, fontFamily = PuMono, fontSize = 10.sp, color = colors.text)
        Text(text = rightTitle, fontFamily = PuMono, fontSize = 10.sp, color = colors.textSub)
    }
}

@Composable
fun ConfirmSuccessMorphCard(title: String, detail: String, onConfirmed: () -> Unit, modifier: Modifier = Modifier) {
    var done by remember { mutableStateOf(false) }
    val colors = pu
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 18.dp, elevated = true)
            .padding(14.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontFamily = PuSans, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.text)
            Text(text = detail, fontFamily = PuMono, fontSize = 10.sp, color = colors.textSub)
        }
        Spacer(Modifier.width(10.dp))
        LiquidMetalActionButton(
            label = if (done) "DONE" else "CONFIRM",
            onClick = {
                if (!done) {
                    done = true
                    onConfirmed()
                }
            },
        )
    }
}
