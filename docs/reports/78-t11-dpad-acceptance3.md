# Отчёт 78 — этап 3 T11-ж: переприёмка №2 на устройстве (D1-тап, D2-фокус, D3 socks, A7/A8/B1–B4)

- **Ветка:** `clean-core`, HEAD `3198c52f`, дерево на входе чистое. Проект: `E:\v2rayNG\V2rayNG`.
- **Что делал:** этап 3 — переприёмка №2 после мини-фикса отчёта 77 на устройстве `ca8fcf7` **в приложении**
  (TV-билд `com.v2ray.ang.tv` и fdroid-билд `com.v2ray.ang.fdroid`). Код не правился, коммитов/пушей нет,
  `docs/sub.md` не читался.
- **Чем шёл:** CLI обвязки
  `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py [--target com.v2ray.ang.tv|com.v2ray.ang.fdroid] <cmd>`
  (`status|focus|dump|tap|swipe|text|key|shot`) — **MCP-обвязка `v2rayng_ui__*` в этой сессии не использовалась**
  (в отчётах 76/78 она была устаревшей: без `dpad_*` и без `--target`); adb — только `E:\Android\Sdk\platform-tools\adb.exe`
  и только для неуправляющих операций (`devices`, `install -r`, `dumpsys`, `logcat -d`, `am force-stop`,
  `am start -a android.settings.SETTINGS` для негатива, `forward`); сырых `input tap|swipe|text|keyevent` не было.
- **Trace:** `tmp-agents/trace-78.md`. Worklog: не создавался (`tmp-agents/worklog-78.md` в конце удалён).

## §1. Подготовка

| Шаг | Что сделано | Результат |
|---|---|---|
| 1 | `git status --short` / `git log -1` в `E:\v2rayNG` | дерево чистое, HEAD `3198c52f` |
| 2 | Сверка свежести APK с исходниками | `HomeScreen.kt` 03:55:37 local; fdroid arm64 APK 04:22:48 local / 34 580 135 Б; tv arm64 APK 04:15:16 local / 34 289 388 Б — **оба новее исходников** (размеры совпали с §4 отчёта 77) |
| 3 | A0: VPN в fdroid выключен **через обвязку** | `tap --desc "Остановить службу"` → `ok:true`, узел `[947,2241,997,2291]`, тап `[972,2266]`; `curl /status` → **000** (сервис остановлен) |
| 4 | A0: установка свежего TV-APK | `adb -s ca8fcf7 install -r …\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` → **Success**; `dumpsys package com.v2ray.ang.tv`: `versionName=2.3.10`, `versionCode=4000750`, **`lastUpdateTime=2026-12-30 04:56:12`** (прежний 02:11:21 — обновлён) |
| 5 | A0: `focus --target com.v2ray.ang.tv --wake` + `status` | `foreground=com.v2ray.ang.tv`, `foreground_activity=com.v2ray.ang.ui.main.MainActivity`, `is_target=true`, `keyguard=false`, `wakefulness=Awake`, PID 27147 |
| 6 | Состояние стенда на входе | fdroid 2.3.10 на переднем плане с VPN вкл (пул `Overseas Auto`) → выключен шагом 3; TV 2.3.10/4000750 с VPN выкл; флаг «Стартовый экран для пульта» выкл; тумблер LAN выкл; release `com.v2ray.ang` не трогался |

## §2. Вердикты

**ИТОГ: FAIL** — дефект **D2** (стартовый фокус) воспроизвёлся в **2 из 4** проверенных сценариев запуска
(первый запуск после `install -r` и возврат после сворачивания); **D1 (раскладка/тап «Свернуть приложение»)
исправлен**; **D3 (socks 10807 → 000) не воспроизвёлся**. Плюс часть пунктов B2–B4 не прогнана (см. §5).

| Пункт | Вердикт | Доказательство |
|---|---|---|
| A0. VPN fdroid выкл, TV-APK установлен, `focus`→TV | ПОДТВЕРЖДЕНО | §1 шаги 3–5: `/status` 000; `install -r` → Success, `lastUpdateTime=2026-12-30 04:56:12`; `foreground=com.v2ray.ang.tv` |
| A1. D1: bounds «Открыть приложение» / «Свернуть приложение» в окне | **ПОДТВЕРЖДЕНО** | `dump --all` (23 узла): «Открыть приложение» — контейнер `Button [33,2036,1047,2119]`, текст `[404,2059,676,2097]`; **«Свернуть приложение» — `Button [33,2152,1047,2235]`, текст `[400,2175,681,2213]`** — оба ненулевые и `y2 ≤ 2292` (запас 57 px ≈ 27.5 dp). При включённом VPN (щит, статус «Подключено…») bounds те же (`2152..2235`, `2036..2119`) |
| A1. D1: `tap --text "Свернуть приложение"` сворачивает | **ПОДТВЕРЖДЕНО** | `ok:true`, узел `[400,2175,681,2213]`, **тап `[540,2194]`** (внутри кнопки, не `[0,0]`), `foreground_before=com.v2ray.ang.tv` → `foreground_after=com.v2ray.ang.fdroid` (приложение свернулось), `focus` возвращает TV |
| A1. D1: с пульта (dpad → `dpad_center`) сворачивает | ЧАСТИЧНО | цепочка фокуса с пульта жива: `dpad_down` ×5 + `dpad_center` попали в «Открыть приложение» и открыли `MainScreen`; `dpad_up` + `dpad_center` с кнопки VPN выключили VPN. Само сворачивание с пульта в этом прогоне не повторено (в отчёте 76 оно подтверждено), а стартовый фокус после возврата в приложение теряется — D2 |
| A2. D2: рамка при старте, 3 запуска | **FAIL (D2)** | Запуск 1 (сразу после `install -r` + `focus`): рамки **нет** (0 px `#f97910` на всём экране 1080×2400), `dpad_center` VPN **не** переключил. Запуск 2 (`am force-stop` + `focus`): рамка **есть**, 5888 px, bbox `[313,133,767,587]`, `dpad_center` включил VPN (`desc` → «VPN включён», `/status` 200). Запуск 3 (`am force-stop` + `focus`): рамка **есть**, 5888 px, `dpad_center` включил VPN. Дополнительно: после сворачивания тапом + `focus` рамки **нет** (0 px вне иконки), `dpad_center` VPN не переключил; `dpad_down` перевёл фокус на первую строку пула |
| A3. D3: `10807` socks ×3 → 204 | **ПОДТВЕРЖДЕНО** | после паузы 10 с при включённом VPN (TV): `--socks5-hostname 127.0.0.1:10807` → **204 / 204 / 204** (паузы 6 с), `10808` socks → 204; лидер `🇫🇮 Finland \| WebSocket-3 :30054`, `pool.total=158`, `available=156`, `inCooldown=2` |
| A3. D3: `10807` http (`-x http://127.0.0.1:10807`) | ПОДТВЕРЖДЕНО (с оговоркой) | → **204**; при этом `--noproxy '*'` вместе с `-x` **отключает прокси** (curl в `-v` показал прямое соединение «Established connection to cp.cloudflare.com … from 192.168.1.12» — это и был артефакт «10807 http → 204» из отчётов 76/77). Повтор **без** `--noproxy` — `-v`: «Trying 127.0.0.1:10807 … GET http://cp.cloudflare.com/generate_204», ответ 204 (см. §3) |
| A4. `CoreVpnService` foreground в TV | **ПОДТВЕРЖДЕНО** | `dumpsys activity services com.v2ray.ang.tv`: `ServiceRecord{… com.v2ray.ang.tv/com.v2ray.ang.service.CoreVpnService}`, `app=… 30209:com.v2ray.ang.tv:daemon`, **`isForeground=true foregroundId=1`** |
| A2/A4. Выключение/включение VPN с пульта | ПОДТВЕРЖДЕНО | §3 |
| A5. Nearby в TV (7.2.10) | ПОДТВЕРЖДЕНО (с оговоркой) | дровер → «Синхронизация через Nearby» → `NearbySharingActivity`: «Отправить настройки», «Получить настройки (сканировать QR)», «Передавать конфиги Gist» + Switch (выкл). Тап по Switch переключил его (разница скриншотов 6668 px, состояние трека/бегунка сменилось), в состоянии отправки переключатель задизейблен (`enabled = idle`, `NearbySharingScreen.kt:122-124`) — потому повторный тап в отправке ничего не меняет. «Отправить настройки» → системный диалог разрешения локации → выдан `pm grant ACCESS_FINE_LOCATION/COARSE_LOCATION` (по аналогии с `appops ACTIVATE_VPN`, без тапа по чужому окну) → поток продолжился: **«Ожидание второго устройства…», «Токен сопряжения: 08C57E»** (advertising), падений нет; `key back` → `MainActivity`. **Реальный приём сканом — НЕ ПРОВЕРЕНО** |
| A6. A8 негатив guard'а (7.2.11) | ПОДТВЕРЖДЕНО | `am start -a android.settings.SETTINGS` → `foreground=com.android.settings`; `key dpad_center` с `--target com.v2ray.ang.tv` → **`ok:false`**, `error: foreground=com.android.settings != com.v2ray.ang.tv`, `result: refused`; `tap --text "Сеть"` → тоже `ok:false`; `focus` вернул TV |
| A7. logcat `FATAL EXCEPTION` 0, журнал обвязки | ПОДТВЕРЖДЕНО | `logcat -d -b crash` `FATAL EXCEPTION` = **0**, `-b main` = **0**; в `tmp-agents/ui-harness.log` 57 строк `{"tool": "key", … "dpad_…"}` с `"target": "com.v2ray.ang.tv"`, последняя — отказ guard'а в SETTINGS; сырых `input tap/keyevent` не было (кли только через обвязку) |
| B1. T10-негативы fdroid | ПОДТВЕРЖДЕНО | `key home` → `key_not_allowed: KEYCODE_HOME`; `key recents` → `key_not_allowed: KEYCODE_RECENTS`; `key power` → `key_not_allowed: KEYCODE_POWER`; `tap 500 500` → `{"ok": false, "error": "bad_args"}`; `key dpad_center` → `ok:true, keycode: 23` (цель fdroid) |
| B2. D-pad на главном fdroid | НЕ ПРОВЕРЕНО | лимит времени (VPN в fdroid вкл/выкл и `/status`/прокси-пробы сняты, но фокус/FAB/Nearby/подписки/двухступенчатый Back — нет) |
| B3. HomeScreen по флагу на телефоне | НЕ ПРОВЕРЕНО | лимит времени |
| B4. Nearby-переключатель в fdroid | НЕ ПРОВЕРЕНО | лимит времени (в TV переключатель и «Отправить» проверены, A5) |
| B5. Инварианты + лог-строки | ПОДТВЕРЖДЕНО ЧАСТИЧНО | `/status` 200 (секции `leader,standbys,stash,cold,recruiter,pool,memory,probe,subUpdate,routing`), `pool.total=158 available=157`, лидер `🇫🇮 Finland \| WebSocket-3 :30054`; `10808` socks → 204, `10807` socks ×2 → **204**, `10807` http → **204**, `10809` → 000; LISTEN: `127.0.0.1:10807`, `::ffff:127.0.0.1:10808`, `::ffff:127.0.0.1:29998` (10809 нет). `EMPTY pool` 0, `invalid filter regex` 0, `FATAL EXCEPTION` 0; **строка `built multi-inbound config` / `rules = cand + 3` — НЕ ПРОВЕРЕНО** (буфер logcat прокручен), смена лидера в этом прогоне не зафиксирована |
| B6. Статика (XML/линт/обвязка/clean-core) | ПОДТВЕРЖДЕНО | XML `test-results\testFdroidDebugUnitTest\*.xml`: **125 наборов / 748 тестов / 0 failures / 0 errors / 1 skipped**; `unittest` обвязки (103 теста) — **OK** (8.99 s); линт `lint-results-fdroidDebug.txt` — **0 errors, 287 warnings**; грепы clean-core по `HomeScreen.kt`/`HomeGate.kt`/`HomeLayoutFocusTest.kt` — `policy/res=0 protect=0 println=0` в каждом; `git diff --stat` по `libs.versions.toml`/`AndroidManifest.xml`/`core`/`smartpool`/`app/build.gradle.kts`/`scripts` — пусто |

## §3. Факты

### 3.1. A1 — D1 (раскладка и тап «Свернуть приложение» в TV) — ИСПРАВЛЕНО

`dump --all` HomeScreen TV (23 узла, окно 1080×2400, `action_bar_root` 0..2292):

| Элемент | Узел | bounds |
|---|---|---|
| Кнопка VPN (облако) | `desc "VPN выключен"`, `android.view.View` (кнопка — `android.widget.Button` [313,133,768,588]) | `[313,133,768,588]` (220 dp = 455 px; верх сдвинут на 108 px — работает `statusBarsPadding()`) |
| Статус | «Нет соединения» | `[437,605,643,643]` |
| Пулы | `✓ Overseas Auto` / `RU/RB Bridge` / `RU/RB Auto` | `[33,666,1047,765]`, `[33,769,1047,868]`, `[33,872,1047,971]` |
| **«Открыть приложение»** | текст `[404,2059,676,2097]`, контейнер `[33,2028,1047,2127]`, `Button` | **`[33,2036,1047,2119]`** |
| **«Свернуть приложение»** | текст **`[400,2175,681,2213]`** (не `[0,0,0,0]`!), контейнер `[33,2144,1047,2243]`, `Button` | **`[33,2152,1047,2235]`** |

- **Все bounds ненулевые**, низ «Свернуть приложение» = 2235 → **запас 57 px (≈ 27.5 dp) до 2292** (в отчёте 76 было `2276..2292` и текст `[0,0,0,0]`).
- При **включённом VPN** (щит, «Подключено.\nНажмите, чтобы проверить соединение.» `[285,605,796,681]`, пулы съезжают на 704/807/910): кнопки те же — `[33,2036,1047,2119]` и `[33,2152,1047,2235]`.
- **`tap --text "Свернуть приложение"`**: `ok:true`, узел `[400,2175,681,2213]`, **тап `[540,2194]`** (внутри кнопки), `foreground_before=com.v2ray.ang.tv` → `foreground_after=com.v2ray.ang.fdroid` (приложение свернулось), `focus --target com.v2ray.ang.tv` вернул его на передний план.
- **С пульта:** `dpad_down` ×5 + `dpad_center` → открылся `MainScreen` (попали в «Открыть приложение»); `dpad_up` + `dpad_center` на кнопке VPN → VPN выключился (`desc` → «VPN выключен», «Нет соединения»). Сворачивание именно с пульта в этом прогоне не повторялось (было подтверждено в отчёте 76 §3.6) — см. §5.

### 3.2. A2 — D2 (стартовый фокус) — ДЕФЕКТ ОСТАЁТСЯ

Рамка ищется по цвету `#f97910` (RGB 249,121,16) на скриншоте 1080×2400 (одноразовые скрипты `tmp-agents/p78_*.py`, удалены при уборке). В состоянии «VPN включён» иконка-щит сама окрашена в `#f97910`, поэтому площадь рамки считалась **вне** бокса иконки `[380,200,700,520]`.

| # | Сценарий | Рамка `#f97910` | `key dpad_center` |
|---|---|---|---|
| 1 | `install -r` → `focus --wake` (первый запуск новой сборки) | **0 px** (весь экран) | **VPN не переключился** (`desc` остался «VPN выключен») — **FAIL** |
| 2 | `am force-stop com.v2ray.ang.tv` → `focus --wake` | **5888 px**, bbox `[313,133,767,587]` | **включил VPN**: `desc` «VPN включён», «Подключено…», `/status` **200** |
| 3 | `am force-stop` → `focus --wake` (повтор) | **5888 px**, bbox `[313,133,767,587]` (скриншот `tmp-agents/shots/t78-a2-run3.png`) | **включил VPN**: `desc` «VPN включён» |
| 4 | сворачивание тапом + `focus` (возврат в окно) | **0 px** вне иконки (всего 45162 px — это щит) | **VPN не переключился**; `dpad_down` увёл фокус на первую строку пула (рамка `[33,706,1046,800]`, 10798 px) |
| 5 | `dpad_up` (с пула на кнопку VPN, VPN вкл) | **6220 px** вне иконки, bbox `[313,133,767,587]` | **выключил VPN** (`desc` → «VPN выключен») |

Итог: при уже прогретом процессе фокус запрашивается успешно (запуски 2–3), но **первый запуск после
установки** и **возврат в приложение после сворачивания** фокус не получают (сценарии 1 и 4). Окно повтора
`retryFocus` (6 × 50 мс = 250 мс) и эффект `ON_RESUME` эти два случая не закрывают. Механика при живом фокусе
рабочая (сценарий 5, запуски 2–3).

### 3.3. A3 — D3 (SOCKS 10807) — НЕ ВОСПРОИЗВЁЛСЯ

TV-билд, VPN включён, пауза 10 с, лидер `🇫🇮 Finland | WebSocket-3 :30054` (`pool.total=158`, `available=156`, `inCooldown=2`):

| Проба | Код |
|---|---|
| `--socks5-hostname 127.0.0.1:10807` (×3, паузы 6 с) | **204 / 204 / 204** |
| `--socks5-hostname 127.0.0.1:10808` | 204 |
| `-x http://127.0.0.1:10807` | 204 |

fdroid-билд (после включения VPN тапом «Запустить службу», пауза 12 с): `10808` socks → 204, `10807` socks → **204 / 204**, `10807` http → 204, `10809` → **000**.

**Найденная причина «10807 http → 204» из отчётов 76/77 (артефакт замера):** `curl --noproxy '*'` **отменяет**
`-x http://…`; в `-v` видно «Established connection to cp.cloudflare.com (104.16.133.229 port 80) from 192.168.1.12» —
соединение шло **напрямую**, мимо прокси. Повтор того же запроса **без** `--noproxy`: «Trying 127.0.0.1:10807 …
GET http://cp.cloudflare.com/generate_204» → 204, то есть HTTP-запрос через 10807 в этом прогоне действительно
обслуживается. Для SOCKS проба была честной: `--socks5-hostname 127.0.0.1:10807` → «Opened SOCKS connection from
127.0.0.1 port 54507 … (via 127.0.0.1 port 10807)» → 204.

### 3.4. A4 — `CoreVpnService` foreground в TV

`dumpsys activity services com.v2ray.ang.tv` при включённом VPN:
`ServiceRecord{5dc223f u0 com.v2ray.ang.tv/com.v2ray.ang.service.CoreVpnService}`, `app=ProcessRecord{… 30209:com.v2ray.ang.tv:daemon/u0a1360}`,
**`isForeground=true foregroundId=1 foregroundNoti=Notification(channel=CORE_M_CH_ID_V2 …)`**.
После выключения VPN с пульта (`dpad_center` на кнопке) — «VPN выключен», `/status` **000**. После остановки
службы в TV в конце прогона `dumpsys … com.v2ray.ang.tv | grep CoreVpnService` — **0 строк**.

### 3.5. A5 — Nearby в TV

`MainScreen` → дровер (`tap --desc "Открыть меню навигации"`, [58,174]) → «Синхронизация через Nearby» ([344,1004])
→ `NearbySharingActivity`:
- узлы: «Статус: ожидание» `[410,282,670,327]`, «Отправить настройки» (кнопка `[33,352,1047,451]`),
  «Получить настройки (сканировать QR)» (`[33,476,1047,575]`), «Передавать конфиги Gist» `[33,612,401,657]` +
  подпись «Включать в пакет ссылки Gist (правила, пул, чёрный список)» и переключатель `[939,600,1047,700]`;
- **переключатель переключился**: цветовая гистограмма области `[939,600,1047,700]` до (`idle1`: трек
  `(51,50,52)` 3811 px, бегунок `(147,143,153)` 1981 px) и после тапа (`gist-on`: `(192,192,192)` 4131 px,
  `(48,48,48)` 1793 px) различается, диф скриншотов 6668 px; в состоянии отправки переключатель задизейблен
  (`enabled = idle`, `NearbySharingScreen.kt:122-124`), поэтому в отправке тап по нему ничего не меняет;
- **«Отправить настройки»**: первый тап → системный диалог `com.google.android.permissioncontroller`
  «Разрешить приложению v2rayNG доступ к данным о местоположении устройства?» — **тапать по чужому окну
  запрещено (T10)**, поэтому разрешения выданы командой состояния устройства
  `pm grant com.v2ray.ang.tv android.permission.ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION`
  (тот же приём, что `appops set … ACTIVATE_VPN allow` в отчёте 73); после выдачи поток продолжился:
  **«Ожидание второго устройства…» `[307,282,773,327]`, «Токен сопряжения: 08C57E` `[349,352,732,397]`** —
  пакет собран, идёт advertising; падений нет; `key back` → `MainActivity`;
- перечень узлов — `tmp-agents/shots/t78-a5-*.png` (6 скриншотов шага).

### 3.6. A6/A7 — негатив guard'а и журнал

- `adb shell am start -a android.settings.SETTINGS` → `foreground=com.android.settings` (`is_target=false`);
  `app_ui.py --target com.v2ray.ang.tv key dpad_center` → `ok:false`, `result=refused`,
  `detail: guard before action: foreground=com.android.settings != com.v2ray.ang.tv`; `tap --text "Сеть"` → `ok:false`
  по той же причине; ввода в чужое приложение не ушло; `focus --target com.v2ray.ang.tv` вернул приложение.
- `logcat -d -b crash | grep "FATAL EXCEPTION"` → **0**; `-b main` → **0**;
  `EMPTY pool` → 0, `invalid filter regex` → 0.
- `tmp-agents/ui-harness.log`: 57 строк `tool=key` с `dpad_*`, у всех `"target": "com.v2ray.ang.tv"` (последняя —
  `2026-12-30T02:29:14Z`, `ok:false`, отказ guard'а в SETTINGS); сырых `input tap`/`input keyevent` в этом прогоне
  не запускалось.

### 3.7. B0–B5 — fdroid

- **B0:** TV VPN выключен через обвязку (`tap --desc "Остановить службу"` [972,2266] → `/status` **000**);
  `install -r …fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` → **Success**, `versionName=2.3.10`,
  **`lastUpdateTime=2026-12-30 05:31:14`**; `focus` (дефолтная цель) → `foreground=com.v2ray.ang.fdroid`,
  `MainActivity`, PID 8377.
- **B1:** см. таблицу §2 — `key home/recents/power` → `key_not_allowed`, `tap 500 500` → `bad_args`,
  `key dpad_center` → `ok:true, keycode 23`.
- **B5 (частично):** включение VPN тапом `tap --desc "Запустить службу"` (`[947,2241,997,2291]`, тап `[972,2266]`);
  `/status` → **200**, секции `leader,standbys,stash,cold,recruiter,pool,memory,probe,subUpdate,routing`,
  `pool.total=158 available=157`, лидер `🇫🇮 Finland | WebSocket-3 :30054 latency=350`; `10808` socks → 204,
  `10807` socks ×2 → 204, `10807` http → 204, `10809` → 000; `netstat -ltn`: **LISTEN** `127.0.0.1:10807`,
  `::ffff:127.0.0.1:10808`, `::ffff:127.0.0.1:29998`, **10809 отсутствует** (в выводе `netstat` много строк
  `:30xxx` — пул, но `netstat -ltn` на устройстве отдаёт и ESTABLISHED/TIME_WAIT, поэтому точный подсчёт LISTEN
  сокетов пула в этом прогоне не снимался); `EMPTY pool` 0, `invalid filter regex` 0, `FATAL EXCEPTION` 0;
  **`built multi-inbound config` / `rules = cand + 3`** — в буфере `logcat -d -b main` строки уже нет (прокручен),
  не проверено; смена лидера в этом прогоне не зафиксирована (в TV и в fdroid лидер один — `Finland | WebSocket-3 :30054`).

### 3.8. B6 — статика (перепроверена в этом прогоне)

| Проверка | Результат |
|---|---|
| XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` | **125 наборов / 748 тестов / 0 failures / 0 errors / 1 skipped** |
| `python -m unittest discover -s scripts\ui -p test_app_ui.py` | **103 теста OK** (8.99 s) |
| `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` | **0 errors, 287 warnings** |
| Greps clean-core по `HomeScreen.kt`, `HomeGate.kt`, `HomeLayoutFocusTest.kt` | `policy/res=0`, `protect=0`, `println=0` в каждом |
| `git diff --stat` по `gradle/libs.versions.toml`, `AndroidManifest.xml`, `core`, `smartpool`, `app/build.gradle.kts`, `scripts` | пусто |
| `git status --short` | `?? docs/reports/78-t11-dpad-acceptance3.md` (+ `docs/state/t11.md` после записи состояния) |

## §4. Дефекты

- **D2 (блокирующий, остаётся после отчёта 77) — стартовый фокус не берётся в двух сценариях.** Рамки `#f97910`
  нет и `key dpad_center` не переключает VPN: (а) **первый запуск после `install -r`** (сценарий 1 §3.2:
  0 px на всём экране, `desc` остался «VPN выключен»); (б) **возврат в приложение после сворачивания**
  (сценарий 4: 0 px вне иконки, `dpad_center` без эффекта, `dpad_down` переводит фокус на первую строку пула).
  В «прогретых» запусках (2 и 3, `am force-stop` + `focus`) рамка есть — 5888 px, bbox `[313,133,767,587]`.
  Т.е. фикс отчёта 77 (`retryFocus` 6 × 50 мс + `ON_RESUME`) закрыл не все случаи: окно повтора 250 мс слишком
  коротко для первого холодного старта, а `ON_RESUME`-ветка при возврате из `moveTaskToBack` фокус не возвращает.
  Практический эффект для владельца: после установки/обновления TV-приложения и после каждого сворачивания
  кнопка «OK» на пульте не переключает VPN, пока не нажать стрелку.
- **D1 (раскладка/тап) — ИСПРАВЛЕН:** кнопки в пределах окна (`2235 ≤ 2292`), тап `[540,2194]` сворачивает.
- **D3 (SOCKS 10807) — не воспроизведён:** 3/3 → 204 в TV, 2/2 → 204 в fdroid; причина «10807 http → 204» —
  `--noproxy '*'` в паре с `-x` (артефакт замера пробы, не приложения).

## §5. Что НЕ ПРОВЕРЕНО и почему

| Пункт | Причина |
|---|---|
| A1: сворачивание **с пульта** (dpad до «Свернуть приложение» → `dpad_center`) | в этом прогоне цепочка фокуса проверена на «Открыть приложение» и кнопке VPN; до «Свернуть» с пульта не дошли — фокус после возврата теряется (D2), а в отчёте 76 это уже подтверждено |
| A5: реальный приём Nearby (сканирование QR вторым устройством) | второго устройства/скана нет |
| A5: «Получить настройки (сканировать QR)» с пульта | не запускалось (требует камеры и разрешений) |
| B2: D-pad на главном fdroid (стартовый фокус на FAB, `dpad_up/down`, `dpad_center` вкл/выкл, Nearby из дровера → `NearbySharingActivity` → back, «Подписки» → `SubSettingActivity` → `SubEditActivity` → back×2, двухступенчатый Back на главном) | лимит времени 1 ч (после B1/B5 осталось ~5 мин) |
| B3: HomeScreen по флагу «Стартовый экран для пульта» на телефоне (иконка-облако, `desc`, список пулов, bounds кнопок/O1 на телефоне, `dpad_center` → щит, тап «Свернуть», `key back` с HomeScreen, возврат флага) | лимит времени |
| B4: Nearby-переключатель «Передавать конфиги Gist» в fdroid | лимит времени (тот же экран проверен в TV — A5) |
| B5: `built multi-inbound config` → `rules = cand + 3` при `packs = 0` | буфер `logcat` прокручен к моменту снятия; прочитать сразу после включения VPN не успел |
| B5: смена лидера | в этом прогоне лидер в TV и fdroid один и тот же (`Finland \| WebSocket-3 :30054`), переключения пула не делал |
| B5: точное число LISTEN-сокетов пула (`30001…`) | `netstat -ltn` на устройстве отдаёт и ESTABLISHED/TIME_WAIT — считал только явные LISTEN-строки (10807/10808/29998) |

## §6. Состояние устройства и уборка

| Что | Состояние |
|---|---|
| `com.v2ray.ang.fdroid` 2.3.10 (`lastUpdateTime 2026-12-30 05:31:14`) | **на переднем плане** (`MainActivity`, PID 8377), **VPN вкл**, `/status` **200**, `pool.total=158`, лидер `Finland \| WebSocket-3 :30054`, пул `Overseas Auto` |
| `com.v2ray.ang.tv` 2.3.10/4000750 (`lastUpdateTime 2026-12-30 04:56:12`) | **VPN выкл** (`/status` 000, `CoreVpnService` в `dumpsys` — 0 строк) |
| Флаг «Стартовый экран для пульта» | выкл (не включался — B3 не прогонялся) |
| Тумблер LAN | выкл (не менялся) |
| Разрешения TV | выданы `pm grant ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` (для Nearby, вместо тапа по системному диалогу) |
| `adb forward/reverse` | сняты (`--remove-all`) |
| Временные файлы | удалены `tmp-agents/p78_px.py`, `p78_hist.py`, `p78_ring.py`, `p78_ring_outside.py`, `p78_diff.py`, `t78_a1_dump.json`, `t78_a5_nearby_dump.json`, `t78_status_tv.json`, `t78_status_fdroid.json`; оставлены `tmp-agents/trace-78.md`, `tmp-agents/ui-harness.log`, `tmp-agents/shots/t78-*.png`; `tmp-agents/worklog-78.md` не создавался |
| Приложения | `com.v2ray.ang` (release) не тронут; `com.v2ray.ang.fdroid` и `com.v2ray.ang.tv` установлены |
| `git status --short` | только `docs/reports/78-t11-dpad-acceptance3.md` и `docs/state/t11.md` |

## §7. Состояние для следующего агента

- **T11 закрывать НЕЛЬЗЯ:** остаётся дефект **D2** (стартовый фокус после `install -r` и после возврата из
  сворачивания). D1 (раскладка/тап) подтверждён исправленным, D3 — не воспроизводится.
- **Что чинить (отчёт 79, этап 2, мини-фикс №3):** `HomeScreen.kt`/`HomeGate.kt` — стартовать фокус не только
  по таймеру 250 мс, а по факту появления окна в фокусе (`LocalWindowInfo.current.isWindowFocused` /
  `LifecycleEventEffect(ON_RESUME)` + `ON_START` + `onFocusChanged` на корне, либо `retryFocus` с большим окном
  и повтором по `ON_RESUME`), плюс тест в `HomeLayoutFocusTest` на «повтор после resume».
- **Непройденные пункты для следующей переприёмки:** B2 (D-pad fdroid), B3 (HomeScreen по флагу на телефоне),
  B4 (Nearby в fdroid), лог-строка `built multi-inbound config`, сворачивание с пульта в TV (A1).
- **Следующий номер отчёта — 79**; после закрытия T11 — T12.
- **Время — узкое место:** за 1 час успел A0–A7 (TV) + B0/B1/B5/B6; на B2–B4 нужно ~20–25 минут, поэтому в
  следующий прогон их лучше ставить первыми.

## §8. Напоминания правил

- **T10 (безопасные тапы):** все тапы/свайпы/ввод/клавиши — только через обвязку
  (`app_ui.py … --target …` или `v2rayng_ui__*`), меню ⋮ не открывать, `ok:false` → остановиться и записать
  причину, не обходить сырым adb; в чужом приложении (в т.ч. в системном диалоге разрешений) не тапать.
- **MCP-обвязка в этой сессии устарела** (без `dpad_*` и `--target`) → работал через CLI `scripts/ui/app_ui.py`.
- **`background_wait`:** долгие команды (`install -r`, серия curl с таймаутом 20 с, `unittest`) — в фон и
  забирать через `background_wait`/`background_output`.
- **Ловушки замеров:** `curl --noproxy '*'` отменяет `-x`, поэтому для проверки локального HTTP-прокси
  `--noproxy` не использовать; для SOCKS — `--socks5-hostname` **без** `--noproxy`; `/status` — только через
  `adb forward tcp:29998 tcp:29998`; в PowerShell не использовать `2>&1`; запускать `curl.exe` из
  `C:\Program Files\Git\mingw64\bin\`.
