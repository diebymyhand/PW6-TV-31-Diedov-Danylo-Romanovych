package com.example.thermalpowerstation.pw27

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.ui.platform.LocalContext
import com.example.thermalpowerstation.pw22.Record
import com.example.thermalpowerstation.pw22.RecordStore
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos

private data class Forecast(val date: String, val hours: List<Double>)

/** Профіль наступної доби масштабується за середнім останніх робочих спостережень. */
private fun forecast(records: List<Record>): Forecast {
    val recent = records.filter { it.status == "У роботі" && it.power > 0.0 }.takeLast(24)
    val base = if (recent.isEmpty()) 220.0 else recent.map { it.power }.average()
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.time
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(tomorrow)
    return Forecast(date, List(24) { base * (1 + 0.16 * cos((it - 15) * Math.PI / 12)) })
}

private fun hour(index: Int) = "%02d:00".format(Locale.ROOT, index)

/** SAF дає користувачу вибрати місце експорту без дозволу на загальне сховище. */
private fun exportForecast(context: Context, uri: Uri, forecast: Forecast, history: List<Record>) {
    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Немає доступу до файла")
    stream.bufferedWriter(Charsets.UTF_8).use { csv ->
        csv.appendLine("type,date,hour,power_mw,gas_1000m3_h,status")
        forecast.hours.forEachIndexed { index, power ->
            csv.appendLine("forecast,${forecast.date},${hour(index)},${"%.2f".format(Locale.ROOT, power)},,")
        }
        history.forEach {
            csv.appendLine("measurement,${it.date},,${it.power},${it.gas},${it.status}")
        }
    }
}

@Composable
internal fun ReleaseScreen() {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<Record>?>(null) }
    var message by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    val prediction = remember(rows) { rows?.let(::forecast) }
    LaunchedEffect(context) {
        try {
            rows = withContext(Dispatchers.IO) {
                (RecordStore(context, 0).read() + RecordStore(context, 1).read()).sortedBy { it.date }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            message = "Помилка читання журналу: ${failure.localizedMessage}"
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        pendingExport = uri?.toString()
    }
    LaunchedEffect(pendingExport, prediction, rows) {
        val uri = pendingExport?.let(Uri::parse)
        val current = prediction
        val history = rows
        if (uri != null && current != null && history != null) {
            exporting = true
            try {
                withContext(Dispatchers.IO) { exportForecast(context, uri, current, history) }
                message = "Прогноз та історію експортовано"
                pendingExport = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                message = "Помилка експорту: ${failure.localizedMessage}"
                pendingExport = null
            } finally {
                exporting = false
            }
        }
    }
    Panel("Добовий прогноз") {
        prediction?.let {
            Text(it.date, style = MaterialTheme.typography.titleMedium)
            Text("Середня потужність")
            Metric("${it.hours.average().display()} МВт")
            Text("Прогнозований виробіток · ${it.hours.sum().display()} МВт·год")
            if (rows.orEmpty().none { it.status == "У роботі" && it.power > 0 }) {
                Text("Базове навантаження моделі · 220 МВт")
            }
            Plot(it.hours, List(24, ::hour), "МВт")
        }
        Action("Експортувати CSV", prediction != null && !exporting) {
            export.launch("station-${prediction?.date}.csv")
        }
        if (exporting) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotEmpty()) Text(message)
    }
    Panel("Історія вимірювань") {
        val history = rows
        when {
            history == null -> Text("Дані журналу поки недоступні")
            history.isEmpty() -> Text("Додайте вимірювання на екрані «Аналітика»")
            else -> {
                Plot(history.map { it.power }, history.map { "${it.date} · ${it.status}" }, "МВт")
                Text("Записів у журналах CSV і JSON: ${history.size}")
            }
        }
    }
    Panel("Параметри збірки") {
        listOf(
            "APPLICATION_ID" to BuildConfig.APPLICATION_ID,
            "VERSION_NAME" to BuildConfig.VERSION_NAME,
            "VERSION_CODE" to BuildConfig.VERSION_CODE.toString(),
            "BUILD_TYPE" to BuildConfig.BUILD_TYPE,
            "FLAVOR" to BuildConfig.FLAVOR
        ).forEach { (name, value) ->
            Text(name, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
