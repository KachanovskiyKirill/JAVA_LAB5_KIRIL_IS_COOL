package ua.kpi.comsys.polyglot.kotlin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import ua.kpi.comsys.polyglot.java.JavaProductRepository
import ua.kpi.comsys.polyglot.java.PricingSummary
import ua.kpi.comsys.polyglot.java.ProductBatchQuery
import java.math.BigDecimal

class JavaLayerTest {

    private val repository = JavaProductRepository()

    @Test
    @DisplayName("репозиторій: відомий товар -> ціна, невідомий -> null")
    fun repositoryReturnsPriceOrNull() {
        // тип BigDecimal? — Kotlin бачить @Nullable з JSpecify
        val known: BigDecimal? = repository.findBasePrice(101)
        val unknown: BigDecimal? = repository.findBasePrice(999)

        assertEquals(BigDecimal("1299.99"), known)
        assertNull(unknown)
    }

    @Test
    @DisplayName("репозиторій імітує затримку 150–250 мс")
    fun repositoryDelay() {
        val start = System.nanoTime()
        repository.findBasePrice(101)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        assertTrue(elapsedMs in 145..600, "elapsed: $elapsedMs ms")
    }

    @Test
    @DisplayName("extension-функція storeHeader")
    fun storeHeaderExtension() {
        assertEquals("<< STORE: KPI-COMSYS-MAIN >>", repository.storeHeader())
    }

    @Test
    @DisplayName("ProductBatchQuery зберігає незмінну копію списку")
    fun productBatchQueryIsImmutable() {
        val ids = mutableListOf(1L, 2L)
        val query = ProductBatchQuery(ids, "ALL")
        ids.add(3L)

        assertEquals(listOf(1L, 2L), query.productIds())
        assertThrows(UnsupportedOperationException::class.java) {
            (query.productIds() as MutableList<Long>).add(4L)
        }
    }

    @Test
    @DisplayName("records мають семантику значень")
    fun recordsAreValueObjects() {
        assertEquals(ProductBatchQuery(listOf(1L), "A"), ProductBatchQuery(listOf(1L), "A"))
        assertEquals(
            PricingSummary(1, BigDecimal.TEN, listOf("A")),
            PricingSummary(1, BigDecimal.TEN, listOf("A")))
    }
}
