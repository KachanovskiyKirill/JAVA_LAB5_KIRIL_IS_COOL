# Лабораторна робота №5 — Двосторонній інтероп Java 25 і Kotlin

**Дисципліна:** Технології розробки на платформі Java, КПІ ім. Ігоря Сікорського
**Тема:** бінарний і синтаксичний інтероп між Java 25 LTS та Kotlin: Java records, null-safety через JSpecify, корутини поверх віртуальних потоків, Java-friendly ABI (`@JvmStatic`, `@JvmOverloads`, `@JvmField`, `@Throws`), мультимовна збірка Gradle

| | |
|---|---|
| **Студент** | Качановський Кирило Станіславович |
| **Група** | ІО-45 |
| **Номер у списку** | 5 |
| **Залікова книжка** | 4505 |
| **Варіант** | **2** — оптимізатор динамічного каталогу та цінових стратегій |

## Зміст

- [Розрахунок варіанта](#розрахунок-варіанта)
- [Опис проєкту](#опис-проєкту)
- [Java-шар: records і null-safety](#java-шар-records-і-null-safety)
- [Kotlin-шар: корутини на віртуальних потоках](#kotlin-шар-корутини-на-віртуальних-потоках)
- [Java-friendly ABI](#java-friendly-abi)
- [Java-клієнт HybridApp](#java-клієнт-hybridapp)
- [Збірка Gradle](#збірка-gradle)
- [Запуск і тести](#запуск-і-тести)
- [Перевірка байткоду (javap)](#перевірка-байткоду-javap)
- [Структура проєкту](#структура-проєкту)

## Розрахунок варіанта

```
V = N mod 3
N = 4505
4505 = 3 · 1501 + 2   →   V = 2
```

## Опис проєкту

Двошаровий мультимовний модуль:

```
ua.kpi.comsys.java.HybridApp (Java 25-клієнт)
        │  викликає
        ▼
ua.kpi.comsys.polyglot.kotlin (Kotlin)
  ├── ProductCatalogOptimizer  — паралельна оцінка партії товарів на корутинах
  └── StoreExtensions.kt       — extension-функція storeHeader()
        │  використовує
        ▼
ua.kpi.comsys.polyglot.java (Java, @NullMarked)
  ├── ProductBatchQuery        — record із валідацією
  ├── PricingSummary           — record із валідацією
  └── JavaProductRepository    — репозиторій цін, findBasePrice() може повернути null
```

Сервіс отримує список ідентифікаторів товарів, паралельно запитує їхні базові ціни в Java-репозиторії (кожен запит — блокуюча затримка 150–250 мс), підставляє ціну за замовчуванням для невідомих товарів і повертає сумарну вартість партії.

## Java-шар: records і null-safety

**Контракт null-safety — JSpecify.** У `package-info.java` пакет позначено `@NullMarked`: усі типи non-null за замовчуванням. Єдине значення, яке може бути відсутнім, явно позначено `@Nullable`:

```java
public @Nullable BigDecimal findBasePrice(long productId)
```

Kotlin бачить цей метод як `findBasePrice(productId: Long): BigDecimal?`. Компілятор запущено з `-Xjspecify-annotations=strict`, тому без обробки `null` проєкт **не компілюється**:

```
error: initializer type mismatch: expected 'java.math.BigDecimal',
       actual '@Nullable() java.math.BigDecimal?'.
```

**Records і валідація в компактних конструкторах:**

| Record | Перевірка | Виняток |
|---|---|---|
| `ProductBatchQuery.productIds` | не `null`, без `null`-елементів; зберігається незмінна копія | `NullPointerException("Product IDs list required")` |
| `ProductBatchQuery.categoryFilter` | не `null` | `NullPointerException("Category filter required")` |
| `PricingSummary.processedCount` | `>= 0` | `IllegalArgumentException` |
| `PricingSummary.totalCatalogValue` | не `null`, `>= 0` | `NullPointerException` / `IllegalArgumentException` |
| `PricingSummary.categories` | не `null`; незмінна копія | `NullPointerException` |

**Репозиторій** `JavaProductRepository` під час створення ініціалізує каталог із 8 товарів (id 101–108). `findBasePrice()` імітує запит до бази через `Thread.sleep()` на 150–250 мс і повертає ціну або `null` для невідомого товару.

## Kotlin-шар: корутини на віртуальних потоках

```kotlin
private val LoomDispatcher: ExecutorCoroutineDispatcher =
    Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()

suspend fun calculateBatchValue(query: ProductBatchQuery, defaultPrice: BigDecimal): PricingSummary =
    coroutineScope {
        val prices = query.productIds()
            .map { id -> async(LoomDispatcher) { repository.findBasePrice(id) ?: defaultPrice } }
            .awaitAll()
        val sum = prices.fold(BigDecimal.ZERO, BigDecimal::add)
        PricingSummary(prices.size, sum, listOf(query.categoryFilter()))
    }
```

- Кожен товар обробляється в окремій корутині `async` на `LoomDispatcher`.
- Корутини виконуються у віртуальних потоках Java 25: блокуючий `Thread.sleep()` у репозиторії не займає потік ОС. Тому 6 товарів обробляються за ~250 мс замість ~1.2 с послідовно, а 1 000 товарів — за частки секунди.
- `null` з репозиторію обробляється оператором Елвіса `?:`.
- `coroutineScope` гарантує структуровану конкурентність: якщо одна підзадача впаде, решта скасовуються.
- Сервіс реалізує `AutoCloseable`: `close()` скасовує незавершені обчислення і зупиняє executor віртуальних потоків.

## Java-friendly ABI

| Механізм | Де | Що дає Java-коду |
|---|---|---|
| `CompletableFuture` | `calculateBatchValueAsync(...)` | асинхронний фасад (`future { }` з `kotlinx-coroutines`) замість `suspend`-функції |
| `@JvmOverloads` | `calculateBatchValueAsync(productIds, defaultPrice = BigDecimal.TEN)` | перевантаження `calculateBatchValueAsync(List<Long>)` — аналог параметра за замовчуванням |
| `@Throws(IllegalArgumentException::class)` | `calculateBatchValueAsync` | `throws IllegalArgumentException` у сигнатурі обох перевантажень |
| `@JvmStatic` + `@JvmOverloads` | `companion object { fun create(...) }` | `ProductCatalogOptimizer.create()` без `.Companion` |
| `@JvmField` / `const val` | `DEFAULT_PRICE`, `DEFAULT_CATEGORY` | звичайні статичні поля `ProductCatalogOptimizer.DEFAULT_PRICE` |
| extension-функція | `StoreExtensions.kt` | статичний метод `StoreExtensionsKt.storeHeader(repo)` |

Від'ємна `defaultPrice` відхиляється одразу під час виклику (до створення future), тож Java-клієнт може обробити `IllegalArgumentException` звичайним `try/catch`.

Згенерований ABI (`javap -public`):

```
public final class ua.kpi.comsys.polyglot.kotlin.ProductCatalogOptimizer implements java.lang.AutoCloseable {
  public static final java.lang.String DEFAULT_CATEGORY;
  public static final java.math.BigDecimal DEFAULT_PRICE;
  public final CompletableFuture<PricingSummary> calculateBatchValueAsync(List<Long>, BigDecimal) throws IllegalArgumentException;
  public final CompletableFuture<PricingSummary> calculateBatchValueAsync(List<Long>) throws IllegalArgumentException;
  public static final ProductCatalogOptimizer create(JavaProductRepository);
  public static final ProductCatalogOptimizer create();
  ...
}
```

## Java-клієнт HybridApp

`ua.kpi.comsys.java.HybridApp` — точка входу (`mainClass` у Gradle). Демонструє:

1. створення `JavaProductRepository`;
2. виклик Kotlin extension-функції як `StoreExtensionsKt.storeHeader(repo)`;
3. створення Kotlin-сервісу з Java-репозиторієм;
4. виклик асинхронного фасаду з параметром за замовчуванням і `future.join()`;
5. виклик із явною `defaultPrice`, обробку `IllegalArgumentException`, фабричний метод `@JvmStatic`.

Приклад виводу (`./gradlew run`):

```
=== Java 25 - Kotlin Polyglot Interop Application ===
Extension Result: << STORE: KPI-COMSYS-MAIN >>
Processed result; PricingSummary[processedCount=6, totalCatalogValue=4917.39, categories=[ALL]]
6 products processed in parallel in 289 ms
With custom default price: PricingSummary[processedCount=2, totalCatalogValue=1399.99, categories=[ALL]]
Validation error: Default price cannot be negative: -1
Factory + @JvmField default price: PricingSummary[processedCount=1, totalCatalogValue=10, categories=[ALL]]
```

## Збірка Gradle

`build.gradle.kts`:

- плагіни `java`, `application`, `kotlin("jvm")` (через Version Catalog: `alias(libs.plugins.kotlin.jvm)`), `jacoco`;
- Java toolchain 25 і `kotlin { jvmToolchain(25) }`, `jvmTarget = JVM_25` — байткод Java 25 для обох мов;
- `-Xjspecify-annotations=strict` — порушення null-контракту JSpecify є помилкою компіляції;
- залежності: `org.jspecify:jspecify`, `kotlinx-coroutines-core`, `kotlinx-coroutines-jdk8`, JUnit 5;
- `application.mainClass = "ua.kpi.comsys.java.HybridApp"`.

Версії в `gradle/libs.versions.toml`: Kotlin 2.3.0 (перша версія з підтримкою байткоду Java 25), kotlinx-coroutines 1.10.2, JSpecify 1.0.0, JUnit 5.13.4.

Kotlin компілюється першим (бачачи Java-джерела), потім `javac` компілює Java-код, який посилається на Kotlin-класи. Тому двосторонні залежності між мовами в одному модулі працюють.

## Запуск і тести

Потрібна **Java 25**: якщо її немає, Gradle завантажить JDK автоматично (плагін `foojay-resolver-convention`). Gradle встановлювати не треба — використовується Gradle Wrapper.

**Linux / macOS**

```bash
./gradlew test       # запустити тести
./gradlew build      # компіляція + тести
./gradlew run        # запустити HybridApp
```

**Windows**

```bat
gradlew.bat test
gradlew.bat run
```

Звіти після тестів:

- результати: `build/reports/tests/test/index.html`
- покриття (JaCoCo): `build/reports/jacoco/test/html/index.html`

### Що перевіряють тести

- **`ProductCatalogOptimizerTest`** (Kotlin) — сума цін, ціна за замовчуванням для невідомих товарів, порожній список, дублікати, від'ємна `defaultPrice`; паралельність (10 товарів < 1 с), виконання у віртуальних потоках, 1 000 товарів; асинхронний фасад, параметр за замовчуванням, поширення збою репозиторію через future, `close()`, фабричний метод.
- **`JavaLayerTest`** (Kotlin) — `findBasePrice()` повертає ціну або `null` (тип `BigDecimal?`), затримка 150–250 мс, extension-функція, незмінність і семантика значень records.
- **`JavaInteropTest`** (Java) — виклик Kotlin-коду з Java: `StoreExtensionsKt.storeHeader`, перевантаження від `@JvmOverloads`, `@JvmStatic` і `@JvmField` без `.Companion`, наявність `throws IllegalArgumentException` у сигнатурі (через reflection), обробка винятку, валідація records для `null`-аргументів.

## Перевірка байткоду (javap)

Після `./gradlew build`:

**Linux / macOS**

```bash
javap -v build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/*.class | grep "major version"
javap -v build/classes/java/main/ua/kpi/comsys/java/HybridApp.class | grep "major version"
```

**Windows (PowerShell)**

```powershell
Get-ChildItem build\classes\kotlin\main\ua\kpi\comsys\polyglot\kotlin\*.class | ForEach-Object { javap -v $_.FullName } | Select-String "major version"
javap -v build\classes\java\main\ua\kpi\comsys\java\HybridApp.class | Select-String "major version"
```

Очікуваний результат для кожного класу: `major version: 69` (байткод Java 25).

## Структура проєкту

```
.
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── src/
│   ├── main/
│   │   ├── java/ua/kpi/comsys/
│   │   │   ├── java/HybridApp.java
│   │   │   └── polyglot/java/
│   │   │       ├── package-info.java          # @NullMarked
│   │   │       ├── ProductBatchQuery.java
│   │   │       ├── PricingSummary.java
│   │   │       └── JavaProductRepository.java
│   │   └── kotlin/ua/kpi/comsys/polyglot/kotlin/
│   │       ├── ProductCatalogOptimizer.kt
│   │       └── StoreExtensions.kt
│   └── test/
│       ├── java/ua/kpi/comsys/java/JavaInteropTest.java
│       └── kotlin/ua/kpi/comsys/polyglot/kotlin/
│           ├── ProductCatalogOptimizerTest.kt
│           └── JavaLayerTest.kt
└── README.md
```

## Технології

Java 25 · Kotlin 2.3 · kotlinx.coroutines · Virtual Threads · JSpecify · Gradle (Kotlin DSL) з Version Catalog · JUnit 5 · JaCoCo
