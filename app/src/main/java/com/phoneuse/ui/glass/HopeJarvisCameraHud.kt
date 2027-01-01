package com.phoneuse.ui.glass

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.phoneuse.agent.DirectActionEngine
import com.phoneuse.mesh.WifiMeshEngine
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * HOPE v21 JARVIS Spatial Camera Feed + Interactive 3D Earth + Multi-Tile Wall (28s Video 2).
 * Uses native Android Camera2 + TextureView (zero extra Gradle dependencies) for smooth 120 FPS
 * on Xiaomi Pad 6, with safe graceful fallback if CAMERA permission hasn't been granted yet.
 */
@Composable
fun HopeJarvisCameraHud(
    onDismiss: () -> Unit,
    onRequestCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val graphics by GraphicsSettings.state.collectAsState()
    val meshDevices by WifiMeshEngine.devices.collectAsState()
    val telemetry = remember { DirectActionEngine.readTelemetry(context) }

    val hasCameraPerm = remember(context) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    var earthYaw by remember { mutableFloatStateOf(0f) }
    var earthPitch by remember { mutableFloatStateOf(0.22f) }
    var showWall by remember { mutableStateOf(true) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040811)),
    ) {
        // Native 120 FPS Hardware-Accelerated Camera2 Preview Feed (Front camera on Xiaomi Pad 6)
        if (hasCameraPerm) {
            Camera2PreviewSurface(modifier = Modifier.fillMaxSize())
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF020617).copy(alpha = 0.42f)))
        } else {
            HopeLivingBackground(modifier = Modifier.fillMaxSize())
        }

        // Spatial HUD Overlay
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: JARVIS Spatial Lock + System Load
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "HOPE // SPATIAL CAMERA HUD",
                        fontFamily = PuMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF38BDF8),
                    )
                    Text(
                        text = if (hasCameraPerm) {
                            "LIVE FEED ACTIVE · RAM ${telemetry.ramUsedPct}% · BAT ${telemetry.batteryPct}%"
                        } else {
                            "GRANT CAMERA PERMISSION IN APP SETTINGS FOR LIVE FEED · RAM ${telemetry.ramUsedPct}%"
                        },
                        fontFamily = PuMono,
                        fontSize = 9.sp,
                        color = Color(0xFFCBD5E1),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidMetalActionButton(label = if (showWall) "GRID" else "ORB", onClick = { showWall = !showWall })
                    LiquidMetalActionButton(label = "×", onClick = onDismiss)
                }
            }

            // Center Row: Interactive 3D Earth Hologram + Multi-Tile Live Telemetry/Feed Wall
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 3D Interactive Earth Hologram (drag to rotate)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(230.dp)
                        .liquidGlass(cornerRadius = 22.dp, strong = true)
                        .hudCorners(active = true)
                        .pointerInput(Unit) {
                            detectDragGestures { _, drag ->
                                earthYaw += drag.x * 0.012f
                                earthPitch = (earthPitch + drag.y * 0.008f).coerceIn(-0.9f, 0.9f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Holographic3DEarth(
                        yaw = earthYaw,
                        pitch = earthPitch,
                        frozen = graphics.reducedMotion || graphics.lowPowerMode,
                        modifier = Modifier.size(176.dp),
                    )
                    Text(
                        text = "3D EARTH · DRAG TO ORBIT",
                        fontFamily = PuMono,
                        fontSize = 9.sp,
                        color = Color(0xFF7DD3FC),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                    )
                }

                // Multi-Tile Floating Camera / Ecosystem Feed Wall
                if (showWall) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val peers = meshDevices.filterNot { WifiMeshEngine.isSelfDevice(it) }.take(3)
                        val tiles = listOf(
                            "XIAOMI PAD 6 (LOCAL)" to "RAM ${telemetry.ramUsedPct}% · ${telemetry.batteryPct}% · 120 FPS",
                        ) + peers.map { d ->
                            val st = if (d.online) "ONLINE · ${d.batteryPct}% · ${d.pingMs}ms" else "OFFLINE"
                            d.name.uppercase() to st
                        }

                        tiles.forEach { (name, stat) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(cornerRadius = 14.dp)
                                    .borderBeam(cornerRadius = 14.dp, enabled = !graphics.lowPowerMode)
                                    .clickable { onRequestCommand("Check status on $name") }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(text = name, fontFamily = PuMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(text = stat, fontFamily = PuSans, fontSize = 10.sp, color = Color(0xFF94A3B8))
                            }
                        }
                    }
                }
            }

            // Bottom spatial gesture bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "SCAN MESH" to "list devices",
                    "SYSTEM LOAD" to "system status",
                    "ECHO MUSIC" to "open echo music",
                ).forEach { (label, cmd) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .liquidGlass(cornerRadius = 14.dp, strong = true)
                            .clickable { onRequestCommand(cmd) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = label, fontFamily = PuMono, fontSize = 10.sp, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Holographic3DEarth(
    yaw: Float,
    pitch: Float,
    frozen: Boolean,
    modifier: Modifier = Modifier,
) {
    val autoSpin = if (frozen) 0f else {
        val tr = rememberInfiniteTransition(label = "earth_3d")
        val s by tr.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart),
            label = "earth_spin",
        )
        s
    }
    val cyan: Color = Color(0xFF38BDF8)
    val ring: Color = Color(0xFF7DD3FC)

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.40f
        val rotY = yaw + autoSpin

        // Outer orbital lock ring
        drawCircle(color = ring.copy(alpha = 0.45f), radius = r * 1.14f, center = Offset(cx, cy), style = Stroke(width = 1.6f))
        drawCircle(color = cyan.copy(alpha = 0.22f), radius = r, center = Offset(cx, cy), style = Stroke(width = 1.2f))

        // 3D sphere lattice points
        for (latIdx in -5..5) {
            val lat = (latIdx / 5.5f) * (PI.toFloat() / 2f)
            val cosLat = cos(lat)
            val sinLat = sin(lat)
            val lonSteps = 18
            for (lonIdx in 0 until lonSteps) {
                val lon = (lonIdx.toFloat() / lonSteps) * (2f * PI.toFloat()) + rotY
                val x3 = cosLat * cos(lon)
                val y3 = sinLat
                val z3 = cosLat * sin(lon)
                val yRot = y3 * cos(pitch) - z3 * sin(pitch)
                val zRot = y3 * sin(pitch) + z3 * cos(pitch)
                if (zRot > -0.15f) {
                    val depth = ((zRot + 1f) * 0.5f).coerceIn(0.2f, 1f)
                    drawCircle(
                        color = cyan.copy(alpha = depth * 0.9f),
                        radius = 1.4f + depth * 1.8f,
                        center = Offset(cx + x3 * r, cy + yRot * r),
                    )
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun Camera2PreviewSurface(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var cameraDevice by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSession by remember { mutableStateOf<CameraCaptureSession?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { captureSession?.close() }
            runCatching { cameraDevice?.close() }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        openFrontOrBackCamera(ctx, st) { dev, sess ->
                            cameraDevice = dev
                            captureSession = sess
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { captureSession?.close() }
                        runCatching { cameraDevice?.close() }
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
    )
}

@SuppressLint("MissingPermission")
private fun openFrontOrBackCamera(
    context: Context,
    surfaceTexture: SurfaceTexture,
    onOpened: (CameraDevice, CameraCaptureSession) -> Unit,
) {
    runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val camId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: cm.cameraIdList.firstOrNull() ?: return

        surfaceTexture.setDefaultBufferSize(1280, 720)
        val surface = Surface(surfaceTexture)
        cm.openCamera(camId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                runCatching {
                    val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(surface)
                    }
                    @Suppress("DEPRECATION")
                    camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            runCatching { session.setRepeatingRequest(req.build(), null, null) }
                            onOpened(camera, session)
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) {}
                    }, null)
                }
            }
            override fun onDisconnected(camera: CameraDevice) { runCatching { camera.close() } }
            override fun onError(camera: CameraDevice, error: Int) { runCatching { camera.close() } }
        }, null)
    }
}
