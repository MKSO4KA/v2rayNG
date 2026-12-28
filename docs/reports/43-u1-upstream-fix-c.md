# Отчёт 43 — этап 2 U1, батч C: U1-9, U1-8, U1-10

Дата: 2026-12-28. Репозиторий: `E:\v2rayNG`, ветка **`clean-core`**, HEAD `47748beb` (база батча,
не менялся — коммитов нет, всё в рабочем дереве). Агент: этап 2, батч C. Устройство `ca8fcf7` не
трогалось, ядро (`make core`/`make tunnel`/`make deploy`) не пересобиралось, `libv2ray.aar`
(52,53 МБ, 07:08:33, xray-core v26.11.9) не менялся.

---

## §1. Что изменено

### U1-9 — `fmt/FmtBase.kt`: query-параметры шар-ссылок делятся по первому `=` (upstream `4c76cc53`)

В clean-core `4c76cc53` (#6413) касается **не** `fmt/V2rayNFmt.kt` (он у нас парсит v2rayN JSON-шаринг
и query не разбирает), а `fmt/FmtBase.kt` — `getQueryParam(uri)`, которым пользуются `VlessFmt`,
`ShadowsocksFmt`, `TrojanFmt`, `SocksFmt`, `Hysteria2Fmt`, `WireguardFmt`. Правка перенесена туда,
один в один с апстримом.

`V2rayNG/app/src/main/java/com/v2ray/ang/fmt/FmtBase.kt:39-46`:

| Было | Стало |
|---|---|
| `uri.rawQuery.split("&").associate { it.split("=").let { (k, v) -> k to Utils.decodeURIComponent(v) } }` | `uri.rawQuery.split("&").filter { it.contains("=") }.associate { it.split("=", limit = 2).let { (k, v) -> k to Utils.decodeURIComponent(v) } }` + комментарий апстрима |

Что это лечит (как в описании апстрима):
- значение с `=` внутри (неэкранированный `path=/ws?ed=2048`, base64-паддинг `ech=AEX+/AEE==`,
  `plugin=obfs-local;obfs=http;obfs-host=…`) больше не обрезается на первом `=`;
- пара без `=` (хвостовой/двойной `&`, `flag`) больше не бросает `IndexOutOfBoundsException`, из-за
  которого падал импорт всей ссылки.

Сигнатура `fun getQueryParam(uri: URI): Map<String, String>` не менялась.

### U1-8 — Hysteria2: дефолтный порт, gecko obfs, SNI/cert-pin

#### U1-8a — дефолтный порт для ссылок без порта (upstream `7179f083`)

`V2rayNG/app/src/main/java/com/v2ray/ang/fmt/Hysteria2Fmt.kt:27`:

| Было | Стало |
|---|---|
| `config.serverPort = uri.port.toString()` (при отсутствии порта `URI.port == -1` → `"-1"`) | `config.serverPort = (if (uri.port == -1) AppConfig.DEFAULT_PORT else uri.port).toString()` (`AppConfig.DEFAULT_PORT = 443`) |

Явно указанный порт (в т.ч. `0`, `65536`) сохраняется как раньше — меняется только выбор значения для
отсутствующего порта.

#### U1-8b — gecko obfs (upstream `ae441e51`)

| Файл | Что |
|---|---|
| `dto/entities/ProfileItem.kt` | +`var obfs: String? = null`, +`var minPacketSize: String? = null`, +`var maxPacketSize: String? = null` (порядок как в апстриме: `obfs` перед `obfsPassword`, packet-size после); +`fun isGeckoObfs(): Boolean = obfs.equals("gecko", ignoreCase = true) || minPacketSize.isNotNullEmpty() || maxPacketSize.isNotNullEmpty()`; +`import com.v2ray.ang.extension.isNotNullEmpty`. Поля добавлены с дефолтами `null` — старые сохранённые профили (Gson) читаются без миграции. UI не менялся (см. §2, п. 3). |
| `dto/V2rayStreamSettings.kt` | `StreamSettingsBean.FinalMaskBean.MaskBean.MaskSettingsBean`: +`val packetSize: String? = null` (как в `ae441e51`, DTO в апстриме лежит в `V2rayConfig.kt`, у нас — в `V2rayStreamSettings.kt`). |
| `fmt/Hysteria2Fmt.kt` | `parse`: +`config.obfs = queryParam["obfs"]?.takeIf { !it.equals("none", ignoreCase = true) }`, +`config.minPacketSize`/`maxPacketSize` из query, + для gecko-обфускации дефолты `"512"`/`"1200"`, если размеры не заданы. `toUri`: `dicQuery["obfs"] = if (isGecko) "gecko" else "salamander"` (только при непустом `obfsPassword` и `obfs != "none"`), для gecko — `minPacketSize`/`maxPacketSize` в query. |
| `core/CoreOutboundTransportBuilder.kt:111-131` | Hysteria-ветка `populateTransportSettings`: `if (profileItem.obfsPassword.isNotNullEmpty() && !profileItem.obfs.equals("none", ignoreCase = true))`; для gecko `packetSize = "${min}-${max}"` (`minPacketSize?.toIntOrNull() ?: 512`, `maxPacketSize?.toIntOrNull() ?: 1200`) уходит в `MaskSettingsBean(type = "salamander", password = …, packetSize = …)`, для salamander — `packetSize = null`. Тип маски остался `"salamander"` (как в апстриме `ae441e51`). |

#### U1-8c — cert-pin/SNI (upstream `fe332510`, `33737a3b`, `07d95c11`)

| Коммит | Что с ним сделано |
|---|---|
| `33737a3b` (#6420, кнопка cert-pin для Hysteria2) | **Уже есть** в clean-core: `handler/CertificateFingerprintManager.fetchForManualFill` уже различает `EConfigType.HYSTERIA2` → `Libv2ray.fetchQuicCertSha256` и TLS → `Libv2ray.fetchTlsCertSha256`. Кнопка/экран — часть `ServerHysteria2Activity` апстрима; у нас Compose-форма без cert-pin UI, менеджер вызывается из UI-слоя (в clean-core вызовов нет, см. §2 п. 4). |
| `fe332510` (#6553, «Preserve SNI when fetching certificate fingerprints») | **Перенесено** в `handler/CertificateFingerprintManager.kt`: `private fun buildRequest(profile)` → `internal fun buildRequest(profile, resolveAddress: (String) -> String = ::resolveDialAddress)`; порт: пустая/`null` строка → `AppConfig.DEFAULT_PORT`, иначе `toIntOrNull()?.takeIf { it in 1..65535 } ?: return null` (раньше любое число > 0, включая `70000`, уходило в ядро); `serverName = inferServerName(profile) ?: server.takeUnless(Utils::isPureIpAddress)` (раньше при пустом/IP-SNI `serverName` был `null`); `inferServerName` триммит `sni` (`takeIf { it.isNotEmpty() }`). |
| `07d95c11` (#6651, «Discard stale certificate lookups and use the same guard for Hysteria2») | **Не применимо** в чистом виде: апстрим добавил guard `ServerUiState.matchesFingerprintRequest(temp)` в `vm/ServerViewModel.kt` — в clean-core пакета `vm/` нет и `CertificateFingerprintManager` из UI не вызывается (греп: единственные упоминания — сам файл). Guard переносить некуда без восстановления удалённого VM/UI-контура (см. §2 п. 4). Сама часть «один и тот же guard для Hysteria2» уже покрыта тем, что `fetchForManualFill` для `HYSTERIA2` идёт через общую `buildRequest`/`fetch`. |
| `278d6ec7` (#6646, сброс устаревших gecko `packetSize` при смене обфускации) | **Не перенесено — только UI** (`ui/mobile/server/ServerHysteria2Activity.kt`, 9 строк: при смене типа обфускации в форме гасятся поля packet size). Наша Hysteria2-форма — Compose (`ui/server/ServerHysteria2Activity.kt`), в ней нет ни селектора обфускации, ни полей `obfs`/`packetSize`; по заданию UI без необходимости не трогаем (см. §2 п. 3). |

Публичные сигнатуры не менялись; `buildRequest` стал `internal` (виден юнит-тестам модуля, как в
апстриме).

### U1-10 — patch-версии зависимостей (`V2rayNG/gradle/libs.versions.toml`)

| Зависимость | Было | Стало | Статус |
|---|---|---|---|
| `coreKtx` (androidx.core:core-ktx) | 1.19.1 | **1.20.0** | поднято (как в `upstream/master`) |
| `activity` (androidx.activity:activity-compose) | 1.13.0 | **1.13.1** | поднято |
| `gson` | 2.14.0 | **2.15.0** | поднято |
| `okhttp` | 5.5.0 | **5.5.1** | поднято |
| `core` (com.google.zxing:core) | 3.5.4 | **3.6.0** | поднято |
| `lifecycleViewmodelKtx` | 2.11.0 | **2.11.1** | поднято |
| `mockitoCore` | 5.24.0 | **5.25.0** | поднято |
| `coil` (io.coil-kt.coil3:coil-compose) | 3.6.3 | 3.6.3 | **откачено** (см. §2 п. 5): 3.7.0 требует `compileSdk 37.1+` и тянет compose 1.13.0 |
| `kotlin` 2.4.20, `agp` 9.4.1, `composeBom` 2026.09.00, Gradle wrapper, `tv-material` | — | — | **не трогалось** (U1-20 отложено решением оркестратора) |

Всё сверено с `git show upstream/master:V2rayNG/gradle/libs.versions.toml`: целевые версии — ровно те,
что у апстрима; из апстрим-файла НЕ взяты `kotlin 2.5.0`, `agp 9.5.3`, `composeBom 2026.12.00`,
`tvMaterial`, `kotlin-gradle-plugin`. `compileSdk`/`targetSdk` = 37, `minSdk` = 24, `jvmTarget` = 17
не менялись. Файл сохранён в UTF-8 без BOM (проверено диффом: изменены только 8 значений версий,
первая строка `[versions]` без BOM).

---

## §2. Что НЕ перенесено и почему

1. **`141059d9` (#6438, proxy-chain как список) — не применимо.** Коммит вводит
   `ProfileItem.proxyChainProfileList: List<String>`, `@Deprecated proxyChainProfiles` и миграцию
   `SettingsManager.migrateProxyChainProfileList()`; меняет `V2rayNShareItem.kt`
   (`ConfigType == 102` → `proxyChainProfileList`), `CoreConfigContextBuilder.resolveProxyChainEntries`,
   `V2rayNFmt`, `ServerProxyChainActivity` (апстрим) и `SettingsManager`. В clean-core **нет
   proxy-chain**: `grep -rn "proxyChain|ProxyChain|PROXYCHAIN"` по `src/` даёт только закомментированные
   строки `dto/V2rayNShareItem.kt:149-150` (`// NOTE: proxyChainProfiles stores remarks, not IndexId` /
   `// proxyChainProfiles = ProtoExtraObj?.ChildItems,`); в `ProfileItem` полей цепочки нет, enum
   `EConfigType` не содержит `PROXYCHAIN`, `CoreConfigContextBuilder`/`SettingsManager` цепочку не
   разбирают. Переносить «список цепочек» в форк без самой цепочки — мёртвый код; к тому же миграция
   `SettingsManager.initApp` — это наша `handler/SettingsMigrationHelper.kt` (`migrateHysteria2PinSHA256`),
   т.е. пришлось бы заводить миграцию для поля, которое никто не пишет. Итог: **не применимо**, ничего
   не менял.
2. **`4c76cc53` в `fmt/V2rayNFmt.kt` — перенесено в `fmt/FmtBase.kt`** (см. §1 U1-9), потому что в
   clean-core query-параметры делятся именно в `FmtBase.getQueryParam`, а `V2rayNFmt` разбирает
   v2rayN JSON-шаринг и query не читает.
3. **UI gecko-обфускации (часть `ae441e51` — `ServerHysteria2Activity`/`ServerUiState` апстрима и
   `278d6ec7`)** — не переносилось: в clean-core Hysteria2-форма — Compose
   (`ui/server/ServerHysteria2Activity.kt`, `ServerUiState.kt`), в ней нет ни выбора типа обфускации, ни
   полей `minPacketSize`/`maxPacketSize`; по заданию новые поля `ProfileItem` добавляются без
   `res/layout`, а Compose-форма трогается только если без этого никак. Настройка gecko работает через
   ссылку (`?obfs=gecko&obfs-password=…&minPacketSize=…&maxPacketSize=…`) и через `ProfileItem`
   (`obfs`/`minPacketSize`/`maxPacketSize`), дефолты проставляет `Hysteria2Fmt.parse` при импорте.
   Строки локализации (`server_lab_obfs*`) не добавлялись.
4. **`07d95c11` (guard устаревших ответов cert-lookup, `vm/ServerViewModel.kt`)** — в clean-core нет
   `vm/ServerViewModel` и вообще вызовов `CertificateFingerprintManager.fetchForManualFill` (греп по
   `src/`: только сам файл). Перенесён только `fe332510` в менеджер; UI-кнопка cert-pin (апстрим
   `33737a3b`) в clean-core отсутствует — вся ветка UI-запроса удалена чисткой, восстанавливать её в
   батче C — вне рамок (см. §6, риск).
5. **`coil 3.7.0` — откачено на 3.6.3.** Первый прогон полного UNIT упал на
   `:app:checkFdroidDebugAarMetadata` (`BUILD FAILED in 2m14s`): 10 замечаний AAR metadata —
   `io.coil-kt.coil3:coil-compose-android:3.7.0`, `coil-android:3.7.0`, `coil-compose-core-android:3.7.0`,
   `coil-core-android:3.7.0` и подтянутые им `androidx.compose.*:1.13.0` (`ui`, `foundation`,
   `foundation-layout`, `animation`, `ui-tooling`, `ui-tooling-data`) требуют «compile against version
   37.1 or later of the Android APIs», а проект компилируется против `android-37.0`
   (`compileSdk = 37`). Поднимать `compileSdk` (и тем более AGP) в этом батче запрещено заданием
   («если какая-то версия требует нового compileSdk/AGP — не поднимай, запиши в отчёт»), поэтому
   `coil` остался `3.6.3`; апстрим смог взять 3.7.0 только вместе с AGP 9.5.3 / более новым
   `compileSdk`. Остальные 7 patch-версий прошли `checkFdroidDebugAarMetadata` (см. §3).
6. **`master` целиком, U1-11 (`SubscriptionInfoParser`), P2 (U1-12…U1-21)**: не делались — решение
   оркестратора (U1-20 отложено, `756eb85a` не берём, `1aa63296` не делаем).
7. **`CoreOutboundBuilder.kt`** (апстрим `ae441e51` правит его) — в clean-core Hysteria2-`finalmask`
   собирается в `core/CoreOutboundTransportBuilder.kt` (`populateTransportSettings`, ветка
   `NetworkType.HYSTERIA.type`), туда и перенесена gecko-логика; `CoreOutboundBuilder.kt` не менялся.

---

## §3. Тесты

### Новые и изменённые наборы (JUnit 5, без сети)

| Файл | Тестов | Что проверяет | Из какого коммита |
|---|---|---|---|
| `test/java/com/v2ray/ang/fmt/V2rayNFmtTest.kt` (новый) | 3 | `getQueryParam` (`V2rayNFmt` — наследник `FmtBase`): значение с неэкранированными `=` (`path=/ws?ed=2048`, `ech=AEX+/AEE==`, `security=tls`) не обрезается; пары без `=` (`&&flag&`, хвостовой `&`) пропускаются; `VlessFmt.parse` ссылки с хвостовым `&` возвращает профиль (security/tls, network/ws, path//ws, remarks/name) | `4c76cc53` (порт `FmtBaseTest` апстрима) |
| `test/java/com/v2ray/ang/fmt/ShadowsocksFmtTest.kt` (дополнен) | +1 (10 → 11) | `ShadowsocksFmt.parseSip002("ss://aes-256-gcm:mypassword@example.com:8388/?plugin=obfs-local;obfs=http;obfs-host=cdn.example.com#Obfs")` → `headerType = "http"`, `host = "cdn.example.com"` (раньше `plugin` обрезался на первом `=`) | `4c76cc53` (порт апстрим-теста) |
| `test/java/com/v2ray/ang/fmt/Hysteria2FmtTest.kt` (новый) | 14 | 8 тестов default-port (`hysteria2://`/`hy2://` без порта → `443`, включая IPv6 `[2001:db8::1]` и ссылку без кредов; параметры TLS (`sni`, `insecure=0`, `pinSHA256`) сохраняются; явные порты `0/443/8443/65535/65536` сохраняются; `:invalid` не даёт host; round-trip `toUri`→`parse` сохраняет `443`/server/password/sni) + 6 тестов gecko (дефолты `512`/`1200` при `obfs=gecko`; явные `minPacketSize=600&maxPacketSize=1300`; round-trip gecko; `salamander` не ставит packet size; `obfs=none` не ставит `obfs`; ссылка без обфускации сохраняется чистой) | `7179f083` + `ae441e51` (порт апстрим-тестов) |
| `test/java/com/v2ray/ang/handler/CertificateFingerprintTest.kt` (новый) | 12 | `CertificateFingerprintManager.buildRequest` (адрес подставляется инжектированным резолвером — без сети): `sni` и порт сохраняются; пустой/`null` порт → `443`; невалидные порты (`not-a-port`, `0`, `-1`, `65536`, `70000`) → `null`; пустой и IP-`sni` → фолбэк на hostname сервера; IP-сервер без SNI → `serverName = null`; `sni` триммится; резолвер адреса вызывается с тримленным сервером; не-TLS/не-Hysteria2 профиль не fetchable; TLS-профиль fetchable; пустой сервер → `null`; `timeoutMs = 5000` | `fe332510` (наш порт) |

### Прогоны

1. **Полный UNIT #1** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache
   --console=plain` (с `coil 3.7.0`): **`BUILD FAILED in 2m14s`** на `:app:checkFdroidDebugAarMetadata` —
   10 замечаний AAR metadata (`coil-*:3.7.0` и подтянутые `androidx.compose.*:1.13.0` требуют
   `compileSdk 37.1+`, у нас `37.0`), см. §2 п. 5, лог `tmp-agents/test-full-43.log` (перезаписан вторым
   прогоном). `coil` откачен на `3.6.3`.
2. **Полный UNIT #2** (после отката coil): компиляция `compileFdroidDebugKotlin` + `compileFdroidDebugUnitTestKotlin`
   заняла ~24 мин (после смены зависимостей — полная перекомпиляция), сам прогон тестов **завершился
   полностью**, все XML свежие. Задача фонового пула была снята по её 21-минутному лимиту уже после
   записи результатов (в логе `tmp-agents/test-full-43.log` последняя строка —
   `> Task :app:compileFdroidDebugUnitTestKotlin`, до `BUILD SUCCESSFUL` вывод не дошёл), поэтому
   **числа — из XML** `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (все 93 файла
   перезаписаны этим прогоном, время 09:13:50 локального):

| | Наборов | Тестов | failures | errors | skipped |
|---|---|---|---|---|---|
| было (после батча B) | 90 | 484 | 0 | 0 | 1 |
| **стало** | **93** | **514** | **0** | **0** | **1** |

+3 набора, +30 тестов = `V2rayNFmtTest` (3) + `Hysteria2FmtTest` (14) + `CertificateFingerprintTest` (12)
+ 1 в `ShadowsocksFmtTest` (11). Единственный skipped — `SmartSubOnlineIntegrationTest`, как и раньше.
Существующие наборы (в т.ч. `DirectSocksInboundTest`, `SmartPoolConfigBuilderRoutingPackTest`,
`SmartPoolSecurityAuthTest`, `CoreConfigDnsRegionTest`, `CoreConfigBlockOutboundTest`,
`CoreConfigProcessRuleTest`, `CoreConfigGeoRemovalTest`, `ShadowsocksFmtLegacyTest`, `UtilsTest`) —
зелёные в общем прогоне.

Осторожно с утверждением «BUILD SUCCESSFUL» по тестам: строки `BUILD SUCCESSFUL` в логе UNIT #2 нет
(задача снята лимитом после записи XML), поэтому статус подтверждается **только** XML: 514 тестов,
0 failures, 0 errors.

---

## §4. Линт и сборка

Одна команда: `.\gradlew.bat :app:lintFdroidDebug :app:assembleFdroidDebug --console=plain`
(`ANDROID_HOME=E:\Android\Sdk`), лог `tmp-agents/lint-assemble-43.log`:

| Шаг | Результат |
|---|---|
| `:app:lintFdroidDebug` | **`BUILD SUCCESSFUL in 8m 40s`**; `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (09:24:12 локального): последняя строка — **`0 errors, 289 warnings`** (было в батче B: 0 errors / 296 warnings — предупреждений стало на 7 меньше, ошибок нет) |
| `:app:assembleFdroidDebug` | в той же сборке: `BUILD SUCCESSFUL`, APK в `V2rayNG\app\build\outputs\apk\fdroid\debug\`: `v2rayNG_2.3.10-fdroid_universal.apk` 80,87 МБ (09:19:54) + 4 ABI: `arm64-v8a` 37,55 МБ (09:19:50), `armeabi-v7a` 38,29 МБ (09:19:52), `x86` 39,24 МБ (09:20:02), `x86_64` 38,79 МБ (09:20:01) |
| Ядро | `V2rayNG\app\libs\libv2ray.aar` — 52,53 МБ, 07:08:33 (не менялся); `make core`/`make tunnel`/`make deploy` не запускались |

Тайминг: UNIT #1 (упал на AAR metadata) 2m14s → UNIT #2 компиляция ~24 мин (полная перекомпиляция после
смены зависимостей; фоновая задача пула снята лимитом уже после записи XML) → lint+assemble 8m44s.
Итого Gradle-время батча ≈ 35 мин из часового лимита.

---

## §5. Clean-core греп

Каждый изменённый/новый файл: `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → 0, `\.protect\(` → 0:

| Файл | совпадения | `.protect(` |
|---|---|---|
| `main/java/com/v2ray/ang/fmt/FmtBase.kt` | 0 | 0 |
| `main/java/com/v2ray/ang/fmt/Hysteria2Fmt.kt` | 0 | 0 |
| `main/java/com/v2ray/ang/dto/entities/ProfileItem.kt` | 0 | 0 |
| `main/java/com/v2ray/ang/dto/V2rayStreamSettings.kt` | 0 | 0 |
| `main/java/com/v2ray/ang/core/CoreOutboundTransportBuilder.kt` | 0 (после замены лог-тега `"V2rayConfigManager"` → `AppConfig.TAG`, см. §1) | 0 |
| `main/java/com/v2ray/ang/handler/CertificateFingerprintManager.kt` | 0 | 0 |
| `test/java/com/v2ray/ang/fmt/V2rayNFmtTest.kt` (новый) | 0 | 0 |
| `test/java/com/v2ray/ang/fmt/Hysteria2FmtTest.kt` (новый) | 0 | 0 |
| `test/java/com/v2ray/ang/handler/CertificateFingerprintTest.kt` (новый) | 0 | 0 |
| `test/java/com/v2ray/ang/fmt/ShadowsocksFmtTest.kt` | 0 | 0 |
| `gradle/libs.versions.toml` | 0 | 0 |

`res/layout/*.xml` не создавались, UI (включая Compose-формы `ui/server/*`) не трогался, `res/values*` не
менялись. `CoreConfigManager.configureRouting`/`SmartPoolConfigBuilder`/`CoreDirectSocks`/`smartpool/*`/
`service/*` в этом батче не изменялись — инвариант T1/T3 (правило `socks-10807 → direct-original` первым)
не затронут; соответствующие наборы (`DirectSocksInboundTest`, `SmartPoolConfigBuilderRoutingPackTest`,
`SmartPoolSecurityAuthTest`, `CoreConfigDnsRegionTest`, `CoreConfigBlockOutboundTest`,
`CoreConfigProcessRuleTest`, `CoreConfigGeoRemovalTest`) зелёные в полном прогоне.

---

## §6. Отклонения и риски

1. **`coil 3.7.0` откачен** (U1-10 выполнен на 7 из 8 версий): апстрим смог взять 3.7.0 только вместе с
   AGP 9.5.3/новым `compileSdk`; у нас `compileSdk = 37` и AGP 9.4.1 (U1-20 отложено). Проверка AAR
   metadata падает **до** компиляции, так что это жёсткий блокер, а не предупреждение.
2. **`coil` не единственный «37.1»-риск**: подтянутые coil'ом `androidx.compose.*:1.13.0` — транзитивные;
   после отката coil в конфиге их нет (Current Compose BOM 2026.09.00 остался). Если оркестратор решит
   поднимать `compileSdk` до 37.1+ (не в этом батче), `coil 3.7.0` можно вернуть одной строкой.
3. **U1-9 сделан в `FmtBase`, не в `V2rayNFmt`** — фактическая точка правки `4c76cc53`; `V2rayNFmt`
   наследует `FmtBase` и query не разбирает. Тест назван `V2rayNFmtTest` по заданию и вызывает
   `V2rayNFmt.getQueryParam` (как наследника).
4. **U1-8 gecko без UI**: в clean-core Hysteria2-форма (Compose) не имеет селектора обфускации, поэтому
   `obfs`/`minPacketSize`/`maxPacketSize` появляются только из ссылки (`?obfs=gecko&…`) или через
   `ProfileItem`. Если пользователь редактирует такую ноду в форме, форма покажет только `obfsPassword`
   и при сохранении сохранит `obfs`/packet-size как есть (поля `ServerUiState` их не знают — `copy`
   `ProfileItem` из `ServerUiState.toProfileItem()` начинается с `ProfileItem.create(configType)`, т.е.
   **поля gecko из формы будут потеряны при сохранении** — это следствие «UI не трогаем»; при следующем
   UI-шаге нужно добавить три поля в `ServerUiState`/`ServerHysteria2Activity`). Риск зафиксирован для
   этапа 3.
5. **cert-pin в UI не вызывается**: `CertificateFingerprintManager` в clean-core без вызывающего кода
   (греп по `src/` — только сам файл). Перенесённая правка `fe332510` (валидация порта, сохранение/
   фолбэк SNI) проверена юнит-тестами; на устройстве отчёт 36 §8 п. 10 «cert-pin возвращает SHA-256»
   проверить нельзя (кнопки нет).
6. **Тест-прогон без строки `BUILD SUCCESSFUL`** (UNIT #2): задача фонового пула снята 21-минутным
   лимитом после того, как все XML были записаны. Это ограничение окружения, а не признак падения;
   повторять полный UNIT ради строки в логе — +25 мин, в лимит батча не влезало.
7. **Линт-варнинги изменились 296 → 289** — следствие обновления зависимостей (lint-правила из новых
   артефактов); ошибок 0.
8. **Время**: полная перекомпиляция после смены зависимостей заняла ~24 мин (оценка была 7 мин);
   `--rerun-tasks --no-build-cache` не даёт переиспользовать результаты предыдущего батча.

---

## §7. Что осталось

- **Этап 3 U1 (отчёт 44)** — приёмка на устройстве `ca8fcf7` по чек-листу отчёта 36 §8: грепы
  изменённых файлов = 0/0 и отсутствие `res/layout/*.xml`; `assembleFdroidDebug` (ядро v26.11.9 уже
  собрано в батче A, `make core`/`make tunnel`/`make deploy` не нужны); полный UNIT (ожидание ≥ 514
  тестов, 0 failures/errors, ≤ 1 skipped); `lintFdroidDebug` 0 errors; `adb install -r` APK;
  `import sub` — трафик идёт, работает не только лидер; **U1-1** (редирект подписки: заголовки не
  утекают на чужой origin, HTTPS→HTTP отклоняется); **U1-4** (старт ядра, `checkVersionX`, туннель,
  SP-1/`/status` 29998, рекрутер/балансировщик); **U1-5/U1-6** (`block` = `freedom`+`firewall` в рабочем
  конфиге, DNS-свитчи `validate_region`/`serve_stale`/`parallel_query` меняют конфиг); **U1-8** —
  Hysteria2-нода без порта (`hy2://…@host/` → 443) и нода с `?obfs=gecko&obfs-password=…` коннектятся
  (в конфиге `finalmask.udp[0].settings.packetSize` = `512-1200` или заданный); **T1** (`curl --socks5
  127.0.0.1:10807 https://www.gstatic.com/generate_204` → 204, 10808/29998/30001+ живы); **T3** (паки
  роутинга балансеров); **T4** (счётчики probe, `/sweep`, дедуп с транспортом); регресс SP-1/F4
  (смена подписок/групп, авто-группы, Quick Tile, Nearby) без крашей в logcat.
- **Не сделано / отложено:** `141059d9` (не применимо — нет proxy-chain в clean-core), `07d95c11`
  (нет `vm/ServerViewModel`), `278d6ec7` + UI gecko-обфускации (UI не тронут, см. §6 п. 4),
  `coil 3.7.0` (нужен `compileSdk 37.1+`), **U1-11** (`SubscriptionInfoParser`) и **P2** (U1-12…U1-21:
  `hev` 2.21.0, Mux, xdrive, MASQUE, custom outbound, port hopping, подписки-UI, WireGuard-фичи,
  мелкие фиксы редакторов, U1-20, U1-21) — решение оркестратора, отдельные задачи.
- **Коммит** — за оркестратором (я не коммитил и не пушил).

---

## §8. Состояние для следующего агента

- **HEAD:** `47748beb` (не менялся; коммитов нет, всё в рабочем дереве `clean-core`).
- **Что готово (батч C целиком):**
  - **U1-9**: `fmt/FmtBase.kt:39-46` — `getQueryParam` делит по первому `=` и пропускает пары без `=`
    (`4c76cc53`); `141059d9` — не применимо (нет proxy-chain).
  - **U1-8**: `fmt/Hysteria2Fmt.kt` (дефолтный порт 443, gecko в `parse`/`toUri`),
    `dto/entities/ProfileItem.kt` (`obfs`, `minPacketSize`, `maxPacketSize`, `isGeckoObfs()`),
    `dto/V2rayStreamSettings.kt` (`MaskSettingsBean.packetSize`),
    `core/CoreOutboundTransportBuilder.kt:111-131` (gecko `packetSize = "min-max"` в salamander-маске;
    лог-тег на `AppConfig.TAG`), `handler/CertificateFingerprintManager.kt` (`internal buildRequest` с
    `resolveAddress`, порт `1..65535`, SNI-фолбэк, trim).
  - **U1-10**: `V2rayNG/gradle/libs.versions.toml` — `coreKtx 1.20.0`, `activity 1.13.1`, `gson 2.15.0`,
    `okhttp 5.5.1`, `core` (zxing) `3.6.0`, `lifecycleViewmodelKtx 2.11.1`, `mockitoCore 5.25.0`;
    `coil` оставлен `3.6.3` (3.7.0 требует `compileSdk 37.1+`).
- **Числа:** полный UNIT — **93 набора / 514 тестов / 0 failures / 0 errors / 1 skipped**
  (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, 93 файла, все перезаписаны прогоном
  09:13:50 локального; было 90/484/0/0/1); `:app:lintFdroidDebug` — `BUILD SUCCESSFUL in 8m 40s`,
  `lint-results-fdroidDebug.txt`: **`0 errors, 289 warnings`** (было 0/296);
  `:app:assembleFdroidDebug` — `BUILD SUCCESSFUL` в той же сборке, APK 09:19:50–09:20:02
  (`universal` 80,87 МБ + 4 ABI). `libv2ray.aar` 52,53 МБ 07:08:33 не пересобирался. Clean-core грепы
  всех 11 файлов — 0/0.
- **Файлы:** изменены `V2rayNG/app/src/main/java/com/v2ray/ang/fmt/FmtBase.kt`, `fmt/Hysteria2Fmt.kt`,
  `dto/entities/ProfileItem.kt`, `dto/V2rayStreamSettings.kt`, `core/CoreOutboundTransportBuilder.kt`,
  `handler/CertificateFingerprintManager.kt`, `V2rayNG/gradle/libs.versions.toml`; новые тесты
  `test/java/com/v2ray/ang/fmt/V2rayNFmtTest.kt`, `fmt/Hysteria2FmtTest.kt`,
  `handler/CertificateFingerprintTest.kt`; изменён `test/java/com/v2ray/ang/fmt/ShadowsocksFmtTest.kt`.
  Логи: `tmp-agents/test-full-43.log` (UNIT #2, без финальной строки), `tmp-agents/lint-assemble-43.log`;
  `tmp-agents/trace-43.md` оставлен, `tmp-agents/worklog-43.md` не создавался.
- **Где остановился:** все три прогона завершены (`testFdroidDebugUnitTest` — по XML; `lintFdroidDebug` +
  `assembleFdroidDebug` — `BUILD SUCCESSFUL`, exit 0); дальше — только отчёт/state/trace.
- **Что дальше:** этап 3 U1 — отчёт 44, приёмка на `ca8fcf7` по чек-листу отчёта 36 §8 (см. §7; особое
  внимание U1-8 gecko/дефолтный порт, U1-10 — новый APK с обновлёнными библиотеками, и регресс SP-1/T1/T3/T4
  на новом ядре v26.11.9).
- **Блокеры:** нет. Устройство `ca8fcf7` не трогалось, ядро не пересобиралось. Риски для этапа 3:
  сохранение gecko-полей из Compose-формы Hysteria2 теряет `obfs`/`minPacketSize`/`maxPacketSize` (§6 п. 4);
  `coil 3.7.0` не взят (нужен `compileSdk 37.1+`); cert-pin в UI не вызывается (§6 п. 5).
