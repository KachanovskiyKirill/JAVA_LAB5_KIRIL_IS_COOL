/**
 * Низькорівневий Java-шар: моделі даних (records) і репозиторій товарів.
 *
 * <p>{@link org.jspecify.annotations.NullMarked} робить усі типи в пакеті
 * non-null за замовчуванням. Значення, які можуть бути відсутні, явно
 * позначені {@link org.jspecify.annotations.Nullable}. Kotlin читає ці анотації
 * і показує такі типи як nullable ({@code BigDecimal?}), тож забути обробити
 * {@code null} неможливо: код не скомпілюється.
 */
@NullMarked
package ua.kpi.comsys.polyglot.java;

import org.jspecify.annotations.NullMarked;
