package com.example.thermalpowerstation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import java.util.Locale

@Composable
internal fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
internal fun Field(label: String, value: String, change: (String) -> Unit,
    modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value, change, modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
internal fun Action(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, click: () -> Unit) {
    Button(click, modifier.fillMaxWidth(), enabled = enabled) { Text(label) }
}

@Composable
internal fun Choices(options: List<String>, selected: Int, select: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, option ->
            FilterChip(selected == index, { select(index) }, { Text(option) })
        }
    }
}

@Composable
internal fun Metric(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.primary)
}

internal fun Double.display(digits: Int = 1): String = String.format(Locale.forLanguageTag("uk-UA"), "%.${digits}f", this)
internal fun String.number(): Double? = trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

@Composable
internal fun Plot(values: List<Double>, labels: List<String>, unit: String) {
    if (values.isEmpty()) {
        Text("Немає даних для графіка")
        return
    }
    var selection by rememberSaveable { mutableIntStateOf(-1) }
    val index = selection.takeIf { it in values.indices } ?: values.lastIndex
    val colors = MaterialTheme.colorScheme
    val low = minOf(0.0, values.min())
    val high = values.max().coerceAtLeast(low + 0.001)
    Metric("${values[index].display()} $unit")
    Text(labels[index], style = MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(152.dp).semantics { contentDescription = "Графік, $unit" }
        .pointerInput(values.size) {
            detectTapGestures { point ->
                val pad = 10.dp.toPx()
                selection = (((point.x - pad) / (size.width - 2 * pad).coerceAtLeast(1f)) *
                    values.lastIndex + 0.5f).toInt().coerceIn(values.indices)
            }
        }) {
        val pad = 10.dp.toPx()
        val width = (size.width - 2 * pad).coerceAtLeast(1f)
        val height = size.height - 2 * pad
        fun point(i: Int) = Offset(pad + width * i / values.lastIndex.coerceAtLeast(1),
            pad + height * (1 - ((values[i] - low) / (high - low)).toFloat()))
        repeat(5) {
            val y = pad + height * it / 4
            drawLine(colors.outlineVariant, Offset(pad, y), Offset(size.width - pad, y))
        }
        for (i in 1 until values.size) drawLine(colors.primary, point(i - 1), point(i), 2.dp.toPx())
        drawCircle(colors.primary, 5.dp.toPx(), point(index))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${low.display()} $unit")
        Text("${high.display()} $unit")
    }
}
