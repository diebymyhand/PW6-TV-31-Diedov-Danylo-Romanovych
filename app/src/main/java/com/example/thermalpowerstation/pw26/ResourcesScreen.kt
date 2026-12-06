package com.example.thermalpowerstation.pw26

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Process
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.Serializable
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private data class Snapshot(
    val time: Long, val cpu: Double?, val ram: Double?, val battery: Double?, val network: Double?
) : Serializable

private data class Counters(val time: Long, val cpu: Long, val traffic: Long?)

private class ResourceSampler(context: Context) {
    private val activity = context.getSystemService(ActivityManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private var previous: Counters? = null

    // Незалежні системні виклики виконуються паралельно на IO; історію змінює головний потік.
    suspend fun sample(): Snapshot = coroutineScope {
        val cpuNetwork = async(Dispatchers.IO) {
            val received = TrafficStats.getTotalRxBytes()
            val transmitted = TrafficStats.getTotalTxBytes()
            val traffic = if (received >= 0 && transmitted >= 0) received + transmitted else null
            Counters(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime(), traffic)
        }
        val memory = async(Dispatchers.IO) {
            ActivityManager.MemoryInfo().also(activity::getMemoryInfo).let {
                if (it.totalMem > 0) (100.0 * (it.totalMem - it.availMem) / it.totalMem).coerceIn(0.0, 100.0) else null
            }
        }
        val charge = async(Dispatchers.IO) {
            battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }?.toDouble()
        }
        val current = cpuNetwork.await()
        val old = previous
        previous = current
        val interval = old?.let { (current.time - it.time).takeIf { delta -> delta > 0 } }
        // Android відкриває CPU-час власного процесу. Нормуємо його на доступні ядра.
        val cpu = if (old != null && interval != null) {
            (100.0 * (current.cpu - old.cpu) / interval / cores).coerceIn(0.0, 100.0)
        } else null
        val network = if (current.traffic != null && old?.traffic != null && interval != null) {
            (current.traffic - old.traffic).takeIf { it >= 0 }?.let { it * 1000.0 / interval / 1024.0 }
        } else null
        Snapshot(System.currentTimeMillis(), cpu, memory.await(), charge.await(), network)
    }
}

@Composable
internal fun ResourcesScreen(dark: Boolean, onThemeChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var history by rememberSaveable { mutableStateOf(arrayListOf<Snapshot>()) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val sampler = ResourceSampler(context)
            while (true) {
                history = ArrayList((history + sampler.sample()).takeLast(60))
                delay(1000)
            }
        }
    }
    Panel("Оформлення") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Темна тема", Modifier.weight(1f))
            Switch(checked = dark, onCheckedChange = onThemeChanged)
        }
    }
    val last = history.lastOrNull()
    val maxNetwork = history.maxOfOrNull { it.network ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
    Panel("Ресурси пристрою") {
        Gauge("CPU застосунку", last?.cpu)
        Gauge("Зайнята оперативна пам’ять", last?.ram)
        Gauge("Заряд батареї", last?.battery)
        Gauge("Мережа пристрою · приймання + передавання", last?.network, maxNetwork, "КіБ/с")
    }
    Panel("Історія · останні 60 вимірювань") {
        Choices(listOf("CPU", "Пам’ять", "Батарея", "Мережа"), selected) { selected = it }
        val data = history.mapNotNull { sample ->
            val value = when (selected) {
                0 -> sample.cpu
                1 -> sample.ram
                2 -> sample.battery
                else -> sample.network
            }
            value?.let { sample.time to it }
        }
        val formatter = DateFormat.getTimeInstance(DateFormat.MEDIUM)
        key(selected) {
            Plot(data.map { it.second }, data.map { formatter.format(Date(it.first)) },
                if (selected == 3) "КіБ/с" else "%")
        }
        Action("Очистити історію", history.isNotEmpty()) { history = arrayListOf() }
    }
}

@Composable
private fun Gauge(label: String, value: Double?, max: Double = 100.0, unit: String = "%") {
    val fraction by animateFloatAsState(((value ?: 0.0) / max).toFloat().coerceIn(0f, 1f), label = label)
    Text(label, style = MaterialTheme.typography.titleSmall)
    Metric(value?.let { "${it.display()} $unit" } ?: "— $unit")
    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
}
