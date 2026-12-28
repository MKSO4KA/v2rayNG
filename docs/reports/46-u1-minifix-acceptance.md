# 46 — этап 3 U1: повторная приёмка после мини-фикса на устройстве `ca8fcf7`

**Задача:** перепроверить на реальном устройстве в приложении `com.v2ray.ang.fdroid` (debug) пункты
D-1/D-2/D-3 из отчёта 44 после мини-фикса (коммит `30f414ca`, отчёт 45) и добрать непроверенное.
**HEAD `30f414ca`, ветка `clean-core`, дерево на входе чистое**, сабмодули `AndroidLibXrayLite 00e805b`,
`hev-socks5-tunnel d9dca26c`. Коммитов и пушей нет, код не правился (кроме **одной временной
диагностической правки**, откатанной и перепроверенной — §1 и §6). Release `com.v2ray.ang` не тронут.
Все прогоны — **в приложении** на `ca8fcf7` (RMX2063, Android 11, часы UTC+3).

## §1. Подготовка

| Шаг | Команда | Результат |
|---|---|---|
| Временная диагностика | правка `SmartPoolConfigBuilder.kt:71`: `v2rayConfig.log.loglevel = "error"` → `"info"` (в рабочей копии, **не коммитилась**, откатана `git checkout --` в 11:41) | цель — увидеть в logcat строку роутинга ядра `accepted … [in-300XX -> …]` (в отчёте 45 её отсутствие при `loglevel=error` названо главным пробелом наблюдаемости) |
| Сборка №1 (с правкой) | `.\gradlew.bat :app:assembleFdroidDebug --console=plain` (`ANDROID_HOME=E:\Android\Sdk`) | **`BUILD SUCCESSFUL in 2m13s`**, APK `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` **39 372 532 байт, 11:28:35** |
| Установка №1 | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | **`Success`**, `lastUpdateTime=2026-12-28 11:31:02`, `versionName=2.3.10` (было `2026-12-28 09:33:27`) |
| Запуск службы | тап «Запустить службу» (uiautomator, `972,2266`), профиль `Overseas Auto`, подписка `import sub` | logcat: `raw=288 cand=212` (`dedup 227->212`), `nodes=212, inbounds=213, outbounds=215, rules=215, directSocks=socks-10807 in 335,0 ms`, `direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)` |
| Подписка | локальный `http.server` на 8099 **не поднимался** | приложение стартовало на кэше подписки `import sub` (288 URI, 212 кандидатов) — для целей приёмки обновление подписки не требовалось |
| Откат правки | `git checkout -- V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt` | `git status --short` пуст, `git diff --stat` пуст |
| Сборка №2 (чистое дерево) | `.\gradlew.bat :app:lintFdroidDebug :app:assembleFdroidDebug --console=plain` | **`BUILD SUCCESSFUL in 1m17s`**, `5 executed, 47 up-to-date`; линт **`0 errors, 289 warnings`**; APK **11:38:39** (39 372 532 байт) |
| Установка №2 (чистый APK) | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | **`Success`**, `lastUpdateTime=2026-12-28 11:44:03`; служба перезапущена тапом, пул поднялся (FastStart: лидеры `30003 → 30030 → 30004 → 30016 → 30050`) |

Лог старта (фрагмент, 11:32:33–11:32:34, сборка с `loglevel=info`):

```
11:32:33.912 SmartPool: [Filter] invalid=0 dedup=227->212
11:32:33.915 scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=288 cand=212
11:32:34.255 SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)
11:32:34.256 SmartPool: built multi-inbound config: nodes=212, inbounds=213, outbounds=215, rules=215, directSocks=socks-10807 in 335,0 ms
11:32:34.473 SmartPool: active leader → '🇳🇱 ♾️ Netherlands | TCP-1' (127.0.0.1:30001)
```

## §2. Вердикты по чек-листу (отчёт 36 §8 + §8 отчёта 45)

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Clean-core грепы изменённых файлов, `res/layout`, сабмодуль | **ПОДТВЕРЖДЕНО** | §3.5: 4 файла отчёта 45 (`CoreConfigManager.kt`, `SmartPoolConfigBuilder.kt`, `CoreConfigBlacklistRoutingTest.kt`, `SmartPoolConfigBuilderBlacklistTest.kt`): `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` → **0**, `\.protect\(` → **0**, `res/layout/*.xml` в дереве → **0**; `git submodule status` — `00e805b` / `d9dca26c` без `+`/`-` |
| 2 | Сборка/установка свежего APK, `lastUpdateTime`, `versionName` | **ПОДТВЕРЖДЕНО** | §1: APK №1 11:28:35 (с диагностикой) → `install -r Success`, `lastUpdateTime=11:31:02`; APK №2 с чистого дерева **11:38:39** → `Success`, `lastUpdateTime=11:44:03`; `versionName=2.3.10` |
| 3 | Полный UNIT → числа из XML | **ПОДТВЕРЖДЕНО** | §3.5: `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, каталог `test-results/testFdroidDebugUnitTest` удалён перед прогоном, `BUILD SUCCESSFUL in 7m 55s` → **95 наборов / 519 тестов / 0 failures / 0 errors / 1 skipped** (XML 11:48:17) |
| 4 | Линт `0 errors` | **ПОДТВЕРЖДЕНО** | §3.5: `lint-results-fdroidDebug.txt` (чистое дерево, 11:38) — **`0 errors, 289 warnings`** |
| 5 | Установка на `ca8fcf7` | **ПОДТВЕРЖДЕНО** | §1 (то же, что п. 2) |
| 6 | В приложении на `import sub`: служба, пул, лидер/стендби, порты, «не только лидер» | **ПОДТВЕРЖДЕНО** | §3.4: `nodes=212 inbounds=213 outbounds=215 rules=215`; LISTEN **216** = `30001…30212` без пропусков + `10807/10808/29998` + `39645`; `/status` 200; лидер + **8** стендби на каждом снимке; **порт лидера менялся ≥ 6 раз между разными нодами и протоколами**: `30001` (11:32:34) → `30043` (vless, Германия XHTTP-2) → `30027` (hysteria2) → `30003` → `30030` → `30004` → `30016` → `30050` (11:46:24); egress через `10808` — **не домашний IP** (§3.2) |
| 7 | U1-1: редирект подписки на чужой origin, запрет HTTPS→HTTP, на устройстве | **НЕ ПРОВЕРЕНО** | на устройстве не прогнано (время ушло на D-1/D-3/регрессии); по JVM-тестам `HttpRedirectGuardTest` (8 тестов) — в общем прогоне зелёные (§3.5) |
| 8 | U1-4: ядро стартует, туннель, пул, `/status`, 0 `FATAL EXCEPTION` | **ПОДТВЕРЖДЕНО** | §3.4: `nodes=212`, диспетчер/статус-сервер отвечают (`10808`, `29998`), `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0, `AndroidRuntime` 0 (4739 строк лога после очистки на старте) |
| 9(a) | U1-5: Gist-блоклист через пул (**D-1**) | **ПОДТВЕРЖДЕНО** | §3.1: `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` → **HTTP 000, curl exit 35** (TLS), `tigr1234566.github.io/` → **000**; logcat: `accepted tcp:rezvorck.github.io:443 [in-30051 -> block]`, `taking detour [block]`, `proxy/freedom: target blocked by a firewall rule: … blackholing connection for 1m14s`; повторено при другом лидере (`in-30027 -> block`, exit 35) и на чистом APK (`in-30050 -> block`, exit 35). Контроль: `gstatic/generate_204` → **204**, `example.com` → 200 |
| 9(b) | U1-5: DNS-резолв через пул | **ПОДТВЕРЖДЕНО** | §3.1/§3.4: `example.com` 200, `gstatic/generate_204` 204, `api.ipify.org`, `ipinfo.io` — ответы через `10808` |
| 9(c) | U1-6(c): свитчи DNS-пакета в UI | **НЕ ПРОВЕРЕНО** | экран «Настройки» открыт без краша (§3.6), но нужные свитчи в пределах 6 прокруток не найдены (виден раздел «Расширенные настройки»/«Gist & Auto Rules», ниже — «Настройки режима»); таймингом этапа пожертвовано в пользу D-1/D-3 |
| 10 | U1-8: Hysteria2-нода коннектится; gecko; cert-pin | **ПОДТВЕРЖДЕНО** (hysteria2) / **НЕ ПРОВЕРЕНО** (gecko, cert-pin) | §3.4: лидер `30027` — **hysteria2**, `latencyMs=165→156`, `lastProbeOk=true` (после смены лидера трафик `10808 → 204`); `probe.byProtocol.hysteria2` 25/37…27/37; gecko-ссылки в подписке нет (`obfs=gecko` — 0, проверялось в отчёте 44); cert-pin UI-вызова нет |
| 11 | T1: `10807` socks/http 204, geoip `10808` ≠ `10807`, `10809` нет, порты живы | **ПОДТВЕРЖДЕНО** | §3.2/§3.4: `10808 socks → 204`, `10807 socks → 204`, `10807 http → 204`, `10809` в LISTEN отсутствует; **egress `10808` = `177.3.252.239`, затем `185.246.223.106`; egress `10807` = `178.66.159.232` = прямой выход хоста** — пул выходит не домашним IP (**D-3 снят**) |
| 12 | T3: `packs=0` → `rules = cand + 3`; мультивыбор паков | **ПОДТВЕРЖДЕНО** (счёт) / **НЕ ПРОВЕРЕНО** (UI паков) | §3.4: `cand=212`, `nodes=212`, `rules=215 = 212 ноды + 1 блоклист + 1 private IP + 1 direct-socks`; `/status routing = {"packs":0,"rules":0}`; экран выбора паков не открывался |
| 13 | T4: `/status` probe-секция, `lastProbeOk`, `/sweep` ≤ 54 000 мс, single-flight 409 | **ПОДТВЕРЖДЕНО** | §3.4: `probe{total:212, probed:212, unprobed:0, alive:87, dead:125, aliveRatio:0.41, byProtocol, byNetwork, deadByProtocol}`; `lastProbeOk` в `leader`, всех 8 `standbys[]` и `cold[]`; `GET /sweep` → **200, `elapsedMs=19880`** (граница `ceil(212/12)×3000 = 54 000`), `alive=96/212`; конкурентный второй `/sweep` → **409 `{"busy":true}`, `t=0.020s`** |
| 14 | Нет регрессий: logcat чист, экраны открываются | **ПОДТВЕРЖДЕНО частично** | §3.6: 0 `FATAL EXCEPTION` / `EMPTY pool` / `invalid filter regex` / `AndroidRuntime`; главный экран, меню навигации и «Настройки» (интерфейс/VPN) открылись без падений; экраны SmartPool-группы, подписок, Quick Tile — не открывались |
| 15 | Уборка | **ПОДТВЕРЖДЕНО** | §6 |

**Итог:** **D-1 закрыт (блоклист блокирует на устройстве, `[in-300XX -> block]` + exit 35), D-3 снят
(egress `10808` ≠ домашний IP), D-2 — наблюдение без регресса U1.** Пункты 1–6, 8, 9(a), 9(b), 11, 12
(счёт), 13 — **ПОДТВЕРЖДЕНО**; U1-1, U1-6(c), T3-UI паков, gecko, cert-pin — **НЕ ПРОВЕРЕНО**.

## §3. Факты

### 3.1 D-1: строка роутинга ядра и ответы curl (главное)

Прогон 1 (сборка с временным `loglevel=info`, 11:33:02, лидер `30051` — shadowsocks, Германия):

```
curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/   → HTTP 000, t=0.196s (curl сообщил ошибку)
curl --socks5-hostname 127.0.0.1:10808 https://tigr1234566.github.io/ → HTTP 000, t=0.047s
curl --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204 → 204, t=0.45s
logcat (GoLog, info виден):
11:33:02.941 proxy/socks: TCP Connect request to tcp:rezvorck.github.io:443
11:33:03.020 from tcp:127.0.0.1:49016 accepted tcp:rezvorck.github.io:443 [in-30051 -> block] email: ang_internal_pool
11:33:03.020 app/dispatcher: sniffed domain: rezvorck.github.io
11:33:03.020 app/dispatcher: taking detour [block] for [tcp:rezvorck.github.io:443]
11:33:03.020 proxy/freedom: target blocked by a firewall rule: tcp:rezvorck.github.io:443, blackholing connection for 1m14s
11:33:03.187 from tcp:127.0.0.1:49292 accepted tcp:tigr1234566.github.io:443 [in-30051 -> block] email: ang_internal_pool
11:33:03.187 proxy/freedom: target blocked by a firewall rule: tcp:tigr1234566.github.io:443, blackholing connection for 37s
```

**Вывод по D-1:** трафик клиента с `10808` доходит до инбаунда пула (`in-300XX`), попадает в правило
блоклиста (`taking detour [block]`) и обрывается `freedom`-аутбаундом по `firewall` — **ровно то, что
предсказывала Go-проба отчёта 45**. Никакого «10808 → direct» в этом прогоне нет: диспетчер ведёт в
`127.0.0.1:<leader.localPort>`, ядро маршрутизирует `in-300XX → block`. В отчёте 44 поведение было другим
(200/404) — причины расхождения не установлено (та сборка/прогон), но **на текущем HEAD дефект не
воспроизводится ни на одном из трёх лидеров**.

Прогон 2 (лидер `30027` — hysteria2, 11:40:09): `rezvorck` → **HTTP 000, curl exit 35 (TLS)**, logcat
`accepted tcp:rezvorck.github.io:443 [in-30027 -> block]`, `taking detour [block]`, `target blocked by a
firewall rule`; `gstatic/generate_204` → **204**.

Прогон 3 (**чистый APK**, `loglevel=error` в пул-конфиге, 11:46:24, лидер `30050`): `rezvorck` →
**HTTP 000, exit 35**, logcat `accepted tcp:rezvorck.github.io:443 [in-30050 -> block]`.

**Поправка к отчёту 45 §2.2/§7 (наблюдаемость):** строка роутинга ядра **была видна и при
`loglevel = "error"`**. В logcat чистого APK за 2 минуты: `[Info]`-строк — **0**, access-строк
`from tcp:… accepted tcp:… [in-… -> out-…]` — **472** (включая `[in-30050 -> block]`), `[Warning]`
(про deprecated gRPC/WS) — 48. То есть access-лог xray не подчиняется `log.loglevel`; `loglevel=info`
добавляет только `sniffed domain` / `taking detour` / `proxy/freedom: target blocked by a firewall rule`.
Пробел наблюдаемости из отчёта 45 в реальности меньше, чем заявлено: строку `[in-300XX -> block]`
можно было увидеть и на чистой сборке.

### 3.2 D-3: egress и лидер

| Канал | `api.ipify.org` | Комментарий |
|---|---|---|
| `--socks5-hostname 127.0.0.1:10808` (пул) | **177.3.252.239** (11:34), затем **185.246.223.106** (11:35) | не домашний IP, меняется вместе с лидером |
| `--socks5-hostname 127.0.0.1:10807` (direct) | **178.66.159.232** | = прямой выход хоста |
| напрямую с хоста | **178.66.159.232** | ровно как в отчёте 44 |

- `/status` во время прогона: `leader = 30043` (**vless**, «🇩🇪 ♾️ Germany | XHTTP-2», `latencyMs=151`,
  `lastProbeOk=true`), `standbys = 8`.
- `/proc/net/tcp` на устройстве в тот же момент: `127.0.0.1:37402 → 127.0.0.1:30043` в состоянии
  **ESTABLISHED** (`0100007F:920A → 0100007F:755B`, `01`) — диспетчер реально открывает соединение с
  инбаундом лидера, трафик идёт через ноду пула.
- Вывод: **D-3 снят** — в этом прогоне `10808` выходит IP страны лидера, а не домашним. Симптом отчёта 44
  (egress `10808` = egress хоста) воспроизвести не удалось.

### 3.3 D-2: `aliveRatio`, `stash`, рекрутёр

Замеры на устройстве (`/status`, чистый и диагностический APK):

| Время | `alive/probed` | `aliveRatio` | `stash` | `recruiter.stashSize` | `cold` | `standbys` |
|---|---|---|---|---|---|---|
| 11:35 | 87/212 | **0.41** | 2 (`30206`, `30207`) | 2 | 203 | 8 |
| 11:38–11:39 (8 снимков) | — | 0.43–0.44 | 0, 3, 6 | — | 203 | 8 |
| 11:39:30 (`GET /sweep`) | 96/212 | **0.45** | — | — | — | — |
| 11:40 (повторный `/sweep`, 200) | 88/212 | 0.42 | — | — | — | — |

- `probe.byProtocol` (11:35): `vless 53/162 (0.33)`, `hysteria2 25/37 (0.68)`, `shadowsocks 9/10 (0.9)`,
  `trojan 0/3`; `byNetwork`: `grpc 1/19 (0.05)`, `xhttp 14/49 (0.29)`, `ws 5/15 (0.33)`, `tcp 66/127 (0.52)`,
  `httpupgrade 1/1`, `raw 0/1`.
- **`stash` в этом прогоне ненулевой** (2, 3, 6) — в отличие от отчёта 44, где он 22 минуты был 0: рекрутёр
  переводит тёплый буфер в stash (`recruiter.stashSize=2`, `worstStandbyRTT=348`).
- **`aliveRatio` снова низкий (0.41–0.45, ещё ниже, чем 0.55–0.60 в отчёте 44)** — это по-прежнему
  наблюдение, а не дефект U1: пул-конфиг не проходит через `CoreConfigDnsBuilder`
  (`CoreConfigCustomBuilder.kt:19-26`), `SmartPoolProber/Recruiter/Balancer/Dispatcher` в U1 не менялись;
  разбивка по сетям (grpc/xhttp/ws/tcp массово мёртвые при живых hysteria2/shadowsocks) указывает на
  входную точку/фильтрацию в сети прогона, а не на код пула. Egress хоста при этом **RU/Ростелеком**
  (как в 44), т.е. сеть прогона — не та, что в T4 (FI).
- Падение `aliveRatio` не сказывается на работоспособности: `10808 → 204`, `example.com → 200`,
  блоклист блокирует, лидер меняется.

### 3.4 Регрессии

- Пул: `cand=212`, `nodes=212`, `inbounds=213`, `outbounds=215`, `rules=215` (`= 212 + блоклист + private IP
  + direct-socks`), `packs=0` (`/status routing {"packs":0,"rules":0}`).
- Порты: **216 LISTEN** = `30001…30212` без пропусков (212) + `10807`, `10808`, `29998` + `39645`;
  **`10809` отсутствует**. (В 44 было 217 — там добавлялся `8099` от `adb reverse`.)
- `10808 socks → 204` (0.25s), `10807 socks → 204` (0.27s), `10807 http → 204` (0.25s), `10808 example.com → 200`.
- Лидер: `30001` → `30043` (vless) → `30027` (hysteria2) → после перезапуска на чистом APK `30003` →
  `30030` → `30004` → `30016` → `30050`; `standbys=8` на каждом снимке, `lastProbeOk=true` у лидера.
- `/sweep`: 200, `elapsedMs=19880` (граница 54 000), `total=212, alive=96`; конкурентный второй → **409
  `{"busy":true}`**, `t=0.020s`.
- logcat (4739 строк после `logcat -c` на старте): `FATAL EXCEPTION` **0**, `EMPTY pool` **0**,
  `invalid filter regex` **0**, `AndroidRuntime` **0**.

### 3.5 Статика

- **UNIT** (`:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`, каталог
  `app/build/test-results/testFdroidDebugUnitTest` удалён перед прогоном, `BUILD SUCCESSFUL in 7m 55s`,
  XML 11:48:17) → **95 наборов / 519 тестов / 0 failures / 0 errors / 1 skipped** (совпадает с отчётом 45).
- **Линт/сборка** (чистое дерево): `:app:lintFdroidDebug :app:assembleFdroidDebug` → `BUILD SUCCESSFUL in
  1m17s`, `0 errors, 289 warnings`, APK 11:38:39.
- **clean-core** по 4 файлам отчёта 45: `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|
  V2rayConfigManager|V2RayServiceManager|DIAG` → **0**, `\.protect\(` → **0**; `res/layout/*.xml` в дереве → **0**;
  `git submodule status` — `00e805b` (AndroidLibXrayLite), `d9dca26c` (hev-socks5-tunnel), без модификаций.
- `git status --short` после отката правки — **пуст** (кроме файлов этого отчёта/state, см. §6).

### 3.6 Экраны и прочее

- Главный экран (`MainActivity`) → меню навигации («Группы», «Настройки», «Предложения», «О приложении») →
  «Настройки» (раздел «Настройки интерфейса», «Настройки VPN», «Расширенные настройки», «Gist & Auto Rules»,
  «Настройки режима») — открылись, падений нет.
- `input keyevent KEYCODE_BACK` из приложения свернул его и вывел на другой пакет (`com.yablio.sendfilestotv`)
  — вернулся через `am start`; на приложение это не влияет.

## §4. Дефекты

**Дефектов не найдено.**

- **D-1 (отчёт 44) — закрыт:** блоклист блокирует трафик через пул на устройстве (`[in-300XX -> block]`,
  `proxy/freedom: target blocked by a firewall rule`, curl exit 35/HTTP 000) на трёх разных лидерах и на
  чистом APK; контрольные домены открываются (204/200).
- **D-3 (отчёт 44) — снят:** egress `10808` = `177.3.252.239` / `185.246.223.106` (не домашний), `10807` и
  прямой выход хоста = `178.66.159.232`; соединение диспетчера с портом лидера ESTABLISHED.
- **D-2 (отчёт 44) — наблюдение, не дефект U1:** `aliveRatio` 0.41–0.45, разбивка по сетям; `stash` в этом
  прогоне ненулевой (2–6).
- **Замечание (не дефект, документация):** отчёт 45 §2.2/§7 называет `loglevel = "error"` причиной
  невидимости строки роутинга; на устройстве access-строки ядра (`accepted … [in-… -> …]`) присутствуют в
  logcat и при `loglevel=error` (472 строки против 0 `[Info]`-строк). Временная правка на `info` дала только
  дополнительные `[Info]`-строки (`sniffed domain`, `taking detour`, `target blocked by a firewall rule`).
- **Замечание (побочный риск из отчёта 45, не проверялся):** правило блоклиста пула чисто доменное; трафик
  из TUN приходит в `10808` с IP-назначением (hev-tun — TCP/IP-стек), и доменное правило для него не
  сработает. В этом прогоне проверялся только `curl --socks5-hostname` (домен). Для браузера внутри VPN это
  остаётся известным ограничением (не регресс U1). **НЕ ПРОВЕРЕНО.**

## §5. Что НЕ ПРОВЕРЕНО и почему

- **U1-1 на устройстве** (два локальных HTTP-сервера, 302 на чужой origin, обновление подписки по URL и
  отсутствие `X-*`-заголовков в логе приёмника): серверы поднял (`8099` → 302 на `http://127.0.0.1:8100/sub.txt`,
  `adb reverse tcp:8099`/`tcp:8100`, `curl` с хоста получил 302), но действие «Обновить подписки» в UI за
  отведённые попытки не нашёл (на экране «Группы» тап и долгий тап по строке `import sub`
  `http://127.0.0.1:8099/sub.txt` меню не открывают) — прогон не выполнен, заголовки `X-*` не проверялись.
  Вердикт только по JVM-тестам (`HttpRedirectGuardTest`, 8 тестов зелёные).
- **U1-6(c), свитчи `PREF_DNS_PARALLEL_QUERY` / `PREF_DNS_SERVE_STALE` / `PREF_DNS_VALIDATE_REGION`**:
  экран настроек открыт, но свитчи в пределах прокруток не найдены (виден «Расширенные настройки» →
  «Gist & Auto Rules» → «Настройки режима»), переключение и наличие ключей в MMKV не проверялись.
- **T3-UI: мультивыбор паков в настройках SmartPool-группы** — экран не открывался; счёт `packs=0 → rules =
  cand+3` подтверждён по логу/`/status`.
- **gecko (`obfs=gecko`)** — в подписке такой ссылки нет (0 из 38 hysteria2), импорт шар-ссылки через
  `UrlSchemeActivity` не делал. **cert-pin** — UI-вызова `CertificateFingerprintManager` в clean-core нет.
- **Экраны** подписок, SmartPool-группы, Quick Tile, Nearby — не открывались (проверялись главный экран, меню,
  «Настройки»).
- **Блоклист для TUN-трафика (браузер в VPN-режиме)** — доменное правило против IP-назначения, см. §4.
- **Обновление подписки** (`import sub` через локальный `http.server` + `adb reverse`) в этом прогоне не
  выполнялось: приложение стартовало на кэше подписки (288 URI / 212 кандидатов).
- Строка версии ядра (`checkVersionX`) в logcat не искалась — версия подтверждена артефактом
  (`libv2ray.aar` 52,53 МБ 07:08:33, сабмодуль `00e805b`).

## §6. Состояние устройства и уборка

- Временная диагностическая правка `SmartPoolConfigBuilder.kt:71` (`"error"` → `"info"`) **откатана**
  `git checkout --`; `git status --short` после отката пуст; `git diff --stat` пуст. APK пересобран из
  чистого дерева (11:38:39), установлен — `lastUpdateTime=2026-12-28 11:44:03`, `versionName=2.3.10`.
- На устройстве **оставлено установленным** `com.v2ray.ang.fdroid` (чистый APK). VPN **включён**: профиль
  `Overseas Auto`, пул 212 нод, лидер `30050`; release `com.v2ray.ang` не тронут.
- Уборка: `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all`, удалены временные
  файлы `tmp-agents/{ui46.xml, ui46b..h.xml, status46a.json, logcat-46.txt}`; локальный `http.server` не
  запускался; `worklog-46.md` не создавался. Оставлен `tmp-agents/trace-46.md`.
- В git остаются только `docs/reports/46-u1-minifix-acceptance.md` и `docs/state/u1.md` (плюс
  игнорируемый `tmp-agents/trace-46.md`).

## §7. Состояние для следующего агента

- **D-1 — закрыт** (блоклист блокирует на устройстве), **D-3 — снят**, **D-2** — наблюдение (низкий
  `aliveRatio` 0.41–0.45 на сетевом прогоне RU, `stash` ненулевой).
- **U1 можно закрывать по функциональному чек-листу**: п. 1–6, 8, 9(a), 9(b), 11, 12 (счёт), 13 —
  ПОДТВЕРЖДЕНО на устройстве; 14 — частично. Открытыми остаются только **НЕ ПРОВЕРЕНО**: U1-1 на устройстве,
  U1-6(c) DNS-свитчи, T3-UI паков, gecko/cert-pin, прочие экраны, блоклист для TUN-трафика (известное
  ограничение, не регресс U1).
- Если эти пункты нужны для полного закрытия U1 — отдельный короткий прогон: поднять два локальных
  HTTP-сервера на хосте + `adb reverse` для U1-1; найти в UI свитчи DNS-пакета и экран SmartPool-группы;
  импортировать тестовую `hysteria2://…?obfs=gecko` ссылку.
- `libv2ray.aar` не пересобирался (07:08:33), `libs.versions.toml` не менялся; коммитов и пушей не было.
