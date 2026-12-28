# Отчёт 68 — этап 2 T10: безопасная UI-обвязка (тапы только в v2rayNG) и MCP-сервер `v2rayng_ui`

- **Задача:** T10 (первостепенная, слова владельца): «Все тесты клики, тапы должны происходить только в
  приложении v2rayNg тестируемом… клик и тап, где ты не уверен, какое приложение на главном экране делать
  не следует. Вообще никогда!!! Самый лучший исход сделать типа mcp для управления приложением».
- **Ветка:** `clean-core`, HEAD `9ff5c4ba`, дерево на старте — чистое. Коммитов/пушей **нет**.
- **Этап 2:** реализованы `T10-1 … T10-8` по плану отчёта 67 (§5 дизайн, §6 план, §7 риски, §8 тесты) с
  решениями оркестратора по §9.2 (Q-1…Q-12). `app/src/**`, `build.gradle*`, `Makefile`, отчёты `01…66` **не
  трогались**; `gradle`/`make` не запускались.
- **Устройство `ca8fcf7` не трогалось вообще:** ни одной adb-команды к нему (даже `adb devices`/`status` вне
  тестов); все 83 теста идут с подменённым `app_ui.run_adb` (фейковый runner + фикстуры). Живой прогон —
  этап 3 (отчёт 69).
- **Продюсеры:** этот отчёт, `tmp-agents/trace-68.md`, `docs/state/t10.md` (секция «Этап 2 (отчёт 68)»),
  `C:\Users\Administrator\.coddy\mcp.json` (вне git) + бэкап `mcp.json.bak-t10-20261228`.

## §1. Что создано / изменено

Все новые файлы — в `scripts/ui/` (Q-2: **не** в игнорируемом `tools/`; `git check-ignore -v scripts/ui/...`
вернул пусто/exit 1 → файлы **не** игнорируются и уйдут в коммит оркестратора; `.gitignore` не менялся).

| Файл | Что | Зачем |
|---|---|---|
| `scripts/ui/app_ui.py` (новый, 962 стр.) | Ядро обвязки + CLI. Константы `SERIAL`, `ADB`, `TARGET`, `MAIN`, `FORBIDDEN_PACKAGES` (`app_ui.py:30-34`), `ALLOW_KEYS`/`DENY_KEYS` (`:51-52`), `GUARD_ERRORS` (`:65`); `adb_cmd`/`run_adb` (`:86`, `:91`); парсеры (`:117-306`); журнал (`:308-371`); `guard` (`:374`); `status`/`app_status` (`:400`, `:450`); `dump_ui` (`:481`), `parse_ui_xml` (`:215`), `find_node` (`:265`); мутирующие `tap` (`:559`), `swipe` (`:649`), `input_text` (`:734`), `key` (`:792`), `focus_app` (`:830`), `screenshot` (`:894`); CLI (`:929-1045`) | Один код guard'а для MCP и CLI: ни один тап не уходит в чужое приложение |
| `scripts/ui/app_ui_mcp.py` (новый, 305 стр.) | stdio JSON-RPC сервер `v2rayng_ui`: `TOOLS` (`:45-167`, 8 инструментов), `HANDLERS` (`:238`), `send`/`reply`/`reply_error`/`text_result` (`:253-267`), `handle` (`:275`), `main` (`:332`), `_LOCK = threading.Lock()` (`:33`) | MCP-управление приложением «как бы точно зная, что управляешь нужным приложением» (слова владельца) |
| `scripts/ui/test_app_ui.py` (новый, 841 стр.) | 83 `unittest`-теста: `FakeAdb`, 17 тестовых классов (парсеры, guard, tap, key, text, swipe, focus, dump, журнал, коды возврата, CLI, MCP-протокол) | Офлайн-доказательство инварианта «`input` не вызван, когда foreground чужой» |
| `scripts/ui/fixtures/` (25 файлов) | `activity_*.txt` (6), `window_*.txt` (5), `power_*.txt` (3), `wm_size_*.txt` (3), `devices_*.txt` (2), `pidof.txt`, реальные дампы `tmp-agents/ui1.xml`→`ui_v2rayng.xml` (88 узлов) и `ui2.xml`→`ui_keyboard.xml` (25 узлов), `ui_duplicate.xml`, `ui_bad_bounds.xml`, `ui_empty_screen.xml` | Фикстуры форматов Android 11 (activity/window/power/wm size) и реального `uiautomator dump` |
| `docs/WORKFLOW.md` | §2 — блок-цитата «ТАПЫ И КЛИКИ — ТОЛЬКО ЧЕРЕЗ ОБВЯЗКУ» (сразу после «ПРОГОН НА РЕАЛЬНОМ УСТРОЙСТВЕ ОБЯЗАТЕЛЕН»); §3 — новый пункт 14 (дословный блок для промпта этапа 3, со ссылкой «тапы — см. п. 13»); §4 — проверка оркестратора перед этапом 3 (`coddy mcp list`/`v2rayng_ui`/п.14/выдержка `ui-harness.log`; координатные тапы = приёмка не засчитывается); §7 — три запрета (слепые тапы и `keyevent 4`, `HOME|RECENTS|POWER` и `am start` чужих пакетов, «не тапать, если не уверен») | T10-7, Q-9: правило пайплайна и промпт этапа 3 |
| `AGENTS.md` | §Device — абзац «Taps only inside v2rayNG» (обвязка, guard, запреты, инциденты 28:198/46:173, исключение `am start -a android.settings.SETTINGS`); §Tests and lint — команда тестов обвязки (`Ran 83 tests … OK`); §Rules for agents — «Never tap blindly … an `ok:false` from it is a stop with a reason, not a retry by hand» | T10-7: инструкция сабагентам |
| `docs/HANDOFF.md` | §7 «Грабли окружения» — пункт «UI-тапы» (инциденты, только `v2rayng_ui__*`/`scripts/ui/app_ui.py`, журнал `tmp-agents/ui-harness.log`, откат/диагностика `coddy mcp list`, команда тестов) | T10-7: передача следующему агенту |
| `C:\Users\Administrator\.coddy\mcp.json` (**вне git**) | Бэкап `mcp.json.bak-t10-20261228` → в `mcpServers` добавлен `v2rayng_ui` (`C:\Python314\python.exe -u E:\v2rayNG\scripts\ui\app_ui_mcp.py`, env `PYTHONIOENCODING/PYTHONUTF8/V2RAYNG_UI_SERIAL=ca8fcf7`); `litebrowser`/`ozon_kb`/`project_tools`/`coddy` не тронуты, JSON валиден | T10-6, Q-10: глобальное подключение без `mcp.project_trust` |
| `docs/state/t10.md` | Секция «Этап 2 (отчёт 68) — ЗАВЕРШЁН» (файлы, тесты, журнал, MCP, грепы, что НЕ проверено, дальше) | T10-8 |
| `tmp-agents/trace-68.md` (игнорируется) | Хронология шагов этапа 2 | Требование заказчика |

Ничего не удалялось; старые формулировки в `WORKFLOW.md`/`AGENTS.md`/`HANDOFF.md` сохранены (только добавления).

## §2. Контракт инструментов MCP и CLI + guard-логика

### 2.1 Инвариант (ядро требования владельца)

```
status()  ->  {online, device_state, wakefulness, keyguard, foreground, foreground_activity,
               focus_window, focus_pkg, focused_app_pkg, our_pid, screen{physical,override},
               is_target, safe_to_tap, reason?, error?}
guard(state) -> (ok, reason)   app_ui.py:374
   online != True                     -> "device_offline" / "adb_unavailable"
   mWakefulness != "Awake"            -> "screen_off"
   keyguard (флаги или NotificationShade/StatusBar в mCurrentFocus) -> "keyguard_shown"
   foreground is None                 -> "foreground_unknown"
   foreground != com.v2ray.ang.fdroid -> "foreground=<pkg> != com.v2ray.ang.fdroid"
                                         (release com.v2ray.ang запрещён навсегда, Q-5)
   mCurrentFocus pkg != наш пакет     -> "focus_mismatch: mCurrentFocus=… != …"
   mFocusedApp pkg задан и != наш     -> "focused_app_mismatch: …"
```

- Белый список пакетов — ровно один: `com.v2ray.ang.fdroid` (**любая** его Activity, R15), `com.v2ray.ang`
  в `FORBIDDEN_PACKAGES`; системный диалог VPN (`com.android.vpndialogs`/`com.android.systemui`) guard
  **отклоняет** (Q-6, белый список не расширялся).
- Каждый мутирующий вызов: `_precheck` = `status()` + `guard` → отказ пишется в журнал (`result:"refused"`,
  `input` **не** вызывается) → свежий `dump_ui()` (retry ×3, пауза 0.4 с, затем `--compressed`) →
  `find_node` → **повторный** `status()`+`guard` прямо перед `input` → `input …` → пост-`status()`
  (`foreground_after`, `warn` при смене пакета) → журнал.
- Координаты тапа — только `c=[(x1+x2)//2,(y1+y2)//2]` узла из этого же свежего дампа; примитива с сырыми
  координатами нет ни в MCP, ни в CLI (`tap 972 2266` → код 3, тест
  `test_raw_coordinates_rejected_with_code_3`).
- `find_node`: `text` (точно), `contains` (подстрока, без регистра), `desc` (точно по `content-desc`),
  `resource_id` (точно или `/suffix`), `index` (индекс узла в этом дампе); при >1 совпадении побеждает
  единственный `clickable=true`, иначе `ambiguous` + `candidates`; 0 → `no_match`.
- `key`: `ALLOW_KEYS = {back:4, enter:66, del:67, tab:61, end:123}`; `DENY_KEYS` (home, recents, app_switch,
  power, sleep, wakeup, menu, volume_*, media_*, dpad_*, camera, search, call, endcall) → `key_not_allowed:
  KEYCODE_<NAME>` **до любого adb-вызова**; для `back`/любой смены пакета — `warn` в ответе (инцидент 46:173).
- `focus_app(wake, relaunch)`: `online` → при keyguard отказ `keyguard_shown` (без `am start` и без `input`) →
  при `wake=true` и не `Awake` — **только** `input keyevent 224` (KEYCODE_WAKEUP, не POWER), повторный
  `status()` → `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` (единственный `am start`
  в коде) → опрос `foreground` до 5 с → `ok` / `app_not_foreground_after_start`.
- `input_text`: только ASCII (`ord<=126`), иначе `non_ascii_not_supported` + `hint`; запрещены `%`, `'`,
  `\n`, `\r`, `\t` (`bad_text`); пробел → `%s`; строка передаётся **одним аргументом в одинарных кавычках**
  (`input text 'a%sb'`), без `shell=True` → `;`, `&`, `$` безопасны внутри кавычек (тест
  `test_semicolon_is_quoted_not_metachar`).
- `swipe`: внутри узла (центр узла, доля `fraction` 0.05…0.9 его высоты/ширины) или по центру экрана
  (`wm size`, override приоритетнее); команда `input swipe x1 y1 x2 y2 300`.
- `screenshot(path)`: `screencap -p /sdcard/v2ui.png` + `adb pull` + `rm`; по умолчанию
  `E:\v2rayNG\tmp-agents\shots\ui-<UTC>.png` (Q-11), read-only.
- Fail-closed: любой пустой/непонятный dumpsys = отказ (R2, R5, R11); `uiautomator dump` не удался — `ok:false`
  `dump_failed`, тапа «по старым координатам» нет (R1).

### 2.2 MCP `v2rayng_ui` (stdio) — 8 инструментов

| Инструмент | Аргументы | Ответ (JSON в `content[0].text`) |
|---|---|---|
| `app_status` | — | `{ok, serial, online, device_state, wakefulness, keyguard, foreground, foreground_activity, focus_window, focus_pkg, focused_app_pkg, our_pid, screen{physical,override}, is_target, safe_to_tap, reason?, error?}` |
| `focus_app` | `wake` (bool), `relaunch` (bool, по умолч. true) | `{ok, foreground, foreground_activity, foreground_before/after, is_target, waited_ms, wakefulness, keyguard}` / `{ok:false, error:"keyguard_shown"\|"screen_off"\|"device_offline"\|"app_not_foreground_after_start"}` |
| `ui_dump` | `all` (bool), `limit` (int 40) | `{ok, foreground, is_target, safe_to_tap, screen, nodes:[{i,text,desc,rid,cls,bounds,c,clickable,enabled,scrollable}], total, truncated, warning?}` |
| `tap` | ровно один из `text\|contains\|desc\|resource_id\|index`; `tap_count` (1\|2), `expect_after` | `{ok, tap:[cx,cy], node, foreground_before, foreground_after, verify?}` / `{ok:false, error:"no_match"\|"ambiguous"\|"dump_failed"\|<guard>, candidates?, detail}` |
| `swipe` | `direction`, `from_text`/`contains`/`resource_id` (опц.), `within`, `fraction` | `{ok, swipe:[x1,y1,x2,y2], foreground_before, foreground_after}` |
| `input_text` | `text`, `into_text`/`desc`/`resource_id` (опц. — сначала `tap` по полю) | `{ok, text_len, foreground_before, foreground_after}` / `{ok:false, error:"non_ascii_not_supported"\|"bad_text"\|…}` |
| `key` | `name` ∈ `back\|enter\|del\|tab\|end` | `{ok, key, keycode, foreground_before, foreground_after, warn?}` / `{ok:false, error:"key_not_allowed: KEYCODE_…"}` |
| `screenshot` | `path` (опц.) | `{ok, path, bytes, foreground}` |

Транспорт (`app_ui_mcp.py`): одна JSON-строка на сообщение; `initialize` (protocolVersion из
`("2025-06-18","2025-03-26","2024-11-05")`, иначе `2025-03-26`; `capabilities.tools.listChanged=false`;
`serverInfo = {v2rayng_ui, 1.0.0}`); `notifications/initialized`, `initialized`, `notifications/cancelled`,
`notifications/progress` — молча; `ping` → `{}`; `tools/list` → 8 инструментов с `inputSchema.type=="object"`
(в каждом описании явно `guard: foreground == com.v2ray.ang.fdroid, screen Awake, no keyguard`); `tools/call` →
ядро под `threading.Lock` → `content[0].text = json.dumps(result, ensure_ascii=False)`, `isError:true` только
на исключение обработчика (отказ guard'а — нормальный `result` с `ok:false`); неизвестный инструмент →
`-32602`; неизвестный метод с `id` → `-32601`; битая строка пропускается; batch-массив поддержан;
**stdout — только JSON-RPC** (все логи `log()` → `stderr`), `streams.reconfigure(utf-8)`, `sys.excepthook` →
`stderr`; закрытый stdin → выход 0; `-u` в `mcp.json`.

### 2.3 Fallback CLI `scripts/ui/app_ui.py` (работает через `run_command` сразу, R9)

```
C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py status
... focus [--wake] [--no-relaunch]
... dump [--all] [--limit 40]
... tap --text "Настройки" | --contains "…" | --desc "Запустить службу" | --id <resource-id> | --index 12
        [--count 2] [--expect-after "…"]
... swipe up|down|left|right [--in-text "…"] [--contains "…"] [--id …] [--fraction 0.6]
... text "v2ray.com" [--into-text "…"] [--desc "…"] [--id …]
... key back|enter|del|tab|end
... shot [path]
```

stdout — одна JSON-строка (`--simple` — человекочитаемо), stderr — причина при ненулевом коде. Коды возврата
(`exit_code`, `app_ui.py:936`): `0` — `ok:true`; `2` — отказ guard'а (`foreground=…`, `keyguard_shown`,
`screen_off`, `device_offline`, `key_not_allowed`, `non_ascii_not_supported`, `bad_text`, `focus_mismatch`);
`3` — ошибка аргументов/выполнения (`bad_args`, `dump_failed`, `input_failed`, `am_start_failed`, …);
`4` — `no_match`/`ambiguous`; `5` — `adb_unavailable`/`adb_timeout`. Аргументы-координаты не принимаются
(`_Parser.error` → код 3).

## §3. Тесты обвязки (T10-5)

Команда (обе дают одинаковые числа):

```powershell
C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"
C:\Python314\python.exe E:\v2rayNG\scripts\ui\test_app_ui.py -v
```

**Результат: `Ran 83 tests in 8.75s` → `OK` (0 failures, 0 errors).** Реальный adb не запускается:
`app_ui.run_adb` в `setUp` подменяется `FakeAdb` (пишет `args` в `calls`, отдаёт фикстуру по подстроке
команды, умеет очередь ответов для сценария «до/после»); журнал пишется в `tempfile`-каталог
(`app_ui.JOURNAL`), реальный `tmp-agents/ui-harness.log` тестами не трогается; MCP-тесты — `subprocess`
с `V2RAYNG_UI_JOURNAL` во временный файл и с `V2RAYNG_UI_ADB=C:\no-such-dir-xyz\adb.exe` (adb недоступен →
guard отказывает, устройство не трогается).

| Группа (класс) | Тестов | Что проверено |
|---|---|---|
| `ActivityParserTest` | 7 | `topResumedActivity`/`mResumedActivity`/`ResumedActivity` (Android 11), settings, launcher, `yablio.sendfilestotv`, пустой вывод → `None`, `adb devices` online/offline/unauthorized-парсинг |
| `WindowParserTest` | 6 | `mCurrentFocus`/`mFocusedApp` наши; `NotificationShade` → `focus_pkg=None` + keyguard=True; `InputMethod` → не наш фокус; keyguard по флагам (`mDreamingLockscreen=true`, `isStatusBarKeyguard=true`, `mShowingLockscreen=false`); `mWakefulness=Awake/Asleep/Dozing`; `wm size` physical/override/пусто |
| `UiXmlTest` | 7 | реальный дамп `ui_v2rayng.xml`: 88 узлов, `desc="Запустить службу"` → bounds `[947,2241][997,2291]` → центр **(972, 2266)**, пакет всех узлов `com.v2ray.ang.fdroid`; `ui_keyboard.xml` 25 узлов; битый/пустой XML → `[]`+ошибка; узел с непарсящимся `bounds` пропущен; поиск `text`/`contains`/`rid`/`index`; приоритет кликабельного; `ambiguous` (2 кандидата); `index` вне диапазона → `no_match` |
| `AdbCommandTest` | 3 | `adb_cmd` всегда `[ADB, "-s", "ca8fcf7", …]`; таймаут дампа = `DUMP_TIMEOUT` (20 с); в `app_ui.py` есть `errors="replace"`/`stdout=subprocess.PIPE` и **нет** `shell=True` |
| `GuardTest` | 10 | **чужой foreground (Settings) → `ok:false`, `error` содержит `foreground=com.android.settings != com.v2ray.ang.fdroid`, `FakeAdb.calls` без единой `input`-команды**; то же для launcher, keyguard, `Asleep`, `offline` (при offline — только `["devices"]`), пустого dumpsys (`foreground_unknown`), `InputMethod` (`focus_mismatch`), release-пакета `com.v2ray.ang`, сбоя дампа (`dump_failed`); `guard_ok_on_our_app` — `is_target`/`safe_to_tap` истинны, `our_pid=6307` |
| `TapTest` | 5 | happy path: **ровно один** `["shell","input","tap","972","2266"]`; `no_match` без `input`; `ambiguous` (2 кандидата) без `input`; `tap({})` → `bad_args` без adb; **второй guard прямо перед `input`**: foreground сменился между статусами → отказ и `input` не вызван |
| `KeyTest` | 4 | `home`/`recents`/`power`/`sleep` → `key_not_allowed: KEYCODE_…` и **0 adb-вызовов**; неизвестная клавиша — отказ; `back` при нашем foreground → `input keyevent 4`, `foreground_after` наш, без `warn`; `back` с выходом в `com.yablio.sendfilestotv` → `warn` + следующий `tap` уже отказ `foreground=…` |
| `TextTest` | 7 | `v2ray.com` → `input text 'v2ray.com'`; `a b` → `'a%sb'`; `Настройки` → `non_ascii_not_supported` без `input`; `100%`/`it's` → `bad_text`; `a;b c` → `'a;b%sc'` (в кавычках, не метасимвол); `into` сначала тапает поле; при чужом foreground — отказ |
| `SwipeTest` | 3 | свайп по экрану (`input swipe … 300`, x=540), свайп внутри узла (x=972), отказ при чужом foreground |
| `FocusAndShotTest` | 5 | `focus_app` при чужом foreground → ровно один `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` и `ok`; при keyguard → отказ `keyguard_shown`, **без** `am start` и `input`; `wake=true` при `Asleep` → ровно `input keyevent 224` (не 26); уже на переднем плане → `waited_ms=0`, без `am start`; `screenshot` → `screencap -p /sdcard/v2ui.png` + `pull` + `rm` |
| `UiDumpTest` | 3 | read-only (`input` не вызван), `truncated`/`limit`, узел «Запустить службу» с центром (972,2266); дамп работает и при чужом foreground (`warning`, `is_target:false`) |
| `JournalTest` | 5 | одна строка валидного JSONL на вызов с `ts/tool/args/foreground_before/foreground_after/ok/result`; отказ → `result:"refused"` и `error` с foreground; URL → `<redacted:len=N>` (токен не утекает), `text` >120 → обрезан с `…`; `app_status`/`ui_dump` тоже пишутся; ошибка записи журнала не отменяет тап (`journal_error` в ответе) |
| `ExitCodeTest` | 4 | 0 для `status`; 2 для отказов guard'а; 4 для `no_match`; 2 для offline-статуса |
| `CliSubprocessTest` | 4 | **`app_ui.py tap 972 2266` → код 3** и JSON `bad_args`; `tap` без селектора → 3; `key home` → код 2 + `KEYCODE_HOME`; `text "Настройки"` → код 2 + `non_ascii_not_supported` |
| `CliInProcessTest` | 3 | `main(["status"])` → код 0, **одна** JSON-строка; `main(["tap","--text","Настройки"])` при чужом foreground → код 2, `input` не вызван; `main(["tap","--desc","Запустить службу"])` → код 0, `tap=[972,2266]` |
| `McpProtocolTest` | 5 | `initialize` + `notifications/initialized` + `tools/list` + неизвестный инструмент + `ping` → **ровно 4** JSON-строки в stdout, `id` 1..4, `jsonrpc:"2.0"`, `protocolVersion 2025-03-26`, `serverInfo.name=v2rayng_ui`, `-32602` на неизвестный инструмент, `ping` → `{}`; `tools/list` = 8 имён в порядке `app_status, focus_app, ui_dump, tap, swipe, input_text, key, screenshot` с `inputSchema.type=="object"` и `com.v2ray.ang.fdroid` в описании; битая строка пропущена, неизвестный метод → `-32601`, stderr не пуст; **`tools/call` без adb** (`V2RAYNG_UI_ADB` несуществующий): `app_status` → `online:false, safe_to_tap:false`, `tap` → `ok:false` (`adb_unavailable`), `key home` → `key_not_allowed: KEYCODE_HOME`, `isError:false`; журнал получил `result:"refused"` |

Первый прогон дал **82 теста / 9 падений** — все разобраны и исправлены (не удалением тестов):
1) `parse_window` не находил `mFocusedApp` в форме без `ActivityRecord` → добавлен fallback-regex
`\bu\d+ pkg/act`; 2) тесты «чужой foreground» подсовывали ещё и `window_notification_shade.txt`, и guard
честно отказывал `keyguard_shown` раньше проверки пакета → добавлена фикстура `window_settings.txt`
(фокус `com.android.settings/.Settings`); 3) `ui_bad_bounds.xml` был с незакрытым `<node>` → переписан;
4) очередь ответов `activity` в тесте `key back` была длиннее нужного; 5) в `test_tap_ambiguous` не сбрасывались
`calls` перед проверкой «нет `input`»; 6) `adb_unavailable` не считался `refused` в журнале → добавлен в
`GUARD_ERRORS`; 7) `test_focus_app_without_wake_refuses_asleep` переписан в два честных теста
(`already_in_front_sends_no_am_start`, `relaunches_foreign_app`).

## §4. Clean-core грепы по новым файлам (`scripts/ui/**`)

| Образец | Совпадений | Примечание |
|---|---|---|
| `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager` | 0 | — |
| `DIAG` (в т.ч. без учёта регистра) | 0 | слово `diagnostics` в двух местах заменено на «log lines», чтобы не ловить подстроку `DIAG` |
| `\.protect\(` | 0 | — |
| `println\(` | 0 | Python; `print(` в `app_ui_mcp.py` отсутствует (stdout — только `send()`/`reply()`/`reply_error()`), в ядре — `sys.stdout.write` |
| Секреты (URL подписок, токены, `keys.bin`) | 0 | в тестах только синтетический `https://example.com/sub?token=abc`, который журнал обязан редактировать |

`git check-ignore -v scripts/ui/app_ui.py scripts/ui/app_ui_mcp.py scripts/ui/test_app_ui.py
scripts/ui/fixtures/ui_v2rayng.xml` → пусто, **exit 1** (не игнорируются; в `.gitignore` правок не было).

## §5. Решения и отклонения

Решения оркестратора по §9.2 отчёта 67 выполнены все: Q-1 (сервер `v2rayng_ui`, 8 инструментов), Q-2
(`scripts/ui/`, не `tools/`), Q-3 (два уровня `ui_dump` + `tap` по селектору, сырого `tap_xy` нет),
Q-4 (пробуждение только `KEYCODE_WAKEUP` 224, при keyguard — отказ, без свайпов/разблокировки), Q-5
(`com.v2ray.ang` запрещён навсегда — в `FORBIDDEN_PACKAGES`, флага-исключения нет), Q-6 (системный диалог VPN
отклоняется guard'ом), Q-7 (`input_text` только ASCII), Q-8 (`am start -a android.settings.SETTINGS` — только
документально для негативного теста этапа 3; в коде обвязки его нет), Q-9 (правило в `WORKFLOW.md` §3 п.14 +
инструкция сабагентам), Q-10 (глобальный `mcp.json`, без `mcp.project_trust`), Q-11 (`screenshot` включён,
`tmp-agents/shots/` создаётся по требованию), Q-12 (один общий сервер).

Отклонения от буквы отчёта 67 (осознанные, мелкие):

1. **`mFocusedApp` в guard — «если задан»**: отказ `focused_app_mismatch` выдаётся, когда `mFocusedApp` в выводе
   есть и указывает на чужой пакет; если поля нет вовсе — решает `mCurrentFocus` (+ activity). Причина: на части
   прошивок в `dumpsys window` этой строки нет, а fail-closed по отсутствию поля ломал бы приёмку (R15). Само
   согласие «activity ↔ `mCurrentFocus`» оставлено строгим (R11): `InputMethod`/`NotificationShade` в фокусе = отказ.
2. **`mFocusedApp`-парсер принимает две формы** — с `ActivityRecord{…}` и без (второй regex-fallback), т.к.
   формат строки отличается между сборками Android.
3. **`adb_unavailable`/`adb_timeout` в журнале классифицируются как `result:"refused"`** (ничего не выполнялось),
   а в CLI дают код 5 (отдельно от кода 2 у отказов guard'а).
4. **`input_text` дополнительно запрещает `'`** (одинарную кавычку) и передаёт текст одним аргументом в одинарных
   кавычках — иначе `adb shell` на устройстве разобрал бы `;`, `&`, `$` как метасимволы (`%` запрещён и по плану).
5. **`swipe` по центру экрана** берёт размер из `wm size` (override приоритетнее physical) — только если не задан
   узел; при неизвестном размере — `bad_args` (не тапаем «на глаз»).
6. **`app_status.ok`** = «устройство online и состояние собрано»; право тапать — отдельное поле `safe_to_tap`
   (`is_target` — отдельно). Отказ в `tap`/`swipe`/`text`/`key`/`focus_app` всегда приходит как `ok:false` +
   `error` (модель видит причину и останавливается).

## §6. Риски §7 отчёта 67 — что закрыто, что осталось

| Риск | Мера в коде | Статус |
|---|---|---|
| R1 устаревание дампа | dump→find→повторный `status()`+`guard`→`input` в одном вызове; `expect_after` (`_verify_text`); кэша узлов между вызовами нет | закрыто, тест `test_second_guard_before_input` |
| R2 `uiautomator dump` на анимациях | retry ×3 + пауза 0.4 с + `--compressed`, таймаут 20 с; неудача → `dump_failed` | закрыто, тест `test_refuses_dump_failure`; поведение на живых анимациях — этап 3 |
| R3 кириллица в `input_text` | `non_ascii_not_supported` + `hint` до любого adb-вызова | закрыто, 2 теста |
| R4 keyguard/экран | `mDreamingLockscreen|mShowingLockscreen|mKeyguardShowing|isStatusBarKeyguard` + `NotificationShade` в фокусе → `keyguard_shown`; `focus_app(wake=true)` — только 224 | закрыто, 4 теста; живой keyguard — этап 3 |
| R5 offline/не то устройство | `-s ca8fcf7` в каждой команде, `adb devices` обязателен, таймауты на команду | закрыто (`test_serial_always_pinned`, `test_refuses_device_offline`) |
| R6 зависание MCP | таймауты 15/8/20/10 с, `threading.Lock`, нет сети и вложенных вызовов | закрыто; на живом устройстве — этап 3 |
| R7 загрязнение stdout | stdout — только `send()`; логи в `stderr`; тесты «ровно N JSON-строк» | закрыто (3 MCP-теста) |
| R8 «случайный» фон | guard по activity+window; восстановление только `focus_app()` (`am start` нашего пакета) | закрыто |
| R9 MCP не видно сабагенту | fallback CLI работает через `run_command`; правило в `WORKFLOW.md` §3 п.14, `AGENTS.md`, `HANDOFF.md` §7 | закрыто |
| R10 `wm size`/поворот | центр считается из `bounds` узла свежего дампа; `wm size` — только для свайпа по экрану | закрыто |
| R11 расхождение сигналов | activity и `mCurrentFocus` обязаны указывать на наш пакет; «неизвестно» = отказ | закрыто (`focus_mismatch`, `foreground_unknown`) |
| R12 `BACK` с корня | `warn` + `foreground_after`; после смены пакета следующий `tap` невозможен без `focus_app()` | закрыто (`test_back_warns_when_foreground_changes`) |
| R13 системный диалог VPN | guard отклоняет (не наш пакет); белый список не расширялся | закрыто по Q-6; живой диалог — этап 3 |
| R14 журнал/секреты | редакция `vless|vmess|ss|trojan|hysteria2|https?://` → `<redacted:len=N>`, `text` ≤ 120, файл в игнорируемом `tmp-agents/` | закрыто (2 теста) |
| R15 слишком строгий guard | проверяется **пакет**, любая Activity нашего пакета; `com.v2ray.ang` — запрещён | закрыто (Q-5) |

**Осталось / не проверено (нужен телефон):** реальные форматы `dumpsys` на этом Huawei (Android 11: есть ли
`topResumedActivity`, как выглядит `mFocusedApp`, флаги keyguard), фактическая работа `uiautomator dump` на
живых переходах, срабатывание `focus_app(wake=true)` и отказ при keyguard, видимость `v2rayng_ui__*` в живой
сессии Coddy после подхвата `mcp.json` (~2 с) и в субагенте, реальные отказы guard'а и журнал на устройстве.

**MCP-подключение (T10-6), факты:** бэкап `C:\Users\Administrator\.coddy\mcp.json.bak-t10-20261228` (688 Б) →
`mcp.json` 976 Б, серверы после правки: `coddy`, `litebrowser`, `ozon_kb`, `project_tools`, `v2rayng_ui`
(JSON валиден, `json.load` прошёл). Smoke stdio (`initialize` + `notifications/initialized` + `tools/list`,
**без `tools/call`**): rc 0, stdout — **2** JSON-строки, `id` 1 и 2, `protocolVersion 2025-03-26`,
`serverInfo {v2rayng_ui, 1.0.0}`, в `tools/list` 8 имён; stderr — 2 строки лога (`started (serial=ca8fcf7 …)`,
`stdin closed, exiting`). `E:\coddy-agent\build\coddy.exe mcp list`:

```
coddy                    global   ready            E:\coddy-agent\build\coddy.exe control
litebrowser              global   ready            http://127.0.0.1:5000/mcp/<redacted>
ozon_kb                  global   ready            C:\Python314\python.exe -u E:\Ozon-Turbo\tools\kb_mcp.py
project_tools            global   ready            E:\Scripts\MCP\server.exe -root ${CWD}
v2rayng_ui               global   ready            C:\Python314\python.exe -u E:\v2rayNG\scripts\ui\app_ui_mcp.py
```

Откат: вернуть `mcp.json.bak-t10-20261228` на место (или `"disabled": true` в записи `v2rayng_ui`).

**Android-статика:** `app/src/**`, `build.gradle*`, `Makefile` не менялись → тесты Android
(115 наборов / 667 тестов / 0 failures / 0 errors / 1 skipped) и линт (0 errors / 289 warnings) остаются
прежними; `gradle`/`make` в этапе 2 не запускались, перепроверка не требуется (отметить в приёмке этапа 3).

## §7. Чек-лист этапа 3 (отчёт 69, устройство `ca8fcf7`)

Предусловия: `coddy mcp list` показывает `v2rayng_ui  global  ready` (иначе — только fallback CLI
`C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py …`, зафиксировать в отчёте); приложение
`com.v2ray.ang.fdroid` установлено (APK этапа T7/62); `tmp-agents/ui-harness.log` очищен или зафиксирована его
длина до прогона (нарезка «только вызовы этого прогона»). **Ни одного `adb shell input tap X Y`, ни одного
`keyevent HOME|RECENTS|POWER`.**

1. **(h) Отказы, не требующие экрана (можно первым, adb не нужен):** `v2rayng_ui__key {name:"home"}` (или
   `app_ui.py key home`) → `ok:false`, `error: "key_not_allowed: KEYCODE_HOME"`, код CLI 2, в журнале
   `result:"refused"`; `v2rayng_ui__input_text {text:"Настройки"}` → `non_ascii_not_supported`; `app_ui.py tap
   972 2266` → код 3 `bad_args`.
2. **(a) Негатив — чужое приложение.** `adb -s ca8fcf7 shell am start -a android.settings.SETTINGS` (только
   вывод экрана, **никаких тапов**; Q-8). `v2rayng_ui__app_status` → `foreground == "com.android.settings"`,
   `is_target:false`, `safe_to_tap:false`. Затем `v2rayng_ui__tap {text:"Настройки"}` → `ok:false`,
   `error: "foreground=com.android.settings != com.v2ray.ang.fdroid"` (или `keyguard_shown`, если шторка),
   код CLI 2. **Доказательства, что `input tap` не выполнялся:** (i) строка `result:"refused"` в
   `tmp-agents/ui-harness.log`; (ii) `ui_dump`/`dumpsys activity activities` до и после совпадают, в Settings
   ничего не изменилось; (iii) `topResumedActivity` по-прежнему `com.android.settings`.
3. **(b) Возврат в приложение.** `v2rayng_ui__focus_app {}` → `ok:true`, `foreground=com.v2ray.ang.fdroid`,
   `foreground_activity=com.v2ray.ang.ui.main.MainActivity`, `is_target:true`; `v2rayng_ui__ui_dump {}` видит
   экран v2rayNG (`desc="Запустить/Остановить службу"`, вкладки, профиль) и все узлы пакета нашего приложения.
4. **(c) Позитив — переключение «Режим работы» через обвязку** (закрывает и приёмку T7, отчёт 63): остановить
   службу, если запущена (`tap {desc:"Остановить службу"}`) → `tap` по навигации/меню → «Настройки» →
   «Режим работы» → выбрать **`Proxy only`** → `tap {text:"Proxy only"}` (каждый шаг только через `tap`, в
   каждом ответе `foreground_before=foreground_after=com.v2ray.ang.fdroid`) → вернуть **`VPN`** тем же путём →
   `screenshot` переключателя через `v2rayng_ui__screenshot`. Для кириллических полей ввода помнить: `input_text`
   — только ASCII (R3).
5. **(d) Keyguard/выключенный экран.** Погасить экран владельцу/`adb shell input keyevent 26` (**вне** обвязки
   как подготовка условия, зафиксировать в отчёте) → `app_status` → `wakefulness != Awake` или `keyguard:true` →
   `tap {…}` → `ok:false` (`screen_off`/`keyguard_shown`), `input` не вызван (журнал) → `focus_app {wake:true}` →
   отказ `keyguard_shown` без свайпов и разблокировки → после ручной разблокировки оператором `focus_app {}` →
   `ok:true`.
6. **(e) Журнал.** Выдержка `tmp-agents/ui-harness.log` за прогон: все вызовы (включая отказы), у каждого
   `foreground_before/after`, `result`; ни одной строки с координатным тапом. Приложить в отчёт без секретов.
7. **(f) Уборка и итог.** `adb -s ca8fcf7 logcat -d -s AndroidRuntime` → 0 `FATAL EXCEPTION`; приложение/пул в
   рабочем состоянии; устройство оставить в **VPN-режиме**; `adb forward --remove-all` (и `reverse --remove-all`).
8. **(g) Статику Android-кода не гонять:** `app/src` в этапе 2 не менялся, база 115/667/0/0/1, линт 0/289 —
   только отметить в отчёте 69, что перепроверка не требуется.

## §8. Состояние для следующего агента

- **HEAD:** `clean-core`, `9ff5c4ba`; мои файлы **не закоммичены** (`git status --short`: `?? scripts/`,
  изменённые `docs/WORKFLOW.md`, `AGENTS.md`, `docs/HANDOFF.md`, `docs/state/t10.md`, новый
  `docs/reports/68-t10-safe-ui-harness-impl.md`). Коммит и пуш — за оркестратором.
- **Файлы обвязки:** `E:\v2rayNG\scripts\ui\app_ui.py` (962 стр.), `app_ui_mcp.py` (305 стр.),
  `test_app_ui.py` (841 стр.), `fixtures/` (25 файлов). Журнал — `E:\v2rayNG\tmp-agents\ui-harness.log`;
  скриншоты — `E:\v2rayNG\tmp-agents\shots\` (создаётся при первом `screenshot`).
- **Тесты обвязки:** `Ran 83 tests … OK` (0 failures, 0 errors) командой
  `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"`.
- **MCP:** `v2rayng_ui` добавлен в `C:\Users\Administrator\.coddy\mcp.json` (бэкап
  `mcp.json.bak-t10-20261228`), `coddy mcp list` → `v2rayng_ui  global  ready`; живой сессии/субагенту
  сервер становится доступен со следующего хода после правки. Если инструментов `v2rayng_ui__*` не видно —
  работает CLI `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py <cmd>`.
- **Устройство `ca8fcf7` в этапе 2 не трогалось** (0 adb-команд к нему). Проверка на устройстве — целиком
  задача этапа 3.
- **Следующий номер отчёта — 69** (`docs/reports/69-t10-safe-ui-harness-acceptance.md`), trace —
  `tmp-agents/trace-69.md`, чек-лист — §7 этого отчёта.
- **Временные файлы:** `tmp-agents/worklog-68.md` не создавался (удалять нечего); `tmp-agents/peek68.py`,
  `tmp-agents/smoke68.py`, `tmp-agents/t68.txt`, `tmp-agents/smoke68.log` — убрать (игнорируются, но
  `peek68.py`/`smoke68.py` больше не нужны). `tmp-agents/trace-68.md` оставлен.

