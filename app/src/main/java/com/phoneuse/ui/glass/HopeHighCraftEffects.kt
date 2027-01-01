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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

val HopeIceAccent: Color = Color(0xFF38BDF8)

/**
 * 1. Unboxed Monochrome / Ice-Blue Breathing Voice Orb (120 FPS Canvas).
 * Matches Video 1 & Video 3 visual restraint: zero rainbow overload, zero card frame.
 */
@Composable
fun HopeVoiceOrb(
    audioLevel: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 188.dp,
    oledMode: Boolean = false,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val phase = if (frozen) 0f else {
        val tr = rememberInfiniteTransition(label = "hope_orb")
        val p by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (active) 4800 else 9200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orb_phase",
        )
        p
    }

    val breathe = if (frozen) 0.5f else {
        val tr = rememberInfiniteTransition(label = "hope_orb_breathe")
        val b by tr.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "breathe",
        )
        b
    }

    val smoothLevel by animateFloatAsState(
        targetValue = audioLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "orb_amp",
    )

    val primaryColor = when {
        oledMode || active -> HopeIceAccent
        colors.dark -> Color(0xFFE2E8F0)
        else -> Color(0xFF1E293B)
    }
    val secondaryColor = when {
        oledMode || active -> Color(0xFF2B75A6)
        colors.dark -> Color(0xFF94A3B8)
        else -> Color(0xFF64748B)
    }
    val coreHighlight = when {
        oledMode || active -> Color(0xFFBAE6FD)
        colors.dark -> Color.White
        else -> Color(0xFF0F172A)
    }

    val ringPath = remember { Path() }
    val innerPath = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val baseR = minOf(cx, cy) * (0.56f + breathe * 0.03f + smoothLevel * 0.08f)

        // Outer optical aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (oledMode || active) 0.24f else 0.11f),
                    secondaryColor.copy(alpha = if (oledMode || active) 0.08f else 0.03f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = baseR * 1.75f,
            ),
            radius = baseR * 1.75f,
            center = Offset(cx, cy),
        )

        // Fine precision orbital halo
        drawCircle(
            color = secondaryColor.copy(alpha = if (oledMode || active) 0.24f else 0.14f),
            radius = baseR * 1.24f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx()),
        )

        // Primary fluid harmonic contour
        ringPath.reset()
        val steps = 72
        val wobble = if (frozen) 0f else (2.5f + smoothLevel * 18f)
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * (2.0 * PI).toFloat()
            val disp = (sin(a * 3f + phase) * 0.6f + cos(a * 5f - phase * 1.35f) * 0.4f) * wobble
            val r = baseR + disp
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
        }
        ringPath.close()

        drawPath(
            path = ringPath,
            brush = Brush.sweepGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.85f),
                    coreHighlight.copy(alpha = 0.95f),
                    secondaryColor.copy(alpha = 0.55f),
                    primaryColor.copy(alpha = 0.85f),
                ),
                center = Offset(cx, cy),
            ),
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Secondary counter-phase inner contour
        innerPath.reset()
        val innerR = baseR * 0.78f
        val innerWobble = if (frozen) 0f else (1.8f + smoothLevel * 12f)
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * (2.0 * PI).toFloat()
            val disp = (cos(a * 2f - phase * 1.2f) * 0.65f + sin(a * 4f + phase) * 0.35f) * innerWobble
            val r = innerR + disp
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) innerPath.moveTo(x, y) else innerPath.lineTo(x, y)
        }
        innerPath.close()

        drawPath(
            path = innerPath,
            color = primaryColor.copy(alpha = if (oledMode || active) 0.42f else 0.24f),
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Luminous inner core sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreHighlight.copy(alpha = if (oledMode || active) 0.35f else 0.16f),
                    primaryColor.copy(alpha = if (oledMode || active) 0.12f else 0.04f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = innerR * 0.85f,
            ),
            radius = innerR * 0.85f,
            center = Offset(cx, cy),
        )
    }
}

/**
 * 2. Minimal Status Dot Pill (Video 3 aesthetic).
 */
@Composable
fun DynamicDotStatusPill(
    label: String,
    searching: Boolean,
    modifier: Modifier = Modifier,
    liveActive: Boolean = false,
) {
    val colors = pu
    val graphics by GraphicsSettings.state.collectAsState()
    val frozen = graphics.lowPowerMode || graphics.reducedMotion

    val pulse = if (frozen) 1f else {
        val tr = rememberInfiniteTransition(label = "status_dot")
        val a by tr.animateFloat(
            initialValue = 0.38f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (searching || liveActive) 900 else 2200),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_alpha",
        )
        a
    }

    val dotColor = when {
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
 * 3. VisionOS Segmented Glass Navigation Pill (Home | Chat | Vision).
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
                    .padding(horizontal = 16.dp, vertical = 7.dp),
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
 * 4. Compact Frosted Utility Card (Max 2 on Home screen: Echo Music & Wi-Fi Mesh).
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
 * 5. VisionOS Floating Glass Dock (Video 3 centerpiece control bar).
 * Centered max 640dp: (+) morphing popover, inline prompt bar, Send / Live pill.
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
        // (+) Morphing Actions Button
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

        // Clean inline prompt input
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

        // Right primary action: Send (when typing) or Live pill (when idle)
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
// Backwards-compatible v21 wrappers (refined monochrome, zero rainbow noise)
// ============================================================================

fun Modifier.borderBeam(
    cornerRadius: Dp = 20.dp,
    strokeWidth: Dp = 1.dp,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this
    val colors = pu
    val hairline = if (colors.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    this.drawWithContent {
        drawContent()
        drawRoundRect(
            color = hairline,
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
            style = Stroke(width = strokeWidth.toPx()),
        )
    }
}

@Composable
fun FluidPlasmaVoiceRing(
    audioLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
) {
    HopeVoiceOrb(audioLevel = audioLevel, active = audioLevel > 0.15f, modifier = modifier, size = size)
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
