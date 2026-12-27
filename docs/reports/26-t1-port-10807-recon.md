# 26. T1 — разведка: локальный SOCKS-выход 127.0.0.1:10807 в «оригинальный» трафик устройства

Этап 1 конвейера (разведка + план) по задаче **T1** из `docs/state/backlog.md`. Код **не правился**,
gradle/make **не запускались**, телефон не трогался. Ветка `clean-core`, HEAD `a83413de`, дерево
чистое. Trace — `tmp-agents/trace-26.md`, живое состояние — `docs/state/t1.md`.

Прочитано: `docs/WORKFLOW.md`, `AGENTS.md` (+ `service/AGENTS.md`, `ui/AGENTS.md`),
`docs/state/backlog.md` (`## T1`), `docs/state/sp1.md`, `docs/reports/22-sp1-recon.md`.
Прочитан код: `core/CoreConfigInboundBuilder.kt`, `core/CoreConfigManager.kt`,
`core/CoreConfigCustomBuilder.kt`, `core/CoreConfigDnsBuilder.kt`,
`core/CoreConfigContextBuilder.kt`, `core/CoreServiceManager.kt`,
`smartpool/SmartPoolConfigBuilder.kt`, `smartpool/SmartPoolConstants.kt`,
`smartpool/SmartPoolManager.kt`, `smartpool/SmartPoolDispatcher.kt`, `service/CoreVpnService.kt`,
`service/CoreProxyOnlyService.kt`, `service/VpnBuilderHelper.kt`, `service/TProxyService.kt`,
`handler/SettingsManager.kt`, `handler/MmkvManager.kt`, `AppConfig.kt`, `util/LogUtil.kt`,
`util/Utils.kt`, `assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json`.
Проверено ядро `xray-core v1.260327.1-0.20260930074004-b26a91de4f32`
(`AndroidLibXrayLite/go.mod`; исходники в кэше Go-модуля
`%USERPROFILE%\go\pkg\mod\github.com\xtls\xray-core@…`): `infra/conf/xray.go`,
`proxy/socks/server.go`.

---

## 1. Резюме

1. **Конфиг ядра строится ровно двумя путями** (`core/CoreConfigManager.kt:33-70`):
   - обычный профиль → `CoreConfigManager.buildUnifiedConfig` → `CoreConfigInboundBuilder.configureInbounds`
     (`core/CoreConfigInboundBuilder.kt:14-58`);
   - профиль `EConfigType.SMART_POOL` → `CoreConfigContextBuilder` отдаёт `isCustom=true`
     (`core/CoreConfigContextBuilder.kt:32-34`) → `CoreConfigCustomBuilder` (`:16-24`) →
     `SmartPoolConfigBuilder.buildMultiInboundConfig` (`smartpool/SmartPoolConfigBuilder.kt:41`).
   Оба пути обязаны получить 10807 (в VPN-режиме это может быть любой из них).
2. **`freedom`-outbound уже есть в обоих путях.** В обычном — это шаблонный `direct`
   (`assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json`, `protocol: "freedom"`, tag
   `"direct"`); в SmartPool — `SmartPoolConfigBuilder.kt:142` (`OutboundBean(protocol="freedom",
   tag="direct")`). Новому inbound'у достаточно правила `inboundTag → outboundTag`.
3. **Маршрута «catch-all» в конфиге нет вообще.** Ни в одном пути нет правила `network: tcp,udp →
   proxy`: правила пустые/точечные, а «всё остальное» уходит в **первый outbound** (в обычном пути
   это `proxy`, `CoreConfigManager.kt:55,74`; в SmartPool — `out-30001`, первый из
   `SmartPoolConfigBuilder.kt:137-144`). Это важно: правило для 10807 надо ставить **первым**
   (`rules.add(0, …)`), чтобы его не перекрыли blacklist/PRIVATE_IP-правила.
4. **Главный риск (замыкание трафика ядра в TUN) снят фактом из кода:**
   `service/VpnBuilderHelper.kt:61` — `builder.addDisallowedApplication(BuildConfig.APPLICATION_ID)`.
   Приложение (и его процесс `:daemon`, где живёт ядро) **исключено из VPN**, поэтому сокеты
   `freedom`-outbound'а выходят в настоящий трафик устройства. `VpnService.protect()` в проекте не
   вызывается нигде — и не нужен.
5. **HTTP-порт не нужен и не возможен как отдельный inbound:** в этом форке
   `Utils.isXray() == true` **всегда** (`util/Utils.kt:85`: `APPLICATION_ID.startsWith("com.v2ray.ang")`,
   а `applicationId = "com.v2ray.ang"`, `fdroid` добавляет суффикс `.fdroid` —
   `app/build.gradle.kts:13,56`), поэтому HTTP-inbound не создаётся
   (`CoreConfigInboundBuilder.kt:41`), `getHttpPort() == getSocksPort()`
   (`handler/SettingsManager.kt:71`), а `protocol: socks` в Xray **сам** разбирает HTTP-запросы
   (`xray-core/proxy/socks/server.go:88-89`: «Not Socks request, try to parse as HTTP request» →
   `httpServer.ProcessWithFirstbyte`). `protocol: "mixed"` в Xray — просто алиас
   `SocksServerConfig` (`xray-core/infra/conf/xray.go:28`), отдельного «mixed»-обработчика нет.
   ⇒ 10807, объявленный как `socks`, автоматически даёт SOCKS5 + HTTP на одном порту.
6. **Гейт «только VPN»** — `SettingsManager.isVpnMode()` (`handler/SettingsManager.kt:111-114`,
   `PREF_MODE == "VPN"` или `null`). В VPN-режиме с hev-туннелем socks-порт 10808 — это вход
   `hev-socks5-tunnel` (`service/TProxyService.kt:64-73`), в SmartPool-режиме 10808 занимает
   `SmartPoolDispatcher` (в процессе приложения), а не ядро.
7. **Ловушка для тестов:** в JVM-тестах MMKV не инициализирован → `decodeSettingsString` = `null`
   (`handler/MmkvManager.kt:242-245`) → `isVpnMode()` возвращает **true**. Значит гейт «VPN-режим»
   в JVM-тестах истинен, и три существующих теста, считающих `inbounds.size`
   (`SmartPoolSecurityAuthTest.kt:35`, `SmartPoolResourceBenchmarkTest.kt:44,87-89,97-99`),
   придётся обновить (пункт `T1-6`). Это ожидаемо и соответствует поведению на устройстве.
8. **Наблюдаемость:** INFO-логи видны только с тегом `"SmartPool"` (`util/LogUtil.kt:52-55`;
   дефолтный уровень `warning`, `LogUtil.kt:11` (`DEFAULT_LEVEL`)) ⇒ лог о 10807 писать
   `LogUtil.i(SmartPoolConstants.TAG, …)` и `LogUtil.w(SmartPoolConstants.TAG, …)` при пропуске.

---

## 2. Схема конфига ядра в обоих путях (что есть сейчас)

### 2.1 Общая точка входа

`CoreServiceManager.launchCore` (`core/CoreServiceManager.kt:86-107`):
`CoreConfigManager.getV2rayConfig(service, guid)` (`:89`) → `CoreConfigContextBuilder.build`
(`core/CoreConfigContextBuilder.kt:26-49`) → либо `CoreConfigCustomBuilder.buildV2rayCustomConfig`
(если `configContext.isCustom`), либо `buildUnifiedConfig` (`core/CoreConfigManager.kt:48-66`).
Дальше `SmartPoolManager.onCoreStarting(service, config)` (`:92`) → `coreController.startLoop(
result.content, tunFd)` (`:98`) → `SmartPoolManager.onCoreStarted()` (`:100`).

В `isVpnMode()` `tunFd` = `0`, когда включён hev-туннель (`:93`: `if
(SettingsManager.isUsingHevTun()) 0 else …`), потому что tun держит не ядро, а
`hev-socks5-tunnel`. `isUsingHevTun()` по умолчанию **true** (`SettingsManager.kt:110`).

### 2.2 Путь A — обычный профиль (не CUSTOM / не SMART_POOL)

`buildUnifiedConfig` (`core/CoreConfigManager.kt:48-66`):

| Шаг | Что делает | Строка |
|---|---|---|
| 1 | Шаблон: `v2ray_config_with_tun.json`, если `needTun()` (`isVpnMode() && !isUsingHevTun()`, `CoreConfigInboundBuilder.kt:12`), иначе `v2ray_config.json` | `:41-47` (`initV2rayConfig`) |
| 2 | `CoreConfigInboundBuilder.configureInbounds` | `:54` |
| 3 | Удаляет шаблонный outbound `proxy` (vmess-заглушку) и вставляет разрешённый outbound профиля с тегом `proxy` на позицию 0 | `:55`, `:70-76` |
| 4 | `configureRouting` — `domainStrategy="AsIs"`, правило blacklist→`block` вставляется на позицию 0, правило `PRIVATE_IP_LIST`→`direct` в конец | `:60`, `:109-128` |
| 5 | `configureFakeDns` → `configureDns` → `configureLocalDns` | `:61-63` |
| 6 | `applySpeedDisabled` → `CoreConfigDomainResolver.resolveOutboundDomainsToHosts` | `:64-65` |

**`configureInbounds`** (`core/CoreConfigInboundBuilder.kt:14-58`) по шагам:

- `vpn = isVpnMode()` (`:15`), `useHev = isUsingHevTun()` (`:16`),
  `forcedByHev = vpn && useHev` (`:17`), `enableLocalProxy = forcedByHev ||
  decodeSettingsBool(PREF_ENABLE_LOCAL_PROXY, true)` (`:18`);
- `inbound1 = inbounds[0]` (в шаблоне это `tag:"socks"`, `protocol:"socks"`, `port:10808`,
  `settings:{auth:"noauth", udp:true, userLevel:8}`, `sniffing:{enabled:true,
  destOverride:["http","tls","quic"]}`) — `:22`;
- `inbound1.listen = 127.0.0.1`, если не включён `PREF_PROXY_SHARING` (`:24`);
- `inbound1.port = getSocksPort()` (`:25`, дефолт 10808 — `AppConfig.PORT_SOCKS`,
  `SettingsManager.kt:54-60`);
- `inbound1.settings.udp = decodeSettingsBool(PREF_SOCKS_ENABLE_UDP, DEFAULT_SOCKS_ENABLE_UDP)`
  (`:26`; дефолт **true**, `AppConfig.kt:171`) — **это ровно то, что нужно повторить для 10807**;
- auth/accounts: `noauth` (только `accounts = null`), если не заданы username+password (`:27-33`);
- sniffing: `enabled = fakedns || sniffAllTlsAndHttp` (`PREF_SNIFFING_ENABLED` дефолт true),
  `routeOnly = PREF_ROUTE_ONLY_ENABLED` (дефолт false), при выключенном sniffing —
  `destOverride.clear()`, при `PREF_FAKE_DNS_ENABLED` — добавляется `"fakedns"` (`:34-39`);
- `if (!Utils.isXray())` — второй inbound `http` на `getHttpPort()` (`:41-49`). **В этом форке
  ветка недостижима** (см. §1.5), поэтому 10809 не существует;
- `if (!enableLocalProxy)` — удаляются inbound'ы с `protocol == "socks" || "http"` (`:50-52`);
- `if (needTun())` — tun-inbound'у из шаблона прописывается MTU и sniffing от socks (`:53-57`).

**Итог (путь A, VPN-режим + hev-туннель, дефолтные настройки):**

```
inbounds:
  [0] tag="socks"  127.0.0.1:10808  protocol=socks  auth=noauth udp=true  sniffing{http,tls,quic}
      (tun-inbound отсутствует: needTun()==false при hev)
outbounds:
  [0] tag="proxy"   <outbound выбранного профиля>      ← default-маршрут
  [1] tag="direct"  protocol=freedom  sockopt.domainStrategy="UseIP", happyEyeballs
  [2] tag="block"   protocol=blackhole  response.type=http
  [+ tag="dns-out"  protocol=dns   — добавляется, если isVpnMode()]
routing:
  domainStrategy = "AsIs"
  rules:
    [0] inboundTag=["socks"] (или ["tun"] при не-hev) port=53 → dns-out   (CoreConfigDnsBuilder.kt:27-37)
    [1] domain/ip=[blacklist gist] → block                                 (CoreConfigManager.kt:111-125)
    [2] ip=PRIVATE_IP_LIST → direct                                        (CoreConfigManager.kt:127)
    [3] inboundTag=["domestic-dns_0", …] → direct                          (CoreConfigDnsBuilder.kt:56-60)
    [4] inboundTag=["dns-module"] → proxy                                  (CoreConfigDnsBuilder.kt:61-63)
```

### 2.3 Путь B — профиль `EConfigType.SMART_POOL`

`CoreConfigContextBuilder.build` → `SmartPoolConfigBuilder.buildContext(isCustom=true)`
(`core/CoreConfigContextBuilder.kt:32-34`) → `CoreConfigCustomBuilder.buildV2rayCustomConfig`
(`core/CoreConfigCustomBuilder.kt:16-24`): `targetSub` (`:17-18`), `limit` (`:19`),
`getValidPoolCandidates` (`:20`), `SmartPoolConfigBuilder.buildMultiInboundConfig` (`:22`).
Замечание: для `SMART_POOL` **tun-inbound не добавляется** (`:24` возвращает результат сразу,
ветка `needTun()` в `CoreConfigCustomBuilder.kt:52-66` только для нестандартных custom-конфигов).

`buildMultiInboundConfig` (`smartpool/SmartPoolConfigBuilder.kt:41-155`):

| Шаг | Что делает | Строка |
|---|---|---|
| 1 | `filterAndDeduplicate` → `filterNot isQuarantined` → `take(maxPorts)` | `:45-50` |
| 2 | Шаблон: `assets/v2ray_config.json` (или `DEFAULT_TEMPLATE`, `:20-31`, — тот же socks 10808) | `:52-61` |
| 3 | Снимает копию первого inbound'а как шаблон для нод (`templateInbound`/`templateInboundJson`) | `:63-64` |
| 4 | `log.loglevel = "error"`, `remarks = "⚡ Smart Pool"`, **очищает** `inbounds`, `outbounds`, `routing.rules`, ставит `domainStrategy = "IPIfNonMatch"` | `:66-71` |
| 5 | Правило blacklist → `block` (в начало списка) | `:73-88` |
| 6 | На каждую ноду: `in-<port>` socks на `127.0.0.1:30001+i` с `auth=password`
(`ang_internal_pool` + UUID сессии), `udp=true`, sniffing `http/tls/quic`; `out-<port>` через
`CoreOutboundBuilder.convert`; правило `inboundTag=[in-<port>] → out-<port>` | `:90-140` |
| 7 | `direct` (freedom) и `block` (blackhole) в outbounds | `:142-143` |
| 8 | `ip=PRIVATE_IP_LIST → direct` | `:144` |
| 9 | INFO-лог «built multi-inbound config» при `validNodes.size > 128` | `:146-153` |

**Итог (путь B, VPN-режим, 150 нод):**

```
inbounds:  in-30001 … in-30150  (127.0.0.1, socks, auth=password, udp=true, sniffing http/tls/quic)
           10808 здесь НЕТ — его слушает SmartPoolDispatcher в процессе приложения
outbounds: out-30001 … out-30150, tag="direct" (freedom, sockopt отсутствует),
           tag="block" (blackhole)                       ← default-маршрут = out-30001
routing:   domainStrategy = "IPIfNonMatch"
  rules: [blacklist → block]?, [in-30001 → out-30001], …, [in-30150 → out-30150],
         [PRIVATE_IP_LIST → direct]
dns:       queryStrategy "UseIPv4", servers ["tcp+local://1.1.1.1:53","8.8.8.8","1.1.1.1","localhost"]
```

Как это работает в VPN-режиме: `hev-socks5-tunnel` (`service/TProxyService.kt:64-79`, socks5
`127.0.0.1:${getSocksPort()}` = 10808) → `SmartPoolDispatcher` (`SmartPoolConstants.DISPATCHER_PORT
= 10808`, `SmartPoolConstants.kt:5`; слушает loopback на 10808, `SmartPoolDispatcher.kt:47-55`) →
активный лидер `127.0.0.1:3000x` → `out-3000x`. Ядро слушает только 30001+.

### 2.4 Сводка «кто на каком порту» (проверено по коду)

| Порт | Кто слушает | Где |
|---|---|---|
| **10807** | — (нет в коде) | — |
| 10808 | обычный/пул **VPN+hev**: `SmartPoolDispatcher` (приложение) или socks-inbound ядра (обычный профиль); proxy-режим: socks-inbound ядра | `SmartPoolConstants.kt:5`, `CoreConfigInboundBuilder.kt:25` |
| 10809 (HTTP) | **не существует** (`Utils.isXray()==true` всегда) | `Utils.kt:85`, `CoreConfigInboundBuilder.kt:41` |
| 29998 | `SmartPoolStatusServer` | `SmartPoolConstants.kt:8` |
| 29999 | `SmartRadarCapture` | `SmartPoolConstants.kt:7` |
| 30001…+1024 | socks-inbound'ы нод пула (ядро) | `SmartPoolConstants.kt:6,21-22` |
| 10853 | локальный DNS порт (`PORT_LOCAL_DNS`, в конфиге ядра не используется) | `AppConfig.kt:143` |

---

## 3. Не замыкается ли исходящий трафик ядра обратно в TUN? — **Нет**

Механизм (факт из кода, один и единственный):

```kotlin
// service/VpnBuilderHelper.kt:57-66
fun configurePerAppProxy(builder: VpnService.Builder) {
    try {
        builder.addDisallowedApplication(BuildConfig.APPLICATION_ID)
    } …
}
```

Вызывается из `CoreVpnService.configureVpnService()` (`service/CoreVpnService.kt:131-134`:
`VpnBuilderHelper.configureNetworkSettings(builder)` → `VpnBuilderHelper.configurePerAppProxy(
builder)` → `configurePlatformFeatures` → `builder.establish()`). `addDisallowedApplication` —
по **UID пакета**, значит исключены все процессы приложения, включая процесс ядра
(`com.v2ray.ang.fdroid:daemon`, отчёт 25 §«Ключевые числа»): любой сокет, открытый ядром
(`freedom`-outbound, DoH-запросы DNS-модуля, сокеты `SmartPoolDispatcher`/`StatusServer`), уходит
в **underlying-сеть** по маршруту по умолчанию, а не в tun `xray0`.

Дополнительно:

- `VpnService.protect()` — грепом по `V2rayNG/app/src/main/java/com/v2ray/ang` **не вызывается
  ни разу** (подтверждает `backlog.md` `## T1`); интерфейс `ServiceControl.vpnProtect`
  (`contracts/ServiceControl.kt`) реализован в `CoreVpnService.kt:108-110` и
  `CoreProxyOnlyService.kt:88-90` (заглушка `true`), но вызовов нет.
- `addAllowedApplication` не вызывается — VPN работает по принципу «всё, кроме себя».
- В hev-режиме tun читает `hev-socks5-tunnel` **в процессе приложения** и ходит на
  127.0.0.1:10808 — это тоже loopback в исключённом из VPN процессе, поэтому петли нет.
- `CoreProxyOnlyService` (`service/CoreProxyOnlyService.kt`) VPN не поднимает вообще — вне VPN
  «оригинальный трафик» и так равен обычному трафику устройства.

⇒ **Риск «петля» не подтверждён; план его не требует.** Остаётся проверить на устройстве
(этап 3), что при активном VPN+VPN-сервисе запрос через 10807 не проходит через лидера пула и не
считается трафиком `proxy`-outbound'а (см. §8, пп. 3-5).

---

## 4. Ответы на вопросы разведки

| № | Вопрос | Ответ (файл:строка) |
|---|---|---|
| Q1 | Где строится конфиг ядра | `core/CoreConfigManager.getV2rayConfig` (`:18-29`) → `buildUnifiedConfig` (`:48-66`) или `CoreConfigCustomBuilder.buildV2rayCustomConfig` (`:10-24`) → `SmartPoolConfigBuilder.buildMultiInboundConfig` (`smartpool/SmartPoolConfigBuilder.kt:41-155`) |
| Q2 | Куда добавлять inbound 10807 | Путь A: `core/CoreConfigInboundBuilder.configureInbounds` после настройки `inbound1` и до `if (!enableLocalProxy)` (`:49-50`); путь B: `smartpool/SmartPoolConfigBuilder.buildMultiInboundConfig` после блока outbound'ов `direct`/`block` (`:142-144`) |
| Q3 | Куда добавлять routing | Путь A: `CoreConfigManager.configureRouting` (`:109-128`) — вставка **`rules.add(0, …)`** (до blacklist-правила); путь B: `SmartPoolConfigBuilder` — `rules.add(0, …)` после снятия/сборки остальных правил (или до blacklist-блока `:73-88`) |
| Q4 | Есть ли `freedom`/`direct`/`block` | Да: обычный путь — шаблон `assets/v2ray_config*.json` (`direct` freedom с `sockopt.domainStrategy="UseIP"`, `block` blackhole); SmartPool — `SmartPoolConfigBuilder.kt:142-143` (`direct` freedom без sockopt, `block`) |
| Q5 | Есть ли catch-all `network: tcp,udp → proxy` | **Нет ни в одном пути.** Правила точечные; «всё остальное» попадает в **первый outbound** (`proxy` в пути A, `out-30001` в пути B). Ломать порядок нечем, но и «первый матч выигрывает» — потому правило 10807 ставится на позицию 0 |
| Q6 | Как трафик из `tun`/`socks` попадает в прокси | путь A: tun2socks → `socks` 10808 → (нет правил) → `proxy`; плюс DNS-правило `inboundTag=["socks"] port=53 → dns-out` (`CoreConfigDnsBuilder.kt:27-37`). путь B: tun2socks → 10808 (`SmartPoolDispatcher`, не ядро) → лидер `3000x` → `out-3000x` |
| Q7 | Что с DNS/sniffing/fakedns для 10807 | `sniffing`: копировать у socks-инбаунда (`enabled` по `PREF_SNIFFING_ENABLED`, `destOverride ["http","tls","quic"]`), но **`fakedns` не добавлять** — у 10807 нет fakedns-DNS, переписывать dest на фиктивный IP незачем; `routeOnly` брать из `PREF_ROUTE_ONLY_ENABLED` как у 10808. DNS-правило `inboundTag=["socks"/"tun"] port 53` 10807 не касается (другой тег) — DNS-запрос на 10807 пойдёт в `direct` и уйдёт «как есть», это и нужно |
| Q8 | Резолв доменов для 10807 | Важно: шаблонный `direct` имеет `sockopt.domainStrategy="UseIP"` ⇒ freedom резолвит через **модуль DNS ядра**, а тот (`dns-servers` = `https://cloudflare-dns.com/dns-query` + `dns-module → proxy`, `CoreConfigDnsBuilder.kt:61-63`) уйдёт через выбранный сервер. Поэтому для 10807 предлагается **отдельный** outbound `direct-original` (`freedom`, `domainStrategy: "AsIs"`) — тогда резолв идёт системным резолвером Android в процессе приложения (исключён из VPN) = «оригинальный трафик». В пути B `direct` и так freedom без sockopt (по умолчанию `AsIs`), но тег `direct-original` делаем общим для обоих путей |
| Q9 | Udp | `settings.udp = MmkvManager.decodeSettingsBool(PREF_SOCKS_ENABLE_UDP, DEFAULT_SOCKS_ENABLE_UDP)` — ровно как `CoreConfigInboundBuilder.kt:26` (дефолт true). Для пути B — то же значение, а не жёсткий `true`, чтобы владелец мог выключить UDP одной настройкой |
| Q10 | HTTP на том же порту | Отдельного HTTP-порта нет и он не нужен: `socks`-inbound Xray разбирает и HTTP (`xray-core/proxy/socks/server.go:88-89`), `mixed` = алиас socks (`infra/conf/xray.go:28`). Проверять на устройстве `curl -x http://127.0.0.1:10807 …` |
| Q11 | Условие «только VPN» | `SettingsManager.isVpnMode()` (`handler/SettingsManager.kt:111-114`). Дополнительно не поднимать 10807, если локальные прокси выключены (`PREF_ENABLE_LOCAL_PROXY == false` и не hev — `CoreConfigInboundBuilder.kt:18`) или если 10807 занят под socks/http-порт (`getSocksPort() == 10807` — возможно при `PREF_DYNAMIC_SOCKS_PORT`, случайный порт 10000…65534, `SettingsManager.kt:74`) |
| Q12 | Кто стартует/останавливает ядро | `CoreVpnService.onStartCommand` (`service/CoreVpnService.kt:63-84`) → `startService()` (`:88-99`) → `CoreServiceManager.startCoreLoop(mInterface)` (`core/CoreServiceManager.kt:62-81`) → `launchCore` (`:86-107`); стоп — `CoreVpnService.stopAllService` (`:165-186`) → `CoreServiceManager.stopCoreLoop` (`:110-127`) → `SmartPoolManager.stop()`. Inbound 10807 живёт **в конфиге ядра**, поэтому исчезает вместе с ядром при выключении VPN и не появляется в proxy-режиме (`CoreProxyOnlyService`) |
| Q13 | Логи | `SmartPoolConstants.TAG = "SmartPool"` (`SmartPoolConstants.kt:4`); INFO для него пропускается всегда (`util/LogUtil.kt:52-55`). Рекомендация: 2 строки — `LogUtil.i(TAG, "SmartPool: direct socks 127.0.0.1:10807 → (vpn=true, udp=…, outbound=…)")` и `LogUtil.w(TAG, "SmartPool: direct socks 10807 skipped: <reason>")`; в пути B — добавить `directSocks=10807` в существующий лог `:146-153` |
| Q14 | Конфликт с занятыми портами | 10807 не совпадает ни с `PORT_SOCKS=10808` (`AppConfig.kt:144`), ни с `DISPATCHER_PORT=10808`, `STATUS_PORT=29998`, `RADAR_PORT=29999`, `BASE_POOL_PORT=30001+` (`SmartPoolConstants.kt:5-8`), ни с `PORT_LOCAL_DNS=10853`. Единственный теоретический конфликт — `PREF_DYNAMIC_SOCKS_PORT` (см. Q11) |
| Q15 | Оба режима с SmartPool | В VPN-режиме с активным профилем пула конфиг строится **только путём B** (`CoreConfigContextBuilder.kt:32-34` → `isCustom=true`); путь A в этом случае не выполняется. 10808 в этого режима — `SmartPoolDispatcher`, 10807 — ядро |

---

## 5. Ключевые проектные решения этапа 1

1. **Один общий хелпер** `core/CoreDirectSocks.kt` (новый файл): константы тега/порта берутся из
   `AppConfig`, сборка inbound'а, сборка outbound'а `direct-original`, правило маршрутизации,
   чистая функция-решение `shouldEnable(...)` и логи. Оба пути конфига вызывают его — тег, порт,
   udp и правило не могут разъехаться.
2. **Inbound 10807** = `tag: "socks-10807"`, `listen: "127.0.0.1"`, `port: "10807"` (числом 10807),
   `protocol: "socks"`, `settings: {auth: "noauth", udp: <PREF_SOCKS_ENABLE_UDP default true>}`,
   `accounts = null`, `sniffing: {enabled: <как у 10808>, destOverride: ["http","tls","quic"] без
   "fakedns", routeOnly: <PREF_ROUTE_ONLY_ENABLED>}`. Без авторизации и только loopback — как 10808
   (`CoreConfigInboundBuilder.kt:24-33`). **Асимметрия с пулом:** внутренние порты пула 30001+
   остаются с `auth: "password"` (`SmartPoolConfigBuilder.kt:104-116`) — это не трогаем.
3. **Outbound `direct-original`**: `protocol: "freedom"`, `tag: "direct-original"`,
   `settings: {}`, `streamSettings: {sockopt: {domainStrategy: "AsIs"}}` — добавляется в
   `outbounds` **в конец** (не на позицию 0, чтобы не сломать default-маршрут `proxy`/`out-30001`).
4. **Правило маршрутизации** — `rules.add(0, RulesBean(type="field", inboundTag=["socks-10807"],
   outboundTag="direct-original"))`. На позиции 0 оно обыгрывает blacklist (`block`) и
   `PRIVATE_IP_LIST` (`direct`): трафик 10807 не должен фильтроваться правилами приложения.
   Проверить, что при этом `PRIVATE_IP_LIST`-трафик через 10807 тоже уходит в `direct-original`
   (freedom и так умеет в приватные адреса — ок).
5. **Гейт**: `isVpnMode() && localProxyEnabled && getSocksPort() != 10807 && getHttpPort() != 10807`.
   `localProxyEnabled` = `forcedByHev || PREF_ENABLE_LOCAL_PROXY(default true)` — то же выражение,
   что `CoreConfigInboundBuilder.kt:17-18`, чтобы при выключенных локальных прокси 10807 не висел.
6. **Никаких изменений в `VpnService`, `TProxyService`, `SmartPoolDispatcher`, `ServiceControl`** —
   10807 целиком живёт в конфиге ядра, поэтому «исчезает сам» при выключении VPN/перезапуске.

---

## 6. План изменений (этап 2)

### T1-1. Константы порта и тегов

- **Файл:** `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt`.
- **Суть:** рядом с `PORT_SOCKS = "10808"` (`:144`) добавить
  `const val PORT_SOCKS_DIRECT = "10807"`; рядом с `TAG_DIRECT`/`TAG_BLOCKED` (`:102-103`) добавить
  `const val TAG_SOCKS_DIRECT = "socks-10807"` и `const val TAG_DIRECT_ORIGINAL = "direct-original"`.
- **Эффект:** один источник правды для обоих путей конфига и тестов; «10807» не размножается по
  строковым литералам.
- **Проверка:** `grep -n "10807\|socks-10807\|direct-original" AppConfig.kt` — 3 строки.

### T1-2. Общий хелпер `core/CoreDirectSocks.kt` (новый файл) + логи

- **Файл:** `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreDirectSocks.kt` (новый, ~90 строк).
  **Обязательно без** `DIAG`/`POLICYGROUP`/`policyGroup`.
- **API (эскиз, этап 2 может лишь уточнить имена):**

```kotlin
object CoreDirectSocks {
    val port: Int get() = AppConfig.PORT_SOCKS_DIRECT.toInt()
    val inboundTag: String get() = AppConfig.TAG_SOCKS_DIRECT
    val outboundTag: String get() = AppConfig.TAG_DIRECT_ORIGINAL

    /** Чистое решение: поднимать ли 10807 (тестируется в JVM). */
    fun shouldEnable(
        vpnMode: Boolean,
        localProxyEnabled: Boolean,
        socksPort: Int,
        httpPort: Int,
        candidatePort: Int = 10807,
    ): Boolean = vpnMode && localProxyEnabled &&
        socksPort != candidatePort && httpPort != candidatePort

    fun buildInbound(udpEnabled: Boolean, sniffEnabled: Boolean, routeOnly: Boolean): V2rayConfig.InboundBean
    fun buildOutbound(): V2rayConfig.OutboundBean          // freedom + sockopt.domainStrategy="AsIs"
    fun buildRule(): V2rayConfig.RoutingBean.RulesBean     // inboundTag=[socks-10807] → direct-original

    /** Идемпотентно: inbound в конец inbounds, outbound в конец outbounds. Правило НЕ здесь. */
    fun addInboundAndOutbound(v2rayConfig: V2rayConfig, udpEnabled: Boolean,
                              sniffEnabled: Boolean, routeOnly: Boolean): Boolean

    /** Идемпотентно: rules.add(0, rule), если inbound с нашим тегом есть и правила ещё нет. */
    fun prependRule(v2rayConfig: V2rayConfig): Boolean
}
```

- **Суть:**
  - inbound: `tag = "socks-10807"`, `listen = "127.0.0.1"` (всегда loopback, независимо от
    `PREF_PROXY_SHARING` — требование владельца п.1), `port = 10807`, `protocol = "socks"`,
    `settings = InSettingsBean(auth = "noauth", accounts = null, udp = udpEnabled)`,
    `sniffing = SniffingBean(enabled = sniffEnabled, routeOnly = routeOnly,
    destOverride = ["http","tls","quic"])` (**без** `"fakedns"`).
  - outbound: `OutboundBean(protocol = "freedom", tag = "direct-original", settings = OutSettingsBean(),
    streamSettings = StreamSettingsBean(sockopt = StreamSettingsBean.SockoptBean(domainStrategy = "AsIs")))`
    (точный класс/поле `sockopt` взять из DTO `dto/V2rayStreamSettings.kt`).
  - guard'ы: если inbound с тегом уже есть — не дублировать; если outbound с тегом уже есть — не
    дублировать; если в `inbounds` уже есть другой inbound с портом 10807 — `LogUtil.w` и выход.
  - логи: `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: direct socks 127.0.0.1:10807 → direct-original
    (udp=$udpEnabled, sniff=$sniffEnabled)")` и
    `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: direct socks 10807 skipped: <причина>")` — тег
    `"SmartPool"` обязателен, иначе INFO не попадёт в logcat (`util/LogUtil.kt:52-55`).
- **Эффект:** единая реализация для путей A и B; решение «поднимать или нет» — чистая функция
  (удобно тестировать, соответствует `service/AGENTS.md`.
- **Проверка:** JVM-тесты `T1-5` (пп. 1-6), `grep` по файлу на запрещённые маркеры — 0.

### T1-3. Путь A — обычный профиль (`CoreConfigInboundBuilder` + `CoreConfigManager`)

- **Файлы:** `core/CoreConfigInboundBuilder.kt` (конец `configureInbounds`, после блока
  `if (needTun()) {…}` `:53-57`, перед закрывающей `}` `:58`);
  `core/CoreConfigManager.kt` (конец `configureRouting`, после строки `:127`).
- **Суть:**
  1. в `configureInbounds`: `if (CoreDirectSocks.shouldEnable(vpn, enableLocalProxy, socksPort,
     SettingsManager.getHttpPort())) CoreDirectSocks.addInboundAndOutbound(v2rayConfig,
     udpEnabled = MmkvManager.decodeSettingsBool(PREF_SOCKS_ENABLE_UDP, DEFAULT_SOCKS_ENABLE_UDP),
     sniffEnabled = fakedns || sniffAllTlsAndHttp, routeOnly = PREF_ROUTE_ONLY_ENABLED)` — значения
     берутся те же, что уже посчитаны для `inbound1` (`:26`, `:35-37`), без второго чтения настроек;
     при `vpn == true` и `shouldEnable == false` — `LogUtil.w(SmartPoolConstants.TAG, "…skipped…")`.
  2. в `configureRouting`: **после** вставки blacklist-правила (`:121`) и правила `PRIVATE_IP_LIST`
     (`:127`) вызвать `CoreDirectSocks.prependRule(v2rayConfig)`.
- **Почему правило не в `configureInbounds`:** `configureRouting` вставляет blacklist-правило на
  позицию 0 (`CoreConfigManager.kt:113-125`) и вызывается **после** `configureInbounds` (`:54` →
  `:60`), поэтому правило 10807, вставленное раньше, оказалось бы ниже blacklist. Правильная точка —
  конец `configureRouting`; тогда итоговый порядок: `[dns socks/tun:53→dns-out]` (вставляется позже
  в `configureLocalDns`, `:61-63`), `[socks-10807→direct-original]`, `[blacklist→block]`,
  `[PRIVATE_IP→direct]`, `[domestic-dns→direct]`, `[dns-module→proxy]`.
- **Ожидаемый эффект:** в VPN-режиме с обычным профилем в конфиге появляются inbound `socks-10807`
  на `127.0.0.1:10807` (noauth, udp по настройке) и outbound `direct-original`; трафик с 10807 идёт
  в `freedom` мимо `proxy`; в proxy-режиме 10807 нет.
- **Проверка:** JVM-тесты 7 (см. `T1-5`), затем устройство (§8, пп. 2, 4, 7, 12).

### T1-4. Путь B — SmartPool (`SmartPoolConfigBuilder`)

- **Файл:** `smartpool/SmartPoolConfigBuilder.kt` (после `:144` — `PRIVATE_IP_LIST → direct`; до
  блока логирования `:146-153`).
- **Суть:** `if (CoreDirectSocks.shouldEnable(...)) { CoreDirectSocks.addInboundAndOutbound(v2rayConfig,
  udp…, sniff…, routeOnly…) ; CoreDirectSocks.prependRule(v2rayConfig) }` — значения берутся так же,
  как в пути A (плюс проверка `getSocksPort()`/`getHttpPort()`, т.к. 10808 в этом режиме занимает
  диспетчер). В лог `:146-153` добавить `directSocks=${CoreDirectSocks.inboundTag}`.
  Шаблон sniffing — из `templateInbound` (`:63-64`) либо, если его нет, дефолт
  `enabled=true, destOverride=["http","tls","quic"]`, `fakedns` не добавлять.
- **Ожидаемый эффект:** конфиг пула получает `in-30001…in-30150` + `socks-10807`, outbounds
  `out-3000x` + `direct` + `block` + `direct-original`; правило 10807 — первое; default-маршрут
  (первый outbound) по-прежнему лидер `out-30001`.
- **Проверка:** JVM-тесты 8-10 (`T1-5`), затем устройство (§8, пп. 3, 5, 6).

### T1-5. Тесты (JUnit 5)

- **Новый набор** `V2rayNG/app/src/test/java/com/v2ray/ang/core/DirectSocksInboundTest.kt`:
  1. `testShouldEnableOnlyInVpnMode` — `vpnMode=false` → false; `localProxyEnabled=false` → false;
     `socksPort=10807` → false; `httpPort=10807` → false; штатный набор → true.
  2. `testInboundShape` — `tag=="socks-10807"`, `protocol=="socks"`, `listen=="127.0.0.1"`,
     `port==10807`, `settings.auth=="noauth"`, `accounts==null`, `sniffing.destOverride ==
     ["http","tls","quic"]` и не содержит `"fakedns"`.
  3. `testUdpFollowsPreference` — `udpEnabled=false` → `settings.udp == false`; `true` → `true`.
  4. `testOutboundIsFreedomAsIs` — `protocol=="freedom"`, `tag=="direct-original"`,
     `streamSettings.sockopt.domainStrategy=="AsIs"`, `settings` без адреса/порта.
  5. `testRuleTargetsDirectOriginalByInboundTag` — `inboundTag==["socks-10807"]`,
     `outboundTag=="direct-original"`, `type=="field"`.
  6. `testAddInboundAndOutboundIsIdempotentAndKeepsDefaultOutbound` — двойной вызов не дублирует
     inbound/outbound/правило; `outbounds.first()` остаётся исходным (`proxy`/`out-30001`).
  7. `testPathAPrependsRuleAbovePrivateIp` — минимальный `V2rayConfig` → `configureInbounds` →
     `configureRouting` (**сделать `configureRouting` `internal`** в `CoreConfigManager.kt`, иначе
     из `app/src/test` не вызвать) → в `inbounds` есть `socks-10807`, `outbounds` содержит
     `direct-original`, `routing.rules[0].inboundTag == ["socks-10807"]`, а правило
     `PRIVATE_IP_LIST → direct` идёт ниже.
  8. `testPathBAddsDirectSocksInbound` — `SmartPoolConfigBuilder.buildMultiInboundConfig(null, 2
     ноды, 2)`: `inbounds.size == 3`, `inbounds.last().tag == "socks-10807"`,
     `inbounds.last().settings.auth == "noauth"`, `outbounds` содержит `direct-original`,
     `routing.rules[0].inboundTag == ["socks-10807"]`, `outbounds.first().tag == "out-30001"`,
     а inbound'ы пула по-прежнему с `auth=="password"`.
  9. **Правка существующего** `smartpool/SmartPoolSecurityAuthTest.kt:34-46` — проверять пароль только
     у inbound'ов пула (`filter { it.tag?.startsWith(SmartPoolConstants.TAG_IN_PREFIX) == true }`,
     ожидаемо 2), а для `socks-10807` отдельно утверждать обратное (`noauth`, `accounts == null`).
  10. **Правка существующего** `smartpool/SmartPoolResourceBenchmarkTest.kt`: `:44` `<= count + 1`;
      `:87-91` `inbounds.size == count + 1`, `inbounds.first().port == BASE_POOL_PORT`,
      `inbounds[count - 1].port == BASE_POOL_PORT + count - 1`, `inbounds.last().port == 10807`,
      `rules.count { it.inboundTag?.isNotEmpty() == true } == count + 1`;
      `:97-100` (empty pool) `inbounds.size == 1` и `inbounds.single().tag == "socks-10807"`,
      `outbounds.size == 3`.
- **Почему существующие тесты меняются, а не «чинятся» удалением:** в JVM MMKV не инициализирован →
  `isVpnMode()` == true (`MmkvManager.kt:242-245`, `SettingsManager.kt:111-114`), то есть тесты
  видят ровно VPN-режим; инвариант «внутренние порты пула только с паролем» сохраняется, меняется
  лишь список inbound'ов.
- **Ожидаемые числа (ориентир для приёмки):** было `suites=69 tests=370 failures=0 errors=0
  skipped=1` (отчёт 25) → станет `suites=70`, `tests≈378`, `failures=0`, `errors=0`, `skipped=1`.

### T1-6. Сборка, тесты, линт, чистота (этап 2)

- `cd E:\v2rayNG\V2rayNG; $env:ANDROID_HOME='E:\Android\Sdk'`;
  `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` —
  числа брать из `app\build\test-results\testFdroidDebugUnitTest\*.xml`;
  `.\gradlew.bat :app:assembleFdroidDebug --console=plain` — `BUILD SUCCESSFUL`;
  `.\gradlew.bat :app:lintFdroidDebug --console=plain` — смотреть `lint-results-fdroidDebug.html`
  (фон 296 warnings / 0 errors, новых issue на изменённых файлах быть не должно).
- Греп чистоты по изменённым файлам:
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** совпадений.
- Ядро (`libv2ray.aar`, `.so`) не пересобирается — правки только Kotlin, `make core/tunnel/deploy`
  не нужны.

### T1-7 (необязательно, делает оркестратор, не этап 2)

- Строка про порт 10807 в `docs/HANDOFF.md` / смена статуса T1 в `docs/state/backlog.md`.
- Решение владельца по HTTP: отдельного порта нет (HTTP работает на 10807 автоматически) —
  зафиксировать в ответе владельцу, чтобы он не ждал 10809.

---

## 7. Риски

| ID | Риск | Оценка | Что делать |
|---|---|---|---|
| R1 | Порт 10807 занят под socks/http-порт пользователя: `PREF_DYNAMIC_SOCKS_PORT` даёт случайный порт 10000…65534 (`SettingsManager.kt:74`) или ручной `pref_socks_port=10807`. Ядро Xray упадёт на дублирующемся inbound'е → «StartCore-Manager» ошибка старта | средняя | Гейт `shouldEnable(...)` (`T1-2`) исключает 10807 при совпадении с `getSocksPort()`/`getHttpPort()`; WARN-лог с причиной |
| R2 | JVM-тесты: `isVpnMode()` == true без MMKV → ломаются 3 существующих assert'а по `inbounds.size` | высокая (точно случится) | `T1-5` пп. 9-10 — обновить осознанно, инварианты пароля сохранить |
| R3 | Порядок routing-правил: blacklist вставляется на 0 в `configureRouting`, dns-правило — на 0 в `configureLocalDns` | средняя | Правило 10807 добавляется в **конце** `configureRouting` через `prependRule`; тест 7 проверяет порядок |
| R4 | `needTun()` (hev выключен): путь A получит tun-inbound + socks + 10807 (ок), а в пути B tun-inbound'а нет вообще — SmartPool с выключенным hev в VPN-режиме не работает (существующий пробел) | низкая для T1, средняя вообще | В объём T1 не расширять; зафиксировать как отдельное наблюдение; на этапе 3 hev-режим (дефолт `true`) |
| R5 | `SmartEphemeralPoolRunner` (`SmartEphemeralPoolRunner.kt:53`) и `SmartPoolDryRunValidator` (`:34,66`) тоже вызывают `buildMultiInboundConfig`, значит временное ядро получит и 10807 | низкая | `isCoreActive()` = `CoreServiceManager.isRunning()` (`SmartEphemeralPoolRunner.kt:25,28`), т.е. временный пул поднимается только при **выключенном** основном ядре и живёт коротко; в proxy-режиме (`isVpnMode()==false`) 10807 не появится. На этапе 3 проверить запуск «импорт подписки через временный пул» при VPN off — 10807 не должен остаться занятым |
| R6 | DNS для 10807: `direct-original` с `AsIs` резолвит системным резолвером Android (в процессе приложения, исключённом из VPN), а не DNS-модулем ядра | низкая (это и есть цель) | Зафиксировать в отчёте этапа 2; проверить на устройстве страну по IP через 10807 |
| R7 | Sniffing на 10807 может переписать destination на домен из SNI/TLS (как на tun) | низкая | `routeOnly` берётся из `PREF_ROUTE_ONLY_ENABLED` (дефолт `false`), как у 10808; при желании владельца можно включить `routeOnly=true` для 10807 |
| R8 | UDP на 10807 выключен, если владелец выключил `PREF_SOCKS_ENABLE_UDP` | по замыслу (п.6 владельца) | Наследуется намеренно; WARN-лога нет |
| R9 | 10807 слушает только loopback даже при включённом `PREF_PROXY_SHARING` (10808 в этом случае слушает `0.0.0.0`, `CoreConfigInboundBuilder.kt:24`) | по замыслу (п.1 владельца: «только 127.0.0.1») | Зафиксировать в отчёте этапа 2; если владелец захочет sharing и на 10807 — отдельная задача |
| R10 | `addDisallowedApplication` исключает из VPN **всё приложение** — значит трафик 10807, как и весь трафик ядра, идёт мимо VPN. Если владелец ждал «через VPN, но без лидера» — это не так; его ответ п.3 («freedom-outbound») читается именно как прямой выход | нет (соответствует ответу владельца) | Проверка на устройстве: страна по IP через 10807 == страна устройства |

---

## 8. Чек-лист этапа 3 (устройство `ca8fcf7`)

Подготовка: `make install FLAVOR=fdroid` (debug `com.v2ray.ang.fdroid`), `adb` =
`E:\Android\Sdk\platform-tools\adb.exe`, `make log`, `adb forward tcp:29998 tcp:29998`.
Порт 10807 в `/proc/net/tcp` = hex `2A37` (10808 → `2A38`, 29998 → `752E`).

| № | Проверка | Ожидание |
|---|---|---|
| 1 | **VPN выключен, режим «только прокси»** (`pref_mode != VPN`): `adb shell "grep -c 2A37 /proc/net/tcp /proc/net/tcp6"` и `curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204 -m 8` | 0 совпадений; curl — отказ соединения |
| 2 | **VPN включён (hev on, обычный профиль)**: `grep 2A37 /proc/net/tcp` → 1 строка LISTEN (`0A` state? слушающий сокет = `0A`) на `0100007F:2A37` (`127.0.0.1`); `curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204` → **204** | 204 |
| 3 | **HTTP на том же порту**: `curl -x http://127.0.0.1:10807 https://www.gstatic.com/generate_204` (и `--proxy-header` не нужен) | **204** (подтверждает `proxy/socks/server.go:88-89`) |
| 4 | **«Оригинальный» трафик**: `curl --socks5-hostname 127.0.0.1:10807 https://api.ip.sb/geoip` и то же через `10808` | 10807 — страна/провайдер устройства; 10808 — страна выбранного сервера; IP различаются |
| 5 | **VPN + SmartPool (пул `Overseas Auto`, 150 нод)**: `GET http://127.0.0.1:29998/status` до/после 5 запросов через 10807 и 5 — через 10808 | 10807: `leader`/`standbys`/`latencyMs`/счётчики пула **не меняются**; 10808 — трафик лидера растёт; logcat: `I/SmartPool: SmartPool: direct socks 127.0.0.1:10807 …` и `built multi-inbound config: nodes=150, inbounds=151` |
| 6 | **Паралич существующих портов (VPN+SmartPool)**: 10808 (`curl --socks5-hostname 127.0.0.1:10808 …` → 204), 10809 — отсутствует как и раньше, 29998 `/status` → 200, 29999, `30001…30150` — 150 LISTEN | все как до T1 |
| 7 | **Паралич, путь A (VPN+hev, обычный профиль)**: 10808 → 204; `grep 2A38 /proc/net/tcp` → 1 LISTEN; `grep 2A37` → 1 LISTEN; браузер устройства открывает https | работает |
| 8 | **VPN выключен → 10807 исчез**: `grep -c 2A37 /proc/net/tcp` → 0; curl на 10807 — отказ; 10808 в proxy-режиме работает как раньше (204) | порт пропал сам |
| 9 | **Устойчивость при смене лидера**: 3 запроса через 10807 с интервалом 20 с при работающем пуле (рекрутер/проба меняют лидера) | все 204 |
| 10 | **UDP (SOCKS5 UDP ASSOCIATE)**: штатный `curl` на устройстве UDP через SOCKS не умеет | **НЕ ПРОВЕРЯЕТСЯ на устройстве** этими средствами; подтверждение — JVM-тест `testUdpFollowsPreference` + отсутствие ошибок inbound'а в logcat. Опционально: `adb forward tcp:10807 tcp:10807` + UDP-клиент с ПК, если найдётся |
| 11 | **FD/лимиты**: `adb shell "cat /proc/<pid ядра>/limits"` (`Max open files 32768`, pid искать в `ps -A \| grep daemon`), число открытых fd до/после | прирост на 1-2 fd, лимит не превышен |
| 12 | **hev выключен** (`pref_use_hev_tunnel_v2=false`), обычный профиль: в конфиге tun-inbound + socks + 10807; VPN работает, 10807 → 204 | работает (R4) |
| 13 | **Временный пул** (`SmartEphemeralPoolRunner`) при VPN off: запустить импорт подписки, который идёт через временный пул; после завершения `grep 2A37` | 0 (10807 не остался занятым, R5) |
| 14 | **Линт/тесты** (повторить в приёмке по XML и HTML, не по словам отчёта 27) | `suites=70`, `failures=0`, `errors=0`; линт без новых issue |

---

## 9. Что НЕ должно измениться

- **10808** во всех режимах: порт, тег `socks`, `auth`/`udp`/`sniffing`/`routeOnly`, `listen`
  (`127.0.0.1` или `0.0.0.0` при `PREF_PROXY_SHARING`) — байт-в-байт как до T1.
- **29998, 29999, 30001+1024**: статус-сервер, радар, inbound'ы пула (в т.ч. `auth=password` и
  `accounts = [ang_internal_pool, UUID сессии]`).
- **Порядок и состав существующих routing-правил** (blacklist→block, PRIVATE_IP→direct,
  domestic-dns→direct, dns-module→proxy, inboundTag socks/tun port 53 → dns-out) — меняется только
  тем, что в список добавляется **одно** новое правило на позицию 0.
- **Default-маршрут** (первый outbound): `proxy` в пути A, `out-30001` в пути B.
- `SmartPoolDispatcher`, `SmartPoolBalancer`, `SmartPoolProber`, `SmartPoolRecruiter`,
  `SmartPoolStatusServer`, `SmartPoolManager.onCoreStarting/onCoreStarted/stop` — без правок.
- `CoreVpnService`, `CoreProxyOnlyService`, `VpnBuilderHelper` (`addDisallowedApplication` остаётся
  единственным механизмом), `TProxyService`, `contracts/*` — без правок; `VpnService.protect()`
  не появляется.
- `CoreConfigDnsBuilder`, `CoreConfigDomainResolver`, `applySpeedDisabled`,
  `postProcessForSpeedtest` (очищает inbounds — 10807 там тоже не нужен).
- Запрет clean-core: ни одного `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптера,
  `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `POLICYGROUP`/`policyGroup` рядом с
  `EConfigType.SMART_POOL`, ни `DIAG`.

---

## 10. Состояние для следующего агента

- **Что сделано (этап 1, отчёт 26):** вся разведка по T1 — схема конфига ядра в обоих путях с
  файл:строка, механизм незамыкания трафика ядра в TUN (`VpnBuilderHelper.kt:61`
  `addDisallowedApplication`), факты по HTTP (`socks`-inbound Xray сам умеет HTTP,
  `mixed` = алиас socks), по UDP, по гейту `isVpnMode()`, по занятым портам, по логам. План
  `T1-1…T1-7`, риски `R1…R10`, тесты (`T1-5`), чек-лист этапа 3 (§8). Код **не правился**.
- **Что осталось:** этап 2 — реализовать `T1-1…T1-6` (7 файлов: `AppConfig.kt`, новый
  `core/CoreDirectSocks.kt`, `core/CoreConfigInboundBuilder.kt`, `core/CoreConfigManager.kt`,
  `smartpool/SmartPoolConfigBuilder.kt`, новый `core/DirectSocksInboundTest.kt` (тест),
  `smartpool/SmartPoolSecurityAuthTest.kt`, `smartpool/SmartPoolResourceBenchmarkTest.kt`), прогнать
  тесты/сборку/линт и греп чистоты. Затем этап 3 — чек-лист §8 на `ca8fcf7`.
- **Где остановился:** отчёт дописан; никаких незакрытых правок и незавершённых команд нет.
  Gradle/make не запускались (этап 1 их не требует), устройство не трогалось.
- **Что проверить/решить оркестратору:**
  1. Согласовать объём: 10807 добавляется **и** в путь A, **и** в путь B (иначе в VPN-режиме с
     профилем пула порт пропадёт).
  2. Подтвердить решение по DNS/`direct-original` (`AsIs` → системный резолвер Android) — это
     осознанное отличие от шаблонного `direct` (`UseIP` → DNS-модуль ядра → через `proxy`).
  3. Подтвердить, что HTTP-порта не будет (HTTP на 10807 работает сам) — сообщить владельцу.
  4. Принять, что 3 существующих ассерта по `inbounds.size` в JVM-тестах меняются (`T1-5`
     пп. 9-10), а `CoreConfigManager.configureRouting` становится `internal` для теста 7.
  5. Отдельным наблюдением (вне T1): путь B (SmartPool) не добавляет tun-inbound при выключенном
     hev — с ним SmartPool в VPN-режиме не работает (R4).
