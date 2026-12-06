package com.example.thermalpowerstation.pw25

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.thermalpowerstation.ui.theme.ThermalPowerStationTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CalculatorScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(engine: suspend (PlantInput) -> PlantResult) {
        compose.setContent {
            ThermalPowerStationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { CalculatorScreen(engine) }
            }
        }
    }

    @Test fun submitsEditedInputAndDisplaysMockedResult() {
        var received: PlantInput? = null
        val result = CompletableDeferred<PlantResult>()
        show { input ->
            received = input
            result.await()
        }
        compose.onNodeWithTag("gas").performTextReplacement("55,5")
        compose.onNodeWithTag("calculate").performScrollTo().performClick()
        compose.onNodeWithTag("loading").assertExists()
        compose.onNodeWithTag("calculate").assertIsNotEnabled()
        // Керована тестова відповідь дає змогу перевірити стан очікування без затримок.
        compose.runOnIdle {
            assertEquals(PlantInput(55.5, 3000.0, 15.0), received)
            result.complete(PlantResult(305.0, 59.5))
        }
        compose.onNodeWithTag("power").performScrollTo().assertTextEquals("305,0 МВт")
        compose.onNodeWithTag("efficiency").performScrollTo().assertTextEquals("59,5 % ККД")
        compose.onNodeWithTag("loading").assertDoesNotExist()
    }

    @Test fun invalidInputSkipsEngine() {
        show { error("Некоректне поле не повинно запускати розрахунок") }
        compose.onNodeWithTag("gas").performTextClearance()
        compose.onNodeWithTag("calculate").performScrollTo().performClick()
        compose.onNodeWithTag("error").performScrollTo().assertTextEquals("Усі значення мають бути числами")
        compose.onNodeWithTag("power").assertDoesNotExist()
    }

    @Test fun engineValidationErrorIsVisible() {
        show { throw IllegalArgumentException("Тиск поза межами") }
        compose.onNodeWithTag("calculate").performScrollTo().performClick()
        compose.onNodeWithTag("error").performScrollTo().assertTextEquals("Тиск поза межами")
        compose.onNodeWithTag("loading").assertDoesNotExist()
    }
}
