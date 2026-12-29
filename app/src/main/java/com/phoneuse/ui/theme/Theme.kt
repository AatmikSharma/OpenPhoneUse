package com.phoneuse.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.phoneuse.app.ThemeMode

/**
 * HOPE Spacecraft Instrument Design Tokens:
 * - Surfaces: machined near-black and graphite (dark) / anodized titanium-graphite (light).
 * - ONE signal colour: Instrument Amber (#E59A24 / #F2A93B).
 * - ONE warning colour: Signal Red (#E04A45).
 * - Zero purple-blue gradients, zero neon clutter.
 */
@Immutable
data class PuColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val line: Color,
    val lineSoft: Color,
    val inputBorder: Color,
    val text: Color,
    val textSub: Color,
    val text2: Color,
    val bubble: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val agentBubble: Color,
    val primary: Color,
    val onPrimary: Color,
    /** Signal colour: Instrument Amber. */
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val accentBorder: Color,
    /** Warning colour: Signal Red. */
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    val money: Color,
    val moneySoft: Color,
    val moneyBorder: Color,
    val secure: Color,
    val secureSoft: Color,
    val secureBorder: Color,
    val success: Color,
    val successSoft: Color,
    val sunken: Color,
    val chip: Color,
    val segmentBg: Color,
    val segmentOn: Color,
    val switchOff: Color,
    val radioOff: Color,
    val scrim: Color,
    val glow: Color,
    val agentDot: Color,
    val liveBg: Color,
    val liveBorder: Color,
    val liveText: Color,
    val memory: Color,
    val memorySoft: Color,
    val memoryText: Color,
    val guessBg: Color,
    val skyTop: Color,
    val skyMid: Color,
)

val LightPu = PuColors(
    dark = false,
    bg = Color(0xFFF2F3F5),
    surface = Color(0xF0FAFBFC),
    line = Color(0xFFDADDE2),
    lineSoft = Color(0xFFE6E8EC),
    inputBorder = Color(0xFFC8CDD6),
    text = Color(0xFF111317),
    textSub = Color(0xFF5D626E),
    text2 = Color(0xFF2B2F38),
    bubble = Color(0xFFE8EAEE),
    userBubble = Color(0xFF15181E),
    onUserBubble = Color(0xFFF6F7F9),
    agentBubble = Color(0xFFE8EAEE),
    primary = Color(0xFF15181E),
    onPrimary = Color(0xFFF6F7F9),
    accent = Color(0xFFC47D12),
    onAccent = Color(0xFFFFFFFF),
    accentText = Color(0xFF9F6208),
    accentSoft = Color(0xFFFDF3E2),
    accentBorder = Color(0xFFE8C486),
    danger = Color(0xFFC93833),
    dangerSoft = Color(0xFFFCECEC),
    dangerBorder = Color(0xFFEBB6B4),
    money = Color(0xFFC47D12),
    moneySoft = Color(0xFFFDF3E2),
    moneyBorder = Color(0xFFE8C486),
    secure = Color(0xFF15181E),
    secureSoft = Color(0xFFE8EAEE),
    secureBorder = Color(0xFFC8CDD6),
    success = Color(0xFFC47D12),
    successSoft = Color(0xFFFDF3E2),
    sunken = Color(0xFFE9EBEE),
    chip = Color(0xFFE5E7EC),
    segmentBg = Color(0xFFE3E5EA),
    segmentOn = Color(0xFFFFFFFF),
    switchOff = Color(0xFFC4C8D0),
    radioOff = Color(0xFF989FA9),
    scrim = Color(0x660A0B0E),
    glow = Color(0xFFC47D12),
    agentDot = Color(0xFFC47D12),
    liveBg = Color(0xFFFDF3E2),
    liveBorder = Color(0xFFE8C486),
    liveText = Color(0xFF9F6208),
    memory = Color(0xFFC47D12),
    memorySoft = Color(0xFFFDF3E2),
    memoryText = Color(0xFF47300E),
    guessBg = Color(0xFFFAF0DC),
    skyTop = Color(0xFFF2F3F5),
    skyMid = Color(0xFFF2F3F5),
)

val DarkPu = PuColors(
    dark = true,
    bg = Color(0xFF0A0B0D),
    surface = Color(0xEB13151A),
    line = Color(0xFF252932),
    lineSoft = Color(0xFF1B1E24),
    inputBorder = Color(0xFF303540),
    text = Color(0xFFF2F3F6),
    textSub = Color(0xFF9197A4),
    text2 = Color(0xFFCED2DC),
    bubble = Color(0xFF1A1D23),
    userBubble = Color(0xFFECEEF2),
    onUserBubble = Color(0xFF0D0E11),
    agentBubble = Color(0xFF171A20),
    primary = Color(0xFFF0F2F5),
    onPrimary = Color(0xFF0C0D10),
    // ONE signal colour: Instrument Amber
    accent = Color(0xFFE89E28),
    onAccent = Color(0xFF0C0D10),
    accentText = Color(0xFFF2AE42),
    accentSoft = Color(0xFF261D0F),
    accentBorder = Color(0xFF563E18),
    // ONE warning colour: Signal Red
    danger = Color(0xFFE2524C),
    dangerSoft = Color(0xFF2D1516),
    dangerBorder = Color(0xFF612626),
    money = Color(0xFFE89E28),
    moneySoft = Color(0xFF261D0F),
    moneyBorder = Color(0xFF563E18),
    secure = Color(0xFFF0F2F5),
    secureSoft = Color(0xFF1C1F26),
    secureBorder = Color(0xFF323742),
    success = Color(0xFFE89E28),
    successSoft = Color(0xFF261D0F),
    sunken = Color(0xFF121419),
    chip = Color(0xFF1D2027),
    segmentBg = Color(0xFF14171D),
    segmentOn = Color(0xFF262A34),
    switchOff = Color(0xFF303540),
    radioOff = Color(0xFF545B68),
    scrim = Color(0xB3050608),
    glow = Color(0xFFE89E28),
    agentDot = Color(0xFFE89E28),
    liveBg = Color(0xFF261D0F),
    liveBorder = Color(0xFF563E18),
    liveText = Color(0xFFF2AE42),
    memory = Color(0xFFE89E28),
    memorySoft = Color(0xFF261D0F),
    memoryText = Color(0xFFF3D5A3),
    guessBg = Color(0xFF221C11),
    skyTop = Color(0xFF0A0B0D),
    skyMid = Color(0xFF0A0B0D),
)

val LocalPu = staticCompositionLocalOf { DarkPu }

val pu: PuColors
    @Composable get() = LocalPu.current

val PuSans: FontFamily = FontFamily.SansSerif
val PuMono: FontFamily = FontFamily.Monospace

val MonoStyle = TextStyle(fontFamily = PuMono, fontFeatureSettings = "tnum")

private val BaseText = TextStyle(fontFamily = PuSans, fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp)

private val PuTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = PuSans, fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp),
        displayMedium = t.displayMedium.copy(fontFamily = PuSans, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        displaySmall = t.displaySmall.copy(fontFamily = PuSans, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        headlineLarge = t.headlineLarge.copy(fontFamily = PuSans, fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontFamily = PuSans, fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontFamily = PuSans, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontFamily = PuSans, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontFamily = PuSans, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = PuMono, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
        bodyLarge = BaseText,
        bodyMedium = BaseText,
        bodySmall = t.bodySmall.copy(fontFamily = PuSans),
        labelLarge = t.labelLarge.copy(fontFamily = PuMono, letterSpacing = 0.8.sp),
        labelMedium = t.labelMedium.copy(fontFamily = PuMono, letterSpacing = 0.6.sp),
        labelSmall = t.labelSmall.copy(fontFamily = PuMono, letterSpacing = 0.6.sp),
    )
}

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PhoneUseTheme(dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
    val c = if (dark) DarkPu else LightPu
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.primary, onPrimary = c.onPrimary, secondary = c.accent, onSecondary = c.onAccent,
            background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text,
            onSurfaceVariant = c.textSub, outline = c.inputBorder, outlineVariant = c.line, error = c.danger,
            surfaceContainerLow = c.sunken, surfaceContainer = c.surface,
            surfaceContainerHigh = c.chip, surfaceContainerHighest = c.segmentOn, scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = c.primary, onPrimary = c.onPrimary, secondary = c.accent, onSecondary = c.onAccent,
            background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text,
            onSurfaceVariant = c.textSub, outline = c.inputBorder, outlineVariant = c.line, error = c.danger,
            surfaceContainerLow = c.sunken, surfaceContainer = c.surface,
            surfaceContainerHigh = c.chip, surfaceContainerHighest = c.segmentOn, scrim = Color.Black,
        )
    }
    val selection = TextSelectionColors(handleColor = c.accent, backgroundColor = c.accent.copy(alpha = 0.22f))
    MaterialTheme(colorScheme = scheme, typography = PuTypography) {
        CompositionLocalProvider(
            LocalPu provides c,
            androidx.compose.foundation.text.selection.LocalTextSelectionColors provides selection,
        ) {
            if (fontScale == 1f) {
                content()
            } else {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * fontScale), content = content)
            }
        }
    }
}
