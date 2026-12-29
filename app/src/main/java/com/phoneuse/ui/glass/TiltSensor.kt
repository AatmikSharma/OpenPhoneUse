package com.phoneuse.ui.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.findViewTreeLifecycleOwner

@Immutable
data class DeviceTilt(
    val pitch: Float = 0f, // -1..1 gentle vertical tilt
    val roll: Float = 0f,  // -1..1 gentle horizontal tilt
) {
    companion object {
        val ZERO = DeviceTilt()
    }
}

/**
 * Lifecycle-aware gentle device tilt observer for spacecraft instrument 3D glass perspective.
 * Automatically pauses sensor polling when backgrounded or when Low-Power / Reduced-Motion is active.
 */
@Composable
fun rememberDeviceTilt(enabled: Boolean = true): State<DeviceTilt> {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = remember(view) { view.findViewTreeLifecycleOwner() }
    val gfx by GraphicsSettings.state.collectAsState()
    val state = remember { mutableStateOf(DeviceTilt.ZERO) }
    val active = enabled && !gfx.lowPowerMode && !gfx.reducedMotion

    DisposableEffect(context, lifecycleOwner, active) {
        if (!active) {
            state.value = DeviceTilt.ZERO
            return@DisposableEffect onDispose {}
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var smoothPitch = 0f
        var smoothRoll = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val gy = ((event.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)
                smoothRoll = smoothRoll * 0.86f + gx * 0.14f
                smoothPitch = smoothPitch * 0.86f + gy * 0.14f
                state.value = DeviceTilt(pitch = smoothPitch, roll = smoothRoll)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        var registered = false
        fun start() {
            if (!registered) {
                registered = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }
        }
        fun stop() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }

        val obs = LifecycleEventObserver { _, ev ->
            when (ev) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> {
                    stop()
                    state.value = DeviceTilt.ZERO
                }
                else -> Unit
            }
        }
        if (lifecycleOwner != null) {
            lifecycleOwner.lifecycle.addObserver(obs)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        } else {
            start()
        }

        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(obs)
            stop()
        }
    }
    return state
}
