# Отчёт 60 — T8, этап 3: независимая приёмка `GET /log` на устройстве `ca8fcf7`

Ветка `clean-core`, HEAD `05964ece` («T8 stage 2 (report 59): GET /log on 29998 over a 5 x 6 MB file ring, LogUtil hook, /stream alias»),
дерево на входе и на выходе чистое. **Код не правился, коммитов и пушей нет.** Приёмка велась по 16 пунктам §7 отчёта 59
(= §8 отчёта 58) с жёсткими правилами владельца: прогоны — только внутри приложения `com.v2ray.ang.fdroid` на `ca8fcf7`,
с пересобранным из текущего состояния APK, и «прогонять всё: ноды, пулы, диспетчер 10808, статус 29998, порты 30001+».
Тестовая база — одна подписка `import sub`.

**Итог:** 16 пунктов закрыты в приложении **`ПОДТВЕРЖДЕНО`** (пункт 13 — с оговоркой о смене лидера из-за моего же `/sweep`),
дополнительный пункт `503` тоже **`ПОДТВЕРЖДЕНО`** на устройстве. Дефектов T8 не найдено (7 наблюдений, §4).

## §1. Подготовка

- **Сборка.** Из `E:\v2rayNG\V2rayNG` с `ANDROID_HOME=E:\Android\Sdk`:
  `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 6s`, `41 actionable tasks: 41 up-to-date`.
  APK `app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, mtime **2026-12-28 23:01:18**, 33 547 981 Б:
  Gradle признал входы соответствующими HEAD `05964ece`, т.е. ставится именно текущее состояние (сборка этапа 2, пересобранная
  командой; исходники с тех пор не менялись — `git status --short` пуст).
- **Установка.** `adb -s ca8fcf7 install -r <apk>` → `Performing Streamed Install / Success`.
  `dumpsys package com.v2ray.ang.fdroid`: `versionName=2.3.10`, **`lastUpdateTime=2026-12-28 23:14:22`**
  (до установки было `2026-12-28 20:13:30` — APK `cf9f73f6` отчёта 50 заменён), `firstInstallTime=2026-12-27 19:00:41`.
- **Устройство.** `ca8fcf7` = RMX2063 (RMX2063RU, device RMX2063L1), Android 11; часы `Mon Dec 28 23:12:33 MSK 2026` (UTC+3);
  Wi-Fi `wlan0` = `192.168.1.10/24`; VPN-интерфейс `tun0` = `10.10.14.1/30` (поднят).
- **Служба и пул.** Приложение поднято `monkey -c android.intent.category.LAUNCHER`, в UI профиль `Overseas Auto`
  (первый в списке, `SMART_POOL`, `127.0.0.*** : 10808`), вкладка `import sub`. Кнопка службы — `content-desc="Запустить службу"`,
  bounds `[947,2241][997,2291]` → `input tap 972 2266`. Процессы после старта: UI `6307` (`com.v2ray.ang.fdroid`),
  `:bg` `6911`, **`:daemon` `7009`**; в `/proc/net/tcp` — **158 LISTEN** на портах `30001+` (ноды пула) и `0100007F:2A37`
  (10807). Первый лидер — `🇫🇷 🎮 ♾️ France | Hysteria2-1` (30035), с 20:24:44 — `🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2` (30049).
- **Пробросы.** `adb -s ca8fcf7 forward tcp:29998 tcp:29998`, `tcp:10808`, `tcp:10807`; временно для проверки нод —
  `tcp:39049→30049`, `39054→30054`, `39010→30010`, `39147→30147`, `39041→30041`, `39132→30132`, `39106→30106`.
  Прямой проброс `tcp:30049` на хосте не вяжется (`cannot bind 127.0.0.1:30049`, 10048 — порт занят на хосте), поэтому
  использованы локальные порты `390xx`. В конце — `adb forward --remove-all`.
- **Хост.** `curl.exe` = `C:\Program Files\Git\mingw64\bin\curl.exe`; локальный HTTP — `--noproxy '*'`, SOCKS — без него.

## §2. Вердикты по 16 пунктам §7 отчёта 59

| № | Пункт | Вердикт | Доказательство (кратко; подробно — §3) |
|---|-------|---------|------------------------------------------|
| 1 | APK этапа 2 установлен, служба и пул `Overseas Auto` подняты, `import sub`, forward 29998 | **ПОДТВЕРЖДЕНО** | `install -r` Success, `lastUpdateTime=23:14:22`, `:daemon 7009`, 158 LISTEN `30001+`, forward 29998/10808/10807 (§1) |
| 2 | `/log` → 200, `text/plain; charset=utf-8`, `Content-Length`>0, `Connection: close`, `Cache-Control: no-store`, `X-Log-*`, без CORS; формат строк; UTF-8 | **ПОДТВЕРЖДЕНО** | `HTTP/1.1 200 OK`, `Content-Length: 37991` = длине тела, `X-Log-Segments: 1`, `X-Log-Bytes: 37991`, `X-Log-Dropped: 0`, `Access-Control-Allow-Origin` отсутствует; 265 строк строго по формату (0 нарушений), 2605 символов кириллицы и 178 эмодзи декодируются как валидный UTF-8 (§3.1) |
| 3 | В теле есть WARN и ERROR (реальные события) и INFO `SmartPool` | **ПОДТВЕРЖДЕНО** | `WARN=31`, `INFO=233`, `ERROR=1`; старт/стоп службы (`WARN StartCore-VPN: tryLockStart: false / unlockStart`), `/sweep` (`INFO SmartPool … [Sweep] total=158 …`), обновление подписки (`WARN SmartPool [SubUpdate] …`, `ERROR … Failed to parse JSON string \| exc=…`), сводки обмера и смены лидера (`INFO SmartPool … active leader → …`) (§3.1) |
| 4 | `?tail=5` → ровно 5 последних строк, они же последние в полном `/log`; `Content-Length` = размеру тела | **ПОДТВЕРЖДЕНО** | 5 строк, `Content-Length: 696` = 696 Б тела, блок из 5 строк — непрерывный фрагмент полного `/log` (сверка подстрокой, совпадение `True`); времена 20:20:59.948Z…20:21:26.403Z (§3.2) |
| 5 | `?level=error` → только `ERROR`/`CRIT`, chunked, без `Content-Length`; `?level=warn` → `WARN`+; `?tail=3&level=warn` | **ПОДТВЕРЖДЕНО** | Все три ответа: `Transfer-Encoding: chunked`, `Content-Length` в заголовках нет, `X-Log-*` на месте; `?level=warn` отдал 31 WARN-строку; `?level=error` сначала пусто (ошибок ещё не было), после события — ERROR-строку; `?tail=3&level=warn` — пусто, т.к. `tail` применяется раньше фильтра (наблюдение 1, §4) (§3.2) |
| 6 | Порядок oldest → newest | **ПОДТВЕРЖДЕНО** | Массив таймстампов 265 строк строго неубывающий (`oldest->newest: True`), первая `20:16:32.338Z`, последняя `20:41:29.803Z` (§3.1) |
| 7 | Размер ≤ 30 МБ; `run-as … ls -l files/logs/smartpool` → ≤ 5 файлов ≤ 30 МБ; `X-Log-Segments` ≤ 5 | **ПОДТВЕРЖДЕНО** | `-rw------- 1 u0_a1359 u0_a1359 39844 … smartpool-log-0.log` — **1 файл, 39 844 Б** (44 КБ), `X-Log-Segments: 1`; сегментов `-1…-4` ещё нет (ротация не наступила, §3.3) |
| 8 | Кросс-процессность: разные `[pid]`, pid `:daemon` сверен с `ps -A` | **ПОДТВЕРЖДЕНО** | В `/log` 265 строк: `[7009]=235` и `[6307]=30`; `ps -A`: `6307 com.v2ray.ang.fdroid` (UI), `7009 com.v2ray.ang.fdroid:daemon` (§3.4) |
| 9 | `/status` не сломан (все 10 секций), `/`, `/stream`, `/sweep` | **ПОДТВЕРЖДЕНО** | `/status`, `/`, `/stream` → `200`, тело 61 805 Б, все секции на месте: `leader, standbys, stash, cold, recruiter, pool, memory, probe, subUpdate, routing`; `/sweep` → `200`, ключи `elapsedMs,total,alive,dead,unprobed,aliveRatio,byProtocol,byNetwork,deadByProtocol,failStages,byProtocolFail,byTrait,failMsAvg,testUrls` (§3.5) |
| 10 | `GET /logx`, `GET /log/x` → 404 | **ПОДТВЕРЖДЕНО** | `/logx` → `404`, 0 Б; `/log/x` → `404`, 0 Б (§3.5) |
| 11 | Память/FD до и после 5 запросов `/log` — без роста | **ПОДТВЕРЖДЕНО** | FD `:daemon`: **383 → 370**; `TOTAL PSS` 161 709 → 157 421 КБ, `TOTAL RSS` 267 648 → 263 816 КБ (падение, роста нет) (§3.6) |
| 12 | При выключенной службе 29998 не слушается; при работе `0100007F:752E` LISTEN; с LAN недоступно | **ПОДТВЕРЖДЕНО** | Служба остановлена кнопкой UI: в `/proc/net/tcp` и `/proc/net/tcp6` нет `752E`/`2A38`/`2A37`, `curl /log` → exit 52 «Empty reply from server» (adb-forward закрывает соединение); при работе LISTEN: `0000000000000000FFFF00000100007F:752E` (IPv4-mapped loopback) и `…FFFF00000100007F:2A38`; изнутри устройства на LAN-адрес: `toybox nc -w 3 192.168.1.10 29998` → `Connection refused`, rc=1 (§3.5) |
| 13 | Ноль `FATAL EXCEPTION`; пул/лидер до и после те же; `EMPTY pool` 0 | **ПОДТВЕРЖДЕНО с оговоркой** | `logcat -d -s AndroidRuntime \| grep 'FATAL EXCEPTION'` → **0** (в начале и в конце); `EMPTY pool` в `/log` → 0, `invalid filter regex` → 0; пул `total=158` до и после; **лидер сменился** `France Hysteria2-1 → Netherlands Hysteria2-2` — прямое следствие моего `/sweep` (в `/log` есть `INFO SmartPool[7009] … active leader → … (127.0.0.1:30049)`), не дефект (§3.4) |
| 14 | Секретов в дампе `/log` нет | **ПОДТВЕРЖДЕНО** | grep по полному дампу: `token` 0, `uuid` 0, `password` 0, `://…@` 0; `http` — 1 совпадение, и это имя протокола `HTTP-2'` (`XHTTP-2`), не URL; IPv4-совпадения 25, уникальное значение одно — `127.0.0.1`; 59 строк содержат `<url>` (скраббер URL) (§3.7) |
| 15 | Ротация искусственно не проверяется; новые строки появляются с каждым событием | **ПОДТВЕРЖДЕНО** | Ротация не имитировалась (покрыта JVM-тестом). `X-Log-Bytes`/размер файла росли на каждом событии: 7 764 → 8 971 → 13 819 → 19 722 → 37 991 → 39 844 Б; `/sweep`, обновление подписки, старт/стоп службы каждый добавили строки (§3.3) |
| 16 | `adb forward --remove-all`; приложение оставить установленным | **ПОДТВЕРЖДЕНО** | `adb -s ca8fcf7 forward --remove-all` → `forward --list` пуст; `com.v2ray.ang.fdroid` установлен (`lastUpdateTime=23:14:22`), служба работает, `tun0` поднят (§6) |
| доп | `503` на третьем конкурентном `/log` | **ПОДТВЕРЖДЕНО** | 3 раунда по 24 параллельных запроса (`?tail=10000` и без): 59×`200`, **13×`503`**; тело `503` = `log busy\n` (9 Б), `Content-Type: text/plain; charset=utf-8`, `Cache-Control: no-store`, `Connection: close` (§3.2) |

## §3. Факты

### 3.1. Заголовки и строки `/log`

`curl.exe --noproxy '*' -i http://127.0.0.1:29998/log` (замер 20:42Z, 265 строк, 37 991 Б):

```
HTTP/1.1 200 OK
Content-Type: text/plain; charset=utf-8
Cache-Control: no-store
X-Log-Segments: 1
X-Log-Bytes: 37991
X-Log-Dropped: 0
Content-Length: 37991
Connection: close
```

`Access-Control-Allow-Origin` в ответе **отсутствует** (у `/status` и `/sweep` он остался `*`). `Content-Length` = 37 991 = размер
тела побайтно; `X-Log-Bytes` = длине тела. Формат каждой строки проверен регуляркой
`^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z (INFO|WARN|ERROR|CRIT) \S+\[\d+\] .` — **265 из 265**, нарушений 0.
Тело — валидный UTF-8: 2 605 символов кириллицы и 178 эмодзи декодированы python-декодером без ошибок (в консоли PowerShell
кириллица выглядит битой из-за кодовой страницы консоли, в байтах ответа она корректна).

Выдержки (маскировано; эмодзи сохранены):

```
2026-12-28T20:16:32.338Z WARN com.v2ray.ang.fdroid[7009] StartCore-VPN: tryLockStart: false
2026-12-28T20:16:33.092Z INFO SmartPool[7009] SmartPool: active leader → '🇸🇪 ♾️ Sweden | TCP-1' (127.0.0.1:30001)
2026-12-28T20:16:33.513Z INFO SmartPool[7009] SmartPool: direct network baseline = 291ms (via <url>
2026-12-28T20:16:59.623Z INFO SmartPool[7009] 📊 [Sweep] total=158 alive=10 dead=148 unprobed=0 aliveRatio=0.06 elapsedMs=19450 byProtocol=hysteria2:3/29,shadowsocks:4/12,vless:3/117 failStages=tls:95,budget:53 byTraitTop=headerType:none=10/158
2026-12-28T20:24:44.146Z INFO SmartPool[7009] SmartPool: active leader → '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2' (127.0.0.1:30049)
2026-12-28T20:30:20.473Z INFO SmartPool[6307] 🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)
2026-12-28T20:31:19.935Z ERROR com.v2ray.ang.fdroid[6307] Failed to parse JSON string | exc=java.lang.IllegalStateException: Not a JSON Object: null
2026-12-28T20:31:20.173Z WARN SmartPool[6307] ❌ [Подписка] Не удалось получить контент для 'import sub' (цикл …
```

Уровни в дампе: `WARN=31`, `INFO=233`, `ERROR=1`, `CRIT=0`. INFO-строки тега `SmartPool` — сводки обмера, смены лидера, recruiter,
`[Sweep]`, `[SubUpdate]`; WARN — `StartCore-VPN`, `[SubUpdate]` (перебор нод, 404 на прямой tier) и `[Подписка]`; ERROR — разбор
JSON при неудачном обновлении подписки из UI.

### 3.2. `?tail`, `?level`, chunked, `503`

| Запрос | Заголовки | Тело |
|--------|-----------|------|
| `/log?tail=5` | `Content-Length: 696`, `X-Log-Bytes: 37991` (полный ring) | 5 последних строк, 696 Б |
| `/log?level=error` | `Transfer-Encoding: chunked`, **без** `Content-Length` | сначала 0 строк (ошибок не было), после события обновления подписки — 1 строка `ERROR` |
| `/log?level=warn` | chunked, без `Content-Length` | 31 строка, все `WARN`+ (4 893 Б после событий) |
| `/log?tail=3&level=warn` | chunked, без `Content-Length` | пусто: последние 3 строки кольца — `INFO`, фильтр их отбрасывает |

Сверка `?tail=5` с полным `/log`: блок из 5 строк — непрерывная подпоследовательность полного дампа (проверка подстрокой
`True`); за время между запросами кольцо выросло на новые строки (57 → 72 → 265), поэтому «последние 5» полного дампа,
взятого позже, отличаются по времени — это ожидаемо.

**`503`.** Скрипт на 24 потока, 3 раунда, URL `/log` (через запрос `?tail=10000`): `round0 {200:24}`,
`round1 {200:38, 503:10}`, `round2 {200:59, 503:13}` → **итого 59×200 и 13×503**. Образец `503`:

```
HTTP/1.1 503 Service Unavailable
Content-Type: text/plain; charset=utf-8
Cache-Control: no-store
Content-Length: 9
Connection: close

log busy
```

### 3.3. Файловое кольцо на устройстве

```
$ adb shell run-as com.v2ray.ang.fdroid ls -l files/logs/smartpool
-rw------- 1 u0_a1359 u0_a1359 39844 2026-12-28 23:43 smartpool-log-0.log
$ adb shell run-as com.v2ray.ang.fdroid du -k files/logs/smartpool
44  files/logs/smartpool
```

Один активный сегмент `smartpool-log-0.log`, 39 844 Б (44 КБ), сегментов `-1…-4` нет, `X-Log-Segments: 1`, `X-Log-Dropped: 0`.
Рост по событиям: 7 764 Б (только старт) → 8 971 → 13 819 → 19 722 (после стоп/старта службы и `/sweep`) → 37 991 → 39 844 (после
обновления подписки из UI) → 265 строк. Каждое событие добавляло строки; до потолка 30 МБ (5 × 6 МБ) кольцо не приближалось.

### 3.4. Процессы, pid'ы, пул и лидер

`ps -A` в момент приёмки:

```
u0_a1359  6307  … com.v2ray.ang.fdroid          (UI)
u0_a1359  6911  … com.v2ray.ang.fdroid:bg
u0_a1359  7009  … com.v2ray.ang.fdroid:daemon   -> сервер 29998 и пул
```

В `/log` (265 строк): `[7009]=235`, `[6307]=30`. Строки UI-процесса появились после «Обновить подписку» в UI (вкладка
`import sub` → ⋮ → «Обновить подписку»); строки `:daemon` — старт/стоп службы, `/sweep`, обмер, смены лидера. То есть хук
`LogUtil` пишет в кольцо из **обоих** процессов, а читает `:daemon`.

Пул по `/status` (20:41Z): `pool.total=158`, `available=158`, `activeConnections=2`, `baselineLatencyMs=259`;
`probe.alive=4/158` (в ходе приёмки менялось: 6 → 7 → 4 — идёт постоянный обмер); `leader` = порт `30049`
(`Netherlands | Hysteria2-2`), `standbys` = `30106, 30132`; на старте лидером был `30035` (`France | Hysteria2-1`), смена
зафиксирована в `/log` в 20:24:44 после моего `/sweep` (alive=7, elapsedMs=20401). `stash=0`, `cold=151..153`.

**Проверка «не только лидер»:**
- SOCKS-диспетчер `10808`: 5 запросов `curl --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204` →
  `204` ×5, 0.187–0.234 с; `10807` → `204` (0.250 с). В `/proc/net/tcp6` на `…2A38` (10808) висят установленные соединения
  (`01`/`06`) от процесса `11359` — диспетчер реально работает.
- Ноды `30001+`: 158 слушающих портов (`0100007F:75xx`), `/status` показывает для стендби `latencyMs` 392/423/468/583/655/869 мс
  и `lastProbeOk=true`, `/sweep` — `alive=7` по трём протоколам (hysteria2 2/29, shadowsocks 2/12, vless 3/117).
- Прямой SOCKS-заход на порт ноды из хоста (`127.0.0.1:39049→30049` и ещё 6 портов) даёт
  `curl: (7) No authentication method was acceptable` — per-node inbound'ы пула требуют логин/пароль (секреты не читаем),
  поэтому напрямую «в ноду» из хоста не зайти; работа нод подтверждается измеренными через них задержками и живым трафиком
  через 10808/10807 (§5).

### 3.5. Маршруты: `/status`, `/`, `/stream`, `/sweep`, 404 и loopback

| Запрос | Код | Размер | Примечание |
|--------|-----|--------|------------|
| `/status` | 200 | 61 805 Б | `application/json; charset=utf-8`, `Access-Control-Allow-Origin: *`, `Connection: close` |
| `/` | 200 | 61 805 Б | тот же JSON |
| `/stream` | 200 | 61 805 Б | алиас: тот же JSON (аддитивно) |
| `/sweep` | 200 | 2 920 Б | `elapsedMs, total, alive, dead, unprobed, aliveRatio, byProtocol, byNetwork, deadByProtocol, failStages, byProtocolFail, byTrait, failMsAvg, testUrls` — поля прежние (409 `busy` не наступал: обмер шёл один) |
| `/logx` | **404** | 0 Б | `HTTP/1.1 404 Not Found`, `Content-Length: 0` |
| `/log/x` | **404** | 0 Б | то же |
| `/log/` | 200 | 9 910 Б | наблюдение 2 (§4): хвостовой `/` снимается `trimEnd('/')` |

Секции `/status` (все на месте): `leader`, `standbys`, `stash`, `cold`, `recruiter`, `pool`, `memory`, `probe`, `subUpdate`,
`routing`. `/sweep` в моём прогоне: `elapsedMs=20401`, `total=158`, `alive=7`, `dead=151`, `unprobed=0`, `aliveRatio=0.04`.

**Loopback-only.** При работающей службе порт виден в `/proc/net/tcp6` как IPv4-mapped loopback:
`0000000000000000FFFF00000100007F:752E … 0A` (29998) и `…:2A38 … 0A` (10808) — т.е. привязка к `127.0.0.1`, а не к `0.0.0.0`
(в `/proc/net/tcp` строки нет, потому что Java-сокет dual-stack). Изнутри устройства на его LAN-адрес:
`adb shell 'toybox nc -w 3 192.168.1.10 29998 < /dev/null; echo rc=$?'` → `nc: connect: Connection refused`, **rc=1**.
При остановленной из UI службе в `/proc/net/tcp` и `/proc/net/tcp6` нет ни `752E`, ни `2A38`, ни `2A37`; хост-запрос
`curl.exe --noproxy '*' http://127.0.0.1:29998/log` → exit **52** «Empty reply from server» (adb-forward рвёт соединение,
когда на устройстве порт не слушается).

### 3.6. Память и дескрипторы (`:daemon`, pid 7009)

| Метрика | До 5 запросов `/log` | После 5 запросов |
|---------|----------------------|------------------|
| `run-as … ls /proc/7009/fd \| wc -l` | **383** | **370** |
| `dumpsys meminfo com.v2ray.ang.fdroid:daemon` `TOTAL PSS` | 161 709 КБ | 157 421 КБ |
| `TOTAL RSS` | 267 648 КБ | 263 816 КБ |
| `Native Heap` | 10 594 / 10 552 | — (без роста) |

Пять последовательных запросов `/log`: все `200`, тело 13 819 Б. Роста ни по FD, ни по PSS/RSS нет (обе метрики даже ниже).
Отдельно: FD 383 — это в основном сокеты 158 нод и соединения диспетчера, к `/log` они не относятся.

### 3.7. Grep секретов по полному дампу `/log` (265 строк, 37 991 Б)

Команда: `Get-Content log-final.txt -Raw` и `[regex]::Matches($t, <pattern>, 'IgnoreCase')` (файл — тело ответа `/log`,
за пределами репозитория: `tmp-agents/`).

| Шаблон | Совпадений | Что именно |
|--------|-----------|------------|
| `token` | **0** | — |
| `uuid` | **0** | — |
| `password` | **0** | — |
| `://[^\s]*@` (userinfo в URL) | **0** | — |
| `http` | 1 | `HTTP-2'` — имя протокола `XHTTP-2'`, не URL |
| `\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}\b` | 25 | уникальное значение одно — **`127.0.0.1`** (порты нод на loopback) |
| `<url>` (сработал скраббер) | 59 строк | URL обмера заменён на `<url>` |

Больше в дампе ничего секретного не встречается: ни адресов серверов нод, ни URL подписки, ни токенов. Полный дамп в отчёт не
копируется. `SmartPoolLogRingBuffer` (дампы конфигов) по HTTP не отдаётся — в `/log` его нет.

### 3.8. Статика (перепроверено на HEAD `05964ece`)

- **JUnit.** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --console=plain` → `BUILD SUCCESSFUL in 2m 7s`
  (`28 actionable tasks: 28 executed`), XML перезаписан 2026-12-28 23:39. Свод по
  `app\build\test-results\testFdroidDebugUnitTest\*.xml`: **114 наборов / 661 тест / 0 failures / 0 errors / 1 skipped** —
  совпадает с отчётом 59.
- **Линт.** `.\gradlew.bat :app:lintFdroidDebug` → `BUILD SUCCESSFUL in 4s` (отчёт `lint-results-fdroidDebug.txt` от этапа 2,
  mtime 22:59:09; исходники с тех пор не менялись). Строка сводки: **`0 errors, 289 warnings`** — как в базе (289).
- **Clean-core, по ДОБАВЛЕННЫМ строкам кода** (`git diff 4a7ca0b4..HEAD -- '*.kt' '*.xml' '*.gradle*'`, только `+`-строки),
  шаблон `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`:
  **0 совпадений**; `println(` и `.protect(` в добавленных строках — **0 совпадений**.
  (В документах — `docs/reports/59-t8-http-log-impl.md`, `docs/state/t8.md` — эти слова встречаются, но это текст отчёта, не код.)
- **Унаследованное (было в HEAD, этапом не добавлялось), если грепать файлы целиком:**
  - `core/CoreOutboundTlsBuilder.kt:69` — `else LogUtil.w("V2rayConfigManager", "Invalid finalMask JSON, keeping previously generated finalmask")`
    (строка предсуществовала, не менялась);
  - `util/LogUtil.kt:70` (`Log.println`), `:90` (`System.err.println`), `:93` (`println`) — JVM-fallback из HEAD.
  Итого: в **добавленных** строках нарушений clean-core **0**; единственное «попадание» при грепе файлов целиком —
  унаследованный тег `"V2rayConfigManager"`.

## §4. Дефекты

**Дефектов T8 не найдено.** Наблюдения (не блокеры, решения — на усмотрение владельца/следующего этапа):

1. **`?tail=N` применяется раньше `?level=`.** `?tail=3&level=warn` отдаёт пустое тело, если последние 3 строки кольца —
   `INFO` (в `respondLog` сначала `readTail(tail, level)`). Это согласуется с планом (`tail` = хвост кольца, затем фильтр),
   но при чтении «дай 3 последних WARN» поведение неочевидно; можно либо описать в документации, либо фильтровать до `tail`.
2. **`/log/` (со слешем) → 200.** Путь нормализуется `substringBefore('?').trimEnd('/')`, поэтому `/log/` равен `/log`;
   `/logx` и `/log/x` корректно 404. На безопасность не влияет.
3. **Косметика скраббера.** В строке `SmartPool: direct network baseline = 291ms (via <url>` теряется закрывающая скобка —
   шаблон URL захватывает её вместе с адресом. Секрета не утекает.
4. **`503` не несёт `X-Log-*`** (уходит через `writeText`) — соответствует плану, просто фиксирую как факт.
5. **Обновление подписки на устройстве не удалось** (вне T8): прямой tier вернул 404, затем `WARN [Подписка] Не удалось
   получить контент для 'import sub'` и `ERROR … Not a JSON Object: null`; при этом подписка цела (234 профиля в UI, пул 158
   нод). Тот же путь дал реальные WARN/ERROR в `/log` (пункт 3 чек-листа).
6. **Смена лидера во время приёмки** (`France | Hysteria2-1` → `Netherlands | Hysteria2-2`) — следствие моего `/sweep`;
   `pool.total=158` до и после.
7. **Хост-порты `30049` и др. уже заняты** (`adb forward tcp:30049 tcp:30049` → `cannot bind 127.0.0.1:30049`, 10048);
   для проверки нод использованы локальные `390xx` → `tcp:300xx`.

## §5. Что НЕ ПРОВЕРЕНО и почему

- **Ротация сегментов (6 МБ × 5) на устройстве** — по плану не имитируется (покрыта `SmartPoolLogRingFileTest` с
  уменьшенными лимитами); кольцо выросло только до 39 844 Б.
- **Пустое/неинициализированное кольцо → `200`, `Content-Length: 0`, нулевые `X-Log-*`** — на устройстве не воспроизвести без
  чистой установки и запуска службы до первого лога; покрыто `SmartPoolStatusLogEndpointTest`.
- **`?level=crit` и `?level=info`** — на устройстве не проверялись: событий `CRIT` не было (`LogUtil.crit` не вызывался),
  `?level=info` отдельно не запрашивался; фильтр уровней покрыт JVM-тестами (`?level=warn`, `?level=error` проверены живьём).
- **T8-9 (строки карантина и HotFix в `LogUtil.w`)** — в `/log` таких строк не появилось: за приёмку не было ни карантина нод,
  ни HotFix-события.
- **Прямой SOCKS-заход в отдельную ноду** (порт `30001+` из хоста) — per-node inbound требует логин/пароль
  (`curl: (7) No authentication method was acceptable`), секреты не читаем; работа нод подтверждена косвенно: измеренные по ним
  `latencyMs`/`lastProbeOk` в `/status`, `alive=7` в `/sweep`, живой трафик через 10808/10807.
- **Ровно 2 одновременных `/log` + третий** — проверено «в среднем»: при 24 параллельных 59 запросов получили `200`
  (значит, обслуживание одновременно идёт), 13 — `503`; поштучный счёт «активных ровно два» на устройстве не снимался.

## §6. Состояние устройства и уборка

- `adb -s ca8fcf7 forward --remove-all` → `adb forward --list` пуст (пробросы 29998/10808/10807 и временные `390xx` сняты).
- Приложение оставлено установленным: `com.v2ray.ang.fdroid`, `versionName=2.3.10`, `lastUpdateTime=2026-12-28 23:14:22`.
- Служба работает (`:daemon 7009`, `:bg 6911`, UI `6307`), `tun0` поднят (`10.10.14.1/30`), `tun0`-соединение живое;
  пул `Overseas Auto` — 158 нод, лидер `30049` (`Netherlands | Hysteria2-2`), стендби `30106`, `30132`.
- Файлы кольца: `files/logs/smartpool/smartpool-log-0.log` (39 844 Б). `EMPTY pool` 0, `invalid filter regex` 0,
  `FATAL EXCEPTION` 0.
- Временные файлы приёмки — в игнорируемом `E:\v2rayNG\tmp-agents\` (`trace-60.md`, дампы `log-*.txt`, `tcp4-*.txt`, `t4.txt`,
  `t6.txt`, `ui1.xml`, `ui2.xml`, `status2.json`, `status3.json`, `sweep.txt`); хелперы — `E:\MobileBrowser\tmp-agents\`
  (`conc60.py`, `conc60b.py`, `checklog60.py`). Worklog не создавался / удалять нечего.

## §7. Состояние для следующего агента

- **T8 можно закрывать.** Все 16 пунктов §7 отчёта 59 — `ПОДТВЕРЖДЕНО` на устройстве `ca8fcf7` внутри приложения
  (пункт 13 — с оговоркой о смене лидера из-за `/sweep`), дополнительный пункт `503` — `ПОДТВЕРЖДЕНО` (13 × 503 из 72 при
  24 параллельных, тело `log busy`). Дефектов T8 нет; 7 наблюдений в §4 — не блокирующие.
- Статика перепроверена на HEAD: 114/661/0/0/1, линт 0 errors / 289 warnings, clean-core по добавленным строкам — 0,
  унаследованное — тег `"V2rayConfigManager"` (`CoreOutboundTlsBuilder.kt:69`) и три `println(` в `LogUtil.kt:70,90,93`.
- Открытые хвосты (если владелец захочет): семантика `?tail&level` (наблюдение 1); косметика скраббера (наблюдение 3);
  несостоявшееся обновление подписки на устройстве (наблюдение 5) — к T8 не относится.
- Следующий номер отчёта — **61**. Ветка `clean-core`, HEAD `05964ece` (не менялся), в дереве — только
  `docs/reports/60-t8-http-log-acceptance.md` и `docs/state/t8.md`.
