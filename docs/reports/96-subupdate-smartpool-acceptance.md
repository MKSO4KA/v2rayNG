# Отчёт 96 — приёмка T15 (автообновление подписки и SmartPool / холодный пул)

**Задача:** T15, этап 3 (приёмка на реальном устройстве).
**Ветка:** `clean-core-upstream-20261230` @ `53ab1b40` (этапы 1–2: `09a20e49`, `c0c911e0`, `995d3f68`, `53ab1b40`).
**Устройство:** `ca8fcf7` (RMX2063, Android 11); часы устройства совпадают с UTC ПК (`date` 23:31:31Z против ПК 23:31:32Z).
**Пакеты:** `com.v2ray.ang.fdroid` (изучаемый), `com.v2ray.ang.tv`. Release `com.v2ray.ang` не трогался.
**Правила:** код/тесты/сабмодули не менялись; коммитов/пушей нет. Все тапы/ввод — только через `scripts/ui/app_ui.py --target <pkg>`. `docs/sub.md`, `docs/sub-nodes.*` не печатались (только счётчики). Сырой `adb shell input` не использовался.

---

## §1 Подготовка

### 1.1 Установка

| Пакет | APK | Размер, Б | `versionName` | `lastUpdateTime` до | `lastUpdateTime` после |
|---|---|---|---|---|---|
| `com.v2ray.ang.fdroid` | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.4.10-fdroid_arm64-v8a.apk` (01:47:54) | 33 908 138 | 2.4.10 | 2026-12-31 18:46:21 | **2027-01-01 02:13:12** |
| `com.v2ray.ang.tv` | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.4.10_arm64-v8a.apk` (01:48:41) | 33 908 073 | 2.4.10 | 2026-12-31 18:46:24 | **2027-01-01 02:13:47** |

- Команда: `adb -s ca8fcf7 install -r <apk>` → `Success` для обоих.
- Свежесть сборки относительно исходников: самый новый файл в `V2rayNG/app/src` — `SmartColdQueueTest.kt` (01:37:52); APK fdroid (01:47:54) и tv (01:48:41) **новее** → пересборка не требовалась, `gradlew` не запускался.
- Новые ключи `/status.pool` (`distinctPorts`, `stale`, `duplicatePorts`) присутствуют → на устройстве действительно T15-сборка.

### 1.2 Стенд на входе и восстановление

- До установки: передний план `com.v2ray.ang.fdroid` (`MainActivity`), VPN вкл, пул `Overseas Auto`.
- После `install -r` процесс был убит штатно: передний план `com.oppo.launcher`, VPN выкл (`tun0` нет, в `/proc/net/tcp` 43 строки, только системные сокеты, ни 10807/10808/29998).
- Восстановление (только обвязка): `app_ui.py --target com.v2ray.ang.fdroid focus --wake` → `MainActivity`; `tap --desc "Запустить службу"` → `tun0 inet 10.10.14.1/30`, `:daemon` (PID 7407) поднял пул:
  `SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 313,8 ms` (23:19:21.564Z),
  `SmartPool: starting session for 'Overseas Auto', pool size: 256, portLimit: 256` (23:19:21.685Z).
- Группы в UI: `Default (0)`, `online_sub (243)`, `⚡ Smart Pool (0)`, `import sub (0)`; в `SubSettingActivity` — `online_sub` (внешняя, https://mkso4ka-core.ru/...) и `import sub` (`http://127.0.0.1:8099/sub.txt`, `autoUpdate=false`, `updateInterval=1440`, `updateInterval` из mmkv `SUB`).
- Процессы: `com.v2ray.ang.fdroid` (PID 5882 — UI), `:daemon` (PID 7407 — **ядро и пул**), `:bg` (6856).
- Инструменты: `adb forward tcp:29998/tcp:10808/tcp:10807`; локальный `python -m http.server 8099 --bind 127.0.0.1` в `tmp-agents/t15-96-sub/` (файл `sub.txt`) + `adb reverse tcp:8099 tcp:8099`.

### 1.3 Варианты подписки (содержимое не печаталось)

- **A** = копия `docs/sub-nodes.txt`: 236 непустых строк, 106 893 Б; при разборе — `lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,ss:15,hysteria2:33` (234 узла).
- **B** = первые 200 строк A: 74 018 Б; разбор — `lines=200 uri=198 parsed=198 failed=0 schemes=vless:150,ss:15,hysteria2:33` (198 узлов).

---

## §2 Вердикты

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 0 | Установка свежих APK (fdroid + tv), свежий `lastUpdateTime`, пул/ VPN подняты | **ПОДТВЕРЖДЕНО** | §1.1: `lastUpdateTime` 02:13:12 / 02:13:47, `versionName=2.4.10`; `/status` отдаёт новые ключи; пул поднят 23:19:21Z (`starting session for 'Overseas Auto'`, `pool size: 256`) |
| 1 | Базовая точка `/status` + `/log` + `/proc/net/tcp` | **ПОДТВЕРЖДЕНО** | §3.2: `pool.total=256`, `distinctPorts=256` (= total), `stale=0`, `duplicatePorts=0`, `leader.port=30004`, `cold=247`, `stash=0`, `standbys=8`; 257 LISTEN = 10807 + **256 уникальных** 30001…30256; строки `built multi-inbound config`, `starting session` |
| 2 | Обновление A→B с изменением состава → `[Сверка нод]` с `вытеснено (старых … по health)`, `уникальных портов`, `stale`; пересборка конфига ядра; уникальные порты | **ПОДТВЕРЖДЕНО** — но **только по пути daemon-AutoUpdater** (не по UI-кнопке, см. **D1**) | §3.4: `🔍 [Сверка нод] В пуле: 256 нод (совпало: 145, новых: 111, удержано живых: 0, удалено мертвых: 103, вытеснено: 103 (старых: 56, по health: 47), уникальных портов: 256, stale: 0)`; далее `built multi-inbound config … 185,6 ms` → `core config reloaded for pool change (nodes=256, limit=256)` → `pool changed, core config reload done` → `proxies updated, leader is … (127.0.0.1:30056)`; `/proc/net/tcp`: 257 LISTEN, 256 уникальных 30001…30256, дублей 0; `/status`: `distinctPorts=256`, `duplicatePorts=0` |
| 3 | Обновление без изменения состава (fast path) | **ПОДТВЕРЖДЕНО** | §3.3 и §3.4 (циклы 23:43:09): `🔍 [Сверка хэша] Хэши всех 234/198/273 нод … идентичны (…). Структурных изменений нет.` → **нет** `[Сверка нод]`, **нет** строк reload и `built multi-inbound config`, `pool.total/distinctPorts/stale/duplicatePorts` не изменились |
| 4 | Подписка меньше лимита → `удержано живых`/`stale > 0`, вытеснение stale первыми | **НЕ ПРОВЕРЕНО (как задумано в чек-листе)**, частично: механика удержания/вытеснения подтверждена косвенно | §3.4/§5: на стенде `scope=''` (все группы), `raw=441…477`, `cand=317…337` → кандидатов всегда ≥ лимита 256, `room=0`; во всех снятиях `/status` `stale=0`. В строке сверки `старых: 56` — это **живые/проверенные, но не поместившиеся в лимит** (код `SmartPoolBalancer.kt:302–321`), а не удержанные stale |
| 5 | Диспетчер 10808 ведёт на порт лидера; порт→нода совпадают | **ПОДТВЕРЖДЕНО (косвенно, на уровне логов/статуса/трафика)** | после пересборки `proxies updated, leader is '🇫🇮 ♾️ Finland | XHTTP-1' (127.0.0.1:30056)` (порт внутри 30001…30256 = позиция лидера); на момент проверки `/status.leader = 🇳🇱 Netherlands gRPC-3, port 30039`, SOCKS 10808 → 204, geo 10808 → **NL Amsterdam (Timeweb)** — совпадает со страной лидера, тогда как прямой выход 10807 → RU |
| 6 | VPN не переподнимается после обновления подписки | **ПОДТВЕРЖДЕНО** | §3.4: после 23:42:53 нет `starting session` / `dispatcher listening` / `prober started` до ручного перезапуска службы в 23:44:04; в тейле 4000 строк за 18:03–23:48 всего 3 `starting session` (23:19:21 старт, 23:42:36 сохранение профиля, 23:44:05 ручной пуск) и 4 `built multi-inbound` (3 стартовых + **1 мягкая пересборка 23:42:53**) |
| 7 | Регрессии | **ПОДТВЕРЖДЕНО** (кроме T10-негативов) | SOCKS 10808 → 204; 10807 socks → 204; 10807 http → 204; geo 10808 NL ≠ 10807 RU; порт 10809 закрыт; `/status` 200, `pool.total=256`; standbys 8; лидер меняется (прогрев/калибровка); `EMPTY pool`=0, `invalid filter regex`=0, `FATAL`=0; UI: главный экран, дровер, «Группы», редактор пула, сохранение, пуск/останов службы — работают. **T10-обвязка негативы — НЕ ПРОВЕРЕНО** (§5) |
| 8 | Сборка/качество (диск) | **ПОДТВЕРЖДЕНО** | §3.1: XML 146/895/0/0/1; линт `0 errors, 287 warnings, 2 hints` (01:46:38); APK-байты совпадают; сабмодули `3cb2f5d` / `74a76b9e`; грепы 7 запретов = 0 |
| 9 | Дерево/гит | **ПОДТВЕРЖДЕНО** | `HEAD=53ab1b40`; `git status --short` — только мой untracked `docs/reports/96-subupdate-smartpool-acceptance.md` (trace/state лежат в `tmp-agents/`);release `com.v2ray.ang` не трогался |

---

## §3 Факты

### 3.1 Статика на диске (перепроверено, без пересборки)

- XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: **146 наборов / 895 тестов / 0 failures / 0 errors / 1 skipped** (посчитано суммированием по всем `<testsuite>`).
- Линт `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt`: **`0 errors, 287 warnings, 2 hints`**, файл от `2027-01-01 01:46:38`.
- APK: fdroid debug `33 908 138` Б (01:47:54); tv debug `33 908 073` Б (01:48:41).
- Сабмодули: `AndroidLibXrayLite 3cb2f5d29ed0d70e55749a41c2e5b4eedf4e8a75`, `hev-socks5-tunnel 74a76b9eca60f34b72f333f8664d353a0c9adf20 (2.21.0)`.
- `git diff --stat 09a20e49..HEAD -- V2rayNG`: 11 файлов, +537/−57.
- Грепы 7 запретов clean-core по `git diff 09a20e49..HEAD -- V2rayNG` (`POLICYGROUP|policyGroup|res/layout|Binding|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|VpnService.protect|println(`): **0**.

### 3.2 Базовая точка (до любых обновлений подписки)

`/status` (`tmp-agents/t15-96-status-base.json`):

```
pool: total=256 available=256 inCooldown=0 activeConnections=5 baselineLatencyMs=234
      distinctPorts=256  stale=0  duplicatePorts=0
leader: 🇸🇪 ♾️ Sweden | TCP-1  port=30004  latencyMs=212  failCount=0  vless  179.253.154.131
cold=247  stash=0  standbys=8
probe: total=256 probed=256 unprobed=0 alive=134 dead=122 aliveRatio=0.52 failMsAvg=1439
subUpdate: cycle=12 active=False attempts=25 blacklist=24 lastVia=none
```

`/proc/net/tcp` (`tmp-agents/t15-96-tcp.txt`): **257 LISTEN** — `2A37` (10807) и 256 подряд `7531…7630` = `30001…30256`; уникальных 256, дублей 0.

`/log` (tail 4000, `tmp-agents/t15-96-log-base.txt`):

```
23:19:21.564Z SmartPool[7407] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 313,8 ms
23:19:21.685Z SmartPool[7407] SmartPool: starting session for 'Overseas Auto', pool size: 256, portLimit: 256
23:19:21.825Z SmartPool[7407] SmartPool: dispatcher listening on 127.0.0.1:10808
23:19:21.989Z SmartPool[7407] SmartPool: prober started (interval: 20s, tolerance: 30.0ms)
23:19:22.633Z SmartPool[7407] ⚡ [FastStart] Первый ответивший Лидер: '🇸🇪 ♾️ Sweden | TCP-1' (248ms, порт: 30004)
```

Последняя `🔍 [Сверка нод]` в кольце — ещё от **старого APK** (`22:59:26.459Z`, PID 22820, старый формат без новых полей). На новом APK до теста состав не менялся.

### 3.3 Обновление `import sub` БЕЗ изменения состава (fast path, 23:27Z)

Действие: UI `Открыть меню навигации` → `Группы` (`SubSettingActivity`) → иконка `Обновить подписку` у `import sub` (узел i=57). Сервер подписки: `GET /sub.txt HTTP/1.1 200`.

`/log` (PID **5882**, UI-процесс; `tmp-agents/t15-96-log-upd1b.txt`):

```
23:27:05.897 SmartPool[5882] 🔄 [SubUpdate] Цикл #1 подписка 'import sub': старт (tier=direct)
23:27:06.594 SmartPool[5882] 📋 [Sub] lines=236 uri=234 parsed=234 failed=0 schemes=vless:186,ss:15,hysteria2:33
23:27:06.594 SmartPool[5882] 📋 [Подписка] Распарсено 234 узлов для группы 'import sub'
23:27:06.804 SmartPool[5882] 🔍 [Сверка хэша] Хэши всех 234 нод подписки 'import sub' идентичны (8a44be0498...). Структурных изменений нет.
23:27:06.872 SmartPool[5882] SmartPool: scope='' regex='^(?!.*{flag:RU})…' raw=477 cand=337
```

Нет `[Сверка нод]`, нет `reload`, нет `built multi-inbound config`, нет `starting session`. `/status` после (`t15-96-status-a1.json`): `total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`, `cold=247`, `standbys=8`. Лидер сменился на `🇳🇱 Netherlands | XHTTP-1` (30028) — это перекалибровка про́бера (`Active Ring calibrated`), не обновление подписки.

### 3.4 Обновление с изменением состава

**(а) Кнопка «Обновить подписку» в UI (вариант B, 200 строк → 198 узлов), 23:34Z — состав пула НЕ изменился (D1):**

```
23:34:30.959 SmartPool[5882] 🔄 [SubUpdate] Цикл #2 подписка 'import sub': старт (tier=direct)
23:34:31.149 SmartPool[5882] 📋 [Sub] lines=200 uri=198 parsed=198 failed=0 schemes=vless:150,ss:15,hysteria2:33
23:34:31.150 SmartPool[5882] 📋 [Подписка] Распарсено 198 узлов для группы 'import sub'
23:34:31.285 SmartPool[5882] ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: 8a44be0498, Новый: 2092c7d7e1...
23:34:31.335 SmartPool[5882] SmartPool: scope='' … raw=441 cand=317
23:34:31.844 SmartPool[5882] [GistSync] SmartPool profiles synced from Gist rules: 3
```

Далее в логе — **ни одной** строки от `:daemon` (PID 7407) про состав: нет `🔍 [Сверка нод]`, нет `pool changed…`, нет `proxies updated`, нет пересборки. `/status` (`t15-96-status-b1.json`, 23:34:40Z): `total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`, `cold=247`, `standbys=8`; `/proc/net/tcp` не изменился.

**(б) Цикл `AutoUpdater` в `:daemon` (PID 7407), 23:42Z — пересборка и мягкая перезагрузка конфига (успех T15-1/T15-2):**

Подготовка (UI): редактор профиля `Overseas Auto` → поле «Интервал автообновления подписки» `60m` → `15s` → `Сохранить`. Сохранение перезапустило пул, и daemon залогировал новый интервал:

```
23:42:35.089 SmartPool[7407] ⏹️ [AutoUpdater] Цикл автообновления остановлен.
23:42:36.346 SmartPool[7407] SmartPool: built multi-inbound config: nodes=256, … 302,5 ms
23:42:36.412 SmartPool[7407] SmartPool: starting session for 'Overseas Auto', pool size: 256, portLimit: 256
23:42:36.534 SmartPool[7407] SmartPool: dispatcher listening on 127.0.0.1:10808
23:42:36.652 SmartPool[7407] 🚀 [AutoUpdater] Запущен цикл автообновления подписки 'Все' (интервал: 15 сек.)
```

Через 15 с (состав `online_sub` реально изменился на стороне провайдера — 273 узла, хэш `12aa7d15d6` → `a73c3b6e3a`):

```
23:42:51.657 SmartPool[7407] 🔄 [AutoUpdater] Таймер сработал: запрос обновления подписки 'online_sub'...
23:42:52.923 SmartPool[7407] ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'online_sub'! Старый хэш: 12aa7d15d6, Новый: a73c3b6e3a...
23:42:53.193 SmartPool[7407] 🔍 [Сверка нод] В пуле: 256 нод (совпало: 145, новых: 111, удержано живых: 0, удалено мертвых: 103, вытеснено: 103 (старых: 56, по health: 47), уникальных портов: 256, stale: 0). Лидер: '🇫🇮 ♾️ Finland | XHTTP-1'
23:42:53.379 SmartPool[7407] SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 185,6 ms
23:42:53.544 SmartPool[7407] SmartPool: core config reloaded for pool change (nodes=256, limit=256)
23:42:53.544 SmartPool[7407] SmartPool: pool changed, core config reload done
23:42:53.545 SmartPool[7407] SmartPool: proxies updated, leader is '🇫🇮 ♾️ Finland | XHTTP-1' (127.0.0.1:30056)
23:42:54.157 SmartPool[7407] 🔍 [Сверка хэша] Хэши всех 198 нод подписки 'import sub' идентичны (2092c7d7e1...). Структурных изменений нет.
```

Ключевое: **после 23:42:53 нет** `starting session` / `dispatcher listening` / `prober started` → сессия пула/VPN/диспетчер не пересоздавались, ядро пересобрало конфиг мягко (`stopLoop/startLoop`).

Проверки сразу после пересборки:

- `/proc/net/tcp` (`t15-96-tcp2.txt`): **257 LISTEN**, пул = 256 порта, **уникальных 256**, min 30001, max 30256, **дублей 0**.
- `/status` (`t15-96-status-after-reload.json`, 23:47Z): `pool.total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`, `cold=247`, `stash=0`, `standbys=8`; лидер `🇳🇱 Netherlands | gRPC-3` (30039, 175 мс).
- Трафик: SOCKS 10808 → **204**; SOCKS 10807 → **204**; HTTP 10807 → **204**; порт 10809 — **закрыт**.
- geoip: `10808` → **NL Amsterdam, Timeweb** (выход пула/лидера), `10807` → **RU Saint Petersburg, Rostelecom** (direct) — различаются.
- Счётчики по тейлу 4000 (`t15-96-log-final.txt`, 18:03–23:48): `starting session`=3, `dispatcher listening`=3, `prober started`=3, `built multi-inbound config`=4, `🔍 [Сверка нод]`=6 (5 старых от прежнего APK + 1 новая в новом формате), `core config reloaded for pool change`=**1**, `core config reload`=2, `⏹ Сверка хэша …изменения`=7, `proxies updated`=9, `EMPTY pool`=**0**, `invalid filter regex`=**0**, `FATAL`=**0**.

Следующий цикл (23:43:09–10) — оба подписки без изменений: снова `Хэши … идентичны … Структурных изменений нет`, без пересборки (fast path).

### 3.5 Стенд после прогона

- `sub.txt` возвращён на вариант A, на устройстве `import sub` обновлён (23:49:42Z, `Распарсено 234 узлов`, `⚡ [Сверка хэша] … Старый хэш: 2092c7d7e1, Новый: 8a44be0498…`), служба перезапущена вручную (23:50:53–54) → пул построен заново по A+online_sub.
- Итог (`t15-96-status-final.json`): `pool.total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`, лидер `🇨🇭 Switzerland | XHTTP` (30018, 173 мс), `cold=240`, `stash=7`, `standbys=8`; `/proc/net/tcp` 257 LISTEN (10807 + 256 уникальных).
- `🚀 [AutoUpdater] … (интервал: 3600 сек.)` — часовой цикл (см. D2).
- `adb forward --remove-all` + `adb reverse --remove-all` выполнены (`forward/reverse --list` пусты); `http.server` остановлен; передний план `com.v2ray.ang.fdroid` (`MainActivity`), VPN вкл, пул `Overseas Auto`; TV VPN выкл.
- Скриншот: `tmp-agents/shots/t15-96-final-main.png` (главный экран, VPN вкл).

---

## §4 Дефекты и наблюдения

### D1 (существенный, в контуре T15): обновление подписки из UI не доходит до пула — пул не пересобирается, ядро не перезагружается

**Как воспроизвести:**
1. Пул поднят (`Overseas Auto`), `import sub` указывает на локальный сервер.
2. Изменить содержимое подписки (A → B: 234 → 198 узлов).
3. UI: дровер → «Группы» → `SubSettingActivity` → иконка «Обновить подписку» у `import sub`.
4. Смотреть `/log` и `/status`.

**Что произошло (23:34:30–31Z):** подписка скачана и разобрана (`Распарсено 198 узлов`), зафиксировано изменение состава (`⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! … 8a44be0498 → 2092c7d7e1`), всё — в PID **5882** (UI-процесс). В `/log` **нет** `🔍 [Сверка нод]`, нет `pool changed, core config reload …`, нет `proxies updated`; `/status` и `/proc/net/tcp` не изменились (`total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`).

**Причина (по коду):** `AngSubscriptionUpdater` вызывается в UI-процессе, а `SmartPoolManager` — синглтон на процесс; пул и ядро живут в `:daemon` (`CoreVpnService`, `android:process=":daemon"`). В UI-процессе `balancer == null`, и `SmartPoolManager.applyPoolUpdate()` (`SmartPoolManager.kt:152–165`) сразу делает `val bal = balancer ?: return false` — **без какой-либо записи в лог** (ветка `pool changed, core config reload skipped (no running core in this process)` печатается только когда balancer есть, а reloader'а нет). `onProxiesUpdated()` (после `SmartPoolManager.kt:136`) в UI-процессе фактически no-op.

**Последствие (подтверждено):** после UI-обновления подписки daemon-цикл видит уже сохранённый UI-процессом новый хэш и пишет `Хэши … идентичны … Структурных изменений нет` (23:42:54Z для 198 узлов `import sub`) — то есть **состав пула не обновляется даже на следующем часовом цикле**; пересборка происходит только при перезапуске службы/сохранении профиля пула (новый `startSession` читает MMKV заново). Для T15-2 это значит: мягкий reload срабатывает только на пути `:daemon` AutoUpdater, а основной пользовательский сценарий («Обновить подписку» в UI) остаётся без пересборки.

**Почему это важно с точки зрения владельца:** «…и ноды, и работу пулов… надо исключить возможность того, что будет доступна только одна нода» — при ручном обновлении подписки пул час и более живёт на старом составе, пока не перезапустят VPN.

**Не чинил (запрет этапа 3).** Возможные направления для T15-8 (решает оркестратор): после `onProxiesUpdated` в UI-процессе посылать событие в `:daemon` (startService/Intent/broadcast), либо в daemon-цикле пересчитывать состав по факту изменения MMKV (сравнивать список GUID, а не только хэш подписки), либо хотя бы логировать `balancer == null` в `applyPoolUpdate`.

### D2 (наблюдение, вне контура T15): интервал автообновления подписки не переживает ручной перезапуск службы

- Сохранил в профиле `Overseas Auto` поле «Интервал автообновления подписки» = `15s` (до этого `60m`). Сразу после сохранения daemon: `🚀 [AutoUpdater] … (интервал: 15 сек.)` (23:42:36Z) — значение применилось.
- Затем UI: «Остановить службу» → «Запустить службу» (23:43:14 → 23:44:05): daemon: `🚀 [AutoUpdater] … (интервал: 3600 сек.)`.
- При этом в хранилище профилей значение сохранилось: `run-as … strings files/mmkv/PROFILE_FULL_CONFIG | grep -o 'smartPoolSubUpdateInterval[^,}]*' | sort | uniq -c` → `1  smartPoolSubUpdateInterval":"15s"`, `72  smartPoolSubUpdateInterval":"60m"`.
- T15 код чтения интервала (`SmartPoolManager.onCoreStarting`, `SmartPoolSubAutoUpdater.parseIntervalToMillis`) не менял, поэтому это предсуществующее поведение/вопрос к разработчику (`getSelectServer`-профиль при ручном старте vs профиль, отданный редактором). На приёмку T15 не влияет: интервал — только тестовый рычаг, чтобы не ждать час.

> Стенд после теста: в профиле `Overseas Auto` осталось `smartPoolSubUpdateInterval: "15s"` (см. §6), daemon при этом работает с интервалом 3600 с (до следующего перезапуска службы).

### D3 (наблюдение): `stale`-удержание на этом стенде не достигается без смены source group

См. §5, п. 4: при `scope=''` (все группы) `online_sub` даёт 273 узла, поэтому кандидатов всегда ≥ 256 и `room=0` → `удержано живых: 0`, `stale: 0`, а `вытеснено … (старых: 56)` — это живые, но не влезшие в лимит (по коду `SmartPoolBalancer.kt:302–321`). Формулировка в логе («старых») может вводить в заблуждение — стоит уточнить/переименовать (например `живых сверх лимита`).

---

## §5 Не проверено

1. **Пункт 4 чек-листа целиком (`stale > 0`, удержание 56, вытеснение stale первыми на следующем обновлении)** — НЕ ПРОВЕРЕНО как задумано. Нужно: пул с `smartPoolTargetSubId = import sub` (или `online_sub` меньше лимита), подписка < 256, два обновления подряд. Не сделано: не хватило бюджета часа (потребовало бы менять source group в редакторе пула и снова перезапускать службу).
2. **T10-обвязка, негативные проверки** (`bad_args`, `key_not_allowed`, `non_ascii_not_supported` и т.п. на устройстве) — НЕ ПРОВЕРЕНО; косвенно: `app_ui.py` отверг неверные аргументы ещё на argparse (`unrecognized arguments: --name/--text/--path`), до обращения к устройству.
3. **Негатив-тест `am start -a android.settings.SETTINGS`** — не выполнялся.
4. **Повтор A→B→A 2–3 раза** (п. 4 §9 отчёта 94) — не выполнялся; однократный цикл и fast path проверены.
5. **Путь UI-обновления `online_sub`** (внешняя подписка) — не проверялся кнопкой; её обновлял только daemon-цикл (успешно, 273 узла).
6. **TV-приложение** (`com.v2ray.ang.tv`) — установлено, но его UI/VPN не поднимался (TV VPN выкл, как на входе).
7. **Работа при реальном обрыве сети / деградации** (network handover, `reloadCore`) — не проверялась.

---

## §6 Состояние стенда после прогона и уборка

- Устройство: `com.v2ray.ang.fdroid` 2.4.10 (новый debug, `lastUpdateTime` 2027-01-01 02:13:12), передний план `MainActivity`, VPN **вкл** (`tun0 10.10.14.1/30`), пул `Overseas Auto`, `pool.total=256`, `distinctPorts=256`, `stale=0`, `duplicatePorts=0`, `cold=240`, `stash=7`, `standbys=8`, лидер `🇨🇭 Switzerland | XHTTP` (30018); `/proc/net/tcp` — 257 LISTEN (10807 + 256 уникальных 30001…30256).
- `com.v2ray.ang.tv` 2.4.10 (новый debug), VPN выкл.
- `sub.txt` на ПК = полный набор (вариант A, 236 строк / 106 893 Б); в приложении `import sub` обновлён на A (23:49:42Z), хэш подписки `8a44be0498`.
- **Осталось изменённым в профиле пула:** `smartPoolSubUpdateInterval = "15s"` (было `60m`). Daemon запущен с интервалом 3600 с (D2); после следующего перезапуска службы применится 15 с → подписки будут обновляться каждые ~15 с. Рекомендую следующему агенту либо вернуть поле в `60m` в редакторе `Overseas Auto`, либо просто перезапустить службу и убедиться, что интервал 3600 (по факту сейчас 3600).
- Убрано: `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all` (`--list` пусты), локальный `http.server` на 8099 остановлен (фоновый таск `bg_1452` — stopped).
- Артефакты: `tmp-agents/t15-96-*.json|txt` (статусы, логи, `/proc/net/tcp`), `tmp-agents/t15-96-st.py` (дампер `/status`), `tmp-agents/t15-96-sub/` (папка сервера подписки; сейчас там вариант A), `tmp-agents/shots/t15-96-final-main.png`.
- Release `com.v2ray.ang` не трогался. В репозитории: только мой `docs/reports/96-subupdate-smartpool-acceptance.md` (untracked), `tmp-agents/trace-96.md`, `docs/state/t15.md`.

---

## §7 Состояние для следующего агента

**Вердикт приёмки T15: ЧАСТИЧНО ПОДТВЕРЖДЕНО — с одним существенным дефектом D1.**

- **Подтверждено:** T15-1 (позиционные порты, `уникальных портов: 256`, `duplicatePorts=0`, новые поля лога `вытеснено (старых … по health …)`, `stale`) и T15-2 (мягкая пересборка конфига ядра: `built multi-inbound config` → `core config reloaded for pool change (nodes=256, limit=256)` → `pool changed, core config reload done`, при этом **нет** `starting session`/`dispatcher listening`/`prober started`) — **на пути daemon-AutoUpdater** (так же работает штатное часовое автообновление); T15-3 (`/status.pool.distinctPorts/stale/duplicatePorts`); fast path; регрессии (трафик 10808/10807, geoip, 10809 закрыт, счётчики ошибок = 0); статика (XML 146/895/0/0/1, линт 0/287, сабмодули, clean-core грепы = 0).
- **Дефект D1:** обновление подписки по кнопке «Обновить подписку» в UI идёт в UI-процессе, где `SmartPoolManager.balancer == null`; `applyPoolUpdate()` молча возвращает `false` → пул не пересобирается, конфиг ядра не перезагружается, и на следующем цикле daemon сравнение хэшей даёт «идентичны» (UI уже сохранил новый хэш) → состав пула остаётся старым до перезапуска службы. Нужен фикс (событие в `:daemon` / пересчёт по GUID-списку / хотя бы лог) — см. §4 D1.
- **D2 (наблюдение, вне T15):** `smartPoolSubUpdateInterval` не применяется при ручном перезапуске службы, хотя в `PROFILE_FULL_CONFIG` сохранено (`15s`, 1 запись; `60m` — 72 записи). Решает/проверяет разработчик.
- **D3 (наблюдение):** на стенде `stale > 0` не достигается при `scope=''` (все группы, `online_sub` = 273 узла); «старых: 56» в логе — это живые, не влезшие в лимит.
- **Не проверено:** §5 (главное — сценарий с удержанием stale и T10-негативы) — стоит добить отдельным коротким прогоном: в редакторе `Overseas Auto` выставить «Из группы подписки» = `import sub`, применить, прогнать A(234)→меньше лимита→A с интервалом 15s.
- **Стенд:** fdroid 2.4.10 debug, `MainActivity` на переднем плане, VPN вкл, пул `Overseas Auto` (256 нод, порты 30001…30256 уникально, лидер CH XHTTP 30018), TV VPN выкл, `sub.txt` = A, `import sub` обновлён на A, туннели/сервер убраны. Профиль пула: `smartPoolSubUpdateInterval="15s"` (было `60m`) — стоит вернуть `60m`.
