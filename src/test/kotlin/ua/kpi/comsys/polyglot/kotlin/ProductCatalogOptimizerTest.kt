package ua.kpi.comsys.polyglot.kotlin

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import ua.kpi.comsys.polyglot.java.JavaProductRepository
import ua.kpi.comsys.polyglot.java.ProductBatchQuery
import java.math.BigDecimal
import java.util.Collections
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@Timeout(10)
class ProductCatalogOptimizerTest {

    private val repository = JavaProductRepository()
    private val optimizer = ProductCatalogOptimizer(repository)

    @AfterEach
    fun tearDown() {
        optimizer.close()
    }

    private fun query(vararg ids: Long) = ProductBatchQuery(ids.toList(), "ELECTRONICS")

    // ---------- calculateBatchValue (suspend) ----------

    @Test
    @DisplayName("сума цін відомих товарів, кількість і категорія")
    fun sumsKnownPrices(): Unit = runBlocking {
        val summary = optimizer.calculateBatchValue(query(101, 102, 103), BigDecimal.TEN)

        assertEquals(3, summary.processedCount())
        assertEquals(BigDecimal("2348.49"), summary.totalCatalogValue())
        assertEquals(listOf("ELECTRONICS"), summary.categories())
    }

    @Test
    @DisplayName("для невідомого товару (null з репозиторію) береться defaultPrice")
    fun unknownProductUsesDefaultPrice(): Unit = runBlocking {
        val summary = optimizer.calculateBatchValue(query(101, 999), BigDecimal("10.00"))

        assertEquals(2, summary.processedCount())
        assertEquals(BigDecimal("1309.99"), summary.totalCatalogValue())
    }

    @Test
    @DisplayName("усі товари невідомі -> сума defaultPrice")
    fun allUnknown(): Unit = runBlocking {
        val summary = optimizer.calculateBatchValue(query(1, 2, 3), BigDecimal("5"))

        assertEquals(0, BigDecimal("15").compareTo(summary.totalCatalogValue()))
    }

    @Test
    @DisplayName("порожній список -> 0 товарів і нульова сума")
    fun emptyQuery(): Unit = runBlocking {
        val summary = optimizer.calculateBatchValue(query(), BigDecimal.TEN)

        assertEquals(0, summary.processedCount())
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.totalCatalogValue()))
    }

    @Test
    @DisplayName("дублікати ідентифікаторів рахуються кожен окремо")
    fun duplicatesCounted(): Unit = runBlocking {
        val summary = optimizer.calculateBatchValue(query(104, 104), BigDecimal.TEN)

        assertEquals(2, summary.processedCount())
        assertEquals(BigDecimal("119.80"), summary.totalCatalogValue())
    }

    @Test
    @DisplayName("від'ємна defaultPrice -> IllegalArgumentException")
    fun rejectsNegativeDefaultPrice() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { optimizer.calculateBatchValue(query(101), BigDecimal("-0.01")) }
        }
    }

    // ---------- Паралельність на віртуальних потоках ----------

    @Test
    @DisplayName("10 товарів обробляються паралельно: менше 1 с (послідовно >= 1.5 с)")
    fun processesInParallel(): Unit = runBlocking {
        val start = System.nanoTime()
        optimizer.calculateBatchValue(query(101, 102, 103, 104, 105, 106, 107, 108, 109, 110), BigDecimal.TEN)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        assertTrue(elapsedMs < 1_000, "elapsed: $elapsedMs ms")
    }

    @Test
    @DisplayName("кожен запит до репозиторію виконується у віртуальному потоці")
    fun runsOnVirtualThreads(): Unit = runBlocking {
        val threads = Collections.synchronizedList(mutableListOf<Thread>())
        val recording = object : JavaProductRepository() {
            override fun findBasePrice(productId: Long): BigDecimal? {
                threads.add(Thread.currentThread())
                return super.findBasePrice(productId)
            }
        }

        ProductCatalogOptimizer(recording).use {
            it.calculateBatchValue(query(101, 102, 103), BigDecimal.TEN)
        }

        assertEquals(3, threads.size)
        assertTrue(threads.all { it.isVirtual }, "threads: $threads")
    }

    @Test
    @DisplayName("1 000 товарів обробляються за лічені секунди")
    fun scalesToThousandProducts(): Unit = runBlocking {
        val ids = (1L..1_000L).toList()

        val start = System.nanoTime()
        val summary = optimizer.calculateBatchValue(ProductBatchQuery(ids, "ALL"), BigDecimal.ONE)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        assertEquals(1_000, summary.processedCount())
        assertTrue(elapsedMs < 5_000, "elapsed: $elapsedMs ms")
    }

    // ---------- Асинхронний фасад ----------

    @Test
    @DisplayName("calculateBatchValueAsync повертає CompletableFuture з результатом")
    fun asyncFacade() {
        val summary = optimizer.calculateBatchValueAsync(listOf(101L, 102L)).get(5, TimeUnit.SECONDS)

        assertEquals(BigDecimal("2149.49"), summary.totalCatalogValue())
        assertEquals(listOf(ProductCatalogOptimizer.DEFAULT_CATEGORY), summary.categories())
    }

    @Test
    @DisplayName("параметр за замовчуванням: defaultPrice = BigDecimal.TEN")
    fun asyncDefaultPrice() {
        val summary = optimizer.calculateBatchValueAsync(listOf(999L)).get(5, TimeUnit.SECONDS)

        assertEquals(BigDecimal.TEN, summary.totalCatalogValue())
    }

    @Test
    @DisplayName("від'ємна defaultPrice відхиляється одразу, ще до створення future")
    fun asyncRejectsNegativeDefaultPriceSynchronously() {
        assertThrows(IllegalArgumentException::class.java) {
            optimizer.calculateBatchValueAsync(listOf(101L), BigDecimal("-1"))
        }
    }

    @Test
    @DisplayName("збій репозиторію -> future завершується з винятком")
    fun asyncPropagatesRepositoryFailure() {
        val failing = object : JavaProductRepository() {
            override fun findBasePrice(productId: Long): BigDecimal? =
                throw IllegalStateException("Database unavailable")
        }

        ProductCatalogOptimizer(failing).use { service ->
            val ex = assertThrows(ExecutionException::class.java) {
                service.calculateBatchValueAsync(listOf(101L)).get(5, TimeUnit.SECONDS)
            }
            assertInstanceOf(IllegalStateException::class.java, ex.cause)
        }
    }

    @Test
    @DisplayName("після close() нові обчислення не виконуються")
    fun closedServiceDoesNotCompute() {
        val service = ProductCatalogOptimizer(repository)
        service.close()

        val result = runCatching { service.calculateBatchValueAsync(listOf(101L)).get(5, TimeUnit.SECONDS) }

        assertTrue(result.isFailure)
    }

    @Test
    @DisplayName("фабричний метод companion object створює сервіс")
    fun factoryMethod() {
        ProductCatalogOptimizer.create().use { service ->
            val summary = service.calculateBatchValueAsync(listOf(103L)).get(5, TimeUnit.SECONDS)
            assertEquals(BigDecimal("199.00"), summary.totalCatalogValue())
        }
    }
}
