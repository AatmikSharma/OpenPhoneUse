package com.phoneuse.ui.chat

import android.os.BatteryManager
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.agent.AdaptiveBrain
import com.phoneuse.agent.HopeMemoryStore
import com.phoneuse.i18n.tr
import com.phoneuse.live.LiveDialog
import com.phoneuse.live.VoiceAuthEngine
import com.phoneuse.service.PhoneUseAccessibilityService
import com.phoneuse.ui.glass.hudCorners
import com.phoneuse.ui.glass.liquidGlass
import com.phoneuse.ui.glass.liquidPress
import com.phoneuse.ui.glass.sciFiSweep
import com.phoneuse.ui.theme.IconTile
import com.phoneuse.ui.theme.Panel
import com.phoneuse.ui.theme.PanelDivider
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.pu

/** What still has to be set up before the agent can work; null entries are done. */
data class SetupNeeds(val account: Boolean = false, val accessibility: Boolean = false) {
    val any: Boolean get() = account || accessibility
}

/**
 * HOPE's Full Sci-Fi Monochrome Black & White Liquid Glass Command Center.
 * Every single readout and tile is 100% live and productive—zero decorative fake buttons.
 */
@Composable
fun HomeContent(
    setup: SetupNeeds,
    onSetupAccount: () -> Unit,
    onSetupAccessibility: () -> Unit,
    below: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val brainVer by AdaptiveBrain.version.collectAsState()
    val memVer by HopeMemoryStore.version.collectAsState()
    val accessibilityLive by PhoneUseAccessibilityService.connected.collectAsState()
    val voiceLocked by VoiceAuthEngine.lockEnabled.collectAsState()
    val voiceEnrolled by VoiceAuthEngine.enrolled.collectAsState()
    val hudTelemetry = remember(brainVer, memVer) { AdaptiveBrain.compactHudStatus() }
    val batteryPct = remember {
        runCatching {
            context.getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 1..100 }
        }.getOrNull()
    }

    var liveOpen by remember { mutableStateOf(false) }
    var vaultOpen by remember { mutableStateOf(false) }
    var voiceLockOpen by remember { mutableStateOf(false) }
    var brainOpen by remember { mutableStateOf(false) }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = below + 16.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .liquidGlass(shape = CircleShape, cornerRadius = 18.dp, elevated = true)
                .sciFiSweep(durationMs = 3600)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "HOPE // BOSS",
                fontFamily = PuMono,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                color = pu.text,
            )
            Text("·", fontFamily = PuMono, fontSize = 11.sp, color = pu.textSub)
            Text(
                if (accessibilityLive) "ACCESS:ON" else "ACCESS:OFF",
                fontFamily = PuMono,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = if (accessibilityLive) pu.text else pu.textSub,
            )
            if (batteryPct != null) {
                Text("·", fontFamily = PuMono, fontSize = 11.sp, color = pu.textSub)
                Text(
                    "PWR:$batteryPct%",
                    fontFamily = PuMono,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    color = pu.textSub,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Text(
            tr("Ready, Boss. Command me.", "준비됐어요, Boss."),
            Modifier.semantics { heading() },
            fontSize = 25.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.6).sp,
            fontWeight = FontWeight.Bold,
            color = pu.text,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(4.dp))

        Text(
            "SYS ONLINE · $hudTelemetry",
            fontFamily = PuMono,
            fontSize = 10.5.sp,
            letterSpacing = 1.1.sp,
            color = pu.textSub,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(18.dp))

        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SciFiHudTile(
                    icon = PuIcons.Mic,
                    kicker = "LIVE CORE",
                    title = "HOPE Live",
                    subtitle = "100% control · voice",
                    onClick = { liveOpen = true },
                    modifier = Modifier.weight(1f),
                    highlight = true,
                )
                SciFiHudTile(
                    icon = PuIcons.Person,
                    kicker = "PERSON FOLDERS",
                    title = "Memory Vault",
                    subtitle = "${HopeMemoryStore.listFolders().size} folders · ${HopeMemoryStore.compactCount()} facts",
                    onClick = { vaultOpen = true },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SciFiHudTile(
                    icon = PuIcons.Lock,
                    kicker = "SPEAKER AUTH",
                    title = "Voice Lock",
                    subtitle = when {
                        voiceLocked && voiceEnrolled -> "Boss-only ACTIVE"
                        voiceEnrolled -> "Enrolled · tap to arm"
                        else -> "Tap to enroll (3s)"
                    },
                    onClick = { voiceLockOpen = true },
                    modifier = Modifier.weight(1f),
                )
                SciFiHudTile(
                    icon = PuIcons.Spark,
                    kicker = "SELF-LEARNING",
                    title = "Brain & Flows",
                    subtitle = AdaptiveBrain.badgeText(),
                    onClick = { brainOpen = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (setup.any) {
            Spacer(Modifier.height(18.dp))
            Panel(Modifier.widthIn(max = 460.dp)) {
                Text(
                    tr("SYSTEM SETUP REQUIRED", "시작하기 전에"),
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                    fontFamily = PuMono,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = pu.textSub,
                )
                if (setup.account) SetupRow(PuIcons.Spark, tr("Connect your AI account", "AI 계정 연결하기"), tr("API key or plan sign-in", "API 키 연결"), onSetupAccount)
                if (setup.account && setup.accessibility) PanelDivider(start = 68.dp)
                if (setup.accessibility) SetupRow(PuIcons.Hand, tr("Enable HOPE Accessibility", "화면 조작 허용하기"), tr("Required for 100% device control", "접근성 서비스를 켜 주세요"), onSetupAccessibility)
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (liveOpen) LiveDialog { liveOpen = false }
    if (vaultOpen) MemoryVaultDialog { vaultOpen = false }
    if (voiceLockOpen) VoiceLockDialog { voiceLockOpen = false }
    if (brainOpen) BrainWorkflowsDialog { brainOpen = false }
}

@Composable
private fun SciFiHudTile(
    icon: ImageVector,
    kicker: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .liquidPress(src, intensity = 1.15f, cornerRadius = 22.dp)
            .liquidGlass(shape = shape, cornerRadius = 22.dp, elevated = highlight)
            .hudCorners(length = 7.dp, strokeWidth = 1.dp)
            .then(if (highlight) Modifier.sciFiSweep(durationMs = 3800) else Modifier)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = pu.text, modifier = Modifier.size(16.dp))
            Text(
                kicker,
                fontFamily = PuMono,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                color = pu.textSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            title,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = pu.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle,
            fontFamily = PuMono,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = pu.textSub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SetupRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val c = pu
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .liquidPress(src, cornerRadius = 18.dp)
            .heightIn(min = 62.dp)
            .clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, c.accentText, c.accentSoft)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 15.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            Text(sub, fontSize = 13.sp, lineHeight = 18.sp, color = c.textSub)
        }
        Icon(PuIcons.ChevronRight, null, tint = c.textSub, modifier = Modifier.size(18.dp))
    }
}
