# Отчёт 61 — T7, этап 1: разведка и план «Gist-блоклист только в VPN-режиме»

- Ветка `clean-core`, HEAD `d0e55d76`, дерево чистое (проверено `git rev-parse --short HEAD`, `git status --short`).
- Этап 1: **только чтение кода**; `gradle`/`make`/`adb` не запускались, код не правился, коммитов нет.
- Предыдущий запуск этапа 1 прервался до записи артефактов; разведка выполнена заново.

## §1. Цель и ограничения

**Слова владельца (дословно):** «для работы только сокс на порту 10808 чёрный список с гиста можно не делать».

**Требование T7.** В режиме «только SOCKS 10808» (proxy-only, VPN выключен) **правило Gist-блоклиста не
добавлять в конфиг ядра**. В режиме VPN (туннель) — применять ровно как сейчас. Всё остальное (10807, паки T3,
диспетчер 10808, `/log`, `/status`, `/sweep`, `/stream`, инбаунды, DNS) не меняется.

**Ограничения clean-core** (AGENTS.md, проверено — в плане их нет): нельзя `res/layout/*.xml`, `*Binding`,
`BaseActivity`, адаптеры RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
`POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, подстроку `DIAG` (в т.ч. в комментариях/логах),
`VpnService.protect()`. UI — только Compose. `master` целиком не мержить.

**Секреты:** `docs/sub.md`, `docs/sub-nodes.b64` не читались; URL/токены/UUID/адреса нод в отчёте не
печатаются.

## §2. Что есть в коде

### 2.1 Источник блоклиста (Gist)

| Место | Что делает |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/gist/GistSyncManager.kt:21` | ключ настроек `PREF_GIST_BLACKLIST = "pref_gist_blacklist_patterns"` |
| `GistSyncManager.kt:44-50` | `parseBlacklistJson(json)` — разбор `GistBlacklistItem[]` |
| `GistSyncManager.kt:52-59` | `applyBlacklist(items)` — нормализация (`trim`, `distinct`) и запись JSON-массива строк в MMKV (`MmkvManager.encodeSettings`) |
| `GistSyncManager.kt:62-71` | `getSavedBlacklistPatterns(): List<String>` — чтение сохранённых паттернов (`domain:…`, `ip:…`, `geoip:…`); при `!MmkvManager.isInitialized` (JVM-тесты) возвращает **пустой список** |
| `GistSyncManager.kt:109-166` | `syncAllFromGist` — скачивание по `PREF_GIST_BLACKLIST_URL` и вызов `applyBlacklist` |
| `smartpool/gist/GistAutoRuleProvider.kt:281,296` | тот же `GistBlacklistItem` для авто-правил; на роутинг не влияет |
| `ui/settings/SettingsGistGroup.kt:49,66-68` | в UI только поле URL блоклиста; тумблера «применять/не применять» нет |

Сохранённые паттерны **больше нигде** в роутинге не используются — только в двух точках ниже. Синк с Gist (сеть,
запись в MMKV) — отдельная от применения вещь.

### 2.2 Путь A — обычный профиль (`core/CoreConfigManager.kt`)

- `CoreConfigManager.kt:60` — `configureRouting(v2rayConfig)` вызывается из `buildUnifiedConfig` (единственный
  продакшн-вызов; `getV2rayConfig4Speedtest` идёт тем же `buildUnifiedConfig`, но затем `postProcessForSpeedtest`
  чистит `routing.rules`).
- `CoreConfigManager.kt:175-198` — `configureRouting(v2rayConfig, blacklistPatterns: List<String> =
  GistSyncManager.getSavedBlacklistPatterns())` (шов из отчёта 45, коммит `30f414ca`):
  - `:180-193` — при непустом списке домены/`ip:`/`geoip:` раскладываются на два списка и
    `rules.add(0, RulesBean(outboundTag = AppConfig.TAG_BLOCKED, domain=…, ip=…))` — **правило блоклиста**;
  - `:195` — `rules.add(… TAG_DIRECT, ip = PRIVATE_IP_LIST)`;
  - `:197` — `CoreDirectSocks.prependRule(v2rayConfig)` ставит `inboundTag=[socks-10807] → direct-original`
    на индекс 0 (реализация `core/CoreDirectSocks.kt:105-112`; требует наличия инбаунда `socks-10807`).
- Блок-аутбаунд: `CoreConfigManager.kt:150-167` `buildBlockOutbound` = `freedom` + `firewall [{action:block,
  reply:{type:http}}]` (тег `AppConfig.TAG_BLOCKED = "block"`, `AppConfig.kt:106`); `:61` `migrateBlockOutbound`
  (`:141-147`) мигрирует старый `blackhole` под тегом `block`. В пути A аутбаунд `block` **приходит из шаблона**
  `assets/v2ray_config.json` и никуда не девается (правило блоклиста — отдельно).

### 2.3 Путь B — SmartPool (`smartpool/SmartPoolConfigBuilder.kt`)

- `SmartPoolConfigBuilder.kt:45-51` — `buildMultiInboundConfig(context, rawNodes, maxPorts = DEFAULT_PORT_LIMIT,
  routingPacks = emptyList(), blacklistPatterns = GistSyncManager.getSavedBlacklistPatterns())`.
- `:79-95` — **правило блоклиста**: `RulesBean(type="field", outboundTag = AppConfig.TAG_BLOCKED,
  domain/ip = …)` добавляется до правил нод; `:72` `log.loglevel = "error"`.
- `:155-159` — аутбаунды `direct` и `block` (`CoreConfigManager.buildBlockOutbound(StreamSettingsBean())`)
  добавляются **безусловно**, затем правило `PRIVATE_IP_LIST → direct`.
- `:118` — правило `in-3000X → out-3000X` на каждую ноду; паки T3 вставляются ниже последнего inbound-правила
  (`:143-148`); `:172-192` `addDirectSocksExit` добавляет инбаунд/аутбаунд `socks-10807` и `prependRule`.
- Итоговый порядок правил (VPN, паттерны непусты, паков нет): `socks-10807`(0) → блоклист(1) → `in-3000X` →
  `PRIVATE_IP_LIST → direct`.
- Вызовы: `core/CoreConfigCustomBuilder.kt:23` (профиль `EConfigType.SMART_POOL`, из
  `CoreConfigManager.getV2rayConfig` → `buildV2rayCustomConfig`; DNS-пакет U1 этот путь не трогает),
  `smartpool/SmartPoolManager.kt:200` (`generateMultiInboundJson`), `smartpool/SmartEphemeralPoolRunner.kt:119`
  (скрытый пул на время обновления подписки), `smartpool/crash/SmartPoolDryRunValidator.kt:34,66`, тесты.

### 2.4 Как определяется режим «только SOCKS 10808»

- `handler/SettingsManager.kt:125-128` — `isVpnMode()`: `mode == null || mode == AppConfig.VPN`
  (`PREF_MODE` = `"pref_mode"`, `AppConfig.kt:60`, `VPN = "VPN"`, `AppConfig.kt:210`). **В JVM без MMKV**
  `MmkvManager.decodeSettingsString` возвращает `null` → **`isVpnMode() == true`**.
- `SettingsManager.kt:124` — `isUsingHevTun()`, по умолчанию `true`.
- `core/CoreConfigInboundBuilder.kt:14` — `needTun() = isVpnMode() && !isUsingHevTun()`; `:17-20` — `vpn`,
  `useHev`, `forcedByHev = vpn && useHev`, `enableLocalProxy = forcedByHev || PREF_ENABLE_LOCAL_PROXY (default true)`;
  `:27` `inbound1.port = getSocksPort()` (по умолчанию 10808); `:36-45` HTTP-инбаунд только для не-xray
  (`getHttpPort()`); `:56` при `!enableLocalProxy` — `removeIf { protocol == "socks" || protocol == "http" }`;
  `:58-61` tun-инбаунд настроек только при `needTun()`.
- `core/LauncherManager.kt:107-114` — `isVpnMode()` → `CoreVpnService`, иначе `CoreProxyOnlyService`
  (`service/CoreProxyOnlyService.kt:35-42`, `CoreServiceManager.startCoreLoop(null)` — без tun-fd).
- `core/CoreServiceManager.kt:89,92,98,102` — путь старта ядра: `getV2rayConfig` → `SmartPoolManager.onCoreStarting`
  → `startLoop(result.content, tunFd)` → `onCoreStarted`.
- `service/TProxyService.kt:65-70` — hev-tun всегда смотрит в socks-порт `getSocksPort()` (10808).
- UI-переключатель: `ui/settings/SettingsCoreAdvancedGroups.kt:54-59` `ModeSettingsGroup` —
  `SettingsListItem(title_mode, R.array.mode_entries, R.array.mode_value, selectedValue = mode)`;
  `res/values/arrays.xml`: `mode_value` = `VPN`, `Proxy only` («Настройки → Режим работы»).
- `core/CoreConfigDnsBuilder.kt:28-29` — DNS-правила кладут inbound-тег `socks`/`tun` по `isVpnMode()`
  (к блоклисту отношения не имеет, но показывает, что режим уже читается в сборке конфига).

## §3. Что значит «режим только SOCKS 10808» и точное условие пропуска

**Рекомендация: пропускать блоклист при `!SettingsManager.isVpnMode()`**, то есть когда в настройках выбран
режим `Proxy only`. Это ровно та формулировка владельца: VPN выключен, ядро обслуживает только локальный
socks-инбаунд на 10808 (и при желании HTTP 10809/10807 — это не VPN-туннель).

Разбор вариантов:

1. **`!SettingsManager.isVpnMode()`** — ✅ рекомендуемый. Совпадает с `LauncherManager.kt:107` (какая служба
   стартует), с `CoreDirectSocks.shouldEnable` (`vpnMode` уже параметр) и с UI-режимом. **hev-TUN учтён**:
   при hev-tun `isVpnMode()` остаётся `true` (VPN включён, `PREF_USE_HEV_TUNNEL` — отдельная настройка) →
   блоклист остаётся, как владелец и требует. В JVM-тестах без MMKV `isVpnMode() == true` → дефолтное поведение
   не меняется, существующие тесты 45-го отчёта остаются зелёными.
2. `!CoreConfigInboundBuilder.needTun()` — ❌ **неверно**: `needTun()` ложно ещё и в VPN-режиме с hev-TUN
   (и в VPN-режиме без hev, но с выключенным локальным прокси он тоже даст ложное «proxy-only»). Тогда блоклист
   пропал бы в VPN через hev — прямой регресс.
3. «В итоговом конфиге нет tun-инбаунда» — ❌ неверно как признак: конфиг пула (путь B) **никогда** не содержит
   tun-инбаунда (для `SMART_POOL` `CoreConfigCustomBuilder.kt:23` отдаёт `buildMultiInboundConfig` без tun
   целиком; tun — на стороне hev-socks5-tunnel или xray-шаблона), т.е. признак сломал бы VPN для пулов.
4. Отсутствие инбаунда на 10808 (`PREF_ENABLE_LOCAL_PROXY` выключен) — ❌ это не про режим: пользователь может
   держать 10808 на другом порту (`PREF_SOCKS_PORT`) или выключить локальный прокси в VPN; блоклист к этому не
   привязан.
5. `SettingsManager.getSocksPort() == 10808` — ❌ порт настраивается (`AppConfig.PREF_SOCKS_PORT`), привязывать
   смысл к числу нельзя.

**SMART_POOL в proxy-only возможен.** Профиль `SMART_POOL` в режиме `Proxy only` стартует через
`CoreProxyOnlyService` → `CoreServiceManager` → `getV2rayConfig` (`CoreConfigCustomBuilder` → путь B) →
`SmartPoolManager.onCoreStarting` (диспетчер на `127.0.0.1:10808`, `SmartPoolConstants.kt:5,8`). Поэтому условие
обязано работать в **обоих** путях A и B, одним и тем же правилом.

**Где именно ставить условие:** на уровне **добавления правила блоклиста**, не трогая `buildBlockOutbound`,
`migrateBlockOutbound` и `addDirectSocksExit`/`prependRule` (см. §4, §5).

## §4. План этапа 2 (минимальная правка)

**T7-1. Путь B — `smartpool/SmartPoolConfigBuilder.kt`.** В сигнатуру `buildMultiInboundConfig` (`:45-51`)
добавить последним параметром шов `applyGistBlacklist: Boolean = SettingsManager.isVpnMode()` (сразу после
`blacklistPatterns`). В теле условие `:80` (`if (blacklistDomains.isNotEmpty() || blacklistIps.isNotEmpty())`)
заменить на `if (applyGistBlacklist && (blacklistDomains.isNotEmpty() || blacklistIps.isNotEmpty()))`.
Собирать `blacklistDomains/blacklistIps` и `log` — как есть.
**Почему шов-параметр, а не проверка в теле:** в JVM `MmkvManager.isInitialized == false` → `isVpnMode()`
всегда `true`, значит «выключенную» ветку в тестах иначе не проверить; шов повторяет приём отчёта 45
(`blacklistPatterns`), не требует фейка MMKV и держит дефолт продакшн-поведением.
**INFO-лог (без секретов):** при `!applyGistBlacklist && blacklistPatterns.isNotEmpty()` (и не пустых
доменах/ip) — одна строка
`LogUtil.i(SmartPoolConstants.TAG, "SmartPool: proxy-only mode — Gist blacklist skipped (patterns=${blacklistPatterns.size})")`
(тег `SmartPool`, `SmartPoolConstants.kt:4`; фильтр `make log` его ловит). Паттерны/домены не печатать.

**T7-2. Путь A — `core/CoreConfigManager.kt`.** В `configureRouting` (`:175-177`) добавить параметр
`applyGistBlacklist: Boolean = SettingsManager.isVpnMode()`; условие `:180` — `if (applyGistBlacklist &&
blacklistPatterns.isNotEmpty())`; в ветке `!applyGistBlacklist && patterns.isNotEmpty()` — тот же INFO-лог
через `LogUtil.i(SmartPoolConstants.TAG, …)` (импорт `SmartPoolConstants` / полное имя, `LogUtil` уже
импортирован). Правило `PRIVATE_IP_LIST → direct` (`:195`) и `CoreDirectSocks.prependRule` (`:197`) —
**вне** условия.

**T7-3. Вызовы не менять** (дефолт закрывает всё): `CoreConfigCustomBuilder.kt:23`,
`SmartPoolManager.kt:200`, `SmartEphemeralPoolRunner.kt:119`, `SmartPoolDryRunValidator.kt:34,66`,
`CoreConfigManager.kt:60`. Все они вызывают без нового аргумента → поведение = `isVpnMode()`. Для
`SmartEphemeralPoolRunner` (скрытый пул обновления подписки, всегда без VPN по замыслу) явный `false` не
обязателен: список паттернов у него тот же, а скрытое ядро используется только для скачивания подписки; чтобы не
плодить правки — оставить дефолт (в §9 отмечено как открытый вопрос).

**T7-4. `buildBlockOutbound` / `migrateBlockOutbound` — НЕ менять.** Аутбаунд `block` остаётся в конфиге
**всегда**: (а) в пути B он добавляется безусловно (`SmartPoolConfigBuilder.kt:157`) и на него ссылаются правила
паков T3 — `BalancerRoutingMapper.kt:32,147-149` маппит `blackhole`/`block*` в `outboundTag = "block"`,
(б) в пути A `block` уже лежит в шаблоне `assets/v2ray_config.json`, а `migrateBlockOutbound` лишь чинит старый
`blackhole`. Убрать аутбаунд = получить правило пака на несуществующий тег (ядро отвергнет конфиг). В proxy-only
`block` просто никем не используется, если паков нет.

**T7-5. Комментарии.** Обновить шапку-комментарий у блока блоклиста в `SmartPoolConfigBuilder.kt` (перед `:79`)
и в `CoreConfigManager.kt` (перед `:175`) одной строкой: «блоклист не применяется в proxy-only (`!isVpnMode()`),
аутбаунд `block` добавляется всегда».

**T7-6. Что НЕ трогать.** `GistSyncManager` (скачивание и сохранение паттернов остаётся — при переключении в
VPN список уже на месте), `GistAutoRuleProvider`, UI (`SettingsGistGroup.kt` — новой настройки не вводим),
`CoreConfigInboundBuilder`, `CoreDirectSocks`, `CoreConfigDnsBuilder`, `CoreConfigCustomBuilder`,
`SmartPoolManager`, `LauncherManager`, порт 10808/10807/29998, статус-сервер, `/log`.

## §5. Инварианты — что не должно измениться

1. **VPN-режим (в т.ч. hev-TUN и VPN с выключенным `PREF_ENABLE_LOCAL_PROXY`)**: правило блоклиста на месте,
   в пути B при `packs = 0` и непустом блоклисте `rules = nodes + 3` (ноды + блоклист + private IP + direct
   socks: 2 ноды → 5 правил в `SmartPoolConfigBuilderBlacklistTest`).
2. **Порядок правил в VPN**: `socks-10807` (индекс 0) → блоклист → `in-3000X → out-3000X` → паки T3 →
   `PRIVATE_IP_LIST → direct`. `prependRule` остаётся последним шагом, поэтому блоклист при пропуске просто не
   занимает индекс 1.
3. **Proxy-only**: правила блоклиста нет; в пути B `rules = cand + 2` (ноды + private IP + direct socks: 2
   ноды → 4 правила при `packs = 0`), порядок сохраняется (`socks-10807` на 0, ноды, private IP); в пути A
   остаются `socks-10807` (если 10807 поднят) и `PRIVATE_IP_LIST → direct`.
4. **Аутбаунд `block`** присутствует в обоих режимах (freedom + `firewall[{action:block, reply:{type:http}}]`,
   `streamSettings` без `sockopt`/`dialerProxy`); паки T3, ссылающиеся на `block`, валидны и в proxy-only;
   `BalancerRoutingMapper` не меняется.
5. **T1** — локальный 10807 (`CoreDirectSocks.shouldEnable` = `vpnMode && localProxyEnabled && порты свободны`),
   правило `socks-10807 → direct-original` на индексе 0, инбаунд `noauth`, только loopback.
6. **T3** — `SmartPoolRoutingPlan`/паки: вставка после последнего `in-3000X` и до `PRIVATE_IP_LIST`; без паков
   конфиг байт-в-байт прежний (`SmartPoolConfigBuilderRoutingPackTest`).
7. **T4/T6** — рекрутер/пробер/снимки (`publishPoolSnapshot`, `SubUpdateSharedState`) не затрагиваются.
8. **T8** — `/log`, `/status`, `/sweep`, `/stream` на 29998 (`SmartPoolStatusServer.kt:78-82`) не меняются.
9. **U1** — DNS-пакет (`CoreConfigDnsBuilder.configureDns`) работает после `configureRouting`; добавленные им
   правила дописываются в конец и не сдвигают `socks-10807` с индекса 0; путь `SMART_POOL` он не трогает.
10. **`CoreConfigInboundBuilder`** — инбаунды, 10808 (`getSocksPort()`), `getHttpPort()`, `PREF_ENABLE_LOCAL_PROXY`,
    `removeIf` socks/http, tun-инбаунд — без изменений.
11. Ноль секретов в коде/логах/отчёте; все новые строки лога — только счётчики.

## §6. Риски

- **R1. Сломать VPN-режим.** Дефолт параметра — `SettingsManager.isVpnMode()`; ошибка в знаке/имени условия
  молча уберёт блоклист из VPN. Митигация: тесты-антиподы в §7 (VPN-ветка проверяется явным `true` и дефолтом).
- **R2. Сломать паки T3, ссылающиеся на `block`.** Если «заодно» убрать аутбаунд `block` в proxy-only, конфиг
  станет невалидным для паков (`BalancerRoutingMapper.kt:147-149` → `outboundTag = "block"`). Митигация: §4 T7-4 —
  аутбаунд не трогаем; отдельный тест «packs + proxy-only» в §7.
- **R3. Сломать правило 10807.** Если условие навесить на весь блок `configureRouting`/`addDirectSocksExit`,
  пропадёт `socks-10807 → direct-original` на индексе 0. Митигация: условие — **только** вокруг ветки
  блоклиста (`:180` в пути A, `:80` в пути B), `:195/:197` и `addDirectSocksExit` — вне условия.
- **R4. JVM-тесты без MMKV.** `isVpnMode() == true` в JVM → дефолт = «VPN». Тесты, которые должны проверить
  proxy-only, обязаны передавать `applyGistBlacklist = false` явно; существующие тесты (передают
  `blacklistPatterns`) остаются зелёными без правок. Риск обратный: тест, забывший флаг, «докажет» VPN-ветку.
- **R5. hev-TUN.** `needTun()` в hev-режиме `false`; если бы условием взяли `needTun()`, VPN через hev потерял бы
  блоклист. Митигация: условие — `isVpnMode()`; в §7 — тест, фиксирующий, что признак берётся из режима, а не из tun.
- **R6. Синк с Gist в proxy-only.** `syncAllFromGist` продолжит скачивать и сохранять паттерны (это только
  запись в MMKV, без влияния на конфиг). Считать ли это «лишней работой» — открытый вопрос §9 (рекомендация:
  оставить синк, скип только применения).
- **R7. «Proxy only» в настройках ≠ факт запущенного ядра.** Режим читается в момент сборки конфига
  (`CoreServiceManager.kt:89`); если пользователь переключил `PREF_MODE` при уже запущенном ядре, конфиг
  перестроится только при следующем старте/перезапуске ядра. Это общее свойство настроек, не регресс T7; на
  приёмке (этап 3) — переключать режим при остановленной службе и стартовать заново.
- **R8. Приёмка «curl не блокируется».** В proxy-only `curl --socks5-hostname 127.0.0.1:10808
  https://rezvorck.github.io/` уйдёт в ноду/лидера; результат зависит от доступности ноды (таймаут/иной код
  выхода — нормально). Критерий: **нет** `exit 35` и **нет** строки `[in-30XXX -> block]` в логе ядра, при этом
  в VPN-режиме они есть. Если у ноды нет доступа к `rezvorck.github.io` — это не доказательство скипа; нужно
  смотреть строку `[…] -> out-30XXX` (или лог `routing`) и INFO-лог скипа.
- **R9. `loglevel = "error"` у пула** (`SmartPoolConfigBuilder.kt:72`) скрывает строки роутинга ядра — для
  этапа 3 придётся временно поднять до `info` (как в отчёте 45 §8), не коммитить.
- **R10. Счётчик правил в логе** (`SmartPoolConfigBuilder.kt:161-167`) печатается только при `validNodes > 128`;
  для маленького пула `rules` из лога не увидеть — опираться на `curl`/`exit code` и INFO-лог скипа.

## §7. План проверки (JVM)

**База на HEAD (перепроверено по отчёту 60 §3, сам не запускал):** JUnit XML — **114 наборов / 661 тест /
0 failures / 0 errors / 1 skipped**; линт — **0 errors / 289 warnings**; APK — mtime 23:01:18. Числа брать
только из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, прогон с `--rerun-tasks --no-build-cache`.

**Новый набор `V2rayNG/app/src/test/java/com/v2ray/ang/core/CoreConfigBlacklistProxyOnlyTest.kt` (3 теста):**
1. `proxyOnlySkipsBlacklistOnProfilePath` — шаблон `assets/v2ray_config.json`, `configureRouting(config, patterns,
   applyGistBlacklist = false)` → правил с `outboundTag == block` нет; `rules.size == 1` (только private IP,
   инбаунда 10807 в фикстуре нет); аутбаунд `block` из шаблона всё ещё на месте.
2. `vpnModeKeepsBlacklistOnProfilePath` — `applyGistBlacklist = true` → первое правило `outboundTag = block`,
   `domain == patterns`, `inboundTag == null`.
3. `defaultFollowsSettingsModeAndInJvmIsVpn` — вызов без нового аргумента (`configureRouting(config, patterns)`)
   в JVM даёт правило блоклиста (документирует дефолт = `isVpnMode() == true` без MMKV).

**Правки `smartpool/SmartPoolConfigBuilderBlacklistTest.kt` (3 → 6 тестов, +3):**
4. `proxyOnlySkipsBlacklistRuleInPoolConfig` — `buildMultiInboundConfig(null, nodes(2), maxPorts = 2,
   blacklistPatterns = patterns, applyGistBlacklist = false)` → `rules.size == 4` (2 ноды + private IP +
   direct socks), ни одного правила с `block`, `socks-10807` по-прежнему на индексе 0, аутбаунд `block` в
   `outbounds` присутствует (5 аутбаундов: 2 ноды + direct + block + direct-original).
5. `proxyOnlyKeepsRoutingPacksAndBlockOutbound` — proxy-only + паки с `outboundTag = "block"` →
   `rules = nodes + packs + 2`, правило пака на месте, `block` аутбаунд с `firewall[{action:block}]` на месте.
6. `defaultAppliesBlacklistWhenCalledWithoutFlag` — `buildMultiInboundConfig(null, nodes(2), maxPorts = 2,
   blacklistPatterns = patterns)` без флага → `rules.size == 5`, правило блоклиста на индексе 1.

**Что не должно сломаться и почему:** `SmartPoolConfigBuilderBlacklistTest` (3 существующих — передают
`blacklistPatterns`, флаг по умолчанию `true` в JVM); `CoreConfigBlacklistRoutingTest` (2 — передают
`configureRouting(config, patterns)` без флага → `isVpnMode() == true`); `CoreConfigBlockOutboundTest` (не
тронут); `SmartPoolConfigBuilderRoutingPackTest` (6 — дефолтный `blacklistPatterns` в JVM пустой, `rules` 4/6/
150+200+2, `socks-10807` первый); `DirectSocksInboundTest` (7 — `testPathAPrependsRuleAbovePrivateIp` идёт
через `configureRouting(config)` с пустым в JVM блоклистом; в proxy-only-тестах 10807 не задействован);
`CoreConfigDnsRegionTest.dnsRulesAreAppendedAndNeverPushTheDirectSocksRuleFromIndexZero` (свой фикстур, блоклист
не участвует); `CoreConfigProcessRuleTest`.

**Ожидание этапа 2:** XML — **115 наборов / 667 тестов** (661 + 6) / 0 failures / 0 errors / 1 skipped; линт —
0 errors / 289 warnings (± число новых предупреждений, новых ошибок 0); `BUILD SUCCESSFUL`; clean-core по
добавленным строкам — 0. Новых файлов ресурсов/биндинг-ов/интерфейсов нет, кроме одного тестового `.kt`.

## §8. Чек-лист этапа 3 (устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

APK — из сборки этапа 2, `adb -s ca8fcf7 install -r …`; пробросы `adb -s ca8fcf7 forward tcp:29998 tcp:29998`
(и `tcp:10808`, `tcp:10807`); `curl.exe` = `C:\Program Files\Git\mingw64\bin\curl.exe`; подписка — `import sub`.

1. **VPN on (режим `VPN`), профиль пула.** Поднять службу; временно `loglevel = "info"` в
   `SmartPoolConfigBuilder.kt:72` (не коммитить) или проверить через `adb logcat`; выполнить
   `curl.exe -sS -o NUL -w "%{http_code} exit" --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` →
   **exit 35** и строка ядра вида `accepted tcp:rezvorck.github.io:443 [in-30XXX -> block]` (как в отчёте 46).
   Для обычного профиля: в логе `[10808 -> block]` / аналогичное правило с `outboundTag=block`, тоже exit 35.
2. **Переключение режима.** Остановить службу. «Настройки → Режим работы» (`title_mode`,
   `ui/settings/SettingsCoreAdvancedGroups.kt:57`) → `Proxy only` (массив `mode_value`, `arrays.xml`).
   Тумблер в `pref_mode` = `Proxy only`; в JVM-тестах это же состояние моделируется флагом `applyGistBlacklist =
   false` (MMKV-значение через adb не правится — только через UI).
3. **VPN off (proxy-only).** Стартовая служба — `CoreProxyOnlyService` (в logcat `StartCore-Proxy`, нет
   `StartCore-VPN`). Проверить: (а) в logcat INFO `SmartPool: proxy-only mode — Gist blacklist skipped
   (patterns=N)` присутствует; (б) `curl.exe … --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` —
   **не exit 35**, соединение устанавливается/идёт через ноду (`[…] -> out-30XXX` в info-логе), строки
   `-> block` для этого домена нет; (в) число правил в `/status`/логе на 1 меньше, чем в VPN-прогоне (для
   пула — `rules = nodes + 2` при 0 паков; при `validNodes > 128` — по строке `SmartPool: built multi-inbound
   config: … rules=…`).
4. **Паки T3 (если применимо).** В proxy-only с выбранным паком, ссылающимся на `block`, конфиг стартует, паки
   работают, ядро не падает (аутбаунд `block` на месте).
5. **Возврат в VPN.** `VPN` → снова `[in-30XXX -> block]` и exit 35 на `rezvorck.github.io`.
6. **Целостность.** `curl -sS --noproxy '*' http://127.0.0.1:29998/status` — 200/JSON; `/sweep` (если пул);
   `/log` — 200 `text/plain`; 10808 (socks) и 10807 (VPN-режим, локальный прокси вкл.) слушают; `/stream` —
   200; `adb logcat -d -s AndroidRuntime` — 0 `FATAL EXCEPTION`; порты 30001+ живы.
7. В отчёт 63 — цитаты logcat, коды выхода `curl`, ответы 29998, скриншот переключателя режима; `loglevel`
   и прочие временные правки — откатить до сдачи APK.

## §9. Открытые вопросы (с рекомендацией)

1. **Что с аутбаундом `block` в proxy-only?** Оставляем всегда (рекомендация — да: нужен пакам T3 и уже лежит в
   шаблоне пути A; стоимость — один неиспользуемый аутбаунд).
2. **Скип на весь Gist-роутинг или только на блоклист?** Только блоклист: `GistAutoRuleProvider`/правила пулов
   (Gist rules) создают профили и паки, это не «чёрный список».
3. **Логировать ли факт скипа?** Да, одна INFO-строка с числом паттернов (без самих паттернов) — иначе на
   приёмке нечем доказать скип при отсутствии строки `-> block`.
4. **Нужна ли настройка в UI?** Нет: владелец просил привязать к режиму, а не к тумблеру.
5. **Скачивать ли блоклист из Gist в proxy-only?** Рекомендация — оставить как есть (скачивание и хранение;
   скип только применения), чтобы при переходе в VPN список был готов. Если решим не скачивать — это отдельная
   правка `syncAllFromGist`, в T7 не нужна.
6. **Скрытый пул `SmartEphemeralPoolRunner.kt:119`** — в проде идёт с дефолтом (`isVpnMode()`): в proxy-only
   блоклист не применится, в VPN применится к скрытому ядру; на обновление подписки это не влияет.
   Рекомендация — оставить дефолт, явный `false` не вводить.
7. **TCP `PREF_MODE` меняется на лету?** Не проверялось (этап 1 не читает перезапуск службы при смене
   настроек); на приёмке переключать при остановленной службе.

## §10. Состояние для следующего агента (этап 2)

- **Сделано (этап 1, отчёт 61):** разведка путей A/B блоклиста, режима (`isVpnMode`, `isUsingHevTun`,
  `PREF_ENABLE_LOCAL_PROXY`, 10808/10807), вызывающих (`CoreConfigCustomBuilder`, `SmartPoolManager`,
  `SmartEphemeralPoolRunner`, `SmartPoolDryRunValidator`), паков T3 (`BalancerRoutingMapper` → `block`), UI-режима
  (`ModeSettingsGroup`, `arrays.xml`), тестов; план T7-1…T7-6 и §7/§8. Код не правился, тесты не запускались.
- **Активные артефакты:** `tmp-agents/trace-61.md` (не удалять), `docs/state/t7.md` (секция «Этап 1»).
- **HEAD:** `d0e55d76`, ветка `clean-core`, дерево чистое + этот отчёт и `docs/state/t7.md` (untracked).
- **Следующие отчёты:** этап 2 — **отчёт 62** (`docs/reports/62-t7-proxy-only-blacklist-fix.md`), этап 3 —
  **отчёт 63** (`docs/reports/63-t7-proxy-only-blacklist-acceptance.md`).
- **Что осталось проверить этапу 2:** правки T7-1/T7-2 (+ лог), тесты §7, ожидаемые числа **115 наборов /
  667 тестов** / 0/0/1 skipped, линт **0 errors / 289 warnings**, `BUILD SUCCESSFUL`; число предупреждений линта
  сверить с базой (289).
