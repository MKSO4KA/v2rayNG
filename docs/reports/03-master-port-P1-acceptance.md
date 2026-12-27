# 03. Приёмка P1 (перенос master → clean-core)

Этап 3 (независимая приёмка), кусок **P1**. Код не правился: только чтение файлов и читающие команды
(`git status/diff/show/grep`, `Select-String`, `Get-ChildItem`) плюс один прогон Gradle.
Основание: `docs/reports/01-master-port-recon.md` (§4, §6 P1, §7), `docs/reports/02-master-port-P1.md`,
`AGENTS.md`, `docs/WORKFLOW.md` §5–§6, `docs/HANDOFF.md`. Ветка `clean-core`, рабочее дерево `E:\v2rayNG`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** по пунктам чек-листа приёмки.
Блокирующих дефектов нет; замечания R1–R2 редакционные (см. §2). Подпункты, выходящие за рамки P1
(полный прогон, линт, release-поведение), вынесены в §3 как НЕ ПРОВЕРЕНО.

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Заявленные файлы существуют и соответствуют отчёту 02 | **ПОДТВЕРЖДЕНО** | `git status --short`: `M` — `.gitignore`, `Makefile`, `V2rayNG/app/build.gradle.kts`, `V2rayNG/app/src/main/AndroidManifest.xml`, `AppConfig.kt`, `util/EncodingUtils.kt`, `util/LogUtil.kt`, `util/Utils.kt`, `app/src/test/.../UtilsTest.kt`, `V2rayNG/gradle/libs.versions.toml`; `??` — `dto/NearbyPackageDto.kt`, `util/GzipUtil.kt`, `app/src/test/.../dto/`, `app/src/test/.../util/` (ровно `NearbyPackageDtoTest.kt` и `GzipUtilTest.kt`). `git diff --stat`: 10 файлов, `94 insertions(+), 10 deletions(-)`. Все 12 заявленных в 02 файлов на месте |
| 2 | Запреты заказчика (нет `res/layout/*.xml`, `*Binding`, `BaseActivity`, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `POLICYGROUP`/`policyGroup`) | **ПОДТВЕРЖДЕНО** | `git diff \| Select-String -Pattern 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|Binding'` → **0 совпадений**. `git status --short \| Select-String -Pattern 'layout\|Binding\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager'` → **0 совпадений**. Тот же `Select-String` по четырём новым файлам (`NearbyPackageDto.kt`, `GzipUtil.kt`, `NearbyPackageDtoTest.kt`, `GzipUtilTest.kt`) → **0 совпадений**. Каталога `V2rayNG/app/src/main/res/layout/` в дереве нет |
| 3 | Константы Quick Tile сверены с `master`, без дублей | **ПОДТВЕРЖДЕНО** | В `AppConfig.kt` строки 70–82: 12 констант `PREF_QS_TILE_*` + `QS_TILE_RESERVED_ID` (`"__qs_tile_reserved_id__"`), все уникальны (`Select-String … PREF_QS_TILE` → 12 строк, дублей значений нет). `git show master:…/AppConfig.kt \| Select-String 'PREF_QS_TILE\|QS_TILE_RESERVED_ID'` даёт тот же набор из 13 имён со значениями 1:1. `diff` показывает `+11` строк: `MODE`/`TARGET_GUID` были в `clean-core` ранее (строки 70–71, не дублируются), добавлены 10 `PREF_QS_TILE_*` + `QS_TILE_RESERVED_ID`. DNS-адреса `AppConfig` не тронуты (`diff` по файлу — только блок строк 72–82) |
| 4 | `play-services-nearby` в `libs.versions.toml` и `build.gradle.kts`, версия как в master | **ПОДТВЕРЖДЕНО** | `libs.versions.toml`: `+playServicesNearby = "19.3.0"` в `[versions]`, `+play-services-nearby = { group = "com.google.android.gms", name = "play-services-nearby", version.ref = "playServicesNearby" }` в `[libraries]`. `build.gradle.kts` (строки 232–233): `// Nearby sharing` + `implementation(libs.play.services.nearby)` после `implementation(libs.reorderable)`. `git show master:V2rayNG/gradle/libs.versions.toml \| Select-String nearby` → `playServicesNearby = "19.3.0"`, `master:…/build.gradle.kts` → `implementation(libs.play.services.nearby)`. Версия и координаты совпадают; Compose/JUnit5/lint-блоки `clean-core` в `diff` не затронуты (`+3` строки, 0 удалений) |
| 5 | Nearby-разрешения в `AndroidManifest.xml`, сверка с master | **ПОДТВЕРЖДЕНО** | `git diff` манифеста: `16 insertions(+)`, **0 deletions** — только добавленный блок `<!-- Nearby Share permissions -->` после `RECEIVE_BOOT_COMPLETED`: `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` и `NEARBY_WIFI_DEVICES` (последние два с `android:usesPermissionFlags="neverForLocation"`). `git show master:…/AndroidManifest.xml \| Select-String uses-permission` — тот же набор из 10 разрешений с теми же флагами; ничего не потеряно и `<activity>`-записи master (`.ui.NearbySharingActivity`, `.ui.QsTileConfigActivity`) не добавлены (их нет в `diff`) |
| 6 | `GzipUtil` / `NearbyPackageDto` соответствуют master, без `RulesetItem` | **ПОДТВЕРЖДЕНО** | `GzipUtil.kt` (21 строка) против `git show master:…/util/GzipUtil.kt`: тело `compress`/`decompress` идентично (различие — только пробел перед переводом строки в `decompress`). `NearbyPackageDto.kt`: поля `profiles: List<ProfileItem>?`, `subscriptions: List<SubscriptionCache>?`, `settings: Map<String,String>?`, `mimicryPresets: List<MimicryProfile>?` с импортами `dto.entities.ProfileItem`, `dto.entities.SubscriptionCache`, `smartpool.MimicryProfile`; поле `rulesets` отсутствует (отклонение §4.1 отчёта 02). `git grep -n RulesetItem -- V2rayNG/app/src/main/java` → **exit 1, 0 совпадений**; в новых файлах `git grep -n 'RulesetItem\|SubscriptionItem'` → 0. Использованные типы реально существуют: `smartpool/SmartRadarCapture.kt:11` (`data class MimicryProfile`), `dto/entities/ProfileItem.kt:7`, `dto/entities/SubscriptionCache.kt:3` |
| 7 | `LogUtil` DEBUG-guard, API `d/i/w/e` не сломан | **ПОДТВЕРЖДЕНО** | `util/LogUtil.kt:52`: `if (priority < Log.INFO && !BuildConfig.DEBUG) return false` — первая строка `isEnabled`, до SmartPool-правила (строка 53) и `minPriority()` (строка 54). `git diff` файла: `2 ++`, только `+import com.v2ray.ang.BuildConfig` (строка 5) и `+guard`; сигнатуры не тронуты. В файле 8 публичных функций (строки 91–101): `d/i/w/e` по две перегрузки (`message` и `message, throwable`) — как в master/до правки |
| 8 | Тесты: XML-файлы и числа | **ПОДТВЕРЖДЕНО** | `V2rayNG\app\build\test-results\testFdroidDebugUnitTest`: 3 XML-файла (3 набора) — `TEST-com.v2ray.ang.dto.NearbyPackageDtoTest.xml` `tests="5" failures="0" errors="0" skipped="0"`, `TEST-com.v2ray.ang.util.GzipUtilTest.xml` `tests="5" failures="0" errors="0" skipped="0"`, `TEST-com.v2ray.ang.UtilsTest.xml` `tests="7" failures="0" errors="0" skipped="0"`. Итого **17 / 0 / 0 / 0** — совпадает с §5.3 отчёта 02. `<testcase>`-строки: GzipUtilTest — `test_compress_empty_array`, `test_compress_shrinks_repetitive_payload`, `test_roundtrip_utf8_text`, `test_decompress_invalid_data_throws`, `test_compress_decompress_roundtrip`; NearbyPackageDtoTest — `test_package_has_no_rulesets_field`, `test_empty_package_serialization`, `test_partial_package_keeps_nulls`, `test_json_roundtrip`, `test_generic_list_roundtrip`; UtilsTest — `test_isIpAddress`, `test_base64_decode_strips_whitespace_and_newlines`, `test_base64_decode_url_safe`, `test_parseInt`, `test_base64_decode_invalid_input`, `test_IsIpInCidr`, `test_base64_decode_without_padding` — по 1 `<testcase>` без `<failure>`/`<error>`. Соответствие исходникам: число `@Test` = 5/5/7, имена совпадают. Свежесть XML: mtime XML 01:03:24, классы `build/tmp/kotlin-classes/…` скомпилированы 01:03:20 (`GzipUtilTest`), 01:00:50 (`UtilsTest`), 00:56:32 (`NearbyPackageDtoTest`) — после mtime исходников 01:02:24, 00:59:50, 22:58:04 |
| 9 | Перепроверка Gradle-прогона | **ПОДТВЕРЖДЕНО** | См. §1.1 ниже |
| 10 | Гигиена: `tmp-agents` удалён, `docs/reports` = 01 и 02, 01 не переписывался | **ПОДТВЕРЖДЕНО** | `Get-ChildItem E:\v2rayNG\tmp-agents -Force` в начале этапа → каталог создан моей записью `worklog-03.md` (`write` с созданием родителей), т.е. до этапа 3 его не было; в нём сейчас только `worklog-03.md` (удаляется в конце этапа). `docs/reports`: `01-master-port-recon.md` (39365 б, 25.12 22:25:13) и `02-master-port-P1.md` (24119 б, 26.12 01:08:22) — третий файл только мой; mtime 01 старше 02, значит после 02 он не переписывался. Замечание: `docs/` в `.gitignore`-независимо не отслеживается git (`?? docs/`), поэтому доказательство — только порядок mtime и размер |

### 1.1. Пункт 9 — фактический прогон

Команда (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`):

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.util.GzipUtilTest" `
  --tests "com.v2ray.ang.dto.NearbyPackageDtoTest" --tests "com.v2ray.ang.UtilsTest" --console=plain
```

Итог первого запуска: `BUILD SUCCESSFUL in 4s`, 28 задач `up-to-date`, в т.ч.
`:app:compileFdroidDebugKotlin UP-TO-DATE`, `:app:compileFdroidDebugUnitTestKotlin UP-TO-DATE`,
`:app:testFdroidDebugUnitTest UP-TO-DATE` — числа в XML не переисполнялись, поэтому запущен тот же фильтр
с `--rerun-tasks`:

```
> Task :app:compileFdroidDebugKotlin
> Task :app:compileFdroidDebugUnitTestKotlin
> Task :app:testFdroidDebugUnitTest
UtilsTest > test_isIpAddress() PASSED
... (7 строк UtilsTest, 5 строк NearbyPackageDtoTest, 5 строк GzipUtilTest — все PASSED)
BUILD SUCCESSFUL in 1m 10s
28 actionable tasks: 28 executed
```

После перезапуска XML перезаписаны (mtime 01:24:39) с теми же числами:
`NearbyPackageDtoTest` `tests="5" failures="0" errors="0" skipped="0"`,
`GzipUtilTest` `tests="5" failures="0" errors="0" skipped="0"`,
`UtilsTest` `tests="7" failures="0" errors="0" skipped="0"` — **17/0/0/0**, 3 файла-набора.
Попутно подтверждено: `:app:checkFdroidDebugAarMetadata` (`play-services-nearby:19.3.0`) и
`:app:processFdroidDebugManifest` выполнились в форсированном прогоне без ошибок, т.е. сетевая проблема
этапа 2 (§4.5 отчёта 02) при приёмке не воспроизводится. Рабочее дерево после прогонов не изменилось
(`git status --short` — тот же список). Предупреждений компилятора из файлов P1 нет (список `w:` —
`SettingsMigrationHelper`, `DialerNativeService`, `SmartRadarDialog`, `SmartSubFetcher`, `HttpUtil`,
`SubMimicrySection` и др. — существовавшие ранее).

## 2. Дефекты и замечания

| ID | Приоритет | Что | Что сделать |
|---|---|---|---|
| R1 | низкий (вне P1) | В рабочем дереве есть правки, **не заявленные** в отчёте 02: `.gitignore` (`+V2rayNG/msys.properties`) и `Makefile` (`+SHELL := /bin/sh`, `+.ONESHELL:`, `LOCAL_PROPS` → `V2rayNG/msys.properties`, `+/c/Program Files/Git/mingw64/bin` в `PATH`). По `HANDOFF.md` §2/§7 это инфраструктура оркестратора, к P1 отношения не имеет | Оркестратору подтвердить авторство (или зафиксировать строкой в `HANDOFF.md`); в рамках P1 ничего не менять |
| R2 | низкий (редакционный) | В отчёте 02 §1.8 написано «`GzipUtilTest` (новый, JUnit 5, **4 теста**)», фактически 5 `@Test` и 5 `<testcase>` в XML. Тот же отчёт в §4.3 это признаёт. Также §0 называет 12 заявленных путей, а «Пункт 6» таблицы §0 говорит «логика в `EncodingUtils`, фасад в `Utils`», тогда как §1.7 объясняет перенос в `EncodingUtils` — расхождения не влияют на результат | Отчёт 02 не переписывать (WORKFLOW §7); при желании — короткая errata |
| R3 | информационный | Отклонение §4.1 (поле `rulesets` в `NearbyPackageDto` не перенесено) — **согласовано**: `RulesetItem` в `clean-core` отсутствует (`git grep` → 0), приёмка подтверждает отклонение; оно закрыто тестом `test_package_has_no_rulesets_field` | Ничего; при появлении потребности в P7 — отдельным решением |
| R4 | информационный | 11 новых констант `AppConfig` и 10 Nearby-permission пока никем не используются (экраны и сервисы — шаги P5–P8). Для P1 это ожидаемо | Ничего; учесть при линте в P10 (возможные предупреждения) |
| R5 | информационный | `Utils.tryDecodeBase64` — новый публичный метод фасада, логика в `EncodingUtils`; поведение `decode` расширено (удаляются все `\s+`, добирается `=` до кратности 4; порядок декодеров прежний, логирование из master не переносилось) | Ничего; регресс-риск по вызовам `decode` закроет полный прогон (§3) |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest`** — только 3 набора (в `app\build\test-results\testFdroidDebugUnitTest`
   лежат ровно 3 XML). В `app/src/test/java/com/v2ray/ang` сейчас **54** файла `*Test.kt` (база 52 + 2 новых).
   Базовая линия `HANDOFF.md` §3: 52 набора, `tests=171`, `failures=1` (`SmartPoolResourceBenchmarkTest.
   benchmarkScalingAcrossLimits` — порог времени), `errors=0`, `skipped=1`. Не проверено, что остальные
   наборы зелёные после правки `decode`/`tryDecodeBase64`; ожидание на P10: 54 набора, ≈185 тестов
   (171 + 14 новых: 5 `GzipUtilTest`, 5 `NearbyPackageDtoTest`, 4 в `UtilsTest`), `failures=1`, `errors=0`.
2. **`:app:assembleFdroidDebug`** — не запускался (шаг P10); сборка APK не подтверждена, только компиляция
   `compileFdroidDebugKotlin` и unit-тестов.
3. **`:app:lintFdroidDebug`** — не запускался (шаг P10); замечания линта к 10 новым permission
   (`neverForLocation`, location-разрешения) и к неиспользуемым пока `PREF_QS_TILE_*` не смотрели.
4. **DEBUG-guard `LogUtil` в release** — в JVM `BuildConfig.DEBUG=true`, ветка `return false` не исполнялась;
   проверено только чтением кода (`LogUtil.kt:52`) и diff.
5. **Android-ветки `tryDecodeBase64`** (`android.util.Base64`, `NO_WRAP` / `URL_SAFE`) в JVM недостижимы
   (стабы) — тестами покрыты только JDK-ветки `java.util.Base64` (std/url-safe).
6. **`play-services-nearby` в рантайме** (P2P_STAR, сокеты, разрешения Android 12+/14+) — только разрешение
   зависимости и компиляция; устройство с GMS не проверялось (шаг P8).
7. **Атрибуция отчёта 01** — `docs/` в git не отслеживается (`?? docs/`), неизменность `01-master-port-recon.md`
   доказана только mtime (22:25:13, старше 02) и размером (39365 б), без хеша из-за отсутствия коммита.

## 4. Рекомендация

**P1 можно считать закрытым.** Вердикт: **10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО**.
Переделывать нечего: код P1 соответствует отчёту 02 и `master` по поведению, запреты заказчика соблюдены
(0 `res/layout/*.xml`, 0 `*Binding`/`BaseActivity`/`V2RayVpnService`/`V2rayConfigManager`, 0
`POLICYGROUP`/`policyGroup`), заявленные 17 тестов в 3 наборах реально проходят (форсированный прогон
`--rerun-tasks`, `BUILD SUCCESSFUL in 1m 10s`, 28/28 задач выполнено).

Открытые хвосты, не блокирующие P1:
- **R1** — оркестратору подтвердить, что `.gitignore` и `Makefile` в рабочем дереве — его инфраструктурные
  правки (не часть переноса).
- **R2** — редакционное расхождение «4 теста» в §1.8 отчёта 02; исправлять только errata.
- Перед P10 (шаг 2) и в самом P10 — **полный прогон** `:app:testFdroidDebugUnitTest --rerun-tasks
  --no-build-cache` (54 набора, ожидается ≈185/1/0) и `:app:lintFdroidDebug`, плюс `:app:assembleFdroidDebug`.
  Эти три пункта остаются **НЕ ПРОВЕРЕНО** — они выходят за рамки куска P1.
