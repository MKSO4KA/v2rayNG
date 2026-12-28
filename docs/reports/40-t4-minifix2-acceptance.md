# 40 — T4, этап 3 (повторная приёмка мини-фикса №2: D3-2 / D4-остаток / N1 на `ca8fcf7`)

Повторная приёмка **мини-фикса этапа 2 (отчёт 39)** на реальном устройстве `ca8fcf7` (RMX2063, Android 11)
**внутри установленного приложения** `com.v2ray.ang.fdroid` (debug, `2.3.10`). Ветка `clean-core`, HEAD
`965dcf57`, дерево на входе чистое. **Код не правился, коммитов/пушей нет** — только чтение, сборка,
установка, прогоны на устройстве и этот отчёт. Trace: `tmp-agents/trace-40.md`.
Порог Q5: `aliveRatio ≥ 0.85` — норма, `0.5…0.85` — частично/WARN, `< 0.5` — FAIL.
Время устройства = UTC+3 (в отчёте времена — как в `logcat`/`/status`, MSK).

---

## 1. Подготовка

### 1.1 Сборка и установка (п. 1 чек-листа)

| Шаг | Команда | Результат |
|---|---|---|
| Сборка | `.\gradlew.bat :app:assembleFdroidDebug --console=plain` (`ANDROID_HOME=E:\Android\Sdk`) | **`BUILD SUCCESSFUL in 29s`** (41 задач: 2 выполнено, 39 up-to-date; `compileFdroidDebugKotlin UP-TO-DATE` — исходники `965dcf57` уже скомпилированы, `packageFdroidDebug` выполнен) |
| APK | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 33 342 722 байт |
| Установка | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | **`Success`** |
| Проверка | `adb shell dumpsys package com.v2ray.ang.fdroid` | **`lastUpdateTime=2026-12-28 06:10:59`** (было `04:56:20` — APK отчёта 38), `versionName=2.3.10` |

После переустановки VPN был не поднят (`tun0` отсутствовал), данные (MMKV, группы, профиль `Overseas Auto`)
сохранились — служба запущена заново через UI.

### 1.2 Свежая подписка и локальный сервер (тестовая база — одна подписка `import sub`)

- Свежий срез: `C:\Python314\python.exe tmp-agents\check_real_sub.py` → `http 200`, `content-encoding: gzip`,
  `node lines: 290`, схемы `vless 228 · hysteria2 39 · ss 16 · trojan 4 · vmess 1` + 2 служебные строки
  (`#profile-title`, `#announce`), `unique hosts: 222` (только счётчики; URL подписки — `<redacted>`).
- Из `tmp-agents/real-sub.b64` декодирован `tmp-agents/subserve/sub.txt` (119 934 байта, 290 непустых строк),
  поднят `python -m http.server 8099 --bind 127.0.0.1`, сделан `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`.
- Обновление выполнено **в приложении**: меню навигации → «Группы» → кнопка «Обновить подписки» → диалог
  «Обновить подписку» → «ОК». Лог (`adb logcat -d -s SmartPool:*`, URL заменён на `<redacted>`):

```
12-28 06:15:15.077  3680  3846 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <redacted>)
12-28 06:15:15.565  3680  3846 I SmartPool: 📋 [Sub] lines=1 uri=0 parsed=0 failed=0 schemes=
12-28 06:15:15.566  3680  3846 I SmartPool: 📋 [Подписка] Распарсено 0 узлов для группы 'import sub'
12-28 06:15:15.567  3680  3846 I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <redacted localhost:8099>)
12-28 06:15:16.470  3680  3846 I SmartPool: 📋 [Sub] lines=290 uri=288 parsed=288 failed=0 schemes=vless:228,trojan:4,ss:16,vmess:1,hysteria2:39
12-28 06:15:16.470  3680  3846 I SmartPool: 📋 [Подписка] Распарсено 288 узлов для группы 'import sub'
12-28 06:15:16.686  3680  3846 I SmartPool: ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: 40ff278c26, Новый: 7558fef517...
```

    `parsed == uri` (288 == 288), `failed == 0`, одна строка `📋 [Sub]` на подписку, секретов в строке нет
    (только числа и имена схем) — D1 отчёта 38 воспроизведён на новом срезе (288 узлов).
- Реальная подписка `import sub` без mimicry-токена даёт 0 нод и строку фолбэка `lines=1 uri=0 parsed=0
  failed=0 schemes=` — штатно (как в отчёте 38).

### 1.3 Старт пула (п. 2 чек-листа)

Кнопка «Запустить службу» в приложении (профиль `Overseas Auto`, VPN поднят, `tun0`). Logcat:

```
06:16:11.569 SmartPool: [Filter] invalid=0 dedup=227->212
06:16:11.569 SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=288 cand=212
06:16:11.569 SmartPool: building multi-inbound config for 'Overseas Auto', found 212 nodes (limit: 256)
06:16:11.579 SmartPool: [Filter] invalid=0 dedup=212->212
06:16:11.912 SmartPool: built multi-inbound config: nodes=212, inbounds=213, outbounds=215, rules=215, directSocks=socks-10807 in 335,2 ms
06:16:12.014 SmartPool: starting session for 'Overseas Auto', pool size: 212, portLimit: 256
06:16:12.124 SmartPool: active leader → '🇳🇱 ♾️ Netherlands | TCP-1' (127.0.0.1:30001)
06:16:12.132 SmartPoolDispatcher listening on 127.0.0.1:10808
06:16:12.282 SmartPool: prober started (interval: 20s, tolerance: 30.0ms)
06:16:12.287 SmartPoolStatusServer listening on 127.0.0.1:29998
06:16:12.914 ⚡ [FastStart] Первый ответивший Лидер: '🇫🇮 ♾️ Finland | TCP-2' (252ms, порт: 30018)
06:16:13.995 SmartPool: active leader → '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-1' (127.0.0.1:30009)
06:16:14.005 SmartPool: Active Ring calibrated, 15 alive. Leader: '… Hysteria2-1' (189ms)
06:16:28.402 SmartPool: 📊 [Sweep] total=212 alive=185 dead=27 unprobed=0 aliveRatio=0.87 elapsedMs=14379 byProtocol=hysteria2:37/37,shadowsocks:10/10,trojan:3/3,vless:135/162
06:16:35.222 SmartPool: active leader → '🇫🇮 🎮 ♾️ Finland | Hysteria2-3' (127.0.0.1:30028)
```

**Initial sweep:** `total=212 alive=185 dead=27 unprobed=0 aliveRatio=0.87 elapsedMs=14379`.
Граница `ceil(212/12) × 2500 = 45 000` мс — обмер уложился в 3,1 раза. `unprobed = 0` (все ноды обмерены).

---

## 2. Вердикты по чек-листу

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Сборка / установка / свежий APK | **ПОДТВЕРЖДЕНО** | §1.1: `BUILD SUCCESSFUL in 29s`, `install -r Success`, `lastUpdateTime=2026-12-28 06:10:59` (было `04:56:20`), `versionName=2.3.10` |
| 2 | Подписка обновлена, пул стартовал, initial sweep | **ПОДТВЕРЖДЕНО** | §1.2–1.3: `📋 [Sub] lines=290 uri=288 parsed=288 failed=0 …`, `raw=288 cand=212`, `[Filter] invalid=0 dedup=227->212`, `nodes=212, inbounds=213, outbounds=215, rules=215`, `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`, `📊 [Sweep] … alive=185/212 aliveRatio=0.87 elapsedMs=14379` |
| 3 | **D4-остаток:** `probe.aliveRatio` не рушится после старта (10 минут `/status` без ручного `/sweep`) | **ПОДТВЕРЖДЕНО** | §3.1: 11 точек за 10 минут (06:17:17 → 06:27:17): `aliveRatio` **0.87…0.88** на всех точках (`alive` 184…187, `dead` 25…28, `unprobed=0`, `probed=212`). Падения до 0.43/0.35/0.11 (отчёт 38) **нет** |
| 4 | **N1:** `lastProbeOk` в `leader`/`standbys`/`stash`/`cold`; правило «`latencyMs=-1` только при `probed=false` или `lastProbeOk=false`»; старые ключи и порядок | **ПОДТВЕРЖДЕНО** | §3.4: `lastProbeOk` — последний ключ во всех четырёх секциях (`cold[]` 203/203 и 192/192, `stash[]` 11/11, `standbys[]` 8/8, `leader`), порядок старых ключей совпадает с отчётом 38; нарушений (`latencyMs=-1` ∧ `probed=true` ∧ `lastProbeOk=true`) — **0** на всех 12 снимках |
| 5 | **D3-2:** ручной `GET /sweep` ≤ ~54 000 мс при 212 нодах, HTTP 200, `aliveRatio` | **ПОДТВЕРЖДЕНО** | §3.2: `elapsedMs` = **15 898 / 15 486 / 15 284** мс (три обмера), HTTP 200, `curl time_total` 15,93 / 15,50 с; граница `ceil(212/12)×3000 = 54 000` мс — уложился в 3,4 раза. Было 162 314 мс (отчёт 38) → ускорение ×10,2. `aliveRatio` 0.80 / 0.81 / 0.79. Лидер/стендби не менялись (порт 30028 до и после, стендби 8/8) |
| 6 | Single-flight `/sweep` → 409 `{"busy":true}` | **ПОДТВЕРЖДЕНО** | §3.3: второй `GET /sweep` через 3 с после старта первого → **HTTP 409, тело `{"busy":true}`, `time_total=0.017` с**, пока первый обмер шёл (`elapsedMs=15284`) |
| 7 | Регрессии SP-1/F4/T1/T3: инварианты, порты, сеть, geoip, «не только лидер», 0 фаталов | **ПОДТВЕРЖДЕНО** | §3.5: `nodes == cand` (212), `rules = cand + 3` (215) при `packs=0`, LISTEN 217 = 212 пула (`30001…30212` без пропусков) + `10807/10808/29998` + `8099` (reverse) + `39645`; `10808 socks → 204`, `10807 socks → 204`, `10807 http → 204`; geoip `10808 = FI`, `10807 = RU`, direct = `FI`; лидер менялся между 4 портами (`30001 → 30018 → 30009 → 30028`), стендби 8/8 с реальными `latencyMs` 140…202, Active Ring 15 → 23 → 9; `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0 |
| 8 | Статика: тесты / линт / clean-core | **ПОДТВЕРЖДЕНО** | §3.6 |
| 9 | Уборка | **ПОДТВЕРЖДЕНО** | §6 |

---

## 3. Факты

### 3.1 Динамика `probe.aliveRatio` — 10 минут `/status` каждые 60 с **без ручного `/sweep`**

Пул: 212 нод, `raw=288 cand=212`, профиль `Overseas Auto`, initial sweep в 06:16:28 дал `alive=185/212
ratio=0.87`. Далее — только `GET http://127.0.0.1:29998/status` (через `adb forward tcp:29998`), 11 точек:

| # | Время (MSK) | `probe.alive` | `dead` | `unprobed` | `probed` | `aliveRatio` | лидер (порт) | стендби | `stash` |
|---|---|---|---|---|---|---|---|---|---|
| 0 | 06:17:17 | 186 | 26 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 1 | 06:18:17 | 186 | 26 | 0 | 212 | **0.88** | 30028 | 8 | 1 |
| 2 | 06:19:17 | 187 | 25 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 3 | 06:20:17 | 187 | 25 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 4 | 06:21:17 | 187 | 25 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 5 | 06:22:17 | 186 | 26 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 6 | 06:23:17 | 185 | 27 | 0 | 212 | **0.87** | 30028 | 8 | 4 |
| 7 | 06:24:17 | 187 | 25 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 8 | 06:25:17 | 187 | 25 | 0 | 212 | **0.88** | 30028 | 8 | 0 |
| 9 | 06:26:17 | 186 | 26 | 0 | 212 | **0.88** | 30028 | 8 | 11 |
| 10 | 06:27:17 | 184 | 28 | 0 | 212 | **0.87** | 30028 | 8 | 0 |

- **Падения нет:** `aliveRatio` держится **0.87–0.88** все 10 минут (дрейф ±0.01 = ±2 ноды), `unprobed = 0`
  во всех точках. Для сравнения, отчёт 38 на том же стенде: 0.80 (initial) → **0.43 → 0.35 → 0.11**.
  Правка D4-остатка (`markProbe` только при `rtt > 0`, `SmartPoolRecruiter.kt:130`) на устройстве
  подтверждена: cutoff-таймаут рекрутёра больше не переводит ноды в `lastProbeOk=false`.
- Рекрутёр при этом работает: `📦 [Recruiter] Добавлена в Тёплый пул: … (…ms, всего в буфере: N/23)` идёт
  постоянно (в логе старта — 14 записей за первые 25 с, `worstStandbyRTT` 192…462), но в `probe` это
  больше не отражается: число `dead` меняется только от честных проб.
- Точки 6 и 9: `stash` 4 и 11 — тёплый пул наполняется (`stashSize` = 4/11), из `cold[]` эти ноды уходят
  (199 и 192 вместо 203) — N1 виден и на `stash[]` (§3.4).

### 3.2 Ручной `GET /sweep` (D3-2)

Граница для 212 нод: `ceil(212 / SWEEP_CONCURRENCY=12) × SWEEP_TIMEOUT_MS=3000 = 18 × 3000 = 54 000` мс
(«`N/12 × 3 с`» ≈ 53 000). Три обмера подряд (паузы ~30–60 с), `curl.exe -m 200`:

| Обмер | Время (MSK) | HTTP | `elapsedMs` | `curl time_total` | `alive` / `dead` / `unprobed` | `aliveRatio` | Граница 54 000 |
|---|---|---|---|---|---|---|---|
| #1 | ~06:28:0x | 200 | **15 898** | 15,929 с | 170 / 42 / 0 | **0.80** | уложился в 3,4 раза |
| #2 | ~06:28:4x | 200 | **15 486** | 15,505 с | 172 / 40 / 0 | **0.81** | то же |
| #3 | 06:31:11 | 200 | **15 284** | — (лог) | 167 / 45 / 0 | **0.79** | то же |

Дословно из `logcat` (обмер #3) и из тела `GET /sweep` (обмер #1):

```
12-28 06:31:11.593  4785  6930 I SmartPool: 📊 [Sweep] total=212 alive=167 dead=45 unprobed=0 aliveRatio=0.79 elapsedMs=15284 byProtocol=hysteria2:35/37,shadowsocks:10/10,trojan:3/3,vless:119/162

{"elapsedMs":15898,"total":212,"alive":170,"dead":42,"unprobed":0,"aliveRatio":0.8,
 "byProtocol":{"vless":{"total":162,"probed":162,"alive":122,"dead":40,"unprobed":0,"aliveRatio":0.75},
               "hysteria2":{"…"alive":35,"dead":2,"aliveRatio":0.95},"shadowsocks":{"…":1.0},"trojan":{"…":1.0}},
 "byNetwork":{"grpc":{"total":19,"alive":12,"dead":7,"aliveRatio":0.63},"tcp":{"total":127,"alive":104,"dead":23,"aliveRatio":0.82},
              "ws":{"total":15,"alive":11,"dead":4,"aliveRatio":0.73},"xhttp":{"total":49,"alive":41,"dead":8,"aliveRatio":0.84},
              "httpupgrade":{"total":1,"alive":1},"raw":{"total":1,"alive":1}},
 "deadByProtocol":{"hysteria2":2,"shadowsocks":0,"trojan":0,"vless":40}}
```

- **D3-2 закрыт на устройстве:** 162 314 мс (отчёт 38) → **15 284…15 898** мс, т.е. ×10,2 быстрее и в 3,4 раза
  ниже границы; средняя на ноду 15 500 / 212 = **73 мс** (было 773 мс — фактическая параллельность 1).
  Параллельность 12 подтверждается и арифметикой: 212 нод / 12 = 18 волн × ~0,85 с.
- Ответ пришёл за 15,9 с; тело валидно (`elapsedMs/total/alive/dead/unprobed/aliveRatio/byProtocol/
  byNetwork/deadByProtocol`), все группы `byProtocol/byNetwork` теперь содержат `probed/dead/unprobed/aliveRatio`.
- **Лидер и стендби ручным `/sweep` не переключаются:** до обмера #1 `/status` (06:27:17): лидер порт 30028
  (`latencyMs=152`), стендби 8; после #1 (06:28:11): лидер порт **30028** (`latencyMs=167`), стендби 8;
  после всех трёх — в логе `Active Ring calibrated, 9 alive. Leader: '… Finland | Hysteria2-3'`, `/status`
  в 06:31–06:32: тот же лидер.
- Разрыв между честным initial sweep (0.87, таймаут 2500) и честным ручным `/sweep` (0.79…0.81, таймаут 3000)
  составляет 0.06–0.08; он **не связан с правкой** (оба обмера — полноценные пробы с 2,5–3 с), это
  «мигание»/ротация части нод (см. §4, наблюдение O1 и оговорку отчёта 39 §2.2).

### 3.3 Single-flight `/sweep`

```
(1) Start-Process: curl -s -m 200 http://127.0.0.1:29998/sweep   →  HTTP 200, elapsedMs=15284  (обмер #3)
(2) через 3 с:     curl -s -m 40 -w 'HTTP=%{http_code} t=%{time_total}' http://127.0.0.1:29998/sweep
                   →  тело {"busy":true}  HTTP=409  t=0.017017   (wall 0.047 с)
```

- **HTTP 409 `{"busy":true}` за 17 мс**, пока первый обмер шёл. Поведение совпадает с отчётом 38.
- Честная оговорка: первая попытка поймать 409 (`run_command` с фоновым `curl` + передний `curl -m 15`)
  дала `HTTP=000` через 15,01 с — фоновый `curl` стартовал позже переднего, поэтому передний сам оказался
  первичным обмером и не дождался ответа за свой `-m 15` (сервер дописал ответ в 15,5 с). Это артефакт
  тайминга моей обвязки, а не сервера; контролируемый тест `Start-Process` выше дал 409 за 17 мс.

### 3.4 N1 — `lastProbeOk` и правило `latencyMs = -1`

Снимок 06:26:17 (12-й по счёту, `status-40-09.json`) — дословные ключи в порядке следования:

| Секция | Ключи (порядок как в JSON) | `lastProbeOk` |
|---|---|---|
| `leader` | `remarks, port, latencyMs, failCount, protocol, server, isAvailable, lastProbeOk` | `true` (порт 30028) |
| `standbys[]` (8) | `remarks, port, latencyMs, failCount, protocol, server, isAvailable, lastProbeOk` | `true` × 8 |
| `stash[]` (11) | `remarks, port, latencyMs, protocol, lastProbeOk` | `true` × 11 |
| `cold[]` (192) | `remarks, port, latencyMs, failCount, protocol, server, isAvailable, cooldownRemainingSec, probed, probeCount, lastProbeAt, lastProbeOk` | `true`/`false` — присутствует в **192/192** |

- Старые ключи и их порядок **не изменились** (сверено с `cold[]`-ключами отчёта 38 §3.8:
  `port, latencyMs, probeCount, probed, lastProbeAt, failCount, cooldownRemainingSec, isAvailable, protocol,
  remarks, server`); `lastProbeOk` добавлен **последним** во всех четырёх секциях (по множеству последних
  ключей `cold[]`: `{'lastProbeOk'}`).
- **Правило «`latencyMs = -1` только при `probed=false` или `lastProbeOk=false`»** проверено прямо по полю
  `lastProbeOk` на всех 12 снимках (`/status` 11 точек + после обмера #1):

| Снимок | `cold[]` | `latencyMs = -1` | из них `lastProbeOk=false` | из них `probed=false` | нарушений (`-1` ∧ `probed` ∧ `lastProbeOk`) |
|---|---|---|---|---|---|
| 06:17:17 | 203 | 15 | 15 | 0 | **0** |
| 06:26:17 | 192 | 19 | 19 | 0 | **0** |
| 06:27:17 | 203 | 19 | 19 | 0 | **0** |

  (все 11 точек цикла опроса — по строке «violations=0» в выводе `poll40.py`, поле
  `cold_no_lastProbeOk=0` на каждой точке). `probed=false` в `cold[]` — 0 (initial sweep обмерил все 212),
  `leader.latencyMs = -1` при `lastProbeOk=true` — не встречается.
- `probe` (`SmartPoolProbeStats.summary`) не менялся: `total, probed, unprobed, alive, dead, aliveRatio,
  byProtocol{total,probed,alive,dead,unprobed,aliveRatio}, byNetwork{…}` — `alive` по-прежнему равен
  `count { probeCount > 0 && lastProbeOk }` (`SmartPoolProber.kt:527`).

### 3.5 Регрессии SP-1 / F4 / T1 / T3

| Проверка | Результат |
|---|---|
| `raw / cand / nodes` | `raw=288 cand=212`, `nodes=212` → **`nodes == cand`**; `[Filter] invalid=0 dedup=227->212` (после regex), затем `dedup=212->212` |
| `rules = cand + 3` при `packs=0` | `built multi-inbound config: nodes=212, inbounds=213, outbounds=215, rules=215` → **215 = 212 + 3**; `routing={"packs":0,"rules":0}` в `/status` и `packs: 0, rules: 0` в логе выбора паков |
| Порты LISTEN (`/proc/net/tcp` + `tcp6`, состояние `0A`) | **217** уникальных = **212** пула (`30001…30212`, пропусков **0**) + `10807`, `10808`, `29998` + `8099` (мой `adb reverse`) + `39645` (посторонний/эфемерный). `10807/10808/29998` — есть |
| `10808` → `https://www.gstatic.com/generate_204` | **204** (`curl --socks5-hostname`) |
| `10807` socks → `generate_204` | **204** |
| `10807` как HTTP-прокси → `generate_204` | **204** (`curl -x http://127.0.0.1:10807`) |
| geoip через `10808` / `10807` / напрямую (VPN) | **FI** / **RU** / **FI** — разные страны и IP (`ip-api.com/line`) |
| «Не только лидер» | лидер менялся между **4 портами**: `30001` (старт) → `30018` (FastStart, 252 мс) → `30009` (Active Ring, 189 мс) → `30028` (06:16:35, дальше держится 10+ минут, `latencyMs` 140…186). Стендби **8/8** с реальными `latencyMs` 140…202 мс (`worstStandbyRTT` 192…462). Active Ring: 15 → 23 → 9 alive, калибруется каждые ~21 с |
| Фаталы | `logcat -d` (SmartPool и полный): `FATAL EXCEPTION` **0**, `EMPTY pool` **0**, `invalid filter regex` **0** |
| `/status` | HTTP 200, валидный JSON, ключи `leader, standbys, stash, cold, recruiter, pool, memory, probe, routing`; `probe.probed == probe.total == 212`, `probe.unprobed == 0`; `pool.available=212, inCooldown=0`, `activeConnections` 1…7, `baselineLatencyMs` 219…272 |
| D5 (наблюдение отчёта 35/38) | прямой обход `3000X` извне в этом прогоне **не перепроверялся** (код не менялся, `in-3000X` те же) |

### 3.6 Статика (пересчитано самостоятельно)

- **Юнит-тесты:** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  → **`BUILD SUCCESSFUL`** (2m07s вместе с линтом). Счёт по
  `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (файлы перезаписаны 06:33:35):
  **84 набора / 452 теста / 0 failures / 0 errors / 1 skipped** — совпадает с базой отчёта 39 (84/452/0/0/1).
- **Линт:** `.\gradlew.bat :app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 11s`
  (`lintAnalyzeFdroidDebug`/`lintReportFdroidDebug` UP-TO-DATE — исходники с отчёта 39 не менялись,
  файл отчёта от 06:03:40). Последняя строка `app\build\reports\lint-results-fdroidDebug.txt`:
  **`0 errors, 296 warnings`** — ровно как в базе.
- **clean-core греп** по 6 файлам отчёта 39 (`smartpool/SmartPoolStatusServer.kt`, `smartpool/SmartPoolRecruiter.kt`,
  `test/.../SmartPoolProbeStatsTest.kt`, `test/.../SmartPoolStatusProbeSectionTest.kt`,
  `test/.../SmartPoolRecruiterLivenessTest.kt`, `test/.../SmartPoolSweepParallelTest.kt`):
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0** в каждом (итого **0**); `\.protect\(` → **0** в каждом (итого **0**).
- **Сборка:** `:app:assembleFdroidDebug` → `BUILD SUCCESSFUL in 29s` (§1.1), APK установлен на устройство.

---

## 4. Дефекты

**Дефектов не найдено.** Все три пункта мини-фикса №2 (D3-2, D4-остаток, N1) подтверждены на устройстве
внутри приложения. Открытых P1/P2 по T4 не осталось. Наблюдения (не дефекты кода):

- **O1 (наблюдение, не дефект) — разрыв двух честных обмеров 0.87 vs 0.79…0.81.** Initial sweep (таймаут
  2500 мс, 06:16:28) дал `alive=185/212 (0.87)`, ручные `/sweep` (таймаут 3000 мс, 06:28–06:31) —
  `170/212 (0.80)`, `172/212 (0.81)`, `167/212 (0.79)`; `/status` сразу после `/sweep` — 167/212 (0.79).
  С правкой D4-остатка это не связано (оба обмера — полноценные пробы 2,5–3 с, `probeCount` у всех 212 > 0,
  `unprobed = 0`): разница — реальное «мигание»/ротация части нод (срез обновлён за 12 минут до старта,
  `vless` 122–138 из 162, `ws` 0.67…0.73, `ws/xhttp/grpc` дают основной вклад в `dead`). В отчёте 38 тот же
  разрыв был 0.80 → 0.35, здесь он вчетверо меньше (0.87 → 0.79) и **без** последующего обвала.
- **O2 (наблюдение по обвязке, не дефект) — фоновая задача `run_command background:true` стартовала
  позже, чем я предполагал (на ~3–5 с), поэтому «передний» `curl -m 15` в первой попытке поймать 409 сам
  стал первичным обмером и получил `HTTP=000` по своему таймауту (сервер дописал ответ за 15,5 с).
  Контролируемый тест (`Start-Process` + пауза 3 с) дал 409 за 17 мс (§3.3).**
- **O3 (наблюдение) — `leader` менялся и после обмеров:** в 06:27–06:28 порт `30028`, в 06:33–06:35
  `/status` последнего снимка — порт **30027** (`latencyMs=140`), т.е. лидер продолжает переключаться
  и после ручных `/sweep` (обмер лидера не «замораживает»).
- **O4 (наблюдение, вопрос владельцу «~90 % живых») — не подтверждено:** максимум, что видел стенд —
  `aliveRatio` **0.88** (initial sweep 0.87, `/status` 0.87…0.88), ручной `/sweep` 0.79…0.81. По шкале Q5
  это «частично/WARN» (0.5…0.85) с заходом в норму на initial sweep; до 0.90 не дотягивает. Пороги Q5 и
  семантика `aliveRatio` не менялись; часть `dead` — реально не ответившие за 2,5–3 с ноды (`ws` 0.67,
  `grpc` 0.63, `xhttp` 0.84, `tcp` 0.84, `hysteria2` 0.95, `shadowsocks` 1.0, `trojan` 1.0).
- **D5 (наблюдение отчёта 35/38, P3)** — в этом прогоне не перепроверялся (код `in-3000X` не менялся).

---

## 5. Что НЕ ПРОВЕРЕНО и почему

1. **«~90 % живых» (Q5, формулировка владельца).** Максимум за прогон — `aliveRatio` 0.88; на ручном `/sweep`
   0.79…0.81. Это факт стенда/провайдера, а не предмет мини-фикса №2; пороги и формула `aliveRatio` не
   менялись.
2. **Длительная стабильность (30+ минут, несколько срезов подписки, автообновление подписки через 3600 с).**
   Лимит времени приёмки — 1 час; цикл опроса `/status` шёл 10 минут (§3.1). Автообновление подписки
   (`🚀 [AutoUpdater] Запущен цикл автообновления … интервал: 3600 сек.`) не дожидались.
3. **Реальная подписка с полным mimicry-набором через UI (`SubSettingActivity` не экспортирована).** Как и в
   отчёте 38: локальная подписка на 8099 дала штатную строку `📋 [Sub] lines=290 uri=288 parsed=288 failed=0`,
   реальная подписка без токена даёт 0 нод (строка фолбэка) — штатно.
4. **Поведение при `probed=false` в `cold[]`** — на устройстве не воспроизводимо после initial sweep
   (`unprobed = 0`, `probed=false` в `cold[]` — 0 во всех снимках); ветка правила проверена по полю
   `lastProbeOk=false` (15–19 нод) и юнит-тестами `SmartPoolStatusProbeSectionTest`
   (`cold2`/`cold3` с `probed=false` → `lastProbeOk=false`).
5. **D5 (прямой обход inbound'ов `3000X` извне) и регрессии T3-паков (выбор паков) — не перепроверялись:**
   код вне рамок мини-фикса №2 не менялся, `routing={"packs":0,"rules":0}` зафиксировано.
6. **Ядро (`libv2ray.aar`, `hev-socks5-tunnel`)** — не пересобиралось ни на этапе 2, ни здесь (Kotlin-only
   правка); сетевая проверка 204/geoip выполнена на этом же ядре.

---

## 6. Итоговое состояние устройства и уборка

- **Приложение `com.v2ray.ang.fdroid`** (debug, `2.3.10`, APK этого этапа `lastUpdateTime=2026-12-28 06:10:59`)
  — **установлено, оставлено установленным**; release `com.v2ray.ang` не трогался.
- **VPN активен** (`tun0` поднят, `10.10.14.1/30`), профиль **`Overseas Auto`**, пул **212 нод**
  (`raw=288 cand=212`, `nodes=212, inbounds=213, outbounds=215, rules=215`, `packs=0, rules=0`), срез подписки
  от 06:15 (290 строк, 288 нод: vless 228 · hysteria2 39 · ss 16 · trojan 4 · vmess 1).
- Последний снимок `/status` (~06:35): `probe alive=167 dead=45 unprobed=0 total=212 aliveRatio=0.79`,
  лидер порт **30027** (`latencyMs=140`, `lastProbeOk=true`), стендби 8, `stash=0`, `cold=203`.
- Подписки: реальная `import sub` (0 нод — штатно) и локальная `import sub` (`http://127.0.0.1:8099/sub.txt`,
  288 нод в кэше; сервер остановлен, `adb reverse` снят — для повторного обновления нужен сервер на 8099 +
  `adb reverse`).
- **Уборка выполнена:** `python -m http.server 8099` остановлен (`background_stop`), `adb -s ca8fcf7 forward
  --remove-all` и `adb -s ca8fcf7 reverse --remove-all` (списки пусты), удалены временные файлы
  (`tmp-agents/worklog-40.md`, `ui.xml`, `ui40.py`, `poll40.py`, `inspect40.py`, `ports40.py`, `tcp4.txt`,
  `tcp6.txt`, `log40.txt`, `logall40.txt`, `final-status.json`, `sweep1.txt`, `sweep2.txt`, `sweep3.json`,
  `status-40-*.json`, `status-after-sweep1-*.json`, `real-sub.b64`, каталог `subserve/`); оставлен
  `tmp-agents/trace-40.md`. Коммитов и пушей нет, рабочее дерево чистое.

---

## 7. Состояние для следующего агента

- **D3-2 — ИСПРАВЛЕН И ПОДТВЕРЖДЁН:** `GET /sweep` на 212 нодах — **15 898 / 15 486 / 15 284 мс** (граница
  54 000), HTTP 200, `curl time_total` 15,9/15,5 с (было 162 314 мс, отчёт 38 → ×10,2). Single-flight:
  **HTTP 409 `{"busy":true}` за 17 мс**. Ручной обмер не переключает лидера/стендби (порт 30028 до и после,
  стендби 8/8).
- **D4-остаток — ИСПРАВЛЕН И ПОДТВЕРЖДЁН:** 10 минут `/status` каждые 60 с без ручного `/sweep`:
  `probe.aliveRatio` **0.87…0.88** на всех 11 точках, `unprobed=0`, `probed=212` (отчёт 38: 0.80 → 0.43 →
  0.35 → 0.11). Рекрутёр работает (`📦 [Recruiter]` идёт постоянно, `worstStandbyRTT` 192…462), но
  `probe` больше не рушится.
- **N1 — ПОДТВЕРЖДЁН:** `lastProbeOk` — последний ключ в `leader`, `standbys[]`, `stash[]`, `cold[]`; старые
  ключи и порядок не изменились; нарушений правила «`latencyMs = -1` только при `probed=false` или
  `lastProbeOk=false`» — **0** на всех 12 снимках (`-1` у 15–19 нод, все с `lastProbeOk=false`).
- **Регрессии SP-1/F4/T1/T3 — ПОДТВЕРЖДЕНЫ:** `nodes == cand` (212), `rules = cand + 3` (215), `packs=0`;
  LISTEN 217 = 212 (`30001…30212` без пропусков) + 10807/10808/29998 + 8099 + 39645; `10808/10807 socks/http →
  204`; geoip `10808 = FI`, `10807 = RU`, direct = `FI`; лидер менялся между 30001 → 30018 → 30009 → 30028
  (и далее 30027), стендби 8/8 (`latencyMs` 140…202), Active Ring 15 → 23 → 9; 0 `FATAL EXCEPTION`,
  0 `EMPTY pool`, 0 `invalid filter regex`.
- **Статика:** XML **84 / 452 / 0 / 0 / 1** (пересчитано), линт **`0 errors, 296 warnings`**, clean-core греп
  6 файлов **0 / 0**, `assembleFdroidDebug` **BUILD SUCCESSFUL**.
- **Вердикт по T4: ГОТОВО К ЗАКРЫТИЮ по D3-2 / D4-остатку / N1 и регрессиям** — все пункты чек-листа
  ПОДТВЕРЖДЕНЫ на устройстве внутри приложения. Открытым остаётся **только вопрос владельцу «~90 % живых»**:
  стенд даёт 0.87–0.88 (initial sweep и `/status` 10 минут) и 0.79–0.81 на ручном `/sweep` — это
  «частично/WARN» по Q5, не FAIL; вклад дают реально не ответившие за 2,5–3 с ноды (`ws` 0.67, `grpc` 0.63,
  `xhttp` 0.84, `tcp` 0.84, `hysteria2` 0.95, `shadowsocks` 1.0, `trojan` 1.0). Если владелец хочет ≥ 0.90 —
  это отдельная задача (поднимать `SWEEP_TIMEOUT_MS`/`INITIAL_SWEEP_TIMEOUT_MS`, обновлять подписку
  непосредственно перед замером, разбирать `ws/grpc`-ноды), а не дефект мини-фикса №2.
- **Что осталось владельцу:** решить, считать ли T4 закрытой при 0.87–0.88; при желании — отдельная задача
  на «~90 %». Коммит и пуш мини-фикса №2 (`965dcf57`) — за оркестратором; устройство оставлено с
  установленным debug-приложением и активным VPN (пул 212 нод, профиль `Overseas Auto`).
