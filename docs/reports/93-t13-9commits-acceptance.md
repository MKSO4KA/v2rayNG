# T13 — приёмка догона 9 коммитов upstream до `2.4.10` (этап 3, отчёт 93)

- Репозиторий: `E:\v2rayNG`, ветка **`clean-core-upstream-20261230`** @ **`cf7be38d`** (дерево чистое, запушено).
- Устройство: **`ca8fcf7`** (RMX2063, Android 11, часы UTC+3). `adb` = `E:\Android\Sdk\platform-tools\adb.exe -s ca8fcf7`.
- Цель: приёмка 9 коммитов upstream `49a17b3d..e20a08af` (тег `2.4.10`), AAR `3cb2f5d` (xray-core `v26.12.31`), версия `2.4.10` / vc `770`, новая настройка `pref_real_ping_timeout`, file picker `686dfd87` (частично).
- Код **не менялся**, коммитов и пушей не было (правило задания). Свои файлы: этот отчёт, `tmp-agents/trace-93.md`, `docs/state/t13.md` (§ «Этап 3 (отчёт 93)»).

> Время в отчёте — по часам устройства/логов (UTC в `logcat`/SmartPool; устройство MSK = UTC+3). Прогон начат 2026-12-31 ~18:43 MSK (15:43Z).

## 1. Подготовка

### 1.1 Состояние стенда на входе

- `adb devices` → `ca8fcf7	device`, Android 11.
- Установлено на входе: **2.4.9**, `com.v2ray.ang.fdroid` vc **5076901** (`lastUpdateTime=2026-12-31 11:25:00`), `com.v2ray.ang.tv` vc **4000769** (`11:28:29`), оба `minSdk=24 targetSdk=37`.
- После `install -r` оба приложения остановлены, VPN выключен: LISTEN-сокетов 10807/10808/29998 в `/proc/net/tcp{,6}` нет, foreground — `com.oppo.launcher`. Release `com.v2ray.ang` не запускался и не трогался. `tmp-agents/shots/` не чистился.

### 1.2 Что сделано (по шагам)

1. `git status --short` → пусто; `git log --oneline -3` → `cf7be38d` (T13 stage 2 report 92), `c9199462` (батч B), `1ed6af22` (батч A); `git -C AndroidLibXrayLite status --short` → пусто.
2. `make guard_aar` (только проверка, без сборки): `submodule HEAD` = `recorded pointer` = `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75` → `[OK] libv2ray.aar was built from 3cb2f5d…`.
3. `adb -s ca8fcf7 install -r` оба APK 2.4.10 (arm64-v8a): `Performing Streamed Install` → `Success` (×2). Новые `lastUpdateTime`: fdroid **2026-12-31 18:46:21**, tv **2026-12-31 18:46:24**; версии — vc **5077001** / **4000770**, `versionName=2.4.10`.
4. `app_ui.py --target com.v2ray.ang.fdroid focus` (после установки foreground был лаунчер) → `MainActivity`, `is_target=true`.
5. Скриншот главного экрана `tmp-agents/shots/t13-93-00-main-initial.png`; дамп: табы подписок `Default (0)`, `online_sub (224)`, `⚡ Smart Pool (0)`, `import sub (0)`; вкладка — профили `import sub`-подписки (🇸🇦 Saudi Arabia | TCP, 🇨🇦 Canada | TCP-1/2/3, XHTTP-1/2/3, Hysteria2-1/2/3 …).
6. `adb forward tcp:29998/10807/10808` → OK (вывод: `29998`, `10807`, `10808`).
7. VPN поднят через UI: `tap --desc "Запустить службу"` → tap `[972, 2266]` (узел `bounds 947,2241,997,2291`). Через 5–6 с дамп показывает `Подключено. Нажмите, чтобы проверить соединение.` + `desc='Остановить службу'`.

> Примечание: `app_ui.py shot` принимает путь **позиционным** аргументом (`shot <path>`), а `swipe` — направление позиционным (`swipe up --fraction 0.6`); `--path`/`--direction` не поддерживаются (ошибка argparse). Первые вызовы упали, затем использован корректный синтаксис — на результат не повлияло.

## 2. Вердикты

| # | Пункт | Вердикт | Доказательство (кратко) |
|---|-------|---------|--------------------------|
| 1 | Артефакты 2.4.10 | **ПОДТВЕРЖДЕНО** | `aapt2 dump badging`: fdroid `versionCode='5077001' versionName='2.4.10'`, tv `versionCode='4000770' versionName='2.4.10'`, оба `minSdkVersion:'24' targetSdkVersion:'37' compileSdkVersion='37'`; размеры: fdroid arm64-v8a **33 377 454 Б** (17:29:15), tv arm64-v8a **33 377 382 Б** (17:31:19), universal 79 069 323 / 79 069 251 Б; `versionCode = 770`, `versionName = "2.4.10"` в `V2rayNG/app/build.gradle.kts` |
| 2 | Сабмодуль / AAR | **ПОДТВЕРЖДЕНО** | `git -C AndroidLibXrayLite describe --tags` = `v26.12.31`, `rev-parse HEAD` = `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`, `git ls-tree HEAD AndroidLibXrayLite` = `160000 commit 3cb2f5d…`; `V2rayNG/app/libs/libv2ray.aar.commit` = `3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`; размер AAR **55 420 178 Б** (16:29:24); `make guard_aar` → `[OK]`; `hev-socks5-tunnel` = `74a76b9eca60f34b72f333f8664d353a0c9adf20` (2.21.0) без изменений |
| 3 | Установка и версия | **ПОДТВЕРЖДЕНО** | `install -r` → `Success` ×2; `dumpsys package`: fdroid `versionName=2.4.10 versionCode=5077001 lastUpdateTime=2026-12-31 18:46:21`, tv `versionName=2.4.10 versionCode=4000770 lastUpdateTime=2026-12-31 18:46:24`; UI «О приложении»: **`v2.4.10 (Lib v41, Xray-core v26.12.31)`** (`bounds 344,853,736,883`) + `com.v2ray.ang.fdroid`; скриншот `tmp-agents/shots/t13-93-01-about.png` |
| 4 | VPN / пул (`Overseas Auto`) | **ПОДТВЕРЖДЕНО** | VPN поднят через UI; `/status` → **200**, `pool={total:256, available:256, inCooldown:0, activeConnections:4, baselineLatencyMs:258}`, `standbys` **8**, `stash` **1**, `cold` **246**; SOCKS 10808 → **204**, SOCKS 10807 → **204**, HTTP 10807 → **204**; geoip 10807 → **RU** (`178.66.130.23`, Saint Petersburg, AS12389 Rostelecom) ≠ 10808 → **PL** (`135.126.47.60`, Warsaw, AS217994 RaiX Group); 10809 — нет; LISTEN: 259 сокетов = 10807 + 10808 + 29998 + **256** портов 30001…30256 = `pool.total`; `/log`: `built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 336,3 ms` (15:57:16Z), `scope='' regex=… raw=458 cand=309`; `EMPTY pool` 0, `invalid filter regex` 0, `FATAL` 0; лидер менялся: `Poland | Hysteria2-1` (30084) → **`Finland | Hysteria2-1` (30095)** в 16:00:16Z |
| 5 | Новая настройка real-delay timeout | **ПОДТВЕРЖДЕНО** | Settings → прокрутка до `Дополнительно`: поле `Время ожидания теста реальной задержки (секунды, по умолчанию: 12)` (`bounds 33,358,1047,448`) сразу под `Сервис проверки реальной задержки` + URL `https://www.gstatic.com/generate_204`; значение по умолчанию `0` (`bounds 33,456,47,486`); в MMKV `SETTING` до ввода ключа `pref_real_ping_timeout` **отсутствовал** (18 `pref_`-ключей); после ввода `3` и ОК поле показывает `3`, в MMKV `pref_real_ping_timeout` = `"3"` (смещение 3964, контекст `pref_real_ping_timeout\x02\x013`), ключей стало 19; скриншоты `t13-93-02-realtimeout-default.png`, `t13-93-03-realtimeout-3.png` |
| 6 | Delay test | **ПОДТВЕРЖДЕНО частично** | тест текущего соединения (нижняя полоса статуса MainScreen → `MainAction.TestCurrentServer` → `testCurrentServerRealPing()` → `CoreDelayTester`): `tap --index 180` (540,2279) → статус `Соединение установлено за 155 мс (PL) 135.126.47.60` (число, не −1), скриншот `tmp-agents/shots/t13-93-04-delaytest-result.png`. Реальный пинг **отдельного узла** и «все узлы» (`MainMoreMenuAction.TestAllRealPing` → `MainAction.TestRealAllServers`) живут только в меню ⋮ (`MainScreen.kt:236-237` из `MainImportMenu.kt:39-40`) — запрещено D-1 → **НЕ ПРОВЕРЕНО** |
| 7 | File picker (686dfd87) | **НЕ ПРОВЕРЕНО** | по коду: `MainActivity` — поле `files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })`, `importConfigLocal()` → `files.launch()`, `MainViewModel.importConfigFile(uri)` читает на `ioDispatcher`; `ScannerActivity.kt:39` — `FileChooserHelper(this, "image/*", …)` (MIME `image/*` сохранён). В UI путь: `Добавить профиль` (add button, `desc='Добавить профиль'`, bounds 899,149,949,199) → открылся `DropdownMenu` (`Импорт из QR-кода`, `Импорт из буфера обмена`, **`Импорт из файла`** bounds 585,469,802,507, `Добавить …`, `Синхронизация через Nearby`) → тап по `Импорт из файла` → `ok:false` `focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid` (guard обвязки; PopupWindow/menu → D-1). Меню закрыто разрешённым `am force-stop com.v2ray.ang.fdroid` + `focus`. Системный пикер и импорт файла не открывались → **НЕ ПРОВЕРЕНО**; пересоздание активности с открытым пикером — тоже |
| 8 | Регрессии | **ПОДТВЕРЖДЕНО частично** | **SP-1** SmartPool работает: `/status` 200, `pool.total=256`, лидер/8 standbys/stash/cold, `/log` `built multi-inbound config: nodes=256 …`; **T1 (10807)**: socks 204, http 204, geoip RU; **T8 (`/log`)**: 200, 4.5 МБ, `scope=… raw=458 cand=309`, `EMPTY pool`/`invalid filter regex`/`FATAL` = 0; **«О приложении»**: `v2.4.10 (Lib v41, Xray-core v26.12.31)`; **T10-обвязка** (статически): `scripts/ui/test_app_ui.py` → `Ran 103 tests … OK`; обновление подписки работает автоматически: `/log` `15:41:25Z WARN … [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула`, `/status subUpdate: cycle 14, attempts 25, blacklist 24`; таб `online_sub (224)` (было 196 в T12 — подписка выросла). **НЕ ПРОВЕРЕНО:** F4 (чёрный список/пул отдельно), T3 (паки — `routing.packs=0, rules=0` у текущего профиля), T11-12 (TV HomeScreen/фокус — TV не запускался), живость конкретных узлов пула через 3000x |
| 9 | Сборка/качество (диск) | **ПОДТВЕРЖДЕНО** | XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: **143** набора, `tests=883 failures=0 errors=0 skipped=1` (16:55:48); линт `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`: `0 errors, 287 warnings, 2 hints` (17:18:13); тулчейн не изменён: agp `9.4.1`, kotlin `2.4.20`, composeBom `2026.09.00`, gradle `9.8.0`, coil `3.6.3`, compileSdk/targetSdk `37`, minSdk `24` |
| 10 | Дерево / гит | **ПОДТВЕРЖДЕНО** | `git status --short` пуст; `git -C AndroidLibXrayLite status --short` пуст; указатель сабмодуля = `3cb2f5d`; `hev-socks5-tunnel` = `74a76b9e`; release `com.v2ray.ang` не запускался и не устанавливался (доказательство — см. §3.10) |

## 3. Факты

### 3.1 Артефакты (диск)

```
V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk   33 377 454 Б  17:29:15
                                        v2rayNG_2.4.10-fdroid_armeabi-v7a.apk   34 154 782 Б  17:29:10
                                        v2rayNG_2.4.10-fdroid_universal.apk     79 069 323 Б  17:29:16
                                        v2rayNG_2.4.10-fdroid_x86.apk           35 161 114 Б  17:29:19
                                        v2rayNG_2.4.10-fdroid_x86_64.apk        34 681 516 Б  17:29:18
V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.4.10_arm64-v8a.apk             33 377 382 Б  17:31:19
                                        v2rayNG_2.4.10_universal.apk            79 069 251 Б  17:31:18
                                        v2rayNG_2.4.10_armeabi-v7a.apk          34 154 714 Б  17:31:17
                                        v2rayNG_2.4.10_x86.apk                  35 161 046 Б  17:31:16
                                        v2rayNG_2.4.10_x86_64.apk               34 681 448 Б  17:31:16
```

```
aapt2 dump badging v2rayNG_2.4.10-fdroid_arm64-v8a.apk:
package: name='com.v2ray.ang.fdroid' versionCode='5077001' versionName='2.4.10' platformBuildVersionName='17' platformBuildVersionCode='37' compileSdkVersion='37'
minSdkVersion:'24'
targetSdkVersion:'37'
aapt2 dump badging v2rayNG_2.4.10_arm64-v8a.apk (tv):
package: name='com.v2ray.ang.tv' versionCode='4000770' versionName='2.4.10' platformBuildVersionName='17' platformBuildVersionCode='37' compileSdkVersion='37'
```

`V2rayNG/app/build.gradle.kts`: `versionCode = 770`, `versionName = "2.4.10"`, `compileSdk = 37`, `minSdk = 24`, `targetSdk = 37`.

### 3.2 Сабмодули / AAR

```
$ git -C AndroidLibXrayLite describe --tags        → v26.12.31
$ git -C AndroidLibXrayLite rev-parse HEAD          → 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
$ git ls-tree HEAD AndroidLibXrayLite               → 160000 commit 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75  AndroidLibXrayLite
$ git submodule status                              → 3cb2f5d… AndroidLibXrayLite (v26.11.9-11-g3cb2f5d); 74a76b9e… hev-socks5-tunnel (2.21.0)
$ cat V2rayNG/app/libs/libv2ray.aar.commit          → 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
$ (Get-Item V2rayNG/app/libs/libv2ray.aar).Length   → 55420178   (LastWriteTime 16:29:24)
$ make guard_aar:
  === [GUARD] AAR <-> AndroidLibXrayLite submodule ===
    submodule HEAD:   3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
    recorded pointer: 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
    [OK] libv2ray.aar was built from 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75.
```

### 3.3 Установка

```
$ adb -s ca8fcf7 install -r v2rayNG_2.4.10-fdroid_arm64-v8a.apk → Success
$ adb -s ca8fcf7 install -r v2rayNG_2.4.10_arm64-v8a.apk (tv)    → Success
$ dumpsys package com.v2ray.ang.fdroid | grep -E 'versionName|versionCode|lastUpdateTime'
    versionCode=5077001 minSdk=24 targetSdk=37
    versionName=2.4.10
    lastUpdateTime=2026-12-31 18:46:21
$ dumpsys package com.v2ray.ang.tv | grep …
    versionCode=4000770 minSdk=24 targetSdk=37
    versionName=2.4.10
    lastUpdateTime=2026-12-31 18:46:24
```

UI «О приложении» (nav drawer → `О приложении`, нажатие `{238, 888}`):
`i=19 text='v2.4.10 (Lib v41, Xray-core v26.12.31)' bounds=344,853,736,883`, `i=20 text='com.v2ray.ang.fdroid'`. Скриншот `tmp-agents/shots/t13-93-01-about.png`.

### 3.4 VPN и пул

- Включение: `tap --desc "Запустить службу"` → `tap: [972, 2266]`, затем дамп показывает `Подключено. Нажмите, чтобы проверить соединение.` и `desc='Остановить службу'`.
- `curl --noproxy '*' http://127.0.0.1:29998/status` → **HTTP 200**, `size=89300` (файл `tmp-agents/t13-93-status.json`).

```
pool:  {"total": 256, "available": 256, "inCooldown": 0, "activeConnections": 4, "baselineLatencyMs": 258}
leader: 🇵🇱 🎮 ♾️ Poland | Hysteria2-1   port 30084  lat 155  hysteria2  185.137.233.132
standbys (8):
    🇫🇮 🎮 ♾️ Finland | Hysteria2-1   30095 164
    🇮🇹 🎮 ♾️ Italy | Hysteria2-1     30057 199
    🇮🇹 🎮 ♾️ Italy | Hysteria2-2     30058 214
    🇳🇱 ♾️ Netherlands | gRPC-2       30035 219
    🇬🇧 🎮 ♾️ United Kingdom | Hysteria2  30050 238
    🇳🇱 🎮 ♾️ Netherlands | Hysteria2-3   30043 238
    🇳🇱 ♾️ Netherlands | XHTTP-3      30039 238
    🇵🇱 ♾️ Poland | gRPC-1            30075 240
stash (1):  🇯🇵 ♾️ Japan | TCP-2  30120
cold: 246 (порт 30001 … 30256)
probe: total 256, probed 256, unprobed 0, alive 107, dead 149, aliveRatio 0.42
subUpdate: cycle 14, attempts 25, blacklist 24
routing: packs 0, rules 0
```

SOCKS/HTTP (curl 8.x, `C:\Program Files\Git\mingw64\bin\curl.exe`):

```
curl --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204   → 204
curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204   → 204
curl --noproxy '*' -x http://127.0.0.1:10807 https://www.gstatic.com/generate_204 → 204
ipinfo через 10807 → {"ip":"178.66.130.23","city":"Saint Petersburg","country":"RU","org":"AS12389 PJSC Rostelecom"}
ipinfo через 10808 → {"ip":"135.126.47.60","city":"Warsaw","country":"PL","org":"AS217994 RaiX Group Limited"}
```

`/proc/net/tcp` + `/proc/net/tcp6` (LISTEN = `0A`):

```
listen count 259
dec: [10807, 10808, 29998, 30001, 30002, … ] … [30251, 30252, 30253, 30254, 30255, 30256]
has 10807 True | has 10808 True | has 29998 True | has 10809 False
30001+: 256  (= pool.total 256)
```

`/log` (`curl http://127.0.0.1:29998/log` → HTTP 200, 4 504 351 Б, файл `tmp-agents/t13-93-log.txt`):

```
2026-12-31T15:57:15.772Z INFO SmartPool[8283] SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)))…' raw=458 cand=309
2026-12-31T15:57:16.114Z INFO SmartPool[8283] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 336,3 ms
2026-12-31T15:57:16.235Z INFO SmartPool[8283] SmartPool: scope='' regex='…' raw=458 cand=309
2026-12-31T15:58:39.379Z INFO SmartPool[8283] SmartPool: active leader → '🇵🇱 🎮 ♾️ Poland | Hysteria2-1' (127.0.0.1:30084)
2026-12-31T15:58:39.384Z INFO SmartPool[8283] SmartPool: Active Ring calibrated, 17 alive. Leader: '🇵🇱 🎮 ♾️ Poland | Hysteria2-1' (155ms)
2026-12-31T15:59:31.504Z INFO SmartPool[8283] SmartPool: Active Ring calibrated, 9 alive. Leader: '🇵🇱 🎮 ♾️ Poland | Hysteria2-1' (172ms)
2026-12-31T16:00:16.288Z INFO SmartPool[8283] SmartPool: active leader → '🇫🇮 🎮 ♾️ Finland | Hysteria2-1' (127.0.0.1:30095)
2026-12-31T16:00:16.292Z INFO SmartPool[8283] SmartPool: Active Ring calibrated, 9 alive. Leader: '🇫🇮 🎮 ♾️ Finland | Hysteria2-1' (176ms)
2026-12-31T16:00:39.016Z INFO SmartPool[8283] SmartPool: Active Ring calibrated, 11 alive. Leader: '🇫🇮 🎮 ♾️ Finland | Hysteria2-1' (205ms)
```

Подсчёты по всему `/log` (4.5 МБ): `EMPTY pool` — **0**, `invalid filter regex` — **0**, `FATAL` — **0**; `Exception` — 77, все вида `WARN SmartPool[…]: ↩️ [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула` (штатное: прямой ответ от подписки отклонён → обновление через пул).

> `pool.total = 256`, `nodes=256` в конфиге, 256 LISTEN-портов 30001…30256 — совпадает с T12 (в T12: `nodes=256`, `raw=426 cand=278`; здесь `raw=458 cand=309` — число сырых узлов выросло, отфильтрованных 256; см. §5 про подписку `import sub`).

### 3.5 Новая настройка `pref_real_ping_timeout`

- Путь: `Settings` (nav drawer → `Настройки`) → прокрутка до секции `Дополнительно` (`Настройки режима` ниже).
- Поле: `Время ожидания теста реальной задержки (секунды, по умолчанию: 12)` — `TextView bounds=[33,358,1047,448]`, значение `0` — `[33,456,47,486]`, расположено **сразу под** `Сервис проверки реальной задержки` (`[33,240,581,254]`) и его URL `https://www.gstatic.com/generate_204` (`[33,262,443,292]`).
- MMKV до ввода (`cmd /c "adb exec-out run-as com.v2ray.ang.fdroid cat files/mmkv/SETTING > …bin"`): файл 1 048 576 Б, 18 ключей `pref_*` — среди них **нет** `pref_real_ping_timeout` (значение по умолчанию).
- Ввод: тап по полю (`tap --text "Время ожидания теста реальной задержки (секунды, по умолчанию: 12)"`, `tap: 540,403`) → диалог с `EditText text='0'` (`[135,919,945,1050]`), кнопки `Отмена` / `ОК`; `text 3 --into-text "0"` дал `03` (авто-дополнение к существующему «0»), сброшено двумя `key del` → `EditText text='3'`; `tap --text "ОК"`. Поле показывает `3` (`[33,456,47,486]`).
- MMKV после ввода: `len 1048576`, `pref_real_ping_timeout at 3964`, контекст `b'pref_real_ping_timeout\x02\x013\x1asmartpool_nodes_history_v1…'` (MMKV store string `"3"`), ключей стало **19** (`pref_delay_test_url`, `pref_hysteria_port_hopping_interval`, `pref_real_ping_timeout`).
- Скриншоты: `tmp-agents/shots/t13-93-02-realtimeout-default.png` (значение 0, дефолт), `tmp-agents/shots/t13-93-03-realtimeout-3.png` (значение 3).

### 3.6 Delay test

- Тест **текущего соединения**: нижняя полоса статуса в `MainScreen` (`MainBottomBar.kt:124` `.clickable(onClick = { onAction(MainAction.TestCurrentServer) })`) → `MainActivity.handleLayoutTestClick()` → `mainViewModel.testCurrentServerRealPing()` (только при `isRunning`) → `CoreDelayTester` → `coreController.measureDelay(url, SettingsManager.getRealPingTimeout())`.
  - Узел полосы в дампе — невидимый semantics-узел `i=181` (`bounds 0,0,0,0`, `text/desc='Подключено.\nНажмите, чтобы проверить соединение.'`), кликабелен контейнер `i=180` (`android.view.View`, `clickable=true`, `bounds 0,2266,1080,2292`).
  - `tap --index 180` → `tap: {540, 2279}`, `ok:true`, foreground остался `com.v2ray.ang.fdroid`.
  - Результат через ~1–2 с в том же узле: `i=181 t='Соединение установлено за 155 мс (PL) 135.126.47.60'` (то же в `desc`, `bounds 0,0,0,0`) — **число 155 мс, не −1**; страна/IP совпадают с geoip через 10808 (`PL 135.126.47.60`). Скриншот `tmp-agents/shots/t13-93-04-delaytest-result.png`.
- Реальный пинг **одного узла** / «все узлы» (`Test real delays`, `title_real_ping_all_server`): `MainImportMenu.kt:39-40` `MainMoreMenuAction.TestAll` / `TestAllRealPing`, обработка в `MainScreen.kt:236-237` → `MainAction.TestAllServers` / `TestRealAllServers` → `MainViewModel.testAllRealPing(onlyTcp)`. Оба пункта живут в меню **⋮** (`Дополнительные параметры`, `desc`, bounds 998,149,1048,199) — по D-1 не открывалось → **НЕ ПРОВЕРЕНО**.
- Учитывая поведение ядра `5b5a1dd` (`continue` → `break`), одиночный `−1` при ошибке вероятнее; в данном прогоне тест вернул 155 мс (ошибки не было).

### 3.7 File picker (686dfd87)

- Код (проверено на диске, без изменений):
  - `ui/main/MainActivity.kt` — `files = FileChooserHelper(this, onFileSelected = { mainViewModel.importConfigFile(it) })`, `MainAction.ImportConfigLocal -> importConfigLocal()` → `files.launch()`;
  - `ui/main/MainViewModel.kt` — `importConfigFile(uri)` читает файл на `ioDispatcher` и вызывает `importBatch(...)` в `launchLoading`;
  - `ui/ScannerActivity.kt:39` — `private val files = FileChooserHelper(this, "image/*", onFileSelected = { uri -> decodeQRCodeFromImage(uri) })`, `showFileChooser()` → `files.launch()` (MIME `image/*` сохранён);
  - `ui/base/HelperBaseComponentActivity.kt` — `launchFileChooser`/`launchCreateDocument` удалены (остались permissions/QR);
  - `helper/FileChooserHelper.kt` — лаунчер в инициализаторе поля, обработчик в конструкторе, `mimeType: String = "*/*"`.
- UI-путь (проверено фактически):
  - `tap --desc "Добавить профиль"` (add button, `bounds 899,149,949,199`, tap `{924, 174}`) → открылся **`DropdownMenu`** (PopupWindow) со списком: `Импорт из QR-кода` (585,271,825,309), `Импорт из буфера обмена` (585,370,915,408), **`Импорт из файла`** (585,469,802,507), `Добавить VMess/VLESS/Shadowsocks/SOCKS/HTTP/Trojan/WireGuard/Hysteria2/MASQUE`, `Add [Smart Pool]`, `Синхронизация через Nearby`.
  - `tap --text "Импорт из файла"` → **`ok:false`**, `app_ui.py: focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid (tap)` — guard обвязки отказал (PopupWindow, `mCurrentFocus=None`), **тап не был отправлен**; `dump` при этом работал (`safe=False`, 29 узлов меню).
  - `key back` тоже `ok:false`, `focus_mismatch: mCurrentFocus=None`.
  - Меню закрыто разрешённым `adb shell am force-stop com.v2ray.ang.fdroid` + `app_ui focus` → `MainActivity`, `safe_to_tap=true`. (force-stop остановил VPN, он поднят заново через UI — см. §6.)
- Итог: системный пикер (`ACTION_OPEN_DOCUMENT`) не открывался, импорт конфига из файла и QR из картинки на устройстве **НЕ ПРОВЕРЕНЫ** (путь требует тапа внутри PopupWindow → D-1). Пересоздание активности с открытым пикером — тоже НЕ ПРОВЕРЕНО.

### 3.8 Регрессии (кратко)

- **SP-1 (SmartPool):** `/status` → 200 (`pool.total=256`, `available=256`, `inCooldown=0`, `activeConnections=4`, `baselineLatencyMs=258`), `standbys` 8, `stash` 1, `cold` 246, `probe alive=107/dead=149` из 256; `/log` `built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 336,3 ms` (15:57:16Z, PID 8283 после установки). **ПОДТВЕРЖДЕНО.**
- **Пул не сводится к одному лидеру:** `/log` ротация лидера: `15:58:39Z active leader → Poland | Hysteria2-1 (30084)` → `16:00:16Z active leader → Finland | Hysteria2-1 (30095)` → `16:31:11Z → Netherlands | Hysteria2-1 (30041)` → `16:31:37Z → Finland | Hysteria2-2 (30096)`; `standbys` 8 живых разных стран; `cold` 246; `stash` рос 1 → 19; `Active Ring calibrated, 8…17 alive`. **ПОДТВЕРЖДЕНО.**
- **T1 (10807):** socks 204, http 204, geoip RU (178.66.130.23, Saint Petersburg, Rostelecom). **ПОДТВЕРЖДЕНО.**
- **T8 (`/log`):** HTTP 200, 4 504 351 Б; `scope='' regex='^(?!.*{flag:RU})…' raw=458 cand=309`; `EMPTY pool` 0, `invalid filter regex` 0, `FATAL` 0; `Exception` 77 — все `[SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула` (штатно). **ПОДТВЕРЖДЕНО.**
- **Обновление подписки (авто):** `subUpdate: cycle 14, attempts 25, blacklist 24`; `15:41:25Z WARN … [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула`; таб `online_sub (224)` (в T12 было 196 — подписка изменилась снаружи, не регресс; `raw` 426→458, `cand` 278→309, но в конфиг идёт 256 после фильтров/blacklist).
- **T3 (паки):** `routing: packs 0, rules 0` у текущего профиля → проверять нечего (`T3-паков` в профиле нет). **НЕ ПРОВЕРЕНО** (недостижимо в этом профиле).
- **F4 (чёрный список/пул):** отдельно не проверялся (в `/log` видно `subUpdate.blacklist 24`). **НЕ ПРОВЕРЕНО.**
- **T10-обвязка (негативы):** `C:\Python314\python.exe scripts\ui\test_app_ui.py` → `Ran 103 tests in 8.533s — OK` (включая негатив-тесты `bad_args`/`key_not_allowed`). **ПОДТВЕРЖДЕНО** (статически; на устройстве негатив-кейсы не вызывались — не требовалось).
- **T11-12 (TV):** TV-приложение `com.v2ray.ang.tv` установлено 2.4.10 (`vc 4000770`), процесс жив (`pid 19919`), но `dumpsys activity services` показывает для tv только `androidx.work.multiprocess.RemoteWorkManagerService` — VPN-служба TV **не запущена**. HomeScreen/фокус не проверялись (TV не запускался через UI) → **НЕ ПРОВЕРЕНО**.
- **«О приложении»:** `v2.4.10 (Lib v41, Xray-core v26.12.31)` — **ПОДТВЕРЖДЕНО** (§3.3).


### 3.9 Сборка / качество (диск)

```
V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml: 143 файла; tests=883 failures=0 errors=0 skipped=1  (LastWriteTime 16:55:48)
V2rayNG\app\build\reports\lint-results-fdroidDebug.txt:line 1199: "0 errors, 287 warnings, 2 hints"  (17:18:13)
toolchain (V2rayNG\gradle\libs.versions.toml): agp = "9.4.1", kotlin = "2.4.20", composeBom = "2026.09.00", coil = "3.6.3"
        gradle-wrapper.properties: gradle-9.8.0-bin.zip
        build.gradle.kts: compileSdk = 37, minSdk = 24, targetSdk = 37
```

### 3.10 Гит / дерево

```
$ git status --short                       → (пусто)
$ git log --oneline -3                     → cf7be38d, c9199462, 1ed6af22
$ git -C AndroidLibXrayLite status --short → (пусто)
$ git ls-tree HEAD AndroidLibXrayLite      → 160000 commit 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75
$ git submodule status                     → 3cb2f5d… AndroidLibXrayLite; 74a76b9e… hev-socks5-tunnel (2.21.0)
```

Release `com.v2ray.ang`: не устанавливался, не запускался, `install -r` применялся только к `com.v2ray.ang.fdroid` и `com.v2ray.ang.tv`.

## 4. Дефекты

**Подтверждённых дефектов приёмки T13 (2.4.10) на устройстве не выявлено.** Все проверенные блоки (артефакты, AAR/сабмодуль, установка/версия, VPN/SmartPool 256 нод, новая настройка `pref_real_ping_timeout`, тест текущего соединения, статика) прошли.

Наблюдения (не дефекты; как в отчёте 90 — «Н-…»):

- **Н-1. Меню «Добавить профиль» и меню ⋮ — PopupWindow/DropdownMenu → `mCurrentFocus=None`.** Обвязка `app_ui.py` (guard `mCurrentFocus == pkg`) отказывает в тапе (`ok:false focus_mismatch`), а `dump` при этом работает и показывает пункты меню. Следствие: пункты `Импорт из файла` (проверка file picker `686dfd87`) и `Test all real delays` (реальный пинг всех узлов) на устройстве недостижимы в рамках D-1. Это ограничение обвязки/правил, а не приложения; на решение владельца: разрешить ли точечно тап по пункту DropdownMenu для проверки file picker (сейчас D-1 запрещает).
- **Н-2. `title_pref_real_ping_timeout` в поле показывает «0» как значение по умолчанию.** В MMKV ключ `pref_real_ping_timeout` появляется только после явного ввода (до ввода — 18 `pref_`-ключей, после — 19). Поведение соответствует `SettingsManager.getRealPingTimeout()` (`?: 0L`) и ядру (`<=0 → 12 с`). Не дефект.
- **Н-3. `SubUpdate` в `/log` пишет WARN `Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула` каждый час** (77 строк `Exception` за сутки) — это штатный фолбэк обновления подписки через ноды пула (обновление при этом проходит: `cycle 14, attempts 25`). Не регресс.
- **Н-4. Таб `online_sub (224)` вместо 196 из T12** — подписка изменилась снаружи (свежие данные); в конфиг SmartPool идёт 256 нод после фильтров (`raw=458 cand=309`). Не регресс.
- **Н-5. `app_ui.py shot`/`swipe` — нестандартные сигнатуры** (`shot <path>` позиционно, `swipe <direction> [--fraction]`); `--path`/`--direction` дают argparse error. Учтено при прогоне; на вердикты не влияет.

## 5. Не проверено

| Что | Почему |
|-----|--------|
| Реальный пинг одного узла / «все узлы» (`Test real delays`) | `MainMoreMenuAction.TestAllRealPing` — только в меню ⋮ (`MainScreen.kt:237`), запрещено D-1 |
| File picker: импорт конфига из файла (`MainActivity` → `Импорт из файла` → системный пикер) | пункт находится в `DropdownMenu` (PopupWindow): `tap` → `ok:false focus_mismatch: mCurrentFocus=None` (guard), D-1 |
| QR из картинки (`ScannerActivity`, `FileChooserHelper(this, "image/*", …)`) | требует открытия `ScannerActivity` (пункт `Импорт из QR-кода` тоже в DropdownMenu) → недостижимо; MIME `image/*` подтверждён только по коду (`ScannerActivity.kt:39`) |
| Пересоздание активности с открытым пикером (поворот/смена темы) | пикер не открывался (см. выше) |
| F4 (чёрный список/пул отдельно), T3 (паки) | F4 отдельно не гонялся; у профиля `routing.packs=0, rules=0` |
| T11-12 (TV HomeScreen, фокус, пульт) | TV через UI не запускался; проверено только: установлен 2.4.10 vc 4000770, VPN-служба TV не запущена (`dumpsys activity services`: только `RemoteWorkManagerService`) |
| Обновление подписки вручную (кнопка refresh) | не нажималось; авто-цикл работает (`subUpdate cycle 14 attempts 25`) |
| Живость отдельных узлов через порты 3000x (curl по каждому) | не требовалось чек-листом; проверено косвенно (`/status`: 256 available, 107 alive) |

## 6. Состояние стенда после прогона и уборка

Выполнено:

- `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all` → `--list` пусты (проверено).
- VPN fdroid поднят через UI (`tap --desc "Запустить службу"` → `{972,2266}`; статус `Подключено. / Нажмите, чтобы проверить соединение.`, `desc='Остановить службу'`).
- `pref_real_ping_timeout` возвращён в **0** через UI (Settings → поле → диалог `3` → `key end` + 2×`key del` + `text 0` → `ОК` → поле показывает `0`). В MMKV `SETTING` актуальная запись — по смещению **490662**: `pref_real_ping_timeout\x02\x010` (старая запись `"3"` на 3908 перекрыта; MMKV appends).
- `pref_home_screen_enabled` = `\x01\x00` (**false**), `pref_proxy_sharing_enabled` = `\x01\x00` (**false**), `pref_hysteria_port_hopping_interval` = `30` (MMKV `SETTING`, смещения 2676 / 2647 / 2703).
- Release `com.v2ray.ang` не устанавливался и не запускался; `tmp-agents/shots/` не чистился.

Фактическое состояние на конец прогона (устройство `ca8fcf7`, часы 19:5x MSK = 16:5x UTC):

| Параметр | Значение |
|---|---|
| foreground | `com.v2ray.ang.fdroid` / `com.v2ray.ang.ui.main.MainActivity`, `safe_to_tap=true` |
| fdroid | 2.4.10, vc **5077001**, `lastUpdateTime 2026-12-31 18:46:21`; pid 22195 |
| tv | 2.4.10, vc **4000770**, `lastUpdateTime 18:46:24`; pid 19919; **VPN tv — выкл** (службы VPN у tv нет) |
| VPN fdroid | **вкл**, пул `Overseas Auto` (таб `⚡ Smart Pool (0)` / профиль пула) |
| LISTEN | 259 = 10807 + 10808 + 29998 + 256 портов 30001…30256 |
| `/status` (финал, `tmp-agents/t13-93-status-final.json`) | 200; `pool.total=256, available=256, inCooldown=0, activeConnections=2, baselineLatencyMs=227`; лидер `🇺🇸 🎮 ♾️ USA | Hysteria2-3` (30022, 349 ms); `standbys 8`, `stash 19`, `cold 228` |
| `pref_real_ping_timeout` | `0` |
| `pref_home_screen_enabled` / `pref_proxy_sharing_enabled` | `false` / `false` |
| `pref_hysteria_port_hopping_interval` | `30` |
| forward / reverse | сняты (списки пусты) |
| скриншоты | `tmp-agents/shots/t13-93-00-main-initial.png`, `-01-about.png`, `-02-realtimeout-default.png`, `-03-realtimeout-3.png`, `-04-delaytest-result.png` (все сохранены) |
| прочее | `tmp-agents/t13-93-status.json`, `t13-93-status-final.json`, `t13-93-log.txt`, `t13-93-log2.txt`, `t13-93-ip-10807.json`, `t13-93-ip-10808.json`, `t13-93-setting-*.bin` — артефакты прогона (можно удалить) |

## 7. Состояние для следующего агента

- **Ветка/дерево:** `clean-core-upstream-20261230` @ `cf7be38d`, дерево чистое, не коммитилось и не пушилось (только отчёт 93, trace-93, state t13). Указатель сабмодуля `3cb2f5d`, `hev-socks5-tunnel` `74a76b9e`, AAR `55 420 178 Б`.
- **Вердикты T13 (этап 3, отчёт 93):** ПОДТВЕРЖДЕНО — пп. 1 (артефакты 2.4.10, vc 5077001/4000770, minSdk 24 / targetSdk 37), 2 (сабмодуль/AAR/guard_aar), 3 (установка, `lastUpdateTime` 18:46:21/18:46:24, «О приложении» = `v2.4.10 (Lib v41, Xray-core v26.12.31)`), 4 (VPN/пул: 256 нод, лидер ротируется Poland→Finland→Netherlands, standbys 8, 204 на 10808/10807 socks/http, geoip RU≠PL, LISTEN 259), 5 (`pref_real_ping_timeout`: поле под «Сервисом проверки реальной задержки», по умолчанию ключа нет/«0», ввод 3 → MMKV 19-й ключ = `"3"`, возвращено в 0), 9 (XML 143/883/0/0/1, линт 0/287/2 hints, тулчейн не изменён), 10 (дерево/сабмодули чисты, release не тронут). ПОДТВЕРЖДЕНО частично — п. 6 (тест текущего соединения: `Соединение установлено за 155 мс (PL) 135.126.47.60`; пинг узла/«все узлы» — только ⋮ = D-1) и п. 8 (SP-1, T1, T8, T10-статически, авто-обновление подписки; F4/T3/T11-12 нет). НЕ ПРОВЕРЕНО — п. 7 (file picker `686dfd87`: путь через DropdownMenu `mCurrentFocus=None` → guard, D-1) и перечисленное в §5.
- **Дефекты:** подтверждённых нет; наблюдения Н-1…Н-5 в §4 (главное — Н-1: пункты DropdownMenu недоступны обвязке при D-1; нужно решение владельца, если file picker надо проверить на устройстве).
- **Что осталось проверить (если владелец снимет D-1 точечно для DropdownMenu):** `Импорт из файла` → системный пикер → выбор файла → `importConfigFile(uri)`; `ScannerActivity` `image/*`; `Test all real delays` / пинг одного узла; пересоздание активности с пикером. Требуется негатив/позитив, файл конфига положить на устройство (`/sdcard/Download`, без секретов из `docs/sub.md`).
- **Стенд:** как в таблице §6 — fdroid foreground, VPN вкл (пул `Overseas Auto`, 256 listen-портов), TV VPN выкл, `pref_real_ping_timeout=0`, флаги false/false, пробросы сняты, скриншоты в `tmp-agents/shots/`. Можно продолжать приёмку/следующий шаг без перенастройки стенда.
- **Скрипты/обвязка:** `scripts/ui/app_ui.py` — рабочие сигнатуры: `shot <path>`, `swipe <direction> [--fraction N]`, `tap --text|--contains|--desc|--id|--index`, `text <value> [--into-text X]`, `key <name>`, `dump [--limit N] [--all]`; `scripts/ui/test_app_ui.py` = 103 OK.

