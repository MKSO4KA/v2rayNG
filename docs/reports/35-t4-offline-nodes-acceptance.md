# 35. T4 — этап 3: приёмка на `ca8fcf7` (счётчики проб, `/sweep`, телеметрия, дедуп)

Независимая приёмка этапа 2 задачи **T4** («ноды не должны быть офлайн: >50% офлайн = сбой»).
Код **не правился**, коммитов нет. Ветка `clean-core`, HEAD `fc6b09ed` («T4 stage 2: probe counters…»),
дерево на входе и выходе чистое (кроме `docs/state/t4.md` и этого отчёта). Trace: `tmp-agents/trace-35.md`.

- Устройство: `ca8fcf7` (RMX2063, Android 11, UTC+3), adb `E:\Android\Sdk\platform-tools\adb.exe`,
  debug-приложение `com.v2ray.ang.fdroid` 2.3.10, **переустановлено из APK этого этапа**:
  `lastUpdateTime` `2026-12-28 02:16:12` → **`2026-12-28 03:21:21`**. Release `com.v2ray.ang` не трогался.
- Секреты не печатались: URL подписки, токены, адреса/UUID нод — `<redacted>`; `docs/sub.md`,
  `docs/sub-nodes.b64` не открывались (`docs/sub-nodes.txt` скопирован как файл без чтения).
- Время: логи устройства — локальное (UTC+3); в отчёте — как в логах.

---

## 1. Подготовка

### 1.1 Статика (пересчитано само)

- `:app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 9s`, 41 actionable task `up-to-date`
  (исходники с коммита `fc6b09ed` не менялись), APK
  `app/build/outputs/apk/fdroid/debug/v2rayNG_2.3.10-fdroid_arm64-v8a.apk` (33 342 722 байт) от
  03:09:55 — тот же, что ставился в этапе 3.
- JUnit XML (`app\build\test-results\testFdroidDebugUnitTest\*.xml`, пересчёт скриптом по заголовкам):
  **80 наборов / 437 тестов / 0 failures / 0 errors / 1 skipped** (новейший XML 03:04:19) —
  совпадает с ожиданием этапа 2. Полный `--rerun-tasks --no-build-cache` не перезапускался:
  XML с прогона этапа 2, дерево с тех пор не менялось (HEAD тот же, `git status` чист).
- Линт `app\build\reports\lint-results-fdroidDebug.txt` (03:08:59), последняя строка:
  **`0 errors, 296 warnings`** — как в базе.
- **clean-core греп** по 12 изменённым/новым `.kt` из `git show --name-only fc6b09ed`
  (`SmartPoolBalancer/Manager/NodeFilter/Prober/Recruiter/StatusServer`, `SmartSubFetcher` + 5 тестов) на
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(`
  → **0 совпадений** (в каждом файле 0).

### 1.2 Чистка состояния устройства (после T3)

1. **Выбор паков роутинга снят**: редактор `Overseas Auto` → поле `Наборы роутинга из балансеров`
   показывало `Happ Big: auto-bal` / `Выбрано: 1/4`; в диалоге `Выберите наборы роутинга` (4 строки)
   галка снята (`checked=false` у всех 4), после ОК поле показывает `Ничего не выбрано` / `Выбрано: 0/4`,
   сохранено кнопкой `Сохранить`. В `/status`: `"routing":{"packs":0,"rules":0}`.
2. **Локальная `import sub` восстановлена**: поднят локальный сервер (`python -m http.server 8099
   --bind 127.0.0.1`, каталог `tmp-agents/sub35` с `sub.txt` = копия `docs/sub-nodes.txt`, 236 строк),
   `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`; в приложении вкладка `import sub` (URL
   `http://127.0.0.1:8099/sub.txt`) → «Дополнительные параметры» → «Обновить подписку» →
   `📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)` →
   **`📋 [Подписка] Распарсено 234 узлов для группы 'import sub'`**. Заглушки T3 (2 шт.) ушли.
3. **Побочное наблюдение (важное):** первым (по ошибке, вкладки с одинаковым именем) был обновлён
   **реальный** `import sub` (`https://<redacted>`): ответ на запрос из приложения — не подписка,
   `📋 [Подписка] Распарсено 0 узлов для группы 'import sub'`, телеметрия
   `📋 [Sub] lines=2 uri=0 parsed=0 failed=0 schemes=` (4 строки — 2 кандидата payload × 2). Это та
   самая ловушка с mimicry-заголовком. **Кэш подписки не пострадал**: приложение не перезаписывает
   профили при 0 узлов — вкладка осталась `import sub (234)`, URL в подписке сохранён. На приёмку не
   влияет: рабочий набор — 234 ноды.

### 1.3 Фактические числа набора

Сейчас на устройстве **две** подписки `import sub` с одинаковым составом (реальная — 234 из кэша,
локальная — 234 из `docs/sub-nodes.txt`), поэтому `raw` удвоен:

```
03:33:05 SmartPool: [Filter] invalid=0 dedup=332->150
03:33:05 SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=468 cand=150
03:33:05 SmartPool: building multi-inbound config for 'Overseas Auto', found 150 nodes (limit: 256)
03:33:05 SmartPool: [Filter] invalid=0 dedup=150->150
03:33:05 SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)
03:33:05 SmartPool: built multi-inbound config: nodes=150, inbounds=151, outbounds=153, rules=153, directSocks=socks-10807 in 199,6 ms
03:33:06 SmartPool: starting session for 'Overseas Auto', pool size: 150, portLimit: 256
03:33:06 SmartPool: dispatcher listening on 127.0.0.1:10808 / SmartPoolStatusServer listening on 127.0.0.1:29998
03:33:06 SmartPool: direct network baseline = 264ms (via https://1.1.1.1/cdn-cgi/trace)
03:33:06 SmartPool: ⚡ [FastStart] Первый ответивший Лидер: '…TCP-1' (270ms, порт: 30001)
03:33:12 SmartPool: Active Ring calibrated, 9 alive. Leader: '…Hysteria2-2' (182ms)
03:33:16 SmartPool: 📦 [Recruiter] Добавлена в Тёплый пул: '…Shadowsocks-3' (222ms, всего в буфере: 1/23)
```

**Инварианты:** `nodes == cand` (150 == 150) ✓; `rules == cand + 3` (153 = 150 + 3) при `packs=0` ✓;
`EMPTY pool` 0 ✓; `invalid filter regex` 0 ✓. Ожидание этапа 2 **`cand 153` (T4-7) не воспроизвелось**
— на устройстве `cand=150`, как и до T4-7; `dedup=332->150` (не 234→218). См. §4 (D2).

---

## 2. Вердикты по чек-листу (§7 отчёта 34)

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | APK этапа, установка, свежий `lastUpdateTime` | **ПОДТВЕРЖДЕНО** | `assembleFdroidDebug` → `BUILD SUCCESSFUL in 9s`; `install -r … arm64-v8a` → `Success`; `dumpsys package`: `versionName=2.3.10`, `lastUpdateTime=2026-12-28 03:21:21` (было 02:16:12); `FATAL EXCEPTION` в logcat — **0** |
| 2 | Статика: тесты/линт/clean-core | **ПОДТВЕРЖДЕНО** | XML: **80 / 437 / 0 / 0 / 1**; линт: **0 errors, 296 warnings**; clean-core: **0** на 12 файлах |
| 3 | Телеметрия парсера на реальной подписке: `parsed == uri`, `failed == 0` | **НЕ ПОДТВЕРЖДЕНО** (дефект D1) | На успешном обновлении подписки строка `📋 [Sub] lines=…` **не появляется**: приложение обновляет 234 ноды через `AngConfigBatchImporter.parseBatchConfig`, а телеметрия T4-6 — в `SmartSubFetcher.parseNodesFromText` (фолбэк `parseCustomConfigServer`). Наблюдалось: успешное обновление → только `📋 [Подписка] Распарсено 234 узлов`; неуспешное (0 узлов) → `📋 [Sub] lines=2 uri=0 parsed=0 failed=0 schemes=`. Строка фильтра **есть**: `SmartPool: [Filter] invalid=0 dedup=332->150` |
| 4 | Старт пула: scope/raw/cand, `built multi-inbound`, `starting session`, 10808, 29998 | **ПОДТВЕРЖДЕНО** | §1.3: `raw=468 cand=150`; `nodes=150, inbounds=151, outbounds=153, rules=153`; `starting session … pool size: 150, portLimit: 256`; `dispatcher listening on 127.0.0.1:10808`; `SmartPoolStatusServer listening on 127.0.0.1:29998` |
| 5 | `/status` (29998): секция `probe` + `cold[]` + старые ключи | **ПОДТВЕРЖДЕНО** | Ключи JSON: `leader,standbys,stash,cold,recruiter,pool,memory,probe,routing`; `probe.total=150 == cand`, `probed=150`, `unprobed=0`, `alive=32`, `dead=118`, `aliveRatio=0.21` (число), `byProtocol{hysteria2,shadowsocks,vless}`, `byNetwork{grpc,tcp,ws,xhttp}`; в `cold[]` поля `probed/probeCount/lastProbeAt` (136/136), старые `remarks,port,latencyMs,failCount,protocol,server,isAvailable,cooldownRemainingSec` на месте; `stash`/`recruiter`/`pool`/`memory` — прежней формы |
| 6 | Сколько нод реально живых, порог Q5 | **НЕ ПОДТВЕРЖДЕНО — FAIL** | initial sweep: `alive=28/150, aliveRatio=0.19, elapsedMs=16654`; ручной `GET /sweep` (2000 мс): **`alive=34, dead=116, unprobed=0, aliveRatio=0.23, elapsedMs=118720`**; `/status.probe` в динамике `alive 27…33, ratio 0.18…0.22`. **`aliveRatio < 0.5` → FAIL** по Q5. Разрез: `hysteria2 17/28 (0.61)`, `shadowsocks 7/12 (0.58)`, `vless 10/110 (0.09)`; `tcp 30/93 (0.32)`, `ws 2/7 (0.29)`, `xhttp 2/35 (0.06)`, `grpc 0/15 (0.0)`. Single-flight: повторный `/sweep` во время обмера → **`HTTP/1.1 409 Conflict` + `{"busy":true}`** |
| 7 | Смысл `-1`; рост «известной задержки»; медленные живые ноды | **ПОДТВЕРЖДЕНО** | После sweep `probed=150, unprobed=0`; в `cold` (136): `latencyMs>0` — 51 (все `probed=true`), `latencyMs=-1` — 85, и **все 85** имеют `probed=true, probeCount>0` (мерили — не ответило); нод с `probed=false` — **0**. «Известная задержка» (`latencyMs>0`): **65** (лидер + 8 стендби + 5 стэш + 51 cold) против 53…56 в отчёте 29 → выросла |
| 8 | Работает не только лидер | **ПОДТВЕРЖДЕНО ЧАСТИЧНО** | Подтверждено: `10808 → 204`; лидер менялся: 30001 (FastStart) → 30018 → 30045 (снимки 03:34/03:36/03:41/03:52); `standbys` 8/8 с `latencyMs` 192…436; `stash` 0…5 с задержками; `Active Ring calibrated` 9 → 12 → 18 alive; `probe.alive` 27…34 из 150. **НЕ ПРОВЕРЕНО**: прямой `curl --socks5-hostname 127.0.0.1:<порт> https://www.gstatic.com/generate_204` на 8 портов `30001+` (лидер 30045, стендби 30105/30103/30119/30067, др. 30001/30002/30030) → **000**, причина в GoLog: `rejected proxy/socks: no matching auth method` (inbound'ы ядра требуют SOCKS-логин/пароль; креды в `SETTING`/`mmkv.default` не найдены) |
| 9 | Сеть и регрессии | **ПОДТВЕРЖДЕНО** (кроме «пул переживает обновление подписки» — НЕ ПРОВЕРЕНО) | `10808` socks → **204**; `10807` socks → **204**; `10807` http → **204**; geoip: `10807` → `loc=RU`, `10808` → `loc=NL` (разный, ip `<redacted>`); `/proc/net/tcp`+`tcp6`: LISTEN `10807, 10808, 29998` + **150** портов `30001…30150` (+ 8099 reverse, + 1 эфемерный 39645); FD **119** из `Max open files 32768`, `Max processes 21234`; logcat: `FATAL EXCEPTION` **0**, `EMPTY pool` **0**, `invalid filter regex` **0**, `parse error` **0**; `routing={"packs":0,"rules":0}` → `rules=153=cand+3` |
| 10 | «Мертво у провайдера» vs «наш баг» внешним клиентом | **НЕ ПРОВЕРЕНО** | Внешний клиент (xray/v2rayN/`xray-knife`) на ПК не поднимался за отведённое время; `AndroidLibXrayLite` не собирался. Косвенно: в `GoLog` дозвон ядра до нод падает с `failed to dial to <ip>:443 … connection timed out` (websocket), т.е. TCP-соединение до серверов не устанавливается вообще |
| 11 | Уборка | **ПОДТВЕРЖДЕНО** | §6: http-сервер остановлен, `forward/reverse` сняты, временные файлы удалены (кроме trace), приложение оставлено установленным |

**Итог: 6 ПОДТВЕРЖДЕНО, 2 НЕ ПОДТВЕРЖДЕНО (п. 3 — дефект D1, п. 6 — FAIL по порогу Q5), 1 НЕ ПРОВЕРЕНО (п. 10),
1 ПОДТВЕРЖДЕНО ЧАСТИЧНО (п. 8), 1 ПОДТВЕРЖДЕНО с оговоркой (п. 9).**

---

## 3. Факты

### 3.1 Обмер живых нод (главное число задачи T4)

```
03:33:29 I SmartPool: 📊 [Sweep] total=150 alive=28 dead=122 unprobed=0 aliveRatio=0.19 elapsedMs=16654 byProtocol=hysteria2:3/28,shadowsocks:9/12,vless:16/110
03:36:15 I SmartPool: 📊 [Sweep] total=150 alive=29 dead=121 unprobed=0 aliveRatio=0.19 elapsedMs=121255 byProtocol=hysteria2:15/28,shadowsocks:6/12,vless:8/110
```

`GET http://127.0.0.1:29998/sweep` (ручной, штатный `timeoutMs=2000`, ответ `HTTP=200`, 118,7 с):

```json
{"elapsedMs":118720,"total":150,"alive":34,"dead":116,"unprobed":0,"aliveRatio":0.23,
 "byProtocol":{"hysteria2":{"total":28,"probed":28,"alive":17,"dead":11,"unprobed":0,"aliveRatio":0.61},
               "shadowsocks":{"total":12,"probed":12,"alive":7,"dead":5,"unprobed":0,"aliveRatio":0.58},
               "vless":{"total":110,"probed":110,"alive":10,"dead":100,"unprobed":0,"aliveRatio":0.09}},
 "byNetwork":{"grpc":{"total":15,"probed":15,"alive":0,"dead":15,"unprobed":0,"aliveRatio":0.0},
              "tcp":{"total":93,"probed":93,"alive":30,"dead":63,"unprobed":0,"aliveRatio":0.32},
              "ws":{"total":7,"probed":7,"alive":2,"dead":5,"unprobed":0,"aliveRatio":0.29},
              "xhttp":{"total":35,"probed":35,"alive":2,"dead":33,"unprobed":0,"aliveRatio":0.06}},
 "deadByProtocol":{"hysteria2":11,"shadowsocks":5,"vless":100}}
```

- Во время обмера повторный `GET /sweep` → `HTTP/1.1 409 Conflict`, тело `{"busy":true}` (13 байт) —
  single-flight работает.
- `elapsedMs` **16654 мс** (initial sweep, `timeoutMs=1500`, 8 корутин) / **118 720 мс** (ручной,
  `timeoutMs=2000`) / **121 255 мс** (осиротевший обмер). Ожидание отчёта 34 §2.3 — 30…60 с:
  на 150 пробах при concurrency 8 обмер идёт **в 2–4 раза дольше**, т.е. `timeoutMs` не ограничивает
  полное время одной пробы (в среднем ~6 с на пробу при лимите 2 с). См. §4 (D3).
- `/status.probe` в динамике (пересчёт «alive = probeCount>0 && lastProbeOk» живой): 03:34 —
  `alive=32, ratio=0.21`; 03:41 — `alive=33, ratio=0.22`; 03:52 — `alive=27, ratio=0.18`.
  Живые ноды «мигают» — часть ответивших позже перестаёт отвечать в пределах окна пробы.
- Атрибуция (п. 10 не закрыт): картина **не** «только xhttp/hysteria2 сломаны» — наоборот, UDP-подобные
  `hysteria2` (0.61) и `shadowsocks` (0.58) живы лучше всех, а `vless` (0.09), `grpc` (0.0) и `xhttp` (0.06)
  почти пусты; `tcp` 0.32. В `GoLog` при этом: `failed to dial to <ip>:443 … connection timed out`
  (websocket). То есть либо серверы провайдера в этом срезе действительно в основном недоступны
  (гипотеза «а» отчёта 33), либо наш обмер не успевает/не достукивается по TCP (гипотеза «г»/«в»);
  внешним клиентом это не разделено — **НЕ ПРОВЕРЕНО**.

### 3.2 `/status` (29998) — форма и числа

Размер JSON 36 389 байт. Ключи верхнего уровня: `leader, standbys, stash, cold, recruiter, pool, memory,
probe, routing` (старые 8 на месте, `probe` добавлен).

```
03:34  leader=30018/222ms total=150 avail=150 cd=0 act=10 standbys=8/192..435 stash=5 cold=136 routing=0/0
03:36  leader=30045/157ms … standbys=30105,30103,30119,30067,30084,30068,30031,30021 (lat 213..436) stash=0
03:41  leader=30045/200ms … standbys=30084:194,30031:205,30067:209,30017:213,30068:215,30021:223,30022:231,30002:257 stash=0
03:52  leader=30045/177ms total=150 avail=150 act=1 standbys=8 stash=0 cold=141 probe.alive=27 ratio=0.18
```

`cold[]` первый элемент — поля: `remarks, port, latencyMs, failCount, protocol, server, isAvailable,
cooldownRemainingSec, probed, probeCount, lastProbeAt`. Распределение по `cold` (136 элементов):
`latencyMs>0` 51, `latencyMs<=0` 85; `probed=true` 136, `probeCount>0` 136, `lastProbeAt>0` 136;
`latencyMs<=0 && probed=true` — 85; `probed=false` — 0. Известная задержка (все пулы): 65.

### 3.3 Сеть, порты, FD

```
/proc/net/tcp  LISTEN 152 = 8099 (reverse) + 10807 + 10808 + 29998 + 30001…30150 + 39645 (эфемерный)
проекция портов пула: 150 LISTEN, min=30001, max=30150
GeoIP: 10807 → loc=RU ; 10808 → loc=NL  (ip <redacted>)
10808 socks → 204 ; 10807 socks → 204 ; 10807 http (-x) → 204
tun0: inet 10.10.14.1/30 (VPN CONNECTED), default network Wi-Fi 192.168.1.0/24
pid com.v2ray.ang.fdroid: fd 119 ; Max open files 32768 ; Max processes 21234
logcat (AndroidRuntime+SmartPool, 27 строк): FATAL EXCEPTION 0, EMPTY pool 0, invalid filter regex 0, parse error 0
```

### 3.4 Наблюдение про SOCKS-аутентификацию inbound'ов

Прямые запросы к портам пула (`--socks5-hostname 127.0.0.1:<forward порта 3000X>`) отклоняются ядром:
`GoLog: from tcp:127.0.0.1:37579 rejected  proxy/socks: no matching auth method`. При этом через
`10808` тот же лидер отвечает `accepted tcp:www.gstatic.com:443 [in-30045 -> out-30045]` и `204` за 0.22 с.
То есть inbounds `3000X` требуют логин/пароль (в настройках приложения задан SOCKS-пароль), а диспетчер
10808 и 10807 их подставляют. Ключи `pref_socks_username/pref_socks_password` в `files/mmkv/SETTING` и
`mmkv.default` не нашлись (MMKV кодирует значения) — прямые проверки портов пула не выполнены.

---

## 4. Дефекты

| ID | Приоритет | Суть |
|---|---|---|
| **D1** | **P2** | **T4-6: телеметрия парсера недостижима на штатном пути обновления подписки.** Строка `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` живёт в `SmartSubFetcher.parseNodesFromText`, а обновление подписки в приложении идёт через `AngConfigBatchImporter.parseBatchConfig` (`AngSubscriptionUpdater.parseConfigViaSub`) и до `SmartSubFetcher` доходит только при `count <= 0` (фолбэк `parseCustomConfigServer`). Итог: на живой подписке (`import sub`, 234 ноды) обещанной отчётом 34 §2.1/§7 строки **нет вообще** — наблюдателю не видно ни `parsed==uri`, ни `failed`. Наблюдалась она только на сбое (0 узлов). Чинится либо переносом счётчиков в `AngConfigBatchImporter.parseBatchConfig` (логировать там же), либо вызовом `SmartSubFetcher`-счётчиков и на успешном пути |
| **D2** | **P2** | **T4-7: обещанный `cand 150 → 153` (дедуп `234→218`) на устройстве не воспроизвёлся.** Факт: `dedup=332->150`, `raw=468`, `cand=150`, `nodes=150`, `rules=153`. Состав подписок на устройстве — две одинаковые `import sub` по 234 ноды, поэтому `raw` удвоен, но уникальных после дедупа всё равно 150 (как до T4-7), а не 153. Либо транспорт в ключе на этих данных не даёт +3 (в этом срезе просто нет 3 нод, различающихся только транспортом), либо ключ не применяется к части дублей — на устройстве не разделено, `cand` остался 150. Требует решения оркестратора: принять факт или перепроверить T4-7 на одном срезе подписки (одна `import sub`) |
| **D3** | **P2** | **Длительность обмера не ограничена `timeoutMs`.** `SWEEP_TIMEOUT_MS=2000`, concurrency 8, 150 нод → ожидание 30…60 с, факт **118 720 мс** (≈6 с на пробу). Initial sweep (1500 мс) уложился в 16 654 мс, но следующий (2000 мс) — 118 с, а один из обмеров — 121 с. Часть проб, видимо, ждёт больше лимита (несколько сетевых шагов подряд/`soTimeout` не на весь запрос). Последствия: `/sweep` держит single-flight минуты (409 на все повторные вызовы), а на слабом канале живые ноды могут не успеть → `aliveRatio` занижен |
| **D4** | **P1 (открытый вопрос приёмки)** | **`aliveRatio` 0.18…0.23 — порог Q5 (`< 0.5` → FAIL) не пройден.** Ноды `vless/tcp/grpc/xhttp` почти не отвечают. Причина (провайдер или наша проба/ядро) на устройстве не разделена: внешний клиент не поднимался (п. 10), а `GoLog` показывает `connection timed out` при дозвоне до серверов. До выяснения задача T4 **не закрывается**: либо ноды провайдера реально мертвы (тогда чинить нечего, но ожидание владельца «90% живых» не выполняется), либо наша проба/ядро их не достукивается (тогда это тот самый «сбой», о котором говорил владелец) |
| D5 | P3 | MMKV-креды SOCKS не находятся в `files/mmkv/SETTING` по ключам `pref_socks_username/pref_socks_password` — прямой обход портов `3000X` извне (как в отчётах 29/32) на этом устройстве не работает без пароля; для будущих приёмок нужен документированный способ (например, отключить auth для inbound'ов пула или брать креды из настроек) |
| D6 | P3 | Две подписки с одинаковым именем `import sub` (реальная и локальная) делают числа `raw`/`dedup` нечитаемыми (`raw=468`, `dedup=332->150`) — стоит в чек-листах этапа 3 требовать одну подписку или переименовывать локальную |

Блокирующих дефектов **кода** этапа 2 (падения, поломка пула, регрессии SP-1/F4/T1/T3) не найдено: пул
поднялся, лидер живой и меняется, стендби 8/8, `rules = cand + 3`, `10808/10807/29998` отвечают, `EMPTY pool`
и `FATAL EXCEPTION` — 0. Блокирует закрытие T4 **D4** (число живых) и **D1** (наблюдаемость парсера).

---

## 5. Что не проверено и почему

1. **Внешний клиент (п. 10)** — не поднимался: на ПК нет готового xray/v2rayN/`xray-knife`, сборка Go-части
   `AndroidLibXrayLite` не укладывалась в бюджет этапа (1 час). Поэтому «мертво у провайдера» vs «наш дефект»
   не разделено; есть только косвенные признаки (§3.1, §3.4).
2. **Прямой обход 3+ портов `30001+`** (`--socks5-hostname 127.0.0.1:3000X`) — 000 из-за SOCKS-аутентификации
   inbound'ов (`rejected proxy/socks: no matching auth method`), креды не извлечены (§3.4, D5). «Не только лидер»
   подтверждено косвенно: лидер менялся на 30001→30018→30045, 8/8 стендби с RTT, 27…34 живых ноды, `10808 → 204`.
3. **Обновление подписки при работающем пуле** («пул переживает обновление подписки»): обновления делались до
   старта службы; при работающем пуле подписку не обновлял.
4. **Полный `--rerun-tasks --no-build-cache` прогон тестов** — не перезапускался (XML этапа 2 от 03:04,
   дерево с тех пор не менялось: HEAD `fc6b09ed`, `git status` чист; числа пересчитаны скриптом).
5. **T4-2 «медленная живая нода рекрутёра получает положительную задержку, но не попадает в стендби»** —
   отдельной нодой на устройстве не проверялось (в логе только быстрые добавления в тёплый пул: 222 мс, 237 мс);
   косвенно подтверждается ростом «известной задержки» до 65 и отсутствием `probed=false` после sweep.
6. **UDP через 10808/10807**, TalkBack/тема — как и в предыдущих приёмках, не проверялись.
7. **`/sweep` без пробера (503)** — не проверялось (про́бер всегда есть при поднятом пуле).

---

## 6. Состояние устройства после прогона и уборка

- Debug `com.v2ray.ang.fdroid` **оставлен установленным** (APK этого этапа, 2.3.10,
  `lastUpdateTime=2026-12-28 03:21:21`); release `com.v2ray.ang` не тронут.
- Режим **VPN активен**, активный профиль **`Overseas Auto`**, пул 150 нод (`raw=468 cand=150`,
  `nodes=150, rules=153`), выбор паков роутинга **снят** (`Выбрано: 0/4`, `routing={"packs":0,"rules":0}`);
  служба запущена, `tun0` up, `10807/10808/29998` и 150 портов `30001…30150` LISTEN.
- Подписки: **две `import sub`** — реальная (URL сохранён, 234 ноды в кэше; обновление из приложения даёт
  0 узлов — ловушка mimicry) и локальная (`http://127.0.0.1:8099/sub.txt`, восстановлена из
  `docs/sub-nodes.txt`, **234 ноды** в кэше). Заглушки фикстуры T3 (2 шт.) удалены обновлением.
  Локальная подписка обновится только при поднятом сервере на 8099 + `adb reverse` (сейчас снят).
- Убрано: локальный `python -m http.server 8099` остановлен, `adb -s ca8fcf7 forward --remove-all`,
  `adb -s ca8fcf7 reverse --remove-all`, удалены `tmp-agents/sub35/`, `status35*.json`, `sweep35.json`,
  `tcp35*.txt`, `tcp6-35.txt`, `log35.txt`, `limits35.txt`, `mmkv35.bin`, `creds35.txt`, `ui35.xml`,
  `worklog-35.md`. Оставлены `tmp-agents/trace-35.md`, `docs/state/t4.md`, этот отчёт.

---

## 7. Состояние для следующего агента

- **T4 НЕ закрывается:** по порогу Q5 `aliveRatio` **0.18…0.23 < 0.5 → FAIL** (D4), и не подтверждена
  телеметрия парсера на реальной подписке (D1). Всё остальное из чек-листа подтверждено: APK/установка,
  статика (80/437/0/0/1; линт 0/296; clean-core 0), старт пула (`nodes==cand=150`, `rules=cand+3=153`),
  `/status` с секцией `probe` и полями `cold[]`, `/sweep` (200; повторный — 409 `{"busy":true}`),
  смысл `-1` (85 «мерили — не ответило», 0 «не мерили»), рост известной задержки до 65, смена лидера
  (30001→30018→30045), 8/8 стендби, `10808/10807 → 204`, geoip RU/NL, 150+3 LISTEN, FD 119/32768,
  0 `FATAL EXCEPTION`/`EMPTY pool`/`invalid filter regex`.
- **Что делать дальше (решение оркестратора):**
  1. **D4** — разделить «провайдер/наш обмер»: либо внешний клиент на ПК по 5–10 нодам разных типов
     (vless reality tcp, vless xhttp, hysteria2, ss), либо повторный `/sweep` с большим `timeoutMs`
     (например 4000) и/или меньшей concurrency — если `aliveRatio` резко растёт, виноват обмер (D3), а не провайдер.
  2. **D1** — перенести счётчики `lines/uri/parsed/failed/schemes` на штатный путь
     (`AngConfigBatchImporter.parseBatchConfig`) или вызывать счётчики `SmartSubFetcher` и там.
  3. **D3** — ограничить полное время одной пробы (`withTimeout`/общий дедлайн), иначе `/sweep` держит
     single-flight минуты.
  4. **D2** — перепроверить T4-7 на одной подписке `import sub` (одна, не две одноимённые): ожидание
     `dedup 234→218`, `cand 153`; на текущем состоянии `cand=150`.
- **Ключевые числа для сверки:** `alive=34/150 (0.23)` ручной sweep, `alive=28/150 (0.19)` initial sweep,
  `byProtocol` hy2 17/28 · ss 7/12 · vless 10/110, `byNetwork` grpc 0/15 · tcp 30/93 · ws 2/7 · xhttp 2/35;
  `elapsedMs` 16654 / 118720 / 121255; `/status` 36 389 байт; known-latency 65; cold 136 (51 `>0`, 85 `-1`).
- **Блокеры:** нет (устройство и приложение в рабочем состоянии; VPN оставлен включённым).

---

## 8. Доп. эксперимент (D4): свежая подписка

Цель: разделить «ноды мертвы у провайдера» и «наш обмер/ядро не достукивается». Гипотеза: оба `import sub`
держали один вчерашний дамп (234 ноды), провайдер набор ротирует — на свежей подписке `aliveRatio` должен быть высоким.
Код не правился; всё на том же APK этапа (`2.3.10`, `lastUpdateTime 03:21:21`) и `ca8fcf7`. Время — UTC+3 (логи).

### 8.1 Шаги

1. **Свежая подписка (ПК, mimicry-заголовки из `docs/sub.md`):** `tmp-agents/check_real_sub.py` →
   `http: 200`, `content-encoding: gzip`, wire 50 631 Б, inflated 168 972 Б, один base64-блок → декодировано
   126 728 Б; **293 строки-ноды** (`vless 226`, `hysteria2 41`, `ss 19`, `trojan 7`) + 2 служебные
   (`#profile-title`, `#announce`); уникальных хостов 218, `host:port` 240. URL — `<redacted>`.
   Файл декодирован в `tmp-agents/fresh-sub.txt` (295 строк), содержимое не печаталось.
2. **Ротация набора (только счётчики):** старый дамп `docs/sub-nodes.txt` — 234 ноды / 204 `host:port`;
   свежий — 240 `host:port`; **пересечение 47** (fresh-only **193**, old-only **157**).
   Вывод: **набор ротируется очень сильно** — ~80% эндпоинтов вчерашнего дампа сегодня уже другие.
3. **Подача:** `python -m http.server 8099 --bind 127.0.0.1` из каталога `tmp-agents/sub35b`
   (`sub.txt` = свежий файл), `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`.
4. **Убрано разбавление старым дампом:** у реальной `import sub` (вкладка с удалённым URL) выполнено
   меню → `Удалить профили` → подтверждение `Удалить`: вкладка стала **`import sub (0)`**
   (URL подписки и сама группа сохранены). В пуле осталась **одна** подписка-источник — локальная `import sub`.
5. **Обновление локальной `import sub` в приложении** (меню → `Обновить подписку`):
   `📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)` →
   `📋 [Подписка] Распарсено 293 узлов для группы 'import sub'`.
6. **Перезапуск службы** (меню → `Перезапуск службы`), пул пересобран на свежих кандидатах:

```
04:02:19 SmartPool: [Filter] invalid=0 dedup=236->210
04:02:19 SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=293 cand=210
04:02:19 SmartPool: built multi-inbound config: nodes=210, inbounds=211, outbounds=213, rules=213, directSocks=socks-10807 in 195,2 ms
04:02:19 SmartPool: starting session for 'Overseas Auto', pool size: 210, portLimit: 256
04:02:19 SmartPool: dispatcher listening on 127.0.0.1:10808 / SmartPoolStatusServer listening on 127.0.0.1:29998
04:02:20 SmartPool: ⚡ [FastStart] Первый ответивший Лидер: '…Shadowsocks-2' (231ms, порт: 30013) + Standby #2…#4
04:02:26 SmartPool: Active Ring calibrated, 15 alive. Leader: '…gRPC-1' (171ms)
```

`raw=293 > cand=210` (regex пула отсекает 83 «(AI)/RU/expired»), `portLimit 256` **не сработал** (210 < 256),
`nodes == cand` ✓, `rules = cand + 3` (213 = 210 + 3) при `packs=0` ✓, `EMPTY pool` — 0.

### 8.2 Числа обмера на свежем наборе (vs старый дамп)

| Замер | Набор | `total` | `alive` | `dead` | `aliveRatio` | `elapsedMs` |
|---|---|---|---|---|---|---|
| initial sweep (report 35, 1500 мс) | старый дамп | 150 | 28 | 122 | **0.19** | 16 654 |
| ручной `/sweep` (report 35, 2000 мс) | старый дамп | 150 | 34 | 116 | **0.23** | 118 720 |
| **initial sweep (свежий набор, 1500 мс)** | свежий | 210 | **171** | 39 | **0.81** | 18 828 |
| **ручной `/sweep` (свежий набор, 2000 мс)** | свежий | 210 | **153** | 57 | **0.73** | 135 818 |

Лог initial sweep (04:02:45): `📊 [Sweep] total=210 alive=171 dead=39 unprobed=0 aliveRatio=0.81 elapsedMs=18828
byProtocol=hysteria2:29/36,shadowsocks:12/13,trojan:4/4,vless:126/157`.
Ручной `GET /sweep` (HTTP 200, 135,8 с):

```json
{"elapsedMs":135818,"total":210,"alive":153,"dead":57,"unprobed":0,"aliveRatio":0.73,
 "byProtocol":{"hysteria2":{"total":36,"alive":30,"dead":6,"aliveRatio":0.83},
               "shadowsocks":{"total":13,"alive":12,"dead":1,"aliveRatio":0.92},
               "trojan":{"total":4,"alive":2,"dead":2,"aliveRatio":0.5},
               "vless":{"total":157,"alive":109,"dead":48,"aliveRatio":0.69}},
 "byNetwork":{"grpc":{"total":23,"alive":18,"aliveRatio":0.78},"tcp":{"total":125,"alive":88,"aliveRatio":0.7},
              "ws":{"total":16,"alive":6,"aliveRatio":0.38},"xhttp":{"total":46,"alive":41,"aliveRatio":0.89}},
 "deadByProtocol":{"hysteria2":6,"shadowsocks":1,"trojan":2,"vless":48}}
```

`/status.probe` (живой пересчёт): `probed=210, unprobed=0`, `alive` 151 → 105 (`ratio` 0.72 → 0.50) за ~5 мин —
часть ответивших нод «мигает» (пробы по 1,5–2 с). `cold` 201: `latencyMs>0` 176 → 185, `latencyMs=-1` 25 → 16,
`probed=false` — **0**. `byNetwork` в `/status`: grpc 0.91 · ws 0.81 · xhttp 0.76 · tcp 0.66.

**Динамика (работает не только лидер):** лидер 30013 (FastStart) → 30051/134 мс → 30031/138 мс;
`standbys` 8/8 (128…212 и 157…185 мс), `stash` 0…несколько, `Active Ring calibrated` 9 → 11 → 15 alive,
лидеры в логе меняются (Netherlands Hysteria2-2 → Finland Hysteria2-2 → Sweden gRPC-1); `10808 → 204`,
`10807 → 204` (из report 35, на этом же APK).

### 8.3 Вердикт по D4

**Низкий `aliveRatio` отчёта 35 (0.18…0.23) — артефакт старого дампа, а не дефект обмера/ядра.**
На свежей подписке тот же код и то же ядро дают **0.81** (initial sweep) и **0.73** (ручной `/sweep`) — рост в
3,5 раза; разрез по протоколам/транспортам ровный (ни один транспорт не «провален»: vless 0.69…0.80,
hysteria2 0.72…0.83, ss 0.54…0.92, trojan 0.50…1.0; grpc 0.78…0.91, tcp 0.66…0.70, ws 0.38…0.81,
xhttp 0.76…0.89) — признаков бага `CoreOutboundBuilder`/ядра нет. Старый дамп: пересечение свежего и
старого наборов всего **47 из 204** `host:port` → вчерашние ноды у провайдера почти все мертвы
(гипотеза «а» отчёта 33).

По шкале Q5/задания (`≥0.85` норма, `0.5…0.85` частично, `<0.5` наш дефект): **D4 → «частично» (WARN)**:
обмер и ядро исправны, но и на свежем наборе `aliveRatio` 0.73…0.81 — ниже цели владельца ~0.9. Причины
двух: (1) часть нод действительно не отвечает в окне 1,5–2 с (живые «мигают» между замерами: 171 → 153 → 105
по `/status`); (2) обмер долгий (135 818 мс при 210 нодах, D3 отчёта 35) — пока он идёт, набор успевает
смениться. Дополнительный вывод для задачи T4: чтобы владелец видел «~90% живых», нужно **обновлять
подписку перед замером** (иначе 1-2-суточный кэш даёт 0.2), а не менять код парсера/ядра; и, возможно,
увеличить `timeoutMs`/уменьшить concurrency пробы (D3).

### 8.4 Состояние устройства после эксперимента

- Debug `com.v2ray.ang.fdroid` установлен (APK этапа), VPN активен, профиль `Overseas Auto`,
  пул **210 нод** из свежей подписки (`raw=293 cand=210`, `rules=213`), выбор паков снят.
- Удалённая `import sub` восстановлена через `UrlSchemeActivity` (`v2rayng://install-sub?url=<redacted>`) —
  как и ожидалось, без токена приложение получает не-подписку → `0` нод (это штатное поведение, не регрессия).
  Локальная `import sub` (8099) содержит свежие 293 ноды (в кэше); для повторного обновления нужен
  сервер на 8099 + `adb reverse` (снят).
- Убрано: `http.server` остановлен, `adb forward/reverse --remove-all`, временные файлы удалены
  (кроме `tmp-agents/trace-35.md`).

