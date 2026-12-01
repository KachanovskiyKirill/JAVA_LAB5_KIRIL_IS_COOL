package ua.kpi.comsys.java;

import ua.kpi.comsys.polyglot.java.*;
import ua.kpi.comsys.polyglot.kotlin.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Java-клієнт, що демонструє інтероперабельність із Kotlin-модулем.
 */
public class HybridApp {

    public static void main(String[] args) {
        System.out.println("=== Java 25 - Kotlin Polyglot Interop Application ===");

        // 1. Java-репозиторій
        var repo = new JavaProductRepository();

        // 2. Kotlin extension-функція як статичний метод згенерованого класу *Kt
        String badge = StoreExtensionsKt.storeHeader(repo);
        System.out.println("Extension Result: " + badge);

        // 3. Kotlin-сервіс; AutoCloseable, тому try-with-resources
        try (var service = new ProductCatalogOptimizer(repo)) {
            List<Long> productIds = List.of(101L, 102L, 103L, 104L, 105L, 999L);

            // 4. Асинхронний фасад з параметром за замовчуванням (перевантаження від @JvmOverloads)
            long start = System.nanoTime();
            CompletableFuture<PricingSummary> future = service.calculateBatchValueAsync(productIds);
            var result = future.join();
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;

            System.out.println("Processed result; " + result);
            System.out.printf("%d products processed in parallel in %d ms%n", result.processedCount(), elapsedMs);

            // Виклик з явним defaultPrice (повна сигнатура)
            PricingSummary withCustomDefault = service
                    .calculateBatchValueAsync(List.of(101L, 999L), new BigDecimal("100.00"))
                    .join();
            System.out.println("With custom default price: " + withCustomDefault);

            // Обробка винятку, оголошеного через @Throws
            try {
                service.calculateBatchValueAsync(List.of(101L), new BigDecimal("-1"));
            } catch (IllegalArgumentException e) {
                System.out.println("Validation error: " + e.getMessage());
            }
        }

        // @JvmStatic: фабричний метод companion object без .Companion
        try (var viaFactory = ProductCatalogOptimizer.create(repo)) {
            System.out.println("Factory + @JvmField default price: "
                    + viaFactory.calculateBatchValueAsync(List.of(404L), ProductCatalogOptimizer.DEFAULT_PRICE).join());
        }
    }
}
