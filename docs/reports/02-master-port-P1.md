# 02. Этап 2 (реализация), кусок P1 — фундамент: константы, зависимости, утилиты, DTO, тесты

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§0, §4, §6 пункт **P1**, §7), `AGENTS.md`, `docs/WORKFLOW.md`.

## 0. Что сделано — сводка

Шаг **P1** выполнен целиком, кроме одного пункта (`rulesets` в DTO — пропущен осознанно, см. §4).
Новых `res/layout/*.xml`, `BaseActivity`, `*Binding`, `RecyclerView`-адаптеров и XML-экранов **не добавлено**;
из master переносилось только поведение/константы, файлы master не копировались.

| Пункт P1 | Статус | Файл |
|---|---|---|
| 1. Константы Quick Tile | сделано (11 новых; 2 уже были) | `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt` |
| 2. Зависимость `play-services-nearby` | сделано | `V2rayNG/gradle/libs.versions.toml`, `V2rayNG/app/build.gradle.kts` |
| 3. Nearby-разрешения | сделано (10 permission) | `V2rayNG/app/src/main/AndroidManifest.xml` |
| 4. `GzipUtil` | новый файл (по master) | `V2rayNG/app/src/main/java/com/v2ray/ang/util/GzipUtil.kt` |
| 5. `NearbyPackageDto` | новый файл, адаптирован к `clean-core` | `V2rayNG/app/src/main/java/com/v2ray/ang/dto/NearbyPackageDto.kt` |
| 6. DEBUG-guard в `LogUtil` | сделано, сигнатуры не тронуты | `V2rayNG/app/src/main/java/com/v2ray/ang/util/LogUtil.kt` |
| 7. `decode` / `tryDecodeBase64` | сделано (логика в `EncodingUtils`, фасад в `Utils`) | `util/EncodingUtils.kt`, `util/Utils.kt` |
| 8. Тесты | 3 файла: новый, новый, +4 кейса | `util/GzipUtilTest.kt`, `dto/NearbyPackageDtoTest.kt`, `UtilsTest.kt` |
| 9. ПРОПУЩЕНО | поле `rulesets` в `NearbyPackageDto` | см. §4 «Отклонения» |

## 1. Правки по файлам

### 1.1 `AppConfig.kt` — константы Quick Tile (I1)

Сверено: `git grep -n PREF_QS_TILE` по `clean-core` давал только `PREF_QS_TILE_MODE` и
`PREF_QS_TILE_TARGET_GUID` — они **уже есть**. В master блок из 13 констант (12 `PREF_QS_TILE_*` +
`QS_TILE_RESERVED_ID`), поэтому добавлено **11 новых** (значения 1:1 из
`git show master:V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt`):

```kotlin
const val PREF_QS_TILE_VAL = "pref_qs_tile_val"
const val PREF_QS_TILE_GIST_URL = "pref_qs_tile_gist_url"
const val PREF_QS_TILE_INTERVAL = "pref_qs_tile_interval"
const val PREF_QS_TILE_TOLERANCE = "pref_qs_tile_tolerance"
const val PREF_QS_TILE_BLOCKLIST_URL = "pref_qs_tile_blocklist_url"
const val PREF_QS_TILE_BLOCKLIST_JSON = "pref_qs_tile_blocklist_json"
const val PREF_QS_TILE_AUTO_UPDATE = "pref_qs_tile_auto_update"
const val PREF_QS_TILE_AUTO_UPDATE_INTERVAL = "pref_qs_tile_auto_update_interval"
const val PREF_QS_TILE_LAST_UPDATE = "pref_qs_tile_last_update"
const val PREF_QS_TILE_RULE_REMARKS = "pref_qs_tile_rule_remarks"
const val QS_TILE_RESERVED_ID = "__qs_tile_reserved_id__"
```

DNS-адреса `AppConfig` из master (**регресс** `:f9f9`→`:f8f9` по §5 п.5 разведки) **не тронуты**.
Остальные константы `AppConfig` не менялись.

### 1.2 Зависимость `play-services-nearby` (I2)

`V2rayNG/gradle/libs.versions.toml`:
- в `[versions]`: `playServicesNearby = "19.3.0"` (версия из master `libs.versions.toml`;
  своих `play-services-*` в `clean-core` нет — пересечения версий не возникло);
- в `[libraries]`: `play-services-nearby = { group = "com.google.android.gms", name = "play-services-nearby", version.ref = "playServicesNearby" }`.

`V2rayNG/app/build.gradle.kts` — в блок `dependencies`, после `implementation(libs.reorderable)`:
`implementation(libs.play.services.nearby)` (одна строка, как в master). Compose/JUnit5/lint-настройки
`clean-core` не тронуты; `signing из local.properties` и прочие master-правки `build.gradle.kts` **не брались**.

### 1.3 `AndroidManifest.xml` — Nearby-разрешения (I3)

Добавлен блок `<!-- Nearby Share permissions -->` после `RECEIVE_BOOT_COMPLETED`, до `<application>`;
10 строк, как в master (`git show master:V2rayNG/app/src/main/AndroidManifest.xml`):

- `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`,
  `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`;
- `BLUETOOTH_SCAN` и `NEARBY_WIFI_DEVICES` — с `android:usesPermissionFlags="neverForLocation"`.

Ни одно из них ранее в манифесте `clean-core` не встречалось; ничего не удалялось и не переписывалось.
`<activity>`-записи master (`.ui.NearbySharingActivity`, `.ui.QsTileConfigActivity`) **не добавлялись** —
экранов ещё нет (шаги P6/P8), и они должны быть Compose-именами по §5 п.4 разведки.

### 1.4 `util/GzipUtil.kt` — новый файл (I4)

Перенос по master как есть, стиль `clean-core` сохранён:

```kotlin
object GzipUtil {
    fun compress(data: ByteArray): ByteArray
    fun decompress(data: ByteArray): ByteArray
}
```

`compress` пишет через `GZIPOutputStream(ByteArrayOutputStream).use { it.write(data) }`,
`decompress` читает через `GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }`.
Никаких Android-зависимостей — тестируется на JVM.

### 1.5 `dto/NearbyPackageDto.kt` — новый файл, адаптирован (I5)

```kotlin
package com.v2ray.ang.dto

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.smartpool.MimicryProfile

data class NearbyPackageDto(
    val profiles: List<ProfileItem>?,
    val subscriptions: List<SubscriptionCache>?,
    val settings: Map<String, String>?,
    val mimicryPresets: List<MimicryProfile>?
)
```

Адаптация типов (в master было `dto.ProfileItem`, `dto.SubscriptionCache`, `dto.MimicryPreset`,
`List<RulesetItem>`):
- `ProfileItem` → `com.v2ray.ang.dto.entities.ProfileItem` (проверено: существует);
- `SubscriptionCache` → `com.v2ray.ang.dto.entities.SubscriptionCache` (существует);
- `MimicryPreset` → `com.v2ray.ang.smartpool.MimicryProfile` (в `clean-core` класса `MimicryPreset` нет,
  дубль мимикрии по §3 разведки не заводим);
- `rulesets: List<RulesetItem>?` — **убрано**, см. §4.

### 1.6 `util/LogUtil.kt` — DEBUG-guard (I6)

Публичные функции (`d/i/w/e` в двух перегрузках каждая) и их сигнатуры **не менялись**.
В `private fun isEnabled(priority: Int, tag: String = "")` добавлена первая строка из master:

```kotlin
if (priority < Log.INFO && !BuildConfig.DEBUG) return false
```

`SmartPool`-правило (`if (tag == "SmartPool") return priority >= Log.INFO`) и `minPriority()` оставлены
как есть — DEBUG-guard только отсекает `VERBOSE/DEBUG` в не-DEBUG сборках. Добавлен импорт
`com.v2ray.ang.BuildConfig` (класс `LogUtil` лежит в `com.v2ray.ang.util`).

### 1.7 `decode` / `tryDecodeBase64` (I7)

Проверено, что уже есть в `clean-core`: `Utils.decode` существовал, но **делегировал** в
`EncodingUtils.decode` (`git grep "fun decode\|fun tryDecodeBase64"` — `tryDecodeBase64` в `Utils` не было,
в `EncodingUtils` он был `private`). В master логика лежит в `Utils`, в `clean-core` весь base64 —
в `EncodingUtils` (стиль `clean-core`: `Utils` — тонкий фасад). Поэтому поведение master перенесено в
`EncodingUtils`, а `Utils` получил фасад-метод (чтобы API совпадал с планом P1):

`util/EncodingUtils.kt`:
```kotlin
private val WHITESPACE_REGEX = Regex("\\s+")

fun decode(text: String?): String {
    if (text.isNullOrEmpty()) return ""
    val cleanText = text.replace(WHITESPACE_REGEX, "")
    return tryDecodeBase64(cleanText) ?: cleanText.trimEnd('=').let { tryDecodeBase64(it) }.orEmpty()
}

fun tryDecodeBase64(text: String?): String? {   // было private → стало public
    if (text.isNullOrEmpty()) return null
    val padCount = (4 - text.length % 4) % 4
    val padded = text + "=".repeat(padCount)
    return runCatching {
        java.util.Base64.getDecoder().decode(padded).toString(Charsets.UTF_8)
    }.recoverCatching {
        java.util.Base64.getUrlDecoder().decode(padded).toString(Charsets.UTF_8)
    }.recoverCatching {
        Base64.decode(padded, Base64.NO_WRAP).toString(Charsets.UTF_8)
    }.recoverCatching {
        Base64.decode(padded, Base64.NO_WRAP.or(Base64.URL_SAFE)).toString(Charsets.UTF_8)
    }.getOrNull()
}
```

`util/Utils.kt`: добавлена строка `fun tryDecodeBase64(text: String?): String? = EncodingUtils.tryDecodeBase64(text)`
(рядом с `decode`; `decode` по-прежнему делегирует в `EncodingUtils`).

Что изменилось в поведении против прежнего `clean-core`: (1) удаляются **все** пробельные символы
(`\s+`), а не только `\r`/`\n`; (2) перед декодированием добираются `=` до кратности 4; (3) порядок
декодеров прежний (JDK std → JDK URL-safe → android `NO_WRAP` → android `NO_WRAP|URL_SAFE`), поэтому на
JVM-тестах android-ветки не нужны. Логирование из master в `decode` не переносилось (тел/ключей в логах нет).

### 1.8 Тесты (T1–T3)

- `V2rayNG/app/src/test/java/com/v2ray/ang/util/GzipUtilTest.kt` (новый, JUnit 5, 4 теста):
  `test_compress_decompress_roundtrip`, `test_compress_empty_array`, `test_roundtrip_utf8_text`,
  `test_decompress_invalid_data_throws` (`assertThrows(IOException::class.java)`).
- `V2rayNG/app/src/test/java/com/v2ray/ang/dto/NearbyPackageDtoTest.kt` (новый, JUnit 5, 5 тестов):
  `test_json_roundtrip`, `test_empty_package_serialization`, `test_partial_package_keeps_nulls`,
  `test_generic_list_roundtrip`, `test_package_has_no_rulesets_field`. Используется Gson (та же
  библиотека, что в проде); фикстуры синтетические — сервер `example.com`, подписка `example.com/sub`,
  никаких реальных токенов/ссылок.
- `V2rayNG/app/src/test/java/com/v2ray/ang/UtilsTest.kt` (существующий, +4 теста):
  `test_base64_decode_strips_whitespace_and_newlines`, `test_base64_decode_without_padding`,
  `test_base64_decode_url_safe`, `test_base64_decode_invalid_input`. Ранее base64-кейсов в `UtilsTest`
  не было (в файле были только `test_parseInt`, `test_isIpAddress`, `test_IsIpInCidr`).

## 2. Что НЕ делалось (рамки P1)

- Никаких `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеров, XML-экранов.
- Не возвращались `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, легаси `MmkvManager`.
- `policyGroup`/`POLICYGROUP` не вводились ни одной строкой (в новом коде — 0 совпадений).
- Не переносились: `HttpUtil.getUrlContentWithCustomHeaders` (отдельный пункт §4 разведки, не входит в
  перечень P1), `GistRuleProvider`, `AutoOutboundBuilder`, `MimicryPreset`, `QuickTileManager`,
  `strings_nearby.xml`, `strings.xml`/`arrays.xml` (это шаги P2–P9).
- Сборка `assembleFdroidDebug`, линтер, `make core/tunnel/deploy` — вне P1.

## 3. Риски и что проверить дальше

- `NearbyPackageDto` сериализуется Gson'ом: `EConfigType` — enum, при импорте пакета из другого
  устройства/версии неизвестное значение упадёт — обработать в P7 (`NearbyPackageCodec`), не в P1.
- Реальная работа `play-services-nearby` (sockets, `P2P_STAR`) в JVM не проверяется — только компиляция.
- DEBUG-guard меняет объём логов в release; на устройстве глазами не смотрели (см. §6 отчёта, НЕ ПРОВЕРЕНО).

## 4. Отклонения от плана и пропущенное

**4.1. ПРОПУЩЕНО: поле `rulesets` в `NearbyPackageDto`.** В master DTO содержит
`val rulesets: List<RulesetItem>?`. Проверка по `clean-core`:
`git grep -rn "class RulesetItem\|data class RulesetItem" -- V2rayNG/app/src/main/java` → **0 совпадений**
(слово `Ruleset` встречается только в `SettingsManager.routingRulesetsBypassLan` и `VpnBuilderHelper` —
это строки/настройки, а не тип). Вводить удалённый master-класс `RulesetItem` запрещено ограничением
заказчика («ничего из удалённого возвращать нельзя»), поэтому поле **не добавлено**; при реализации P7
(кодек Nearby) сюда можно добавить отдельное поле с типом из `clean-core`, если появится потребность.
Решение зафиксировано тестом `NearbyPackageDtoTest.test_package_has_no_rulesets_field`
(проверяет, что в JSON пакета нет ключа `rulesets`).

**4.2. Отклонение по размещению base64-логики.** План P1 называет `util/Utils.kt`
(`decode`/`tryDecodeBase64`). Фактически в `clean-core` base64 уже жил в `EncodingUtils`, а
`Utils.decode` был однострочной делегацией (`git grep` по `Utils.kt` до правок: `fun decode(text: String?) = EncodingUtils.decode(text)`,
`tryDecodeBase64` — `private` в `EncodingUtils`). Чтобы не дублировать логику и не ломать стиль `clean-core`,
поведение master (чистка `\s+`, добор `=` до кратности 4) внесено в `EncodingUtils`, а `Utils.decode`
остался делегацией и получил фасад `Utils.tryDecodeBase64`. Публичный API `Utils` при этом совпадает с
планом (метод `tryDecodeBase64` теперь есть в `Utils`).

**4.3. Отклонение по числу тестов `GzipUtilTest`: 5, а не 4.** В §1.8 указано «4 теста» — это было
состояние до правки. Первый прогон показал падение моего собственного теста: ассерт
`compressed.size < original.size` на 84-байтном JSON невыполним (заголовок/трейлер gzip ~20 байт), т.е.
ошибка была в тесте, а не в `GzipUtil` (код перенесён из master без изменений). Исправлено: roundtrip-тест
оставлен без проверки размера, а проверка сжатия вынесена в отдельный
`test_compress_shrinks_repetitive_payload` (20× повтор JSON → сжатие заметно). Итог: `GzipUtilTest` — 5 тестов.

**4.4. Инцидент с `UtilsTest.kt` (исправлен).** Первая правка `UtilsTest` через `edit` с `oldString: "}"`
попала в первую закрывающую скобку файла, из-за чего новые тесты оказались локальными функциями внутри
`test_parseInt`, а остальные методы — вне класса. Прогон упал на discovery:
`JUnit Jupiter > initializationError ... DiscoveryIssueException` (методы
`test_parseInt$test_base64_decode_*` — `private static`). Файл перезаписан целиком корректно
(`write`), после чего прогон зелёный. Код приложения при этом не страдал.

**4.5. Сетевые сбои (не по вине кода).** Первые попытки компиляции (`bg_34`, `bg_39`/`bg_40`) падали на
`:app:checkFdroidDebugAarMetadata`: `Could not resolve com.google.android.gms:play-services-nearby:19.3.0` →
`No buffer space available (maximum connections reached?): connect`. Тот же сбой воспроизводился и вне
Gradle (ошибка `bind: ... the system lacked sufficient buffer space`), т.е. это было общесистемное
истощение сокетов. Сетевую причину устранил оркестратор (утечка сокетов в чужом процессе, свежий
Gradle-демон), после чего компиляция с моими правками прошла успешно. Код/зависимость при этом не менялись.

**4.6. Что сознательно не делалось (вне P1).** `HttpUtil.getUrlContentWithCustomHeaders` (пункт §4.6
разведки — не входит в перечень P1), `strings_nearby.xml`, `strings.xml`/`arrays.xml` (`qs_tile_*`),
`<activity>`-записи Nearby/QS в манифесте, `QuickTileManager`, `GistRuleProvider`, `AutoOutboundBuilder`,
`MimicryPreset`. Никаких `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеров, XML-экранов,
`V2RayVpnService`/`V2rayConfigManager`/`V2RayServiceManager`/легаси `MmkvManager`, `policyGroup`/`POLICYGROUP`
в новом коде нет (проверено `git diff` по своим файлам — в добавленных строках совпадений с
`policyGroup|POLICYGROUP|BaseActivity|Binding` нет).

## 5. Сборка и тесты — фактические результаты

### 5.1. Компиляция main

`:app:compileFdroidDebugKotlin` с моими правками прошла успешно (запуск оркестратора после снятия
сетевой причины; цитата оркестратора, подтверждённая моим прогоном тестов, где эта же задача стоит
`UP-TO-DATE`):

```
BUILD SUCCESSFUL in 3m 29s
> Task :app:compileFdroidDebugKotlin
```

В моих последующих прогонах тестов: `> Task :app:compileFdroidDebugKotlin UP-TO-DATE` — значит, main с
моими правками не менялся после той успешной компиляции.

### 5.2. Точечный прогон тестов (фильтром)

Команда (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`):

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.util.GzipUtilTest" `
  --tests "com.v2ray.ang.dto.NearbyPackageDtoTest" --tests "com.v2ray.ang.UtilsTest" --console=plain
```

Итог последнего прогона: `BUILD SUCCESSFUL in 9s`, `17 tests completed, 0 failed`. Цитата (сокращённо):

```
> Task :app:testFdroidDebugUnitTest
GzipUtilTest > test_compress_empty_array() PASSED
GzipUtilTest > test_compress_shrinks_repetitive_payload() PASSED
GzipUtilTest > test_roundtrip_utf8_text() PASSED
GzipUtilTest > test_decompress_invalid_data_throws() PASSED
GzipUtilTest > test_compress_decompress_roundtrip() PASSED
UtilsTest > test_isIpAddress() PASSED
UtilsTest > test_base64_decode_strips_whitespace_and_newlines() PASSED
UtilsTest > test_base64_decode_url_safe() PASSED
UtilsTest > test_parseInt() PASSED
UtilsTest > test_base64_decode_invalid_input() PASSED
UtilsTest > test_IsIpInCidr() PASSED
UtilsTest > test_base64_decode_without_padding() PASSED
NearbyPackageDtoTest > test_package_has_no_rulesets_field() PASSED
NearbyPackageDtoTest > test_empty_package_serialization() PASSED
NearbyPackageDtoTest > test_partial_package_keeps_nulls() PASSED
NearbyPackageDtoTest > test_json_roundtrip() PASSED
NearbyPackageDtoTest > test_generic_list_roundtrip() PASSED
BUILD SUCCESSFUL in 9s
```

Промежуточный прогон (до правки §4.3/§4.4) дал: 16 тестов, 1 failed (`GzipUtilTest.test_compress_decompress_roundtrip`,
`GzipUtilTest.kt:21` — ассерт размера), затем discovery-падение из §4.4 — оба дефекта были в моих тестах и исправлены.

### 5.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`:

| Файл набора | tests | failures | errors | skipped |
|---|---|---|---|---|
| `TEST-com.v2ray.ang.dto.NearbyPackageDtoTest.xml` | 5 | 0 | 0 | 0 |
| `TEST-com.v2ray.ang.util.GzipUtilTest.xml` | 5 | 0 | 0 | 0 |
| `TEST-com.v2ray.ang.UtilsTest.xml` | 7 | 0 | 0 | 0 |
| **Итого (3 файла = 3 набора)** | **17** | **0** | **0** | **0** |

База до правок (по разведке §7): 52 файла наборов в `app/src/test/java/com/v2ray/ang/**`; сейчас добавлено
2 новых файла (`util/GzipUtilTest.kt`, `dto/NearbyPackageDtoTest.kt`) → 54 файла с тестами. Полный прогон
всех наборов в этом куске **не запускался** (по указанию — только фильтр), поэтому общий зелёный статус
всех 54 наборов в P1 не подтверждается (см. §6).

## 6. НЕ ПРОВЕРЕНО

- **Полный `:app:testFdroidDebugUnitTest`** (все наборы) — не запускался, только фильтр по 3 наборам.
  В частности не перепроверены наборы, которые используют `Utils.decode` (`HttpUtilTest` и др.),
  хотя изменение `decode` (чистка `\s+` + добор `=`) строго расширяет принимаемый вход.
- **`:app:assembleFdroidDebug`** — не запускалась (шаг P10).
- **`:app:lintFdroidDebug`** — не запускался; возможные замечания линта по новым 10 permission
  (`neverForLocation`, location-разрешения) и по неиспользуемым пока константам `PREF_QS_TILE_*` не смотрели.
- **Поведение DEBUG-guard `LogUtil`** в release-сборке и в logcat на устройстве — не проверялось
  (в JVM-тестах `BuildConfig.DEBUG=true`, ветка отсечения не исполнялась).
- **Android-ветки `tryDecodeBase64`** (`android.util.Base64`) — в JVM недостижимы (стабы), тестами покрыты
  только JDK-ветки (`java.util.Base64` std/url-safe).
- **`play-services-nearby:19.3.0` в рантайме** (P2P_STAR, сокеты, разрешения на Android 12+/14+) —
  только разрешение зависимости при компиляции; на устройстве не проверялось (шаг P8).
- **`Utils.decode` на реальных подписках/конфигах приложения** — не прогонялось вручную.

