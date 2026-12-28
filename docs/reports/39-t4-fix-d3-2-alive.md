# 39 — T4, этап 2 (мини-фикс №2): `/sweep` на `Dispatchers.IO` (D3-2) + честная liveness у рекрутёра (D4-остаток) + `lastProbeOk` в `cold[]` (N1)

Мини-фикс этапа 2 по трём остаткам приёмки (отчёт 38 §4): **D3-2** (P1, ручной `GET /sweep` шёл
162 314 мс вместо ≤ 52 500 — `runBlocking` без диспетчера сериализовал блокирующие пробы),
**D4-остаток** (P1/P2, `aliveRatio` падал после старта: 0,80/0,87 → 0,43 → 0,11 — короткий cutoff
рекрутёра писал `lastProbeOk=false`), **N1** (P3, в `cold[]` не было `lastProbeOk`).
Ветка `clean-core`, HEAD `552423fd`, дерево на входе чистое. Только Kotlin: 2 файла `smartpool/**`
+ 2 новых и 2 правленых набора тестов. Устройство `ca8fcf7` **не трогалось** (ни одного `adb`-вызова),
коммитов/пушей нет. Ядро (`libv2ray.aar`, `hev-socks5-tunnel`) не пересобиралось (Kotlin-only).
Trace: `tmp-agents/trace-39.md`.

---

## 1. Что изменено (файлы, строки, сигнатуры, до/после)

| # | Файл:строка | До | После |
|---|---|---|---|
| **D3-2** | `smartpool/SmartPoolStatusServer.kt:98` | `val result = kotlinx.coroutines.runBlocking { prb.fullSweep(SmartPoolProber.SWEEP_TIMEOUT_MS, SmartPoolProber.SWEEP_CONCURRENCY) }` — однопоточный `BlockingEventLoop`, блокирующий `doProbe` (`SmartPoolProber.kt:36`, сокет) исполнялся строго по одному, `Semaphore(12)` не давал параллельности | `val result = sweepOnIo(prb)` |
| **D3-2** | `smartpool/SmartPoolStatusServer.kt:105-114` | — | Новая функция `fun sweepOnIo(prb: SmartPoolProber): SweepResult = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { prb.fullSweep(SmartPoolProber.SWEEP_TIMEOUT_MS, SmartPoolProber.SWEEP_CONCURRENCY) }` с комментарием-обоснованием. Дочерние `launch` из `fullSweep` наследуют `Dispatchers.IO` (многопоточный пул), поэтому 12 блокирующих проб идут на 12 потоках. Публичная — чтобы регрессия вызывала **тот же** путь, что и `respondSweep` |
| **D4-остаток** | `smartpool/SmartPoolRecruiter.kt:124-130` | `val rtt = probeFunc(node.localPort, cutoffMs)` → `node.markProbe(rtt)` (всегда, в т.ч. при `rtt = -1` от cutoff-таймаута) → `if (rtt > 0) { … }` | `markProbe(rtt)` перенесён **внутрь** `if (rtt > 0) { … }` (первой строкой блока, с комментарием): cutoff-таймаут (`rtt <= 0`) больше не пишет `probeCount++/lastProbeAt/lastProbeOk=false`; успешный ответ обновляет счётчики как раньше. Остальной код блока (`latencyMs/failCount/lastSuccessTime/recordSuccess`, `maxAllowedRTT`, Early Leader, `warmStash`/`warmPortSet`, `respondedCount`, `warmStash.size >= WARM_POOL_CAPACITY` → `onWarmPoolFilled`) **не менялся** |
| **N1** | `smartpool/SmartPoolStatusServer.kt:142, 154, 163, 179` | `leader`/`standbys`/`stash`/`cold` — без `lastProbeOk` | В каждый элемент добавлен ключ `"lastProbeOk" to it.lastProbeOk` (`leader:142`, `standbys:154`, `stash:163`, `cold:179`). Старые ключи и их порядок не менялись, ключ добавлен последним. Специально без новых полей `probeCount/lastProbeAt` у `leader/standbys/stash`, чтобы правка была ровно `+1` ключ |
| тесты | `test/.../SmartPoolProbeStatsTest.kt:78-86` | `assertEquals(1, dead.probeCount)` у ноды, не ответившей за cutoff | `assertEquals(0, dead.probeCount)`, `assertEquals(0L, dead.lastProbeAt)` + комментарий про D4-остаток (осознанное изменение ожидания, см. §5.1) |
| тесты | `test/.../SmartPoolStatusProbeSectionTest.kt:41-44, 97-100, 108-148` | — | В существующем тесте: `leader.lastProbeOk == true` (30001 пробован 100L), `cold2/cold3.lastProbeOk == false`; новый тест `testLastProbeOkIsExposedForLeaderStandbyStashAndCold` (лидер/стендби/stash — `true`, cold — `false` + `probed == true`) |
| тесты | `test/.../SmartPoolRecruiterLivenessTest.kt` (новый) | — | 2 теста: `testCutoffTimeoutDoesNotFlipLastProbeOk` (:48), `testSlowLiveNodeStaysAliveButOutOfWarmStashFastNodeEnters` (:92) |
| тесты | `test/.../SmartPoolSweepParallelTest.kt` (новый) | — | 2 теста: `testSweepPathUsedByRespondSweepRunsBlockingProbesInParallel` (:33), `testHttpGetSweepEndpointAnswersWithinParallelBudget` (:62) |

**Что НЕ трогалось:** `SmartPoolProber` (в т.ч. `fullSweep`, `runInitialSweepOnce`, `probeActiveRing`,
`fastArrivalRace`, `sweepColdCandidatesFairly`, `SmartPoolProbeStats`, константы `SWEEP_TIMEOUT_MS=3000/12`,
`INITIAL_SWEEP_TIMEOUT_MS=2500/12`, дедлайн пробы), `SmartPoolBalancer` (`markProbe`/`SmartNodeState`),
`SmartPoolManager`, `SmartPoolConfigBuilder` (порядок правил 10807/`in-3000X`/паки/`PRIVATE_IP`),
`CoreDirectSocks`, `SmartPoolNodeFilter`, T3-паки/UI, Gist-правила/blacklist, авто-группы, ядро,
пороги Q5, семантика `aliveRatio = alive/total`, формат существующих ключей `/status` и `/sweep`,
single-flight `409 {"busy":true}`, «неудачная проба не обнуляет `latencyMs`». UI/Compose не трогался.

**Прочие `runBlocking` в проекте (проверено грепом):** всего их два на `app/src/main` —
`SmartPoolStatusServer.kt:98` (этот дефект) и `SmartSubFetcher.kt:33`
(`runBlocking { SmartEphemeralPoolRunner.fetchViaEphemeralPool(...) }`). Второй — **не** D3-2:
он вызывается из пути обновления подписки (`fetchRawContentWithCascade`), а не из `/sweep`/проб;
`fetchViaEphemeralPool` — `suspend`-функция, которая сама уходит в сеть/ядро, и её однопоточный
event loop не создаёт «мнимой параллельности» блокирующих проб (внутри нет `Semaphore`-паттерна).
Не правился (вне рамок D3-2), отмечен здесь как наблюдение.

---

## 2. D4-остаток — механизм из §0 подтверждён по коду и по цифрам отчёта 38

**Вердикт: ПОДТВЕРЖДАЮ.** Падение `/status.probe.aliveRatio` после initial sweep — искажение метрики
коротким cutoff-таймаутом пробы рекрутёра, а не «мигание» провайдера и не деградация пула.
Правка — вариант **(а)** (не писать `markProbe` при `rtt <= 0`).

### 2.1 Кто пишет `lastProbeOk` (код, `grep markProbe`)

| Место | Таймаут пробы | Пишет `lastProbeOk=false`? |
|---|---|---|
| `SmartPoolProber.fastArrivalRace` (:95-96) | `1500L` | да, но только первые ≤18 доступных нод при старте |
| `SmartPoolProber.probeActiveRing` (:189-190) | `PROBE_TIMEOUT_MS = 5000` | да (честная проба, 5 с) |
| `SmartPoolProber.fullSweep` (:239-240) | `3000` (ручной) / `2500` (initial) | да (честная проба) |
| `SmartPoolProber.sweepColdCandidatesFairly` (:307-308) | `5000` | да (честная проба, 5 с) |
| `SmartPoolRecruiter.runColdRecruitPassWithCutoff` (:124-125) | **`cutoffMs`** | **да — и это искажение** |

`probeFunc` рекрутёра в проде — `prb::probeLocalSocks` (`SmartPoolManager.kt:246`), а `probeLocalSocks`
клампит таймаут к `timeoutMs` (`safeTimeout = timeoutMs.coerceIn(50, PROBE_TIMEOUT_MS)`), т.е.
`probeFunc(port, cutoffMs)` **честно** возвращает `-1` для любой ноды, не ответившей за `cutoffMs`.
`runColdRecruitPass` (`SmartPoolRecruiter.kt:90-98`) считает `effectiveCutoff = worstStandby + tolerance`
(или `2500`, если `worstStandby <= 0`), `runRecruitmentCycle` — удваивает от `BASE_CUTOFF_MS = 150`
до `MAX_CUTOFF_MS = 5000`.

### 2.2 Почему именно 0,80/0,87 → 0,43 → 0,11 (цифры отчёта 38)

1. **Частота.** `SmartPoolRecruiter.start()` (:33-40) — цикл `interval = probeIntervalMs/4 = 5 с`
   (при `probeInterval = 20s`), батч `min(STANDBY_CAPACITY=8, total)` с ротацией `recruitOffset`
   → **8 нод / 5 с = 96 нод/мин**, весь пул 210 нод обходится за ~26 проходов ≈ **131 с**.
2. **Порог cutoff в прогоне 38.** `recruiter.worstStandbyRTT = 197` (отчёт 38 §3.7), `tolerance = 30.0`
   → `effectiveCutoff = 227 мс`. Все ноды, отвечающие медленнее ~227 мс, получали `lastProbeOk=false`.
3. **Совпадение по времени.** initial sweep #1 в 05:05:18: `alive=169/210 (0.80)` (таймаут 2500 мс).
   `/status` #1 в ~05:06: `alive=91/210 (0.43)` — **за первую же минуту** рекрутёр успел зондировать
   ~96 нод и перевёл ~78 из них в `lastProbeOk=false`, хотя обмер 2,5 с их видел живыми.
   Ручной `/sweep` (05:10:09, таймаут 3000 мс) — 74/210; `/status` #2 в ~05:13: 24/210 (0.11) —
   ровно те ноды, что укладываются в cutoff ~227 мс. То есть метрика падала **не** из-за провайдера,
   а до уровня «быстрее cutoff».
4. **`aliveRatio` считается только по этим полям:** `SmartPoolProbeStats.summary` →
   `alive = count { probeCount > 0 && lastProbeOk }`, `/status.probe.aliveRatio = ratio(alive, total)`;
   `cold[]`/`/sweep` используют те же счётчики. Никаких других источников у метрики нет.

**Честная оговорка:** разрыв между honest initial sweep (169/210, 2500 мс) и honest ручным `/sweep`
(74/210, 3000 мс) **cutoff'ом не объясняется** (оба — полноценные пробы). Это либо реальная ротация/
нагрузка в те 5 минут, либо влияние того, что ручной `/sweep` в прогоне 38 шёл 162 с (сериализовано)
внахлёст с фоновыми пробами. На этапе 3 это надо перемерить (после правки `/sweep` параллельный и
занимает секунды, а не минуты). Механизм падения *метрики* (0,80 → 0,43 → 0,11 на неизменном наборе)
подтверждён полностью.

### 2.3 Что изменилось после правки и какой ожидается `/status.probe.aliveRatio`

- `lastProbeOk` теперь определяют **только честные пробы**: `fullSweep` (3000/2500 мс), initial sweep
  (2500 мс), `probeActiveRing` и `sweepColdCandidatesFairly` (5000 мс), `fastArrivalRace` (1500 мс).
  Cutoff-проба рекрутёра больше **не** трогает `probeCount/lastProbeAt/lastProbeOk`.
- Семантика тёплого пула прежняя: в `warmStash` попадают только ноды с `rtt ≤ cutoff` (и
  `rtt < maxAllowedRTT`), `respondedCount`/`found` и удвоение cutoff в `runRecruitmentCycle` не менялись —
  `-1` от cutoff-таймаута по-прежнему означает «не ответила в cutoff», просто это больше не liveness.
  T4-2 сохранён: ответившая медленная нода (`rtt > 0`) по-прежнему фиксирует `latencyMs/failCount/
  lastSuccessTime/recordSuccess` (и попадает в «известную задержку»).
- **Ожидание для этапа 3:** сразу после initial sweep `probe.aliveRatio` = значению из лога
  `📊 [Sweep] … aliveRatio=0.80` (или 0.87 в прогоне 38), и далее при опросе `/status` каждые ~60 с
  в течение 8–10 минут он **не должен** падать до 0.43/0.11. Возможный небольшой дрейф вниз — от честных
  фоновых проб: `sweepColdCandidatesFairly` зондирует `ceil(cold/177)` ≈ **2 холодные ноды за 20 с**
  (≈6 нод/мин) с таймаутом 5000 мс, `probeActiveRing` — горячее кольцо (лидер+стендби+тёплый пул)
  с 5000 мс; за 10 минут это затронет ~60 холодных нод из ~200 — и только реально не ответившие за 5 с
  станут `dead`. Ожидаемая величина — **около значения initial sweep (±0.05…0.10)**, а не 0.4/0.1.

---

## 3. Тесты, линт, сборка

### 3.1 Новые / изменённые наборы

| Набор | Тест | Что проверяет | Результат |
|---|---|---|---|
| `SmartPoolSweepParallelTest` (новый) | `testSweepPathUsedByRespondSweepRunsBlockingProbesInParallel` (:33) | **D3-2.** 24 ноды, `probeFunc` = `Thread.sleep(150)` → `120L` (блокирующая проба, как сокет), вызов **точно как в `respondSweep`** — `SmartPoolStatusServer(...).sweepOnIo(prober)` (внутри `runBlocking(Dispatchers.IO)` + `SWEEP_TIMEOUT_MS/SWEEP_CONCURRENCY` = 3000/12). Проверки: `busy=false`, `total=24, alive=24, dead=0, unprobed=0, aliveRatio=1.0`, `elapsed < 1500 мс` (последовательно было бы ≥ 24×150 = 3600 мс), single-flight освобождён. **Факт: `elapsedMs=339`** | PASSED |
| | `testHttpGetSweepEndpointAnswersWithinParallelBudget` (:62) | **D3-2 через сам HTTP.** `SmartPoolStatusServer(port = свободный)` + `probeFunc` спит 100 мс; реальный `Socket` шлёт `GET /sweep`; проверяется `HTTP/1.1 200 OK`, `total=24, alive=24, dead=0`, `elapsedMs > 0`, и общее время ответа `< 1500 мс` (последовательно ≥ 2400 мс). **Факт: `elapsedMs=230`** | PASSED |
| `SmartPoolRecruiterLivenessTest` (новый) | `testCutoffTimeoutDoesNotFlipLastProbeOk` (:48) | **D4-остаток (i).** 12 нод: лидер + 8 стендби 60…130 мс (`worstStandby=130` → cutoff 160), холодные 30010 (честно пробован 240 мс → `lastProbeOk=true`), 30011 (честно `markProbe(-1)`), 30012 (не мерили). Рекрутёр с `probeFunc = -1` (cutoff-таймаут) → после `runColdRecruitPass()`: 30010 остаётся `lastProbeOk=true`, `probeCount=1`, `latencyMs=240`; 30011 — `false/probeCount=1`; 30012 — `probeCount=0, lastProbeAt=0`; `SmartPoolProbeStats.summary` до и после совпадает (`alive/dead/unprobed/aliveRatio`), `warmStash` пуст | PASSED |
| | `testSlowLiveNodeStaysAliveButOutOfWarmStashFastNodeEnters` (:92) | **D4-остаток (ii)+(iii).** cutoff 160: 30010 отвечает `400L` (медленнее cutoff) → `lastProbeOk=true, probeCount=1, latencyMs=400`, **не** в `warmStash`, стендби 8/8; 30011 отвечает `70L` → `lastProbeOk=true, latencyMs=70`, **в** `warmStash` | PASSED |
| `SmartPoolStatusProbeSectionTest` (изменён) | `testProbeSectionAnswersAliveRatioAndKeepsLegacyKeys` (:33) | **N1.** Добавлено: `leader.lastProbeOk == true` (30001 пробован 100L), `cold2.lastProbeOk == false` (30002, `markProbe(-1)`), `cold3.lastProbeOk == false` (30003, не мерили). Старые проверки ключей `cold[]` сохранены | PASSED |
| | `testLastProbeOkIsExposedForLeaderStandbyStashAndCold` (:108, новый) | **N1.** `lastProbeOk` есть во всех секциях с нодами: `leader=true`, `standbys[30002]=true`, `stash[30003]=true`, `cold[30004].lastProbeOk=false` + `probed=true` | PASSED |
| `SmartPoolProbeStatsTest` (изменён) | `testRecruiterMarksSlowLiveNodeButKeepsItOutOfStash` | **D4-остаток.** Ожидание для не ответившей за cutoff ноды осознанно изменено: `probeCount 1 → 0`, `lastProbeAt 0`, `lastProbeOk=false`, `latencyMs=-1` (см. §5.1). Часть про медленную живую ноду (`400 мс`: `probeCount=1, lastProbeOk=true, latencyMs=400`, не в stash) — без изменений | PASSED |

### 3.2 Точечный прогон (до полного)

`.\gradlew.bat :app:testFdroidDebugUnitTest --tests …` по 10 наборам (`SmartPoolRecruiterLivenessTest`,
`SmartPoolSweepParallelTest`, `SmartPoolProbeStatsTest`, `SmartPoolStatusProbeSectionTest`,
`SmartPoolRecruiterTest`, `SmartPoolFullSweepTest`, `SmartWarmPoolFlowTest`, `SmartColdQueueTest`,
`SmartPoolSweepDeadlineTest`, `SmartPoolToleranceTest`) → **`BUILD SUCCESSFUL in 13s`**, все PASSED,
падений нет; правок ожиданий в `SmartPoolRecruiterTest` / `SmartWarmPoolFlowTest` / `SmartColdQueueTest` /
`SmartPoolFullSweepTest` / `SmartPoolSweepDeadlineTest` / `SmartPoolToleranceTest` **не потребовалось**
(их фейковые `probeFunc` возвращают положительный rtt там, где это важно).

### 3.3 Итоговые числа (из XML / отчёта линта)

- **Полный прогон** (последним): `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  → **`BUILD SUCCESSFUL in 1m 7s`**. Пересчёт по `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`
  (чтение `testsuite` каждого файла): **84 набора / 452 теста / 0 failures / 0 errors / 1 skipped**
  (база отчёта 38: 82 / 447 / 0 / 0 / 1 → **+2 набора, +5 тестов**: 2 + 2 новых набора и +1 тест
  в `SmartPoolStatusProbeSectionTest`; пропущенный — тот же, не из T4).
- **Линт + сборка:** `.\gradlew.bat :app:lintFdroidDebug :app:assembleFdroidDebug --console=plain`
  → **`BUILD SUCCESSFUL in 1m 53s`**; последняя строка `app\build\reports\lint-results-fdroidDebug.txt`:
  **`0 errors, 296 warnings`** (ровно как в базе 38 — новых предупреждений нет).
- **Параллельность `/sweep` (факт из прогонов):** 24 ноды × 150 мс при `concurrency = 12` →
  `elapsedMs = 339` (ожидание ~300 мс); 24 × 100 мс через HTTP → `elapsedMs = 230`.
  При возврате к `runBlocking {}` без диспетчера было бы ≥ 3600 / ≥ 2400 мс, и оба теста падают по порогу.

---

## 4. clean-core греп

По всем 6 изменённым/новым `.kt` (`smartpool/SmartPoolStatusServer.kt`, `smartpool/SmartPoolRecruiter.kt`,
`test/.../SmartPoolRecruiterLivenessTest.kt`, `test/.../SmartPoolSweepParallelTest.kt`,
`test/.../SmartPoolStatusProbeSectionTest.kt`, `test/.../SmartPoolProbeStatsTest.kt`):

- `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** в каждом файле (итого **0**);
- `\.protect\(` → **0** в каждом файле (итого **0**).

Макетов, `*Binding`, активностей, `V2RayVpnService`, адаптеров, `DIAG`-меток и `VpnService.protect()`
не добавлялось; UI/Compose не трогался. `SmartPoolConfigBuilder`, `CoreDirectSocks`, T3-паки,
Gist-правила/blacklist, авто-группы, ядро — не трогались.

---

## 5. Отклонения от задания и риски

1. **D4-остаток: изменено одно ожидание в существующем тесте.** В
   `SmartPoolProbeStatsTest.testRecruiterMarksSlowLiveNodeButKeepsItOutOfStash` не ответившая за cutoff
   нода теперь остаётся «ещё не мерили»: `probeCount 1 → 0`, `lastProbeAt 0`, `lastProbeOk=false`
   (было `probeCount=1, lastProbeOk=false`). Это прямое следствие требования 2 («cutoff-таймаут не
   переводит ноду в `lastProbeOk=false`») и выбранного варианта (а); `latencyMs=-1` и `warmStash`-часть
   не менялись.
2. **Выбран вариант (а), а не (б).** (б) (зондировать с `PROBE_TIMEOUT_MS=5000` и сравнивать `rtt` с
   `cutoffMs` для решения «тёплый/не тёплый») меняет семантику `respondedCount`/`found`: нода,
   ответившая медленнее cutoff, стала бы «ответившей» (`rtt > 0`), `runColdRecruitPassWithCutoff`
   вернул бы `true` → Early Leader / `found` и удвоение cutoff в `runRecruitmentCycle` повели бы себя
   иначе, а батч 8 проб по 5 с растянул бы проход до 5 с (и весь цикл 150→5000 до ~30 с) — это ломает
   требование 1 («семантика тёплого пула прежняя»). Вариант (а) — одна строка переноса `markProbe`
   в `if (rtt > 0)`, поведение тёплого пула и `runRecruitmentCycle` не меняется.
3. **Счётчики пробы у нод, которых трогает только рекрутёр, могут остаться `probeCount == 0`.** Такие
   ноды теперь числятся в `unprobed` (`/status.probe.unprobed`), а не в `dead`, пока их не тронет честная
   проба (initial sweep / `/sweep` / `probeActiveRing` / `sweepColdCandidatesFairly`, 2,5–5 с). Это
   намеренно: «не мерили полноценно» честнее, чем «мёртвая по 160–227 мс». После initial sweep
   `unprobed = 0` (полный обмер покрывает все ноды), так что на устройстве ожидание прежнее.
4. **Публичная `SmartPoolStatusServer.sweepOnIo(prb)`** добавлена, чтобы регрессия вызывала ровно тот
   путь, которым пользуется `respondSweep`; сам `respondSweep` стал двухстрочным (`val result = sweepOnIo(prb)`).
   Формат `/sweep` (`toJsonMap`, `elapsedMs/total/alive/dead/unprobed/aliveRatio/byProtocol/byNetwork/
   deadByProtocol`), `409 {"busy":true}` и `503 {"error":"prober_unavailable"}` не менялись.
5. **N1: `lastProbeOk` добавлен во все секции с нодами** (`leader`, `standbys`, `stash`, `cold`) —
   «последовательно», как просило задание. `probeCount/lastProbeAt` есть только в `cold[]` (как было),
   старые ключи и их порядок не менялись, `lastProbeOk` — последний ключ в объекте.
6. **Риск флака тестов параллельности.** Порог 1500 мс при ожидании ~300 мс (запас ×5) и ~200 мс (×7);
   `Dispatchers.IO` умеет до 64 потоков, пробы — `Thread.sleep` без сети; HTTP-тест поднимает
   `SmartPoolStatusServer` на свободном эфемерном порту (`ServerSocket(0)`) с ретраем подключения до 5 с
   и `server.stop()` в `finally`. На двух прогонах (точечный и полный) — 339/230 и стабильно зелёные.
7. **Что ещё может влиять на `aliveRatio` после правки (не дефект, а ожидание):** честные пробы идут с
   таймаутом 2500/3000/5000 мс; нода, отвечающая медленнее 2,5 с на initial sweep, по-прежнему попадёт
   в `dead` — это честная метрика, а не артефакт cutoff. Разрыв 0.80 → 0.35 из отчёта 38 (два честных
   обмера) правкой не объясняется и требует перезамера на устройстве (§6).
8. **Не трогал `SmartSubFetcher.runBlocking`** (второй `runBlocking` в проекте) — он не относится к
   `/sweep`/D3-2 (§1, наблюдение).

---

## 6. Что НЕ проверено (это этап 3, устройство `ca8fcf7`) и чек-лист приёмки

**НЕ ПРОВЕРЕНО:** ни одного `adb`-вызова на этом этапе не было. На устройстве не проверены: фактический
`elapsedMs` ручного `GET /sweep` после правки (ожидание ≤ ~52 500 мс для 210 нод = 210/12×3000),
поведение `/status.probe.aliveRatio` в течение 8–10 минут после initial sweep (главная проверка
D4-остатка), наличие `lastProbeOk` в `cold[]`/`leader`/`standbys`/`stash`, регрессии SP-1/F4/T1/T3.

Чек-лист этапа 3:

1. Пересобрать `:app:assembleFdroidDebug` и `adb -s ca8fcf7 install -r` APK этого этапа; проверить
   свежий `lastUpdateTime` (`dumpsys package com.v2ray.ang.fdroid`).
2. Обновить подписку `import sub` (локальная на 8099 + `adb reverse` — см. отчёт 38 §1.2; либо реальная
   с полным mimicry-набором) и запустить службу → дождаться **initial sweep** (лог `📊 [Sweep] …`),
   зафиксировать `aliveRatio` и `elapsedMs`.
3. **Не запуская ручной `/sweep`, опрашивать `GET http://127.0.0.1:29998/status` каждые ~60 с на
   протяжении 8–10 минут:** `probe.aliveRatio` **не должен** падать до 0.4/0.1 — должен остаться около
   значения initial sweep (± разумный дрейф; допускается небольшой спад за счёт честных 5-секундных проб
   холодного свипа и кольца). Это **главная проверка D4-остатка**. В `cold[]` (и в `leader`/`standbys`/
   `stash`) появилось поле `lastProbeOk` (N1) — проверить, что `latencyMs = -1` бывает только при
   `probed=false` или `lastProbeOk=false`.
4. `GET http://127.0.0.1:29998/sweep` вручную → **`elapsedMs` ≤ ~52 500 мс для 210 нод** (210/12×3 с;
   для 256 нод ≤ 64 000), HTTP 200, `aliveRatio` записать. Single-flight: повторный `GET /sweep` во время
   обмера → **HTTP 409 `{"busy":true}`**.
5. Регрессии SP-1/F4/T1/T3: `raw/cand/nodes` (`nodes == cand`, `rules = cand + 3` при `packs=0`),
   10807/10808/29998 и `30001…3000N`, `10808`/`10807` (socks+http) → 204, geoip разные
   (`10807 → RU`, `10808 → NL`), лидер меняется / стендби 8/8 с реальными `latencyMs`, `0` `FATAL EXCEPTION` /
   `EMPTY pool` / `invalid filter regex`.
6. Статика: XML/линт/clean-core греп пересчитать самостоятельно (ожидание: ≥ 84 наборов / ≥ 452 тестов /
   0 failures / 0 errors / 1 skipped; линт `0 errors`, warnings ≤ 296).
7. Уборка: остановить `http.server` на 8099, `adb -s ca8fcf7 forward --remove-all`,
   `adb -s ca8fcf7 reverse --remove-all`, удалить временные файлы; приложение оставить установленным.

---

## 7. Состояние для следующего агента

- **Сделано (этап 2, мини-фикс №2 T4):** D3-2 — `respondSweep` → `sweepOnIo(prb)` =
  `runBlocking(Dispatchers.IO) { fullSweep(SWEEP_TIMEOUT_MS, SWEEP_CONCURRENCY) }`
  (`SmartPoolStatusServer.kt:98, 112`); D4-остаток — рекрутёр зовёт `markProbe(rtt)` только при `rtt > 0`
  (`SmartPoolRecruiter.kt:130`), cutoff-таймаут больше не пишет `lastProbeOk=false` и не крутит счётчики
  пробы; N1 — `lastProbeOk` в `leader`/`standbys`/`stash`/`cold` (`SmartPoolStatusServer.kt:142,154,163,179`).
  Механизм D4-остатка из §0 **подтверждён** по коду и цифрам отчёта 38 (§2), правка — вариант (а).
- **Тесты:** 2 новых набора (`SmartPoolRecruiterLivenessTest` — 2, `SmartPoolSweepParallelTest` — 2) и
  правки в `SmartPoolProbeStatsTest` (1 ожидание) и `SmartPoolStatusProbeSectionTest` (+1 тест).
  XML: **84 набора / 452 теста / 0 failures / 0 errors / 1 skipped**; линт **0 errors, 296 warnings**;
  `assembleFdroidDebug` **BUILD SUCCESSFUL**. clean-core греп 6 файлов: **0 / 0**.
- **Не сделано намеренно:** ничего не закоммичено/не запушено (коммит — оркестратор), устройство
  `ca8fcf7` не трогалось, ядро не пересобиралось.
- **Файлы этапа:** `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolStatusServer.kt`,
  `.../smartpool/SmartPoolRecruiter.kt`,
  `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolRecruiterLivenessTest.kt` (новый),
  `.../smartpool/SmartPoolSweepParallelTest.kt` (новый),
  `.../smartpool/SmartPoolStatusProbeSectionTest.kt`, `.../smartpool/SmartPoolProbeStatsTest.kt`,
  `docs/reports/39-t4-fix-d3-2-alive.md`, `docs/state/t4.md`.
- **Открыто для этапа 3:** три пункта выше (§6): `/sweep` ≤ ~52,5 с, стабильный `probe.aliveRatio` без
  ручного свипа в течение 8–10 минут, `lastProbeOk` в секциях `/status` + регрессии. После этого T4
  можно закрывать; вопрос владельцу «~90 % живых» остаётся отдельным (код `aliveRatio` и пороги Q5 не
  менялись).
