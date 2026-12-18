package com.eyeshot.core.designsystem.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlin.math.atan2

/**
 * Device roll (degrees) relative to gravity, low-pass filtered, for horizon-level guides.
 * Uses the accelerometer only, so it works on every phone. Returns null when no sensor exists.
 * In landscape the value is the roll around the camera's optical axis.
 */
@Composable
fun rememberDeviceRoll(): State<Float?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var filtered: Float? = null
        @Suppress("DEPRECATION")
        val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]
                val y = e.values[1]
                // Angle of gravity in the screen plane, corrected for the current display rotation.
                val raw = when (display.rotation) {
                    Surface.ROTATION_90 -> Math.toDegrees(atan2(-y.toDouble(), x.toDouble()))
                    Surface.ROTATION_270 -> Math.toDegrees(atan2(y.toDouble(), -x.toDouble()))
                    Surface.ROTATION_180 -> Math.toDegrees(atan2(-x.toDouble(), -y.toDouble()))
                    else -> Math.toDegrees(atan2(x.toDouble(), y.toDouble()))
                }.toFloat()
                val f = filtered
                filtered = if (f == null) raw else f + 0.15f * (raw - f)
                state.value = filtered
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return state
}
