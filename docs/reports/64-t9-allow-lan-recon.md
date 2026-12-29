# Отчёт 64 — T9, этап 1: разведка и план тумблера «Разрешить подключения из LAN» (10808 и 10807)

- Ветка `clean-core`, HEAD `600632ea`, дерево на входе и выходе чистое (`git status --short` — только
  `docs/reports/64-t9-allow-lan-recon.md` и `docs/state/t9.md`; `tmp-agents/trace-64.md` — в игнорируемом `tmp-agents/`).
- Этап 1: **только чтение кода**; `gradle`/`make`/`adb` не запускались, устройство `ca8fcf7` не трогалось (ни одной
  adb-команды), код не правился, коммитов/пушей нет.
- Trace: `tmp-agents/trace-64.md`. State: `docs/state/t9.md`. Отчёт этапа 1 — этот файл.
- Upstream-ref: `refs/remotes/upstream/master` = **`49a17b3d`** («up 2.4.9»); см. `git show upstream/master:<файл>`.
  `master` целиком не мержится и не чекаутится.

## §1. Цель и ограничения

**Слова владельца (дословно):** «Еще нужно из ветки 2dust оригинального репозитория подсмотреть, как там сделано
включение тумблера, мол, разрешить подключения из LAN, этот переключатель тоже надо реализовать. Причём чтобы 10808
и 10807 тоже были доступны вот. Ну типа в нужных ситуациях.»

**Требование T9.** Взять из 2dust идею и реализацию тумблера «Разрешить подключения из LAN» и сделать такой же
переключатель в clean-core; при включённом тумблере порты **10808 и 10807** тоже должны быть доступны из LAN
(не только `127.0.0.1`) в тех режимах, где они используются.

**Ограничения clean-core** (не предлагать и не возвращать): `res/layout/*.xml`, `*Binding`, `BaseActivity`,
адаптеры RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
`POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, подстрока `DIAG` (в т.ч. в логах/комментариях),
`VpnService.protect()`. UI — только Compose. `master` целиком не мержить.

**Секреты:** `docs/sub.md`, `docs/sub-nodes.b64` не читались; URL/токены/UUID/адреса нод в отчёте не печатаются.

**Итог одной строкой (важно для этапа 2):** в clean-core **половина T9 уже есть** — ключ
`AppConfig.PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"`, `AppConfig.LOOPBACK`, строки en+ru (и ещё 8 локалей),
тост при старте службы и **логика `listen` для path A (10808) уже читает этот pref** (`CoreConfigInboundBuilder.kt:26`).
Не хватает: **UI-переключателя** (в Compose его нет), **10807** (`CoreDirectSocks.kt:39` — жёстко `LOOPBACK`),
**10808 в режиме пула** (`SmartPoolDispatcher.kt:44` — жёстко `127.0.0.1`), и обосных тестов.

## §2. Как сделано в 2dust (`upstream/master` = `49a17b3d`)

### 2.1 Ключ и дефолт

- `V2rayNG/app/src/main/java/com/v2ray/ang/AppConfig.kt:61`:
  `const val PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"`.
- Рядом: `const val LOOPBACK = "127.0.0.1"` (`AppConfig.kt`, блок констант), `PREF_ENABLE_LOCAL_PROXY` (`:62`),
  `PREF_SOCKS_PORT` (`:63`), `PREF_SOCKS_USERNAME`/`PREF_SOCKS_PASSWORD`/`PREF_SOCKS_ENABLE_UDP`.
- Дефолт — **выключено**: состояние UI `var proxySharing by rememberMmkvBool(AppConfig.PREF_PROXY_SHARING, false)`
  (`ui/mobile/SettingsActivity.kt:131`). В MMKV ключ не заводится → `decodeSettingsBool(...) != true` → loopback.

### 2.2 Что меняется в конфиге

`core/CoreConfigManager.kt:531-539` (`configureInbounds`):

```kotlin
val inbound1 = v2rayConfig.inbounds[0]
if (inbound1.settings == null) { inbound1.settings = V2rayConfig.InboundBean.InSettingsBean() }

if (MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING) != true) {
    inbound1.listen = AppConfig.LOOPBACK
}
inbound1.port = socksPort
```

- Меняется **только socks-инбаунд `inbounds[0]` (тег `socks`, порт `socksPort`)**. В шаблоне
  `assets/v2ray_config.json` поля `listen` **нет** (проверено `git show upstream/master:V2rayNG/app/src/main/assets/v2ray_config.json`:
  `"inbounds": [{ "tag": "socks", "port": 10808, "protocol": "socks", "settings": {...}, "sniffing": {...} }]`).
  Значит: pref выкл → `listen = "127.0.0.1"`; pref вкл → `listen` остаётся `null` → xray слушает **`0.0.0.0`**
  (все интерфейсы, включая loopback).
- **Только socks**: отдельных http/tun-инбаундов эта ветка кода не открывает (в upstream-шаблоне один инбаунд;
  `if (!enableLocalProxy) v2rayConfig.inbounds.removeIf { it.protocol == "socks" || it.protocol == "http" }` —
  та же строка есть и у нас).
- **Авторизация не ослабляется**: socks-auth задаётся независимо (`CoreConfigManager.kt:541-552`):
  `if (socksUsername != null && socksPassword != null) { auth = "password"; accounts = [...] } else { auth = "noauth" }`.
  Тумблер sharing на неё не влияет — он только меняет `listen`.
- Зависимости от VPN/режима **нет**: `configureInbounds` вызывается в общем пути сборки конфига для всех режимов;
  `vpn`/`useHev` там используются только для `forcedByHev` (локальный прокси принудительно включён при hev-TUN) и tun.
- Применяется при **следующей сборке конфига**, т.е. после (пере)запуска службы — hot-restart в upstream нет.
- Отдельный, не относящийся к clean-core механизм: `PREF_ROOT_LAN_SHARING = "pref_root_lan_sharing"`
  (`AppConfig.kt:81`, `root/RootLanSharing.kt`, `root/RootProxyManager.kt`) — root/тетеринг-шаринг через iptables
  (`CORE_FWD`). Нам не нужен (root-режима в clean-core нет).

### 2.3 UI и строки

- Переключатель — в группе **Core settings** (`ui/mobile/SettingsActivity.kt:381-426`), в одном блоке с
  «Enable local proxy» (`:399-412`), «Allow connections from the LAN» (`:413-419`) и «dynamic socks port» (`:420-426`):
  `SettingsSwitchItem(title = stringResource(R.string.title_pref_proxy_sharing_enabled), summary = ...,
  checked = proxySharing, enabled = effectiveLocalProxy, onCheckedChange = { proxySharing = it })`.
  Т.е. свитч **задизейблен**, когда локальный прокси выключен.
- Строки (`res/values/strings.xml:280-282`):
  - `title_pref_proxy_sharing_enabled` = «Allow connections from the LAN»;
  - `summary_pref_proxy_sharing_enabled` = «Other devices can connect to proxy by your IP address through local proxy.
    Only enable in trusted networks to avoid unauthorized connections»;
  - `toast_warning_pref_proxysharing_short` = «Allow connections from the LAN. Make sure you are in a trusted network».
- В ru (`res/values-ru/strings.xml`): «Разрешать соединения из LAN» / «Другие устройства могут подключаться,
  используя ваш IP-адрес… Используйте только в доверенной сети…».
- **Предупреждение о безопасности**: при старте службы, если pref включён, вместо обычного тоста показывается
  предупреждение — `core/LauncherManager.kt:103-107`:
  `if (MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING)) context.toast(R.string.toast_warning_pref_proxysharing_short)
  else context.toast(R.string.toast_services_start)`.
- Оговорок «только VPN» / «только socks» в UI нет; ограничение — только текстом про доверенную сеть.

## §3. Что есть у нас (clean-core, HEAD `600632ea`)

### 3.1 Ключи, строки, тост — уже есть

| Что | Где |
|---|---|
| `PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"` | `AppConfig.kt:43` |
| `PREF_ENABLE_LOCAL_PROXY`, `PREF_SOCKS_PORT`, `PREF_SOCKS_USERNAME/PASSWORD/UDP` | `AppConfig.kt:44-49` |
| `LOOPBACK = "127.0.0.1"` | `AppConfig.kt:157` |
| Строки `title/summary_pref_proxy_sharing_enabled`, `toast_warning_pref_proxysharing_short` | `res/values/strings.xml:228-230`; `res/values-ru/strings.xml:229-231` (и ещё 8 локалей: ar, bn, bqi-rIR, fa, vi, zh-rCN, zh-rTW) |
| Тост при старте службы, если pref включён | `core/LauncherManager.kt:101-105` |
| **Path A (10808):** `if (MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING) != true) inbound1.listen = AppConfig.LOOPBACK` | `core/CoreConfigInboundBuilder.kt:26` |

`inbound1` — это `v2rayConfig.inbounds[0]` из `assets/v2ray_config.json` (тег `socks`, порт 10808, поля `listen` в
шаблоне **нет** — проверено, см. `§3.2`). Поэтому поведение path A **уже совпадает с 2dust**: pref выкл →
`"127.0.0.1"`; pref вкл → `listen == null` → xray слушает `0.0.0.0` на 10808.
При `!Utils.isXray()` http-инбаунд (порт `getHttpPort()` = 10809) **клонируется из inbound1 после установки `listen`**
(`CoreConfigInboundBuilder.kt:52-60`), т.е. наследует то же значение автоматически. `removeIf { socks || http }` при
`!enableLocalProxy` — `CoreConfigInboundBuilder.kt:61-63` (сохранено). `needTun() = isVpnMode() && !isUsingHevTun()`
(`CoreConfigInboundBuilder.kt:14`) — не трогаем. `forcedByHev = vpn && useHev` (`:19`) — не трогаем.

**Чего нет:** UI-переключателя (`grep PREF_PROXY_SHARING` по `ui/**` — 0 совпадений; в `SettingsCoreAdvancedGroups.kt`
и `SettingsUiGroups.kt` свитча нет), открытия **10807** и **10808 в режиме пула**.

### 3.2 Кто слушает 10808 в каждом режиме

| Режим | Кто держит 10808 | Где | Текущий bind |
|---|---|---|---|
| VPN + обычный профиль | xray socks-инбаунд (`inbounds[0]`, tag `socks`) | `assets/v2ray_config.json` (нет `listen`) + `CoreConfigInboundBuilder.kt:26` | `127.0.0.1` при pref выкл; `0.0.0.0` при pref вкл (**уже работает**) |
| VPN + hev-TUN | тот же socks-инбаунд (`needTun() == false` → шаблон `v2ray_config.json`, не `with_tun`); hev ходит на `127.0.0.1:getSocksPort()` (`service/TProxyService.kt:80-83`) | `CoreConfigInboundBuilder.kt:26` | то же; loopback остаётся обслуженным и при `0.0.0.0` |
| VPN + пул (`SMART_POOL`) | **`SmartPoolDispatcher`** (Kotlin), не xray | `smartpool/SmartPoolDispatcher.kt:44` | **жёстко `127.0.0.1`**; `listenPort = SmartPoolConstants.DISPATCHER_PORT` = 10808 (`SmartPoolConstants.kt:6`) |
| proxy-only + обычный профиль | xray socks-инбаунд (`inbounds[0]`, шаблон `v2ray_config.json`) | `CoreConfigInboundBuilder.kt:26` (тот же `buildUnifiedConfig`, `CoreConfigManager.kt:50-56`) | `127.0.0.1` при pref выкл; `0.0.0.0` при pref вкл (**уже работает**) |
| proxy-only + пул | **`SmartPoolDispatcher`** | `SmartPoolDispatcher.kt:44` | **жёстко `127.0.0.1`** |

`SmartPoolDispatcher` стартует в обоих режимах: `SmartPoolManager.kt:258-263` (`SmartPoolDispatcher(bal)` →
`disp.start()`, лог `SmartPool: dispatcher listening on 127.0.0.1:10808`, `:262`), вызывается из
`startSession(enableDispatcher = true)` ← `onCoreStarting()`/`onCoreStarted()` ← `core/CoreServiceManager.kt:92,102`
(для обеих служб — `CoreVpnService` и `CoreProxyOnlyService`).
В пуле **xray-инбаунда на 10808 нет**: `SmartPoolConfigBuilder.kt:75-82` берёт `inbounds.firstOrNull()` шаблона
(`socks`, 10808) как **шаблон для in-3000X**, затем `inbounds.clear()`.

### 3.3 10807 (`CoreDirectSocks`)

- `core/CoreDirectSocks.kt:16` `const val PORT = 10807`; `:39` `listen = AppConfig.LOOPBACK` — **жёстко**.
- `shouldEnable(vpnMode, localProxyEnabled, socksPort, httpPort, candidatePort = PORT)` (`:35-42`):
  `vpnMode && localProxyEnabled && socksPort != 10807 && httpPort != 10807` — 10807 поднимается **только в VPN-режиме**
  (контракт T1, отчёт 27/28/46).
- Используется в двух путях одним и тем же `buildInbound`: path A — `CoreConfigInboundBuilder.kt:65-72`, path B —
  `SmartPoolConfigBuilder.kt:185-205` (`addDirectSocksExit`).
- Правило `inboundTag=[socks-10807] → direct-original` ставится на **индекс 0** (`prependRule`, `:110-120`).
- Лог при добавлении: `:91-96` `"SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=…, sniff=…)"`.

### 3.4 Остальные порты (не открывать)

- **29998** (`STATUS_PORT`): `smartpool/SmartPoolStatusServer.kt:55` `ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))`
  — loopback-only, без аутентификации, отдаёт `/status`, `/sweep`, `/log`, `/stream` → **оставить loopback**.
- **30001+** (`BASE_POOL_PORT`): in-3000X, `SmartPoolConfigBuilder.kt:131` `inBean.listen = AppConfig.LOOPBACK`,
  `inBean.port = 30001+i` (`:132`), auth=password с внутренними кредами пула (`:134-142`) → **оставить loopback**
  (это внутренний транспорт пула, наружу не выставляем — иначе обход лидера/балансировщика и лишняя поверхность атаки).
- **29999** (`RADAR_PORT`): `smartpool/SmartRadarCapture.kt:49` `ServerSocket(port)` — **без адреса**, т.е. уже
  слушает все интерфейсы; это pre-existing поведение on-demand «радара» мимикрии (`SmartPoolManager.kt:355-369`),
  к T9 отношения не имеет; **не трогаем**, зафиксировано в §7 (R3).
- **10809**: http-инбаунд — только для v2ray core (`SettingsManager.getHttpPort() = socksPort + if (Utils.isXray()) 0 else 1`);
  в Xray-сборке отсутствует (в отчёте 66 проверяется отдельно: `10809` нет).
- Порты: `SettingsManager.getSocksPort()` (`PREF_SOCKS_PORT`/динамический `runtimeSocksPort`), `getHttpPort()`,
  `isVpnMode()` (`mode == null || mode == VPN`), `isUsingHevTun()` (`PREF_USE_HEV_TUNNEL`, дефолт `true`) — `handler/SettingsManager.kt`.

### 3.5 Compose-настройки: как устроено и куда встраивать

- Группы и порядок (`ui/settings/SettingsActivity.kt:123-134`): `UiSettingsGroup` → `VpnSettingsGroup` →
  `CoreSettingsGroup` → `AdvancedSettingsGroup` → `GistSettingsGroup` → `ModeSettingsGroup`.
- `CoreSettingsGroup` (`ui/settings/SettingsCoreAdvancedGroups.kt:18-37`): `CollapsiblePreferenceGroupHeader(title_core_settings)`,
  затем свитчи/поля; уже есть `SettingsSwitchItem(…)` (сниффинг, DNS parallel/stale/validate) и
  `SettingsEditItem(title_pref_socks_port, socksPort, keyboardNumber = true)`. **Лучшее место для тумблера T9** —
  здесь же, по аналогии с 2dust (там sharing стоит в Core settings рядом с local proxy / socks port).
- `VpnSettingsGroup` (`SettingsUiGroups.kt:184-203`) — VPN-специфичные: ipv6, prefer ipv6, local DNS, fake DNS,
  vpn DNS/MTU, hev-TUN; примеры `enabled = isVpn` / `enabled = isVpn && localDns`.
- Компонент: `ui/compose/SettingsItem.kt:236-268` `SettingsSwitchItem(title, summary?, checked, onCheckedChange, modifier, enabled = true, icon = null)`.
- Состояние: `MmkvManager.rememberMmkvBool(key, default)` (`handler/MmkvSettingsStorage.kt:39-48`): `mutableStateOf(decodeBool(key, default))`
  + `snapshotFlow … collectLatest { encode(key, it); SettingsChangeManager.notifySettingChanged(key) }`.
- Применение: `notifySettingChanged(key)` (`handler/SettingsChangeManager.kt:30-35`) для всех не-UI ключей ставит
  `makeRestartService()` (`uiOnlyKeys` — `:16-24`), а `MainActivity.kt:80-87` по возврату из настроек делает
  `if (restartService) LauncherManager.restartService(this)` → **переключение тумблера само перезапустит службу**
  (если служба запущена) и пересоберёт конфиг. Новый код для применения не нужен; ключ не добавлять в `uiOnlyKeys`.
- Строки: `res/values/strings.xml` + `res/values-ru/strings.xml` **уже содержат** нужные три строки (§3.1) —
  добавлять нечего.

## §4. Решение: что и когда слушает `0.0.0.0`

**Ключ:** используем **существующий** `AppConfig.PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"` (как в 2dust,
`AppConfig.kt:43`) — новый `PREF_ALLOW_LAN` **не заводим** (иначе два ключа на одну функцию, и уже написанный
код/строки/тост разъедутся). **Дефолт — выключено** (`decodeSettingsBool(...) != true` → loopback).

**Правило в одном месте.** Добавить маленький helper (в `core/CoreConfigInboundBuilder` или в `AppConfig`/`SettingsManager`),
возвращающий `listen` для LAN-доступных инбаундов:
```kotlin
// pref выкл → "127.0.0.1" (AppConfig.LOOPBACK); pref вкл → "0.0.0.0" (AppConfig.ALL_INTERFACES = "0.0.0.0")
fun lanListenHost(): String
```
(имя — на усмотрение этапа 2; важно: **одна** точка чтения pref для 10807 и диспетчера, без дублей).

**Что открывается при pref = вкл:**

| Порт | Кто слушает | Поведение | Режимы («нужные ситуации») |
|---|---|---|---|
| **10808** | xray socks-инбаунд (`inbounds[0]`) | `listen = null` → `0.0.0.0` (уже так: `CoreConfigInboundBuilder.kt:26` снимает loopback при pref вкл) | VPN + обычный профиль; proxy-only + обычный профиль; hev-TUN (тот же socks) — **без изменений кода** |
| **10808** | `SmartPoolDispatcher` (Kotlin) | `bind(InetSocketAddress(InetAddress.getByName(listenHost), listenPort))` — **параметризовать host** | VPN + пул; proxy-only + пул |
| **10807** | xray socks-инбаунд `socks-10807` (`CoreDirectSocks`) | `listen = lanListenHost()` — **параметризовать** | только **VPN** (в proxy-only 10807 не поднимается по контракту T1 — `shouldEnable` требует `vpnMode`; «не в нужной ситуации» → его там нет) |
| 10809 (http) | xray http-инбаунд (только v2ray core) | клон `inbound1` → наследует `listen` автоматически | те же, что 10808 (path A) |
| 30001+ | in-3000X пула | **остаётся `127.0.0.1`** (`SmartPoolConfigBuilder.kt:131` не менять) | никогда |
| 29998 | `SmartPoolStatusServer` | **остаётся `127.0.0.1`** (`SmartPoolStatusServer.kt:55` не менять) — без аутентификации, отдаёт `/log` | никогда |
| 29999 | `SmartRadarCapture` | не трогаем (pre-existing `ServerSocket(port)` = все интерфейсы, on-demand «радар») | вне T9 |

**Почему так («в нужных ситуациях»):**
- 10808 — публичный локальный прокси-порт (socks; +http 10809 на v2ray core) — его и открываем, в обоих режимах
  (VPN и proxy-only), и в обоих вариантах профиля (обычный → xray, пул → диспетчер). Без диспетчера тумблер
  «не работал бы» в основном для владельца сценарии (у него активен пул `Overseas Auto`).
- 10807 — «выход в обход туннеля» (`direct-original`, `AsIs`), существует **только в VPN** (T1); в proxy-only его
  нет, поэтому «в нужной ситуации» = включённый VPN. Открывать его в LAN имеет смысл ровно с тем же тумблером —
  если владелец разрешил LAN-доступ к локальному прокси, 10807 тоже должен быть доступен с ноута (там
  `noauth`! см. риск R1).
- 30001+ и 29998 — внутренние/диагностические, без нужды наружу: 30001+ обходит балансировщик/лидера и уже
  защищён только паролем пула; 29998 не имеет аутентификации и отдаёт лог. Оставляем loopback.
- hev-TUN не ломается: он ходит на `127.0.0.1:getSocksPort()` (`TProxyService.kt:80-83`); при `listen = 0.0.0.0`
  loopback-сокет тоже обслуживается.

**Авторизация:** ничего не ослабляем и не усиливаем. Path A socks: `auth = password` при заданных
`PREF_SOCKS_USERNAME/PASSWORD`, иначе `noauth` (`CoreConfigInboundBuilder.kt:31-37`). 10807 — всегда `noauth`
(`CoreDirectSocks.kt:43`, контракт T1). Диспетчер — свой SOCKS-хендшейк (как в T4/T5), его не меняем.
В summary строки уже есть предупреждение про доверенную сеть; тост при старте службы уже показывается
(`LauncherManager.kt:101-105`). Дополнительно этап 2 пишет **INFO-лог** при включении (см. T9-5).

**UI:** `SettingsSwitchItem` в `CoreSettingsGroup` (`SettingsCoreAdvancedGroups.kt`), сразу после
`SettingsEditItem(title_pref_socks_port)` (или перед ним), `enabled = localProxyEnabled` — где `localProxyEnabled` =
`(isVpn && useHev) || decodeSettingsBool(PREF_ENABLE_LOCAL_PROXY, true)` (та же формула, что в
`CoreConfigInboundBuilder.kt:19-20`; в UI `isVpn`/`useHev` уже так читаются в `VpnSettingsGroup`). Состояние —
`rememberMmkvBool(AppConfig.PREF_PROXY_SHARING, false)`. Заголовок/описание — уже существующие
`R.string.title_pref_proxy_sharing_enabled` / `R.string.summary_pref_proxy_sharing_enabled` (en+ru+8 локалей).
Ключ НЕ в `uiOnlyKeys` → переключение само перезапустит службу (`MainActivity.kt:80-87`).

**Порядок применения:** сразу после переключения — рестарт службы через существующий механизм
(`SettingsChangeManager.makeRestartService()` → `consumeRestartService()` в `MainActivity`). Если этап 2 решит
не рестартовать при переключении (открытый вопрос Q-3), то тумблер применится при следующем ручном старте службы —
в любом случае конфиг пересобирается при старте, hot-rebind диспетчера не делаем.

## §5. План этапа 2 (пункты T9-1 … T9-n)

| № | Файл(ы) | Что делать | Ожидаемое поведение |
|---|---|---|---|
| **T9-1** | `core/CoreConfigInboundBuilder.kt` (или `AppConfig.kt`) | Добавить `AppConfig.ALL_INTERFACES = "0.0.0.0"` и единый helper `lanListenHost(): String` = `if (MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING) == true) AppConfig.ALL_INTERFACES else AppConfig.LOOPBACK`; `configureInbounds` переписать на helper (поведение то же: `inbound1.listen = lanListenHost()` безусловно — при вкл это `"0.0.0.0"`, при выкл `"127.0.0.1"`; сейчас при вкл `listen == null`; **проверить**, что `0.0.0.0` в JSON xray эквивалентен отсутствию `listen`, и не сломать клон http-инбаунда) | pref выкл → `listen == "127.0.0.1"` (как сейчас); pref вкл → `"0.0.0.0"`; http-клон наследует |
| **T9-2** | `core/CoreDirectSocks.kt` | `buildInbound(udpEnabled, sniffEnabled, routeOnly, listenHost: String = AppConfig.LOOPBACK)`; лог `:94` печатать фактический `$listenHost:10807`; `addInboundAndOutbound(..., listenHost: String = AppConfig.LOOPBACK)` прокидывает в `buildInbound` | 10807 слушает `127.0.0.1` (выкл) / `0.0.0.0` (вкл); правило на индексе 0, outbound `direct-original`, порты не меняются |
| **T9-3** | `core/CoreConfigInboundBuilder.kt:65-72`, `smartpool/SmartPoolConfigBuilder.kt:185-205` | Оба вызова `CoreDirectSocks.addInboundAndOutbound(...)` передают `listenHost = CoreConfigInboundBuilder.lanListenHost()` (или helper из T9-1) | Path A и path B дают одинаковый `listen` для 10807 (один контракт, без дрейфа) |
| **T9-4** | `smartpool/SmartPoolDispatcher.kt`, `smartpool/SmartPoolManager.kt:258-263` | `SmartPoolDispatcher(balancer, listenPort = …, listenHost: String = AppConfig.LOOPBACK)`; `bind(InetSocketAddress(InetAddress.getByName(listenHost), listenPort), 256)`; лог `listening on $listenHost:$listenPort` (сейчас `:46` жёстко `127.0.0.1`); `SmartPoolManager` создаёт `SmartPoolDispatcher(bal, listenHost = <lanListenHost()>)` и правит лог `:262` | Диспетчер 10808 слушает `127.0.0.1` (выкл) / `0.0.0.0` (вкл) в VPN+пул и proxy-only+пул; `listenHost` по умолчанию `127.0.0.1` — существующие тесты (`SmartPoolDispatcherStabilityTest:37` c `listenPort = 30108`) не ломаются |
| **T9-5** | `core/CoreConfigInboundBuilder.kt` (или `smartpool/SmartPoolConfigBuilder.kt`) | **INFO-лог** при сборке: `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808/10807)")` и/или `SmartPool: direct socks 0.0.0.0:10807 …`; **не** логировать при выкл (не спамить) | В `GET /log`/кольце видно, что включён LAN-режим; тег `SmartPool` (INFO уже пишется в кольцо T8) |
| **T9-6** | `ui/settings/SettingsCoreAdvancedGroups.kt` | В `CoreSettingsGroup`: `var proxySharing by rememberMmkvBool(AppConfig.PREF_PROXY_SHARING, false)`; `var localProxyEnabled by rememberMmkvBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)` (+ `isVpn`/`useHev` как в `VpnSettingsGroup`, чтобы повторить `forcedByHev`); `SettingsSwitchItem(stringResource(R.string.title_pref_proxy_sharing_enabled), stringResource(R.string.summary_pref_proxy_sharing_enabled), checked = proxySharing, enabled = localProxyEnabled, onCheckedChange = { proxySharing = it })` | Переключатель в «Настройки → Ядро (title_core_settings)», рядом с портом локального прокси; строки en+ru уже есть; выключенный локальный прокси дизейблит тумблер (как в 2dust) |
| **T9-7** | `app/src/test/java/com/v2ray/ang/core/DirectSocksInboundTest.kt:65` и новые тесты (см. §8) | Существующий тест `assertEquals("127.0.0.1", inbound.listen)` — оставить (дефолт параметра), добавить `listenHost = "0.0.0.0"` кейс; новые наборы из §8 | 115 наборов / 667 тестов + новые; 0 failures/errors; lint 0 errors (≤ 289 warnings) |
| **T9-8** | Проверки-ограничители | **Не менять**: `SmartPoolStatusServer.kt:55` (29998 loopback), `SmartPoolConfigBuilder.kt:131-132` (in-3000X loopback), `SmartRadarCapture.kt:49`; **не менять** порядок правил и порты; `AppConfig.PREF_PROXY_SHARING` — не добавлять в `uiOnlyKeys`; clean-core запреты §1 (в т.ч. не писать `DIAG`, не возвращать `layout/*.xml`) | Инварианты §6 выполнены |

## §6. Инварианты — что не должно измениться

1. **HTTP-эндпоинты 29998**: форматы `/status`, `/sweep`, `/log`, `/stream` (JSON-ключи и статусы 200/404) — бит-в-бит;
   порт и bind (`127.0.0.1`) не меняются.
2. **`SubUpdate`** (`SubUpdateSharedState`, каскад/цикл): не меняется; обновление подписки ходит в порты нод/ядра,
   а не в 10808; `subUpdate`-группы и `SmartPoolSubAutoUpdater` не трогаем.
3. **`probe`-ключи T5**, `aliveRatio`, 409 конфликты, `/sweep` — без изменений.
4. **Число правил в пуле**: `rules = cand + 3` при `packs = 0` в VPN (cand правил `in-3000X` + блоклист + `PRIVATE_IP_LIST`
   + `socks-10807`, см. отчёт 63 §4: `rules = 161 = 158 + 3`), и `cand + 1` в proxy-only (10807 там нет); с паками —
   `+ added` паков (T3). Порядок правил: `socks-10807` (индекс 0) → блоклист → `in-3000X → out-3000X` → паки T3 →
   `PRIVATE_IP_LIST`.
5. **Порты**: `10807`, `10808`, `29998`, `30001+` — значения и владельцы прежние; `10809` (http) только на v2ray core.
6. **`SmartPoolDispatcher`/`SmartPoolManager`/`SmartPoolProber`/`SmartPoolBalancer`/`SmartPoolRecruiter`** — логика,
   протокол, `activeConnections`, `SO_TIMEOUT=10000`, `isHttpConnect` не меняются; меняется только host bind.
7. **T1/T3/T4/T6/T7/T8/T10** — контракты: 10807 только VPN и `noauth`; паки T3; лидер/рекрутёр T4; снимок сессии T6;
   блоклист только VPN T7; кольцо логов и `/log` T8; UI-обвязка и запрет слепых тапов T10.
8. **`CoreConfigInboundBuilder`**: `PREF_ENABLE_LOCAL_PROXY` (дефолт `true`), `needTun()`, `forcedByHev`,
   `removeIf { socks || http }` при `!enableLocalProxy`, авторизация socks (`password`/`noauth`), sniffing/fakedns,
   клон http-инбаунда при `!Utils.isXray()`.
9. **`SmartEphemeralPoolRunner`** (проверка занятости портов 10807/10808/30001 — `D1`, отчёт 53) и
   **`SmartPoolDryRunValidator`** не меняются.
10. **`SmartPoolStatusServer`/`SmartRadarCapture` bind** — не трогаем; `PREF_SOCKS_PORT`/динамический порт и
    `getHttpPort()` — не трогаем.
11. **Локали/строки**: существующие `title/summary_pref_proxy_sharing_enabled` и `toast_warning_pref_proxysharing_short`
    не переписывать (можно только не менять вовсе); новых строк не требуется.

## §7. Риски

- **R1. Открыть наружу без пароля.** При `PREF_SOCKS_USERNAME/PASSWORD` не заданных (дефолт) socks-10808 и
  `socks-10807` работают с `noauth`: любой в LAN может ходить через прокси и (через 10807) выходить **напрямую**
  в обход туннеля. Митигация: дефолт **выкл**, summary-предупреждение про доверенную сеть, тост при старте
  (`LauncherManager.kt:101-105`), INFO-лог при включении (T9-5), свитч дизейблится без локального прокси.
  Это ровно поведение 2dust; не ослаблять и не «улучшать» самовольно.
- **R2. Забыть одно из мест.** 10808 живёт в двух разных реализациях (xray-инбаунд в path A и `SmartPoolDispatcher`
  в path B), 10807 — в двух вызовах (path A/B). Митигация: один helper `lanListenHost()` (T9-1), оба вызова
  `addInboundAndOutbound` через него (T9-3), тесты на каждое место (§8), чек-лист §9 проверяет оба варианта профиля.
- **R3. 29998/30001+/29999.** Легко «за компанию» открыть 30001+ или 29998 — нельзя (R2-контракт §4). Отдельно:
  `SmartRadarCapture` (29999) уже слушает все интерфейсы через `ServerSocket(port)` — pre-existing, **вне T9**;
  фиксируем в §10 как открытый вопрос (Q-6), не трогаем в этапе 2.
- **R4. Сломать hev-TUN.** hev ходит на `127.0.0.1:getSocksPort()` (`TProxyService.kt:80-83`); при
  `listen = "0.0.0.0"` 127.0.0.1 обслуживается; при `listen = null` тоже. Проверить в этапе 3, что VPN+hev-TUN
  стартует и трафик идёт (и с выкл, и с вкл тумблером — на `192.168.1.10` VPN+hev не обязателен в §9, но регресс
  «VPN с hev-TUN поднялся» — проверить).
- **R5. Сломать proxy-only.** В proxy-only 10807 нет (`shouldEnable` → false); при вкл тумблере должен открыться
  только 10808 (xray или диспетчер). Тест/DirectSocks-тест на `shouldEnable(vpnMode=false)` уже есть — не менять.
- **R6. Дефолт «поедет».** Если новый helper вернёт `0.0.0.0` при отсутствии ключа (например, перепутать
  `decodeSettingsBool(PREF_PROXY_SHARING, true)`), LAN откроется у всех по умолчанию — **критично**. Тест
  «без ключа → `127.0.0.1`» обязателен (§8).
- **R7. `SubUpdateSharedState` / SubUpdate-цикл.** Каскад обновления подписки смотрит `socksPort` (10808) и порты
  нод (`SubUpdateSharedState.kt:281,306` — `127.0.0.1`), смена bind на 0.0.0.0 их не задевает; но не менять эти
  места и не путать «порт 10808 = диспетчер» (`CoreDelayTester.kt:88` тоже ходит на `127.0.0.1:10808` — работает).
- **R8. Тесты, ожидающие `127.0.0.1`.** `DirectSocksInboundTest.kt:65` (`buildInbound` → `"127.0.0.1"`) —
  оставить дефолт параметра `listenHost = AppConfig.LOOPBACK`, чтобы тест прошёл без правки; другие тесты
  (`SmartPoolConfigBuilderBlacklistTest`, `RoutingPackTest`) проверяют счётчики правил/инбаундов — не трогать.
  `SmartPoolDispatcherStabilityTest.kt:37` конструирует диспетчер с `listenPort = 30108` — дефолт `listenHost` обязан
  остаться `127.0.0.1` (иначе тест может «поймать» внешний интерфейс/брандмауэр).
- **R9. Тест-окружение без LAN.** JVM-тесты не должны биндить `0.0.0.0`/реальные сокеты: проверять строку `listen`
  в JSON/бине и решение helper'а, а не сеть. На устройстве в этапе 3 брать порт `curl`'ом с ноута и смотреть
  `/proc/net/tcp`.
- **R10. Локализация/строки.** Строки уже есть в 10 локалях — новых не добавлять; если этап 2 захочет уточнить
  summary (например, упомянуть 10807) — только en+ru точечно, остальные оставить (как в отчёте 36 §«Переводы не
  берём»). Не ломать `translatable`-флаги.
- **R11. Рестарт службы при переключении.** `notifySettingChanged(PREF_PROXY_SHARING)` → `makeRestartService()`
  (`SettingsChangeManager.kt:16-24,30-35`) → по возврату в `MainActivity` (`:80-87`) служба перезапускается.
  Не добавлять ключ в `uiOnlyKeys`; учесть, что при переключении пул перезапускается (сессия/лидер/снимок T6) —
  в §9 это отражено. Если рестарт в этапе 3 помешает (например, пул пуст), это повод для Q-3, не для обхода.

## §8. План проверки (JVM)

База на старте (из `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`, отчёт 62:107,161,231):
**115 наборов / 667 тестов / 0 failures / 0 errors / 1 skipped**; линт `lint-results-fdroidDebug.txt` —
**0 errors / 289 warnings** (отчёты 43/49/62); APK — `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` (в задании этапа —
mtime **00:56:17**). Этап 2 пересчитывает базу тем же способом (python-скрипт по XML) и приводит дельту.

Команды этапа 2 (из `E:\v2rayNG\V2rayNG`, `ANDROID_HOME=E:\Android\Sdk`):
`.\gradlew.bat :app:testFdroidDebugUnitTest --console=plain` и `.\gradlew.bat :app:lintFdroidDebug :app:assembleFdroidDebug --console=plain`.

| Набор (новый/правка) | Что проверяет (без реальных сокетов и без LAN) |
|---|---|
| `core/CoreConfigAllowLanTest.kt` (**новый**) | `lanListenHost()`: ключа нет → `"127.0.0.1"`; `PREF_PROXY_SHARING=false` → `"127.0.0.1"`; `=true` → `"0.0.0.0"`. `CoreConfigInboundBuilder.configureInbounds`: path A socks `inbounds[0].listen == "127.0.0.1"` при выкл и `"0.0.0.0"` при вкл; http-клон (если `!Utils.isXray()` — в JVM-тесте проверить аккуратно или только socks) наследует тот же `listen`; при `PREF_ENABLE_LOCAL_PROXY=false` инбаунды socks/http удалены как раньше; `needTun()`/`forcedByHev` не изменились. Использовать `MmkvSettingsStorage`-стаб, как в существующих тестах T6/T8 (см. `SmartPoolConfigBuilderBlacklistTest` / тесты, подменяющие декодер настроек — проверить, какой стаб есть в репо, и не вводить новый) |
| `core/DirectSocksInboundTest.kt` (**правка**) | дефолт `buildInbound(...)` → `listen == "127.0.0.1"` (существующий ассерт `:65` остаётся); новый кейс `buildInbound(..., listenHost = "0.0.0.0")` → `listen == "0.0.0.0"`; `addInboundAndOutbound(..., listenHost = "0.0.0.0")` кладёт инбаунд с `0.0.0.0`, порт `10807`, правило всё ещё на индексе 0 (`prependRule`), `direct-original` на месте |
| `core/CoreConfigAllowLanRoutingTest.kt` (**новый** или в составе `CoreConfigAllowLanTest`) | Path A при вкл тумблере: `socks-10807` имеет `listen == "0.0.0.0"`, правило `socks-10807 → direct-original` остаётся первым, `PRIVATE_IP_LIST` — ниже; при выкл — `"127.0.0.1"`; число правил не изменилось |
| `smartpool/SmartPoolConfigBuilderAllowLanTest.kt` (**новый**) | Path B (`buildMultiInboundConfig`): in-3000X **всегда** `listen == "127.0.0.1"` (и при вкл тумблере!), `socks-10807` — `"0.0.0.0"` при вкл / `"127.0.0.1"` при выкл; `rules` = `cand + 3` (VPN) / `cand + 1` (proxy-only) не меняется; паки и порядок правил не меняются |
| `smartpool/SmartPoolDispatcherBindTest.kt` (**новый**) | конструктор `SmartPoolDispatcher(balancer, listenPort = 30108, listenHost = "0.0.0.0")` принимает host и **не биндит реальный 0.0.0.0**: проверить через инъектируемую «строку bind» (например, вынести `internal fun bindAddress(host: String, port: Int) = InetSocketAddress(InetAddress.getByName(host), port)` и проверять `bindAddress("0.0.0.0", 10808).address.isAnyLocalAddress == true`, `bindAddress("127.0.0.1", 10808).address.isLoopbackAddress == true`), либо тест на дефолт `listenHost == "127.0.0.1"` (без `start()`); существующий тест `SmartPoolDispatcherStabilityTest` не ломать |
| `handler/AllowLanPrefDefaultTest.kt` (**новый**, опц.) | `MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING)` при отсутствии ключа → `false` (дефолт «выкл»); ключ `PREF_PROXY_SHARING` не входит в `SettingsChangeManager.uiOnlyKeys` (рестарт службы при переключении) |
| Строки/линт | `res/values/strings.xml:228-230` и `res/values-ru/strings.xml:229-231` — не менять; наличие `R.string.title_pref_proxy_sharing_enabled`/`summary_…`/`toast_warning_pref_proxysharing_short` не обязательно покрывать тестом (Android R в JVM недоступен), но проверить `grep`'ом, что они на месте и свитч ссылается именно на них |

Ожидание этапа 2: базовые 115/667 не сломаны, наборов/тестов становится больше (ровно на новые), 0 failures / 0 errors /
1 skipped; линт 0 errors (≤ 289 warnings); APK собирается. Никаких изменений `res/layout`, `*Binding`, `BaseActivity`,
`DIAG`, `VpnService.protect()` (проверить `grep`'ом, как в отчётах 49/62).

## §9. Чек-лист этапа 3 (отчёт 66, устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

**Правило T10 (обязательно, `docs/WORKFLOW.md` §3 п.14):** все тапы/свайпы/клики/ввод на устройстве — **только**
через `v2rayng_ui__*` (`app_status` → `ui_dump` → `tap`/`swipe`, свежий дамп перед каждым тапом; сырой
`adb shell input`/`am start` стороннего пакета — запрещены); в отчёт писать `foreground`/`safe_to_tap` из
`v2rayng_ui__app_status`. Устройство `ca8fcf7` = `192.168.1.10` (Android 11, debug `com.v2ray.ang.fdroid`), ноут
`192.168.1.12` (та же Wi-Fi; брандмауэр Windows на ноуте входящие с телефона не блокирует, исходящие с ноута — не мешает).

1. **Подготовка.** Установить APK этапа 2 (`adb -s ca8fcf7 install -r …`, `dumpsys package … lastUpdateTime`), сверить
   HEAD и `git status --short`. Поднять приложение через `v2rayng_ui__app_status` → `focus_app` (или из UI), профиль
   `Overseas Auto` (пул), режим VPN; служба запущена, `/status` → 200, лидер жив. `adb forward` **не** использовать для
   проверки LAN (для `/status` на 29998 — да, `adb -s ca8fcf7 forward tcp:29998 tcp:29998`, в конце `--remove-all`).
2. **Тумблер выкл (дефолт).** В UI «Настройки → Ядро» (`title_core_settings`) найти свитч
   `title_pref_proxy_sharing_enabled` (ru: «Разрешать соединения из LAN») через `ui_dump` (при необходимости `swipe`).
   Убедиться, что он **выключен** (после установки этапа 2 — дефолт `false`).
3. **С ноута (`192.168.1.12`), тумблер выкл:** `curl.exe --socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204`
   → **connection refused / unreachable** (не 204, не 407); то же для `10807`. Контроль изнутри устройства:
   `adb shell curl … 127.0.0.1:10808` (или через обвязку/существующий способ T1) → **204** (локально всё работает).
4. **`/proc/net/tcp` на устройстве (выкл):** порты `10808` (`0x2A38`) и `10807` (`0x2A37`) слушают на
   `0100007F` (`127.0.0.1:10808` / `127.0.0.1:10807`); `29998` (`0x752E`) и `30001+` (`0x7531`…) — тоже `0100007F`.
   Записать строки в отчёт (hex-адреса и порты).
5. **Включить тумблер через обвязку** (`tap` по `text`/`desc` свитча из свежего дампа; при дизейбле — проверить
   `enabled`: если «Использовать локальный прокси» выкл, тумблер недоступен — включить локальный прокси или учесть в
   отчёте). После переключения служба перезапускается автоматически (`SettingsChangeManager` → `MainActivity`), либо
   (если этап 2 выбрал иной вариант — Q-3) перезапустить службу из UI и дождаться `/status` 200 и лидера.
6. **С ноута (вкл, пул+VPN):**
   - `curl.exe --socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204` → **204**;
   - `curl.exe --socks5-hostname 192.168.1.10:10807 https://www.gstatic.com/generate_204` → **204**;
   - `curl.exe -x http://192.168.1.10:10807 https://www.gstatic.com/generate_204` — проверить, принимает ли 10807 HTTP
     (socks-инбаунд xray обычно принимает и HTTP CONNECT — как в T1; зафиксировать факт, не требование);
   - изнутри устройства `127.0.0.1:10808` и `127.0.0.1:10807` → **204** как раньше (loopback не сломан).
7. **`/proc/net/tcp` (вкл):** `10808` → `00000000:2A38` (или `0000000000000000FFFF0000…` для IPv6-вар), `10807` →
   `00000000:2A37`; **`29998` и `30001+` — остались `0100007F`**; `10809` — **отсутствует** (Xray-сборка).
8. **Внутренние порты не открылись:** с ноута
   `curl.exe --max-time 5 http://192.168.1.10:29998/status` → **refused/unreachable** (не 200);
   `curl.exe --max-time 5 --socks5-hostname 192.168.1.10:30001 …` → **refused** (и/или `Test-NetConnection 192.168.1.10 -Port 29998` → `TcpTestSucceeded : False`).
   `29999` — проверить и записать фактическое состояние (ожидается: слушает все интерфейсы и до T9, но `/status`
   радар не отдаёт; не считать регрессом T9 — см. R3/Q-6).
9. **Обычный (не пул) профиль в VPN** (если есть под рукой не-пул профиль в `import sub`): тот же тест 10808/10807 с
   ноута → **204**; проверить, что открывает именно xray-инбаунд (`CoreConfigInboundBuilder`), а не диспетчер
   (в `/log` — строка T9-5; в `/proc/net/tcp` — оба порта на `00000000`).
10. **proxy-only режим:** UI «Настройки → Режим → Прокси» (через обвязку, как в отчёте 63 §1.3), служба запущена:
    с ноута при вкл тумблере `10808` → **204** (диспетчер или xray), **`10807` отсутствует** (в `/proc/net/tcp` его
    нет, с ноута refused) — это штатно (T1); `127.0.0.1:10808` на устройстве → 204.
11. **Выключить тумблер** (через обвязку) → с ноута `10808`/`10807` снова **refused**, `127.0.0.1:10808/10807` —
    **204** (служба перезапустилась), `/proc/net/tcp` снова `0100007F`.
12. **Живучесть:** `FATAL EXCEPTION` в logcat — 0; пул/лидер живы (`/status` 200, `leader.port`), `/log` (T8) — 200 и
    содержит строку T9-5 о LAN-режиме при вкл; `probe`/`sweep` не сломаны (по возможности); `rules` в `/status`
    (`routing {packs:0, rules:…}`) не изменились от тумблера.
13. **Возврат состояния:** тумблер в **выкл**; устройство — в VPN-режим с живым пулом (как было до теста); уборка:
    `adb -s ca8fcf7 forward --remove-all`; `git status --short` чистый; в отчёт — вердикт `PASS/FAIL` по каждому пункту.

## §10. Открытые вопросы (с рекомендацией)

- **Q-1. Ключ настройки.** Использовать существующий `AppConfig.PREF_PROXY_SHARING = "pref_proxy_sharing_enabled"`
  (как в 2dust). **Рекомендация:** да, новый `PREF_ALLOW_LAN` не заводить (ключ, строки, тост и path A уже на нём).
- **Q-2. Название тумблера в UI.** Уже есть `title_pref_proxy_sharing_enabled` (en: «Allow connections from the LAN»,
  ru: «Разрешать соединения из LAN») и summary с предупреждением. **Рекомендация:** использовать как есть (en+ru+8
  локалей), не переписывать.
- **Q-3. Когда применяется переключение.** Существующий механизм: запись pref → `SettingsChangeManager` →
  `makeRestartService()` → `MainActivity` перезапускает службу по возврату из настроек (`MainActivity.kt:80-87`).
  **Рекомендация:** оставить так (как в 2dust — «при следующей сборке конфига»); hot-rebind диспетчера не делать.
  В этапе 3 это означает, что после тапа служба перезапускается сама — дождаться `/status` 200.
- **Q-4. Режимы.** 10808 — в VPN и proxy-only (оба варианта профиля: xray и пул-диспетчер); 10807 — только VPN
  (в proxy-only его нет по `shouldEnable`). **Рекомендация:** так.
- **Q-5. Что с socks-auth при вкл.** Не менять: auth остаётся `password` при заданных `PREF_SOCKS_USERNAME/PASSWORD`,
  иначе `noauth`; 10807 всегда `noauth` (T1). **Рекомендация:** не ослаблять/не усиливать, предупреждение — уже в
  summary + тост при старте службы; в этапе 2 добавить INFO-лог включения (T9-5).
- **Q-6. Открывать ли 29998/30001+/29999.** 29998 и 30001+ — **нет** (loopback, без аутентификации / внутренний
  транспорт пула). 29999 (`SmartRadarCapture.kt:49`) уже слушает все интерфейсы `ServerSocket(port)` — это
  pre-existing и **вне T9**; **рекомендация:** не трогать в этапе 2, зафиксировать в §11/бэклоге (если владелец захочет
  — отдельная задача «радар только на loopback»).
- **Q-7. Где переключатель.** `CoreSettingsGroup` (`SettingsCoreAdvancedGroups.kt`), рядом с портом локального прокси
  (`title_pref_socks_port`) — как в 2dust (там — в Core settings рядом с local proxy). **Рекомендация:** там; заголовок
  в ru будет «Ядро»/«Настройки ядра» (как сейчас `title_core_settings`).
- **Q-8. Дизейбл свитча.** В 2dust `enabled = effectiveLocalProxy`. У нас аналог: `(isVpn && useHev) ||
  decodeSettingsBool(PREF_ENABLE_LOCAL_PROXY, true)`. **Рекомендация:** дизейблить при выключенном локальном прокси
  (иначе тумблер «включён», а портов нет). В нашем UI свитча `PREF_ENABLE_LOCAL_PROXY` сейчас **нет** — не обязателен
  для T9, можно оставить только чтение pref для вычисления `enabled`.
- **Q-9. `listen = "0.0.0.0"` vs `listen = null` для path A.** Сейчас при вкл тумблере `listen` остаётся `null`
  (xray слушает все интерфейсы). Явное `"0.0.0.0"` читается тестами и логом, но `null` — это то, что уже в шаблоне и
  в 2dust. **Рекомендация:** этапу 2 писать явное `"0.0.0.0"` через helper (одинаково с 10807/диспетчером, проще
  тестировать), при условии, что xray-конфиг с `"listen":"0.0.0.0"` валиден (валиден; в 2dust это просто не задано).
- **Q-10. Логи.** Добавить одну INFO-строку тегом `SmartPool` при включении (T9-5), чтобы `/log` (T8) показывал
  режим. **Рекомендация:** да, без спама при выкл.

## §11. Состояние для следующего агента

- **Сделано (этап 1 T9):** разведка upstream (`upstream/master` = `49a17b3d`, тумблер найден: `PREF_PROXY_SHARING`,
  `CoreConfigManager.kt:536-538`, `SettingsActivity.kt:413-419`, строки `title/summary_pref_proxy_sharing_enabled`,
  тост `toast_warning_pref_proxysharing_short`) и clean-core (HEAD `600632ea`); отчёт — этот файл (§1–§11);
  trace — `tmp-agents/trace-64.md`; state — `docs/state/t9.md`.
- **Главная находка:** path A (10808) **уже** реализует тумблер (`CoreConfigInboundBuilder.kt:26`, ключ
  `AppConfig.kt:43`, строки en+ru, тост `LauncherManager.kt:101-105`, рестарт службы через
  `SettingsChangeManager`). Не хватает: UI-переключателя (`SettingsCoreAdvancedGroups.kt`), 10807
  (`CoreDirectSocks.kt:39`), 10808 в пуле (`SmartPoolDispatcher.kt:44`, стартует из `SmartPoolManager.kt:258-263`),
  общего helper'а и тестов.
- **Код не правился**, `gradle`/`make`/`adb` не запускались, устройство `ca8fcf7` не трогалось, коммитов/пушей нет.
  `git status --short` — только `docs/reports/64-t9-allow-lan-recon.md` и `docs/state/t9.md` (`tmp-agents/` в .gitignore).
- **Следующие шаги:** этап 2 — **отчёт 65** (`docs/reports/65-t9-allow-lan-fix.md`), trace `tmp-agents/trace-65.md`,
  пункты T9-1…T9-8 §5, тесты §8; этап 3 — **отчёт 66** (`docs/reports/66-t9-allow-lan-acceptance.md`), trace
  `tmp-agents/trace-66.md`, чек-лист §9 на `ca8fcf7` (тапы — только `v2rayng_ui__*`, T10).
- **Не проверено в этапе 1 (честно):** точные строки/номера `upstream/master` для `LauncherManager`/`SettingsActivity`
  приведены по `git show upstream/master:<file>` (номера строк соответствуют файлу в `49a17b3d`); APK mtime `00:56:17`,
  база 115/667 и линт 0/289 взяты из задания и отчётов 43/44/62 (не пересчитывались — gradle не запускался);
  поведение `listen = "0.0.0.0"` в рантайме xray (валидность и `/proc/net/tcp`-представление) — проверяется в этапе 3;
  что именно `SmartPoolDispatcher` (диспетчер) отвечает на `--socks5-hostname` без авторизации — по коду T4/T5
  (в этапе 3 это подтверждается `curl`'ом с ноута).

