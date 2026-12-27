# 32. T3 — этап 3: приёмка паков роутинга из балансеров (устройство `ca8fcf7`, `import sub`)

Независимая приёмка этапа 3 конвейера по задаче **T3**. Код **не правился**, коммитов нет.
Ветка `clean-core`, HEAD `7ff5740c` («T3 stage 2: keep balancer routing…»), дерево на входе и на выходе
чистое (кроме `docs/reports/32-…` и `docs/state/t3.md`).

- Устройство: `ca8fcf7` (RMX2063, Android 11), adb `E:\Android\Sdk\platform-tools\adb.exe`,
  debug-приложение `com.v2ray.ang.fdroid` 2.3.10, **переустановлено из APK этого этапа**:
  `lastUpdateTime` было `2026-12-27 23:16:47` → стало **`2026-12-28 02:16:12`** (устройство UTC+3).
  Release `com.v2ray.ang` не трогался.
- Секреты не печатались: URL реальной подписки, токены, адреса/UUID нод — `<redacted>`; `docs/sub.md`,
  `docs/sub-nodes.b64` не открывались.
- Времена логов — локальное время устройства (UTC+3), в снимках `/status` — UTC.
- Артефакты: `tmp-agents/trace-32.md` (оставлен), `tmp-agents/worklog-32.md` и фикстура удалены.

---

## 1. Подготовка (что и как сделано)

1. **Статика** (без устройства): полный прогон `:app:testFdroidDebugUnitTest --rerun-tasks
   --no-build-cache --console=plain` → `BUILD SUCCESSFUL in 2m 9s`; числа **из XML**
   (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, 75 файлов):
   **suites=75, tests=422, failures=0, errors=0, skipped=1** — совпадает с ожиданием 75/422/0/0/1.
   `:app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 6s`;
   `lint-results-fdroidDebug.txt` последняя строка **`0 errors, 296 warnings`** (база 296/0, новых issue нет).
   Проверка clean-core по 20 файлам этапа 2 (`BalancerRouting*.kt`, `SmartPoolRoutingPlan.kt`,
   `SmartPoolConfigBuilder.kt`, `SmartPoolManager.kt`, `SmartPoolStatusServer.kt`, `SmartPoolUiState.kt`,
   `ServerSmartPoolActivity.kt`, `MultiSelectField.kt`, `AngSubscriptionUpdater.kt`, `CoreDirectSocks.kt`,
   `CoreConfigCustomBuilder.kt`, `ProfileItem.kt`, `AutoGroupRule.kt`, `GistRuleItem.kt`,
   `GistAutoRuleProvider.kt`, `GistSyncManager.kt`, `QuickTileResolver.kt`, `strings.xml` ×2) на
   `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(`
   → **0 совпадений**.
2. **Сборка/установка**: `:app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 8s`;
   `adb -s ca8fcf7 install -r v2rayNG_2.3.10-fdroid_arm64-v8a.apk` → `Success`, `lastUpdateTime`
   обновился (см. шапку). Приложение запущено, `FATAL EXCEPTION` в logcat — **0**.
3. **Фикстура** (`tmp-agents/t3sub/sub.txt`, локальный `python -m http.server 8099 --bind 127.0.0.1`
   + `adb -s ca8fcf7 reverse tcp:8099 tcp:8099`): Happ/sing-box-подобный JSON — 2 заглушки-ноды
   (`type: vless`, адреса `198.51.100.7/.8`, имя с `expire` → отсекаются фильтром пула, поэтому
   `cand` не растёт), группы `selector` `auto-bal` (remarks `Happ Big: auto-bal`), `urltest`
   `manual-bal` (`Manual Balancer`), `urltest` `bad-bal`, `freedom`/`blackhole`/`dns`,
   `routing.rules` с 4 наборами (в т.ч. правила с `balancerTag`, с тегом ноды, с `dns`, с `inboundTag`,
   без владельца («общий») и **битое** `regexp: [` для `bad-bal`) и `routing.balancers[]`.
   Импорт — **штатный**: вкладка `import sub` (та, что смотрит на `http://127.0.0.1:8099/sub.txt`) →
   «Дополнительные параметры» → «Обновить подписку».
4. **Реальный APK/ядро**: `AndroidLibXrayLite`/`hev` не пересобирались (в этапе 2 не менялись).

---

## 2. Вердикты по чек-листу §8 отчёта 30 (21 пункт)

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Установка APK этапа, запуск, `FATAL EXCEPTION` | **ПОДТВЕРЖДЕНО** | `install -r … arm64-v8a` → `Success`; `lastUpdateTime=2026-12-28 02:16:12` (было `2026-12-27 23:16:47`); `FATAL EXCEPTION` в logcat — 0 (весь буфер) |
| 2 | Базовая линия подписки `import sub` при пустом выборе | **ПОДТВЕРЖДЕНО** (с оговоркой по числу нод) | `raw=236 cand=150`; `nodes=150, inbounds=151, outbounds=153, rules=153, directSocks=socks-10807 in 155,8 ms`; `dispatcher listening on 127.0.0.1:10808`; `SmartPoolStatusServer listening on 127.0.0.1:29998`; `direct socks 127.0.0.1:10807 → direct-original`. **Оговорка:** до импорта фикстуры пул на этом же устройстве поднялся с `nodes=256, rules=259` (`raw=425 cand=261`, portLimit 256) — состав подписок с отчёта 29 изменился (234+191 вместо 234+234); это не регрессия T3, см. §3.1 |
| 3 | Синтетическая JSON-подписка `import sub` + обновление в UI | **ПОДТВЕРЖДЕНО** | `📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)` → `📋 [Подписка] Распарсено 2 узлов для группы 'import sub'` → **`📦 [RoutingPack] Подписка 'import sub': паков 4 (правил 10)`**; вкладка стала `import sub (2)`. Паков 4, а не 2: три балансера + «общий» пак (правила без владельца) — по алгоритму этапа 2 |
| 4 | Редактор пула: поле выбора рядом с `tolerance` | **ПОДТВЕРЖДЕНО** | `ServerSmartPoolActivity`: сразу после `Tolerance (ms)` — поле `Наборы роутинга из балансеров`, значения `Ничего не выбрано` / `Выбрано: 0/4`; диалог `Выберите наборы роутинга`, **4** строки `checkable="true"`: `Happ Big: auto-bal — import sub, правил: 4`, `Manual Balancer — import sub, правил: 3`, `Happ Big: bad-bal — import sub, правил: 1`, `Happ Big: общий — import sub, правил: 2`, кнопки `Отмена`/`ОК`; мультивыбор подтверждён (`checked="true"` у **2** строк одновременно) |
| 5 | Один пак → `packs=1`, `rules=153+A` | **ПОДТВЕРЖДЕНО** | `SmartPool: routing packs applied: packs=1, selected=rp_e5123d6f042b1281, added=2, dropped=2 (inbound=0, proxy=2, dns=0, empty=0, invalid=0), capped=0`; `built multi-inbound config: nodes=150, …, rules=155` (153+2); ядро стартовало, лидер 30017; `EMPTY pool` — 0 |
| 6 | Два пака → `packs=2`, дедуп, рост < 200 | **ПОДТВЕРЖДЕНО** | `routing packs applied: packs=2, selected=rp_87e13a667b10aa06,rp_e5123d6f042b1281, added=4, dropped=3 (inbound=0, proxy=2, dns=1, empty=0, invalid=0), capped=0`; `rules=157` (153+4), рост 4 < 200; `added=4` ≤ суммы (2+2), дубликатов нет |
| 7 | `block` из пака реально блокирует | **ПОДТВЕРЖДЕНО** | через `--socks5-hostname 127.0.0.1:10808`: `https://blocked.example.com` (правило `domain:blocked.example.com → block` из пака `auto-bal`) → curl exit **35**, код `000` (обрыв); контрольный `https://www.gstatic.com/generate_204` → **204** |
| 8 | `direct` из пака не рвёт пул | **ПОДТВЕРЖДЕНО** (косвенно) | В том же паке правило `direct.example.org → direct` (`added=2`, `dropped` его не считает); контрольный домен → 204, `GET /status` → 200, лидер жив, `EMPTY pool` — 0. Отдельный запрос именно к домену из `direct`-правила (домен не резолвится) — не делался |
| 9 | Порядок/выживаемость: трафик через 10808 идёт через лидера | **ПОДТВЕРЖДЕНО** | при выбранном паке (`rules=155`) `/status` до/после запросов: `activeConnections` 4→8→7, лидер 30018→30031, `routing={"packs":1,"rules":2}`; правила `in-3000X` не перехвачены (иначе лидер бы не поехал) |
| 10 | Убрать выбор (0 паков) → `rules=153` | **ПОДТВЕРЖДЕНО** | после снятия галки: `built multi-inbound config: nodes=150, …, rules=153`, строки `routing packs applied` в логе нет; `/status` → `routing={"packs":0,"rules":0}` |
| 11 | Свой роутинг на каждую группу: два пула с разными паками | **ПОДТВЕРЖДЕНО** | `Overseas Auto`: `packs=1, selected=rp_e5123d6f042b1281, added=2`, `nodes=150, rules=155`. `RU/RB Bridge` (свой фильтр, `Matched Proxies: 48`): `packs=1, selected=rp_87e13a667b10aa06, added=2, dropped=1 (dns=1)`, `starting session for 'RU/RB Bridge', pool size: 48`. Пакеты и правила разные (`A ≠ B`) |
| 12 | Персистентность: перезапуск приложения | **ПОДТВЕРЖДЕНО** | `am force-stop com.v2ray.ang.fdroid` → запуск → редактор `Overseas Auto`: поле показывает `Happ Big: auto-bal`, `Выбрано: 1/4`; пул после старта снова `packs=1, rules=155` |
| 13 | Регрессия SP-1/F4 | **ПОДТВЕРЖДЕНО** | `scope='' regex='…' raw=236 cand=150` (после импорта фикстуры; до него `raw=425 cand=261`), RU-подобных имён в `/status` — **0** из 150; `EMPTY pool` — 0, `invalid filter regex` — 0, `routing packs not found` — 0 |
| 14 | Регрессия T1 (10807) | **ПОДТВЕРЖДЕНО** | `curl --socks5-hostname 127.0.0.1:10807 …generate_204` → **204**; `curl -x http://127.0.0.1:10807 …` → **204**; `/proc/net/tcp`: на `2A37` ровно **1** LISTEN (остальные 2 строки — established) |
| 15 | Пулы, не только лидер: 9+ снимков `/status` | **ПОДТВЕРЖДЕНО** | 14 снимков (23:18:45–23:23:08 UTC, §3.2): `total=256`, лидер **менялся**: 30084 → 30021 → 30160 → 30017 → 30154 (± далее 30018 → 30031 при запросах); `standbys=8` во всех снимках, `latencyMs` 172…376 (>0); `stash` 1→4→1→0→1 (`recruiter.stashSize` = длине `stash`); `cold` 243…247, нод с известной задержкой 52→65 (растёт); `Active Ring calibrated, N alive` 7…9 в логе |
| 16 | Порты и FD | **ПОДТВЕРЖДЕНО** | `/proc/net/tcp`: LISTEN 10807 + **256** портов `30001…30256` (при `nodes=256`; после фикстуры — 150 портов `30001…30150`); `/proc/net/tcp6`: `2A38` (10808), `752E` (29998), `BCB0`-подобные — соединения; `run-as … ls /proc/17349/fd | wc -l` → **500**, `Max open files 32768`, `Max processes 21234` |
| 17 | Устойчивость при смене лидера с выбранным паком | **ПОДТВЕРЖДЕНО** | 3 запроса через 10808 с интервалом 20 с: **204 / 204 / 204**; лидер при этом сменился 30018 → 30031; `FATAL EXCEPTION` — 0 |
| 18 | Невалидный пак не ломает пул | **ПОДТВЕРЖДЕНО** | `W SmartPool: routing pack 'Happ Big: bad-bal' skipped: invalid regexp: [` + `routing packs applied: packs=1, selected=rp_6da36fa62168bf1d, added=0, dropped=1 (inbound=0, proxy=0, dns=0, empty=0, invalid=1), capped=0`; `rules=153`; ядро стартовало, лидер 30018, `Active Ring calibrated, 7 alive`, `EMPTY pool` — 0 |
| 19 | Чистота clean-core | **ПОДТВЕРЖДЕНО** | греп 20 файлов этапа 2 → **0** совпадений (включая `\.protect\(`) |
| 20 | Тесты/линт (по XML/HTML) | **ПОДТВЕРЖДЕНО** | XML: **75 наборов / 422 теста / 0 failures / 0 errors / 1 skipped**; линт: **0 errors / 296 warnings** |
| 21 | Уборка | **ПОДТВЕРЖДЕНО** | http-сервер остановлен, `adb forward/reverse --remove-all` (списки пусты), временные файлы и фикстура удалены; приложение оставлено установленным |

**Итог по чек-листу: 21 ПОДТВЕРЖДЕНО, 0 НЕ ПОДТВЕРЖДЕНО, 0 НЕ ПРОВЕРЕНО** (две оговорки: число нод
базовой линии — см. п.2 и §3.1; `direct`-правило проверено косвенно — см. п.8).

---

## 3. Факты (логи, `/status`, порты)

### 3.1. Старт пула и импорт фикстуры

```
02:17:38 I SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=425 cand=261
02:17:38 I SmartPool: building multi-inbound config for 'Overseas Auto', found 261 nodes (limit: 256)
02:17:38 I SmartPool: built multi-inbound config: nodes=256, inbounds=257, outbounds=259, rules=259, directSocks=socks-10807 in 345,6 ms
02:17:39 I SmartPool: starting session for 'Overseas Auto', pool size: 256, portLimit: 256
02:17:39 I SmartPool: dispatcher listening on 127.0.0.1:10808 / SmartPoolStatusServer listening on 127.0.0.1:29998
```
Это состояние **до** импорта фикстуры: на устройстве после отчёта 29 подписки содержали 234 + 191 ноду
(`raw=425`), дедуп+фильтр дали `cand=261`, порт-лимит обрезал до 256 → `rules=259`. Ни одна строка
T3 здесь не участвует (выбор паков пуст, `routing` в конфиг не входит) — то есть `nodes=150/rules=153`
из отчёта 29 были свойством **того** состава подписок, а не инвариантом кода.

После импорта фикстуры в локальную `import sub` (2 заглушки-ноды, отсекаемые фильтром) и возврата к
`cand`:

```
02:23:33 I SmartPool: scope='' regex='…' raw=236 cand=150
02:23:33 I SmartPool: routing packs applied: packs=1, selected=rp_e5123d6f042b1281, added=2, dropped=2 (inbound=0, proxy=2, dns=0, empty=0, invalid=0), capped=0
02:23:33 I SmartPool: built multi-inbound config: nodes=150, inbounds=151, outbounds=153, rules=155, directSocks=socks-10807 in 155,8 ms
```

### 3.2. Снимки `/status` (14 шт., `adb forward tcp:29998`, UTC)

```
23:18:45 leader=30084/218ms total=256 avail=256 cd=0 act=10 standbys=8/220..309 stash=1 cold=246(lat>0:52,-1:194) routing=0/0
23:19:27 leader=30021/226ms total=256 … standbys=8/228..357 stash=4 cold=243(lat>0:55,-1:188)
23:19:47 leader=30160/178ms … standbys=8/206..294 stash=1 cold=246(lat>0:58,-1:188)
23:20:27 leader=30160/206ms … standbys=8/199..376 stash=0 cold=247(lat>0:59,-1:188)
23:21:07 leader=30160/185ms … standbys=8/191..271 stash=0 cold=247(lat>0:62,-1:185)
23:22:08 leader=30017/200ms … standbys=8/212..328 stash=0 cold=247(lat>0:61,-1:186)
23:22:28 leader=30154/166ms … standbys=8/185..253 stash=0 cold=247(lat>0:62,-1:185)
23:23:08 leader=30154/154ms … standbys=8/172..219 stash=0 cold=247(lat>0:65,-1:182)
```
(`acting` 4…10 во всех снимках; `recruiterStash` совпадал с длиной `stash`; после импорта фикстуры
`total=150`, лидеры 30017/30018/30031, `standbys` 6…7 в моменты смены лидера, `routing` появился.)

### 3.3. Порты/сеть и регрессия T1

```
/proc/net/tcp  LISTEN 258 = 10807 + 30001…30256 + эфемерный 39645 (при 256 нодах)
/proc/net/tcp6 LISTEN 3   = 8099 (adb reverse) + 2A38 (10808) + 752E (29998)
10807: socks5 → 204, http (-x) → 204; на 2A37 ровно 1 LISTEN
tun0: inet 10.10.14.1/30 (режим VPN)
run-as com.v2ray.ang.fdroid ls /proc/17349/fd | wc -l → 500; Max open files 32768
```

### 3.4. UI-факты

- Вкладки на старте: `Default (0)`, `import sub (0)`, `⚡ Smart Pool (3)`, `import sub (0)`; после
  обновления локальной — `import sub (191)` → `import sub (2)` (фикстура).
- Редактор `Overseas Auto`: `Наименьшая задержка` (Все группы) → `Max Active Ports Limit 256` →
  `Interval 20s` → `Tolerance (ms) 30.0` → **`Наборы роутинга из балансеров`** → `Validation Method` →
  `Интервал автообновления 60m`; внизу `Matched Proxies: 150 | Int: 20s | Tol: 30.0`.
- `RU/RB Bridge`: тот же экран, `Matched Proxies: 48`, поле показывает `Manual Balancer / Выбрано: 1/4`.

---

## 4. Дефекты

Пунктов с вердиктом `НЕ ПОДТВЕРЖДЕНО` и `НЕ ПРОВЕРЕНО` нет. Ниже — наблюдения, ни одно из них не
ломает функциональность паков (приоритет P3, кроме D2 — P2 по документации).

| ID | Приоритет | Наблюдение |
|---|---|---|
| D1 | P3 | `/status` отдаёт `"routing":{"packs":0,"rules":0}` **и при пустом выборе**, тогда как отчёт 31 §2 обещает поле «только если выбор не пуст» (`SmartPoolRoutingPlan.statusSummary` возвращает `0/0`, а не `null`). Поведение безвредно, но обещание в отчёте etage 2 не соответствует коду — либо поправить отчёт 31 (errata), либо возвращать `null` при пустом выборе |
| D2 | P3 | Число паков из фикстуры — 4, а не «2», как в формулировке §8 п.3: правила без `balancerTag`/тега-группы собираются в отдельный «общий» пак (`Happ Big: общий`). Это соответствует алгоритму отчёта 30 §4 (T3-2), просто ожидание в чек-листе было приблизительным |
| D3 | P3 | Базовая линия «`nodes=150, rules=153`» из отчёта 29 не воспроизводится на исходном состоянии устройства: там было 256 нод (`raw=425`, `rules=259`) из-за сменившегося состава подписок (234 + 191). На `cand=150` чисел `150/153` сходятся. Рекомендация: в чек-листах этапов 3 фиксировать числа как функцию `cand` (`rules = cand + 3`), а не как константу |
| D4 | P3 | `blocked.example.com` через 10808 даёт `curl exit 35` (TLS-обрыв) — ожидаемо для `blackhole`, но в отчёте этапа 2 стоит явно указать, что признак «правило `block` сработало» — обрыв без HTTP-кода, а не 4xx/5xx |

---

## 5. Что не проверено и почему

1. **`direct`-правило пака «в лоб»** (п.8): домен `direct.example.org` не существует, поэтому запрос к
   нему показал бы DNS-ошибку пула, а не эффект правила. Подтверждено косвенно: правило принято в
   конфиг (`added=2` для пака из 4 правил), пул и лидер живы, контрольный домен → 204.
2. **Правило с `inboundTag`** (из «общего» пака) на живой конфиг не влияло — его отбрасывает маппер
   (`dropped:inbound`); в живом прогоне выбранные паки не содержали таких правил среди применённых
   (`inbound=0` в обоих применениях). Покрыто тестом `BalancerRoutingMapperTest` (этап 2).
3. **UDP через 10808/10807** — штатный `curl` на устройстве UDP через SOCKS не умеет (как и в
   отчёте 29 §5.2); отдельным пунктом T3 не значилось.
4. **TalkBack/тема/динамический цвет** для `FormMultiSelectField` — не проверялись (нет инструмента
   для TalkBack); a11y-разметка (`checkable="true"`, один фокусный узел на строку) видна в дампе UI.
5. **Обновление подписки с тем же балансером** (стабильность `id` пака на устройстве): `id` паков
   при переимпорте не менялись (`rp_e5123d6f042b1281`, `rp_87e13a667b10aa06` одинаковы до и после
   повторных сборок конфига), но отдельный повторный импорт фикстуры после выбора не делался —
   стабильность `id` покрыта JVM-тестом `BalancerRoutingExtractorTest.packIdIsStableWhenOutboundsAreReordered`.

---

## 6. Состояние устройства после прогона и уборка

- Debug `com.v2ray.ang.fdroid` **оставлен установленным** (APK этого этапа, `2.3.10`,
  `lastUpdateTime=2026-12-28 02:16:12`), release `com.v2ray.ang` не тронут.
- Режим **VPN**, профиль **`Overseas Auto`** (пул 150 нод, `raw=236 cand=150`, `rules=155` — выбран
  пак `Happ Big: auto-bal`), служба **запущена**, `tun0` up, `10808`/`29998`/`10807` LISTEN.
- В `MMKV` остались **4 пака** из подписки `import sub` (фикстура) и выбор: `Overseas Auto` →
  `Happ Big: auto-bal`, `RU/RB Bridge` → `Manual Balancer`. **Внимание:** локальная подписка
  `import sub` (`http://127.0.0.1:8099/sub.txt`) теперь содержит 2 заглушки-ноды фикстуры вместо
  реальных 191; реальные 150 кандидатов пула берутся из второй `import sub` (реальный URL, 234 ноды в
  кэше). Чтобы убрать фикстуру — обновить локальную `import sub` из реального источника или удалить её;
  выбор паков — снять галки в редакторе.
- Убрано: локальный `python -m http.server 8099` остановлен, `adb forward --remove-all`,
  `adb reverse --remove-all`, `tmp-agents/t3sub/`, `snap32.*`, `ui*.xml`, `status0.json`, `tcp*.txt`,
  `worklog-32.md` удалены. Оставлены `tmp-agents/trace-32.md`, `docs/state/t3.md`, этот отчёт.

---

## 7. Состояние для следующего агента

- **T3 принимается:** 21/21 пунктов §8 отчёта 30 — `ПОДТВЕРЖДЕНО`; 4 наблюдения P3 (D1–D4), ни одно
  не блокирует. Если оркестратор захочет — D1 закрывается одной правкой (возвращать `null` из
  `statusSummary` при пустом выборе) + errata к отчёту 31.
- **Ключевые числа прогона:** тесты XML 75/422/0/0/1; линт 0 errors / 296 warnings; clean-core — 0;
  пул `import sub`: `raw=236 cand=150`, `nodes=150, inbounds=151, outbounds=153`, `rules`
  153 → **155** (1 пак, `added=2`) → **157** (2 пака, `added=4`) → **153** (0 паков) / **153** при
  битом паке (`invalid=1`); `/status` 14 снимков, лидер менялся 6 раз, `standbys=8`, `stash` 0…4,
  `cold` 243…247; 150 портов в пуле + 256 до фикстуры; FD 500/32768; 10807 — 204/204, 1 LISTEN;
  3 запроса через 10808 при смене лидера — 204/204/204.
- **Что осталось:** закрыть наблюдения D1–D4 (или принять как есть); при желании — вернуть локальную
  `import sub` на реальный источник и снять выбор пака в `Overseas Auto`.
- **Блокеры:** нет.
