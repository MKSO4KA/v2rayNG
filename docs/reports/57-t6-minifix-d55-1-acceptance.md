# 57 — этап 3 T6: мини-приёмка схемы C после мини-фикса D55-1

**Дата:** 2026-12-28. **Репозиторий:** `E:\v2rayNG`, ветка `clean-core` @ `ba42cd4b`, дерево на входе чистое; **код не правился, коммитов и пушей не было**.
**Устройство:** `ca8fcf7` (RMX2063, Android 11) — **все прогоны внутри приложения** `com.v2ray.ang.fdroid` (debug 2.3.10).
**Тестовая база:** одна подписка `import sub` (URL `http://127.0.0.1:8099/sub.txt` → `<local-sub-url>`, LAN-IP ноута `192.168.1.12`), профиль пула `Overseas Auto`.

**Вердикт: `PASS`** — D55-1 на устройстве **не повторяется**: тело подписки через ноду пришло **целиком** (`📥 … тело 107119 из 107119 байт (status 200)`), разобрано **236 узлов**, хэш состава не изменился, подписка не усечена; телеметрия `📥` видна; `subUpdate`, регрессии, статика и инварианты целы; устройство восстановлено (234 узла, пул 158). Ветка «корректная обрезка» (`✂️`) на устройстве **не воспроизведена** (обрыва не было) — она подтверждена только JVM-тестами прошлого этапа; это единственный пункт `НЕ ПРОВЕРЕНО` по механизму и на вердикт не влияет (симптом D55-1 закрыт по факту полного тела).

## §1 Подготовка

- **Сборка/установка.** `$env:ANDROID_HOME='E:\Android\Sdk'`; из `E:\v2rayNG\V2rayNG`:
  `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 3s`, **41 задач: 41 up-to-date**
  (код с отчёта 56 не менялся, APK от 18:54:46 уже соответствует `ba42cd4b`).
  APK: `v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, mtime **2026-12-28 18:54:46**, 39 372 532 Б, sha256 `19CE812144AFF688…`.
  `adb -s ca8fcf7 install -r` → `Success`; на устройстве: **`lastUpdateTime=2026-12-28 19:14:39`** (было `17:13:30`), `versionName=2.3.10`.
  После переустановки служба/VPN были выключены (`Нет соединения` / «Запустить службу») → подняты тапом по кнопке службы:
  `starting session for 'Overseas Auto', pool size: 158, portLimit: 256`, `dispatcher listening 127.0.0.1:10808`,
  `SmartPoolStatusServer listening 127.0.0.1:29998`, `built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807`.
- **Серверы ноута** (Python 3.14, временный `tmp-agents/c57_servers.py`, удалён):
  HTTP `0.0.0.0:8099` (`/sub.txt` → `200` + `Content-Length`, журнал `http peer=… path=… -> code (bytes)`);
  SOCKS5 `0.0.0.0:1080` без авторизации, форвардит всё — «LaptopNode»;
  SOCKS5 `0.0.0.0:1081` без авторизации, **отказывает только** на `CONNECT 127.0.0.1:8099` — «LaptopDead».
  Временное входящее правило брандмауэра Windows `c57-sub-socks` (Inbound Allow TCP 8099/1080/1081, Profile Any) — добавлено, после прогона удалено (см. §6).
- **Payload.** `docs/sub-nodes.txt` — **236 строк** (2 шапки `#profile-title:`/`#announce:` + **234 ноды**; 106 894 Б) + 2 фикстуры
  `socks://:@192.168.1.12:1080#<remarks>` и `socks://:@192.168.1.12:1081#<remarks>` (fragment percent-encoded; `:@` = без логина/пароля) →
  **238 строк / 107 119 Б**, sha256 `36b0e7440280…`. `remarks` взяты дословно у нод, проходящих Gist-regex (лидер и стендби на момент старта):
  `🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2` (живая фикстура) и `🇳🇱 ♾️ Netherlands | TCP-3` (мёртвая).
  Отличие от отчёта 55 (там 236 строк / 106 854 Б) — подписка с тех пор обновлялась; число байт зафиксировано здесь.
  `127.*` в фикстурах не использовался (отбрасывается `SmartPoolNodeFilter.isReservedOrLocalAddress`), только LAN-IP ноута.
- **Контроль до устройства (шаг 2 §6 отчёта 56), с ноута:**
  `curl http://127.0.0.1:8099/sub.txt` → `200`, `size=107119`;
  `curl --socks5-hostname 192.168.1.12:1080 http://127.0.0.1:8099/sub.txt` → `200`, **`size=107119`, sha256 совпал с payload**;
  `curl --socks5-hostname 192.168.1.12:1081 …` → `code=000`, `size=0` (ожидаемый отказ фикстуры).
  **Вывод:** relay/SOCKS-сервер ноута тело **не режет** — гипотеза (г) «виноват relay ноута» на этом стенде не подтверждается.
- **Заведение фикстур в пул.** `adb reverse tcp:8099 tcp:8099` → ручное «Обновить подписку» (вкладка `import sub`, ⋮ → «Обновить подписку»):
  `🔄 Цикл #1 … tier=direct` → `✅ Получено напрямую (direct)` → **`📋 Распарсено 236 узлов`** → `⚡ [Сверка хэша] … Старый хэш: 8a44be0498, Новый: fefc2b0c97`.
  `adb reverse --remove-all` → «Перезапуск службы»: `[Filter] invalid=0 dedup=168->160`, `built multi-inbound config: nodes=160, inbounds=161, outbounds=163, rules=163, directSocks=socks-10807`, `starting session … pool size: 160`.
  В `/status`: фикстуры `{port:30159, protocol:socks, server:192.168.1.12, remarks:'🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2', latencyMs:1496, isAvailable:true}` и
  `{port:30160, protocol:socks, server:192.168.1.12, remarks:'🇳🇱 ♾️ Netherlands | TCP-3', latencyMs:3525, isAvailable:true}`;
  у обеих `lastProbeOk:false, lastFailStage:budget, lastFailMs≈2507, lastProbeError:SocketTimeoutException` — бюджет пробы 2,5 с тесен для
  SOCKS-хендшейка до `www.gstatic.com:443`, но связь с ноутом есть (лог ноута: `socks1080/1081 peer=192.168.1.10 CONNECT www.gstatic.com:443 -> ok`).
  На цикл обновления это не влияет (см. §2/§3).

## §2 Вердикты

| Пункт | Вердикт | Доказательство (устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`, 19:27) |
|---|---|---|
| **D55-1: `200` через ноду, полное тело** | **✅ ПОДТВЕРЖДЕНО** | `📥 [SubUpdate] Нода '🇳🇱 🎮 ♾️ Netherlands \| Hysteria2-2' (порт 30159): тело **107119 из 107119 байт** (status 200)` (19:27:33.099) — весь payload, 100 % |
| **Телеметрия `📥`** | **✅ ПОДТВЕРЖДЕНО** | та же строка перед `✅ …`; формат совпадает с отчётом 56 (`X из Y байт (status 200)`) |
| **Подписка не усечена** | **✅ ПОДТВЕРЖДЕНО** | `✅ [SubUpdate] Получено через ноду … (порт 30159): статус 200, узлов 225` → `📋 [Подписка] Распарсено **236** узлов для группы 'import sub'` → `🔍 [Сверка хэша] Хэши всех **236** нод подписки 'import sub' идентичны (fefc2b0c97...). Структурных изменений нет.` (19:27:33.264/449) |
| **Часть VPS-нод ушла в ЧС цикла** | **✅ ПОДТВЕРЖДЕНО** | 4 × `🚫 [SubUpdate] Нода '…' (порт 30054/30085/30092/30010) в ЧС цикла: timeout` (19:27:27–19:27:32) |
| **Сброс непустой ЧС после успеха** | **✅ ПОДТВЕРЖДЕНО** | `♻️ [SubUpdate] ЧС цикла #2 сброшена после успеха (было **4** нод)` (19:27:33.144) |
| **Прямой ответ отклонён → перебор через пул** | **✅ ПОДТВЕРЖДЕНО** | `↩️ [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула` (19:27:26.256) |
| **Успех через ноду записан в цикл** | **✅ ПОДТВЕРЖДЕНО** | `✅ [SubUpdate] Подписка 'import sub' получена через pool с попытки 6; ЧС цикла #2 (4 нод) сброшена`; `/status.subUpdate` → `lastVia='pool'`, `via=30159` |
| `subUpdate` в `/status` (6 ключей) до/после цикла #2 | **✅ ПОДТВЕРЖДЕНО** | до: `{cycle:1, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798475010750}` → после: `{cycle:2, active:false, attempts:6, blacklist:4, lastVia:'pool', lastResultAt:1798475253450}` |
| Пул/лидер/стендби не пострадали | **✅ ПОДТВЕРЖДЕНО** | `/status`: `pool={total:160, available:160, inCooldown:0, activeConnections:3}`; лидер `30010` (`failCount:0`), 7 стендби `failCount:0`; лидер менялся: `30054` → `30010` → (после восстановления) `30041`; `balancer.penalize` в logcat — 0 |
| Регрессии `10808`/`10807`/`10809` | **✅ ПОДТВЕРЖДЕНО** | `--socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204` → **204**; `10807 socks` → **204**; `10807 http` → **204**; `10809` → `000` |
| `GET /sweep` | **✅ ПОДТВЕРЖДЕНО** | `200`, 3 023 Б: `{elapsedMs:20122, total:160, alive:5, dead:155, unprobed:0, aliveRatio:0.03, byProtocol, byNetwork, deadByProtocol, failStages, byProtocolFail, byTrait}` — `probe`-ключи T5 на месте |
| Отказы/инварианты логов | **✅ ПОДТВЕРЖДЕНО** | за прогон: `FATAL EXCEPTION` **0**, `EMPTY pool` **0**, `invalid filter regex` **0**, `⚡ [EphemeralPool]` **0**, `socks_auth` **0**, `balancer.penalize` **0** |
| **Восстановление подписки** | **✅ ПОДТВЕРЖДЕНО** | payload без фикстур (236 строк / 106 894 Б) + `adb reverse tcp:8099` → ручное обновление (цикл #3): `✅ [SubUpdate] Получено напрямую (direct)` → `📋 Распарсено **234** узлов` → `⚡ [Сверка хэша] … Старый хэш: fefc2b0c97, Новый: 8a44be0498`; «Перезапуск службы» → `nodes=158, inbounds=159, outbounds=161, rules=161`, `pool size: 158` |
| Статика UNIT | **✅ ПОДТВЕРЖДЕНО** | каталог `test-results/testFdroidDebugUnitTest` удалён перед прогоном; `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` → `BUILD SUCCESSFUL` (2 м 42 с); XML: **109 наборов / 619 тестов / 0 failures / 0 errors / 1 skipped** (`SubNodeHttpFetcherTest` 12, `SubUpdateCascadeTest` 16, `SubUpdateCycleTest` 8) |
| Линт | **✅ ПОДТВЕРЖДЕНО** | `:app:lintFdroidDebug` → `BUILD SUCCESSFUL` (10 с, analyze-задачи up-to-date — код с 18:47 не менялся); `lint-results-fdroidDebug.txt` → **0 errors, 289 warnings** |
| clean-core по 7 файлам отчёта 56 | **✅ ПОДТВЕРЖДЕНО** | `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` = **0**, `\.protect\(` = **0**, `println\(` = **0** (все 7 файлов) |
| **Ветка «обрезка корректно отклонена» (`✂️` → ЧС → перебор)** | **⚠️ НЕ ПРОВЕРЕНО на устройстве** | обрыва в этом прогоне не было (фикстура 1080 отдала все 107 119 Б); поведение `✂️ … → в ЧС`, `🚫 … truncated`, перебор к следующей ноде покрыто JVM-тестами (`testTruncatedContentLengthBodyIsErrorNotSuccess`, `testTruncatedChunkedBodyIsError`, `testTruncatedGzipBodyIsError`, `testTruncatedBodyGoesToBlacklistAndNextNodeSucceeds`), на устройстве не воспроизводилось |

**Про `узлов 225` в строке `✅` против `📋 Распарсено 236`:** это не потеря данных и не дефект — `✅`-строка печатает
`SmartSubFetcher.parseNodesFromPayload(body).size` (`SubUpdateViaNodes.kt:51`), а он возвращает **уже** `filterAndDeduplicate(...)`
(`SmartSubFetcher.kt:174`): 236 − 11 физических дублей = **225**. `📋 [Подписка] Распарсено 236 узлов` — счётчик до дедупа (путь импорта подписки),
и в подписку легли именно 236 профилей (подтверждено `🔍 [Сверка хэша] … 236 нод … идентичны`). В отчёте 55 совпадение 42/42 объяснялось тем,
что усечённые 42 узла дублей не содержали.

## §3 Факты (выдержки)

**logcat `SmartPool` — главный прогон (цикл #2, `200` через ноду-фикстуру 30159):**

```
19:27:26.245 I  📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)
19:27:26.256 W  ↩️ [SubUpdate] Прямой ответ отклонён: code=ConnectException nodes=0 → пробую через ноды пула
19:27:27.489 W  🚫 [SubUpdate] Нода '🇫🇮 ♾️ Finland | WebSocket-3' (порт 30054) в ЧС цикла: timeout
19:27:30.179 W  🚫 [SubUpdate] Нода '🇺🇸 ♾️ USA | Shadowsocks-3' (порт 30085) в ЧС цикла: timeout
19:27:32.102 W  🚫 [SubUpdate] Нода '🇮🇹 ♾️ Italy | Shadowsocks-1' (порт 30092) в ЧС цикла: timeout
19:27:32.921 W  🚫 [SubUpdate] Нода '🇩🇪 ♾️ Germany | TCP-3' (порт 30010) в ЧС цикла: timeout
19:27:33.099 I  📥 [SubUpdate] Нода '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2' (порт 30159): тело 107119 из 107119 байт (status 200)
19:27:33.099 I  ✅ [SubUpdate] Получено через ноду '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-2' (порт 30159): статус 200, узлов 225
19:27:33.144 I  ♻️ [SubUpdate] ЧС цикла #2 сброшена после успеха (было 4 нод)
19:27:33.264 I  📋 [Подписка] Распарсено 236 узлов для группы 'import sub'
19:27:33.449 I  🔍 [Сверка хэша] Хэши всех 236 нод подписки 'import sub' идентичны (fefc2b0c97...). Структурных изменений нет.
19:27:33.449 I  ✅ [SubUpdate] Подписка 'import sub' получена через pool с попытки 6; ЧС цикла #2 (4 нод) сброшена
```

**Лог ноута (подтверждение, что цикл шёл именно через фикстуру 1080 и тело ушло целиком):**

```
19:27:34 socks1080 peer=192.168.1.10 CONNECT 127.0.0.1:8099 -> ok
19:27:34 http peer=127.0.0.1 path=/sub.txt -> 200 (107119 bytes)
19:27:34 socks1080 peer=192.168.1.10 CONNECT 127.0.0.1:8099 -> closed (to=312 back=107222)
```

**Лог ноута — этапы стенда:**

```
19:23:32 http peer=127.0.0.1 path=/sub.txt -> 200 (107119 bytes)              # импорт подписки через adb reverse
19:25:19 socks1080/1081 peer=192.168.1.10 CONNECT www.gstatic.com:443 -> ok    # пробы фикстур из приложения
19:33:31 http peer=127.0.0.1 path=/sub.txt -> 200 (106894 bytes)              # восстановление (payload без фикстур)
```

**Импорт (цикл #1) и восстановление (цикл #3):**

```
19:23:29.949 I  🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)
19:23:30.270 I  ✅ [SubUpdate] Получено напрямую (direct), цикл #1
19:23:30.498 I  📋 [Подписка] Распарсено 236 узлов для группы 'import sub'
19:23:30.747 I  ⚡ [Сверка хэша] … Старый хэш: 8a44be0498, Новый: fefc2b0c97...
……
19:33:29.754 I  ✅ [SubUpdate] Получено напрямую (direct), цикл #3
19:33:29.942 I  📋 [Подписка] Распарсено 234 узлов для группы 'import sub'
19:33:30.163 I  ⚡ [Сверка хэша] … Старый хэш: fefc2b0c97, Новый: 8a44be0498...
```

**`/status` (фрагменты):**

- после заведения фикстур (до главного прогона): `leader = 🇫🇮 ♾️ Finland | WebSocket-3 (30054, latencyMs 1237, failCount 0)`,
  `pool={total:160, available:159, inCooldown:1, activeConnections:19}`,
  `subUpdate={cycle:1, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798475010750}`;
  фикстуры: `30159` `latencyMs:1496` и `30160` `latencyMs:3525` (`protocol:socks, server:192.168.1.12, isAvailable:true`,
  обе `lastProbeOk:false, lastFailStage:budget, lastProbeError:SocketTimeoutException`).
- после главного прогона: `leader = 🇩🇪 ♾️ Germany | TCP-3 (30010, latencyMs 375, failCount 0)`, 7 стендби (все `failCount 0`),
  `pool={total:160, available:160, inCooldown:0, activeConnections:3}`,
  `subUpdate={cycle:2, active:false, attempts:6, blacklist:4, lastVia:'pool', lastResultAt:1798475253450}`;
  фикстуры `30159/30160`: `latencyMs:-1, failCount:0, isAvailable:true`.
- после восстановления: `leader = 🇳🇱 ♾️ Netherlands | TCP-3 (30041, latencyMs 1098, failCount 0)`, 3 стендби,
  `pool={total:158, available:158, inCooldown:0}`, `subUpdate={cycle:3, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798475610164}`.

**Числа цикла:** попыток 6 = 1 direct (отказ `ConnectException`) + 4 VPS-ноды (`timeout`, ~0,7–1,4 с каждая — отказ быстрый, дедлайн
попытки 10 000 мс не истекал) + 1 успех через фикстуру `30159` (весь цикл ≈ 7,2 с при дедлайне 120 с). Таймаут попытки 10 000 мс
подтверждён отсутствием срабатывания на теле 107 КБ.

## §4 Дефекты

**Дефектов не найдено.** D55-1 на устройстве **не воспроизводится** (полное тело 107 119 из 107 119 байт, 236 узлов, хэш не изменился).

Наблюдения (не дефекты, кода не требуют):

1. **`lastFailStage=budget` / `SocketTimeoutException` у проб фикстур** (`/status`, `30159/30160`, `lastFailMs≈2507`): бюджет пробы 2,5 с
   тесен для SOCKS-хендшейка до `www.gstatic.com:443` через ноут; соединение при этом проходит (`socks1080/1081 … -> ok` в логе ноута).
   На `isAvailable`/пул/цикл обновления не влияет (обе фикстуры `isAvailable:true`, цикл дошёл до `30159` и получил 200).
   Кандидат на заметку по стенду, не по приложению.
2. **`узлов 225` в строке `✅` против `236` в `📋`** — разные счётчики (после/до дедупа), см. пояснение в §2; данные не теряются.
3. **Фикстура `30160` («LaptopDead») в этом прогоне не пробовалась циклом**: успех наступил на `30159` раньше; отказ `1081` подтверждён
   отдельно с ноута (`curl --socks5-hostname …:1081 → 000`) и на устройстве в прошлом отчёте 55.

## §5 Что НЕ ПРОВЕРЕНО

- **Ветка обрезки на устройстве** (`✂️ … → в ЧС` + `🚫 … truncated` → перебор, подписка цела): обрыв не воспроизведён — фикстура 1080
  отдала тело целиком (и с ноута контрольный `curl` тоже дал 107 119 Б). Механизм подтверждён только JVM-тестами отчёта 56.
  Чтобы прогнать ветку на устройстве, нужен стенд с обрывом тела (фикстура, закрывающая поток на N/2) — в этот прогон не входило.
- `200` через ноду при **VPN off / эфемерном пуле** (уровень 3 схемы C) — как и в отчётах 54/55, **НЕ ПРОВЕРЕНО**.
- `200` через ноду, когда сервер реально отвечает `Content-Encoding: gzip` (в JVM-тестах покрыто, на устройстве — нет).
- UI-тосты/уведомления об обновлении подписки, конкурентные ручные обновления, `GistSync` — **НЕ ПРОВЕРЕНО**.
- Автоматическое (не ручное) обновление подписки по расписанию через ноду — **НЕ ПРОВЕРЕНО** (проверялся ручной триггер).

## §6 Состояние устройства и уборка

- **Приложение:** `com.v2ray.ang.fdroid` 2.3.10 (debug, APK `19CE8121…`, mtime 18:54:46) осталось установленным,
  **`lastUpdateTime=2026-12-28 19:14:39`**; служба и VPN включены (`tun0 10.10.14.1/30`, `CoreVpnService` в `dumpsys activity services`),
  профиль пула `Overseas Auto`, пул после восстановления — **158 нод** (`built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161`,
  `starting session … pool size: 158`), подписка `import sub` — **234 свежих профиля** (`Распарсено 234 узлов`, хэш `8a44be0498`, тот же, что до теста),
  `/status.subUpdate = {cycle:3, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798475610164}`.
  Release `com.v2ray.ang` не трогался.
- **Уборка (выполнена):** серверы ноута остановлены (HTTP 8099 + SOCKS 1080/1081 — порты не слушаются, процесс завершён);
  временное правило брандмауэра `c57-sub-socks` **удалено** (`Get-NetFirewallRule` → 0); `adb forward --remove-all`, `adb reverse --remove-all`
  (списки пусты); временные файлы удалены (`c57_servers.py`, `c57_prepare.py`, `c57_status.py`, `c57_ui.py`, `c57_payload.txt`,
  `c57_status0..3.json`, `c57_sweep.json`, `c57_dl_direct.txt`, `c57_dl_socks1080.txt`, `c57_logcat.txt`, `c57_screen1.png`,
  `c57_ui1.xml`, `c57_ui2.xml`); оставлен `tmp-agents/trace-57.md`. Временные файлы на устройстве (`/sdcard/c57*.png|xml`) удалялись сразу после использования.
- Секреты в отчёт не попадали: URL подписки — `<local-sub-url>`/`http://127.0.0.1:8099/sub.txt`, фикстуры — LAN-IP ноута `192.168.1.12`
  и `127.0.0.1`; адреса VPS-нод, UUID и токены не цитировались (в таблицах — только `remarks`, порты `30001+` и счётчики).

## §7 Состояние для следующего агента

- **T6 можно закрывать.** D55-1 закрыт по симптому на устройстве: `200` через ноду даёт **полное** тело
  (`📥 … тело 107119 из 107119 байт (status 200)`), подписка получает **236 узлов** и не усекается (хэш состава не изменился),
  телеметрия `📥` видна в logcat; `subUpdate` (`lastVia='pool'`), сброс непустой ЧС (`было 4 нод`), регрессии (`10808/10807 → 204`,
  `10809` нет, `/sweep` 200), отказы (0 `FATAL EXCEPTION`, 0 `EMPTY pool`, 0 `invalid filter regex`, 0 `⚡ [EphemeralPool]`, 0 `socks_auth`),
  статика (UNIT **109/619/0/0/1**, линт **0/289**, clean-core **0**) — целы.
- **Открытым остаётся только то, что не прогонялось** (§5): ветка `✂️`-обрезки на устройстве (нужен стенд с обрывом тела),
  `200` через ноду при VPN off/эфемерном пуле, `gzip` через ноду, UI-тосты, `GistSync`, автообновление по расписанию. Если владелец требует
  и эти пункты — это отдельная мини-приёмка, а не блокер закрытия T6.
- **Наблюдение по стенду (не дефект приложения):** бюджет пробы 2,5 с не покрывает SOCKS-хендшейк через ноут
  (`lastFailStage=budget`, `lastProbeError=SocketTimeoutException`, `latencyMs` фикстур `1496/3525`); для стендов схемы C удобно
  либо поднимать «ноду» ближе (реальный SOCKS-прокси), либо игнорировать `lastProbeOk` у фикстур.
- **HEAD:** `ba42cd4b` (ветка `clean-core`), код не менялся; изменения рабочего дерева — только `docs/reports/57-…md`, `docs/state/t6.md`
  и `tmp-agents/trace-57.md`. Коммитов и пушей не было; `master` не мержился; ядро/AAR и `libs.versions.toml` не трогались.
- **Устройство готово к следующему прогону:** VPN on, пул 158, подписка 234, фикстур в подписке нет, серверы/правило/forward/reverse убраны.
  Для следующего теста схемы C нужны заново: `docs/sub-nodes.txt` + 2 фикстуры (LAN-IP ноута), HTTP 8099 + SOCKS 1080/1081,
  правило брандмауэра, `adb reverse tcp:8099` только на импорт.
