# 51 — этап 2 T6: обновление подписки через ноды SmartPool

**Задача:** T6 (отчёт 48 — разведка и план `T6-1 … T6-10`). Ветка `clean-core`, HEAD `3c345fe6`, дерево чистое на старте этапа 2.
**Этап:** 2 (реализация). Устройство не трогалось (`adb` не запускался), коммитов/пушей нет, `AndroidLibXrayLite`/`hev-socks5-tunnel`/`libs.versions.toml` не менялись.
**Секреты:** URL подписки, токены, UUID, `poolSessionToken`, mimicry-заголовки в логах/отчёте не печатаются (в логах — только `remarks`, локальный порт, статус, число узлов).
Trace — `tmp-agents/trace-51.md`, состояние — `docs/state/t6.md` (секция «Этап 2 (отчёт 51)»).

Решения оркестратора по §9 отчёта 48 (Q1–Q8) выполнены: транспорт — **вариант B** (SOCKS5 → TLS → HTTP/1.1 прямо в порт ноды `30001+`, диспетчер 10808 в переборе не участвует); эфемерное ядро — **только при `CoreServiceManager.isRunning()==false`** (при ядре с обычным профилем — одна попытка через SOCKS 10808); лимиты — попытка 6 000 мс, дедлайн цикла 120 000 мс, `MAX_NODE_ATTEMPTS=24`, эфемерный пул ≤ 16 нод и дедлайн ≤ 90 000 мс; UI-индикатор не делался; ручное обновление идёт тем же путём; ЧС — только в памяти; 404/403 — WARN и неуспех каскада.

---

## §1 Что изменено

Новые файлы (все — `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/`):

| Файл | Что | Строки |
|---|---|---|
| `SubUpdateCycle.kt` | T6-1 + T6-4-кандидаты: `SubUpdateLimits` (все константы цикла), `SubFetchAttempt`, `SubUpdateCycle` (ЧС нод одного цикла, `attempts`/`nodeAttempts`/`nodeCandidates`, `lastVia`, `lastFailure`, дедлайн), `SubUpdateCycleRegistry` (активные циклы + `lastFinished`, `statusSnapshot()`), `SubUpdateNode`, `SubUpdateCandidates.plan()` | `:10` limits, `:48` cycle, `:123` snapshot, `:142` registry, `:191` node, `:202` plan |
| `SubNodeHttpFetcher.kt` | T6-2, вариант B: мини-клиент SOCKS5 → TLS → HTTP/1.1 (`SubHttpResponse`; RFC 1929 auth по `INTERNAL_POOL_USER`/`poolSessionToken`; CONNECT ATYP 1/3/4; TLS через `SSLSocketFactory`; mimicry-заголовки; чтение `Content-Length`/`chunked`/до EOF; gzip через `SmartSubFetcher.decompressBytes`; дедлайн на каждую блокирующую операцию) | `:16` response, `:29` object, `:46` `get(...)` |
| `SubUpdateViaNodes.kt` | T6-4: перебор нод пула без диспетчера — чёрные ноды пропускаются, неудача → `cycle.markFailed` + `🚫`-лог, успех (`2xx` + разбираемый payload) → `cycle.markSucceeded` + `✅`-лог; уважает `MAX_NODE_ATTEMPTS` и дедлайн цикла; getter/payload-предикат/логи внедряются | `:14`, `:16` |
| `SubUpdateCascade.kt` | T6-3: чистый каскад уровней direct → (пул-ноды \| SOCKS профиля) → эфемерный пул; `↩️`-лог отказа уровня 1, `♻️`-лог сброса ЧС, `❌`-лог «все ноды перебраны»; все уровни внедряются лямбдами (тестируется без сокетов) | `:19`, `:31` |

Изменённые файлы:

| Файл | Было → стало | Строки |
|---|---|---|
| `smartpool/SmartSubFetcher.kt` | `fetchRawContentWithCascade(subUrl, secret, profile)` без проверки статуса → новая сигнатура с дефолтами `(subUrl, secret = null, profile = null, subId = null, cycle = null)`; `subId == null` (Gist) — legacy-каскад `fetchLegacyRawContent` (1→2→3, но не-2xx = отказ уровня); `subId != null` — `fetchViaSubUpdateCascade` через `SubUpdateCascade`; `fetchDirect` → `fetchDirectResponse` (`SubHttpResponse` со статусом); `fetchViaActiveCoreFallback` теперь проверяет `resp.isSuccessful`; новый публичный критерий `isUsableSubscriptionPayload` и `fetchViaProfileSocksAttempt` (SOCKS 10808), `fetchViaPoolNodesAttempt`, `fetchViaEphemeralAttempt` | `:31`, `:55`, `:77`, `:95`, `:103`, `:129`, `:138`, `:445`, `:463` |
| `smartpool/SmartEphemeralPoolRunner.kt` | поднимал ядро и лез в `30001` через `Proxy.Type.SOCKS` без пароля → T6-5: попытки через `SubNodeHttpFetcher` в порты `30001+` с `SmartPoolManager.getPoolAuthCredentials()` и перебором; кандидаты режутся до `MAX_EPHEMERAL_NODES=16`; ядро поднимается только при `coreActive()==false` и отсутствии активной пул-сессии; ожидание готовности `waitForPort` (до 3 с вместо `Thread.sleep(200)`); дедлайн ≤ 90 000 мс; `stopLoop()` + `⏹️`-лог в `finally`; внедряемые `coreActive`/`candidatesProvider`/`poolSessionActive` (`fetchWithDeps`) для JVM-тестов | `:30`, `:33`, `:36`, `:39`, `:52`, `:164` |
| `smartpool/SmartPoolManager.kt` | добавлен только читающий `getPoolUpdateCandidates(limit = MAX_NODE_ATTEMPTS)`: лидер → стендби по `latencyMs` → живые (`latencyMs > 0`) → холодные; `penalize`/`rotateLeader` не вызываются, существующие методы не тронуты | `:153` |
| `handler/AngSubscriptionUpdater.kt` | `updateConfigViaSub` вызывал каскад без цикла → T6-6: вся работа обёрнута в `runWithCycle(guid, remarks) { cycle -> … }` (единый вход для всех триггеров, включая ручное обновление), `fetchRawContentWithCascade(url, profile, subId = it.guid, cycle = cycle)`, лог `🔄` старта цикла, `✅`-лог успеха с `via`/попыткой/сбросом ЧС, T6-7: WARN при `count == 0` и в ветке пустого контента (с `nodeAttempts`/`blacklistSize`/причиной); `finally` снимает цикл | `:45`, `:111`, `:129` |
| `smartpool/SmartPoolStatusServer.kt` | T6-9 (аддитивно): в `buildStatusJson` добавлен ключ `"subUpdate"` (`cycle`, `active`, `attempts`, `blacklist`, `lastVia`, `lastResultAt`); старые ключи и `probe`-секция не менялись | `:200` |
| `test/.../SmartEphemeralPoolRunnerTest.kt` | 1 тест «объект существует» → 5 тестов (активное ядро → `null`, пустые кандидаты → `null`, активная пул-сессия → `null`, лимит ≤ 16) | — |

Новые тесты: `SubUpdateCycleTest.kt`, `SubNodeHttpFetcherTest.kt`, `SubUpdateCascadeTest.kt`, `SubUpdateCandidatesTest.kt` (все в `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/`).

Инварианты §5 отчёта 48 не тронуты: `SmartPoolConfigBuilder.buildMultiInboundConfig` (сигнатура и состав конфига), `rules = cand + 3` и порядок правил, порты `10807/10808/29998/30001+`, протокол диспетчера, `/status`/`/sweep` (только новый ключ), `SmartPoolProber` (не менялся — SOCKS-хендшейк продублирован в `SubNodeHttpFetcher`), `VpnBuilderHelper`, Gist-путь (`subId = null`).

---

## §2 Как теперь работает цикл обновления

```
Триггер (ручное меню / экран подписок / сервис / WorkManager / автообновление пула / импорт по схеме)
  → AngConfigManager.updateConfigViaSubAll() → AngSubscriptionUpdater.updateConfigViaSub(sub)
      проверки enabled/guid/remarks/url, canUpdate, isValidUrl
      → runWithCycle(guid, remarks) { cycle ->                 ← SubUpdateCycleRegistry.start → новый id, пустая ЧС
          SmartSubFetcher.fetchRawContentWithCascade(url, profile, subId = guid, cycle = cycle)
            SubUpdateCascade.run:
              1) direct (OkHttp, mimicry, 15 с): принять только 2xx + isUsableSubscriptionPayload
                 иначе WARN «↩️ [SubUpdate] Прямой ответ отклонён: code=… nodes=… → пробую через ноды пула»
              2) ноды активного пула (SubUpdateViaNodes, порты 30001+ по варианту B, до 24 попыток)
                 пул не активен →          3) профиль ядра (SOCKS 127.0.0.1:10808, ОДНА попытка, если isRunning)
                 ядро выключено →          4) эфемерный пул (SmartEphemeralPoolRunner: ≤16 нод, порты 30001+)
              успех → ♻️ сброс ЧС (лог); неудача всех уровней → ❌ «Все рабочие ноды перебраны (M из M, ЧС k)»
          } finally { SubUpdateCycleRegistry.finish(guid, cycle) }   ← ЧС выбрасывается в любом исходе
      далее по-прежнему: HttpUtil-фолбэк при пустом теле → parseConfigViaSub → сверка хэша → onProxiesUpdated
```

Порядок кандидатов: `SmartPoolManager.getPoolUpdateCandidates()` → лидер → стендби по `latencyMs` → живые (`isAvailable()` и `latencyMs > 0`) → холодные (`latencyMs ≤ 0`), без дублей по порту, уже чёрные в этом цикле пропускаются (`SubUpdateCandidates.plan`).

Лог-строки для приёмки (`logcat -s SmartPool:*`), все — без URL/токенов/UUID:
- `🔄 [SubUpdate] Цикл #<id> подписка '<remarks>': старт (tier=direct)`
- `↩️ [SubUpdate] Прямой ответ отклонён: code=<n|err> nodes=<k> → пробую через ноды пула`
- `🚫 [SubUpdate] Нода '<remarks>' (порт <port>) в ЧС цикла: <reason>` (`timeout|refused|socks_auth|socks_connect|status=NNN|empty|nodes=0`)
- `✅ [SubUpdate] Получено через ноду '<remarks>' (порт <port>): статус 200, узлов N`
- `✅ [SubUpdate] Получено через профиль (SOCKS 127.0.0.1:10808): статус 200, узлов N`
- `♻️ [SubUpdate] ЧС цикла #<id> сброшена после успеха (было k нод)`
- `❌ [SubUpdate] Все рабочие ноды перебраны (M из M, ЧС k), обновление не получено`
- `❌ [SubUpdate] Подписка '<remarks>': обновление не получено, попыток=… из …, нод в ЧС=…, последняя причина=…` (T6-7, ветка `count == 0`)
- `🔄/✅ … ЧС цикла #<id> (k нод) сброшена` (итог успеха в `AngSubscriptionUpdater`)
- существующие `⚡ [EphemeralPool] Запуск скрытого SmartPool …`, `⏹️ [EphemeralPool] … порты закрыты`, `📋 [Подписка] Распарсено N узлов`, `⚡/🔍 [Сверка хэша]`.

---

## §3 Тесты

Полный прогон `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` (последним, числа из XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`):

- **было (база):** `suites=95 tests=519 failures=0 errors=0 skipped=1`
- **стало:** `suites=99 tests=558 failures=0 errors=0 skipped=1` (+4 набора, +39 тестов, тот же 1 skipped — `SmartSubOnlineIntegrationTest`, живые тесты не включались)

Новые/расширенные наборы (все на JVM, только `127.0.0.1`, короткие таймауты, без флаков; фильтрованный прогон этих 5 наборов: 40 тестов, 0 падений):

| Набор | Тестов | Что проверяет |
|---|---|---|
| `smartpool/SubUpdateCycleTest` | 8 | T6-1/T6-6/T6-9: новый цикл с пустой ЧС; `markFailed` добавляет ключ и не дублирует; `finish` снимает запись, `lastFinished` заполнен, следующий `start` — новый `id` и пустая ЧС; два `subId` независимы; `markFailed` из 4 потоков × 50 (200 записей, ничего не потеряно); `AngSubscriptionUpdater.runWithCycle` (единый вход, в т.ч. ручного обновления) снимает цикл и на нормальном возврате, и на исключении; `SubUpdateCycleRegistry.statusSnapshot()` для `/status`; константы лимитов и дедлайн цикла |
| `smartpool/SubNodeHttpFetcherTest` | 7 | T6-2: фейковый SOCKS5-сервер на `127.0.0.1:0` — успех (auth `INTERNAL_POOL_USER`/пароль, CONNECT ATYP=3 с доменом и портом 80, mimicry-заголовки, gzip-тело декодировано); неверный пароль → `error=socks_auth`, `status=null`; молчащий сервер → `error=timeout` и укладывается в `timeoutMs` (400 мс < 3 с); `404` → `status=404` и `isSuccess=false`; chunked-тело собрано; тело без `Content-Length` до EOF; закрытый порт → `refused/io/timeout` |
| `smartpool/SubUpdateCascadeTest` | 12 | T6-3/T6-4/T6-7: успех direct останавливает каскад (ноды/эфемерный не вызываются); `404` у direct → `↩️`-лог и переход к нодам пула, первая живая нода даёт результат, эфемерный не вызывается; `200` + 0 нод отклонён (`nodes=0` в логе) → перебор; успех на эфемерном при выключенном ядре; при ядре с обычным профилем — одна попытка через `profile`-SOCKS и эфемерный не поднимается (Q2); все уровни провалены → пустой результат и `❌ … (M из M, ЧС k)`; walker: мёртвая нода (timeout) → `🚫`-лог и ЧС, вторая даёт 200 → `✅ … через ноду 'Node-2' (порт 30002)`; нода из ЧС этого цикла повторно не пробуется; лимит `MAX_NODE_ATTEMPTS=24` на 40 кандидатов; просроченный дедлайн цикла не делает попыток; сброс ЧС после успеха (`♻️ … было 1 нод`) и новый цикл с пустой ЧС; `isUsableSubscriptionPayload` (payload с нодой / «404 not found» / «ok» / пусто) |
| `smartpool/SubUpdateCandidatesTest` | 8 | T6-4: порядок «лидер → стендби по `latencyMs` → живые → холодные»; дублей по порту нет (нода в нескольких списках); чёрные пропускаются; лимит (24 / 0 / 3); пустой вход; `getPoolUpdateCandidates()` без balancer → пусто |
| `smartpool/SmartEphemeralPoolRunnerTest` (расширен) | 5 (было 1) | T6-5: `coreActive()==true` → `null` без запроса кандидатов; пустые кандидаты → `null`; активная пул-сессия → `null` и кандидаты не запрашиваются; `ephemeralLimit`: 0→0, 1→1, 16→16, 234→16 (≤ 16) |

Регресс инвариантов — существующие наборы прошли без изменений: `SmartPoolConfigBuilderRoutingPackTest` (`directSocksRuleStaysAtPositionZeroWithPacks`, `emptyRoutingPacksGiveTheSameConfigAsBefore`, `packsDoNotTouchInboundsOrOutbounds`), `SmartPoolConfigBuilderBlacklistTest`, `SmartPoolStatusProbeSectionTest` (старые ключи `/status` и `probe`-секция), `SmartCascadeFallbackTest`, `SmartSubFetcherTelemetryTest`, `SmartPoolSubAutoUpdaterTest`, `SubscriptionUpdateCoordinatorTest`, `DirectSocksInboundTest`.

---

## §4 clean-core, линт, сборка

- **Греп по изменённым/новым main-файлам** (`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|Binding`) — **0 совпадений** (проверены 9 файлов из §1).
- **Линт** `:app:lintFdroidDebug`: `0 errors, 289 warnings` (как в базе; новых предупреждений на изменённых файлах нет). Отчёт: `V2rayNG/app/build/reports/lint-results-fdroidDebug.txt`.
- **Сборка** `:app:assembleFdroidDebug`: `BUILD SUCCESSFUL` (лог — `tmp-agents/assemble-51.log`).
- **`git status --short`** — только мои файлы: 5 изменённых и 4 новых в `V2rayNG/app/src/main/java/com/v2ray/ang/**`, 1 изменённый и 4 новых в `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/**`, плюс `docs/reports/51-…`, `docs/state/t6.md`, `tmp-agents/trace-51.md`. Коммитов/пушей нет.

---

## §5 Отклонения от плана и принятые решения

1. **Таймаут попытки — 6 000 мс** (`SubUpdateLimits.ATTEMPT_TIMEOUT_MS`), а не 8 000 мс из §4 T6-2 отчёта 48 — по решению оркестратора (Q3). Аналогично: дедлайн цикла `120 000` (а не 60 000), `MAX_NODE_ATTEMPTS = 24` (а не 12), эфемерный пул ≤ 16 нод с дедлайном ≤ 90 000 мс. Все числа — именованные константы в `SubUpdateLimits`, покрыты тестом `testCycleDeadlineIsBoundedByLimits`.
2. **`SubUpdateNode` вместо `SmartNodeState`** в плане кандидатов/ЧС: чистый data class (`key` = `SmartNodeState.hash`, `remarks`, `localPort`, `latencyMs`) — планировщик (`SubUpdateCandidates.plan`) и перебор (`SubUpdateViaNodes`) не зависят от Android и проверяются на JVM; `SmartPoolManager.getPoolUpdateCandidates()` только маппит `SmartNodeState` → `SubUpdateNode`.
3. **Единый вход цикла вынесен в `AngSubscriptionUpdater.runWithCycle`** (inline, `try/finally`) — так цикл гарантированно снимается и на ранних `return`, и на исключении, и это можно проверить JVM-тестом. Триггеры не менялись: ручное меню/экран подписок, сервис, WorkManager, автообновление пула, импорт по схеме — все идут через `AngSubscriptionUpdater.updateConfigViaSub` → `runWithCycle`.
4. **Уровень «ядро запущено обычным профилем»** (`Q2`): одна попытка через SOCKS `127.0.0.1:getSocksPort()` (по умолчанию 10808) `Proxy.Type.SOCKS`, без перебора; эфемерный пул в этом случае не поднимается (`isCoreRunning()` == true).
5. **`fetchViaActiveCoreFallback`** (legacy-уровень 2 для Gist-вызовов) оставлен как был по транспорту, но теперь отклоняет не-2xx ответ — в рамках разрешённого инвариантом §5.7 отчёта 48 изменения.
6. **SOCKS5-хендшейк продублирован** в `SubNodeHttpFetcher`, а не вынесен из `SmartPoolProber.probeSingleUrl`: пробер и его тесты не тронуты вовсе (минимум риска для T4/`/sweep`).
7. **`SmartEphemeralPoolRunner.fetchWithDeps`** — `internal`-точка входа с внедряемыми проверками (`coreActive`, `candidatesProvider`, `poolSessionActive`): реальный запуск ядра в JVM не проверить, зато ранние выходы (активное ядро / активная пул-сессия / пустые кандидаты) и лимит 16 нод покрыты.
8. **T6-9 (`/status`)** сделан аддитивно (`"subUpdate"`), старые ключи и `probe` не менялись; `SmartPoolStatusProbeSectionTest` зелёный.
9. **UI-индикатор не делался** (Q4). Поведение возвращаемого значения приложения не менялось: неудача по-прежнему `SubscriptionUpdateResult(failureCount = 1)`.
10. **Схема проверки на устройстве (Q8)** — этап 3 делает схему **B** (локальный сервер на ноуте + `adb reverse`), без внешнего порта ноута; чек-лист ниже переписан под неё (схема A из §8 отчёта 48 не предполагается).

---

## §6 Риски и что осталось

- **Не проверено на устройстве** (только этап 3): реальный старт эфемерного ядра и занятость портов `30001+`/`10807`; реальный SOCKS5-авторизованный коннект в порт ноды; поведение при VPN+пул; поведение в фоне (Doze/WorkManager — R8).
- **R1/R5 (длительность цикла):** худший случай — прямой запрос до 30 с + 24 попытки × 6 с + эфемерный пул ≤ 90 с, всё ограничено дедлайном цикла 120 с (перебор и эфемерный пул уважают `deadlineAtMs`, это покрыто тестом `testWalkerStopsAtCycleDeadline`). Автотриггер может «съесть» до 2 минут фонового времени на подписку — этап 3 должен посмотреть, не ругается ли WorkManager.
- **R12 (порт 10807 в эфемерном конфиге):** по-прежнему добавляется при `isVpnMode()`; при выключенном основном ядре порт должен быть свободен. Если `startLoop` не поднялся — WARN `❌ [EphemeralPool] Не удалось запустить временное ядро` и уровень считается проваленным (не исключение).
- **R3 (гонка с `startSession`):** эфемерный уровень стартует только при `coreActive()==false` и `getCurrentLeader()==null` под `ephemeralMutex`; `SmartPoolManager.stop()/startSession()` из пути обновления не вызываются.
- **R6/R7 (балансировщик):** перебор идёт прямо в порты `30001+`; `balancer.penalize/rotateLeader` из обновления не вызываются; ЧС — только объект цикла в памяти.
- **Двойной парсинг payload:** `isUsableSubscriptionPayload` и `SubUpdateViaNodes` разбирают тело, затем `parseConfigViaSub` разбирает его ещё раз (финальный арбитр `count`). Для 200+ нод это единицы миллисекунд, но на слабом устройстве этап 3 стоит глянуть время в логах.
- **Фолбэк `HttpUtil.getUrlContentWithUserAgent`** после пустого каскада оставлен как был (в т.ч. HTTP-прокси на `getHttpPort()`); при активном пуле он может снова попасть в диспетчер 10808 и наказать лидера `penalize`. Это старое поведение, в T6 не менялось; если на этапе 3 увидим `penalize` от подписки — фолбэк нужно отключать при активном пуле (кандидат на T6-fix).
- **Gist-путь** работает как раньше (`subId = null`), но не-2xx ответ теперь отказ — на этапе 3 проверить `[GistSync]` после успешного обновления подписки.

---

## §7 Что проверить на этапе 3 (отчёт 52, устройство `ca8fcf7`, `com.v2ray.ang.fdroid`)

Схема проверки — **B** (Q8): на ноуте маленький HTTP-сервер (`127.0.0.1:8099`, отдаёт payload или `404`), `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`, подписка смотрит на `http://127.0.0.1:8099/sub.txt`; для «настоящего 200 через ноду» — дополнительно схема C из §8.1 отчёта 48 (SOCKS-нода на ноуте + `127.0.0.2:8099`).

| # | Что | PASS |
|---|---|---|
| 1 | Сборка/установка APK этого этапа, `FATAL EXCEPTION` 0 | приложение стартует |
| 2 | База: пул `Overseas Auto` на `import sub` | `built multi-inbound config: nodes=N, inbounds=N+1, outbounds=N+3, rules=N+3 … directSocks=socks-10807` (инварианты §5 целы), `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998` |
| 3 | Уровень 1 отклоняет не-200 (схема B: прямой `404`) | `↩️ [SubUpdate] Прямой ответ отклонён: code=404 nodes=0 → пробую через ноды пула` (раньше было молчаливое «Распарсено 0») |
| 4 | Перебор нод и ЧС (VPN on, пул; схема B) | `🚫 [SubUpdate] Нода '…' (порт 300XX) в ЧС цикла: …` ≥ 1, попыток не больше 24; в GoLog `accepted tcp:127.0.0.1:8099 [in-300XX → out-300XX]`; в `/status` `failCount` лидера/стендби от наших попыток **не растёт** |
| 5 | Успех через ноду (VPN on; схема B при 200 или C) | `✅ [SubUpdate] Получено через ноду '<remarks>' (порт 300XX): статус 200, узлов N`; `📋 [Подписка] Распарсено N узлов`; `⚡/🔍 [Сверка хэша]`; `♻️ [SubUpdate] ЧС цикла #… сброшена после успеха (было k нод)`; `✅ [SubUpdate] Подписка '…' получена через pool …` |
| 6 | Сброс ЧС и новый цикл | в двух циклах `Цикл #<id>` растёт, второй цикл снова пробует лидера (ЧС пуста); после успеха ЧС пуста |
| 7 | VPN off / ядро off (ручное «Обновить подписку» при выключенной службе) | `⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (M нод)…` (M ≤ 16), попытки идут в `30001+` с авторизацией (нет `no matching auth method` в GoLog), в конце `⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты`, порты `30001+` после — не в LISTEN |
| 8 | Негативный случай (схема B, все ноды недоступны) | `❌ [SubUpdate] Все рабочие ноды перебраны (M из M, ЧС k), обновление не получено`, `📋 [Подписка] Распарсено 0 узлов`, `❌ [SubUpdate] Подписка '…': обновление не получено, попыток=… из …, нод в ЧС=…`, тост с `failureCount=1`; приложение не падает, пул/VPN живы |
| 9 | Ручное обновление запускает механизм | те же строки `[SubUpdate]` из меню «Обновить подписку» и с экрана подписок (не только автотаймер) |
| 10 | Инварианты/регрессии (как в отчёте 46 §3) | `10808 socks → 204`, `10807 socks/http → 204`, `/status` 200, лидер менялся, порты LISTEN = `cand` + 10807/10808/29998, `FATAL EXCEPTION` 0, `EMPTY pool` 0 |
| 11 | `/status` (T6-9) | ключ `subUpdate` (`cycle`, `active`, `attempts`, `blacklist`, `lastVia`, `lastResultAt`) присутствует и меняется после цикла; старые ключи и `probe` на месте |
| 12 | Gist не сломан | после успешного обновления `[GistSync] …` без новых ошибок |

---

## §8 Состояние для следующего агента

- **HEAD/ветка:** `clean-core` @ `3c345fe6`; коммитов/пушей на этапе 2 **не было** — правки лежат в рабочем дереве (оркестратор коммитит).
- **Изменённые файлы (main):** `handler/AngSubscriptionUpdater.kt`, `smartpool/SmartSubFetcher.kt`, `smartpool/SmartEphemeralPoolRunner.kt`, `smartpool/SmartPoolManager.kt`, `smartpool/SmartPoolStatusServer.kt`.
- **Новые файлы (main):** `smartpool/SubUpdateCycle.kt`, `smartpool/SubNodeHttpFetcher.kt`, `smartpool/SubUpdateViaNodes.kt`, `smartpool/SubUpdateCascade.kt`.
- **Тесты:** изменён `smartpool/SmartEphemeralPoolRunnerTest.kt`; новые `SubUpdateCycleTest.kt`, `SubNodeHttpFetcherTest.kt`, `SubUpdateCascadeTest.kt`, `SubUpdateCandidatesTest.kt` (в `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/`).
- **Числа:** XML `suites=99 tests=558 failures=0 errors=0 skipped=1`; линт `0 errors, 289 warnings`; `assembleFdroidDebug` — `BUILD SUCCESSFUL`.
- **Артефакты:** `docs/reports/51-t6-subscription-update-fix.md` (этот), `tmp-agents/trace-51.md`, `docs/state/t6.md` (секция «Этап 2 (отчёт 51)»).
- **Следующий отчёт этапа 3 — 52** (`docs/reports/52-t6-subscription-update-acceptance.md`). Номера 49/50 заняты T5 — не трогать `docs/reports/47-*`, `docs/state/t5.md`, `tmp-agents/trace-47.md`.
- **Что осталось/не сделано:** T6-1…T6-10 из §4 отчёта 48 выполнены все (P0 и P1); UI-индикатор — сознательно нет (Q4); на устройстве ничего не проверялось (нет `adb` на этапе 2).
- **Известные хвосты для этапа 3:** см. §6 — фолбэк `HttpUtil` при активном пуле (возможный `penalize`), длительность худшего цикла (до 120 с), занятость 10807 у эфемерного ядра, двойной парсинг payload.

