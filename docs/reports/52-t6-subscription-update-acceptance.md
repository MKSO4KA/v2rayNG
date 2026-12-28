# 52 — этап 3 T6: приёмка обновления подписки через ноды пула (устройство `ca8fcf7`)

**Дата:** 2026-12-28. **Ветка:** `clean-core` @ `ae80374e` (дерево чистое, коммитов/пушей не было).
**Код не правился.** Приёмка велась по §7 отчёта 51 (12 пунктов) и §8.2 отчёта 48 на реальном устройстве
`ca8fcf7` (RMX2063, Android 11, часы MSK = UTC+3) в приложении `com.v2ray.ang.fdroid`.

**Итог одной строкой:** база (пул, порты, `/status`, новые probe-ключи) и уровень 1 каскада подтверждены;
**пункт 4 (перебор нод живого пула) провален — дефект D1**, из-за которого при **живом VPN** цикл поднял
эфемерный пул на уже занятых портах `30001+` и упал в `socks_auth`; пункт 11 (`subUpdate` в `/status`) —
дефект D2 (реестр циклов в другом процессе). Схема C, VPN-off, регрессии и статика — **НЕ ПРОВЕРЕНО**.

---

## §1 Подготовка

| Шаг | Что сделано | Результат |
|---|---|---|
| Репозиторий | `E:\v2rayNG`, `git status --short` пусто, `git log -1` = `ae80374e` «T5 stage 2 (report 49)…» | чисто |
| Сборка | `V2rayNG\gradlew.bat :app:assembleFdroidDebug` (Gradle-проект лежит в подкаталоге `V2rayNG/`; из корня `E:\v2rayNG` `gradlew.bat` нет). Первый запуск: `SDK location not found` → повтор с `ANDROID_HOME=E:\Android\Sdk`, `ANDROID_SDK_ROOT=E:\Android\Sdk` | `BUILD SUCCESSFUL`, 41 задача `up-to-date` |
| APK | `V2rayNG/app/build/outputs/apk/fdroid/debug/v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, 39 372 532 Б, mtime `14:36:33` | новее всех исходников (самый свежий изменённый файл — `fmt/Hysteria2Fmt.kt`, `14:18:26`) |
| Установка | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | `Success`; `lastUpdateTime=2026-12-28 14:54:47` (было `11:44:03`), `versionName=2.3.10` |
| Запуск | `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity` | приложение стартует; `FATAL EXCEPTION` в logcat — **0** |
| Служба | после переустановки служба не поднялась сама (процесс убит `install -r`) → вкладка «⚡ Smart Pool (3)», выбран профиль пула `Overseas Auto` (tap `400,440`), кнопка «Запустить службу» (`972,2240`) | пул поднялся, VPN активен |
| Схема B | `C:\Python314\python.exe tmp-agents\sub_srv.py b404 8099 127.0.0.1` (всегда `404`, тело `404 not found: nada\n` = 20 Б, лог `peer=… → code`) + `adb -s ca8fcf7 reverse tcp:8099 tcp:8099` | сервер отвечал: ровно 1 запрос за прогон, `peer=127.0.0.1 path=/sub.txt -> 404 (20 bytes)` в `15:17:24` |
| Схема C | SOCKS-нода на ноуте + `127.0.0.2:8099` | **не выполнялась** (см. §5) |

Тестовая база — одна подписка `import sub` (локальная, `http://127.0.0.1:8099/sub.txt`, в отчёте URL
маскирован: `<local-sub-url>`), 288 URI в кэше. Удалённая подписка с тем же `remarks` не трогалась.

---

## §2 Вердикты по 12 пунктам §7 отчёта 51

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Сборка/установка APK, `FATAL EXCEPTION` 0 | **ПОДТВЕРЖДЕНО** | §1: `BUILD SUCCESSFUL`, `install -r` → `Success`, `lastUpdateTime=2026-12-28 14:54:47`, приложение стартует, `FATAL EXCEPTION` = 0 в logcat |
| 2 | База: пул `Overseas Auto`, инварианты §5, `10808`, `29998` | **ПОДТВЕРЖДЕНО** | §3.1: `built multi-inbound config: nodes=216, inbounds=217, outbounds=219, rules=219 … directSocks=socks-10807`; `dispatcher listening on 127.0.0.1:10808`; `SmartPoolStatusServer listening on 127.0.0.1:29998`; 216 портов `30001…30216` без пропусков |
| 3 | Уровень 1 отклоняет не-200 (прямой `404`) | **ПОДТВЕРЖДЕНО** | §3.2: `↩️ [SubUpdate] Прямой ответ отклонён: code=404 nodes=0 → пробую через ноды пула` (15:17:22.103) |
| 4 | Перебор нод и ЧС (VPN on, пул) | **НЕ ПОДТВЕРЖДЕНО — дефект D1** | §3.2/§4: перебора нод **живого** пула не было (0 попыток), `🚫` появились только на портах `30001–30016` **эфемерного** пула; `socks_auth` ×11, `timeout` ×5; в GoLog `accepted tcp:127.0.0.1:8099 [in-300XX → out-300XX]` для живого пула не проверялось. `failCount` лидера/стендби = 0 (штрафов нет) — эта часть соблюдена |
| 5 | Успех через ноду (200 через ноду) | **НЕ ПРОВЕРЕНО** | ни схема B (сервер отдавал 404), ни схема C (не выполнялась) не давали 200 через ноду |
| 6 | Сброс ЧС и новый цикл (`Цикл #id` растёт) | **НЕ ПРОВЕРЕНО** | был один цикл `Цикл #1`, повторный запуск не делался; сброса ЧС после успеха не было (успеха не было) |
| 7 | VPN off / ядро off (эфемерный пул) | **НЕ ПРОВЕРЕНО** | штатный прогон с выключенной службой не выполнялся. Косвенно: эфемерный пул поднялся «без VPN» **при включённом VPN** (D1), завершился `⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты`; `no matching auth method` в logcat — **0** |
| 8 | Негативный случай (все ноды недоступны) | **ПОДТВЕРЖДЕНО ЧАСТИЧНО** | есть `❌ [SubUpdate] Все рабочие ноды перебраны (16 из 16, ЧС 16), обновление не получено`, `❌ [Подписка] Не удалось получить контент для 'import sub' (цикл #1, попыток=16 из 16, нод в ЧС=16, причина=socks_auth)`, приложение не упало, пул/VPN живы (`pool.total=216, available=216`). Но `📋 [Подписка] Распарсено 0 узлов` и тост с `failureCount=1` в logcat **не наблюдались** (UI-тост не перехватывался), и перебор шёл по эфемерному пулу, а не по пулу (D1) |
| 9 | Ручное обновление запускает механизм | **ПОДТВЕРЖДЕНО** | пункт меню «Обновить подписку» (⋮ → центр `730,1181`) на вкладке `import sub (288)` дал полный набор строк `[SubUpdate]` (15:17:21.960 → 15:17:33.784), т.е. механизм включён не только у автотаймера |
| 10 | Инварианты/регрессии (как отчёт 46 §3) | **НЕ ПРОВЕРЕНО** | подтверждено только: LISTEN = `cand`+10807/10808/29998 (220 сокетов), `/status` 200, лидер менялся ≥8 раз (`30001→30005→30016→30004→30027→30094`), `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0. **Не делались**: `10808 socks → 204`, `10807 socks/http → 204`, `/sweep` 200/409, `elapsedMs`, стендби 8/8 (наблюдалось 8 при `failCount=0`, но отдельной проверки 8/8 не было) |
| 11 | `/status` — ключ `subUpdate` (T6-9) | **НЕ ПОДТВЕРЖДЕНО — дефект D2** | ключ `subUpdate` в `/status` **присутствует** (`cycle, active, attempts, blacklist, lastVia, lastResultAt`), старые ключи и `probe` на месте, но **не меняется**: до цикла и после цикла — `{cycle:0, active:false, attempts:0, blacklist:0, lastVia:"none", lastResultAt:0}` (§3.3) |
| 12 | Gist не сломан | **НЕ ПРОВЕРЕНО** | `GistSync` в этом прогоне не участвовал (успеха обновления не было) |

---

## §3 Факты

### 3.1 База: пул `Overseas Auto` (VPN on), `logcat -s SmartPool:*` (`tmp-agents/log-base-52.txt`)

```
15:05:51.033 25769 25769 I SmartPool: SmartPool: built multi-inbound config: nodes=216, inbounds=217, outbounds=219, rules=219, directSocks=socks-10807 in 273,3 ms
15:05:51.143 25769 25769 I SmartPool: SmartPool: starting session for 'Overseas Auto', pool size: 216, portLimit: 256
15:05:51.244 25769 25769 I SmartPool: SmartPool: active leader → '🇳🇱 ♾️ Netherlands | TCP-1' (127.0.0.1:30001)
15:05:51.262 25769 25769 I SmartPool: SmartPool: dispatcher listening on 127.0.0.1:10808
15:05:51.267 25769 25833 I SmartPool: SmartPoolDispatcher listening on 127.0.0.1:10808
15:05:51.408 25769 25769 I SmartPool: SmartPool: prober started (interval: 20s, tolerance: 30.0ms)
15:05:51.420 25769 25842 I SmartPool: SmartPoolStatusServer listening on 127.0.0.1:29998
15:05:52.361 25769 25838 I SmartPool: SmartPool: active leader → '🇳🇱 ♾️ Netherlands | XHTTP-1' (127.0.0.1:30005)
15:05:53.285 25769 25861 I SmartPool: SmartPool: active leader → '🇦🇹 ♾️ Austria | XHTTP-3' (127.0.0.1:30016)
15:05:53.436 25769 25852 I SmartPool: SmartPool: active leader → '🇳🇱 ♾️ Netherlands | gRPC-1' (127.0.0.1:30004)
15:05:54.374 25769 25796 I SmartPool: SmartPool: active leader → '🇫🇮 🎮 ♾️ Finland | Hysteria2-2' (127.0.0.1:30027)
15:14:22.969 25769 27347 I SmartPool: SmartPool: Active Ring calibrated, 15 alive. Leader: '🇵🇱 🎮 ♾️ Poland | Hysteria2-3' (187ms)
```

**Инварианты (cand = 216):** `rules = 219 = cand + 3`; `inbounds = 217 = cand + 1`; `outbounds = 219 = cand + 3`;
`directSocks=socks-10807`. Сокеты `LISTEN` (`netstat -ltn`, `tmp-agents/net-52.txt`): **220** = 216 портов
`30001…30216` (без пропусков) + `10807` + `10808` + `29998`. `/status` — `200`, 80 305 Б (`tmp-agents/status-base-52.json`).

**Ключи `/status`:** `cold, leader, memory, pool, probe, recruiter, routing, standbys, stash, subUpdate`.
`probe` = `alive, aliveRatio, byNetwork, byProtocol, byProtocolFail, byTrait, dead, failMsAvg, failStages,
probed, testUrls, total, unprobed` — **новые ключи T5 (отчёт 49) на месте**:
`probe.failStages = {budget: 64, tls: 108}`, `probe.testUrls = ["https://www.gstatic.com/generate_204"]`,
`probe.byProtocolFail` и `probe.byTrait` (21 бакет) присутствуют; `cold[]` — 24 поля, `lastProbeOk`
есть и **не последний** (`lastFailStage, lastFailMs, lastFailAt, lastProbeError` идут после него).
`routing = {packs: 0, rules: 0}`.

> **Наблюдение (D3, не дефект этого билда).** В `probe.byNetwork` **нет ключа `hysteria`**:
> `{grpc:21, httpupgrade:1, raw:1, tcp:128, ws:16, xhttp:49}` (сумма = 216). При этом hy2-нод 38
> (`probe.byTrait["protocol:hysteria2"].total = 38`), и все они посчитаны в `tcp`, потому что
> `SmartPoolProbeStats.networkKey` = `profile.network ?: "tcp"` (`SmartPoolProber.kt:638`), а у **сохранённых
> профилей** из кэша подписки `network="tcp"` — они распарсены билдом **до** фикса T5-4
> (`Hysteria2Fmt.parse`). Это устаревший кэш профилей, а не регресс `ae80374e`;
> для появления ключа `hysteria` нужен свежий импорт подписки (НЕ ПРОВЕРЕНО в этом прогоне).

### 3.2 Схема B: ручное «Обновить подписку» при живом VPN/пуле (`tmp-agents/log-b4-52.txt`)

Условия: VPN `Подключено`, пул `Overseas Auto` (216 нод в LISTEN), `adb reverse tcp:8099 tcp:8099`,
сервер отдаёт `404` (20 Б). Триггер — ⋮ → «Обновить подписку» на вкладке `import sub (288)`.

```
15:17:21.960 24222 24491 I SmartPool: 🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)
15:17:21.960 24222 24491 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <local-sub-url>)
15:17:22.103 24222 24491 W SmartPool: ↩️ [SubUpdate] Прямой ответ отклонён: code=404 nodes=0 → пробую через ноды пула
15:17:22.476 24222 24491 I SmartPool: ⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (16 нод)...
15:17:22.569 24222 24491 W SmartPool: 🚫 [SubUpdate] Нода '🇳🇱 ♾️ Netherlands | TCP-1' (порт 30001) в ЧС цикла: socks_auth
15:17:22.572 24222 24491 W SmartPool: 🚫 [SubUpdate] Нода '🇳🇱 ♾️ Netherlands | TCP-2' (порт 30002) в ЧС цикла: socks_auth
… (30003, 30004, 30005, 30006 — socks_auth; 30007, 30008 — timeout; 30009–30011 — socks_auth; 30012 — timeout;
   30013 — socks_auth; 30014, 30015 — timeout; 30016 — socks_auth)
15:17:33.755 24222 24491 W SmartPool: ❌ [EphemeralPool] Через скрытый пул подписку получить не удалось
15:17:33.764 24222 24491 I SmartPool: ⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты
15:17:33.764 24222 24491 W SmartPool: ❌ [SubUpdate] Все рабочие ноды перебраны (16 из 16, ЧС 16), обновление не получено
15:17:33.784 24222 24491 W SmartPool: ❌ [Подписка] Не удалось получить контент для 'import sub' (цикл #1, попыток=16 из 16, нод в ЧС=16, причина=socks_auth)
```

Что здесь произошло:

- уровень 1 отработал корректно: `404` → `↩️ … code=404 nodes=0` (п.3 — PASS), сервер зафиксировал
  ровно один запрос с устройства: `15:17:24 peer=127.0.0.1 path=/sub.txt -> 404 (20 bytes)`;
- **уровня 2 (перебор нод живого пула) не было вообще** — цикл сразу ушёл в `⚡ [EphemeralPool] … (16 нод)`,
  хотя VPN включён и пул жив; `nodeCandidates = 16`, т.е. кандидатами стали только эфемерные ноды
  (`порты 30001–30016` — это **живые** порты пула, занятые ядром `:daemon`);
- 16 попыток эфемерного пула упали: 11 × `socks_auth`, 5 × `timeout` — внутренние креды эфемерного ядра
  не подходят к инбаунам живого пула, слушающим те же порты;
- после цикла: пул жив (`pool.total=216, available=216, inCooldown=0`; лидер `30094`, `failCount=0`;
  8 стендби, у всех `failCount=0` — балансировщик попытками не штрафовался), `FATAL EXCEPTION` = 0,
  `no matching auth method` = 0, `EMPTY pool` = 0, `invalid filter regex` = 0, `📋 [Подписка] Распарсено` = 0
  (строки нет — 200 не было).

### 3.3 Причина: каскад исполняется не в том процессе (`ps -A`, `logcat`)

```
u0_a1359  24222  com.v2ray.ang.fdroid          ← UI-процесс: здесь шёл цикл #1 (все строки [SubUpdate] — pid 24222)
u0_a1359  24494  com.v2ray.ang.fdroid:bg
u0_a1359  25769  com.v2ray.ang.fdroid:daemon    ← ядро/пул: все строки SmartPool сессии — pid 25769, здесь же :29998
```

`SmartSubFetcher.kt:78–84`: `isCoreRunning = { CoreServiceManager.isRunning() }`,
`hasPoolSession = { SmartPoolManager.getCurrentLeader() != null }`. Оба флага живут **в процессе**.
В UI-процессе 24222 ни ядра, ни сессии пула нет → `isCoreRunning() == false` и `hasPoolSession() == false`:

- уровень 2 (`SubUpdateViaNodes`, `SubUpdateCascade.kt:47`) получает пустой список нод → 0 попыток;
- уровень 3 (`SubUpdateCascade.kt:65`, `if (!isCoreRunning())`) стартует эфемерный пул — который
  занимает уже занятые порты `30001+` и падает в `socks_auth`.

То же объясняет D2: `SubUpdateCycleRegistry` — in-process (`SubUpdateCycle.kt:142–144`), а `/status`
отдаёт `:daemon` (pid 25769) → `subUpdate` в `/status` всегда нули:

```
/status (после цикла, tmp-agents/status-after-52.json, 200, 79 703 Б):
subUpdate {'cycle': 0, 'active': False, 'attempts': 0, 'blacklist': 0, 'lastVia': 'none', 'lastResultAt': 0}
pool      {'total': 216, 'available': 216, 'inCooldown': 0, 'activeConnections': 7, 'baselineLatencyMs': 270}
leader    30094 failCount=0 '🇵🇱 🎮 ♾️ Poland | Hysteria2-3'
standbys  [(30093,0),(30078,0),(30079,0),(30106,0),(30142,0),(30063,0),(30052,0),(30211,0)]
routing   {'packs': 0, 'rules': 0}
```

### 3.4 Остальное

- **`/status` до и после** — ключи и форматы идентичны (`tmp-agents/status-base-52.json` 80 305 Б →
  `tmp-agents/status-after-52.json` 79 703 Б), оба `200`.
- `adb forward tcp:29998 tcp:29998` и `adb reverse tcp:8099 tcp:8099` — работали; локальный
  `curl.exe --noproxy '*'` к `127.0.0.1:29998/status` — `200`.
- UI-лог `📋 [Подписка] Распарсено N узлов`, `⚡/🔍 [Сверка хэша]`, `✅ [SubUpdate] Получено через ноду…`,
  `♻️ … ЧС цикла #… сброшена` — **не наблюдались** (успеха не было).

---

## §4 Дефекты

**D1 (блокер, пункт 4 §7 / T6-3/T6-4).** При **живом** VPN с активным SmartPool обновление подписки
**не перебирает ноды пула**, а поднимает эфемерный пул на портах «живого» пула (`30001–30016`) и падает
в `socks_auth`, после чего цикл завершается «Все рабочие ноды перебраны (16 из 16)».
Причина: каскад исполняется в UI-процессе (`com.v2ray.ang.fdroid`, pid 24222), тогда как ядро и сессия
пула живут в `:daemon` (pid 25769). `isCoreRunning = { CoreServiceManager.isRunning() }`
(`SmartSubFetcher.kt:83`) и `hasPoolSession = { SmartPoolManager.getCurrentLeader() != null }` (:84)
в UI-процессе всегда `false`, поэтому: (а) уровень 2 не получает нод, (б) уровень 3
(`SubUpdateCascade.kt:65`) считает, что ядро не запущено, и стартует эфемерный пул на занятых портах.
Правка (для этапа реализации, не для приёмки): либо проверять `hasPoolSession()`/`isCoreRunning()` по
межпроцессному состоянию (или выполнять каскад в процессе `:daemon`), либо не запускать эфемерный пул,
когда сессия пула активна.

**D2 (пункт 11 §7 / T6-9).** Ключ `subUpdate` в `/status` присутствует, но **не меняется** после цикла:
`SubUpdateCycleRegistry` — in-process (`SubUpdateCycle.kt:142–144`), а `/status` отдаёт процесс `:daemon`,
в котором цикл не исполнялся. До цикла и после — `{cycle:0, active:false, attempts:0, blacklist:0,
lastVia:"none", lastResultAt:0}`.

**D3 (наблюдение, не дефект `ae80374e`).** В `probe.byNetwork` нет ключа `hysteria`: 38 hy2-профилей в
кэше подписки имеют `network="tcp"` (распарсены до фикса T5-4 `Hysteria2Fmt.parse`).
Проверять после свежего импорта подписки.

---

## §5 Что НЕ ПРОВЕРЕНО и почему

| Что | Почему |
|---|---|
| п.5 «успех через ноду» (схема B с 200 / схема C) | схема B по определению отдаёт `404`; схема C (SOCKS-нода на ноуте + `127.0.0.2:8099`) **не выполнялась** — время ушло на диагностику D1/D2 |
| п.6 «сброс ЧС и новый цикл» (`Цикл #` растёт) | был один цикл (`#1`), успеха не было, повторный запуск не делался |
| п.7 «VPN off / ядро off → эфемерный пул» | штатный прогон с выключенной службой не выполнялся; эфемерный пул наблюдался только при включённом VPN (D1) |
| п.10 регрессии `10808 socks → 204`, `10807 socks/http → 204`, `/sweep` 200 и 409 `{"busy":true}`, `elapsedMs ≤ ceil(N/12)×3000`, «лидер менялся ≥2 раз», «стендби 8/8» | не выполнялись (подтверждены только порты/LISTEN, `/status` 200, смена лидера ≥8 раз, 0 `FATAL EXCEPTION`/`EMPTY pool`/`invalid filter regex`) |
| п.12 `GistSync` без новых ошибок | успешного обновления не было, Gist не участвовал |
| статика: полный UNIT (107 наборов / 593 теста / 0 failures / 0 errors / 1 skipped), линт (0 errors, 289 warnings), clean-core грепы по 15 файлам отчёта 49 и 14 файлам отчёта 51, `\.protect\(` = 0, `println(` = 0 | **не выполнялась** — жёсткий лимит 1 час истёк на прогонах и диагностике; числа этапа не пересчитаны |
| `📋 [Подписка] Распарсено 0 узлов`, тост `failureCount=1`, GoLog `accepted tcp:127.0.0.1:8099 [in-300XX → out-300XX]` | не перехватывались (тост/GoLog отдельно не снимались) |

---

## §6 Состояние устройства и уборка

- Устройство `ca8fcf7`: приложение `com.v2ray.ang.fdroid` 2.3.10 (debug, установлено 2026-12-28 14:54:47)
  **оставлено установленным** и запущенным; VPN активен на профиле пула `Overseas Auto`
  (216 нод, лидер `30094`), `/status` 200. Release-приложение `com.v2ray.ang` не тронуто.
- Уборка: сервер `tmp-agents/sub_srv.py` остановлен, `adb forward --remove-all`,
  `adb reverse --remove-all`, временные файлы `tmp-agents/*-52.*`, `inspect52.py`, `status52.py`,
  `ports52.py`, `uitext52.py`, `bounds52.py`, `sub_srv.py`, `worklog-52.md` удалены
  (оставлены только `tmp-agents/trace-52.md`).
- `git status --short` после работы: только `docs/reports/52-t6-subscription-update-acceptance.md`
  и `docs/state/t6.md`. Коммитов и пушей не было.

---

## §7 Состояние для следующего агента

**Закрывать T6 по этой приёмке НЕЛЬЗЯ.** Причина — D1 (пункт 4 §7 провален на устройстве: при живом
VPN обновление подписки уходит в эфемерный пул на занятых портах и падает в `socks_auth`) и D2
(`subUpdate` в `/status` не обновляется).

Что нужно сделать на этапе реализации (отчёт 53), затем перепроверить на `ca8fcf7`:

1. **D1**: каскад `SubUpdateCascade` должен видеть состояние пула/ядра (тот же процесс или межпроцессные
   флаги); при активной pool-сессии уровень 2 обязан идти по нодам пула (порты `30001+` `cand` нод), а
   уровень 3 (`SmartEphemeralPoolRunner`) не должен запускаться, если `hasPoolSession() == true`.
2. **D2**: `SubUpdateCycleRegistry` (или его снимок) должен быть доступен процессу `:daemon`, который
   отвечает за `/status`.
3. После фикса — повторить на устройстве: схема B (п.3, 4, 8, 9, 11), схема C (п.5), VPN off (п.7),
   регрессии (п.10, 12), статику (UNIT/линт/грепы), п.6 (два цикла, рост `id`, пустая ЧС).
4. Проверить `probe.byNetwork.hysteria` после свежего импорта подписки (D3).

Полезное для следующего прогона: `adb -s ca8fcf7` (= `E:\Android\Sdk\platform-tools\adb.exe`),
`run-as com.v2ray.ang.fdroid`, gradle-проект в `E:\v2rayNG\V2rayNG`, сборка с
`ANDROID_HOME=E:\Android\Sdk`; профиль пула `Overseas Auto` на вкладке «⚡ Smart Pool»; ручное обновление
подписки — ⋮ (тап `1022,173`) → «Обновить подписку» (`730,1181`) **на вкладке `import sub (288)`**
(на вкладке Smart Pool пункт меню ничего не делает — у группы нет подписки); кнопка службы — `972,2240`.
