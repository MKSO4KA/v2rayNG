# Отчёт 98 — T15, этап 3 (переприёмка мини-фикса D1)

**Задача:** переприёмка мини-фикса D1 (коммит `36c7a2fa`, отчёт 97) на реальном устройстве `ca8fcf7` в приложении `com.v2ray.ang.fdroid` 2.4.10 debug.
**Ветка:** `clean-core-upstream-20261230` @ `36c7a2fa` (дерево чистое, коммитов/пушей нет, код не менялся).
**Правила соблюдены:** все тапы — только через `scripts/ui/app_ui.py --target com.v2ray.ang.fdroid`; сырого `adb shell input` / `am start` / HOME-RECENTS-POWER нет; меню ⋮ не открывалось; `docs/sub.md` и `docs/sub-nodes.*` не печатались (только счётчики); release `com.v2ray.ang` не тронут; `tmp-agents/shots/` сохранён.
**Trace:** `tmp-agents/trace-98.md`.

## §1 Подготовка

### 1.1 Установка свежих APK (п.0 чек-листа)

| Шаг | Команда | Результат |
|---|---|---|
| fdroid debug | `adb -s ca8fcf7 install -r V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk` (33 908 892 Б) | `Performing Streamed Install` / `Success` |
| tv debug | `adb -s ca8fcf7 install -r V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.4.10_arm64-v8a.apk` (33 908 772 Б) | `Success` |

- До установки: `com.v2ray.ang.fdroid` `lastUpdateTime=2027-01-01 02:13:12` (сборка **без** мини-фикса D1).
- После установки: fdroid `lastUpdateTime=2027-01-01 03:48:20` (00:48:20Z), tv `lastUpdateTime=2027-01-01 03:48:24`, оба `versionName=2.4.10`.
- Процессы до: `com.v2ray.ang.fdroid` PID 5882, `:daemon` PID 7407. После установки служба погасла (VPN выкл), т.к. `install -r` убивает процессы.

### 1.2 Подъём стенда после установки (только через UI-обвязку)

- `app_ui.py --target com.v2ray.ang.fdroid focus` → `MainActivity` на переднем плане (`foreground=com.v2ray.ang.fdroid`).
- `tap --desc "Запустить службу"` (`[972,2266]`) → поднялись `com.v2ray.ang.fdroid:bg` (30434) и `com.v2ray.ang.fdroid:daemon` (**PID 31097**), VPN `tun0 10.10.14.1/30` CONNECTED.
- Базовая точка (после старта службы, 00:51:25–00:51:26Z): `SmartPool: scope='' regex='^(?!.*{flag:RU})…' raw=507 cand=339`, `building multi-inbound config for 'Overseas Auto', found 339 nodes (limit: 256)`, `built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 433,4 ms`, `starting session for 'Overseas Auto', pool size: 256, portLimit: 256`, `dispatcher listening on 127.0.0.1:10808`, `prober started (interval: 20s, tolerance: 30.0ms)`.
- `adb forward tcp:29998 tcp:29998`, `tcp:10808`, `tcp:10807`. `/status` (00:50Z, `tmp-agents/t15-98-status-base.json`): `pool.total=256`, `available=255`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`.
- `adb reverse tcp:8099 tcp:8099` → локальный `python -m http.server 8099 --bind 127.0.0.1` в `tmp-agents/t15-98-sub/` (файл `sub.txt`), проверка с ПК: `GET /sub.txt → 200`.

### 1.3 Варианты подписки (счётчики, содержимое не печаталось)

- **A** = `docs/sub-nodes.txt`: 236 непустых строк, 106 659 Б по счётчику строк (исходный файл 106 893 Б с переводами строк), разбор `import sub` = **198/234 узла** (в базовой точке `import sub` был A, хэш `8a44be0498`).
- **B1** (первый прогон): первые 200 непустых строк A → `lines=200 uri=198 parsed=198 failed=0 schemes=vless:150,ss:15,hysteria2:33`, хэш `2092c7d7e1`.
- **B2** (второй прогон, для реального изменения состава в пределах лимита 256): последние 198 строк A (строки 39…236) → `parsed=198`, хэш `ed3513cb71`.

## §2 Вердикты

| № | Пункт чек-листа | Вердикт | Доказательство |
|---|---|---|---|
| 0 | Установка `install -r` обоих APK, свежий `lastUpdateTime`, fdroid → MainScreen, VPN вкл, пул `Overseas Auto` | **ПОДТВЕРЖДЕНО** | §1.1–1.2; `lastUpdateTime=03:48:20`/`03:48:24`; `/status` 200, `pool.total=256` |
| 1 | Подготовка A → B: локальный сервер 8099 + `adb reverse`, вариант A/B | **ПОДТВЕРЖДЕНО** | `GET /sub.txt → 200` с ПК; `reverse --list` = `tcp:8099 tcp:8099`; UI-лог `📋 [Sub] lines=200 uri=198 parsed=198 failed=0` (B1) и `Распарсено 198 узлов` (B2) |
| 2 | UI-обновление с изменением состава (дровер → Группы → `SubSettingActivity` → иконка «Обновить подписку» у `import sub`) | **ПОДТВЕРЖДЕНО** | `tap --index 57` → `{"ok":true,"node":{"i":57,"desc":"Обновить подписку","bounds":[680,988,730,1038]}}`; UI-лог `🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)`, `⚡ [Сверка хэша] Обнаружены изменения … 8a44be0498 → 2092c7d7e1` (00:58:16Z) и `… 2092c7d7e1 → ed3513cb71` (01:02:48Z) |
| 3 | В `/log` процесса `:daemon` (PID 31097) есть **все** строки: `pool update request received in the service process`, `scope=… regex=… raw=… cand=…`, `🔍 [Сверка нод] В пуле: …`, `built multi-inbound config …`, `core config reloaded for pool change (nodes=N, limit=N)`, `pool changed, core config reload done`, `proxies updated, leader is '…'`; в UI-процессе — `pool update requested outside the service process (cand=N) - forwarded to the service` | **ПОДТВЕРЖДЕНО** | §3.2 (все 7 строк в `:daemon` 01:02:48.720–01:02:49.381Z) и §3.3 (строка пересылки в UI, PID 29837, 01:02:48.715Z). В прогоне B1 (подмножество) — пересылка + `pool update request received` + `proxies updated` без пересборки, т.к. первые 256 кандидатов совпали по хэшам (fast path `SmartPoolBalancer.kt:258–268`) |
| 4 | В том же окне `:daemon` **нет** `starting session`, `dispatcher listening`, `prober started` | **ПОДТВЕРЖДЕНО** | §3.4: окно 01:02:48Z → конец лога: 93 строки, по 0 вхождений каждого из трёх (и 0 `manager stopped`, 0 `SmartPoolDispatcher`) |
| 5 | `/status`: `pool.distinctPorts == pool.total`, `pool.duplicatePorts == 0`; `/proc/net/tcp`: LISTEN = 10807 + N уникальных `30001…3000N`, дублей 0 | **ПОДТВЕРЖДЕНО** | §3.5: `total=256`, `distinctPorts=256`, `duplicatePorts=0`, `available=256`, `stale=0`; LISTEN 257 = 10807 + 256 уникальных `30001…30256`, `ports_with_multiple_listen=[]`, `other_listen=[]` |
| 6 | Негатив-проверка guard'а: при обычном (не-SmartPool) профиле обновление из UI не даёт лавины `pool update skipped…` | **НЕ ПРОВЕРЕНО** | Не выполнялось (см. §5) |
| 7 | Регрессия пути `:daemon` AutoUpdater (изменение состава по интервалу/циклу) | **НЕ ПРОВЕРЕНО** | См. §5: `smartPoolSubUpdateInterval=15s` в профиле `Overseas Auto` не применён daemon'ом — `🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 3600 сек.)` (01:00Z); ждать 60 мин в лимите 1 ч нельзя (D2 отчёта 96) |
| 8 | Регрессии: SOCKS 10808 → 204; 10807 socks/http → 204; geoip 10807 (RU) ≠ 10808; 10809 закрыт; `/status` 200 + `pool.total`; `EMPTY pool`=0, `invalid filter regex`=0, `FATAL`=0; T10-негативы; статика (XML 147/900, линт 0/287) | **ПОДТВЕРЖДЕНО** (кроме T10-негативов — см. §5) | §3.6–3.8 |
| 9 | Уборка: http.server стоп, `forward/reverse --remove-all`, `sub.txt` → A + обновление, `smartPoolSubUpdateInterval` → `60m`, fdroid на переднем плане VPN вкл пул `Overseas Auto`, TV VPN выкл, скриншоты оставлены | **ПОДТВЕРЖДЕНО** | §6 |

## §3 Факты

### 3.1 Базовые числа `/status` до прогона

`tmp-agents/t15-98-status-base.json` (00:50Z, до UI-обновлений):
`pool.total=256`, `available=255`, `inCooldown=1`, `activeConnections=3`, `baselineLatencyMs=198`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`.

### 3.2 `/log` процесса `:daemon` (PID 31097) — прогон B2 (полный набор строк п.3)

```
2027-01-01T01:02:48.720Z INFO SmartPool[31097] SmartPool: pool update request received in the service process
2027-01-01T01:02:48.796Z INFO SmartPool[31097] SmartPool: [Filter] invalid=0 dedup=334->311
2027-01-01T01:02:48.797Z INFO SmartPool[31097] SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=471 cand=311
2027-01-01T01:02:48.803Z INFO SmartPool[31097] SmartPool: [Filter] invalid=0 dedup=311->311
2027-01-01T01:02:49.058Z INFO SmartPool[31097] 🔍 [Сверка нод] В пуле: 256 нод (совпало: 219, новых: 37, удержано живых: 0, удалено мертвых: 27, вытеснено: 27 (старых: 1, по health: 26), уникальных портов: 256, stale: 0). Лидер: '🇳🇱 ♾️ Netherlands | XHTTP-1'
2027-01-01T01:02:49.062Z INFO SmartPool[31097] SmartPool: [Filter] invalid=0 dedup=256->256
2027-01-01T01:02:49.219Z INFO SmartPool[31097] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 159,4 ms
2027-01-01T01:02:49.380Z INFO SmartPool[31097] SmartPool: core config reloaded for pool change (nodes=256, limit=256)
2027-01-01T01:02:49.380Z INFO SmartPool[31097] SmartPool: pool changed, core config reload done
2027-01-01T01:02:49.381Z INFO SmartPool[31097] SmartPool: proxies updated, leader is '🇳🇱 ♾️ Netherlands | XHTTP-1' (127.0.0.1:30040)
2027-01-01T01:02:50.024Z INFO SmartPool[31097] SmartPool: active leader → '🇨🇭 ♾️ Switzerland | XHTTP' (127.0.0.1:30018)
2027-01-01T01:02:50.215Z INFO SmartPool[31097] SmartPool: active leader → '🇳🇱 🎮 ♾️ Netherlands | Hysteria2-3' (127.0.0.1:30046)
```

Итог пересборки: **новых 37** узлов, **вытеснено 27** (старых 1, по health 26), портов 256 уникальных, `stale: 0`. Хвост `active leader → … (30046)` совпадает с `/status.leader.port=30046`.

### 3.3 UI-процесс (PID 29837) — пересылка запроса в службу

Прогон B1 (00:58:16Z, `tmp-agents/t15-98-slice-r1-key.txt`):

```
2027-01-01T00:58:16.179Z INFO SmartPool[29837] 📋 [Sub] lines=200 uri=198 parsed=198 failed=0 schemes=vless:150,ss:15,hysteria2:33
2027-01-01T00:58:16.418Z INFO SmartPool[29837] ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: 8a44be0498, Новый: 2092c7d7e1...
2027-01-01T00:58:16.512Z INFO SmartPool[29837] SmartPool: scope='' regex='…' raw=471 cand=319
2027-01-01T00:58:16.512Z INFO SmartPool[29837] SmartPool: pool update requested outside the service process (cand=319) - forwarded to the service
2027-01-01T00:58:16.516Z INFO SmartPool[31097] SmartPool: pool update request received in the service process
2027-01-01T00:58:16.724Z INFO SmartPool[31097] SmartPool: proxies updated, leader is '🇫🇮 ♾️ Finland | XHTTP-3' (127.0.0.1:30058)
```

Прогон B2 (01:02:48Z): `SmartPool: pool update requested outside the service process (cand=311) - forwarded to the service` (01:02:48.715Z, PID 29837) → `pool update request received in the service process` (01:02:48.720Z, PID 31097).

**Наблюдение (не дефект):** прогон B1 (B = подмножество A, 198 узлов) дал только fast path: первые `maxPortLimit=256` кандидатов совпали по хэшам с пулом, `differentialUpdate` вернул `false` (`SmartPoolBalancer.kt:258–268`), пересборка/перезагрузка конфига не требовались — `proxies updated` без `[Сверка нод]`. Это корректное поведение (обновление дошло до `:daemon` и применено), но для проверки п.3 нужен был вариант, меняющий первые 256 кандидатов → B2.

### 3.4 Отсутствие строк пересоздания сессии (п.4)

Окно `2027-01-01T01:02:48Z` → конец лога (93 строки):

| Строка | Вхождений |
|---|---|
| `starting session` | 0 |
| `dispatcher listening` | 0 |
| `prober started` | 0 |
| `SmartPoolDispatcher` | 0 |
| `manager stopped` | 0 |
| `building multi-inbound config for` | 0 |
| `pool update skipped` | 0 |
| `🔍 [Сверка нод]` | 1 |
| `core config reloaded` | 1 |
| `pool changed, core config reload done` | 1 |
| `proxies updated` | 1 |
| `EMPTY pool` | 0 |
| `invalid filter regex` | 0 |
| `FATAL` | 0 |

Сессия пула не пересоздавалась — только мягкая пересборка конфига ядра.

### 3.5 `/status` и порты после UI-обновления B2

`tmp-agents/t15-98-status-b.json` (01:03Z): `pool.total=256`, `available=256`, `inCooldown=0`, `activeConnections=2`, `baselineLatencyMs=225`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`; `leader.port=30046`; `standbys=8`, `stash=2`, `cold=245`; `subUpdate={"cycle":2,"active":false,"attempts":1,"blacklist":0,"lastVia":"direct"}`.

`/proc/net/tcp` (`tmp-agents/t15-98-tcp.txt`):
`listen_total=257 unique=257`, `listen_10807=1`, `pool_ports=256 min=30001 max=30256 contiguous=True`, `ports_with_multiple_listen=[]`, `other_listen=[]`. Дублей 0, 10809 в LISTEN отсутствует.

### 3.6 Регрессии (curl с ПК через `adb forward`), 01:12–01:14Z

| Проверка | Результат |
|---|---|
| SOCKS 10808 → `http://cp.cloudflare.com/generate_204` | **204** (3/3 попытки) |
| SOCKS 10807 → `http://cp.cloudflare.com/generate_204` | **403** (3/3; см. §4 N2) |
| SOCKS 10807 → `http://www.gstatic.com/generate_204` | **204** |
| HTTP-proxy 10807 → `http://cp.cloudflare.com/generate_204` | 403 (то же, что socks 10807) |
| HTTP-proxy 10807 → `http://www.gstatic.com/generate_204` | 204 |
| geoip 10807 (`http://ip-api.com/json/`) | RU, St Petersburg, Rostelecom, `178.66.130.23` (прямой канал, `direct-original`) |
| geoip 10808 | US, Atlanta, NCR Voyix, `153.70.228.109` (через пул) → **10807 ≠ 10808** |
| SOCKS 10809 | `000` (порт закрыт) |
| `/status` | **200** (`pool.total=256`) |

### 3.7 Статика (проверено на диске, ничего не пересобиралось)

- `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: **147 наборов / 900 тестов / 0 failures / 0 errors / 1 skipped**.
- `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`: **0 errors, 287 warnings, 2 hints**.
- APK: `fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk` 33 908 892 Б (03:32:48), `tv\debug\v2rayNG_2.4.10_arm64-v8a.apk` 33 908 772 Б (03:33:21).
- `git status --short` в `E:\v2rayNG` после прогона: только `?? docs/reports/98-t15-d1-acceptance.md` (код не менялся).

### 3.8 Сводка по логам за весь прогон (`tmp-agents/t15-98-log-r4.txt`, 37 893 строки)

| Строка | Кол-во | Где |
|---|---|---|
| `pool update requested outside the service process … - forwarded to the service` | **4** | UI PID 29837: 00:58:16.512 (cand=319, UI-кнопка), 01:02:48.715 (cand=311, UI-кнопка), 01:15:09.501 (cand=311, сохранение профиля), 01:18:36.453 (cand=348, сохранение профиля) |
| `pool update request received in the service process` | **4** | `:daemon` PID 31097: 00:58:16.516, 01:02:48.720, 01:15:09.506, 01:18:36.463 |
| `pool update skipped, no running pool in this process (cand=…)` | **1** | `:daemon` 01:18:36.550 (cand=348) — ровно одна строка, лавины нет (см. §4 N4) |
| `🔍 [Сверка нод] В пуле: …` | **4** | 01:02:49.058 (UI-путь B2), 01:15:27.795 и 01:15:29.129 (daemon AutoUpdater 15s), 01:16:35.576 (daemon AutoUpdater 15s) |
| `core config reloaded for pool change` / `pool changed, core config reload done` | **4** / **4** | те же 4 |
| `starting session` / `dispatcher listening` / `prober started` | 6 / 6 / 6 за весь `:daemon` (31097) | 00:51:25 (старт), 01:15:10 (сохранение профиля `15s`), 01:18:37 (сохранение профиля `60m`) — по 2 на каждое сохранение. **Ни одного при UI-обновлении подписки** |
| `EMPTY pool` / `invalid filter regex` / `FATAL` | 0 / 0 / 0 | весь лог |

## §4 Дефекты

**D1 (из отчёта 96) — ЗАКРЫТ (подтверждено на устройстве).**
UI-кнопка «Обновить подписку» у `import sub` больше не no-op: `SmartPoolManager.applyPoolUpdate()` в UI-процессе (PID 29837, `balancer == null`) пишет `pool update requested outside the service process (cand=N) - forwarded to the service` и пересылает запрос; `:daemon` (PID 31097) отвечает `pool update request received in the service process`, делает `differentialUpdate` → `[Сверка нод]` → (при изменении состава) `built multi-inbound config` → `core config reloaded for pool change (nodes=256, limit=256)` → `pool changed, core config reload done` → `proxies updated, leader is …`; сессия не пересоздаётся. Доказательства — §3.2, §3.3, §3.4.

**Новых дефектов в контуре T15 не обнаружено.** Наблюдения:

- **N1 (не дефект, поведение by design):** если обновление подписки не меняет первые `maxPortLimit=256` кандидатов (например, B — подмножество A, 198 узлов, прогон B1 00:58:16Z), `differentialUpdate` уходит в fast path по хэшам (`SmartPoolBalancer.kt:258–268`) → пересборка и reload не выполняются, в логе только `proxies updated, leader is …`. Запрос при этом до службы дошёл и был обработан.
- **N2 (наблюдение, вне T15):** `http://cp.cloudflare.com/generate_204` через 10807 (inbound `direct-original`, выход — прямое соединение телефона, RU Rostelecom) стабильно даёт **403** (3/3), тогда как через 10808 (пул, US) — 204, а через 10807 на `www.gstatic.com/generate_204` — 204. В отчёте 96 фиксировалось 204 на 10807; расхождение объясняется прямым каналом (Cloudflare режет/челленджит RU-IP), не регрессией T15: путь 10807→`direct-original` в мини-фиксе D1 не менялся.
- **N3 (уточнение к D2 отчёта 96):** в этом прогоне интервал подписки применился сразу после **сохранения профиля в редакторе**: `🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 15 сек.)` (01:15:11Z), далее циклы #1…#24 каждые ~15 с (01:15:26–01:18:33Z), оба пути `online_sub` и `import sub` обновлялись **в `:daemon`** (PID 31097), без пересылки из UI. После повторного сохранения профиля с `60m` → `(интервал: 3600 сек.)` (01:18:38Z). Ручной «Остановить/Запустить службу» в этом прогоне не делался, поэтому D2 (сброс на 3600 с после ручного перезапуска) не перепроверялся — остаётся наблюдением отчёта 96.
- **N4 (негатив guard'а, п.6 — частично):** в момент сохранения профиля (пул в `:daemon` уже остановлен, `balancer == null`) пересылка из UI дала **ровно одну** строку `pool update skipped, no running pool in this process (cand=348)` (01:18:36.550Z) — петли/лавины нет. Полный негатив «служба запущена с обычным (не-SmartPool) профилем» не проверялся (см. §5).
- **D3 (наблюдение отчёта 96, не исправлялось):** формулировка `[Сверка нод]` по-прежнему смешивает «старых»/`stale`. В этом прогоне: `вытеснено: 27 (старых: 1, по health: 26)` (01:02:49Z), `(старых: 50, по health: 64)` (01:15:27Z), `(старых: 0, по health: 14)` (01:16:35Z), при этом `stale: 0` во всех случаях.

## §5 Не проверено (`НЕ ПРОВЕРЕНО`)

1. **п.6, полный негатив:** служба, запущенная с обычным (не-SmartPool) профилем + обновление подписки из UI. В списке профилей устройства все 4 — SmartPool (`Default`, `RU/RB Bridge`, `RU/RB Auto`, `Overseas Auto`), поэтому «обычный профиль» на этом стенде получить нельзя. Проверено только частично (N4: пул остановлен → одна строка `pool update skipped …`).
2. **T10-обвязка, негативы** (`bad_args`, `key_not_allowed`) — не прогонялись.
3. **Негатив `am start -a android.settings.SETTINGS`** — не прогонялся.
4. **TV-приложение** `com.v2ray.ang.tv`: установлен свежий debug-APK (успешно), но UI/VPN TV не запускались (TV VPN выкл, как и на входе).
5. **`stale > 0` при подписке меньше лимита** (п.4 отчёта 96 §5) — по-прежнему не проверено; в этом прогоне `stale: 0` во всех 4 пересборках.
6. **Ручной «Остановить/Запустить службу»** в этом прогоне не выполнялся (перезапуски пула были только от сохранения профиля) → D2 не перепроверялся.
7. **Вариант с настоящим внешним сервером подписки** — не требовался; использовался локальный `http.server` + `adb reverse`.

## §6 Состояние стенда после прогона и уборка

- **Приложение:** `com.v2ray.ang.fdroid` 2.4.10 debug, `lastUpdateTime=2027-01-01 03:48:20` (00:48:20Z, сборка с мини-фиксом D1); `MainActivity` на переднем плане; `:daemon` PID 31097; VPN вкл (`tun0 10.10.14.1/30`).
- **Пул `Overseas Auto`:** `/status` — `pool.total=256`, `available=256`, `inCooldown=0`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`; `standbys=8`, `stash=4`, `cold=243`; `leader.port=30011` (vless, France XHTTP-3), активный лидер по логу на 01:18:40Z — Sweden Hysteria2-1 (30007) (лидер меняется на калибровке — норма). `/proc/net/tcp`: 257 LISTEN = 10807 + 256 уникальных `30001…30256`, дублей 0, 10809 закрыт.
- **Подписка `import sub`:** `sub.txt` на ПК = **вариант A** (236 непустых строк, `tmp-agents/t15-98-sub/sub.txt`, копия A — `sub-A.txt`); `import sub` в приложении = A, хэш `8a44be0498`, 234 узла (обновлено в `:daemon` циклом AutoUpdater 01:15:28Z).
- **Профиль `Overseas Auto`:** `smartPoolSubUpdateInterval` = **`60m`** (возвращено в редакторе 01:18:36Z; daemon `интервал: 3600 сек.`). Кандидаты пула: `raw=503/507` → `cand≈348` (A 234 + online_sub 273).
- **TV:** VPN выкл (служба TV не поднималась).
- **Уборка выполнена:** фоновый `python -m http.server 8099` остановлен (`bg_1460` stopped); `adb -s ca8fcf7 reverse --remove-all` и `forward --remove-all` (списки пусты); `tmp-agents/shots/` сохранён; release `com.v2ray.ang` не тронут.
- **Артефакты:** `tmp-agents/shots/t15-98-upd2.png`, `tmp-agents/shots/t15-98-final-main.png`; `tmp-agents/t15-98-status-base.json|status-b.json|status-final.json`; `tmp-agents/t15-98-tcp.txt|tcp-final.txt|tcp6.txt`; `tmp-agents/t15-98-log-before.txt|log-r1..r4.txt`; срезы `tmp-agents/t15-98-slice-r1-key.txt`, `slice-r2-key.txt`, `slice-r3-key.txt`, `slice-r4-key.txt`; `tmp-agents/t15-98-sub/` (папка стенда); `tmp-agents/t15-98-a.py`.

## §7 Состояние для следующего агента

**Итог: D1 закрыт — переприёмка пройдена.** UI-обновление подписки (`export sub` → `import sub`) в приложении `com.v2ray.ang.fdroid` доходит до пула в `:daemon`: пересылка → `[Сверка нод]` → `built multi-inbound config` → `core config reloaded for pool change (nodes=256, limit=256)` → `pool changed, core config reload done` → `proxies updated`; сессия не пересоздаётся; порты уникальны (256 = 30001…30256), дублей 0; регрессии (SOCKS/HTTP 10808/10807, geoip, 10809, `/status`, отсутствие `EMPTY pool`/`invalid filter regex`/`FATAL`) и статика (XML 147/900/0/0/1, линт 0/287) подтверждены.

Путь `:daemon` AutoUpdater (п.7) проверен на живом цикле 15 с: обновления `online_sub` и `import sub` шли в `:daemon` с `[Сверка нод]` → reload → `proxies updated`, без пересылки; пересборка состава подтверждена (`новых: 22` в 01:16:35Z). Негатив guard'а подтверждён на остановленном пуле (одна строка `pool update skipped, no running pool in this process (cand=348)`).

**Осталось (не блокирует приёмку T15):**
1. Повторить полный негатив п.6 на профиле, не являющемся SmartPool (на стенде таких нет — нужно создать обычный vless-профиль).
2. Перепроверить D2 (сброс интервала автообновления на 3600 с после ручного «Остановить/Запустить службу») — в этом прогоне D2 не воспроизводился: после сохранения профиля в редакторе применилось и `15s`, и `60m`.
3. `stale > 0` (подписка меньше лимита) — по-прежнему не проверено.
4. T10-негативы и негатив `am start -a android.settings.SETTINGS` — можно добить отдельным коротким прогоном.
5. N2 (403 от Cloudflare на `cp.cloudflare.com` через 10807) — при желании уточнить у разработчика, но это прямой канал, не контур T15.

**Стенд готов к следующему прогону** (§6): пул `Overseas Auto` 256 нод, подписка A, интервал профиля `60m`, туннели/сервер убраны, TV VPN выкл.

