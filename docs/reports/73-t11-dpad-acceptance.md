# Отчёт 73 — T11, этап 3: приёмка D-pad и TV-билда на ca8fcf7 (часть 1: найден дефект D1)

**Этап:** 3 (приёмка на устройстве) задачи T11.
**Ветка/HEAD:** `clean-core`, `e2a7f53b` (коммит инструкции поверх `461e8eb8`), дерево на старте чистое.
**Устройство:** `ca8fcf7` (телефон, экран 1080×2400, окно приложения 1080×2292).
**Через что шёл:** **CLI** обвязки `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py --target <pkg> …` (весь прогон). CLI знает `--target`, `APP_UI_TARGET` и ключи `dpad_up|dpad_down|dpad_left|dpad_right|dpad_center` (проверено `--help`). MCP-инструмент `v2rayng_ui__app_status` отвечал (использован один раз для базового статуса fdroid); знает ли MCP `dpad_*` и `target` — **не проверял**, прогон целиком шёл через CLI.
**Итог части 1:** **FAIL — дефект D1** (в TV-билде кнопка «Открыть приложение» не открывает MainScreen). Остальные проверенные пункты 7.2 — `ПОДТВЕРЖДЕНО`; 7.1 (fdroid-регресс) и часть 7.2 — `НЕ ПРОВЕРЕНО` (прогон упёрся в лимит 1 час, шёл сначала по 7.2).

---

## §1 Подготовка

### 1.1 Артефакты (пересборка не потребовалась)

| Что | Путь | Размер, Б | mtime |
|---|---|---|---|
| fdroid arm64 | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 079 558 | 16:04 |
| tv arm64 | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 33 170 496 | 16:35 |

Оба APK новее исходников (HEAD `e2a7f53b` — только markdown-инструкция поверх `461e8eb8`), `universal`-варианты на месте. Gradle не запускался.

### 1.2 Установка TV-билда

```
adb -s ca8fcf7 install -r "V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk"
 → Performing Streamed Install
   Success
```

`adb -s ca8fcf7 shell pm list packages | Select-String v2ray`:

```
package:com.v2ray.ang            (release — не запускался и не трогался)
package:com.v2ray.ang.fdroid
package:com.v2ray.ang.tv         (новый)
package:com.v2raytun.android     (посторонний, не трогался)
```

`dumpsys package com.v2ray.ang.tv`: `versionName=2.3.10`, `versionCode=4000750`, `minSdk=24 targetSdk=37`,
`firstInstallTime=2026-12-29 17:18:34`, `lastUpdateTime=2026-12-29 17:18:34`,
`codePath=/data/app/~~9o4_1kXoSoBas9jvxJmIFA==/com.v2ray.ang.tv-O8Xk8BSqFQtAz8oZFhgXcw==`.

### 1.3 Состояние устройства до старта

- foreground: `com.v2ray.ang.fdroid` / `com.v2ray.ang.ui.main.MainActivity`, `safe_to_tap: true`, экран Awake, keyguard нет;
- fdroid-приложение в **VPN-режиме**, пул `Overseas Auto` (вкладка «⚡ Smart Pool (3)», в списке `✓ Overseas Auto`, `RU/RB Bridge`, `RU/RB Auto`), `GET http://127.0.0.1:29998/status → 200`;
- `adb forward tcp:29998 tcp:29998` поднят для прогона (в конце снят, см. §6).

### 1.4 Что пришлось сделать для TV-пакета (подготовка данных, не тапы)

- **VPN в fdroid выключен через обвязку** перед TV-прогоном (два VPN-приложения одновременно не живут): `tap --desc "Остановить службу"` → tap `[972,2266]`, результат: экран «Нет соединения», `GET /status → 000` (порт закрыт).
- **TV-пакет установлен впервые**, своих данных у него нет: первый дамп TV-HomeScreen показал «Профилей SmartPool пока нет». Чтобы приёмка пулов шла на реальной базе (`import sub`, пул `Overseas Auto`), рабочие данные fdroid (MMKV `files/mmkv`: `MAIN`, `SETTING`, `SUB`, `SERVER_AFF`, `SMARTPOOL_SUB_UPDATE`, `PROFILE_FULL_CONFIG`) перенесены в `com.v2ray.ang.tv` через `adb shell run-as … tar` (оба пакета debug); перед копированием оба приложения остановлены `am force-stop`. Тапов/ввода это не использовало. После переноса TV-HomeScreen показывает те же 3 пула, `✓ Overseas Auto`.
- **Согласие VPN для TV-пакета:** `appops get com.v2ray.ang.tv ACTIVATE_VPN` → `No operations. Default mode: ignore` (у fdroid — `ACTIVATE_VPN: allow`). Чтобы не тапать системный диалог согласия (правило безопасных тапов T10), выдано `appops set com.v2ray.ang.tv ACTIVATE_VPN allow`. Сам системный диалог согласия с пульта — **НЕ ПРОВЕРЕНО** (см. §5).

---

## §2 Вердикты

Пункты — из чек-листа отчёта 72 §7.

### 7.2 TV-билд (`com.v2ray.ang.tv`)

| Пункт | Вердикт | Доказательство |
|---|---|---|
| 1. Установка TV-APK, пакет рядом с fdroid, версии | **ПОДТВЕРЖДЕНО** | `install -r` → `Success`; `pm list packages` → `com.v2ray.ang.tv` рядом с `com.v2ray.ang.fdroid` и `com.v2ray.ang`; `versionName=2.3.10`, `versionCode=4000750`, `lastUpdateTime=2026-12-29 17:18:34` |
| 2. Обвязка с target=tv; негативы guard | **ПОДТВЕРЖДЕНО** | `--target com.v2ray.ang.tv status` при fdroid в foreground: `ok: True, is_target: False, safe_to_tap: False, reason: foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv`; `--target com.v2ray.ang.tv key dpad_center` → `ok: False`, `detail: guard before action: foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv` (keycode не отправлен); `--target com.v2ray.ang status|key` → `ok: false, error: dangerous_package: com.v2ray.ang is the release build and is never allowed`, `no command was sent`. Release-приложение **не запускалось** |
| 3. `focus` → TV на переднем плане | **ПОДТВЕРЖДЕНО** | `focus --target com.v2ray.ang.tv`: `foreground_before=com.v2ray.ang.fdroid → foreground_after=com.v2ray.ang.tv`; `status`: `foreground=com.v2ray.ang.tv`, `foreground_activity=…MainActivity`, `is_target: True`, `safe_to_tap: True` |
| 4. TV-главный = HomeScreen без флага, стартовый фокус на треугольнике | **ПОДТВЕРЖДЕНО** | Дамп: треугольник `android.view.View [313,25,768,480]`, статус «Нет соединения», список пулов, «Открыть приложение», «Свернуть приложение». Фокус-рамка (цвет `secondary` = RGB 249,121,16) после свежего запуска (force-stop → `focus` → 4 с): `triangle=5995 px`; рамка ушла на первую строку после первого `dpad_down`. Функционально: самый первый `dpad_center` после холодного запуска включил VPN (фокус стартует на треугольнике) |
| 5. VPN с пульта (вкл/выкл/вкл) | **ПОДТВЕРЖДЕНО** | `key dpad_center` на треугольнике → `/status 200` (лидер `🇫🇮 ♾️ Finland \| WebSocket-3`, порт 30054), SOCKS `10808 → 204`, `dumpsys activity services`: `ServiceRecord{… com.v2ray.ang.tv/com.v2ray.ang.service.CoreVpnService} isForeground=true`, на экране «Подключено. / Нажмите, чтобы проверить соединение.»; повторный `dpad_center` → «Нет соединения», `/status → 000`, `10808 → 000`, `CoreVpnService` в списке сервисов отсутствует; затем включено снова (`/status 200`) |
| 6. Селектор всех пулов | **ПОДТВЕРЖДЕНО (частично)** | В списке **3 пула**: `✓ Overseas Auto`, `RU/RB Bridge`, `RU/RB Auto` (все `clickable`). Фокус с пульта: треугольник → строка 1 → строка 2 → строка 3 → «Открыть приложение» (детектор рамки: `row1 → row2 → row3 → open_app_btn`). `dpad_center` на `RU/RB Bridge`: `✓` переехал на него, `pool.total` 158 → **48**, лидер сменился на `🇺🇸 🛰️ Обход бел. списков #7-2` (порт 30008), в `logcat -s SmartPool:*` — новый `Active Ring calibrated`, сервис перезапущен; возврат на `Overseas Auto` (`dpad_up` + `dpad_center`): `✓` вернулся, `pool.total=158`, лидер снова Finland WebSocket-3 :30054. **НЕ ПРОВЕРЕНО:** перечитывание списка после изменения пула в SmartPool-редакторе — редактор доступен только из MainScreen, а он недостижим (D1) |
| 7. «Свернуть приложение» | **ПОДТВЕРЖДЕНО (с пульта); тап — НЕ ПРОВЕРЕНО** | `dpad_down` до кнопки (рамка `[34,2276,1046,2374]`) → `dpad_center` → `dumpsys window`: `mCurrentFocus=com.oppo.launcher/com.oppo.launcher.Launcher` (приложение ушло в фон), `focus` возвращает (`foreground_before=com.oppo.launcher → foreground_after=com.v2ray.ang.tv`). Тап по этой кнопке через обвязку отдельно не делал |
| 8. Back = свернуть с первого нажатия | **ПОДТВЕРЖДЕНО** | `key back` с фокуса на кнопке «Свернуть приложение» → `foreground_after: com.oppo.launcher` (`mCurrentFocus` — launcher), `ok: True`; после `focus` + `dpad_up`×2 (рамка на строке `RU/RB Auto`, `[34,804,1046,898]`) `key back` → снова launcher с **одного** нажатия |
| 9. «Открыть приложение» → MainScreen; двухступенчатый Back там | **FAIL — дефект D1** | Рамка на кнопке «Открыть приложение» (`[34,2160,1046,2258]`), `dpad_center` ×2 → экран не сменился (дамп — HomeScreen); тап обвязкой `tap --text "Открыть приложение"` → `ok: True`, `tap: [540, 2210]` → дамп **по-прежнему HomeScreen** (`✓ Overseas Auto`, «Открыть приложение», «Свернуть приложение»). MainScreen в TV-билде недостижим (причина — §3.6) |
| 10. Nearby в TV-билде | **НЕ ПРОВЕРЕНО (блокировано D1)** | Вход в Nearby — из дровера MainScreen; MainScreen недостижим. Содержимое Nearby (`Отправить`, `Получить (сканировать QR)`, `Switch` «Передавать конфиги Gist») в TV-билде на устройстве не наблюдал |
| 11. Негатив guard'а: `am start -a android.settings.SETTINGS` | **НЕ ПРОВЕРЕНО** | Не дошёл (прогон прерван лимитом времени) |
| 12. Журнал/стабильность (`ui-harness.log`, отсутствие сырых `input`, `FATAL EXCEPTION`) | **НЕ ПРОВЕРЕНО** | Не проверял (кроме одного `logcat -d -t 200 | Select-String 'v2ray.ang|FATAL|HomeScreen|MainScreen'` — пустой вывод, этого недостаточно для вердикта) |
| 13. Список «физически не проверить» | **НЕ ПРОВЕРЕНО** | физический пульт/ТВ-бокс и `LEANBACK_LAUNCHER`-лончер, реальный приём Nearby по скану/Bluetooth, системный диалог согласия VPN с пульта, рантайм-разрешения Nearby с пульта — нет оборудования/второго устройства, и (по VPN-согласию) в этом прогоне выдано `appops set … ACTIVATE_VPN allow` вместо диалога |

### 7.1 fdroid-билд (регресс) — **все пункты НЕ ПРОВЕРЕНО**

| Пункт | Вердикт | Причина |
|---|---|---|
| 0. `install -r` fdroid, `lastUpdateTime`, `status` | **НЕ ПРОВЕРЕНО** | Прогон шёл сначала по 7.2 и упёрся в лимит 1 час; переустановка fdroid-APK не выполнялась (на устройстве осталась установленная ранее сборка fdroid из T9/T10) |
| 1. Регресс T10 (`key home|recents|power` → `key_not_allowed`, `tap 500 500` → `bad_args`, `dpad_center` ok) | **НЕ ПРОВЕРЕНО** | — |
| 2. D-pad на главном fdroid (фокус, VPN, Nearby, Подписки, двухступенчатый Back) | **НЕ ПРОВЕРЕНО** | — |
| 3. `HomeScreen` в fdroid по флагу «Стартовый экран для пульта» | **НЕ ПРОВЕРЕНО** | — |
| 4. Nearby-переключатель «Передавать конфиги Gist» в fdroid | **НЕ ПРОВЕРЕНО** | — |
| 5. Инварианты (`/status`, 10808/10807, порты, `rules = cand + 3`, лидер, отсутствие `FATAL`/`EMPTY pool`/`invalid filter regex`) | **НЕ ПРОВЕРЕНО** | — |
| 6. Статика (123/725/0/0/1, `103 OK` обвязки, линт 0/287, clean-core грепы, `git diff`) | **НЕ ПРОВЕРЕНО** | В этом прогоне не перепроверял (это быстрые команды — включить в переприёмку) |

---

## §3 Факты

### 3.1 TV-главный экран и стартовый фокус

Первый дамп TV-пакета сразу после установки (данных ещё нет):

```
  8 |  |  | android.view.View | 313,25,768,480 | clk=True   ← треугольник
  9 | Нет соединения                    | TextView | 437,497,643,535
 10 | Профилей SmartPool пока нет        | TextView | 351,569,730,607
 11 |  |  | android.view.View | 33,624,1047,723 | clk=True
 12 | Открыть приложение                 | TextView | 404,655,676,693
 14 |  |  | android.view.View | 33,740,1047,839 | clk=True
 15 | Свернуть приложение                | TextView | 400,771,681,809
```

(т.е. HomeScreen в TV-билде — главный без флага; при пустой базе — заглушка «Профилей SmartPool пока нет».)

После переноса данных (MMKV из fdroid) и `focus`, состояние VPN выключено:

```
 10 | ✓ Overseas Auto  | TextView | 33,558,1047,657 | clk=True
 12 | RU/RB Bridge     | TextView | 33,661,1047,760 | clk=True
 13 | RU/RB Auto        | TextView | 33,764,1047,863 | clk=True
 14 |  | View | 33,2160,1047,2259 | clk=True     ← «Открыть приложение»
 17 |  | View | 33,2276,1047,2292 | clk=True     ← «Свернуть приложение»
```

**Фокус-рамка.** В `ui_dump` состояние фокуса не отдаётся (поля `focused`/`selected` в JSON обвязки нет; Compose-рамка — это `Modifier.border(2.dp, colorScheme.secondary)`, `Dpad.kt:74`). Поэтому фокус определялся по скриншотам: цвет `secondary` на этом устройстве — RGB **(249,121,16)**, детектор считал пиксели этого цвета в рамке элемента (скрипты — `tmp-agents/scratch-73/`, удалены при уборке).

| Скриншот | Что в фокусе (по рамке) |
|---|---|
| свежий запуск (force-stop → `focus`, 4 с) | `triangle=5995` px — **треугольник** |
| `dpad_down` ×1 | строка 1 `✓ Overseas Auto` (рамка `[33,558,1047,657]`) |
| `dpad_down` ×2 | строка 2 `RU/RB Bridge` (`[33,699,1047,798]`, `ring_px=10758`) |
| `dpad_down` ×3 | строка 3 `RU/RB Auto` (`[34,804,1046,898]`) |
| `dpad_down` ×4 | кнопка «Открыть приложение» (`[34,2160,1046,2258]`) |
| `dpad_down` ×5 / ещё ниже | кнопка «Свернуть приложение» (`[34,2276,1046,2374]`) |

**Наблюдение (O1, не дефект по критериям).** Кнопка «Свернуть приложение» на **телефонном** экране рисуется до y=2374 при окне приложения до y=2292 (в `ui_dump` её `TextView` имеет bounds `0,0,0,0`, а `Button` — `33,2284,1047,2292`), т.е. нижняя часть кнопки уходит под системную навигационную панель; рамка фокуса при этом видна и `dpad_center`/Back срабатывают. Проявляется, когда список пулов не пуст (в состоянии «Профилей SmartPool пока нет» кнопка целиком в окне: `33,740,1047,839`). На ТВ-экране (ландшафт) не проверялось.

### 3.2 Негативы guard'а (target/allowlist)

```
$ python scripts\ui\app_ui.py --target com.v2ray.ang.tv --simple status
device_state: device            is_target: False        ok: True
error: foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv
reason: foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv
safe_to_tap: False              target: com.v2ray.ang.tv

$ python scripts\ui\app_ui.py --target com.v2ray.ang.tv --simple key dpad_center
ok: False   foreground: com.v2ray.ang.fdroid   foreground_after: com.v2ray.ang.fdroid
detail: guard before action: foreground=com.v2ray.ang.fdroid != com.v2ray.ang.tv
(exit status 3, keycode не отправлен)

$ python scripts\ui\app_ui.py --target com.v2ray.ang --simple status | key back
{"ok": false, "error": "dangerous_package: com.v2ray.ang is the release build and is never allowed",
 "detail": "target package rejected; no command was sent", "target": "com.v2ray.ang"}
```

### 3.3 VPN с пульта (TV)

```
key dpad_center → ok: True, key: dpad_center, keycode: 23
GET http://127.0.0.1:29998/status            → 200
curl -x socks5h://127.0.0.1:10808 http://www.gstatic.com/generate_204 → 204
curl -x http://127.0.0.1:10807  http://www.gstatic.com/generate_204   → 302  (не 204; для TV не критерий, в 7.1 — проверить)
dumpsys activity services com.v2ray.ang.tv:
  * ServiceRecord{228db8 u0 com.v2ray.ang.tv/com.v2ray.ang.service.CoreVpnService}
    isForeground=true foregroundId=1 foregroundNoti=Notification(channel=CORE_M_CH_ID_V2 …)
дамп экрана: «Подключено. / Нажмите, чтобы проверить соединение.»

повторный dpad_center → «Нет соединения»; /status → 000; 10808 → 000; CoreVpnService в списке сервисов отсутствует
третий dpad_center     → /status 200 (снова включено)
```

`/status` (TV, пул `Overseas Auto`): `leader={"remarks":"🇫🇮 ♾️ Finland | WebSocket-3","port":30054,…,"protocol":"vless","server":"cdn.dobrotogether.fun"}`, `pool={"total":158,"available":157,"inCooldown":1,"activeConnections":11,"baselineLatencyMs":177}`, секции `standbys`, `stash`, `cold`, `recruiter`, `memory`, `probe`, `subUpdate`, `routing` присутствуют.

### 3.4 Селектор пулов (TV)

- Пул-лист: `✓ Overseas Auto`, `RU/RB Bridge`, `RU/RB Auto` — 3 записи, у выбранной стоит `✓` и фон `secondaryContainer`.
- Переключение на `RU/RB Bridge` (`dpad_center`):

```
дамп: 12 | Overseas Auto | 33,596,1047,695
      13 | ✓ RU/RB Bridge | 33,699,1047,798      ← ✓ переехал
      14 | RU/RB Auto     | 33,802,1047,901
/status: pool {"total":48,"available":48,…}, leader "🇺🇸 🛰️ Обход бел. списков #7-2" port 30008
logcat -d -s SmartPool:* :
  17:56:04.470  I SmartPool: SmartPool: active leader → '🇩🇪 ♾️ Germany | TСP-1' (127.0.0.1:30008)
  17:56:04.476  I SmartPool: ⚡ [FastStart] Назначен Early Leader: '🇩🇪 ♾️ Germany | TСP-1' (1012ms)
  17:56:14.809  I SmartPool: Active Ring calibrated, 1 alive. Leader: '🇺🇸 🛰️ Обход бел. списков #7-2' (752ms)
```

- Возврат на прежний пул (`dpad_up` + `dpad_center`): `✓ Overseas Auto`, `pool.total=158`, лидер `🇫🇮 ♾️ Finland | WebSocket-3` :30054 — состояние восстановлено.

### 3.5 «Свернуть приложение» и Back

```
dpad_center на «Свернуть приложение» → mCurrentFocus=com.oppo.launcher/com.oppo.launcher.Launcher
focus --target com.v2ray.ang.tv       → foreground_before=com.oppo.launcher → foreground_after=com.v2ray.ang.tv (waited_ms=820)

key back (фокус на кнопке «Свернуть приложение») → ok: True, foreground_after: com.oppo.launcher
focus → dpad_up ×2 → рамка на строке RU/RB Auto [34,804,1046,898]
key back → foreground_after: com.oppo.launcher   (свёрнуто с одного нажатия)
```

### 3.6 Дефект D1 — «Открыть приложение» в TV-билде не открывает MainScreen

**Доказательство с устройства:**

```
рамка на кнопке «Открыть приложение» (скан рамки: box [34,2160,1046,2258])
key dpad_center (keycode 23, ok: True) ×2 → дамп: HomeScreen (✓ Overseas Auto, «Открыть приложение», «Свернуть приложение»)
tap --text "Открыть приложение" → ok: True, tap: [540, 2210] → дамп: HomeScreen (тот же)
```

**Причина (код, HEAD `e2a7f53b`):**

`V2rayNG\app\src\main\java\com\v2ray\ang\ui\main\MainActivity.kt:126-143`

```kotlin
var openMainList by remember { mutableStateOf(false) }
if (shouldShowHome(
        homeScreenEnabled = homeScreenEnabled && !openMainList,
        hasOverlay = false,
        isRunning = uiState.isRunning,
        tvBuild = BuildConfig.TV_BUILD,
    )
) {
    HomeScreen(…, onOpenApp = { openMainList = true }, …)
} else {
    MainScreen(…)
}
```

`V2rayNG\app\src\main\java\com\v2ray\ang\ui\main\HomeGate.kt:24-29`

```kotlin
fun shouldShowHome(
    homeScreenEnabled: Boolean,
    hasOverlay: Boolean,
    isRunning: Boolean,
    tvBuild: Boolean = false,
): Boolean = (tvBuild || homeScreenEnabled) && !hasOverlay
```

Намерение было «`openMainList` выключает HomeScreen», но `openMainList` подставляется в аргумент `homeScreenEnabled`, а гейт в TV-билде его перекрывает: `tvBuild = true` ⇒ `(true || …) && !false` = **всегда `true`**. Поэтому в TV-билде `openMainList = true` ни на что не влияет и ветка `MainScreen` недостижима — «Открыть приложение» визуально «нажимается», но экран не меняется. В fdroid-билде (`TV_BUILD=false`) этот путь работает (проверялось ранее отчётом 71; в этом прогоне 7.1 не прогонялся).

**Предлагаемый фикс (этап 2, мини-фикс):**

1. `HomeGate.shouldShowHome` — добавить явный параметр и не смешивать его с флагом:

```kotlin
fun shouldShowHome(
    homeScreenEnabled: Boolean,
    hasOverlay: Boolean,
    isRunning: Boolean,
    tvBuild: Boolean = false,
    openMainList: Boolean = false,
): Boolean = !openMainList && (tvBuild || homeScreenEnabled) && !hasOverlay
```

2. `MainActivity.kt:128-133` — передавать `homeScreenEnabled = homeScreenEnabled, openMainList = openMainList` (убрать `&& !openMainList` из аргумента).
3. `HomeGateTest` — кейсы: `tvBuild=true, openMainList=true` → `false`; `tvBuild=true, openMainList=false` → `true`; `homeScreenEnabled=true, openMainList=true` → `false`; `openMainList=true` при `hasOverlay=true` → `false`.
4. Проверка после фикса: в TV-билде `dpad` до «Открыть приложение» → `dpad_center` → дамп MainScreen (дровер «Профиль», вкладки, «⚡ Smart Pool»), `key back` → HomeScreen; в fdroid с включённым флагом — то же.

**Важно для оценки влияния:** из-за D1 в TV-билде недоступны **все** экраны приложения (подписки, настройки, SmartPool-редактор, Nearby). Самостоятельно исправлять код на этапе 3 запрещено — D1 передан в этап 2.

---

## §4 Дефекты

### D1 — TV-билд: кнопка «Открыть приложение» не открывает MainScreen (MainScreen недостижим)

- **Где:** `V2rayNG\app\src\main\java\com\v2ray\ang\ui\main\MainActivity.kt:126-143` и
  `V2rayNG\app\src\main\java\com\v2ray\ang\ui\main\HomeGate.kt:24-29`.
- **Симптом (устройство, `ca8fcf7`, `com.v2ray.ang.tv`, сборка `2.3.10` / `versionCode 4000750`):**
  рамка фокуса на кнопке «Открыть приложение» (`[34,2160,1046,2258]`), `dpad_center` ×2 (keycode 23, `ok: True`)
  → экран не меняется (дамп — HomeScreen); `tap --text "Открыть приложение"` → `ok: True`, `tap: [540, 2210]`
  → дамп всё ещё HomeScreen (треугольник, «Подключено…», `✓ Overseas Auto`, «Открыть приложение», «Свернуть приложение»).
- **Причина:** `openMainList` передаётся в `shouldShowHome(homeScreenEnabled = homeScreenEnabled && !openMainList, …,
  tvBuild = BuildConfig.TV_BUILD)`; в гейте условие `(tvBuild || homeScreenEnabled) && !hasOverlay` при `tvBuild = true`
  истинно всегда, поэтому `openMainList = true` не выключает HomeScreen и ветка `MainScreen(...)` не выбирается.
  В fdroid-билде (`TV_BUILD = false`) `&& !openMainList` работает, поэтому там дефект не виден.
- **Влияние:** в TV-билде недоступны подписки, настройки, SmartPool-редактор и Nearby — то есть из TV-приложения
  нельзя настроить пулы/подписки, включить «Передавать конфиги Gist», попасть в дровер и т.д. Приёмка п. 7.2.9, 7.2.10
  заблокирована.
- **Предлагаемый фикс:** см. §3.6 (параметр `openMainList` в `shouldShowHome`, передача `homeScreenEnabled` и
  `openMainList` отдельными аргументами, кейсы в `HomeGateTest`).
- **Статус:** исправление — **этап 2 (мини-фикс), отчёт 74**; переприёмка — **отчёт 75**.

Иных дефектов на прогнанной части не выявлено (наблюдение O1 из §3.1 — косметическое, дефектом не считаю:
кнопка доступна и с пульта, и по фокусу, и по Back, воспроизводится только на портретном телефонном экране).

---

## §5 Что НЕ ПРОВЕРЕНО и почему

**Не прогнано из-за лимита времени (1 час на этап; прогон начат с 7.2 — приоритет владельца):**

- **7.2.10** Nearby в TV-билде (блокировано D1: входа в дровер/MainScreen нет);
- **7.2.11** негатив guard'а через `am start -a android.settings.SETTINGS` (не дошёл);
- **7.2.12** журнал `tmp-agents/ui-harness.log` (`tool=key` с `dpad_*` и `"target": "com.v2ray.ang.tv"`, отсутствие сырых `input tap`), `FATAL EXCEPTION` в logcat (смотрел только `logcat -d -t 200` — пусто, этого мало для вердикта);
- **7.2.7** тап по кнопке «Свернуть приложение» (с пульта подтверждено);
- **7.2.6** перечитывание списка пулов после изменения пула в SmartPool-редакторе (редактор недостижим, D1);
- **весь 7.1** — fdroid-регресс: п. 0 (`install -r` fdroid-APK и `lastUpdateTime`), 1 (регресс T10: `key home/recents/power`, `tap 500 500`), 2 (D-pad на главном, VPN, Nearby, Подписки, двухступенчатый Back), 3 (`HomeScreen` по флагу «Стартовый экран для пульта» + выключение флага), 4 (Nearby-переключатель «Передавать конфиги Gist»), 5 (инварианты: `/status` все секции, 10808/10807/10809, порты, `rules = cand + 3`, смена лидера, отсутствие `FATAL EXCEPTION`/`EMPTY pool`/`invalid filter regex`), 6 (статика: 123/725/0/0/1, `103 OK` обвязки, линт 0/287, clean-core грепы, `git diff` по `libs.versions.toml`/`AndroidManifest.xml`/`core`/`smartpool`, `build.gradle.kts` в `461e8eb8`);
- **7.1.5 частично:** при прогоне TV наблюдалось `10807 → 302` (не 204) на `http://www.gstatic.com/generate_204` — это не исследовалось (в TV-прогоне критерием не было), в 7.1 перепроверить.

**Принципиально не проверить на этом стенде (нужен ТВ-бокс/пульт/второе устройство):**

- физический D-pad-пульт и `LEANBACK_LAUNCHER`-лончер (устройство — телефон, приложение запускается тапом/`am start`);
- реальный приём Nearby по скану QR / Bluetooth / Wi-Fi Direct;
- системный диалог согласия VPN с пульта (вместо него выдан `appops set com.v2ray.ang.tv ACTIVATE_VPN allow`, см. §1.4);
- рантайм-разрешения Nearby (NEARBY_WIFI_DEVICES и т.п.) с пульта.

**Что должно войти в переприёмку (отчёт 75):** все пункты 7.1 (0–6) + 7.2.9 (после D1), 7.2.10, 7.2.11, 7.2.12, тап по «Свернуть приложение», перечитывание списка пулов, `10807 → 204`.

---

## §6 Состояние устройства и уборка

**Уборка выполнена (всё через обвязку и `adb`, без сырых `input`):**

1. VPN в TV-приложении **выключен**: `focus --target com.v2ray.ang.tv` → `dpad_up` ×5 (фокус на треугольник) → `dpad_center` → экран «Нет соединения», `GET http://127.0.0.1:29998/status → 000`.
2. fdroid-приложение возвращено на передний план и **VPN включён**: `focus --target com.v2ray.ang.fdroid` → `tap --desc "Запустить службу"` (tap `[972,2266]`) → экран «Подключено. / Нажмите, чтобы проверить соединение.», `/status → 200`, лидер `🇩🇪 🎮 ♾️ Germany | Hysteria2-1` (порт 30018), `pool={"total":158,"available":157,"inCooldown":1,"activeConnections":52}`, SOCKS `10808 → 204`.
3. `adb -s ca8fcf7 forward --remove-all` (сняты 29998/10808/10807) и `reverse --remove-all`; `/data/local/tmp/fdroid-mmkv.tar` удалён.
4. Временные файлы прогона (`tmp-agents/scratch-73/` — скрипты детектора рамки, скриншоты, дампы, `status-*.json`) удалены; `tmp-agents/worklog-73.md` не создавался; скриншоты в `tmp-agents/shots/` (игнорируются git) оставлены.
5. Приложения оставлены установленными: `com.v2ray.ang.fdroid` (VPN вкл, пул `Overseas Auto`), `com.v2ray.ang.tv` (VPN выкл). Release `com.v2ray.ang` не запускался и не изменялся.

**Фактическое состояние на выходе:**

| Что | Значение |
|---|---|
| foreground | `com.v2ray.ang.fdroid`, `MainActivity` |
| VPN fdroid | вкл, пул `Overseas Auto` (158 нод), `/status 200`, 10808 → 204 |
| VPN TV | выкл («Нет соединения») |
| тумблер LAN (fdroid) | не трогал (был выкл) |
| флаг «Стартовый экран для пульта» (fdroid) | не трогал (выкл, дефолт) |
| `com.v2ray.ang.tv` | установлен (`2.3.10` / 4000750), согласие VPN выдано через `appops set … ACTIVATE_VPN allow` |
| данные TV | MMKV перенесены из fdroid-пакета (те же 3 пула, `✓ Overseas Auto`) |
| `adb forward` / `reverse` | сняты |
| `git status --short` | `?? docs/reports/73-t11-dpad-acceptance.md`, ` M docs/state/t11.md` |

**Что стоит знать следующему агенту о стенде:** для TV-пакета согласие VPN уже выдано (`appops … ACTIVATE_VPN: allow`), данные (MMKV) уже перенесены — повторная подготовка не нужна. При `force-stop` одного приложения MMKV второго не трогается.

---

## §7 Состояние для следующего агента

- **Вердикт этапа 3 (часть 1): FAIL — дефект D1.** T11 **не закрывается**.
- **Подтверждено на устройстве (в приложении, TV-билд):** установка `com.v2ray.ang.tv`; обвязка с `--target`/allowlist (негативы guard'а); TV-главный = `HomeScreen` без флага; стартовый фокус на треугольнике; VPN с пульта вкл/выкл/вкл; селектор всех пулов (3 пула, `✓`, переключение с перезапуском сервиса и сменой лидера, возврат); «Свернуть приложение» с пульта; Back = свернуть с первого нажатия (с кнопки и со строки пула).
- **Дефект:** D1 (§4) — TV-билд, «Открыть приложение» не открывает MainScreen.
- **Последовательность дальше:**
  1. **отчёт 74** — этап 2, мини-фикс D1 (`HomeGate.shouldShowHome` + `MainActivity` + `HomeGateTest`), пересборка `tv` и `fdroid` debug APK;
  2. **отчёт 75** — этап 3, переприёмка: **весь 7.1** (fdroid-регресс 0–6, включая статику и инварианты) + **7.2.9–7.2.13** (после фикса), тап по «Свернуть приложение», перечитывание списка пулов, `10807 → 204`;
  3. далее — 76–78 (T12).
- **Правила, действующие для следующего прогона:** субагента всегда ждать через `background_wait` циклом до завершения + `background_output` (на `background_wake` не полагаться); правило безопасных тапов T10 — все тапы/свайпы/ввод/клавиши только через обвязку `app_ui.py` / MCP `v2rayng_ui__*`, ничего через сырой `adb shell input`, при `ok:false` — остановиться и записать причину.
- **Совет по методике:** состояние фокуса Compose в `ui_dump` не отдаётся — рамка определяется по цвету `colorScheme.secondary` (на этом устройстве RGB 249,121,16) на скриншоте; при работающем VPN у треугольника своя акцентная обводка, поэтому там «рамка треугольника» неоднозначна (использовать поведение: `dpad_center`).

