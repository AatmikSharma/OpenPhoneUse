package com.phoneuse.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.VisualBriefingEngine
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import com.phoneuse.ui.theme.pu

/**
 * HOPE v22 Clean Monochrome Frosted Briefing Sheet.
 */
@Composable
fun HolographicBriefingOverlay(
    briefing: VisualBriefingEngine.HolographicBriefing?,
    onDismiss: () -> Unit,
    onSaveToMemory: (VisualBriefingEngine.HolographicBriefing) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = pu
    AnimatedVisibility(
        visible = briefing != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val data = briefing ?: return@AnimatedVisibility
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.54f))
                .clickable(onClick = onDismiss)
                .padding(24.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .liquidGlass(cornerRadius = 26.dp, elevated = true)
                    .clickable(enabled = false) {}
                    .padding(22.dp),
            ) {
                Text(
                    text = data.category.uppercase(),
                    fontFamily = PuMono,
                    fontSize = 10.sp,
                    color = HopeIceAccent,
                )
                Text(
                    text = data.title,
                    fontFamily = PuSans,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                )
                if (data.subtitle.isNotBlank()) {
                    Text(
                        text = data.subtitle,
                        fontFamily = PuSans,
                        fontSize = 12.sp,
                        color = colors.textSub,
                    )
                }
                if (data.summary.isNotBlank()) {
                    Text(
                        text = data.summary,
                        fontFamily = PuSans,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = colors.text2,
                    )
                }
                if (data.facts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        data.facts.take(4).forEach { fact ->
                            Text(
                                text = "• $fact",
                                fontFamily = PuSans,
                                fontSize = 12.sp,
                                color = colors.text2,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (colors.dark) Color.White else Color(0xFF0F172A))
                            .clickable { onSaveToMemory(data) }
                            .padding(vertical = 11.dp),
                    ) {
                        Text(
                            text = "Save to Memory",
                            fontFamily = PuSans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.dark) Color(0xFF05070A) else Color.White,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .liquidGlass(cornerRadius = 999.dp)
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 11.dp),
                    ) {
                        Text(
                            text = "Dismiss",
                            fontFamily = PuSans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.text,
                        )
                    }
                }
            }
        }
    }
}
