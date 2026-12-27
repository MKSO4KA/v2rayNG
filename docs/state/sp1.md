# SP-1 — живое состояние задачи (для межагентского взаимодействия)

Файл обновляют **все агенты**, работающие по SP-1, по ходу работы, а не только в конце.
Читать его первым делом при старте: здесь видно, кто что сделал, где остановился предыдущий агент
и что делать следующему.

- Задача: **SP-1** — SmartPool на подписке из 234 нод даёт пустые горячий/тёплый/холодный пулы
  («даже при 256 портах»). Описание — `docs/BUGS.md`, раздел `## SP-1`.
- Ветка: `clean-core`. Устройство для приёмки: `ca8fcf7` (`RMX2063`, Android 11), adb —
  `E:\Android\Sdk\platform-tools\adb.exe`.
- Правила конвейера: `docs/WORKFLOW.md`. Общий handoff: `docs/HANDOFF.md`.

---

## 1. Где мы сейчас (обновляет оркестратор)

| Этап | Отчёт | Статус |
|---|---|---|
| Разведка + план | `docs/reports/21-sp1-recon.md`, `docs/reports/22-sp1-recon.md` | **готово** (22 — эталон) |
| Реализация фикса SP-1 (без F4) | `docs/reports/23-sp1-fix.md` | **готово** — 69 наборов / 366 тестов / 0 failed / 1 skipped; линт 0 errors / 296 warnings |
| F4 / R4 (семантика фильтра) | `docs/reports/24-sp1-fix-f4.md` | **готово** — 69 наборов / 370 тестов / 0 failed / 1 skipped; линт 0 errors / 296 warnings |
| Приёмка на устройстве | `docs/reports/25-sp1-acceptance.md` | **готово** — вердикты: 21 ПОДТВЕРЖДЕНО, 0 НЕ ПОДТВЕРЖДЕНО, 1 НЕ ПРОВЕРЕНО (blacklist в конфиге ядра; см. §«Этап 3» внизу) |

## 2. Этап 1 — разведка (готово)

- Отчёт 22 (`docs/reports/22-sp1-recon.md`) — план `I1…I4`, `F1…F6`, `T1…T7`, `N1…N4`, `C1…C4`.
- Корневая причина: `targetSubId` профиля пула = `__smart_pool_group__`
  (`ServerSmartPoolActivity.kt:36-37` → `SmartPoolUiState.kt:70` → `:46`), а `getValidPoolCandidates`
  (`SmartPoolManager.kt:105-112`) читает список этой группы, где только `SMART_POOL`-профили,
  которые отсеивает `AutoGroupMatcher.isValidForAutoGroup` (`AutoGroupMatcher.kt:44`) ⇒ 0 кандидатов.
- Факты подписки (пересчитано, см. `docs/BUGS.md`): 234 ноды, 179 хостов, максимум 14 нод на хост;
  `vless` 186 / `hysteria2` 33 / `ss` 15; ~205–216 кандидатов после дедупа.

## 3. Этап 2 — реализация SP-1 (готово, отчёт 23)

Объём: `I1…I4`, `F1…F3`, `F5`, `F6`, тесты `T1…T7`. **F4 не входит** (см. §4), коммит делал оркестратор.

### Этап 2 (отчёт 23) — статус: ЗАВЕРШЁН

- **Числа (из XML `app\build\test-results\testFdroidDebugUnitTest\*.xml`, перепроверено оркестратором):**
  `suites=69  tests=366  failures=0  errors=0  skipped=1` (было 66 / 354 → +3 набора, +12 тестов).
  Сборка `:app:assembleFdroidDebug` — `BUILD SUCCESSFUL in 26s`.
  Линт `:app:lintFdroidDebug` — `0 errors, 296 warnings` (фон базы P10).
- **Что сделано:** `I1` лог `scope/regex/raw/cand` в `getValidPoolCandidates`; `I2` WARN «EMPTY pool»
  до поднятия диспетчера; `I3` стартовые INFO переведены на тег `SmartPoolConstants.TAG`;
  `I4` WARN при 0 inbound + тайминг сборки конфига при >128 нод; `F1` `normalizeTargetSubId`
  (id группы и пустой id — не подписка-цель) в `SmartPoolManager` + `CoreConfigCustomBuilder`;
  `F2` `SmartPoolUiState.fromProfileItem`/`toProfileItem`; `F3` `GistAutoRuleProvider.buildPoolProfile`
  пишет `smartPoolTargetSubId` всегда; `F5` inbound только при не-null outbound;
  `F6` `startSession(..., autoStart)` — пробы стартуют в `onCoreStarted()`.
- **Тесты:** новые `SmartPoolCandidateScopeTest` (2), `SmartPoolUiStateTest` (4),
  `SmartPoolManagerEmptyPoolTest` (1); дополнены `GistAutoRuleProviderTest` (+2),
  `SmartPoolResourceBenchmarkTest` (+2, 234 ноды — 39.2 мс), `QuickTileResolverTest` (+1 и два старых
  ожидания `null → ""`). `AutoGroupMatcher`/`AutoGroupMatcherTest` не менялись.
- **Отклонения от плана:** `normalizeTargetSubId` применён к склеенным `targetSubId ?: activeProfile…`,
  чтобы явный `""` («Все группы») не проваливался в цель старого профиля; `autoStart` добавлен,
  чтобы тест не поднимал сетевой baseline-зонд; `F3` потребовал поправить 2 старых assert'а.
- **Что дальше:** этап 2 по F4 (отчёт 24), затем этап 3 на `ca8fcf7`.
- **Открытые вопросы:** живые проверки (N1–N4) — см. §6; до этапа 3 пул на устройстве не поднимался.

## 4. F4 / R4 — решение оркестратора (семантика фильтра)

Контекст: владелец реально пользуется gist-правилами как **RULES JSON** для автогрупп:
`https://gist.github.com/MKSO4KA/574351a62baaeeb8b90aecabb368bb61/raw/rules.json`
(3 правила: `RU/RB Auto`, `RU/RB Bridge`, `Overseas Auto` — все с `{flag:RU}`, `(?i)` и якорями
`^…$`). Отдельный файл того же gist'а — **blacklist.json** (`[{pattern, comment}]`,
`domain:…`-паттерны) — идёт в routing-правила ядра (`CoreConfigManager.kt:111`, 
`SmartPoolConfigBuilder.kt:64`), фильтра пула не касается.

Решение (владелец отдал на усмотрение, критерий — «чтобы пулы и автогруппы нормально работали»):

1. `AutoGroupMatcher.matchProfile` (и путь через `getFilteredRoutingProxies`) принимает совпадение
   **по `remarks` ИЛИ по `"[TYPE] remarks"`** — аддитивно, заякоренные шаблоны (`^🇩🇪`, `^Russia`)
   начинают работать, ничего работающего сейчас не ломается.
2. **Битый regex → `LogUtil.w` с шаблоном и трактовка «фильтр не задан»** (все кандидаты) вместо
   литерального fallback, который молча обнуляет пул. Семантику `SmartRegexMatcher.matches()` и
   `.filter()` привести к тому же поведению (сейчас они расходятся: `filter()` возвращает всех,
   `matches()` — никого).

## 5. Ответы владельца (2026-12-27) → что это значит

Владелец ответил на вопросы этапа 3:

1. **Путь включения: авто-группа `overseas auto` из Gist `rules.json`.** Фактические значения
   `smartPoolTargetSubId` / `smartPoolFilterRegex` в MMKV он не смотрел и не знает.
2. Сколько нод реально в MMKV после импорта — **не проверял**.
3. Поднимает ли ядро 234 inbound'а (FD, время старта, порты 30001+) — **не проверял**.
4. **Симптомы «сбоя» — две формы:**
   - «**smart pool dispatcher not reachable**» — временами;
   - «**только один активный лидер, и он пинговался**» — временами.
   Причину не знает, логов не видел.
5. `PREF_DYNAMIC_SOCKS_PORT` — **не проверял**.
6. Попадают ли паттерны `blacklist.json` в routing-правила ядра — **не проверял**.

### Разбор ответов по коду

- **Форма 1 («dispatcher not reachable») ровно соответствует корневой причине.** Авто-группа строит
  пул через `GistAutoRuleProvider.buildPoolProfile`, а он ставит
  `profile.subscriptionId = SmartPoolConstants.SMART_POOL_GROUP_ID`. До фикса F3
  `smartPoolTargetSubId` писался только при непустом входе и оставался `null`, поэтому
  `targetSub := smartPoolTargetSubId ?: subscriptionId` давало `__smart_pool_group__` → 0
  кандидатов. Диспетчер при этом **поднимался** (стартует независимо от числа кандидатов), но
  лидера нет → соединение на 10808 не обслуживается → `measureViaSmartPoolDispatcher` возвращает
  `-1` (`CoreDelayTester.kt:86-99`) → в UI `errorStr = "SmartPool dispatcher unreachable"`
  (`CoreDelayTester.kt:44`). Это и есть «сбой».
- **Форма 2 («один активный лидер, и он пинговался»)** — случай, когда область подписки оказалась
  корректной (например, в редакторе пула выбран «Все группы», тогда `smartPoolTargetSubId = ""` и
  `getValidPoolCandidates` берёт все серверы). Тогда кандидаты есть, лидер появляется, задержка
  через диспетчер измеряется. Почему лидер **один** и не видно тёплого/холодного — вопрос к этапу
  3: смотреть `pool.total`, `leader`/`standby`, наполнение тёплого и холодного, и не мешает ли F6
  (пробы поднимались раньше старта ядра).

## 6. Открытые вопросы для этапа 3 (проверить на устройстве)

Ответы владельца — в §5, там же, что из них следует. Кратко, что осталось выяснить:

1. Фактические `smartPoolTargetSubId` и `smartPoolFilterRegex` в MMKV после авто-группы
   `overseas auto` (ждём `smartPoolTargetSubId = ""` — «все группы», `filterRegex` = regex правила).
2. Сколько нод реально в MMKV после импорта (ожидаемо ~205–216).
3. Поднимает ли ядро 234 inbound'а (лимит FD, время старта, число слушающих портов 30001+).
4. Наполняется ли после фикса не только горячий, но и тёплый/холодный пул (`/status`: `pool.total`,
   `leader`, `standby`), и нет ли задержки первого лидера из-за F6.
5. `PREF_DYNAMIC_SOCKS_PORT` — должен быть выключен.
6. Попадают ли паттерны `blacklist.json` (`domain:rezvorck.github.io`, `domain:tigr1234566.github.io`)
   в routing-правила ядра — проверить сгенерированный конфиг.
7. Форма 1 должна исчезнуть на сборке с фиксом: пустой пул обязан дать внятный WARN (`I2`), а не
   молчаливый `dispatcher unreachable`.
8. **Статус-сервер `127.0.0.1:29998` (наблюдение владельца: «все ноды видны, но пинг -1 у всех»).**
   `adb forward tcp:29998 tcp:29998` → `GET /status`: смотреть `latencyMs` у нод, `leader`,
   `standbys`, `stash`, `cold`. По коду `-1` у всех = ни одна проба не прошла
   (`SmartPoolBalancer.kt:71` берёт `hist?.lastLatencyMs ?: -1L`), а проба идёт через локальный
   socks-порт ноды на `https://www.gstatic.com/generate_204` (`SmartPoolProber.kt:228-255`). Это
   ожидаемо до фикса F6 (пробы стартовали раньше ядра); после фикса ждём `latencyMs > 0`, лидера и
   наполнение standby. Проверить также logcat на `FastStart` / `Active Ring calibrated` /
   `SmartPoolStatusServer listening`, слушающие порты 30001+, старт ядра на 234 inbound'ах и
   актуальность подмодуля `AndroidLibXrayLite` (сейчас `ea96a7f`, Xray-core v26.9.30, 2026-10-01).

---

## Этап 2 (отчёт 24) — F4

Статус: **ЗАВЕРШЁН** (код + тесты + прогоны; коммит — оркестратор).

- **Числа (из XML `app\build\test-results\testFdroidDebugUnitTest\*.xml`, полный
  `--rerun-tasks --no-build-cache` последним):** `suites=69  tests=370  failures=0  errors=0
  skipped=1` (было 366 → **+4**: `AutoGroupMatcherTest` 8→11, `SmartRegexMatcherTest` 6→7).
  `:app:assembleFdroidDebug` — `BUILD SUCCESSFUL in 21s`;
  `:app:lintFdroidDebug` — `BUILD SUCCESSFUL in 4m 49s`, отчёт `0 errors, 296 warnings`
  (фон отчёта 23, issue на изменённые файлы — 0).
- **Сделано (код):**
  - `smartpool/SmartRegexMatcher.kt` — warn-once лог невалидного шаблона в `compileSafe`
    (`LogUtil.w(SmartPoolConstants.TAG, …)` с самим шаблоном, множество уже отчитанных шаблонов);
    `matches(pattern, text)` при невалидном шаблоне возвращает `true` («фильтр не задан»);
    `filter()` это уже делал — теперь закреплено тестом.
  - `smartpool/AutoGroupMatcher.kt` — `matchProfile(profile, processedRegex, regex)` матчит по
    `profileHaystack(profile)` **ИЛИ** по `profile.remarks` (аддитивно); при `regex == null`
    возвращает `true` для всех кандидатов; литеральный substring-fallback удалён.
- **Сделано (тесты `T4`):** `AutoGroupMatcherTest` — добавлены `testAnchoredRuleMatchesRemarks`,
  `testOwnerRuRbAutoRule`, `testOwnerOverseasAutoRule`, переписан
  `testBrokenRegexFallsBackToAllCandidates` (бывший `…LiteralSubstring`), обновлён
  `testMatchProfileUsesTypeAndRemarksHaystack`; `SmartRegexMatcherTest` — добавлен
  `testInvalidPatternIsTreatedAsNoFilter`.
- **Не менялись:** `expandFlagShorthands`, `expandFlagMacros`, `normalizePattern`; области отчёта 23
  (`SmartPoolManager.normalizeTargetSubId`, `SmartPoolUiState`, `GistAutoRuleProvider.buildPoolProfile`,
  `SmartPoolConfigBuilder`, `SmartPoolProber`) не тронуты.
- **Отклонения:** см. §7 отчёта 24 (трактовка «не матчит узел с флагом РФ», снятые ассерты старого
  литерального fallback, `LogUtil.w` в JVM-тестах печатает `W/SmartPool: …` в stdout).
- **Дальше:** коммит ветки оркестратором, затем этап 3 на `ca8fcf7` — в первую очередь проверить,
  что `overseas auto` даёт `cand > 0` при `smartPoolTargetSubId = ""` и regex правила из gist'а, и
  что в logcat нет `W/SmartPool: SmartRegexMatcher: invalid filter regex …` (если есть — сохранён
  битый шаблон, пул при этом не пустой).
- **Блокеры:** нет.

---

## Этап 3 (отчёт 25) — приёмка

Статус: **ЗАВЕРШЁН** (устройство `ca8fcf7`; код, тесты, Makefile, gradle не правились; коммит — за
оркестратором). Отчёт — `docs/reports/25-sp1-acceptance.md`, trace — `tmp-agents/trace-25.md`.

### Сводка вердиктов

- **Статика (Часть A):** все пункты — **ПОДТВЕРЖДЕНО**. XML: `suites=69 tests=370 failures=0
  errors=0 skipped=1` (пересчитано из `app\build\test-results\testFdroidDebugUnitTest\*.xml`);
  линт `0 errors, 296 warnings` (`lint-results-fdroidDebug.txt:1204`). Код `I1` (`SmartPoolManager.kt:123`),
  `I2` (`:204-209`), `I3` (`CoreConfigCustomBuilder.kt:21`, `SmartPoolManager.kt:125,136,210,214,226,277`,
  `SmartPoolProber.kt:56,82,85,137,182,218`), `I4` (`SmartPoolConfigBuilder.kt:46-56,146-152`),
  `F1` (`SmartPoolManager.kt:110-114,173`; `CoreConfigCustomBuilder.kt:17-20`), `F2`
  (`SmartPoolUiState.kt:47,71`), `F3` (`GistAutoRuleProvider.kt:166`), `F4`
  (`AutoGroupMatcher.kt:65-68`; `SmartRegexMatcher.kt:12,70-90,92-102`), `F5`
  (`SmartPoolConfigBuilder.kt:100-107`), `F6` (`SmartPoolManager.kt:176,197,254`; `CoreServiceManager.kt:92,98,100`).
  `T1…T7` — файлы/методы на месте, покрытие `+4` после отчёта 23 и `+4` после отчёта 24.
  Греп чистоты по 8 изменённым `.kt` — `0 matches`.
- **Устройство (Часть B):** 11 пунктов **ПОДТВЕРЖДЕНО**, 1 — **НЕ ПРОВЕРЕНО** (blacklist в
  сгенерированном конфиге ядра), **НЕ ПОДТВЕРЖДЕНО — 0**.

### Ключевые числа с устройства

- Debug-сборка `com.v2ray.ang.fdroid` (2.3.10, fdroid, arm64-v8a) поставлена `install -r` — Success;
  release `com.v2ray.ang` не тронут. Импорт: **234 ноды** в MMKV (лог «Распарсено 234 узлов»);
  эндпоинт подписки из `docs/sub.md` отдаёт 404 (и с устройства, и с ПК, с mimicry-заголовками и без) —
  ноды залиты из `docs/sub-nodes.txt` через локальный сервер + `adb reverse tcp:8099`.
- Gist: `pref_gist_rules_url`/`pref_gist_blacklist_url` прописаны в SETTING; `[GistSync] SmartPool
  profiles synced from Gist rules: 3` (`RU/RB Auto`, `RU/RB Bridge`, `Overseas Auto`),
  `Blacklist patterns saved: 2` (`domain:rezvorck.github.io`, `domain:tigr1234566.github.io`).
- Пул `Overseas Auto` (`portLimit=256`, `scope=''` → все группы): `raw=234 cand=150`
  (`I1`), `starting session … pool size: 150` (`I3`), `built multi-inbound config … 368,7 ms`
  (`I4`), `dispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`,
  `⚡ [FastStart] Первый ответивший Лидер: 'Sweden | TCP-1' (376ms, порт 30001)`, `Active Ring
  calibrated, 5 alive`, рекрутер `Тёплый пул 1/23…3/23`; `EMPTY pool` — нет; `invalid filter regex` — нет.
- `GET /status` (29998): `pool.total=150`, `leader` `Finland | Hysteria2` `port=30051`
  `latencyMs=187`, `standbys=8`, `stash=0→1`, `cold=141`; задержки `187…246 мс` — **не `-1` у всех**
  (наблюдение владельца снято; холодные до sweep — `-1`, штатно).
- Диспетчер `10808` → `HTTP 204` на `https://www.gstatic.com/generate_204` («dispatcher not
  reachable» не воспроизводится). Порты: 150 LISTEN в 30001…30150 (`min=30001 max=30150`),
  10808 и 29998 тоже LISTEN. Ядро: `com.v2ray.ang.fdroid:daemon` pid 24210, `Max open files 32768`,
  открытых fd 540. `pref_dynamic_socks_port` в SETTING **отсутствует** → default `false`.
- F4 на реальных правилах: в пуле `Overseas Auto` RU-подобных нод **0 из 150**.

### Что не проверено

1. `blacklist.json` в сгенерированном routing-конфиге ядра (паттерны сохранены, но конфиг не
   дампится на диск/в лог; ядро после сохранения не перезапускалось).
2. Битый фильтр на устройстве (покрыт JVM-тестами), Quick Tile/QS-плитка, лимиты 16/64.
3. Импорт по реальному URL подписки **в самом приложении** — см. поправку ниже и `SP-2`
   (переклассифицирован в «не дефект»).

### Поправка после замечания владельца (2026-12-27T17:52Z)

Первоначальный вывод «эндпоинт подписки отдаёт 404 при любых заголовках» **снят**. Перепроверено
оркестратором (`curl 8.18.0` из Git for Windows; встроенный Windows curl не умеет `--compressed`):

- с набором заголовков владельца (`X-Device-OS: Android{token:v1:…}`) — **200**: 28517 → 88260
  (gunzip) → 66193 (base64) → **193 ноды** (142 vless / 3 trojan / 31 hysteria2 / 15 ss) + 2
  строки-заголовка; через 20 минут — 24778 → **165 нод** (набор у провайдера меняется); через SOCKS
  `127.0.0.1:4007` — тоже 200; с устройства `curl 7.67` — `http=200 size=26308`;
- `X-Device-OS: Android` (без токена, так шлёт приложение с пресетом «Happ») → **404/19**; без
  заголовков / только `User-Agent` → 404/19; дефолт `toMimicryProfile()` → 404/19.

**Уточнение владельца (2026-12-27T18:49Z, дословно):** «Импорт по реальному url и должен давать 0
нод. там так устроена ссылка. Доступ ней на mkso4ka core всегда даст 400 если не переданы нужные
заголовки.» → `SP-2` **не дефект**, а ожидаемое поведение ссылки: без нужных заголовков нод не
будет. В `docs/BUGS.md` `## SP-2` переклассифицирован; остаются наблюдения низкого приоритета:
`HAPP_DEFAULT.os` без персонального токена (`SmartRadarCapture.kt:24-30`, токен снимает Smart Radar
из v2rayTun) и `SmartSubFetcher.fetchDirect` не проверяет `resp.isSuccessful`
(`SmartSubFetcher.kt:317-333`) → «Распарсено 0 узлов» вместо внятной ошибки. Вердикты по SP-1/F4
это не меняет.

### Наблюдение (не дефект SP-1)

После `GistSync` при уже открытом приложении новые пулы не видны до перезапуска `MainActivity`
(`selectedGuid`/список групп кэшируются в `MainViewModel`). Лечится `am force-stop` + повторный
запуск; в приёмке так и сделано.

### Дефекты

Дефектов нет. Устройство и уборка: `adb forward --remove-all`, `adb reverse --remove-all`,
локальный HTTP-сервер 8099 остановлен, `tmp-agents/subserve` удалён; debug-приложение оставлено
установленным.

- **Блокеры:** нет.
