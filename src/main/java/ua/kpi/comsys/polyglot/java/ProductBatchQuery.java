package ua.kpi.comsys.polyglot.java;

import java.util.List;
import java.util.Objects;

/**
 * Запит на оцінку партії товарів.
 *
 * @param productIds     ідентифікатори товарів (не null, без null-елементів)
 * @param categoryFilter категорія каталогу (не null)
 */
public record ProductBatchQuery(
        List<Long> productIds,
        String categoryFilter
) {
    public ProductBatchQuery {
        Objects.requireNonNull(productIds, "Product IDs list required");
        Objects.requireNonNull(categoryFilter, "Category filter required");
        // незмінна копія; List.copyOf також відхиляє null-елементи
        productIds = List.copyOf(productIds);
    }
}
