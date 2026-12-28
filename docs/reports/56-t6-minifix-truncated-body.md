# 56 — этап 2 T6: мини-фикс D55-1 (обрезка тела ответа через ноду)

- Задача: T6, этап 2 конвейера (мини-фикс) после отчёта 55 (`docs/reports/55-t6-scheme-c-acceptance.md`, дефект **D55-1**).
- Репозиторий: `E:\v2rayNG`, ветка `clean-core`, HEAD `45ebb145`, дерево на входе чистое; **коммитов и пушей нет**, на устройстве не работали (`adb` не использовался).
- Суть дефекта: при `200` через ноду тело подписки пришло обрезанным (42 узла из 236, ≈17 КБ из 106 854 Б) и было принято как **успех** — подписка молча потеряла 194 профиля.
- Итог этапа: обрезка тела стала **ошибкой попытки** (`truncated` / `gzip`), нода уходит в ЧС цикла, перебор идёт к следующей; добавлена телеметрия «байт против Content-Length» без секретов; `ATTEMPT_TIMEOUT_MS` 6 000 → 10 000 мс; 6 новых JVM-тестов; UNIT 109/619, линт 0 errors / 289 warnings, `assembleFdroidDebug` — зелёный.

## §1 Что изменено

| Файл:строка | Что | До → после |
|---|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SubNodeHttpFetcher.kt:20-31` | `SubHttpResponse` | `(status, body, error)` → `+ bytes, contentLength, chunked` (с дефолтами, старые вызовы компилируются); `isSuccess` теперь `2xx && error == null` |
| `.../SubNodeHttpFetcher.kt:53-56` | коды ошибок | `+ ERR_TRUNCATED = "truncated"`, `+ ERR_GZIP = "gzip"` |
| `.../SubNodeHttpFetcher.kt:182-185` | поток ответа для plain HTTP | новый `BufferedInputStream(socket.getInputStream())` → **тот же** поток, что читал SOCKS-хендшейк (для `transport === plain`); для TLS — поток сокета, как раньше |
| `.../SubNodeHttpFetcher.kt:229-287` | `readResponse` | при `Content-Length: N` и EOF на M<N возвращалось `SubHttpResponse(200, M байт, null)` → теперь `SubHttpResponse(status, null, ERR_TRUNCATED, bytes = M, contentLength = N)`; chunked-обрыв → `ERR_TRUNCATED, bytes, chunked = true`; битый/обрезанный gzip → `ERR_GZIP` (тело не возвращается); пустое тело → `""`, как раньше |
| `.../SubNodeHttpFetcher.kt:308-334` | `readChunked` | `ByteArray?` (любой сбой = `null` → `timeout`) → `BodyRead`: пустая строка размера = EOF (`Truncated`), недобор байт чанка = `Truncated`, непустой «CRLF» после чанка = `Truncated` (размер чанка не сошёлся), нет завершающего `0`-чанка = `Truncated`, дедлайн = `Timeout` |
| `.../SubNodeHttpFetcher.kt:349-379` | `readFullyStream` | «Короткий поток не ошибка: возвращается то, что пришло» → `readExact` (короткий поток = `Truncated`) и `readToEof` (только ветка «ни Content-Length, ни chunked» — чтение до EOF и есть полное тело) |
| `.../SubNodeHttpFetcher.kt:416-421` | `BodyRead` | новый `private sealed interface BodyRead { Ok(bytes); Truncated(bytesRead); Timeout }` |
| `.../SubNodeHttpFetcher.kt:275-283` | распаковка | `SmartSubFetcher.decompressBytes` (мягкая, при ошибке — сырые байты) → `SmartSubFetcher.decompressBytesStrict` (исключение → `ERR_GZIP`) |
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartSubFetcher.kt:498-507` | `decompressBytesStrict` | новый: gzip-магия или `Content-Encoding: gzip` → `GZIPInputStream` без `runCatching`; не-gzip → UTF-8 как есть. Мягкий `decompressBytes` не тронут (direct/legacy-путь) |
| `.../SubUpdateViaNodes.kt:56` | телеметрия успеха | `+ 📥 [SubUpdate] Нода '…' (порт …): тело X из Y байт (status 200)` (или `X байт (chunked, …)`, `X байт (до EOF, …)`) перед строкой `✅ … узлов N` |
| `.../SubUpdateViaNodes.kt:72-77` | классификация отказа | `2xx` с непустым телом не считался ошибкой → `resp.error != null -> resp.error`: `truncated`/`gzip` попадают в причину ЧС, а не в `empty`/`nodes=0`; `404` по-прежнему `status=404` |
| `.../SubUpdateViaNodes.kt:78-82` | WARN об обрезке | `+ ✂️ [SubUpdate] Обрезано тело через ноду '…' (порт …): X из Y байт → в ЧС` (для chunked — `X байт (chunked оборван)`, для EOF — `X байт (до EOF)`) |
| `.../SubUpdateViaNodes.kt:89-100` | `bodyLabel`/`truncatedLabel` | новые приватные помощники: только числа, порт и remarks — URL, токены, UUID, адреса в логи не попадают |
| `.../SubUpdateCycle.kt:12-17` | `ATTEMPT_TIMEOUT_MS` | `6_000L → 10_000L`; `CYCLE_DEADLINE_MS` остался `120_000L`, попытка по-прежнему режется остатком дедлайна (`minOf(timeoutMs, remaining)` в `SubUpdateViaNodes.kt:50`) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SubNodeHttpFetcherTest.kt` | фейковая SOCKS-нода | `+ truncateBodyAt`, `+ chunkedTruncated`, `+ gzipTruncated`; 5 новых тестов (ниже) |
| `.../SubUpdateCascadeTest.kt` | новый тест | `testTruncatedBodyGoesToBlacklistAndNextNodeSucceeds` |
| `.../SubUpdateCycleTest.kt:157` | ожидание лимита | `ATTEMPT_TIMEOUT_MS == 6_000L` → `10_000L` (обосновано в §5) |

Сборка/ядро/AAR/`libs.versions.toml` не трогались, UI и `/status`/`/sweep` не менялись.

## §2 Причина D55-1: что доказано, что гипотеза

**Доказано (код + факты отчёта 55):**

1. Старый `SubNodeHttpFetcher.readFullyStream(…, len, …)` при известном `Content-Length = 106854`
   читал до EOF и возвращал **что пришло** (≈17 КБ), без ошибки; `readResponse` отдавал
   `SubHttpResponse(status = 200, body = <42 строки>, error = null)`.
2. `SubUpdateViaNodes` (`:53-59` до правки) проверял `resp.isSuccess && body не пуст &&
   isUsableSubscriptionPayload(body)`, а порог «похоже на payload» — **хотя бы одна разобранная нода**
   (`SmartSubFetcher.kt:142-145`). 42 валидные строки порог проходили → `markSucceeded`,
   `📋 Распарсено 42 узлов`, новый хэш подписки, 194 профиля потеряны молча.
3. Попытка заняла ~0,1 с (дедлайн `ATTEMPT_TIMEOUT_MS = 6000` не истекал), а 42-я строка
   payload заканчивается на 17 038-м байте — то есть поток закрылся (FIN) после ~17 КБ, а не оборвался
   по нашему таймауту.
4. Телеметрии «получено байт против Content-Length» не было ни в одном логе (`SubUpdateViaNodes`,
   `SubNodeHttpFetcher`), поэтому ни причина, ни факт обрезки не были видны в logcat.

**Таблица «кто мог обрезать / почему приняли как успех»:**

| Кто | Мог ли обрезать 17 КБ из 106 854 | Обоснование / вердикт |
|---|---|---|
| (а) Наш read-путь: два `BufferedInputStream` на одном сокете (хендшейк `DataInputStream(BufferedInputStream(plain.getInputStream()))`, затем `readResponse` создавал **новый** буфер) | **Нет** | Сервер физически не может прислать байты HTTP-ответа до нашего `GET`, а `GET` уходит только после того, как прочитан весь ответ SOCKS `CONNECT` (4 байта + 4/16 адреса или 1+len + 2 порта = ровно 10 байт для ATYP=1). К моменту создания нового буфера на проводе нет ни одного байта тела, значит старому буферу их неоткуда «съесть». Для `https` `SSLSocket` оборачивает `plain` напрямую — та же аргументация (ClientHello уходит после хендшейка SOCKS). Вердикт: **не причина**; тем не менее поток хендшейка теперь переиспользуется (`SubNodeHttpFetcher.kt:184-185`), чтобы риск был исключён и структурно |
| (б) `soTimeout`/дедлайн посреди тела | **Нет** | `plain.soTimeout = remaining(deadline)` (остаток дедлайна **попытки**), истечение → `SocketTimeoutException` → `ERR_TIMEOUT`, нода в ЧС с причиной `timeout`, тела нет; старый код при `remaining<=0` в цикле чтения тоже возвращал `null` → `ERR_TIMEOUT`. Наблюдение «попытка ~0,1 с, тело пришло (42 строки)» с таймаутом не совпадает |
| (в) `Accept-Encoding: gzip` и ответ с/без `Content-Encoding` | **Нет** (для D55-1) | `MimicryProfile.encoding` по умолчанию `"gzip"` (`SmartRadarCapture.kt:19`), заголовок уходит. Но 42 разобранные строки — валидный **текст** payload; обрезанный gzip старый мягкий `decompressBytes` превратил бы в `String(сырые байты)` (мусор) → 0 узлов → отказ, а не 42 узла. Значит по проводу шло несжатое тело (сервер на 8099 gzip не применял). Отдельный, ранее «тихий» дефект: мягкая распаковка при битом gzip молча отдаёт сырые байты — для мини-клиента через ноду закрыт (`ERR_GZIP`), для direct/legacy-пути оставлен как был (§5) |
| (г) Внешний обрыв: HTTP-сервер / python-SOCKS-relay ноутбука (1080/1081) / socks-исходящая Xray в ноде / сеть | **Наиболее вероятно — да** | Наш буфер 8192 и цикл «до N» обрезку на 17 038 Б не объясняют (не круглое 8/16/32 КБ), а FIN пришёл после ~17 КБ. В отчёте 55 поток >16 КБ через фикстуру 1080 отдельным клиентом **не проверялся** (`curl --socks5-hostname 10808` до ноут-ноды не выполнялся), поэтому виновник среди (г) не локализован — для этого нужен `adb`, а он на этом этапе запрещён; после мини-фикса факт и величина обрезки видны в WARN `✂️ … X из 106854 байт` (шаг §6) |
| (д) Порог приёма payload (`isUsableSubscriptionPayload` = «≥1 нода») + `isSuccess` без проверки полноты | **Да — почему приняли как успех** | Чинить порог нельзя (законная подписка может содержать нечитаемые строки); правильно чинить транспорт: теперь при известной длине/чанках/gzip недобор — ошибка попытки до разбора payload, поэтому 42 из 236 больше не станет «успехом» **при любой** причине обрезки выше по цепочке (relay, xray, сеть, сервер) |

**Что даёт мини-фикс на устройстве (схема C, отчёт 57):** либо `200` и полное тело 106 854 Б →
`📥 … тело 106854 из 106854 байт (status 200)` + `Распарсено 236 узлов`; либо обрыв → WARN
`✂️ [SubUpdate] Обрезано тело через ноду '…' (порт …): X из 106854 байт → в ЧС` + `🚫 … в ЧС цикла: truncated`
и перебор к следующей ноде (подписка не портится).

## §3 Тесты (JVM, всё на `127.0.0.1`, без внешних соединений)

**`SubNodeHttpFetcherTest`** (12 тестов, +5 новых; фейковая SOCKS-нода умеет обрывать поток):

| Тест | Что проверяет |
|---|---|
| `testContentLengthFullBodyIsSuccessWithByteTelemetry` | `Content-Length: N` + ровно N байт → `200`, `isSuccess`, `error == null`, тело совпадает, `bytes == N`, `contentLength == N`, `chunked == false` |
| `testTruncatedContentLengthBodyIsErrorNotSuccess` | сервер закрывает поток на N/2 → `status == 200`, **`isSuccess == false`**, `error == "truncated"`, `body == null`, `bytes == N/2`, `contentLength == N` |
| `testTruncatedChunkedBodyIsError` | `Transfer-Encoding: chunked` оборван после первого чанка → `error == "truncated"`, `body == null`, `chunked == true`, `bytes == N/2` |
| `testTruncatedGzipBodyIsError` | gzip без трейлера при честном `Content-Length` → `error == "gzip"`, `body == null`, не успех |
| `testLargeSubscriptionPayloadIsDeliveredWhole` | 236 строк `vless://` (≥16 КБ) целиком через фейковую ноду → `200`, 236 строк, `bytes == contentLength == payload.size` |
| существующие 7 | `testSuccessWithAuthAndGzipBody`, `testWrongPasswordGivesAuthError`, `testSilentServerTimesOutWithinBudget`, `testNon200StatusIsReturnedAndNotSuccess`, `testChunkedResponseBodyIsAssembled`, `testBodyWithoutLengthIsReadToEof`, `testClosedPortGivesRefusedError` — зелёные без изменений |

**`SubUpdateCascadeTest`** (15 тестов, +1): `testTruncatedBodyGoesToBlacklistAndNextNodeSucceeds` —
нода 30001 отдаёт `SubHttpResponse(200, body=null, error="truncated", bytes=15, contentLength=30)` →
`SubUpdateViaNodes`: `✂️ [SubUpdate] Обрезано тело через ноду 'Node-1' (порт 30001): 15 из 30 байт → в ЧС`,
`🚫 … в ЧС цикла: truncated`, `cycle.isBlacklisted("hash-1")`; нода 30002 отдаёт полное тело →
успех, `attempt.viaPort == 30002`, `viaRemarks == "Node-2"`, `cycle.lastVia == "pool"`,
`lastRemarks/lastPort`, `lastFailure == null`, `attempts == nodeAttempts == nodeCandidates == 2`,
лог `📥 [SubUpdate] Нода 'Node-2' (порт 30002): тело N из N байт (status 200)`.

**`SubUpdateCycleTest`**: изменено одно ожидание — `ATTEMPT_TIMEOUT_MS == 10_000L` (обоснование в §5);
остальные тесты (включая `testCycleDeadlineIsBoundedByLimits`, `CYCLE_DEADLINE_MS == 120_000L`) зелёные.

**Числа прогонов:**

- фильтрованный (4 набора: `SubNodeHttpFetcherTest`, `SubUpdateCascadeTest`, `SubUpdateCycleTest`,
  `SmartCascadeFallbackTest`) — BUILD SUCCESSFUL, `SubNodeHttpFetcherTest` 12/12;
- **полный** (`--rerun-tasks --no-build-cache`, каталог `test-results/testFdroidDebugUnitTest` удалён перед
  прогоном) — BUILD SUCCESSFUL, XML: **109 наборов / 619 тестов / 0 failures / 0 errors / 1 skipped**
  (skipped — `SmartSubOnlineIntegrationTest`, как и до правок). До правок: 109 / 613 / 0 / 0 / 1 → **+6 тестов**.

## §4 clean-core, линт, сборка, инварианты

- **Запреты clean-core** по 7 изменённым файлам (grep
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|println\(`):
  **0 совпадений**. Новых `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView нет; UI не трогался
  (только Kotlin-логика `smartpool` и JVM-тесты). Секретов в логах/отчёте нет (URL — `<local-sub-url>`,
  фикстуры — LAN-IP ноутбука).
- **Линт:** `.\gradlew.bat :app:lintFdroidDebug` → BUILD SUCCESSFUL;
  `lint-results-fdroidDebug.txt` → **0 errors, 289 warnings** (как до правок; на изменённых файлах
  предупреждений 0).
- **Сборка:** `.\gradlew.bat :app:assembleFdroidDebug` → BUILD SUCCESSFUL (41 task: 4 executed, 37 up-to-date).
- **UNIT:** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` → BUILD SUCCESSFUL;
  XML 109/619/0/0/1 (см. §3).
- **Инварианты не затронуты:** форматы `/status` и `/sweep` (`subUpdate` из 6 ключей, `probe`-ключи T5),
  `rules = cand + 3` при `packs=0`, порядок правил (`socks-10807` индекс 0 → блоклист → ноды → паки →
  `PRIVATE_IP_LIST`), порты `10807/10808/29998/30001+`, SP-1/F4/T1/T3/T4/U1, отсутствие
  `balancer.penalize` от обновления — эти пути не менялись (правки только в мини-клиенте через ноду,
  телеметрии `SubUpdateViaNodes`, константе таймаута и тестах). Ядро/AAR/`libs.versions.toml` не трогались,
  `master` не мержился, коммитов нет.

## §5 Отклонения, решения и что осталось

- **D1 (решение, разрешено заданием): `ATTEMPT_TIMEOUT_MS` 6 000 → 10 000 мс** (`SubUpdateCycle.kt:12-17`).
  Таймаут покрывает connect + SOCKS5-хендшейк + CONNECT + (TLS) + запрос + **чтение тела**: подписка
  100–300 КБ на 20 КБ/с — это 5–15 с, 6 с было впритык, и при полном теле 106 КБ медленная нода резалась
  бы нашим же таймаутом (это уже не частичное тело, а `timeout`, но попытка терялась). Дедлайн цикла
  `120 000` мс сохранён, попытка по-прежнему ограничена остатком (`minOf(timeoutMs, remaining)`,
  `SubUpdateViaNodes.kt:50`), так что суммарная граница не изменилась: в 120 с помещается ≤ 12 попыток
  вместо ≤ 20 (24×6 с = 144 с и раньше превышало дедлайн — ограничителем был именно он). Ожидание в
  `SubUpdateCycleTest:157` обновлено на `10_000L`.
- **D2 (решение): телеметрия успеха — отдельной строкой `📥 …` перед существующей `✅ … статус N, узлов M`**
  (в задании — одна строка): формат `✅` сохранён, на него опираются отчёты 54/55 и грепы приёмки.
  Для chunked-ответа подпись `X байт (chunked, status 200)`, при обрыве — `X байт (chunked оборван)`
  (в задании был вариант «до EOF» — для chunked он неверен); для ответа без длины/chunked — `X байт (до EOF)`.
- **D3 (решение): `ERR_GZIP` отдельным кодом** (в задании `ERR_TRUNCATED` — «напр.»): причина в ЧС
  различает `truncated` и `gzip`, диагностика на устройстве точнее.
- **D4 (граница объёма): мягкий `SmartSubFetcher.decompressBytes` не ужесточался** (direct/legacy-путь:
  при битом gzip он молча возвращает сырые байты → 0 узлов → отказ уровня, не частичные данные).
  Менять поведение direct-пути вне мини-фикса; кандидат в отдельную задачу — WARN о битом gzip в direct.
- **D5:** `SubHttpResponse` расширен полями с дефолтами — все существующие вызовы (тесты,
  `SmartEphemeralPoolRunner`) компилируются без изменений; `isSuccess` теперь `2xx && error == null`.
- **Осталось:** (1) локализовать виновника обрыва (г) на устройстве — отчёт 57 по чек-листу §6 (включая
  контрольный `curl --socks5-hostname` через фикстуру 1080 до запуска приложения); (2) `200` через ноду при
  VPN off / эфемерном пуле (осталось с отчёта 55 §5); (3) UI-тосты/уведомления, `GistSync` (как в 55 §5);
  (4) `200` через ноду, когда сервер реально отвечает `Content-Encoding: gzip` (в JVM-тестах покрыто, на
  устройстве — нет); (5) по желанию — ужесточение gzip в direct-пути (D4).

## §6 Чек-лист этапа 3 — мини-приёмка схемы C (отчёт 57)

Повтор схемы C из отчёта 55 §1 с учётом мини-фикса. Секреты — только как `<local-sub-url>`/LAN-IP ноутбука.

1. **Стенд ноутбука** (та же Wi-Fi, LAN-IP ноутбука `192.168.1.12`; **`127.*` отбрасывает
   `SmartPoolNodeFilter.isReservedOrLocalAddress` — фикстуры только на LAN-IP ноутбука**):
   - HTTP-сервер на `0.0.0.0:8099`, payload = `docs/sub-nodes.txt` (234 строки) + 2 фикстуры =
     **236 строк / 106 854 Б** (сверить `wc -c`; число байт зафиксировать в отчёте 57);
   - фикстуры `socks://:@192.168.1.12:1080#<remarks>` (живая) и `socks://:@192.168.1.12:1081#<remarks>`
     (отказывает **только** на `CONNECT 127.0.0.1:8099`); `remarks` — дословно от нод, проходящих regex
     Gist-правила (иначе фильтр SmartPool их не пропустит);
   - временное правило брандмауэра Windows на TCP 8099/1080/1081 (в конце удалить).
2. **Контроль до устройства (новое, 5 мин):** с ноутбука через фикстуру 1080 скачать весь payload и
   посчитать байты (`curl --socks5-hostname 192.168.1.12:1080 http://127.0.0.1:8099/sub.txt | wc -c`).
   Ожидание — 106 854. Если меньше — виновник обрезки найден вне приложения (relay/сервер, гипотеза (г)),
   зафиксировать число и закрыть D55-1 как внешний; если 106 854 — обрыв происходит в цепочке
   «нода(Xray socks-исходящая) → relay» или на стороне Android-сокета, и это покажет шаг 5.
3. `adb reverse tcp:8099` — **только** на шаг импорта подписки, затем снять.
4. Импорт подписки `<local-sub-url>` (подписка должна получить 236 профилей: 234 + 2 фикстуры).
5. Ручное «Обновить подписку» → direct отказ → VPS-ноды в ЧС → LaptopNode `200`. Ожидается **одно из двух**:
   - `📥 [SubUpdate] Нода '<remarks>' (порт 30xxx): тело 106854 из 106854 байт (status 200)` +
     `✅ [SubUpdate] Получено через ноду '<remarks>' (порт 30xxx): статус 200, узлов 236` +
     `📋 [Подписка] Распарсено 236 узлов` — **полное тело** (D55-1 закрыт по симптому);
   - либо `✂️ [SubUpdate] Обрезано тело через ноду '<remarks>' (порт 30xxx): X из 106854 байт → в ЧС` +
     `🚫 [SubUpdate] Нода '<remarks>' (порт 30xxx) в ЧС цикла: truncated` → перебор к следующей ноде,
     **подписка не укорачивается** (в ней остаётся 234 профиля, хэш подписки не меняется, `Распарсено 42`
     отсутствует). Число X сверить с контрольным `curl` из шага 2 — это и есть локализация корня.
   В обоих случаях проверить: `⚡ [Сверка хэша]` (не должно быть перехода 234 → 42), число узлов группы
   `import sub` до/после, `FATAL EXCEPTION` 0, `invalid filter regex` 0, `EMPTY pool` 0.
6. **Восстановление:** вернуть подписку `docs/sub-nodes.txt` при `adb reverse tcp:8099` → ручное обновление
   → `📋 Распарсено 234 узлов`; перезапуск службы → пул `158` нод, VPN на `Overseas Auto`.
7. **Фиксация:** `subUpdate` в `/status` (все 6 ключей: `cycle`, `attempts`, `blacklist`, `lastVia`,
   `lastResultAt`, `active` — сверить с отчётом 55), `/sweep` (ключи `probe` T5 на месте), отказы `109`:
   `⚡ [EphemeralPool]` **0**, `socks_auth` **0**, `balancer.penalize` от обновления не вызывался
   (`failCount=0`), диспетчер 10808 жив (`204`).
8. **Уборка:** остановить серверы ноутбука, удалить правило брандмауэра, `adb reverse --remove-all`,
   удалить временные файлы (`c57_*`, статусы, скриншоты), оставить `tmp-agents/trace-57.md`.
9. **Отчёт 57:** вердикт по D55-1 (закрыт / остаётся с локализованной причиной), числа `📥`/`✂️`,
   состояние подписки и устройства, что не проверено. При локализованном внешнем виновнике — отдельный
   дефект/рекомендация по стенду, а не по коду приложения.

## §7 Состояние для следующего агента

- **HEAD:** `45ebb145` (ветка `clean-core`), коммитов и пушей **нет**; незакоммиченные изменения — 7 файлов:
  `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/{SubNodeHttpFetcher,SmartSubFetcher,SubUpdateViaNodes,SubUpdateCycle}.kt`,
  `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/{SubNodeHttpFetcherTest,SubUpdateCascadeTest,SubUpdateCycleTest}.kt`,
  плюс этот отчёт, `docs/state/t6.md`, `tmp-agents/trace-56.md`.
- **Числа после правок:** UNIT XML — **109 наборов / 619 тестов / 0 failures / 0 errors / 1 skipped**;
  линт — **0 errors / 289 warnings**; `assembleFdroidDebug` — **BUILD SUCCESSFUL**.
- **Ключевое для приёмки:** `SmartPool`-логи теперь содержат `📥 … тело X из Y байт (status 200)` для
  выборки через ноду и `✂️ … Обрезано тело через ноду '…' (порт …): X из Y байт → в ЧС` при обрезке;
  причина в ЧС — `truncated` / `gzip` (а не `empty`/`nodes=0`).
- **Следующий номер отчёта — 57** (этап 3: мини-приёмка схемы C по §6). T6 **ещё не закрывается** этим
  отчётом: нужен прогон на устройстве.
- Ограничения прежние: `master` не мержить, ядро/AAR и `libs.versions.toml` не трогать, adb — только на
  этапе 3; `docs/reports/{47,49}-*`, `docs/state/t5.md`, `tmp-agents/trace-{47,49}.md` не трогать.
