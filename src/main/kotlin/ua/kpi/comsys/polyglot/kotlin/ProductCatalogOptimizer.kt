package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.future
import ua.kpi.comsys.polyglot.java.JavaProductRepository
import ua.kpi.comsys.polyglot.java.PricingSummary
import ua.kpi.comsys.polyglot.java.ProductBatchQuery

/**
 * Kotlin-сервіс оцінки партій товарів.
 *
 * Ціни запитуються в Java-репозиторії паралельно: кожен товар обробляється в окремій
 * корутині (`async`), а корутини виконуються на диспатчері поверх віртуальних потоків
 * Java 25. Блокуючий `Thread.sleep()` у репозиторії займає лише віртуальний потік,
 * тому N товарів обробляються приблизно за час одного запиту.
 *
 * Сервіс тримає власний executor, тому реалізує [AutoCloseable].
 */
class ProductCatalogOptimizer(
    private val repository: JavaProductRepository
) : AutoCloseable {

    /** Диспатчер корутин поверх віртуальних потоків Java (Project Loom). */
    private val LoomDispatcher: ExecutorCoroutineDispatcher =
        Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()

    /** Область для асинхронного фасаду; SupervisorJob ізолює збої окремих викликів. */
    private val facadeScope = CoroutineScope(SupervisorJob() + LoomDispatcher + CoroutineName("catalog-optimizer"))

    /**
     * Паралельно отримує ціни всіх товарів запиту й підсумовує їх.
     * Для невідомих товарів (репозиторій повертає `null`) використовується [defaultPrice].
     *
     * @throws IllegalArgumentException якщо [defaultPrice] від'ємна
     */
    suspend fun calculateBatchValue(
        query: ProductBatchQuery,
        defaultPrice: BigDecimal
    ): PricingSummary = coroutineScope {
        requireValidDefaultPrice(defaultPrice)

        val prices: List<BigDecimal> = query.productIds()
            .map { id ->
                async(LoomDispatcher) {
                    // findBasePrice повертає BigDecimal? (@Nullable у Java):
                    // без оператора Елвіса код не скомпілюється
                    repository.findBasePrice(id) ?: defaultPrice
                }
            }
            .awaitAll()

        val sum = prices.fold(BigDecimal.ZERO, BigDecimal::add)

        PricingSummary(prices.size, sum, listOf(query.categoryFilter()))
    }

    /**
     * Java-friendly асинхронний фасад над [calculateBatchValue].
     *
     * - `@JvmOverloads` генерує перевантаження `calculateBatchValueAsync(List<Long>)`
     *   для Java, де немає параметрів за замовчуванням;
     * - `@Throws` додає `throws IllegalArgumentException` у сигнатуру методу.
     *
     * Некоректні аргументи відхиляються одразу, до створення future.
     *
     * @throws IllegalArgumentException якщо [defaultPrice] від'ємна
     */
    @JvmOverloads
    @Throws(IllegalArgumentException::class)
    fun calculateBatchValueAsync(
        productIds: List<Long>,
        defaultPrice: BigDecimal = BigDecimal.TEN
    ): CompletableFuture<PricingSummary> {
        requireValidDefaultPrice(defaultPrice)
        val query = ProductBatchQuery(productIds, DEFAULT_CATEGORY)

        return facadeScope.future { calculateBatchValue(query, defaultPrice) }
    }

    /** Скасовує незавершені обчислення і зупиняє executor віртуальних потоків. */
    override fun close() {
        facadeScope.cancel()
        LoomDispatcher.close()
    }

    private fun requireValidDefaultPrice(defaultPrice: BigDecimal) {
        require(defaultPrice.signum() >= 0) { "Default price cannot be negative: $defaultPrice" }
    }

    companion object {
        /** Категорія для запитів, сформованих через асинхронний фасад. */
        const val DEFAULT_CATEGORY: String = "ALL"

        /** Ціна за замовчуванням; `@JvmField` — звичайне статичне поле для Java. */
        @JvmField
        val DEFAULT_PRICE: BigDecimal = BigDecimal.TEN

        /**
         * Фабричний метод. Завдяки `@JvmStatic` у Java викликається як
         * `ProductCatalogOptimizer.create()`, без `.Companion`.
         */
        @JvmStatic
        @JvmOverloads
        fun create(repository: JavaProductRepository = JavaProductRepository()): ProductCatalogOptimizer =
            ProductCatalogOptimizer(repository)
    }
}
