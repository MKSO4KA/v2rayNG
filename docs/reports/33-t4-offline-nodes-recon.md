# 33 — T4, этап 1: разведка «ноды не должны быть офлайн» (>50% офлайн = сбой парсинга/ядра)

Задача T4 (владелец, 2026-12-27, дословно):

> нет, не должны быть офлайн, это как типа вопрос. если множество нод офлайн, более 50%, то такого
> точно быть не должно, провайдер обновляет сервера и ноды очень часто по идее. и там 90% должно
> быть живых, если у нас не так, значит где-то в парсинге сбой.

Суть: провайдер часто обновляет сервера/ноды, поэтому ~**90%** нод должны быть живыми; **>50% офлайн** —
ненормально, значит сбой в парсинге/ядре/обработке. Нужно понять, сколько нод реально живых и где
теряются/ломаются ноды. Связано с T2 (отчёт 29).

Этап 1: только разведка и план. Код не правился, gradle/make не запускались, устройство не трогалось
(параллельно идёт T3). Ветка `clean-core`, HEAD `7ff5740c`. Trace: `tmp-agents/trace-33.md`.

---

## 1. Что уже известно из T2 (отчёт 29) — числа для сверки

Пул `Overseas Auto` на устройстве `ca8fcf7` (прогон 21:12–21:26 UTC, 14 мин):

- `scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=468 cand=150`;
- `nodes=150, inbounds=151, outbounds=153, rules=153`, `pool size: 150, portLimit: 256`;
- 150 LISTEN в `30001…30150`; 10807/10808/29998 LISTEN; FD 475 из 32768;
- `Active Ring calibrated`: 7→9→9→10→11→13→20 alive; лидер менялся 6 раз, `latencyMs` 204…265 мс;
- стендби 8/8 с `latencyMs > 0`; `failCount > 0` у **1** из 150; стэш 0…4;
- `cold` **137…141** из 150; `latencyMs = -1` у **84…87**; известная задержка у **53…56** (min 172 мс);
- `EMPTY pool`, `invalid filter regex`, `FATAL EXCEPTION` — 0.

Замечание: T2 показал, что пул **работает** (лидер меняется, стендби живые, 10808 → 204). Значит
вопрос T4 не «пул сломан», а «сколько нод реально живо и не слепа ли наша обработка».

---

## 2. Карта пути ноды (файл:строка) и числа на каждом шаге

Срез данных — `docs/sub-nodes.txt` (236 строк = 2 служебные `#profile-title`/`#announce` + **234 URI**;
набор провайдер ротирует, на устройстве T2 было 234/191/165). Только счётчики, без адресов/учёток.

| # | Шаг | Где (файл:строка) | Число по срезу 234 |
|---|---|---|---|
| 1 | Сырьё подписки | `docs/sub-nodes.txt` | 236 строк, 2 служебные → **234 URI** (`vless=186, hysteria2=33, ss=15`); уник. `host:port` 204, хостов 179, IP-литералов 162/234 |
| 2 | Разбор строк | `smartpool/SmartSubFetcher.kt:71-100` (`parseNodesFromText`, строки `when`) | 234/234 разобрано поддерживаемыми `fmt/*Fmt.parse`; строки `#…` пропускаются (:78) |
| 3 | Валидность | `smartpool/SmartPoolNodeFilter.kt:22-41` (`isValidProxyNode`) | 234/234 проходят (порт 1…65535, хост не loopback/служебный) |
| 4 | Дедуп | `SmartPoolNodeFilter.kt:43-73` (`extractPhysicalEndpointKey` :43, `filterAndDeduplicate` :51) | **234 → 215**; 14 групп коллизий (33 ноды), 5 групп с разным транспортом; с транспортом в ключе было бы 218 (теряем **3**) |
| 5 | Скоуп + regex пула | `SmartPoolManager.kt:113-127` (`getValidPoolCandidates`) → `AutoGroupMatcher.kt:78-96` | 468 (2 подписки × 234) → дедуп 215 → regex пула отсекает **55** (23,5%, все «(AI)») → 179 → дедуп **161**; на устройстве T2 `cand=150` (ротация) |
| 6 | Лимит портов | `SmartPoolManager.kt:203-210` (`take(portLimit)`), `SmartPoolConstants.kt` (`DEFAULT_PORT_LIMIT=256`, `MAX_PORT_LIMIT=1024`) | не режет: 150 < 256; капа на хосты в коде **нет** |
| 7 | Конфиг ядра | `SmartPoolConfigBuilder.kt:43-…` (`buildMultiInboundConfig`), `core/CoreOutboundBuilder.kt:9-21`, `core/CoreOutboundProtocolBuilder.kt`, `CoreOutboundTransportBuilder.kt`, `CoreOutboundTlsBuilder.kt` | 150 inbound (30001…30150) + direct 10807; 153 outbound (150 + direct + freedom + blackhole); null-конверт пропускается с логом `node '…' skipped for port …` (:111-117) |
| 8 | Проба/`latencyMs` | `smartpool/SmartPoolProber.kt` (`fastArrivalRace` :78, `probeActiveRing` :175, `sweepColdCandidatesFairly` :219, `calculateAdaptiveBatchSize` :44, `probeLocalSocks` :255), `SmartPoolRecruiter.kt:112-163` | FastStart 18 нод (1500 мс); свип холода = **1 нода за 20 с** (цель 59 мин → обход ~47 мин); рекрутёр каждые 5 с, батч 8, cutoff ≤2500 мс |
| 9 | `/status` | `smartpool/SmartPoolStatusServer.kt:84-160` (`buildStatusJson`) | ключи `leader, standbys, stash, cold, recruiter, pool, memory`; в `cold[]` только `latencyMs`, `failCount`, `protocol`, `server`, `cooldownRemainingSec` |

Наблюдение по протоколам/транспортам среза (важно для гипотезы «конвертер ломает протокол»):
`vless` 186: `security` reality=126, tls=59, none=1; `type` tcp=91, **xhttp=55**, grpc=25, ws=13,
httpupgrade=2; `flow=xtls-rprx-vision` у 83; `fp` firefox=133, chrome=34, edge=11, qq=4, random=1,
без fp=3; `alpn` задан у 49 (`h2`=19, `http/1.1`=11, `h2,http/1.1`=19); xhttp `mode` auto=28,
packet-up=23, stream-one=2, stream-up=2; xhttp `extra` задан у 40.
`hysteria2` 33: `sni` 33/33, `obfs=salamander` 26, `alpn` 12, `insecure=1` **0**, `pinSHA256` 1.
`ss` 15 (4 разных base64-userinfo). В срезе нет vmess/trojan (в отчёте 29 в другом срезе было vmess=9, trojan=3).

Проверка устойчивости разбора: параметров без `=` — 0, значений с `=` внутри — 0 (в этом срезе
`FmtBase.getQueryParam` не падает; но `rawQuery.split("&").associate { it.split("=").let { (k,v) -> … } }`
(`fmt/FmtBase.kt:41-44`) — хрупкий код: один параметр без `=` или с `=` в значении даёт исключение
или обрезает значение; исключение из `VlessFmt.parse` не перехвачено в `parseNodesFromText`, т.е. может
обнулить всю подписку — в этом срезе не наблюдалось, но это гипотеза (б)-iii).

---

## 3. Гипотезы, почему «много офлайн» / `-1`

### (а) Ноды реально мёртвы у провайдера

Вероятность: часть выборки — да (ротация 234→193→191→165; кэш MMKV может держать вчерашние ноды).
Но по данным T2 **вопрос не измерен**: 90%-ожидание владельца нельзя ни подтвердить, ни опровергнуть,
пока `-1` смешивает «не мерили» и «не ответило». Как проверить: T4-4 (`/sweep`) + сверка 5–10 нод
разных типов внешним клиентом. Ожидание при (а): `aliveRatio ≈ 0.85…0.95`, смерти распределены
случайно по типам.

### (б) Парсер теряет/ломает ноды — на этом срезе **почти не подтверждается**

- Разбор: 234/234 (все 3 схемы поддержаны `SmartSubFetcher.kt:79-86`), валидность 234/234.
- **Дедуп теряет 19 нод** и склеивает **3** ноды, различающиеся только транспортом (`type/path/host/serviceName`)
  при одинаковых `proto/host/port/user/pubkey?sni:host` (`SmartPoolNodeFilter.kt:43-49`).
- **Regex пула режет 55 нод (23,5%)** — все с «(AI)» в имени, срабатывает `\(ai\)|\bai\b` в правиле Gist
  `Overseas Auto`. Это правило пула, не парсер. Владелец видит «в подписке 234 — в пуле 150» и может
  принять это за потерю; фактически −55 (AI) −19 (дедуп) −ротация ≈ 150.
- **Тихие потери:** `parse == null` и исключения не логируются и не считаются; в `SmartSubFetcher`
  нет ни одного счётчика «строк/разобрано/пропущено».
- Как проверить: T4-6 (лог-строка `lines/uri/parsed/failed`) на реальной подписке; сверить `parsed`
  с числом URI и с `📋 Распарсено N узлов` в логе.
  Ожидание при (б): `parsed < uri` или `failed > 0`.

### (в) `CoreOutboundBuilder` ломает часть протоколов («ноды есть, пинг -1»)

Кода-«убийцы» на вид нет: vless (flow/security/sni/pbk/sid/spx/fp/alpn), ws/httpupgrade/h2/grpc/xhttp,
hysteria2 (auth, версия 2, salamander через `finalmask`, alpn=h3) переносятся; `toOutboundVless`
передаёт `flow`, `toOutboundHysteria2` — `version=2` (`core/CoreOutboundProtocolBuilder.kt:34-49, 128-141`).
Что подозрительно и требует замера:
- **xhttp 55/234 (23,5% пула)** — самый «экзотический» транспорт (`mode`, `extra`, `host`, `path`);
  40 из них имеют `extra`;
- **hy2 salamander 26/33** — идёт через `streamSettings.finalmask` (`CoreOutboundTransportBuilder.kt:96-113`);
- `toOutboundVmess`: `it.security = profileItem.method` (`CoreOutboundProtocolBuilder.kt:19`) — у vmess без
  `method` будет `null` (латентный баг; в этом срезе vmess=0, в срезе T2 vmess=9);
- `toOutboundHysteria2` мутирует сам `ProfileItem` (`network=HYSTERIA`, `alpn="h3"`) — побочный эффект на
  кэш профиля (`CoreOutboundProtocolBuilder.kt:129-130`);
- `CoreOutboundTlsBuilder.kt:19-25`: `allowInsecure` жёстко выключен («HotFix»); в этом срезе `insecure=1`
  у hy2 нет, но при ротации такие появятся → они будут заведомо `-1`.
Как проверить: T4-3/T4-4 дают `aliveRatio` в разрезе `byProtocol`/`byNetwork`. Ожидание при (в):
0–30% живых в xhttp (или hy2) при 90%+ в tcp/reality — тогда виноват конвертер/ядро, а не провайдер.

### (г) Проба не успевает / не запускается — **главная причина `-1` (подтверждена кодом)**

- `calculateAdaptiveBatchSize(cold=141, interval=20 с, цель 59 мин)` = `ceil(141 / 177)` = **1 нода за цикл**
  (`SmartPoolProber.kt:44-50, 219-247`). Полный обход холодных — **~47 мин**; в 14-минутном прогоне
  T2 физически не могли прогреться ~110+ нод. Отсюда `cold 137…141` и `-1` у 84…87.
- **Слепая зона рекрутёра:** `runColdRecruitPassWithCutoff` (`SmartPoolRecruiter.kt:126-134`) при
  `rtt > maxAllowedRTT` делает `return@launch` **до** `node.latencyMs = rtt`. Живая, но медленная нода
  (медленнее `worstStandbyRTT + tolerance`, обычно ~250–350 мс) остаётся `-1` **навсегда** и в
  «известную задержку» не попадёт. В T2 «известная задержка» 53…56 — это в основном история
  (`SmartPoolStorage.loadHistory`, `SmartPoolBalancer.kt:69-80`) + FastStart + свип, а не факт «жив сегодня».
- `/status` не различает «не мерили» (`probeCount=0`) и «мерили — не ответило» (`lastProbeOk=false`):
  полей просто нет (`SmartPoolStatusServer.kt:130-145`).
Ожидание при (г): после полного обмера (T4-4) `aliveRatio` окажется заметно выше, чем `latencyMs > 0`
сейчас; а «офлайн» в глазах владельца — это `-1`, т.е. «ещё не мерили».

### (д) Лимиты портов/ядра

Не режут: `portLimit 256` при `cand=150` (`SmartPoolManager.kt:203`), `MAX_PORT_LIMIT 1024`,
150 LISTEN в `30001…30150` (T2), FD 475/32768, `Max processes 21234`. Капа на число хостов в коде нет.
Ожидание: `nodes == cand` (подтверждено: 150 == 150).

### (е) Прочее

- `SmartPoolQuarantineManager.isQuarantined` в `SmartPoolConfigBuilder.kt:47-49` — карантин после падений
  ядра может молча убрать ноду (в T2 `nodes == cand`, карантина не было; проверить по логу
  `0 inbound (raw=…, dedup=…, quarantined=…)` — он логируется только при нуле).
- MX-«дрейф» набора: пока идёт обмер, провайдер меняет состав → часть `dead` — просто пропавшие ноды.
- `effectiveRTT()` = `Long.MAX_VALUE` при `latencyMs <= 0` (`SmartPoolBalancer.kt:26-29`) — `-1` для
  балансировщика = «не годна», что и создаёт впечатление «офлайн», хотя это «нет положительного замера».

---

## 4. План этапа 2: `T4-1 … T4-8`

Цель: **сначала измерить** (сколько реально живых, в разрезе протокола/транспорта), **потом** чинить
то, что найдётся. Ниже — правки только Kotlin в `V2rayNG/app/src/main/java/...`.

**T4-1. Счётчики пробы в состоянии ноды.**
Файл: `smartpool/SmartPoolBalancer.kt` (`data class SmartNodeState`, :9-30).
Добавить поля `probeCount: Int = 0`, `lastProbeAt: Long = 0`, `lastProbeOk: Boolean = false` и хелпер
`fun markProbe(rtt: Long) { probeCount++; lastProbeAt = System.currentTimeMillis(); lastProbeOk = rtt > 0 }`.
Ожидаемый результат: `-1` различает «не мерили» и «мерили — не ответило». Риск: низкий (новые поля,
дефолты сохраняют прежнее поведение; `copy`/сериализация истории не затрагиваются).

**T4-2. Фикс слепой зоны рекрутёра.**
Файлы: `smartpool/SmartPoolRecruiter.kt:126-163` (`runColdRecruitPassWithCutoff`) и
`smartpool/SmartPoolProber.kt` (`fastArrivalRace` :88-96, `probeActiveRing` :189-200,
`sweepColdCandidatesFairly` :233-247).
Во всех 4 местах вызывать `markProbe(rtt)`. В рекрутёре при `rtt > 0` присваивать `node.latencyMs = rtt`,
`node.failCount = 0`, `lastSuccessTime`, `SmartPoolStorage.recordSuccess(...)` **до** проверки cutoff;
решение о `warmStash`/стендби оставить после cutoff. Ожидаемый результат: живые-но-медленные ноды
перестают быть «-1» (вырастет «известная задержка», `aliveRatio` станет честным). Риск: средний —
меняется семантика «известной задержки» (T2 показывал 53…56) и `healthScore()`; политика выбора
лидера/стендби не меняется (они не cold), но прогнать `SmartPoolRecruiterTest`, `SmartPoolToleranceTest`,
`SmartWarmPoolFlowTest`, `SmartColdQueueTest`, `SmartPoolBalancerTest`.

**T4-3. Секция `probe` в `/status` (29998).**
Файл: `smartpool/SmartPoolStatusServer.kt:84-160` (`buildStatusJson`).
Добавить ключ `"probe"`: `total, probed (probeCount>0), unprobed, alive (probeCount>0 && lastProbeOk),
dead (probeCount>0 && !lastProbeOk), aliveRatio, byProtocol{…}, byNetwork{…}`, а в `cold[]` — поля
`probed`, `probeCount`, `lastProbeAt`. Существующие ключи (`leader/standbys/stash/cold/recruiter/pool/memory`)
**не менять**. Ожидаемый результат: `/status` отвечает на вопрос «сколько живых» без adb-логов.
Риск: размер JSON (был 28 КБ → +~2–4 КБ); формат `aliveRatio` — число с 2 знаками (не строка).

**T4-4. Эндпоинт полного обмера `GET /sweep` на 29998.**
Файлы: `smartpool/SmartPoolStatusServer.kt` (`handleClient` :55-83 — маршрутизация пути),
`smartpool/SmartPoolProber.kt` — новая функция
`suspend fun fullSweep(timeoutMs: Long = 2000, concurrency: Int = 8): SweepResult`
(обход `balancer.listAll()`, семафор на `concurrency`, `doProbe(port, timeoutMs)`, `markProbe`,
`latencyMs/failCount/lastSuccessTime`, `SmartPoolStorage.recordSuccess`), одноразовость (флаг
single-flight; при повторном вызове — 409 `{"busy":true}`), **без** изменения лидера/стендби.
Ответ: `{elapsedMs, total, alive, dead, unprobed, aliveRatio, byProtocol{…}, byNetwork{…}, deadByProtocol{…}}`.
Ожидаемый результат: «сколько реально живых» за ~30–60 с (150 / 8 × ~1,5 с). Риск: средний — нагрузка
(150 SOCKS+TLS+HTTP через ядро), батарея, возможные таймауты ядра; ограничить 8–16 потоками и 2 с;
слушать только `127.0.0.1`.

**T4-5. Автоматический initial sweep после старта пула.**
Файл: `smartpool/SmartPoolManager.kt:189-193` (`onCoreStarted`) → `SmartPoolProber.start()` (`:64-73`).
После `fastArrivalRace()` запускать `fullSweep(timeoutMs = 1500, concurrency = 8)` в фоне (тот же
код, что T4-4), один раз на сессию; цель холодного свипа 59 мин **не менять**.
Ожидаемый результат: через ~1 мин после старта VPN в `/status` есть честный `aliveRatio` и полный
набор «известных задержек». Риск: средний — старт становится «шумнее» на ~40 с (150 проб), возможны
`timeout`/`unable to open` в логах ядра; пул уже поднят (`onCoreStarted`), пробы идут по 127.0.0.1:3000X.

**T4-6. Телеметрия парсера и фильтра (1 строка лога, без изменения поведения).**
Файлы: `smartpool/SmartSubFetcher.kt:58-100` (`parseNodesFromPayload`, `parseNodesFromText`),
`smartpool/SmartPoolNodeFilter.kt:51-73` (`filterAndDeduplicate`).
Обернуть разбор строки в `runCatching` (одна битая строка не должна обнулять подписку), считать
`lines/uri/parsed/failed/по схемам`, логировать
`📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,hysteria2:33,ss:15`;
в `filterAndDeduplicate` — `SmartPool: [Filter] invalid=A dedup=234->215`. Ожидаемый результат:
по логу видно, теряет ли парсер вообще. Риск: низкий (лог; `runCatching` — повышение устойчивости).

**T4-7 (опционально, решение оркестратора). Транспорт в ключе дедупа.**
Файл: `smartpool/SmartPoolNodeFilter.kt:43-49` (`extractPhysicalEndpointKey`).
Добавить в ключ `network + path + host + serviceName`, чтобы 3 ноды с разным транспортом не склеивались.
Ожидаемый результат: 234 → 218 вместо 215 (пул 150 → 153). Риск: средний — меняются ожидаемые числа
отчётов 25/28/29 (`cand=150` → 153, порты до 30153); проверить `SmartPoolNodeFilterTest.kt:51`,
`SmartPoolMultiSubTest.kt:52`, `SmartUniversalNodeParsingTest.kt:91`.

**T4-8 (не код, вопрос владельцу). 55 «(AI)»-нод (23,5%) исключены regexом пула.**
Правило `Overseas Auto` приходит из Gist (`GistSyncManager.kt:89`, `GistAutoRuleProvider.kt:167`).
Это не потеря парсера. Рекомендация: не трогать в T4, зафиксировать в отчёте и спросить владельца,
задумано ли исключать «(AI)»-ноды; если нет — это правка правила в Gist, а не кода.

---

## 5. Риски и инварианты

**Риски.** R1 — `/sweep` и initial sweep создают поток проб через ядро (150×(SOCKS+TLS+HTTP)); при
`concurrency 8–16` и `timeout 1.5–2 с` это ~30–60 с фоновой нагрузки; проверить, что лидер не
флапает и `activeConnections` не растёт (пробы не должны идти через 10808). R2 — изменение семантики
«известная задержка» (T4-2) и появление `probe` в `/status` могут сломать существующие проверки/скрипты
(`check_pool.py` из отчёта 29 читает только старые ключи — не ломать их). R3 — T4-2 меняет `healthScore()`
и порядок «кто медленнее» в рекрутёре: прогнать recruiter/tolerance/warm-flow/cold-queue/balancer тесты.
R4 — T4-7 меняет `cand`/`nodes`/число портов (150→153): это осознанное изменение ожиданий, надо
зафиксировать в отчёте этапа 2 и в приёмке. R5 — T4-6 (`runCatching` per line) может маскировать
реальные ошибки: логировать исключение, не глотать. R6 — `/sweep` на 29998: только loopback, без
новых inbound'ов и без UI; не расширять поверхность. R7 — T4 не должен возвращать ничего из
запрещённого clean-core (полный список — `AGENTS.md` / `docs/WORKFLOW.md` §7: прежние layout-макеты,
Activity-базы, VpnService/менеджеры прежнего ядра, группа политик рядом с SMART_POOL, диагностические метки) —
приёмка грепает изменённые файлы, ожидание 0 совпадений.
R8 — ядро (`libv2ray.aar`, `hev-socks5-tunnel`) не меняется → `make core/tunnel` не нужен.

**Что НЕ должно измениться (инварианты).**
- SP-1: валидность/скоуп/порядок кандидатов и дедуп — без изменений (кроме T4-7, если принят);
  `EMPTY pool` не появляется; `cand=150` (или 153 при T4-7) и `nodes == cand`.
- F4: политика выбора лидера/ринга/стендби/ротации/кулдаунов не меняется; `latencyMs <= 0` по-прежнему
  `effectiveRTT = MAX_VALUE` для балансировщика; лидер лог `[FastStart]`, `Active Ring calibrated`,
  `[Recruiter] Добавлена в Тёплый пул`, `🔍 [Сверка нод]` — сохранить.
- T1: 10807 (direct socks), 10808 (диспетчер), 29998 (`/status`), 30001+ (пул) работают одновременно;
  формат `/status` расширяется только добавлением ключей.
- T3-паки routing: порядок правил (in-3000X выше паков, паки выше private-IP) не трогать.
- Авто-группы/Gist: правила, blacklist, `Overseas Auto`, `RU/RB Auto`, `RU/RB Bridge`, синхронизация
  Gist — не менять.
- Пул 150 нод, 150 inbound в `30001…30150`, FD ~475 из 32768.

---

## 6. План проверки (этап 2)

База сейчас (пересчитано из XML, `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`):
**75 наборов / 422 теста / 0 падений / 1 пропущен**. Линт: **0 errors / 296 warnings**.

- `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  → ожидание: 75+N наборов, 422+M тестов, **0 failures, 0 errors, 1 skipped**; новые тесты:
  - `SmartPoolProbeStatsTest` (T4-1/T4-2: `markProbe`; рекрутёр помечает медленную живую ноду как
    `probeCount>0, lastProbeOk=true, latencyMs>0`, но **не** кладёт её в standby/stash);
  - `SmartPoolStatusProbeSectionTest` (T4-3: JSON содержит `probe.total/probed/unprobed/alive/dead/aliveRatio/
    byProtocol/byNetwork`; старые ключи на месте и с прежней формой);
  - `SmartPoolFullSweepTest` (T4-4: fake probeFunc 9 из 10 живы → `aliveRatio=0.9`; second call → busy;
    `byProtocol` считается верно);
  - `SmartSubFetcherTelemetryTest` (T4-6: 3 строки — валидная vless, битая строка (не роняет парс),
    `#announce` → `lines=3 uri=2 parsed=1 failed=1`; подписка не обнуляется);
  - `SmartPoolNodeFilterTransportDedupTest` (T4-7: одинаковые proto/host/port/user/sni с разным
    `type/path` → 2 ноды; полностью одинаковые → 1).
- `.\gradlew.bat :app:lintFdroidDebug --console=plain` → **0 errors / 296 warnings** (± новые, только не error).
- `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → **BUILD SUCCESSFUL**.
- Живые сетевые тесты (`make test_live`) — отдельно, с разрешения.

---

## 7. Чек-лист этапа 3 (устройство `ca8fcf7`, в приложении v2rayNG)

Требование владельца: реальный прогон **внутри приложения v2rayNG** (debug `com.v2ray.ang.fdroid`,
APK **этого этапа** через `adb install -r`), подписка **`import sub`**, проверить, что доступна
**не только одна нода-лидер**. Не проверено на устройстве = `НЕ ПРОВЕРЕНО`.

1. `adb install -r` APK этапа T4; проверить `lastUpdateTime`/`versionName` свежие.
2. Обновить подписку `import sub` → `📋 Распарсено N узлов`; в logcat новая строка
   `📋 [Sub] lines=… uri=… parsed=… failed=…` → **`parsed == uri`, `failed == 0`**.
3. Запустить пул `Overseas Auto` (VPN): `scope='' regex=… raw=… cand=…`, `built multi-inbound config:
   nodes=…, inbounds=…`, `starting session … pool size`, `SmartPoolDispatcher … 10808`,
   `SmartPoolStatusServer … 29998`.
4. `curl http://127.0.0.1:29998/status` → секция `probe`: `total == cand`, `probed`, `alive`, `dead`,
   `unprobed`, `aliveRatio`; сохранить JSON и числа (без адресов/токенов).
5. **`сколько нод реально живых` за разумное время:** `curl http://127.0.0.1:29998/sweep` (или
   дождаться initial sweep T4-5) → `{elapsedMs, total, alive, dead, aliveRatio, byProtocol, byNetwork}`.
   Ожидание владельца: `aliveRatio ≥ 0.5` (цель ~0.9). Если `< 0.5` — разобрать `byProtocol`/`byNetwork`:
   живых 90%+ в tcp/reality/ws/grpc и <30% в xhttp/hysteria2 → баг в `CoreOutboundBuilder`/ядре (гипотеза в);
   живых мало во всех типах → гипотеза (а), ноды мертвы у провайдера.
6. Проверить, что `latencyMs = -1` остались только у `probed=false` (не мерили) или
   `probeCount>0 && lastProbeOk=false` (мерили — не ответило); «известная задержка» выросла после sweep.
7. Проверить, что работает **не только лидер**: `curl --socks5-hostname 127.0.0.1:3000X https://www.gstatic.com/generate_204`
   для 3+ разных портов из 30001+ → 204; лидер меняется; `standbys` 8/8 с `latencyMs>0`; `stash` растёт;
   `Active Ring calibrated … alive`.
8. 10808 → 204 (лидер), 10807 → 204 (direct), geoip у них разный; `/proc/net/tcp`: LISTEN в
   `30001…(30000+nodes)`; FD < 32768; `grep FATAL EXCEPTION|EMPTY pool|invalid filter regex` = 0.
9. **Отделить «мертво у провайдера» от «наш баг»:** 5–10 нод разных типов (vless xhttp, vless reality tcp,
   hysteria2 salamander, ss) проверить внешним клиентом (v2rayN/xray/xray-knife на ПК). Не отвечает и
   снаружи → нода мертва у провайдера; отвечает снаружи, а `/sweep` говорит dead → наш дефект (этап 1 по факту).
10. После прогона: вернуть устройство как было, `adb forward --remove-all`, `adb reverse --remove-all`,
    временные файлы удалить, приложение оставить установленным.

---

## 8. Открытые вопросы (рекомендация — чтобы оркестратор решил без владельца)

- **Q1.** 55 нод «(AI)» (23,5%) не попадают в пул из-за правила Gist (`\(ai\)|\bai\b`). Рекомендация:
  не менять в T4 (это правило, а не код), вынести владельцу.
- **Q2.** Делать ли T4-7 (транспорт в ключе дедупа)? Рекомендация: да (3 реальные потери), но принять
  изменение ожидаемых чисел (`cand 150 → 153`) и оговорить это в приёмке.
- **Q3.** Ускорять ли прогрев (T4-5)? Рекомендация: да — без initial sweep «сколько живых» за прогон
  не измерить (47 мин на холода); цель 59 мин не менять.
- **Q4.** T4-2 меняет «известную задержку» (станет больше, чем 53…56 в отчёте 29). Рекомендация: принять,
  это и есть исправление слепоты; в чек-листе этапа 3 зафиксировать новое значение.
- **Q5.** Порог FAIL приёмки: `aliveRatio < 0.5` → FAIL (по владельцу); 0.5…0.85 → WARN с разбором по
  протоколам; ≥ 0.85 → ожидаемое «~90% живых».

---

## 9. Состояние для следующего агента

**Сделано (этап 1, отчёт 33):** прослежен весь путь ноды (подписка → парс → дедуп → regex пула → лимиты →
конфиг ядра → проба → `/status`) с файл:строка, посчитаны счётчики по срезу `docs/sub-nodes.txt`
(234 URI: vless 186, hy2 33, ss 15; 234/234 разобрано и валидно; дедуп 234→215, теряет 3 из-за транспорта;
regex пула исключает 55 «(AI)»-нод = 23,5%; кап портов не режет). Подтверждено, что `latencyMs=-1`
в основном означает «ещё не мерили» (холодный свип = 1 нода/20 с, цель 59 мин) плюс слепая зона
рекрутёра (`rtt > cutoff` → `return` до присвоения `latencyMs`). База тестов пересчитана из XML:
**75 наборов / 422 теста / 0 падений / 1 пропущен**; линт-база **0 errors / 296 warnings**.

**Проверено не было (и не могло быть):** реальные числа «живых» на устройстве — для этого нужны T4-3/T4-4/T4-5;
конвертация xhttp/hy2 в ядре — только по коду, не на устройстве.

**Что осталось и чего не делали:** код не правился, gradle/make не запускались, устройство не трогалось
(параллельно T3). `docs/sub-nodes.b64` не читался; адреса/UUID/токены/URL подписки в отчёт не попали.

**Куда идти дальше:** этап 2 по плану `T4-1…T4-7` (T4-8 — вопрос владельцу), затем этап 3 по чек-листу §7;
после `/sweep` на устройстве станет числом известен ответ владельцу: «сколько нод реально живых
и где (если) теряются ноды».
