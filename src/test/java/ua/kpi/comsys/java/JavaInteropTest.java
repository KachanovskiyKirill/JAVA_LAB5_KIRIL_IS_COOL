package ua.kpi.comsys.java;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.kpi.comsys.polyglot.java.JavaProductRepository;
import ua.kpi.comsys.polyglot.java.PricingSummary;
import ua.kpi.comsys.polyglot.java.ProductBatchQuery;
import ua.kpi.comsys.polyglot.kotlin.ProductCatalogOptimizer;
import ua.kpi.comsys.polyglot.kotlin.StoreExtensionsKt;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Перевіряє, що Kotlin-модуль зручно викликається з Java (Java-friendly ABI).
 */
class JavaInteropTest {

    @Test
    @DisplayName("extension-функція викликається як статичний метод StoreExtensionsKt")
    void extensionAsStaticMethod() {
        assertEquals("<< STORE: KPI-COMSYS-MAIN >>", StoreExtensionsKt.storeHeader(new JavaProductRepository()));
    }

    @Test
    @DisplayName("@JvmOverloads: виклик з Java без другого параметра (defaultPrice = 10)")
    void overloadWithDefaultArgument() {
        try (var service = new ProductCatalogOptimizer(new JavaProductRepository())) {
            CompletableFuture<PricingSummary> future = service.calculateBatchValueAsync(List.of(101L, 999L));

            assertEquals(new BigDecimal("1309.99"), future.join().totalCatalogValue());
        }
    }

    @Test
    @DisplayName("повна сигнатура з явним defaultPrice")
    void fullSignature() {
        try (var service = new ProductCatalogOptimizer(new JavaProductRepository())) {
            PricingSummary summary = service.calculateBatchValueAsync(List.of(999L), new BigDecimal("42")).join();

            assertEquals(new BigDecimal("42"), summary.totalCatalogValue());
        }
    }

    @Test
    @DisplayName("@JvmStatic і @JvmField: доступ без .Companion")
    void staticAccessWithoutCompanion() {
        try (var service = ProductCatalogOptimizer.create()) {
            PricingSummary summary = service
                    .calculateBatchValueAsync(List.of(999L), ProductCatalogOptimizer.DEFAULT_PRICE)
                    .join();

            assertEquals(BigDecimal.TEN, summary.totalCatalogValue());
            assertEquals(List.of(ProductCatalogOptimizer.DEFAULT_CATEGORY), summary.categories());
        }
    }

    @Test
    @DisplayName("@Throws: IllegalArgumentException оголошено в сигнатурі обох перевантажень")
    void throwsClauseIsGenerated() throws NoSuchMethodException {
        Method shortForm = ProductCatalogOptimizer.class.getMethod("calculateBatchValueAsync", List.class);
        Method fullForm = ProductCatalogOptimizer.class.getMethod(
                "calculateBatchValueAsync", List.class, BigDecimal.class);

        assertTrue(Arrays.asList(shortForm.getExceptionTypes()).contains(IllegalArgumentException.class));
        assertTrue(Arrays.asList(fullForm.getExceptionTypes()).contains(IllegalArgumentException.class));
    }

    @Test
    @DisplayName("некоректна defaultPrice -> IllegalArgumentException у Java-коді")
    void exceptionReachesJava() {
        try (var service = ProductCatalogOptimizer.create()) {
            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.calculateBatchValueAsync(List.of(101L), new BigDecimal("-5")));

            assertTrue(ex.getMessage().contains("cannot be negative"));
        }
    }

    // ---------- Валідація records ----------

    @Test
    @DisplayName("ProductBatchQuery: null-аргументи відхиляються компактним конструктором")
    void productBatchQueryValidation() {
        NullPointerException nullIds = assertThrows(NullPointerException.class,
                () -> new ProductBatchQuery(null, "ALL"));
        NullPointerException nullCategory = assertThrows(NullPointerException.class,
                () -> new ProductBatchQuery(List.of(1L), null));

        assertEquals("Product IDs list required", nullIds.getMessage());
        assertEquals("Category filter required", nullCategory.getMessage());
        assertThrows(NullPointerException.class, () -> new ProductBatchQuery(Arrays.asList(1L, null), "ALL"));
    }

    @Test
    @DisplayName("PricingSummary: некоректні значення відхиляються")
    void pricingSummaryValidation() {
        assertThrows(IllegalArgumentException.class, () -> new PricingSummary(-1, BigDecimal.ONE, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new PricingSummary(1, new BigDecimal("-1"), List.of()));
        assertThrows(NullPointerException.class, () -> new PricingSummary(1, null, List.of()));
        assertThrows(NullPointerException.class, () -> new PricingSummary(1, BigDecimal.ONE, null));
    }
}
