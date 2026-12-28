# 49 — T5, этап 2: классификация причин отказа нод (реализация T5-1 … T5-9)

**Задача T5 (слова владельца):** «80 % ладно, тоже можно. Но проверить, они не работают потому что мы их
сломали парсингом или еще как? Или просто мёртвые хосты?»

**Что делал этап 2:** не «поднять `aliveRatio`», а сделать отказ **измеримым и объяснимым**: у каждой
упавшей пробы появилась стадия отказа (`connect`/`socks_*`/`tls`/`http_status`/`no_status`/`budget`),
в `/status` и `/sweep` — новые ключи (`failStages`, `byProtocolFail`, `byTrait`, `failMsAvg`, `testUrls`),
в `cold[]` — 5 новых полей; подозреваемые из отчёта 47 §3.4 переведены в тесты; дедуп перестал терять
11 нод среза; найдена и починена **настоящая** поломка парсинга hy2.

**Условия.** Репозиторий `E:\v2rayNG`, ветка `clean-core`, HEAD на входе `5affdaa7`, дерево чистое
(кроме файлов T6 этапа 2 — не трогались). Только `V2rayNG/app/src/**`, `docs/reports/49-…`,
`docs/state/t5.md`, `tmp-agents/trace-49.md`. Устройство (`adb`) не трогалось, коммитов/пушей нет,
ядро/AAR не пересобирались, `libs.versions.toml` не менялся. Секреты (URL подписки, UUID, токены,
заголовки mimicry) в логи/отчёт не попадали.

**Решения оркестратора (§9 отчёта 47) — выполнены:** Q1 порог `≥0.80` PASS принят как критерий приёмки
(в коде порога нет); Q2 T5-6 сделан отдельным пунктом; Q3 `allowInsecure=false` **не тронут** (тест
фиксирует поведение); Q4 мутация hy2 починена минимально; Q5 сеть прогона — пункт чек-листа этапа 3;
Q6 основной URL `gstatic/generate_204` + резервный только при пустом `customTestUrls`, список URL в
`/status`; Q7 таблицы для этапа 3 — в §7.

---

## §1. Что изменено

### 1.1 Изменённые файлы

| Файл | Что | До → После |
|---|---|---|
| `smartpool/SmartPoolBalancer.kt:24–69` | `SmartNodeState`: 5 новых полей отказа + `markProbeOutcome` | было `probeCount/lastProbeAt/lastProbeOk` и `markProbe(rtt)` → добавлены `lastFailStage`, `lastFailMs`, `lastFailAt`, `lastSocksRep`, `lastProbeError`; `markProbe(rtt)` сохранён (перегрузка без новых аргументов), добавлен `markProbeOutcome(outcome)`; успех **стирает** прошлый отказ, `probeCount/lastProbeAt/lastProbeOk` считаются как раньше |
| `smartpool/SmartPoolProber.kt:44–72` | `probeOutcome(...)`, `publicTestUrls()` | было `doProbe(...): Long` → теперь `doProbe(...)` = `probeOutcome(...).rttMs` (контракт `Long` для `probeFunc`/тестов сохранён), добавлен `probeOutcome(): ProbeOutcome` и список публичных тест-URL |
| `smartpool/SmartPoolProber.kt:375–419` | `probeLocalSocks` → `probeLocalSocksOutcome` | было: один/несколько URL, возврат `Long` → теперь возврат `ProbeOutcome`; при нескольких URL наружу идёт самая «глубокая» стадия (`ProbeOutcome.stageRank`), `probeLocalSocks(...): Long` оставлен обёрткой (его использует `SmartPoolManager.kt:277` как `probeFunc` рекрутёра) |
| `smartpool/SmartPoolProber.kt:421–545` | `probeSingleUrl`: классификация стадий | было: 12 точек `return -1L` + один `runCatching{}.getOrDefault(-1L)` → каждая точка выхода называет стадию; `stage` — переменная «где стоим сейчас»; исключение наружу отдаёт класс (`javaClass.simpleName`, **без** `message`); `SocketTimeoutException` → `budget`; `SSLHandshakeException` → `tls`; `readLine() == null` → `no_status`; статус вне 200…399 → `http_status`; `REP != 0` → `socks_connect` + `socksRep` 1…8 |
| `smartpool/SmartPoolProber.kt:500` | T5-5: `skipBytes` → `readFully` | было `cin.skipBytes(skipLen + 2)` → `cin.readFully(ByteArray(skipLen + 2))`; поведение/бюджет те же, исчезли ложные `tls`/`no_status` от недопропущенных байтов |
| `smartpool/SmartPoolProber.kt:120, 215, 273, 356` | места вызова пробы | было `val rtt = doProbe(...); node.markProbe(rtt)` → `val outcome = probeOutcome(...); node.markProbeOutcome(outcome); val rtt = outcome.rttMs` (fast-race, ring, fullSweep, cold-sweep); **логика `latencyMs`/`failCount`/`lastSuccessTime` не менялась** |
| `smartpool/SmartPoolProber.kt:548–592` | новый `data class ProbeOutcome` | словарь стадий: `ok`, `connect`, `socks_greeting`, `socks_auth`, `socks_connect`, `tls`, `http_status`, `no_status`, `budget`, `io`, `custom` (подменённая проба в тестах), `unknown` |
| `smartpool/SmartPoolProber.kt:285–318` | `fullSweep`: новые поля результата и одна строка лога | было 9 полей `SweepResult` → + `failStages`, `byProtocolFail`, `byTrait`, `failMsAvg`, `testUrls`; строка `📊 [Sweep]` дописана `failStages=` (top-3) и `byTraitTop=`, обрезана до 400 символов |
| `smartpool/SmartPoolProber.kt:681–724` | T5-3: `SmartPoolProbeStats.traitKeys/traitBuckets` | было: только `groupBy` по протоколу/сети → добавлены корзины по 13 признакам (`protocol/network/security/flow/obfs/headerType/xhttpMode/alpn/fp/extra/insecure/sni/pbk`), фильтр `total >= 3`, top-20, сортировка по размеру корзины |
| `smartpool/SmartPoolProber.kt:726–767` | T5-2: `failStages`, `failStagesByProtocol`, `failMsAvg`, расширенный `summary` | было `summary(nodes)` с 8 ключами → `summary(nodes, testUrls)` с прежними 8 (значения не менялись) + 5 новых в конце |
| `smartpool/SmartPoolStatusServer.kt:181–186` | `/status`, `cold[]` | после `lastProbeOk` добавлены `lastFailStage`, `lastFailMs`, `lastFailAt`, `lastSocksRep`, `lastProbeError` (у живых — `null`/0) |
| `smartpool/SmartPoolStatusServer.kt:205` | `/status`, секция `probe` | `summary(allNodes)` → `summary(allNodes, prober?.publicTestUrls().orEmpty())`; секция `subUpdate` от T6 не тронута |
| `smartpool/SmartPoolConstants.kt:21` | T5-7: резервный тест-URL | добавлен `TEST_URL_RESERVE = "https://cp.cloudflare.com/generate_204"`; `SWEEP_TIMEOUT_MS=3000`, `SWEEP_CONCURRENCY=12`, `INITIAL_SWEEP_TIMEOUT_MS=2500`, `INITIAL_SWEEP_CONCURRENCY=12`, `PROBE_TIMEOUT_MS=5000` **не менялись** |
| `smartpool/SmartPoolNodeFilter.kt:42–76` | T5-6: ключ дедупа | было `proto://host:port#u=#k=#n=#p=#h=#s=` → добавлены `#sec=#fl=#al=#fp=#ob=#obp=<hash>#xm=#ht=#sid=#spx=#ex=<hash>`; `obfsPassword` и `xhttpExtra` только хэшем (`hashPart`), `insecure` в ключ не входит (`null` и `false` — одно значение) |
| `core/CoreOutboundProtocolBuilder.kt:133–147` | Q4: `toOutboundHysteria2` без мутации | было `profileItem.network = "hysteria"; profileItem.alpn = "h3"` → `val effective = profileItem.copy(network = HYSTERIA, alpn = "h3")` и работа с копией; **outbound JSON не изменился** (hy2 всегда `hysteria` + `alpn: ["h3"]`) |
| `fmt/Hysteria2Fmt.kt:36–42` | T5-4 (найдено тестом): `network` для hy2 | было: `getItemFormQuery` ставит `config.network = queryParam["type"] ?: "tcp"` → у любой `hysteria2://…?sni=…` профиль получал `network = "tcp"`; теперь после `getItemFormQuery` возвращается `NetworkType.HYSTERIA.type` |

### 1.2 Новые файлы (все — тесты)

`V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/`: `SmartPoolProbeStageTest.kt`,
`SmartPoolStatusFailStageTest.kt`, `SmartPoolProbeTraitBucketsTest.kt`, `SmartNodeVmessOutboundTest.kt`,
`CoreOutboundAllowInsecureTest.kt`, `CoreOutboundHysteria2MutationTest.kt`,
`Hysteria2NetworkRoundTripTest.kt`, `SmartPoolDedupTraitKeyTest.kt`.

### 1.3 Что НЕ менялось (инварианты §5 отчёта 47)

- Формула `alive`/`dead`/`unprobed`/`aliveRatio` (`SmartPoolProbeStats.summary`), `effectiveRTT`,
  `healthScore`, `isDead`, политика F4 (лидер/стендби/кулдауны/рекрутёр) — без изменений.
- `probe{total,probed,unprobed,alive,dead,aliveRatio,byProtocol,byNetwork}` — те же значения и тот же
  порядок; `lastProbeOk` в `leader/standbys/stash/cold` на месте; `routing`, `subUpdate` (T6) не тронуты.
- `/sweep`: прежние 9 ключей в прежнем порядке + новые в конце; single-flight 409 `{"busy":true}`;
  `elapsedMs ≤ ceil(N/12)×3000` (54 000 мс для 212 нод) — бюджет пробы не менялся.
- `buildMultiInboundConfig` и его вызывающие не тронуты; `rules = cand + 3` при `packs=0`;
  порядок `socks-10807` (0) → блоклист → ноды → паки → `PRIVATE_IP_LIST`; порты `10807/10808/29998/30001+`.
- Формат телеметрии `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` и
  `SmartPool: [Filter] invalid=… dedup=…` — не менялся.
- `SmartPoolProber.probeSingleUrl`/`probeLocalSocks` — число попыток, таймауты и число соединений на URL
  прежние; классификация только переиспользует уже открытый сокет.

---

## §2. Как теперь устроено

### 2.1 Классификация стадии отказа (T5-1)

```
probeOutcome(port, timeoutMs)                       SmartPoolProber.kt:44
  ├─ probeFunc != null  → ProbeOutcome(rtt, "custom" | "ok")          (тесты, рекрутёр)
  └─ probeLocalSocksOutcome(port, timeoutMs)        :379
        ├─ 1 URL   → probeSingleUrl(...)            :421   (классифицирует всё внутри)
        └─ N URL   → параллельно в один бюджет safeTimeout, первый ok побеждает;
                     если все упали — наружу отдаётся самая «глубокая» стадия (stageRank)

probeSingleUrl: stage = «где проба стоит сейчас»
  connect ───────────────► не открылся 127.0.0.1:3000X (ConnectException / таймаут входа)
  socks_greeting ────────► приветствие ≠ 05 02 (ядро просит другой метод аутентификации)
  socks_auth ────────────► ответ на user/pass ≠ 01 00 (несовпадение poolSessionToken)
  socks_connect (+REP) ──► CONNECT-ответ с REP ≠ 0 (0x01…0x08 — код сохраняется в lastSocksRep)
  tls ───────────────────► startHandshake() бросил (SSLHandshakeException, ALPN, SNI, allowInsecure)
  http_status ───────────► ответили, но статус вне 200…399
  no_status ─────────────► readLine() == null (соединение закрыто без ответа)
  budget ────────────────► вышло время пробы (arm() == false или SocketTimeoutException)
  io ────────────────────► прочие исключения ввода-вывода (класс — в lastProbeError)
```

Стадия — **точка** отказа, не причина (риск R1 отчёта 47): сброс соединения нодой и ядром одинаково
выглядит как `no_status`, а `socksRep=0x04` может прийти и от ядра, и от ноды. Рядом со стадией всегда
лежит класс исключения (`javaClass.simpleName`, `message` не хранится — там хост/порт).

`SmartNodeState` (`SmartPoolBalancer.kt:24–69`): `lastFailStage`, `lastFailMs`, `lastFailAt`,
`lastSocksRep`, `lastProbeError`. Успешная проба **стирает** прошлый отказ (иначе `/status` держал бы
старую стадию у живой ноды). `markProbe(rtt)` (им пользуется рекрутёр, `SmartPoolRecruiter.kt:130`)
ставит `unknown` при `rtt <= 0`, поэтому поведение D4-остатка («cutoff-таймаут не флипает
`lastProbeOk`») не изменилось.

### 2.2 Признаковые корзины «упавшая ↔ живая» (T5-3)

`SmartPoolProbeStats.traitKeys(node)` — 13 признаков из `ProfileItem`, только из ограниченного набора
значений (никаких адресов/UUID/паролей): `protocol:<p>`, `network:<n>`, `security:<s|none>`,
`flow:<f|none>`, `obfs:<o|none>`, `headerType:<h|none>`, `xhttpMode:<m|none>`, `alpn:<a|none>`,
`fp:<f|none>`, `extra:<yes|no>`, `insecure:<true|false>`, `sni:<yes|no>`, `pbk:<yes|no>`.
`traitBuckets(nodes, minTotal = 3, limit = 20)` — чистая функция, корзины с `total >= 3`, top-20 по
`total`, значения те же, что в `groupBy` (`total/probed/alive/dead/unprobed/aliveRatio`).

### 2.3 Новые ключи `/status` и `/sweep` (T5-2, T5-7)

`/status` → `probe` (новые ключи **после** прежних восьми):

```
probe{ total, probed, unprobed, alive, dead, aliveRatio, byProtocol{…}, byNetwork{…},
       failStages{"socks_connect":N,"tls":N,…},      // сумма = probe.dead
       byProtocolFail{"vless":{"socks_connect":N,…}}, // ≤ 4 протокола × ≤ 12 стадий
       byTrait{"security:reality":{total,probed,alive,dead,unprobed,aliveRatio},…},
       failMsAvg: 1333,                               // среднее lastFailMs по мёртвым, целое, мс
       testUrls["https://www.gstatic.com/generate_204","https://cp.cloudflare.com/generate_204"] }
```

`/status` → `cold[]` (новые поля **после** `lastProbeOk`, старые поля и их порядок не менялись):
`lastFailStage`, `lastFailMs`, `lastFailAt`, `lastSocksRep`, `lastProbeError` — `null`/0 у живых.
В `leader/standbys[]/stash[]` новые поля не добавлялись (компактность).

`/sweep` → прежние 9 ключей (`elapsedMs,total,alive,dead,unprobed,aliveRatio,byProtocol,byNetwork,
deadByProtocol`) + `failStages`, `byProtocolFail`, `byTrait`, `failMsAvg`, `testUrls`.
`testUrls`: основной `gstatic/generate_204`, резервный `cp.cloudflare.com/generate_204` — **только**
когда пул не задал `customTestUrls` (Q6); при `busy` ответ по-прежнему `409 {"busy":true}`.

### 2.4 Ключ дедупа (T5-6)

```
было:  proto://host:port#u=<pass|user>#k=<pbk|sni|host>#n=network#p=path#h=host#s=serviceName
стало: … те же 7 сегментов …
       #sec=<security>#fl=<flow>#al=<alpn>#fp=<fp>#ob=<obfs>
       #obp=<hash(obfsPassword)>#xm=<xhttpMode|mode>#ht=<headerType>
       #sid=<shortId>#spx=<spiderX>#ex=<hash(xhttpExtra)>
```

`obfsPassword` и `xhttpExtra` — только `Integer.toHexString(hashCode())` (`SmartPoolNodeFilter.kt:72`),
открытым текстом в ключ не попадают. `insecure` не входит: `""` и `"0"` — одно и то же `false`.
По срезу отчёта 47 (`docs/sub-nodes.txt`, 234 URI) это возвращает в пул **+11 нод (4,7 %)**:
дедуп 234 → **229** вместо 218 (`cand` вырастет примерно на столько же, порты `30001…30000+cand`).

### 2.5 Лог-строки (T5-9)

Одна строка на обмер вместо построчных — `SmartPoolProber.kt:314`:

```
📊 [Sweep] total=212 alive=87 dead=125 unprobed=0 aliveRatio=0.41 elapsedMs=19880 byProtocol=vless:53/162,hysteria2:25/37
failStages=socks_connect:97,tls:20,budget:8 byTraitTop=alpn:none=81/173
```

(строка обрезается до 400 символов; если падений нет — `failStages=-`). Других INFO-строк добавлено не
было: `🔬 [Probe]`/`🧮 [Trait]` не понадобились — всё видно в `/status`.

### 2.6 Найденная причина «hy2 в корзине tcp» (T5-4, отчёт 47 §3.4-3)

`Hysteria2Fmt.parse` ставит `network = "hysteria"`, но затем при непустом query вызывает
`getItemFormQuery(config, queryParam)`, где `config.network = queryParam["type"] ?: "tcp"`
(`FmtBase.kt:63`). У `hysteria2://…?sni=…` параметра `type` нет → профиль получал `network = "tcp"`.
Именно поэтому в `probe.byNetwork` отчётов 40/44/46 ключа `hysteria` не было, а 37 hy2-нод считались
в `tcp`. Мутация `toOutboundHysteria2` (до Q4) маскировала это для outbound-JSON, но не для метаданных
профиля. Починка: одна строка в `Hysteria2Fmt.kt:39` (после `getItemFormQuery` возвращается
`NetworkType.HYSTERIA.type`) + тест `Hysteria2NetworkRoundTripTest`.

---

## §3. Тесты

### 3.1 Числа (XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, полный прогон последним)

| | Наборов | Тестов | failures | errors | skipped |
|---|---|---|---|---|---|
| База до этапа 2 (T6 этап 2, `5affdaa7`) | 99 | 558 | 0 | 0 | 1 |
| **После T5 этапа 2** | **107** | **593** | **0** | **0** | **1** |

+8 наборов / +35 тестов — ровно 8 новых классов ниже; ни один существующий тест не менял ожиданий
(см. 3.3). Прогон: `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
→ `BUILD SUCCESSFUL in 2m 58s`; до него — фильтрованный прогон новых и затронутых наборов (зелёный).

### 3.2 Новые наборы

| Набор | Тестов | Что проверяет |
|---|---|---|
| `SmartPoolProbeStageTest` (T5-1, T5-5) | 9 | fake-SOCKS5 на `ServerSocket(0)` (`127.0.0.1`), цель `http://probe.test.local/generate_204`: полный ответ → `stage=ok, rtt>0`, `doProbe` по-прежнему `Long>0`; **T5-5**: ответ, отдаваемый по 1 байту (5 мс между байтами) → `stage=ok`; `REP=0x05` → `stage=socks_connect, socksRep=5`; приветствие `05 00` → `socks_greeting`; `01 01` → `socks_auth`; `403` → `http_status`; сокет закрыт без ответа → `no_status`; молчащий сервер → `stage=budget`, `errorClass=SocketTimeoutException`, `elapsed<1500` при `timeoutMs=300`; закрытый порт → `stage=connect`, `errorClass=…ConnectException` |
| `SmartPoolStatusFailStageTest` (T5-2, T5-7) | 4 | `/status`: `probe.keys` первые 8 — прежние в прежнем порядке, новые 5 — следом; `sum(failStages) == probe.dead`; `byProtocolFail`; `failMsAvg = 1333` (1200+800+2000)/3; `byTrait` `security:reality` 2/3 (`aliveRatio 0.67`) против `security:tls` 0/3; `cold[]`: 12 прежних полей в прежнем порядке + 5 новых, `lastSocksRep=4`, `lastProbeError=SocketException`, у живого лидера `lastProbeOk=true`; успех стирает прошлую стадию; `/sweep`: 9 прежних ключей + 5 новых, `failStages` сумма = `dead`, `testUrls` = `[gstatic, cloudflare]`, тот же список в `probe.testUrls` |
| `SmartPoolProbeTraitBucketsTest` (T5-3) | 4 | чистая функция: `security:reality` 2/3 и `security:tls` 0/3; корзины `total < 3` отброшены; сортировка по `total` и ограничение `limit`; `traitKeys` не содержат `extra`/`obfs-password`/адреса сервера |
| `SmartNodeVmessOutboundTest` (T5-4) | 2 | URI-vmess (`scy`/`auto`) → `settings.security="auto"`; JSON-ветка (`users[0].encryption` отсутствует) → `method="none"` → `security:"none"` — известный остаток вне T5, зафиксирован тестом |
| `CoreOutboundAllowInsecureTest` (T5-4, Q3) | 3 | `insecure=true` → `tlsSettings.allowInsecure == false` (HotFix не трогали); `pinnedCA256` → `pinnedPeerCertSha256` проходит; `reality` → `realitySettings.allowInsecure == false` |
| `CoreOutboundHysteria2MutationTest` (T5-4, Q4) | 4 | outbound-JSON прежний (`network=hysteria`, `alpn=["h3"]`, `hysteriaSettings.version=2`); после конвертации `profile.network`/`profile.alpn` **не изменились**; объявленный `alpn=h3,h2` в профиле сохраняется; распарсенный hy2 не теряет `hysteria` |
| `Hysteria2NetworkRoundTripTest` (T5-4) | 4 | `Hysteria2Fmt.parse("hysteria2://…?sni=…")` → `network="hysteria"` (было `tcp`); JSON-round-trip профиля сохраняет `network`/`alpn`/`password`; `networkKey` = `hysteria` для распарсенного и `tcp` для профиля без `network`; `protocol:hysteria2` 1/3 и `obfs:salamander` не попадает в корзины (`total<3`), секретов в признаках нет |
| `SmartPoolDedupTraitKeyTest` (T5-6) | 5 | каждый из 11 новых признаков (`security/flow/alpn/fp/obfs/obfsPassword/xhttpMode/headerType/shortId/spiderX/xhttpExtra`) разделяет ноды с одинаковым эндпоинтом (обе остаются в пуле); полные дубли по-прежнему склеиваются, имя из авто-группы заменяется; `insecure` в ключ не входит; `obfs-password`/`extra` — только хэш, открытого текста в ключе нет; у ноды без признаков сегменты пустые |

### 3.3 Существующие тесты: проверены, ожидания НЕ менялись (и почему)

T5-6 меняет ключ дедупа, поэтому все наборы, где зашиты числа `cand`/портов/правил, были проверены —
изменения не потребовались, потому что сравниваемые в них ноды различаются теми признаками, которых в
ключе и так не было, либо совпадают по всем новым сегментам (все они пустые):

- `SmartPoolNodeFilterTest` (`dedup=2->1`) — дубли различаются только `remarks`;
- `SmartPoolNodeFilterTransportDedupTest` (`2->2`, `5->5`, `2->1`) — различаются `network/path/host/serviceName`, уже в ключе;
- `SmartPoolMultiSubTest` (3 ноды), `SmartPoolCandidateScopeTest` (`5->5`), `SmartPoolDeduplicationTest`,
  `SmartUniversalNodeParsingTest` (`2->1` — одинаковые `pbk`, остальные признаки пустые);
- `SmartPoolConfigBuilderRoutingPackTest` (числа не сдвинулись: `nodes=150, inbounds=151, outbounds=153,
  rules=352` при 200 правилах пака), `SmartPoolResourceBenchmarkTest` (синтетические ноды с разными
  портами; файл с `println(` не открывался на правку);
- `SmartPoolStatusProbeSectionTest`, `SmartPoolProbeStatsTest`, `SmartPoolFullSweepTest`
  (`byNetwork.tcp == 10`, в т.ч. hy2-нода, у которой `network` не задан — не изменилось),
  `SmartPoolSweepDeadlineTest`, `SmartPoolSweepParallelTest`, `SmartPoolRecruiterLivenessTest`;
- `Hysteria2FmtTest` (14), `SmartSubFetcherTelemetryTest`, `SubParseTelemetryTest` — правка
  `Hysteria2Fmt.parse` (`network=hysteria`) ни одно ожидание не сдвинула (`network` в этих тестах не
  проверялся).

---

## §4. Clean-core, линт, сборка

- **Грепы по 15 изменённым/новым файлам** (`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|
  V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|println\(`): **0 совпадений**.
- **Линт** `:app:lintFdroidDebug` → `BUILD SUCCESSFUL`, `lint-results-fdroidDebug.txt`:
  **0 errors / 289 warnings** (база была 0 / 289 — варнингов не прибавилось).
- **Сборка** `:app:assembleFdroidDebug` → **BUILD SUCCESSFUL** (2m 54s, `41 actionable tasks`).
- UI не добавлялся (только Compose-путь не затронут вообще), `res/layout/*.xml`, `*Binding`, адаптеров
  RecyclerView нет, ядро/AAR и `libs.versions.toml` не трогались, `master` не мержился.
- **Логи:** новых INFO-строк — одна (`📊 [Sweep]` с `failStages=`/`byTraitTop=`), без адресов/UUID/
  URL подписки; `errorClass` — только `javaClass.simpleName`; секреты (`obfs-password`, `extra`) в
  ключе дедупа и в признаках только хэшем/`yes|no`.

---

## §5. Отклонения от плана и решения

1. **Отклонение (осознанное, Q4 + найдено тестом):** правка `fmt/Hysteria2Fmt.kt:39` — `network = hysteria`
   после `getItemFormQuery`. В плане этапа 2 (§4 отчёта 47) этой строки не было; тест
   `Hysteria2NetworkRoundTripTest` показал, что без неё hy2-ноды остаются с `network="tcp"`, и корзина
   `byNetwork:hysteria` (и признак `network:` у hy2) остаётся недостоверной. **Следствие для приёмки:**
   в `/status.probe.byNetwork` и `/sweep.byNetwork` появится ключ `hysteria`, а `tcp` уменьшится на число
   hy2-нод (в срезе отчёта 46: `tcp 127 → ~90`, `hysteria ~37`); outbound-JSON hy2 не менялся. Остальные
   значения `byNetwork`/`byProtocol` не сдвигаются. Это изменение старого ключа, разрешённое
   предупреждением R11 отчёта 47 (корзина `tcp` смешивала QUIC с TCP).
2. **`allowInsecure=false` не тронут** (Q3). Тест `CoreOutboundAllowInsecureTest` фиксирует: нода с
   `insecure=1` и без `pinnedCA256` получит `allowInsecure=false` и упадёт на самоподписанном
   сертификате; `pcs`/`pinSHA256` работает. Решение о снятии HotFix — **отдельно владельцу, вне T5**.
3. **`vmess` `security = method` не тронут** (в плане T5-4 — только фиксация): URI-ветка даёт `auto`,
   JSON-ветка — `none`. Зафиксировано `SmartNodeVmessOutboundTest`; в текущем срезе владельца `vmess=0`.
4. **`probeOutcome` сделан не `suspend`**, а обычной блокирующей функцией: `doProbe`/`probeFunc` —
   блокирующие, вызовы идут из `launch` на `Dispatchers.IO`; `suspend` не дал бы ничего, кроме лишних
   обёрток в тестах. Сигнатуры `doProbe(...): Long` и `probeLocalSocks(...): Long` сохранены.
5. **Добавлена стадия `custom`** (и `unknown`) сверх словаря §4 отчёта 47: `custom` — проба подменена
   `probeFunc` в тестах (иначе стадию нечем было назвать), `unknown` — `markProbe(rtt<=0)` из рекрутёра
   и старых вызовов. В `/status.failStages` они видны наравне с остальными.
6. **`testUrls` попал и в `/status`, и в `/sweep`** (в плане T5-7 — «в `probe`/`SweepResult`»):
   `probe.testUrls` = `prober.publicTestUrls()`, `SweepResult.testUrls` — тот же список.
7. **Резервный URL** (`cp.cloudflare.com/generate_204`) включается только при пустом `customTestUrls`
   (Q6); при двух URL проба идёт в два соединения через пул параллельно в один бюджет (`safeTimeout`),
   первый `ok` побеждает. Таймауты/параллельность sweep не менялись.
8. **`cold[]` получил 5 новых полей** (как в плане), `leader/standbys[]/stash[]` — нет; `lastProbeOk`
   перестал быть последним ключом `cold[]` (зафиксировано в §2.3 и проверяется тестом на порядок).
9. **T5-8 (независимая перепроверка с ПК) не сделана** — см. §6; шаги для этапа 3 расписаны там же.

---

## §6. Риски и что осталось

- **R1 (из отчёта 47) остаётся:** стадия — точка отказа, не причина. `no_status` одинаково выглядит для
  сброса нодой и ядром; `socksRep=0x04` может прийти и от ядра, и от ноды. В отчёте этапа 3 писать
  «стадия = где упали», причину выводить по совокупности (`failStages` + `byTrait` + сеть прогона).
- **R2:** `errorClass` — только `simpleName`, `message` не хранится. Проверено тестом
  (`SocketTimeoutException`), секретов в `cold[]` нет.
- **R3:** лог вырос на одну строку на обмер (≤ 400 символов), построчных INFO-строк не добавлено.
- **R4:** `/status` вырос: `cold[]` +5 полей × ~203 ≈ +8–10 КБ, `probe` +5 ключей (≈ +2–3 КБ: `byTrait`
  до 20 корзин, `byProtocolFail` ≤ 4×12). Если на устройстве JSON станет > 45 КБ — урезать `cold[]` до
  3 полей (`lastFailStage`, `lastFailMs`, `lastProbeError`), не трогая `probe`.
- **R5:** `aliveRatio`/`alive`/`dead` не должны сдвинуться (T5-1…T5-5, T5-7, T5-9 формулу не меняют);
  **T5-6 меняет `cand`** (+11 нод на срезе 234 URI), поэтому `alive/total` и порты вырастут — новые
  ожидания в §7.
- **R6:** потоков/соединений на пробу не добавлено, кроме резервного URL (второе соединение через пул в
  пределах того же бюджета; `12 × 2 = 24 < MAX_CONCURRENT_SOCKETS = 64`). Ожидание `elapsedMs` для
  212 нод — 15–20 с (граница 54 000 мс). Проверить на устройстве; если `elapsedMs` вырастет заметно —
  вернуть `testUrls = [TEST_URL_FALLBACK]` (резервный URL — настройкой).
- **R11 (закрыт частично):** `byNetwork` для hy2 теперь достоверен (`hysteria`), но только для URI-ветки;
  JSON-ветка (`SmartSubFetcher.createProfileFromOutboundMap`) по-прежнему может отдать профиль hy2 без
  `network` (тогда он снова попадёт в `tcp`) — тест это фиксирует как факт, правка вне T5.
- **HTTP-код ответа не различается:** при `stage=http_status` код (403/502/…) не сохраняется (в
  `ProbeOutcome` нет поля под него, добавлять не стал — вне плана). Если на устройстве будет много
  `http_status`, на этапе 3 стоит добавить код в `lastFailError` (например `"http_403"`).
- **T5-8 (независимая перепроверка, P3) — НЕ сделана** (вне приложения, требует внешней сети): с ПК
  взять 20 нод из разных стадий (по 5) и прогнать: (1) TCP-connect `host:port` (таймаут 3 с);
  (2) TLS-handshake с нужным SNI без данных протокола (`ssl`/`openssl s_client`); (3) для
  `security=reality` — только «не проверить этим способом»; (4) `xray` (`go install
  github.com/xtls/xray-core@latest`) с локальным socks-инбаундом и outbound-JSON из
  `CoreOutboundBuilder.convert` → `curl --socks5-hostname 127.0.0.1:1080` (внешний клиент, независимый
  от нашего ядра). Печатать только счётчики, не адреса.
- **`*Binding`/UI:** ничего не добавлялось; `docs/reports/48-*`, `docs/state/t6.md`, `trace-48/51` не
  трогались.

---

## §7. Чек-лист этапа 3 (отчёт **50**)

> Всё делать **в приложении** v2rayNG (debug `com.v2ray.ang.fdroid`), APK **этого этапа** через
> `adb -s ca8fcf7 install -r`, подписка `import sub`, проверить, что работает **не только лидер**.
> Порог владельца: **≥ 0.80 PASS**, **0.70…0.80 WARN с разбором**, **< 0.70 FAIL**; отдельный
> FAIL-триггер — признак с `aliveRatio < 0.2` при `≥ 0.9` у остальных.

**Статика и установка**

1. `adb -s ca8fcf7 install -r` APK этапа; свежий `lastUpdateTime`, `versionName=2.3.10`.
2. XML: **107 наборов / 593 теста / 0 failures / 0 errors / 1 skipped**; линт **0 errors / 289 warnings**;
   `assembleFdroidDebug` BUILD SUCCESSFUL; clean-core грепы изменённых файлов = 0 (подтвердить заново).
3. **Сеть прогона (Q5):** перед снятием чисел зафиксировать egress/страну через `10807`
   (`curl http://127.0.0.1:10807/cdn-cgi/trace` или аналог) рядом с числами — как в отчёте 46 §3.2.
   Прогон без зафиксированной сети несравним (0,87 FI против 0,41 RU).
4. В приложении: `import sub`, профиль `Overseas Auto`, VPN поднят; в логе старта:
   `[Filter] invalid=… dedup=…`, `raw=… cand=…`,
   `built multi-inbound config: nodes=…, inbounds=…, outbounds=…, rules=…`; `nodes == cand`,
   `rules = cand + 3` при `packs=0`.

**Новые ожидаемые числа после T5-6 (обязательно сверить, этап 3 не должен упасть на старых)**

| Что | База (отчёты 40/46) | Ожидание после T5-6 |
|---|---|---|
| Дедуп среза 234 URI | 234 → 218 | 234 → **229** (+11 нод; 8 групп коллизий по `spx/extra/security/alpn/headerType/sid`) |
| `cand` пула | 212 | **215…223** (на 11 больше, чем дал бы старый ключ на том же срезе; точное число взять из строки `raw=… cand=…`) |
| Порты `3000X` | `30001…30000+cand` | `30001…30000+cand` без пропусков, `cand` новый; + `10807`, `10808`, `29998` |
| `alive/total` | 87/212 (отчёт 46) | `alive` ±2 ноды, `total = cand` — сравнивать `aliveRatio`, а не абсолютные `alive` |
| `byNetwork` | `tcp 127`, ключа `hysteria` нет | **`hysteria ≈ 37`**, `tcp ≈ 90` (минус hy2), остальные корзины без изменений |
| `/sweep elapsedMs` | 15 284…19 880 мс | ≤ 54 000 мс для 212 (ожидание 15–22 с; резервный URL добавляет второе соединение) |

**`/status` и `/sweep`**

5. `curl http://127.0.0.1:29998/status` → есть `probe.failStages` (сумма == `probe.dead`),
   `probe.byProtocolFail`, `probe.byTrait`, `probe.failMsAvg`, `probe.testUrls`;
   `cold[].lastFailStage/lastFailMs/lastFailAt/lastSocksRep/lastProbeError`; **прежние ключи и их порядок
   целы** (свергнуть с §3.2 отчёта 47), `lastProbeOk` на месте, `subUpdate` (T6) на месте.
6. `GET /sweep` → 200, `elapsedMs ≤ 54 000`, в теле прежние 9 ключей + `failStages`, `byProtocolFail`,
   `byTrait`, `failMsAvg`, `testUrls`; конкурентный второй `/sweep` → `409 {"busy":true}` (t < 0.1 с).
7. В строке `📊 [Sweep]` — нет адресов/UUID/URL подписки; `failStages=` и `byTraitTop=` присутствуют.

**Главный разбор (ответ владельцу) — заполнить на устройстве**

Таблица 1 — стадия → count (из `probe.failStages`; сумма = `probe.dead`):

| Стадия | count | доля от dead | что означает |
|---|---|---|---|
| `connect` | | | наш слой: порт пула/ядро не приняли пробу |
| `socks_greeting` | | | ядро ответило другим методом аутентификации |
| `socks_auth` | | | несовпадение `poolSessionToken` (наш слой) |
| `socks_connect` | | | CONNECT не прошёл (ядро не достучалось до ноды) |
| `tls` | | | TLS: сертификат/SNI/ALPN/`allowInsecure` |
| `http_status` | | | ответили, но статус вне 200…399 |
| `no_status` | | | соединение закрыто без ответа |
| `budget` | | | не успели за `timeoutMs` |
| `io` / `unknown` / `custom` | | | прочее |

Таблица 2 — признак → alive/total (из `probe.byTrait`, корзины `total ≥ 3`, top-20):

| Признак | alive/total | aliveRatio | вывод |
|---|---|---|---|
| `protocol:vless` | | | |
| `protocol:hysteria2` | | | |
| `protocol:shadowsocks` | | | |
| `protocol:trojan` | | | |
| `network:tcp` | | | |
| `network:xhttp` | | | |
| `network:grpc` | | | |
| `network:ws` | | | |
| `network:hysteria` | | | (появится впервые) |
| `security:reality` | | | |
| `security:tls` | | | |
| `obfs:salamander` | | | |
| `alpn:h2` / `h2,http/1.1` / `h3` | | | |
| `fp:firefox` / `chrome` / … | | | |
| `flow:xtls-rprx-vision` | | | |
| `extra:yes` / `extra:no` | | | |
| `xhttpMode:auto` / `packet-up` | | | |
| `insecure:true` | | | |

Одна строка-вывод: **«ноды не работают потому что `<стадия>` у `<признак>`, это `<наш баг | сеть
прогона | мёртвые хосты>`»**.
Критерии: доля «наших» стадий (`connect` + `socks_greeting` + `socks_auth`) < 2 % — PASS-сторона;
если ≥ 2 % — искать причину в слое пула/ядра (порт, токен, ядро); если преобладает `socks_connect` /
`no_status` / `budget` и падает один класс транспортов — это сеть прогона; если падают все транспорты
равномерно и `failMsAvg` маленькое (быстрый отказ) — мёртвые хосты.
Тот же срез повторить в двух сетях, если есть возможность (0,87 FI против 0,41 RU) — сравнить
`failStages`: одинаковы ли причины.

**Не регресс и уборка**

8. `10808 socks → 204`, `10807 socks/http → 204`, egress `10808` ≠ домашний IP; лидер меняется,
   стендби 8/8; «не только лидер» (3+ порта `3000X` → 204); LISTEN = `30001…30000+cand` +
   `10807/10808/29998`; `FATAL EXCEPTION`/`EMPTY pool`/`invalid filter regex` — 0.
9. `adb -s ca8fcf7 forward --remove-all` / `reverse --remove-all`, `http.server` остановить, временные
   файлы удалить, `worklog-49.md` удалить; `trace-49.md` и `docs/state/t5.md` оставить;
   `git status --short` — только отчёт 49/state/trace (+ APK-артефакты не в git).
10. Если `aliveRatio` < 0.70 — не вердикт, а разбор по таблицам 1–2 + T5-8.

---

## §8. Состояние для следующего агента

- **Ветка `clean-core`, HEAD `5affdaa7`** (коммитов/пушей нет — все правки в рабочем дереве).
- **Изменённые файлы (7):** `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolProber.kt`,
  `.../smartpool/SmartPoolBalancer.kt`, `.../smartpool/SmartPoolStatusServer.kt`,
  `.../smartpool/SmartPoolNodeFilter.kt`, `.../smartpool/SmartPoolConstants.kt`,
  `.../core/CoreOutboundProtocolBuilder.kt`, `.../fmt/Hysteria2Fmt.kt`.
- **Новые файлы (8):** тесты `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/`
  `SmartPoolProbeStageTest.kt`, `SmartPoolStatusFailStageTest.kt`, `SmartPoolProbeTraitBucketsTest.kt`,
  `SmartNodeVmessOutboundTest.kt`, `CoreOutboundAllowInsecureTest.kt`,
  `CoreOutboundHysteria2MutationTest.kt`, `Hysteria2NetworkRoundTripTest.kt`,
  `SmartPoolDedupTraitKeyTest.kt`.
- **Документы:** этот отчёт (`docs/reports/49-t5-node-liveness-fix.md`), `docs/state/t5.md` (секция
  «Этап 2 (отчёт 49)»), `tmp-agents/trace-49.md` (не удалять). `tmp-agents/worklog-49.md` не создавался.
- **Числа:** XML — **107 наборов / 593 теста / 0 failures / 0 errors / 1 skipped**; линт —
  **0 errors / 289 warnings**; `assembleFdroidDebug` — **BUILD SUCCESSFUL**; clean-core грепы — 0.
- **Не сделано:** T5-8 (независимая перепроверка с ПК, вне приложения) — шаги в §6; проверка на
  устройстве (этап 3, отчёт **50**); HTTP-код при `stage=http_status` не различается.
- **Следующий отчёт этапа 3 — 50.** Чужие файлы (`docs/reports/48-*`, `51-*`, `docs/state/t6.md`,
  `tmp-agents/trace-48/51.md`) не трогались; `docs/sub.md`, `docs/sub-nodes.b64` не читались.

