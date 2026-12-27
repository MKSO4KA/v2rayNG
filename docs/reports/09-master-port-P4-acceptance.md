# 09. Приёмка P4 (пресеты мимикрии)

Этап 3 (независимая приёмка), кусок **P4**: пресеты мимикрии — хранение в MMKV + селектор в Compose-UI.
Код **не правился**: чтение, `git status/diff/show`, `Select-String`, `javap` и один перепрогон Gradle.
Основание: `docs/reports/01-master-port-recon.md` (§4 п.5, §6 **P4**, §7), `docs/reports/08-master-port-P4.md`,
`docs/reports/06-master-port-P3.md`, `07-master-port-P3-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md`
(§5–§6), `docs/HANDOFF.md`, `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`.
Ветка `clean-core`, дерево `E:\v2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** по пунктам чек-листа приёмки.
Блокирующих дефектов нет, правок кода для закрытия P4 не требуется. Замечания (§2): R1 (средний, UX —
предзаполнение имени при сохранении даёт перезапись существующего пресета одним «OK», в master поле было
пустым и в отчёте 08 это не описано), R2 (средний, формальный — у `SubEditViewModel` нет JVM-теста на
ветки действий, хотя `ui/AGENTS.md` §Validation mapping этого требует), R3–R6 — низкий/информационные.
Вне чек-листа НЕ ПРОВЕРЕНО: полный прогон тестов, `assembleFdroidDebug`, `lintFdroidDebug`, живой
MMKV-раундтрип, поведение на устройстве (см. §3).

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы и объёмы по отчёту 08 | **ПОДТВЕРЖДЕНО** | `git diff --numstat`: `handler/MmkvManager.kt` **37/0**, `smartpool/SmartRadarCapture.kt` **2/1**, `ui/subscription/SubMimicrySection.kt` **174/12**, `ui/subscription/SubEditActivity.kt` **14/0**, `res/values/strings.xml` **11/0**, `res/values-ru/strings.xml` **11/0**, `test/.../smartpool/SubscriptionMimicryTest.kt` **111/0** — все семь чисел совпали с §1 отчёта 08 посимвольно. `git status --short`: `?? .../smartpool/MimicryPresets.kt` (943 б), `?? .../ui/subscription/SubEditViewModel.kt` (1314 б) — размеры совпали с §3.4 отчёта. Иных путей P4 в дереве нет; остальные 20+ строк `git status` — P1/P2/P3 и инфраструктура |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|Binding\|DIAG'` по семи файлам P4 (MmkvManager, SmartRadarCapture, MimicryPresets, SubMimicrySection, SubEditActivity, SubEditViewModel, SubscriptionMimicryTest) → **0 совпадений в каждом**. `Test-Path V2rayNG\app\src\main\res\layout` → `False`; `Get-ChildItem -Recurse -Filter dialog_mimicry.xml` → пусто (файла нет); XML-файлов в каталогах `*layout*` под `res` → **0**. В `SubMimicrySection.kt` `MmkvManager` → 0 строк |
| 3 | Совместимость данных (`MimicryProfile.name`) | **ПОДТВЕРЖДЕНО** (R3) | `SmartRadarCapture.kt:20` (дифф строка `+    val name: String = ""`) — поле **последнее, с дефолтом**, все прежние вызовы (`MimicryProfile.HAPP_DEFAULT`, `buildProfile()` `SmartRadarCapture.kt:88`, `toMimicryProfile()` `SubscriptionItem.kt:34`) не менялись. `javap -p com.v2ray.ang.smartpool.MimicryProfile` (класс из `app/build/tmp/kotlin-classes/fdroidDebug`) показывает `public com.v2ray.ang.smartpool.MimicryProfile();` — **публичный no-arg конструктор** есть (все 10 параметров с дефолтами), поэтому Gson для старой записи без ключа `name` оставит `""`, а для master-записи с `"name": ...` подставит значение; явные `null` из master-JSON снимаются `normalized()` (`MmkvManager.kt:289–300`, тест `testMimicryPresetsNormalizesMasterLegacyShape`). `dto/NearbyPackageDto.kt:11` (`val mimicryPresets: List<MimicryProfile>?`) не менялся (`git status` — вне диффа P4) и по типу остаётся совместимым. `SubscriptionItem.toMimicryProfile()`/`applyMimicryProfile()` (`SubscriptionItem.kt:33–56`) `name` не читают и не пишут. Побочный эффект `"name": ""` в JSON кнопки Copy задокументирован в §1.1/§4.1 отчёта 08. Замечание: нет теста на JSON **без** ключа `name` (доказано только через no-arg конструктор) |
| 4 | Поведение по `master` | **ПОДТВЕРЖДЕНО** (R1, R6) | `git show master:.../dto/MimicryPreset.kt`: 10 полей — `name` + `userAgent, model, hwid, os, osVer, appVer, encoding, locale, lang`; у `MimicryProfile` (`SmartRadarCapture.kt:11–21`) ровно тот же **набор имён JSON-полей** (9 + `name`). Ключ и хранилище: `master` `KEY_MIMICRY_PRESETS = "MIMICRY_PRESETS"` в `mainStorage` ↔ `MmkvManager.kt:35`, `:267–273`. `encode` совпадает: `mainStorage.encode(KEY_MIMICRY_PRESETS, JsonUtil.toJson(presets))`. `decode`: master `JsonUtil.fromJson(...)?.toMutableList()`, порт `JsonUtil.fromJsonSafe` + гвард `isInitialized` + нормализация `filterNotNull → normalized → filter(name.isNotBlank) → distinctBy(name.lowercase)` — все три расхождения задокументированы (§4.3, §4.4, §4.6 отчёта 08). UI: мастерский `applyPresetToUI` (9 полей) ↔ `onProfileApplied` в `SubEditActivity.kt:274–283` (те же 9 полей); выбор пресета — `ListView` + long-press ↔ `LazyColumn` + иконка `ic_delete_24dp` + `DeleteConfirmDialog` (§4.5); сохранение — `EditText` ↔ `InputDialog` (§1.4). Отклонения по blank-полям (`master` писал `null`, порт — дефолты `v2rayNG/1.8.5`/`gzip`) описаны в §4.6 |
| 5 | Правила Compose (`ui/AGENTS.md`) | **ПОДТВЕРЖДЕНО** (R2, R4) | `SubMimicrySection.kt`: `MmkvManager` → 0, `SettingsManager`/`Dispatchers`/`LaunchedEffect` → 0; из бизнес-слоя вызывается только чистая `MimicryPresets.label` (строки 253, 255, 325, 334 — форматирование подписи, не хранилище). Состояние: `SubEditViewModel.kt:13–14` `MutableStateFlow`/`StateFlow`; `SubEditActivity.kt:54` `by viewModels()`, `:71` `collectAsStateWithLifecycle()`, `:127–130` передача в `SubEditScreen`, `:277–278` — в секцию. `rememberSaveable` — только на диалоговое/транзиентное (`SubMimicrySection.kt:75–79`: флаги диалогов, имя в поле ввода, `pendingDeleteName`, `selectedPresetName`). Тексты — `stringResource`/`context.getString` (литералов `Text("…")` → 0); у всех новых иконок есть локализованный `contentDescription` (`mimicry_action_presets`, `mimicry_action_save_preset`, `mimicry_preset_delete`, `%1$s`). Ключ списка — доменное имя пресета (`items(presets, key = { it.name })`, строка 317; дубли исключены `distinctBy` при чтении и `upsert` при записи) |
| 6 | Локализация | **ПОДТВЕРЖДЕНО** (R5) | Все 11 ключей: по **1 вхождению** в `values/strings.xml` и в `values-ru/strings.xml`, по **1 использованию** `R.string.<key>` в `*.kt` (проверено циклом по ключам); дублей `name="mimicry_*"` в `values/strings.xml` нет; `mimicry_preset_delete_title` по всему `V2rayNG\app\src` → **0** совпадений (удалён). Оба файла разбираются как XML (`[xml]` — OK). Плейсхолдеры `%1$s` есть и в EN, и в RU у `mimicry_preset_applied/saved/delete/delete_confirm` |
| 7 | Тесты: наборы и числа JUnit XML | **ПОДТВЕРЖДЕНО** | Каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest`: **35 файлов = 35 наборов**, сумма `tests=127 failures=0 errors=0 skipped=1` — совпало с §3.3 отчёта 08. `TEST-...SubscriptionMimicryTest.xml`: `<testsuite … tests="10" skipped="0" failures="0" errors="0" …>`; в `SubscriptionMimicryTest.kt` ровно **10** `@Test`. Единственный `skipped` — прежний `SmartSubOnlineIntegrationTest` (1/0/0/1). `SmartRadarCaptureTest` 1/0/0/0, `SmartPoolResourceBenchmarkTest` 2/0/0/0. Арифметика: 120 − 3 + 10 = 127 (база P3 — 120 из отчёта 07) |
| 8 | Перепрогон Gradle | **ПОДТВЕРЖДЕНО** | См. §1.1: `exit 0`, `BUILD SUCCESSFUL in 42s`, `28 actionable tasks: 28 executed`; после прогона — те же 35/127/0/0/1 и `SubscriptionMimicryTest` 10/0/0/0 |
| 9 | Чистота | **ПОДТВЕРЖДЕНО** | `Test-Path tmp-agents` на старте приёмки → `False` (папка создавалась только под `worklog-09.md` и удалена в конце — §4). `Get-ChildItem docs\reports` → `01-master-port-recon.md` … `08-master-port-P4.md` (ровно 01–08, + этот 09). `DIAG` (без учёта регистра) по семи файлам P4 → **0**; `TODO\|FIXME\|println\|Log.d` по `MimicryPresets.kt`, `SubEditViewModel.kt`, `SubMimicrySection.kt`, `MmkvManager.kt` → **0** |
| 10 | HANDOFF/доки | **ПОДТВЕРЖДЕНО** (R6) | Изменение формата данных (`MimicryProfile.name`) зафиксировано в отчёте 08 — §1.1 («`MimicryProfile` получает `name`»), §4.1 (отдельный `MimicryPreset` не заводился, побочный эффект `"name": ""`), §4.6 (blank-поля). `docs/HANDOFF.md` не обновлялся — он от **25.12.2026**, описывает только P1 и старую базу («52 набора, tests=171, failures=1»), а P4 в §6 помечен как «низкий» без статуса. HANDOFF не правил (запрет этапа 3); конкретные строки — в §2 R6 |

### 1.1. Пункт 8 — фактический перепроверочный прогон

Команда из `E:\v2rayNG\V2rayNG` (`$env:ANDROID_HOME='E:\Android\Sdk'`, фоновая задача `bg_70`):

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

Итог `exit 0`, хвост вывода:

```
GistSyncMatrixFetcherTest > testGistSyncResultEvaluation() PASSED
BUILD SUCCESSFUL in 42s
28 actionable tasks: 28 executed
```

Все 35 наборов лежат в пакете `com.v2ray.ang.smartpool.*` (проверено списком `TEST-*.xml`), поэтому
фильтр ничего не сузил: после прогона в каталоге снова **35 файлов**, сумма `tests=127 failures=0
errors=0 skipped=1`, `SubscriptionMimicryTest` — `tests="10" skipped="0" failures="0" errors="0"`
(XML перезаписаны, mtime `12/26/2026 03:28:25`). `git status --short` до и после — те же 34 строки,
рабочее дерево не изменилось. До прогона mtime XML был `12/26/2026 03:16:55`, новее последних исходников
P4 (`SubEditViewModel.kt` 03:06:07, `SubscriptionMimicryTest.kt` 03:08:59) — то есть и без прогона
числа отчёта 08 сходились; прогон подтвердил их независимо.

## 2. Дефекты и замечания (приоритет)

Блокирующих дефектов нет. Ни одно замечание не требует правки кода ради закрытия P4.

| ID | Приоритет | Что | Что сделать |
|---|---|---|---|
| R1 | средний (UX, к заказчику) | Диалог «Сохранить пресет» предзаполняется именем последнего применённого/сохранённого пресета: `SubMimicrySection.kt:187` (`newPresetName = selectedPresetName; showSavePresetDialog = true`). Следствие: применив пресет «Work» и поправив поля, пользователь, открыв «Сохранить пресет» и нажав «OK», **молча перезапишет** «Work» текущими полями (upsert по имени без учёта регистра, `MimicryPresets.kt:12–16`). В master поле было пустым (`promptSavePreset` создавал новый `EditText` без текста, а новый пресет просто добавлялся в конец списка). В §4 отчёта 08 этот шаг не описан — там только «пустое имя → ничего не сохраняется» | Решить до P10: либо не предзаполнять (пустое поле, как в master), либо оставить предзаполнение и дописать строку в §4 отчёта 08/`HANDOFF.md`, что «сохранение под тем же именем = замена»; в идеале — предупреждать в диалоге, что имя уже занято. Код P4 в рамках приёмки не правлю |
| R2 | средний (формальный, `ui/AGENTS.md` §Validation mapping) | У `SubEditViewModel` нет JVM-теста на ветки действий: `saveMimicryPreset` (пустое имя → `false`, `encode` → `false`, успех), `deleteMimicryPreset` (имени нет → `false`, успех) и начальное состояние `mimicryPresets`. Правило `ui/AGENTS.md` («ViewModel state, action mapping, validation … add or update a JVM test that asserts the initial state and every success, invalid-input, empty-input, and failure branch») при таком диффе срабатывает. Причина из §5.4 отчёта 08 (`AndroidViewModel` требует `Application`, MMKV в JVM-тестах не инициализирован) реальна, и чистая логика (`upsert`/`remove`/`label`, JSON-кодек) тестами покрыта, но сами ветки ViewModel — нет | До P10: вынести решение в чистую функцию (`MimicryPresets.planSave(list, preset): List<MimicryProfile>?`) и покрыть её, оставив во ViewModel только `encode`; либо зафиксировать в `HANDOFF.md`, что VM-ветки покрыты чтением кода. Код не правлю |
| R3 | низкий (поток / источник истины) | `SubEditViewModel.kt:13` — `MmkvManager.decodeMimicryPresets()` в инициализаторе свойства: чтение MMKV идёт синхронно при создании VM (первый вход на экран). По букве `ui/AGENTS.md` («blocking file … operations on `Dispatchers.IO`») это главный поток; фактически MMKV — mmap-чтение строки (микросекунды). Второе: `_mimicryPresets` обновляется только через `save`/`delete`, поэтому внешние изменения (будущий импорт пресетов в Nearby, P7/P8) на открытом экране не подхватятся до пересоздания VM | Ничего сейчас; при P7/P8 добавить обновление потока из импорта (или перечитывать при возврате на экран). Код не правлю |
| R4 | информационное | Ключ `LazyColumn` — имя пресета (`SubMimicrySection.kt:317` `items(presets, key = { it.name })`). Дублей не бывает (`distinctBy` при чтении `MmkvManager.kt:284–287` + `upsert`), но `ui/AGENTS.md` предпочитает доменный **ID**; имя как идентичность хрупко, если появится переименование или импорт. Также в composable вызывается `MimicryPresets.label` — чистая функция форматирования, не MMKV/репозиторий: правило не нарушено | На будущее (P7–P9): если у пресета появится GUID — перевести ключ списка и удаление на него |
| R5 | информационное | Два ключа дают одинаковый русский текст: `mimicry_preset_save` (EN «Save Preset») и `mimicry_action_save_preset` (EN «Save preset») → RU «Сохранить пресет» в обоих. Оба используются в разных местах (заголовок диалога / `contentDescription` иконки), лишних и неиспользуемых ключей нет | Ничего; помнить при правке текстов |
| R6 | информационное (доки, к P10) | `docs/HANDOFF.md` устарел: дата 25.12.2026, §3 — база «52 набора, tests=171, failures=1», §4–§5 описывают только P1, §6 перечисляет P4 как «низкий» без статуса; отчёты 02–09 в нём не отражены | В `HANDOFF.md` (правит оркестратор/P10) добавить: (а) «P1–P4 сделаны и приняты (отчёты 02…09)»; (б) новую базу тестов по фильтру `smartpool.*` — «35 наборов, tests=127, failures=0, errors=0, skipped=1»; (в) строку про данные: «`smartpool.MimicryProfile` получил 10-е поле `name`, набор JSON-полей совпадает с master-`MimicryPreset`; пресеты хранятся в `MmkvManager` под ключом `MIMICRY_PRESETS` в storage `MAIN`, API `encodeMimicryPresets`/`decodeMimicryPresets`»; (г) «пресеты в UI — `SubEditViewModel` (`StateFlow`), `SubMimicrySection` только рисует»; (д) побочный эффект «`"name": ""` в JSON кнопки Copy»; (е) «ветки `SubEditViewModel` не покрыты JVM-тестом (R2)». Сам HANDOFF не правлю (запрет этапа 3) |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest`** (наборы вне `com.v2ray.ang.smartpool.*`: `util.*`, `dto.*`,
   `ui.*`, `core.*`) не запускался — прогон был с фильтром по заданию; 35 наборов / 127 тестов — это ровно
   результат фильтра. База P3 (120 тестов) взята из отчёта 07, собственного прогона «до» в этой приёмке не было.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** не запускались (шаг P10 плана 01 §7): подтверждена
   только компиляция Kotlin в составе тестовой задачи. Линт на новые строки (плейсхолдеры `%1$s`,
   `UnusedResources`), на `LocalClipboardManager` (deprecated — предупреждение существовало до P4) и на
   Compose-семантику не смотрели.
3. **Живой MMKV-раундтрип** (`encodeMimicryPresets` → `decodeMimicryPresets` через `mainStorage`) не
   исполнялся: в JVM-тестах `MmkvManager.isInitialized == false`, поэтому проверены только JSON-кодек
   (`encodeMimicryPresetsJson`/`decodeMimicryPresetsJson`) и гварды по коду (`MmkvManager.kt:267–273`).
   Чтение реально записанных master-ом пресетов из MMKV не проверялось — только unit-тест на legacy-JSON
   с явными `null`-полями.
4. **Поведение на устройстве**: сохранение/применение/удаление пресета, переживание перезапуска Activity
   и приложения, предзаполнение имени (R1), TalkBack и фокус на новых кнопках и строках списка,
   `InputDialog` с открытой клавиатурой, тёмная/светлая тема и динамический цвет. Ни эмулятор, ни телефон
   в рамках приёмки не поднимались, поэтому все пункты `ui/AGENTS.md` §Validation mapping, требующие
   устройства (Semantics/TalkBack, IME, пересоздание Activity по доменному ID, проверка сохранённого
   значения через закрытие и открытие экрана), остаются **Not run**.
5. **`name` в `NearbyPackageDto`**: тип совместим (`NearbyPackageDto.kt:11`), но сам Nearby не реализован
   (P7/P8) — перенос пресетов через Nearby не проверялся и проверить его нечем.
6. **Ветки `SubEditViewModel`** — см. R2: покрыты только чтением кода.
7. **JSON без ключа `name`** (копия профиля, сделанная до P4): поведение выведено из `javap`
   (публичный no-arg конструктор), но тестом не закреплено.

## 4. Рекомендация

**P4 можно считать закрытым.** Вердикт по чек-листу: **10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО /
0 НЕ ПРОВЕРЕНО**. Переделывать в коде нечего:

- семь изменённых и два новых файла совпадают с отчётом 08 по путям и объёмам (`37/0`, `2/1`, `174/12`,
  `14/0`, `11/0`, `11/0`, `111/0`; 943 б и 1314 б);
- запреты заказчика соблюдены: 0 совпадений по `POLICYGROUP|policyGroup|res/layout|BaseActivity|
  V2RayVpnService|V2rayConfigManager|Binding|DIAG`, каталога `res/layout/` нет, `dialog_mimicry.xml`
  не переносился, UI — только Compose;
- хранение и формат JSON совпадают с master (ключ `MIMICRY_PRESETS` в `MAIN`, те же 10 имён полей),
  добавленное поле `name` — последним, с дефолтом; у класса есть публичный no-arg конструктор, старые
  записи и `NearbyPackageDto` не ломаются, побочный эффект задокументирован;
- `SubMimicrySection` не трогает MMKV и бизнес-логику, состояние идёт из `SubEditViewModel` через
  `StateFlow` + `collectAsStateWithLifecycle()`, `rememberSaveable` — только на транзиентное, все тексты и
  `contentDescription` из ресурсов;
- 11 ключей есть в обоих языках, каждый используется ровно один раз, лишних нет;
- независимый перепрогон: `exit 0`, `BUILD SUCCESSFUL in 42s`, `28 actionable tasks: 28 executed`;
  35 наборов / `tests=127` / `failures=0` / `errors=0` / `skipped=1`, `SubscriptionMimicryTest` 10/0/0/0 —
  числа до и после прогона совпали и совпали с заявленными в отчёте 08.

Хвосты, не блокирующие P4:

- **R1 (средний, к заказчику)** — решить про предзаполнение имени в диалоге сохранения (перезапись
  одним «OK») и дописать это в отчёт 08/`HANDOFF.md`.
- **R2 (средний, формальный)** — тест на ветки `SubEditViewModel` (через чистую `MimicryPresets.planSave(...)`)
  до P10.
- **R3, R4, R5, R6** — низкий/информационные: синхронное чтение MMKV в конструкторе VM и отсутствие
  подхвата внешних изменений; ключ списка по имени вместо GUID; совпадающие RU-тексты двух ключей;
  обновление `docs/HANDOFF.md` (список строк — в R6), которое всё равно входит в P10.
- **К P10** — полный прогон тестов, `assembleFdroidDebug`, `lintFdroidDebug` и ручная/устройственная
  проверка сценария «сохранить пресет → применить → удалить → перезапуск Activity/приложения»
  (включая TalkBack и IME).

Гигиена этапа: рабочий журнал `E:\v2rayNG\tmp-agents\worklog-09.md` и опустевшая папка `tmp-agents`
удалены после написания отчёта; диагностических меток `DIAG09-*` не создавалось; код в рамках приёмки
не правился (единственный записанный файл — этот отчёт). Фоновые задачи: `bg_70` (перепрогон) завершилась
сама, `bg_71` (неудачный поиск `javap` по `E:\`) остановлен; серверов и watcher'ов не поднималось.
