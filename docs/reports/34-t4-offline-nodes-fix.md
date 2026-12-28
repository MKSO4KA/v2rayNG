# 34 — T4, этап 2: офлайн-ноды — счётчики проб, `/sweep`, телеметрия парсера

Задача T4 (владелец, дословно):

> нет, не должны быть офлайн, это как типа вопрос. если множество нод офлайн, более 50%, то такого
> точно быть не должно, провайдер обновляет сервера и ноды очень часто по идее. и там 90% должно
> быть живых, если у нас не так, значит где-то в парсинге сбой.

Этап 2 по плану отчёта 33 §4 (`T4-1…T4-7`), решения оркестратора по Q1…Q5 выполнены как приказ.
Ветка `clean-core`, HEAD `bc46a415`, дерево на входе чистое. Только Kotlin в
`V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/**` + 5 новых юнит-наборов в `app/src/test/...`.
Устройство `ca8fcf7` не трогалось (ни одного adb-вызова), коммит не делался.
Trace: `tmp-agents/trace-34.md`.

---

## 1. Что изменено (файлы, функции, сигнатуры)

| # | Файл | Что |
|---|---|---|
| T4-1 | `smartpool/SmartPoolBalancer.kt` (`SmartNodeState`) | Новые поля состояния: `var probeCount: Int = 0`, `var lastProbeAt: Long = 0`, `var lastProbeOk: Boolean = false`; метод `fun markProbe(rtt: Long)` — инкремент счётчика, `lastProbeAt = System.currentTimeMillis()`, `lastProbeOk = rtt > 0`. Дефолты сохраняют прежнее поведение: `latencyMs <= 0` по-прежнему даёт `effectiveRTT() == Long.MAX_VALUE`. |
| T4-2 | `smartpool/SmartPoolProber.kt` | `markProbe(rtt)` вызывается в `fastArrivalRace` (после `doProbe(port, 1500)`), `probeActiveRing`, `sweepColdCandidatesFairly`, а также в новом `fullSweep`. |
| T4-2 | `smartpool/SmartPoolRecruiter.kt` (`runColdRecruitPassWithCutoff`) | После `val rtt = probeFunc(...)`: `node.markProbe(rtt)`. При `rtt > 0` **до** проверки `cutoff`: `node.latencyMs = rtt`, `node.failCount = 0`, `node.lastSuccessTime = System.currentTimeMillis()`, `SmartPoolStorage.recordSuccess(node.hash, rtt)`. Решение о `warmStash`/стендби и `respondedCount++` остались **после** cutoff — политика отбора не менялась. |
| T4-3 | `smartpool/SmartPoolStatusServer.kt` (`buildStatusJson`) | Новая секция `"probe"` = `SmartPoolProbeStats.summary(allNodes)`: `total, probed (probeCount>0), unprobed, alive (probeCount>0 && lastProbeOk), dead (probeCount>0 && !lastProbeOk), aliveRatio, byProtocol{…}, byNetwork{…}`. В элементах `cold[]` добавлены `probed`, `probeCount`, `lastProbeAt`. Существующие ключи и их поля не менялись/не переименовывались; `buildStatusJson()` стал `public` (для теста без сокета). |
| T4-3 | `smartpool/SmartPoolProber.kt` (новый `object SmartPoolProbeStats`) | Чистые функции без сети: `ratio(alive, total)` (2 знака, `total == 0 → 0.0`), `protocolKey`, `networkKey` (`profile.network ?: "tcp"`), `groupBy(nodes, keyOf)` (`total/probed/alive/dead/unprobed/aliveRatio`), `deadByProtocol`, `summary`. |
| T4-4 | `smartpool/SmartPoolProber.kt` | `suspend fun fullSweep(timeoutMs: Long = SWEEP_TIMEOUT_MS, concurrency: Int = SWEEP_CONCURRENCY): SweepResult` — обход `balancer.listAll()`, `Semaphore(concurrency)`, `doProbe(port, timeoutMs)` в `runCatching`, `markProbe`, при `rtt > 0` — `latencyMs/failCount/lastSuccessTime` + `SmartPoolStorage.recordSuccess`; лидер/стендби/ринг не трогает. Single-flight `sweepInFlight: AtomicBoolean` → повторный вызов отдаёт `SweepResult(busy = true)`; `fun isSweepInFlight()`. Новые константы в `companion object`: `SWEEP_TIMEOUT_MS = 2000L`, `SWEEP_CONCURRENCY = 8`, `INITIAL_SWEEP_TIMEOUT_MS = 1500L`, `INITIAL_SWEEP_CONCURRENCY = 8`. Новый `data class SweepResult(elapsedMs, total, alive, dead, unprobed, aliveRatio, byProtocol, byNetwork, deadByProtocol, busy)` + `toJsonMap()`. |
| T4-4 | `smartpool/SmartPoolStatusServer.kt` (конструктор, `handleClient`) | Конструктор: добавлен `private val prober: SmartPoolProber? = null` (в конце, с дефолтом — старые вызовы совместимы). Маршрутизация по пути запроса: `GET /sweep` → `respondSweep(out)` (`runBlocking { prb.fullSweep(...) }`, `busy` → HTTP 409 `{"busy":true}`, нет пробера → 503 `{"error":"prober_unavailable"}`, иначе 200 `SweepResult.toJsonMap()`); `GET /status`, `GET /` — как было; прочее — 404. Общий хелпер `writeJson(out, code, reason, json)`. Слушает только `127.0.0.1`, новых inbound'ов нет. |
| T4-5 | `smartpool/SmartPoolManager.kt` (`onCoreStarted`, `startSession`) | `prober?.start(initialSweep = true)` вместо `prober?.start()`; в `startSession` статус-сервер получает пробер: `SmartPoolStatusServer(bal, rec, prober = prb)`. |
| T4-5 | `smartpool/SmartPoolProber.kt` (`start`, `runInitialSweepOnce`) | `fun start(initialSweep: Boolean = false)`: после `probeDirectBaseline() → fastArrivalRace() → probeActiveRing()` при `initialSweep` запускает `scope.launch { runInitialSweepOnce() }` (в фоне, ring-цикл не задерживается) и только потом `probeLoop()`. `runInitialSweepOnce()` — флаг `initialSweepDone: AtomicBoolean` (один раз на сессию; новый `SmartPoolProber` = новая сессия), `fullSweep(1500, 8)`; если в этот момент идёт ручной `/sweep` — второй не стартует (`busy`), в лог `📊 [Sweep] initial sweep skipped: another sweep is in flight`. Цель холодного свипа `TARGET_COLD_SWEEP_MS = 59 мин` не менялась. |
| T4-6 | `smartpool/SmartSubFetcher.kt` (`parseNodesFromText`, новый `schemeOf`) | Разбор каждой строки в `runCatching` (одна битая строка не обнуляет подписку), ошибка логируется без содержимого URL: `📋 [Sub] parse error <Класс> on <схема> line`. Счётчики `lines/uri/parsed/failed/schemes` и итоговая строка лога; в JSON-ветке — `📋 [Sub] json outbounds parsed=N`. |
| T4-6 | `smartpool/SmartPoolNodeFilter.kt` (`filterAndDeduplicate`) | Одна строка лога: `SmartPool: [Filter] invalid=A dedup=X->Y`. |
| T4-7 | `smartpool/SmartPoolNodeFilter.kt` (`extractPhysicalEndpointKey`) | В ключ добавлены транспорт и заголовок: `… #n=<network>#p=<path>#h=<host>#s=<serviceName>` (все в нижнем регистре/trim). |
| тесты | `app/src/test/java/com/v2ray/ang/smartpool/` | Новые наборы: `SmartPoolProbeStatsTest`, `SmartPoolStatusProbeSectionTest`, `SmartPoolFullSweepTest`, `SmartSubFetcherTelemetryTest`, `SmartPoolNodeFilterTransportDedupTest`. |

**Что НЕ трогалось:** Gist-правила/авто-группы/blacklist, `SmartPoolConfigBuilder` (порядок правил T3: 10807 на 0, паки после `in-3000X`, `PRIVATE_IP` последним), `CoreDirectSocks`, ядро (`libv2ray.aar`/`hev-socks5-tunnel`), `domainStrategy`, `portLimit`/`MAX_PORT_LIMIT`, `BASE_POOL_PORT`/`DISPATCHER_PORT`/`STATUS_PORT`, `VpnService.protect()`; `SmartPoolStorage`, `SmartPoolDispatcher` — без правок.

---

## 2. Наблюдаемость

### 2.1 Новые строки логов (тег `SmartPool`, `LogUtil.kt` — для тега `SmartPool` INFO включён всегда)

```
SmartPool: 📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,hysteria2:33,ss:15
SmartPool: 📋 [Sub] json outbounds parsed=12
SmartPool: 📋 [Sub] parse error IllegalArgumentException on vless line      (WARN; без URL/секретов)
SmartPool: SmartPool: [Filter] invalid=0 dedup=234->218
SmartPool: 📊 [Sweep] total=150 alive=132 dead=18 unprobed=0 aliveRatio=0.88 elapsedMs=42137 byProtocol=hysteria2:19/21,vless:113/129
SmartPool: 📊 [Sweep] initial sweep skipped: another sweep is in flight
SmartPool: 📊 [Sweep] initial sweep failed: <КлассИсключения>                       (WARN)
```

Старые строки сохранены без изменений: `scope='…' regex='…' raw=… cand=…`, `starting session … pool size`,
`🔍 [Сверка нод] …`, `⚡ [FastStart] …`, `SmartPool: Active Ring calibrated, N alive. Leader: '…'`,
`📦 [Recruiter] Добавлена в Тёплый пул …`, `SmartPool: EMPTY pool …`.

### 2.2 `/status` (29998) — только добавленные ключи

```json
"probe": {
  "total": 150, "probed": 150, "unprobed": 0, "alive": 132, "dead": 18, "aliveRatio": 0.88,
  "byProtocol": { "hysteria2": {"total":21,"probed":21,"alive":19,"dead":2,"unprobed":0,"aliveRatio":0.9},
                  "vless": {"total":129,"probed":129,"alive":113,"dead":16,"unprobed":0,"aliveRatio":0.88} },
  "byNetwork":  { "tcp": {"total":80,…}, "xhttp": {"total":35,…}, "ws": {"total":15,…} }
}
```
и в каждом элементе `cold[]`: `"probed": true, "probeCount": 3, "lastProbeAt": 1798000000000`.
`aliveRatio` — число (2 знака), не строка; `total == 0` → `0.0` (деления на ноль нет).
Определение: `aliveRatio = alive / total` (доля живых от всего пула), `alive = probeCount>0 && lastProbeOk`.

### 2.3 `GET /sweep` (29998, только loopback)

```json
{"elapsedMs":42137,"total":150,"alive":132,"dead":18,"unprobed":0,"aliveRatio":0.88,
 "byProtocol":{"hysteria2":{"total":21,"probed":21,"alive":19,"dead":2,"unprobed":0,"aliveRatio":0.9},
               "vless":{"total":129,"probed":129,"alive":113,"dead":16,"unprobed":0,"aliveRatio":0.88}},
 "byNetwork":{"tcp":{"total":80,"probed":80,"alive":74,"dead":6,"unprobed":0,"aliveRatio":0.92}},
 "deadByProtocol":{"hysteria2":2,"vless":16}}
```
Повторный вызов во время идущего обмера → `HTTP/1.1 409 Conflict` + `{"busy":true}`;
без пробера → `503` + `{"error":"prober_unavailable"}`. Ожидаемая длительность на устройстве:
`150 / 8 × ~1.5…2 с ≈ 30…60 с` (плюс «хвост» медленных нод).

---

## 3. Тесты (числа — из JUnit XML)

Полный прогон `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`:
`app\build\test-results\testFdroidDebugUnitTest\*.xml` = **80 наборов / 437 тестов / 0 failures /
0 errors / 1 skipped** (база этапа 1: 75 / 422 / 0 / 0 / 1 → **+5 наборов, +15 тестов**, падений нет).
Пропущенный (`skipped=1`) — тот же, что и в базе (сетевой/живой тест, не из T4).

### 3.1 Новые наборы

| Набор | Что проверяет | Тестов |
|---|---|---|
| `SmartPoolProbeStatsTest` | T4-1: `markProbe` различает «ещё не мерили» (`probeCount=0`, `effectiveRTT=MAX_VALUE`) и «мерили — не ответило» (`lastProbeOk=false`); T4-2: рекрутёр помечает медленную живую ноду (400 мс при `worstStandby 130`, `tolerance 30`) как `probeCount=1, lastProbeOk=true, latencyMs=400, failCount=0`, но **не** кладёт её в `warmStash` и не меняет число стендби (8); не ответившая нода — `lastProbeOk=false, latencyMs=-1`; `probeActiveRing` метит только ноды кольца (лидер+стендби+тёплый пул), холодные не трогает. | 3 |
| `SmartPoolStatusProbeSectionTest` | T4-3: `/status` содержит все старые ключи (`leader/standbys/stash/cold/recruiter/pool/memory`) **и** `probe` (`total/probed/unprobed/alive/dead/aliveRatio/byProtocol/byNetwork`), `aliveRatio` — число (0.25), а не строка; `byProtocol` (`vless` 2 → alive 1 / dead 1 / ratio 0.5; `hysteria2` 2 → unprobed 2), `byNetwork` (`tcp` 3, `xhttp` 1); `cold[]` содержит `probed/probeCount/lastProbeAt` при сохранении старых полей; пустой пул → `total=0, aliveRatio=0.0` без деления на ноль; `SmartPoolProbeStats.summary` — чистая функция. | 3 |
| `SmartPoolFullSweepTest` | T4-4: `fullSweep` с инъекцией `probeFunc` (9 vless живы, 1 hysteria2 нет) → `total=10, alive=9, dead=1, unprobed=0, aliveRatio=0.9`, `byProtocol/byNetwork/deadByProtocol` верны, лидер и стендби (0) не изменились, у всех `probeCount=1` и `lastProbeAt>0`; второй вызов во время первого → `busy=true, total=0`, после завершения single-flight освобождён (без `Thread.sleep` — `CountDownLatch` в `probeFunc`); падающий `probeFunc` не роняет обмер (`alive=2, dead=1, aliveRatio=0.67`); `toJsonMap()` содержит ровно ключи `/sweep`. | 3 |
| `SmartSubFetcherTelemetryTest` | T4-6: подписка из 3 строк (валидный vless, битый `vless://…`, `#announce`) → `lines=3 uri=2 parsed=1 failed=1 schemes=vless:1`, подписка **не обнуляется** (1 узел, `DE Node`); 3 валидных (2 vless + 1 hy2) → `parsed=3 failed=0 schemes=vless:2,hysteria2:1`; `filterAndDeduplicate` (1 валидная, 1 дубль, 1 `localhost`) → `invalid=1 dedup=2->1`. Логи перехватываются из stdout (`LogUtil` вне Android пишет `println`). | 3 |
| `SmartPoolNodeFilterTransportDedupTest` | T4-7: одинаковые `proto/host/port/user/sni/pubkey`, но `tcp` vs `xhttp` (+path/host) → ключи разные, 2 ноды; разный `path`/`host` у `ws` и разный `serviceName` у `grpc` → 5 нод; полностью одинаковые (включая транспорт) → по-прежнему 1 нода. | 3 |

### 3.2 Затронутые (прогон `--tests` по 14 наборам — все PASSED, ожидания не менялись)

`SmartPoolRecruiterTest` (8), `SmartColdQueueTest` (8), `SmartPoolBalancerTest` (5),
`SmartPoolConfigBuilderRoutingPackTest` (5), `SmartPoolDeduplicationTest` (2), `SmartPoolMultiSubTest` (3),
`SmartPoolNodeFilterTest` (2), `SmartPoolResourceBenchmarkTest` (4), `SmartPoolSecurityAuthTest` (2),
`SmartPoolToleranceTest` (1), `SmartPoolUiStateTest` (6), `SmartUniversalNodeParsingTest` (3),
`SmartWarmPoolFlowTest` (1), `DirectSocksInboundTest` (входит в общий прогон).

### 3.3 T4-7 не потребовал правки ожиданий

Отчёт 33 §4 предполагал обновить `SmartPoolNodeFilterTest.kt:51`, `SmartPoolMultiSubTest.kt:52`,
`SmartUniversalNodeParsingTest.kt:91`. Проверено: все три теста сравнивают ноды с **одинаковым**
(или пустым) `network/path/host/serviceName`, поэтому после T4-7 результат тот же (1, 3, 1) —
правки не понадобились. Реальное изменение ожиданий — только на боевой подписке (см. §5).

---

## 4. Сборка, линт, assemble, clean-core

- `:app:compileFdroidDebugUnitTestKotlin --console=plain` → `BUILD SUCCESSFUL in 21s`.
- `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` → `BUILD SUCCESSFUL in 1m 6s`,
  XML: **80 наборов / 437 тестов / 0 failures / 0 errors / 1 skipped**.
- `:app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 3m 46s`;
  `app\build\reports\lint-results-fdroidDebug.txt`: **0 errors, 296 warnings** (ровно как в базе — новых нет).
- `:app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 40s`.
- **clean-core греп** по всем 12 изменённым/новым `.kt`
  (`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  и `.protect(`): **0 / 0** в каждом файле. UI-файлов, макетов, `VpnService`, ядра и Gist-правил не затронуто.

---

## 5. Отклонения от плана и что изменилось в ожиданиях

1. **T4-4: при неудачной пробе `fullSweep` не обнуляет `latencyMs`.** План говорил «обновление
   `latencyMs/failCount/lastSuccessTime`». Сделано: `markProbe(rtt)` — всегда; `latencyMs/failCount/recordSuccess`
   — только при `rtt > 0`; при `rtt <= 0` прежняя `latencyMs` сохраняется. Причина: `rebalanceTopTier`
   и `differentialUpdate` пересобирают стендби из нод с `latencyMs > 0`; если бы обмер «обнулял»
   задержку, один неудачный проход (занят канал, флап ядра) валил бы **весь** стендби-набор и ломал
   инвариант F4 «стендби 8/8». «Мерили — не ответило» видно по `probeCount>0 && lastProbeOk=false`.
2. **T4-5: initial sweep встроен в `SmartPoolProber.start(initialSweep = true)`**, вызывается из
   `SmartPoolManager.onCoreStarted()`; в `startSession(autoStart = true)` (этот путь используют
   `SmartWarmPoolFlowTest` и `SmartPoolManagerEmptyPoolTest`) остаётся `start()` без свипа, иначе фоновый
   обмер шёл бы concurrent с детерминированными шагами теста. В проде `startSession` всегда идёт с
   `autoStart = false` (`onCoreStarting`), а стартует всё `onCoreStarted()`. Флаг «один раз на сессию» —
   `initialSweepDone: AtomicBoolean` в экземпляре пробера (новый `startSession` = новый пробер = новая
   сессия). Если в этот момент идёт ручной `/sweep` — второй не стартует (общий single-flight), в лог
   идёт `📊 [Sweep] initial sweep skipped: another sweep is in flight`. Свип запускается после
   `fastArrivalRace()` + `probeActiveRing()` в отдельной корутине, `probeLoop()` не задерживается.
   Цель холодного свипа 59 мин не менялась.
3. **Определение `aliveRatio`.** План не уточнял знаменатель. Принято `alive / total` (доля живых от
   всего пула), одинаково для `/status probe` и `/sweep`; при `total == 0` → `0.0`. На практике после
   initial sweep `unprobed ≈ 0`, поэтому доля совпадает с `alive / probed`.
4. **T4-2 меняет «известную задержку» (Q4 — принято).** Раньше рекрутёр отбрасывал живую, но медленную
   ноду молча, и её `latencyMs` оставалась `-1`; теперь такие ноды записываются. Ожидаемое следствие:
   в `/status` «известная задержка» (ноды с `latencyMs > 0`) станет **больше**, чем 53…56 в отчёте 29,
   а `cold`/`-1` — меньше, даже без `/sweep`. Это и есть исправление слепоты; политика выбора
   лидера/стендби/кулдаунов не менялась (в `warmStash`/стендби нода попадает только после cutoff).
5. **T4-7: `cand 150 → 153` (Q2 — делать).** На реальной подписке с транспортом в ключе дедупа
   ожидание: дедуп `234 → 218` (вместо 215), `cand = 153` (вместо 150), `nodes = 153`,
   `inbounds = 154`, `outbounds = 156`, `rules = 156`, порты `30001…30153`. На устройстве это
   проверяется в этапе 3; в юнит-тестах старые ожидания не изменились (§3.3).
6. **T4-8 / Q1 (55 «(AI)»-нод) — код не менялся.** Regex `\(ai\)|\bai\b` приходит из правила Gist
   `Overseas Auto` (`GistSyncManager`/`GistAutoRuleProvider`), это правило пула, а не парсер. Заметка
   владельцу: часть «офлайн» в его глазах — это `(AI)`-ноды, вырезанные правилом (55 из 234 = 23,5%
   на срезе этапа 1), а не потеря парсером. Если это не задумано — править правило в Gist, не код.
7. **Прочее:** `SmartPoolStatusServer.buildStatusJson()` стал `public` (для юнит-теста без сокета);
   в `SmartPoolProber.kt` добавлен импорт `java.util.Locale`, `kotlinx.coroutines.sync.Semaphore`,
   `AtomicBoolean`. Ничего из запрещённого clean-core не появилось.

---

## 6. Что НЕ ПРОВЕРЕНО и риски

- **НЕ ПРОВЕРЕНО (устройство `ca8fcf7`):** реальный `aliveRatio` и `byProtocol/byNetwork` — это и есть
  цель T4; ни одного adb-вызова на этапе 2 не было. Строка `📋 [Sub] lines/…` на реальной подписке,
  работа `GET /sweep` через ядро, длительность обмера, отсутствие флапа лидера во время initial sweep.
- **НЕ ПРОВЕРЕНО:** нагрузка initial sweep (150 проб × SOCKS+TLS+HTTP через ядро за ~40 с) на батарею,
  на ядро (возможны `timeout`/`unable to open` в логах ядра) и на `activeConnections`; пробы идут по
  `127.0.0.1:3000X`, не через 10808.
- **НЕ ПРОВЕРЕНО:** реальные `concurrency=8`/`timeout=1500…2000` на устройстве — возможно, на слабом
  канале часть живых нод не успеет за 1,5 с и попадёт в `dead`; тогда `aliveRatio` занижен (лечится
  ручным `/sweep` с `timeoutMs = 2000`, зашитым в константу). Если на приёмке `aliveRatio` окажется
  ниже ожидания — сначала повторить `/sweep` и сравнить с внешним клиентом (§7, п. 9).
- **НЕ ПРОВЕРЕНО:** поведение `/sweep` при 150 нодах, когда ядро занято трафиком; и что `/status`
  остаётся валидным JSON при 150 нодах (размер вырос на ~2–4 КБ ожидаемо).
- **Риск R5 (T4-6):** `runCatching` per line скрывает часть ошибок парсера — но каждое исключение
  логируется классом и схемой, «молча» ничего не теряется.
- Уже существовавшая хрупкость `FmtBase.getQueryParam` (параметр без `=`) не чинилась — теперь она
  не обнуляет всю подписку, а даёт `failed=1` в телеметрии.

---

## 7. Состояние для следующего агента (этап 3, устройство `ca8fcf7`)

**Сначала вернуть чистое состояние устройства** (после T3): снять выбор паков роутинга
(`routing` в `/status` пропадает, `rules=153` при `cand=150`, либо `156` при `cand=153` после T4-7),
восстановить/удалить локальную подписку `import sub` с заглушками фикстуры T3, проверить, что в
приложении активна **одна** подписка `import sub`.

Приёмка этапа 2 (обязателен реальный прогон **в приложении v2rayNG**, debug `com.v2ray.ang.fdroid`,
APK **этого этапа** через `adb install -r`):

1. `adb install -r` APK этапа T4; убедиться, что `versionName`/`lastUpdateTime` свежие.
2. Обновить подписку `import sub` → `📋 Распарсено N узлов`; в logcat новая строка
   `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` → ожидание **`parsed == uri`, `failed == 0`**
   (если `failed > 0` — прислать только строку телеметрии и классы исключений, без URL).
3. Запустить пул `Overseas Auto` (VPN): в логе `scope='' regex='…' raw=… cand=…` (ожидание `cand=153`
   после T4-7), `built multi-inbound config: nodes=…`, `starting session … pool size`,
   `SmartPoolDispatcher … 10808`, `SmartPoolStatusServer … 29998`, `SmartPool: [Filter] invalid=0 dedup=…->…`.
4. `curl http://127.0.0.1:29998/status` → секция `probe`: `total == nodes`, `probed/unprobed/alive/dead`,
   `aliveRatio` (число), `byProtocol`, `byNetwork`; в `cold[]` — `probed/probeCount/lastProbeAt`.
   Сохранить JSON и числа (без адресов/токенов).
5. **Сколько нод реально живых:** дождаться initial sweep (≈1 мин после старта; в логе
   `📊 [Sweep] total=… alive=… dead=… unprobed=… aliveRatio=… elapsedMs=… byProtocol=…`) **и/или**
   `curl http://127.0.0.1:29998/sweep` (повторный вызов во время обмера → `409 {"busy":true}`).
   **Порог (Q5):** `aliveRatio < 0.5` → **FAIL**; `0.5…0.85` → **WARN** с разбором по протоколам/транспортам;
   `≥ 0.85` → норма («~90% живых», ожидание владельца). При WARN/FAIL: живых 90%+ в tcp/reality/ws/grpc и
   <30% в xhttp/hysteria2 → дефект конвертации/ядра (гипотеза «в» отчёта 33), а не провайдер.
6. Проверить, что `latencyMs = -1` остались только у `probed=false` (не мерили) или
   `probeCount>0 && lastProbeOk=false` (мерили — не ответило); «известная задержка» (ноды с
   `latencyMs > 0`) выросла после sweep — ожидаемо больше, чем 53…56 в отчёте 29.
7. Проверить, что работает **не только лидер**: `curl --socks5-hostname 127.0.0.1:3000X https://www.gstatic.com/generate_204`
   для 3+ разных портов из `30001+` → `204`; лидер меняется; `standbys` 8/8 с `latencyMs>0`; `stash`
   растёт; в логе `Active Ring calibrated … alive`.
8. 10808 → 204 (лидер), 10807 → 204 (direct), geoip у них разный; `/proc/net/tcp`: LISTEN в
   `30001…(30000+nodes)`; FD < 32768; `grep FATAL EXCEPTION|EMPTY pool|invalid filter regex` = 0.
9. **Отделить «мертво у провайдера» от «наш баг»:** 5–10 нод разных типов (vless xhttp, vless reality tcp,
   hysteria2 salamander, ss) проверить внешним клиентом на ПК; отвечает снаружи, а `/sweep` говорит
   dead → наш дефект (этап 1 по факту).
10. После прогона: вернуть устройство как было, `adb forward --remove-all`, `adb reverse --remove-all`,
    временные файлы удалить, приложение оставить установленным.

**Сделано на этапе 2:** T4-1…T4-7 в коде + 5 новых наборов (15 тестов), полный прогон 80/437/0/0/1,
линт 0 errors / 296 warnings, `assembleFdroidDebug` зелёный, clean-core греп 0/0. Не закоммичено
(коммит делает оркестратор). T4-8 — заметка владельцу про 55 «(AI)»-нод (правило Gist).

