# Отчёт 41 — U1, этап 2, батч A: U1-4 (ядро) + U1-1, U1-2, U1-3

Дата: 2026-12-28. Репозиторий: `E:\v2rayNG`, ветка **`clean-core`**, HEAD `74969401` (база батча,
не менялся — коммитов нет). Агент: этап 2, батч A. Устройство `ca8fcf7` не трогалось.

---

## §1. Что изменено

Ровно четыре пункта плана (отчёт 36 §5, решения оркестратора — `docs/state/u1.md`).

### U1-4 — сабмодуль `AndroidLibXrayLite` → `00e805b` (xray-core v26.11.9)

| Что | Было | Стало |
|---|---|---|
| Указатель сабмодуля | `ea96a7f` (v26.9.30) | **`00e805b`** (v26.11.9-8-g00e805b, detached) |
| `git submodule status AndroidLibXrayLite` | ` ea96a7f9c33d…` | `+00e805b705cbd…` (и `M AndroidLibXrayLite` в `git status` родителя) |
| Artifacts | `make core` → `AndroidLibXrayLite\libv2ray.aar` 52,53 МБ, 07:08:10 | `make deploy` → `V2rayNG\app\libs\libv2ray.aar` **52,53 МБ, 2026-12-28 07:08:33** |

Команды и время:
- `git -C AndroidLibXrayLite checkout --detach 00e805b` — только смена указателя, внутри сабмодуля
  `git -C AndroidLibXrayLite status --short` пуст (правок внутри нет), ABI/`extractNativeLibs` не
  трогались;
- `C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && export HTTPS_PROXY=socks5h://127.0.0.1:4007
  HTTP_PROXY=socks5h://127.0.0.1:4007 && make core"` — **exit 0, 16 мин 41 с** (Go-модули нового
  xray-core качались через socks-прокси, затем gomobile bind: `jar: libv2ray/CoreController.class`,
  `jni/{armeabi-v7a,arm64-v8a,x86,x86_64}/libgojni.so`, `aar: classes.jar`);
- `make deploy` — скопировал `libv2ray.aar` и 4 ABI `libhev-socks5-tunnel.so` + `hev-socks5-tunnel-bin`
  в `V2rayNG/app/libs` (`DONE! Artifacts deployed`).

Проверка совместимости `CoreController.startLoop`/`CoreNativeManager`: правок в Kotlin **не
потребовалось** — `:app:assembleFdroidDebug` компилирует `CoreNativeManager.kt`,
`CoreServiceManager.kt` (`coreController.startLoop(config, tunFd)`) и `CoreDelayTester`/`Libv2ray`
против нового `classes.jar` без изменений (см. §4).

### U1-1 — `V2rayNG/app/src/main/java/com/v2ray/ang/util/HttpUtil.kt` (upstream `96333136` + `c2247269`)

| Строки | Было | Стало |
|---|---|---|
| 27–28 | `getUrlContent`: `val url = request.url ?: return null` → `Request.Builder().url(url)` | `val url = request.url?.toHttpUrlOrNull() ?: return null` — некорректный URL отбраковывается **до** `Request.Builder` (upstream `c2247269`) |
| 52–100 | `getUrlContentWithUserAgent`: `var currentUrl = request.url` (String), на **каждой** итерации цикла редиректов `applyEmbeddedBasicAuthHeader(currentUrl, …)` + все `requestHeaders` из `request.requestHeaders` + ручной `Proxy-Authorization` | `currentUrl` — `HttpUrl`, `originalUrl` вычисляется **один раз**: `request.url?.toHttpUrlOrNull() ?: throw IOException("Invalid request URL")`; `headersMap` считается один раз до цикла; внутри `if (isSameOrigin(originalUrl, currentUrl))` применяются embedded Basic Auth и `requestHeaders`, и **только** там |
| 71 | `LogUtil.d(TAG, "Adding custom header: $key = $value")` — значение токена в логе | `LogUtil.d(TAG, "Adding custom header: $key")` — только имя |
| 76–90 (было) | ручной `requestBuilder.header("Proxy-Authorization", Credentials.basic(...))` в цикле | **убран** из цикла: прокси-аутентификация идёт через `proxyAuthenticator` в `buildOkHttpClient` (как в upstream), к чужому origin заголовок не уходит никогда |
| 84–88 | `resolveLocation(currentUrl, location) ?: throw IOException(...)` (строковый резолв) | `val nextUrl = resolveRedirectTarget(currentUrl, location) ?: throw IOException("Failed to resolve redirect location")` (`toHttpUrlOrNull()`), затем `if (isHttpsDowngrade(currentUrl, nextUrl)) throw IOException("HTTPS to HTTP redirect is not allowed")` |
| 100–110 | — | три чистых хелпера без сети: `internal fun isSameOrigin(a: HttpUrl, b: HttpUrl): Boolean` (scheme+host+port), `internal fun isHttpsDowngrade(from: HttpUrl, to: HttpUrl): Boolean`, `internal fun resolveRedirectTarget(base: HttpUrl, location: String): HttpUrl?` |

Сигнатура публичного API не менялась: `getUrlContent(UrlContentRequest): String?`,
`getUrlContentWithUserAgent(UrlContentRequest): String` (единственный вызов —
`handler/AngSubscriptionUpdater.kt:61`). `getUrlContent`/`downloadToFile` (одиночный запрос, без
цикла редиректов) сохранили прежнее поведение, кроме проверки URL в `getUrlContent`.

### U1-2 — `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreOutboundProtocolBuilder.kt` (upstream `5cb002f6`)

`toOutboundWireguard` (строки 99–120):

| Было (103–104) | Стало (105–108) |
|---|---|
| `rawDNS = … ?: listOf(AppConfig.WIREGUARD_LOCAL_REMOTE_DNS)`; в IPv4-ветке `.ifEmpty { listOf(AppConfig.WIREGUARD_LOCAL_REMOTE_DNS) }` | `val defaultDns = AppConfig.WIREGUARD_LOCAL_REMOTE_DNS.split(",").map { it.trim() }`; `rawDNS = … ?: defaultDns`; IPv4-фолбэк — `defaultDns.filter { !it.contains(":") }` |

Причина: `WIREGUARD_LOCAL_REMOTE_DNS` — одна строка `"1.1.1.1,1.0.0.1,2606:4700:4700::1111,2606:4700:4700::1001"`,
ядро получало её одним элементом списка и падало на старте (`panic: ParseAddr("1.1.1.1,1.0.0.1,…")`).
Теперь в `remoteDNS` уходит список отдельных адресов; наш дополнительный частный случай
`rawDNS.size == 1 && rawDNS[0] == "local"` сохранён. `CoreOutboundBuilder.kt:39` (`peers =
listOf(WireGuardBean())`) правки не требовал — дефолтный peer уже создаётся.

### U1-3 — `V2rayNG/app/src/main/java/com/v2ray/ang/handler/SettingsManager.kt` (upstream `1379905a`)

| Строки | Было | Стало |
|---|---|---|
| 77–81 `getDomesticDnsServers` | `domesticDns.split(",").filter { isPureIpAddress(it) \|\| isCoreDNSAddress(it) }` | `parseDnsServers(domesticDns) { Utils.isPureIpAddress(it) \|\| Utils.isCoreDNSAddress(it) }` |
| 83–87 `getRemoteDnsServers` | то же | `parseDnsServers(remoteDns) { … }` |
| 89–92 `getVpnDnsServers` | `vpnDns.split(",").filter { Utils.isPureIpAddress(it) }` | `parseDnsServers(vpnDns) { Utils.isPureIpAddress(it) }` |
| 94–105 | — | `internal fun parseDnsServers(raw: String, isValid: (String) -> Boolean): List<String> = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() && isValid(it) }` (Kdoc по образцу upstream) |

Баг: `"1.1.1.1, 8.8.8.8"` — второй адрес с ведущим пробелом молча отбрасывался валидатором. Формат
`PREF_DNS_*` не менялся (инвариант T4 соблюдён), `getSocksPort`/T1 не затронуты.

---

## §2. Что НЕ перенесено и почему

- **`master` целиком** — не вливался (решение оркестратора №1).
- **`onResponseHeaders`** (необязательный колбэк из `96333136`, добавленный upstream в
  `getUrlContentWithUserAgent`) — не переносил: у нас его никто не запрашивает
  (`AngSubscriptionUpdater.kt:61`), а задача батча A — только guard. Сигнатура сохранена.
- **Ручной `Proxy-Authorization` в `getUrlContentWithUserAgent`** — не «перенесён под условие», а
  удалён (как в upstream): прокси-аутентификация выполняется `proxyAuthenticator` из
  `buildOkHttpClient`, поэтому заголовок не уходит ни на один origin вручную. В `getUrlContent` и
  `downloadToFile` ручной заголовок оставлен как был (одиночный запрос, без цикла редиректов —
  поведение вне рамок батча A).
- **`DownloadResult` enum в `downloadToFile`** (upstream-рефакторинг) — не наш батч, вызовы не
  трогаем.
- **U1-5 … U1-10** (DTO `V2rayConfig`/`freedom.firewall`, DNS-пакет `5fa043e9`, per-app правила,
  Hysteria2/gecko, `V2rayNFmt`, patch-депсы) — следующие батчи B/C, в этом отчёте **не делались**.
- **`756eb85a`** (persist dynamic SOCKS port) — не берём (решение оркестратора №4).
- **P2** (`hev-socks5-tunnel` 2.21.0 = U1-12, TV UI, рефакторинг `ui/mobile`/`vm/`, root-режим,
  `POLICYGROUP`, переводы) — не берём (отчёт 36 §6).

---

## §3. Тесты

Новые наборы (JUnit 5, без сети):

| Набор | Тестов | Чему учит | Из какого коммита |
|---|---|---|---|
| `V2rayNG/app/src/test/java/com/v2ray/ang/util/HttpRedirectGuardTest.kt` | 8 | `isSameOrigin` (тот же origin / другой хост / поддомен / другой порт / http↔https), `isHttpsDowngrade`, `resolveRedirectTarget` (относительный, абсолютный, protocol-relative, `ftp:`/`file:`/`javascript:`/`http://` → `null`), `getUrlContent`/`getUrlContentWithUserAgent` на «not a url» и на `url = null` (первый → `null`, второй → `IOException`) | `96333136` + `c2247269` |
| `V2rayNG/app/src/test/java/com/v2ray/ang/handler/DnsServerListTest.kt` | 4 | `parseDnsServers`: `"223.5.5.5, 119.29.29.29"`, трим URL/табов, отбрасывание пустых и невалидных, VPN-геттер только на pure IP | `1379905a` (порт апстрим-теста) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/core/CoreOutboundWireguardEmptyDnsTest.kt` | 6 | `toOutboundWireguard`: `remoteDNS = null`, `""`, `" , ,"` → `["1.1.1.1","1.0.0.1"]`; ни один элемент не содержит запятой; `" 9.9.9.9 , 8.8.8.8 "` → тримленные два; IPv6-only при выключенном IPv6 → дефолтные IPv4; `"local"` сохраняется | `5cb002f6` (наш порт) |

Промежуточный прогон (фильтрованный) не делался — по правилу «каталог результатов перезаписывается»,
сразу запускался полный прогон.

**Полный UNIT**: `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache
--console=plain` — **`BUILD SUCCESSFUL in 4m`** (28 задач выполнено). Числа — из
`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (просуммированы по всем файлам):

| | Наборов | Тестов | failures | errors | skipped |
|---|---|---|---|---|---|
| было (база до батча) | 84 | 452 | 0 | 0 | 1 |
| **стало** | **87** | **470** | **0** | **0** | **1** |

+3 набора, +18 тестов — ровно три новых набора (8 + 4 + 6). Единственный skipped —
`SmartSubOnlineIntegrationTest` (как и до батча). Новые наборы в XML:
`TEST-com.v2ray.ang.util.HttpRedirectGuardTest.xml` 8/0/0, `TEST-com.v2ray.ang.handler.DnsServerListTest.xml`
4/0/0, `TEST-com.v2ray.ang.core.CoreOutboundWireguardEmptyDnsTest.xml` 6/0/0.

Примечание: первый запуск `:app:assembleFdroidDebug :app:testFdroidDebugUnitTest` упал на
**компиляции моего теста** (`CoreOutboundWireguardEmptyDnsTest.kt:41: Only safe (?.) or non-null
asserted (!!.) calls are allowed on a nullable receiver of type 'V2rayConfig.OutboundBean?'`) —
забытые `?.` у `build(...)?.settings`. Сам `:app:assembleFdroidDebug` в том же запуске **прошёл**
(`Task :app:assembleFdroidDebug`, `:app:packageFdroidDebug`), т.е. main-код с новым ядром
скомпилировался. После правки теста полный прогон зелёный.

---

## §4. Линт и сборка

| Команда | Результат |
|---|---|
| `make core` (bash msys2, `HTTPS_PROXY=socks5h://127.0.0.1:4007`) | **exit 0, 16 мин 41 с**; `AndroidLibXrayLite/libv2ray.aar` 52,53 МБ 07:08:10, внутри `jni/{armeabi-v7a,arm64-v8a,x86,x86_64}/libgojni.so`, `classes.jar` (`libv2ray/CoreController.class` и др.) |
| `make deploy` | `DONE! Artifacts deployed`; `V2rayNG/app/libs/libv2ray.aar` **52,53 МБ, 2026-12-28 07:08:33**; `libhev-socks5-tunnel.so` + `hev-socks5-tunnel-bin` во всех 4 ABI (07:08:33–34): `arm64-v8a` 0,33 МБ, `armeabi-v7a` 0,22 МБ, `x86` 0,31 МБ, `x86_64` 0,33 МБ |
| `:app:assembleFdroidDebug --console=plain` (`ANDROID_HOME=E:\Android\Sdk`) | **`BUILD SUCCESSFUL`** (в совместном запуске с тестами; задачи `:app:compileFdroidDebugKotlin`, `:app:assembleFdroidDebug`, `:app:packageFdroidDebug` выполнены). APK: `V2rayNG/app/build/outputs/apk/fdroid/debug/v2rayNG_2.3.10-fdroid_{universal 74,77 МБ, arm64-v8a 31,45 МБ, armeabi-v7a 32,18 МБ, x86 33,14 МБ, x86_64 32,69 МБ}.apk`, 07:20:26–42 |
| `:app:lintFdroidDebug --console=plain` | `BUILD SUCCESSFUL in 4m`; последняя строка `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`: **`0 errors, 296 warnings`** (база — 0 / 296, не изменилось; `: Error:` в файле — 0) |

Компиляция против нового ядра: `core/CoreNativeManager.kt`, `core/CoreServiceManager.kt`
(`coreController.startLoop(result.content, tunFd)`), `core/CoreDelayTester.kt`, `Libv2ray.*` —
**без единой правки**, новых ошибок компиляции нет. Предупреждения Kotlin по нашим файлам — только
прежние («Unnecessary safe call» в `HttpUtil.kt:43`, `:92`, `:175` на `ResponseBody`, как и в
апстриме).

Суммарное время Gradle-шагов батча: 9 мин 21 с (первый `assemble`+`test`, упал на компиляции нового
теста) + 4 мин (полный UNIT) + 4 мин (линт) ≈ 17 мин; `make core` 16 мин 41 с шёл параллельно
правкам кода (Gradle в это время не запускался).

---

## §5. Clean-core греп

Изменённые/новые файлы (6 `.kt` + указатель сабмодуля):

| Файл | `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` | `\.protect\(` |
|---|---|---|
| `util/HttpUtil.kt` | 0 | 0 |
| `handler/SettingsManager.kt` | 0 | 0 |
| `core/CoreOutboundProtocolBuilder.kt` | 0 | 0 |
| `util/HttpRedirectGuardTest.kt` (новый) | 0 | 0 |
| `handler/DnsServerListTest.kt` (новый) | 0 | 0 |
| `core/CoreOutboundWireguardEmptyDnsTest.kt` (новый) | 0 | 0 |
| `AndroidLibXrayLite` (указатель) | 0 (сабмодуль не содержит наших файлов; `git -C AndroidLibXrayLite status --short` пуст) | 0 |

`res/layout/*.xml` не появлялись; `BaseActivity`/`V2RayVpnService`/`V2rayConfigManager`/
`V2RayServiceManager`/`DIAG` не возвращались; UI не трогался (Compose-only).

---

## §6. Отклонения от задания и риски

1. **`Proxy-Authorization`**: в задании — «применять `requestHeaders` и `Proxy-Authorization` только
   при совпадении scheme+host+port». Сделано по upstream: в цикле редиректов заголовок не
   выставляется вручную вовсе (его ставит `proxyAuthenticator`), т.е. условие «только свой origin»
   выполнено строже. В `getUrlContent`/`downloadToFile` не менялось.
2. **`isHttpsDowngrade`/`resolveRedirectTarget`** — выделены как `internal`-хелперы (в задании
   назван только `isSameOrigin`): без них «HTTPS→HTTP» и «некорректный `Location`» не тестируются
   без сети. Публичный API не расширен (`internal` виден только тестам модуля).
3. **`onResponseHeaders`** не перенесён (§2).
4. **Время**: `make core` занял 16 мин 41 с (оценка 14 мин) — новый xray-core v26.11.9 тянул
   ~40 Go-модулей через socks-прокси; `make core` шёл в фоне, пока правился код U1-1…U1-3, Gradle в
   это время не запускался.
5. **Риск для приёмки**: поведение нового ядра (`CoreController` переписан в #212/#214 — дедлоки
   start/stop, отмена probe при остановке) меняет тайминги запуска/остановки и замера задержек.
   Юнит-тесты этого не ловят — обязателен прогон на `ca8fcf7` (чек-лист отчёта 36 §8, пункты 2, 6,
   8, 11–14), особенно SP-1/T4 (`measureOutboundDelay` + `stopLoop` при активных пробах).
6. **Риск для сети подписок**: `getUrlContentWithUserAgent` теперь бросает `IOException` на
   невалидном `request.url` и на `Location`, который не парсится в http(s) URL, а также на
   HTTPS→HTTP. У `AngSubscriptionUpdater.kt:61` вызов обёрнут в `runCatching{}.getOrDefault("")` —
   ошибка станет пустым текстом подписки (без падения). Остальные вызовы `getUrlContent` возвращают
   `null`/`false`.
7. **`headersMap`** теперь парсится один раз до цикла, а не на каждой итерации — если
   `JsonUtil.parseHeadersToMap` бросает исключение, оно теперь вылетит до первого запроса (раньше
   уже на первой итерации, т.е. фактически то же поведение).

---

## §7. Что осталось

**Батч B** (следующий агент этапа 2): **U1-5** (DTO `V2rayConfig` — `0969f2ad` + `FreedomFirewallBean`
из `b925a50a`, `block`-аутбаунд как `freedom`+`firewall`), **U1-6** (DNS-пакет `5fa043e9`/`ef06bac9`/
`35f5c4e5` в `core/CoreConfigDnsBuilder.kt` + `routingRegion`, без policy-group-части), **U1-7**
(`8bc76fc4` пустой UID-список process-правил, `200225f7` app-specific исключения), **U1-8**
(Hysteria2: `7179f083` дефолтный порт, `ae441e51`+`278d6ec7` gecko, cert-pin `07d95c11`/`33737a3b`/
`fe332510`), **U1-9** (`4c76cc53` split query на первом `=`), **U1-10** (patch-версии `libs.versions.toml`
без Kotlin/AGP/Compose BOM/tv-material). Каждый кусок — отдельные `BUILD SUCCESSFUL` + полный UNIT +
линт + clean-core греп.

**Чек-лист этапа 3** (отчёт 36 §8, на `ca8fcf7`, обязателен реальный прогон в приложении):
1) грепы изменённых файлов = 0 и `res/layout/*.xml` отсутствуют; 2) `make core`/`make deploy` +
`assembleFdroidDebug` → `BUILD SUCCESSFUL`, свежий `libv2ray.aar` и `.so` в 4 ABI; 3) полный UNIT:
≥ 437 тестов (сейчас с новыми наборами — больше), 0 failures/errors, ≤ 1 skipped, ≥ 80 наборов;
4) `lintFdroidDebug` → 0 errors; 5) `adb install -r` APK этого этапа; 6) `import sub` — трафик идёт,
работает не только лидер; 7) **U1-1**: подписка с редиректом — заголовки не утекают на чужой origin,
HTTPS→HTTP отклоняется; 8) **U1-4**: ядро стартует, `checkVersionX`, туннель поднят, SP-1 (категории
пула, `/status` 29998), рекрутер/балансировщик живы; 9–10) U1-6/U1-8 — когда будут перенесены;
11) T1: `curl --socks5 127.0.0.1:10807 https://www.gstatic.com/generate_204` → 204, 10808/29998/30001+
живы; 12) T3: паки роутинга балансеров применяются; 13) T4: счётчики probe растут, `/sweep`
отвечает, дедуп учитывает транспорт; 14) регресс SP-1/F4 (смена подписок/групп, авто-группы, Quick
Tile, Nearby) без крашей в logcat.

---

## §8. Состояние для следующего агента

- **HEAD:** `74969401` (не менялся; всё лежит в рабочем дереве `clean-core`, коммитов нет).
- **Что готово:** батч A целиком — **U1-4** (сабмодуль `00e805b`, `make core` + `make deploy`,
  `libv2ray.aar` 52,53 МБ 07:08:33, 4 ABI `.so`), **U1-1** (`util/HttpUtil.kt`), **U1-2**
  (`core/CoreOutboundProtocolBuilder.kt:105-108`), **U1-3** (`handler/SettingsManager.kt:104`),
  три новых набора тестов. Полный UNIT: 87/470/0/0/1. Линт: 0 errors / 296 warnings.
  `assembleFdroidDebug` — `BUILD SUCCESSFUL`, APK в `V2rayNG/app/build/outputs/apk/fdroid/debug/`.
  Clean-core грепы — 0/0.
- **Где остановился:** работа закончена на `:app:lintFdroidDebug` (0 errors); дальше — только запись
  отчёта/state/trace. Изменённые файлы: `AndroidLibXrayLite` (указатель), `util/HttpUtil.kt`,
  `handler/SettingsManager.kt`, `core/CoreOutboundProtocolBuilder.kt` + новые
  `test/.../util/HttpRedirectGuardTest.kt`, `test/.../handler/DnsServerListTest.kt`,
  `test/.../core/CoreOutboundWireguardEmptyDnsTest.kt`. `tmp-agents/worklog-41.md` удалён,
  `tmp-agents/trace-41.md` оставлен.
- **Что дальше:** батч B (U1-5 DTO+firewall, U1-6 DNS-пакет, U1-7 per-app, U1-8 Hysteria2/gecko,
  U1-9 `V2rayNFmt`, U1-10 patch-зависимости), затем батч C / P2; потом этап 3 по чек-листу отчёта
  36 §8 на `ca8fcf7` (обязательно реальный прогон в приложении на подписке `import sub`, не только
  лидер).
- **Блокеры:** нет. Незакоммиченные изменения — коммитит оркестратор. Устройство `ca8fcf7` не
  трогалось. Риск для этапа 3: новое ядро (`CoreController` переписан в #212/#214 — дедлоки
  start/stop, отмена probe при остановке) — проверить пункты 2, 6, 8, 11–14 чек-листа; и поведение
  редиректов подписки (пункт 7).
