# 59 — этап 2 T8: текстовый лог по HTTP (`GET /log`) и файловое кольцо

**Дата:** 2026-12-28. **Репозиторий:** `E:\v2rayNG`, ветка `clean-core`, HEAD на входе **`4a7ca0b4`**, дерево чистое.
**Роль:** этап 2 (реализация). **Коммитов и пушей нет**, `adb` не запускался (этап 3 — отчёт 60).
**Артефакты:** этот отчёт, trace — `tmp-agents/trace-59.md`, state — `docs/state/t8.md` (секция «Этап 2 (отчёт 59)»).
Секреты в отчёте не приводятся — `<redacted>`.

Решения оркестратора по §9 отчёта 58 выполнены дословно: **Q1** путь `/log` на `29998` + алиас `/stream`;
**Q2/Q4** в кольцо идёт `priority >= WARN` всех тегов + `INFO` тега `SmartPool`, `crit = Log.ASSERT`, фильтр
`?level=` при чтении; **Q3** только `?tail=N` и `?level=…` (`?since=` нет); **Q5** файловое кольцо
`filesDir/logs/smartpool`, 5 × 6 МБ = 30 МБ; **Q6** пишут все процессы (хук в `LogUtil.log`), init в
`AngApplication.onCreate`; **Q7** `SmartPoolLogRingBuffer` по HTTP не отдаётся; **Q8** скраббер `redact()` (5 правил);
**Q9** `LogUtil.crit` сделан (P2 успел); **Q10** не более 2 одновременных `/log` → `503 log busy`.

## §1 Что изменено

| Файл | Что | До → После |
|---|---|---|
| `smartpool/log/SmartPoolLogRing.kt` (**новый**, 620 строк) | файловое кольцо лога: `init/reset/record/flushAndWait/formatLine/levelOf/parseLevelFilter/redact/accepts/stats/contentLength/read/readTail`, фоновый поток-писатель, ротация, скраббер, счётчики потерь | файла не было → кольцо есть (`:137 init`, `:179 record`, `:221 formatLine`, `:255 parseLevelFilter`, `:264 redact`, `:315 writerLoop`, `:372 writeBytes`, `:440 rotate`, `:486 stats`, `:515 contentLength`, `:531 read`, `:543 readTail`, `:559 tailStart`) |
| `util/LogUtil.kt` | хук в `log()` **после** `isEnabled` (`:64-66`); `crit()` (`:104`, `:110`); `ASSERT`-ветки в logcat/fallback (`:71`, `:82`) | `log()` только в `android.util.Log` → ещё и `runCatching { SmartPoolLogRing.record(...) }` при `accepts`; сигнатуры `d/i/w/e`, `isEnabled`, `parsePriority`, `minPriority` не тронуты |
| `AngApplication.kt` | `SmartPoolLogRing.init(defaultDir(filesDir), pid = android.os.Process.myPid())` в `runCatching` (`:41-46`) | кольцо не инициализировалось → поднимается в каждом процессе до первого лога |
| `smartpool/SmartPoolStatusServer.kt` | маршрут `GET /log` (`:78`), алиас `path == "/stream"` → тот же JSON, что `/status` (`:82`), `respondLog` (`:113-162`), гейт `tryBeginLog/endLog/activeLogCount` (`:166-178`), `writeText` (`:180`), `queryOf/queryParam` (`:192-203`), `ChunkedOutputStream` (`:205+`), параметр конструктора `logConcurrencyLimit` (`:24`) | `/log` попадал в `else` → 404; `/stream` → 404; теперь `/log` — `text/plain`, `/stream` — JSON `/status`. `/status`, `/`, `/sweep`, 404 и `writeJson` не изменены |
| `smartpool/crash/SmartPoolQuarantineManager.kt` | T8-9: `LogUtil.w("[Quarantine] Node '…' (…) quarantined. Reason: …")` (`:24`), `LogUtil.i("… Quarantine cleared")` (`:49`) | строки шли только в `SmartPoolLogRingBuffer` → теперь ещё и в `/log` |
| `core/CoreOutboundTlsBuilder.kt` | T8-9: `LogUtil.w(SmartPoolConstants.TAG, hotFixLine)` (`:22`) | строка HotFix шла только в `SmartPoolLogRingBuffer` → теперь ещё и в `/log` |
| `app/src/test/.../smartpool/log/SmartPoolLogRingFormatTest.kt` (**новый**) | 10 тестов формата/уровней/обрезки | — |
| `app/src/test/.../smartpool/log/SmartPoolLogRingRedactTest.kt` (**новый**) | 7 тестов скраббера | — |
| `app/src/test/.../smartpool/log/SmartPoolLogRingFileTest.kt` (**новый**) | 10 тестов кольца на `@TempDir` | — |
| `app/src/test/.../smartpool/SmartPoolStatusLogEndpointTest.kt` (**новый**) | 9 тестов HTTP-эндпоинта на реальном сервере | — |
| `app/src/test/.../smartpool/log/SmartPoolLogUtilHookTest.kt` (**новый**) | 6 тестов хука `LogUtil` | — |

Новых зависимостей, XML-лейаутов, адаптеров, `*Binding`, `BaseActivity`, `V2RayVpnService`, `V2rayConfigManager`,
`V2RayServiceManager`, `POLICYGROUP`/`policyGroup`, `DIAG`, `protect(`, `println(` — **нет** (см. §4).
Порты (`10807/10808/29998/29999/30001+`) не менялись, новых портов нет.

## §2 Как работает `/log` и кольцо

### 2.1 Файлы и формат строки

- Каталог: `File(filesDir, "logs/smartpool")` (`SmartPoolLogRing.DIR_NAME`), сегменты `smartpool-log-0.log` …
  `smartpool-log-4.log`: **0 — активный (свежий)**, **4 — старейший**; `SEGMENT_BYTES = 6 МБ`, `SEGMENT_COUNT = 5`
  → на диске не более **30 МБ** (`:48`). В памяти — только очередь `ArrayBlockingQueue(1024)` и буферы (64 КБ на
  чтение/копирование, 8 КБ на скан с конца).
- Одна запись = одна строка (`formatLine`, `:221`):
  `2026-12-28T18:35:54.123Z WARN SmartPool[4123] message | exc=java.lang.RuntimeException: boom`
  - время — ISO-8601 UTC с миллисекундами, **фиксированная ширина 24 символа** (лексикографически сортируется);
    `SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)` в `ThreadLocal` (как в `SmartPoolLogRingBuffer`,
    без `java.time` — нулевой риск по minSdk/линту);
  - уровень словом: `VERBOSE|DEBUG|INFO|WARN|ERROR|CRIT` (`levelOf`, `ASSERT+` → `CRIT`);
  - тег: пробелы/таб/CR/LF и `[`/`]` → `_` (`sanitizeTag`), затем `[pid]` — `Process.myPid()` передан из
    `AngApplication`, поэтому в одном `/log` видно процесс (UI / `:daemon` / `:bg` / `:tasks`);
  - сообщение: `\r\n`, `\n`, `\r` → `␤`; длина ≤ **`MAX_MESSAGE_CHARS = 2000`**, хвост обрезается суффиксом
    `…(+N)`; исключение — хвостом ` | exc=<FQCN>: <message>` (без стектрейса, ≤ 500 символов, тоже однострочно);
  - к сообщению и `exc` применяется `redact()` (`:264`), 5 правил в фиксированном порядке:
    `(://)user:pass@` → `$1<redacted>@`; `(token|key|password|passwd|secret|uuid|auth|authorization)=…` →
    `$1=<redacted>`; `bearer …` → `Bearer <redacted>`; `/([A-Za-z0-9+/=]{24,})` → `/<redacted>`;
    `https?://\S+` → `<url>`.
- Что попадает в кольцо: `priority >= WARN` любого тега **плюс** `INFO` тега `SmartPool`
  (`accepts`, `:172`). Хук стоит в `LogUtil.log()` **после** `isEnabled` → в кольцо идёт ровно то, что и так
  прошло в logcat (новых фильтров нет; `DEBUG/VERBOSE` не пишутся никогда).

### 2.2 Запись: горячий путь, батчи, межпроцессность (вопрос «а» задания)

- `record(priority, tag, message, throwable)` (`:179`): `state ?: return` (до `init` — no-op), `accepts`,
  `exc = FQCN: message` (стектрейс не удерживаем), `queue.offer(Raw(...))`. **Ни форматирования, ни регулярок,
  ни диска на вызывающем потоке** — только `System.currentTimeMillis()` + `offer`; переполнение очереди →
  `droppedTotal++/droppedPending++`. Всё в `try/catch (Throwable)` — хук `LogUtil` не может упасть или заблокировать.
- Фоновый демон-поток `SmartPoolLogRing` (`writerLoop`, `:315`): `poll(200 мс)` → дренаж очереди до 16 КБ
  символов → форматирование/скраббер в этом потоке → `writeBytes` (`:372`). Батч пишется `FileOutputStream(active,
  true)` (открыть→записать→закрыть на батч), **без `fsync`**: при смерти процесса теряется ≤ ~200 мс хвоста.
- **Несколько процессов в один каталог:** запись — один `write()` на кусок в файл, открытый с `O_APPEND`
  (`FileOutputStream(active, true)`); на Linux смещение обновляется атомарно и байты одного `write` не
  вклиниваются в чужой (куски ≤ размера сегмента, обычно один батч ≤ 16 КБ). **Ротация — только под
  `FileLock`** на `logs/smartpool/.rotate.lock` (`rotate`, `:440`): `tryLock()` не взялся (или
  `OverlappingFileLockException` внутри своего же процесса) — считаем, что ротирует другой процесс, и пишем
  батч в активный как есть; ротация повторится на следующем батче. Под блокировкой размер активного
  перепроверяется: если он уже 0 (кто-то только что ротировал) — просто пишем в новый активный.
  Гонка «писатель держит старый inode после `rename`» теряет максимум один батч (риск R5 отчёта 58).
- **Потолок сегмента соблюдается точно:** `writeBytes` режет батч по границам строк так, чтобы активный
  сегмент не перерос `segmentBytes`; исключение — одна строка длиннее сегмента (пишется целиком, чтобы не
  терять). Заполнился активный → `rotate`: `4` удаляется, `3→4 … 0→1`, новый `0` создаётся следующей записью.
- Потери очереди: `reportDropped` пишет строку `WARN SmartPool[pid] LogRing dropped=N` **не чаще раза в 5 с**
  (и всегда перед ответом `flushAndWait`); счётчик `X-Log-Dropped` — накопительный (`droppedTotal`).
- **Ошибки I/O** (каталог на месте файла, каталог удалён, нет прав): считаются в `stats().ioErrors`, наружу
  **ничего** не печатается и не бросается (кольцо вообще не зовёт `LogUtil` — рекурсии нет by design; в
  stdout/stderr не пишем, чтобы не ломать тесты, которые ловят `System.err`/`System.out` от `LogUtil`).
- `init(dir, …)` идемпотентен (`state != null` → `true`), `reset()` останавливает поток и снимает инициализацию
  (только для тестов; в приложении не вызывается). Каталог создаётся в `init`; если создать не удалось — `false`
  и `record` остаётся no-op.

### 2.3 HTTP-контракт (`GET /log` на 29998)

- `GET /log` → `HTTP/1.1 200 OK`, `Content-Type: text/plain; charset=utf-8`, `Content-Length: <сумма сегментов>`,
  `Connection: close`, `Cache-Control: no-store`, `X-Log-Segments: k`, `X-Log-Bytes: N`, `X-Log-Dropped: D`;
  **`Access-Control-Allow-Origin` не ставится**. Тело — сегменты oldest → newest, потоково (буфер 64 КБ), 30 МБ в
  `ByteArray` не собираются.
- `GET /log?tail=N` (`N` приводится к `1..MAX_TAIL_LINES = 10_000`) — последние `N` строк: начало ищется
  **сканом с конца** файлов блоками по 8 КБ (`tailStart`, `:559`; возвращает `(сегмент, смещение)`), поэтому
  ни один сегмент не читается в память целиком и `Content-Length` известен без чтения тела
  (`contentLength`, `:515`). Хвост может пересекать границы сегментов.
- `GET /log?level=warn|warning|error|crit|info|all` — фильтр по минимальному уровню при чтении (`warn` → `WARN`+,
  `error` → `ERROR`+, `crit` → `CRIT`+, `info`/`all`/мусор/пусто → без фильтра). Размер заранее неизвестен →
  `Transfer-Encoding: chunked`, **без `Content-Length`**; чтение построчное, `O(64 КБ)` памяти.
  Комбинация `?tail=3&level=warn` работает (сначала хвост, потом фильтр).
- Кольцо пустое/не инициализировано → `200 OK`, `Content-Length: 0`, `X-Log-Segments: 0` (не 404/500).
- `GET /stream` → тот же `writeJson(200, "OK", buildStatusJson())`, что `/status`. `GET /status`, `GET /` — как
  раньше (байт-в-байт тот же JSON, кроме меняющихся `memory.*`). `GET /logx`, `/log/x`, `/logs`, `POST /log` — 404.
- **Q10:** `AtomicInteger activeLogRequests`; `tryBeginLog()` (`:166`) пускает ≤ `logConcurrencyLimit` (по
  умолчанию `MAX_CONCURRENT_LOG = 2`), иначе `503 Service Unavailable` с `text/plain; charset=utf-8` и телом
  `log busy\n` (без CORS). Слот освобождается в `finally` (`endLog`, `:174`), на отказе счётчик откатывается.
- `?since=` не делался (Q3).

## §3 Тесты

Все новые наборы — JUnit 5, только `127.0.0.1`/`@TempDir`, реальные 30 МБ не пишутся (лимиты кольца
параметризованы: 1–4 КБ на сегмент, `flushIntervalMs = 5`).

| Набор | Что проверяет (имена тестов) |
|---|---|
| `SmartPoolLogRingFormatTest` (10) | `levelOf` (`VERBOSE…CRIT`, `ASSERT+` → `CRIT`); `parseLevelFilter` (4 слова + мусор/`info`/`all`/`null` → без фильтра); `formatLine` — фиксированный UTC-таймстамп 24 символа (`2023-11-14T22:13:20.123Z WARN SmartPool[42] hello`), слово уровня на позиции 25; экранирование `\n`/`\r\n`/`\r` в `␤`; санитайз тега; обрезка 2500 → 2000 + `…(+500)` и «ровно 2000 не режется»; `abs` `exc`-хвост без стектрейса; скраббер внутри `formatLine`; `accepts` (WARN/ERROR/CRIT любого тега, INFO только `SmartPool`, DEBUG/VERBOSE — нет); имена сегментов |
| `SmartPoolLogRingRedactTest` (7) | по тесту на каждое из 5 правил (`socks5://alice:secret@…` → `socks5://<redacted>@…`, `token=`/`uuid=`/`password=`/`key=`/`secret=`/`auth=`/`authorization=`, `Bearer …`, длинный base64 в пути, `https?://…` → `<url>`), обычный текст и пустая строка не меняются, строка с URL подписки+токеном+uuid не оставляет секретов |
| `SmartPoolLogRingFileTest` (10) | запись oldest→newest с `[pid]` и уровнями (DEBUG/INFO чужого тега отсекаются); `record` до `init` — no-op; ротация `0..2` при 1 КБ сегментах, отсутствие `-3.log`, суммарный размер ≤ `3 × 1024`, старейший сегмент старше активного, номера строк монотонны, последняя запись на месте, старые вытеснены; `readTail` = последние N полного чтения (в т.ч. через границы сегментов), `tail=1`, `tail>объёма`, `contentLength(10)` = байты хвоста; фильтр по уровню (ERROR/WARN/tail+level); пустой каталог; «рестарт» (`reset()` + новый `init` видит старые файлы, новая запись идёт после них); `init` на файле → `false`, `record` не бросает; удалённый после init каталог не бросает; переполнение очереди (20 000 записей) → `stats().dropped > 0` и строка ` WARN SmartPool[7] LogRing dropped=` в логе |
| `SmartPoolStatusLogEndpointTest` (9) | реальный `SmartPoolStatusServer` на свободном порту: `GET /log` → 200, `text/plain; charset=utf-8`, `Content-Length` = длине тела = сумме сегментов, `Connection: close`, `Cache-Control: no-store`, `X-Log-Segments/Bytes/Dropped`, **нет** `Access-Control-Allow-Origin`, тело = кольцо oldest→newest, 4 засеянные строки в порядке `warn-one, error-one, info-one, warn-two`; `?tail=2` → ровно две последние, `Content-Length` = байтам хвоста; `?level=error` → chunked без `Content-Length`, ровно одна `ERROR`-строка; `?level=warn` → 3 без `INFO`; `?tail=2&level=warn` → одна `warn-two`; `?level=info` → без фильтра; `/status` (все 9 секций + `memory`, CORS `*`), `/` и `/stream` = тот же JSON (сравнение без меняющегося `memory`), `/sweep` → прежний `503 {"error":"prober_unavailable"}`; `/logx`, `/log/x`, `/logs` → 404; пустое кольцо → 200 + `Content-Length: 0` + `X-Log-Segments: 0`; неинициализированное кольцо → 200 пустое тело; `logConcurrencyLimit = 0` → `503`, `text/plain`, тело `log busy\n`, `/status` при этом 200; гейт отдельно: 2×`tryBeginLog` → третий `false`, счётчик не остаётся занятым, после `endLog`×2 снова `true` |
| `SmartPoolLogUtilHookTest` (6) | `LogUtil.w/e` любого тега и `LogUtil.i(SmartPool)` пишутся (включая `| exc=java.lang.RuntimeException: boom`), `LogUtil.i` чужого тега / `LogUtil.d` / прямой `record(DEBUG|VERBOSE)` — нет; `LogUtil.crit` → ` CRIT …` и фильтр `?level=crit` отдаёт только CRIT; прежний фильтр/fallback не изменились (`LogUtil.i("OtherTag")` молчит, `LogUtil.w` печатает `W/T: kept` в stdout, `LogUtil.e` с исключением — `E/T: with-exc` и стектрейс в stderr); без кольца поведение `LogUtil` то же; строка с URL подписки через `LogUtil.w` попадает в кольцо уже со `<url>` |

**Числа XML (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, каталог удалён перед полным прогоном,
`--rerun-tasks --no-build-cache`):**

| | Наборов | Тестов | Failures | Errors | Skipped |
|---|---|---|---|---|---|
| База (до этапа 2) | 109 | 619 | 0 | 0 | 1 |
| **После** | **114** | **661** | **0** | **0** | **1** |

Прирост: **+5 наборов, +42 теста** (10 + 7 + 10 + 9 + 6). Первый прогон новых наборов дал 41 тест / 6 падений
— все из-за самих тестов (не кода): `SmartPoolBalancer` и `SmartPoolStatusServer` сами пишут `INFO` тега
`SmartPool`, и хук честно кладёт эти строки в кольцо (тесты теперь засевают кольцо после старта сервера);
`/status` содержит меняющийся `memory.javaHeapMb` (сравнение `/`, `/stream` с `/status` идёт без `memory`);
строка `LogRing dropped=` пишется после `countDown` (в кольце `reportDropped` теперь вызывается до `countDown`).
Повторный прогон: 41/41 → полный: 114/661/0/0/1, `BUILD SUCCESSFUL`.

## §4 Clean-core, линт, сборка

- **Запреты clean-core** (`Select-String -Path <11 изменённых/новых файлов>`):
  - `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` —
    **одно совпадение, предсуществующее и не моё**: `CoreOutboundTlsBuilder.kt:69`
    `else LogUtil.w("V2rayConfigManager", "Invalid finalMask JSON, …")` (строка была в файле до этапа 2, не
    менялась; новых вхождений этих слов — 0, в т.ч. подстроки `DIAG` — 0);
  - `\.protect\(` — 0; `println(` — только предсуществующие `LogUtil.kt:70` (`Log.println`), `:90`
    (`System.err.println`), `:93` (`println`) в fallback-ветке `LogUtil.log`, они не менялись; в новом коде
    `println` нет ни одного.
  - нет новых `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView, UI-кода (в T8 его нет вовсе), новых
    зависимостей; `master` не мержился.
- **Линт** (`V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`, mtime 22:59:09, `:app:lintFdroidDebug`):
  **0 errors / 289 warnings** — как в базе (0 / 289); новых предупреждений нет (новый файл кольца — чистый
  JVM без `android.*`, `java.time` не использован).
- **Сборка** `:app:assembleFdroidDebug` — **BUILD SUCCESSFUL in 37s**; APK
  `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` (33 547 981 Б, mtime 23:01:18), а также `armeabi-v7a`, `x86`, `x86_64`,
  `universal` — всё собрано (база: 33 093 032 Б, 20:12:25).
- Ядро/AAR не пересобирались, `libs.versions.toml` не трогался, новых зависимостей нет.

## §5 Отклонения от плана и решения

1. **Время — `SimpleDateFormat` в `ThreadLocal`** (а не `java.time`): оба варианта §3(г) допускались, выбран
   `SimpleDateFormat` — нет зависимости от десугаринга и нулевой риск для линта по `minSdk 24`; форматирование
   ушло в фоновый поток, так что его скорость не критична.
2. **Форматирование и скраббер — в фоновом потоке, а не в `record`.** В плане T8-1 формат описан в `record`;
   сделано так, что `record` только кладёт `Raw(ts, priority, tag, message, exc)` в очередь (R7): горячий путь
   `LogUtil` — `offer` без регулярок и аллокаций строк формата. `exc` считается сразу (`FQCN: message`), чтобы не
   удерживать `Throwable` со стектрейсом в очереди.
3. **Ротация — по «активный заполнен», а не «активный + батч > лимит»**, и батч режется по границам строк: так
   сегмент не перерастает `segmentBytes` и строки не рвутся на границе сегментов (проверяется тестом
   `testRotationShiftsSegmentsAndKeepsTotalCeiling`). Строка длиннее сегмента пишется целиком.
4. **Кольцо не пишет ничего в stdout/stderr и не зовёт `LogUtil`** (даже при ошибках I/O): только счётчик
   `ioErrors`. Причина — рекурсия и чужие тесты, которые сравнивают вывод `LogUtil` (`SubParseTelemetryTest`
   ловит `System.err`); ошибка I/O «тихая» по плану T8-1.
5. **Дополнительно к `?level=crit`:** T8-8 сделан (`LogUtil.crit` → `Log.ASSERT`, в logcat `Log.wtf` при
   `throwable`, fallback-метка `A`), так что уровень `CRIT` реально достижим.
6. **`?level` без `Content-Length`** — как в плане (chunked). Фильтр разбирает уровень по фиксированной позиции
   25 строки (`levelPriorityOfLine`); строка не нашего формата (обрывок при ротации) при фильтре пропускается.
7. **`X-Log-Dropped`** — накопительный счётчик с момента старта процесса-писателя, не сбрасывается при отчёте
   строки `LogRing dropped=` (строка показывает потери с прошлого отчёта).
8. **`tail` ограничен `MAX_TAIL_LINES = 10_000`** (больше не отдаём даже при явном запросе) — по плану «напр. ≤
   100 000»; 10 000 строк при 2–3 КБ на строку это десятки МБ, поэтому верхняя граница снижена.
9. **`X-Log-*` при пустом/неинициализированном кольце:** `200`, `Content-Length: 0`, `X-Log-Segments: 0`,
   `X-Log-Bytes: 0`, `X-Log-Dropped: 0` — ни 404, ни 500.
10. **`/stream`** добавлен отдельной веткой `path == "/stream"` (строгое равенство, а не `startsWith`, как у
    `/status`), `/log` — тоже строгое `path == "/log"`.
11. **T8-9** продублированы только безопасные строки (карантин: remarks/тег/причина; HotFix: remarks) — дампы
    `ProfileItem` по-прежнему идут только в `SmartPoolLogRingBuffer` и никуда не отдаются (Q7).

## §6 Риски и что осталось

- **R3 (межпроцессная запись):** на Linux `O_APPEND` + один `write` на кусок; на устройстве это штатный случай.
  На Windows-тестах `FileLock` работает, `rename` может не пройти при открытом файле — в коде это не ошибка
  (ротация повторится). Проверено только на JVM; на устройстве — в чек-листе этапа 3 (п. 7, 16).
- **R5:** без `fsync` теряется ≤ ~200 мс хвоста при смерти процесса; при ротации возможна потеря одного батча
  (писатель держит старый inode). Приемлемо и задокументировано.
- **R8:** 30 МБ — окно, а не «всё за всё время»: при интенсивном логировании старые записи вытесняются; видно по
  `X-Log-Segments`/`X-Log-Bytes`.
- **R6 (остаток):** ограничены только `/log` (≤ 2) — общий `newCachedThreadPool()` у `StatusServer` остался
  неограниченным (вне T8, как и планировалось). Таймаута на запись у сокета нет (как и раньше).
- **Не проверено:** ничего не проверялось на устройстве (`adb` запрещён на этапе 2) — все утверждения о
  поведении на Android (desugaring не нужен, `filesDir`, межпроцессные блокировки, объём лога) идут в этап 3.
- **Мелкое:** `SmartPoolLogRing` — `object` (синглтон на процесс), поэтому тесты обязательны к `reset()` после
  себя (`@AfterEach` сделано); в приложении `reset()` не вызывается никогда.

## §7 Чек-лист этапа 3 (отчёт 60, устройство `ca8fcf7`, `com.v2ray.ang.fdroid`)

1. Установить APK этапа 2 (`adb -s ca8fcf7 install -r`), поднять службу, пул `Overseas Auto`, подписка
   `import sub`; `adb -s ca8fcf7 forward tcp:29998 tcp:29998`.
2. `curl.exe --noproxy '*' -i http://127.0.0.1:29998/log` → `HTTP/1.1 200 OK`, `Content-Type: text/plain;
   charset=utf-8`, `Content-Length` > 0, `Connection: close`, `Cache-Control: no-store`, `X-Log-Segments/Bytes/Dropped`,
   **нет** `Access-Control-Allow-Origin`; строки вида `2026-…Z WARN SmartPool[<pid>] …`; UTF-8 (кириллица/эмодзи
   не битые).
3. В теле есть WARN и ERROR (реальные события: старт/стоп службы, `/sweep`, обновление подписки) и INFO тега
   `SmartPool` (лидер/стендби/сводка обмера).
4. `?tail=5` → ровно 5 последних строк, они же последние в полном `/log`; `Content-Length` = размеру тела.
5. `?level=error` → только `ERROR`/`CRIT`, `Transfer-Encoding: chunked` и **нет** `Content-Length`; `?level=warn`
   → `WARN`+; `?tail=3&level=warn` — комбинация.
6. Порядок oldest → newest (первая строка с самым ранним таймстампом, последняя — самая свежая).
7. Размер ≤ 30 МБ; `adb shell run-as com.v2ray.ang.fdroid ls -l files/logs/smartpool` → ≤ 5 файлов `smartpool-log-*.log`,
   суммарно ≤ 30 МБ; `X-Log-Segments` ≤ 5.
8. Кросс-процессность: в `/log` видны разные `[pid]` (UI и `:daemon`), pid `:daemon` сверен с `adb shell ps -A`.
9. `/status` не сломан (все секции и ключи: `leader/standbys/stash/cold/recruiter/pool/memory/probe/subUpdate/routing`),
   `GET /` → тот же JSON, `GET /stream` → тот же JSON, `GET /sweep` → 200 (или 409 `busy`) с прежними полями.
10. `GET /logx`, `GET /log/x` → `404 Not Found`.
11. Память/FD до и после 5 запросов `/log`: `dumpsys meminfo` (`:daemon`) и `/proc/<pid>/fd | wc -l` — без роста.
12. При выключенной службе `29998` не слушается (`connection refused`); при работе в `/proc/net/tcp` —
    `0100007F:752E` в LISTEN (только loopback); с LAN недоступно.
13. Ноль `FATAL EXCEPTION` в `adb logcat -d -s AndroidRuntime`; пул/лидер до и после те же; `EMPTY pool` 0.
14. Секретов в дампе `/log` нет: grep по `token`, `uuid`, `password`, `://…@`, `http` (URL подписки), адресам нод
    → 0 совпадений (либо только `<redacted>`/`<url>`); команду и вывод — в отчёт 60.
15. Ротация на устройстве искусственно не проверяется (покрыта JVM-тестом); подтвердить, что новые строки
    появляются с каждым событием.
16. После приёмки: `adb forward --remove-all`; приложение оставить установленным.

## §8 Состояние для следующего агента

- **HEAD:** `4a7ca0b4` (ветка `clean-core`); **коммитов нет** — все изменения этапа 2 лежат в рабочем дереве
  (`git status --short`): `M` `AngApplication.kt`, `core/CoreOutboundTlsBuilder.kt`, `smartpool/SmartPoolStatusServer.kt`,
  `smartpool/crash/SmartPoolQuarantineManager.kt`, `util/LogUtil.kt`; `??` `smartpool/log/` (1 файл),
  `test/.../smartpool/log/` (4 файла), `test/.../smartpool/SmartPoolStatusLogEndpointTest.kt`; плюс `docs/reports/59-…`,
  `docs/state/t8.md`, `tmp-agents/trace-59.md` (worklog удалён).
- **Числа:** JUnit XML — **114 наборов / 661 тест / 0 failures / 0 errors / 1 skipped** (было 109/619/0/0/1);
  линт — **0 errors / 289 warnings** (было 0 / 289, новых нет); `assembleFdroidDebug` — **BUILD SUCCESSFUL**
  (APK `v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, 33 547 981 Б, mtime 23:01:18).
- **Следующий номер — 60:** этап 3 (независимая приёмка на `ca8fcf7` по чек-листу §7), отчёт
  `docs/reports/60-t8-http-log-acceptance.md`, trace `tmp-agents/trace-60.md`.
