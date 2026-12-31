# Отчёт 90 — T12, этап 3 (приёмка на устройстве `ca8fcf7`)

- Дата прогона: 2026-12-31 (UTC), устройство `ca8fcf7` (RMX2063, Android 11, часы UTC+3).
- Ветка `clean-core-upstream-20261230` @ `d380f368` (этап 2, 11 батчей). Код в этом этапе **не менялся**, коммитов нет.
- APK из состояния ветки на диске:
  - fdroid `V2rayNG/app/build/outputs/apk/fdroid/debug/v2rayNG_2.4.9-fdroid_arm64-v8a.apk` — **34 215 968 Б**, 11:08:48;
  - tv `V2rayNG/app/build/outputs/apk/tv/debug/v2rayNG_2.4.9_arm64-v8a.apk` — **34 215 868 Б**, 11:08:45.
- Статика перепроверена на диске (без пересборки): XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml` = **143 набора / 883 теста / 0 failures / 0 errors / 1 skipped**; `V2rayNG/app/build/reports/lint-results-fdroidDebug.txt` (11:05:11) = **0 errors / 287 warnings / 2 hints**.

## §1 Подготовка

| Шаг | Команда | Результат |
|---|---|---|
| Установка fdroid | `adb -s ca8fcf7 install -r V2rayNG/app/build/outputs/apk/fdroid/debug/v2rayNG_2.4.9-fdroid_arm64-v8a.apk` | `Performing Streamed Install` / **Success** |
| Установка tv | `adb -s ca8fcf7 install -r V2rayNG/app/build/outputs/apk/tv/debug/v2rayNG_2.4.9_arm64-v8a.apk` | `Performing Streamed Install` / **Success** |
| `dumpsys package com.v2ray.ang.fdroid` | `versionCode=5076901 minSdk=24 targetSdk=37`, `versionName=2.4.9`, `firstInstallTime=2026-12-27 19:00:41`, **`lastUpdateTime=2026-12-31 11:25:00`** | совпадает с этапом 2 (vc 5076901, 2.4.9) |
| `dumpsys package com.v2ray.ang.tv` | `versionCode=4000769 minSdk=24 targetSdk=37`, `versionName=2.4.9`, `firstInstallTime=2026-12-29 17:18:34`, **`lastUpdateTime=2026-12-31 11:28:29`** | совпадает (vc 4000769, 2.4.9) |

Состояние стенда на входе: после `install -r` оба приложения остановлены, VPN был **выключен** (в `/proc/net/tcp` и `tcp6` не было ни одного из портов 10807/10808/29998; foreground — `com.oppo.launcher`). Release `com.v2ray.ang` не запускался и не трогался. `tmp-agents/shots/` не чистился.

Обвязка: все тапы/свайпы/клавиши — только `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py --target <pkg> …`; сырой `adb shell input`, `keyevent HOME/RECENTS/POWER`, `am start` чужих пакетов — не использовались; меню ⋮ не открывалось.

## §2 Вердикты

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Установка/версии fdroid 2.4.9 / 5076901 | **ПОДТВЕРЖДЕНО** | `dumpsys package com.v2ray.ang.fdroid`: `versionName=2.4.9`, `versionCode=5076901`, `lastUpdateTime=2026-12-31 11:25:00`; install Success |
| 1 | Установка/версии tv 2.4.9 / 4000769 | **ПОДТВЕРЖДЕНО** | `dumpsys package com.v2ray.ang.tv`: `versionName=2.4.9`, `versionCode=4000769`, `lastUpdateTime=2026-12-31 11:28:29` |
| 2 | Запуск fdroid → MainScreen | **ПОДТВЕРЖДЕНО** | `app_ui focus` → `foreground_activity=com.v2ray.ang.ui.main.MainActivity`; `dump`: табы `Default (0)`, `online_sub (0)`, `⚡ Smart Pool (3)`, `import sub (0)`, пулы `Overseas Auto`, `RU/RB Bridge`, `RU/RB Auto`, FAB desc «Запустить службу», скриншот `tmp-agents/shots/t12-90-01-main.png` |
| 2 | Запуск tv → HomeScreen | **ПОДТВЕРЖДЕНО** | `app_ui --target com.v2ray.ang.tv focus` → `foreground_activity=com.v2ray.ang.ui.main.MainActivity`; `dump`: «VPN выключен», `Overseas Auto`, `RU/RB Bridge`, `✓ RU/RB Auto`, «Открыть приложение», «Свернуть приложение»; logcat (tag `SmartPool`, pid 20043 = `com.v2ray.ang.tv`): `[HomeFocus] start focus ok: probes=0, requestAccepted=0, moveFallbacks=0, viewFocusAsks=0, focused=[toggle], windowFocused=true, viewFocused=true, viewSelfFocused=true, focusOwner=composeView, 1 ms since the request started` |
| 3 | Включение VPN через UI (fdroid) | **ПОДТВЕРЖДЕНО** | `tap --desc "Запустить службу"` (972, 2266) → через 4 с `/status` = 200; в `/proc/net/tcp6` появились LISTEN `10808` и `29998`, в `/proc/net/tcp` — `10807` и 256 портов 30001…30256 |
| 3 | `/status` 200, `pool.total`/лидер/standbys/stash/cold | **ПОДТВЕРЖДЕНО** | `tmp-agents/t12-90-status.json`: `pool.total=256`, `available=256`, `inCooldown=0`, `activeConnections=8`, `baselineLatencyMs=249`; `leader`, `standbys` (8 шт.), `stash: []` (0), `cold` (247 шт.) |
| 3 | Пул не сводится к одной ноде-лидеру | **ПОДТВЕРЖДЕНО** | два последовательных `GET /status`: лидер `🇩🇪 🎮 ♾️ Germany \| Hysteria2-3` (port 30010, 287 ms) → затем `🇵🇱 ♾️ Poland \| gRPC-3` (port 30028, 225 ms); `standbys` = 8 живых нод (NL Hysteria2-1 30046/231, DE XHTTP-1 30006/236, DE Hysteria2-3 30010/287, PL gRPC-2 30027/287, DE Hysteria2-1 30008/299, PL XHTTP-2 30030/323, PL Hysteria2-1 30037/329, DE TCP-2 30004/319); `/log`: `Active Ring calibrated, 9 alive. Leader: '🇵🇱 ♾️ Poland \| gRPC-3' (227ms)` (08:37:44Z), `(207ms)` (08:38:06Z), `8 alive … (229ms)` (08:38:32Z) |
| 3 | SOCKS 10808 → 204 | **ПОДТВЕРЖДЕНО** | `curl --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204` → **204** |
| 3 | SOCKS 10807 → 204 и HTTP 10807 → 204 | **ПОДТВЕРЖДЕНО** | `curl --socks5-hostname 127.0.0.1:10807 …` → **204**; `curl --noproxy '*' -x http://127.0.0.1:10807 …` → **204** |
| 3 | geoip 10807 (RU) ≠ 10808 | **ПОДТВЕРЖДЕНО** | `ipinfo.io/json` через 10807 → `country=RU`, `178.66.130.23`, Saint Petersburg, PJSC Rostelecom; через 10808 → `country=PL`, `31.76.33.22`, Warsaw, AS197462 UPHOST |
| 3 | Порт 10809 отсутствует | **ПОДТВЕРЖДЕНО** | `curl http://127.0.0.1:10809` → `000`, exit 7 (connection refused); в `/proc/net/tcp` и `/proc/net/tcp6` LISTEN 10809 нет |
| 3 | LISTEN-порты сверены с `pool.total` | **ПОДТВЕРЖДЕНО** | `/proc/net/tcp`: 257 LISTEN = 256 портов **30001…30256** + 10807; `/proc/net/tcp6`: 2 LISTEN = **10808**, **29998** → итого 259 = `pool.total` 256 + 3 служебных |
| 4 | `/log` `built multi-inbound config: nodes=…, inbounds=…, outbounds=…, rules=…` | **ПОДТВЕРЖДЕНО** | `2026-12-31T08:35:44.141Z INFO SmartPool[21111] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 351,1 ms` |
| 4 | `/log` `SmartPool: scope=… raw=… cand=…` | **ПОДТВЕРЖДЕНО** | `2026-12-31T08:35:43.783Z … SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*\|left\|remain\|expire\|day\|\d+[dд]\|\(ai\)\|\bai\b)).+$' raw=426 cand=278` (11 строк за сегодня) |
| 4 | Нет `EMPTY pool` и `invalid filter regex` | **ПОДТВЕРЖДЕНО** | поиск по `/log` за 2026-12-31 (5213 строк): `EMPTY pool` — 0, `invalid filter regex` — 0; `cand=278` > 0 |
| 4 | `checkVersionX` → v26.12.22 | НЕ ПРОВЕРЕНО (строки нет); версия Xray подтверждена в UI | строки `checkVersionX` в `/log` нет (0 за сегодня и за всю историю буфера); вместо неё — экран «О приложении» (дровер → «О приложении», fdroid): **`v2.4.9 (Lib v40, Xray-core v26.12.22)`**, `com.v2ray.ang.fdroid` |
| 4 | `Active Ring calibrated` | **ПОДТВЕРЖДЕНО** | 1269 строк за сегодня, напр. `08:37:44.385Z … Active Ring calibrated, 9 alive. Leader: '🇵🇱 ♾️ Poland \| gRPC-3' (227ms)` |
| 4 | `routing packs applied` | НЕ ПРОВЕРЕНО | у активного профиля `Overseas Auto` `/status.routing = {"packs":0,"rules":0}`, строки в `/log` нет (0) |
| 5 | hev 2.21.0: VPN стабилен, `/status`/SOCKS повторно | **ПОДТВЕРЖДЕНО** | VPN поднят через UI в 08:30Z и держался до конца прогона (~09:20Z): `/status` → 200 трижды (08:30Z; 08:47Z после обновления подписки; 09:20Z), SOCKS 10808 → 204 четыре раза; `FATAL` в `/log` — 0, `FATAL EXCEPTION` в logcat — нет; `files/hev-socks5-tunnel.yaml`: `tunnel.mtu 1500`, `socks5.port 10808`, `socks5.address 127.0.0.1`, `misc.tcp-read-write-timeout 300000`; ключей `offload`/`jumbo` в конфиге нет |
| 5 | Нет `FATAL EXCEPTION`/крешей | **ПОДТВЕРЖДЕНО** | в `/log` за сегодня `FATAL` — 0; процесс fdroid жив (`our_pid` постоянный 19325 после старта VPN-процесса 21111) |
| 6 | D87-1 `[HomeFocus] start focus ok` | **ПОДТВЕРЖДЕНО** (TV) | logcat tag `SmartPool`, pid 20043 (`com.v2ray.ang.tv`), 12-31 11:52:01.962 (+3) = 08:52:01Z: `[HomeFocus] start focus ok: probes=0, requestAccepted=0, moveFallbacks=0, viewFocusAsks=0, focused=[toggle], windowFocused=true, viewFocused=true, viewSelfFocused=true, focusOwner=composeView, 1 ms since the request started`; в `/log` fdroid за сегодня `HomeFocus` — 0 строк (флаг выключен, fdroid стартует в MainScreen) |
| 6 | C10 двухступенчатый Back | **ПОДТВЕРЖДЕНО** (TV-шаг) / НЕ ПРОВЕРЕНО (fdroid-шаг с флагом) | TV HomeScreen → `app_ui --target com.v2ray.ang.tv key back` → `{"ok":true,"key":"back","keycode":4,"foreground_before":"com.v2ray.ang.tv","foreground_after":"com.v2ray.ang.fdroid","warn":"foreground changed after key back: com.v2ray.ang.fdroid (BACK on the root screen leaves the app)"}` — приложение свернулось; fdroid MainScreen (флаг off) → `key back` остался в `MainActivity` (сворачивания нет); сценарий «MainScreen → HomeScreen → сворачивание» требует флага «Стартовый экран для пульта» — флаг не включался |
| 6 | C11 переключатель Gist в TV Nearby | НЕ ПРОВЕРЕНО | см. §5 |
| 6 | C12 `/status.routing` при профиле с pack | НЕ ПРОВЕРЕНО | у `Overseas Auto` `packs=0`; профиль с pack через обвязку не переключался |
| 6 | «Настройки» с пульта (TV дровер) | НЕ ПРОВЕРЕНО | см. §5 |
| 7 | T12-8 карточка подписки: инфо-бокс `SubscriptionInfoBox` | НЕ ПОДТВЕРЖДЕНО (данных нет) | `SubSettingActivity` (`dump`): у `online_sub` и `import sub` видны только `remarks`, URL, дата (`2026-12-31 11:15` / `2026-12-28 19:33`) и кнопки; инфо-бокса нет — панель не отдала `subscription-userinfo` |
| 7 | T12-8: строка `📊 [Подписка] Данные аккаунта …` в `/log` | НЕ ПОДТВЕРЖДЕНО | после обновления `online_sub` (196 узлов, `08:44:57Z`) строки `Данные аккаунта` в `/log` — 0; прямой запрос URL подписки с ПК вернул `HTTP/1.1 404` без `subscription-userinfo` (§3.5) — заголовков панель не даёт |
| 7 | T12-8: кнопка «Обновить подписку» в карточке | **ПОДТВЕРЖДЕНО** | `SubSettingActivity`: desc «Обновить подписку» у `online_sub` `[680,453,730,503]` и у `import sub` `[680,902,730,952]`; тап по первой → toast **«Обновлено 196 профилей»** |
| 7 | T12-8: диалог обновления `SubscriptionUpdateDialog`/опции | НЕ ПРОВЕРЕНО (доступ только через меню ⋮ — запрещено D-1) | по коду диалог открывается из меню ⋮: `SubSettingActivity.kt` (`ic_more_vert_24dp` → `title_sub_update_more` → `showUpdateDialog = true` → `SubscriptionUpdateDialog`, стр. 291) и `MainScreen.kt:239` (`MainMoreMenuAction.UpdateSubscriptionsMore`). Кнопка в строке подписки (`ic_refresh_24dp`, desc `title_sub_update` = «Обновить подписку») — это quick-update `onSubUpdate(subCache.guid)`, поэтому тост без диалога — **не дефект** |
| 7 | T12-8: обновление подписки, парсинг узлов | **ПОДТВЕРЖДЕНО** | `/log`: `🔄 [SubUpdate] Цикл #1 подписка 'online_sub': старт (tier=direct)` → `📋 [Подписка] Распарсено 196 узлов для группы 'online_sub'` → `✅ [SubUpdate] Подписка 'online_sub' получена через direct с попытки 1; ЧС цикла #1 (0 нод) сброшена` (08:44:56–08:44:58Z) |
| 7 | T12-8: табы групп обновляются | **ПОДТВЕРЖДЕНО** | сразу после обновления вкладка показывала `online_sub (0)`; после тапа по вкладке — `online_sub (196)` и список из 196 профилей (`🇱🇻 ♾️ Latvia \| TCP`, `🇸🇪 ♾️ Sweden \| TCP-1`, `🇸🇪 🤖 ♾️ Sweden \| TCP-2 (AI)`, …) |
| 8 | T12-7: поле «Интервал Port Hopping (секунды или min-max)» в настройках | **ПОДТВЕРЖДЕНО** | Настройки → группа «Настройки ядра» → поле «Интервал Port Hopping (секунды или min-max)» = **30**; MMKV `SETTING`: `pref_hysteria_port_hopping_interval` = `30` |
| 8 | T12-3 (Mux): секция Mux в редакторе VLESS | **ПОДТВЕРЖДЕНО** | «Изменить» у профиля `🇱🇻 ♾️ Latvia \| TCP` (группа `online_sub`) → `ServerVlessActivity`: свитч «Использовать мультиплексирование» (`[33,1257,578,1302]`); после включения — поля «Макс. внутренних TCP-соединений» (=8), «Макс. число повторных использований TCP», «Макс. внутренних XUDP-соединений» (=8), «Макс. число повторных использований XUDP», «Обработка UDP/443 в мультиплексном туннеле»; выход `key back` **без сохранения** (изменение не сохранялось) |
| 8 | T12-7/9: gecko-селектор Hysteria2, подсказки WireGuard, фильтр dropdown (SubEditActivity) | НЕ ПРОВЕРЕНО | см. §5 |
| 9 | Новые протоколы (MASQUE/xdrive/custom outbound) | НЕ ПРОВЕРЕНО | см. §5; статически `MainActivity.kt:293` `EConfigType.MASQUE → ServerMasqueActivity` — на месте |
| 10 | Регрессия SP-1/F4 (scope/regex, cand>0, нет EMPTY pool) | **ПОДТВЕРЖДЕНО** | `SmartPool: scope='' regex='^(?!.*{flag:RU})…' raw=426 cand=278`; `EMPTY pool` = 0, `invalid filter regex` = 0 |
| 10 | Регрессия T1 (10807) | **ПОДТВЕРЖДЕНО** | 10807 socks → 204, http → 204, geoip RU; `/log`: `directSocks=socks-10807 in 351,1 ms` |
| 10 | Регрессия T4 (`/status.probe`, `/sweep`) | **ПОДТВЕРЖДЕНО** (`probe`) / НЕ ПРОВЕРЕНО (`/sweep` 409) | `probe = {"total":256,"probed":256,"unprobed":0,"alive":104,"dead":152,"aliveRatio":0.41,…}`; `/sweep` не вызывался |
| 10 | Регрессия T8 (`/log`) | **ПОДТВЕРЖДЕНО** | `GET /log` → 200, 3 699 257 Б, 25 146 строк |
| 10 | Регрессия T9 (LAN off) | **ПОДТВЕРЖДЕНО** | MMKV `SETTING`: `pref_proxy_sharing_enabled` = false; `/proc/net/tcp`: `0100007F:2A37` (10807) и нод-инбаунды `0100007F:75xx…7625`; `/proc/net/tcp6`: 10808 и 29998 → `0000000000000000FFFF00000100007F` = `::ffff:127.0.0.1` (только loopback); принятых соединений с внешних адресов нет |
| 10 | Регрессия T10 (guard-негативы обвязки) | **ПОДТВЕРЖДЕНО** | `--target com.oppo.launcher status` → `{"ok": false, "error": "bad_args: unknown target package com.oppo.launcher (allowed: com.v2ray.ang.fdroid, com.v2ray.ang.tv)", "detail": "target package rejected; no command was sent"}`, exit 2; `key home` → `{"ok": false, "error": "key_not_allowed: KEYCODE_HOME", "detail": "HOME/RECENTS/POWER and friends are never sent"}`, exit 2 |
| 10 | Регрессия T11 (D-pad/TV/HomeScreen) | **ПОДТВЕРЖДЕНО** (кратко) | TV HomeScreen: стартовый фокус на toggle (`focused=[toggle]`, `viewSelfFocused=true`, 1 мс); Back сворачивает приложение; TV VPN остаётся выкл |
| 10 | Регрессия T3 (паки маршрутизации) | НЕ ПРОВЕРЕНО | `/status.routing = {"packs":0,"rules":0}`; в MMKV `PROFILE_FULL_CONFIG` строк `packs` / `routingPacks` нет → ни у одного из профилей pack не настроен (и `RU/RB Bridge`, и `RU/RB Auto`, и `Overseas Auto` — без pack) |

## §3 Факты

### 3.1 Установка и версии
```
$ adb -s ca8fcf7 shell dumpsys package com.v2ray.ang.fdroid | grep -E 'versionName|versionCode|lastUpdateTime|firstInstallTime'
    versionCode=5076901 minSdk=24 targetSdk=37
    versionName=2.4.9
    firstInstallTime=2026-12-27 19:00:41
    lastUpdateTime=2026-12-31 11:25:00
---TV---
    versionCode=4000769 minSdk=24 targetSdk=37
    versionName=2.4.9
    firstInstallTime=2026-12-29 17:18:34
    lastUpdateTime=2026-12-31 11:28:29
```

### 3.2 Главный экран fdroid (MainScreen, после `install -r`)
```
app_ui --target com.v2ray.ang.fdroid focus → foreground_activity=com.v2ray.ang.ui.main.MainActivity, waited_ms=3094
dump (тексты): Default (0) | online_sub (0) | ⚡ Smart Pool (3) | import sub (0)
  пулы: Overseas Auto | RU/RB Bridge | RU/RB Auto  (SMART_POOL, 127.0.0.*** : 10808)
  desc: Открыть меню навигации | Поиск | Добавить профиль | Дополнительные параметры
  «Нет соединения» | desc «Запустить службу»
```
Скриншот: `tmp-agents/shots/t12-90-01-main.png` (89 257 Б).

### 3.3 VPN и пул
Старт VPN: `app_ui tap --desc "Запустить службу"` → tap `[972, 2266]`.
`GET http://127.0.0.1:29998/status` (через `adb forward tcp:29998 tcp:29998`) → **200**, размер 89 636 Б (`tmp-agents/t12-90-status.json`):
```
pool.total = 256, pool.available = 256, pool.inCooldown = 0, pool.activeConnections = 8, pool.baselineLatencyMs = 249
leader #1: 🇩🇪 🎮 ♾️ Germany | Hysteria2-3  port 30010  latencyMs 287  protocol hysteria2  server 31.58.217.48
leader #2: 🇵🇱 ♾️ Poland | gRPC-3             port 30028  latencyMs 225  protocol vless      server 46.254.17.242
standbys = 8, stash = 0, cold = 247
probe = {"total":256,"probed":256,"unprobed":0,"alive":104,"dead":152,"aliveRatio":0.41,
         "byProtocol":{"hysteria2":48/15 alive,"shadowsocks":16/5,"trojan":7/6,"vless":184/77,"vmess":1/1}}
routing = {"packs":0,"rules":0}
memory  = {"javaHeapMb":11,"nativeHeapMb":22}
recruiter = {"worstStandbyRTT":329,"stashSize":0}
subUpdate = {"cycle":28,"active":false,"attempts":25,"blacklist":24,"lastVia":"none","lastResultAt":1798704989550}
```
`standbys` (полностью): `NL 🎮 ♾️ Netherlands | Hysteria2-1` 30046/231, `DE ♾️ Germany | XHTTP-1` 30006/236, `DE 🎮 ♾️ Germany | Hysteria2-3` 30010/287, `PL ♾️ Poland | gRPC-2` 30027/287, `DE 🎮 ♾️ Germany | Hysteria2-1` 30008/299, `PL ♾️ Poland | XHTTP-2` 30030/323, `PL 🎮 ♾️ Poland | Hysteria2-1` 30037/329, `DE ♾️ Germany | TCP-2` 30004/319.

### 3.4 Пробы трафика
```
--socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204   → 204
--socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204   → 204
--noproxy '*' -x http://127.0.0.1:10807 https://www.gstatic.com/generate_204 → 204
127.0.0.1:10809 → curl code 000, exit 7 (connection refused)
ipinfo via 10807 → {"ip":"178.66.130.23","city":"Saint Petersburg","country":"RU","org":"AS12389 PJSC Rostelecom"}
ipinfo via 10808 → {"ip":"31.76.33.22","city":"Warsaw","country":"PL","org":"AS197462 UPHOST SOLUTIONS LIMITED"}
```

### 3.5 Порты LISTEN (после старта VPN)
```
/proc/net/tcp   LISTEN (0A): 258 строк разобрано → 256 портов 30001..30256 (min=30001, max=30256) + 10807
/proc/net/tcp6  LISTEN: 10808, 29998
итого: 256 нод-инбаунда + 10807 + 10808 + 29998 = 259 сокетов; 10809 — отсутствует
```
(в `/proc/net/tcp` локальный адрес нод — `0100007F`, tcp6-сокеты 10808/29998 — wildcard/loopback.)

### 3.6 `/log` (GET 200, 3 699 257 Б, 25 146 строк, из них 5 213 за 2026-12-31)
```
2026-12-31T08:35:43.783Z INFO SmartPool[21111] SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=426 cand=278
2026-12-31T08:35:44.141Z INFO SmartPool[21111] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 351,1 ms
2026-12-31T08:37:44.385Z INFO SmartPool[21111] SmartPool: Active Ring calibrated, 9 alive. Leader: '🇵🇱 ♾️ Poland | gRPC-3' (227ms)
2026-12-31T08:38:06.185Z INFO SmartPool[21111] SmartPool: Active Ring calibrated, 9 alive. Leader: '🇵🇱 ♾️ Poland | gRPC-3' (207ms)
2026-12-31T08:38:32.259Z INFO SmartPool[21111] SmartPool: Active Ring calibrated, 8 alive. Leader: '🇵🇱 ♾️ Poland | gRPC-3' (229ms)
2026-12-31T08:44:56.700Z INFO SmartPool[19325] 🔄 [SubUpdate] Цикл #1 подписка 'online_sub': старт (tier=direct)
2026-12-31T08:44:57.927Z INFO SmartPool[19325] 📋 [Подписка] Распарсено 196 узлов для группы 'online_sub'
2026-12-31T08:44:58.135Z INFO SmartPool[19325] ✅ [SubUpdate] Подписка 'online_sub' получена через direct с попытки 1; ЧС цикла #1 (0 нод) сброшена
2026-12-31T08:42:34.985Z INFO SmartPool[19325] [DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], 121 ms
```
Счётчики поиска по `/log` за 2026-12-31: `EMPTY pool` = 0, `invalid filter regex` = 0, `checkVersionX` = 0, `routing packs applied` = 0, `HomeFocus` = 0, `Данные аккаунта` = 0, `FATAL` = 0, `Active Ring calibrated` = 1269, `SmartPool: scope=` = 11, `built multi-inbound config` = 1.

### 3.7 Заголовки подписки `online_sub` (проверка, почему нет usage-строки)
```
curl -sS -D hdr -o NUL -A 'v2rayNG/2.4.9' <URL online_sub>  →  HTTP/1.1 404 Not Found
заголовки: Alt-Svc, Content-Length, Content-Type, Date, Strict-Transport-Security, Via, X-Content-Type-Options
(ни subscription-userinfo, ни profile-title)
```
Приложение при этом содержимое получило (196 узлов) — т.е. 404 с ПК и 200 в приложении; данные аккаунта панель не отдаёт → инфо-бокс T12-8 C и строка `📊 [Подписка] Данные аккаунта` на этом стенде не воспроизводимы без локальной подписки, отдающей `Subscription-Userinfo` (см. §5).

### 3.8 Карточка подписки (`SubSettingActivity` через дровер → «Группы»)
```
dump: Default | online_sub | <URL> | import sub | http://127.0.0.1:8099/sub.txt | ⚡ Smart Pool
  у online_sub: «2026-12-31 11:15»; у import sub: «2026-12-28 19:33»
  desc-кнопки: Обновить подписку, Поделиться ссылкой на подписку, Изменить, Удалить; «Добавить подписку» в баре
  инфо-бокса (трафик/срок/ссылки) нет
```
T12-8 C: `SubscriptionInfoBox` в коде — `SubscriptionInfo.kt:91`, вызывается в `SubSettingActivity.kt:238`; рендерится только при непустом `usageInfo`.

### 3.9 Обновление подписки `online_sub` через UI
`tap --index 21` (desc «Обновить подписку», bounds `[680,453,730,503]`) → toast **«Обновлено 196 профилей»**; диалог не открывался; в `/log` цепочка `SubUpdate → Запрос обновления → Распарсено 196 узлов → получена через direct с попытки 1`.

### 3.10 Добор после черновика (08:47Z–09:27Z)

**«О приложении» (fdroid, дровер → «О приложении»)** — T12-14 / T12-13:
```
v2.4.9 (Lib v40, Xray-core v26.12.22)
com.v2ray.ang.fdroid
```
Строки `checkVersionX` в `/log` нет, версия ядра подтверждена экраном «О приложении».

**Настройки → «Настройки ядра» (из `dump`):**
```
Настройки ядра | Анализировать трафик (sniffing) | Порт локального прокси = 10808
Разрешать соединения из LAN | VPN MTU (по умолчанию 1500) = 1500 | Использовать Hev TUN
…
Интервал Port Hopping (секунды или min-max) = 30
```

**MMKV `files/mmkv/SETTING` (чтение через `run-as com.v2ray.ang.fdroid`, `exec-out`, разбор в Python):**
```
pref_proxy_sharing_enabled           -> \x01\x00  (bool false)
pref_home_screen_enabled             -> \x01\x00  (bool false)
pref_hysteria_port_hopping_interval  -> "30"
```
(файл вытянут как `tmp-agents/t12-90-setting.bin`, 1 048 576 Б; кодировка bool в MMKV = size 1 / value 0 — проверено на двух ключах).

**Редактор VLESS (`ServerVlessActivity`, профиль `🇱🇻 ♾️ Latvia | TCP`, группа `online_sub`):**
```
Название | Адрес 31.76.104.197 | Порт 7823 | ID f71763e6-… | Шифрование none | flow xtls-rprx-vision
Использовать мультиплексирование (свитч [33,1257,578,1302])
после включения свитча:
  Макс. внутренних TCP-соединений = 8
  Макс. число повторных использований TCP
  Макс. внутренних XUDP-соединений = 8
  Макс. число повторных использований XUDP
  Обработка UDP/443 в мультиплексном туннеле
Сеть tcp | Тип заголовка none | Узел (SNI) | Путь | Необработанный JSON FinalMask | TLS reality
```
Выход `key back` — возврат в `MainActivity`, **без сохранения**.

**Табы после обновления подписки `online_sub`:**
```
до тапа:  Default (0) | online_sub (0)  | ⚡ Smart Pool (3) | import sub (0)
после:    Default (0) | online_sub (196)| ⚡ Smart Pool (3) | import sub (0)
список:   🇱🇻 ♾️ Latvia | TCP (VLESS/reality), 🇸🇪 ♾️ Sweden | TCP-1, 🇸🇪 🤖 ♾️ Sweden | TCP-2 (AI), …
```

**TV (`com.v2ray.ang.tv`, pid 20043):**
```
app_ui --target com.v2ray.ang.tv focus → foreground_activity=com.v2ray.ang.ui.main.MainActivity, waited_ms=1772
dump: «VPN выключен» [313,133,768,588] | «Нет соединения» | Overseas Auto | RU/RB Bridge | ✓ RU/RB Auto
      «Открыть приложение» [404,2059,676,2097] | «Свернуть приложение» [400,2175,681,2213]
logcat: 12-31 11:52:01.962  I/SmartPool(20043): [HomeFocus] start focus ok: probes=0, requestAccepted=0,
        moveFallbacks=0, viewFocusAsks=0, focused=[toggle], windowFocused=true, viewFocused=true,
        viewSelfFocused=true, focusOwner=composeView, 1 ms since the request started
key back → {"ok":true,"key":"back","keycode":4,"foreground_before":"com.v2ray.ang.tv",
            "foreground_after":"com.v2ray.ang.fdroid",
            "warn":"foreground changed after key back: com.v2ray.ang.fdroid (BACK on the root screen leaves the app)"}
```
В `/log` (fdroid) за сегодня `HomeFocus` — 0 строк; единственная историческая — `2026-12-30T15:17:21.760Z … [HomeFocus] start focus: probes=81, requestAccepted=0, … 20304 ms` (старый прогон, pid 12834).

**Негативы обвязки T10:**
```
app_ui --target com.oppo.launcher status → {"ok": false, "error": "bad_args: unknown target package com.oppo.launcher (allowed: com.v2ray.ang.fdroid, com.v2ray.ang.tv)", "detail": "target package rejected; no command was sent"}, exit 2
app_ui --target com.v2ray.ang.fdroid key home → {"ok": false, "error": "key_not_allowed: KEYCODE_HOME", "detail": "HOME/RECENTS/POWER and friends are never sent"}, exit 2
```

**Привязка сокетов при LAN off (`/proc/net/tcp` + `/proc/net/tcp6`):**
```
tcp:  0100007F:2A37 LISTEN  (10807 — только loopback)
tcp6: 0000000000000000FFFF00000100007F:752E LISTEN  (29998 = ::ffff:127.0.0.1)
tcp6: 0000000000000000FFFF00000100007F:2A38 LISTEN  (10808 = ::ffff:127.0.0.1)
      (остальные строки 2A38 — ESTABLISHED/CLOSE_WAIT с локальными адресами ::ffff:127.0.0.1)
```
Слушателей на `00000000` (all ifaces) нет → LAN-шаринг выключен (согласуется с `pref_proxy_sharing_enabled=false`).

**hev-конфиг на устройстве (`run-as … cat files/hev-socks5-tunnel.yaml`):**
```yaml
tunnel:
  mtu: 1500
  ipv4: 10.10.14.1
socks5:
  port: 10808
  address: 127.0.0.1
  udp: 'udp'
misc:
  tcp-read-write-timeout: 300000
  udp-read-write-timeout: 60000
  log-level: warn
```
Секции `offload` (и ключа `tunnel.offload.jumbo`) в конфиге нет — заявленный в этапе 2 риск не проявился; ошибок hev в logcat не найдено.

**Итоговые проверки после обновления подписки:** `/status` 200 (`pool.total=256, available=256, standbys 8, stash 0, cold 247`, лидер `🇵🇱 ♾️ Poland | gRPC-3` 30028/213 ms), SOCKS 10808 → 204; в конце прогона — `/status` 200 и SOCKS 10808 → 204.

## §4 Дефекты

**Подтверждённых дефектов (D) в этом прогоне нет.** Ниже — наблюдения (Н), не являющиеся дефектами, с разбором по коду.

- **Н-1. Кнопка «Обновить подписку» в строке подписки обновляет без диалога.** Не дефект: `SubSettingActivity.kt` — `IconButton(onClick = { onSubUpdate(subCache.guid) })` (`ic_refresh_24dp`, desc `title_sub_update`), а `SubscriptionUpdateDialog` (стр. 291) открывается из меню ⋮ по пункту `title_sub_update_more` (`showUpdateDialog = true`); второй путь — `MainScreen.kt:239` (`MainMoreMenuAction.UpdateSubscriptionsMore`). Меню ⋮ правилом D-1 не открывается → диалог опций в этом прогоне не проверялся (§5).
- **Н-2. Счётчик вкладки после обновления подписки обновился не сразу.** Сразу после тоста «Обновлено 196 профилей» дамп показывал `online_sub (0)`; после тапа по вкладке — `online_sub (196)` и 196 профилей в списке. Данные корректны, обновление счётчика привязано к переключению вкладки/рекомпозиции. Оставлено как наблюдение: если владелец ждёт немедленного обновления счётчика без тапа — это кандидат в дефект T12-8 B.
- **Н-3. `key back` на MainScreen fdroid (флаг «Стартовый экран для пульта» выкл) не сворачивает приложение** — остаётся `MainActivity`. В TV-флаворе Back на HomeScreen сворачивает (§2, C10). Поведение соответствует «MainScreen — главный экран, когда флаг выключен»; не дефект.
- **Н-4. URL подписки `online_sub` с ПК отдаёт `HTTP/1.1 404`** (без `subscription-userinfo`), тогда как приложение с того же устройства получило 196 узлов. Внешнее поведение панели/CDN, не дефект приложения; следствие — на стенде нет данных `usageInfo` для T12-8 C.
- **Н-5. `/status.subUpdate` показывает `cycle=28, active=false, attempts=25, blacklist=24, lastVia="none"`** — след незавершённого авто-цикла подписки `import sub` (`http://127.0.0.1:8099/sub.txt`): локальный сервер подписки на устройстве не поднят (`8099` в LISTEN нет), обновление `import sub` падает по таймауту (`❌ [Подписка] Не удалось получить контент для 'import sub' … причина=timeout`, 08:16:29Z). Не дефект: это состояние стенда (сервер на ПК не запускался).

## §5 Не проверено

| Что | Почему |
|---|---|
| T12-8 C: инфо-бокс `SubscriptionInfoBox` (трафик/срок/ссылки, ∞ без срока, RTL) и строка `/log` `📊 [Подписка] Данные аккаунта '<remarks>': used=… total=… expire=…` | На стенде нет подписки, отдающей `Subscription-Userinfo`/`Profile-Title`: `online_sub` на прямой запрос с ПК даёт 404 без этих заголовков (в приложении строки `Данные аккаунта` — 0), `import sub` (`http://127.0.0.1:8099/sub.txt`) недоступен — локальный сервер не поднят. В коде путь есть: `AngSubscriptionUpdater.kt:55-80` (`captureUsageInfo` → лог), `SubscriptionInfo.kt:91` (`SubscriptionInfoBox`), `SubSettingActivity.kt:238` (рендер при `usageInfo != null`). Для проверки нужен локальный сервер с заголовком `Subscription-Userinfo: upload=…; download=…; total=…; expire=…` + `Profile-Title` и `adb reverse tcp:8099 tcp:8099` |
| T12-8 B: диалог `SubscriptionUpdateDialog` (опции обновления, свитчи «удалять нерабочие»/«сортировать») | Открывается только из меню ⋮ (`SubSettingActivity.kt` — `title_sub_update_more`; `MainScreen.kt:239`) — правилом D-1 меню ⋮ не открывается |
| T12-8: обновление подписки `import sub` (локальная) | `http://127.0.0.1:8099/sub.txt` — сервер не запущен, `8099` в LISTEN нет |
| C11: переключатель Gist в TV Nearby с пульта | Не дошёл: TV-навигация в Nearby в этом прогоне не выполнялась |
| C12: `/status.routing packs=1` при профиле с routing pack | Ни у одного профиля pack не настроен: `/status.routing = {"packs":0,"rules":0}`, в MMKV `PROFILE_FULL_CONFIG` строк `packs`/`routingPacks` нет; активный профиль не переключался (активен пул `Overseas Auto`) |
| «Настройки» с пульта (TV дровер → Настройки → фокус) | Дровер TV в этом прогоне не открывался (TV проверен: HomeScreen, `[HomeFocus]`, Back) |
| C10 fdroid: «MainScreen → HomeScreen → сворачивание» | Требует включённого флага «Стартовый экран для пульта»; флаг не включался (правило стенда — выкл) |
| T12-7: селектор обфускации Hysteria2 (none/salamander/gecko) | Hysteria2-профиль через UI не открывался (в группе `online_sub` 196 профилей, поиск/скролл до Hysteria2 не выполнялся) |
| T12-7: подсказки WireGuard | Редактор WireGuard не открывался |
| T12-9: фильтр опций редактируемого dropdown (`SubEditActivity` prevProfile/nextProfile) | Экран `SubEditActivity` не открывался |
| T12-4/5/6: MASQUE (`ServerMasqueActivity`), xdrive (сеть `xdrive`), custom outbound (импорт JSON → `CUSTOM_OUTBOUND(103)`) | Через обвязку не достижимо без импорта конфигурации (буфер/QR/меню) — не проверялось; статически `MainActivity.kt:293` содержит `EConfigType.MASQUE -> Intent(this, ServerMasqueActivity::class.java)` |
| T3 (паки маршрутизации), T4 `/sweep` 409 (single-flight) | `packs=0` у активного профиля; `/sweep` не вызывался |
| T12-13 `Makefile` guard_aar, T12-10 Base64, T12-11 сборка/`.so` | Статика этапа 2, в этом прогоне не пересобиралось (использован готовый APK) |
| `checkVersionX` в `/log` | Строки нет (0 за буфер); версия ядра подтверждена экраном «О приложении» (`Xray-core v26.12.22`) |

## §6 Состояние стенда после прогона и уборка

Уборка выполнена (09:2xZ):
- `adb -s ca8fcf7 forward --remove-all` → `forward --list` пуст; `adb -s ca8fcf7 reverse --remove-all` → `reverse --list` пуст;
- TV `com.v2ray.ang.tv` — VPN **выкл** (на HomeScreen «VPN выключен»; в `dumpsys activity services` активен только `com.v2ray.ang.fdroid/com.v2ray.ang.service.CoreVpnService`, `processName=com.v2ray.ang.fdroid:daemon`, pid 21111);
- fdroid `com.v2ray.ang.fdroid` — **на переднем плане `MainActivity` (MainScreen)**, VPN **вкл**, активный профиль — пул `Overseas Auto` (`/status` 200 до снятия forward, SOCKS 10808 → 204);
- `pref_home_screen_enabled` = **false** (флаг «Стартовый экран для пульта» выкл), `pref_proxy_sharing_enabled` = **false** (LAN выкл), `pref_hysteria_port_hopping_interval` = `30`;
- `com.v2ray.ang.fdroid`: pid 19325 (UI) / 21111 (`:daemon`), установленные версии: fdroid **2.4.9 / 5076901** (`lastUpdateTime 2026-12-31 11:25:00`), tv **2.4.9 / 4000769** (`lastUpdateTime 2026-12-31 11:28:29`);
- release `com.v2ray.ang` не запускался и не изменялся; `docs/sub.md`, `docs/sub-nodes.*` не читались;
- `tmp-agents/shots/` не чистился (добавлен `tmp-agents/shots/t12-90-01-main.png`, 89 257 Б);
- локальные серверы на ПК не поднимались (останавливать нечего); артефакты прогона: `tmp-agents/t12-90-status.json`, `tmp-agents/t12-90-status2.json`, `tmp-agents/t12-90-log.txt`, `tmp-agents/t12-90-log2.txt`, `tmp-agents/t12-90-log3.txt`, `tmp-agents/t12-90-sub-hdr.txt`, `tmp-agents/t12-90-setting.bin`.

Изменения тестовых данных за прогон: обновлена подписка `online_sub` (196 узлов, `lastUpdated` в карточке был `2026-12-31 11:15`) — штатное обновление тестовой подписки; `import sub` не обновлялась; профиль `🇱🇻 ♾️ Latvia | TCP` открывался в редакторе и **не сохранялся**.

## §7 Состояние для следующего агента

**Сделано (этап 3, отчёт 90).** Установлены и проверены 2.4.9 (fdroid 5076901 / tv 4000769), VPN поднят через UI на пуле `Overseas Auto`; подтверждены: `/status` 200 + `pool.total=256`, ротация лидера (DE Hysteria2-3 → PL gRPC-3, 8 standbys), SOCKS 10808 → 204, 10807 socks+http → 204, geoip 10807=RU ≠ 10808=PL, отсутствие 10809, 256 инбаундов `30001..30256` + 10807/10808/29998, `/log` (`built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259`, `scope='' raw=426 cand=278`, `Active Ring calibrated`, нет `EMPTY pool`/`invalid filter regex`/`FATAL`), обновление подписки `online_sub` (196 узлов) и обновление табов, кнопка «Обновить подписку», T12-7 «Интервал Port Hopping» = 30, T12-3 секция Mux в редакторе VLESS, «О приложении» `v2.4.9 (Lib v40, Xray-core v26.12.22)`, T12-12 `[HomeFocus] start focus ok` (TV), T11 Back на TV HomeScreen, T9 LAN off (loopback-привязки), негативы обвязки T10, hev 2.21.0 стабилен, конфиг `hev-socks5-tunnel.yaml` без `offload`.

**Осталось (для добора или отдельного прогона):**
1. T12-8 C (инфо-бокс и строка `📊 [Подписка] Данные аккаунта`) — нужен локальный сервер подписки на `127.0.0.1:8099` с заголовком `Subscription-Userinfo` (+ `adb reverse tcp:8099 tcp:8099`), затем «Обновить подписку» у `import sub` и `dump` карточки.
2. T12-8 B диалог обновления (`SubscriptionUpdateDialog`) — только через меню ⋮; нужно решение владельца, разрешать ли ⋮ для этого пункта (сейчас D-1 запрещает).
3. C11 (Gist в TV Nearby), «Настройки» с пульта (TV-дровер), C12 (профиль с routing pack — pack'ов на стенде нет), C10 fdroid-шаг (флаг «Стартовый экран для пульта» вкл).
4. T12-7: gecko-селектор Hysteria2, подсказки WireGuard, фильтр dropdown `SubEditActivity`.
5. T12-4/5/6: MASQUE/xdrive/custom outbound через UI.

**Доказательства:** `docs/reports/90-t12-acceptance.md` (§2 таблица вердиктов, §3 факты, §3.10 добор), `tmp-agents/t12-90-status.json` (+`status2.json`), `tmp-agents/t12-90-log*.txt`, `tmp-agents/t12-90-sub-hdr.txt`, `tmp-agents/t12-90-setting.bin`, `tmp-agents/shots/t12-90-01-main.png`, trace `tmp-agents/trace-90.md`.

**Код не менялся**, коммитов/пушей нет (изменены только `docs/reports/90-t12-acceptance.md`, `docs/state/t12.md`, `tmp-agents/trace-90.md` + артефакты в `tmp-agents/`).
