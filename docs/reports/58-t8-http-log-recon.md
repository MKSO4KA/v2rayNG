# 58 — этап 1 T8: текстовый лог по HTTP через кольцевой буфер (разведка + план)

**Дата:** 2026-12-28. **Репозиторий:** `E:\v2rayNG`, ветка `clean-core` @ **`ffabcd02`**, дерево на входе чистое.
**Роль:** этап 1 (только чтение); **код не правился, `gradle`/`make`/`adb` не запускались, коммитов и пушей не было**.
**Артефакты:** этот отчёт, trace — `tmp-agents/trace-58.md`, state — `docs/state/t8.md`.
Секреты (URL подписки, токены, UUID, адреса нод) в отчёте не приводятся — `<redacted>`.

## §1 Цель и ограничения

**Слова владельца (дословно):**

> «И еще одну идею передай. **На каком-то порте, как 29998, только другой, или сделать полноценно путь на том же
> порте, типа stream это то, что сейчас там показывается а именно лидеры стенбаи и т.д. и log там текстовый лог,
> полностью тот, что можно было бы смотреть. Типа лог за всё время до 30мб наверное. Типа warning и crit и error.**»

**Разложение на требования:**

| # | Требование | Как понято |
|---|---|---|
| R1 | текстовый лог по HTTP | `GET /log` (или отдельный порт) отдаёт `text/plain; charset=utf-8`, строки читаемы человеком/`curl` |
| R2 | либо отдельный порт (как 29998), либо путь на том же порте | владелец допускает оба; `stream` = то, что сейчас отдаётся на 29998 (`/status`: лидеры, стендби, stash, cold, pool, probe, subUpdate) |
| R3 | «полностью тот, что можно было бы смотреть… за всё время до 30 МБ» | не только хвост: кольцевой буфер ~30 МБ, oldest → newest, «всё, что было» в пределах лимита |
| R4 | «warning и crit и error» | в кольцо попадают предупреждения/ошибки (и критическое), а не DEBUG-шум |
| R5 | не сломать существующее | `/status`, `/sweep`, порты, правила, существующие фильтры `LogUtil` — без изменений |

**Ограничения clean-core (проверено по `AGENTS.md` и backlog/U1):** нельзя добавлять `res/layout/*.xml`, `*Binding`,
`BaseActivity`, адаптеры RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
`POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, подстроку `DIAG` (в т.ч. в комментариях и логах),
`VpnService.protect()`; UI — только Compose; `master` целиком не мержить; новые зависимости не добавлять без
крайней нужды. **T8 не требует ни одного из запрещённых элементов** (сервер — чистый `ServerSocket` на loopback,
UI в этой задаче нет вовсе).

## §2 Что уже есть в коде

### 2.1 `smartpool/SmartPoolStatusServer.kt` — ручной HTTP на `ServerSocket`

| Что | Где | Деталь |
|---|---|---|
| порт по умолчанию | `SmartPoolConstants.kt:8` | `STATUS_PORT = 29998` (рядом: `DISPATCHER_PORT=10808`, `BASE_POOL_PORT=30001`, `RADAR_PORT=29999`) |
| привязка | `SmartPoolStatusServer.kt:43` | `ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))` — **только loopback**, backlog 50 |
| пул потоков | `:22` | `Executors.newCachedThreadPool()` — без ограничения числа потоков (существующий риск) |
| accept-цикл | `:39-54` | один поток `listenLoop()`, на клиента `pool.execute { handleClient(client) }`; ошибка сокета → `LogUtil.w` (`:51`) |
| таймаут чтения | `:58` | `client.soTimeout = 2000` (только на чтение запроса; на запись таймаута нет) |
| разбор запроса | `:60-62` | читается **только первая строка** (`BufferedReader`, US_ASCII), путь = `reqLine.split(" ")[1].substringBefore('?').trimEnd('/').ifBlank { "/" }`; заголовки не читаются |
| маршруты | `:64-74` | `GET ` && path == `/sweep` → `respondSweep` (`:66`); `reqLine.startsWith("GET /status")` или `startsWith("GET / ")` → `writeJson(out, 200, "OK", buildStatusJson())` (`:67`); всё прочее → `HTTP/1.1 404 Not Found`, `Content-Length: 0`, `Connection: close` (`:69-73`) |
| ответ JSON | `:80-89` | `Content-Type: application/json; charset=utf-8`, `Access-Control-Allow-Origin: *`, `Content-Length`, `Connection: close`; заголовки ASCII + тело UTF-8, `flush()` |
| `/sweep` | `:92-101` | 503 `{"error":"prober_unavailable"}` без пробера, 409 `{"busy":true}` при идущем обмере, 200 — JSON обмера |
| `/status` | `:117-210` | `leader`, `standbys`, `stash`, `cold`, `recruiter`, `pool`, `memory`, `probe`, `subUpdate` (+`routing`, если задан `routingSummary`, `:26`, `:209`); в выдаче есть `server` (адрес ноды) и `remarks` — **loopback-only, так уже было** |
| исключения клиента | `:76-78` | `catch (_: Exception) { }` — молча; `finally` закрывает сокет |
| путей `/log`, `/stream` | — | **сейчас нет**; `/log` попадёт в ветку `else` → 404 |

**Кто и в каком процессе стартует сервер.** `SmartPoolManager.kt:287` создаёт `SmartPoolStatusServer(bal, rec,
prober = prb)`, `:288` заполняет `routingSummary`, `:289` сохраняет в `statusServer`; `start()` вызывается:
в `SmartPoolManager.kt:296` (ветка `autoStart`) и — боевой путь — в `onCoreStarted()` (`SmartPoolManager.kt:221`,
`statusServer?.start()`), тогда как `onCoreStarting()` (`:204-213`) вызывает `startSession(..., autoStart = false)`
осознанно (ядро ещё не слушает 30001+). Останов — `stop()` (`:346-347`). Вызовы из `core/CoreServiceManager.kt`:
`:92` `onCoreStarting`, `:102` `onCoreStarted`, `:125` `SmartPoolManager.stop()`. Цепочка службы — `CoreVpnService` /
`CoreProxyOnlyService` с `android:process=":daemon"` (`AndroidManifest.xml:180`, `:198`), значит **`SmartPoolStatusServer`
живёт в процессе `:daemon`**. Прочие процессы манифеста: `CoreTestService` и `SubscriptionUpdateService` — `:tasks`
(`:209`, `:220`), `QSTileService` — `:daemon` (`:244`), `RemoteWorkManagerService` — `:bg` (`:268`), UI — основной
процесс. Приложение — `AngApplication` (`AndroidManifest.xml:56`, `AngApplication.kt:14`), `onCreate` инициализирует
`MmkvManager.initialize(this)`, `SettingsManager.initApp(this)`.

### 2.2 `util/LogUtil.kt` (98 строк) — единственная точка логирования приложения

- `:11` `DEFAULT_LEVEL = "warning"`; `:13-15` `CACHE_UNSET = Int.MIN_VALUE`, `@Volatile cachedMinPriority`.
- `:17-27` `parsePriority`: `verbose→VERBOSE`, `debug→DEBUG`, `info→INFO`, `warn|warning→WARN`, `error→ERROR`,
  `none|off→Int.MAX_VALUE`, иначе `WARN`.
- `:30-32` `refreshLogLevel()` — перечитать `MmkvManager.decodeSettingsString(AppConfig.PREF_LOGLEVEL, DEFAULT_LEVEL)`;
  `:34-49` `minPriority()` — ленивый кэш под `synchronized(this)`.
- `:52-56` `isEnabled(priority, tag)`:
  - `:53` `if (priority < Log.INFO && !BuildConfig.DEBUG) return false` (в release DEBUG/VERBOSE отсекаются всегда);
  - `:54` `if (tag == "SmartPool") return priority >= Log.INFO` — **тег `SmartPool` пишется с уровня INFO независимо
    от настройки**;
  - `:55` иначе `priority >= minPriority()`.
- `:58-88` `log(priority, tag, message, throwable)`: после `isEnabled` — `runCatching { … android.util.Log … }`
  (`Log.println` / `Log.e`/`Log.w`/`Log.i`/`Log.d`/`Log.v`); если `Log` бросил (JVM-тесты, где `android.util.Log`
  — заглушка и кидает «not mocked»), падение проглатывается и строка печатается в `System.err` / `System.out`
  (`:79-87`) — **на этом построены существующие тесты** (напр. `SubParseTelemetryTest` ловит `System.err`).
- `:90-98` публичный API: `d/i/w/e` — по два перегруза (с `throwable` и без), тег по умолчанию `AppConfig.TAG`.
- **Файловой записи, кольца, хука-наблюдателя в `LogUtil` нет.** Всего в `app/src/main` — **263** вызова
  `LogUtil.*`: `w` — 58, `e` — 91, `i` — 102, `d` — 12; из них под тегом `SmartPool`: INFO — **30**, WARN/ERROR — **15**
  (плюс лог-ламбды `SubUpdateCascade.kt:27-28`, `SubUpdateViaNodes.kt:26-27`).

**Что пишется сейчас (примеры, без секретов):** WARN — `SmartPoolStatusServer.kt:51` «StatusServer socket error»,
`SmartPoolDispatcher.kt:54` «Dispatcher server socket error», `SmartPoolProber.kt:328` «📊 [Sweep] initial sweep
failed: …», `SmartPoolManager.kt:318` «SmartPool: snapshot publish failed: …», `SmartEphemeralPoolRunner.kt:75/122/162`
(«порты заняты», «конфиг пуст», «получить не удалось»), `SmartSubFetcher.kt:215` / `AngConfigBatchImporter.kt:77`
(parse error); ERROR — `SmartPoolSubAutoUpdater.kt:70` («Сбой в цикле автообновления»),
`SmartPoolDispatcher.kt:54`, `SmartEphemeralPoolRunner.kt:165`, `AutoGroupRulesViewModel.kt:225`,
`SettingsActivity.kt:61,64`; INFO тега `SmartPool` — лидер/стендби (`SmartPoolProber.kt:130,133,226,365`),
старт/стоп (`SmartPoolManager.kt:244,248,262,352`, `SmartPoolProber.kt:98,185`), сводка обмера (`SmartPoolProber.kt:312`
— одна строка ≤ 400 символов), телеметрия `SubUpdate`/`Sub` (`SubUpdateCascade`, `SubUpdateViaNodes`, `SubParseTelemetry:59`).
Объёма «сотни строк на пробу» в коде **не видно**: проба на ноду не логируется, обмер даёт 1 INFO-строку,
цикл обновления — до ~24 WARN-строк. То есть 30 МБ — это длинный горизонт (сутки и более), а не «на один свип».

### 2.3 `smartpool/crash/SmartPoolLogRingBuffer.kt` — существующее кольцо, **непригодное для /log**

- `:11` `MAX_LOG_CHARS = 44_000` (≈44 КБ!), `:12` `MAX_WINDOW_MS = 60_000L`; `:20` `ArrayDeque<LogEntry>`;
  `:27-40` `log(msg)` — префикс `[HH:mm:ss.SSS]` (`SimpleDateFormat` под `synchronized(dateFormat)`, `:29`) и вытеснение
  с головы, пока `currentChars > MAX_LOG_CHARS` (`:36`); `:43` `getRecentLogs(windowMs)`, `:50` `getAllBufferedLogs()`,
  `:54` `clear()`.
- **Только память процесса** (object; `:daemon` — свой, UI — свой), **только 44 КБ**, не 30 МБ.
- **Содержимое — с секретами:** `SmartPoolDryRunValidator.kt:54` пишет `JsonUtil.toJsonPretty(badNode)` —
  полный дамп `ProfileItem`, где есть `server`, `serverPort` (`dto/entities/ProfileItem.kt:16-17`), `password` (`:19`),
  `username` (`:22`), `publicKey` (`:50`), `shortId` (`:51`), `sni` (`:42`); `:55` — текст ошибки валидации Xray;
  `:115` весь буфер шифруется (`AgeEncryption`) и уходит в `CrashReportPayload` (GitHub-issue).
  Прочее содержимое безопасно: `SmartPoolQuarantineManager.kt:20,44` (remarks + тег + причина),
  `CoreOutboundTlsBuilder.kt:18` (hotfix-строка про `allowInsecure`).
- **Вывод:** отдавать `SmartPoolLogRingBuffer` по HTTP как есть **нельзя** (утечка паролей/ключей нод), и он не
  тянет 30 МБ. Кольцо для `/log` нужно **своё**, заполняемое хуком из `LogUtil` — там только то, что и так пишется
  в logcat, без дампов конфигов нод.

### 2.4 Файловые пути, настройки уровня, просмотрщик логов

- Файлы приложения: MMKV — `handler/MmkvManager.kt:53` (`filesDir/mmkv`); `TProxyService.kt:50`
  (`filesDir/hev-socks5-tunnel.yaml`); `CrashReportUploader.kt:82` (`filesDir/crashlogs/crash_*.json` — спул
  отчётов, содержит зашифрованные логи). Других файловых логов **нет**; вызовов `logcat -d` в коде **нет**.
- Уровень: `AppConfig.PREF_LOGLEVEL = "pref_core_loglevel"` (`AppConfig.kt:58`); читают `util/LogUtil.kt:31,45` и
  `core/CoreConfigManager.kt:52,83` (уровень журнала Xray); значения — `res/values/arrays.xml:93-98`
  (`debug/info/warning/error/none`). **Экрана настроек уровня в clean-core нет** (Compose-UI `ui/settings/**` его не
  содержит; строка `title_core_loglevel` осталась в ресурсах, `SettingsActivity.kt` про уровень не знает) → на
  устройстве значение берётся из MMKV, дефолт `warning`.
- **Просмотрщика логов в UI нет** — ни экрана, ни пункта меню.
- Межпроцессный образец для подражания: `smartpool/SubUpdateSharedState.kt` — `MMKV.mmkvWithID("SMARTPOOL_SUB_UPDATE",
  MMKV.MULTI_PROCESS_MODE)` (`:110`), интерфейс `SubUpdateSharedStore` + `installStore()`/`reset()` (`:127`, `:131`) —
  сиам для JVM-тестов, TTL/heartbeat. Для 30 МБ этот приём категорически не подходит (MMKV держит файл в памяти и
  переписывает его целиком при росте) — годится только для счётчиков/метаданных.

## §3 Варианты дизайна и рекомендация

### (а) Отдельный порт vs путь `/log` на 29998

| Критерий | Отдельный порт (напр. 29997) | Путь `/log` на 29998 |
|---|---|---|
| Новый сокет/FD и accept-цикл | да (второй `ServerSocket`, второй пул потоков) | нет |
| `adb forward` / приёмка / firewall | новый порт в инструкциях и проверках | уже используется `29998` |
| Риск конфликта портов | рядом `RADAR_PORT=29999`, `BASE_POOL_PORT=30001+`, `30000` в `CrashReportUploader` | нет |
| Совместимость | `/status`, `/sweep` не трогаются | надо добавить **одну ветку** в `when` (`:64-74`); проверил: `/log` не матчится ни `startsWith("GET /status")`, ни `path == "/sweep"`, ни `startsWith("GET / ")` → существующие ветки остаются как есть |
| Слова владельца | «на каком-то порте, как 29998, только другой» | «или сделать полноценно путь на том же порте» |

**Рекомендация: путь `GET /log` на том же порте `29998`.** Новый порт не даёт ничего (loopback-only в обоих
случаях), но добавляет второй сокет, вторую константу, второй цикл и лишний шаг в приёмке. Владелец прямо допускает
путь. Дополнительно (аддитивно, P1): `GET /stream` как алиас того же JSON, что отдаёт `/status` — владелец назвал
нынешнее содержимое «stream»; `startsWith("GET /status")` при этом не меняется. `/status` и `/` остаются как есть.

### (б) Где хранить 30 МБ

| Вариант | Плюсы | Минусы | Вердикт |
|---|---|---|---|
| Кольцо в памяти процесса (`:daemon`) на 30 МБ | быстро, просто | 30 МБ UTF-8 → порядка 60+ МБ Java-heap (`String` = UTF-16); `:daemon` и так держит ядро, 160+ нод, пулы сокетов; риск OOM на устройствах с малым heap; **теряется при смерти `:daemon`**; видит только свой процесс (логи UI/`:bg`/`:tasks` не попадут) | **нет** |
| Файловое кольцо в app-private: `filesDir/logs/smartpool/` | 30 МБ на диске — дёшево; пишут **все** процессы (общий UID и `filesDir`); переживает смерть `:daemon` и рестарт; читает `:daemon` при `/log` | нужна ротация и аккуратность на межпроцессной записи; 30 МБ диска | **да** |
| Гибрид (RAM-хвост + файлы) | `?tail=N` без диска | два источника правды, лишний код | нет (не нужен: `tail` читается с конца файла) |
| `MULTI_PROCESS` MMKV | образец есть (`SubUpdateSharedState.kt:110`) | MMKV переписывает файл целиком, держит его в памяти; 30 МБ — категорически нет | нет |

**Рекомендация: файловое кольцо.** Каталог `File(context.filesDir, "logs/smartpool")` (не `crashlogs`, не `mmkv`).
Сегменты: **`SEGMENT_BYTES = 6 * 1024 * 1024` (6 МБ), `SEGMENT_COUNT = 5` → суммарно ≤ 30 МБ**.
Имена: `smartpool-log-0.log` — активный (самый свежий), `…-1.log` … `…-4.log` — старше; при превышении размера
активного: `4` удаляется, `3→4`, `2→3`, `1→2`, `0→1`, создаётся новый `0`. Чтение `/log`: сегменты от самого старого
(`…-4`) к активному (`…-0`), **oldest → newest**. Константы — в самом кольце (не в `SmartPoolConstants`: там порты
и лимиты пула; но при желании `LOG_DIR_NAME` там же — на усмотрение этапа 2).

### (в) Какие уровни кладём в кольцо

Факты: в Android `Log` уровни `VERBOSE 2 / DEBUG 3 / INFO 4 / WARN 5 / ERROR 6 / ASSERT 7`; в `LogUtil` API только
`d/i/w/e` (`util/LogUtil.kt:90-98`), `Log.ASSERT` в коде **не вызывается нигде** (grep: 0). Слова владельца —
«warning и crit и error».

**Рекомендация:**
1. **Хук ставится в `LogUtil.log()` после `isEnabled(...)`** — значит в кольцо попадает ровно то, что прошло бы в
   logcat при текущих настройках (никаких новых фильтров, существующее поведение `isEnabled` не трогаем).
2. **Порог записи в кольцо:** `priority >= Log.WARN || (tag == "SmartPool" && priority >= Log.INFO)`.
   Почему так: (i) владелец просит warning/critical/error — DEBUG/VERBOSE-шум не нужен (в DEBUG-сборке
   `LogUtil` пропускает `d`, но в кольцо их не пишем); (ii) **без INFO тега `SmartPool` кольцо почти пустое**: все
   полезные строки пула (лидер, стендби, сводка обмера `SmartPoolProber.kt:312`, телеметрия `SubUpdate`) — это INFO
   (30 вызовов), и `LogUtil.kt:54` и так пишет их всегда; без них `/log` не покажет «то, что можно было бы смотреть».
3. **«crit»:** трактуем `Log.ASSERT` (7) как `CRIT` в тексте строки; `?level=crit` = «ASSERT и выше». Опционально
   (P2, `T8-8`) добавить `LogUtil.crit(tag, message)` = `log(Log.ASSERT, …)` — тогда «critical» реально появится в
   логе наравне с WARN/ERROR. В этапе 2 (P0) `crit` без нового API просто не встречается в выводе, но парсер
   `?level=crit` уже принимается.
4. **`?level=` при чтении** (P1): `warn` (WARN+), `error` (ERROR+), `crit` (ASSERT+), `info`/`all` (всё, что есть).
   Неизвестное значение — игнорировать (как «без фильтра»), не 400: ручной `curl` не должен спотыкаться.

### (г) Формат строки, HTTP-контракт, лимиты

**Одна запись = одна строка** (обязательно: иначе `tail`/`level`/`since` не разобрать):

```
2026-12-28T18:35:54.123Z WARN SmartPool[4123] StatusServer socket error | exc=java.net.SocketException: closed
```

- время: ISO-8601 UTC с миллисекундами, фиксированная ширина (лексикографически сортируется); `java.time` в проекте
  не используется (grep: 0), но `isCoreLibraryDesugaringEnabled = true` (`app/build.gradle.kts:72`, `minSdk 24`) —
  допустимы оба варианта; для единообразия с существующим `SmartPoolLogRingBuffer.kt:23-25` рекомендую
  `SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)` c `timeZone = TimeZone.getTimeZone("UTC")` под
  `synchronized` (или `java.time.Instant.ofEpochMilli(...)` — потоко-безопасно и без лока; выбор за этапом 2);
- уровень — словом: `VERBOSE|DEBUG|INFO|WARN|ERROR|CRIT`;
- тег — как есть (пробелы → `_`), затем `[pid]` (`android.os.Process.myPid()`, в JVM-тестах — инъектируемо) —
  чтобы в одном `/log` различать процессы UI / `:daemon` / `:bg` / `:tasks`;
- сообщение: `\r`/`\n` заменяются на `␤` (или пробел), длина обрезается до **`MAX_MESSAGE_CHARS = 2000`** с
  суффиксом `…(+N)`;
- `throwable` — в ту же строку хвостом ` | exc=<FQCN>: <message>` (без стектрейса; стек — это то, что раздувает лог).

**HTTP-контракт `/log`:**

| Запрос | Ответ |
|---|---|
| `GET /log` | `200 OK`, `Content-Type: text/plain; charset=utf-8`, `Content-Length: <сумма размеров сегментов>`, `Connection: close`, `Cache-Control: no-store`, `X-Log-Segments: k`, `X-Log-Bytes: N`; тело — сегменты oldest→newest, потоково (буфер 64 КБ), **без сборки 30 МБ в памяти** |
| `GET /log?tail=N` | последние `N` строк (чтение с конца активного файла `RandomAccessFile`/скан назад по 64 КБ, при нехватке — предыдущий сегмент); `Content-Length` считается по собранному хвосту (N ограничить, напр. ≤ 100 000) |
| `GET /log?level=warn|error|crit|info` | фильтр по уровню при чтении; тело — `Transfer-Encoding: chunked` (размер заранее неизвестен), `Content-Length` не ставится |
| `GET /log?tail=N&level=...` | комбинация допустима |
| `POST /log`, `GET /logx`, `GET /log/other` | как сейчас: `404 Not Found` (`:69-73`) |
| кольцо пустое/не инициализировано | `200 OK`, `Content-Length: 0` (без тела) — не 404/500 |

- `Access-Control-Allow-Origin` на `/log` **не ставим** (в отличие от `writeJson`, `:84`): браузеру текстовый лог
  читать незачем, а заголовок расширяет доступ.
- `?since=` (фильтр по времени) — **не делать в этапе 2** (лексикографический отсев по ISO-таймстампу возможен
  позже, P2): `tail` + `level` закрывают практический сценарий; меньше кода и тестов.
- Порядок — всегда oldest → newest (как в логе).
- Совместимость с `reqLine`-разбором: `path` уже отрезан от query (`:62`) — `?tail=`/`?level=` надо разобрать из
  `reqLine` заново (`reqLine.split(" ")[1].substringAfter('?', "")`).

### (д) Безопасность

- **Только `127.0.0.1`** — как у 29998 (`:43`), новых интерфейсов не появляется. Важно понимать: loopback на Android
  доступен **любому приложению на устройстве** (не только нашему) — так уже устроены `/status` и `/sweep`;
  поэтому единственная настоящая защита — «в логе нет секретов».
- **Не отдавать `SmartPoolLogRingBuffer` как есть** — там дампы `ProfileItem` с `password`/`username`/`publicKey`/
  `shortId` (`SmartPoolDryRunValidator.kt:54`, `dto/entities/ProfileItem.kt:16-22,50-51`). В `/log` идут только
  строки, прошедшие `LogUtil` (то же, что в logcat) — эти дампы в `LogUtil` не попадают.
- **Скраббер в хуке** (P1, дёшево, только для строк, идущих в файл): `://user:pass@` → `://<redacted>@`;
  `(?i)(token|key|password|passwd|secret|uuid|auth|authorization)=\S+` → `$1=<redacted>`;
  `(?i)bearer\s+\S+` → `Bearer <redacted>`; `/([A-Za-z0-9+/=]{24,})` → `/<redacted>`; `https?://\S+` → `<url>`
  (URL подписки). Плюс JVM-тест на каждое правило. Существующие строки `LogUtil` уже не содержат секретов
  (правило репозитория), скраббер — страховка от будущих.
- `SmartPoolLogRingBuffer` (дампам) и `SmartPoolLogRing` (наш файловый) — **разные объекты с явными именами**, чтобы
  никто их не перепутал.
- **DoS запроса `/log`:** ответ до 30 МБ, `soTimeout` (`:58`) действует только на чтение запроса, на запись
  таймаута нет; пул `newCachedThreadPool()` (`:22`) не ограничен. Меры: (i) `AtomicInteger` активных `/log`
  ≤ 2, иначе `503` текстом `log busy`; (ii) предел ответа = размер кольца (≤ 30 МБ) — больше не отдаём никогда;
  (iii) только `GET`; (iv) писать в сокет порциями и прекращать при `IOException`; (v) при заданном `level` —
  chunked. Ограничение потоков пула целиком — вне T8 (существующий риск, отметить, не трогать).
- Логи **не** должны дублировать URL подписки; телеметрия `SubUpdate` уже без URL/токенов (отчёты 51/56).

### (е) Влияние: CPU, диск, память, ротация

- Диск: ≤ 30 МБ в `filesDir/logs/smartpool`; ротация раз в 6 МБ (не чаще, чем набрался сегмент).
- Запись: **не на вызывающем потоке в файл** — `ArrayBlockingQueue(1024)` + один демон-поток на процесс:
  `offer()` (без блокировки), батч-флаш каждые 200 мс или 16 КБ, `FileOutputStream(active, append = true)` открыть→
  записать→закрыть за батч (2–3 syscall на батч), **`fsync` не делать** (потеря ≤ ~200 мс хвоста при смерти
  процесса — приемлемо). Очередь переполнена → счётчик `dropped`, при следующем батче строка
  `WARN LogRing[pid] dropped=N` (не чаще раза в 5 с). Любая ошибка I/O — один раз `WARN` в logcat и выключить
  файл-кольцо до следующего батча; **никогда не пробрасывать исключение в `LogUtil`**.
- CPU: форматирование строки (десятки в секунду в пике) — единицы микросекунд; в `LogUtil.log` добавляется 3–5
  инструкций и `offer`.
- Чтение `/log`: 30 МБ с диска в loopback-сокет — ~0,1–0,5 с, память O(буфер 64 КБ); `level`-фильтр — построчный
  разбор, тоже O(1) память.
- Пул не страдает: строки пула — те же, что уже идут в `LogUtil` → `android.util.Log` (тот же объём).

### (ж) Кросс-процессность

- **Пишут:** все процессы (`UI`, `:daemon`, `:tasks`, `:bg`) — хук в `LogUtil`; каталог `filesDir/logs/smartpool`
  один на приложение (общий UID). Хранилище ставится один раз в `AngApplication.onCreate()` (`AngApplication.kt:38`)
  — этот `onCreate` выполняется в каждом процессе; до установки и в JVM-тестах — no-op (по образцу
  `SubUpdateSharedState.installStore`, `MmkvManager.isInitialized`).
- **Читает:** `SmartPoolStatusServer` в `:daemon` (`SmartPoolManager.kt:287`, `CoreServiceManager.kt:102`).
- **Запись из нескольких процессов:** `O_APPEND` + один `write` на батч; на Linux offset обновляется атомарно,
  байты одного `write` не вклиниваются в чужой (при батче ≤ 64 КБ). Этого достаточно; файловая блокировка нужна
  только на ротацию: `FileChannel.lock()` на `logs/smartpool/.rotate.lock`; не взялась — ротацию пропустить
  (повторим на следующем батче). Гонка «писатель держит старый inode после rename» теряет максимум один батч —
  фиксируем как риск R5.
- **Результат:** `GET /log` показывает лог **всех процессов** с `[pid]` — это шире, чем «только `:daemon`», и
  соответствует «полностью тот, что можно было бы смотреть» (в logcat видны все процессы).

## §4 План этапа 2

Порядок — P0 (без них нет T8) → P1 (нужно для удобства/безопасности) → P2 (по желанию).

| # | Приоритет | Файлы | Что сделать | Ожидаемое поведение |
|---|---|---|---|---|
| **T8-1** | P0 | `smartpool/log/SmartPoolLogRing.kt` (новый) | Кольцо файлов: `SEGMENT_BYTES = 6 МБ`, `SEGMENT_COUNT = 5`, `TOTAL_BYTES = 30 МБ`; `init(dir: File)`; `record(priority: Int, tag: String, message: String, throwable: Throwable?)`; чистые функции `formatLine(tsMs, priority, tag, pid, message, throwable)` (уровень словом, `MAX_MESSAGE_CHARS = 2000`, `\r\n`→`␤`, `exc=FQCN: msg`), `levelOf(priority)`, `parseLevelFilter(raw)`, `redact(text)`; очередь `ArrayBlockingQueue(1024)` + демон-поток, батч-флаш 200 мс/16 КБ, без `fsync`; ротация `0→1→…→4` под `FileLock`; `read(level, sink)` (oldest→newest потоково) и `readTail(n, sink)`; `install(dir)`/`reset()` для тестов | Пишут все процессы, читает `:daemon`; при ошибке I/O — тихо, приложение не падает; в JVM-тестах каталог — `@TempDir` |
| **T8-2** | P0 | `util/LogUtil.kt` | В `log()` (`:58`) **после** `if (!isEnabled(...)) return` добавить `SmartPoolLogRing.record(priority, tag, message, throwable)` под условием `priority >= Log.WARN \|\| (tag == "SmartPool" && priority >= Log.INFO)`; сигнатуры `d/i/w/e` и `isEnabled` не менять | В кольцо попадают ровно WARN/ERROR всех тегов + INFO тега `SmartPool`; DEBUG в release и так отсечён `:53`; поведение logcat не меняется |
| **T8-3** | P0 | `AngApplication.kt` (`onCreate`, `:38`) | `SmartPoolLogRing.init(File(filesDir, "logs/smartpool"))` в `runCatching` (или ленивый init через `AngApplication.application`) | Кольцо поднято в каждом процессе с первого лога; до init — no-op |
| **T8-4** | P0 | `smartpool/SmartPoolStatusServer.kt` | В `when` (`:64-74`) новая ветка: `GET ` && `path == "/log"` → `respondLog(out, query)`; разбор query из `reqLine` (`tail`, `level`); заголовки `Content-Type: text/plain; charset=utf-8`, `Content-Length` (или `Transfer-Encoding: chunked` при фильтре), `Connection: close`, `Cache-Control: no-store`, `X-Log-Segments`, `X-Log-Bytes`; **без** `Access-Control-Allow-Origin`; `AtomicInteger` активных `/log` ≤ 2 → `503` `log busy`; потоковая отдача буфером 64 КБ; `/status`, `/`, `/sweep`, 404 — без изменений | `curl http://127.0.0.1:29998/log` (после `adb forward`) отдаёт текст; `/status` и `/sweep` побайтно те же |
| **T8-5** | P1 | `smartpool/SmartPoolStatusServer.kt` | Алиас: `GET /stream` → тот же `writeJson(out, 200, "OK", buildStatusJson())`, что `/status` (аддитивно) | Владелец получает «stream» и «log» на одном порте, `/status` не тронут |
| **T8-6** | P1 | `smartpool/log/SmartPoolLogRing.kt` | Скраббер `redact()` (5 правил из §3(д)) применяется к сообщению до записи; тест на каждое правило | В кольце нет URL подписки/токенов/UUID, даже если кто-то залогирует их в будущем |
| **T8-7** | P1 | `smartpool/log/SmartPoolLogRing.kt`, `SmartPoolStatusServer.kt` | Телеметрия потерь/состояния: `X-Log-Dropped` (счётчик уроненной очереди) и при потерях строка `WARN SmartPool[pid] LogRing dropped=N` не чаще раза в 5 с | Видно, терялись ли строки; в `/log` нет содержимого лога в метаданных |
| **T8-8** | P2 | `util/LogUtil.kt` | `fun crit(tag: String = AppConfig.TAG, message: String)` → `log(Log.ASSERT, tag, message)` (+ перегруз с throwable); `?level=crit` = ASSERT+ | «critical» появляется в логе как отдельный уровень, если владелец захочет звать `LogUtil.crit` |
| **T8-9** | P2 | `smartpool/crash/SmartPoolQuarantineManager.kt:20,44`, `core/CoreOutboundTlsBuilder.kt:18` | Продублировать безопасные строки (карантин узла, hotfix `allowInsecure`) в `LogUtil.w(SmartPoolConstants.TAG, ...)` — наряду с `SmartPoolLogRingBuffer` | Эти события видны в `/log`; дампы конфигов по-прежнему только в `SmartPoolLogRingBuffer` и никуда не отдаются |
| **T8-10** | P0 | `V2rayNG/app/src/test/java/com/v2ray/ang/**` | Тесты `SmartPoolLogRingFormatTest`, `SmartPoolLogRingFileTest`, `SmartPoolLogRingRedactTest`, `SmartPoolStatusLogEndpointTest`, `SmartPoolLogUtilHookTest` (см. §7) | JVM-наборы зелёные, база 109/619 → +5 наборов; реальные 30 МБ в тестах не пишутся (лимиты параметризованы) |
| **T8-11** | P1 | `docs/state/t8.md` | По завершении этапа 2 дописать секцию «Этап 2 (отчёт 59)»: что сделано, числа XML, что не проверено | Состояние читается следующим агентом |

**Отклонения/риски плана:** (i) `SimpleDateFormat` или `Instant` — на выбор этапа 2 (оба описаны в §3(г));
(ii) `?since=` сознательно не делаем; (iii) ограничение пула потоков `StatusServer` — не в T8; (iv) `LogUtil.crit` и
дубли карантина — P2: если объём работы этапа 2 велик, их можно отложить, T8 закрывается без них.

## §5 Инварианты — что не должно измениться

- **`/status` и `/sweep`:** все существующие ключи JSON (включая `leader`/`standbys`/`stash`/`cold`/`recruiter`/`pool`/
  `memory`/`probe`/`subUpdate`, `routing` при заданном `routingSummary`), коды ответов (`200`; `503`
  `{"error":"prober_unavailable"}`; `409` `{"busy":true}`), заголовки `writeJson` и порядок полей — без изменений;
  `GET /` по-прежнему отдаёт `/status`. Проверяется существующими наборами: `SmartPoolStatusProbeSectionTest`,
  `SmartPoolStatusSubUpdateSnapshotTest`, `SmartPoolStatusFailStageTest`, `SmartPoolSweepParallelTest`.
- **Порты:** `10807` (socks direct), `10808` (`DISPATCHER_PORT`), `29998` (`STATUS_PORT`), `29999` (`RADAR_PORT`),
  `30001+` (`BASE_POOL_PORT + i`) — **новых портов T8 не вводит**; `SmartPoolConstants` порты не меняются.
- **Роутинг пула:** `rules = cand + 3` при `packs=0`; порядок правил `socks-10807` (индекс 0) → блоклист → ноды →
  паки → `PRIVATE_IP_LIST` — T8 не касается ни `SmartPoolConfigBuilder`, ни `SmartPoolRoutingPlan`.
- **SP-1 / F4 / T1 / T3 / T4 / U1 / T6:** поведение не меняется; `SubUpdateSharedState` и его MMKV-файл
  `SMARTPOOL_SUB_UPDATE`, снимки `pool`/`core`/`cycle`, TTL 90 с/heartbeat 25 с — не трогаем.
- **`LogUtil` для существующих тегов:** `DEFAULT_LEVEL = "warning"` (`LogUtil.kt:11`), `parsePriority` (`:17-27`),
  фильтр `priority < INFO && !DEBUG → false` (`:53`), правило `tag == "SmartPool" → priority >= INFO` (`:54`),
  `cachedMinPriority`/`refreshLogLevel()` (`:30-49`), поведение fallback в `System.err`/`System.out` (`:79-87`) —
  всё остаётся; хук — только «tee» после `isEnabled`, он не может ничего отфильтровать дополнительно к `LogUtil`.
- **Отсутствие секретов:** в `/log` не попадают URL подписки, токены, UUID, адреса нод/ключи; `SmartPoolLogRingBuffer`
  с `JsonUtil.toJsonPretty(badNode)` (`SmartPoolDryRunValidator.kt:54`) по HTTP **не отдаётся**.
- **JSON-контракты** `SubUpdate`, `SmartPoolProbeStats`, `SubUpdateCycleRegistry` — не меняются; новые поля в `/status`
  не добавляются.
- **Clean-core запреты:** в изменённых файлах grep по `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|
  V2rayConfigManager|V2RayServiceManager|DIAG` → 0; никаких `VpnService.protect()`, новых зависимостей и XML-лейаутов;
  `master` не мержится.
- **`LogUtil` не бросает исключений** наружу и не блокирует вызывающего (`offer()` в очередь).

## §6 Риски

| # | Риск | Оценка | Мера |
|---|---|---|---|
| **R1** | Память: попытка держать 30 МБ в куче `:daemon` → OOM при 160+ нодах | высокая, если делать в памяти | R1 закрыт выбором файлового кольца (§3(б)); в памяти — только очередь ≤ ~256 КБ и буфер 64 КБ |
| **R2** | Диск: 30 МБ в app-private + спулы `crashlogs` | низкая, но контролируемо | жёсткий потолок `SEGMENT_COUNT × SEGMENT_BYTES = 30 МБ`; ротация удаляет старейший сегмент |
| **R3** | Гонка записи из 4 процессов (`UI`, `:daemon`, `:tasks`, `:bg`) | средняя | `O_APPEND` + один `write` на батч ≤ 64 КБ; ротация только под `FileLock`; при неудаче — пропуск ротации |
| **R4** | Секреты в логе (URL подписки/токены/UUID/конфиги нод) | высокая по последствиям | `/log` читает только `LogUtil`-хук; `SmartPoolLogRingBuffer` не отдаём; скраббер `redact()` (T8-6) + тесты; loopback доступен любому приложению на устройстве — считать `/log` публичным внутри устройства |
| **R5** | Потеря строк при ротации/смерти процесса: писатель держит inode после `rename`; без `fsync` теряется хвост батча (≤ ~200 мс) | низкая | один батч максимум; ротация раз в 6 МБ; `fsync` сознательно нет (производительность) |
| **R6** | DoS: `GET /log` на 30 МБ через неограниченный `newCachedThreadPool()` (`:22`) и сокет без таймаута на запись | средняя | лимит 2 одновременных `/log` → `503 log busy`; ответ ≤ 30 МБ; прерывание при `IOException`; `AutoCloseable`-поток; общий лимит пула — вне T8 |
| **R7** | Рост CPU на запись: форматирование + I/O в горячем пути `LogUtil.log` (вызывается из пробера/диспетчера) | низкая | `offer()` в очередь без блокировки; форматирование — в фоновом потоке (или дешёвое в `record`); батч-флаш |
| **R8** | Объём лога: 30 МБ «за всё время» — на самом деле окно; при интенсивном логировании старые записи вытесняются | ожидаемо | это и есть кольцо; в ответе `X-Log-Segments`/`X-Log-Bytes`; предупреждение в отчёте этапа 2 |
| **R9** | `DIAG`-запрет: подстрока в комментариях/логах/именах | — | в плане нет ни одного идентификатора с `DIAG`; перед сдачей grep по изменённым файлам → 0 |
| **R10** | Совместимость `writeJson`/`when`-маршрута: `/log` перехватит чужие пути (`/logx`, `/log/`) | низкая | условие строго `path == "/log"` (после `trimEnd('/')`), `/log/x` и `/logx` остаются 404 |
| **R11** | JVM-тесты: `android.util.Log`/`android.os.Process`/`filesDir` недоступны → падение тестов | средняя | `record()` и `pid` инъектируемы; `record` — no-op до `init`; тесты дают `@TempDir` и `pid = 1`; существующий `runCatching` в `LogUtil.kt:61` не ломается |
| **R12** | `tail`/`level` читают файл, пока идёт ротация → `FileNotFoundException` | низкая | `runCatching` в `respondLog`, ответ просто обрывается; `Connection: close` уже стоит |
| **R13** | Двойное логирование: строка пишется и в logcat, и в файл; в DEBUG-сборке `d`-строки тоже валятся в `LogUtil`, но в кольцо не идут | низкая | условие записи `priority >= WARN \|\| (tag == "SmartPool" && priority >= INFO)` |

## §7 План проверки

**База на входе (снято из `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`, пересчитано
`tmp-agents/count58.py`):** **109 наборов / 619 тестов / 0 failures / 0 errors / 1 skipped**; тестовых файлов
`*Test.kt` — 109 (в `smartpool/` — 60); линтер (`V2rayNG/app/build/reports/lint-results-fdroidDebug.txt`) —
**0 errors / 289 warnings**; APK собран **20:12:25** (`v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, 33 093 032 Б).

**Ожидания этапа 2 (JVM, JUnit 5, без реальных 30 МБ — лимиты параметризованы):**

| Набор (новый) | Что проверяет |
|---|---|
| `SmartPoolLogRingFormatTest` | `formatLine`: ISO-8601 UTC c миллисекундами; уровень словом (`INFO/WARN/ERROR/CRIT`); тег + `[pid]`; `\r\n` схлопываются в одну строку; обрезка сообщения до 2000 с суффиксом; `exc=FQCN: msg`; стабильная ширина таймстампа; `parseLevelFilter("warn"/"error"/"crit"/"info"/"мусор")` |
| `SmartPoolLogRingRedactTest` | `redact`: `://user:pass@` → `<redacted>`; `token=`/`key=`/`password=`/`uuid=`; `Bearer …`; `https://…` → `<url>`; обычный текст не меняется |
| `SmartPoolLogRingFileTest` | На `@TempDir` с **уменьшенными** константами (напр. `segmentBytes = 4096`, `segmentCount = 3`): запись N строк; ротация (появляются `…-1`, `…-2`, старейший удалён); суммарный размер ≤ `segmentCount × segmentBytes`; `read` отдаёт oldest→newest; `readTail(n)` — ровно последние `n` (в т.ч. когда они в разных сегментах); `read(level=error)` фильтрует; `dropped`-счётчик при переполнении очереди; `record` без `init` — no-op; после `reset()` — снова no-op; ошибка I/O (каталог = файл) не бросает исключение |
| `SmartPoolStatusLogEndpointTest` | Реальный `ServerSocket` на свободном порту (как `SmartPoolSweepParallelTest.kt:69`, `ServerSocket(0, 1, 127.0.0.1)`): `GET /log` → `200`, `Content-Type: text/plain; charset=utf-8`, `Content-Length` = сумме сегментов, тело oldest→newest; `?tail=2` → две последние строки; `?level=error` → только ERROR (chunked, без `Content-Length`); `GET /status` → прежний JSON (все секции на месте), `GET /` → тот же JSON; `GET /sweep` → как раньше (409/503/200); `GET /logx` и `GET /log/x` → `404`; `/log` не содержит `Access-Control-Allow-Origin`; второе одновременное `/log` при занятом флаге → `503` (проверяется через инъектируемый лимит) |
| `SmartPoolLogUtilHookTest` | С инъектированным кольцом-приёмником (сиам `installForTests`) и подменённым `minPriority`: `LogUtil.w("Tag", "m")` → запись с уровнем `WARN`; `LogUtil.e(...)` → `ERROR`; `LogUtil.i(SmartPoolConstants.TAG, ...)` → запись `INFO` **независимо** от `PREF_LOGLEVEL`; `LogUtil.i("Other", ...)` при `warning` → записи нет; `LogUtil.d("Tag", ...)` при `PREF_LOGLEVEL=debug` и `BuildConfig.DEBUG=false` → записи нет; исключение в приёмнике не ломает `LogUtil` и не меняет вывод в `System.err` |

**Ожидаемые числа этапа 2:** 109 → **114 наборов**, 619 → **~638–650 тестов**, 0 failures / 0 errors / 1 skipped;
линт — 0 errors (warnings не растут существенно: новый файл без Android-зависимостей); `BUILD SUCCESSFUL`.

## §8 Чек-лист этапа 3 (устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

Установка debug-APK этапа 2 (`adb -s ca8fcf7 install -r`), служба поднята, пул `Overseas Auto` / подписка
`import sub`; `adb -s ca8fcf7 forward tcp:29998 tcp:29998`.

1. `curl -i http://127.0.0.1:29998/log` → `HTTP/1.1 200 OK`, `Content-Type: text/plain; charset=utf-8`,
   `Content-Length` > 0, `Connection: close`, **нет** `Access-Control-Allow-Origin`; тело — строки вида
   `2026-12-28T…Z WARN SmartPool[<pid>] …`; UTF-8 (кириллица/эмодзи не битые).
2. В теле есть **WARN** и **ERROR** (сделать реальное событие: остановить/поднять службу, `/sweep`,
   обновление подписки; `LogUtil.i(SmartPoolConstants.TAG, …)` даёт INFO — они тоже видны).
3. `tail`: `curl -s "http://127.0.0.1:29998/log?tail=5"` → ровно 5 последних строк, они же последние в полном `curl /log`.
4. `level`: `curl -s "http://127.0.0.1:29998/log?level=error"` → только `ERROR` (и `CRIT`), остальных уровней нет;
   `?level=warn` → `WARN`+`ERROR`; ответ идёт chunked (нет `Content-Length`), размер меньше полного.
5. `?tail=3&level=warn` — комбинация работает.
6. Порядок oldest → newest: первая строка `/log` имеет самый ранний таймстамп, последняя — самый свежий
   (проверить `Get-Content -TotalCount 1` / `-Tail 1` на сохранённом дампе).
7. Размер ответа `/log` ≤ 30 МБ (`Content-Length` = сумме сегментов; `adb -s ca8fcf7 shell run-as com.v2ray.ang.fdroid
   ls -l files/logs/smartpool` → ≤ 5 файлов, суммарно ≤ 30 МБ).
8. **Кросс-процессность:** в `/log` видны строки с разными `[pid]` — из `:daemon` (пул/ядро) и из UI-процесса
   (например, действие в настройках/обновление подписки), если UI что-то залогировал уровня WARN+; как минимум pid
   `:daemon` совпадает с pid процесса из `adb shell ps -A | findstr ang`.
9. `/status` не сломан: `curl -s http://127.0.0.1:29998/status` → те же секции (`leader`, `standbys`, `stash`, `cold`,
   `recruiter`, `pool`, `memory`, `probe`, `subUpdate`, `routing`), `pool.total` = размер пула, лидер и стендби те же;
   `curl -s http://127.0.0.1:29998/` → тот же JSON; `curl -s http://127.0.0.1:29998/sweep` → 200 (или 409 «busy» при
   идущем обмере), содержит `elapsedMs/total/alive/dead/unprobed/byProtocol/failStages/byTrait`.
10. `GET /logx`, `GET /log/x` → `404 Not Found` (маршрут не перехватывает лишнее).
11. Память/FD до и после: `adb shell dumpsys meminfo com.v2ray.ang.fdroid` (процесс `:daemon`) и
    `/proc/<pid>/fd | wc -l` до запроса и после 5 запросов `/log`: прирост heap ≤ ~1 МБ, FD не растут
    (потоки/файлы закрываются).
12. При выключенной службе порт не слушается: остановить службу → `curl` к `29998` → connection refused;
    `adb shell "cat /proc/net/tcp | findstr 752E"` (29998 = 0x752E) — пусто; после `/log` во время работы службы —
    `0100007F:752E` в состоянии LISTEN (только `127.0.0.1`).
13. **Loopback only:** с другого интерфейса недоступно — IP устройства + `:29998` (с ноутбука через LAN) →
    connection refused; в `/proc/net/tcp` адрес только `0100007F`.
14. **Секретов нет:** в дампе `/log` grep по `token`, `uuid`, `subscription`-URL (`http`), `password`, `://…@`,
    адресам нод — 0 совпадений (либо только `<redacted>`); вывести `grep`-команду и её вывод в отчёт.
15. **Ноль `FATAL EXCEPTION`** в `adb logcat -d -s AndroidRuntime`; 0 `SmartPool`-ошибок, 0 `EMPTY pool`,
    0 `invalid filter regex`; штампы пула до/после те же (`pool.total`, лидер).
16. Ротация: искусственно не проверять 30 МБ на устройстве (это JVM-тест T8-10); на устройстве подтвердить
    `X-Log-Segments` ≤ 5 и что новые строки появляются с каждым событием.
17. После приёмки: `adb forward --remove-all`; приложение оставить установленным; в отчёт этапа 3 — выводы команд.

## §9 Открытые вопросы (с рекомендацией)

| # | Вопрос | Рекомендация | Почему |
|---|---|---|---|
| Q1 | Порт или путь? | **путь `/log` на 29998** (+ алиас `/stream` → `/status`, T8-5) | один сокет/один порт; все существующие маршруты нетронуты; владелец допускает оба (§3(а)) |
| Q2 | Какие уровни в кольце? | **`priority >= WARN` для всех тегов + `INFO` тега `SmartPool`**; `AP`-фильтр `?level=` при чтении; `crit` = `Log.ASSERT` (P2: `LogUtil.crit`) | владелец просит warning/crit/error; без INFO `SmartPool` `/log` был бы пустым (30 из 30 полезных строк пула — INFO); `Log.ASSERT` в коде сейчас никто не зовёт |
| Q3 | Нужны ли параметры запроса? | **да, минимальный набор: `?tail=N`, `?level=…`**; `?since=` и прочее — нет | `tail` — «что сейчас», `level` — «только ошибки»; остальное не оправдывает кода/тестов |
| Q4 | Хранить ли INFO тега `SmartPool`? | **да** | это лидер/стендби/sweep/subUpdate-телеметрия — именно «то, что можно было бы смотреть»; объём умеренный (1 строка на обмер, десятки на цикл) |
| Q5 | 30 МБ — в памяти или файлах? | **в файлах** `filesDir/logs/smartpool` (5 × 6 МБ), 30 МБ потолок; в памяти только очередь и буферы | 30 МБ в Java-heap `:daemon` — OOM-риск; файлы видят все процессы и переживают смерть `:daemon` |
| Q6 | Кто пишет в кольцо? | **все процессы** через хук в `LogUtil.log` (после `isEnabled`), инициализация — `AngApplication.onCreate` | «полный лог» = то же, что в logcat (все процессы); иначе `/log` = только `:daemon` и неполон |
| Q7 | Отдавать ли `SmartPoolLogRingBuffer` (существующее кольцо)? | **нет, никогда** | содержит дампы `ProfileItem` с паролями/ключами (`SmartPoolDryRunValidator.kt:54`) |
| Q8 | Нужен ли скраббер секретов? | **да, дешёвый (T8-6)** | loopback доступен любому приложению на устройстве; страховка от будущих логов |
| Q9 | Нужен ли `LogUtil.crit`? | **P2, по желанию владельца** | «critical» как отдельный уровень; без него T8 закрывается |
| Q10 | Ограничивать ли конкурентные `/log`? | **да, ≤ 2, иначе 503** | 30 МБ через неограниченный cached-pool; существующий риск пула — вне T8 |

## §10 Состояние для следующего агента

- **Что сделано (этап 1 T8, отчёт 58):** разведка кода и процессов, разбор `SmartPoolStatusServer`/`LogUtil`/
  `SmartPoolLogRingBuffer`/`SmartPoolConstants`/`SubUpdateSharedState`/манифеста; решение по дизайну (§3) и
  план этапа 2 (§4, пункты `T8-1 … T8-11`), инварианты (§5), риски R1–R13 (§6), план JVM-тестов (§7),
  чек-лист устройства (§8), открытые вопросы Q1–Q10 с рекомендациями (§9).
- **Код не менялся.** HEAD `ffabcd02` (ветка `clean-core`), дерево чистое; коммитов/пушей нет.
- **Следующие номера:** **этап 2 — отчёт 59** (`docs/reports/59-t8-http-log-impl.md`, реализация по §4 + §7,
  состояние в `docs/state/t8.md`, trace `tmp-agents/trace-59.md`), **этап 3 — отчёт 60**
  (независимая приёмка на `ca8fcf7` по §8, trace `tmp-agents/trace-60.md`).
- **Артефакты:** `docs/reports/58-t8-http-log-recon.md` (этот файл), `docs/state/t8.md`, `tmp-agents/trace-58.md`
  (не удалять), `tmp-agents/count58.py` (пересчёт XML; лежит в игнорируемом `tmp-agents/`).
- **Ключевые файлы для этапа 2:** `smartpool/SmartPoolStatusServer.kt` (`:22` пул, `:43` сокет, `:58` soTimeout,
  `:62` разбор пути, `:64-74` маршруты, `:80-89` `writeJson`), `util/LogUtil.kt` (`:52-56` `isEnabled`, `:58-88`
  `log`, `:90-98` API), `AngApplication.kt` (`onCreate`), `smartpool/SmartPoolConstants.kt` (`TAG = "SmartPool"`).
- **Чего не проверено (честно):** ничего не запускалось (по роли этапа 1) — числа тестов/линта взяты из
  `build/`-артефактов (XML 109/619/0/0/1, lint 0 errors / 289 warnings, APK 20:12:25), а не из нового прогона;
  фактический объём строк `WARN+` на устройстве за сутки не измерялся (оценка — по 263 вызовам `LogUtil` и частоте
  обмеров/циклов в отчётах 50/56/57); `java.time` vs `SimpleDateFormat` оставлено на выбор этапа 2.

