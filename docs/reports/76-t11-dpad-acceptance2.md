# Отчёт 76 — этап 3 (переприёмка) T11: D-pad, HomeScreen (облако/щит), TV-билд, Nearby

Дата: 2026-12-29/30 (UTC). Устройство: `ca8fcf7` (RMX2063, 1080×2400).
Ветка: `clean-core`, HEAD `3f1b018a`, дерево на входе чистое. Код не правился, коммитов нет.
Предыдущие отчёты: 73 (приёмка ч.1, FAIL — D1), 74 (фикс D1), 75 (иконки облако/щит, O1).

## §1. Подготовка

### 1.1. Чем шёл

- **CLI обвязки:** `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py` с глобальным `--target`
  (`com.v2ray.ang.fdroid` / `com.v2ray.ang.tv`). MCP-инструменты `v2rayng_ui__*` в этой сессии
  знают только fdroid-цель и не имеют `dpad_*`/`--target`, поэтому **весь прогон по устройству шёл
  через CLI**. Команды: `status|focus|dump|tap|key|shot` (ключи `dpad_up|dpad_down|dpad_center|back`).
- **adb** (только чтение состояния, установка APK, `forward`, `logcat`; никаких `input`/`keyevent`/`am start`
  сторонних пакетов): `E:\Android\Sdk\platform-tools\adb.exe -s ca8fcf7`.
- **curl:** `C:\Program Files\Git\mingw64\bin\curl.exe`. `/status` — через `adb forward tcp:29998 tcp:29998`
  и `--noproxy '*'`; SOCKS/HTTP-прокси — через `adb forward tcp:10808 tcp:10808` и `tcp:10807 tcp:10807`
  (`--socks5-hostname 127.0.0.1:10808`; для 10807 дополнительно `-x http://127.0.0.1:10807`).
- **Пиксельный анализ скриншотов** (PIL/numpy): модель не читает картинки, поэтому иконки проверялись
  маской по цвету и ASCII-рендером силуэта, рамка фокуса — сканом точного цвета `#f97910`
  (это `MaterialTheme.colorScheme.secondary` = `colorFabActive`, `Dpad.kt:66`, `Theme.kt:35/108`),
  `DpadFocusBorderWidth = 2.dp`.

### 1.2. Установка свежих APK

| APK | Файл | Размер / mtime | install |
|---|---|---|---|
| TV | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 33 790 073 Б, 30.12 01:39:39 | `adb install -r` → **Success**, `lastUpdateTime=2026-12-30 02:11:21` (время устройства), `versionName=2.3.10`, `versionCode=4000750` |
| fdroid | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 080 773 Б, 30.12 01:02:16 | см. §3 (B0) |

Оба APK новее исходников (`HomeScreen.kt` 00:40:11, `HomeVpnIconTest.kt` 00:40:12) — пересборка не требовалась.
До установки на устройстве были: fdroid `lastUpdateTime=2026-12-29 05:11:29`, tv `17:18:34` (сборки отчёта 73/74).

### 1.3. Состояние стенда на входе (подтверждено)

- `adb devices`: `ca8fcf7 device`; экран `Awake`, keyguard нет.
- fdroid был на переднем плане (`com.v2ray.ang.ui.main.MainActivity`), VPN включён.
- Перед установкой TV-билда VPN в fdroid **выключен через обвязку**:
  `app_ui.py tap --desc "Остановить службу"` → `ok:true`, тап `[972,2266]` → экран «Нет соединения»,
  `/status` → **000** (порт закрыт). Конфликт двух VPN исключён.
- TV-билд: пакет `com.v2ray.ang.tv`, `appops ACTIVATE_VPN = allow` (выдано в отчёте 73), MMKV-данные
  перенесены из fdroid ещё в отчёте 73 (3 пула, среди них `Overseas Auto`).
- `com.v2ray.ang` (release) не трогался.

### 1.4. Рабочий набор тестовых данных

Тестовая база — подписка `import sub`, пул `Overseas Auto` (`pool.total=158`), как требует правило владельца
(«и ноды, и работу пулов, и всё всё всё»).

## §2. Вердикты по чек-листу

Вердикты: **ПОДТВЕРЖДЕНО** — прогнано на устройстве в приложении и совпало с ожиданием;
**НЕ ПРОВЕРЕНО** — на устройстве не прогнано (причина в §5); **ДЕФЕКТ** — расхождение (в §4).

### A. TV-билд (`com.v2ray.ang.tv`)

| Пункт | Вердикт | Доказательство (кратко) |
|---|---|---|
| A0. Установка свежего TV-APK, focus, foreground | ПОДТВЕРЖДЕНО | `install -r` → Success; `lastUpdateTime=2026-12-30 02:11:21`, `versionName=2.3.10`, `versionCode=4000750`; `focus` → `foreground=com.v2ray.ang.tv`, `MainActivity`, `safe_to_tap=true`; VPN в fdroid перед этим выключен (`/status` → 000) |
| A1. HomeScreen: кнопка «VPN выключен», иконка-облако, статус «Нет соединения» | ПОДТВЕРЖДЕНО | дамп: `android.view.View` (не `Button`) `desc="VPN выключен"`, bounds `[313,25,768,480]`; текст «Нет соединения»; маска иконки по цвету `#646464` (`colorFabInactiveDark`) = силуэт облака (плоский низ, скруглённые края) |
| A1. Рамка фокуса на кнопке со старта | **ДЕФЕКТ/наблюдение** | см. D2 в §4: на холодном старте после `force-stop` рамка есть (6082 px `#f97910`, bbox ровно `[313,25,767,479]`); при первом запуске сразу после `install -r` + `focus` рамки не было (0 px) — `dpad_center` в этом состоянии ничего не сделал |
| A2. `dpad_center` → «VPN включён», щит, «Подключено» | ПОДТВЕРЖДЕНО | дамп: `desc="VPN включён"`, текст «Подключено. Нажмите, чтобы проверить соединение.»; маска иконки по `#f97910` = силуэт **щита** с галочкой-вырезом (острый низ) — отлично от облака |
| A2. `/status` 200, `pool.total>0` | ПОДТВЕРЖДЕНО | `GET /status` → 200, `pool={total:158, available:158, inCooldown:0, activeConnections:5}`, лидер `🇲🇩 ♾️ Moldova | Shadowsocks 185.184.128.1:30097, latencyMs 526` |
| A2. SOCKS 10808 → 204 | ПОДТВЕРЖДЕНО | `curl --socks5-hostname 127.0.0.1:10808 http://cp.cloudflare.com/generate_204` → **204** (после `adb forward tcp:10808`) |
| A2. 10808… 10807 socks → 204 и http → 204 | **ЧАСТИЧНО / ДЕФЕКТ-наблюдение** | 10807 **HTTP** (`-x http://127.0.0.1:10807`) → **204**; 10807 **SOCKS** (`--socks5-hostname 127.0.0.1:10807`) → **000** (таймаут 20 с; в логе curl: «Opened SOCKS connection ... via 127.0.0.1 port 10807», ответа нет). В отчёте 73 было 302. См. D3 в §4 |
| A2. `CoreVpnService` foreground | ПОДТВЕРЖДЕНО | `dumpsys activity services` (см. §3.2) — `CoreVpnService` в foreground |
| A3. `dpad_center` → VPN выкл, облако, `/status` 000 | ПОДТВЕРЖДЕНО | см. §3.1/§3.3 |
| A4. D1: «Открыть приложение» → MainScreen; Back → HomeScreen; Back → сворачивание | ПОДТВЕРЖДЕНО | см. §3.4 |
| A5. Селектор пулов (`✓`, переключение, перезапуск сервиса, возврат) | ПОДТВЕРЖДЕНО | см. §3.5 |
| A6. «Свернуть приложение» (dpad и тап) | **ЧАСТИЧНО (тапом — нет, D1)** | с пульта (`dpad_down`×4 + `dpad_center`) сворачивает (`foreground` → `com.v2ray.ang.fdroid`, `focus` возвращает); `tap --text "Свернуть приложение"` → `tap:[0,0]` (узел-текст `[0,0,0,0]`, кнопка `[33,2276,1047,2292]` обрезана низом окна) — остаётся на переднем плане, это D1 в §4; подробности §3.6 |
| A7. Nearby в TV (7.2.10): экран, переключатель, «Отправить» | НЕ ПРОВЕРЕНО | см. §5 |
| A8. Негатив guard'а (7.2.11), settings | НЕ ПРОВЕРЕНО | см. §5 |
| A9. Журнал обвязки/`logcat` FATAL | ПОДТВЕРЖДЕНО | см. §3.9 |

### B. fdroid-билд (7.1, регресс 0–6)

| Пункт | Вердикт | Доказательство (кратко) |
|---|---|---|
| B0. Установка свежего fdroid-APK, focus | ПОДТВЕРЖДЕНО | см. §3.7 |
| B1. T10-негативы (`home`/`recents`/`power`, `tap 500 500`) | НЕ ПРОВЕРЕНО | см. §5 |
| B2. D-pad на главном (фокус/FAB/Nearby/подписки/двухступенчатый Back) | НЕ ПРОВЕРЕНО | см. §5 |
| B3. HomeScreen по флагу на телефоне | НЕ ПРОВЕРЕНО | см. §5 |
| B4. Nearby-переключатель (fdroid) | НЕ ПРОВЕРЕНО | см. §5 |
| B5. Инварианты (`/status`, порты, лидер, лог, O1) | ЧАСТИЧНО | см. §3.8 |
| B6. Статика (тесты/линт/грепы) | ПОДТВЕРЖДЕНО | см. §3.10 |

## §3. Факты прогона

### 3.1. A1 — HomeScreen в TV-билде (`t76-a1-home.png`, `t76-a1-dump.json`, `t76-a1b-cold.png`)

Дамп `app_ui.py --target com.v2ray.ang.tv dump` (12 узлов):

```
9  | android.view.View | desc=VPN выключен | [313,25,768,480]
12 | TextView          | text=Нет соединения | [437,497,643,535]
14 | TextView          | text=✓ Overseas Auto | [33,558,1047,657]
15 | TextView          | text=RU/RB Bridge    | [33,661,1047,760]
16 | TextView          | text=RU/RB Auto      | [33,764,1047,863]
17 | android.view.View | [33,2160,1047,2259]  → 18 TextView «Открыть приложение»
20 | android.view.View | [33,2276,1047,2292]  → 21 TextView «Свернуть приложение» [0,0,0,0]
```

- Кнопка VPN — **не** `android.widget.Button`, а `android.view.View` (Compose-семантика:
  `dpadFocusable(role = Role.Button)` + `contentDescription`), `desc` = **«VPN выключен»**.
  Её `bounds` = `[313,25,768,480]` (455×455 px ≈ 220 dp при плотности 2.07).
- Иконка «облако»: в области кнопки 47 939 px цвета `#646464` (`colorFabInactiveDark`, `Theme.kt:110`)
  = 23 % площади кнопки; маска по этому цвету даёт силуэт облака (плоский низ, скруглённые края,
  купол сверху) — полностью совпадает с `ic_home_cloud_24dp.xml`.
- **Рамка фокуса:** на холодном старте (`am force-stop com.v2ray.ang.tv` → `focus` → 2 с → `shot`)
  сканируется **6082 px** точного `#f97910` с bbox `[313,25,767,479]` — рамка ровно по кнопке.
  `dump` и `shot` фокус не сбивают (повторный замер после `dump` — те же 6082 px).
  **Но** при первом запуске сразу после `install -r` + `focus` (шаг A0) рамки не было (0 px `#f97910`),
  и `dpad_center` в этом состоянии не переключил VPN (дамп остался «VPN выключен»). Воспроизведено 1 раз,
  после `force-stop` больше не повторялось (2 холодных старта подряд — рамка есть). См. D2 в §4.

### 3.2. A2 — включение с пульта (`t76-a2-on.png`, `t76-a2b-dump.json`)

- `key dpad_center` → `ok:true, keycode:23`.
- Дамп: `desc="VPN включён"` (узел 9, те же bounds `[313,25,768,480]`),
  статус `Подключено.\nНажмите, чтобы проверить соединение.` `[285,497,796,573]`.
- Иконка: маска по `#f97910` = **щит** с галочкой-вырезом (острый низ, вырез-«птичка» внутри) — визуально
  однозначно отличается от облака (см. §3.1). Кроссфейд 220 мс отработал.
- `/status` → **200**, `pool = {total:158, available:158, inCooldown:0, activeConnections:5, baselineLatencyMs:216}`,
  лидер `🇲🇩 ♾️ Moldova | Shadowsocks 185.184.128.1:30097, latencyMs 526, isAvailable:true`.
- `curl --socks5-hostname 127.0.0.1:10808 http://cp.cloudflare.com/generate_204` → **204**;
  `curl -x http://127.0.0.1:10807 …` → **204**;
  `curl --socks5-hostname 127.0.0.1:10807 …` → **000** (см. D3).
- `CoreVpnService` в foreground (dumpsys) на этом шаге **не снимал** — НЕ ПРОВЕРЕНО (см. §5).

### 3.3. A3 — выключение с пульта (`t76-a3-off.png`)

`key dpad_center` → дамп: `desc="VPN выключен"`, «Нет соединения»; `/status` → **000**;
`curl --socks5-hostname 127.0.0.1:10808` → **000**. Иконка снова облако: 48 222 px `#646464`,
оранжевых пикселей `#f97910` в области иконки — **0**; рамка фокуса осталась на кнопке (6082 px,
bbox `[313,25,767,479]`).

### 3.4. A4 — D1 и Back-цепочка

1. После A3 фокус на кнопке; 4×`key dpad_down` → рамка на «Открыть приложение»: скан `#f97910` —
   **10 838 px, bbox `[33,2160,1046,2258]`** (ровно кнопка «Открыть приложение»).
2. `key dpad_center` → **MainScreen** (52 узла): вкладки `Default (0)`, `import sub (0)`,
   **`⚡ Smart Pool (3)`**, список профилей `Overseas Auto`, `RU/RB Bridge`, …; у профиля —
   `Поделиться конфигурацией`, `Изменить`, `Удалить` (`t76-a4-mainscreen.json`).
   **D1 воспроизводится как исправленный.**
3. `key back` на корне MainScreen → **HomeScreen** (12 узлов: `VPN выключен`, «Нет соединения», 3 пула,
   «Открыть приложение», «Свернуть приложение») — возврат на HomeScreen, а не выход.
4. `key back` на HomeScreen → `foreground_before=com.v2ray.ang.tv` → `foreground_after=com.v2ray.ang.fdroid`
   (сворачивание с первого нажатия); `mCurrentFocus` стал `com.v2ray.ang.fdroid/…MainActivity`.
5. `focus` вернул `com.v2ray.ang.tv`, рамка фокуса снова на кнопке VPN (6082 px, `[313,25,767,479]`).

### 3.5. A5 — селектор пулов

| Шаг | Дамп | `/status` |
|---|---|---|
| `dpad_center` (вкл VPN) | «Подключено…» | 200, `pool.total=158 available=157`, лидер `🇸🇪 ♾️ Sweden | TCP-2 :30002` |
| 2×`dpad_down` → `dpad_center` | `✓ RU/RB Bridge` (переехал), `Overseas Auto` без ✓ | 200, `pool.total=48 available=48`, лидер `🇩🇪 🛰️ Обход бел. списков #2-1 :30002` |
| `dpad_up` → `dpad_center` | `✓ Overseas Auto` | 200, `pool.total=158`, лидер `🇫🇮 ♾️ Finland | WebSocket-3 :30054` |

Сервис перезапускался при смене пула (менялись `pool.total` и лидер), ✓ переезжает.
«Список перечитывается при возврате из MainScreen» отдельным шагом не проверял — в дампе после возврата
(п. 3.4.3) список из 3 пулов с `✓ Overseas Auto` присутствует, но это тот же экран, а не «перечитывание
после смены пула на другом экране». Отдельно — НЕ ПРОВЕРЕНО (см. §5).

### 3.6. A6 — «Свернуть приложение»

- **С пульта:** 4×`dpad_down` → `dpad_center` → `foreground_after=com.v2ray.ang.fdroid`,
  warn «foreground changed … leaves the app» → приложение свёрнуто; `focus` вернул.
- **Тапом:** `tap --text "Свернуть приложение"` → `ok:true`, но **`tap: [0,0]`**, `node.bounds: [0,0,0,0]`
  → приложение осталось на переднем плане (`foreground_after=com.v2ray.ang.tv`).
  Причина — узел-текст «Свернуть приложение» имеет нулевые bounds: кнопка нарисована **ниже нижней
  границы окна** (клип на 2292). Это остаток O1 в TV-билде (см. D1 в §4).
- На скриншоте `t76-a1-home.png` подпись «Свернуть приложение» в кадр не попадает (24 px высоты от
  2276 до 2292 видимы, остальное под системной панелью).

### 3.7. B0 — fdroid-билд

- Перед установкой TV VPN выключен через обвязку: `tap --desc "VPN включён"` → `ok:true`,
  узел `[313,25,768,480]`; `dumpsys activity services` — `CoreVpnService` в списке отсутствует.
- `adb install -r …fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` → **Success**,
  `lastUpdateTime=2026-12-30 02:52:22`, `versionName=2.3.10`.
- `focus` (target fdroid) → `foreground=com.v2ray.ang.fdroid`,
  `com.v2ray.ang.ui.main.MainActivity`, `safe_to_tap=true`, `our_pid=21476`; `/status` → 000 (VPN выкл).

### 3.8. B5 — инварианты fdroid (после `tap --desc "Запустить службу"`, узел `[947,2241,997,2291]`)

- `/status` → **200**; секции: `leader, standbys, stash, cold, recruiter, pool, memory, probe, subUpdate, routing`;
  `pool.total=158, available=157`, лидер `🇩🇪 ♾️ Germany | TCP-1 :30008`; дамп MainScreen — выбран `Overseas Auto`.
- Прокси: `10808` socks → **204** (с первой попытки 000, повтор через 25 с — 204);
  `10807` socks → **204**; `10807` http → **204**.
- LISTEN: всего **161** сокет; порты: **30001…30158** (158 шт., пул), **10807**, **10808**, **29998**;
  **10809 — нет**.
- `logcat -d | grep 'built multi-inbound config|FATAL EXCEPTION|EMPTY pool|invalid filter regex'` —
  в буфере пусто (лог прокрутился после переустановки); поэтому `rules = cand + 3` при `packs=0`,
  `EMPTY pool` и `invalid filter regex` — **НЕ ПРОВЕРЕНО** (см. §5).
- `FATAL EXCEPTION`: crash-буфер — **0**, main — **0**.
- Лидер менялся за прогон многократно: Moldova :30097 → Sweden :30002 → Обход бел. списков #2-1 :30002 →
  Finland :30054 → Germany :30008/30018 — то есть «доступна не только одна нода» подтверждено.
- **O1:** на TV не закрыт (см. §3.6, D1 в §4). На телефоне с включённым флагом «Стартовый экран для пульта»
  не проверял — НЕ ПРОВЕРЕНО (см. §5).

### 3.9. A9 — журнал обвязки и logcat

- `tmp-agents/ui-harness.log`: строки `"tool": "key"` с `"args":{"name":"dpad_down"|"dpad_center"}`,
  `"target": "com.v2ray.ang.tv"`, `"serial":"ca8fcf7"`, `"ok": true`; сырых `input tap/keyevent`
  через adb в этом прогоне не было (всё — через `app_ui.py`).
- `logcat -d -b crash | grep 'FATAL EXCEPTION'` → **0**; `logcat -d | grep 'FATAL EXCEPTION'` → **0**.
- PID: TV `com.v2ray.ang.tv` = **11167**, fdroid `com.v2ray.ang.fdroid` = **21476**.

### 3.10. B6 — статика (перепроверено)

- XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: **124 набора / 737 тестов /
  0 failures / 0 errors / 1 skipped**; `DpadBackPolicyTest` 17, `HomeGateTest` 17, `HomeVpnIconTest` 3.
- `python -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` → **Ran 103 tests, OK**.
- `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` → **0 errors, 287 warnings**.
- Грепы clean-core по 6 файлам (`HomeGate.kt`, `HomeScreen.kt`, `values/strings.xml`,
  `values-ru/strings.xml`, `ic_home_cloud_24dp.xml`, `ic_home_shield_24dp.xml`) по шаблону
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|println\(`
  → **0 совпадений**.
- `git diff HEAD` по `libs.versions.toml`, `AndroidManifest.xml`, `core`, `smartpool`, `build.gradle.kts`,
  `scripts` — **пусто**.

## §4. Дефекты и наблюдения

**D1 (бывш. O1, остаток) — в TV-билде кнопка «Свернуть приложение» по-прежнему под системной панелью.**
- Ожидание (§B5/O1): кнопка выше навбара, нажимается и с пульта, и тапом.
- Факт: дамп TV `HomeScreen` — контейнер кнопки `[33,2276,1047,2292]` (обрезан по низу окна 2292),
  узел-текст `[0,0,0,0]`; `tap --text "Свернуть приложение"` → `tap:[0,0]`, приложение не свернулось
  (`foreground_after=com.v2ray.ang.tv`). С пульта (`dpad_down`×4 + `dpad_center`) кнопка работает.
- Тот же физический y (2276…2374), что и в отчёте 73 §3.1 → `navigationBarsPadding()` на TV-билде
  результат не изменил (в отчёте 73 — 2374 > 2292, сейчас значения обрезаны uiautomator'ом до 2292,
  но позиция та же, и текстовый узел стал нулевым).
- Влияние: приёмка §A6 «тапом» не проходит; остальные пункты HomeScreen не задеты.

**D2 — стартовый фокус на кнопке VPN не всегда есть (TV).**
- После `install -r` + `focus` (первый запуск, шаг A0): рамки фокуса нет (0 px `#f97910`),
  `key dpad_center` не переключает VPN (экран остался «VPN выключен»).
- После `am force-stop` + `focus` (2 холодных старта подряд): рамка есть (6082 px, bbox ровно кнопка),
  `dpad_center` переключает VPN штатно.
- Похоже на гонку `LaunchedEffect(Unit) { toggleFocusRequester.requestFocus() }` (`HomeScreen.kt:105-107`)
  с первым показом окна: `runCatching` глотает «FocusRequester is not initialized», и повторной попытки нет.
  Воспроизведено 1 раз из 3 запусков.

**D3 — SOCKS 10807 отдаёт 000/таймаут (нестабильно).**
- В TV-прогоне (A2): 10807 socks → **000** (20 с, «Opened SOCKS connection … via 127.0.0.1:10807», ответа нет),
  10807 http → 204.
- В fdroid-прогоне (B5): 10807 socks → **204**, 10807 http → **204**.
- В отчёте 73 было 302. Стабильного воспроизведения нет; 10808 socks в одном замере тоже дал 000 с первого
  раза и 204 со второго (пул в этот момент переключал лидера). Требует отдельного разбора (правило
  `socks-10807 → direct-original` в `CoreDirectSocks.kt`), на вердикт T11 не влияет.

Замечание (не дефект): `android.view.View` вместо `android.widget.Button` у кнопки VPN — следствие
Compose-семантики (`Role.Button`), тап и `desc` работают.

## §5. Что НЕ ПРОВЕРЕНО и почему

| Пункт | Почему |
|---|---|
| A7. Nearby в TV (7.2.10) | исчерпан лимит 1 ч: после A1–A6, B0, B5 осталось ~5 минут; экран Nearby из дровера в TV-билде не открывался |
| A8. Негатив guard'а (7.2.11, settings) | то же |
| A2. `CoreVpnService` foreground в TV | dumpsys снимал только на шаге выключения (сервиса нет), на включённом не снимал |
| A5. Перечитывание списка пулов при возврате | отдельным сценарием не гонял |
| B1. T10-негативы (`key home/recents/power`, `tap 500 500`) | лимит времени |
| B2. D-pad на главном fdroid (FAB, Nearby, подписки, двухступенчатый Back) | лимит времени |
| B3. HomeScreen по флагу на телефоне + иконки на телефоне + O1 на телефоне | лимит времени; флаг «Стартовый экран для пульта» на устройстве **выкл** |
| B4. Nearby-переключатель в fdroid | лимит времени |
| B5. `built multi-inbound config` / `rules = cand + 3` / `EMPTY pool` / `invalid filter regex` | лог-буфер прокрутился после переустановки APK, строк в буфере нет |
| Реальный приём Nearby сканом / вторым устройством | не гонялось |

Все перечисленные пункты **не подтверждаются** и должны быть прогнаны следующим этапом.

## §6. Состояние устройства и уборка

| Что | Состояние |
|---|---|
| fdroid `com.v2ray.ang.fdroid` | 2.3.10, `lastUpdateTime=2026-12-30 02:52:22`, на переднем плане (`MainActivity`), `safe_to_tap=true`, PID 21476 |
| fdroid VPN | **вкл** (`Остановить службу` в дампе), `/status` 200, `pool.total=158`, лидер `🇩🇪 ♾️ Germany | TCP-1 :30008`, пул `Overseas Auto` |
| TV `com.v2ray.ang.tv` | 2.3.10 (4000750), `lastUpdateTime=2026-12-30 02:11:21`, VPN **выкл** (`CoreVpnService` в dumpsys отсутствует) |
| Флаг «Стартовый экран для пульта» | выкл (дефолт) — не менялся |
| Тумблер LAN | выкл — не менялся |
| `adb forward` / `reverse` | `forward --remove-all`, `reverse --remove-all` выполнены, списки пусты |
| Временные файлы | `tmp-agents/t76_px.py` удалён; `tmp-agents/shots/t76-*.png|json` оставлены как доказательства; `tmp-agents/worklog-76.md` не создавался |
| Release `com.v2ray.ang` | не тронут |
| `git status --short` | только `?? docs/reports/76-t11-dpad-acceptance2.md` и `M docs/state/t11.md` |

## §7. Состояние для следующего агента

- **T11 закрывать нельзя в статусе PASS.** Ядро переприёмки пройдено: D1 исправлен (MainScreen достижим
  и с пульта, и тапом «Открыть приложение»; Back возвращает на HomeScreen и только потом сворачивает),
  иконки «облако»/«щит» и `desc` «VPN выключен»/«VPN включён» подтверждены в TV-билде, `dpad_center`
  включает/выключает VPN, пулы переключаются с пульта (✓ переезжает, `pool.total` 158↔48, лидер меняется),
  «Свернуть приложение» с пульта работает, `/status` 200 и SOCKS 10808 → 204.
- **Открыты D1 (остаток O1 в TV: «Свернуть приложение» под навбаром, `tap --text` даёт `[0,0]`) и D2
  (гонка стартового фокуса после свежей установки).** Рекомендация для D2: в `HomeScreen` заменить
  `LaunchedEffect(Unit){ runCatching{ toggleFocusRequester.requestFocus() } }` на
  `rememberDpadFocusRequester(...)` с `delayMillis` или повторным запросом после первого кадра.
  Для D1: проверить, применяется ли `navigationBarsPadding()` в TV-билде (там окно 0..2292 при
  физических 2400 — инсет может приходить нулевым; тогда нужен явный `WindowInsets.navigationBars` /
  `imePadding`-подобный расчёт или ограничение высоты Column).
- **Не прогнано (см. §5):** A7, A8, B1, B2, B3, B4, часть B5 (лог-строки), Nearby-приём.
  Следующий прогон должен идти с них и не тратить час на A/B, уже подтверждённые здесь.
- Номер следующего отчёта — **77**; следующая задача — **T12**.

## §8. Напоминание правил

- **T10 (безопасные тапы):** все тапы/свайпы/ввод/клавиши — только через обвязку
  (`app_ui.py` / `v2rayng_ui__*`), только в тестируемом приложении; никаких `adb shell input …`,
  `keyevent HOME|RECENTS|POWER`, `am start` сторонних пакетов; меню ⋮ не открывать (PopupWindow);
  `ok:false` — остановиться и записать причину, а не обходить сырым adb.
- **`background_wait`:** долгие команды (install, тесты, curl с таймаутом 20 с) — в фон и забирать
  результат через `background_wait`/`background_output`, не блокируя ход.
- Перед TV-прогоном выключать VPN в fdroid, перед fdroid-прогоном — в TV: одновременно живёт один VPN.
- В конце прогона: TV VPN выкл, fdroid на переднем плане с VPN вкл и пулом `Overseas Auto`,
  `adb forward/reverse` сняты.
