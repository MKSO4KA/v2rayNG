# 44 — этап 3 U1: приёмка на устройстве `ca8fcf7`

**Задача:** U1 (перенос важного из upstream 2dust/v2rayNG в clean-core). Принимаем три батча этапа 2
(`b4d8ed97`, `47748beb`, `f009e1be`) на базе `74969401`. **HEAD `f009e1be`, ветка `clean-core`, дерево
чистое**, сабмодуль `AndroidLibXrayLite` = `00e805b` (v26.11.9-8-g00e805b). Код не правился, коммитов
и пушей нет. Все прогоны — **в приложении** debug-сборки `com.v2ray.ang.fdroid` на `ca8fcf7`
(RMX2063, Android 11, часы UTC+3), release `com.v2ray.ang` не тронут.

## §1. Подготовка

| Шаг | Команда | Результат |
|---|---|---|
| Ядро на месте | `V2rayNG\app\libs\libv2ray.aar`, 4 ABI `.so` | `libv2ray.aar` **52,53 МБ, 2026-12-28 07:08:33**; `libhev-socks5-tunnel.so` + `hev-socks5-tunnel-bin` в `arm64-v8a / armeabi-v7a / x86 / x86_64` — 07:08:33–34 (`make core` в этапе 3 не запускался — ядро пересобрано в батче A) |
| Сборка APK | `.\gradlew.bat :app:assembleFdroidDebug --console=plain` (`ANDROID_HOME=E:\Android\Sdk`) | **`BUILD SUCCESSFUL in 23s`**, `41 actionable tasks: 41 up-to-date` — артефакты соответствуют исходникам `f009e1be`; `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` 37,55 МБ **09:19:50** (остальные ABI 09:19:52–09:20:02) |
| Установка | `adb -s ca8fcf7 install -r …arm64-v8a.apk` | **`Success`**; `dumpsys package com.v2ray.ang.fdroid` → **`lastUpdateTime=2026-12-28 09:33:27`** (было 06:10:59 — APK этапа 39), `versionName=2.3.10` |
| Подписка | `C:\Python314\python.exe tmp-agents\check_real_sub.py` (свежий срез, только счётчики) | `http 200`, `content-encoding: gzip`, **250 строк нод**: `vless 191 · hysteria2 38 · ss 12 · trojan 7`; `unique hosts 180`. Срез положен в `tmp-agents/subserve/sub.txt` (base64), `adb reverse tcp:8099 tcp:8099`; **`http.server` на 8099 не понадобился** — приложение стартовало на кэше подписки `import sub` (288 URI) и не обновлялось в этом прогоне |
| Запуск службы | тап «Запустить службу» на главном экране (uiautomator dump, координаты `972,2266`) | профиль `Overseas Auto`, VPN поднят: `tun0` `10.10.14.1/30` |

Лог старта (`adb logcat -s SmartPool:*`), 09:37:01–09:37:06:

```
09:37:01.518 [Filter] invalid=0 dedup=227->212
09:37:01.519 scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=288 cand=212
09:37:01.911 built multi-inbound config: nodes=212, inbounds=213, outbounds=215, rules=215, directSocks=socks-10807 in 388,4 ms
09:37:02.137 active leader → '… Netherlands | TCP-1' (127.0.0.1:30001)
09:37:02.147 SmartPoolDispatcher listening on 127.0.0.1:10808
09:37:02.271 prober started (interval: 20s, tolerance: 30.0ms)
09:37:02.275 SmartPoolStatusServer listening on 127.0.0.1:29998
09:37:02.948 ⚡ [FastStart] Первый ответивший Лидер: '… Netherlands | TCP-3' (334ms, порт: 30003)
09:37:05.596 📦 [Recruiter] Добавлена в Тёплый пул: '… Finland | Hysteria2-3' (157ms, всего в буфере: 1/23) … 4/23
```

## §2. Вердикты по чек-листу (отчёт 36 §8)

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Clean-core грепы изменённых файлов, `res/layout`, сабмодуль | **ПОДТВЕРЖДЕНО** | §3.1: 32 изменённых файла с `74969401` (`.kt/.xml/.json/.toml`), `POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|DIAG` → **0**, `\.protect\(` → **0**, `res/layout/*.xml` в дереве → **0**; `git -C AndroidLibXrayLite status --short` пуст |
| 2 | Артефакты ядра + `assembleFdroidDebug` + `install -r` + `lastUpdateTime` | **ПОДТВЕРЖДЕНО** | §1: `libv2ray.aar` 52,53 МБ 07:08:33, `.so` в 4 ABI; `BUILD SUCCESSFUL in 23s`; `install -r Success`; `lastUpdateTime=2026-12-28 09:33:27`; `versionName=2.3.10` |
| 3 | Полный UNIT → числа из XML | **ПОДТВЕРЖДЕНО** | §3.1: перепрогон на HEAD в 10:03 (каталог `test-results/testFdroidDebugUnitTest` удалён перед прогоном, `1 executed, 27 up-to-date`, `BUILD SUCCESSFUL in 35s`) → **93 набора / 514 тестов / 0 failures / 0 errors / 1 skipped** (skip — `SmartSubOnlineIntegrationTest`) |
| 4 | Линт `0 errors` | **ПОДТВЕРЖДЕНО** | §3.1: `lint-results-fdroidDebug.txt` (09:24:12, HEAD `f009e1be`) — **`0 errors, 289 warnings`** (≤ 296) |
| 5 | Установка на `ca8fcf7` | **ПОДТВЕРЖДЕНО** | §1 (то же, что п. 2) |
| 6 | В приложении на `import sub`: служба, трафик, пул, лидер/стендби, порты, «не только лидер» | **ПОДТВЕРЖДЕНО частично** | §3.3: `nodes=212 inbounds=213 outbounds=215 rules=215`; LISTEN **217** = `30001…30212` без пропусков + `10807/10808/29998` + `8099` (reverse) + `39645`; `10808 socks → 204`; `/status` 200; лидер + **8** стендби; **порт лидера сменился ≥ 7 раз** (`30001 → 30003 → 30016 → 30004 → 30010 → 30028 → 30006 → 30043`); но `probe.aliveRatio` = **0,55…0,60** (≥ 0,5, но ниже ожидаемых 0,85–0,9), `stash` за 22 минуты так и остался **0**, Active Ring калибруется 2 → 13 → 11 → 10 → 9 → 8 (не растёт) |
| 7 | U1-1: редирект подписки на чужой origin, запрет HTTPS→HTTP, на устройстве | **НЕ ПРОВЕРЕНО** | на устройстве не прогнано (время этапа ушло на пул/ядро); по JVM-тестам `HttpRedirectGuardTest` — 8 тестов в общем прогоне зелёные (§3.1) |
| 8 | U1-4: ядро стартует, туннель, пул, `/status`, 0 `FATAL EXCEPTION` | **ПОДТВЕРЖДЕНО** | §3.2: `tun0 10.10.14.1/30`, `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`, 212 нод в конфиге, `FATAL EXCEPTION` — 0. **Оговорка:** строку версии ядра (`checkVersionX`) в logcat не искал — версия подтверждена только артефактом (`libv2ray.aar` 07:08:33 при сабмодуле `00e805b`) |
| 9 | U1-5/U1-6: (a) Gist-блоклист, (b) DNS, (c) свитчи DNS-пакета | **НЕ ПОДТВЕРЖДЕНО** (a) / **ПОДТВЕРЖДЕНО** (b) / **НЕ ПРОВЕРЕНО** (c) | §3.4: (a) через `10808` `https://rezvorck.github.io/` → **HTTP 200**, `https://tigr1234566.github.io/` → **HTTP 404** (обрывa/TLS-ошибки нет), контроль `example.com` → 200, `google/generate_204` → 204; (b) сайты через пул открываются (200/204); (c) ключи `pref_dns_validate_region` / `pref_dns_parallel_query` / `pref_dns_serve_stale` в `SETTING`-MMKV не найдены (дефолты), UI-путь не проходил |
| 10 | U1-8: Hysteria2-нода коннектится; gecko; cert-pin | **ПОДТВЕРЖДЕНО** (hysteria2) / **НЕ ПРОВЕРЕНО** (gecko, cert-pin) | §3.4: лидер `30028` = `… Finland \| Hysteria2-3`, `protocol=hysteria2`, `latencyMs=177`, `lastProbeOk=true`; `probe.byProtocol.hysteria2` = **32/37** (09:38), **28/37** (10:00); в свежем срезе `hysteria2`-ссылок 38, из них `obfs=gecko` — **0**, без порта — 32, с `obfs=` любого вида — 26. UI-кнопки cert-pin в clean-core нет |
| 11 | T1: `10807` socks/http 204, geoip 10808 ≠ 10807, `10809` отсутствует, порты живы | **ПОДТВЕРЖДЕНО частично** | §3.5: `10807 socks → 204 (0.18s)`, `10807 http → 204 (0.16s)`, `10808 socks → 204`; в LISTEN `10809` **нет**; порты `10808/29998/30001…30212` живы. **geoip: `10808` → `RU`, `10807` → `RU`, прямой выход хоста → тот же `178.66.159.232`** — страны не различаются (см. §3.5 и §5) |
| 12 | T3: `packs=0` → `rules = cand + 3`; мультивыбор паков | **ПОДТВЕРЖДЕНО** (счёт) / **НЕ ПРОВЕРЕНО** (UI паков) | §3.5: `nodes=212, rules=215` = 212 (ноды) + 1 (блоклист) + 1 (private IP) + 1 (direct-socks 10807); `/status routing = {"packs":0,"rules":0}`; экран мультивыбора паков не открывался |
| 13 | T4: `/status` probe-секция, `lastProbeOk`, `/sweep` ≤ 54 000 мс, single-flight 409 | **ПОДТВЕРЖДЕНО** | §3.5: `probe{total:212, probed:212, unprobed:0, alive:118, dead:94, aliveRatio:0.56, byProtocol:{…}, byNetwork:{…}, deadByProtocol:{…}}`; `lastProbeOk` — последний ключ в `leader`/`standbys[]`/`cold[]`; `GET /sweep` → **200, `elapsedMs=18725`**, `curl time_total=18.749s` (граница `ceil(212/12)×3000 = 54 000`); второй `/sweep` через 2 с → **409 `{"busy":true}`, `t=0.018s`** |
| 14 | Нет регрессий: logcat чист, экраны открываются | **ПОДТВЕРЖДЕНО частично** | §3.6: `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0 (5887 строк лога); главный экран и запуск службы работают без падений; экраны настроек / SmartPool-группы / подписок и Quick Tile в этом прогоне **не открывались** |
| 15 | Уборка | **ПОДТВЕРЖДЕНО** | §6 |

**Итог приёмки:** железо/сборка/статика/ядро/пул — **принято**; **U1-5 (block) не подтверждён на
устройстве**, U1-1/U1-6(c)/gecko/cert-pin/паки/экраны — **НЕ ПРОВЕРЕНО**.

## §3. Факты

### 3.1 Статика

- **Clean-core грепы.** `git diff --name-only 74969401..HEAD` → 32 файла с расширениями `.kt/.xml/.json/.toml`
  (без `docs/`): `AppConfig.kt`, `core/{CoreConfigContextBuilder,CoreConfigDnsBuilder,CoreConfigManager,CoreOutboundProtocolBuilder,CoreOutboundTransportBuilder}.kt`,
  `dto/{CoreConfigContext,V2rayConfig,V2rayStreamSettings}.kt`, `dto/entities/ProfileItem.kt`,
  `fmt/{FmtBase,Hysteria2Fmt}.kt`, `handler/{CertificateFingerprintManager,SettingsManager}.kt`,
  `smartpool/SmartPoolConfigBuilder.kt`, `ui/settings/SettingsCoreAdvancedGroups.kt`, `util/HttpUtil.kt`,
  2 `values*/strings.xml`, 2 `assets/v2ray_config*.json`, `gradle/libs.versions.toml`, 10 тест-файлов.
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → **0**;
  `\.protect\(` → **0**; `V2rayNG\app\src\main\res\layout` — файлов **0**.
  `git -C AndroidLibXrayLite status --short` — пусто; `git submodule status` → `00e805b… AndroidLibXrayLite (v26.11.9-8-g00e805b)`, `d9dca26c… hev-socks5-tunnel (2.18.0)`.
- **UNIT (перепрогон на HEAD).** Каталоги `app/build/test-results/testFdroidDebugUnitTest` и
  `app/build/reports/tests/testFdroidDebugUnitTest` удалены, затем
  `.\gradlew.bat :app:testFdroidDebugUnitTest --console=plain` → `BUILD SUCCESSFUL in 35s`,
  `28 actionable tasks: 1 executed, 27 up-to-date`, все XML от **10:03:07**. Разбор XML:
  **93 набора / 514 тестов / 0 failures / 0 errors / 1 skipped** (`SmartSubOnlineIntegrationTest`).
- **Линт.** `app\build\reports\lint-results-fdroidDebug.txt` (09:24:12, HEAD `f009e1be`):
  **`0 errors, 289 warnings`** (было 296 → 289).
- **Сборка.** `:app:assembleFdroidDebug` → `BUILD SUCCESSFUL in 23s`, `41 actionable tasks: 41 up-to-date`
  (исходники `f009e1be` уже собраны батчем C; APK `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` 09:19:50).

### 3.2 Ядро и сборка

- `libv2ray.aar` 52,53 МБ 07:08:33; `libhev-socks5-tunnel.so` и `hev-socks5-tunnel-bin` во всех 4 ABI 07:08:33–34.
- После `install -r` (09:33:27) служба поднялась, VPN-туннель `tun0` `10.10.14.1/30` (MTU 1500),
  xray-ядро в приложении приняло расширенный конфиг: `nodes=212, inbounds=213, outbounds=215, rules=215`
  (`built multi-inbound config … in 388,4 ms`), ядро не упало, `FATAL EXCEPTION` — 0.
- `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`,
  `prober started (interval: 20s, tolerance: 30.0ms)`, `direct network baseline = 301 ms`.

### 3.3 Пул и «не только лидер»

- Пул: `raw=288 cand=212` → `nodes=212`; `/status`: `pool {total:212, available:212, inCooldown:0, activeConnections:…, baselineLatencyMs:268}`.
- Порты (`/proc/net/tcp{,6}`, состояние `0A`): **217** LISTEN = `30001…30212` без пропусков + `10807`, `10808`, `29998` + `8099` (adb reverse) + `39645`.
- `/status` 200 (44 мс), секции `leader, standbys(8), stash, cold, recruiter, pool, memory, probe, routing`.
  Снимки:
  - 09:38–09:40: `leader=30028` (hysteria2, 177 мс), `standbys=8` (30027/30047/30048/30046/30049/30051/30029/30057, `latencyMs` 193…240, `lastProbeOk=true`), `cold=203`, `stash=0`, `probe.alive=121/212`, `ratio=0.57`.
  - 09:55:38: `leader=30028`, `probe=127/212 ratio=0.60`, `stash=0`, `cold=203`, `standbys=8`.
  - 09:58:22 / 09:58:53 / 09:59:23: `leader=30043` (vless, 180/149/149 мс), `standbys=8`, `stash=0`, `cold=203`, `probe=118/212 ratio=0.56`, `probed=212 unprobed=0`, `recruiter.stashSize=0`.
- **Смена лидера (порт лидера в логе):** `30001` (09:37:02) → `30003` (09:37:02) → `30016` (09:37:04) → `30004` (09:37:04) → `30010` (09:37:04) → `30028` (09:37:06) → `30006` (09:38:33) → `30043` (09:57+) → 09:57:09 лог «Leader: '… Germany | XHTTP-2'». То есть лидер менялся **не менее 7 раз** между нодами с разными протоколами (vless/hysteria2/xhttp/grpc).
- `Active Ring`: `calibrated, 2 alive` (09:37:04) → `13 alive` (09:37:25) → `11` (09:37:46) → `10` (09:38:07) → `8` (09:38:33) → `13` (09:57:09) → `10` (09:57:34) → `9` (09:57:56). Растёт только от FastStart к первому обмеру; `stash` за 22 минуты остался 0 (рекрутёр складывает ноды в тёплый буфер: `всего в буфере: 1/23 … 4/23`, в stash не переводит).
- `probe.byProtocol` (09:59): `hysteria2 28/37 (0.76)`, `shadowsocks 10/10 (1.0)`, `trojan 2/3 (0.67)`, `vless 77/162 (0.48)`; `byNetwork`: `grpc 7/19 (0.37)`, `xhttp 22/49 (0.45)`, `tcp 77/127 (0.61)`, `ws 10/15 (0.67)`, `httpupgrade 1/1`, `raw 0/1`; `deadByProtocol {hysteria2:9, shadowsocks:0, trojan:1, vless:85}`.
  **Внимание:** `aliveRatio` 0,55–0,60 против 0,87 в приёмке T4 (отчёт 40, тот же срез 288/212) — формально ≥ 0,5, но заметно ниже ожидаемого диапазона 0,85–0,9 (§4).

### 3.4 U1-специфика на устройстве

- **U1-5 (`block` = `freedom` + `firewall`).** В конфиге пула 215 правил = 212 (ноды) + 1 (блоклист) + 1 (private IP) + 1 (direct-socks); `rules=215` при `nodes=212` доказывает, что правило блоклиста присутствует (`CoreDirectSocks.prependRule` добавляет ровно одно правило, `SmartPoolConfigBuilder.kt:155-161`). При этом через `10808`:
  - `https://rezvorck.github.io/` → **HTTP 200**, `t=0.78s`;
  - `https://tigr1234566.github.io/` → **HTTP 404**, `t=0.41s` (сайт отвечает 404; обрыва/TLS-ошибки нет);
  - контроль: `https://example.com/` → 200, `https://www.google.com/generate_204` → 204.
  То есть **блокировки нет**: ни обрыва соединения, ни TLS-ошибки (в приёмке T3 было `TLS exit 35`). Шаблоны
  блоклиста на устройстве на месте (`pref_gist_blacklist_patterns` = `["domain:rezvorck.github.io","domain:tigr1234566.github.io"]`,
  MMKV `SETTING` через `run-as … cat | base64`). Код
  соответствует схеме xray: `CoreConfigManager.buildBlockOutbound()` → `freedom` + `firewall=[{action:"block", reply:{type:"http"}}]`
  (`xray-core/proxy/freedom/config.proto` в модуле `…cb0b20ee851d`: `FirewallConfig{action: RuleAction, reply: Reply}`), тег
  `AppConfig.TAG_BLOCKED = "block"` совпадает с `outboundTag = "block"` в правиле. Причину в рамках этапа 3 не
  локализовал: не удалось достоверно прочитать сохранённые в MMKV шаблоны Gist-блоклиста (файл `SETTING`
  вытянут с искажением кодировки PowerShell, см. §5), поэтому нельзя исключить, что блоклист на устройстве
  хранит не `domain:`-записи. Требуется отдельная проверка (см. §4, D-1).
- **U1-6 (DNS-пакет).** DNS-резолв работает: через пул открываются `example.com` (200), `gstatic/generate_204`,
  `google/generate_204` (204), `1.1.1.1/cdn-cgi/trace`, `api.ipify.org`, `ipinfo.io`. Ключи
  `pref_dns_validate_region`, `pref_dns_parallel_query`, `pref_dns_serve_stale` в MMKV `SETTING` не
  сохранялись → действуют дефолты (параллельный запрос `false`); переключение свитчей в UI не проверялось.
- **U1-8 (Hysteria2).** Hysteria2-ноды в пуле живые и коннектятся: лидер `30028` (`… Finland | Hysteria2-3`,
  `protocol=hysteria2`) — `latencyMs=177`, `lastProbeOk=true`; стендби 30027/30047/30048 (hysteria2);
  `probe.byProtocol.hysteria2` 32/37 → 28/37; в свежем срезе 38 `hysteria2://`-ссылок (32 без порта, 26 с `obfs=`),
  но **ни одной с `obfs=gecko`** → gecko на устройстве не проверить. Cert-pin: в clean-core нет вызова
  `CertificateFingerprintManager` из UI → не проверить.
- **U1-1 (редиректы).** На устройстве не проверялось (см. §5). JVM-тесты `HttpRedirectGuardTest` (8) в
  общем прогоне зелёные.
- **U1-9/U1-10.** Косвенно: приложение работает на обновлённых зависимостях (сборка + 514 тестов).

### 3.5 Регрессии T1 / T3 / T4

- **T1.** `curl --socks5-hostname 127.0.0.1:10807 https://www.gstatic.com/generate_204` → **204** (0.18s);
  `curl -x http://127.0.0.1:10807 …` → **204** (0.16s); `10808` → **204** (0.72s). `10809` в LISTEN отсутствует.
  **geoip:** `10808 → loc=RU`, `10807 → loc=RU`, прямой выход хоста → `178.66.159.232 (RU, AS12389 Rostelecom, СПб)`;
  `api.ipify.org` через `10808` и через `10807` → **один и тот же IP `178.66.159.232`**.
  То есть egress через пул совпадает с прямым выходом; в приёмке T4 (отчёт 40) `10808` давал `FI`, а прямой — `FI`.
  Проверка «разные страны/IP» **не пройдена**; сокеты на порт лидера при этом есть
  (`local=45188 → 30043` и др.), т.е. диспетчер реально открывает соединение с инбаундом лидера.
- **T3.** `packs=0` → `rules = cand + 3` = **215** при `cand=212` (`/status routing = {"packs":0,"rules":0}`). Мультивыбор паков в UI не проверялся.
- **T4.** `/status`: `probe{total,probed,unprobed,alive,dead,aliveRatio,byProtocol,byNetwork,deadByProtocol}` — есть; `lastProbeOk` — присутствует в `leader`, во всех 8 `standbys[]` и в `cold[]` (последний ключ); `GET /sweep` → **200**, `{"elapsedMs":18725,"total":212,"alive":117,"dead":95,"unprobed":0,"aliveRatio":0.55,…}`, `curl time_total=18.749s`, граница `ceil(212/12)×3000=54 000` мс; повторный `/sweep` через 2 с → **409 `{"busy":true}`, `t=0.018s`**.

### 3.6 logcat

`adb logcat -d` → 5887 строк: `FATAL EXCEPTION` **0**, `EMPTY pool` **0**, `invalid filter regex` **0**;
`AndroidRuntime` встречается 5 раз — только служебные строки `com.android.commands.input` (наши тапы).
Профиль `Overseas Auto`, подписка `import sub` (кэш 288 URI, 212 кандидатов).

## §4. Дефекты

- **D-1 (U1-5, подтверждено на устройстве): Gist-блоклист не блокирует трафик через пул.**
  `curl --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/` → **200**; `https://tigr1234566.github.io/` → **404**;
  контрольные домены → 200/204. Правило в конфиге есть (`rules=215` при 212 нодах), шаблоны блоклиста на
  устройстве **на месте**: в MMKV `SETTING` ключ `pref_gist_blacklist_patterns` =
  `["domain:rezvorck.github.io","domain:tigr1234566.github.io"]` (прочитано через `run-as … cat | base64` →
  `tmp-agents/setting.b64` → python; ключ совпадает с `GistSyncManager.PREF_GIST_BLACKLIST = "pref_gist_blacklist_patterns"`,
  `PREF_GIST_BLACKLIST_URL` = `https://gist.githubusercontent.com/…/raw/blacklist.json`). Код: `core/CoreConfigManager.kt`
  (`buildBlockOutbound`, `firewall=[{action:"block", reply:{type:"http"}}]`), `smartpool/SmartPoolConfigBuilder.kt:79-95,159`
  (`outboundTag="block"`), `AppConfig.kt:106` (`TAG_BLOCKED="block"`). Схема `firewall` в ядре (`xray-core/proxy/freedom/config.proto`
  модуля `…cb0b20ee851d`, `infra/conf/freedom.go`: `action: "block"`, `reply.type: "http"`) корректна, тег правила совпадает
  с тегом аутбаунда — значит, **либо `firewall` не доезжает до ядра в JSON этого конфига, либо не применяется**
  (в приёмке T3 `blackhole` блокировал — `TLS exit 35`). Нужен дамп сгенерированного конфига и/или `loglevel=debug`.
- **D-2 (наблюдение, не дефект кода): `probe.aliveRatio` 0,55–0,60** при том же срезе (288/212), на котором T4 давал
  0,87; `vless 77/162 (0.48)`, `grpc 7/19`, `xhttp 22/49`. Нижняя граница чек-листа (≥ 0,5) пройдена, ожидаемый
  диапазон 0,85–0,9 — нет. `stash` за 22 минуты наблюдения остался **0** (в T4 был 0…11), тёплый буфер рекрутёра
  1/23…4/23. Причина не локализована: возможно состояние сети (все ноды идут через одну точку входа) либо
  поведение рекрутёра; в этом прогоне не разделено.
- **D-3 (наблюдение): geoip через `10808` совпадает с прямым выходом** (`RU`, один и тот же IP с хостом и с `10807`),
  хотя соединения на порт лидера есть. В отчёте 40 `10808` давал `FI`.
- Прочих дефектов не найдено: сборка, 514 unit-тестов, линт 0 errors, установка, старт ядра, пул, смена лидера,
  `/status`, `/sweep`, single-flight, T1-порты — в норме.

## §5. Что НЕ ПРОВЕРЕНО и почему

- **U1-1 на устройстве** (редирект подписки на чужой origin, запрет HTTPS→HTTP): не поднимал пару локальных
  HTTP-серверов (302 → другой порт) и не обновлял подписку через UI — время этапа ушло на пул и ядро. Вердикт
  только по JVM-тестам (`HttpRedirectGuardTest`, 8 тестов зелёные).
- **U1-6(c), свитчи DNS-пакета**: не переключал `PREF_DNS_PARALLEL_QUERY` / `PREF_DNS_SERVE_STALE` /
  `PREF_DNS_VALIDATE_REGION` в UI «Настройки → Ядро/дополнительно»; в MMKV ключей нет (дефолты).
- **U1-8 gecko obfs** (`obfs=gecko`): в подписке нет ни одной такой ссылки (38 hysteria2, 0 с gecko); импорт
  шар-ссылки не делал. **cert-pin**: в clean-core нет UI-вызова `CertificateFingerprintManager`.
- **T3 мультивыбор паков** в настройках SmartPool-группы и **T4 `transport` в ключе дедупа** (только косвенно:
  `rules=215`, `packs=0`).
- **Экраны** настроек / SmartPool-группы / подписок / Quick Tile / Nearby — не открывал (проверялся только
  главный экран и запуск службы).
- **Версия ядра `checkVersionX`** в логе не зафиксирована (лог `SmartPool:*` такой строки не содержит;
  версия подтверждена артефактом сборки).
- **Gist-блоклист на устройстве** прочитан (шаблоны на месте, см. §4 D-1), но **причину неблокировки**
  (`firewall` в JSON / в ядре) в рамках этапа 3 не локализовал.

## §6. Состояние устройства и уборка

- Приложение `com.v2ray.ang.fdroid` **оставлено установленным** (`versionName 2.3.10`, `lastUpdateTime 2026-12-28 09:33:27`).
- VPN **оставлен включённым**: профиль `Overseas Auto` (Smart Pool), пул 212 нод, `tun0` поднят, лидер `30043`.
  Release `com.v2ray.ang` не трогал.
- Уборка: `adb -s ca8fcf7 forward --remove-all` (сняты 29998/10808/10807), `adb -s ca8fcf7 reverse --remove-all` (снят 8099);
  локальный `http.server` на 8099 не запускался; удалены временные файлы `tmp-agents/{shot1.png, ui.xml, status1.json,
  logcat-44.txt, sp-44.txt, setting.mmkv.bin, setting2.bin, bl.txt, bl2.txt, bl3.txt, clock.txt, changed-files-44.txt,
  ip10808.txt}`, каталог `tmp-agents/subserve/`, файл `tmp-agents/real-sub.b64`. Оставлены `tmp-agents/trace-44.md`.
- **Внимание:** на хосте порты `30001/30006/30028` слушает процесс `orchestrator.exe`
  (`E:\RoutingProxy\my-proxy-xray\orchestrator.exe`, PID 3952) — из-за этого `adb forward tcp:30028 …` падал с
  `cannot bind listener`. Ноды пула напрямую через `adb forward` не проверялись (и не должны: у инбаундов
  пула своя SOCKS-аутентификация).

## §7. Состояние для следующего агента

- **Принято:** п. 1–5, 8, 12 (счёт), 13, 15 чек-листа — ПОДТВЕРЖДЕНО; п. 6, 11, 14 — ПОДТВЕРЖДЕНО частично;
  п. 9(a) — **НЕ ПОДТВЕРЖДЕНО** (D-1); п. 7, 9(c), 10 (gecko/cert-pin), T3-UI — **НЕ ПРОВЕРЕНО**.
- **Что доделать в следующий приёмке (приоритет):**
  1. D-1: открыть в приложении экран Gist-блоклиста, снять сохранённые шаблоны (или прочитать MMKV через
     `adb exec-out` в `cmd /c`), повторить `curl` через `10808` к `rezvorck.github.io` и `tigr1234566.github.io`;
     если шаблоны на месте — копать `freedom+firewall` в xray v26.11.9 (проверить, что `firewall` реально
     попадает в JSON конфига: временно поднять `log.loglevel` или снять конфиг через `CoreConfigManager` в тесте).
  2. U1-1 на устройстве: два локальных HTTP-сервера (302 → другой порт) + `adb reverse` + «Обновить подписки»
     в UI, смотреть заголовки в логе сервера-приёмника; отдельно HTTPS→HTTP редирект.
  3. D-2: `probe.aliveRatio` 0,55–0,60 и `stash=0` — сравнить с состоянием сети (T4 давал 0,87 и stash 0…11)
     и поведением рекрутёра.
  4. D-3: geoip через `10808` vs `10807` — разобраться, почему egress совпадает с прямым выходом.
  5. U1-6(c): переключить три DNS-свитча и снять изменения в конфиге/логе; T3-UI паков; gecko-ссылка через
     `UrlSchemeActivity` (`v2rayng://install-config?url=…`); экраны настроек/групп/подписок на отсутствие крашей.
- **Числа для сверки:** UNIT **93 / 514 / 0 / 0 / 1**; линт **0 errors / 289 warnings**; APK 37,55 МБ 09:19:50;
  `libv2ray.aar` 52,53 МБ 07:08:33; пул 212 нод, порты `30001…30212`, `rules=215`, `elapsedMs=18725` (граница 54 000),
  `/sweep` single-flight 409.
- Trace: `tmp-agents/trace-44.md` (не удалять).

