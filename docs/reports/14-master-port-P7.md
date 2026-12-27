# 14. Этап 2 (реализация), кусок P7 — Nearby: ядро (кодек пакета, сжатие, импорт без дублей)

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.1, §6 пункт **P7**, §7), `docs/reports/02-master-port-P1.md` + `03-master-port-P1-acceptance.md`
(там созданы `dto/NearbyPackageDto.kt` и `util/GzipUtil.kt`), `docs/reports/12/13` (P6 и его приёмка,
замечания R1–R6), `AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6), `docs/HANDOFF.md`. Эталон поведения —
`master`: `git show master:.../ui/NearbySharingActivity.kt` (логика упаковки/импорта; XML-экран **не
переносился**), `dto/NearbyPackageDto.kt`, `util/GzipUtil.kt`.

## 0. Что сделано — сводка

| Пункт задания P7 | Статус | Файл |
|---|---|---|
| 1. Чистый кодек: сборка/разбор `NearbyPackageDto` + gzip через `GzipUtil` | сделано, новый файл | `handler/NearbyPackageCodec.kt` (4732 Б) |
| 2а. Чистая часть импорта (решения «добавить / дубль / переназначить») | сделано, новый файл | `handler/NearbyPackageImportPlan.kt` (7158 Б) |
| 2б. Побочная часть: запись в MMKV, отчёт о результате, сборка пакета на отправку | сделано, новый файл | `handler/NearbyPackageImporter.kt` (4633 Б) |
| 3. Разрешения/манифест из P1 | проверено, **добавлять нечего** | `AndroidManifest.xml` (без правок, см. §4) |
| 4. Тесты JUnit 5: round-trip, пустой пакет, битые данные, импорт без дублей, null-поля | сделано, +36 кейсов | `test/.../handler/NearbyPackageCodecTest.kt` (17), `test/.../handler/NearbyPackageImportPlanTest.kt` (19) |

Запреты заказчика соблюдены: `POLICYGROUP`/`policyGroup` не вводились (0 совпадений грепом по всем
пяти новым файлам), `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеры,
`V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, легаси-`MmkvManager` не возвращались;
каталога `res/layout/` в дереве нет; UI/Compose-экрана нет (это P8), сетевых зависимостей не
добавлялось, API `play-services-nearby` не тронут. `GzipUtil` и пресеты мимикрии переиспользованы
(новых дублей gzip/хранения нет). Изменённых существующих файлов — **ноль** (только 5 новых).

## 1. Правки по файлам

### 1.1 Где лежит кодек и почему `handler/`, а не `ui/main/`

План 01 §6 предлагал `ui/main/NearbySyncViewModel.kt` **или** `handler/NearbyPackageCodec.kt`. Выбран
`handler/`, по трём причинам: (1) ядро не имеет ни одной зависимости от Compose/Android UI — это
сериализация, gzip и работа с `MmkvManager`, который живёт в `handler/`; (2) в `handler/` уже лежат
образцы такого разделения — `AngConfigBatchImporter` (разбор/импорт конфигов), `OrphanProfileCleaner`
(чистые решения), `MmkvManager`/`MmkvSettingsStorage`/`MmkvSubscriptionStorage` (запись); (3) на
`ui/**` распространяется `ui/AGENTS.md` (VM/StateFlow, строки, темы), а у ядра UI нет вовсе — P8 добавит
ViewModel и экран, которые будут звать эти три объекта. Тесты — в `app/src/test/java/com/v2ray/ang/handler/`,
рядом с `OrphanProfileCleanerTest`/`ProfileReplacementTest`/`SubscriptionIndexTest`.

### 1.2 `handler/NearbyPackageCodec.kt` — чистый кодек (без Android-импортов)

```kotlin
object NearbyPackageCodec {
    data class Decoded(val dto: NearbyPackageDto, val droppedProfiles: Int = 0)

    fun encode(dto: NearbyPackageDto): ByteArray?      // gzip(json), null при сбое сериализации
    fun encodeJson(dto: NearbyPackageDto): String      // Gson().toJson(dto), читаемая форма
    fun decode(payload: ByteArray?): Decoded?          // null: не gzip / не JSON / не объект
    fun decodeJson(json: String?): Decoded?            // то же без gzip-слоя
}
```

- **Формат провода — как в master**: `GZIP(JSON(Gson))`. `encode` = `encodeJson` → UTF-8 →
  `GzipUtil.compress`; `decode` = `GzipUtil.decompress` → UTF-8 → `decodeJson`. То есть пакет,
  собранный здесь, читается мастерским экраном и наоборот (проверено тестом
  `test_encode_output_is_gzip_of_json`, где payload разжимается тем же `GzipUtil` и обязан быть
  JSON-объектом с ключом `profiles`).
- **Импортов `android.*` нет** (греп `^import android\.` → 0): только `Gson`/`JsonParser` и `GzipUtil`.
  Тестируется на JVM без Robolectric.
- **Отказ вместо исключения**: `decode(null)`, пустой массив, не-gzip байты, обрезанный payload,
  gzip с битым JSON, JSON-массив/строка → `null`; исключение наружу не выходит (`runCatching`).
- **Мягкость к чужой версии** (главное отличие от master, где `Gson().fromJson` падал на всём пакете
  из-за одного неизвестного enum): перед разбором `profiles` фильтруется по `EConfigType`.
  Профиль с `configType`, которого нет в enum этого билда (например `TUIC`, закомментированный в
  `EConfigType`), выбрасывается из пакета и считается в `Decoded.droppedProfiles`; профиль без
  `configType`, с числовым/`null` значением или не-объект в массиве — тоже; остальные профили
  приезжают. `configType`, написанный в другом регистре (`"vless"`), переписывается в каноническое
  имя enum (Gson сопоставляет enum строго по имени), `droppedProfiles` при этом 0.
- **Неизвестные секции игнорируются Gson'ом**: мастерский пакет с полем `rulesets` (в `clean-core`
  такого поля нет — решение P1, `RulesetItem` в дереве отсутствует) разбирается штатно, `rulesets` не
  попадает в DTO (тест `test_decode_json_ignores_a_legacy_rulesets_section`). Это и есть штатный
  ответ на хвост R3 приёмки P1: поле не заводим, чужие пакеты не ломаются.
- Ключи `profiles`/`subscriptions`/`settings`/`mimicryPresets` — те же имена, что в DTO из P1, так что
  JSON совместим с `NearbyPackageDtoTest`.

### 1.3 `handler/NearbyPackageImportPlan.kt` — чистые решения импорта

Без Android/`MmkvManager` (только DTO/сущности/`MimicryProfile`). Вход — пакет + `Snapshot`
локального состояния, который читает вызывающий; выход — `Plan` (что записать) и счётчики
пропущенного.

```kotlin
data class Snapshot(profiles: List<ProfileItem>, subscriptionIds: Set<String>,
                    settings: Map<String, String?>, mimicryPresetNames: Set<String>)
data class Plan(profiles, subscriptions, settings, mimicryPresets,
                skippedProfiles, skippedSubscriptions, skippedSettings, skippedMimicryPresets,
                reassignedProfiles) { val isEmpty: Boolean }

fun plan(dto: NearbyPackageDto, snapshot: Snapshot = Snapshot()): Plan
```

Доменные идентификаторы — по одному правилу на секцию:

| Секция | Идентификатор | Что делается при совпадении |
|---|---|---|
| Профили | `ProfileItem.duplicateIdentity()` — проектная «та же самая конфигурация»: игнорирует `remarks`, `description`, `subscriptionId`, `addedTime`, `configVersion` (та же identity, что у «удалить дубликаты» в `ui/main/MainServerOperations.kt:50`) | профиль не добавляется, `skippedProfiles++` |
| Подписки | `SubscriptionCache.guid` (ключ, под которым лежит подписка); guid обрезается по краям | `skippedSubscriptions++`; пустой guid сравнить нечем — тоже пропуск (в master писался случайный guid) |
| Настройки | ключ: импортируется только **отсутствующий** локально ключ (локальное значение не перезаписывается) | `skippedSettings++`; пустой ключ — тоже пропуск |
| Пресеты мимикрии | `MimicryProfile.name`, trim + case-insensitive — то же правило, что у `MmkvManager.decodeMimicryPresetsJson` (`distinctBy { it.name.lowercase() }`, `filter { name.isNotBlank() }`) | `skippedMimicryPresets++`; имя приходит обрезанным (`copy(name = trimmed)`) |

Дубли внутри самого пакета тоже отсекаются: `seen` инициализируется локальными профилями и
пополняется по ходу обхода, поэтому два одинаковых узла в одном пакете дают один добавленный и один
пропущенный.

**Переназначение подписки (`reassignedProfiles`).** В master профиль писался с тем `subscriptionId`,
что приехал, а `MmkvManager.encodeServerConfig` кладёт guid в индекс `SUB_SERVERS_<subId>`; если такой
подписки на этом устройстве нет, guid попадает в индекс, который никто не перечисляет
(`decodeAllServerList` идёт по `decodeSubsList()`), — профиль становится невидимым (ровно то, что
чистит `OrphanProfileCleaner`). Поэтому профиль, чья непустая подписка не найдена ни локально, ни
среди подписок этого же пакета, переносится в группу по умолчанию (`subscriptionId = ""` →
`DEFAULT_SUBSCRIPTION_ID`) и считается в `reassignedProfiles`; пустой `subscriptionId` не трогается.

### 1.4 `handler/NearbyPackageImporter.kt` — побочная часть (MMKV)

```kotlin
object NearbyPackageImporter {
    data class Result(addedProfiles, skippedProfiles, reassignedProfiles,
                      addedSubscriptions, skippedSubscriptions, addedSettings, skippedSettings,
                      addedMimicryPresets, skippedMimicryPresets) { added, skipped, isEmpty }

    fun collect(): NearbyPackageDto?          // пакет этого устройства для отправки; null без MMKV
    fun import(dto: NearbyPackageDto): Result? // применить пакет без дублей; null без MMKV
}
```

- Оба входа гвардятся `MmkvManager.isInitialized` (как `decodeSettingsString`/`encodeMimicryPresets`):
  до `initialize` возвращается `null`, а не падение на NPE в JVM-тесте или до старта приложения.
- `import`: `plan(dto, snapshot(dto))` → `MmkvManager.encodeSubscription(it.guid, it.subscription)` →
  `MmkvManager.encodeServerConfig(Utils.getUuid(), it)` → `MmkvManager.encodeSettings(key, value)` →
  `encodeMimicryPresets(текущие + plan.mimicryPresets)` (полный список, поэтому только при непустой
  добавке). Это те же вызовы, что в мастерском `payloadCallback`, плюс отчёт и логирование счётчиков
  (`LogUtil.i`, только числа — ни значений, ни ссылок подписок в лог не попадает).
- `snapshot(dto)` читает: профили (`decodeAllServerList().mapNotNull { decodeServerConfig(it) }`),
  id подписок (`decodeSubscriptions().map { it.guid }`), имена пресетов (`decodeMimicryPresets()`),
  а для настроек — значение по каждому ключу **из самого пакета** (`decodeSettingsString(key)`):
  в `MmkvSettingsStorage` нет `allKeys`, спрашивать чужие ключи нет нужды.
- `collect()` — мастерский `sendConfigs`: все профили (`decodeAllServerList`), все подписки, все
  пресеты, `settings = emptyMap()` (как в master: настройки не отдаются, «безопасного списка ключей»
  нет; настройки устройство-локальные). Пакет возвращается в DTO, а не в байтах — сжатие делает
  вызывающий через `NearbyPackageCodec.encode` (так `encode` остаётся единственным местом формата).
- Публичного `Nearby`/`connectionsClient` здесь нет: транспорт, QR, разрешения и токен — P8.

## 2. Отклонения от master и от плана 01 (и почему)

**2.1. Импорт не дублирует (главная цель P7).** Master писал **всё** как есть: подписки
`encodeSubscription(sub.guid, sub.subscription)`, профили — с новым случайным guid
(`encodeServerConfig(Utils.getUuid(), profile)`), настройки — поверх локальных
(`encodeSettings(k, v)`), пресеты — полным списком поверх (`encodeMimicryPresets(it)`). Повторный
импорт того же пакета давал дубли профилей, а пресеты затирались. Здесь: сверка по доменным id
(таблица §1.3), настройки и пресеты существующих имён не перезаписываются. Закреплено тестом
`a second import of the same package adds nothing` (второй проход даёт `isEmpty`, 2/1/2/1 пропусков).

**2.2. Настройки: только отсутствующие ключи.** Master перезаписывал. Причина отклонения:
настройки — device-local переключатели, и перезапись чужого значения при «шаринге конфигурации» —
дорогая ошибка, а мастерский экспортёр всё равно отдавал **пустую** карту
(`val settings = mutableMapOf<String, String>()` в `sendConfigs`), так что фактического паритета
поведения это не меняет. Ключи, приехавшие непустыми, теперь импортируются на «чистом» устройстве.

**2.3. Один неизвестный `configType` не рушит весь пакет.** В master `Gson().fromJson` бросал
исключение на неизвестном enum-значении, и импорт падал целиком (в `payloadCallback` это
`catch (e: Exception)` → «Import error»). Здесь такой профиль выбрасывается и считается
(`Decoded.droppedProfiles`), остальное приезжает. Это закрывает риск, зафиксированный в §3 отчёта 02
(«`EConfigType` — enum, при импорте пакета из другой версии неизвестное значение упадёт — обработать
в P7»).

**2.4. Профиль с неизвестной локальной подпиской переносится в группу по умолчанию.** В master он
оставался с чужим `subscriptionId` и оказывался невидимым (индекс `SUB_SERVERS_<subId>` есть, а
подписки с таким id нет). Счётчик `reassignedProfiles` показывает это в результате.

**2.5. Секции `rulesets` нет (решение P1).** Master-пакет с `rulesets` читается, поле игнорируется,
`decodeRoutingRulesets`/`encodeRoutingRulesets` не вызываются — в `clean-core` нет ни типа
`RulesetItem`, ни этих методов (`git grep` по P1 → 0). Хвост R3 приёмки P1 закрыт в пользу
«не заводить».

**2.6. Подписка с пустым guid пропускается.** В master `encodeSubscription` подставил бы
`Utils.getUuid()` и создал безымянную подписку-дубль. Здесь такой guid сравнить не с чем — пропуск.

**2.7. Пресеты — аддитивно, а не «заменить список».** `encodeMimicryPresets` хранит список целиком,
поэтому импорт дописывает новые имена (`decodeMimicryPresets() + plan.mimicryPresets`). Правило
дедупликации по имени (trim, case-insensitive) совпадает с `MmkvManager.decodeMimicryPresetsJson`,
нового хранилища/ключа (P4) не заводилось.

**2.8. Настройки в исходящем пакете — пустые, как в master.** §1.4. Если в P8 понадобится отдавать
часть настроек, это отдельное решение (список безопасных ключей), а не молчаливая выгрузка всего
`SETTING`-MMKV.

**2.9. Чего в P7 нет (осознанно, это P8).** `play-services-nearby` API (`Nearby.getConnectionsClient`,
`P2P_STAR`, `serviceId = "com.v2ray.ang.NEARBY_SYNC"`), генерация pairing-токена (6 символов) и QR
(`QRCodeWriter`), запрос разрешений, `NearbySharingScreen`/ViewModel, пункт в меню, строки
`strings_nearby.xml`, `<activity>` в манифесте. Всё это не переносилось и не компилировалось.

## 3. Тесты (+36 кейсов, JUnit 5, без Android-зависимостей)

### 3.1 `app/src/test/java/com/v2ray/ang/handler/NearbyPackageCodecTest.kt` — новый, 17 кейсов

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `test_encode_decode_roundtrip` | полный пакет (2 профиля, подписка, 2 настройки, пресет): `encode` → `decode`, все секции на месте, `droppedProfiles = 0` |
| 2 | `test_encode_output_is_gzip_of_json` | формат провода = `GZIP(JSON-объект с profiles)` (совместимость с master) |
| 3 | `test_roundtrip_keeps_typed_and_non_latin_values` | `insecure=true`, `kcpMtu=1400`, `smartPoolTolerance=25.5`, кириллица в `remarks` |
| 4 | `test_empty_package_roundtrip` | пустые списки/карты (не null) |
| 5 | `test_package_with_null_sections_roundtrip` | все секции `null` — остаются `null` |
| 6 | `test_decode_rejects_missing_and_empty_payload` | `null` и `ByteArray(0)` → `null` |
| 7 | `test_decode_rejects_plain_text_payload` | не-gzip байты → `null` |
| 8 | `test_decode_rejects_truncated_payload` | обрезанный gzip → `null` |
| 9 | `test_decode_rejects_gzip_of_invalid_json` | gzip с битым JSON → `null` |
| 10 | `test_decode_rejects_json_that_is_not_an_object` | gzip с `[1,2,3]` и со строкой → `null` |
| 11 | `test_decode_json_rejects_blank_input` | `null`/`""`/пробелы → `null` |
| 12 | `test_decode_json_ignores_a_legacy_rulesets_section` | мастерский пакет с `rulesets` разбирается, секция игнорируется |
| 13 | `test_decode_drops_a_profile_with_an_unknown_config_type` | `TUIC` выброшен (`dropped=1`), `VLESS` и `SMART_POOL` остались |
| 14 | `test_decode_drops_a_profile_without_a_usable_config_type` | нет `configType`, число, `null`, не-объект → 4 выброшено, 1 остался |
| 15 | `test_decode_accepts_a_config_type_in_another_case_and_rewrites_it` | `"vless"` → `EConfigType.VLESS`, `dropped=0` |
| 16 | `test_decode_keeps_an_empty_profile_list_when_every_entry_is_dropped` | все профили выброшены → пустой список (не `null`), секция `settings` цела |
| 17 | `test_decode_keeps_a_package_without_a_profiles_section` | пакет без `profiles` → `null`-поле, остальное читается |

### 3.2 `app/src/test/java/com/v2ray/ang/handler/NearbyPackageImportPlanTest.kt` — новый, 19 кейсов

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `an empty package plans nothing` | пакет из пустых секций → `isEmpty`, все счётчики 0 |
| 2 | `null sections are treated as empty` | все секции `null` → пустой план |
| 3 | `a fresh device takes every section of the package` | чистое устройство: 2 профиля, 1 подписка, 2 настройки, 1 пресет, пропусков 0 |
| 4 | `a second import of the same package adds nothing` | **повторный импорт**: план пуст, пропуски 2/1/2/1 |
| 5 | `duplicate profiles inside one package are added once` | дубль внутри пакета: 1 добавлен, 1 пропущен |
| 6 | `a local connection with another name or subscription is still a duplicate` | identity игнорирует `remarks`/`subscriptionId`/`addedTime` |
| 7 | `another server or another protocol is not a duplicate` | другой порт / другой протокол — не дубль |
| 8 | `a subscription this device already has is skipped by its guid` | сверка по `guid` подписки |
| 9 | `a subscription without a guid cannot be compared and is skipped` | пустой/пробельный guid → пропуск |
| 10 | `a subscription guid arrives trimmed` | `" sub-guid-1 "` → `"sub-guid-1"` |
| 11 | `a setting this device already has is never overwritten` | локальное значение не перезаписывается, новый ключ добавлен |
| 12 | `a setting with a blank key is skipped` | пустой ключ → пропуск |
| 13 | `a mimicry preset whose name is already stored is skipped in any case` | `HAPP` vs локальный `Happ` → пропуск |
| 14 | `a mimicry preset without a name is skipped` | пустые имена → пропуск |
| 15 | `a mimicry preset name arrives trimmed` | `"  Happ  "` → `"Happ"`, поля профиля сохранены |
| 16 | `a profile keeps a subscription that is here or arrives with the package` | локальная подписка и подписка из пакета сохраняются, `reassigned=0` |
| 17 | `a profile pointing at an unknown subscription moves to the default group` | `subscriptionId` → `""`, `reassigned=1` |
| 18 | `a blank subscription id is left alone and is not a reassignment` | пустой `subscriptionId` не считается переназначением |
| 19 | `importing a package twice keeps the reassignment stable` | повтор того же пакета: план пуст, переназначений 0 |

## 4. Манифест и разрешения (пункт 3 задания)

Проверено `git diff -- V2rayNG/app/src/main/AndroidManifest.xml`: в дереве уже лежит блок
`<!-- Nearby Share permissions -->` из P1 — 10 разрешений (`BLUETOOTH`, `BLUETOOTH_ADMIN`,
`ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`,
`BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` и `NEARBY_WIFI_DEVICES` с
`neverForLocation`); всего `uses-permission` в манифесте 19. Ядру P7 (кодек + импорт) **ничего не
нужно**: ни `<activity>`, ни `<service>`, ни `<receiver>`, ни метаданных; файл не менялся. Запись
`<activity>` для экрана — P8, с Compose-именем класса.

## 5. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0,
JDK 17. Параллельных сборок не запускал, чужие процессы и зомби-задачу `bg_44` не трогал, серверов и
watcher'ов не поднимал. Ошибок `No buffer space available`/`bind` в этом заходе не было.

### 5.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

Первый прогон упал на моей опечатке (`NearbyPackageImportPlan.kt:64`: `subscriptions.map` на
`Added<SubscriptionCache>` вместо `subscriptions.added.map`), исправлено одним `edit`. Второй прогон:

```
> Task :app:compileFdroidDebugKotlin
BUILD SUCCESSFUL in 4s
19 actionable tasks: 1 executed, 18 up-to-date
```

Предупреждений компилятора в моих файлах нет (в выводе `w:` — только штатное
`Deprecated 'org.jetbrains.kotlin.android' plugin usage` и `warn:` по ресурсам из прошлых шагов).

### 5.2. Точечный прогон тестов

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.dto.*" `
  --tests "com.v2ray.ang.util.*" --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain
```

Фоновая задача `bg_85`, `exit 0`, хвост вывода:

```
NearbyPackageImportPlanTest > duplicate profiles inside one package are added once() PASSED
NearbyPackageImportPlanTest > a second import of the same package adds nothing() PASSED
NearbyPackageImportPlanTest > a profile pointing at an unknown subscription moves to the default group() PASSED
OrphanProfileCleanerTest > uses raw group indexes when subscription metadata is missing() PASSED
ProfileReplacementTest > prefers a full match over a remarks-only match() PASSED
SubscriptionIndexTest > duplicateIdsKeepTheirFirstPositionWithoutWritingStorage() PASSED
GzipUtilTest > test_compress_decompress_roundtrip() PASSED
BUILD SUCCESSFUL in 42s
28 actionable tasks: 28 executed
```

### 5.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`, mtime всех XML —
`12/26/2026 05:17:00` (мой прогон, `--rerun-tasks`):

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `handler.NearbyPackageCodecTest` (новый) | **17** | 0 | 0 | 0 |
| `handler.NearbyPackageImportPlanTest` (новый) | **19** | 0 | 0 | 0 |
| `handler.OrphanProfileCleanerTest` | 8 | 0 | 0 | 0 |
| `handler.ProfileReplacementTest` | 8 | 0 | 0 | 0 |
| `handler.SubscriptionIndexTest` | 6 | 0 | 0 | 0 |
| `dto.NearbyPackageDtoTest` | 5 | 0 | 0 | 0 |
| `util.GzipUtilTest` | 5 | 0 | 0 | 0 |
| **Итого (7 файлов = 7 наборов)** | **68** | **0** | **0** | **0** |

`@Test` в исходниках: `NearbyPackageCodecTest` — 17, `NearbyPackageImportPlanTest` — 19 (совпадает с
XML). Все 36 новых кейсов — новые наборы; ранее в `handler.*` было 3 набора / 22 теста
(8 + 8 + 6) — они зелёные, регресса нет.

**Важная оговорка про каталог XML.** Прогон с `--rerun-tasks` и фильтрами перезаписывает каталог
`test-results`: сейчас в нём **7 XML** этого прогона, а не 42 набора базы P6 (183 теста). Базовая
линия `smartpool.*` + `service.*` + `ui.settings.*` (42 набора / 183 / 0 / 0 / 1) в этом куске **не
перепрогонялась** — мои правки её не касаются (изменённых существующих файлов нет, только 5 новых).
Фильтр `com.v2ray.ang.util.*` в этом прогоне поймал только `GzipUtilTest`: `UtilsTest`, `HttpUtilTest`,
`NetUtilsLanTest` лежат в пакете `com.v2ray.ang`, а не в `com.v2ray.ang.util`.

## 6. Проверка запретов заказчика

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|Binding|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|import android\.'`
по пяти новым файлам (`NearbyPackageCodec.kt`, `NearbyPackageImportPlan.kt`, `NearbyPackageImporter.kt`,
`NearbyPackageCodecTest.kt`, `NearbyPackageImportPlanTest.kt`) → **0 строк**. `Test-Path
V2rayNG\app\src\main\res\layout` → `False`. `git status --short` по моим путям — только 5 файлов
`??` (`NearbyPackageDto.kt` из P1 + 3 `main` + 2 `test`), ни одного `M` от меня, `play-services-nearby`
и `GzipUtil` не тронуты. Коммитов не делал.

## 7. НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest`** (без фильтров: `smartpool.*`, `service.*`, `ui.settings.*`,
   `core.*`, `fmt.*`, `ui.main.*`, `com.v2ray.ang.*`) — не запускался; гонялся только фильтр,
   дающий 7 наборов / 68 тестов. База P6 (42 набора / 183 / 0 / 0 / 1) не перепроверялась, но и не
   затрагивалась: новых зависимостей у существующего кода от моих файлов нет.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** — не запускались (шаг P10). Подтверждены
   только компиляция Kotlin (`compileFdroidDebugKotlin`) и unit-тесты. Линт на новые объекты (в т.ч.
   неиспользуемые пока публичные методы `encode`/`decode`/`collect`/`import` до P8) не смотрели.
3. **`NearbyPackageImporter.collect()` / `import()` в рантайме** — на JVM не исполняются: у обоих
   гейт `MmkvManager.isInitialized`, а в unit-тестах MMKV не поднимается (`isInitialized == false`),
   поэтому возвращается `null`. Проверены чтением кода и чистая часть (`NearbyPackageImportPlan`)
   тестами. Живая запись `encodeServerConfig`/`encodeSubscription`/`encodeSettings`/
   `encodeMimicryPresets`, порядок записей, счётчики после реального импорта — только чтение кода.
4. **Кросс-версийная совместимость с мастерским пакетом** — проверена только на синтетическом JSON
   с ключом `rulesets` и на синтетических же `configType` (`TUIC`, `"vless"`). Живого пакета,
   снятого с устройства на `master`, не было.
5. **Транспорт Nearby** (`play-services-nearby`, `P2P_STAR`, сокеты, разрешения Android 12+/14+,
   лимит размера payload Nearby ~32 КБ для `Payload.Type.BYTES`) — P8; здесь только формат байтов.
   Замечание к P8: gzip пакета с большим числом профилей может не влезть в один BYTES-payload, и
   тогда понадобится файловый payload — это вопрос транспорта, не кодека.
6. **Поведение импорта на устройстве** (видимость импортированных профилей в группе по умолчанию,
   отсутствие дублей в списке после повторного шаринга, появление подписок/пресетов в UI) — не
   проверялось: экрана ещё нет, телефон не поднимался.
7. **`docs/HANDOFF.md`** не обновлялся (шаг P10); `strings_nearby.xml`/строки не заводились (P8).

## 8. Гигиена этапа

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-14.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; меток `DIAG14-*` не создавалось (греп `DIAG` по моим файлам → 0); правок через
PowerShell-пайплайны не было (только `write`/`edit`); существующие файлы не менялись; коммитов не
делал; фоновых серверов и watcher'ов не оставлял.
