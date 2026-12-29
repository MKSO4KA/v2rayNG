# Отчёт 63 — T7, этап 3 (приёмка на устройстве): Gist-блоклист в VPN-режиме vs proxy-only

- Дата: 2026-12-29 (устройство, UTC+3). Ветка `clean-core`, HEAD `2195c4d7` (дерево чистое).
- Задача (слова владельца): «для работы только сокс на порту 10808 чёрный список с гиста можно не делать».
- Что принималось: этап 2 (отчёт 62, коммит `8fa93aae`) — блоклист применяется только при
  `SettingsManager.isVpnMode() == true`, в proxy-only правило пропускается с INFO-логом
  `SmartPool: proxy-only mode — Gist blacklist skipped (patterns=N)`; аутбаунд `block` остаётся всегда.
- **Вердикт: `PASS`** (с оговорками §5: часть покрытия не прогонялась на устройстве).

## 1. Подготовка

### 1.1 Соответствие кода и APK

| Проверка | Результат |
|---|---|
| `git diff 8fa93aae..HEAD --stat -- V2rayNG` | пусто → Android-код с этапа 2 не менялся |
| установленный APK | `com.v2ray.ang.fdroid`, versionName 2.3.10, `lastUpdateTime` 2026-12-29 01:12:13 (этап 2) |
| пересборка / `install -r` | **не выполнялись** — не потребовались (код на устройстве = код `8fa93aae`) |
| `git status --short` (до и после) | чисто |

Строка `built multi-inbound config` присутствует в `8fa93aae` (`SmartPoolConfigBuilder.kt:172-179`,
гейт `if (validNodes.size > 128)` — при `nodes=158` гейт проходит).

### 1.2 Состояние устройства до теста

- `v2rayng_ui__app_status`: `foreground=com.v2ray.ang.fdroid`,
  `foreground_activity=…ui.main.MainActivity`, `is_target:true`, `safe_to_tap:true`,
  `wakefulness=Awake`, `keyguard=false`. UI-процесс pid 19463, даемон (служба+ядро+пул) pid 20453.
- `tun0` — `10.10.14.1/30`, `UP`; служба/VPN были включены.
- `/status` → **200**, 10 секций, `pool.total=158 / available=158`, `leader.port=30035`
  (France | Hysteria2-1), `probe` 7–9 alive из 158, `routing {packs:0, rules:0}`.
- Тестовая база: подписка `import sub`, активный профиль пула **`Overseas Auto`** (158 нод, лимит 256).
- Пробросы: `adb -s ca8fcf7 forward tcp:29998 tcp:29998`, `tcp:10808`, `tcp:10807`.

### 1.3 Как ходил в UI (только обвязка T10/MCP)

Все действия — через `v2rayng_ui__*` (ни одного сырого `adb shell input`/`am start` стороннего пакета):

1. `app_status` → `ui_dump` → `tap(desc="Остановить службу")` (кнопка `bounds[947,2241,997,2291]`).
2. `tap(desc="Открыть меню навигации")` → `tap(text="Настройки")`.
3. `swipe(up)` ×2 → пункт называется **«Режим»** (раздел «Настройки режима», не «Режим работы»).
4. `tap(text="Режим")` → диалог с вариантами **«VPN»** и **«Прокси»** (русская подпись `Proxy only`) →
   `tap(text="Прокси")` → `ui_dump` подтвердил значение «Прокси».
5. `key(back)` → `app_status` (MainActivity) → `tap(desc="Запустить службу")`.
6. Обратно: `tap(desc="Остановить службу")` → меню → «Настройки» → 2 свайпа → `tap(text="Режим")` →
   `tap(text="VPN")` → `key(back)` → `tap(desc="Запустить службу")`.

Всплывающих меню ⋮ не открывал; `focus_mismatch` (D-1) не возникал ни разу; `force-stop` не понадобился.

### 1.4 Два методических замечания (важны для воспроизводимости)

1. **Строки билдера читаются из кольца `GET /log` (T8), а не из logcat.** При старте ядра GoLog на
   уровне info заливает буфер (`accepted tcp:...` от проб), и строки `SmartPool: built multi-inbound
   config` / `proxy-only mode — Gist blacklist skipped` вытесняются за секунды. Кольцо `GET /log`
   (tee из `LogUtil`, `SmartPoolLogRing`) хранит их с историей по процессам. Дальше все цитаты лога
   билдера — оттуда, с UTC-метками (`logcat` даёт локальное UTC+3).
2. **Ловушка `--noproxy '*'`.** Локальный HTTP — с `--noproxy '*'`, SOCKS — без него. Один замер
   (`curl --noproxy '*' --socks5-hostname 127.0.0.1:10807 …`) вернул 204, потому что `--noproxy`
   отключил SOCKS и curl пошёл напрямую с хоста; перепроверено без `--noproxy` (см. §3.4).

## 2. Вердикты

| # | Пункт чек-листа | Вердикт | Доказательство |
|---|---|---|---|
| 1 | База VPN on: target-приложение, служба/VPN/пул живы | **ПОДТВЕРЖДЕНО** | `app_status` is_target; `tun0 10.10.14.1/30`; `/status` 200, pool 158/158, leader 30035 |
| 2 | VPN: блоклист работает | **ПОДТВЕРЖДЕНО** | curl `rezvorck.github.io` → http 000, **exit 35**; GoLog `[in-30035 -> block]`; контроль `gstatic` → 204 |
| 3 | Переключение на Proxy only через обвязку | **ПОДТВЕРЖДЕНО** | цепочка `v2rayng_ui__*`, UI показал «Прокси» (диалог «VPN»/«Прокси») |
| 4 | Proxy only: блоклист пропущен | **ПОДТВЕРЖДЕНО** | INFO `proxy-only mode — Gist blacklist skipped (patterns=2)`; `rules` 161 → **159**; `rezvorck` → **http 200, exit 0**, GoLog `[in-30035 -> out-30035]`; `gstatic` → 204; `/status` 200 |
| 5 | Возврат в VPN | **ПОДТВЕРЖДЕНО** | `rules` снова **161**, новой строки skip нет; `rezvorck` → exit 35 + `[in-30035 -> block]`; `gstatic` → 204 |
| 6 | Регрессии | **ПОДТВЕРЖДЕНО** (с оговоркой по стендби) | 10808/10807 socks → 204, 10807 http → 204, 10809 → 000; `/status` 200 (10 секций), `/` и `/stream` — те же секции, `/log` 200 `text/plain`, `/sweep` 200; порты: 158 пула + 10807 + 10808 + 29998; лидеров 6 разных; `FATAL 0`, `EMPTY pool 0`, `invalid filter regex 0`. **Стендби 5/8** (`STANDBY_CAPACITY=8`) — кольцо прогревается после 4 перезапусков службы за сессию |
| 7 | Статика | **ПОДТВЕРЖДЕНО** | XML **115 / 667 / 0 / 0 / 1**; линт **0 errors, 289 warnings**; clean-core гребы 0/0/0; `git diff` пуст |
| 8 | Уборка и состояние устройства | **ПОДТВЕРЖДЕНО** | пробросы сняты; устройство в VPN-режиме, пул жив, foreground — MainActivity; временные файлы удалены |

## 3. Факты

### 3.1 VPN on — блоклист применяется

```
тап «Остановить службу» → тап «Запустить службу» (режим VPN, переключений не было)
GET /log: 2026-12-29T00:07:56.142Z INFO SmartPool[20453] SmartPool: built multi-inbound config:
  nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 180,5 ms
GET /log: 2026-12-29T00:07:55.960Z INFO SmartPool[20453] SmartPool: building multi-inbound config
  for 'Overseas Auto', found 158 nodes (limit: 256)
```

- `rules = 161 = 158 + 3`: 158 правил `in-3000X → out-3000X` + **блоклист** + `PRIVATE_IP_LIST` +
  `socks-10807 → direct-original`. `inbounds = 159 = 158 + socks-10807`.
- `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` → `http=000`, **exit 35**.
- GoLog: `from tcp:127.0.0.1:38490 accepted tcp:rezvorck.github.io:443 [in-30035 -> block] email: ang_internal_pool`.
- Контроль: `curl --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204` → **204**, exit 0.
- LISTEN (разбор `/proc/net/tcp`): пул `30001..30158` = 158 портов, `10807` LISTEN.

### 3.2 Proxy only — блоклист пропущен

Переключение в UI: «Режим» → «Прокси»; служба перезапущена через обвязку.

```
GET /log: 2026-12-29T00:34:17.760Z INFO SmartPool[20453] SmartPool: proxy-only mode — Gist blacklist skipped (patterns=2)
GET /log: 2026-12-29T00:34:17.776Z INFO SmartPool[20453] SmartPool: built multi-inbound config:
  nodes=158, inbounds=158, outbounds=160, rules=159, directSocks=socks-10807 in 92,2 ms
```

- **INFO-строка ровно та, что заложена этапом 2**, и `patterns=2` (блоклист с Gist непуст).
- `rules` упал `161 → 159`; `inbounds` `159 → 158`; `outbounds` `161 → 160`.
- Прогон домена: `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` →
  **http 200, exit 0** (не блокируется; соединение реально прошло через пул).
- GoLog: `from tcp:127.0.0.1:40648 accepted tcp:rezvorck.github.io:443 [in-30035 -> out-30035] email: ang_internal_pool`
  — маршрут в ноду, **строки `-> block` для этого домена нет**.
- Контроль: `gstatic/generate_204` → **204**, exit 0; `/status` → 200.

**Разбор чисел `rules` (важное уточнение к ожиданию «cand+2»).** В proxy-only разница не 1, а **2**:
`-1` — пропущенное правило блоклиста (цель T7) и `-1` — отсутствует правило `socks-10807` и сам
инбаунд `socks-10807`, потому что `CoreDirectSocks.shouldEnable(vpnMode, localProxyEnabled, …)` =
`vpnMode && …` («raise 10807 only in VPN mode», `core/CoreDirectSocks.kt`), а T7 этот файл не трогал.
Подтверждение: в proxy-only `10807` в `/proc/net/*` **не слушается** (в VPN — слушается), а
`curl --socks5-hostname 127.0.0.1:10807 …` без `--noproxy` → **exit 97 / http 000**.
Итого: proxy-only `rules = 158 + 1 (private IP) = 159`, VPN `rules = 158 + 3 = 161`. Это штатное
поведение, не регрессия T7; ожидание «cand+2» в отчёте 62 не учитывало 10807.

### 3.3 Возврат в VPN

```
GET /log: 2026-12-29T00:43:04.789Z INFO SmartPool[20453] SmartPool: built multi-inbound config:
  nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 91,0 ms
число строк «blacklist skipped» в кольце за всю сессию: 1 (только 00:34:17 — proxy-only)
```

- `rezvorck.github.io` через 10808 → `http=000`, **exit 35**; GoLog
  `accepted tcp:rezvorck.github.io:443 [in-30035 -> block]`.
- `gstatic` → **204**, exit 0. `tun0 10.10.14.1/30` UP.

### 3.4 Регрессии (в VPN-режиме, после возврата)

| Проверка | Результат |
|---|---|
| `10808` socks → `gstatic` | 204, exit 0 |
| `10807` socks → `gstatic` | 204, exit 0 |
| `10807` как HTTP-прокси (`-x http://127.0.0.1:10807`) | 204, exit 0 |
| `10809` socks | http 000, exit 7 (слушателя нет) |
| `/status` | 200, 10 секций: `cold, leader, memory, pool, probe, recruiter, routing, standbys, stash, subUpdate` |
| `GET /` | 200, `application/json`, тот же набор секций (значения счётчиков пула меняются между запросами) |
| `GET /stream` | 200, `application/json`, тот же набор секций, `routing {packs:0, rules:0}` |
| `GET /log` | 200, `text/plain; charset=utf-8`, ~200 КБ, 1407 строк кольца |
| `GET /sweep` | 200, `{"elapsedMs":19338,"total":158,"alive":8,"dead":150,…}` |
| LISTEN-порты | пул `30001..30158` (158) + `10807` (tcp) + `10808` (tcp6 ::ffff:127.0.0.1) + `29998` (tcp6) |
| лидер | 6 разных лидеров в кольце (405 калибровок): Netherlands Hysteria2-2 ×251, France Hysteria2-1 ×140, Moldova Shadowsocks ×6, Finland WebSocket-3 ×4, Netherlands TCP-3 ×2, Italy Shadowsocks-1 ×2 |
| `FATAL EXCEPTION` (`logcat -s AndroidRuntime`) | 0 |
| `EMPTY pool` | 0 |
| `invalid filter regex` | 0 |
| стендби | **5 из 8** (`STANDBY_CAPACITY = 8`) — кольцо прогревается (4 перезапуска службы за сессию); `recruiter` при этом добирает ноды в тёплый буфер |

### 3.5 Статика

| Проверка | Результат |
|---|---|
| `test-results\testFdroidDebugUnitTest\*.xml` (115 файлов) | **115 наборов / 667 тестов / 0 failures / 0 errors / 1 skipped** |
| `lint-results-fdroidDebug.txt` | **0 errors, 289 warnings** |
| clean-core грепы по 4 файлам (`CoreConfigManager.kt`, `SmartPoolConfigBuilder.kt`, `SmartPoolConfigBuilderBlacklistTest.kt`, `CoreConfigBlacklistProxyOnlyTest.kt`) | `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` = **0**; `\.protect\(` = **0**; `println\(` = **0** |
| `git diff 8fa93aae..HEAD --stat -- V2rayNG` | пусто |
| `git status --short` | пусто |

### 3.6 Журнал обвязки (выдержки)

- `app_status` перед каждым UI-действием: `is_target:true`, `safe_to_tap:true`, `foreground` совпадает до и после тапа (все ответы `tap` содержат `foreground_before=foreground_after=com.v2ray.ang.fdroid`).
- `tap(desc="Остановить службу")` → `[972,2266]`; `tap(desc="Запустить службу")` → `[972,2266]` (3 раза за сессию: VPN-перезапуск, proxy-only, возврат VPN).
- `tap(text="Настройки")` → `[212,654]`; `tap(text="Режим")` → `[83,2145]`; `tap(text="Прокси")` → `[573,1276]`; `tap(text="VPN")` → `[573,1177]`.
- `swipe(up)` ×2 в настройках (`[540,2160,540,240]`, `[540,2220,540,180]`); пункт «Режим работы» в этом билде **отсутствует** — он называется «Режим».
- Ни одного `ok:false`, кроме двух `no_match` при поиске «Режим работы» (ожидаемо — пункт назван иначе).

## 4. Дефекты

**Дефектов не найдено.** Механизм T7 на устройстве работает в обе стороны: VPN применяет Gist-блоклист,
proxy-only его пропускает, возврат в VPN восстанавливает.

**Наблюдения (не дефекты):**
1. Ожидание отчёта 62 «в proxy-only `rules = cand + 2`» не подтвердилось: фактически `cand + 1 = 159`,
   потому что в proxy-only не поднимается `socks-10807` (`CoreDirectSocks.shouldEnable` требует
   `vpnMode`). Разница с VPN — 2 правила, из них одно — пропущенный блоклист.
2. Стендби `5/8` вместо `8/8` (отчёт 69) — следствие четырёх перезапусков службы за сессию;
   кольцо прогревается, `pool.available=158/158`.
3. Строки билдера вытесняются из logcat за секунды (GoLog info-поток); для приёмки нужен `/log`.

## 5. Что НЕ ПРОВЕРЕНО

- **Второй домен блоклиста** (`tigr1234566.github.io`) и паттерны `ip:`/`geoip:` отдельно не
  прогонялись: в кольце `patterns=2`, поведение проверено на `rezvorck.github.io`.
- **Путь A** (`CoreConfigManager.configureRouting` — обычный одиночный профиль, не пул) на устройстве
  в proxy-only не прогонялся; на устройстве проверялся путь B (профиль пула `Overseas Auto`).
  Путь A покрыт юнит-тестом `CoreConfigBlacklistProxyOnlyTest` (3 теста, зелёные).
- **Паки T3** (`routing.packs=0` у профиля) — «аутбаунд `block` на месте при непустых паках в
  proxy-only» на устройстве не прогонялось; покрыто тестом
  `SmartPoolConfigBuilderBlacklistTest.proxyOnlyKeepsRoutingPacksAndBlockOutbound`.
- **Нестандартные порты SOCKS/HTTP** (условие T7 сознательно не смотрит на порт 10808) — не проверялось.
- **Пересборка/`install -r`** не выполнялись: `git diff 8fa93aae..HEAD -- V2rayNG` пуст, APK на
  устройстве соответствует коду этапа 2.
- Всё перечисленное — `НЕ ПРОВЕРЕНО` на устройстве, а не «подтверждено» по документам.

## 6. Состояние устройства и уборка

- Устройство `ca8fcf7` в **VPN-режиме**: `tun0 10.10.14.1/30` UP, служба запущена, профиль
  `Overseas Auto` (пул 158 нод), `/status` 200 (`pool 158/158`, `leader 30035`,
  `standbys 5`, `probe 9/158`, `routing {packs:0, rules:0}`).
- `foreground` — `com.v2ray.ang.fdroid`, `MainActivity` (главный экран), `is_target:true`.
- `adb -s ca8fcf7 forward --remove-all` и `reverse --remove-all` выполнены (списки пусты).
- Временные файлы удалены: `tmp-agents/t7-ports-63.py`, `tmp-agents/t7-compare-63.py`
  (в репозиторий не попали, `git status --short` пуст).
- Оставлено: `tmp-agents/trace-63.md`, `tmp-agents/ui-harness.log`, `tmp-agents/shots/`.
- Приложение оставлено установленным; release-пакет `com.v2ray.ang` не трогался.
- Код не правился, коммитов и пушей нет.

## 7. Состояние для следующего агента

- **T7 можно закрывать**: вердикт этапа 3 — `PASS`; критерии владельца выполнены на реальном
  устройстве **внутри приложения** `com.v2ray.ang.fdroid` (debug), прогон без обвязки не
  засчитывался бы, и он сделан целиком через `v2rayng_ui__*`.
- Открытые оговорки (не блокируют закрытие): §5 — «НЕ ПРОВЕРЕНО» по пути A на устройстве, второму
  домену, паттернам `ip:`/`geoip:`, пакам T3 и нестандартным портам; §4 наблюдение 1 (числа `rules`
  в proxy-only: `cand+1`, а не `cand+2`).
- Следующий — **T9 (отчёт 64)**. Устройство оставлено в рабочем VPN-режиме с живым пулом и
  v2rayNG на главном экране; пробросы сняты — следующему агенту нужно поднять
  `adb forward tcp:29998/10808/10807` заново.
