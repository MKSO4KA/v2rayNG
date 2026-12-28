# 45 — этап 2 U1: мини-фикс (D-1, D-2, D-3)

**Задача:** разобрать и починить D-1 (Gist-блоклист не блокирует трафик через пул), разобрать D-2 и D-3
из отчёта 44. Ветка `clean-core`, база `35c8af8b`, дерево на входе чистое. **Коммитов и пушей нет,
`make core`/`make tunnel` не запускались, устройство `ca8fcf7` не трогалось, `libs.versions.toml` не менялся.**

## §1. Что изменено

| Файл | Что | До → После |
|---|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt` | шов для блоклиста + явный тег | сигнатура `buildMultiInboundConfig(context, rawNodes, maxPorts = DEFAULT_PORT_LIMIT, routingPacks = emptyList())` → добавлен параметр `blacklistPatterns: List<String> = GistSyncManager.getSavedBlacklistPatterns()`; в теле `val blacklistPatterns = GistSyncManager...` убрана (теперь параметр), локальные списки переименованы в `blacklistDomains/blacklistIps`, `outboundTag = "block"` → `outboundTag = AppConfig.TAG_BLOCKED` (значение то же). Порядок правил не менялся: блоклист добавляется до правил нод, `CoreDirectSocks.prependRule` сдвигает его на индекс 1 |
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt` | шов для path A | `configureRouting(v2rayConfig)` → `configureRouting(v2rayConfig, blacklistPatterns: List<String> = GistSyncManager.getSavedBlacklistPatterns())`; тело без изменений (`rules.add(0, …)` + private IP + `prependRule`) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilderBlacklistTest.kt` | **новый** (3 теста) | правило блоклиста в конфиге пула: индекс 1 после `socks-10807`, `domain == patterns`, `inboundTag == null`, `outboundTag == block`; блок-аутбаунд в JSON: `freedom` + `firewall[{action:block, reply:{type:http}}]`, без `network/port/ip/delay`, `streamSettings` без `sockopt`/`dialerProxy`; без паттернов правила не появляется и `rules = nodes + 2` |
| `V2rayNG/app/src/test/java/com/v2ray/ang/core/CoreConfigBlacklistRoutingTest.kt` | **новый** (2 теста) | path A на шаблоне `assets/v2ray_config.json`: правило блоклиста первое, `outboundTag = block`, JSON содержит `"firewall"` и не содержит `blackhole`; без паттернов правила нет |

Строчки, к которым привязано доказательство ниже: `SmartPoolConfigBuilder.kt:45-50` (шов), `:79-95` (правило
блоклиста), `:159` (`CoreConfigManager.buildBlockOutbound(StreamSettingsBean())`), `CoreConfigManager.kt:150-165`
(`buildBlockOutbound`), `:175-195` (`configureRouting`).

## §2. Причина D-1

### 2.1 Что проверено и что доказано

1. **JSON конфига пула (с паттернами) соответствует схеме xray и роутится как задумано.**
   Тест сгенерировал JSON (`SmartPoolConfigBuilder.buildMultiInboundConfig(null, 2 ноды, patterns)`):
   ```json
   "outbounds": [ … out-30001, … ,
     { "tag": "direct", "protocol": "freedom", "settings": {}, "streamSettings": { "network": "tcp" } },
     { "tag": "block", "protocol": "freedom",
       "settings": { "firewall": [ { "action": "block", "reply": { "type": "http" } } ] },
       "streamSettings": { "network": "tcp" } } ],
   "routing": { "domainStrategy": "IPIfNonMatch", "rules": [
     { "type": "field", "outboundTag": "direct-original", "inboundTag": ["socks-10807"] },
     { "type": "field", "domain": ["domain:rezvorck.github.io", "domain:tigr1234566.github.io"], "outboundTag": "block" },
     { "type": "field", "outboundTag": "out-30001", "inboundTag": ["in-30001"] }, …,
     { "type": "field", "ip": [ …PRIVATE_IP_LIST… ], "outboundTag": "direct" } ] }
   ```
   `null`-поля Gson не пишет, поэтому `network/port/ip/delay` в firewall отсутствуют, `sockopt` в
   `streamSettings` block-аутбаунда отсутствует.

2. **Реальный парсер ядра v26.11.9 (`github.com/xtls/xray-core@v1.260327.1-0.20261222153708-cb0b20ee851d`,
   тот же, что в `AndroidLibXrayLite/go.mod`) принимает наш JSON без ошибок и видит ровно то, что нужно.**
   Собранная Go-проба (`tmp-agents/probe45/`, `go.exe` из `C:\Program Files\Go\bin\go.exe`, модуль на
   `go.mod/go.sum` сабмодуля): `serial.LoadJSONConfig` → `block` = `xray.proxy.freedom.Config`:
   `firewall[0] { action: Block, logLevel: Info, reply: { type: "http" } }, networks=[], port=<nil>, ip=[]`;
   sender: `sockopt=(none)` (значит `h.usesDialerProxy == false`, `proxy/freedom/freedom.go:221-227` не отключает
   firewall). Роутер: `#1 tag=block domain=[custom:{type:Domain value:"rezvorck.github.io"} …]`,
   `#0 tag=direct-original inbound=[socks-10807]`, `#2… in-3000X → out-3000X`, последний — private IP.
   Это полностью совпадает с условиями `Process` (`proxy/freedom/freedom.go:320-325`): `action==Block`,
   `network==allNetworks` (при `len(Networks)==0` в `buildRule` берётся `allNetworks`), `port` пуст, `ip==nil`.

3. **Реальный прогон ядра на нашем конфиге блокирует.** Проба подняла `core.New`+`Start` на этом JSON,
   подключилась SOCKS5 (user/pass пула) к порту пула и попросила `rezvorck.github.io:443`:
   ```
   accepted tcp:rezvorck.github.io:443 [in-39201 -> block] email: ang_internal_pool
   first bytes (101): "HTTP/1.1 403 Forbidden\r\nCache-Control: max-age=3600, public\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
   ```
   То же самое с `dns`-секцией из asset (`{"hosts":{},"servers":[]}`) — результат тот же. Значит
   **freedom+firewall в этом ядре блокирует надёжно** и откат на `blackhole` не нужен.

4. **В собранном артефакте ядро с firewall.** Строки в `V2rayNG/app/libs/libv2ray.aar`
   (`jni/arm64-v8a/libgojni.so`, 35,7 МБ): `target blocked by a firewall rule` (1), `unknown firewall reply` (1),
   `unknown action: ` (1). Старая версия xray-core `…20260930074004-b26a91de4f32`, лежащая в том же
   `GOMODCACHE`, firewall не знает вовсе (в её `infra/conf/freedom.go` только `finalRules`), т.е. строки
   в AAR могли появиться только из `cb0b20ee851d`.

**Вывод §2.1: дефекта ни в конфиге пула, ни в схеме `freedom+firewall`, ни в собранном ядре нет.**
Правило блоклиста в конфиге есть (на устройстве `rules=215 = 212+3`), JSON корректен, ядро блокирует.

### 2.2 Что тогда произошло на устройстве (D-1 и D-3 — одно явление)

Симптомы отчёта 44:
- `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` → **200**, `tigr1234566.github.io` → **404**
  (настоящий ответ GitHub Pages);
- egress `10808` → `178.66.159.232` (Ростелеком СПб) = прямой выход хоста = выход `10807`.

Если бы запрос с 10808 попал в маршрут `in-3000X → out-3000X`, он был бы **либо заблокирован** правилом 1
(тогда ответа 200 быть не может: ядро отдаёт `HTTP/1.1 403` и 1 с спит, TLS у клиента падает), **либо ушёл бы
через ноду** (тогда egress был бы страны лидера — Finland/Hysteria2). Наблюдается третье: **и блокировки нет,
и egress домашний**. Единственный маршрут в пуле, дающий оба симптома одновременно, — direct-аутбаунд:
`direct-original` (правило 0, `inboundTag=[socks-10807]`) или `direct` (правило private IP). То есть на том
прогоне трафик, пришедший на 10808, **не проходил через ноды пула** (D-2 при этом показывает, что сами ноды
через свои порты работают: alive 0.56 с разбивкой по протоколам — если бы пробы шли через direct, alive был бы 1.0).

**Чего я НЕ доказал:** каким образом запрос с 10808 попал в direct. По коду этого пути нет:
- `SmartPoolDispatcher.kt:150-245`: цель — `127.0.0.1:<leader.localPort>`, `localPort = BASE_POOL_PORT + i`
  (`SmartPoolBalancer.kt:77`), ATYP/`cmd`/адрес клиента пересылаются как есть (домен остаётся доменом),
  fallback'а в direct нет; при неудаче — только `0x05 0x05` клиенту;
- `CoreDirectSocks` слушает только 10807, его правило привязано к `inboundTag=[socks-10807]`;
- hev-tun ходит на `SettingsManager.getSocksPort()` = 10808 (`TProxyService.kt:65-81`), xray слушает
  `30001…30212` + 10807, диспетчер — 10808 (лог 09:37:02.147 без ошибки bind);
- в диффе U1 `smartpool/` изменён только блок-аутбаунд и `sanitizeAppScopedRules` (10 строк), маршрутизация
  нод и диспетчер не тронуты.

Поэтому **исправление D-1 в коде сводится к шву + тестам, фиксирующим правильную форму конфига**, а причина
поведения на устройстве — состояние/сборка запущенного конфига на том прогоне; её нельзя установить без
одной строки лога ядра, которой сейчас нет: в конфиге пула `loglevel = "error"` (`SmartPoolConfigBuilder.kt:71`),
поэтому строка `accepted tcp:… [in-30028 -> block]` / `[socks-10807 -> direct-original]` в logcat не попадает.
Это главный пробел наблюдаемости — см. §8 (этап 3).

## §3. D-2 и D-3: разбор по коду и диффам

**Дифф U1 (`git diff 74969401..HEAD`) по `smartpool/`, `core/CoreConfig*`, `dto/`:** 10 файлов, 277/23 строк.
В `smartpool/` — только `SmartPoolConfigBuilder.kt` (+10/-4: блок-аутбаунд и `sanitizeAppScopedRules`).
`SmartPoolDispatcher/Balancer/Prober/Recruiter/StatusServer` **не менялись**.

- **D-2 (`aliveRatio` 0.55–0.60 против 0.87 в T4; `stash=0`; тёплый буфер 1/23…4/23).** U1-6 (DNS-пакет)
  к пулу отношения не имеет: пул-конфиг **не проходит** через `CoreConfigDnsBuilder` —
  `CoreConfigCustomBuilder.buildV2rayCustomConfig` для `EConfigType.SMART_POOL` возвращает
  `buildMultiInboundConfig` непосредственно (`CoreConfigCustomBuilder.kt:19-26`), а DNS-секция пула берётся из
  `assets/v2ray_config.json` (`{"hosts":{},"servers":[]}`), которую U1 не менял (в диффе asset — только
  `blackhole` → `freedom+firewall`). Проба ходит `SmartPoolProber.probeLocalSocks(port)` → тот же маршрут
  `in-3000X → out-3000X` с `domainStrategy=IPIfNonMatch`. Следовательно **изменения U1 не могли сдвинуть
  `aliveRatio`**; различие между T4 и приёмкой U1 — разный сетевой прогон (в T4 прямой выход хоста был FI,
  в приёмке U1 — RU/Ростелеком, см. §3.5 отчёта 44). `stash=0` и тёплый буфер — логика
  `SmartPoolRecruiter/Balancer`, в U1 не тронутая; отдельной регрессии U1 здесь нет. Вердикт: **среда/сеть +
  нерешённая фильтрация мёртвых нод, не U1**; для этапа 3 — чек-лист в §8.
- **D-3 (egress 10808 = домашний IP).** По коду выхода «в direct» нет (см. §2.2), а в T4 тот же лидер
  30028 давал FI, и там же прямой выход хоста был FI. Это тоже указывает на то, что в приёмке U1 запросы с
  10808 не дошли до `out-3000X`. Один и тот же корень с D-1.

## §4. Тесты

Новые: `SmartPoolConfigBuilderBlacklistTest` (3), `CoreConfigBlacklistRoutingTest` (2). Изменённых тестов нет
(`CoreConfigBlockOutboundTest` и `SmartPoolConfigBuilderRoutingPackTest` проходят без правок — форма
блок-аутбаунда не менялась).

**Полный прогон** (`.\gradlew.bat :app:testFdroidDebugUnitTest --console=plain`, каталог
`V2rayNG\app\build\test-results\testFdroidDebugUnitTest` предварительно удалён; числа — из XML):
- **95 наборов / 519 тестов / 0 failures / 0 errors / 1 skipped** (`SmartSubOnlineIntegrationTest`).
- Было (отчёт 44): 93 / 514 / 0 / 0 / 1. Прирост: +2 набора, +5 тестов. `BUILD SUCCESSFUL in 29s`.

Примечание по ходу: первый прогон нового теста был фильтрованным (`--tests …BlacklistTest`) и упал на моей
же арифметике (`6` вместо `5` правил: 2 ноды + блоклист + private IP + socks-10807) — исправлено, полный
прогон последним.

## §5. Линт и сборка

`:app:lintFdroidDebug :app:assembleFdroidDebug --console=plain` → **`BUILD SUCCESSFUL in 6m 54s`**,
`52 actionable tasks: 11 executed, 41 up-to-date`.
- Линт: `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (последняя строка) → **`0 errors, 289 warnings`**
  (как и было; новых ошибок нет).
- Сборка: `:app:assembleFdroidDebug` прошла, APK в `V2rayNG\app\build\outputs\apk\fdroid\debug\`:
  `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` 39,37 МБ, остальные ABI — в том же прогоне.
- `libs.versions.toml` не менялся, `make core`/`make tunnel` не запускались (`libv2ray.aar` = 07:08:33, 52,53 МБ).

## §6. clean-core

4 изменённых/новых файла (`CoreConfigManager.kt`, `SmartPoolConfigBuilder.kt`, два новых теста):
`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|RecyclerView`
→ **0**, `\.protect\(` → **0**. Слово-маркер `DIAG` в новых логах/комментариях не использовалось (новых логов нет).
`res/layout/*.xml` не добавлялись, сабмодуль `AndroidLibXrayLite` чист (`tmp-agents/probe45` — вне репозитория
сборки, каталог `tmp-agents`).

## §7. Отклонения и риски

- **D-1 не «починен кодом»**: доказано, что код/конфиг/ядро блокируют (реальный прогон ядра даёт `403`), а
  наблюдаемое на устройстве поведение объясняется тем, что трафик с 10808 обслужен direct-аутбаундом.
  Причину этого на устройстве установить без нового прогона нельзя; главный пробел — `loglevel=error` в
  конфиге пула, скрывающий строку роутинга ядра.
- Откат на `blackhole` **не делался** (в отчёте — осознанное решение: в v26.11.9 `freedom+firewall` блокирует,
  проверено).
- Побочный риск, не исправлялся: правило блоклиста пула чисто доменное, а трафик из TUN (hev-tun) приходит
  в 10808 с **IP**-назначением (hev-socks5-tunnel — TCP/IP-стек), и тогда доменное правило не сработает. Для
  `curl --socks5-hostname` это не важно (домен), но для браузера в VPN-режиме — важно. До U1 то же поведение
  было и с `blackhole` (правило то же), так что это не регресс U1, а известное ограничение; лечится только
  резолвом доменов блоклиста в IP на этапе сборки конфига (не делалось).
- Шов `blacklistPatterns` с дефолтом `GistSyncManager.getSavedBlacklistPatterns()` сохраняет продакшн-поведение
  (в JVM-тестах `MmkvManager.isInitialized == false` → пустой список, как и раньше).
- В `tmp-agents/probe45/` остались go.mod/go.sum/main.go/run + config*.json — служебные файлы пробы вне
  исходников; в коммит не попадут (`tmp-agents`).

## §8. Что осталось для этапа 3 (чек-лист)

**D-1/D-3 (одним прогоном):**
1. Поднять службу на профиле пула; в logcat искать строку роутинга ядра. Сейчас её нет из-за
   `loglevel=error` — нужно **временно** поднять уровень: `pref_loglevel` в настройках (или правкой
   `SmartPoolConfigBuilder.kt:71` на `"info"` в ветке сборки, не коммитить) — и затем
   `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/`; в логе должно быть
   `accepted tcp:rezvorck.github.io:443 [in-30028 -> block]` (заблокировано) или
   `[… [in-300XX -> out-300XX]]` (ушло в ноду) или `[socks-10807 -> direct-original]` (вот это объяснит D-1+D-3).
2. Одновременно: `curl -s --socks5-hostname 127.0.0.1:10808 https://api.ipify.org` и тот же через
   `10807`; `/status` → `leader.port`, `leader.server`, `leader.protocol`; `ss`/`/proc/net/tcp` — есть ли
   ESTABLISHED на порт лидера в момент запроса.
3. Сдампить MMKV `SETTING` ещё раз на момент старта службы (ключ `pref_gist_blacklist_patterns`) —
   убедиться, что там именно `domain:`-паттерны, а не `ip:`/`geoip:` (последние уходят в `ip`-условие и по
   домену не матчатся).
4. Если строка ядра покажет `[in-300XX -> out-300XX]`, а блокировки всё равно нет — снять фактический JSON
   конфига пула с устройства (временный лог `generateMultiInboundJson` в файл) и прогнать его через
   `tmp-agents/probe45` (`go run . <json>` и `go run ./run <json> <port> <user> <pass> <host>`) — проба уже
   готова и воспроизводит блокировку.
5. Проверить блоклист для TUN-трафика (браузер в VPN-режиме): ожидаемо доменное правило TUN-трафик (IP) не
   блокирует — это ограничение, не регресс.

**D-2:**
- Снять `/status` сразу после старта и после `/sweep`: `probe.{alive,dead,aliveRatio,byProtocol,byNetwork,deadByProtocol}`,
  `stash`, `recruiter.stashSize`, `cold`, сопоставить с сетью (egress `10808`/`10807`, `direct network baseline`).
- Сравнить с тем же срезом из T4 (отчёт 40): если egress хоста снова не FI — это сеть прогона.
- Проверить `stash`: `SmartPoolRecruiter` пишет «всего в буфере N/23», но `stash` в `/status` = 0 —
  смотреть логику перевода тёплого буфера в stash (`SmartPoolRecruiter`/`SmartPoolBalancer.evict*`), в U1 не менялась.

**Регрессии U1 (из отчёта 44 §5, не проверены):** U1-1 на устройстве, U1-6(c) DNS-свитчи, gecko (`obfs=gecko`
в подписке 0 ссылок — нужна тестовая ссылка), cert-pin, T3-UI паков, экраны настроек/групп/подписок.

**Состояние для следующего агента:**
- HEAD `35c8af8b`, ветка `clean-core`, **незакоммиченные правки**: `SmartPoolConfigBuilder.kt`,
  `CoreConfigManager.kt` (швы), 2 новых теста; коммитов не делал (не просили).
- Ядро/AAR не пересобирались (`libv2ray.aar` 07:08:33), `libs.versions.toml` не тронут.
- Прогоны: UNIT 95/519/0/0/1 (XML), линт и сборка — см. §5; приёмка на устройстве не проводилась.
- Служебное: `tmp-agents/trace-45.md`, `tmp-agents/probe45/` (Go-проба для проверки конфигов на реальном ядре).
