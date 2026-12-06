package com.example.thermalpowerstation.pw25

import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlantCalculationTest {
    private val nominal = PlantInput(42.0, 3000.0, 15.0)

    @Test fun nominalFormulaUsesGasHeatAndEfficiency() {
        val result = calculate(nominal)
        assertEquals(238.07, result.power, 0.0001)
        assertEquals(57.0, result.efficiency, 0.0001)
        assertEquals(2 * result.power, calculate(nominal.copy(gas = 84.0)).power, 0.0001)
    }

    @Test fun temperatureAndPressureChangeEfficiency() {
        assertEquals(52.725, calculate(nominal.copy(temperature = 40.0)).efficiency, 0.0001)
        assertEquals(45.6, calculate(nominal.copy(pressure = 2400.0)).efficiency, 0.0001)
        assertEquals(39.9, calculate(nominal.copy(pressure = 100.0)).efficiency, 0.0001)
        assertEquals(59.85, calculate(nominal.copy(pressure = 8000.0)).efficiency, 0.0001)
    }

    @Test fun zeroGasAndExtremeAcceptedValues() {
        assertEquals(PlantResult(0.0, 0.0), calculate(nominal.copy(gas = 0.0)))
        val maximum = calculate(PlantInput(250.0, 8000.0, -50.0))
        assertEquals(65.0, maximum.efficiency, 0.0001)
        assertEquals(1615.972222, maximum.power, 0.0001)
        assertTrue(calculate(PlantInput(250.0, 100.0, 60.0)).power > 0.0)
    }

    @Test fun rejectsValuesOutsideEveryDomain() {
        listOf(
            nominal.copy(gas = -1.0), nominal.copy(gas = 250.1), nominal.copy(gas = Double.MAX_VALUE),
            nominal.copy(pressure = 0.0), nominal.copy(pressure = -1.0), nominal.copy(pressure = 8000.1),
            nominal.copy(temperature = -50.1), nominal.copy(temperature = 60.1),
            nominal.copy(gas = Double.NaN), nominal.copy(pressure = Double.POSITIVE_INFINITY),
            nominal.copy(temperature = Double.NEGATIVE_INFINITY)
        ).forEach { input -> assertThrows(IllegalArgumentException::class.java) { calculate(input) } }
    }

    @Test fun asynchronousCalculationReturnsResultAndPropagatesInputError() {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { worker ->
            runBlocking {
                assertEquals(calculate(nominal), calculateAsync(nominal, worker))
                val invalid = runCatching { calculateAsync(nominal.copy(gas = -1.0), worker) }
                assertTrue(invalid.exceptionOrNull() is IllegalArgumentException)
            }
        }
    }

    @Test fun cancellingQueuedCalculationPreventsResult() = runBlocking {
        // Відтворюємо скасування після передачі роботи диспетчеру, але до початку обчислення.
        val queued = ArrayDeque<Runnable>()
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queued.addLast(block)
            }
        }
        val job = async(start = CoroutineStart.UNDISPATCHED) { calculateAsync(nominal, dispatcher) }
        assertEquals(1, queued.size)
        job.cancel()
        queued.removeFirst().run()
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(queued.isEmpty())
    }
}
