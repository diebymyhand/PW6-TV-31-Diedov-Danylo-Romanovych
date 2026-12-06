package com.example.thermalpowerstation.pw24

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class ReportInput(val count: Int, val maxPower: Double, val minTemp: Double, val maxTemp: Double)
private data class Sample(val hour: Int, val power: Double, val gas: Double, val temp: Double)
private data class Ink(val paper: Int, val text: Int, val accent: Int, val grid: Int)

private val reportLock = Any()

/** Погодинні точки моделюються за формою добового навантаження та введеними межами. */
private fun writeReport(context: Context, input: ReportInput, ink: Ink) = synchronized(reportLock) {
    val peakHour = (input.count - 1) / 2
    val peakShape = sin(PI * peakHour / (input.count - 1))
    val samples = List(input.count) { hour ->
        val phase = PI * hour / (input.count - 1)
        val load = if (input.count == 2) hour.toDouble() else sin(phase) / peakShape
        val power = input.maxPower * (0.58 + 0.42 * load.coerceIn(0.0, 1.0))
        val temperature = input.minTemp + (input.maxTemp - input.minTemp) * (1 - cos(phase)) / 2
        Sample(hour, power, power / (9.9444 * 0.57), temperature)
    }
    val directory = context.filesDir.resolve("reports").apply { mkdirs() }
    val target = AtomicFile(directory.resolve("station-report.pdf"))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    // Системний sans-serif містить українські літери. Кольори документа походять із теми застосунку.
    paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val pdf = PdfDocument()
    try {
        fun page(number: Int, title: String, draw: ReportPage.() -> Unit) {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
            try {
                val sheet = ReportPage(page.canvas, paint, ink)
                page.canvas.drawColor(ink.paper)
                sheet.text("Газова теплова електростанція", 40f, 49f, 13f)
                sheet.text(title, 40f, 83f, 24f, ink.accent)
                sheet.text("Навчальна модель · Варіант 5 · $number / 3", 40f, 800f, 11f)
                sheet.draw()
            } finally { pdf.finishPage(page) }
        }
        page(1, "Погодинні показники") {
            val columns = listOf(44f, 133f, 264f, 417f)
            listOf("Година", "Потужність, МВт", "Газ, тис. м³/год", "Теплоносій, °C").forEachIndexed { index, label ->
                text(label, columns[index], 125f, 12f, ink.accent)
            }
            samples.forEachIndexed { index, sample ->
                val y = 150f + index * 24f
                line(40f, y - 17f, 555f, y - 17f, ink.grid)
                listOf("%02d:00".format(java.util.Locale.ROOT, sample.hour), sample.power.display(),
                    sample.gas.display(2), sample.temp.display()).forEachIndexed { column, value ->
                    text(value, columns[column], y)
                }
            }
        }
        page(2, "Профіль електричної потужності") {
            val top = 160f
            val height = 360f
            for (mark in 0..5) {
                val y = top + height * (1 - mark / 5f)
                line(105f, y, 551f, y, ink.grid)
                text((input.maxPower * mark / 5).display(), 43f, y + 4f)
            }
            fun x(hour: Int) = 105f + 446f * hour / samples.lastIndex
            fun y(power: Double) = top + height * (1 - (power / input.maxPower).toFloat())
            samples.zipWithNext().forEach { (previous, current) ->
                line(x(previous.hour), y(previous.power), x(current.hour), y(current.power), ink.accent, 2.5f)
            }
            text("МВт", 43f, 139f, 13f)
            text("00:00", 105f, 545f)
            text("%02d:00".format(java.util.Locale.ROOT, samples.lastIndex), 509f, 545f)
            text("Середня потужність: ${samples.map { it.power }.average().display()} МВт", 40f, 602f, 15f)
        }
        page(3, "Висновки та рекомендації") {
            val maximum = samples.maxBy { it.power }
            text("Пікова потужність: ${maximum.power.display()} МВт", 40f, 132f, 16f)
            text("Година піку: %02d:00".format(java.util.Locale.ROOT, maximum.hour), 40f, 158f)
            text("Температурний діапазон: ${input.minTemp.display()}–${input.maxTemp.display()} °C", 40f, 182f)
            text("Модельована витрата газу: ${samples.sumOf { it.gas }.display()} тис. м³", 40f, 206f)
            text("Режим роботи котлів і турбін", 40f, 274f, 18f, ink.accent)
            listOf(
                "1. Перед піком збільшувати навантаження поступово.",
                "2. Зіставляти температуру теплоносія з допустимим діапазоном.",
                "3. При збільшенні витрати газу перевіряти ККД і вібрацію валу.",
                "4. У години низького попиту переглядати потребу в резерві.",
                "Експлуатаційні уставки визначаються паспортом обладнання."
            ).forEachIndexed { i, line -> text(line, 40f, 313f + i * 24f, 13f) }
        }
        val output = target.startWrite()
        try {
            pdf.writeTo(output)
            target.finishWrite(output)
        } catch (failure: Exception) {
            target.failWrite(output)
            throw failure
        }
    } finally {
        pdf.close()
    }
}

private class ReportPage(private val canvas: android.graphics.Canvas, private val paint: Paint, private val ink: Ink) {
    fun text(value: String, x: Float, y: Float, size: Float = 12f, color: Int = ink.text) {
        paint.color = color
        paint.textSize = size
        canvas.drawText(value, x, y, paint)
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float = 0.7f) {
        paint.color = color
        paint.strokeWidth = width
        canvas.drawLine(x1, y1, x2, y2, paint)
    }
}

@Composable
internal fun ReportScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val ink = Ink(colors.surface.toArgb(), colors.onSurface.toArgb(), colors.primary.toArgb(),
        colors.outlineVariant.toArgb())
    var count by rememberSaveable { mutableStateOf("24") }
    var power by rememberSaveable { mutableStateOf("260") }
    var minTemp by rememberSaveable { mutableStateOf("72") }
    var maxTemp by rememberSaveable { mutableStateOf("105") }
    var message by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val file: File = remember(context) { context.filesDir.resolve("reports/station-report.pdf") }
    var generated by remember { mutableStateOf(false) }
    LaunchedEffect(file) { generated = withContext(Dispatchers.IO) { file.isFile } }

    Panel("Параметри тристорінкового звіту") {
        Field("Погодинні точки (2–24)", count, { count = it }, keyboard = KeyboardType.Number)
        Field("Максимальна потужність, МВт", power, { power = it }, keyboard = KeyboardType.Decimal)
        Field("Мінімальна температура, °C", minTemp, { minTemp = it }, keyboard = KeyboardType.Decimal)
        Field("Максимальна температура, °C", maxTemp, { maxTemp = it }, keyboard = KeyboardType.Decimal)
        Action("Створити PDF", !busy) {
            val n = count.toIntOrNull()
            val p = power.number()
            val low = minTemp.number()
            val high = maxTemp.number()
            if (n == null || n !in 2..24 || p == null || p !in 0.1..10000.0 ||
                low == null || high == null || low !in 0.0..500.0 || high !in low..500.0) {
                message = "Вкажіть 2–24 точки, 0,1–10 000 МВт і впорядковані температури від 0 до 500 °C"
            } else {
                busy = true
                message = ""
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { writeReport(context, ReportInput(n, p, low, high), ink) }
                        generated = true
                        message = "Звіт створено · 3 сторінки"
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        message = "Помилка створення PDF: ${failure.localizedMessage}"
                    } finally { busy = false }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (generated) Action("Відкрити PDF", !busy) {
            if (!openStationFile(context, file, "application/pdf")) message = "Потрібен застосунок для перегляду PDF"
        }
        if (message.isNotEmpty()) Text(message)
    }
}
