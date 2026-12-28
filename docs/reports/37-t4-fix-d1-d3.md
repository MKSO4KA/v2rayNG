# 37 — T4, этап 2 (мини-фикс): телеметрия парсера на штатном пути (D1) + проба в пределах `timeoutMs` (D3) + разбор D2

Мини-фикс этапа 2 по дефектам приёмки (отчёт 35 §4): **D1** (P2, телеметрия парсера не появлялась на
штатном пути обновления подписки), **D3** (P2, `/sweep` шёл 118…136 с при `timeoutMs=2000`), **D2**
(разбор ожидания `cand 150 → 153`, без правок кода), D5/D6 — только наблюдения.
Ветка `clean-core`, HEAD `3d75a338`, дерево на входе чистое. Только Kotlin:
`smartpool/**` + `handler/AngConfigBatchImporter.kt` + `handler/AngSubscriptionUpdater.kt` и 2 новых набора
в `app/src/test/java/com/v2ray/ang/smartpool/`. Устройство `ca8fcf7` **не трогалось** (ни одного adb-вызова),
коммитов нет. Trace: `tmp-agents/trace-37.md`.

---

## 1. Что изменено (файлы, функции, сигнатуры)

| # | Файл:строка | Что |
|---|---|---|
| D1 | `smartpool/SubParseTelemetry.kt` (новый, :14) | Чистый (без сети и MMKV) хелпер телеметрии разбора подписки: `data class Counters(lines, uri, parsed, schemes)` с `val failed get() = (uri - parsed).coerceAtLeast(0)` и `val line` (:31); `fun schemeOf(line: String?): String?` (:47) — канонические имена схем (`vless/vmess/trojan/ss/hysteria2/wireguard/socks`; `hy2://`→`hysteria2`, `socks4/5://`→`socks`, `#`-комментарии/пустые/чужие схемы → `null`); `fun format(Counters): String` (:55); `fun log(Counters)` (:58) — `LogUtil.i(SmartPoolConstants.TAG, …)`; `class Builder` (:66) с `acceptLine(raw, forcedScheme)` (:75) — считает непустые строки и URI-строки выбранных схем, `acceptParsed(scheme[, count])` (:85, :90), `build()` (:94). В лог идут **только числа и имена схем**. |
| D1 | `handler/AngConfigBatchImporter.kt:43` | `fun parseBatchConfig(servers: String?, subid: String, append: Boolean, logTelemetry: Boolean = true): Int` — штатный путь обновления подписки. Теперь делегирует разбор в `parseBatchLines` и пишет **одну** строку телеметрии `if (logTelemetry && telemetry.uri > 0) SubParseTelemetry.log(telemetry)` (:51). Возврат, порядок `distinct().reversed()`, `commitProfiles`, `append` не менялись. |
| D1 | `handler/AngConfigBatchImporter.kt:60` | Новая **чистая** (без MMKV, тестируется в JVM) `fun parseBatchLines(lines, subid, parseLine): Pair<List<ProfileItem>, Counters>`: `v2rayn://`-строки уходят в `V2rayNFmt.parse` (считаются схемой `v2rayn`), остальные — в `parseLine`; исключение разбора одной строки ловится `runCatching` и не теряет подписку молча: `LogUtil.w(SmartPool, "📋 [Sub] parse error <Класс> on <схема> line")` + строка идёт в `failed`. Порядок результата прежний: `V2rayNFmt` + разобранные строки. |
| D1 | `handler/AngConfigBatchImporter.kt:101` | `parseCustomConfigServer(server, subid, append, logTelemetry: Boolean = true)` — флаг прокинут в `SmartSubFetcher.parseNodesFromPayload(server, logTelemetry)`, чтобы фолбэк не печатал вторую такую же строку. |
| D1 | `smartpool/SmartSubFetcher.kt:56` | `parseNodesFromPayload(content: String, logTelemetry: Boolean = true)` — пишет **одну** строку телеметрии на разобранный payload (или на первый кандидат, если не разобралось ничего), а не по строке на каждого кандидата. `parseNodesFromText` (:84) стал `private fun … : TextParseResult(nodes, counters)` (:81) и больше не логирует сам; схема определяется через `SubParseTelemetry.schemeOf` (частный `schemeOf` удалён — теперь определение схем одно на оба пути). JSON-ветка логирует своё `📋 [Sub] json outbounds parsed=N` как раньше. |
| D1 | `handler/AngSubscriptionUpdater.kt:140` | `parseConfigViaSub`: `parseCustomConfigServer(server, subid, append, logTelemetry = false)` — строку этого payload уже напечатал вызов `parseNodesFromPayload` строкой выше (:127), дубля нет. |
| D3 | `smartpool/SmartPoolProber.kt:54` | `fun remainingMs(deadline: Long, now: Long): Int` (чистая, в `companion object`) — остаток бюджета пробы, `<= 0` значит «время вышло». |
| D3 | `smartpool/SmartPoolProber.kt:362` | `probeSingleUrl`: введён `deadline = start + safeTimeout` (:367); перед **каждой** блокирующей операцией (`connect`, приветствие SOCKS, ответ на auth, CONNECT-ответ, `readByte`/`skipBytes`, `startHandshake()`, `write`/`readLine()`) локальная `arm(sslSock?)` (:380) берёт `remaining = remainingMs(deadline, now)`, при `<= 0` проба сразу возвращает `-1L`, иначе ставит `s.soTimeout = remaining` (и `sslSock.soTimeout = remaining` для TLS). |
| D3 | `smartpool/SmartPoolProber.kt:326` | `probeLocalSocks`: при `candidateUrls.size > 1` общий дедлайн `deadline = now + safeTimeout` (:336), ожидание `completion.poll(remaining)` (:347), `shutdownNow()` в `finally` (как было); один URL — просто передаётся дедлайн. |
| D3 | `smartpool/SmartPoolProber.kt:45-48` | Константы обмера: `SWEEP_TIMEOUT_MS 2000 → 3000`, `SWEEP_CONCURRENCY 8 → 12`, `INITIAL_SWEEP_TIMEOUT_MS 1500 → 2500`, `INITIAL_SWEEP_CONCURRENCY 8 → 12` (обоснование — §2.2). |
| тесты | `app/src/test/.../SubParseTelemetryTest.kt`, `SmartPoolSweepDeadlineTest.kt` | 2 новых набора, 10 тестов (см. §4). |

**Что НЕ трогалось:** `SmartPoolConfigBuilder` (порядок правил 10807/`in-3000X`/паки/`PRIVATE_IP`),
`CoreDirectSocks`, `SmartPoolNodeFilter` (ключ дедупа T4-7 и строка `[Filter]` оставлены как есть),
`SmartPoolBalancer`, `SmartPoolRecruiter`, `SmartPoolStatusServer` (формат `/status` и `/sweep`),
`aliveRatio` и `SmartPoolProbeStats`, пороги Q5, ядро (`libv2ray.aar`, `hev-socks5-tunnel`), Gist-правила,
blacklist, авто-группы, UI/Compose, `MmkvManager`.

---

## 2. Наблюдаемость

### 2.1 Точная строка телеметрии (D1)

Тег `SmartPool` (для него INFO включён всегда — `LogUtil.isEnabled`: `if (tag == "SmartPool") return priority >= Log.INFO`,
предупреждение про `AppConfig.TAG` не актуально). Формат — как у T4-6, одна строка на обновление подписки:

```
I/SmartPool: 📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,hysteria2:33,ss:15
```

- **Когда появляется (штатный путь):** `AngSubscriptionUpdater.updateConfigViaSub` →
  `parseConfigViaSub` → `AngConfigBatchImporter.parseBatchConfig(Utils.decode(server), …)` →
  `SubParseTelemetry.log` (`AngConfigBatchImporter.kt:51`). Это тот самый путь, которым на устройстве
  обновились 234 ноды (`📋 [Подписка] Распарсено 234 узлов`), — раньше строки там не было (дефект D1).
- **Что означают поля:** `lines` — непустые строки расшифрованного payload (включая `#profile-title`/
  `#announce`); `uri` — строки поддерживаемых схем (`vless/vmess/trojan/ss/hysteria2|hy2/wireguard/socks/socks4/socks5`
  и `v2rayn://` для batch-пути); `parsed` — реально полученные профили (включая `V2rayNFmt`); `failed = uri - parsed`
  (никогда не отрицательный); `schemes` — разбивка разобранных по схемам в порядке первого появления.
- **Секретов нет:** печатаются только числа и имена схем — ни адресов, ни UUID, ни путей, ни заголовков
  (проверено тестами `SubParseTelemetryTest`).
- **Сколько строк на одно обновление:** ровно одна на распознанный URI-payload. Если payload вообще не URI
  (например, HTML-заглушка) — `parseBatchConfig` молчит (`uri == 0`), строку печатает фолбэк
  `SmartSubFetcher.parseNodesFromPayload` (одна на кандидат, всего один кандидат после запрета дубля в
  `parseCustomConfigServer(…, logTelemetry = false)`). Ошибка разбора строки — отдельная WARN-строка
  `📋 [Sub] parse error <Класс> on <схема> line` (без содержимого строки), а сама строка увеличивает `failed`.
- **Ожидание приёмки:** на живой подписке `parsed == uri` и `failed == 0` (если `failed > 0` — прислать
  только эту строку и классы исключений, без URL).

### 2.2 Проба и `/sweep` (D3)

- Одна проба (`probeSingleUrl`) теперь укладывается в `timeoutMs` целиком: дедлайн `start + safeTimeout`,
  перед каждым блокирующим чтением сокет получает **остаток** бюджета. Раньше `s.soTimeout = safeTimeout`
  ставился один раз, а чтений в пробе до 6–8 (приветствие SOCKS, auth-ответ, CONNECT-ответ + `skipBytes`,
  TLS handshake из нескольких чтений, `readLine()` HTTP) — отсюда фактические ~6 с на пробу при лимите 2 с
  и `elapsedMs` 118 720 / 135 818 мс (отчёт 35 §3.1, §8.2). Теперь лимит пробы — реальный.
- `poll` в `probeLocalSocks` при нескольких тестовых URL тоже ограничен остатком дедлайна, в `finally` —
  `shutdownNow()`; поведение `doProbe` с дефолтным `SmartPoolConstants.PROBE_TIMEOUT_MS = 5000` (кольцо,
  `fastArrivalRace`, холодный свип) не менялось — там просто добавляется тот же дедлайн внутри пробы.
- **Почему константы подняты:** ограничение «вся проба ≤ timeoutMs» строже прежнего (раньше медленная, но
  живая нода могла успеть за счёт многократных таймаутов), поэтому лимит пробы и параллелизм подняты так,
  чтобы не потерять живые-но-медленные ноды и не растянуть обмер:

  | Обмер | Было (34) | Стало | Худшее время `N/C·T`, 210 нод | 256 нод |
  |---|---|---|---|---|
  | ручной `GET /sweep` | `T=2000`, `C=8` | **`T=3000`, `C=12`** | 210/12×3,0 = **52,5 с** | 256/12×3,0 = **64,0 с** |
  | initial sweep (после старта) | `T=1500`, `C=8` | **`T=2500`, `C=12`** | 210/12×2,5 = **43,8 с** | 256/12×2,5 = **53,3 с** |

  Для сравнения: при прежних 2000/8 «идеальное» время было бы 52,5 с / 64 с, а фактические 118…136 с
  объяснялись именно нарушением лимита пробы. Отчёт 34 §2.3 ожидал 30…60 с для 150 нод — теперь это
  выполняется сверху (150 нод, `C=12`, `T=3000` → ≤ 37,5 с).
- Формат `/status` и `/sweep` не менялся (новых ключей нет). Single-flight `sweepInFlight` и `409 {"busy":true}`
  не тронуты; `fullSweep` по-прежнему не меняет `aliveRatio`-семантику, лидера/стендби/ринг, а при неудачной
  пробе не обнуляет `latencyMs` (отклонение отчёта 34 §5 сохранено).

---

## 3. Разбор D2 — что означают `dedup=X->Y` и почему не `cand=153`

**Код T4-7 не менялся: ошибки в нём нет, неверным было предсказание.**

(а) **Что такое X и Y.** `SmartPoolManager.getValidPoolCandidates` берёт все профили (`raw`) и зовёт
`AutoGroupMatcher.getFilteredRoutingProxies(raw, regex)` (`AutoGroupMatcher.kt:84-100`): сначала
`isValidForAutoGroup`, затем **regex пула** (`Overseas Auto`, приходит из Gist: `^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$`),
и только **после** regex — `SmartPoolNodeFilter.filterAndDeduplicate(matched, null)`, которая и печатает
`[Filter] invalid=A dedup=X->Y`. Значит `invalid` = отсев по `isValidProxyNode`, `X` = число кандидатов
**после regex** (до дедупа), `Y` = число уникальных физических эндпоинтов **после дедупа**. Затем в лог идёт
`scope=… regex=… raw=<все профили> cand=<Y>`. На устройстве (отчёт 35 §1.3): `raw=468` (234×2 из двух одноимённых
`import sub`), `dedup=332->150` → **X=332 (по 166 на подписку после regex), Y=cand=150**. На свежем срезе (35 §8.1):
`raw=293`, `dedup=236->210` → X=236, Y=cand=210. Вторая строка `[Filter] dedup=150->150` — уже внутри
`SmartPoolConfigBuilder.buildMultiInboundConfig(rawNodes=cand)` (дедуп кандидатов перед сборкой inbound'ов).

(б) **Работает ли транспорт в ключе (T4-7).** Да: `extractPhysicalEndpointKey` (`SmartPoolNodeFilter.kt:41-53`)
добавляет `#n=<network>#p=<path>#h=<host>#s=<serviceName>`, это подтверждают юнит-тесты
`SmartPoolNodeFilterTransportDedupTest` (3 теста, зелёные). Пересчёт по `docs/sub-nodes.txt` (скрипт считает
**только числа**, без адресов/имён): 234 URI-строки → уникальных **218** с транспортом против **215** без него —
ровно та оценка «+3», что и в отчётах 33/34. При этом все 3 «добавленных» ключа — пары, различающиеся
**только написанием сети**: у одной ноды `type=` не задан (`network=""`), у другой `type=tcp`; физически это
один и тот же TCP (`SmartPoolProbeStats.networkKey` пустую сеть нормализует в `tcp`, а ключ дедупа — нет).
То есть выигрыш T4-7 на реальных данных — 3 «технических» двойника, а не 3 новых транспорта.

(в) **Почему `cand` не изменился.** Предсказание отчёта 34 §5.5 (`дедуп 234→218`, `cand 150 → 153`) смешало
два разных места дедупа: 218 — это дедуп **всего дампа до regex** (путь `SmartSubFetcher.parseNodesFromPayload` /
`filterAndDeduplicate(nodes)`), а `cand` — это дедуп **после regex пула**, поверх которого ещё и наложено
объединение двух подписок. Пересчёт по дампу с приближением regex пула: 234 → после regex 179 → с транспортом
163 / без транспорта 161 (разница те же +2…3 ноды, и это опять пары `"" ↔ "tcp"`). На устройстве (реальный
regex из Gist строже приближения) после regex осталось 332 (= 166×2), уникальных — 150: те 3 пары в `cand`
не попали (их режет правило пула), поэтому `cand` остался 150, как и до T4-7; `nodes == cand`, `rules = cand + 3`.
На свежем срезе то же: `dedup=236->210`, `cand=210` при `raw=293` — выпавшие 26 дублей идентичны по **всем**
полям ключа, включая транспорт (`proto/host/port/user/key/network/path/host-header/serviceName`).

**Вывод:** T4-7 реализован и работает как задумано, баг не найден; ожидание `cand 153` было ошибочным
(сравнивался дедуп до regex с `cand` после regex, плюс «+3» — не новые транспорты, а разное написание `tcp`).
Код T4-7 **не менялся**. Наблюдение P3 на будущее (не в этом фиксе): если захочется убрать эти 3 двойника —
это нормализация `network` (`"" → "tcp"`) в ключе дедупа; тогда дедуп вернётся к 161/215 и `cand` не изменится.

---

## 4. Тесты, линт, сборка

### 4.1 Новые наборы (2 набора / 10 тестов)

| Набор | Что проверяет | Тестов |
|---|---|---|
| `SubParseTelemetryTest` | D1: `schemeOf` (vless/vmess/trojan/ss/hysteria2/hy2/wireguard/socks/socks5, регистр, `#`-комментарий, пусто, чужая схема); `format` даёт ровно `📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,hysteria2:33,ss:15` и `failed` не отрицательный; `Builder` считает непустые строки/URI/схемы (пустые и `null` не считаются, `v2rayn://` через `forcedScheme`); `AngConfigBatchImporter.parseBatchLines` на 5 строках (vless×2, hy2, битый vless, `#profile-title`) → 3 профиля, `lines=5 uri=4 parsed=3 failed=1 schemes=vless:2,hysteria2:1`, в строке нет адресов/UUID/паролей; исключение парсера → `failed=1`, WARN `📋 [Sub] parse error IllegalStateException on trojan line` без секретов; `SmartSubFetcher.parseNodesFromPayload` печатает **одну** `[Sub] lines=`-строку, а при `logTelemetry=false` — ни одной. | 6 |
| `SmartPoolSweepDeadlineTest` | D3: `remainingMs` (600 / 0 / −500 / clamp `Int.MAX_VALUE` и `Int.MIN_VALUE`); реальный сокет — «молчащий» `ServerSocket` (принял и молчит), `probeLocalSocks(port, timeoutMs = 300)` возвращает `-1` и укладывается `< 1500 мс` (факт на прогоне — ~0,3 с); `fullSweep` с медленным `probeFunc` (спит дольше `timeoutMs`, отвечает `-1`) завершается, `total=4, alive=0, dead=4, unprobed=0, aliveRatio=0.0`, `deadByProtocol=vless:4`, `probeCount=1/lastProbeOk=false` у всех, `isSweepInFlight()==false`; single-flight не сломан — два последовательных `fullSweep` с медленным `probeFunc` оба `busy=false` и `alive=3`. | 4 |

### 4.2 Затронутые наборы (точечный прогон `--tests`, все PASSED, ожидания не менялись)

`SmartSubFetcherTelemetryTest` (3), `SmartPoolFullSweepTest` (3), `SmartPoolProbeStatsTest` (3),
`SmartPoolNodeFilterTransportDedupTest` (3), `SmartPoolStatusProbeSectionTest` (3), `SmartPoolNodeFilterTest` (2),
`SmartPoolMultiSubTest` (3), `SmartUniversalNodeParsingTest` (3), `SmartPoolDeduplicationTest` (2),
`SmartPoolRecruiterTest` (8), `SmartPoolToleranceTest` (1), `SmartWarmPoolFlowTest` (1), `SmartColdQueueTest` (8),
`SmartPoolBalancerTest` (5), `SmartPoolSecurityAuthTest` (2), `SmartPoolResourceBenchmarkTest` (4),
`SmartPoolConfigBuilderRoutingPackTest` (6), `SmartPoolUiStateTest` (6) — 68 тестов, падений нет
(`BUILD SUCCESSFUL in 8s`); `DirectSocksInboundTest` входит в общий прогон §4.3.

### 4.3 Итоговые числа (из XML / отчёта линта)

- **Полный прогон** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  → `BUILD SUCCESSFUL in 1m 41s`; JUnit XML (`app\build\test-results\testFdroidDebugUnitTest\*.xml`, пересчёт
  скриптом по заголовкам `testsuite`): **82 набора / 447 тестов / 0 failures / 0 errors / 1 skipped**
  (база 80 / 437 / 0 / 0 / 1 → **+2 набора, +10 тестов**; пропущенный — тот же, что и в базе, не из T4).
  Прогон шёл последним, после `--tests`-прогонов (они перезаписывают каталог результатов).
- **Линт** `.\gradlew.bat :app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 2m 15s`;
  `app\build\reports\lint-results-fdroidDebug.txt`, последняя строка: **`0 errors, 296 warnings`** —
  ровно как в базе, новых предупреждений нет.
- **Сборка** `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 28s`.
- Точечные прогоны (до полного): 2 новых набора — `BUILD SUCCESSFUL in 8s`, 10 PASSED;
  18 затронутых наборов — `BUILD SUCCESSFUL in 8s`, 68 PASSED.

---

## 5. clean-core греп

По всем 7 изменённым/новым `.kt` (`AngConfigBatchImporter.kt`, `AngSubscriptionUpdater.kt`,
`SmartPoolProber.kt`, `SmartSubFetcher.kt`, `SubParseTelemetry.kt`, `SubParseTelemetryTest.kt`,
`SmartPoolSweepDeadlineTest.kt`):

- `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** в каждом файле (итого 0);
- `\.protect\(` → **0** в каждом файле (итого 0).

Макетов, `*Binding`, активностей, `V2RayVpnService`, адаптеров и `DIAG`-меток не добавлялось; UI не трогался.

---

## 6. Отклонения от задания и риски

1. **D1: `parseBatchConfig` молчит, когда в payload нет ни одной URI-строки** (`uri == 0`). Причина: иначе
   на неуспешном обновлении печатались бы две одинаковые строки (`parseBatchConfig` + фолбэк
   `parseNodesFromPayload`); «не-URI» payload и так виден по строке фолбэка (`lines=N uri=0 parsed=0 failed=0 schemes=`).
   На успешном пути строка одна и всегда с `uri > 0`.
2. **D1: для «разбора без MMKV» добавлена публичная `AngConfigBatchImporter.parseBatchLines(...)`** — чтобы
   счётчики штатного пути тестировались в JVM (сам `parseBatchConfig` тянет `MmkvManager.decodeSubscription`).
   Поведение `parseBatchConfig` не изменилось: тот же порядок (`distinct().reversed()`), тот же `V2rayNFmt`
   для `v2rayn://`, тот же `commitProfiles`, та же возвращаемая величина. `parseBatchSubscription` не затронут.
3. **D1: `parseCustomConfigServer` получил параметр `logTelemetry` (с дефолтом `true`)** — старые вызовы
   (`AngConfigManager`) совместимы; глушит только повторную строку в `parseConfigViaSub`.
4. **D1: `lines` теперь = непустые строки** в обоих путях (раньше `SmartSubFetcher` считал все строки, включая
   пустые). На дампах без пустых строк числа совпадают (`lines=236`); формат тестов T4-6 не изменился.
5. **D1: `parseConfig` по-прежнему сравнивает схему с префиксом с учётом регистра**, а `schemeOf` — без;
   строка вида `VLESS://…` попадёт в `uri` и в `failed` (честно: «похоже на URI, но не разобралось»).
   Поведение `parseConfig` намеренно не менялось.
6. **D3: константы обмера подняты** (`3000/12` и `2500/12`). Риск: 12 одновременных проб через ядро вместо 8 —
   чуть выше нагрузка на ядро/канал во время обмера; выигрыш — лимит пробы стал реальным, а бюджет 3 с / 2,5 с
   компенсирует ужесточение (раньше медленная нода могла «доехать» за счёт многократных таймаутов). Семантика
   `aliveRatio`/`markProbe`/`latencyMs`/`recordSuccess` не менялась, худшее время обмера не выросло (§2.2).
7. **D3: `arm()` перед `connect`/записями** — на 127.0.0.1 это доли миллисекунды, но если бюджет уже вышел,
   проба выходит с `-1L` не начиная операцию (никаких «лишних» секунд).
8. **Риск флака сетевого теста**: `testProbeOfSilentServerStaysInsideTimeout` проверяет `< 1500 мс` при лимите
   300 мс (запас ×5), «молчащий» сервер — локальный `ServerSocket` на `127.0.0.1`, поток демон и прерывается
   в `finally`; на прогоне — ~0,3 с.
9. **D2: код не менялся**, см. §3; «+3» из T4-7 — пары `network=""` vs `"tcp"`, это зафиксировано как
   наблюдение P3, а не правилось.

---

## 7. Что НЕ проверено (это этап 3, устройство `ca8fcf7`) и чек-лист приёмки

**НЕ ПРОВЕРЕНО:** реальная строка `📋 [Sub] lines=…` в logcat на живой подписке; фактический `elapsedMs`
`/sweep` и initial sweep через ядро на 150–256 нодах; влияние `C=12/T=3000` на `aliveRatio` (не потерялись ли
живые-но-медленные ноды); работа пула и регрессии после правок. Ни одного adb-вызова на этом этапе не было.

Чек-лист этапа 3:

1. `assembleFdroidDebug` и `adb -s ca8fcf7 install -r` APK этого этапа; проверить свежий `lastUpdateTime`.
2. Обновить подписку `import sub` (локальная на 8099 + `adb reverse` — см. отчёт 35 §8.1; либо реальная с
   полным mimicry-набором) → в logcat **строка `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…`
   с `parsed == uri` и `failed == 0`** (одна строка на обновление; при `failed > 0` — прислать только её и
   классы исключений).
3. `GET http://127.0.0.1:29998/status` (секция `probe`) и `GET /sweep`: `elapsedMs` теперь должен быть
   ≤ ~`N/12 × 3 с` (для 210 нод — ≤ ~53 с, для 256 — ≤ ~64 с); записать факт для 210 нод и `aliveRatio`.
4. Single-flight: повторный `GET /sweep` во время обмера → `HTTP 409` + `{"busy":true}`.
5. Регрессии SP-1/F4/T1/T3: `raw/cand/nodes` (`nodes == cand`, `rules = cand + 3` при `packs=0`), порты
   `10807/10808/29998` и `30001+`, `0` `FATAL EXCEPTION`, `0` `EMPTY pool`, `0` `invalid filter regex`.
6. Уборка: остановить поднятые серверы, `adb forward/reverse --remove-all`, удалить временные файлы,
   приложение оставить установленным.

---

## 8. Состояние для следующего агента

- **Сделано:** D1 (телеметрия парсера на штатном пути `AngConfigBatchImporter.parseBatchConfig` + общий
  `SubParseTelemetry`, одна строка на обновление, без дубля в фолбэке), D3 (дедлайн на всю пробу в
  `SmartPoolProber.probeSingleUrl`, бюджет в `probeLocalSocks`, константы `3000/12` и `2500/12`), D2 разобран
  без правок кода, D5/D6 — наблюдения. Новые тесты: `SubParseTelemetryTest` (6), `SmartPoolSweepDeadlineTest` (4).
- **Числа:** см. §4.3 (XML, линт, assemble), clean-core греп 0/0 (§5).
- **Не сделано намеренно:** ничего не коммичено (коммит — оркестратор), устройство не трогалось.
- **Открыто для этапа 3:** подтвердить на устройстве строку телеметрии, `elapsedMs` обмера, single-flight и
  регрессии (§7). Вопрос «~90 % живых» остаётся за владельцем/оркестратором: на свежем срезе 0.81/0.73
  (отчёт 35 §8.3), код `aliveRatio` и порогов не менялся.
- **Файлы этапа:** `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SubParseTelemetry.kt` (новый),
  `.../smartpool/SmartSubFetcher.kt`, `.../smartpool/SmartPoolProber.kt`,
  `.../handler/AngConfigBatchImporter.kt`, `.../handler/AngSubscriptionUpdater.kt`,
  `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SubParseTelemetryTest.kt` (новый),
  `.../smartpool/SmartPoolSweepDeadlineTest.kt` (новый), `docs/reports/37-t4-fix-d1-d3.md`, `docs/state/t4.md`.
