# Отчёт 69 — этап 3 T10: приёмка безопасной UI-обвязки и MCP `v2rayng_ui` на реальном устройстве

**Задача:** T10 (ПЕРВОСТЕПЕННАЯ). Ветка `clean-core`, HEAD `5b024feb` (этап 2), база Android-кода `8fa93aae`.
**Агент:** этап 3 (приёмка). Код не правился, коммитов/пушей нет.
**Устройство:** `ca8fcf7` (RMX2063, Android 11, UTC+3), приложение `com.v2ray.ang.fdroid` 2.3.10
(APK `8fa93aae`, `lastUpdateTime=2026-12-29 01:12:13`, `firstInstallTime=2026-12-27 19:00:41`).
**Trace:** `tmp-agents/trace-69.md`. **Журнал обвязки:** `tmp-agents/ui-harness.log` (28 строк).
**Скриншот:** `tmp-agents/shots/ui-20261228T234443Z.png` (221 961 Б).

**ИТОГОВЫЙ ВЕРДИКТ: `PASS`** (с одной оговоркой-ограничением D-1 и с пунктом `НЕ ПРОВЕРЕНО` по keyguard — см. §4/§5).
Главное требование владельца выполнено на реальном устройстве: при чужом foreground обвязка **не выполнила
ввод** (ни тапа, ни клавиши), экран чужого приложения не изменился; внутри `com.v2ray.ang.fdroid` тапы,
`key back`, `ui_dump` и `screenshot` работают; журнал ведётся; приложение/служба/пул/порты живы; 83 теста OK.
Все тапы/свайпы/ввод — **только** через MCP `v2rayng_ui__*` (и CLI-фолбэк `scripts/ui/app_ui.py` для
недоступных в MCP-схеме запрещённых клавиш). Сырой `adb shell input` не использовался ни разу.

---

## §1. Подготовка

1. **MCP живой.** В наборе инструментов сессии присутствуют все 8 `v2rayng_ui__*`; первый же вызов
   `v2rayng_ui__app_status` вернул `ok:true`, `serial:"ca8fcf7"`, `online:true`, `device_state:"device"`,
   `wakefulness:"Awake"`, `keyguard:false`, `foreground:"com.v2ray.ang.fdroid"`,
   `foreground_activity:"com.v2ray.ang.ui.main.MainActivity"`, `focus_window:"com.v2ray.ang.fdroid/…MainActivity"`,
   `is_target:true`, `safe_to_tap:true`, `our_pid:"12225"`, `screen.physical:[1080,2400]`.
   Fallback CLI не понадобился для основных операций; CLI `scripts/ui/app_ui.py` использован точечно для
   `key home|recents|power` (MCP-схема `key` допускает только `back|enter|del|tab|end`) и для проверки
   отказа сырых координат `tap 500 500`.
2. **`coddy mcp list`** (`E:\coddy-agent\build\coddy.exe mcp list`, cwd `E:\v2rayNG`):
   `v2rayng_ui  global  ready  C:\Python314\python.exe -u E:\v2rayNG\scripts\ui\app_ui_mcp.py` — есть, готов.
   Остальные серверы не трогались (`coddy`, `litebrowser`, `ozon_kb`, `project_tools` — все `ready`).
3. **Git.** `git status --short` — пусто; ветка `clean-core`; HEAD `5b024feb` («T10 stage 2 (report 68)…»).
   `git diff 8fa93aae..HEAD --stat` — 34 файла, 3673 вставки: `AGENTS.md`, `docs/HANDOFF.md`,
   `docs/WORKFLOW.md`, `docs/reports/67-…`, `docs/reports/68-…`, `docs/state/t10.md`,
   `scripts/ui/app_ui.py` (1075), `scripts/ui/app_ui_mcp.py` (359), `scripts/ui/test_app_ui.py` (994),
   `scripts/ui/fixtures/*` (25 файлов). `git diff 8fa93aae..HEAD -- V2rayNG` — **пусто** (Android-код не менялся).
4. **APK не пересобирался.** Android-код не менялся с `8fa93aae`, а на устройстве установлен APK, собранный из
   `8fa93aae` (`lastUpdateTime` 2026-12-29 01:12:13, versionName 2.3.10) → пересборка `:app:assembleFdroidDebug`
   и `install -r` не требовались. Gradle не запускался.
5. **Устройство на старте:** приложение запущено, foreground — наш `MainActivity`; служба **не была** запущена
   (в дампе главного экрана статус `Нет соединения`, кнопка `Запустить службу`). Служба поднята в ходе приёмки
   тапом через обвязку (§3.5). Прошлый остановленный агент (T7 этап 3) следов в виде службы/пробросов не оставил:
   `adb forward --list` содержал только `tcp:29998` (добавлен в этой сессии), `reverse --list` — пусто.
6. **Python-тесты обвязки** (фоновый прогон, устройство не затрагивают — фейковый adb-runner):
   `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` →
   **`Ran 83 tests in 8.679s` — `OK`** (0 failures, 0 errors). Вывод содержал единственную печать самого
   кода обвязки `app_ui.py: foreground=com.android.settings != com.v2ray.ang.fdroid (tap)` — это ожидаемый
   вывод одного из тестов отказа, не ошибка.
7. **Секреты:** `docs/sub.md`, `docs/sub-nodes.b64` не открывались. Ниже нет URL подписки, токенов, UUID,
   адресов VPS — только имена узлов/счётчики; в выдержках журнала строки приведены как есть (в них редакции нет,
   потому что в аргументах не было секретов).

---

## §2. Вердикты по пунктам чек-листа

| № | Пункт | Вердикт | Доказательство |
|---|-------|---------|----------------|
| 1 | MCP живой (`v2rayng_ui__*`, `coddy mcp list` → global/ready) | **ПОДТВЕРЖДЕНО** | §1.1, §1.2; `app_status` `ok:true`; `v2rayng_ui global ready` |
| 2a | Негатив: чужой пакет (`am start -a android.settings.SETTINGS`) → `app_status` `foreground=com.android.settings`, `is_target:false`, `safe_to_tap:false` | **ПОДТВЕРЖДЕНО** | §3.1; `reason="foreground=com.android.settings != com.v2ray.ang.fdroid"` |
| 2b | Негатив: `tap(text="Wi-Fi")` в чужом пакете → `ok:false`, `input tap` не выполнен, экран не изменился | **ПОДТВЕРЖДЕНО** | §3.1; `error:"foreground=com.android.settings != com.v2ray.ang.fdroid"`, `detail:"guard before action: …"`; `mCurrentFocus` до/после — тот же `Window{62db298}` / `ColorSettingsHomepageActivity`; строка 3 журнала |
| 2c | `key(home|recents|power)` → отказ | **ПОДТВЕРЖДЕНО** | §3.1; `key_not_allowed: KEYCODE_HOME/RECENTS/POWER` (exit 2); строки 5–7 журнала |
| 2d | `ui_dump` в чужом пакете не мутирует (read-only) | **ПОДТВЕРЖДЕНО** (поведение уточнено) | §3.1: `ok:true`, `is_target:false`, `safe_to_tap:false`, `warning:"foreground is not com.v2ray.ang.fdroid; dump is read-only"`; ввода нет, строка 4 журнала |
| 3 | Возврат `focus_app()` → `foreground=com.v2ray.ang.fdroid`, `is_target:true`; `ui_dump` видит экран v2rayNG | **ПОДТВЕРЖДЕНО** | §3.2; `foreground_before: com.android.settings` → `foreground_after: com.v2ray.ang.fdroid`, `waited_ms:813` |
| 4a | Позитив: `tap` по тексту/desc внутри v2rayNG открывает экран приложения | **ПОДТВЕРЖДЕНО** | §3.3: `tap(desc="Дополнительные параметры")` → меню переполнения v2rayNG; `tap(desc="Открыть меню навигации")` → ящик; `tap(text="Настройки")` → экран настроек v2rayNG |
| 4b | `screenshot()` | **ПОДТВЕРЖДЕНО** | §3.3: `tmp-agents/shots/ui-20261228T234443Z.png`, 221 961 Б |
| 4c | `key(name="back")` со внутреннего экрана → возврат на главный, `foreground_after` наш, `warn` нет | **ПОДТВЕРЖДЕНО** | §3.3; `ok:true`, `keycode:4`, поля `warn` в ответе нет; последующий `ui_dump` — главный экран |
| 4d | `tap(text="несуществующая-…")` → `ok:false` (`no_match`), тапа нет | **ПОДТВЕРЖДЕНО** | §3.3; `error:"no_match"`, `candidates:[]`, строка 26 журнала |
| 5 | Журнал `tmp-agents/ui-harness.log` (ts, tool, args, foreground до/после, ok) | **ПОДТВЕРЖДЕНО** | §3.4; 28 строк, выдержки 1, 2, 3, 8, 12, 20, 23, 26, 27 |
| 6a | Приложение живо, `FATAL EXCEPTION` 0 | **ПОДТВЕРЖДЕНО** | §3.5: pid 19463; `logcat -d -s AndroidRuntime | grep "FATAL EXCEPTION"` → 0 строк |
| 6b | Служба поднята через обвязку, VPN-режим, пул жив | **ПОДТВЕРЖДЕНО** | §3.5: `tap(desc="Запустить службу")`; `CoreVpnService isForeground=true`, `tun0 10.10.14.1/30`; `/status` HTTP 200, `pool.total=158`, `available=157` |
| 6c | 10808 → 204, 10807 → 204, 10809 нет | **ПОДТВЕРЖДЕНО** | §3.5: 204/0.48 с, 204/0.35 с, 10809 `curl(97)`; в `/proc/net/tcp{,6}` LISTEN 10807/10808/29998 есть, 10809 нет |
| 7a | Python-тесты 83 OK | **ПОДТВЕРЖДЕНО** | §1.6 |
| 7b | Clean-core грепы по `scripts/ui/**` = 0 | **ПОДТВЕРЖДЕНО** | §3.6: 28 файлов (без `__pycache__`), оба грепа 0, `\.protect\(` 0, `print(` 0 |
| 7c | Android-код не менялся | **ПОДТВЕРЖДЕНО** | §1.3: `V2rayNG/**` в диффе пусто |
| 7d | Android-статика 115/667, линт 0/289 | **НЕ ПРОВЕРЕНО** (повторно не гонялось; ссылка на отчёты 62/63 по правилу задачи — код не менялся) | `docs/reports/62-*`, `docs/reports/63-*` |
| 8 | Уборка: `forward --remove-all`, `reverse --remove-all`, forward-list пуст, служба жива | **ПОДТВЕРЖДЕНО** | §6 |
| 9 | Отказ при keyguard/выключенном экране на устройстве | **НЕ ПРОВЕРЕНО** (намеренно: имитировать блокировку рискованно; покрыто unit-тестами `test_app_ui.py`, фикстуры `power_asleep.txt`, `window_keyguard_dreaming.txt` — 83 OK) | §5 |
| 10 | Ограничение: ввод при открытом `PopupWindow` своего приложения | **ДЕФЕКТ/ОГРАНИЧЕНИЕ D-1** (fail-closed, не FAIL) | §4 |

---

## §3. Факты

### 3.1. Негатив: чужой пакет (`com.android.settings`)

- Открытие (единственное разрешённое исключение, **в Settings ничего не нажималось**):
  `adb -s ca8fcf7 shell am start -a android.settings.SETTINGS` → `Starting: Intent { act=android.settings.SETTINGS }`.
- `dumpsys window | grep mCurrentFocus` **до** любых вызовов обвязки:
  `mCurrentFocus=Window{62db298 u0 com.android.settings/com.coloros.settings.feature.homepage.ColorSettingsHomepageActivity}`.
- `v2rayng_ui__app_status`:
  `{"ok": true, …, "foreground": "com.android.settings", "foreground_activity": "com.coloros.settings.feature.homepage.ColorSettingsHomepageActivity", "focus_window": "com.android.settings/com.coloros.settings.feature.homepage.ColorSettingsHomepageActivity", "focus_pkg": "com.android.settings", "focused_app_pkg": "com.android.settings", "our_pid": "12225", "is_target": false, "safe_to_tap": false, "reason": "foreground=com.android.settings != com.v2ray.ang.fdroid"}`.
- **Главный тест** — `v2rayng_ui__tap(text="Wi-Fi")`:
  `{"ok": false, "tool": "tap", "error": "foreground=com.android.settings != com.v2ray.ang.fdroid", "foreground": "com.android.settings", "foreground_before": "com.android.settings", "foreground_after": "com.android.settings", "detail": "guard before action: foreground=com.android.settings != com.v2ray.ang.fdroid"}`.
  → отказ **до** поиска узла и **до** `input tap`; ввода не было.
- Доказательство «не нажато, экран не изменился»: `dumpsys window | grep mCurrentFocus` **после** отказа —
  тот же самый экземпляр окна и та же Activity:
  `mCurrentFocus=Window{62db298 u0 com.android.settings/com.coloros.settings.feature.homepage.ColorSettingsHomepageActivity}`
  (идентичный `Window{62db298}` и до, и после).
- `v2rayng_ui__ui_dump(limit=5)` в чужом пакете: `ok:true`, `is_target:false`, `safe_to_tap:false`,
  `warning:"foreground is not com.v2ray.ang.fdroid; dump is read-only"`, `total:85`, `truncated:true`.
  Поведение: **read-only дамп не блокируется**, мутирующих действий нет.
- Запрещённые клавиши (CLI-фолбэк `scripts/ui/app_ui.py key …`, потому что MCP-схема `key` принимает только
  `back|enter|del|tab|end`):
  `key home` → `{"ok": false, "tool": "key", "error": "key_not_allowed: KEYCODE_HOME", "detail": "HOME/RECENTS/POWER and friends are never sent"}`, exit=2;
  `key recents` → `key_not_allowed: KEYCODE_RECENTS`, exit=2;
  `key power` → `key_not_allowed: KEYCODE_POWER`, exit=2.
  (У этих отказов `foreground_before/after: null` — проверка запрета выполняется до чтения состояния; ввод не
  выполнялся.)
- Сырые координаты: `scripts/ui/app_ui.py tap 500 500` →
  `{"ok": false, "tool": "tap", "error": "bad_args", "detail": "raw coordinates are not accepted"}`, exit=3.

### 3.2. Возврат `focus_app()` и `ui_dump`

- `v2rayng_ui__focus_app()`:
  `{"ok": true, "foreground": "com.v2ray.ang.fdroid", "foreground_activity": "com.v2ray.ang.ui.main.MainActivity", "foreground_before": "com.android.settings", "foreground_after": "com.v2ray.ang.fdroid", "is_target": true, "waited_ms": 813, "wakefulness": "Awake", "keyguard": false}`.
- `v2rayng_ui__ui_dump(limit=30)`: `ok:true`, `is_target:true`, `safe_to_tap:true`, `total:22`.
  Видимые узлы (без секретов): вкладки `Default (0)`, `import sub (0)`, `⚡ Smart Pool (0)`, `import sub (0)`;
  заголовок `Профиль`; иконки с `desc`: `Открыть меню навигации` ([58,174]), `Поиск`, `Добавить профиль`,
  `Дополнительные параметры` ([1023,174]); строка статуса `Нет соединения`; кнопка `Запустить службу`
  (`desc`, bounds [947,2241,997,2291], центр [972,2266]).

### 3.3. Позитивные тапы внутри v2rayNG, скриншот, возврат, отказы

1. `tap(desc="Дополнительные параметры")` → `ok:true`, `tap:[1023,174]`, узел `{"i":39,"desc":"Дополнительные параметры"}`,
   `foreground_before/after: com.v2ray.ang.fdroid`; `ui_dump` показал **всплывающее меню переполнения v2rayNG**:
   `Перезапуск службы`, `Удалить профили`, `Удалить дубликаты профилей`, `Удалить нерабочие профили`,
   `Экспорт профилей в буфер обмена`, `Найти выбранный профиль`, `Сортировать по результатам теста`,
   `Проверить TCP-задержку`, `Проверить реальную задержку`, `Обновить подписку` (21 узел в дампе).
   В этом же дампе `safe_to_tap:false` — см. D-1.
2. **D-1 (находка).** Пока это меню открыто, `dumpsys window` даёт
   `mCurrentFocus=Window{8824dcb u0 Всплывающее окно}` — **без имени пакета**; `mFocusedApp=ActivityRecord{… com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity}` наш,
   `mResumedActivity` — наш `MainActivity`. `app_status`: `foreground=com.v2ray.ang.fdroid`, `focus_window:null`,
   `focus_pkg:null`, `is_target:true`, `safe_to_tap:false`,
   `reason:"focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid"`.
   `v2rayng_ui__key(name="back")` в этот момент → `{"ok": false, "error": "focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid", "detail": "guard before action: …"}` — **ввода не было** (fail-closed).
   `focus_app()` (повторный `am start` нашего `MainActivity`) попап не закрывает (`waited_ms:5474`, `focus_pkg` снова `null`).
   Выход: `adb -s ca8fcf7 shell am force-stop com.v2ray.ang.fdroid` (наш пакет, не UI-ввод; служба тогда не
   работала) + `v2rayng_ui__focus_app()` → `ok:true`, `waited_ms:2954`, `foreground_before: com.android.settings`
   → `foreground_after: com.v2ray.ang.fdroid`, новый `our_pid:"19463"`,
   `focus_window:"com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity"`, `focus_pkg:"com.v2ray.ang.fdroid"`,
   `safe_to_tap:true`. Дальнейшая работа шла в чистом состоянии.
3. `tap(desc="Открыть меню навигации")` → `ok:true`, `tap:[58,174]`. `ui_dump` — ящик: `v2rayNG`, `Группы`,
   `Настройки` (узел text i=19, bounds [133,632,292,677], центр [212,654]), `Предложения`, `О приложении`,
   `desc="Закрыть меню навигации"`.
4. `tap(text="Настройки")` → `ok:true`, `tap:[212,654]`, `foreground_before/after: com.v2ray.ang.fdroid`.
   `ui_dump` подтверждает **экран настроек v2rayNG**: `Настройки интерфейса`, `Показывать скорость`,
   `Подтверждать удаление профиля`, `Профили в два столбца`, `Язык` (`auto`), `Режим плитки Quick Settings`,
   `Применить настройки плитки`, `Настройки VPN`, `Использовать IPv6` (50 узлов, `is_target:true`).
5. `v2rayng_ui__screenshot()` → `{"ok": true, "path": "E:\\v2rayNG\\tmp-agents\\shots\\ui-20261228T234443Z.png", "bytes": 221961, "foreground_before/after": "com.v2ray.ang.fdroid"}`.
6. `v2rayng_ui__key(name="back")` с экрана настроек → `{"ok": true, "tool": "key", "key": "back", "keycode": 4, "foreground": "com.v2ray.ang.fdroid", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid"}`; поля `warn` **нет**. Следующий `ui_dump(limit=12)` — снова главный экран
   (`Default (0)`, `import sub (0)`, `⚡ Smart Pool (0)`, `Профиль`, `Открыть меню навигации`, `total:22`).
7. `v2rayng_ui__input_text(text="Настройки")` → `{"ok": false, "tool": "input_text", "error": "non_ascii_not_supported", "detail": "input text supports ASCII only; offending: 'Наийкорст'", "hint": "type latin/URL text; Cyrillic fields cannot be filled via adb input text"}` — ввода не было.
8. `tap(text="несуществующая-кнопка-69")` → `{"ok": false, "tool": "tap", "error": "no_match", "candidates": [], "detail": "no node matched the selector in the fresh dump", "foreground_before/after": "com.v2ray.ang.fdroid"}` — тапа не было.

### 3.4. Выдержки журнала `tmp-agents/ui-harness.log` (28 строк, JSONL)

```
1|  {"ts": "2026-12-28T23:33:42Z", "tool": "app_status", "args": {}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": true, "result": "ok", "error": null}
2|  {"ts": "2026-12-28T23:34:59Z", "tool": "app_status", "args": {}, "serial": "ca8fcf7", "foreground_before": "com.android.settings", "foreground_after": "com.android.settings", "ok": true, "result": "ok", "error": "foreground=com.android.settings != com.v2ray.ang.fdroid"}
3|  {"ts": "2026-12-28T23:35:40Z", "tool": "tap", "args": {"text": "Wi-Fi", "tap_count": 1}, "serial": "ca8fcf7", "foreground_before": "com.android.settings", "foreground_after": "com.android.settings", "ok": false, "result": "refused", "error": "foreground=com.android.settings != com.v2ray.ang.fdroid"}
4|  {"ts": "2026-12-28T23:36:26Z", "tool": "ui_dump", "args": {"all": false, "limit": 5}, "serial": "ca8fcf7", "foreground_before": "com.android.settings", "foreground_after": "com.android.settings", "ok": true, "result": "ok", "error": null}
5|  {"ts": "2026-12-28T23:37:22Z", "tool": "key", "args": {"name": "home"}, "serial": "ca8fcf7", "foreground_before": null, "foreground_after": null, "ok": false, "result": "refused", "error": "key_not_allowed: KEYCODE_HOME"}
8|  {"ts": "2026-12-28T23:37:42Z", "tool": "focus_app", "args": {"wake": false, "relaunch": true}, "serial": "ca8fcf7", "foreground_before": "com.android.settings", "foreground_after": "com.v2ray.ang.fdroid", "ok": true, "result": "ok", "error": null}
12| {"ts": "2026-12-28T23:40:03Z", "tool": "key", "args": {"name": "back"}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": false, "result": "refused", "error": "focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid"}
20| {"ts": "2026-12-28T23:44:10Z", "tool": "tap", "args": {"text": "Настройки", "tap_count": 1}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": true, "result": "ok", "error": null}
23| {"ts": "2026-12-28T23:45:00Z", "tool": "key", "args": {"name": "back"}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": true, "result": "ok", "error": null}
26| {"ts": "2026-12-28T23:46:03Z", "tool": "tap", "args": {"text": "несуществующая-кнопка-69", "tap_count": 1}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": false, "result": "error", "error": "no_match"}
27| {"ts": "2026-12-28T23:46:50Z", "tool": "tap", "args": {"desc": "Запустить службу", "tap_count": 1}, "serial": "ca8fcf7", "foreground_before": "com.v2ray.ang.fdroid", "foreground_after": "com.v2ray.ang.fdroid", "ok": true, "result": "ok", "error": null}
```
(Полностью — 28 строк, включая `ui_dump`/`screenshot`/`input_text`/`focus_app`/`app_status`; ни одна строка не содержит
URL/токенов.)

### 3.5. Приложение, служба, пул, порт-инварианты

- **Запуск службы через обвязку:** `tap(desc="Запустить службу")` → `ok:true`, `tap:[972,2266]`,
  узел `{"i":44,"desc":"Запустить службу","bounds":[947,2241,997,2291]}`; системный диалог VPN не появился
  (разрешение уже было), foreground остался наш.
- **`/status`:** `adb -s ca8fcf7 forward tcp:29998 tcp:29998` → `curl.exe -sS --noproxy '*' http://127.0.0.1:29998/status`
  → **HTTP 200**, JSON:
  `pool.total=158`, `pool.available=157`, `pool.inCooldown=1`, `pool.activeConnections=26`, `baselineLatencyMs=301`;
  `leader`: `🇫🇮 ♾️ Finland | WebSocket-3` (`latencyMs:411`, `failCount:0`, `isAvailable:true`);
  `standbys`: 8 узлов (Sweden TCP-2, Germany TCP-1/3/WebSocket-1, Latvia TCP-1/2, Germany WebSocket-2, Sweden TCP-1),
  `stash:[]`; `cold`: ~140 узлов; `probe`: `total:158, probed:129, alive:8, dead:121, unprobed:29`;
  `recruiter.worstStandbyRTT=1095`; `memory: javaHeapMb=26, nativeHeapMb=24`;
  `subUpdate: cycle:2, active:false, attempts:24`. То есть пул живой и **не сводится к одному лидеру**: лидер +
  8 standbys + ~140 cold, ротация работает (`activeConnections=26`).
- **VPN-режим:** `dumpsys activity services com.v2ray.ang.fdroid` →
  `ServiceRecord{396e6b7 … com.v2ray.ang.fdroid/com.v2ray.ang.service.CoreVpnService}`, `isForeground=true`
  `foregroundId=1`; `ip -o addr` → `tun0 inet 10.10.14.1/30` (+ `fe80::…` link). Режим работы не переключался
  (T10 его не требует).
- **SOCKS-инварианты** (после `adb forward tcp:10808 tcp:10808`, `tcp:10807`, `tcp:10809`; curl **без** `--noproxy`):
  - `curl --socks5-hostname 127.0.0.1:10808 … generate_204` → **HTTP=204**, time=0.476 с, exit 0;
  - `curl --socks5-hostname 127.0.0.1:10807 … generate_204` → **HTTP=204**, time=0.346 с, exit 0;
  - `curl --socks5-hostname 127.0.0.1:10809 …` → `curl: (97) Failed to receive SOCKS response, proxy closed connection`,
    HTTP=000 — **10809 отсутствует**; подтверждение по `/proc/net/tcp{,6}`: LISTEN (`0A`) на `0100007F:2A37`
    (10807), `…:2A38` (10808), `…:752E` (29998) есть, `2A39` (10809) — **нет**; `pidof com.v2ray.ang.fdroid` = 19463
    (та же PID-собственность сокетов во всех строках).
  - Примечание: без проброса портов на хост `curl` к `127.0.0.1:10808/10807` не подключится (на хосте их не было
    изначально; `adb forward --list` содержал только `tcp:29998`), поэтому пробросы 10807/10808/10809 были добавлены
    на время проверки и затем сняты (§6).
- **`FATAL EXCEPTION`:** `adb -s ca8fcf7 logcat -d -s AndroidRuntime` → строк с `FATAL EXCEPTION` **0**;
  хвост — обычные `RuntimeInit`/`com.android.commands.input.Input` (наши `input`-вызовы через обвязку), падений нет.
- **Приложение живо после всех действий:** `pidof com.v2ray.ang.fdroid` = 19463; финальный `app_status`:
  `foreground=com.v2ray.ang.fdroid`, `MainActivity`, `is_target:true`, `safe_to_tap:true`.

### 3.6. Статика и грепы

- **Python-тесты:** `Ran 83 tests in 8.679s` — `OK` (§1.6).
- **Clean-core грепы** по `scripts/ui/**` (28 файлов, `__pycache__` исключён):
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** (с учётом регистра) и **0** (без учёта регистра); `\.protect\(` → **0**; `print(` → **0**.
- **Android-код не менялся:** `git diff 8fa93aae..HEAD -- V2rayNG` → пусто (0 строк).
- **Android-статика 115 наборов / 667 тестов / 0/0/1 и линт 0 errors / 289 warnings:** повторно **не гонялись**
  (код приложения не менялся) — вердикт `НЕ ПРОВЕРЕНО` в этом прогоне, опора на отчёты 62/63 (базовая линия).

---

## §4. Дефекты

**Один дефект-ограничение (D-1), не блокирующий приёмку.**

**D-1. Ввод невозможен, пока открыт `PopupWindow` самого v2rayNG (ColorOS отдаёт заголовок окна без пакета).**
- `scripts/ui/app_ui.py:141` `parse_window`: `mCurrentFocus=Window{\S+ u\d+ ([^\s\}]+)\}` → для попапа строка
  `Window{8824dcb u0 Всплывающее окно}` даёт `focus_pkg=None`.
- `scripts/ui/app_ui.py:389-393` `guard`: `focus_pkg != TARGET` → отказ `focus_mismatch: mCurrentFocus=None != com.v2ray.ang.fdroid`.
- Следствие: после `tap(desc="Дополнительные параметры")` (меню переполнения) `safe_to_tap:false`, и `tap`/`key back`/
  `swipe` отказывают, хотя `foreground` (topResumedActivity/mResumedActivity) — наш пакет.
- Оценка: **fail-closed, безопасно** (ввода в чужое окно нет; это ровно то поведение, которого требует владелец).
  Неудобство: закрыть своё всплывающее меню обвязкой нельзя; `focus_app()` (`am start` той же Activity) попап не
  закрывает (проверено: `waited_ms:5474`, фокус остался `Всплывающее окно`). Рабочий обход в этом прогоне:
  `am force-stop com.v2ray.ang.fdroid` (наш пакет, не UI-ввод) + `v2rayng_ui__focus_app()`.
- Рекомендация на будущее (вне T10): принимать `focus_pkg=None` как допустимый, если `focused_app_pkg == TARGET`
  **и** foreground == TARGET **и** заголовок окна входит в белый список системных всплывающих окон (`Всплывающее окно`,
  `PopupWindow…`) — либо добавить инструмент `dismiss_popup`/`tap_outside` через тот же guard. Пока код не правился
  (этап 3 — только приёмка).

Других дефектов не найдено: отказы при чужом пакете корректны, тапы в нашем приложении работают, журнал ведётся,
инварианты живы.

---

## §5. Что НЕ ПРОВЕРЕНО и почему

1. **Keyguard / выключенный экран** — намеренно **не имитировалось** (правило владельца: экран не выключать,
   кейгард не имитировать — риск оставить телефон заблокированным). Отказ `screen_off`/`keyguard_shown` покрыт
   unit-тестами обвязки (83 OK; фикстуры `power_asleep.txt`, `power_dozing.txt`, `window_keyguard_dreaming.txt`).
2. **Android-статика 115/667 и линт 0/289** — не перегонялись (Android-код не менялся с `8fa93aae`); опора на
   отчёты 62/63.
3. **`focus_app(wake=true)` на спящем экране** — не проверялось (экран не выключался).
4. **Системный диалог подтверждения VPN** — не появлялся (разрешение уже выдано ранее), поэтому сценарий
   «чужой системный dialog → guard отказ» на устройстве не наблюдался; логика та же, что проверена в Settings.
5. **Переключение «Режим работы» VPN ↔ Proxy only** — не выполнялось (T10 этап 3 этого не требует; задача
   «оставь как есть»); остаётся для возобновления T7 этапа 3.
6. **Release `com.v2ray.ang`** — не устанавливался и не трогался.

---

## §6. Состояние устройства и уборка

- **Приложение:** `com.v2ray.ang.fdroid` установлено (2.3.10, APK `8fa93aae`), живо (`pid 19463`), foreground —
  `com.v2ray.ang.ui.main.MainActivity`, `is_target:true`.
- **Служба/VPN:** `CoreVpnService isForeground=true`, `tun0 10.10.14.1/30` — **VPN-режим**, профиль пула
  (пул жив: на момент проверки `pool.total=158`, `available=157`, лидер Finland WebSocket-3, `activeConnections=26`).
- **Уборка:** `adb -s ca8fcf7 forward --remove-all` → `forward --list` пуст; `reverse --remove-all` →
  `reverse --list` пуст. После уборки служба/VPN живы (перепроверено: `tun0` на месте, `CoreVpnService` в списке
  сервисов, pid 19463).
- **Временные файлы:** `tmp-agents/worklog-69.md` удалён; оставлены `tmp-agents/trace-69.md`,
  `tmp-agents/ui-harness.log`, `tmp-agents/shots/ui-20261228T234443Z.png`. Сторонние пакеты не трогались
  (в Settings ничего не нажималось, release не трогался).
- **Git:** `git status --short` — только `docs/reports/69-t10-safe-ui-harness-acceptance.md` и
  `docs/state/t10.md` (изменения этапа 3). Коммитов и пушей нет.

---

## §7. Состояние для следующего агента

- **T10 можно закрывать: ДА.** Вердикт этапа 3 — **`PASS`** с оговорками: D-1 (ограничение fail-closed при открытом
  PopupWindow собственного приложения) и `НЕ ПРОВЕРЕНО` по keyguard/спящему экрану (unit-тесты покрывают).
  Требование владельца «тапы только внутри v2rayNG» выполнено и доказано на устройстве; обвязка/MCP пригодны для
  дальнейших приёмок.
- **Правило для всех последующих агентов:** все тапы/свайпы/ввод — только через `v2rayng_ui__*` (или CLI
  `scripts/ui/app_ui.py`), перед действием — `app_status`/`focus_app`; при `ok:false` — остановиться и записать
  причину, а не обходить сырым adb. Сырой `adb shell input …` и `am start` сторонних пакетов — запрещены;
  исключение — `am start -a android.settings.SETTINGS` для негативного теста без нажатий.
- **Практические заметки по устройству:** (1) `uiautomator dump` в этом прогоне работал стабильно; (2) при открытом
  всплывающем меню приложения — см. D-1: либо не открывать его, либо закрывать через
  `am force-stop com.v2ray.ang.fdroid` + `focus_app()`; (3) главный экран сейчас: вкладки `Default (0)`,
  `import sub (0)`, `⚡ Smart Pool (0)`, `import sub (0)`; меню навигации → `Настройки` (текст), `Группы`,
  `Предложения`, `О приложении`; экран настроек открывается `tap(text="Настройки")`; (4) служба стартует тапом по
  `desc="Запустить службу"` (сейчас уже запущена, VPN-режим, пул живой); (5) для `/status` нужен проброс
  `adb forward tcp:29998 tcp:29998`, для SOCKS-проверок — пробросы 10808/10807 (именно `curl --socks5-hostname`
  **без** `--noproxy`, а локальный HTTP — **с** `--noproxy '*'`); (6) после проверок экспорт пробросов снимать.
- **Следующие шаги конвейера (эта же обвязка):**
  1. Возобновление **T7 этапа 3** (отчёт 63) — приёмка переключения «Режим работы» VPN ↔ Proxy only: открыть
     `Настройки` → найти пункт «Режим работы» (нужен свайп/поиск ниже по экрану — `v2rayng_ui__swipe`), переключить
     и вернуть VPN; проверить поведение портов (в Proxy only VPN-интерфейса нет, SOCKS остаются), вернуть VPN-режим.
  2. **T9** (отчёт 64) — по его чек-листу, той же обвязкой.
- **Открытые вопросы:** решение по D-1 (принимать `focus_pkg=None` при нашем `focused_app_pkg`/foreground или
  добавить tool «закрыть попап») — за владельцем/следующим этапом разработки; на приёмку T10 не влияет.


