package com.example.thermalpowerstation.pw25

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PlantInput(val gas: Double, val pressure: Double, val temperature: Double)
internal data class PlantResult(val power: Double, val efficiency: Double)

/** Навчальна модель: теплова потужність газу × ККД з поправками на тиск і температуру. */
internal fun calculate(input: PlantInput): PlantResult {
    require(input.gas in 0.0..250.0) { "Витрата газу має бути від 0 до 250 тис. м³/год" }
    require(input.pressure in 100.0..8000.0) { "Тиск має бути від 100 до 8000 кПа" }
    require(input.temperature in -50.0..60.0) { "Температура має бути від −50 до 60 °C" }
    if (input.gas == 0.0) return PlantResult(0.0, 0.0)
    val pressureFactor = (input.pressure / 3000.0).coerceIn(0.70, 1.05)
    val temperatureFactor = 1.0 - 0.003 * (input.temperature - 15.0)
    val efficiency = (0.57 * pressureFactor * temperatureFactor).coerceIn(0.0, 0.65)
    val thermalPower = input.gas * 1000.0 * 35.8 / 3600.0
    return PlantResult(thermalPower * efficiency, 100.0 * efficiency)
}

// Диспетчер можна підмінити в тестах, а скасування залишається прив'язаним до екрана.
internal suspend fun calculateAsync(input: PlantInput, dispatcher: CoroutineDispatcher = Dispatchers.Default) =
    withContext(dispatcher) { calculate(input) }

@Composable
internal fun CalculatorScreen(engine: suspend (PlantInput) -> PlantResult = { calculateAsync(it) }) {
    var gas by rememberSaveable { mutableStateOf("42") }
    var pressure by rememberSaveable { mutableStateOf("3000") }
    var temperature by rememberSaveable { mutableStateOf("15") }
    var power by rememberSaveable { mutableStateOf<Double?>(null) }
    var efficiency by rememberSaveable { mutableStateOf<Double?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Panel("Прогноз параметрів блоку") {
        Field("Газ, тис. м³/год", gas, { gas = it }, Modifier.testTag("gas"), KeyboardType.Decimal)
        Field("Тиск, кПа", pressure, { pressure = it }, Modifier.testTag("pressure"), KeyboardType.Decimal)
        Field("Температура, °C", temperature, { temperature = it }, Modifier.testTag("temperature"))
        Action("Розрахувати", !busy, Modifier.testTag("calculate")) {
            val g = gas.number()
            val p = pressure.number()
            val t = temperature.number()
            error = null
            power = null
            efficiency = null
            if (g == null || p == null || t == null) {
                error = "Усі значення мають бути числами"
            } else {
                busy = true
                scope.launch {
                    try {
                        val input = PlantInput(g, p, t)
                        val result = engine(input)
                        power = result.power
                        efficiency = result.efficiency
                    } catch (invalid: IllegalArgumentException) {
                        error = invalid.message
                    } finally {
                        busy = false
                    }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("loading"))
        error?.let { Text(it, Modifier.testTag("error"), color = MaterialTheme.colorScheme.error) }
    }
    power?.let { p ->
        Panel("Результат навчальної моделі") {
            Metric("${p.display()} МВт", Modifier.testTag("power"))
            Metric("${efficiency?.display()} % ККД", Modifier.testTag("efficiency"))
        }
    }
}
