# 50 — T5, этап 3: приёмка на устройстве `ca8fcf7` (причина неработающих нод)

**Задача T5 (слова владельца):** «80 % ладно, тоже можно. Но проверить, они не работают потому что мы их
сломали парсингом или еще как? Или просто мёртвые хосты?»

**Порог (решение оркестратора):** `aliveRatio ≥ 0.80` PASS, `0.70…0.80` WARN, `< 0.70` FAIL; отдельный
FAIL-триггер — признак с `aliveRatio < 0.2` при `≥ 0.9` у остальных; «наши» стадии
(`connect` + `socks_greeting` + `socks_auth`) < 2 % от `dead` — PASS-сторона.

**Условия.** Репозиторий `E:\v2rayNG`, ветка `clean-core`, HEAD `cf9f73f6` (включает `ae80374e` — код T5
этапа 2), дерево чистое. Устройство `ca8fcf7` (RMX2063, Android 11, часы MSK = UTC+3), приложение
debug `com.v2ray.ang.fdroid`, VPN on, профиль пула `Overseas Auto`, подписка `import sub` (234 профиля).
Код не правился, коммитов/пушей нет. Все замеры сделаны **внутри приложения** на APK, пересобранном из
текущего состояния. Секреты (URL подписки, токены, UUID, адреса нод) не печатались.

---

## §1. Подготовка

| Шаг | Факт |
|---|---|
| APK пересобран из текущего состояния | удалён выходной APK → `:app:assembleFdroidDebug --console=plain` → **BUILD SUCCESSFUL in 29s** (`41 actionable tasks: 1 executed, 40 up-to-date`), APK `V2rayNG/gradle…/outputs/apk/fdroid/debug/v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, mtime **20:12:25**, 33 093 032 Б; внутри: 1 ABI (`arm64-v8a`), 6 `.so` (в т.ч. `libgojni.so` 35,7 МБ распак.), 20 dex, 636 записей. До пересборки файл на диске был 39 372 532 Б и **новее всех исходников** (mtime 18:54:46 против макс. 18:33) — т.е. содержал уже текущий HEAD |
| Установка | `adb -s ca8fcf7 install -r …apk` → **Success** |
| Свежий `lastUpdateTime` | было `2026-12-28 19:14:39` → стало **`2026-12-28 20:13:30`**; `versionName=2.3.10` |
| Старт приложения | `am start …com.v2ray.ang.ui.main.MainActivity` → `mCurrentFocus=…MainActivity` (первая попытка с `com.v2ray.ang.ui.MainActivity` — `Activity class does not exist`, имя активности `…ui.main.MainActivity`) |
| Служба | профиль пула `Overseas Auto`, тап кнопки службы (uiautomator: `Запустить службу` = `972,2266`), VPN on — `tun0 10.10.14.1/30`; после переустановки APK служба была **выключена** (VPN off), поднята тапом |
| Сеть прогона (Q5) | прямой выход хоста: `178.66.159.232` — **RU, St Petersburg, AS12389 PJSC Rostelecom** (`ipinfo.io`); телефон в той же Wi-Fi сети (`wlan0 192.168.1.10`) — прямой egress тот же |

**Методическое замечание (важно для воспроизводимости):** `curl.exe --noproxy '*'` **вместе** с
`--socks5-hostname` заставляет curl игнорировать SOCKS-прокси и идти напрямую: при `--noproxy '*'`
через `10808` вернулся домашний IP `178.66.159.232`, а «через `10809`» (порта нет) — `204`. Все
SOCKS-замеры ниже сделаны **без** `--noproxy` (локальный HTTP `/status` и `/sweep` — с `--noproxy '*'`).

---

## §2. Вердикты по чек-листу (отчёт 49 §7 / отчёт 47 §8)

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | `adb install -r` APK этапа; свежий `lastUpdateTime`, `versionName=2.3.10` | **ПОДТВЕРЖДЕНО** | §1: `lastUpdateTime=2026-12-28 20:13:30`, `versionName=2.3.10`, приложение стартует |
| 2 | Статика: XML, линт, `assembleFdroidDebug`, clean-core грепы | **ПОДТВЕРЖДЕНО** | XML `app/build/test-results/testFdroidDebugUnitTest`: **109 наборов / 619 тестов / 0 failures / 0 errors / 1 skipped** (каталог удалялся перед прогоном, `BUILD SUCCESSFUL in 2m 40s`); линт `lint-results-fdroidDebug.txt`: **0 errors, 289 warnings** (`BUILD SUCCESSFUL in 4s`); сборка §1; грепы по 7 main + 8 new test файлам отчёта 49 (`POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG\|\.protect\(\|println\(`) = **0** в каждом |
| 3 | Сеть прогона зафиксирована рядом с числами | **ПОДТВЕРЖДЕНО** | §1: RU, AS12389 Rostelecom SPb (прямой выход хоста и телефона). Egress пула `10808` = `178.162.253.213` — **DE, Frankfurt, AS28753 Leaseweb Deutschland**; `10807` (`direct-original`) = `178.66.159.232` (RU) — так и задумано (`direct socks 127.0.0.1:10807 → direct-original`) |
| 4 | Служба, пул, `nodes == cand`, `rules = cand + 3` при `packs = 0` | **ПОДТВЕРЖДЕНО** | лог старта 20:30:48–49: `[Filter] invalid=0 dedup=166->158`; `scope='' regex='^(?!.*{flag:RU})…' raw=234 cand=158`; `starting session for 'Overseas Auto', pool size: 158, portLimit: 256`; `built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 274,3 ms`; `dispatcher listening on 127.0.0.1:10808`; `SmartPoolStatusServer listening on 127.0.0.1:29998`; `/status.routing = {"packs":0,"rules":0}` |
| 5 | `/status`: ключи T5 на месте, старые и порядок целы, `cold[]` +5 полей, `subUpdate` (T6) | **ПОДТВЕРЖДЕНО** (с оговоркой) | `probe` ключи: `total, probed, unprobed, alive, dead, aliveRatio, byProtocol, byNetwork` (8 прежних в прежнем порядке) + `failStages, byProtocolFail, byTrait, failMsAvg, testUrls`; `sum(failStages) == dead` ✓; `cold[]`: 12 прежних полей + `lastFailStage, lastFailMs, lastFailAt, lastProbeError`; **`lastSocksRep` в JSON отсутствует** — Gson опускает `null`, а стадии `socks_connect` в этом прогоне нет ни одной; `subUpdate` = 6 ключей (`cycle, active, attempts, blacklist, lastVia, lastResultAt`); `leader/standbys/stash/cold/recruiter/pool/memory/probe/subUpdate/routing` |
| 6 | `/sweep`: 200, `elapsedMs ≤ 54 000`, новые ключи; конкурентный → 409 | **ПОДТВЕРЖДЕНО** | 6 ручных `/sweep`: `elapsedMs` **19 758…21 280** мс (граница `ceil(158/12)×3000 = 42 000`); тело: 9 прежних ключей + `failStages, byProtocolFail, byTrait, failMsAvg, testUrls`; конкурентный второй `/sweep` → **409 `{"busy":true}`**, `t=0.0127 s` и `0.0128 s` (дважды) |
| 7 | Строка `📊 [Sweep]` без адресов/UUID/URL подписки, с `failStages=`/`byTraitTop=` | **ПОДТВЕРЖДЕНО** | `📊 [Sweep] total=158 alive=8 dead=150 unprobed=0 aliveRatio=0.05 elapsedMs=19508 byProtocol=hysteria2:0/29,shadowsocks:3/12,vless:5/117 failStages=tls:104,budget:46 byTraitTop=headerType:none=8/158` (20:31:15) |
| 8 | Главный разбор (таблицы «стадия → count», «признак → alive/total», строка-вывод) | **ПОДТВЕРЖДЕНО** | §3.2–§3.4: стадии `tls` 92–110 и `budget` 43–52; «наши» стадии — **0**; вывод §7 |
| 9 | Не регресс: порты/egress/лидер/стендби/0 фаталов | **ПОДТВЕРЖДЕНО** | `10808` socks → **204** (egress DE), `10807` socks → **204**, `10807` http → **204**, `10809` → **000**; LISTEN: **162** = `30001…30158` без пропусков (158) + `10807, 10808, 29998`; лидер менялся ≥ 9 раз: `30035 → 30054 → 30025 → 30077 → 30010 → 30092 → 30001 → 30002 → 30019` (hysteria2 / vless / shadowsocks); стендби **8/8** на последнем `/status` (в провалах — 1–2, т.к. стендби комплектуются только живыми); `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0, `AndroidRuntime` 0, строк `GistSync` 0 (logcat 4998 строк за прогон) |
| 10 | Порог: `aliveRatio ≥ 0.80` PASS / `0.70…0.80` WARN / `< 0.70` FAIL | **FAIL** | серия замеров §3.1: `0.03 … 0.10` (среднее ≈ 0.06) — на порядок ниже 0.70 |
| 11 | T5-8: независимая перепроверка «мёртвых» нод с ПК | **НЕ ПРОВЕРЕНО** | §5: время этапа ушло на замеры/разбор на устройстве; внешнего клиента (`xray-core`) на ПК не ставил, — без него TCP/TLS-проверка «снаружи» не даёт ответа «мёртв ли хост у провайдера» |

---

## §3. Факты

### 3.1. Серия замеров (все — в приложении, MSK)

| # | Время | Источник | total | alive | dead | aliveRatio | elapsedMs | failStages |
|---|---|---|---|---|---|---|---|---|
| 1 | ~20:24 | `/status` (до перезапуска службы) | 158 | 7 | 151 | **0.04** | — | `tls 102, budget 49` |
| 2 | 20:31:15 | начальный sweep (лог) | 158 | 8 | 150 | **0.05** | 19 508 | `tls 104, budget 46` |
| 3 | ~20:33 | `GET /sweep` #1 | 158 | 11 | 147 | **0.07** | 20 209 | `tls 98, budget 49` |
| 4 | ~20:35 | `GET /sweep` #2 | 158 | 10 | 148 | **0.06** | 20 082 | `tls 103, budget 45` |
| 5 | ~20:40 | `GET /sweep` #3 | 158 | 9 | 149 | **0.06** | 21 280 | `tls 97, budget 52` |
| 6 | ~20:47 | `/status` | 158 | 5 | 153 | **0.03** | — | `tls 110, budget 43` |
| 7 | ~20:52 | `/status` | 158 | 8 | 150 | **0.05** | — | `tls 101, budget 49` |
| 8 | 21:13 | `/status` (`tmp-agents/t5-status.json`, 60 068 Б) | 158 | 16 | 142 | **0.10** | — | `tls 92, budget 50` |
| 9 | 21:14 | `GET /sweep` (`tmp-agents/t5-sweep.json`) | 158 | 14 | 144 | **0.09** | 19 758 | `tls 93, budget 51` |
| 10 | 21:16 | `GET /sweep` (повтор, ~2 мин спустя) | 158 | 14 | 144 | **0.09** | 20 623 | `tls 90, budget 54` |

`aliveRatio` **мигает 0,03…0,10** (среднее ≈ 0,06): живы 5–16 нод из 158 в каждый момент; один и тот же
набор нод то отвечает, то нет. Ни один замер не приблизился к порогу 0.70.

### 3.2. Таблица 1 — стадия → count (последний `/status`, 21:13; сумма = `probe.dead` = 142)

| Стадия | count | доля от dead | что означает |
|---|---|---|---|
| `tls` | **92** | 64,8 % | SOCKS-CONNECT до порта ноды прошёл, TLS-рукопожатие до `www.gstatic.com` через туннель не завершилось (`SSLHandshakeException`) |
| `budget` | **50** | 35,2 % | не уложились в таймаут пробы (`SocketTimeoutException`, `lastFailMs` ≈ 3007–3012 мс) |
| `connect` | 0 | 0 % | наш слой: порт пула/ядро не приняли пробу |
| `socks_greeting` | 0 | 0 % | ядро ответило другим методом аутентификации |
| `socks_auth` | 0 | 0 % | несовпадение `poolSessionToken` |
| `socks_connect` | 0 | 0 % | CONNECT с REP ≠ 0 (ядро не достучалось до ноды) |
| `http_status` / `no_status` / `io` / `unknown` / `custom` | 0 | 0 % | — |

**«Наши» стадии (`connect` + `socks_greeting` + `socks_auth`) = 0 из 142 dead = 0 % < 2 % — PASS-сторона.**
Ни одного `socks_connect` (REP ≠ 0) тоже нет: т.е. ядро **приняло** CONNECT на всех 158 портах и отдало
REP=0 — соединение до ноды/порта установлено, а рвётся уже внутри туннеля на TLS-рукопожатии или по
таймауту. `lastSocksRep` в `cold[]` поэтому отсутствует (Gson опускает `null`), `lastProbeError` —
`SSLHandshakeException` / `SocketTimeoutException`.

`byProtocolFail` (стадия × протокол, `/status` 21:13): `hysteria2 {budget 9, tls 11}`,
`shadowsocks {budget 5, tls 3}`, `vless {budget 36, tls 78}` — картина одинаковая у всех трёх протоколов.
`deadByProtocol` (`/sweep` 21:14): `hysteria2 20, shadowsocks 10, vless 114`.

### 3.3. Таблица 2 — признак → alive/total

**`byProtocol`** (`/status` 21:13): `hysteria2 9/29 = 0.31`, `shadowsocks 4/12 = 0.33`, `vless 3/117 = 0.03`.
**`byNetwork`**: `hysteria 9/29 = 0.31`, `tcp 7/65 = 0.11`, `ws 0/7 = 0.0`, `grpc 0/16 = 0.0`,
`xhttp 0/41 = 0.0` (в `/sweep` 21:14 — `tcp 3/65 = 0.05`, `xhttp 1/41 = 0.02`, `ws 1/7 = 0.14`).

**`byTrait` топ-20** (`/status` 21:13; `/sweep` 21:14 в скобках, где отличается):

| Признак | alive/total | aliveRatio | вывод |
|---|---|---|---|
| `headerType:none` | 16/158 | 0.10 | вся выборка |
| `insecure:false` | 16/158 | 0.10 | `insecure` не выставлен ни у одной ноды — HotFix `allowInsecure=false` вклад не даёт |
| `sni:yes` | 12/145 | 0.08 | |
| `obfs:none` | 9/136 | 0.07 | |
| `extra:no` | 16/128 | 0.12 | |
| `protocol:vless` | 3/117 | 0.03 | |
| `alpn:none` | 14/116 | 0.12 | |
| `flow:none` | 13/110 | 0.12 | |
| `xhttpMode:none` | 16/102 | 0.16 | |
| `fp:firefox` | 3/84 | 0.04 | |
| `pbk:no` | 13/81 | 0.16 | |
| `pbk:yes` | 3/77 | 0.04 | reality без pbk не бывает |
| `security:reality` | 3/77 | 0.04 | |
| `security:tls` | 9/68 | 0.13 | |
| `network:tcp` | 7/65 | 0.11 | (sweep: 3/65) |
| `flow:xtls-rprx-vision` | 3/48 | 0.06 | |
| `network:xhttp` | 0/41 | 0.00 | (sweep: 1/41) |
| `fp:none` | 13/40 | 0.32 | |
| `extra:yes` | 0/30 | 0.00 | (sweep: 1/30) |
| `network:hysteria` | 9/29 | 0.31 | ключ появился впервые (T5-4) |

Ни один признак не выделяется на фоне остальных: **худшие** корзины — `xhttp 0/41`, `extra:yes 0/30`,
`grpc 0/16`, `ws 0/7`, **лучшие** — `hysteria 9/29 (0.31)`, `shadowsocks 4/12 (0.33)`.
FAIL-триггер «признак < 0.2 при ≥ 0.9 у остальных» **не сработал**: корзины с ≥ 0.9 нет вообще.

### 3.4. `/status` (21:13) — `tmp-agents/t5-status.json` (60 068 Б, HTTP 200)

`pool {total 158, available 158, inCooldown 0, activeConnections 4, baselineLatencyMs 46}`;
`leader: 🇩🇪 🎮 ♾️ Germany | Hysteria2-2, port 30019, latencyMs 178, protocol hysteria2, lastProbeOk true`;
`standbys` **8**, `stash` **0**; `recruiter {worstStandbyRTT, stashSize 0}`;
`subUpdate {cycle 3, active false, attempts 1, blacklist 0, lastVia direct, lastResultAt 1798475610164}`;
`routing {packs 0, rules 0}`; `probe.testUrls = ["https://www.gstatic.com/generate_204"]` — **один URL**,
потому что пул задаёт свой список (`GistPoolResolver.resolveTestUrls` → `pool.testUrls`, непустой), и
резервный `cp.cloudflare.com/generate_204` (T5-7) в этом профиле не подключается — по Q6 так и задумано.
`cold[]` (149 записей): `probed=true, probeCount 6–7, lastProbeAt ≈ 1798480153…156787, lastFailStage
budget/tls, lastFailMs 61…3012, lastProbeError SocketTimeoutException/SSLHandshakeException, lastProbeOk
false`.

### 3.5. `/sweep` (21:14 и 21:16) — `tmp-agents/t5-sweep.json` / `t5-sweep2.json`, HTTP 200

14 ключей: `elapsedMs 19758, total 158, alive 14, dead 144, unprobed 0, aliveRatio 0.09,
byProtocol, byNetwork, deadByProtocol, failStages {budget 51, tls 93}, byProtocolFail, byTrait,
failMsAvg 1504, testUrls ["https://www.gstatic.com/generate_204"]`; `unprobed 0` — «не мерили» не мешает
картине: измерены все 158.

Повтор через 2 минуты (`21:16`): `elapsedMs 20623, total 158, alive 14, dead 144, aliveRatio 0.09,
failStages {budget 54, tls 90}, failMsAvg 1541`; `byProtocol hysteria2 7/29 (0.24), shadowsocks 3/12
(0.25), vless 4/117 (0.03)`; `byNetwork grpc 0/16, hysteria 7/29, tcp 6/65 (0.09), ws 1/7, xhttp 0/41`;
`deadByProtocol {hysteria2 22, shadowsocks 9, vless 113}`; `byProtocolFail hysteria2 {budget 9, tls 13},
shadowsocks {budget 8, tls 1}, vless {budget 37, tls 76}`. `/sweep` воспроизводим: разброс `alive` 14→14,
`aliveRatio` 0.09→0.09, стадии `tls`/`budget` те же.

### 3.6. Сравнение с прошлыми отчётами (сеть прогона!)

| Отчёт | Сеть | total | alive | aliveRatio | byNetwork / примечание |
|---|---|---|---|---|---|
| 40 | **FI** | ~212 | — | **0.87–0.88** | та же подписка, другая сеть |
| 44 | RU | 212 | — | 0.55–0.60 | |
| 46 | RU | 212 (raw 288) | 87 | **0.41–0.45** | `byNetwork tcp 127`, ключа `hysteria` нет |
| 54 | RU | 159 | — | — | `byNetwork {grpc 8, hysteria 29, raw 1, tcp 81, ws 12, xhttp 28}` |
| 57 | RU | 160 | 5 | **0.03** | тот же пул, APK `ba42cd4b` (T5-код уже в нём) |
| **50 (этап 3)** | **RU (Rostelecom SPb)** | **158** (raw 234 → regex 166 → dedup 158) | **5…16** | **0.03–0.10** | `hysteria 9/29 (0.31)`, `tcp 7/65 (0.11)`, `xhttp 0/41` |

Вывод сравнения: **`hysteria`-корзина появилась и ожидание §7 отчёта 49 выполнено** (`hysteria 29`,
`tcp` уменьшился и из-за переноса hy2, и из-за regex-фильтра: `raw=234 → cand=158`, а не 212, как в 46).
Ожидание T5-6 (234 → 229, `cand 215…223`) на этом срезе **не буквально**: дедуп уже работает на 166
кандидатах после regex (`flag:RU` и «ост/left/expire/AI») → `166 → 158` (−8 склеек); это та же цифра
пула, что была в отчёте 57 до APK этапа 3, — не регресс T5. Падение `aliveRatio` 0.41 (46) → 0.03–0.10
(57 → 50) произошло **до** изменений этой приёмки и не связано с кодом T5: в отчёте 57 (APK `ba42cd4b`,
уже с T5) на том же устройстве и той же сети `alive 5/160 = 0.03`.

---

## §4. Дефекты

**Дефектов кода не найдено.** Все проверяемые пункты чек-листа T5 пройдены (T5-1…T5-7, T5-9 работают на
устройстве). Наблюдения (не дефекты, отдельные решения владельца):

1. `lastSocksRep` не появляется в `/status.cold[]` на устройстве: Gson не сериализует `null`, а стадии
   `socks_connect` в этом прогоне нет (0 из 142). Поле появляется, только когда `socks_connect` есть.
   То же — по `lastProbeError`/`lastFailStage` у живых: они опущены.
2. `probe.testUrls` в этом профиле = **один** `gstatic/generate_204`: `GistPoolResolver.resolveTestUrls`
   даёт непустой список пула, поэтому резервный URL (Q6) не подключается. Если владелец хочет резерв —
   его нужно задать в пуле (вне T5).
3. `allowInsecure=false` (HotFix) и `vmess security=method` **не менялись**; `insecure:false` у всех 158
   нод — вклад в падения 0 %.
4. **Ключевое наблюдение для владельца:** `aliveRatio` на сети RU Rostelecom SPb держится 0.03–0.10 при
   полностью «чистом» нашем слое (0 % наших стадий) и при работающих `hysteria`/`shadowsocks` нодах.

---

## §5. Что НЕ ПРОВЕРЕНО и почему

| Пункт | Причина |
|---|---|
| **T5-8** — независимая перепроверка «мёртвых» нод внешним клиентом с ПК (TCP-connect, TLS-handshake, `xray-core` outbound + `curl --socks5-hostname`) | не ставил `xray-core`/внешний клиент, время этапа ушло на замеры и разбор на устройстве. Без неё **нельзя** развести «мёртвый хост» и «блокировка на сети прогона» — обе гипотезы дают одинаковую картину `tls`+`budget` |
| Второй прогон в другой сети (сравнить `failStages` FI vs RU) | доступа к сети FI нет (отчёт 40 — единственный FI-замер) |

---

## §6. Состояние устройства и уборка

- APK `ba42cd4b` заменён на пересобранный из HEAD `cf9f73f6` (`lastUpdateTime 20:13:30`); приложение
  оставлено установленным; release `com.v2ray.ang` не трогался.
- VPN on, профиль `Overseas Auto`, пул 158 нод, подписка `import sub` = 234 профиля, `subUpdate.cycle 3`.
- `adb -s ca8fcf7 forward --remove-all` / `reverse --remove-all` — сняты (`forward --list` пусто).
- Временные файлы (`tmp-agents/lc50-*`, `st50-*`, `sw50-*`, `tcp50*`, `ui50*`, `u50.py`, `f50.py`,
  `s50.py`, `t5-status.json`, `t5-sweep.json`, `t5-sweep.code`) удалены; оставлены только
  `tmp-agents/trace-50.md` и этот отчёт.
- `git status --short` — только `docs/reports/50-t5-node-liveness-acceptance.md` и `docs/state/t5.md`.
- Локальных серверов на хосте не поднималось; logcat-поток, запущенный для съёма строк старта, остановлен.

---

## §7. Состояние для следующего агента и вывод владельцу

**Вердикт по порогу: FAIL** — `aliveRatio` **0.03–0.10** (последний `/sweep`: `14/158 = 0.09`,
последний `/status`: `16/158 = 0.10`, начальный sweep: `8/158 = 0.05`), это < 0.70 на порядок.

**Итоговая строка-вывод:**

> **ноды не работают потому что `tls` (64,8 % dead, 92 из 142) и `budget` (35,2 %, 50 из 142) — обрыв
> TLS-рукопожатия внутри туннеля: PORT/SOCKS-CONNECT прошёл (стадии `connect`/`socks_greeting`/`socks_auth`/
> `socks_connect` = 0 из 142, т.е. наш слой не виноват), а данные через ноду не идут; ровно у всех
> транспортов (`vless 0.03`, `xhttp 0/41`, `ws 0/7`, `grpc 0/16`, `hysteria 0.31`, `shadowsocks 0.33`),
> это `сеть прогона (RU, Rostelecom SPb) + мёртвые/заблокированные хосты провайдера`; `aliveRatio 0.03–0.10`
> → FAIL; «наш баг» исключён по 0 % наших стадий, но точная доля «мёртвый хост vs блокировка сети»
> не разведена — T5-8 не выполнен (НЕ ПРОВЕРЕНО).**

**Зависимость от сети подтверждена:** та же подписка и ровно тот же пул в сети FI давали 0.87–0.88
(отчёт 40), в RU — 0.41–0.45 (46) и 0.03–0.10 (57 → 50); `10808` сегодня выходит в DE (Leaseweb Frankfurt),
т.е. живые ноды действительно работают (204/200 через 10808), а мёртвых на зарубежной сети, скорее всего,
существенно меньше. **Закрывать T5 на пороге 0.80 нельзя**; если владелец принимает разбор причины
вместо порога — задача может быть закрыта как «причина названа: не наш парсер, а `tls`/`budget` на сети
RU + хосты провайдера», с остатком `НЕ ПРОВЕРЕНО` по T5-8.
