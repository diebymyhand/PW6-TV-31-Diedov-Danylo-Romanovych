package com.example.thermalpowerstation.pw21

import android.content.Context
import android.hardware.*
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

private data class Vectors(val ax: Float = 0f, val ay: Float = 0f, val gz: Float = 0f, val angle: Float = 0f)

/** Прибираємо повільну складову сили тяжіння та інтегруємо швидкість обертання навколо осі Z. */
private class TurbineSensors(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val state = MutableStateFlow(Vectors())
    val vectors = state.asStateFlow()
    var realAcceleration by mutableStateOf(false)
        private set
    var realGyroscope by mutableStateOf(false)
        private set
    private var gravityX = 0f
    private var gravityY = 0f
    private var lastGyro = 0L

    suspend fun sample() {
        lastGyro = 0L
        realAcceleration = accelerometer?.let { manager.registerListener(this, it, 50_000) } == true
        realGyroscope = gyroscope?.let { manager.registerListener(this, it, 50_000) } == true
        val start = SystemClock.elapsedRealtime()
        try {
            if (realAcceleration && realGyroscope) kotlinx.coroutines.awaitCancellation()
            while (true) {
                val t = (SystemClock.elapsedRealtime() - start) / 1000f
                val old = state.value
                state.value = old.copy(
                    ax = if (realAcceleration) old.ax else 2f * sin(1.6f * t),
                    ay = if (realAcceleration) old.ay else 1.5f * cos(1.8f * t),
                    gz = if (realGyroscope) old.gz else 0.72f * cos(1.2f * t),
                    angle = if (realGyroscope) old.angle else 0.6f * sin(1.2f * t)
                )
                delay(50)
            }
        } finally {
            manager.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val old = state.value
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            gravityX = 0.9f * gravityX + 0.1f * event.values[0]
            gravityY = 0.9f * gravityY + 0.1f * event.values[1]
            state.value = old.copy(ax = event.values[0] - gravityX, ay = event.values[1] - gravityY)
        } else {
            val dt = if (lastGyro == 0L) 0f else ((event.timestamp - lastGyro) / 1e9).toFloat().coerceIn(0f, 0.2f)
            lastGyro = event.timestamp
            val rate = event.values[2]
            state.value = old.copy(gz = rate, angle = old.angle + rate * dt)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

@Composable
internal fun SensorsScreen() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val source = remember(context) { TurbineSensors(context) }
    LaunchedEffect(source, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { source.sample() } }
    val values by source.vectors.collectAsState()
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var scaleText by rememberSaveable { mutableStateOf("1") }
    var palette by rememberSaveable { mutableIntStateOf(0) }
    var reference by rememberSaveable { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    val acceleration = listOf(colors.primary, colors.tertiary, colors.error)[palette]
    val rotation = when (palette) { 0 -> colors.tertiary; else -> colors.primary }
    // Інтерполяція згладжує проміжки між подіями SensorManager і кадрами Canvas.
    val x by animateFloatAsState(values.ax, tween(100), label = "вібрація X")
    val y by animateFloatAsState(values.ay, tween(100), label = "вібрація Y")
    val angle by animateFloatAsState(values.angle - reference, tween(100), label = "кут валу")
    val baseline by rememberUpdatedState(values.angle)
    Panel("Сенсори турбіни") {
        Text("Акселерометр · ${if (source.realAcceleration) "датчик" else "симуляція"}")
        Text("Гіроскоп · ${if (source.realGyroscope) "датчик" else "симуляція"}")
        Canvas(Modifier.fillMaxWidth().height(230.dp).pointerInput(Unit) {
            detectTapGestures { reference = baseline }
        }) {
            val radius = min(size.width, size.height) * 0.43f
            for (ring in 1..3) drawCircle(colors.outlineVariant, radius * ring / 3f, center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawLine(colors.outline, center.copy(x = center.x - radius), center.copy(x = center.x + radius))
            drawLine(colors.outline, center.copy(y = center.y - radius), center.copy(y = center.y + radius))
            fun arrow(vector: Offset, color: Color) {
                val end = center + vector
                drawLine(color, center, end, 3.dp.toPx())
                drawCircle(color, 5.dp.toPx(), end)
            }
            val magnitude = hypot(x, y)
            val length = (magnitude * scale / 5f).coerceAtMost(1f) * radius
            if (magnitude > 0f) arrow(Offset(x, -y) * (length / magnitude), acceleration)
            arrow(Offset(sin(angle), -cos(angle)) * (radius * (0.60f * scale).coerceAtMost(1f)), rotation)
        }
        Text("Вібрація X / Y", color = acceleration)
        Metric("${values.ax.toDouble().display()} / ${values.ay.toDouble().display()} м/с²")
        Text("Обертання Z · кут ${Math.toDegrees(angle.toDouble()).display()}°", color = rotation)
        Metric("${values.gz.toDouble().display(2)} рад/с")
        Action("Обнулити кут") { reference = values.angle }
    }
    Panel("Налаштування векторів") {
        Choices(listOf("Основний", "Третинний", "Контрастний"), palette) { palette = it }
        Slider(scale, { scale = it; scaleText = it.toDouble().display(2) }, valueRange = 0.25f..3f)
        Field("Масштаб, × (0,25–3)", scaleText, {
            scaleText = it
            it.number()?.takeIf { n -> n in 0.25..3.0 }?.let { n -> scale = n.toFloat() }
        }, keyboard = KeyboardType.Decimal)
    }
}
