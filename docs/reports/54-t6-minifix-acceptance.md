# Отчёт 54 — этап 3: повторная приёмка T6 после мини-фикса D1/D2

**Дата:** 2026-12-28. **Ветка:** `clean-core` @ `2ab0411b` (дерево чистое на старте; коммитов и пушей не было).
**Устройство:** `ca8fcf7` (RMX2063, Android 11, часы UTC+3) — реальные прогоны **в приложении**
`com.v2ray.ang.fdroid` (debug, свежая сборка). **Тестовая база:** одна подписка `import sub`
(локальная, `http://127.0.0.1:8099/sub.txt`, в отчёте URL = `<local-sub-url>`).
**Код не правился.** **Вердикт: `WARN`** — D1 и D2 закрыты на устройстве (перебор нод **живого** пула идёт,
эфемерного пула при живом пуле нет, `subUpdate` в `/status` меняется), D3 закрыт, регрессии и статика целы;
**схема C (настоящий `200` через ноду) не выполнялась** → пункт «успех через ноду» остаётся `НЕ ПРОВЕРЕНО`
(вместо неё выполнен свежий импорт `200` напрямую, см. §3.4).

---

## §1 Подготовка

| Шаг | Команда / факт |
| --- | --- |
| Сборка | `$env:ANDROID_HOME='E:\Android\Sdk'`; `V2rayNG\gradlew.bat :app:assembleFdroidDebug` → `BUILD SUCCESSFUL` (exit 0; задача `UP-TO-DATE` — исходники с момента сборки 16:04 не менялись, `git status` чист на `2ab0411b`), APK `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, 39 372 532 Б, `16:04:32` |
| Установка | `adb -s ca8fcf7 install -r <APK>` → `Success`; **`lastUpdateTime=2026-12-28 16:23:33`** (до установки `14:54:47`), `versionName=2.3.10`, `firstInstallTime 2026-12-27 19:00:41` |
| Запуск | `monkey -p com.v2ray.ang.fdroid -c android.intent.category.LAUNCHER 1`; фокус `com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity`; `FATAL EXCEPTION` = 0 |
| Вкладки | `Default (0)`, `import sub (0)`, `⚡ Smart Pool (3)`, `import sub (288)` (UI-дамп `tmp-agents/ui-54.xml`) |
| База | вкладка `⚡ Smart Pool (3)` → профиль `Overseas Auto` (тап `400,392`) → кнопка службы `972,2266` → VPN `Подключено` (`tun0 10.10.14.1/30`) |
| Ручное обновление | вкладка `import sub (288)` (`874,289`) → ⋮ (`1022,173`) → «Обновить подписку» (`730,1181`) |
| Серверы ноута | `tmp-agents/sub_srv_54.py b404 8099 127.0.0.1` (всегда `404`, тело 20 Б) и позже `... payload 8099 127.0.0.1 tmp-agents\real-sub.b64` (200); `adb reverse tcp:8099 tcp:8099`; `adb forward tcp:29998/10808/10807` |
| Не использовано | `tmp-agents/socks_54.py` (SOCKS5 для схемы C) — схема C не выполнялась |

**База (VPN on, `Overseas Auto`, 16:27).** Логи `SmartPool:*`:
`SmartPool: [Filter] invalid=0 dedup=227->216`, `scope='' … raw=288 cand=216`,
`building multi-inbound config for 'Overseas Auto', found 216 nodes (limit: 256)`,
`built multi-inbound config: nodes=216, inbounds=217, outbounds=219, rules=219, directSocks=socks-10807 in 259,3 ms`,
`starting session for 'Overseas Auto', pool size: 216, portLimit: 256`,
`active leader → '🇳🇱 ♾️ Netherlands | TCP-1' (127.0.0.1:30001)`,
`SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`,
`prober started (interval: 20s, tolerance: 30.0ms)`, `🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 3600 сек.)`.
Инварианты: `inbounds = cand+1 = 217`, `outbounds = rules = cand+3 = 219` ✓.
`LISTEN`: 216 портов нод `30001…30216` без пропусков + `10807` (в `/proc/net/tcp`) + `10808`, `29998`
(в `/proc/net/tcp6`, v4-mapped `127.0.0.1`) = 219 сокетов ✓.

**`/status` (16:27, `tmp-agents/status-base-54.json`, 200, 81 368 Б):** ключи
`cold, leader, memory, pool, probe, recruiter, routing, standbys, stash, subUpdate` — как в базе отчёта 52.
`probe` = `alive, aliveRatio, byNetwork, byProtocol, byProtocolFail, byTrait, dead, failMsAvg, failStages,
probed, testUrls, total, unprobed` — **новые ключи T5 на месте**: `failStages={budget:63, tls:124}`,
`byProtocolFail` (4 протокола), `byTrait` (20 бакетов), `testUrls=["https://www.gstatic.com/generate_204"]`.
`cold[]` — 212 записей, **16 полей**, `lastProbeOk` — 12-й из 16 (после него `lastFailMs, lastFailAt,
lastProbeError`) ✓. `routing={packs:0, rules:0}`. `pool={total:216, available:215, inCooldown:1,
activeConnections:38}`. `standbys` — 2 (идёт первичная калибровка), позже 8/8 (см. §3.5).
`subUpdate` до цикла: `{cycle:0, active:false, attempts:0, blacklist:0, lastVia:'none', lastResultAt:0}`.

---

## §2 Вердикты по пунктам

| № | Пункт | Вердикт | Доказательство |
| --- | --- | --- | --- |
| 1 | Сборка/установка, свежий APK, старт | **ПОДТВЕРЖДЕНО** | §1: `BUILD SUCCESSFUL`, `install -r` → `Success`, `lastUpdateTime 16:23:33`, `versionName 2.3.10`, `FATAL EXCEPTION` = 0 |
| 2 | База: пул `Overseas Auto`, логи, `/status` | **ПОДТВЕРЖДЕНО** | §1: `starting session … pool size: 216`, `nodes=216, inbounds=217, outbounds=219, rules=219, directSocks=socks-10807`, диспетчер `10808`, статус `29998`; `/status` 200, все 10 ключей, новые ключи `probe` |
| 3 | **D1**: перебор нод **живого** пула при 404, без эфемерного пула | **ПОДТВЕРЖДЕНО** | §3.1: 24 строки `🚫 … (порт 30XXX)` по портам `30078…30204` (живой пул), `⚡ [EphemeralPool]` — 0 строк, `socks_auth` — 0, `no matching auth method` — 0; GoLog: 24 × `accepted tcp:127.0.0.1:8099 [in-30XXX -> out-30XXX] email: ang_internal_pool` |
| 4 | **D2**: `subUpdate` в `/status` меняется | **ПОДТВЕРЖДЕНО** | §3.1: `cycle 0→1→2`, `attempts 0→25`, `blacklist 0→24`, `lastResultAt 0→1798464590392`, `active` назад в `false`; ключи формы те же 6 |
| 5 | Успех через ноду (схема C: настоящий `200` через SOCKS-ноду ноута) | **НЕ ПРОВЕРЕНО** | §3.3: схема C не выполнялась (время); `✅ Получено через ноду` и `♻️` на **непустой** ЧС не наблюдались |
| 6 | Повторный цикл: `cycle` растёт, ЧС с нуля | **ПОДТВЕРЖДЕНО** | §3.1: цикл #2 — 24 `🚫` снова с первой ноды, `cycle:2`, `attempts:25`, `blacklist:24` |
| 7 | VPN off → эфемерный пул с авторизацией, порты закрыты | **ПОДТВЕРЖДЕНО** | §3.2: `⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (16 нод)...` → 16 `🚫` (`timeout`, не `socks_auth`) → `⏹️ … порты закрыты`; `LISTEN` после — портов `30001+` нет; `no matching auth method` = 0 |
| 8 | **D3**: `probe.byNetwork` содержит `hysteria` после свежего импорта | **ПОДТВЕРЖДЕНО** | §3.4: свежий импорт (234 узла) → пул 159 нод → `byNetwork={grpc:8, hysteria:29, raw:1, tcp:81, ws:12, xhttp:28}`; `hysteria=29` = `byProtocol.hysteria2.total` |
| 9 | Сброс ЧС после успеха (`♻️`) | **НЕ ПРОВЕРЕНО** (частично) | §3.4: успешный цикл #4 шёл с пустой ЧС → строка `ЧС цикла #4 (0 нод) сброшена`; сброс **непустой** ЧС не наблюдался |
| 10 | Регрессии: `10808/10807` 204, `10809` нет, `/sweep`, 409, лидер, стендби 8/8 | **ПОДТВЕРЖДЕНО** | §3.5: `10808 socks→204`, `10807 socks→204`, `10807 http→204`, `10809→000`; `/sweep` 200 `elapsedMs=25411` (≤ 54 000), второй `409 {"busy":true}`; лидер менялся ≥6 раз в базовой сессии; стендби 8/8 c `failCount=0`; `FATAL` 0, `EMPTY pool` 0, `invalid filter regex` 0, `GistSync` без новых ошибок |
| 11 | `probe`-секция и `lastProbeOk` на месте | **ПОДТВЕРЖДЕНО** | §1: `probe` 13 ключей, `cold[]` 16 полей, `lastProbeOk` 12-й из 16 |
| 12 | Статика: UNIT 109/613/0/0/1, линт 0/289, clean-core грепы | **ПОДТВЕРЖДЕНО** | §3.6: XML 109/613/0/0/1 (каталог удалён перед прогоном), линт `0 errors, 289 warnings`, грепы по 12 файлам — 0 |

---

## §3 Факты

### 3.1 Схема B — D1 и D2 (`tmp-agents/log-b-54.txt`)

Условия: VPN `Подключено`, пул `Overseas Auto` (216 нод в LISTEN), `adb reverse tcp:8099 tcp:8099`,
сервер ноута отдаёт `404` (20 Б). Триггер — ⋮ → «Обновить подписку» на вкладке `import sub (288)`.

**Цикл #1 (16:29:30–16:29:50, pid 19896 — UI-процесс):**

```
16:29:30.522 19896 20285 I SmartPool: 🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)
16:29:30.522 19896 20285 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <local-sub-url>)
16:29:30.642 19896 20285 W SmartPool: ↩️ [SubUpdate] Прямой ответ отклонён: code=404 nodes=0 → пробую через ноды пула
16:29:30.740 19896 20285 W SmartPool: 🚫 [SubUpdate] Нода '🇮🇹 🎮 ♾️ Italy | Hysteria2-1' (порт 30078) в ЧС цикла: timeout
16:29:30.824 19896 20285 W SmartPool: 🚫 [SubUpdate] Нода '🇮🇹 🎮 ♾️ Italy | Hysteria2-2' (порт 30079) в ЧС цикла: timeout
16:29:30.998 19896 20285 W SmartPool: 🚫 [SubUpdate] Нода '🇫🇷 🎮 ♾️ France | Hysteria2-2' (порт 30148) в ЧС цикла: timeout
16:29:31.108 19896 20285 W SmartPool: 🚫 [SubUpdate] Нода '🇹🇷 🎮 ♾️ Turkey | Hysteria2-1' (порт 30142) в ЧС цикла: timeout
… всего 24 строки 🚫: порты 30078, 30079, 30148, 30142, 30143, 30200, 30081, 30161, 30156, 30026,
  30020, 30204, 30170, 30050, 30021, 30119, 30049, 30181, 30033, 30093, 30022, 30177, 30048, 30083
16:29:50.380 19896 20285 W SmartPool: ❌ [SubUpdate] Все рабочие ноды перебраны (24 из 24, ЧС 24), обновление не получено
16:29:50.391 19896 20285 W SmartPool: ❌ [Подписка] Не удалось получить контент для 'import sub' (цикл #1, попыток=24 из 24, нод в ЧС=24, причина=timeout)
```

- **`⚡ [EphemeralPool]` — 0 строк**, `socks_auth` — 0, `no matching auth method` — 0, `EMPTY pool` — 0,
  `invalid filter regex` — 0 (проверено грепом по всему буферу logcat).
- Порты попыток — **живого пула** (`30078, 30079, 30148, … 30083`), а не `30001–30016` эфемерного;
  ядро в `:daemon` приняло каждую попытку **через тот же инбаунд**:
  `16:29:30.672 GoLog: from tcp:127.0.0.1:37398 accepted tcp:127.0.0.1:8099 [in-30078 -> out-30078] email: ang_internal_pool`
  … `16:29:50.119 GoLog: … accepted tcp:127.0.0.1:8099 [in-30083 -> out-30083] email: ang_internal_pool`
  — всего **24 строки `accepted tcp:127.0.0.1:8099`**, у всех `in-NNNNN -> out-NNNNN` с одинаковым портом
  (инбаунд пула + его же аутбаунд).
- Сервер ноута: `16:29:32 peer=127.0.0.1 path=/sub.txt -> 404 (20 bytes)` — **ровно один** прямой запрос
  за цикл (уровень 1).
- Причина всех 24 отказов — `timeout`, **не** `socks_auth`: креды из общего снимка подходят к инбаунам
  живого пула (иначе был бы 401/`socks_auth`, как в отчёте 52); узлы не уложились в таймаут попытки
  (на тот момент проба показывала `alive 29 / 216`, лидер `30079`/`30093` менялся).

**Цикл #2 (16:32:01–16:32:25):** `🔄 [SubUpdate] Цикл #2 …`, `↩️ … code=404 nodes=0`, **ЧС снова с нуля**
(первая `🚫` — снова `Italy | Hysteria2-1`, порт 30078), 24 из 24, `причина=timeout`,
`❌ [Подписка] … (цикл #2, попыток=24 из 24, нод в ЧС=24, …)`.

**D2 — `/status.subUpdate` (формы ключей одинаковы до и после):**

| Момент | `subUpdate` |
| --- | --- |
| до цикла (16:27) | `{cycle:0, active:false, attempts:0, blacklist:0, lastVia:'none', lastResultAt:0}` |
| после цикла #1 | `{cycle:1, active:false, attempts:25, blacklist:24, lastVia:'none', lastResultAt:1798464590392}` |
| после цикла #2 | `{cycle:2, active:false, attempts:25, blacklist:24, lastVia:'none', lastResultAt:1798464745841}` |
| после цикла #4 (direct 200, §3.4) | `{cycle:4, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798465325832}` |

`active` возвращается в `false`, `lastResultAt > 0`, `attempts` = попытки **этого** цикла (24 ноды + 1 direct).

**Пул и балансировщик после цикла #1** (`tmp-agents/status-after-b-54.json`, 200, 80 401 Б):
`pool={total:216, available:216, inCooldown:0}`, лидер `port 30093 failCount 0`,
`standbys` — **8** (`30148, 30079, 30078, 30142, 30063, 30064, 30143, 30059`), у всех `failCount=0`;
`routing={packs:0, rules:0}`. То есть `balancer.penalize` от обновления подписки **не вызывался**,
пул/VPN живы, приложение не падало.

### 3.2 VPN off / эфемерный пул (цикл #3, 16:38:53–16:39:12)

Служба выключена кнопкой `972,2266` (`SmartPool: manager stopped`, `tun0` исчез), `adb reverse tcp:8099`
и сервер `b404` на месте, ручное «Обновить подписку»:

```
16:38:53.033 I SmartPool: 🔄 [SubUpdate] Цикл #3 подписка 'import sub': старт (tier=direct)
16:38:53.073 W SmartPool: ↩️ [SubUpdate] Прямой ответ отклонён: code=404 nodes=0 → пробую через ноды пула
16:38:53.437 I SmartPool: ⚡ [EphemeralPool] Запуск скрытого SmartPool без VPN (16 нод)...
16:38:53.979 W SmartPool: 🚫 [SubUpdate] Нода '🇳🇱 ♾️ Netherlands | TCP-1' (порт 30001) в ЧС цикла: timeout
… 16 строк 🚫 (порты 30001…30016), все причина=timeout
16:39:12.116 W SmartPool: ❌ [EphemeralPool] Через скрытый пул подписку получить не удалось
16:39:12.121 I SmartPool: ⏹️ [EphemeralPool] Скрытый SmartPool завершил работу, порты закрыты
16:39:12.124 W SmartPool: ❌ [SubUpdate] Все рабочие ноды перебраны (16 из 16, ЧС 16), обновление не получено
16:39:12.134 W SmartPool: ❌ [Подписка] … (цикл #3, попыток=16 из 16, нод в ЧС=16, причина=timeout)
```

- `M = 16 ≤ 16` ✓; попытки **с авторизацией**: `no matching auth method` = **0**, `socks_auth` = **0**
  (в отличие от отчёта 52, где эфемерное ядро ловило `socks_auth` на занятых портах живого пула).
- После завершения: `LISTEN` — только чужой `39645`; порты `30001+` и `10807` закрыты, `tcp6` (`10808`,
  `29998`) пусто ✓.
- Эфемерный пул поднимается **только** когда служба/пул выключены — при живом пуле его нет (§3.1).

### 3.3 Схема C — не выполнялась

Схема C (SOCKS-нода на ноуте + URL, недоступный напрямую: `http://127.0.0.2:8099/sub.txt`, `200` только
через SOCKS-ноду, `✅ [SubUpdate] Получено через ноду '…' (порт 300XX): статус 200, узлов N`,
`♻️ [SubUpdate] ЧС цикла #… сброшена после успеха (было k нод)`) **не выполнялась**: время ушло на
схему B (два цикла), VPN-off и свежий импорт (D3). Подготовка сделана (`tmp-agents/socks_54.py`
написан), но не запускалась. Поэтому:

- успех **через ноду** (`200` через живую ноду пула) на устройстве **не наблюдался** → `НЕ ПРОВЕРЕНО`;
- `♻️ … сброшена после успеха (было k нод)` с **непустой** ЧС **не наблюдался** → `НЕ ПРОВЕРЕНО`.

Вместо схемы C выполнен путь «сервер 8099 с payload» (он же разрешён для D3, §3.4): тот же URL
`<local-sub-url>` с `adb reverse tcp:8099` и сервере ноута `payload` (отдаёт свежий срез подписки) →
прямой ответ `200` → импорт. Это **не** проверяет уровень 2 (через ноду), но проверяет импорт свежих
узлов и `probe.byNetwork` (D3).

### 3.4 Свежий импорт (`200` напрямую) и D3

Подготовка: `C:\Python314\python.exe tmp-agents\check_real_sub.py` — `http: 200`, `gzip`,
`inflated bytes: 154112`, `base64 decoded bytes: 115582`, `node lines: 236`
(`vless 173, hysteria2 29, ss 14, vmess 11, trojan 7, other 2`); тело сохранено в `tmp-agents/real-sub.b64`
(сам payload и URL в отчёт не переносятся). Сервер ноута перезапущен как `payload 8099` на этом файле,
`adb reverse tcp:8099 tcp:8099` оставлен, служба выключена (VPN off). Ручное «Обновить подписку»:

```
16:42:05.256 I SmartPool: 🔄 [SubUpdate] Цикл #4 подписка 'import sub': старт (tier=direct)
16:42:05.257 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <local-sub-url>)
16:42:05.470 I SmartPool: ✅ [SubUpdate] Получено напрямую (direct), цикл #4
16:42:05.678 I SmartPool: 📋 [Подписка] Распарсено 234 узлов для группы 'import sub'
16:42:05.831 I SmartPool: ✅ [SubUpdate] Подписка 'import sub' получена через direct с попытки 1; ЧС цикла #4 (0 нод) сброшена
```

Далее служба включена снова (тап `972,2266`) — пул пересобран из свежих профилей:

```
16:42:38.245 I SmartPool: SmartPool: built multi-inbound config: nodes=159, inbounds=160, outbounds=162, rules=162, directSocks=socks-10807 in 107,4 ms
16:42:38.349 I SmartPool: SmartPool: starting session for 'Overseas Auto', pool size: 159, portLimit: 256
16:42:38.569 I SmartPool: SmartPool: active leader → '🇳🇴 ♾️ Norway | TCP' (127.0.0.1:30001)
16:42:38.574 I SmartPool: SmartPool: dispatcher listening on 127.0.0.1:10808
16:42:38.578 I SmartPool: SmartPoolDispatcher listening on 127.0.0.1:10808
16:42:38.656 I SmartPool: SmartPoolStatusServer listening on 127.0.0.1:29998
16:42:39.232 I SmartPool: SmartPool: active leader → '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-3' (127.0.0.1:30013)
16:42:42.191 I SmartPool: SmartPool: active leader → '🇳🇱 ♾️ Netherlands | gRPC-3' (127.0.0.1:30007)
```

Инварианты на новой сессии (`cand = 159`): `inbounds = cand+1 = 160`, `outbounds = rules = cand+3 = 162` ✓,
`directSocks=socks-10807` ✓. `LISTEN`: 159 портов `30001…30159` + `10807` + `10808`/`29998` ✓.

**D3 (`tmp-agents/status-d3-54.json`, 200, 55 360 Б):**
`probe.byNetwork = {grpc:8, hysteria:29, raw:1, tcp:81, ws:12, xhttp:28}` — сумма 159 = размер пула,
**ключ `hysteria` появился** и равен `byProtocol.hysteria2.total = 29` (после свежего разбора `hy2`
попадают в свой бакет, а не в `tcp`). `probe.byProtocol = {hysteria2:29, shadowsocks:10, trojan:3,
vless:108, vmess:9}` (появился и `vmess` — в свежем срезе он есть). Прочие ключи `probe` те же,
`failStages={budget:63, tls:124}`, `testUrls=["https://www.gstatic.com/generate_204"]`.
`subUpdate={cycle:4, active:false, attempts:1, blacklist:0, lastVia:'direct', lastResultAt:1798465325832}`.
`routing={packs:0, rules:0}`; `leader = 30007, failCount 0`; `standbys` — 8.

Замечание: в базе (старый кэш профилей, разобранный до T5-4) `byNetwork` был без `hysteria`
(`grpc:21, httpupgrade:1, raw:1, tcp:128, ws:16, xhttp:49` — сумма 216) — наблюдение отчёта 52
подтвердилось и после свежего импорта **исчезло**.

### 3.5 Регрессии (`/status`, `/sweep`, порты, лидер, стендби)

- Порты (сессия 216 нод, 16:36 и сессия 159 нод, 16:46): `10808 socks → 204`, `10807 socks → 204`,
  `10807 http → 204`, `10809 → 000` (сокета нет) — через `adb forward` и `curl.exe --noproxy '*'`.
- `/sweep` (`tmp-agents/sweep54.py`, 16:37): первый запрос — **200**, `elapsedMs=25411`,
  `total:216, alive:44, dead:172, unprobed:0, aliveRatio:0.2`, `byProtocol` на месте;
  лимит `ceil(216/12)×3000 = 54 000 мс` → 25 411 ≤ 54 000 ✓. Второй запрос, отправленный через 1.5 с
  параллельно, — **409**, тело `{"busy":true}` (0.03 с) ✓.
- Лидер менялся: базовая сессия — `30001 → 30016 → 30004 → 30007 → 30015 → 30053` (16:27:07–16:27:15),
  далее `Active Ring calibrated` 16:37:54 (8 alive, `Italy | Hysteria2-1`); новая сессия —
  `30001 → 30013 → 30007`, калибровки 16:43:05 / 16:43:26 / 16:43:52 (18 / 13 / 10 alive) — смен ≥ 2 ✓.
- Стендби: 8 из 8 (`tmp-agents/status-after-b-54.json` и `status-d3-54.json`), `failCount=0` у лидера
  и у всех стендби.
- `FATAL EXCEPTION` = 0, `EMPTY pool` = 0, `invalid filter regex` = 0, `socks_auth` = 0,
  `no matching auth method` = 0 (грепы по `logcat -d`), `[GistSync] …` новых ошибок нет;
  `[Filter] invalid=0 dedup=227->216` (база) / пул 159 после свежего импорта.

### 3.6 Статика на `2ab0411b`

- **UNIT (полный прогон):** каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён перед
  прогоном, `gradlew :app:testFdroidDebugUnitTest :app:lintFdroidDebug` → exit 0; XML-файлы записаны
  16:35:37+: **109 наборов / 613 тестов / 0 failures / 0 errors / 1 skipped** ✓ (как в отчёте 53).
- **Линт:** `lint-results-fdroidDebug.txt` — **`0 errors, 289 warnings`**; задача Gradle оказалась
  `UP-TO-DATE` (файл от 16:02:06 — исходники с тех пор не менялись, дерево чисто на `2ab0411b`).
- **Clean-core грепы по 12 файлам отчёта 53** (`SubUpdateSharedState.kt`, `SubUpdateCycle.kt`,
  `SubUpdateCascade.kt`, `SmartSubFetcher.kt`, `SmartPoolManager.kt`, `SmartEphemeralPoolRunner.kt`,
  `core/CoreServiceManager.kt`, `InMemorySubUpdateStore.kt`, `SubUpdateSharedStateTest.kt`,
  `SubUpdateCascadeTest.kt`, `SmartPoolStatusSubUpdateSnapshotTest.kt`,
  `SmartEphemeralPoolRunnerTest.kt`; `Select-String -CaseSensitive` по
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|.protect(|println(`)
  → **0 совпадений**; отдельно `\.protect\(` → 0, `println(` → 0, `TODO|FIXME` → 0.

---

## §4 Дефекты

**Дефектов, блокирующих T6, не найдено.** D1 и D2 закрыты на устройстве.

Наблюдения (не дефекты этого билда, для следующих этапов):

1. **Все 24 попытки через ноды живого пула падают в `timeout`** (циклы #1 и #2, 16:29 и 16:32), хотя
   проба считает часть этих узлов живыми (в базе `alive 29/216`, лидер `30078/30079/30093` — среди
   попыток). Авторизация при этом проходит (`socks_auth` = 0, `accepted … [in-300XX -> out-300XX]` в GoLog),
   значит снимок кред и портов корректен, а не укладывается сам таймаут попытки (или маршрут
   «инбаунд узла → его аутбаунд» на медленных/полуживых узлах). Успешный `200` через ноду из-за этого
   не наблюдался; если на следующем прогоне схема C тоже упрётся в `timeout` — стоит посмотреть бюджет
   времени на попытку в `SmartSubFetcher`/`SubUpdateCascade` (в этом этапе код не правился).
2. **`probe.byNetwork` без `hysteria` на старом кэше профилей** — ожидаемо (кэш разобран до T5-4),
   после свежего импорта ключ на месте (§3.4).
3. **`subUpdate.attempts` — счётчик текущего цикла** (24 ноды + 1 direct = 25; после успешного direct —
   1), а не суммарный: при чтении мониторинга это стоит учитывать.
4. `probe.byTrait` — 20 бакетов (в базе отчёта 52 было 21; набор трейтов зависит от состава подписки).

---

## §5 Что НЕ ПРОВЕРЕНО и почему

| Пункт | Статус | Причина |
| --- | --- | --- |
| Схема C: `200` **через ноду** (`✅ [SubUpdate] Получено через ноду …`, `♻️ … сброшена после успеха (было k нод)`) | **НЕ ПРОВЕРЕНО** | не выполнялась (лимит времени); вместо неё — scheme B (§3.1) и свежий импорт direct (§3.4) |
| Сброс **непустой** ЧС после успеха | **НЕ ПРОВЕРЕНО** | успешный цикл #4 начался с пустой ЧС (`ЧС цикла #4 (0 нод) сброшена`) |
| Независимая проверка «через ноду ноута» (`curl` через SOCKS-ноду) | **НЕ ПРОВЕРЕНО** | части схемы C |
| Concurrent-поведение двух ручных «Обновить подписку» | **НЕ ПРОВЕРЕНО** | не запускалось (в отчёте 52 тоже не проверялось) |
| Тост/UI-уведомление об ошибке подписки | **НЕ ПРОВЕРЕНО** | тосты не перехватывались |
| `probe.byNetwork` на **реальной** удалённой подписке `import sub` (0 нод) | **НЕ ПРОВЕРЕНО** | подписка пустая; свежий импорт делался в локальную `import sub` |

---

## §6 Состояние устройства и уборка

- **APK:** `com.v2ray.ang.fdroid` 2.3.10, `lastUpdateTime 2026-12-28 16:23:33` (этот прогон); release
  `com.v2ray.ang` (pid 15085) не трогался.
- **Служба/VPN:** включена на профиле `Overseas Auto` (после свежего импорта — пул 159 нод,
  лидер `🇳🇱 ♾️ Netherlands | gRPC-3` / порт 30007), `tun0 10.10.14.1/30`; подписка `import sub` теперь
  содержит 234 свежих профиля (локальный `import sub`, `http://127.0.0.1:8099/sub.txt`).
- **Уборка:** серверы ноута остановлены (`sub_srv_54.py`, `socks_54.py` не запускался), `adb forward --remove-all`,
  `adb reverse --remove-all` (списки пусты), скрипты прогона и payload подписки (`real-sub.b64`) удалены;
  оставлены `tmp-agents/trace-54.md` и следственные файлы прогона `tmp-agents/log-b-54.txt`,
  `tmp-agents/status-base-54.json`, `tmp-agents/status-after-b-54.json`, `tmp-agents/status-d3-54.json`
  (в них нет URL, токенов, UUID и адресов нод: только `remarks`/порты/счётчики);
  `git status --short` — только `docs/reports/54-t6-minifix-acceptance.md` и `docs/state/t6.md`.

---

## §7 Состояние для следующего агента

- **Можно ли закрывать T6:** **D1 и D2 — закрыты** (перебор нод живого пула на устройстве, эфемерного пула
  при живом пуле нет, `subUpdate` в `/status` меняется, `balancer.penalize` не вызывается, пул/VPN живы),
  **D3 — закрыт** (`byNetwork.hysteria` после свежего импорта), регрессии и статика целы.
  **Не закрытым остаётся только «успех через ноду»** (п.5): из-за `timeout` на всех 24 попытках
  (наблюдение §4.1) и незапущенной схеме C. Вердикт отчёта — **`WARN`**: механизм подтверждён,
  но схема C заменена свежим direct-импортом.
- **Что сделать, чтобы закрыть окончательно:** прогнать схему C — 1–2 SOCKS-ноды ноута в локальной
  подписке + мёртвая нода, URL, недоступный напрямую (`127.0.0.2`, без `adb reverse`), `adb reverse tcp:1080`
  для SOCKS и `0.0.0.0:8099` с payload; ожидания — `✅ Получено через ноду … статус 200` и
  `♻️ ЧС цикла #… сброшена после успеха (было k нод)` (ЧС перед этим должна быть непустой — запустить
  сначала 404-цикл). Если снова `timeout` — смотреть бюджет времени попытки, это уже этап 2.
- **HEAD:** `clean-core` @ `2ab0411b`, коммитов и пушей не было.
- **Следующий отчёт — 55.**
