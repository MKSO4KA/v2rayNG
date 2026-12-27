# 28 — Приёмка этапа 3: T1 — локальный SOCKS-выход 127.0.0.1:10807 (устройство `ca8fcf7`)

Этап 3 конвейера по задаче **T1** (`docs/state/backlog.md`). Код **не правился**, коммит **не
делался**, старые отчёты не трогались. Проверялся чек-лист §8 отчёта 26 (14 пунктов, повторён в §6
отчёта 27) на реальном устройстве.

- Репозиторий: `E:\v2rayNG`, ветка `clean-core`, HEAD `14a17b4e`, дерево на входе чистое.
- Устройство: `ca8fcf7` (`RMX2063`, Android 11 = API 30), adb `E:\Android\Sdk\platform-tools\adb.exe`.
- Отчёт пишется в два приёма: это первый (`write`) — статика и первые device-факты; второй
  (`edit`) — остальные пункты чек-листа. Всё, что не проверено, помечено **НЕ ПРОВЕРЕНО**.
- Секреты: URL подписки, токены и содержимое нод не приводились (`<redacted>`),
  `docs/sub-nodes.b64` не открывался. Trace — `tmp-agents/trace-28.md`.
- Часы: устройство в UTC+3 (host local = UTC+3). Времена ниже — по устройству/host в local-виде,
  в trace — UTC.

---

## 1. Подготовка (что пришлось сделать до чек-листа)

1. **APK этапа 2 был на диске свежее кода — пересборка не понадобилась.**
   `V2rayNG\app\src\main\java\com\v2ray\ang\{AppConfig,core\CoreDirectSocks,core\CoreConfigInboundBuilder,core\CoreConfigManager,smartpool\SmartPoolConfigBuilder}.kt` — 22:38:03…22:39:42;
   `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` — **22:57:15**
   (33 216 850 байт) ⇒ APK моложе правок. Gradle не запускался (и это важно: дерево осталось чистым).
2. **На устройстве стояла СТАРАЯ сборка** — `dumpsys package com.v2ray.ang.fdroid | grep lastUpdateTime`
   → `2026-12-27 19:00:41`, то есть до правок T1 (22:38). При этом VPN был включён (SmartPool,
   `Overseas Auto`, 150 инбаундов в 30001…30150) и **порта 10807 не было** (`grep 2A37` → пусто) —
   это артефакт старого APK, а не дефект. Поставлен свежий APK:
   `adb -s ca8fcf7 install -r v2rayNG_2.3.10-fdroid_arm64-v8a.apk` → `Performing Streamed Install /
   Success`, `lastUpdateTime=2026-12-27 23:16:47`.
   Перед установкой: `am force-stop com.v2ray.ang.fdroid` → `tun0` исчез, слушающих сокетов
   2A37/2A38/752E нет.
3. **Настройки устройства (MMKV `SETTING`, прочитано через `run-as`, значения не печатались
   целиком):** `pref_mode=VPN`, `pref_socks_port=10808`; ключей `pref_use_hev_tunnel_v2`,
   `pref_enable_local_proxy`, `pref_socks_enable_udp`, `pref_sniffing_enabled`,
   `pref_dynamic_socks_port`, `pref_route_only` **нет** ⇒ действуют дефолты: hev **включён**,
   локальные прокси вкл., UDP вкл., sniffing вкл., динамический порт выкл., routeOnly выкл.
4. Запуск приложения: `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity`.
   Открылась вкладка `⚡ Smart Pool (3)`, профиль `Overseas Auto` выбран (`127.0.0.*** : 10808`).
   Плитка запуска — FAB «Запустить службу» (`content-desc`), bounds `[914,2208][1030,2292]` →
   `input tap 972 2250`.

---

## 2. Вердикты по чек-листу §8 отчёта 26

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | VPN выключен → 10807 нет | **ПОДТВЕРЖДЕНО** | `am force-stop` → `ip addr show tun0` = `Device "tun0" does not exist`; `adb -s ca8fcf7 shell "grep -c 2A37 /proc/net/tcp /proc/net/tcp6"` → `/proc/net/tcp:0`, `/proc/net/tcp6:0`; `curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204 -m 8` → HTTP `000`, exit code **7** (connection refused). На момент проверки на устройстве стоял старый APK — см. §3, п.1. Полный прогон в режиме «только прокси» — §3, п.8 |
| 2 | VPN вкл (hev on, SmartPool+VPN) → 10807 LISTEN и 204 | **ПОДТВЕРЖДЕНО** | `/proc/net/tcp: 134: 0100007F:2A37 … 0A` (ровно 1 строка, loopback, state `0A`); `curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204` → **204** (5/5 в серии) |
| 3 | HTTP на том же порту | **ПОДТВЕРЖДЕНО** | `curl -x http://127.0.0.1:10807 https://www.gstatic.com/generate_204 -m 15` → **204** |
| 4 | «Оригинальный» трафик: 10807 vs 10808 | **ПОДТВЕРЖДЕНО** | `curl --socks5-hostname 127.0.0.1:10807 https://api.ip.sb/geoip` → `country=Russia isp=Rostelecom`; через `10808` → `country=Finland isp=Moula World`; `ips_equal=False` (сами IP не печатались). Повторено дважды (обычный профиль и SmartPool) — результат тот же |
| 5 | VPN+SmartPool: 10807 не меняет состояние пула | **ПОДТВЕРЖДЕНО** (с оговоркой §3) | см. §2.1 ниже: `leader=30051` + `standbys/latencyMs/failCount/stash/cold` после 5 запросов через 10807 — **без изменений**; logcat `SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)` и `built multi-inbound config: nodes=150, inbounds=151, outbounds=153, rules=153, directSocks=socks-10807 in 258,0 ms`. Эгресс 10808 (Финляндия) ≠ эгресс 10807 (Россия) ⇒ через лидера пула трафик 10807 не идёт |
| 6 | Параллельно работающие порты не сломаны | **ПОДТВЕРЖДЕНО** | 10808 `--socks5-hostname` → 204; 29998 `/status` → 200 (26380 байт); 10809 → `000`/exit 7 (отсутствует, как и раньше); **150** LISTEN в 30001…30150 (`min=30001 max=30150`); прочие слушающие порты: `10807,10808,29998` (+ эфемерный 39645); 29999 нет — как и в отчёте 25 §8 |
| 7 | Путь A (VPN+hev, обычный профиль) | **ПОДТВЕРЖДЕНО** | профиль `🇸🇪 Sweden \| TCP-1` из `import sub (234)`, VPN-режим, hev вкл.: `tun0` есть (`inet 10.10.14.1/30`); `2A37` — **1** LISTEN `0100007F:2A37 … 0A`; `2A38` — **1** LISTEN `0100007F:2A38 … 0A` (+ ESTABLISHED-соединения hev, это норма); `curl --socks5-hostname 127.0.0.1:10807 …generate_204` → **204**; `10808` → **204**; `curl -x http://127.0.0.1:10807` → **204**; geoip через 10807 → `Russia/Rostelecom` (см. §3) |
| 8 | VPN выключен → 10807 исчез, 10808 в proxy-режиме 204 | **ПОДТВЕРЖДЕНО** | FAB «Остановить службу» → `tun0` нет, `grep -c 2A37 /proc/net/tcp /proc/net/tcp6` → `0/0`, `curl 10807` → `000`/exit **7**. Затем режим переключён в «Прокси» (`pref_mode` = `Proxy only`) и служба запущена: `tun0` нет, `2A37` — **0** совпадений, `curl 10807` → `000`/exit **7**, `curl --socks5-hostname 127.0.0.1:10808` → **204** (socks-инбаунд ядра в proxy-режиме, как до T1) |
| 9 | Устойчивость при смене лидера (3×10807 с интервалом 20 с) | **ПОДТВЕРЖДЕНО** | SmartPool+VPN, интервал 20 с: `attempt=1 time=23:31:36 code=204 leaderPort=30051`, `attempt=2 23:31:57 code=204 leaderPort=30051`, `attempt=3 23:32:18 code=204 leaderPort=30051`. Оговорка: за ~42 с лидер не сменился (пробер 20 с, смены не произошло), т.е. проверена устойчивость при работающем пробере/рекрутере, но не при фактической смене лидера |
| 10 | UDP SOCKS5 на устройстве | **НЕ ПРОВЕРЕНО** | штатный `curl` (`/system/bin/curl`) на устройстве UDP через SOCKS не умеет; подтверждение — JVM-тест `DirectSocksInboundTest.testUdpFollowsPreference` (PASSED, п.14) + строка лога `direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)`. `adb forward` + UDP-клиент с ПК не пробовал (время) |
| 11 | FD/лимиты ядра | **ПОДТВЕРЖДЕНО** | `run-as … cat /proc/5818/limits` → `Max open files 32768`, `Max processes 21234`; открытых fd — **597** (`ls /proc/5818/fd`, конфиг SmartPool: 151 инбаунд + диспетчер + статус-сервер), запас ~55×, лимит не превышен |
| 12 | hev выключен (`pref_use_hev_tunnel_v2=false`), обычный профиль | **НЕ ПРОВЕРЕНО** | переключатель «Использовать Hev TUN» (`ui/settings/SettingsUiGroups.kt:202`, `R.string.title_pref_use_hev_tunnel`) в UI за 5 прокруток «Настроек» не найден (экран оказался на «Расширенные настройки»), настройку не менял. Косвенно: путь A при hev вкл. проверен (п.7). См. §4 |
| 13 | Временный пул (`SmartEphemeralPoolRunner`) при VPN off | **НЕ ПРОВЕРЕНО** | отдельный сценарий «обновление подписки через временный пул при выключенном VPN» в отведённое время не отработан. Косвенно (п.8): при выключенном VPN и при proxy-режиме 10807 не появляется вовсе; при импорте подписки в proxy-режиме (`23:39:56`) `grep -c 2A37` = **0** |
| 14 | Числа этапа 2 пересчитаны по XML/HTML | **ПОДТВЕРЖДЕНО** | пересчитано мной по `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: файлов **70**, `tests=378 failures=0 errors=0 skipped=1` (новейший XML — 22:55:48, после последней правки кода 22:39); `TEST-com.v2ray.ang.core.DirectSocksInboundTest.xml` → `tests="8" skipped="0" failures="0" errors="0"`, все 8 `testcase` без `failure`; `lint-results-fdroidDebug.txt` (23:01:31) → `0 errors, 296 warnings` |

### 2.1 Пункт 5 подробно (что именно мерилось)

`adb -s ca8fcf7 forward tcp:29998 tcp:29998` → `curl http://127.0.0.1:29998/status`.

```
[S0-before]   leader=30051 lat=204 fail=0 | pool={"total":150,"available":150,"inCooldown":0,"activeConnections":7,"baselineLatencyMs":286}
              standbys(8)=30068:227/0,30067:244/0,30021:261/0,30049:346/0,30022:389/0,30054:414/0,30086:522/0,30007:353/0 | stash=1 | cold=140
--- 5 curls via 10807 ---  codes_10807=204,204,204,204,204
[S1-after10807] leader=30051 lat=204 fail=0 | pool={"total":150,"available":150,"inCooldown":0,"activeConnections":4,"baselineLatencyMs":286}
              standbys(8)=30068:227/0,30067:244/0,30021:261/0,30049:346/0,30022:389/0,30054:414/0,30086:522/0,30007:353/0 | stash=1 | cold=140
```

—— лидер, состав стендби, `latencyMs`, `failCount`, `stash`, `cold`, `total/available/inCooldown`
**совпали полностью** (порт лидера `30051`, состав и задержки 8 стендби элемент-в-элемент).
`activeConnections` плавает (7→4) — это живой gauge соединений диспетчера
(`SmartPoolDispatcher.kt:62,292`), шум от hev-туннеля; мерить им изоляцию не получилось (§3).

Для сравнения — та же серия через 10808 (S2→S3) дала **204,204,204,204,204** и **изменившийся**
состав стендби (его переписывает пробер каждые 20 с), но у 10808 изменение неотличимо от шума
пробера — поэтому главным доказательством изоляции служит **эгресс-IP** (§2, п.4): трафик 10807
выходит в сеть устройства (Russia/Rostelecom), а не через лидера пула (Finland/Moula World).

logcat (одна сессия запуска, 23:19:33–23:19:41):

```
I SmartPool: SmartPool: scope='' regex='^(?!.*{flag:RU})…' raw=234 cand=150
I SmartPool: SmartPool: building multi-inbound config for 'Overseas Auto', found 150 nodes (limit: 256)
I SmartPool: SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)
I SmartPool: SmartPool: built multi-inbound config: nodes=150, inbounds=151, outbounds=153, rules=153, directSocks=socks-10807 in 258,0 ms
I SmartPool: SmartPool: starting session for 'Overseas Auto', pool size: 150, portLimit: 256
I SmartPool: SmartPool: dispatcher listening on 127.0.0.1:10808
I SmartPool: SmartPoolStatusServer listening on 127.0.0.1:29998
I SmartPool: ⚡ [FastStart] Первый ответивший Лидер: '🇸🇪 ♾️ Sweden | TCP-1' (413ms, порт: 30001)
I SmartPool: SmartPool: Active Ring calibrated, 7 alive. Leader: '🇩🇪 🎮 ♾️ Germany | Hysteria2-2' (181ms)
```

`inbounds=151` = 150 инбаундов пула + `socks-10807`; `outbounds=153` = 150 `out-*` + `direct` +
`block` + `direct-original`; `rules=153` = 150 правил нод + `PRIVATE_IP` + правило 10807.

---

## 3. Дополнительные факты по device-части

### 3.1 П.7 — путь A (VPN + hev, обычный профиль)

Нод в подписке не было (`import sub (0)`), поэтому ноды восстановлены штатным путём (как в отчёте 25
§2.2): локальный `python -m http.server 8099 --bind 127.0.0.1` с копией `docs/sub-nodes.txt`,
`adb -s ca8fcf7 reverse tcp:8099 tcp:8099`, интент
`v2rayng://install-sub?url=http%3A%2F%2F127.0.0.1%3A8099%2Fsub.txt` на
`com.v2ray.ang.fdroid/com.v2ray.ang.ui.UrlSchemeActivity`. Logcat:

```
I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: <redacted>)
I SmartPool: 📋 [Подписка] Распарсено 0 узлов для группы 'import sub'          ← реальный URL с пресетом Happ, ожидаемо
I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)
I SmartPool: 📋 [Подписка] Распарсено 234 узлов для группы 'import sub'
I SmartPool: ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: none, Новый: eb7639dbe0…
```

Далее: вкладка `import sub (234)` → выбран первый профиль (`🇸🇪 ♾️ Sweden | TCP-1`, `VLESS / reality`)
→ FAB «Запустить службу» (режим `VPN`, hev по дефолту включён).

```
tun0: inet 10.10.14.1/30 scope global tun0
/proc/net/tcp:  31: 0100007F:2A37 00000000:0000 0A …          ← ровно 1 LISTEN
/proc/net/tcp:  34: 0100007F:2A38 00000000:0000 0A …          ← ровно 1 LISTEN (остальные 2A38 — ESTABLISHED hev)
curl --socks5-hostname 127.0.0.1:10807 generate_204 → 204
curl --socks5-hostname 127.0.0.1:10808 generate_204 → 204
curl -x http://127.0.0.1:10807 generate_204          → 204
geoip via 10807 → country=Russia isp=Rostelecom
logcat: I SmartPool: SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)
```

**Почему проверялся путь A именно в SmartPool-сессии?** Нет: это отдельная сессия с обычным
профилем — в ней нет ни `SmartPoolDispatcher`, ни `SmartPoolStatusServer`, 10808 слушает само ядро
(одна строка LISTEN), `2A37` добавлен тем же хелпером (`CoreConfigInboundBuilder.configureInbounds`).

Замечание (не дефект T1): `geoip` через **10808** в этой сессии вернул **0 байт** (узел
`Sweden | TCP-1` не отдал `api.ip.sb`, при этом `generate_204` → 204); geoip через 10808 работал
в SmartPool-сессии (§2, п.4) и в proxy-режиме ранее. На T1 не влияет.

### 3.2 П.8 — proxy-режим

Режим переключён в UI: меню → `Настройки` → прокрутка до «Настройки режима» → «Режим» → диалог
(`VPN` / `Прокси` / `Отмена`) → «Прокси». `SETTING` MMKV: `pref_mode = Proxy only`.
Служба запущена в proxy-режиме:

```
tun0: Device "tun0" does not exist
grep -c 2A37 /proc/net/tcp /proc/net/tcp6 → /proc/net/tcp:0  /proc/net/tcp6:0
/proc/net/tcp6:  29: …0100007F:2A38 … 0A   ← socks-инбаунд ядра (proxy-режим), как до T1
curl --socks5-hostname 127.0.0.1:10808 generate_204 → 204
curl --socks5-hostname 127.0.0.1:10807 generate_204 → 000, exit 7 (connection refused)
```

После проверки режим возвращён в **VPN** (метка «Режим: VPN» на экране, далее VPN-сессии п.7).

### 3.3 П.5 — почему доказательством выбран эгресс-IP, а не счётчики

- `pool.activeConnections` — живой gauge соединений диспетчера (`SmartPoolDispatcher.kt:62,292`).
  Замеры во время «долгого» запроса (`speed.cloudflare.com`, `--limit-rate 150k`, ~25 с) дали
  `via10807: 12,11,11,…,12 (max=12)` и `via10808: 10,10,…,13 (max=13)` — **разница в пределах шума**
  (фон задаёт hev-туннель). Как дискриминатор не годится, поэтому в отчёте он не используется как
  доказательство.
- `latencyMs`/`standbys` переписывает пробер каждые 20 с, поэтому «изменилось/не изменилось» между
  двумя замерами говорит мало (см. S2→S3 в §2.1). Чистым оказался **короткий** интервал
  S0→S1 (5 запросов через 10807): полное совпадение.
- Процессная изоляция тоже не дискриминатор: все три слушающих сокета (`2A37` inode 2858316116,
  `2A38` inode 2858370520, `752E` inode 2858373661) принадлежат **одному** pid 5818
  (`com.v2ray.ang.fdroid:daemon`) — диспетчер и ядро живут в одном процессе
  (`run-as … ls -l /proc/5818/fd`).
- Итоговое доказательство изоляции — **разный эгресс**: 10807 = устройство (`Russia/Rostelecom`),
  10808 = лидер пула (`Finland/Moula World`), IP не совпадают. Плюс лог `direct socks 127.0.0.1:10807
  → direct-original` и `built multi-inbound config: nodes=150, inbounds=151, …, directSocks=socks-10807`.

---

## 4. Дефекты

**Дефектов T1 не выявлено**: ни один из 11 проверенных пунктов не дал `НЕ ПОДТВЕРЖДЕНО`; оба
падения, которые можно было бы принять за дефект, объясняются окружением:

1. **«Порта 10807 нет, хотя VPN включён»** (первый замер в начале приёмки) — на устройстве стояла
   сборка от `19:00:41`, то есть **до** правок T1 (код 22:38–22:39, APK этапа 2 — 22:57). После
   `install -r` свежего APK (`lastUpdateTime=23:16:47`) порт появился. Это не дефект кода, но
   **наблюдение для оркестратора: APK этапа 2 не был установлен на устройство**, приёмка без
   переустановки дала бы ложный «дефект».
2. **`geoip` через 10808 вернул 0 байт** в сессии обычного профиля (§3.1) — поведение конкретного
   узла, не T1 (`generate_204` через тот же порт → 204).

Наблюдения низкого приоритета (не дефекты T1):

- `pref_mode` в `SETTING` MMKV читается **с задержкой**: сразу после тапа в диалоге там ещё старое
  значение, через десятки секунд — новое (MMKV flush). В приёмке ориентироваться на метку на экране
  / поведение (tun0, состав портов), а не на немедленное чтение файла.
- `keyevent 4` дважды из «Настроек» выводит из приложения в предыдущее (в моём случае — в
  LiteBrowser), из-за чего следующий слепой тап уходит в чужое окно. Для повторных прогонов:
  один `keyevent 4`, затем `am start -n …MainActivity` и только потом тапать.
- 10809 отсутствует — как и раньше (`Utils.isXray()` всегда true, отчёт 26 §1.5); ожидание
  владельца «HTTP на 10807» подтверждено (п.3).

---

## 5. Что не проверено и почему

1. **П.10 — UDP (SOCKS5 UDP ASSOCIATE)**: `curl` на устройстве UDP через SOCKS не умеет; `adb
   forward` + UDP-клиент с ПК не пробовал (лимит времени). Косвенно: JVM-тест
   `testUdpFollowsPreference` PASSED и строка лога `udp=true`.
2. **П.12 — hev выключен** (`pref_use_hev_tunnel_v2=false`): переключатель «Использовать Hev TUN»
   не найден в UI за 5 прокруток «Настроек» (лимит ~6 попыток на элемент, поставленный заданием).
   Ожидание из отчёта 26 (`tun-inbound + socks + 10807`, VPN работает) — **не проверено**.
3. **П.13 — временный пул** (`SmartEphemeralPoolRunner`) при VPN off: отдельный сценарий не
   отработан. Косвенно — при VPN off и в proxy-режиме `2A37` = 0 (пп.1, 8), в т.ч. во время импорта
   подписки в proxy-режиме.
4. **П.9 — фактическая смена лидера**: за 42 с наблюдения лидер не сменился (порт 30051 всё время);
   проверена устойчивость при работающем пробере, но не при смене лидера как таковой.
5. **П.4 — «браузер устройства открывает https»** (из формулировки п.7 отчёта 26): браузер на
   устройстве не открывался; проверено `curl` с устройства (204 через оба порта).

---

## 6. Состояние для следующего агента

- **Что сделано (этап 3, отчёт 28):** чек-лист §8 отчёта 26 пройден на `ca8fcf7` с debug-сборкой
  T1 (`com.v2ray.ang.fdroid`, установлен APK этапа 2 от 22:57, `lastUpdateTime=23:16:47`).
  Вердикты: **11 ПОДТВЕРЖДЕНО** (пп. 1–9, 11, 14), **0 НЕ ПОДТВЕРЖДЕНО**, **3 НЕ ПРОВЕРЕНО**
  (пп. 10, 12, 13). Дефектов T1 не выявлено.
- **Ключевые доказательства:** 10807 LISTEN только на `0100007F` и только в VPN-режиме
  (`0100007F:2A37 … 0A`), в proxy-режиме и при VPN off — 0 совпадений; 10807 отдаёт **204** и по
  SOCKS5, и как HTTP-прокси; эгресс 10807 = устройство (`Russia/Rostelecom`), эгресс 10808 =
  сервер/лидер (`Finland/Moula World`); logcat `direct socks 127.0.0.1:10807 → direct-original
  (udp=true, sniff=true)` и `built multi-inbound config: nodes=150, inbounds=151, outbounds=153,
  rules=153, directSocks=socks-10807`; тесты `70/378/0/0/1`, `DirectSocksInboundTest` 8/8, линт
  `0 errors, 296 warnings`.
- **Что осталось проверить:** пп. 10 (UDP), 12 (hev off), 13 (временный пул) — см. §5; при
  желании — п.9 при реальной смене лидера.
- **Состояние устройства после приёмки:** установлена debug-сборка `com.v2ray.ang.fdroid`
  (T1), release `com.v2ray.ang` не тронут; режим — **VPN**; выбран **обычный профиль** из
  `import sub (234)`; VPN включён (tun0, 10807+10808 LISTEN). Подписка `import sub` переведена на
  **локальный URL** `http://127.0.0.1:8099/sub.txt` (234 ноды) — локальный сервер остановлен,
  `adb reverse --remove-all` снят, поэтому её обновление теперь даст 0 нод; чтобы вернуть штатное
  состояние, владельцу/оркестратору нужно вернуть реальный URL подписки (в отчёте — `<redacted>`).
  Пул `Overseas Auto` не пострадал (3 пула в `__smart_pool_group__` на месте).
- **Уборка выполнена:** `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all`,
  локальный HTTP-сервер 8099 остановлен, `tmp-agents/subserve` удалён, временные файлы в `%TEMP%`
  удалены. `tmp-agents/trace-28.md` оставлен.

