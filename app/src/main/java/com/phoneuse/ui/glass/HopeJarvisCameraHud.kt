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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.PuMono
import com.phoneuse.ui.theme.PuSans

/**
 * HOPE v22 Spatial Vision Camera HUD (Video 2 Clean Unobstructed Viewport).
 * Zero dark veil, zero cluttered mid-screen cards — crisp Camera2 feed with slim
 * edge-anchored smoked glass pills and subtle viewfinder corner ticks.
 */
@Composable
fun HopeJarvisCameraHud(
    onDismiss: () -> Unit,
    onRequestCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var useFrontCamera by remember { mutableStateOf(false) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPerm = granted
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF04060A)),
    ) {
        if (hasCameraPerm) {
            key(useFrontCamera) {
                Camera2PreviewSurface(
                    preferFront = useFrontCamera,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
            ) {
                Icon(
                    imageVector = PuIcons.Camera,
                    contentDescription = "Camera",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Camera access enables Spatial Vision",
                    fontFamily = PuSans,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(HopeIceAccent.copy(alpha = 0.22f))
                        .border(0.8.dp, HopeIceAccent.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .clickable { cameraPermLauncher.launch(Manifest.permission.CAMERA) }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Allow Camera",
                        fontFamily = PuSans,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }

        // Ultra-minimal centered optical framing reticle (zero viewport obstruction)
        if (hasCameraPerm) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val boxW = minOf(size.width, size.height) * 0.42f
                val left = (size.width - boxW) / 2f
                val top = (size.height - boxW) / 2f
                val right = left + boxW
                val bottom = top + boxW
                val tick = 18.dp.toPx()
                val sw = 1.25.dp.toPx()
                val c = Color.White.copy(alpha = 0.38f)

                drawLine(c, Offset(left, top), Offset(left + tick, top), sw)
                drawLine(c, Offset(left, top), Offset(left, top + tick), sw)
                drawLine(c, Offset(right - tick, top), Offset(right, top), sw)
                drawLine(c, Offset(right, top), Offset(right, top + tick), sw)
                drawLine(c, Offset(left, bottom), Offset(left + tick, bottom), sw)
                drawLine(c, Offset(left, bottom - tick), Offset(left, bottom), sw)
                drawLine(c, Offset(right - tick, bottom), Offset(right, bottom), sw)
                drawLine(c, Offset(right, bottom - tick), Offset(right, bottom), sw)
            }
        }

        // Slim Top Smoked-Glass Header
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
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0A0D14).copy(alpha = 0.68f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (hasCameraPerm) HopeIceAccent else Color(0xFF64748B)),
                )
                Text(
                    text = "VISION HUD · ${if (useFrontCamera) "FRONT" else "REAR"}",
                    fontFamily = PuMono,
                    fontSize = 10.sp,
                    color = Color.White,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasCameraPerm) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0D14).copy(alpha = 0.68f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable { useFrontCamera = !useFrontCamera },
                    ) {
                        Icon(
                            imageVector = PuIcons.SwapVertical,
                            contentDescription = "Flip Camera",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0D14).copy(alpha = 0.68f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable(onClick = onDismiss),
                ) {
                    Icon(
                        imageVector = PuIcons.Close,
                        contentDescription = "Close Vision",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Slim Bottom Smoked-Glass Action Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp, start = 20.dp, end = 20.dp)
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF0A0D14).copy(alpha = 0.72f))
                .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            listOf(
                "Identify" to "Analyze what is currently visible on my screen and explain it concisely.",
                "Read Text" to "Read and summarize any text or notes shown right now.",
                "Ask HOPE" to "Open quick assistant with current visual context.",
            ).forEach { (label, prompt) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { onRequestCommand(prompt) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        text = label,
                        fontFamily = PuSans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun Camera2PreviewSurface(
    preferFront: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var cameraDevice by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSession by remember { mutableStateOf<CameraCaptureSession?>(null) }

    DisposableEffect(preferFront) {
        onDispose {
            runCatching { captureSession?.close() }.getOrNull()
            runCatching { cameraDevice?.close() }.getOrNull()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        openPreferredCamera(ctx, st, preferFront) { dev, sess ->
                            cameraDevice = dev
                            captureSession = sess
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { captureSession?.close() }.getOrNull()
                        runCatching { cameraDevice?.close() }.getOrNull()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
    )
}

@SuppressLint("MissingPermission")
private fun openPreferredCamera(
    context: Context,
    surfaceTexture: SurfaceTexture,
    preferFront: Boolean,
    onReady: (CameraDevice, CameraCaptureSession) -> Unit,
) {
    runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val desiredFacing = if (preferFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val camId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
        } ?: cm.cameraIdList.firstOrNull() ?: return

        cm.openCamera(
            camId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    runCatching {
                        surfaceTexture.setDefaultBufferSize(1280, 720)
                        val surface = Surface(surfaceTexture)
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface)
                        }
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(
                            listOf(surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    runCatching {
                                        session.setRepeatingRequest(req.build(), null, null)
                                        onReady(camera, session)
                                    }.getOrNull()
                                }

                                override fun onConfigureFailed(session: CameraCaptureSession) {}
                            },
                            null,
                        )
                    }.getOrNull()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    runCatching { camera.close() }.getOrNull()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    runCatching { camera.close() }.getOrNull()
                }
            },
            null,
        )
    }.getOrNull()
}
