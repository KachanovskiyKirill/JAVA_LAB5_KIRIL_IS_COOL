package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Підсумок оцінки партії товарів.
 *
 * @param processedCount    кількість оброблених товарів (&gt;= 0)
 * @param totalCatalogValue сумарна вартість (не null, &gt;= 0)
 * @param categories        категорії, що потрапили в оцінку (не null)
 */
public record PricingSummary(
        int processedCount,
        BigDecimal totalCatalogValue,
        List<String> categories
) {
    public PricingSummary {
        if (processedCount < 0) {
            throw new IllegalArgumentException("Processed count cannot be negative");
        }
        Objects.requireNonNull(totalCatalogValue, "Total catalog value required");
        if (totalCatalogValue.signum() < 0) {
            throw new IllegalArgumentException("Total catalog value cannot be negative");
        }
        Objects.requireNonNull(categories, "Categories required");
        categories = List.copyOf(categories);
    }
}
