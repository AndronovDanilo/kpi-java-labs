# Лабораторні роботи з курсу «Розробка програмного забезпечення на платформі Java»

## Інформація про студента
- **Студент:** Андронов Данило
- **Група:** ІС-43
- **Порядковий номер у списку групи:** 1
- **Розрахунок варіанта:**
  $$V = N \bmod 3 = 1 \bmod 3 = 1$$
- **Загальний варіант для всіх робіт:** **Варіант 1**

---

## Структура репозиторію

Проєкт організовано як єдиний модуль із розподілом завдань за офіційними пакетами кафедри:

```
src/
├── main/java/ua/kpi/comsys/
│   ├── dop/                     # Лабораторна робота №1: Data-Oriented Programming
│   │   ├── Transaction.java     # Sealed interface
│   │   ├── Deposit.java         # Record
│   │   ├── Withdrawal.java      # Record
│   │   ├── Transfer.java        # Record
│   │   └── TransactionProcessor.java # Switch pattern matching + Text Blocks
│   ├── collections/             # Лабораторна робота №2: Collections Framework
│   │   └── ActionHistoryManager.java # LIFO Deque з обмеженням ємності maxCapacity
│   ├── streams/                 # Лабораторна робота №3: Stream API & Gatherers
│   │   ├── SensorMetric.java    # IoT Metric Record
│   │   └── TelemetryStreamAnalyzer.java # Short-circuiting + Custom Stream Gatherer
│   ├── vthreads/                # Лабораторна робота №4: Virtual Threads & Benchmarking
│   │   ├── SensorQuery.java                     # Запит телеметрії з валідацією полів
│   │   ├── SensorPing.java                      # Відповідь репліки
│   │   ├── TelemetryReport.java                 # Підсумковий звіт (traceId, latency)
│   │   ├── NetworkTelemetryAggregator.java      # Інтерфейс сервісу опитування реплік
│   │   ├── ReplicaClient.java                   # Контракт клієнта репліки
│   │   ├── SimulatedReplicaClient.java          # Симулятор блокуючого I/O [100, 600] мс
│   │   ├── TelemetryAggregationException.java   # Контрольований виняток при збої реплік
│   │   ├── TelemetrySupport.java                # Загальні хелпери валідації та скасування
│   │   ├── ThreadPoolTelemetryAggregator.java   # Реалізація на ThreadPoolExecutor(10)
│   │   ├── CompletableFutureTelemetryAggregator.java # Реалізація на CompletableFuture
│   │   ├── VirtualThreadTelemetryAggregator.java     # Реалізація на Virtual Threads
│   │   └── PerformanceBenchmarkMain.java        # Бенчмарк (1 000 warm-up + 10 000 запитів)
│   ├── polyglot/java/           # Лабораторна робота №5: Java-контракти та JSpecify Null-Safety
│   │   ├── package-info.java                    # Контракт пакета @NullMarked (JSpecify)
│   │   ├── LogChunkRequest.java                 # Record із валідацією меж чанків
│   │   ├── LogAnalysisReport.java               # Record із підсумком помилок і попереджень
│   │   └── JavaServerLogRepository.java         # Блокуючий репозиторій із @Nullable fetchLogChunk
│   └── java/                    # Лабораторна робота №5: Java 25 клієнтський додаток
│       └── HybridApp.java                       # Точка входу (application mainClass)
├── main/kotlin/ua/kpi/comsys/polyglot/kotlin/   # Лабораторна робота №5: Kotlin-модуль
│   ├── LogRepositoryExtensions.kt               # Extension-функція clusterBadge() (*Kt)
│   └── ServerTelemetryProcessor.kt              # Корутини на LoomDispatcher + ABI-фасад
├── test/java/ua/kpi/comsys/
│   ├── dop/
│   │   └── TransactionProcessorTest.java       # 39 юніт-тестів
│   ├── collections/
│   │   └── ActionHistoryManagerTest.java       # 19 юніт-тестів
│   ├── streams/
│   │   └── TelemetryStreamAnalyzerTest.java    # 23 юніт-тести з @Timeout(2)
│   ├── vthreads/
│   │   ├── SensorTelemetryDomainTest.java      # 31 юніт-тест контрактів і валідації
│   │   ├── TelemetryAggregatorsTest.java       # 21 юніт-тест 3 реалізацій і скасування
│   │   └── PerformanceBenchmarkTest.java       # 5 юніт-тестів метрик і стійкості
│   └── polyglot/
│       └── JavaPolyglotContractsTest.java      # 14 юніт-тестів Java-Kotlin ABI та JSpecify
└── test/kotlin/ua/kpi/comsys/polyglot/kotlin/
    └── ServerTelemetryProcessorTest.kt         # 4 юніт-тести корутин, LoomDispatcher і скасування
```

---

## Опис лабораторних робіт

### Лабораторна робота №1: Сучасні можливості Java та підхід Data-Oriented Programming (DOP)
- **Варіант V = 1:** «Фінансова система транзакцій»
- **Реалізація:**
  - `sealed interface Transaction permits Deposit, Withdrawal, Transfer`
  - Незмінні записи `Deposit`, `Withdrawal`, `Transfer` із валідацією полів та додатних сум у компактних конструкторах.
  - Клас `TransactionProcessor` з вичерпним `switch expression` (pattern matching без `default`) та форматуванням результату за шаблоном через Text Blocks (`"""`).
  - Покриття тестами: 39 тестів (валідація, граничні випадки, коректність форматування, обробка `null`).

### Лабораторна робота №2: Збірка проєкту за допомогою Gradle та робота з Java Collections Framework
- **Варіант V = 1:** «Менеджер історії дій з обмеженням ємності»
- **Реалізація:**
  - Клас `ActionHistoryManager(int maxCapacity)` на базі двонаправленої черги `java.util.Deque` (`ArrayDeque`).
  - Дисципліна LIFO: `performAction()`, `undo()`, `peekRecentAction()`.
  - Автоматичне витіснення найстарішої дії при перевищенні `maxCapacity`.
  - Метод `getHistory()` повертає захисну копію списку без мутації внутрішнього стану.
  - Покриття тестами: 19 тестів (валідація ємності, LIFO-порядок, витіснення за лімітом, захисне копіювання, очищення).

### Лабораторна робота №3: Stream API, Optionals та кастомні Stream Gatherers
- **Варіант V = 1:** «Телеметрія IoT-пристроїв у реальному часі»
- **Реалізація:**
  - Робота з нескінченними потоками (`Stream.generate`) без блокування програми.
  - `findFirstAnomaly(Stream, targetDeviceId, criticalThreshold)`: ефективне коротке замикання через `findFirst()` з поверненням безпечного `Optional`.
  - `streamActiveMetrics(Stream, normalThreshold, maxCount)`: ледачий пропуск через `dropWhile()` та обмеження вибірки через `limit()`.
  - `calculateMovingAverages(Stream, metricType, windowSize, outputLimit)`: реалізація **кастомного послідовного Stream Gatherer** (`Gatherer.ofSequential`) зі збереженням внутрішнього вікна (`windowSize`) для динамічного розрахунку ковзного середнього.
  - Тести захищені таймаутами `@Timeout(2)` проти нескінченного зависання.

### Лабораторна робота №4: Високопродуктивні сервіси на віртуальних потоках
- **Варіант V = 1:** «Симулятор телеметрії та опитувач IoT-пристроїв»
- **Реалізація (`ua.kpi.comsys.vthreads`):**
  - Незмінні записи `SensorQuery`, `SensorPing`, `TelemetryReport` та інтерфейс `NetworkTelemetryAggregator`. У `SensorQuery` перевіряються шаблон `DEV-[A-Z0-9]{4,8}` і множина метрик `{"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"}` (при порушенні або `null` викидається `IllegalArgumentException`).
  - Симулятор `SimulatedReplicaClient` імітує блокуюче I/O очікування тривалістю `[100, 600]` мс для трьох реплік (`Replica-A`, `Replica-B`, `Replica-C`) і підтримує параметр імовірності I/O-збою (за замовчуванням `0.0`).
  - Реалізовано три підходи паралельного опитування з негайним скасуванням повільніших реплік (`cancel(true)` / переривання потоку) після першої успішної відповіді та обробкою часткових і повних збоїв I/O без `synchronized` блоків:
    - `ThreadPoolTelemetryAggregator`: фіксований пул `ThreadPoolExecutor` на 10 платформних потоків за замовчуванням і `ExecutorCompletionService`.
    - `CompletableFutureTelemetryAggregator`: асинхронний запуск через `CompletableFuture.supplyAsync()` на `ForkJoinPool.commonPool()` із перегонами до першого успішного результату та `ReentrantLock`-координацією переривання повільніших задач.
    - `VirtualThreadTelemetryAggregator`: `Executors.newVirtualThreadPerTaskExecutor()` у `try-with-resources` з `ExecutorCompletionService` без витоків потоків.
  - Покриття тестами: 57 юніт-тестів (валідація запитів і звітів, діапазони генерації метрик, вибір найшвидшої репліки, реальне переривання повільних задач, стійкість при падінні 1–2 реплік, `TelemetryAggregationException` при відмові всіх 3 реплік, обробка переривання потоку виклику, розрахунок перцентилів).

#### Порівняльний аналіз бенчмарку (1 000 warm-up + 10 000 запитів)
Заміри виконано у `PerformanceBenchmarkMain` на Java 25.0.5.1 LTS (`12` логічних процесорів, затримка кожної з 3 реплік `[100, 600]` мс, `0%` збоїв I/O, віртуальний драйвер навантаження щоб уникнути thread-starvation deadlock із пулом на 10 потоків):

| Підхід | Час виконання, мс | Throughput, ops/sec | p50, мс | p95, мс | p99, мс | Peak OS Threads | Heap Usage, MB |
|---|---|---|---|---|---|---|---|
| `ThreadPoolExecutor (10)` | 673 802 | 14.84 | 336 263.29 | 640 873.65 | 667 057.47 | 30 | 60.00 |
| `CompletableFuture (commonPool)` | 399 173 | 25.05 | 159 722.94 | 368 907.66 | 393 274.79 | 32 | 55.88 |
| `Virtual Threads` | 786 | 12 718.60 | 213.88 | 425.44 | 496.76 | 21 | 160.88 |

- **Пропускна здатність і черги:** на фіксованому пулі з 10 потоків ОС блокуюче очікування швидко насичує всі потоки, тому 10 000 запитів виконуються за 673 802 мс (`14.84 ops/sec`) із медіанною затримкою очікування в черзі `p50 = 336 263.29 мс`. У `CompletableFuture` на `ForkJoinPool.commonPool()` (11 робочих потоків на 12 ядрах) блокуючі `Thread.sleep()` так само утримують платформні потоки, що дає `25.05 ops/sec` (`p50 = 159 722.94 мс`).
- **Перевага віртуальних потоків:** `VirtualThreadTelemetryAggregator` знімає обмеження кількості одночасно очікуючих I/O-задач (unmount віртуальних потоків із carrier-потоків під час сну). Усі 10 000 запитів завершилися за `786 мс` (`12 718.60 ops/sec` — у `857` разів швидше за `ThreadPoolExecutor(10)` і у `508` разів швидше за `CompletableFuture`), при цьому `p50 = 213.88 мс` і `p99 = 496.76 мс` відповідають чистій затримці найшвидшої з 3 реплік без черги.
- **Потоки ОС і пам'ять:** пікова кількість платформних потоків ОС у `Virtual Threads` становила `21` проти `30–32` у пулах платформних потоків. Споживання Heap після завершення серії зросло до `160.88 MB` (проти `55.88–60.00 MB`) через одночасне розміщення стану 10 000 активних запитів у пам'яті до запуску GC.
- **Чутливість до розміру пулу:** додатковий тест на 120 запитах із фіксованою затримкою `35 мс` показав `111.20 ops/sec` (`1 079 мс`) для `ThreadPool(10)` і `472.22 ops/sec` (`254 мс`) для `ThreadPool(50)` — збільшення пулу у 5 разів прискорило обробку в `4.25` раза, що підтверджує лінійну залежність класичної моделі від кількості потоків ОС на I/O-навантаженні.

### Лабораторна робота №5: Kotlin модуль та асинхронний ABI-інтероп
- **Варіант V = 1:** «Аналітика розподілених логів та телеметрії вузлів»
- **Реалізація:**
  - **Шар Java 25 і JSpecify (`ua.kpi.comsys.polyglot.java`):**
    - `package-info.java` позначає пакет анотацією `@NullMarked` (`org.jspecify:jspecify:1.0.0`), завдяки чому всі параметри та результати є non-null за замовчуванням для компілятора Kotlin (`2.4.21`).
    - Незмінні записи `LogChunkRequest(String serverId, int startChunk, int endChunk)` (перевірка `Objects.requireNonNull(serverId, "Server ID required")` і `startChunk < 0 || endChunk < startChunk` → `IllegalArgumentException("Invalid chunk boundaries")`) та `LogAnalysisReport(String serverId, int totalErrors, int totalWarnings, long durationMs)`.
    - Репозиторій `JavaServerLogRepository`: `fetchLogChunk(String serverId, int chunkIndex)` позначено `@Nullable` (імітація блокуючого I/O `150–250` мс за замовчуванням, повернення `null` для відсутніх чанків або невідомих серверів) і `getClusterRegion()` → `"EU-WEST-COMSYS"`.
  - **Шар Kotlin Coroutines та Java-friendly ABI (`ua.kpi.comsys.polyglot.kotlin`):**
    - `LogRepositoryExtensions.kt`: extension-функція `JavaServerLogRepository.clusterBadge()` компілюється у статичний метод `LogRepositoryExtensionsKt.clusterBadge(JavaServerLogRepository)`.
    - `ServerTelemetryProcessor.kt`: диспатчер `LoomDispatcher` поверх `Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()`, `suspend fun analyzeServerLogs(request)` з паралельними `async(LoomDispatcher)` + `runInterruptible` + `.awaitAll()` та безпечним fallback `?: ""` для `@Nullable` результатів репозиторію (видалення `?: ""` спричиняє помилку компіляції `compileKotlin` через JSpecify).
    - Фасад `analyzeLogsAsync(serverId, startChunk = 0, endChunk = 5)` розмічений `@JvmOverloads` (3 перевантаження у байткоді), `@Throws(IOException::class)` (контракт checked `IOException` при порожньому/пробільному `serverId`) і повертає `CompletableFuture<LogAnalysisReport>` через `scope.future(LoomDispatcher)`. Фабричний метод `create(repository)` у `companion object` розмічений `@JvmStatic`.
  - **Java 25 клієнт (`ua.kpi.comsys.java.HybridApp`):** демонструє статичний виклик `LogRepositoryExtensionsKt.clusterBadge(repo)`, створення сервісу через `ServerTelemetryProcessor.create(repo)`, виклик перевантажень `analyzeLogsAsync(...)` з обробкою `IOException` та очікування `CompletableFuture.join()`.
  - **Покриття тестами:** 18 юніт-тестів JUnit 5 (14 Java + 4 Kotlin: валідація рекордів, перевірка JSpecify `@NullMarked`/`@Nullable`, `null` fallback, `@JvmStatic`/`@JvmOverloads`/`@Throws`/`*Kt`, паралельність на `VirtualThread` з `isVirtual == true`, структурне скасування через `future.cancel(true)` і димовий тест `HybridApp.main`).

---

## Інструкція із запуску та перевірки

Проєкт використовує систему збірки **Gradle 9.9.3** з каталогом версій **Version Catalog** (`gradle/libs.versions.toml`), плагіном **Kotlin JVM 2.4.21**, JSpecify `1.0.0`, `kotlinx-coroutines` `1.10.1` та автозавантаженням **Java 25 LTS** (`foojay-resolver-convention`, єдиний `jvmToolchain(25)` для `javac` і `kotlinc`).

### Збірка всього проєкту:
```bash
./gradlew build
```

### Запуск Java 25 + Kotlin додатка (ЛР 5):
```bash
./gradlew run
```
Приклад виводу:
```text
=== Java 25 - Kotlin Polyglot Interop Application ===
Extension Result: === CLUSTER: EU-WEST-COMSYS ===
Processed result: LogAnalysisReport[serverId=node-eu-01, totalErrors=4, totalWarnings=3, durationMs=266]
Secondary node result: LogAnalysisReport[serverId=node-eu-02, totalErrors=1, totalWarnings=2, durationMs=254]
```

### Запуск усіх модульних тестів (156 тестів):
```bash
./gradlew test
```

### Запуск тестів окремої лабораторної роботи:
- **Тільки ЛР 1 (DOP):**
  ```bash
  ./gradlew test --tests "*dop*"
  ```
- **Тільки ЛР 2 (Collections):**
  ```bash
  ./gradlew test --tests "*collections*"
  ```
- **Тільки ЛР 3 (Streams):**
  ```bash
  ./gradlew test --tests "*streams*"
  ```
- **Тільки ЛР 4 (Virtual Threads & Benchmark):**
  ```bash
  ./gradlew test --tests "*vthreads*"
  ```
- **Тільки ЛР 5 (Java-Kotlin Polyglot ABI):**
  ```bash
  ./gradlew test --tests "*polyglot*"
  ```

### Запуск навантажувального бенчмарку ЛР 4 (1 000 warm-up + 10 000 запитів):
```bash
./gradlew benchmark
```

### Верифікація версії байткоду Java 25 (`major version: 69`) та ABI через `javap`:
```bash
javap -v build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/*.class | grep "major version"
javap -p build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/ServerTelemetryProcessor.class
javap -p build/classes/kotlin/main/ua/kpi/comsys/polyglot/kotlin/LogRepositoryExtensionsKt.class
```

### Перегляд звіту:
Детальний звіт проходження всіх тестів:
`build/reports/tests/test/index.html`
