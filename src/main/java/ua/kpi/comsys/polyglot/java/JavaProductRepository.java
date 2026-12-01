package ua.kpi.comsys.polyglot.java;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Репозиторій базових цін товарів. Імітує блокуючий запит до бази даних.
 */
public class JavaProductRepository {

    /** Мінімальна та максимальна затримка "запиту до БД", мс. */
    static final long MIN_DELAY_MS = 150;
    static final long MAX_DELAY_MS = 250;

    private final Map<Long, BigDecimal> basePrices;

    public JavaProductRepository() {
        // відомі товари каталогу, ініціалізуються під час створення репозиторію
        this.basePrices = Map.of(
                101L, new BigDecimal("1299.99"),
                102L, new BigDecimal("849.50"),
                103L, new BigDecimal("199.00"),
                104L, new BigDecimal("59.90"),
                105L, new BigDecimal("2499.00"),
                106L, new BigDecimal("15.75"),
                107L, new BigDecimal("349.00"),
                108L, new BigDecimal("89.99"));
    }

    /**
     * Повертає базову ціну товару.
     *
     * @param productId ідентифікатор товару
     * @return ціна або {@code null}, якщо товар невідомий
     */
    public @Nullable BigDecimal findBasePrice(long productId) {
        simulateIoDelay();
        return basePrices.get(productId);
    }

    public String getStoreLocation() {
        return "KPI-COMSYS-MAIN";
    }

    private static void simulateIoDelay() {
        long delay = ThreadLocalRandom.current().nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Repository request interrupted", e);
        }
    }
}
