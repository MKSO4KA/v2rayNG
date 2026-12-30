# Отчёт 80 — этап 3 T11-и: переприёмка №3 на устройстве (B2–B4, D2 ×3, A1-остаток)

- **Ветка:** `clean-core`, HEAD `33de31ca` (мини-фикс №3 по D2, отчёт 79), дерево на входе чистое.
- **Устройство:** `ca8fcf7`, экран 1080×2400, окно приложения 1080×2292; оба билда 2.3.10.
- **Чем шёл:** CLI обвязки `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py --target com.v2ray.ang.fdroid|com.v2ray.ang.tv …`
  (MCP `v2rayng_ui__*` в этой сессии устарел — без `dpad_*`/`--target`). `adb` — `E:\Android\Sdk\platform-tools\adb.exe`
  (в PATH не задан). Все тапы/свайпы/клавиши — только через обвязку (правило T10); сырых `adb shell input` не было.
  Пиксельный анализ скриншотов — `tmp-agents/t80_px.py` (Pillow 12.2.0), модель картинки не читает.
- **Код не правился, коммитов/пушей нет.** `docs/sub.md` не читался, Gradle не запускался.
- **Trace:** `tmp-agents/trace-80.md`. Worklog не создавался (файла `tmp-agents/worklog-80.md` нет).

## §1. Подготовка

### 1.1. Установка свежих APK

| Билд | APK (файл) | Размер, Б | mtime (local = UTC+3) | `install -r` | `lastUpdateTime` (устройство, local) |
|---|---|---|---|---|---|
| fdroid | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 583 349 | 06:51:35 | **Success** | **2026-12-30 10:39:50** (= 07:39:50Z) |
| tv | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 34 292 669 | 06:56:10 | см. §3 (A0) | см. §3 (A0) |

- Исходники на входе: `HomeScreen.kt` 05:57:24 local, `HomeLayoutFocusTest.kt` 05:58:00 local — **оба APK новее**.
- Оба APK установлены поверх (`install -r`), versionName `2.3.10`; fdroid versionCode 5075001, tv 4000750.
- На входе: fdroid на переднем плане, VPN **вкл** (`/status` 200, лидер `🇮🇹 Italy | Shadowsocks-1 :30092`,
  `pool.total=158`), `x` TV VPN выкл; флаг «Стартовый экран для пульта» выкл; `tmp-agents/shots/t78-*` не тронуты.
- Сразу после `install -r` fdroid VPN выключился (`/status` → **000**), приложение перезапустилось (PID 8377 → **22889**).

### 1.2. Состояние стенда на старте

| Параметр | Значение |
|---|---|
| `adb devices` | `ca8fcf7 device` |
| fdroid | `com.v2ray.ang.fdroid`, `lastUpdateTime 2026-12-30 10:39:50` (после B0), PID 22889, foreground `MainActivity` |
| tv | `com.v2ray.ang.tv`, `lastUpdateTime 2026-12-30 04:56:12` (до A0), VPN выкл |
| `/status` до B0 | 200, секции `leader,standbys,stash,cold,recruiter,pool,memory,probe,subUpdate,routing`; лидер `Italy \| Shadowsocks-1 :30092`; `pool.total=158` |
| `/status` после B0 | 000 (VPN выкл), после `dpad_center` на FAB → 200, лидер `Finland \| WebSocket-3 :30054`, `pool.total=158 available=156 inCooldown=2` |
| SOCKS-проба | `curl --socks5-hostname 127.0.0.1:10808 http://cp.cloudflare.com/generate_204` → **204** (без `--noproxy '*'`) |
| guard | `safe_to_tap: true`, foreground fdroid, `keyguard: false`, `Awake` |

## §2. Вердикты

| Пункт | Вердикт | Доказательство |
|---|---|---|
| B0. Установка свежего fdroid APK | **ПОДТВЕРЖДЕНО** | `install -r` → `Success`, `lastUpdateTime 2026-12-30 10:39:50`, versionName 2.3.10, `focus` → foreground fdroid, PID 22889 |
| B1/B2. Стартовый фокус на FAB (главный fdroid) | **ПОДТВЕРЖДЕНО** | VPN выкл: рамка `#f97910` в области FAB `[914,2208,1029,2323]` = **1556 px**; `dpad_up` → FAB 0 px, фокус на строке пула; `dpad_down` → FAB 1556 px снова |
| B2. `dpad_center` на FAB включает VPN | **ПОДТВЕРЖДЕНО** | `/status` 000 → **200**, лидер `Finland \| WebSocket-3 :30054`, `pool.total=158`; SOCKS 10808 → **204** |
| B2. Навигация dpad по верхней панели/табам/списку | **ПОДТВЕРЖДЕНО** | `dpad_up`×2 → «Поиск» (рамка 1688 px, bbox `[775,124,873,222]`), `dpad_left` → гамбургер (1688 px, bbox `[8,124,106,222]`); фокус ходит по строкам пулов (рамка ~11 759 px вокруг строки `[0,525,1080,750]`) |
| B2. Открытие дровера с пульта (`dpad_center` на гамбургере) | **ПОДТВЕРЖДЕНО** | `dpad_center` → дровер открыт, 14 узлов: «Группы», «Настройки», «Предложения», «О приложении», «Синхронизация через Nearby»; `key back` закрывает дровер (снова 52 узла) |
| B2. Фокус на пунктах дровера / «Nearby» из дровера с пульта | **FAIL (дефект D4)** | дровер открыт (и с пульта, и тапом по гамбургеру) — **0 px** оранжевой рамки в области дровера `[0,400,810,1100]`; `dpad_down`×6 без изменений (диф скриншотов только статус-бар и FAB под затемнением); `dpad_center` ничего не делает (дровер остаётся, Activity не меняется). Пункты дровера не получают фокус ⇒ с пульта из главного нельзя открыть «Подписки», «Настройки», «Синхронизация через Nearby» |
| B2. «Подписки» (`SubSettingActivity` → `SubEditActivity` → Back×2) | **ПОДТВЕРЖДЕНО ЧАСТИЧНО (вход — тапом, не dpad)** | вход в дровер не работает по dpad (D4), поэтому «Группы» нажаты тапом обвязки: `foreground_activity = SubSettingActivity` (41 узел: Default, import sub `…/nodes/space/sub/…`, ⚡ Smart Pool, import sub `127.0.0.1:8099`). Внутри: рамка фокуса **8016 px**, `dpad_down` двигает (`9704`/`9558` px, bbox меняется), `dpad_center` на «Изменить» → **`SubEditActivity`**; `key back` → `SubSettingActivity`; ещё `key back` → `MainActivity` (без сохранения) |
| B2. Двухступенчатый Back на главном fdroid | **ПОДТВЕРЖДЕНО ЧАСТИЧНО** | с фокусом на строке пула `key back` не свернул приложение (foreground остался `MainActivity`), но фокус при этом не изменился (рамка осталась на строке — 11 759 px); отдельного сценария «Back возвращает фокус на FAB» с VPN выкл не снято (VPN был вкл, контейнер FAB оранжевый — рамку не отличить). `key back` в дровере закрывает дровер (см. выше) |
| B3. HomeScreen по флагу на телефоне | **НЕ ПРОВЕРЕНО** | лимит времени 1 ч (после B2/B4/B5 осталось на A/D2); флаг «Стартовый экран для пульта» не трогался, остался выкл |
| B4. Nearby-переключатель в fdroid | **ПОДТВЕРЖДЕНО** (переключатель — тапом по узлу, не dpad) | `NearbySharingActivity` в fdroid: «Отправить настройки», «Получить настройки (сканировать QR)», «Передавать конфиги Gist» (выкл). `pm grant ACCESS_FINE/COARSE_LOCATION` для fdroid. Тап по узлу-переключателю `[939,600,1047,700]` → диф области переключателя 6284 px (состояние сменилось). «Отправить настройки» → **«Ожидание второго устройства…»**, «Токен сопряжения: A35487» (и `4B13E3` в первом заходе) → `key back` → `MainActivity` |
| B5-остаток. Лог-строка / смена лидера-пула / LISTEN пула | **ПОДТВЕРЖДЕНО ЧАСТИЧНО** | `/log`: `SmartPool: built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 400,5 ms` (`rules = nodes + 3` = cand + 3); `routing packs applied: packs=1, selected=rp_87e13a667b10aa06, added=2, dropped=1, capped=0` (**packs=1**, не 0); `EMPTY pool` 0, `invalid filter regex` 0. Смена пула/лидера: `Overseas Auto` (158) → `RU/RB Bridge` (48, `Обход бел. списков (AI) #16-3 :30028` → `Обход бел. списков #1-1 :30001`) → возврат `Overseas Auto` (158, `Germany \| TCP-1 :30008`). LISTEN (`/proc/net/tcp`+`tcp6`): **51**: 48 портов пула `30001…30048` + `10807`, `10808`, `29998`; `10809` нет |
| A0. Установка свежего TV APK | **ПОДТВЕРЖДЕНО** | `install -r …tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` → Success, `lastUpdateTime 2026-12-30 11:14:46` (local = 08:14:46Z), versionName 2.3.10/4000750, `focus --wake` → foreground `com.v2ray.ang.tv`, PID 18287 |
| A1. D2 ×3 — сценарий 1 (`install -r` + `focus --wake`) | **FAIL (D2 не исправлен)** | рамка `#f97910` вне бокса иконки `[380,200,700,520]` = **0 px**; `dpad_center` → состояние прежнее: `desc "VPN выключен"`, «Нет соединения», `/status` **000** (VPN не переключился) |
| A1. D2 ×3 — сценарий 2 (`am force-stop` + `focus --wake`) | **ПОДТВЕРЖДЕНО** | рамка **6060 px**, bbox `[313,133,767,587]`; `dpad_center` → щит/`VPN включён`, `/status` **200** |
| A1. D2 ×3 — сценарий 3 (сворачивание → `focus --wake`) | **FAIL (D2 не исправлен)** | через 1.5 с после возврата: рамки **нет** (940 px вне бокса — только свечение щита при VPN вкл, bbox `[320,140,760,580]`); `dpad_center` VPN **не переключил** (`/status` остался **200**, `desc "VPN включён"`); рамка появилась сама лишь к 8-й секунде (7880 px) — первое нажатие уже потеряно |
| A2. Сворачивание с пульта в TV | **ПОДТВЕРЖДЕНО** | `dpad_down`×5 → фокус на «Свернуть приложение» (рамка **10838 px**, bbox `[33,2144,1046,2242]`, порядок: 3 пула → «Открыть приложение» → «Свернуть приложение»), `dpad_center` → foreground сменился на `com.v2ray.ang.fdroid` (свернулось), `focus --wake` вернул TV |
| A3. `CoreVpnService isForeground=true` (TV, VPN вкл) | **ПОДТВЕРЖДЕНО** | `dumpsys activity services com.v2ray.ang.tv`: `CoreVpnService … isForeground=true foregroundId=1` |
| A4. `FATAL EXCEPTION` 0 / журнал обвязки | **ПОДТВЕРЖДЕНО** | `logcat -d` → `FATAL EXCEPTION` **0**; `tmp-agents/ui-harness.log` — 519 строк, **209** с `"target": "com.v2ray.ang.tv"`, `tool=key` `dpad_center` с `"ok": true`; сырых `adb shell input` не было |
| A5. Реальный приём Nearby сканом | **НЕ ПРОВЕРЕНО** | нет второго устройства/камеры |

## §3. Факты прогона

### 3.1. B2 — D-pad на главном fdroid (`MainActivity`, `2.3.10`, PID 22889)

- **Стартовый фокус на FAB** (после `install -r` VPN выкл): рамка `#f97910` в области FAB
  `[880,2140,1080,2400]` = **1556 px**, bbox `[914,2208,1029,2323]` (первый/последний скриншоты
  `tmp-agents/shots/ui-20261230T074034Z.png`, `…074345Z.png`). После `dpad_up` в этой области **0 px**, а фокус
  на строке пула (рамка вокруг строки `[0,725,1080,950]` — 9030 px на `…074339Z.png`); `dpad_down` возвращает
  рамку на FAB (1556 px). Оранжевый baseline в списке (437 px в полосах y=500/700/900) — цвет бейджей
  «SMART_POOL», не рамка.
- **`dpad_center` на FAB** (`…074353Z`-серия): `/status` 000 → **200**, лидер `Finland | WebSocket-3 :30054`,
  `pool.total=158 available=156 inCooldown=2`, SOCKS 10808 → **204** (`--socks5-hostname`, без `--noproxy`).
- **Верхняя панель:** `dpad_up`×2 → «Поиск» (рамка 1688 px, bbox `[775,124,873,222]`), `dpad_left` → гамбургер
  (1688 px, bbox `[8,124,106,222]`). Табы: `dpad_up` от списка → «⚡ Smart Pool (3)» (рамка `[462,240,740,338]`,
  3849 px).
- **Дровер:** `dpad_center` на гамбургере открыл дровер (14 узлов): «Группы» (`[133,516,240,561]`), «Настройки»,
  «Предложения», «О приложении», «Синхронизация через Nearby» (`[133,982,556,1027]`). В открытом дровере
  **0 px** оранжевого по всему скриншоту (`ui-20261230T074952Z.png`, `…075757Z.png`, `…075910Z.png` — открытие
  и с пульта, и тапом) → ни один пункт не в фокусе. `dpad_down`×6: диф между последовательными скриншотами —
  только статус-бар (205 px) и FAB под затемнением (41 310 px, анимация вращения); в теле дровера — 0 px.
  `dpad_center` в дровере: ничего (дровер остаётся, foreground/Activity не меняются). `key back` — дровер
  закрылся (52 узла). Причина по коду: `MainDrawer.kt:70-72` — `LaunchedEffect(Unit) { runCatching {
  firstItemFocusRequester.requestFocus() } }` срабатывает один раз при первом составе дровера (он в составе
  `ModalNavigationDrawer` с запуска, а фокус на старте забирает FAB `MainBottomBar.kt:71-73`); при открытии
  дровера фокус повторно не запрашивается и ничем не удерживается ⇒ пункты дровера фокуса не получают.
- **«Подписки»:** вход — тапом по «Группы» (`[186,538]`), т.к. dpad-вход в дровер невозможен (D4).
  `SubSettingActivity` (41 узел): «Default», «import sub» (`…/nodes/space/sub/…`), «⚡ Smart Pool», «import sub»
  (`http://127.0.0.1:8099/sub.txt`), у каждой строки «Поделиться ссылкой на подписку» / «Изменить» / «Удалить».
  Внутри фокус есть: рамка 8016 px, `dpad_down` двигает (9704 → 9558 px, bbox меняется), `dpad_center` на
  «Изменить» → **`SubEditActivity`** (поля: Название `Default`, URL, Заголовки, Mimicry Profile, User Agent…);
  `key back` → `SubSettingActivity`, ещё `key back` → `MainActivity` (без сохранения).
- **Двухступенчатый Back:** при фокусе на строке пула `key back` не свернул (`foreground=MainActivity`), фокус
  остался на строке (рамка 11 759 px, bbox `[0,525,1080,750]`). Check «Back → фокус на FAB» не отделён от
  оранжевого контейнера FAB при VPN вкл — см. §5.

### 3.2. B3 — HomeScreen по флагу на телефоне

Не прогонялось (лимит времени). Флаг «Стартовый экран для пульта» не трогался — остался **выкл** (после
`install -r` показан `MainScreen`, как и при флаге выкл).

### 3.3. B4 — Nearby в fdroid

`NearbySharingActivity` (вход — дровер тапом): «Отправить настройки» (`[33,352,1047,451]`), «Получить
настройки (сканировать QR)» (`[33,476,1047,575]`), «Передавать конфиги Gist» + переключатель-узел
`[939,600,1047,700]` (в состоянии ожидания `clickable=true`). Выданы `pm grant …ACCESS_FINE_LOCATION` и
`ACCESS_COARSE_LOCATION` (до тапа, чтобы не ловить системный диалог). Тап по узлу переключателя → диф области
`(900,580)-(1080,720)` = **6284 px** (трек/бегунок сменились). «Отправить настройки» → **«Ожидание второго
устройства…»**, «Токен сопряжения: A35487» (первый заход — `4B13E3`), кнопки/переключатель `enabled=false`;
`key back` → `MainActivity`. Скриншоты: `…080822Z.png` (до), `…080937Z.png` (после переключателя),
`…0805xxZ.png` (состояние отправки).

### 3.4. A — TV-билд `com.v2ray.ang.tv` (свежий APK) и D2 ×3

- **A0:** перед установкой VPN в fdroid выключен через обвязку (`tap --desc "Остановить службу"` → `/status`
  000); `install -r` → `Success`, `lastUpdateTime 2026-12-30 11:14:46` (local), versionName 2.3.10,
  versionCode 4000750; `focus --wake` → foreground `com.v2ray.ang.tv`, PID 18287. HomeScreen: иконка-облако,
  `desc "VPN выключен"` (`[313,133,768,588]`), «Нет соединения», пулы `Overseas Auto`, `RU/RB Bridge`,
  `✓ RU/RB Auto`, «Открыть приложение» `[33,2028,1047,2127]`, «Свернуть приложение» `[33,2144,1047,2243]`.
- **D2 — сценарий 1** (`install -r` + `focus --wake`, первый запуск сборки): `ui-20261230T081531Z.png`,
  рамка `#f97910` вне бокса `[380,200,700,520]` = **0 px**; `dpad_center` → dump: `desc "VPN выключен"`,
  «Нет соединения», `/status` **000** — VPN не переключился. **FAIL.**
- **D2 — сценарий 2** (`am force-stop com.v2ray.ang.tv` → `focus --wake`): `…081628Z.png` — рамка **6060 px**,
  bbox `[313,133,767,587]`; `dpad_center` → `…081637Z.png` 7888 px (рамка + свечение щита), `/status` **200**,
  `CoreVpnService` в foreground. **OK.**
- **D2 — сценарий 3** (`tap --text "Свернуть приложение"` → foreground fdroid → `focus --wake` → 1.5 с →
  скриншот): `…081705Z.png` — вне бокса **940 px** (это свечение щита при VPN вкл, bbox `[320,140,760,580]`;
  внутри бокса 45 214 px — щит включён), **рамки нет**; `dpad_center` → `/status` остался **200**,
  `desc "VPN включён"` — VPN **не переключился**. Через ~8 с (`…081713Z.png`) рамка уже 7880 px (появилась
  сама, вероятно по окну ретраев 2.9 с / `ON_RESUME`), но первое нажатие потеряно. **FAIL.**
- **A2:** `dpad_down`×5 от кнопки VPN → рамки: пул 1 (10 798 px `[33,706,1046,800]`), пул 2, пул 3, «Открыть
  приложение» (10 838 px `[33,2028,1046,2126]`), «Свернуть приложение» (10 838 px `[33,2144,1046,2242]`);
  `dpad_center` → foreground сменился на `com.v2ray.ang.fdroid` (свернулось; ключ ответил
  `foreground_after=com.v2ray.ang.fdroid`); `focus --wake` вернул TV.
- **A3:** `dumpsys activity services com.v2ray.ang.tv` → `CoreVpnService … isForeground=true foregroundId=1`
  (HTTP-нотификация `CORE_M_CH_ID_V2`).
- **A4:** `logcat -d` → `FATAL EXCEPTION` **0**; `tmp-agents/ui-harness.log` — 519 строк, из них **209** с
  `"target": "com.v2ray.ang.tv"`, `dpad_center` с `"ok": true`, сырых `input` нет.

### 3.5. B5-остаток — лог, смена пула/лидера, LISTEN

- **Лог (`/log`, 1.4 МБ, `SmartPool[23997]`):**
  - `2026-12-30T07:44:05.815Z INFO SmartPool[23997] SmartPool: built multi-inbound config: nodes=158,
    inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 400,5 ms` → **rules = 158 + 3 = 161**
    (`cand + 3`); в логе **нет** полей `packs = ` и `cand = ` в этой строке;
  - `SmartPool: routing packs applied: packs=1, selected=rp_87e13a667b10aa06, added=2, dropped=1
    (inbound=0, proxy=0, dns=1, empty=0, invalid=0), capped=0` → **packs=1** (не 0, как ожидалось в чек-листе);
  - `EMPTY pool` — 0 вхождений, `invalid filter regex` — 0; `SmartPool: active leader → …` присутствует.
- **Смена пула/лидера:** во время навигации B2 активный профиль сменился на `RU/RB Bridge`: `/status` →
  `pool.total=48 available=47 inCooldown=1`, лидер `🇵🇱 🤖 🛰️ Обход бел. списков (AI) #16-3 :30028`
  (в логе: `active leader → '🇵🇱 🛰️ Обход бел. списков #1-1' (127.0.0.1:30001)` → `'… (AI) #16-3'
  (127.0.0.1:30028)`, `⚡ [FastStart] Назначен Early Leader … (912ms)`). Возврат: тап по строке `Overseas Auto`
  → `/status` `pool.total=158 available=156`, лидер `🇩🇪 Germany | TCP-1 :30008`.
- **LISTEN пула:** `/proc/net/tcp` (816 строк) + `/proc/net/tcp6` (467) в состоянии `0A`:
  **51** сокет — **48** портов `30001…30048` (ровно `pool.total=48` активного пула `RU/RB Bridge`,
  `cand=48` видно и в строке лога фильтра `raw=234 cand=48`), плюс `10807`, `10808`, `29998`; `10809` нет.
- **SOCKS 10808 после возврата на `Overseas Auto`:** первые пробы сразу после включения — **000** (таймаут
  20 с), после паузы 8–13 с — **204 / 204** (как в отчёте 78, D3 — нестабильность в момент смены лидера).

## §4. Дефекты

- **D2 (остался, FAIL): стартовый фокус HomeScreen TV.** Воспроизводится в 2 из 3 сценариев:
  (1) сразу после `install -r` + `focus --wake` — рамка **0 px**, `dpad_center` VPN не переключает;
  (3) после сворачивания и возврата — через 1.5 с рамки нет (940 px = свечение щита), `dpad_center` не
  переключает. Сценарий 2 (`am force-stop` + `focus`) — работает (6060 px, переключает). Мини-фикс №3
  (`33de31ca`: `shouldRequestStartFocus`, окно 30×100 мс, `focusedItems`) проблему не закрыл. Доказательства:
  `tmp-agents/shots/ui-20261230T081531Z.png`, `…081705Z.png`, `…081713Z.png`; dumps и `/status` в §3.4.
- **D4 (новый, FAIL): пункты дровера `MainScreen` не получают фокус с пульта.** Дровер открывается
  (`dpad_center` на гамбургере), но в нём 0 px рамки, `dpad_down`/`dpad_center` без эффекта — с пульта из
  главного fdroid недостижимы «Подписки», «Настройки», «Синхронизация через Nearby» (и вообще любой пункт
  дровера). Код: `MainDrawer.kt:70-72` — разовый `LaunchedEffect(Unit) requestFocus` при первом составе
  (дровер в составе с запуска, фокус на старте забирает FAB). Нужен запрос фокуса **на открытие** дровера
  (например `LaunchedEffect(drawerState.targetValue == DrawerState.Open)` / `snapshotFlow { drawerState.isOpen }`)
  + повтор как в D2. Доказательства: `…074952Z.png`, `…075757Z.png`, `…075910Z.png`, диff-ы в §3.1.
- **D1 (раскладка HomeScreen в TV)** — в этом прогоне не проверялся отдельно: по дампу TV HomeScreen кнопки
  «Открыть приложение» `[33,2028,1047,2127]` и «Свернуть приложение» `[33,2144,1047,2243]` в пределах окна
  (низ окна 2292) — регрессий не видно.
- **D3 (socks 10807)** — не проверялся в этом прогоне (в 78 не воспроизводился).
- **B5-наблюдение:** `routing packs applied: packs=1` (в чек-листе ожидалось `packs = 0`) — уточнить
  ожидание в следующем отчёте (не дефект: `added=2, dropped=1, capped=0`, ошибок нет).

## §5. Что НЕ ПРОВЕРЕНО и почему

| Пункт | Причина |
|---|---|
| B3 — HomeScreen по флагу «Стартовый экран для пульта» на телефоне (иконка-облако, O1, две кнопки в пределах окна, стартовый фокус, `dpad_center`, «Свернуть приложение», Back = сворачивание, «Открыть приложение» → MainScreen, Back с MainScreen → HomeScreen, выключение флага) | лимит 1 ч: после B2/B4/B5 оставалось время только на A/D2 |
| B2 «Nearby» и «Подписки» из дровера **с пульта** (dpd-навигация по дроверу) | невозможно: дефект D4 (пункты дровера не фокусируются); «Подписки» пройдены входом тапом, «Nearby» — тапом |
| B2 двухступенчатый Back «фокус не на FAB → `key back` → фокус на FAB» с VPN выкл | не снято отдельно: при VPN вкл контейнер FAB оранжевый, рамка не отличима от контейнера |
| B4 переключатель Gist с **пульта** (`dpad_center` на переключателе) | `dpad_down`×2 из «Отправить настройки» фокус на переключатель не привёл (сработала отправка); переключатель проверен тапом по узлу |
| B5-точная строка «`rules = cand + 3` при `packs = 0`» | фактический формат лога другой: `built multi-inbound config: … rules=161` (158+3) и отдельная строка `routing packs applied: packs=1`; поля `cand` в этой строке нет |
| A1-остаток: `dpad_down` на пул и `dpad_up` назад, «фокус не крадётся» на пуле | ограничение времени: проверено, что фокус ходит (3 пула → «Открыть» → «Свернуть»), но «не крадётся» после отмены возврата уже только косвенно (рамка после возврата не прыгала на пул) |
| A5 реальный приём Nearby сканом | нет второго устройства/камеры |
| O1 на телефоне (bounds кнопок HomeScreen) | то же, что B3 |

## §6. Состояние устройства и уборка

| Пункт | Состояние на выходе |
|---|---|
| TV VPN | **выкл** (`tap --desc "VPN включён"` → `/status` 000, `dumpsys … com.v2ray.ang.tv` → `CoreVpnService` 0 строк) |
| Передний план | **`com.v2ray.ang.fdroid`** (`MainActivity`, `safe_to_tap: true`) |
| fdroid VPN | **вкл**, `/status` **200**, пул **`Overseas Auto`** (`pool.total=158 available=156 inCooldown=2`), лидер `🇩🇪 Germany \| TCP-1 :30008`; SOCKS 10808 → **204 / 204** |
| Флаг «Стартовый экран для пульта» | **выкл** (не трогался) |
| Тумблер LAN | выкл (не трогался) |
| Разрешения | TV — как в 78; fdroid выданы `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` (`pm grant`, для Nearby) |
| APK | fdroid `2.3.10` (`lastUpdateTime 10:39:50` local) и tv `2.3.10/4000750` (`11:14:46` local) установлены свежими |
| `adb forward/reverse` | сняты (`forward --remove-all`, `reverse --remove-all`) |
| Временные файлы | удалены: `tmp-agents/t80_px.py`, `status80-*.json`, `log80.txt`, `tcp4-80.txt`, `tcp6-80.txt`; оставлены `tmp-agents/trace-80.md`, `tmp-agents/ui-harness.log`, `tmp-agents/shots/ui-20261230T07*.png`, `…08*.png`; `tmp-agents/worklog-80.md` не создавался |
| Release `com.v2ray.ang` | не трогался |
| `git status --short` | только `?? docs/reports/80-t11-dpad-acceptance4.md` (+ `M docs/state/t11.md` после записи state) |

## §7. Состояние для следующего агента

- **Код не правился, коммитов/пушей нет.** Закрывать **T11 нельзя**: дефекты **D2** (стартовый фокус
  HomeScreen TV — остался) и **D4** (фокус в дровере MainScreen — новый).
- **Следующий номер отчёта — 81.** Рекомендуемый порядок: **81 — этап 2** (мини-фикс №4: D2 по логу из §3.4
  (триггер при первом появлении окна в фокусе не успевает/сценарий 1; в сц. 3 фокус приходит слишком поздно)
  и D4 — запрос фокуса на открытие дровера + тесты; пересборка fdroid+tv APK), затем **82 — этап 3**
  (переприёмка: D2×3 на TV, D4 на fdroid — дровер с пульта до Nearby/Подписок, B3 (флаг на телефоне),
  двухступенчатый Back с VPN выкл, A1-остаток «фокус не крадётся», уточнить `packs = 1` vs `packs = 0`).
  Дальше — **T12 (отчёты 83+)**.
- **Не потерять:** `tmp-agents/shots/ui-20261230T081531Z.png` (D2 сц.1, 0 px), `…081705Z.png` (D2 сц.3,
  940 px), `…081713Z.png` (рамка появилась поздно), `…074952Z.png` (дровер без фокуса, D4).

## §8. Напоминания правил

- **T10 (`docs/WORKFLOW.md` §3 п.14, §7):** все тапы/свайпы/ввод/клавиши — только через обвязку
  (`scripts/ui/app_ui.py` / `v2rayng_ui__*`) **в тестируемом приложении**; `adb shell input tap|swipe|text`,
  `input keyevent HOME|RECENTS|POWER`, `am start` сторонних пакетов — запрещены; `ok:false` — остановиться и
  записать причину, не обходить сырым adb; меню переполнения ⋮ не открывать. Исключение —
  `am start -a android.settings.SETTINGS` (ничего не тапать).
- **Обвязка:** `--target` — **глобально до подкоманды** (`app_ui.py --target com.v2ray.ang.tv --simple dump`);
  ключи `dpad_up|dpad_down|dpad_left|dpad_right|dpad_center`, `back|enter|del|tab|end`.
- **Долгие команды** — в фон и через `background_wait`; субагента ждать циклом `background_wait` +
  `background_output` (на `background_wake` не полагаться).
- **Пробы:** SOCKS — `curl --socks5-hostname 127.0.0.1:10808 http://cp.cloudflare.com/generate_204` **без**
  `--noproxy '*'`; локальный HTTP (`/status`, `/log`) — с `--noproxy '*'`; `/status` через
  `adb forward tcp:29998 tcp:29998`.
- **Стенд:** один VPN одновременно; свежие APK ставить `install -r`; в конце TV VPN выкл, fdroid на переднем
  плане с VPN вкл и пулом `Overseas Auto`, снять `adb forward/reverse --remove-all`, `git status` — только
  отчёт и state. `docs/sub.md` не читать.
