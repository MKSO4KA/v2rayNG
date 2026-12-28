# 38 — T4, этап 3 (повторная приёмка мини-фикса D1/D3 на `ca8fcf7`)

Приёмка **мини-фикса этапа 2 (отчёт 37)** на реальном устройстве `ca8fcf7` в установленном debug-приложении
`com.v2ray.ang.fdroid`. Ветка `clean-core`, HEAD `329e4b73`, дерево на входе чистое. **Код не правился, коммитов нет**;
только чтение, сборка, установка, прогоны на устройстве и этот отчёт. Trace: `tmp-agents/trace-38.md`.
Порог Q5: `aliveRatio ≥ 0.85` — норма, `0.5…0.85` — частично/WARN, `< 0.5` — FAIL.

---

## 1. Подготовка

### 1.1 Сборка и установка (п. 1 чек-листа)

| Шаг | Команда | Результат |
|---|---|---|
| Сборка | `.\gradlew.bat :app:assembleFdroidDebug --console=plain` (`ANDROID_HOME=E:\Android\Sdk`) | **`BUILD SUCCESSFUL in 10s`** (41 задач, 39 up-to-date — APK собран из текущего состояния `329e4b73`) |
| APK | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 33 342 722 байт, `2026-12-28 04:41:08` |
| Установка | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | **`Success`** |
| Проверка | `adb shell dumpsys package com.v2ray.ang.fdroid` | **`lastUpdateTime=2026-12-28 04:56:20`** (было `03:21:21`), `versionName=2.3.10` |

После переустановки VPN был не поднят (`tun0` отсутствовал) — служба запущена заново через UI приложения
(«Запустить службу»), профиль `Overseas Auto` и данные MMKV сохранились.

### 1.2 Свежая подписка и локальный сервер (тестовая база — одна подписка `import sub`)

- Свежий срез забран скриптом `C:\Python314\python.exe tmp-agents\check_real_sub.py`:
  `http 200`, `content-encoding: gzip`, `node lines: 298`, схемы `vless 232 · hysteria2 39 · ss 20 · trojan 5`
  + 2 служебные строки (`#profile-title`, `#announce`), `unique hosts: 216`. (только счётчики).
- Из `tmp-agents/real-sub.b64` декодирован `tmp-agents/subserve/sub.txt` (298 непустых строк, 123 917 байт),
  поднят `python -m http.server 8099 --bind 127.0.0.1`, сделан `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`.
- На устройстве в списке групп две одноимённые `import sub`: реальная (0 нод, без mimicry-токена приложение
  получает заглушку — штатно) и локальная `http://127.0.0.1:8099/sub.txt`. Дубль `raw` (D6) не мешал: после
  обновления `raw=296`, дублей нет.

### 1.3 Установленное состояние на момент старта

Группы: `Default (0)`, `import sub (0)`, `⚡ Smart Pool (0)`, `import sub (293)` (кэш прошлого среза);
выбор паков роутинга — `packs: 0, rules: 0`.

---

## 2. Вердикты по чек-листу

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Сборка/установка/свежий APK | **ПОДТВЕРЖДЕНО** | §1.1: `BUILD SUCCESSFUL in 10s`, `install -r Success`, `lastUpdateTime=2026-12-28 04:56:20` |
| 2 | **D1** — телеметрия парсера на штатном пути | **ПОДТВЕРЖДЕНО** | §3.1: в приложении (Группы → «Обновить подписки» → OK) одна строка `📋 [Sub] lines=298 uri=296 parsed=296 failed=0 schemes=vless:232,hysteria2:39,ss:20,trojan:5`; `parsed == uri`, `failed == 0`; на подписку ровно одна строка (у второй, 0 нод — одна от фолбэка, дублей нет) |
| 3а | **D3** — initial sweep укладывается в `N/12 × 2,5 с` | **ПОДТВЕРЖДЕНО** | §3.2: `📊 [Sweep] … aliveRatio=0.8 elapsedMs=16570` и повторный `aliveRatio=0.87 elapsedMs=14636` при 210 нодах (граница 43,8 с) |
| 3б | **D3** — ручной `GET /sweep` ≤ ~`N/12 × 3 с` (210 → ≤ 52,5 с) | **НЕ ПОДТВЕРЖДЕНО** | §3.2, §4: `elapsedMs=162314` при 210 нодах (**в 3,1 раза выше границы**), HTTP 200. Причина — `runBlocking` в `SmartPoolStatusServer.kt:98` сериализует пробы (фактическая параллельность 1, а не 12) |
| 4 | Single-flight `/sweep` | **ПОДТВЕРЖДЕНО** | §3.3: повторный `GET /sweep` через 4 с → **HTTP 409 `{"busy":true}`**; первый запрос завершился `200` и записал `elapsedMs=162314` |
| 5а | SP-1/F4/T1/T3 — старт пула и инварианты | **ПОДТВЕРЖДЕНО** | §3.4: `raw=296 cand=210`, `[Filter] invalid=0 dedup=239->210`, `nodes=210, inbounds=211, outbounds=213, rules=213` (**`nodes == cand`**, **`rules = cand + 3`** при `packs=0`), `EMPTY pool` — 0, `invalid filter regex` — 0, `FATAL EXCEPTION` — 0 |
| 5б | SP-1 — порты 10807/10808/29998 + `30001…3000N` | **ПОДТВЕРЖДЕНО** | §3.5: LISTEN 215 уникальных = 213 (`N+3`) + 8099 (adb reverse) + 39645 (посторонний); 30001…30210 все на месте; FD 631 |
| 5в | SP-1/F4 — сеть 10808 (socks), 10807 (socks + http), geoip | **ПОДТВЕРЖДЕНО** | §3.6: `10808 socks → 204`, `10807 socks → 204`, `10807 http → 204`; geoip: `10808 → NL`, `10807 → RU`, direct(VPN) → `NL` — разные |
| 5г | «не только лидер» | **ПОДТВЕРЖДЕНО** (косвенно, D5) | §3.7: лидер менялся между ≥4 разными портами (`30008 → 30013 → 30042 → 30008 → 300XX-Hysteria2`), стендби 8/8 с реальными `latencyMs` 159…197, Active Ring 17→24→12→9→25; прямой обход `3000X` извне даёт `no matching auth method` (D5 — не дефект) |
| 5д | `/status` (29998) | **ПОДТВЕРЖДЕНО** | §3.8: HTTP 200, валидный JSON, ключи `leader.latencyMs`, `standbys[]`, `stash`, `cold[]`, `probe`; `probe.probed == probe.total == 210` |
| 6 | Метрики T4 (`-1`, `unprobed`, known latency) | **ПОДТВЕРЖДЕНО** (с оговоркой §5) | §3.9: `probe.unprobed=0`, `probed=210`; нод с `latencyMs=-1` 16 → 12 (все — после неуспешной последней пробы), нарушений (`-1` при живой пробе) **0**; «известная задержка» 194 → 198 |
| 7 | Статика: тесты / линт / clean-core | **ПОДТВЕРЖДЕНО** | §3.10: XML **82 набора / 447 тестов / 0 failures / 0 errors / 1 skipped**; линт **`0 errors, 296 warnings`**; clean-core греп по 6 файлам **0 / 0** |
| 8 | Уборка | **ПОДТВЕРЖДЕНО** | §6: http.server остановлен, `forward/reverse --remove-all`, временные файлы удалены (trace оставлен), приложение установлено |
| — | **aliveRatio** (шкала Q5) | **FAIL на ручном `/sweep`**, норма на initial sweep | §3.2: initial sweep **0.80** и **0.87** (норма/частично), ручной `/sweep` **0.35** (< 0.5 → FAIL), `/status` между ними 0.43 → 0.11 |

---

## 3. Факты

### 3.1 D1 — телеметрия в приложении (штатный путь обновления подписки)

Обновление выполнено **в приложении**: группа «Группы» → кнопка «Обновить подписки» → диалог «Обновить подписку» → OK.
Logcat (`adb logcat -d -s SmartPool:*`, дословно, URL подписки заменён на `<redacted>`):

```
12-28 05:03:36.573 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <redacted>)
12-28 05:03:37.061 I SmartPool: 📋 [Sub] lines=1 uri=0 parsed=0 failed=0 schemes=
12-28 05:03:37.062 I SmartPool: 📋 [Подписка] Распарсено 0 узлов для группы 'import sub'
12-28 05:03:37.063 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <redacted localhost:8099>)
12-28 05:03:37.309 I SmartPool: 📋 [Sub] lines=298 uri=296 parsed=296 failed=0 schemes=vless:232,hysteria2:39,ss:20,trojan:5
12-28 05:03:37.309 I SmartPool: 📋 [Подписка] Распарсено 296 узлов для группы 'import sub'
12-28 05:03:37.575 I SmartPool: ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: f34c2e8770, Новый: 40ff278c26...
12-28 05:03:38.179 I SmartPool: [GistSync] SmartPool profiles synced from Gist rules: 3
12-28 05:03:38.181 I SmartPool: [GistSync] Blacklist patterns saved: 2
```

- **Целевая строка есть и корректна:** `lines=298 uri=296 parsed=296 failed=0 schemes=vless:232,hysteria2:39,ss:20,trojan:5`
  → `parsed == uri`, `failed == 0`. `lines=298` — 296 URI + 2 служебные строки; `uri=296` — ровно столько
  поддерживаемых схем в срезе (`298 − 2`); схемы совпадают со счётчиком `check_real_sub.py` (`232/39/20/5`).
- **Одна строка на подписку, дубля нет:** на обе подписки в логе ровно по одной строке `📋 [Sub]`. Для второй
  (реальной, 0 нод — заглушка) строка от фолбэка `parseNodesFromPayload` (`lines=1 uri=0 parsed=0 failed=0 schemes=`),
  `parseBatchConfig` при `uri == 0` промолчал (как и описано в отчёте 37 §6.1).
- Строк `📋 [Sub] parse error …` в логе **нет** (`failed == 0`).
- Секретов в строке нет: только числа и имена схем.

### 3.2 D3 — обмер (`/sweep` и initial sweep)

| Обмер | Когда | `total` | `alive` | `dead` | `unprobed` | `aliveRatio` | `elapsedMs` | Граница `N/12 × T` |
|---|---|---|---|---|---|---|---|---|
| initial sweep #1 (после старта службы) | 05:05:18 | 210 | 169 | 41 | 0 | **0.80** | **16 570** | ≤ 43 750 (2,5 с/12) — **уложился в 2,6 раза** |
| ручной `GET /sweep` | 05:10:09 | 210 | 74 | 136 | 0 | **0.35** | **162 314** | ≤ 52 500 (3,0 с/12) — **превышен в 3,1 раза** |
| initial sweep #2 (после перезапуска службы) | 05:17:36 | 210 | 182 | 28 | 0 | **0.87** | **14 636** | ≤ 43 750 — **уложился в 3,0 раза** |

Дословно из лога:

```
12-28 05:05:18.086 I SmartPool: 📊 [Sweep] total=210 alive=169 dead=41 unprobed=0 aliveRatio=0.8 elapsedMs=16570 byProtocol=hysteria2:29/35,shadowsocks:12/12,trojan:2/2,vless:126/161
12-28 05:10:09.452 I SmartPool: 📊 [Sweep] total=210 alive=74 dead=136 unprobed=0 aliveRatio=0.35 elapsedMs=162314 byProtocol=hysteria2:11/35,shadowsocks:2/12,trojan:0/2,vless:61/161
12-28 05:17:36.822 I SmartPool: 📊 [Sweep] total=210 alive=182 dead=28 unprobed=0 aliveRatio=0.87 elapsedMs=14636 byProtocol=hysteria2:35/35,shadowsocks:12/12,trojan:2/2,vless:133/161
```

Ответ ручного `GET /sweep` (HTTP 200, `curl time_total=162.338`):

```json
{"elapsedMs":162314,"total":210,"alive":74,"dead":136,"unprobed":0,"aliveRatio":0.35,
 "byProtocol":{"hysteria2":{"total":35,"alive":11,"dead":24},"shadowsocks":{"total":12,"alive":2,"dead":10},
               "trojan":{"total":2,"alive":0,"dead":2},"vless":{"total":161,"alive":61,"dead":100}},
 "byNetwork":{"grpc":{"total":20,"alive":9},"raw":{"total":5,"alive":1},"tcp":{"total":116,"alive":34},
              "ws":{"total":17,"alive":2},"xhttp":{"total":52,"alive":28}}}
```

**Почему `/sweep` долгий, хотя лимит пробы работает:** `fullSweep` (`SmartPoolProber.kt:224`) корректен —
семафор на 12, каждая проба ограничена `timeoutMs` (это подтверждают initial sweep'ы: 14,6/16,6 с вместо
118…136 с, т.е. ~0,95 с на пробу при 12 параллельных ≤ 2,5 с). Но `respondSweep` (`SmartPoolStatusServer.kt:98`)
вызывает его через `kotlinx.coroutines.runBlocking { … }`, дочерние `launch` наследуют однопоточный
`BlockingEventLoop`, а `doProbe` (`SmartPoolProber.kt:36`) — **блокирующая** функция (сокет), поэтому пробы
идут **строго последовательно**: 162 314 / 210 = **773 мс на ноду** — ровно та же средняя, что в отчёте 35
(118 720 / 150 = 791 мс). `Semaphore(12)` в этом пути не даёт параллельности (фактическая = 1).

### 3.3 Single-flight

```
GET /sweep  (первый, в фоне)  → HTTP 200 через 162,338 с, elapsedMs=162314
GET /sweep  (через 4 с)       → HTTP 409, тело: {"busy":true}
```

### 3.4 Пул: старт, инварианты

```
SmartPool: [Filter] invalid=0 dedup=239->210
SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=296 cand=210
SmartPool: [Filter] invalid=0 dedup=210->210
SmartPool: built multi-inbound config: nodes=210, inbounds=211, outbounds=213, rules=213, directSocks=socks-10807 in 277,0 ms
SmartPool: starting session for 'Overseas Auto', pool size: 210, portLimit: 256
SmartPool: prober started (interval: 20s, tolerance: 30.0ms)
⚡ [FastStart] Первый ответивший Лидер: '…Germany | TCP-2' (308ms, порт: 30008)
⚡ [FastStart] Добавлен в Standby #2: '…Germany | TCP-1' (314ms, порт: 30007)
```

- `nodes == cand` (210 == 210), **`rules = cand + 3`** (213 = 210 + 3) при `routing={"packs":0,"rules":0}`;
  `inbounds = cand + 1 = 211`, `outbounds = cand + 3 = 213`, `directSocks=socks-10807`.
- `EMPTY pool` — **0**, `invalid filter regex` — **0**, `FATAL EXCEPTION` в `logcat -d` — **0**.
- Повторный старт (05:17:19): те же числа — `raw=296 cand=210`, `nodes=210, inbounds=211, outbounds=213, rules=213`.

### 3.5 Порты (`/proc/net/tcp` + `/proc/net/tcp6`, состояние `0A`)

- LISTEN уникальных: **215** = **213** (`N + 3`: 10807, 10808, 29998 + 210 портов пула) + 8099 (`adb reverse`,
  мой тестовый сервер) + 39645 (посторонний/эфемерный слушатель).
- `10807` — есть, `10808` — есть, `29998` — есть.
- Порт пула: `30001…30210` — **все 210 присутствуют, пропусков нет** (`min=30001, max=30210`).
- FD процесса приложения (pid 19730): **631** (через `run-as com.v2ray.ang.fdroid ls /proc/19730/fd | wc -l`).

### 3.6 Сеть и geoip (в приложении, VPN активен; `tun0` поднят)

| Проверка (на устройстве, `/system/bin/curl`) | Результат |
|---|---|
| `--socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204` | **204** |
| `--socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204` | **204** |
| `-x http://127.0.0.1:10807 https://www.gstatic.com/generate_204` | **204** (HTTP на том же порту) |
| geoip через 10808 (`ip-api.com/line`) | **NL** (зарубежный) |
| geoip через 10807 | **RU** (домашний) |
| geoip напрямую (VPN) | **NL** — совпадает с 10808 |
| `--socks5-hostname 127.0.0.1:3000X` (3 порта) | `000`, `No authentication method was acceptable` — **D5**, не дефект |

### 3.7 «Не только лидер»

- Лидер менялся между разными портами: `30008` (FastStart 05:04:55) → `30013` (`/status` 05:06, 178 мс) →
  `30042` (`/status` 05:13, 143 мс) → `30008` (FastStart 05:17:20) → `Hysteria2-1 NL` (Active Ring 05:17:43, 150 мс).
- Стендби: **8/8** в обоих снимках `/status`, `latencyMs` 159…197 мс (реальные значения, не `-1`).
- Active Ring: 17 alive (05:05:01) → 24 → 12 → 9 (05:06:04); после перезапуска 17 → 25 (05:17:43) → 13 (05:18:04).
- `stash` = 0 в обоих снимках, `recruiter.worstStandbyRTT=197`, `pool.available=210`, `activeConnections=4`.

### 3.8 `/status` (29998)

- HTTP **200**, валидный JSON. Ключи верхнего уровня: `cold, leader, memory, pool, probe, recruiter, routing, standbys, stash`.
- `leader` содержит `latencyMs, port, protocol, remarks, server, failCount, isAvailable`; `standbys[]` — 8 элементов;
  `cold[]` — 201 (ключи: `port, latencyMs, probeCount, probed, lastProbeAt, failCount, cooldownRemainingSec, isAvailable, protocol, remarks, server`);
  `probe.probed == probe.total == 210`, `probe.unprobed == 0`.
- Замечание: отдельного ключа `nodes[]` в ответе нет (его и не было — ноды представлены в `cold[]`/`standbys[]`/`leader`).

### 3.9 Метрики T4

| Снимок | `probe.alive/dead` | `aliveRatio` | `probed/unprobed` | `latencyMs=-1` | «известная задержка» (`latencyMs>0`) | нарушений `-1` при живой пробе |
|---|---|---|---|---|---|---|
| `/status` #1 (~05:06) | 91 / 119 | 0.43 | 210 / 0 | 16 | 194 | **0** |
| `/status` #2 (~05:13, после sweep) | 24 / 186 | 0.11 | 210 / 0 | 12 | 198 | **0** |

- Все `latencyMs = -1` — у нод после неуспешной последней пробы (`probeCount` > 0); `probe.unprobed = 0`,
  `probed=false` в `cold[]` — 0. Нод с `latencyMs=-1` и успешной пробой — **0**.
- «Известная задержка» выросла после sweep: 194 → 198.
- **Наблюдение (не дефект кода):** `probe.aliveRatio` быстро падает после старта: 0.80 (initial #1) → 0.43 → 0.35
  (sweep) → 0.11 → после перезапуска 0.87. Похоже на «мигание»/повторные пробы фоновым пробером
  (в отчёте 35 было 171 → 153 → 105 за 5 мин). На **свежем** обновлении сразу после старта — 0.80 и 0.87.

### 3.10 Статика (пересчитано самостоятельно)

- **Юнит-тесты:** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  → **`BUILD SUCCESSFUL in 1m 25s`** (28 задач выполнено). Счёт по `app\build\test-results\testFdroidDebugUnitTest\*.xml`
  (82 файла): **82 набора / 447 тестов / 0 failures / 0 errors / 1 skipped** — совпадает с ожиданием.
- **Линт:** `.\gradlew.bat :app:lintFdroidDebug --console=plain` → **`BUILD SUCCESSFUL in 9s`** (задача
  `lintReportFdroidDebug` UP-TO-DATE, файл отчёта от 04:40:38). Последняя строка
  `app\build\reports\lint-results-fdroidDebug.txt`: **`0 errors, 296 warnings`**.
- **clean-core греп** по 6 файлам этапа 37 (`SubParseTelemetry.kt`, `SmartSubFetcher.kt`, `SmartPoolProber.kt`,
  `AngConfigBatchImporter.kt`, `AngSubscriptionUpdater.kt`, `SmartPoolStatusServer.kt`):
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** в каждом; `\.protect\(` → **0** в каждом. Итого **0 / 0**.

---

## 4. Дефекты

### D3-2 (P1, открыт) — ручной `GET /sweep` сериализован: `elapsedMs=162314` вместо ≤ 52 500

- **Файл:строка:** `smartpool/SmartPoolStatusServer.kt:98` — `kotlinx.coroutines.runBlocking { prb.fullSweep(…) }`;
  блокирующий `doProbe` — `smartpool/SmartPoolProber.kt:36` (`fun doProbe`, внутри — сокет).
- **Что происходит:** `runBlocking` даёт однопоточный `BlockingEventLoop`; дочерние `launch` внутри
  `fullSweep` (`SmartPoolProber.kt:224-240`) наследуют его, а `Semaphore(12).withPermit { doProbe(...) }`
  выполняет **блокирующий** вызов на том же потоке → все 210 проб идут по одной.
- **Числа:** 162 314 / 210 = **773 мс на ноду** (ровно как 118 720 / 150 = 791 мс в отчёте 35 — та же
  сериализация, до мини-фикса её просто не было видно за многократными таймаутами пробы).
  Тот же `fullSweep`, вызванный из `scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`
  (`SmartPoolProber.kt:65`, `runInitialSweepOnce`) — 14 636 / 16 570 мс, т.е. параллельность 12 работает.
- **Влияние:** обещание D3 «ручной `/sweep` ≤ ~`N/12 × 3 с`» не выполнено; сам лимит пробы при этом исправен.
- **Направление правки (делает этап 2, здесь не правилось):** запускать `fullSweep` на `Dispatchers.IO`
  (например `runBlocking(Dispatchers.IO) { … }` в `respondSweep`) либо сделать пробу неблокирующей.

### D4-остаток (наблюдение, не код) — `aliveRatio` падает после старта

На **свежеобновлённой** подписке сразу после старта: **0.80** (169/210) и **0.87** (182/210) — норма/частично по Q5.
Через 5–8 минут работы: `/status` 0.43 → ручной `/sweep` **0.35** (< 0.5 → FAIL по шкале Q5) → `/status` 0.11.
Набор при этом не менялся (`296` URI, `cand=210`), ядро и обмер исправны (см. §3.2, §3.6, §3.7).
Причина падения в этой приёмке не разделена (фоновый пробер `sweepColdCandidatesFairly`/рекрутёр с дефолтным
`PROBE_TIMEOUT_MS=5000`, «мигание» нод, либо деградация провайдера) — это уже за рамками мини-фикса D1/D3.

### D5 (P3, подтверждено наблюдение)

Inbound'ы пула `3000X` требуют SOCKS-логин/пароль: прямой `curl --socks5-hostname 127.0.0.1:3000X` → `000`,
`SOCKS5 communication … No authentication method was acceptable`. Не дефект (см. отчёт 35 §4 D5).

### Наблюдение N1 (P3)

`cold[]` в `/status` не содержит `lastProbeOk` (`probed, probeCount, lastProbeAt, failCount, latencyMs, …`),
поэтому правило «`latencyMs = -1` только при `probed=false` или `lastProbeOk=false`» нельзя проверить по одному
полю JSON — проверялось по совокупности (`probe.probed=210/unprobed=0`, `probed=false` в `cold[]` = 0,
нод с `-1` и живой пробой — 0).

---

## 5. Что НЕ проверено и почему

1. **Реальная подписка с полным mimicry-набором** (`UrlSchemeActivity install-sub` + токен): не проверялась —
   локальная подписка на 8099 дала ту же штатную строку телеметрии (`lines=298 uri=296 parsed=296 failed=0`),
   время приёмки ограничено. Реальная подписка без токена даёт 0 нод — там строка фолбэка
   (`lines=1 uri=0 parsed=0 failed=0 schemes=`), это тоже зафиксировано.
2. **«При 0 нод строки нет» (D1, формулировка чек-листа):** в приложении при 0 нод строка `📋 [Sub]` всё же
   появилась, но от фолбэка `SmartSubFetcher.parseNodesFromPayload`, а не от `parseBatchConfig` (он молчит при
   `uri == 0`, см. отчёт 37 §6.1). Дубля нет — на подписку ровно одна строка. Не дефект, но формулировку
   чек-листа стоит читать именно про `parseBatchConfig`.
3. **`logTelemetry=false` в фолбэке (`parseConfigViaSub`)** на устройстве не воспроизводим (путь не достижим из
   UI в этом прогоне) — покрыт юнит-тестом `SubParseTelemetryTest` (зелёный).
4. **`lastProbeOk` в `cold[]`** — поля нет в JSON (см. N1), проверка косвенная.
5. **Длительная стабильность `aliveRatio`** (30+ минут, несколько срезов подписки) — не измерялась, лимит времени
   приёмки; см. D4-остаток.

---

## 6. Итоговое состояние устройства и уборка

- Приложение **`com.v2ray.ang.fdroid`** (debug, `2.3.10`) — установлено APK этапа (`lastUpdateTime=2026-12-28 04:56:20`),
  **оставлено установленным**; release `com.v2ray.ang` не трогался.
- VPN **активен** (`tun0` поднят), профиль **`Overseas Auto`**, пул **210 нод** (`raw=296 cand=210`,
  `nodes=210, inbounds=211, outbounds=213, rules=213`, `packs=0`), обновлённый срез подписки (296 URI).
- Подписки: реальная `import sub` (0 нод — штатно) и локальная `import sub` (`127.0.0.1:8099`, 296 нод в кэше).
- Уборка: `python -m http.server 8099` остановлен; `adb -s ca8fcf7 forward --remove-all` и
  `adb -s ca8fcf7 reverse --remove-all`; удалены временные файлы (`subserve/sub.txt`, `real-sub.b64`,
  `ui.xml`, `s1.png`, `tcp.txt`, `tcp6.txt`, `status1/2.json`, `sweep1.json`, скрипты-парсеры, `worklog-38.md`);
  оставлен `tmp-agents/trace-38.md`.

---

## 7. Состояние для следующего агента

- **D1 — ИСПРАВЛЕН и ПОДТВЕРЖДЁН на устройстве:** строка `📋 [Sub] lines=298 uri=296 parsed=296 failed=0
  schemes=vless:232,hysteria2:39,ss:20,trojan:5` в logcat после обновления подписки в приложении; `parsed == uri`,
  `failed == 0`, одна строка на подписку, дублей нет, секретов нет.
- **D3 — ИСПРАВЛЕН ЧАСТИЧНО:** лимит пробы работает (initial sweep 16 570 и 14 636 мс при 210 нодах — было
  118 720…135 818 мс), но **ручной `GET /sweep` по-прежнему 162 314 мс** из-за `runBlocking` в
  `SmartPoolStatusServer.kt:98` (D3-2, фактическая параллельность 1 вместо 12). Нужна правка этапа 2
  (`runBlocking(Dispatchers.IO)` в `respondSweep`) и повторный замер `/sweep` (ожидание ≤ 52,5 с).
- **Регрессии:** SP-1/F4/T1/T3 — подтверждены (инварианты `nodes == cand`, `rules = cand + 3`, порты
  `10807/10808/29998` + `30001…30210`, `0` FATAL/EMPTY/invalid-regex, 10808/10807 socks/http → 204, geoip RU/NL,
  лидер менялся между ≥4 портами, стендби 8/8). Single-flight — 409 `{"busy":true}`.
- **Статика:** 82 набора / 447 тестов / 0 failures / 0 errors / 1 skipped; линт `0 errors, 296 warnings`;
  clean-core греп 0/0.
- **aliveRatio:** на свежем обновлении initial sweep **0.80 / 0.87**, но ручной `/sweep` дал **0.35** (< 0.5 → FAIL
  по Q5), `/status` — 0.43 → 0.11. Падение после старта не разделено (D4-остаток).
- **Вердикт по T4 в целом: T4 НЕ готово к закрытию** — D1 закрыт, D3 закрыт лишь наполовину (остаётся D3-2:
  сериализованный `/sweep`, 162 с вместо ≤ 52,5 с). После правки `respondSweep` (+ один повторный замер `/sweep`
  и `aliveRatio`) задачу можно закрывать; отдельно владельцу — вопрос «~90 % живых» (D4-остаток).
- Рекомендация оркестратору: вернуть задачу в этап 2 на одну строку `runBlocking(Dispatchers.IO)` +
  переприёмку `/sweep` в приложении (остальное уже подтверждено и повторно не требует полного цикла).


