package com.bykite.mortisespace.ui.bench

import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.bykite.mortisespace.mortisecore.ambientSample
import com.bykite.mortisespace.render.ProceduralMaterialLibrary
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.Color4
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class BenchLightMode(val label: String) {
    AUTO("随光"), DAY("日光"), NIGHT("暖灯");

    fun next() = entries[(ordinal+1) % entries.size]
}

internal class BenchLights(val environment: Entity, val key: Entity, val fill: Entity, val rim: Entity) {
    var level = 1f
        private set

    fun adjust(day: Float) {
        level = day
        ProceduralMaterialLibrary.exposeTimber(day)
        environment.components[EnvironmentLightingSettingsComponent::class.java]?.scale = .52f + .70f*day
        key.components[DirectionalLightComponent::class.java]?.apply {
            intensity = 1.32f + 1.42f*day
            color = Color4(1f, .74f + .21f*day, .51f + .39f*day, 1f)
        }
        fill.components[DirectionalLightComponent::class.java]?.intensity = .19f + .56f*day
        rim.components[PointLightComponent::class.java]?.intensity = .67f + .49f*day
    }
}

@Composable
internal fun FollowRoomLight(lights: BenchLights?, mode: BenchLightMode) {
    if (lights == null) return
    val context = LocalContext.current
    val night = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    var measured by remember(lights, mode) { mutableStateOf<Float?>(null) }
    DisposableEffect(context, mode, lights) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = if (mode == BenchLightMode.AUTO) manager?.getDefaultSensor(Sensor.TYPE_LIGHT) else null
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                measured = ambientSample(measured, event.values.firstOrNull() ?: return)
            }
        }
        val registered = sensor != null && manager?.registerListener(listener,sensor,SensorManager.SENSOR_DELAY_NORMAL) == true
        onDispose { if (registered) manager?.unregisterListener(listener) }
    }
    val target = when (mode) {
        BenchLightMode.AUTO -> measured ?: if (night) .25f else 1f
        BenchLightMode.DAY -> 1f
        BenchLightMode.NIGHT -> 0f
    }
    LaunchedEffect(lights,mode,target) {
        // Restart a transition from its actual intermediate level. Stop updating when stable.
        while (abs(target - lights.level) > .015f) {
            lights.adjust(lights.level + (target-lights.level)*.18f)
            delay(32L)
        }
        lights.adjust(target)
        Log.i("MortiseSpace", "BENCH_LIGHT mode=$mode sensor=${measured != null} night=$night level=$target")
    }
}
