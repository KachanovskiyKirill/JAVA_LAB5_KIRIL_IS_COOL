package ua.kpi.comsys.polyglot.kotlin

import ua.kpi.comsys.polyglot.java.JavaProductRepository

/**
 * Extension-функція для Java-класу репозиторію.
 *
 * Компілятор Kotlin генерує для цього файлу клас `StoreExtensionsKt`, тож у Java
 * функція викликається як статичний метод: `StoreExtensionsKt.storeHeader(repo)`.
 */
fun JavaProductRepository.storeHeader(): String = "<< STORE: ${getStoreLocation()} >>"
