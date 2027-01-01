package com.phoneuse.ui.glass

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE v21 — All 10 High-Craft UI Effects from the 48s reference reel,
 * optimized for 120 FPS on Xiaomi Pad 6 with ECO/STILL freeze compliance.
 */

// 1. Border Beam (00:14) — luminous rotating beam around rounded cards & prompt box
fun Modifier.borderBeam(
    cornerRadius: Dp = 20.dp,
    strokeWidth: Dp = 1.75.dp,
    enabled: Boolean = true,
): Modifier = composed {
    val graphics by GraphicsSettings.state.collectAsState()
    if (!enabled || graphics.reducedMotion || graphics.lowPowerMode) return@composed this

    val t = rememberInfiniteTransition(label = "border_beam")
    val angle by t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "beam_deg",
    )

    val beamA: Color = Color(0xFF7DD3FC)
    val beamB: Color = Color(0xFFA78BFA)
    val beamC: Color = Color(0xFFFDE68A)

    this.drawWithContent {
        drawContent()
        val rad = Math.toRadians(angle.toDouble())
        val cx = size.width / 2f + cos(rad).toFloat() * size.width * 0.52f
        val cy = size.height / 2f + sin(rad).toFloat() * size.height * 0.52f
        val brush = Brush.radialGradient(
            colors = listOf(beamC, beamA, beamB.copy(alpha = 0.25f), Color.Transparent),
            center = Offset(cx, cy),
            radius = size.maxDimension * 0.42f,
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
            style = Stroke(width = strokeWidth.toPx()),
        )
    }
}

// 2. Voice Aurora Glow (00:05) — rising iridescent bottom aurora behind voice bar
@Composable
fun VoiceAuroraGlowCard(
    caption: String,
    modeLabel: String = "Agent (auto)",
    onMicClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.reducedMotion || graphics.lowPowerMode

    val phase = if (frozen) 0f else {
        val tr = rememberInfiniteTransition(label = "voice_aurora")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
            label = "aurora_phase",
        )
        p
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .liquidGlass(cornerRadius = 24.dp, elevated = true)
            .borderBeam(cornerRadius = 24.dp),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val shift = sin(phase) * w * 0.08f
            val auroraColors = listOf(
                Color(0xFF38BDF8).copy(alpha = 0.42f),
                Color(0xFFA855F7).copy(alpha = 0.36f),
                Color(0xFFF59E0B).copy(alpha = 0.32f),
                Color.Transparent,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = auroraColors,
                    center = Offset(w * 0.5f + shift, h * 1.05f),
                    radius = w * 0.65f,
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.5f + shift, h * 1.05f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = caption,
                fontFamily = PuSans,
                fontSize = 14.sp,
                color = colors.text,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .liquidGlass(cornerRadius = 12.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = modeLabel,
                        fontFamily = PuMono,
                        fontSize = 10.sp,
                        color = colors.text2,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidMetalActionButton(label = "MIC", onClick = onMicClick)
                    LiquidMetalActionButton(label = "×", onClick = onCloseClick)
                }
            }
        }
    }
}

// 3. Fluid Plasma Voice Ring Orb (00:28) — reactive iridescent plasma ring for Live Mode
@Composable
fun FluidPlasmaVoiceRing(
    audioLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
) {
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.reducedMotion || graphics.lowPowerMode

    val phase = if (frozen) 0.5f else {
        val tr = rememberInfiniteTransition(label = "plasma_ring")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
            label = "plasma_phase",
        )
        p
    }
    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "plasma_amp",
    )

    val ringColors = remember {
        listOf(
            Color(0xFF38BDF8),
            Color(0xFF818CF8),
            Color(0xFFE879F9),
            Color(0xFFFDE68A),
            Color(0xFF38BDF8),
        )
    }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val baseR = this.size.minDimension * 0.36f
        val wobble = 4f + smoothLevel * 14f

        for (layer in 0..2) {
            val path = Path()
            val steps = 64
            val layerPhase = phase * (1f + layer * 0.35f) + layer * 1.1f
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                val r = baseR +
                    sin(theta * 3f + layerPhase) * wobble * 0.55f +
                    cos(theta * 2f - layerPhase * 1.3f) * wobble * 0.45f
                val x = cx + cos(theta) * r
                val y = cy + sin(theta) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(
                path = path,
                brush = Brush.sweepGradient(ringColors, Offset(cx, cy)),
                style = Stroke(width = (3.5f - layer * 0.8f) + smoothLevel * 3f, cap = StrokeCap.Round),
                alpha = 0.92f - layer * 0.22f,
            )
        }
    }
}

// 4. Liquid Metal Action Button (00:22-00:25) — brushed specular metallic ring button
@Composable
fun LiquidMetalActionButton(
    label: String,
    onClick: () -> Unit,
    tilt: DeviceTilt = DeviceTilt.ZERO,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val shift = (tilt.roll.coerceIn(-1f, 1f) + 1f) * 0.5f
    val metalBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFE2E8F0),
            Color(0xFF475569),
            Color(0xFFF8FAFC),
            Color(0xFF334155),
        ),
        start = Offset(shift * 60f, 0f),
        end = Offset(140f - shift * 60f, 120f),
    )

    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (colors.dark) Color(0xFF101319) else Color(0xFFEDF2F7))
            .clickable(onClick = onClick)
            .drawWithContent {
                drawContent()
                drawCircle(
                    brush = metalBrush,
                    radius = size.minDimension / 2f - 1.5f,
                    style = Stroke(width = 2.4f),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = PuMono,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = colors.text,
        )
    }
}

// 5. Image / Module Accordion (00:08-00:11) — smooth spring-expanding vertical panels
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
    var expandedIndex by remember { mutableIntStateOf(0) }
    val colors = pu

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp),
    ) {
        tiles.forEachIndexed { idx, tile ->
            val selected = idx == expandedIndex
            val weightAnim by animateFloatAsState(
                targetValue = if (selected) 2.7f else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "acc_weight_$idx",
            )
            Box(
                modifier = Modifier
                    .weight(weightAnim)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .liquidGlass(cornerRadius = 18.dp, strong = selected, tint = tile.accent.copy(alpha = if (selected) 0.24f else 0.12f))
                    .clickable {
                        if (selected) onSelect(tile) else expandedIndex = idx
                    }
                    .padding(12.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = tile.title,
                        fontFamily = PuMono,
                        fontSize = if (selected) 11.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text,
                        maxLines = 1,
                    )
                    if (selected) {
                        Text(
                            text = tile.subtitle,
                            fontFamily = PuSans,
                            fontSize = 11.sp,
                            color = colors.text2,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}

// 6. Morphing Create Menu (00:17-00:20)
@Composable
fun MorphingCreateMenu(
    items: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val colors = pu
    val widthDp by animateDpAsState(
        targetValue = if (open) 210.dp else 110.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "create_menu_w",
    )

    Column(
        modifier = modifier
            .width(widthDp)
            .liquidGlass(cornerRadius = 18.dp, elevated = open)
            .clickable { open = !open }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = if (open) "× QUICK FORGE" else "+ CREATE",
            fontFamily = PuMono,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
        )
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { (label, action) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (colors.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f))
                            .clickable {
                                open = false
                                action()
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(text = label, fontFamily = PuSans, fontSize = 12.sp, color = colors.text)
                    }
                }
            }
        }
    }
}

// 7. Dynamic Status Dot-Matrix Loader (00:37-00:40: "Working..." vs "Searching...")
@Composable
fun DynamicDotStatusPill(
    label: String,
    searching: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.reducedMotion || graphics.lowPowerMode

    val phase = if (frozen) 0f else {
        val tr = rememberInfiniteTransition(label = "dot_status")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
            label = "dot_phase",
        )
        p
    }
    val dotColor: Color = if (colors.dark) Color.White.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.75f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .liquidGlass(cornerRadius = 20.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * 0.42f
            for (i in 0 until 14) {
                val a = (i / 14f) * (2f * PI.toFloat()) + phase
                if (searching) {
                    val lat = ((i % 4) - 1.5f) * 0.45f
                    val px = cx + cos(a) * r * cos(lat)
                    val py = cy + sin(lat) * r
                    drawCircle(color = dotColor, radius = 1.6f, center = Offset(px, py))
                } else {
                    val orbit = r * (0.45f + 0.55f * ((i % 3) / 2f))
                    val px = cx + cos(a * (1f + (i % 2) * 0.4f)) * orbit
                    val py = cy + sin(a) * orbit
                    drawCircle(color = dotColor, radius = 1.5f, center = Offset(px, py))
                }
            }
        }
        Text(text = label, fontFamily = PuMono, fontSize = 11.sp, color = colors.text)
    }
}

// 8. Gooey Melt Dual-Pill (00:00-00:02) — smooth merging bridge between two status chips
@Composable
fun GooeyMeltStatusPair(
    leftLabel: String,
    rightLabel: String,
    merged: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    val gap by animateDpAsState(
        targetValue = if (merged) 0.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "gooey_gap",
    )
    val bridgeColor: Color = if (colors.dark) Color(0xFF38BDF8).copy(alpha = 0.35f) else Color(0xFF0284C7).copy(alpha = 0.22f)

    Box(modifier = modifier.clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
        if (merged) {
            Canvas(modifier = Modifier.width(64.dp).height(26.dp)) {
                drawLine(
                    color = bridgeColor,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 14f,
                    cap = StrokeCap.Round,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.liquidGlass(cornerRadius = 14.dp, strong = merged).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(text = leftLabel, fontFamily = PuMono, fontSize = 10.sp, color = colors.text)
            }
            Box(modifier = Modifier.liquidGlass(cornerRadius = 14.dp, strong = merged).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(text = rightLabel, fontFamily = PuMono, fontSize = 10.sp, color = colors.text)
            }
        }
    }
}

// 9. Elastic Compare Slider (00:31-00:34) — bends elastically while dragging
@Composable
fun ElasticPerformanceSlider(
    leftTitle: String,
    rightTitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    var fraction by remember { mutableFloatStateOf(0.55f) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    val bend by animateFloatAsState(
        targetValue = dragVelocity.coerceIn(-24f, 24f),
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "elastic_bend",
    )
    val lineColor: Color = if (colors.dark) Color.White.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.75f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .liquidGlass(cornerRadius = 16.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { dragVelocity = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragVelocity = dragAmount
                        fraction = (fraction + dragAmount / size.width.coerceAtLeast(1)).coerceIn(0.15f, 0.85f)
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val splitX = size.width * fraction
            drawRect(
                color = Color(0xFF38BDF8).copy(alpha = 0.14f),
                topLeft = Offset.Zero,
                size = Size(splitX, size.height),
            )
            val curve = Path().apply {
                moveTo(splitX, 0f)
                quadraticTo(splitX + bend, size.height / 2f, splitX, size.height)
            }
            drawPath(path = curve, color = lineColor, style = Stroke(width = 2.5f))
            drawCircle(color = lineColor, radius = 9f, center = Offset(splitX + bend * 0.5f, size.height / 2f))
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = leftTitle, fontFamily = PuMono, fontSize = 10.sp, color = colors.text)
            Text(text = rightTitle, fontFamily = PuMono, fontSize = 10.sp, color = colors.text2)
        }
    }
}

// 10. Confirm -> Success Morph Card (00:42-00:45)
@Composable
fun ConfirmSuccessMorphCard(
    title: String,
    detail: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    var confirmed by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 22.dp, elevated = true)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedContent(targetState = confirmed, label = "confirm_morph") { done ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (done) Color(0xFF22C55E) else Color(0xFF38BDF8).copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (done) "✓" else "●",
                        fontFamily = PuMono,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                Text(
                    text = if (done) "CONFIRMED · $title" else title,
                    fontFamily = PuSans,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                )
                Text(text = detail, fontFamily = PuMono, fontSize = 11.sp, color = colors.text2)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (confirmed) Color(0xFF22C55E).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f))
                .clickable {
                    if (!confirmed) {
                        confirmed = true
                        onConfirmed()
                    }
                }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (confirmed) "DONE" else "CONFIRM",
                fontFamily = PuMono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text,
            )
        }
    }
}
