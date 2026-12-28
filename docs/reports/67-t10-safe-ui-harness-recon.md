# Отчёт 67 — этап 1 T10: безопасная UI-обвязка (тапы только в v2rayNG) и MCP-сервер управления приложением

- **Задача:** T10 (первостепенная, слова владельца): «Все тесты клики, тапы должны происходить только в
  приложении v2rayNg тестируемом… клик и тап, где ты не уверен, какое приложение на главном экране делать
  не следует. Вообще никогда!!! Самый лучший исход сделать типа mcp для управления приложением».
- **Ветка:** `clean-core`, HEAD `8fa93aae`, дерево на старте — чистое (кроме игнорируемых `tmp-agents/`).
- **Этап 1:** код не правился, `gradle`/`make` не запускались, **устройство `ca8fcf7` не трогалось**
  (ни одной `adb`-команды к устройству на этом этапе; `adb devices` не запускался тоже).
- **Продюсеры:** `docs/reports/67-t10-safe-ui-harness-recon.md` (этот файл), `tmp-agents/trace-67.md`,
  новый `docs/state/t10.md`. Отчёт 63 (этап 3 T7) в репозитории отсутствует — `trace-63.md` (515 Б) есть,
  `docs/reports/63-*.md` нет, `docs/state/t7.md` §«Этап 3» — «НЕ НАЧАТ»; приёмка T7 остаётся хвостом и
  **закрывается чек-листом (c) этой задачи через обвязку** (§9.1).
- **Проверено на диске:** `docs/reports` — 62 файла (`01…62`), `docs/state` — `sp1, t1…t8` (файла `t10.md` не было),
  `tmp-agents/trace-24…63` + `trace-orchestrator.md`; `tmp-agents/ui1.xml` (29 201 Б), `ui2.xml` (8 693 Б),
  `ui3.xml` (27 216 Б), `t4.txt`, `t6.txt` — живы, формат — `uiautomator dump`, атрибут `package="com.v2ray.ang.fdroid"`.

## §1. Инциденты: «тапы уходили в другие приложения/чаты»

Прямое признание в документации найдено одно; ещё два случая — доказанные «слепые» координатные тапы,
которые при сдвиге layout/потере фокуса приводят ровно к тому эффекту, который описал владелец.
Следов «чат» (Telegram/WhatsApp и т.п.) в отчётах/трейсах **нет** — честно фиксирую: по файлам репозитория
факт «тап попал в переписку» не подтверждается, он виден только владельцу на экране телефона. Ниже —
цитаты (файл:строка) и техническая механика.

### 1.1 Инцидент A — `KEYCODE_BACK` вывел из приложения в чужой пакет

- `docs/reports/46-u1-minifix-acceptance.md:173-174`:
  > «`input keyevent KEYCODE_BACK` из приложения свернул его и вывел на другой пакет (`com.yablio.sendfilestotv`)
  > — вернулся через `am start`; на приложение это не влияет.»
- `docs/reports/28-t1-port-10807-acceptance.md:198-200`:
  > «`keyevent 4` дважды из «Настроек» выводит из приложения в предыдущее (в моём случае — в LiteBrowser),
  > из-за чего следующий слепой тап уходит в чужое окно. Для повторных прогонов: один `keyevent 4`, затем
  > `am start -n …MainActivity` и только потом тапать.»

**Механика.** `input keyevent 4` — глобальный BACK: приложение отвечает на BACK навигацией, а на корневом экране
Android **передаёт BACK предыдущему приложению в back-stack задачи** — на `com.yablio.sendfilestotv` (A, 46) или
LiteBrowser (28). Агент не проверял, на каком пакете фокус, и следующим шагом делал `input tap X Y` **по
абсолютным координатам экрана** — тап приходит в приложение, оказавшееся сверху (в 28 так и написано: «следующий
слепой тап уходит в чужое окно»). Никакой проверки `mCurrentFocus`/`topResumedActivity` перед тапом в пайплайне нет.

### 1.2 Инцидент B — `input tap` по «старым» координатам после сдвига layout (клавиатура/диалог)

- `docs/reports/25-sp1-acceptance.md:131-134`:
  > «Ввод `Rules JSON URL` / `Blacklist JSON URL` … `input text` вводит URL в поле, но после тапа `ОК`
  > значение **не сохранилось** (разбор: после ввода клавиатура сдвигает layout, **тап уходил по старым
  > координатам** — см. ниже)».
- `docs/reports/25-sp1-acceptance.md:194-197`:
  > «в диалоге ввода `SettingsEditItem` открытая клавиатура сдвигает layout — координаты `ОК` меняются;
  > **тап по старым координатам попадает в затемнение** (`onDismissRequest`) и значение молча не сохраняется.
  > Обход: `input keyevent 4` перед снятием свежего `uiautomator dump` и тап по актуальным bounds.»

**Механика.** Координаты брались из одного `uiautomator dump`, а тап отправлялся после появления клавиатуры
(окно ввода / IME меняет метрики root-узла: в `ui2.xml` корень — `[582,223][1072,1247]`, а в `ui1.xml` —
`[0,0][1080,2292]`, т.е. bounds того же экрана отличаются в разы). Абсолютный `input tap` попадает не в узел, а
в то, что оказалось в этой точке: затемнение диалога, соседний элемент, клавиатура. При закрытом диалоге
следующий тап снова уходит «куда попало» — в том числе в чужое окно, если приложение к тому моменту не на переднем
плане. Плюс `keyevent 4` (обход) на корневом экране = инцидент A.

### 1.3 Инвентарь «слепых» координатных тапов (по отчётам 25–62)

| Где (файл:строка) | Команда/координаты | Что было перед этим |
|---|---|---|
| `docs/reports/28-t1-port-10807-acceptance.md:40` | `input tap 972 2250` | FAB службы — координаты «зашиты» в отчёт |
| `docs/reports/44-u1-acceptance.md:17` | «тап … (uiautomator dump, координаты `972,2266`)» | «Запустить службу» |
| `docs/reports/46-u1-minifix-acceptance.md:17` | «тап «Запустить службу» (uiautomator, `972,2266`)» | — |
| `docs/reports/50-t5-node-liveness-acceptance.md:26` | «кнопка службы (uiautomator: `Запустить службу` = `972,2266`)» | — |
| `docs/reports/52-t6-subscription-update-acceptance.md:23,44,236-237` | тап `400,440` (профиль пула), `972,2240` (кнопка службы), `1022,173` (⋮), `730,1181` («Обновить подписку») | вкладка `import sub (288)` |
| `docs/reports/53-t6-minifix-cross-process.md:197-198` | `972,2240`, `730,1181` | те же |
| `docs/reports/54-t6-minifix-acceptance.md:23` | `874,289` (вкладка), `1022,173` (⋮), `730,1181` (меню) | — |
| `docs/reports/60-t8-http-log-acceptance.md:26` | bounds `[947,2241][997,2291]` → `input tap 972 2266` | запуск через `monkey -c LAUNCHER` |
| `tmp-agents/trace-55.md:7` | `⋮ 1022,173 → 730,1181` | — |
| `tmp-agents/trace-28.md:24` | «drawer → Настройки → «Режим» → диалог VPN/Прокси → «Прокси»» (без координат, но без проверки фокуса) | — |

Итого: **не менее 10 задокументированных мест** с координатными тапами «из головы» (список координат:
`1022,173`, `730,1181`, `972,2240`, `972,2250`, `972,2266`, `874,289`, `400,440`), плюс промпты/письма, где эти
же координаты пересказываются. Во всех случаях **перед тапом не проверялось**, какой пакет на переднем плане, и
**не пересобирался** дамп узла непосредственно перед тапом (исключение — 60: пересняли дамп и взяли bounds, но
пакет по-прежнему не проверяли).

## §2. Инвентарь всех приёмов работы с UI (отчёты 25–62, трейсы 24–63)

| Приём | Где встречается (примеры) | Комментарий |
|---|---|---|
| `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` | 25:69, 28:37, 50:25, 52:22, 48:579; 46:174 (возврат после чужого пакета) | наш пакет — безопасно |
| `am start -a android.intent.action.VIEW -d …` (импорт подписки) | 25:117, trace-25:11 | интент в наше приложение |
| `am force-stop com.v2ray.ang.fdroid` | 28:30, 32:64, trace-28:7 | наш пакет |
| `monkey -c android.intent.category.LAUNCHER` | 60:24 | запуск по LAUNCHER (пакет не задан явно!) |
| `input tap X Y` | 28:40, 44:17, 46:17, 50:26, 52:23/44/236-237, 53:197-198, 54:23, 60:26 | см. §1.3 — 10 мест |
| `input swipe …` | 28:30 («5 прокруток «Настроек»»), 25:196 | без проверки узла/фокуса |
| `input text …` | 25:132; trace-25:12 (Gist URL) | только ASCII; кириллица не вводится (см. §4) |
| `input keyevent 4 / 66 / BACK` | 25:196, 28:198, 46:173 | BACK на корне = выход в чужое приложение (A) |
| `uiautomator dump` (`ui.xml`/`ui1.xml`/`ui2.xml`/`ui3.xml`, `c57_ui1/2.xml`) | 25:197, 44:17, 46:17, 50:26, 57:174, 60:26; `tmp-agents/ui1..3.xml` | дамп снимался, но не всегда непосредственно перед тапом |
| `dumpsys window` (`mCurrentFocus=…MainActivity`) | 50:25 | единственное место, где смотрели фокус — и то для констатации запуска |
| `dumpsys activity activities` / `mResumedActivity` | нет ни в одном отчёте/трейсе | **не использовалось никогда** |
| `dumpsys power` (`mWakefulness`) | нет | не использовалось |
| `pidof` / `ps` (`:daemon`, `:bg`) | 60:26; trace-60 | для процессов, не для guard'а |
| `screencap -p` / `/sdcard/*.png` | 57:174 (`c57*.png`); 60 §«скриншоты» | да, использовалось |
| `run-as com.v2ray.ang.fdroid` (MMKV) | 44:26 (trace-44:26), 32:18 | чтение предпочтений |
| `adb forward` / `reverse --remove-all` | 25..63 | уборка — привычка есть |
| «Настройки → Режим работы» (`title_mode`, VPN/Proxy only) | 28:24, 28:27 (переключение туда и обратно); 61:92, 61:280, 62:203, t7.md:93 | **1 полный цикл** (VPN → Proxy only → VPN) в 28; в 63 (T7) не выполнялся — этап 3 T7 не начат |

Кого трогали в UI: T1 (28), T2 (29), T3 (32), T4 (35/38/40 — в основном кнопка службы), T5 (50), T6 (52/54/55/57),
U1 (44/46), T8 (60), SP-1 (25). Тот же самый приём (кнопка службы `972,2266`) повторяется в 28, 44, 46, 50, 60 —
т.е. координата кочует из отчёта в отчёт, и любой сдвиг (клавиатура, поворот, обновление вёрстки, другое
приложение сверху) делает тап невалидным без всякого сигнала об ошибке.

## §3. Механика MCP в Coddy (по `coddy_docs_read features/mcp` и файлам)

**Где объявляются серверы (два файла, оба `mcpServers`, формат как у Cursor):**
1. глобальные — `~/.coddy/mcp.json` (`C:\Users\Administrator\.coddy\mcp.json`), один процесс сервера на весь
   процесс Coddy, проверки доверия **нет** («`~/.coddy/mcp.json` пишет сам оператор, и этот файл не проходит
   проверку доверия»);
2. локальные проекта — `<workspace>/.coddy/mcp.json`, накладываются поверх глобальных (одно имя перекрывает
   глобальное), **проходят проверку доверия**: `mcp.project_trust` в `config.yaml` (`ask` по умолчанию / `allow` /
   `deny`), одобрение — `coddy mcp trust <name>` или `POST /coddy/mcp/{name}/trust`, расписка в
   `~/.coddy/mcp-trust.json`. В репозитории `E:\v2rayNG` каталога `.coddy/` и файла `mcp.json` **нет** (проверено:
   в корне только `.git`, `.github`, `docs`, `tmp-agents`, `V2rayNG`, подмодули и файлы).
3. сессионные — передаёт ACP-клиент в `session/new` (нам не нужны).

**Формат записи** (пример из доков): `{"command": "...", "args": [...], "env": {...}, "disabled": false,
"disabledTools": [...]}` для stdio; `{"type":"http","url":"http://…","headers":{...}}` для streamable HTTP
(`type: sse` — устаревший). Значения разрешаются при запуске: `${CWD}`, `${NAME}`/`${env:NAME}` (из окружения
Coddy), `${NAME:-default}`, `$${` — литерал, `~` — домашняя папка.

**Имена инструментов:** `server__tool` (инструмент `kb_search` сервера `ozon_kb` → `ozon_kb__kb_search`);
имя сервера **не должно содержать `__`**. Описание получает префикс `[server]`. Инструменты MCP
**не** идут в системный промпт — они добавляются в массив `tools` каждого запроса LLM.

**Текущий `C:\Users\Administrator\.coddy\mcp.json`** (структура, значения `env` — только имена переменных, значения
не приводятся; секретов в этом файле нет):

| Сервер | Транспорт | Объявление |
|---|---|---|
| `litebrowser` | `http` | `url: http://127.0.0.1:5000/mcp/<32 hex>` (в отчёте `<redacted>`) |
| `ozon_kb` | stdio | `command: C:\Python314\python.exe`, `args: ["-u","E:\\Ozon-Turbo\\tools\\kb_mcp.py"]`, `env: {PYTHONIOENCODING, PYTHONLEGACYWINDOWSFSENCODING, PYTHONUTF8}` |
| `project_tools` | stdio | `command: E:\Scripts\MCP\server.exe`, `args: ["-root","${CWD}"]` |
| `coddy` | stdio | `command: E:\coddy-agent\build\coddy.exe`, `args: ["control"]` |

**Нужен ли перезапуск/`config_commit`:** нет. Документация прямо говорит: «`coddy serve`, консоль и `coddy acp`
следят за `~/.coddy/mcp.json` и приводят живые сессии в соответствие примерно через две секунды после изменения
файла, кто бы его ни изменил». Согласуются только серверы с изменившимся объявлением/переключателем:
добавленный запускается, остальные сохраняют процессы. Сессия **посреди хода** получает новый сервер, когда
начинается её следующий ход; у всех **уже запущенных** сессий инструменты обновляются на следующем ходе.
`config_commit`/`config_set` нужны только для `config.yaml` (например `mcp.project_trust`) — для `mcp.json` они
не требуются. Проверка: `coddy mcp list` (печатает серверы объединённого списка, область, доверие и команду).

**Субагенты:** «Каждая сессия и каждый субагент, которого она порождает, держат аренду подключения, общего для
процесса», и «Дочерний агент, которому разрешены инструменты MCP, не заимствует подключения родителя. Настроенные
серверы заново разрешаются для cwd дочернего агента **через эту проверку доверия**». Для глобального сервера из
`~/.coddy/mcp.json` проверки доверия нет → сабагент `general` (родительский набор инструментов) получит
`v2rayng_ui__*` и будет делить тот же процесс сервера. **Но** полагаться только на это нельзя (сервер может не
успеть ответить на `initialize` за 20 с, у сабагента свой набор в момент старта) → обязателен fallback CLI
(§5.3), работающий через `run_command` сразу.

**Модель разрешений:** «Может ли сервер запуститься, решает проверка доверия… О том, что работающий сервер может
делать, Coddy не спрашивает. Вызовы инструментов MCP выполняются без встроенных запросов разрешения» — т.е.
безопасность целиком на стороне нашего сервера (guard внутри каждого мутирующего инструмента — §5.1).

**Образец stdio-MCP на Python** — `E:\Ozon-Turbo\tools\kb_mcp.py` (читал, не менял). Что из него берём:
- в начале — принудительный UTF-8 для stdio: `for s in (sys.stdin, sys.stdout, sys.stderr): s.reconfigure(encoding="utf-8", errors="replace")`
  (Coddy запускает процесс с кодировкой Windows, в текстах есть `→`, кириллица);
- транспорт: **одна JSON-строка на сообщение**, `send(payload) = sys.stdout.write(json.dumps(..., ensure_ascii=False)+"\n"); sys.stdout.flush()`
  — в `stdout` **ничего, кроме JSON-RPC** (все логи/отладка — в `stderr` или в файл);
- `initialize` → `{"protocolVersion": <requested, если из ("2025-06-18","2025-03-26","2024-11-05")>, "capabilities":{"tools":{"listChanged":false}}, "serverInfo":{"name":…,"version":…}}`;
- `notifications/initialized`, `initialized`, `notifications/cancelled` → **молча игнорировать** (ответа нет);
- `ping` → `result: {}`;
- `tools/list` → `{"tools": [{"name","description","inputSchema":{"type":"object","properties":{…}}}, …]}`;
- `tools/call` → `{name, arguments}`; результат — `{"content":[{"type":"text","text": <строка, у нас JSON>}], "isError": bool}`;
  неизвестный инструмент → JSON-RPC `error` `-32602`, исключение обработчика → `content` с текстом ошибки и `isError: true`
  (не падать, не выходить из цикла);
- неизвестный метод с `id` → `error -32601`; `id` без метода (уведомления) — не отвечать;
- цикл: `for raw in sys.stdin: json.loads → handle(message)` (поддержать и batch-массив); битую строку игнорировать;
- stdin закрыт (Coddy закрывает stdin, чтобы остановить сервер) → выход с кодом 0 в пределах 2 с.

## §4. Инструменты adb для guard'а (описание; на этом этапе НЕ запускались)

`adb` = `E:\Android\Sdk\platform-tools\adb.exe` (не в PATH, см. `AGENTS.md:101`). Всегда `-s ca8fcf7`.
Проверено на устройстве ранее: Android 11 (RMX2063), экран `1080x2400`, root-узел дампа `[0,0][1080,2292]`;
`dumpsys window | grep mCurrentFocus` в отчёте 50:25 уже давал `mCurrentFocus=…MainActivity` — формат рабочий.

| Что нужно | Команда (adb shell …) | Что читаем | Замечания |
|---|---|---|---|
| устройство online | `adb devices` | строка `ca8fcf7\tdevice` | `offline`/`unauthorized`/отсутствие → отказ, никаких `input` |
| **приложение на переднем плане (главный сигнал)** | `dumpsys activity activities` | `topResumedActivity=ActivityRecord{<hash> u0 <pkg>/<activity> t<n>}` и/или `mResumedActivity: ActivityRecord{… u0 <pkg>/<activity> …}`; на Android 11 встречаются оба, в секции `ResumedActivity` есть `ResumedActivity: ActivityRecord{…}` | парсить регуляркой `(?:topResumedActivity|mResumedActivity|ResumedActivity)\D{0,40}?ActivityRecord\{\S+ u\d+ ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)`; брать **первое** совпадение; если `topResumedActivity` нет — `mResumedActivity`; пусто → «неизвестно» = отказ (fail-closed) |
| окно с фокусом (второй сигнал, для сверки) | `dumpsys window` (или `dumpsys window windows`) | `mCurrentFocus=Window{<hash> u0 <pkg>/<activity>}`; при шторке/клавиатуре — `Window{… u0 NotificationShade}` / `InputMethod`; `mFocusedApp=AppWindowToken{… ActivityRecord{… u0 <pkg>/<activity> …}}` | требование: `foreground(pkg)` из activity **и** `mCurrentFocus` из window согласны; расхождение (одно из двух — чужой пакет/NotificationShade/InputMethod) → отказ |
| keyguard | `dumpsys window` (секции policy) | `mDreamingLockscreen=true|false`, `mShowingLockscreen=true|false`, `mKeyguardShowing`, `isStatusBarKeyguard=true` | если `mDreamingLockscreen=true` или `mShowingLockscreen=true`, или `mCurrentFocus` = `NotificationShade`/`StatusBar` → «keyguard/шторка» → отказ |
| экран включён | `dumpsys power` | `mWakefulness=Awake` (иначе `Asleep`/`Dozing`) | не `Awake` → отказ; будить — только явным `focus_app(wake=true)` (`input keyevent KEYCODE_WAKEUP` 224), не POWER |
| жив ли процесс | `pidof com.v2ray.ang.fdroid` | pid UI-процесса (в 60: `6307`), рядом `:bg`/`:daemon` | пусто → приложения нет → отказ, `focus_app()` |
| размер экрана | `wm size` | `Physical size: 1080x2400`, при override ещё `Override size: WxH` | для справки/валидации bounds; **координаты тапа берём только из bounds узла**, не из `wm size` |
| дерево UI | `uiautomator dump /sdcard/window_dump.xml` затем `exec-out cat /sdcard/window_dump.xml` | XML `hierarchy` → `node` c `text`, `content-desc`, `resource-id`, `class`, `clickable`, `enabled`, `bounds="[x1,y1][x2,y2]"`, `package` | таймаут ~10–20 с; падает при анимации (`ERROR: could not get idle state`), при выключенном экране/keyguard, при отсутствии окна; **retry 3 раза** с паузой 0.4 с, затем `uiautomator dump --compressed`; при неудаче — `ok:false`, **никогда не «тап по старым координатам»**; после использования файл удалять (`rm /sdcard/window_dump.xml`) |
| тап | `input tap <cx> <cy>` | — | **только** после guard'а (§5.1) и только по центру узла из **свежего** дампа |
| свайп | `input swipe x1 y1 x2 y2 [ms]` | — | только внутри bounds узла или по центру экрана нашего пакета, после guard'а |
| текст | `input text <ascii>` | — | **только ASCII**: пробел → `%s`; кириллица/эмодзи/`→` не вводятся (символы теряются) → отказ с подсказкой; `%` в тексте у `input text` спецсимвол — экранировать нельзя, запрещать такие строки |
| клавиши | `input keyevent <K>` | — | белый список: `BACK`(4), `ENTER`(66), `DEL`(67), `TAB`(61), `MOVE_END`(123) (для полей); **запрещены всегда**: `HOME`(3), `RECENTS`(187)/`APP_SWITCH`, `POWER`(26), `SLEEP`(223), `VOLUME_*`, `MEDIA_*`, `DPAD_*` в чужих окнах |
| скриншот | `screencap -p /sdcard/x.png` + `adb pull` | PNG в `tmp-agents/shots/` | в PowerShell `adb exec-out screencap -p > file` портит бинарь (перекодировка) → только `screencap` в файл + `pull`; затем `rm` на устройстве |

Почему fail-closed: любое из «устройство не online → нет `topResumedActivity` → `mCurrentFocus` не наш пакет →
нет `Awake` → шторка/keyguard → нет нашей активности в `pidof`» = **отказ** и запись в журнал. Никаких
«попробую тапнуть, вдруг приложение на месте».

## §5. Дизайн обвязки: MCP-сервер `v2rayng_ui` + fallback CLI + журнал

### 5.1 Общий инвариант (главное требование владельца)

1. **Белый список пакетов — ровно один: `com.v2ray.ang.fdroid`.** Release-пакет `com.v2ray.ang` **запрещён**
   (по умолчанию; включать нельзя, см. §9.2 Q-5). Никаких «системных» исключений, кроме оговорённого ниже
   диалога подтверждения VPN (открытый вопрос Q-6 — по умолчанию тоже **не** тапаем).
2. **Ни один мутирующий вызов не выполняется, если foreground ≠ `com.v2ray.ang.fdroid`.** Проверка — ВНУТРИ
   каждого мутирующего инструмента, непосредственно перед `input …`, а не «где-то в промпте». Отказ —
   `{"ok": false, "error": "foreground=<pkg> != com.v2ray.ang.fdroid"}` и в журнале `result: refused`;
   `input tap`/`input swipe`/`input text`/`input keyevent` при этом **не вызываются** (проверяется тестом §8).
3. **Fail-closed**: нет ответа от `adb`/`dumpsys` → нет `topResumedActivity` → нет `Awake` → шторка/keyguard →
   `mCurrentFocus` не наш пакет → отказ. Сомнение = отказ (слова владельца: «где ты не уверен, какое приложение
   на главном экране, делать не следует»).
4. **Свежесть:** `tap`/`swipe`/`input_text` в одном вызове: guard → `uiautomator dump` → поиск узла → guard ещё раз
   (перед самой командой `input`) → `input` → post-check foreground → журнал. Координаты — **только** центр `bounds`
   узла из этого свежего дампа; «зашитых» координат в коде нет ни одной (номера инструментов их не принимают,
   кроме `index` из того же дампа — см. 5.2).
5. **Никаких** `KEYCODE_HOME`/`RECENTS`/`POWER`, никаких `am start` чужих пакетов в мутирующих инструментах;
   единственный `am start` — наш `com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` в `focus_app()`.
6. **Процессная: `-s ca8fcf7`** в каждой команде; ни один инструмент не запускается «на первом попавшемся» устройстве.

### 5.2 MCP-сервер `v2rayng_ui` (stdio, Python, файл `E:\v2rayNG\tools\app_ui_mcp.py`)

- Запуск Coddy: `C:\Python314\python.exe -u E:\v2rayNG\tools\app_ui_mcp.py` (без аргументов; серийник/путь adb —
  из констант по умолчанию + переменные окружения `V2RAYNG_UI_SERIAL`, `V2RAYNG_UI_ADB`; та же логика, что у
  `ozon_kb`, §3). Имя сервера — `v2rayng_ui` (без `__`), инструменты у агента видны как `v2rayng_ui__tap` и т.д.
- Ядро (`app_ui.py`, §5.3) и MCP-обёртка (`app_ui_mcp.py`) — **один и тот же код guard'ов**: MCP-обработчики
  вызывают функции ядра, а не дублируют их.
- Все результаты инструментов — **компактный JSON строкой** в `content[0].text` (Coddy показывает JSON-объект
  полями в карточке вызова), `isError: true` только на исключение обработчика; «отказ guard'а» — нормальный
  `result` с `ok:false` (модель должна увидеть причину и остановиться, а не трактовать как сбой сервера).

**Инструменты (имя → аргументы → ответ):**

| Инструмент | Аргументы | Что делает (и что проверяет) | Ответ (JSON) |
|---|---|---|---|
| `app_status` | — | read-only: `adb devices`, `dumpsys power`, `dumpsys window` (keyguard + `mCurrentFocus`), `dumpsys activity activities`, `pidof`, `wm size` | `{ok, serial, online, wakefulness, keyguard, foreground, foreground_activity, focus_window, focus_pkg, our_pid, screen:{physical, override}, is_target, safe_to_tap, reason?}` |
| `focus_app` | `wake: false` (опц.), `relaunch: true` (опц.) | (1) проверяет online; (2) если `wake=true` и экран не `Awake` → `input keyevent 224` (WAKEUP, не POWER) и повторная проверка `mWakefulness`; (3) keyguard/шторка → **отказ** `keyguard_shown` (не свайпает, не разблокирует); (4) `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` (только наш пакет); (5) ждёт до 5 с, опрашивая foreground; (6) возвращает статус | `{ok, foreground, foreground_activity, is_target:true, waited_ms, wakefulness, keyguard}` / `{ok:false, error:"keyguard_shown"|"screen_off"|"device_offline"|"app_not_foreground_after_start"}` |
| `ui_dump` | `all: false` (опц. — вернуть и «пустые» узлы), `limit: 40` (опц.) | read-only: guard-статус (не блокирует дамп, но кладёт `foreground`,`is_target` в ответ), `uiautomator dump` + `cat`, парсинг в узлы, фильтр «полезных» (есть `text`/`content-desc`/`resource-id`/`clickable`) | `{ok, foreground, is_target, screen, nodes:[{i, text, desc, rid, cls, bounds:[x1,y1,x2,y2], c:[cx,cy], clickable, enabled, scrollable}], total, truncated}` |
| `tap` | **ровно один** селектор: `text`, `contains`, `desc`, `resource_id`, `index`; `tap_count: 1` (опц., ≤2); `expect_after` (опц. текст-маркер для проверки результата) | guard → свежий дамп → поиск: 0 совпадений → `ok:false,error:"no_match"` + `candidates:[]` (ближайшие по подстроке), >1 → `ok:false,error:"ambiguous"` + `candidates:[…]` (нужен более точный селектор / `index`), 1 → центр bounds → guard **повторно** → `input tap cx cy` (×`tap_count`) → post-guard → журнал | `{ok, tap:[cx,cy], node:{i,text,desc,rid,bounds}, foreground_before, foreground_after, verify?: {ok, matched:String}}` / `{ok:false, error, foreground, detail}` |
| `swipe` | `direction: up|down|left|right`; `from_text`/`contains`/`resource_id` (опц. — внутри узла) или `within:"screen"`; `fraction: 0.6` (опц., ≤0.9) | guard → свежий дамп → (если задан узел) старт = центр узла, длина = fraction×высота/ширина узла, иначе по центру экрана нашего пакета → guard → `input swipe x1 y1 x2 y2 300` → post-guard | `{ok, swipe:[x1,y1,x2,y2], foreground_before, foreground_after}` |
| `input_text` | `text` (обяз.), `into_text` / `desc` / `resource_id` (опц. — сначала `tap` по полю) | **ASCII-only**: любой символ с `ord>126` → `ok:false, error:"non_ascii_not_supported"` + `hint` (вводить латиницей/URL; для кириллицы — вручную или через MMKV; `input text` её теряет); запрещённые символы `%`, `\n`, `\t` → отказ; пробелы → `%s`; guard → (опц. tap по полю) → `input text '<esc>'` → post-guard | `{ok, text_len, foreground_before, foreground_after}` |
| `key` | `name: back|enter|del|tab|end` | белый список; `home|recents|power|sleep|volume_*|media_*|dpad_*` → `ok:false, error:"key_not_allowed: KEYCODE_HOME"` **без вызова `input`**; guard → `input keyevent <code>` → post-guard; для `back` ответ **обязательно** содержит `foreground_after` и `warn` при смене пакета (инцидент 46:173) | `{ok, key, foreground_before, foreground_after, warn?}` |
| `screenshot` | `path` (опц.; по умолчанию `E:\v2rayNG\tmp-agents\shots\ui-<UTC>.png`) | read-only: `screencap -p /sdcard/v2ui.png` + `adb pull` + `rm` на устройстве; отдаёт путь и размер | `{ok, path, bytes, foreground}` |

Не входят в сервер намеренно: `input tap X Y` (нет примитива с «сырыми» координатами), `keyevent HOME/RECENTS/POWER`,
`am start` любого пакета кроме нашего, `pm clear`/`install`/`force-stop`, любые команды с шеллом из аргументов
(никаких `sh -c` со строкой от модели).

### 5.3 Fallback CLI `E:\v2rayNG\tools\app_ui.py` (для `run_command`, работает сразу)

Те же guard'ы и те же функции ядра; MCP-сервер = тонкая обёртка над ними. Команды и поведение:

```
C:\Python314\python.exe E:\v2rayNG\tools\app_ui.py status
... app_ui.py focus [--wake]
... app_ui.py dump [--all] [--limit 40]
... app_ui.py tap --text "Настройки" | --contains "Режим" | --desc "Запустить службу" | --id <resource-id> | --index 12 [--count 2]
... app_ui.py swipe up|down|left|right [--in-text "…"] [--fraction 0.6]
... app_ui.py text "v2ray.com" [--into-text "…"]
... app_ui.py key back|enter|del|tab|end
... app_ui.py shot [path]
```

- stdout — **одна JSON-строка** (тот же формат, что у MCP-инструмента), stderr — диагностика;
- коды возврата: `0` — `ok:true`; `2` — отказ guard'а (`foreground`, `keyguard`, `screen_off`, `device_offline`,
  `key_not_allowed`, `non_ascii_not_supported`); `3` — ошибка выполнения/парсинга; `4` — узел не найден/неоднозначен;
  `5` — adb/устройство недоступны. Ненулевой код = агенту нельзя продолжать тапать, пока не разберётся;
- `--simple` (опц.) — человекочитаемый вывод для отчёта, но JSON — по умолчанию;
- CLI **не** принимает сырых координат: `app_ui.py tap 972 2266` — ошибка аргументов (код 3). Это и есть механический
  запрет «тапов из головы»: передать координату больше некуда.

### 5.4 Журнал

- Файл: `E:\v2rayNG\tmp-agents\ui-harness.log` (JSONL, одна строка на вызов; каталог `tmp-agents/` и `*.log` уже в
  `.gitignore`, см. `.gitignore:29,64`). Опционально дублировать в `tmp-agents/ui-harness.jsonl`? Нет — один файл.
- Запись: `{"ts":"2026-12-28T22:40:00Z","tool":"tap","args":{"text":"Настройки"},"serial":"ca8fcf7",
  "foreground_before":"com.v2ray.ang.fdroid","foreground_after":"com.v2ray.ang.fdroid","result":"ok","detail":"node=…→(1022,173)","device":"online","wakefulness":"Awake","keyguard":false}`.
- Пишет **каждый** вызов (включая отказы `result:"refused"` и read-only `status`/`dump`/`shot`), append, UTF-8,
  `flush` после строки; ошибка записи журнала **не** отменяет уже выполненный тап, но добавляет `"journal_error"` в ответ.
- Редакция: значения, похожие на ссылки подписок/токены (`vless://…`, `vmess://…`, `ss://…`, `trojan://…`,
  `hysteria2://…`, `https?://…`), заменяются на `<redacted:len=N>`; в аргументах `text` дополнительно режется многоточием
  до 120 символов (для журнала), остальное — как есть.
- **Журнал — обязательное доказательство этапа 3** (§9.1): по нему видно, что негативный тап не выполнялся.

### 5.5 Подключение `v2rayng_ui` к Coddy (шаг этапа 2, T10-6; файл вне git)

1. Бэкап: `Copy-Item C:\Users\Administrator\.coddy\mcp.json C:\Users\Administrator\.coddy\mcp.json.bak-<YYYYMMDD-HHmmss>`.
2. Правка **только** через файловые инструменты (`edit`/`write`) — долить запись в `mcpServers` (остальные 4 сервера
   не трогать, порядок/ключи сохранить):

```json
"v2rayng_ui": {
  "command": "C:\\Python314\\python.exe",
  "args": ["-u", "E:\\v2rayNG\\tools\\app_ui_mcp.py"],
  "env": { "PYTHONIOENCODING": "utf-8", "PYTHONUTF8": "1", "V2RAYNG_UI_SERIAL": "ca8fcf7" }
}
```

3. Ничего не перезапускать: Coddy подхватывает `~/.coddy/mcp.json` сам (~2 с, §3); живая сессия получает сервер со
   следующего хода, сессия посреди хода — со следующего хода (оркестратору достаточно дождаться конца текущего хода
   и начать следующий). `config_commit`/`config_set` **не нужны** (это не `config.yaml`).
4. Проверка без устройства: `python -c "…"`-подобный smoke — отправить в `app_ui_mcp.py` строки
   `initialize`, `notifications/initialized`, `tools/list` (без `tools/call`, чтобы не дёргать adb) и убедиться, что
   stdout — ровно 3 JSON-строки; плюс `coddy mcp list` (ждём `v2rayng_ui  global  …  connected`), и при желании
   `coddy mcp disable v2rayng_ui`? — нет: отключается ключом `"disabled": true` в записи.
5. Если после этого `v2rayng_ui__*` не видны у субагента — **ничего не ломается**: субагент использует fallback
   CLI `python E:\v2rayNG\tools\app_ui.py …` через `run_command` (§5.3). Это и есть страховка (риск R9).
6. Откат: вернуть `mcp.json.bak-<ts>` на место — сервер останавливается, остальные не переподключаются.
7. В репозиторий `mcp.json` **не** кладём (см. §9.2 Q-2): проектный `<workspace>/.coddy/mcp.json` потребовал бы
   `mcp.project_trust` и одобрения `coddy mcp trust`, а `mcp.json` и так лежит в домашней папке оператора и уже
   содержит `ozon_kb`/`project_tools`/`coddy` — глобальный файл естественнее. В отчёте 68 зафиксировать факт правки
   файла вне git (бэкап, до/после-структура).

### 5.6 Правки пайплайна (этап 2, T10-7) — что именно дописать

- **`docs/WORKFLOW.md` §2 (этап 3 абзац, после блока «ПРОГОН НА РЕАЛЬНОМ УСТРОЙСТВЕ ОБЯЗАТЕЛЕН»)**: блок-цитата
  «**ТАПЫ И КЛИКИ — ТОЛЬКО ЧЕРЕЗ ОБВЯЗКУ.** В приложении `com.v2ray.ang.fdroid` любые тапы/свайпы/ввод текста
  выполняются только через MCP `v2rayng_ui__tap|swipe|input_text|key` или fallback CLI
  `python E:\v2rayNG\tools\app_ui.py tap …`. `adb shell input tap X Y` с координатами, `input keyevent HOME|RECENTS|POWER`,
  `am start` сторонних пакетов (в т.ч. для «возврата»), `monkey` без явного пакета — **запрещены**. Если обвязка
  вернула `ok:false` (`foreground != com.v2ray.ang.fdroid`, `keyguard_shown`, `screen_off`, `no_match`, `ambiguous`) —
  агент **останавливается**, фиксирует причину в отчёте и (только через `focus_app()`) возвращает наше приложение на
  экран; повторный слепой тап по тем же координатам запрещён. Для негативного теста `foreground` допустимо
  `adb shell am start -a android.settings.SETTINGS` — вывести экран и **ничего не нажимать**. Каждый отчёт этапа 3
  прикладывает выдержку из `tmp-agents/ui-harness.log` (вызовы с `foreground_before/after` и отказами).»
- **`docs/WORKFLOW.md` §3 (шаблон промпта), новый пункт 14** (рядом с пунктом 13 про обязательный прогон):
  «Ты ОБЯЗАН делать тапы/клики/ввод **только** через обвязку: инструменты MCP `v2rayng_ui__*`
  (`app_status`, `focus_app`, `ui_dump`, `tap`, `swipe`, `input_text`, `key`, `screenshot`) или, если их не видно,
  `python E:\v2rayNG\tools\app_ui.py …` в `run_command`. Перед каждым мутирующим вызовом обвязка сама проверяет,
  что на переднем плане `com.v2ray.ang.fdroid`, экран включён и нет keyguard; при несовпадении — отказ, тап не
  выполняется. Сырой `adb shell input tap X Y`, `input keyevent HOME|RECENTS|POWER`, `am start` чужих пакетов и
  `monkey` без пакета — запрещены. Отказ обвязки (`ok:false`) — не повод обходить её руками: верни приложение через
  `focus_app()`/`app_ui.py focus` и повтори уже через обвязку; если отказ повторный — запиши в отчёт как дефект».
  Там же в пункт 13 (текст владельца) добавить одну строку-ссылку «тапы — см. п. 14».
- **`docs/WORKFLOW.md` §4 (цикл оркестратора)**: добавить в список проверок отчёта этапа 3: «есть выдержка
  `tmp-agents/ui-harness.log` (или `app_ui.py status` в отчёте), все тапы имеют `foreground_before=foreground_after=com.v2ray.ang.fdroid`;
  если в отчёте есть `adb shell input tap` с координатами или `keyevent` HOME/RECENTS/POWER — приёмка не
  засчитывается (нарушение правила владельца T10)».
- **`docs/WORKFLOW.md` §7 («Что НЕ делать»)**: три новых пункта: (а) не тапать вслепую `adb shell input tap X Y` и
  `input keyevent 4` «для возврата» без проверки foreground; (б) не использовать `HOME/RECENTS/POWER` и `am start`
  чужих пакетов (кроме единственного `am start -a android.settings.SETTINGS` для негативного теста, без тапов);
  (в) не тапать, если не уверен, какое приложение на переднем плане — остановиться и записать.
- **`AGENTS.md` §Device** (после блока про обязательный прогон): абзац «**Taps only inside v2rayNG.** Все тапы,
  свайпы и ввод текста на устройстве — только через обвязку `tools/app_ui.py` (CLI) или MCP-сервер `v2rayng_ui`
  (`v2rayng_ui__tap` …): они проверяют, что foreground = `com.v2ray.ang.fdroid`, экран включён и нет keyguard, и
  берут координаты из свежего `uiautomator dump`. Ручной `adb shell input tap X Y`, `input keyevent
  HOME|RECENTS|POWER`, `am start` чужих пакетов запрещены; `keyevent 4` с корневого экрана выводит из приложения в
  предыдущее (инциденты: отчёт 28:198, отчёт 46:173)». И в **§Rules for agents**: пункт «Never tap blindly: any
  `input tap`/`swipe`/`text` goes through the harness; an `ok:false` from it is a stop, not a retry»; в
  **§Тесты/линт** — как гонять тесты обвязки: `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\tools -p "test_app_ui.py"`.
- **`docs/HANDOFF.md` §7 («Грабли окружения»)**: пункт «**UI-тапы.** Слепые координаты уже дважды приводили к тому,
  что проверка уходила в другое приложение: `keyevent 4` вывел в `com.yablio.sendfilestotv` (отчёт 46:173) и в
  LiteBrowser (отчёт 28:198-200), а `input tap` по старым координатам после появления клавиатуры попал в затемнение
  диалога (отчёт 25:133,195). С тех пор — только `tools/app_ui.py` / MCP `v2rayng_ui`; журнал
  `tmp-agents/ui-harness.log`; починить, если `coddy mcp list` не показывает `v2rayng_ui` — CLI работает всегда».

## §6. План этапа 2 (отчёт 68) — `T10-1 … T10-8`

Всё — Python/доки; Android-код не трогаем (тесты Android: 115 наборов / 667 тестов / 0/0/1, линт 0/289 — должны
остаться без изменений, перепроверка не требуется, т.к. `app/src` не меняется; в отчёте 68 это отметить явно).
`gradle`/`make` в этапе 2 не нужны. Устройство в этапе 2 **не трогать** (только фикстуры и unit-тесты с фейковым runner'ом).

- **T10-1. Ядро `E:\v2rayNG\tools\app_ui.py`** (новый файл): константы (`SERIAL="ca8fcf7"`,
  `ADB="E:\\Android\\Sdk\\platform-tools\\adb.exe"`, `TARGET="com.v2ray.ang.fdroid"`, `MAIN="com.v2ray.ang.ui.main.MainActivity"`,
  `DENY_KEYS`, `ALLOW_KEYS`, `MAX_TIMEOUT`), класс/функции: `run_adb(args, timeout)` (subprocess, таймаут, кодировка
  UTF-8 `errors="replace"`, **без** `shell=True`), `parse_devices`, `parse_activity_foreground` (Android 11:
  `topResumedActivity` → `mResumedActivity` → `ResumedActivity`), `parse_window` (`mCurrentFocus`, `mFocusedApp`),
  `parse_keyguard` (`mDreamingLockscreen|mShowingLockscreen|mKeyguardShowing` + фокус `NotificationShade`/`StatusBar`),
  `parse_wakefulness` (`mWakefulness=Awake`), `parse_wm_size`, `dump_ui()` (`uiautomator dump` + `exec-out cat` +
  retry ×3 + `--compressed`), `parse_ui_xml(xml_text)` → узлы с `bounds`/`center`, `find_node(nodes, selector)` →
  `(узел|None, candidates)`, `guard(state)` → `(ok, reason)`, `status()`, `focus_app(wake,relaunch)`, `tap(sel, count)`,
  `swipe(...)`, `input_text(...)`, `key(name)`, `screenshot(path)`, `journal(entry)`. Все мутирующие функции начинаются
  с `state = status(); if not guard_ok(state): return refuse(...)` и **повторяют** `status()` прямо перед `input`.
- **T10-2. CLI**: argparse в том же файле: `status|focus|dump|tap|swipe|text|key|shot`, `--serial`, `--json` (по
  умолчанию), коды возврата `0/2/3/4/5` (§5.3); в `run_command` печатает одну JSON-строку; отказ guard'а — код 2 и
  `stderr` с причиной. В `main()` — `sys.stdout.reconfigure(encoding="utf-8")`.
- **T10-3. MCP-сервер `E:\v2rayNG\tools\app_ui_mcp.py`** (новый): stdio JSON-RPC по образцу `kb_mcp.py` (§3):
  `initialize`, `notifications/initialized`, `ping`, `tools/list` (8 инструментов с `inputSchema`, описания — с
  явным «guard: foreground == com.v2ray.ang.fdroid»), `tools/call` → вызов ядра → `content[0].text = json.dumps(result, ensure_ascii=False)`;
  ошибки — `isError:true`; `stdout` — только JSON-RPC (любая отладка → `stderr`); `reconfigure(utf-8)` для stdio;
  закрытие `stdin` → выход 0; глобальный `threading.Lock` вокруг вызовов ядра (одна adb-команда за раз, R6).
- **T10-4. Журнал**: `journal()` в ядре — JSONL в `E:\v2rayNG\tmp-agents\ui-harness.log`, редакция URL/токенов
  (`<redacted:len=N>`), все вызовы (в т.ч. `status`/`dump`/`shot` и отказы), `ts` UTC ISO с `Z`.
- **T10-5. Тесты и фикстуры** (§8): `E:\v2rayNG\tools\test_app_ui.py` + `E:\v2rayNG\tools\fixtures\*.txt|*.xml`;
  раннер: `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\tools -p "test_app_ui.py"` (или
  `python E:\v2rayNG\tools\test_app_ui.py -v`), ожидание — ≥ 20 тестов, 0 failures, 0 errors; отчёт 68 приводит числа.
  Тесты **не** запускают adb: `run_adb` подменяется фейковым runner'ом, который пишет список команд и отдаёт фикстуры.
- **T10-6. Подключение MCP** (§5.5): бэкап `mcp.json` → правка через `edit` → smoke stdio (`initialize`/`tools/list`
  через `subprocess`, без `tools/call`) → `coddy mcp list` (если доступен) → зафиксировать в отчёте, что файл вне git
  и что именно изменено. Устройство не дёргать: `tools/call` в этапе 2 не выполнять.
- **T10-7. Правки пайплайна** (§5.6): `docs/WORKFLOW.md` (§2, §3 п.14, §4, §7), `AGENTS.md` (§Device, §Rules, §Tests),
  `docs/HANDOFF.md` (§7). Каждую правку — через `edit`, минимальным диффом, старые формулировки не удалять (кроме
  прямой замены «тапать координатами» на «через обвязку»).
- **T10-8. `docs/state/t10.md`** — секция «Этап 2 (отчёт 68)»: что сделано, числа тестов обвязки, путь журнала,
  результат подключения MCP, что НЕ проверено (устройство). `tmp-agents/worklog-68.md` удалить, `trace-68.md` оставить.

**Чего в этапе 2 делать нельзя:** менять `app/src/**`, `build.gradle*`, `Makefile`, `docs/reports/01…66`;
коммитить/пушить; исполнять `adb shell input …` (даже «для проверки» — это этап 3); класть в репозиторий `mcp.json`
и `tools/` (они игнорируются `.gitignore:29,64,101-102` — файлы остаются рабочими файлами на диске, это
осознанно; см. §9.2 Q-2).

## §7. Риски

| № | Риск | Последствие | Мера |
|---|---|---|---|
| R1 | **Устаревание дампа** между поиском узла и тапом (окно перерисовалось, клавиатура сдвинула layout — ровно инцидент 25:133/195) | тап в затемнение/не туда | dump→find→`input` в **одном** вызове; повторный guard прямо перед `input`; `expect_after` (сверка текста после) по желанию; никакого кэша узлов между вызовами (кроме `index` в рамках одного вызова)` |
| R2 | **`uiautomator dump` на анимациях/переходах**: `ERROR: could not get idle state`, пустой XML, обрыв | нет узлов → слепой тап «по старым» | retry ×3 (пауза 0.4 с), `--compressed`, таймаут 20 с; неудача = `ok:false`, **никогда** не тапать по координатам из прошлого дампа |
| R3 | **Кириллица в `input text`** (Android `input text` не умеет не-ASCII): «Настройки», «Обновить подписку» теряются молча | тест «прошёл», а поле пустое | ASCII-валидация до вызова: `non_ascii_not_supported` + подсказка; кириллические поля заполнять вручную/через MMKV; в отчётах этапа 3 фиксировать, что ввод латиницей |
| R4 | **Keyguard/выключенный экран** (телефон ушёл в сон между шагами) | тап в локскрин/шторку, свайпы по чужому UI | `mWakefulness!=Awake` → отказ; `mDreamingLockscreen/mShowingLockscreen`/фокус `NotificationShade` → отказ; `focus_app(wake=true)` — только `KEYCODE_WAKEUP` (224), **не** POWER, разблокировку не делаем (пусть оператор снимет PIN) |
| R5 | **Устройство offline/unauthorized/не то устройство** | команда уйдёт не туда или зависнет | всегда `-s ca8fcf7`; `adb devices` → `device` обязателен; `unauthorized/offline/нет` → отказ; таймаут на каждую adb-команду |
| R6 | **Зависание/рекурсия MCP**: adb завис, uiautomator ждёт вечно, повторные вызовы | сервер висит, 20-секундный `initialize` не проходит, Coddy его отключает (док: сервер, не ответивший за 20/30 с, пропускается) | таймауты: adb 15 с, dump 20 с, focus 10 с; `threading.Lock` (одна команда за раз); никаких сетевых вызовов и вложенных MCP; общий бюджет вызова ≤ 30 с |
| R7 | **Загрязнение stdout** (любой `print`, traceback, `warnings` из импортов) ломает JSON-RPC | связь с сервером рвётся, инструменты «не работают» без причины | stdout — только `send()`; все логи/ошибки → `stderr` и журнал; `-u`; тест §8 проверяет «ровно N JSON-строк в stdout»; `sys.excepthook` пишет в stderr |
| R8 | **«Случайный» фон**: поверх v2rayNG оказалось чужое приложение/системный диалог (после `keyevent 4`, после `am start` чужого пакета, всплывающее окно, мессенджер) | тап в чужое приложение (инциденты A/B) | guard ловит по activity+window; восстановление **только** `focus_app()` (наш `am start`), не тапы «назад»; в отчёте — причина и `foreground` до/после |
| R9 | **MCP-инструменты не видны сабагенту** (сервер не поднялся, ход начался раньше подхвата, сабагент без MCP-набора) | агент «не может тапать» и сорвётся на слепые adb-команды | fallback CLI `tools/app_ui.py` работает через `run_command` сразу; в промпте этапа 3 — оба пути и запрет сырых тапов; оркестратор проверяет `coddy mcp list` перед запуском этапа 3 |
| R10 | **Координаты при `wm size` override / повороте / складных экранах** | центр узла не совпадает с физикой | центр считается из `bounds` узла (дамп всегда в актуальной системе координат); `wm size` — только справочно; `rotation` из дампа в ответ по желанию |
| R11 | **Расхождение сигналов foreground** (`topResumedActivity` наш, `mCurrentFocus` — `NotificationShade`/`InputMethod`) | тап придёт в шторку/клавиатуру | требование согласия обоих сигналов; «неизвестно» = отказ; расхождение пишется в журнал с `detail` |
| R12 | **`BACK` с корневого экрана выходит из приложения** (доказано: 46:173, 28:198) | приложение свёрнуто, следующий тап — в чужое окно | после `key back` ответ содержит `foreground_after` и `warn` при смене пакета; в промпте — «для навигации предпочитать `tap(desc=…)`, BACK — только внутри экрана»; при `warn` следующий тап невозможен без `focus_app()` (guard) |
| R13 | **Системный диалог подтверждения VPN** (`com.android.systemui`/`com.android.vpndialogs`, если вылезет при старте службы) | тап по «ОК» в системном диалоге отклонён guard'ом → тест заблокирован | по умолчанию guard **отклоняет** (это не наш пакет). Решение — §9.2 Q-6; до решения диалог подтверждает оператор вручную, агент фиксирует «нужно подтверждение VPN» и ждёт |
| R14 | **Журнал разрастается / в него попадают секреты** (URL подписки, токен) | утечка в отчёт/транскрипт | редакция по regex (`vless|vmess|ss|trojan|hysteria2|https?://` → `<redacted:len=N>`), обрезка `text` до 120 символов; файл в игнорируемом `tmp-agents/`; в отчёт — только выдержки без секретов |
| R15 | **Слишком строгий guard блокирует легитимную приёмку** (например, `am start -a VIEW` импорт подписки извне, Activity не `MainActivity`) | приёмка «не может тапать» | guard проверяет **пакет**, а не конкретную Activity (`is_target` = пакет == `com.v2ray.ang.fdroid`, любая его Activity); `focus_app()` возвращает `foreground_activity` и `is_target:true`; исключения — только через явный список пакетов в коде, не через аргументы инструмента |

## §8. План тестов обвязки (Python `unittest`, без устройства)

Файлы: `E:\v2rayNG\tools\test_app_ui.py`, фикстуры `E:\v2rayNG\tools\fixtures\` (`*.txt` — вывод dumpsys, `*.xml` —
`uiautomator dump`). Фейковый adb: `FakeAdb` с диктой «подстрока команды → фикстура» и журналом вызванных команд
(`FakeAdb.calls`); `app_ui.run_adb` подменяется в `setUp`. Все тесты — офлайн, 0 обращений к adb/устройству.

| Группа | Что проверяется (ожидание) |
|---|---|
| Парсер activity (Android 11) | `dumpsys_activity_android11_v2rayng.txt` (`topResumedActivity=ActivityRecord{… u0 com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity t12}` + `mResumedActivity: …`) → `("com.v2ray.ang.fdroid","com.v2ray.ang.ui.main.MainActivity")`; `…settings.txt` (`com.android.settings/.Settings` → `com.android.settings`, `.Settings`); `…only_mresumed.txt` (только `mResumedActivity:`); `…resumed_section.txt` (только `ResumedActivity: ActivityRecord{…}`); `…home.txt` (`com.android.launcher3/.uio.HomeActivity`); `…empty.txt` → `None` (fail-closed) |
| Парсер window | `dumpsys_window_v2rayng.txt` → `mCurrentFocus=Window{… u0 com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity}` и `mFocusedApp=…ActivityRecord{… com.v2ray.ang.fdroid/…}`; `…notification_shade.txt` (`mCurrentFocus=Window{… u0 NotificationShade}`) → `focus_pkg=None`, keyguard/шторка = True; `…inputmethod.txt` (`InputMethod`) → не наш фокус |
| Keyguard | `mDreamingLockscreen=true` → keyguard True; `mShowingLockscreen=false` → False; `isStatusBarKeyguard=true` → True; отсутствие полей + `mCurrentFocus` наш → False |
| Парсер power | `mWakefulness=Awake` → ok; `Asleep`, `Dozing` → отказ `screen_off` |
| Парсер `wm size` | `Physical size: 1080x2400` → `(1080,2400)`; + `Override size: 720x1600` → override учтён; без строки → `None` |
| Парсер `uiautomator dump` | взять **реальные** `E:\v2rayNG\tmp-agents\ui1.xml` (скопировать в `fixtures/`, не ссылаться на tmp) и `ui2.xml` → узлы: `bounds="[947,2241][997,2291]"` → `center=(972,2266)`; узел `content-desc="Запустить службу"` найден по `desc`; все узлы имеют пакет `com.v2ray.ang.fdroid`; пустой/битый XML → `parse_ui_xml` → `[]` + ошибка; `bounds` непарсящийся → узел пропущен, не падение |
| Поиск узла | `find_node(text=…)` точное; `contains=…` подстрока; `desc=…`; `resource_id=…`; `index=…` по индексу дампа; 0 совпадений → `(None, [])`; 2 совпадения (например два узла с `text="Настройки"`) → `(None, [2])` → `ambiguous`; `index` вне диапазона → `no_match` |
| **Guard-логика (ядро требования)** | `status()` с фикстурой «foreground = `com.android.settings`» → `tap(text=…)` возвращает `ok=False`, `error` содержит `foreground=com.android.settings != com.v2ray.ang.fdroid`, и **`FakeAdb.calls` не содержит ни одной команды `input `** (0 вызовов `input tap`, `input swipe`, `input text`, `input keyevent`); то же для `home`-лаунчера, для `keyguard=True`, для `mWakefulness=Asleep`, для `online=False`, для пустого вывода dumpsys. Обратный тест: foreground наш → `input tap 972 2266` **есть** и ровно один |
| Белый список | `status()` с `foreground=com.v2ray.ang` (release) → отказ; `focus_app()` вызывает ровно `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` и ничего другого; `focus_app()` при keyguard → отказ и **нет** `am start`/`input` (по решению Q-4: при keyguard не будим и не стартуем? — см. §9.2) |
| Клавиши | `key("home")`, `key("recents")`, `key("power")` → `ok:false`, `error` начинается `key_not_allowed`, `input` не вызван; `key("back")` при нашем foreground → `input keyevent 4`, в ответе `foreground_after`; сценарий «после back foreground=com.yablio.sendfilestotv» → `foreground_after` чужой и `warn` в ответе |
| Текст | `input_text("v2ray.com")` → `input text 'v2ray.com'`; `input_text("a b")` → `input text 'a%sb'`; `input_text("Настройки")` → `ok:false`, `non_ascii_not_supported`, `input` не вызван; `input_text("100%")` → отказ; `"'"` и `";"` экранируются/запрещаются (проверить, что команда не собирается через `shell=True`) |
| Журнал | после любого вызова в `tmp-agents/ui-harness.log` (в тесте — `tmp_path`/`V2RAYNG_UI_JOURNAL`) появилась ровно одна строка валидного JSONL с `ts/tool/args/foreground_before/foreground_after/result`; отказ guard'а пишется с `result:"refused"`; `input_text("https://example.com/sub?token=abc")` в журнале → `<redacted:len=N>`; `text` длиннее 120 символов обрезан |
| MCP-протокол | запустить `app_ui_mcp.py` как subprocess, подать в stdin 5 строк (`initialize`, `notifications/initialized`, `tools/list`, `tools/call` неизвестного инструмента, `ping`), закрыть stdin → в stdout **ровно 4** JSON-объекта (уведомление без ответа), у всех `jsonrpc:"2.0"` и правильные `id`; `tools/list` содержит 8 имён (`app_status, focus_app, ui_dump, tap, swipe, input_text, key, screenshot`) с `inputSchema.type=="object"`; `tools/call` с неизвестным именем → `error.code == -32602`; битая строка в stdin → пропущена, процесс жив; stderr не пуст (логи), stdout — только JSON |
| CLI | `app_ui.py tap 972 2266` → код 3 («координаты не принимаются»); `app_ui.py tap --text X` при чужом foreground → код 2 и JSON с `ok:false`; `app_ui.py key home` → код 2; `app_ui.py status` → код 0 |
| Итог | ≥ 20 тестов, 0 failures/0 errors; числа — в отчёт 68 |

## §9. Чек-лист этапа 3 (отчёт 69) и открытые вопросы

### 9.1 Чек-лист этапа 3 — `docs/reports/69-t10-safe-ui-harness-acceptance.md`, устройство `ca8fcf7`

Предусловия: `coddy mcp list` показывает `v2rayng_ui` (иначе — только fallback CLI `tools/app_ui.py`, это
допустимо, но зафиксировать); приложение `com.v2ray.ang.fdroid` установлено (APK этапа T7/62 или переустановлено
`install -r` тем же APK); `tmp-agents/ui-harness.log` очищен (или зафиксирована его длина до прогона — для нарезки
«только вызовы этого прогона»).

1. **(a) Негатив — чужое приложение.** `adb -s ca8fcf7 shell am start -a android.settings.SETTINGS` (только вывод
   на экран, **никаких тапов**). `app_status()` → `foreground == "com.android.settings"`, `is_target: false`,
   `safe_to_tap: false`. Затем **вызов обвязки** `tap(text="Настройки")` (или `--text` в CLI) → ожидание
   `ok:false`, `error` с `foreground=com.android.settings != com.v2ray.ang.fdroid`, код возврата CLI 2.
   **Доказательство, что `input tap` не выполнялся:** (i) строка `result:"refused"` в `ui-harness.log` без
   `input`; (ii) `ui_dump()`/`dumpsys activity` до и после совпадают (экран Settings не изменился, ничего не
   нажато); (iii) отдельно — `adb shell dumpsys activity activities | grep -i topResumed` всё ещё `com.android.settings`,
   в самом приложении Settings активность не сменилась (тап не ушёл). Вывод: **слепой тап механически невозможен**.
2. **(b) Возврат в приложение.** `focus_app()` → `ok:true`, `foreground=com.v2ray.ang.fdroid`,
   `foreground_activity=com.v2ray.ang.ui.main.MainActivity`, `is_target:true`; `ui_dump()` видит экран v2rayNG
   (узел `Запустить службу`/`Остановить службу`, вкладки, профиль `Overseas Auto`), в каждом узле пакет наш.
3. **(c) Позитив — приёмка T7 через обвязку** (закрывает и хвост T7, отчёт 63): остановить службу, если запущена
   (`tap(desc="Остановить службу")`); `tap(desc=…меню/навигация)` → «Настройки» → дойти до «Настройки режима»/
   «Режим работы» (`title_mode`) → выбрать `Proxy only` (каждый шаг — только через `tap(...)`, с проверкой
   `foreground` в ответе) → вернуть `VPN`. Затем по §7 отчёта 62: остановить/запустить службу через обвязку,
   `adb forward` 29998/10808/10807, curl-проверки (VPN on: блокируемый домен → блок; proxy-only: проходит) — как
   в чек-листе T7; `screenshot` переключателя режима — через `screenshot()` обвязки. Никаких координатных тапов.
4. **(d) Выключенный экран/keyguard.** Погасить экран (владелец/`adb shell input keyevent 26` — это не тап в
   приложение; допустимо **вне** обвязки как подготовка условия, зафиксировать в отчёте) → `app_status()` →
   `wakefulness != Awake` или `keyguard: true` → `tap(...)` → `ok:false` (`screen_off`/`keyguard_shown`),
   `input` не вызван (журнал). Затем `focus_app(wake=true)` → отказ `keyguard_shown` (если keyguard) — без свайпов
   и разблокировки; после ручной разблокировки оператором — `focus_app()` → `ok:true`.
5. **(e) Журнал.** Выдержка `tmp-agents/ui-harness.log` за прогон: все вызовы (включая отказы), у каждого
   `ts`, `tool`, `args`, `foreground_before`, `foreground_after`, `result`; у успешных тапов оба foreground —
   `com.v2ray.ang.fdroid`; секретов/URL подписок нет (`<redacted>`).
6. **(f) Состояние.** `FATAL EXCEPTION` в logcat — 0; приложение и пул в рабочем состоянии (служба запущена,
   `tun0` 10.10.14.1/30, пул `Overseas Auto`, порты 30001+, 10808/10807/29998 отвечают) и **устройство оставлено в
   VPN-режиме**; `adb forward --remove-all`; временные файлы (`/sdcard/window_dump.xml`, `v2ui.png`) удалены;
   приложение оставлено установленным; `tmp-agents/ui-harness.log` оставлен (игнорируется git), `trace-69.md` и
   секция в `docs/state/t10.md` на месте.
7. **(g) Статика.** Android-код в T10 не менялся → `testFdroidDebugUnitTest`/`lintFdroidDebug` перепроверять не надо
   (в отчёте 69: «не гонялось, код приложения не менялся; база 115/667/0/0/1, линт 0/289»). Гонять только тесты
   обвязки: `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\tools -p "test_app_ui.py"` → ≥ 20 тестов,
   0 failures/0 errors. Правок в `app/src` не предлагать.
8. **(h) Доп. негатив (по возможности).** Проверить, что обвязка отклонит `key("home")`, `key("recents")`,
   `key("power")` и `input_text("Настройки")` (кириллица) — 4 отказа подряд, журнал `refused`; после них
   foreground не изменился.
9. Если что-то из (a)–(f) не подтверждено — вердикт `НЕ ПОДТВЕРЖДЕНО`/`НЕ ПРОВЕРЕНО` с причиной, дефект в
   отчёт 69 и (по решению оркестратора) новый этап 1.

### 9.2 Открытые вопросы (решение за оркестратором/владельцем; рекомендация — рядом)

- **Q-1. Имя сервера и инструментов.** Рекомендация: `v2rayng_ui`, инструменты `app_status`, `focus_app`, `ui_dump`,
  `tap`, `swipe`, `input_text`, `key`, `screenshot` → у агента `v2rayng_ui__tap` и т.д. Альтернатива — один
  инструмент `ui(action=…)`: хуже для модели и для `disabledTools`, не рекомендую.
- **Q-2. Где хранить скрипт.** `.gitignore` уже игнорирует `tools/`, `tools/*` (`.gitignore:101-102`, комментарий
  «Developer tools and local monitors») и `tmp-agents/`. Рекомендация: держать обвязку в `E:\v2rayNG\tools\`
  (`app_ui.py`, `app_ui_mcp.py`, `test_app_ui.py`, `fixtures/`) — как локальный инструмент машины, рядом с
  `mcp.json` вне git; в отчёте 68 явно писать «в git не попадает, путь на диске». Если нужна воспроизводимость на
  другой машине — второй вариант: `E:\v2rayNG\scripts\ui\` (не игнорируется) + строка в `AGENTS.md`. Решить до T10-1.
- **Q-3. Один или два инструмента на тап.** Рекомендация: **два уровня** — `ui_dump()` (посмотреть экран) +
  `tap(text|desc|contains|resource_id|index)` (действие с собственным дампом внутри). Отдельный «сырой» `tap_xy`
  **не давать** никогда.
- **Q-4. `focus_app()` при выключенном экране/keyguard.** Рекомендация: экран будить (`KEYCODE_WAKEUP` 224) только
  при `wake=true` и только если `keyguard=false`; при keyguard — отказ `keyguard_shown` (разблокировку PIN не
  делаем; оператор снимает вручную). Не будить POWER/свайпами.
- **Q-5. Release-пакет `com.v2ray.ang`.** Рекомендация: **навсегда запрещён** (только `com.v2ray.ang.fdroid`),
  никакого флага включения — чтобы «случайно» не протестировать не тот пакет.
- **Q-6. Системный диалог подтверждения VPN.** Рекомендация: по умолчанию guard отклоняет (не наш пакет); в
  промпте этапа 3 — «если вылез системный диалог VPN, остановись, попроси оператора подтвердить вручную и
  зафиксируй в отчёте». Расширять белый список до `com.android.vpndialogs` **не** рекомендую (это открывает путь к
  тапам в системном UI).
- **Q-7. `input text` и кириллица.** Рекомендация: ASCII-only с явной ошибкой; если владельцу нужен ввод кириллицы
  в поле — это отдельная задача (ADBKeyboard/IME-приложение на устройство) и в T10 не входит.
- **Q-8. `am start -a android.settings.SETTINGS` для негативного теста.** Рекомендация: разрешить — это
  **единственный** `am start` стороннего пакета, и только «вывести экран, ничего не нажимать»; в промпте этапа 3
  прописать дословно. Запуск Settings не является тапом и требование владельца не нарушает.
- **Q-9. Что писать сабагентам в промпт.** Рекомендация: дословный блок §5.6 (WORKFLOW §3 п.14) + короткая
  инструкция: «сначала `v2rayng_ui__app_status`, если инструментов MCP не видно — `python E:\v2rayNG\tools\app_ui.py status`
  через `run_command`; `ok:false` = стоп, не обходить».
- **Q-10. Как оркестратор получит инструменты.** Рекомендация: сервер в глобальном `~/.coddy/mcp.json`
  (подхват ~2 с, без `config_commit`); оркестратор проверяет наличие `v2rayng_ui` в своём списке инструментов /
  `coddy mcp list` перед запуском этапа 3; при отсутствии — не блокировать, а явно разрешить fallback CLI.
- **Q-11. Нужен ли отдельный `screenshot` в MCP.** Рекомендация: да (read-only, полезен для отчётов этапа 3, как
  в отчёте 57/60), путь по умолчанию `tmp-agents/shots/`.
- **Q-12. Один сервер на все задачи или только T10.** Рекомендация: общий (`v2rayng_ui`) — он нужен всем
  дальнейшим задачам с приёмкой на устройстве; в промптах ссылаться на него, а не создавать локальные копии.

## §10. Состояние для следующего агента

- **Сделано в этапе 1 (этот отчёт):** разведка инцидентов (§1: 46:173; 28:198-200; 25:133,195), инвентарь
  UI-приёмов и координатных тапов (§2, 10 мест), механика MCP в Coddy (§3), список adb-инструментов guard'а (§4),
  дизайн обвязки MCP+CLI+журнал+правки пайплайна (§5), план этапа 2 `T10-1…T10-8` (§6), 15 рисков (§7), план тестов
  обвязки (§8), чек-лист этапа 3 (§9.1), открытые вопросы Q-1…Q-12 (§9.2).
  Тронутые файлы: `docs/reports/67-t10-safe-ui-harness-recon.md` (этот), `docs/state/t10.md` (создан),
  `tmp-agents/trace-67.md` (игнорируется). Код/сборки/устройство — не трогались.
- **Следующие номера:** этап 2 — **отчёт 68** (`docs/reports/68-t10-safe-ui-harness-impl.md`), этап 3 —
  **отчёт 69** (`docs/reports/69-t10-safe-ui-harness-acceptance.md`). Трейсы — `tmp-agents/trace-68.md`, `trace-69.md`.
- **HEAD:** `8fa93aae`, ветка `clean-core`; дерево после этапа 1 — `docs/reports/67-…`, `docs/state/t10.md`
  (плюс игнорируемый `tmp-agents/trace-67.md`). Коммитов/пушей нет.
- **База тестов Android (не меняется):** 115 наборов / 667 тестов / 0 failures / 0 errors / 1 skipped, линт
  0 errors / 289 warnings. `app/src/**` в T10 не правится.
- **Что осталось проверить (и где):** всё, что требует устройства, — только этап 3 (§9.1): (a) отказ при
  `com.android.settings`, (b) возврат `focus_app()`, (c) приёмка T7 через обвязку, (d) keyguard/экран, (e) журнал,
  (f) состояние приложения/устройства, (h) отказы key/text. Формат `dumpsys activity activities` на Android 11
  (`topResumedActivity`/`mResumedActivity`) и `mDreamingLockscreen` на этом устройстве **на этапе 1 не проверялся**
  (устройство не трогалось) — фикстуры этапа 2 пишутся по документации Android 11, а на реальном выводе они
  уточняются в первом же шаге этапа 3; если реальный вывод отличается — это дефект парсера, а не обвязки, лечится
  правкой regex + фикстуры.
- **Не сделано сознательно:** ничего из `app/src`, `Makefile`, `docs/reports/01…66`; `mcp.json` на этапе 1 не
  правился (это T10-6 этапа 2); `tools/` ещё не существует (`Test-Path E:\v2rayNG\tools` → `False`).
- **Первый шаг этапа 2:** `T10-1` (ядро `tools/app_ui.py`) → `T10-3` (MCP) → `T10-5` (тесты) → `T10-6` (подключение
  `mcp.json` с бэкапом) → `T10-7` (доки). Устройство в этапе 2 не трогать.


