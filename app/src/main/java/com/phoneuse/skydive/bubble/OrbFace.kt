package com.phoneuse.skydive.bubble

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.phoneuse.ui.glass.HoloCoreOrb
import com.phoneuse.ui.glass.OrbDeformation

/**
 * HOPE's 3D floating monochrome holographic core orb over other apps.
 */
@Composable
internal fun OrbFace(
    state: BubbleState,
    asking: Boolean,
    level: () -> Float,
    size: Dp,
    modifier: Modifier = Modifier,
    deformation: OrbDeformation = OrbDeformation.REST,
) {
    val working = state.running && state.busy
    var loud by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.voice) {
        if (!state.voice) {
            loud = 0f
            return@LaunchedEffect
        }
        while (true) {
            withFrameMillis {
                loud = level().coerceIn(0f, 1f)
            }
        }
    }
    HoloCoreOrb(
        size = size,
        voiceLevel = loud,
        speaking = state.voice,
        working = working,
        asking = asking,
        modifier = modifier,
        deformation = deformation,
        dense = size.value >= 52f,
    )
}
