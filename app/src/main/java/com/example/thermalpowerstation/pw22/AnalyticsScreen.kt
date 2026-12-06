package com.example.thermalpowerstation.pw22

import android.content.Context
import android.util.AtomicFile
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
import androidx.compose.ui.text.input.KeyboardType
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val statuses = listOf("У роботі", "Резерв", "Зупинено")
private val formats = listOf("CSV", "JSON")
private const val header = "date,power_mw,gas_1000m3_h,status"

internal data class Record(val date: String, val power: Double, val gas: Double, val status: String)

private fun validDate(value: String): Boolean {
    if (!Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) return false
    val parser = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
    return runCatching { parser.parse(value) != null }.getOrDefault(false)
}

/** Кожен формат має власний набір записів. AtomicFile захищає попередню версію в разі помилки запису. */
internal class RecordStore(context: Context, private val format: Int) {
    private val file = AtomicFile(context.filesDir.resolve("operation.${formats[format].lowercase(Locale.ROOT)}"))

    fun read(): List<Record> = synchronized(accessLock) {
        if (!file.baseFile.exists() && !java.io.File(file.baseFile.path + ".bak").exists()) return@synchronized emptyList()
        val raw = file.readFully().toString(Charsets.UTF_8)
        if (format == 0) return@synchronized raw.lineSequence().drop(1).filter { it.isNotBlank() }.map {
            val (date, power, gas, status) = it.split(',')
            Record(date, power.toDouble(), gas.toDouble(), status)
        }.toList()
        val records = JSONArray(raw)
        List(records.length()) { index ->
            val record = records.getJSONObject(index)
            Record(record.getString("date"), record.getDouble("power_mw"),
                record.getDouble("gas_1000m3_h"), record.getString("status"))
        }
    }

    fun save(records: List<Record>) = synchronized(accessLock) {
        val raw = if (format == 0) buildString {
            appendLine(header)
            records.forEach { appendLine("${it.date},${it.power},${it.gas},${it.status}") }
        } else JSONArray().apply {
            records.forEach {
                put(JSONObject().put("date", it.date).put("power_mw", it.power)
                    .put("gas_1000m3_h", it.gas).put("status", it.status))
            }
        }.toString(2)
        val stream = file.startWrite()
        try {
            stream.write(raw.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }
    private companion object {
        // Навігація може відкрити новий екран під час завершення попереднього запису.
        val accessLock = Any()
    }
}

@Composable
internal fun AnalyticsScreen() {
    val context = LocalContext.current
    var format by rememberSaveable { mutableIntStateOf(0) }
    var date by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date())) }
    var power by rememberSaveable { mutableStateOf("") }
    var gas by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableIntStateOf(0) }
    var from by rememberSaveable { mutableStateOf("") }
    var until by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var chart by rememberSaveable { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<Record>()) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    val store = remember(context, format) { RecordStore(context, format) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(store, reload) {
        try {
            rows = withContext(Dispatchers.IO) { store.read() }
            loaded = true
            message = "Завантажено записів: ${rows.size}"
        } catch (failure: java.io.IOException) {
            message = "Помилка читання: ${failure.localizedMessage}"
        } catch (_: org.json.JSONException) {
            message = "Не вдалося прочитати JSON"
        } catch (_: RuntimeException) {
            currentCoroutineContext().ensureActive()
            message = "Некоректні дані в журналі"
        } finally {
            busy = false
        }
    }

    fun save(newRows: List<Record>) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.save(newRows) }
                rows = newRows
                message = "Збережено записів: ${rows.size}"
            } catch (failure: java.io.IOException) {
                message = "Помилка запису: ${failure.localizedMessage}"
            } finally {
                busy = false
            }
        }
    }

    Panel("Журнал енергоблоку") {
        Choices(formats, format) {
            if (!busy && it != format) {
                busy = true
                loaded = false
                rows = emptyList()
                format = it
            }
        }
        Field("Дата, yyyy-MM-dd", date, { date = it })
        Field("Потужність, МВт", power, { power = it }, keyboard = KeyboardType.Decimal)
        Field("Газ, тис. м³/год", gas, { gas = it }, keyboard = KeyboardType.Decimal)
        Choices(statuses, status) { status = it }
        Action("Зберегти запис", loaded && !busy) {
            val p = power.number()
            val g = gas.number()
            if (!validDate(date) || p == null || g == null || p !in 0.0..10000.0 || g !in 0.0..10000.0) {
                message = "Вкажіть коректну дату та числа від 0 до 10 000"
            } else {
                save(rows + Record(date, p, g, statuses[status]))
            }
        }
        Action("Завантажити ${formats[format]}", !busy) {
            busy = true
            loaded = false
            reload++
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotEmpty()) Text(message)
    }
    val invalidPeriod = (from.isNotEmpty() && !validDate(from)) || (until.isNotEmpty() && !validDate(until)) ||
        (from.isNotEmpty() && until.isNotEmpty() && from > until)
    val visible = if (invalidPeriod) emptyList() else rows.withIndex().filter { (_, record) ->
        (from.isEmpty() || record.date >= from) && (until.isEmpty() || record.date <= until) &&
            (statusFilter == 0 || record.status == statuses[statusFilter - 1])
    }.let { list ->
        if (sort == 0) list.sortedBy { it.value.date } else list.sortedByDescending { it.value.power }
    }
    Panel("Аналітика журналу") {
        Field("Дата від, yyyy-MM-dd", from, { from = it })
        Field("Дата до, yyyy-MM-dd", until, { until = it })
        Choices(listOf("Усі статуси") + statuses, statusFilter) { statusFilter = it }
        Choices(listOf("За датою ↑", "За потужністю ↓"), sort) { sort = it }
        Choices(listOf("Потужність", "Витрата газу"), chart) { chart = it }
        if (invalidPeriod) Text("Перевірте межі періоду", color = MaterialTheme.colorScheme.error)
        Plot(visible.map { if (chart == 0) it.value.power else it.value.gas }, visible.map { it.value.date },
            if (chart == 0) "МВт" else "тис. м³/год")
    }
    visible.forEach { (index, record) ->
        Panel("${record.date} · ${record.status}") {
            Metric("${record.power.display()} МВт")
            Text("${record.gas.display()} тис. м³/год")
            TextButton(onClick = { save(rows.filterIndexed { i, _ -> i != index }) }, enabled = loaded && !busy) {
                Text("Видалити запис")
            }
        }
    }
}
