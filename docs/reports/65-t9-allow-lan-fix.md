# Отчёт 65 — T9, этап 2: тумблер «Разрешить подключения из LAN» (10808 и 10807)

- Ветка `clean-core`, HEAD `998796ee` на входе и выходе, дерево на входе чистое (`git status --short` пуст).
- Этап 2: только код `V2rayNG/app/src/**` + тесты + этот отчёт + `docs/state/t9.md`; `adb` и устройство `ca8fcf7`
  не трогались, коммитов/пушей нет, ядро/AAR не пересобирались, `libs.versions.toml` не менялся.
- Trace: `tmp-agents/trace-65.md`. State: `docs/state/t9.md` (секция `## Этап 2 (отчёт 65)`).
- Основание: отчёт 64 (`docs/reports/64-t9-allow-lan-recon.md` §4–§5, план `T9-1 … T9-8`, §8 план тестов) и решения
  оркестратора по §10 (Q-1…Q-10 приняты как рекомендовано).

## §1. Что изменено

| Файл | Что | До → после |
|---|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt:158` | новая константа `ALL_INTERFACES` | `LOOPBACK = "127.0.0.1"` и всё → добавлен `const val ALL_INTERFACES = "0.0.0.0"` |
| `core/CoreConfigInboundBuilder.kt:16-24` | единый helper `lanListenHost(sharingEnabled: Boolean = MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING) == true)` | helper'а не было → `if (sharingEnabled) AppConfig.ALL_INTERFACES else AppConfig.LOOPBACK` (один источник правды для 10808/10807/диспетчера) |
| `core/CoreConfigInboundBuilder.kt:26` | `configureInbounds(v2rayConfig: V2rayConfig, listenHost: String = lanListenHost())` | было `configureInbounds(v2rayConfig)` → параметр со дефолтом из helper'а (шов для тестов, прод-поведение прежнее) |
| `core/CoreConfigInboundBuilder.kt:38` | `inbound1.listen = listenHost` | было `if (decodeSettingsBool(PREF_PROXY_SHARING) != true) inbound1.listen = AppConfig.LOOPBACK` (при вкл `listen == null`) → теперь при вкл явное `"0.0.0.0"` (Q-9), при выкл `"127.0.0.1"` |
| `core/CoreConfigInboundBuilder.kt:73-92` | `val directSocks = CoreDirectSocks.shouldEnable(...)`; INFO-лог LAN; передача `listenHost` в `addInboundAndOutbound` (`:85`) | лога не было; вызов шёл без `listenHost` → лог `SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808/10807)` (или `(10808)` в proxy-only) при вкл, при выкл молчит; path A отдаёт host в 10807 |
| `core/CoreDirectSocks.kt:33-39,44` | `buildInbound(udpEnabled, sniffEnabled, routeOnly, listenHost: String = AppConfig.LOOPBACK)`; `listen = listenHost` | было `listen = AppConfig.LOOPBACK` жёстко → параметризовано, дефолт `LOOPBACK` (старые тесты и вызовы зелёные) |
| `core/CoreDirectSocks.kt:78-84,97-101` | `addInboundAndOutbound(..., listenHost: String = AppConfig.LOOPBACK)`; лог печатает фактический host | было `direct socks 127.0.0.1:10807 → …` → `direct socks $listenHost:10807 → …` |
| `smartpool/SmartPoolConfigBuilder.kt:189-192,204` (+импорт `CoreConfigInboundBuilder`) | `addDirectSocksExit` стал `internal` и получил `listenHost: String = CoreConfigInboundBuilder.lanListenHost()`; передаёт его в `addInboundAndOutbound` | было `private fun addDirectSocksExit(v2rayConfig)` → path B использует тот же helper для 10807 (`internal` — шов для JVM-теста) |
| `smartpool/SmartPoolDispatcher.kt:17-21,46,48` + `companion object` в конце | конструктор `SmartPoolDispatcher(balancer, listenPort, internal val listenHost: String = AppConfig.LOOPBACK)`; `ss.bind(bindAddress(listenHost, listenPort), 256)`; лог `SmartPoolDispatcher listening on $listenHost:$listenPort`; `internal fun bindAddress(host, port)` | было `InetAddress.getByName("127.0.0.1")` и лог с жёстким `127.0.0.1` → host параметризован, дефолт `127.0.0.1` |
| `smartpool/SmartPoolManager.kt:260-272` (+импорты `AppConfig`, `CoreConfigInboundBuilder`) | `val listenHost = CoreConfigInboundBuilder.lanListenHost()`; `SmartPoolDispatcher(bal, listenHost = listenHost)`; лог `dispatcher listening on $listenHost:…`; при вкл — INFO-строка LAN-режима | было `SmartPoolDispatcher(bal)` и лог `127.0.0.1:10808` → диспетчер слушает по helper'у, лог честный, при вкл пишется `SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808)` |
| `ui/settings/SettingsCoreAdvancedGroups.kt:29-34,38` | в `CoreSettingsGroup`: `mode`, `useHevTun`, `localProxyEnabled`, `proxySharing` (`rememberMmkvBool(PREF_PROXY_SHARING, false)`), `effectiveLocalProxy = (mode == AppConfig.VPN && useHevTun) || localProxyEnabled`; `SettingsSwitchItem(title_pref_proxy_sharing_enabled, summary_pref_proxy_sharing_enabled, checked = proxySharing, enabled = effectiveLocalProxy, onCheckedChange = { proxySharing = it })` сразу после `SettingsEditItem(title_pref_socks_port)` | свитча в Compose не было → есть, рядом с портом локального прокси (Q-7/Q-8), строки — существующие (Q-2) |
| `app/src/test/java/com/v2ray/ang/core/CoreConfigAllowLanTest.kt` (**новый**, 6 тестов) | см. §3 | — |
| `app/src/test/java/com/v2ray/ang/core/DirectSocksInboundTest.kt` (**правка**, +2 теста) | см. §3 | дефолтный ассерт `"127.0.0.1"` оставлен |
| `app/src/test/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilderAllowLanTest.kt` (**новый**, 5 тестов) | см. §3 | — |
| `app/src/test/java/com/v2ray/ang/smartpool/SmartPoolDispatcherBindTest.kt` (**новый**, 3 теста) | см. §3 | — |
| `app/src/test/java/com/v2ray/ang/handler/AllowLanPrefDefaultTest.kt` (**новый**, 2 теста) | см. §3 | — |

**Не менялось (T9-8):** `smartpool/SmartPoolStatusServer.kt` (29998, loopback), `SmartPoolConfigBuilder.kt:131-132`
(in-3000X `listen = LOOPBACK`, порт `30001+i`), `smartpool/SmartRadarCapture.kt` (29999, pre-existing — Q-6),
`res/values*/strings.xml` (строки уже есть), `uiOnlyKeys` в `handler/SettingsChangeManager.kt`, порядок правил и порты,
auth (socks `password`/`noauth`, 10807 всегда `noauth`), `needTun`/`forcedByHev`/`removeIf { socks || http }`,
`SmartPoolProber/Balancer/Recruiter`, `SmartEphemeralPoolRunner`, `SmartPoolDryRunValidator`, `SubUpdate*`.

## §2. Как теперь работает

**Один helper.** `CoreConfigInboundBuilder.lanListenHost()` читает `AppConfig.PREF_PROXY_SHARING`
(`"pref_proxy_sharing_enabled"`, ключ 2dust — Q-1) и возвращает `"0.0.0.0"` (`AppConfig.ALL_INTERFACES`) при
включённом тумблере и `"127.0.0.1"` (`AppConfig.LOOPBACK`) при выключенном/отсутствующем. Дефолт — **выкл**:
`decodeSettingsBool` при незаведённом ключе даёт `false` (тест `AllowLanPrefDefaultTest.sharingPreferenceIsOffWhenUnset`).
Все три потребителя (path A socks, 10807 в обоих путях, диспетчер пула) берут адрес только отсюда — дрейф невозможен (R2).

**Кто слушает `0.0.0.0` при включённом тумблере** (Q-4):

| Порт | Кто слушает | Режимы | Код |
|---|---|---|---|
| 10808 | xray socks-инбаунд (`inbounds[0]`, тег `socks`) | VPN + обычный профиль; proxy-only + обычный профиль; hev-TUN (тот же socks) | `CoreConfigInboundBuilder.configureInbounds` → `inbound1.listen = listenHost` |
| 10808 | `SmartPoolDispatcher` (Kotlin) | VPN + пул; proxy-only + пул | `SmartPoolManager` → `SmartPoolDispatcher(bal, listenHost = lanListenHost())` |
| 10807 | xray socks-инбаунд `socks-10807` (`CoreDirectSocks`, `noauth`, `direct-original`) | **только VPN** (в proxy-only его нет — `shouldEnable` требует `vpnMode`, T1) | path A `CoreConfigInboundBuilder:85`, path B `SmartPoolConfigBuilder:204` |
| 10809 (http) | xray http-инбаунд, только v2ray core: клон `inbound1` **после** установки `listen` (`CoreConfigInboundBuilder.kt:52-60`) | те же, что 10808 (path A) | наследует `listen` автоматически, правок не потребовал |

**Не открывается (T9-8):** 29998 (`SmartPoolStatusServer`, loopback, без аутентификации, отдаёт `/log`), 30001+
(`in-3000X` пула, `listen = LOOPBACK`, пароль пула), 29999 (`SmartRadarCapture`, pre-existing `ServerSocket(port)`,
вне T9 — Q-6). `10807` в proxy-only отсутствует по контракту T1 (не регресс).

**hev-TUN.** Он ходит на `127.0.0.1:getSocksPort()`; `listen = "0.0.0.0"` обслуживает и loopback, поэтому VPN+hev-TUN
не ломается (R4, проверка — этап 3).

**Лог (T9-5, Q-10).** Тег `SmartPool`, одна INFO-строка при сборке конфига/старте диспетчера, только при включённом
тумблере (при выкл не пишется — без спама):
- path A: `SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808/10807)` (в proxy-only — `(10808)`);
- path B: `SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808)` (из `SmartPoolManager`, там же, где
  `SmartPool: dispatcher listening on 0.0.0.0:10808`);
- при добавлении 10807: `SmartPool: direct socks 0.0.0.0:10807 → direct-original (udp=…, sniff=…)`.
В логах новых строк — только host/порт, без секретов.

**Свитч (T9-6, Q-7/Q-8).** «Настройки → Ядро» (`title_core_settings`) → `CoreSettingsGroup`, сразу после поля
«Порт локального прокси» (`title_pref_socks_port`): `SettingsSwitchItem` с уже существующими строками
`title_pref_proxy_sharing_enabled` («Allow connections from the LAN» / «Разрешать соединения из LAN») и
`summary_pref_proxy_sharing_enabled` (предупреждение про доверенную сеть), `checked = proxySharing` (дефолт `false`),
`enabled = (mode == VPN && useHevTun) || localProxyEnabled` — та же формула, что в `CoreConfigInboundBuilder`
(`forcedByHev || PREF_ENABLE_LOCAL_PROXY`), поэтому при выключенном локальном прокси тумблер задизейблен (как в 2dust).

**Применение (Q-3).** Новых механизмов нет: ключ не в `uiOnlyKeys`, поэтому `rememberMmkvBool` →
`SettingsChangeManager.notifySettingChanged(PREF_PROXY_SHARING)` → `makeRestartService()`, а `MainActivity`
перезапускает службу по возврату из настроек — конфиг пересобирается с новым `listen` (hot-rebind диспетчера не делается).
Тост-предупреждение при старте службы уже был (`core/LauncherManager.kt:101-105`) — не трогал; socks-auth не менялся
(Q-5): `password` при заданных `PREF_SOCKS_USERNAME/PASSWORD`, иначе `noauth`; 10807 всегда `noauth`.

## §3. Тесты

Все JVM, без реальных сокетов/LAN (R9) — проверяются строка `listen` в бинах/JSON и решение helper'а; единственный
реальный bind в чужих тестах — существующий `SmartPoolDispatcherStabilityTest` (порт 30108, дефолт host не менялся).

| Набор | Тестов | Что проверяет |
|---|---|---|
| `core/CoreConfigAllowLanTest` (**новый**) | 6 | `ALL_INTERFACES == "0.0.0.0"`/`LOOPBACK == "127.0.0.1"`; `lanListenHost(false/true)` и `lanListenHost()` без MMKV → `127.0.0.1` (дефолт «выкл»); `configureInbounds(template, listenHost = LOOPBACK)` → socks `127.0.0.1` + `socks-10807` `127.0.0.1`, auth `noauth`; `listenHost = ALL_INTERFACES` → socks `0.0.0.0`, `socks-10807` `0.0.0.0`, и **только** эти два инбаунда на `0.0.0.0`; включение тумблера не меняет наборы инбаундов/порты/outbounds/порядок `outboundTag` правил и `socks-10807 → direct-original`; `socks-10807` остаётся правилом 0, `PRIVATE_IP_LIST` — ниже, дефолтный outbound — профиль (`proxy`) |
| `core/DirectSocksInboundTest` (**правка**) | 10 (было 8) | старый ассерт `assertEquals("127.0.0.1", inbound.listen)` оставлен; + `testListenHostDefaultsToLoopbackAndAcceptsLanAddress` (дефолт `127.0.0.1`, `listenHost = "0.0.0.0"` → `0.0.0.0`, порт 10807, `noauth`); + `testAddInboundAndOutboundCarriesLanListenHost` (`0.0.0.0`, `direct-original` на месте, правило `socks-10807` на индексе 0) |
| `smartpool/SmartPoolConfigBuilderAllowLanTest` (**новый**) | 5 | path B `buildMultiInboundConfig`: `in-3000X` **всегда** `127.0.0.1` (`password`-auth), `socks-10807` по умолчанию `127.0.0.1`, правило 0 → `direct-original`; `addDirectSocksExit(config, listenHost = "0.0.0.0")` → `socks-10807` `0.0.0.0`, правило 0, `PRIVATE_IP_LIST` ниже, **никакой другой** инбаунд не на `0.0.0.0`; `addDirectSocksExit(..., LOOPBACK)` добавляет ровно 1 инбаунд и 1 правило, LAN-слушателя нет; `addDirectSocksExit(config)` без параметра в JVM → `127.0.0.1` (дефолт «выкл») |
| `smartpool/SmartPoolDispatcherBindTest` (**новый**) | 3 | `bindAddress("127.0.0.1", 10808)` → `isLoopbackAddress`, порт 10808, не wildcard; `bindAddress("0.0.0.0", 10808)` → `isAnyLocalAddress`, не loopback; `SmartPoolDispatcher(balancer, listenPort = 30108).listenHost == "127.0.0.1"` (дефолт, без `start()`); с `listenHost = "0.0.0.0"` → wildcard-адрес bind |
| `handler/AllowLanPrefDefaultTest` (**новый**) | 2 | `PREF_PROXY_SHARING == "pref_proxy_sharing_enabled"`, `decodeSettingsBool(PREF_PROXY_SHARING)` при отсутствии ключа → `false` (и с явным дефолтом `false`), `lanListenHost()` → `127.0.0.1`; `SettingsChangeManager.notifySettingChanged(PREF_PROXY_SHARING)` → `consumeRestartService() == true` (ключ не UI-only, служба перезапустится) |

Регресс-наборы, прогнанные точечно вместе с новыми (фильтр `--tests`): `SmartPoolDispatcherStabilityTest` (3),
`SmartPoolConfigBuilderBlacklistTest` (6) — зелёные, `rules = cand + 3` / `cand + 1` не сдвинулись.
В `SmartPoolDispatcherStabilityTest.testClientDisconnectDoesNotPenalizeLeader` в stderr видно
`BindException: Address already in use: bind` на порту 30108 — тест при этом **PASSED**; это pre-existing поведение
порта/теста (дефолт host не менялся, порт тот же), не связано с T9.

**Числа из XML** (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, каталог удалён перед полным прогоном,
`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, BUILD SUCCESSFUL in 2m 51s):

| | наборов | тестов | failures | errors | skipped |
|---|---|---|---|---|---|
| база (отчёт 64 / задание) | 115 | 667 | 0 | 0 | 1 |
| **этап 2 (факт, XML)** | **119** | **685** | **0** | **0** | **1** |
| дельта | +4 (`CoreConfigAllowLanTest`, `SmartPoolConfigBuilderAllowLanTest`, `SmartPoolDispatcherBindTest`, `AllowLanPrefDefaultTest`) | +18 (6+5+3+2 новых + 2 в `DirectSocksInboundTest`) | 0 | 0 | 0 |

Локальный фильтр-прогон (7 наборов): `CoreConfigAllowLanTest` 6, `DirectSocksInboundTest` 10, `AllowLanPrefDefaultTest` 2,
`SmartPoolConfigBuilderAllowLanTest` 5, `SmartPoolConfigBuilderBlacklistTest` 6, `SmartPoolDispatcherBindTest` 3,
`SmartPoolDispatcherStabilityTest` 3 — 35 тестов, 0 failures / 0 errors.

**Что JVM-тестами не покрыто (честно):**
- http-клон `10809` (`!Utils.isXray()`): в fdroid-сборке `Utils.isXray() == true`, ветка клона в тестах не исполняется;
  наследование `listen` обеспечено порядком кода (клон берётся из `inbound1` после установки `listen`, `:52-60`).
- ветки `PREF_ENABLE_LOCAL_PROXY = false` и proxy-only (`PREF_MODE = "Proxy only"`): в JVM нет MMKV, поэтому
  `decodeSettingsBool(..., true)` отдаёт дефолт, а `SettingsManager.isVpnMode()` — `VPN`; режимы проверяются на устройстве
  в этапе 3 (proxy-only: 10808 открыт, 10807 отсутствует).
- реальный bind диспетчера на `0.0.0.0` и xray-инбаунда на `0.0.0.0`: проверяется на устройстве (`/proc/net/tcp`, `curl` с ноута).

## §4. clean-core, линт, сборка

- **clean-core запреты** — `Select-String` по всем 12 изменённым/новым файлам по шаблону
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|println\(`
  → **0 совпадений** (подстрока `DIAG` — тоже 0). Новых `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView нет,
  зависимостей не добавлялось, UI только Compose (`SettingsSwitchItem` — существующий компонент).
- **Линт** `:app:lintFdroidDebug` (BUILD SUCCESSFUL in 5m 15s):
  `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` — **0 errors, 287 warnings** (база 289 → −2; в изменённых файлах
  `Select-String` по `CoreConfigInboundBuilder|CoreDirectSocks|SettingsCoreAdvancedGroups|SmartPoolDispatcher|SmartPoolManager|SmartPoolConfigBuilder|AppConfig.kt`
  и новым тестам — **0** предупреждений; новых осознанных варнингов не добавлялось).
- **Сборка** `:app:assembleFdroidDebug` (BUILD SUCCESSFUL in 1m 29s): APK на месте —
  `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` (33 548 660 байт, mtime `04:55:30`),
  также `…-universal.apk`, `…-armeabi-v7a.apk`, `…-x86.apk`, `…-x86_64.apk` (mtime `04:55:29`). Ядро/AAR не пересобирались.
- **Итог по командам этапа:** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` — успех (119/685/0/0/1),
  `:app:lintFdroidDebug` — успех (0 errors / 287 warnings), `:app:assembleFdroidDebug` — успех.

## §5. Отклонения и решения

1. **Q-9 `listen = "0.0.0.0"` вместо `null`.** Path A теперь пишет явное `"0.0.0.0"` через helper (как и 10807, и
   диспетчер) — так поведение читается тестами и логом; xray воспринимает `"listen": "0.0.0.0"` как «все интерфейсы»
   (в 2dust это просто отсутствие поля). Валидность на устройстве подтверждается в этапе 3 (`/proc/net/tcp` — `00000000:2A38`).
2. **Шов `listenHost` в `configureInbounds`.** Прод-вызов остался `configureInbounds(v2rayConfig)` (default =
   `lanListenHost()`), параметр добавлен, чтобы JVM-тесты могли проверить оба режима без MMKV. Это не «тестовый флаг»,
   а параметризация по образцу 2dust-формулы.
3. **`SmartPoolConfigBuilder.addDirectSocksExit` стал `internal`** (был `private`) — чтобы тест path B мог вызвать его
   с `listenHost` без прокидывания параметра в `buildMultiInboundConfig` (его сигнатура не менялась).
4. **`SmartPoolDispatcher.listenHost` — `internal val`** (не `private`) + `companion fun bindAddress(host, port)`:
   тест проверяет и дефолт конструктора, и разрешение адреса, **не поднимая сокет**.
5. **UI читает MMKV через `rememberMmkvBool`, как соседние свитчи** (`CoreSettingsGroup`/`VpnSettingsGroup`), а не через
   ViewModel: это стиль существующих настроечных групп; новых экранов/эндпоинтов не заводилось.
6. **`mode`/`useHevTun`/`localProxyEnabled` читаются прямо в `CoreSettingsGroup`** (3 доп. состояния), чтобы повторить
   формулу `enabled` из `CoreConfigInboundBuilder`, не меняя сигнатуру `CoreSettingsGroup` (её вызывает `SettingsActivity`).
7. **`R.string.*` и локали не тронуты** (Q-2/R10): использованы существующие три ключа.
8. **`PREF_PROXY_SHARING` не добавлен в `uiOnlyKeys`** — переключение обязано перезапустить службу (Q-3).
9. **Не делал:** hot-rebind диспетчера, новый ключ настройки, открытие 29998/30001+/29999, правку `LauncherManager`
   (тост уже был), изменение socks-auth, изменение `SmartRadarCapture`.

## §6. Риски и что осталось

- **R1 (открыть наружу без пароля)** сохраняется по построению (как в 2dust): при пустых `PREF_SOCKS_USERNAME/PASSWORD`
  socks-10808 и `socks-10807` работают `noauth`, и через 10807 можно выйти напрямую (`direct-original`). Митигации:
  дефолт **выкл**, `enabled` задизейблен без локального прокси, summary-предупреждение, тост при старте службы, INFO-лог.
- **Проверять на устройстве (этап 3):** валидность `"listen":"0.0.0.0"` в xray-конфиге и представление в `/proc/net/tcp`;
  что свитч в UI находится в «Настройки → Ядро» и что его тап перезапускает службу (рестарт пула, ожидание `/status` 200);
  поведение в proxy-only (10808 открыт, 10807 отсутствует); VPN+hev-TUN не сломан; 29998/30001+ остались на loopback; 10809 нет.
- **Не проверено в JVM (см. §3):** http-клон 10809, ветка `PREF_ENABLE_LOCAL_PROXY=false`, proxy-only, реальный bind.
- **Pre-existing вне T9:** 29999 (`SmartRadarCapture`) слушает все интерфейсы — не трогал (Q-6); `BindException` в
  `SmartPoolDispatcherStabilityTest.testClientDisconnectDoesNotPenalizeLeader` (тест PASSED) — не связана с правкой.
- **Наблюдение по процессу:** в этой сессии после прогона Gradle клиентский процесс задачи оставался «running» в пуле
  (сборка при этом завершилась `BUILD SUCCESSFUL`); на результат тестов/линта это не влияло.

## §7. Чек-лист этапа 3 (отчёт 66, устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

**Правило T10 (`docs/WORKFLOW.md` §3 п.14):** все тапы/свайпы/ввод на устройстве — **только** через `v2rayng_ui__*`
(`app_status` → `ui_dump` → `tap`/`swipe`, свежий дамп перед каждым тапом; сырой `adb shell input`/`am start` чужих
пакетов запрещены); в отчёт — `foreground`/`safe_to_tap` из `v2rayng_ui__app_status`. Устройство `ca8fcf7` = `192.168.1.10`
(Android 11, debug `com.v2ray.ang.fdroid`), ноут `192.168.1.12` (та же Wi-Fi). Подписка для теста — `import sub`, пул `Overseas Auto`.

1. **Подготовка.** Пересобрать APK этапа 2 (`:app:assembleFdroidDebug`), `adb -s ca8fcf7 install -r` свежий
   `v2rayNG_2.3.10-fdroid_*.apk` (сверить `dumpsys package com.v2ray.ang.fdroid | Select-String lastUpdateTime`), сверить
   HEAD `998796ee` и `git status --short`. Поднять приложение через `v2rayng_ui__app_status` → при необходимости `focus_app`;
   профиль пула (`Overseas Auto`) и режим VPN; служба запущена, `/status` (29998 через `adb forward tcp:29998 tcp:29998`) → 200, лидер жив.
2. **Тумблер выкл (дефолт).** «Настройки → Ядро» (через `ui_dump` + `v2rayng_ui__tap`/`swipe`), найти свитч
   «Разрешать соединения из LAN» / `title_pref_proxy_sharing_enabled` — он **выключен** (после `install -r` дефолт `false`).
   Убедиться, что свитч доступен (`enabled`), т.е. локальный прокси включён.
3. **С ноута, тумблер выкл:** `curl.exe --socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204` →
   **refused/unreachable** (не 204, не 407); то же для `10807`. Локально на устройстве `127.0.0.1:10808` → **204**.
4. **`/proc/net/tcp{,6}` (выкл):** `10808` (`0x2A38`) и `10807` (`0x2A37`) на `0100007F`; `29998` (`0x752E`) и `30001+`
   (`0x7531`…) — тоже `0100007F`. Записать hex-строки.
5. **Включить тумблер через обвязку:** `v2rayng_ui__app_status` → `focus_app` при необходимости → `ui_dump` →
   меню навигации (`tap` по `desc="Открыть меню навигации"`) → `tap(text="Настройки")` → блок «Ядро»/«Настройки ядра»
   (при необходимости `v2rayng_ui__swipe(direction="up")`) → `tap` по строке/свитчу «Разрешать соединения из LAN»
   (`title_pref_proxy_sharing_enabled`; если свитч — отдельный узел, тап по нему; при `enabled=false` — сначала включить
   локальный прокси и зафиксировать это в отчёте) → вернуться на главный (`v2rayng_ui__key(name="back")`, следить за
   `foreground_after`/`warn`) → служба перезапустится сама (`SettingsChangeManager → makeRestartService`, Q-3) →
   дождаться `/status` 200 и живого лидера.
6. **VPN + пул, тумблер вкл, с ноута:**
   - `curl.exe --socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204` → **204** (`SmartPoolDispatcher` на 0.0.0.0 — T9-4);
   - `curl.exe --socks5-hostname 192.168.1.10:10807 https://www.gstatic.com/generate_204` → **204** (`CoreDirectSocks` на 0.0.0.0 — T9-2/T9-3);
   - `curl.exe -x http://192.168.1.10:10807 https://www.gstatic.com/generate_204` — зафиксировать факт (HTTP CONNECT через socks-инбаунд, как в T1);
   - локально `127.0.0.1:10808` и `127.0.0.1:10807` → **204** (loopback не сломан).
7. **`/proc/net/tcp{,6}` (вкл):** `10808` → `00000000:2A38` (или `0000000000000000FFFF0000…` для tcp6), `10807` →
   `00000000:2A37`; `29998` и `30001+` — **остались `0100007F`**; `10809` — **отсутствует** (Xray-сборка).
8. **Внутренние порты не открылись:** с ноута `curl.exe --max-time 5 http://192.168.1.10:29998/status` →
   refused/unreachable (не 200); `curl.exe --max-time 5 --socks5-hostname 192.168.1.10:30001 …` → refused;
   `Test-NetConnection 192.168.1.10 -Port 29998` → `TcpTestSucceeded : False`. `29999` — записать фактическое состояние
   (pre-existing, не регресс T9 — Q-6).
9. **Обычный (не пул) профиль в VPN** (если есть под рукой в `import sub`): те же проверки 10808/10807 с ноута → **204**;
   в `/log` — строка path A `SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808/10807)` и `direct socks 0.0.0.0:10807`.
10. **proxy-only:** переключить «Режим работы» через обвязку (как в отчёте 63), служба запущена: с ноута при вкл тумблере
    `192.168.1.10:10808` → **204** (диспетчер или xray — path A/T9-1), **`10807` отсутствует** (`/proc/net/tcp` — нет,
    с ноута refused) — штатно (T1); `127.0.0.1:10808` на устройстве → 204; в `/log` — LAN-строка path A (в proxy-only
    допустимо `(10808)` без 10807).
11. **Выключить тумблер через обвязку** → с ноута `10808`/`10807` снова **refused**, `127.0.0.1:10808/10807` → **204**
    (служба перезапустилась), `/proc/net/tcp` снова `0100007F`.
12. **Живучесть:** `FATAL EXCEPTION` в logcat — 0; пул/лидер живы (`/status` 200, `leader.port`); `GET /log` (T8) — 200 и
    содержит строку T9-5 при вкл; `probe`/`sweep` не сломаны; `rules` в `/status` (`routing {packs:0, rules:…}`) от
    тумблера не меняются (`cand + 3` в VPN, `cand + 1` в proxy-only).
13. **Возврат состояния:** тумблер в **выкл**; устройство — в VPN-режим с живым пулом; уборка
    `adb -s ca8fcf7 forward --remove-all`, временные файлы удалить, trace/журнал/скриншоты оставить.

## §8. Состояние после этапа 2

- Код и тесты готовы, полный UNIT — 119 наборов / 685 тестов / 0 failures / 0 errors / 1 skipped; линт и assemble — см. §4.
- Коммитов/пушей нет; `git status --short` — только файлы `V2rayNG/app/src/**`, этот отчёт и `docs/state/t9.md`.
- Следующий шаг — этап 3: отчёт **66** (`docs/reports/66-t9-allow-lan-acceptance.md`), trace `tmp-agents/trace-66.md`,
  чек-лист §7 на `ca8fcf7`.
