# 08. Этап 2 (реализация), кусок P4 — пресеты мимикрии (хранение + Compose-UI)

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.5, §6 пункт **P4**, §7), `docs/reports/06-master-port-P3.md`,
`07-master-port-P3-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6), `docs/HANDOFF.md`,
`app/src/main/java/com/v2ray/ang/ui/AGENTS.md`. Эталон поведения — `master`:
`dto/MimicryPreset.kt`, `handler/MmkvManager.kt` (`MIMICRY_PRESETS`, `encodeMimicryPresets`,
`decodeMimicryPresets`), `ui/SubEditActivity.kt` (`showPresetSelector`, `applyPresetToUI`,
`promptSavePreset`), `res/layout/dialog_mimicry.xml` (только для понимания UX, не переносился).

## 0. Что сделано — сводка

| Пункт P4 (план 01 §6) | Статус | Файл |
|---|---|---|
| 1. Хранение пресетов в MMKV + API `encodeMimicryPresets`/`decodeMimicryPresets` | сделано | `handler/MmkvManager.kt` (+37/−0) |
| 2. Тип пресета поверх `smartpool.MimicryProfile` (роль master-`MimicryPreset`) | сделано | `smartpool/SmartRadarCapture.kt` (+2/−1), новый `smartpool/MimicryPresets.kt` |
| 3. Compose-UI: селектор пресетов + «Сохранить пресет» + удаление | сделано | `ui/subscription/SubMimicrySection.kt` (+174/−12) |
| 4. Состояние пресетов вне composable (ViewModel, без MMKV в composable) | сделано | новый `ui/subscription/SubEditViewModel.kt`, `ui/subscription/SubEditActivity.kt` (+14/−0) |
| 5. Локальные строки | 11 ключей ×2 | `res/values/strings.xml`, `res/values-ru/strings.xml` (по +11/−0) |
| 6. Тесты: round-trip списка, пустой список, битый JSON | +7 кейсов (3 → 10) | `app/src/test/.../smartpool/SubscriptionMimicryTest.kt` (+111/−0) |

Запреты заказчика соблюдены: `res/layout/*` (включая `dialog_mimicry.xml`), `*Binding`, `BaseActivity`,
RecyclerView-адаптеры, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager` и легаси-`MmkvManager`
не возвращались; `POLICYGROUP`/`policyGroup` — **0 совпадений** (греп по всем моим файлам);
UI — только Compose. Ничего не подключалось к сети.

## 1. Правки по файлам

### 1.1 `smartpool/SmartRadarCapture.kt` — `MimicryProfile` получает `name`

```kotlin
data class MimicryProfile(
    val userAgent: String = "v2rayNG/1.8.5",
    ...
    val lang: String = "",
    val name: String = ""
)
```

`MimicryPreset` из master (`name` + те же 9 полей) **не заводился**: в `clean-core` его роль уже играет
`MimicryProfile`, а `dto/NearbyPackageDto.kt` (P1) типизирует поле `mimicryPresets` именно как
`List<MimicryProfile>?`. Добавлено одно поле `name` (последним параметром, с дефолтом `""`), поэтому
все существующие конструкторы (`MimicryProfile.HAPP_DEFAULT`, `toMimicryProfile()`, Radar, Copy/Paste)
не менялись. Побочный эффект: в JSON кнопки Copy появляется `"name": ""`; Gson это игнорирует при
вставке, а `applyMimicryProfile` поле `name` не читает.

### 1.2 `smartpool/MimicryPresets.kt` — новый, чистые операции над списком

```kotlin
object MimicryPresets {
    fun label(preset: MimicryProfile): String                               // name ?: userAgent ?: model
    fun upsert(presets: List<MimicryProfile>, preset: MimicryProfile): MutableList<MimicryProfile>
    fun remove(presets: List<MimicryProfile>, name: String): MutableList<MimicryProfile>
}
```

`upsert` обрезает имя (`trim`), пустое имя игнорирует, совпадение по имени — без учёта регистра
(замена на месте, а не дубль). `remove` — по имени, тоже без учёта регистра. Вынесено в отдельный
объект без Android-зависимостей, чтобы логика списка покрывалась JVM-тестом, а не только UI.

### 1.3 `handler/MmkvManager.kt` — хранение

```kotlin
private const val KEY_MIMICRY_PRESETS = "MIMICRY_PRESETS"          // mainStorage, как в master

fun encodeMimicryPresets(presets: List<MimicryProfile>): Boolean
fun decodeMimicryPresets(): MutableList<MimicryProfile>

internal fun encodeMimicryPresetsJson(presets: List<MimicryProfile>): String
internal fun decodeMimicryPresetsJson(json: String?): MutableList<MimicryProfile>
private fun MimicryProfile.normalized(): MimicryProfile
```

- Ключ и хранилище — как в master: `mainStorage`, ключ `MIMICRY_PRESETS`, значение — JSON-массив.
- Имена `encodeMimicryPresets`/`decodeMimicryPresets` оставлены мастерскими: они совпадают со стилем
  `clean-core` (`encodeSubscription`/`decodeSubscription`, `encodeServerList`/`decodeServerList`).
- **Гвард `isInitialized`** в `encode`/`decode` (в master его не было): до `MmkvManager.initialize`
  и в JVM-тестах `decode` отдаёт пустой список, `encode` — `false`, без обращения к `MMKV` и без
  исключений. Это же делает безопасным `SubEditViewModel` при неинициализированном хранилище.
- **Чистый кодек** (`internal`, без MMKV) — `encodeMimicryPresetsJson`/`decodeMimicryPresetsJson`;
  на нём построены JVM-тесты (MMKV в unit-тестах недоступен).
- Безопасность границ в `decodeMimicryPresetsJson`:
  `null`/пустая/пробельная строка → пустой список; битый JSON (`not json`, `[{`, объект вместо
  массива, `["text"]`) → `JsonUtil.fromJsonSafe` → `null` → пустой список (без исключения);
  `[null]` отсекается `filterNotNull()`; элементы нормализуются через `normalized()` —
  `null`-поля от Gson (формат master с явными `null`) становятся пустыми строками, а пустые
  `userAgent`/`os`/`encoding` — дефолтами `MimicryProfile` (`v2rayNG/1.8.5`/`Android`/`gzip`);
  пресеты без имени (или с пробельным) отбрасываются; дубли по имени (без учёта регистра)
  схлопываются в первый — иначе `LazyColumn(key = { it.name })` в UI упал бы на повторе ключа.

### 1.4 `ui/subscription/SubMimicrySection.kt` — селектор и сохранение

Сигнатура расширена параметрами с дефолтами (единственный вызов в `SubEditScreen`, но дефолты
оставлены, чтобы не ломать потенциальных вызывающих):

```kotlin
presets: List<MimicryProfile> = emptyList(),
onSavePreset: (MimicryProfile) -> Boolean = { false },
onDeletePreset: (String) -> Boolean = { false }
```

- В строку заголовка секции добавлены две кнопки-иконки: **сохранённые пресеты**
  (`ic_select_all_24dp`, `contentDescription = R.string.mimicry_action_presets`) и
  **сохранить пресет** (`ic_save_24dp`, `contentDescription = R.string.mimicry_action_save_preset`).
  При пустом списке первая показывает toast `mimicry_preset_empty` (как master: «No saved presets
  available.»), а не пустой диалог.
- Селектор — `AlertDialog` со списком (`LazyColumn`, ключ — имя пресета): клик по строке применяет
  пресет (`onProfileApplied(preset)`) и закрывает диалог, иконка корзины справа запрашивает удаление
  (`contentDescription = "Delete preset <имя>"`), затем `DeleteConfirmDialog` с подтверждением.
- «Сохранить пресет» — существующий `InputDialog` (`mimicry_preset_save` / `mimicry_preset_name` /
  `action_ok` / `action_cancel`). Пустое имя → ничего не сохраняется, диалог закрывается.
- Текущий профиль собирается локальной функцией `currentProfile()` из 9 полей формы с теми же
  дефолтами, что у кнопки Copy; кнопка Copy переведена на неё же (дубль конструкции убран).
- Имя последнего применённого/сохранённого пресета показывается под заголовком (transient
  `rememberSaveable`, аналог `tvPresetSelector.text` из master).
- Бизнес-логики и обращений к MMKV в composable нет: только вызовы переданных колбэков; всё состояние
  диалогов — `rememberSaveable` по месту.

### 1.5 `ui/subscription/SubEditViewModel.kt` (новый) и `SubEditActivity.kt`

```kotlin
class SubEditViewModel(application: Application) : BaseViewModel(application) {
    val mimicryPresets: StateFlow<List<MimicryProfile>>
    fun saveMimicryPreset(preset: MimicryProfile): Boolean   // MimicryPresets.upsert → MmkvManager.encodeMimicryPresets
    fun deleteMimicryPreset(name: String): Boolean           // MimicryPresets.remove → MmkvManager.encodeMimicryPresets
}
```

`SubEditActivity` получил `private val viewModel: SubEditViewModel by viewModels()`,
`ScreenContent()` собирает `viewModel.mimicryPresets.collectAsStateWithLifecycle()` и передаёт в
`SubEditScreen` (`mimicryPresets`, `onSaveMimicryPreset`, `onDeleteMimicryPreset`), тот — в
`SubMimicrySection`. Так `MmkvManager` остаётся вне composable (требование `ui/AGENTS.md`), а
пересоздание Activity восстанавливает список из хранилища, а не из локального состояния экрана.

### 1.6 Строки

`values/strings.xml` и `values-ru/strings.xml` — по 11 новых ключей:
`mimicry_action_presets`, `mimicry_action_save_preset`, `mimicry_preset_select` (тексты master:
«Select Preset»), `mimicry_preset_save` («Save Preset»), `mimicry_preset_name`, `mimicry_preset_empty`,
`mimicry_preset_applied`, `mimicry_preset_saved`, `mimicry_preset_deleted`, `mimicry_preset_delete`,
`mimicry_preset_delete_confirm`. Все 11 используются в коде (проверено грепом `R.string.<key>`);
лишний `mimicry_preset_delete_title`, заведённый было для заголовка удаления, сразу удалён.
Остальной блок `mimicry_*` не трогал.

## 2. Тесты — `SubscriptionMimicryTest` (JUnit 5, 3 → 10 кейсов)

`V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SubscriptionMimicryTest.kt` (+111/−0). Три
существующих кейса (Happ-дефолт, заголовки запроса, конверсия `SubscriptionItem`) не менялись;
добавлены семь:

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `testMimicryPresetsRoundTrip` | `encodeMimicryPresetsJson` → `decodeMimicryPresetsJson`: 2 пресета (Happ + «Custom» со всеми 9 полями), имена и все поля сохранены, список равен исходному |
| 2 | `testMimicryPresetsEmptyAndBlankJson` | `null`, `""`, `"   "`, `"[]"` → пустой список; `encodeMimicryPresetsJson(emptyList()) == "[]"` |
| 3 | `testMimicryPresetsBrokenJsonIsSafe` | `not json`, `[{`, объект вместо массива, `[null]`, `["text"]` → пустой список, без исключения |
| 4 | `testMimicryPresetsNormalizesMasterLegacyShape` | master-формат с явными `null` (записанные master-ом пресеты): `name`/`userAgent`/`model` как были, `null` → `""`, пустые `os`/`encoding` → дефолты `Android`/`gzip` |
| 5 | `testMimicryPresetsDecodeDropsUnnamedAndDuplicates` | безымянный пресет отброшен, дубль имени без учёта регистра схлопнут, побеждает первый |
| 6 | `testMimicryPresetsUpsertAndRemove` | `upsert`: `trim` имени, замена по имени без учёта регистра (одна запись), пустое имя игнорируется, порядок сохраняется; `remove`: без учёта регистра, пробельное имя — no-op |
| 7 | `testMimicryPresetsLabelFallsBackToUserAgent` | `label`: `name` → `userAgent` → `model` |

Сеть не используется. В консоли прогона виден стектрейс Gson
`Expected BEGIN_ARRAY but was BEGIN_OBJECT` — это ожидаемый `LogUtil.e` из кейса 3 (объект вместо
массива прогоняется через `JsonUtil.fromJsonSafe` намеренно); тест зелёный.

## 3. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0,
JDK 17. Параллельных сборок не запускал, посторонние фоновые задачи (в т.ч. старую `bg_44`) не трогал.

### 3.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

```
> Task :app:compileFdroidDebugKotlin
BUILD SUCCESSFUL in 27s
19 actionable tasks: 9 executed, 10 up-to-date
```

Новых предупреждений компилятора в моих файлах нет. Единственное `w:` из `SubMimicrySection.kt` —
`LocalClipboardManager is deprecated` (строка существовала до меня, просто сдвинулась на 73-ю).
Отдельно замечено: `processFdroidDebugResources` печатает `warn: removing resource ...
without required default value` для восьми строк, которые есть только в `values-ru` и не относятся
к P4 (в частности `routing_preset_*`, `title_pref_local_dns_port`); это существовавшее состояние.

### 3.2. Точечный прогон тестов (фильтр smartpool)

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

Прогон выполнен дважды: до удаления неиспользуемого строкового ключа (`bg_67`) и после (`bg_68`),
оба — `exit 0`, хвост второго:

```
BUILD SUCCESSFUL in 43s
28 actionable tasks: 28 executed
```

### 3.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`
(mtime всех XML — `12/26/2026 03:16:55`, новее исходников: `SubscriptionMimicryTest.kt` и
`SubMimicrySection.kt` изменялись до прогона `bg_68`):

| Показатель | База до P4 | После P4 | Δ |
|---|---|---|---|
| файлов-наборов | 35 | **35** | 0 |
| `tests` | 120 | **127** | +7 |
| `failures` | 0 | **0** | 0 |
| `errors` | 0 | **0** | 0 |
| `skipped` | 1 | **1** | 0 |

По наборам (выборочно): `smartpool.SubscriptionMimicryTest` **10/0/0/0** (было 3; в файле ровно
10 `@Test`), `smartpool.gist.GistAutoRuleProviderTest` 16/0/0/0, `gist.GistRuleParserTest` 2,
`gist.GistBlacklistTest` 1, `gist.GistPoolResolverTest` 1, `gist.GistSyncMatrixFetcherTest` 3,
`smartpool.AutoGroupMatcherTest` 8, единственный `skipped` — прежний `SmartSubOnlineIntegrationTest`
(живой сетевой тест, `SKIPPED`). Арифметика: 120 − 3 + 10 = 127; число наборов не изменилось,
новый набор не заводился (тесты дописаны в существующий, как и просило задание).
`SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits()` не трогал и выводов из него не делаю.

### 3.4. Проверка запретов заказчика по своим файлам

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|V2rayConfigManager|V2RayVpnService|Binding|DIAG'`
по `MimicryPresets.kt`, `SubEditViewModel.kt`, `SubMimicrySection.kt`, `MmkvManager.kt`,
`SubscriptionMimicryTest.kt` → **0 строк** (вывод команды пуст).
`Test-Path V2rayNG\app\src\main\res\layout` → `False`; `dialog_mimicry.xml` не создавался.
Диагностических меток `DIAG08-*` не осталось.

Изменённые/новые файлы P4 (по `git diff --numstat` и `git status --short`):
`M handler/MmkvManager.kt` (+37/−0), `M smartpool/SmartRadarCapture.kt` (+2/−1),
`M ui/subscription/SubEditActivity.kt` (+14/−0), `M ui/subscription/SubMimicrySection.kt` (+174/−12),
`M res/values/strings.xml` (+11/−0), `M res/values-ru/strings.xml` (+11/−0),
`M test/.../smartpool/SubscriptionMimicryTest.kt` (+111/−0);
`?? smartpool/MimicryPresets.kt` (943 Б), `?? ui/subscription/SubEditViewModel.kt` (1314 Б),
плюс этот отчёт. Остальные строки `git status` — от P1/P2/P3 и инфраструктуры.

## 4. Отклонения от master и от плана (и почему)

**4.1. Отдельный `MimicryPreset` не заводился.** В `clean-core` уже есть `smartpool.MimicryProfile`
(9 полей), и `dto/NearbyPackageDto.kt` из P1 типизирует `mimicryPresets` как `List<MimicryProfile>?`.
Добавлено только поле `name` к `MimicryProfile` (последним, с дефолтом) — это ровно `MimicryPreset`
из master (`name` + те же 9 полей) без второго дублирующего типа и без правки P1-файла. Побочный
эффект: `"name": ""` появляется в JSON кнопки Copy; на вставку и на заголовки не влияет.

**4.2. Имена API оставлены мастерскими.** `encodeMimicryPresets`/`decodeMimicryPresets` совпадают со
стилем `clean-core` (`encodeSubscription`/`decodeSubscription`), поэтому переименование не понадобилось.
Дополнительно добавлены `internal`-функции чистого кодека (`encodeMimicryPresetsJson`/
`decodeMimicryPresetsJson`): в JVM-тестах MMKV недоступен, и без них round-trip/битый JSON нечем
было бы проверить.

**4.3. Гвард `isInitialized`.** В master `encodeMimicryPresets`/`decodeMimicryPresets` дергали
`mainStorage` напрямую. В `clean-core` `decodeSettings*` уже гвардятся `isInitialized`, и я сделал так
же для пресетов: `encode` → `false`, `decode` → пустой список. Плюс: `SubEditViewModel` не падает,
если MMKV ещё не инициализирован (и ведёт себя так же в JVM-тестах).

**4.4. Upsert вместо append.** Master добавлял новый пресет в конец (`mimicryPresets.add`), дубли имён
не проверялись. В селекторе это дало бы две строки с одинаковым именем и падение
`LazyColumn(key = { it.name })`. Сделано: `trim` имени, замена по имени без учёта регистра,
пустое имя игнорируется; при декодировании дубли и безымянные пресеты отбрасываются.

**4.5. Удаление — явной иконкой, а не long-press.** Master удалял по long-press в `ListView`.
В Compose long-press не объявляется TalkBack как отдельное действие, поэтому в строке списка стоит
иконка `ic_delete_24dp` с локализованным `contentDescription` («Удалить пресет <имя>») и подтверждение
через существующий `DeleteConfirmDialog`. Диалог выбора при этом закрывается, чтобы два `AlertDialog`
не висели друг над другом.

**4.6. Сохранение blank-полей.** В master пустые поля уходили в пресет как `null`. В `clean-core`
`MimicryProfile` — non-null строки, поэтому применяются те же дефолты, что у кнопки Copy:
`userAgent = "v2rayNG/1.8.5"` при пустом, `encoding = "gzip"` при пустом; остальные поля остаются
пустыми строками. То же делает `normalized()` при чтении master-формата.

**4.7. Состояние пресетов — в новом `SubEditViewModel`.** `ui/AGENTS.md` запрещает composable
обращаться к `MmkvManager`/репозиторию. Поэтому список и запись живут в `SubEditViewModel`
(`StateFlow` + `MmkvManager`), а `SubMimicrySection` получает данные и колбэки параметрами (с
дефолтами — чтобы не ломать вызов). Диалоговое состояние (открыт ли селектор/ввод имени, ожидание
удаления, имя выбранного пресета) — transient, `rememberSaveable` по месту, как требует тот же гайд.
ViewModel покрыт не юнит-тестом, а чтением кода: `AndroidViewModel` требует `Application`/MMKV
(см. §5.4).

**4.8. Имя выбранного пресета — только визуальная подсказка.** В master `tvPresetSelector.text`
менялся на имя пресета; в `clean-core` под заголовком секции появляется строка с именем последнего
применённого/сохранённого пресета (`rememberSaveable`, не персистится). В `SubscriptionItem` имя
пресета не пишется — там по-прежнему 9 полей мимикрии.

**4.9. `values-ru/strings.xml`.** До P4 в русском файле не было ни одного ключа `mimicry_*`.
Добавлены переводы только для 11 новых ключей (остальной блок `mimicry_*` — вне задачи).
`MissingTranslation`/`ExtraTranslation` в линте отключены, но ключи есть в обоих файлах.

**4.10. Ничего не подключено к сети и к Nearby.** `MmkvManager.decodeMimicryPresets` вызывается
только из `SubEditViewModel`; экран Nearby (P7/P8) не реализован, `NearbyPackageDto.mimicryPresets`
просто уже совместим по типу.

## 5. НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (наборы вне `smartpool.*`: `ui.settings`,
   `dto.*`, `util.*`, `core.*`) не запускался — гонялся только фильтр по заданию. 35 наборов /
   127 тестов — это ровно результат фильтра, а не полный набор приложения.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** не запускались (шаг P10). Подтверждены
   только компиляция Kotlin и unit-тесты; линт на новые строки (формат `%1$s`, `UnusedResources`),
   на `LocalClipboardManager` (deprecated) и на Compose-семантику не смотрели.
3. **Поведение на устройстве**: сохранение пресета, применение, удаление, переживание перезапуска
   Activity и приложения (MMKV), TalkBack/фокус/активация двух новых кнопок и строк списка, работа
   `InputDialog` с открытой клавиатурой, тёмная/светлая тема и динамический цвет — не проверялись.
   Ни эмулятор, ни телефон в рамках P4 не поднимались.
4. **`SubEditViewModel` не покрыт JVM-тестом.** `AndroidViewModel` требует `Application`, а
   `MmkvManager` в unit-тестах не инициализирован: `decodeMimicryPresets()` там вернёт пустой список,
   `encodeMimicryPresets(...)` — `false`, поэтому `saveMimicryPreset`/`deleteMimicryPreset` честно
   вернут `false`. Чистая логика (upsert/remove/label, JSON-кодек) вынесена в `MimicryPresets` и
   `MmkvManager.encode/decodeMimicryPresetsJson` и покрыта тестами; связка «VM → MMKV» проверена
   только чтением кода.
5. **Живой MMKV-раундтрип пресетов** (`encodeMimicryPresets` → `decodeMimicryPresets`) не
   исполнялся — только JSON-кодек. Совместимость с реально записанными в master-е пресетами
   проверена unit-тестом на legacy-JSON (§2 кейс 4), но не на живых данных MMKV.
6. **Nearby-перенос пресетов** (P7/P8) не подключён и не проверялся.
7. **Окружение**: ошибок `No buffer space available`/`bind` не было, сборки шли по очереди; висящий
   демон `gradlew` после `BUILD SUCCESSFUL` — штатное поведение из `HANDOFF.md` §7, чужие задачи
   (включая `bg_44`) не завершал.

## 6. Гигиена этапа

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-08.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; диагностических меток `DIAG08-*` не создавалось; правок через PowerShell-пайплайны
не было (только `edit`/`write`); ничего не коммитилось.

