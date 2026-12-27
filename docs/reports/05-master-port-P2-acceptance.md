# 05. Приёмка P2 (перенос master → clean-core)

Этап 3 (независимая приёмка), кусок **P2**. Код **не правился**: только чтение файлов и читающие
команды (`git status/diff/show/grep`, `Select-String`, `Get-ChildItem`) плюс один прогон Gradle.
Основание: `docs/reports/01-master-port-recon.md` (§4 п.4, §6 **P2**, §7),
`docs/reports/04-master-port-P2.md`, `docs/reports/02-master-port-P1.md`,
`03-master-port-P1-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§5–§6), `docs/HANDOFF.md`.
Ветка `clean-core`, рабочее дерево `E:\v2rayNG`, окружение `$env:ANDROID_HOME='E:\Android\Sdk'`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** по пунктам чек-листа приёмки.
Блокирующих дефектов нет. Замечания R1–R3 редакционные/документационные, R4 — открытый риск
поведения, требующий решения заказчика (не дефект реализации: поведение совпадает с `master` и
объявлено в §2.2–2.3 отчёта 04). Вне рамок чек-листа осталось НЕ ПРОВЕРЕНО: полный прогон,
`assembleFdroidDebug`, `lintFdroidDebug`, поведение на устройстве и на живых подписках (см. §3).

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы по отчёту 04 | **ПОДТВЕРЖДЕНО** | `git status --short` (21 строка, из них P2 — 4): `M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt`, `M V2rayNG/app/src/main/java/com/v2ray/ang/ui/server/ServerSmartPoolActivity.kt`, `?? V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/AutoGroupMatcher.kt`, `?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/AutoGroupMatcherTest.kt`. `git diff --stat`: `SmartPoolManager.kt \| 4 +--` (**+2/−2**), `ServerSmartPoolActivity.kt \| 7 ++--` (**+4/−3**) — ровно как заявлено в §1.2 и §1.3 отчёта 04; остальные 10 изменённых/7 неотслеживаемых путей — от P1 и инфраструктуры (`.gitignore`, `Makefile`, `AGENTS.md`, `docs/`) |
| 2 | Существующие `SmartRegexMatcher`/`SmartPoolNodeFilter` не тронуты | **ПОДТВЕРЖДЕНО** | `git diff --stat -- '*SmartRegexMatcher*' '*SmartPoolNodeFilter*' '*SmartRegexMatcherTest*' '*SmartPoolNodeFilterTest*'` → **пустой вывод**; `git diff --name-only -- '*SmartRegexMatcher*' '*SmartPoolNodeFilter*' \| Measure-Object` → **0**. Ни `SmartRegexMatcher.kt` (96 строк, `expandFlagMacros` 51–59, `compileSafe` 66–71, `filter` 80–84), ни `SmartPoolNodeFilter.kt` (87 строк, `isValidProxyNode` 23–41, `filterAndDeduplicate` 50–70), ни их тесты не появляются и в `git status --short`. Поведение переиспользовано через вызов, а не копированием |
| 3 | Запреты заказчика и чистота JVM-логики | **ПОДТВЕРЖДЕНО** | (а) `git diff -- SmartPoolManager.kt ServerSmartPoolActivity.kt \| Select-String -Pattern 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|Binding'` → **0 строк**; тот же `Select-String` по `AutoGroupMatcher.kt` и `AutoGroupMatcherTest.kt` → **0 строк**. (б) `Test-Path V2rayNG\app\src\main\res\layout` → `False`. (в) Импорты `AutoGroupMatcher.kt` (строки 3–4): только `com.v2ray.ang.dto.entities.ProfileItem` и `com.v2ray.ang.enums.EConfigType` — **0** `android.*`, **0** `MmkvManager`/`Context`. Тест импортирует `ProfileItem`, `EConfigType`, `org.junit.jupiter.api.*` (JUnit 5). (г) `Select-String -CaseSensitive:$false 'policy'` в новом файле даёт 1 строку — `AutoGroupMatcher.kt:11` (KDoc «policy-group», через дефис); см. R3 |
| 4 | Смысл переноса сверен с `master` | **ПОДТВЕРЖДЕНО** (замечание R1) | Эталон: `git show master:V2rayNG/app/src/main/java/com/v2ray/ang/handler/AutoOutboundBuilder.kt`. `{flag}` → тот же литерал `[\uD83C\uDDE6-\uD83C\uDDFF]{2}` (`master:14` ↔ `AutoGroupMatcher.kt:19`). `{flag:XX}` — `master:16–21` даёт только эмодзи, clean-core делегирует `SmartRegexMatcher.expandFlagMacros` (`SmartRegexMatcher.kt:51–59`): эмодзи + синонимы страны + `[XX]` = надмножество, согласуется с `GistRuleParserTest.kt:56` (`"Russia Premium 1"`), т.е. регресса нет. `matchProfile` совпадает буквально: `master:37` `"[${profile.configType.name}] ${profile.remarks}"` ↔ `AutoGroupMatcher.kt:37`, `regex?.containsMatchIn(haystack) ?: haystack.contains(processedRegex, ignoreCase = true)` ↔ `AutoGroupMatcher.kt:56`. `isValidForAutoGroup` (deviation 2.5: `CUSTOM` исключён, в `master:29–30` допускался) согласован с прежним `getValidPoolCandidates` (`it.configType != CUSTOM`) и с планом 01 §6 P2 («аналог `getValidPoolCandidates`»). Deviation 2.1 (чистая функция вместо чтения MMKV), 2.2 (`[TYPE] remarks`), 2.3 (литеральный fallback), 2.4 (без `IGNORE_CASE`), 2.6 (`ensurePolicyGroups` не переносился — `POLICYGROUP` запрещён) — все согласуются с планом и запретами. **Двойной логики нет**: `AutoGroupMatcher` только композиция `SmartRegexMatcher` + `SmartPoolNodeFilter`, прежняя inline-цепочка в `SmartPoolManager` удалена (`diff` −2 строки), а не оставлена рядом. Единственное **недокументированное** расхождение — фильтр pure-IP из `master:53–56` (`!Utils.isPureIpAddress(server) \|\| Utils.isValidUrl(server)`) не перенесён; см. R1 |
| 5 | Делегирование без потери поведения | **ПОДТВЕРЖДЕНО** (риск R4) | `SmartPoolManager.kt:110–114`: `effectiveSubId` (108) и `effectiveRegex` (109–111) не тронуты, заменены только строки 113–114: `AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)`. `targetSubId` намеренно не передаётся (guid-список уже `MmkvManager.decodeServerList(effectiveSubId)`, строка 111) — обосновано в §1.2 отчёта 04, легаси-профили с пустым `subscriptionId` не отбрасываются. Порядок пайплайна сохранён: тип → валидность (`isValidForAutoGroup` = те же 2 исключения + `isValidProxyNode`) → фильтр → дедуп (`SmartPoolNodeFilter.filterAndDeduplicate(matched, null)`, `AutoGroupMatcher.kt:88`). Вызовы (`git grep -n getValidPoolCandidates -- V2rayNG/app/src`): `core/CoreConfigCustomBuilder.kt:19` (`config.smartPoolFilterRegex, targetSub`), `smartpool/SmartEphemeralPoolRunner.kt:34` (без аргументов), `SmartPoolManager.kt:119,155` (без аргументов), `:164` (`profile.smartPoolFilterRegex, targetSub`) — все проходят через один и тот же метод, сигнатуры не изменились, компиляция `:app:compileFdroidDebugKotlin` и `SmartEphemeralPoolRunnerTest` (1/0/0/0) зелёные. Два изменения поведения объявлены: haystack `[TYPE] remarks` (§2.2) и литеральный fallback для битого regex (§2.3) — оба дают одинаковый результат в превью и балансировщике |
| 6 | UI-превью и валидация через `AutoGroupMatcher` | **ПОДТВЕРЖДЕНО** | `ServerSmartPoolActivity.kt:51`: `derivedStateOf { AutoGroupMatcher.getFilteredRoutingProxies(allNodes, uiState.filterRegex) }`; `:82`: `uiState.isRegexError = it.isNotBlank() && AutoGroupMatcher.compileFilter(it) == null` — **`isRegexError` по-прежнему выставляется** (и передаётся `isError = uiState.isRegexError`). `Select-String -Pattern 'SmartPoolNodeFilter\|SmartRegexMatcher'` по файлу → **0 строк**, импорты обновлены (строка 18 `AutoGroupMatcher`, импорты 21–22 удалены). `allNodes` (строки 47–49) по-прежнему отбирает по `targetSubId` и исключает `SMART_POOL`/`CUSTOM`, т.е. дублирующего фильтра не осталось |
| 7 | Тесты: наборы и числа из JUnit XML | **ПОДТВЕРЖДЕНО** | Каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest`: **34 файла = 34 набора**, сумма `tests=104 failures=0 errors=0 skipped=1` — совпадает с §4.3 отчёта 04. По наборам: `smartpool.AutoGroupMatcherTest` **8/0/0/0** (8 `<testcase>`, все 8 имён из §1.4, ни одного `<failure>`/`<error>`), `smartpool.SmartPoolNodeFilterTest` **2/0/0/0**, `smartpool.SmartRegexMatcherTest` **6/0/0/0**, `smartpool.SmartPoolResourceBenchmarkTest` **2/0/0/0**, `smartpool.SmartSubOnlineIntegrationTest` **1/0/0/1** (единственный skipped), `gist.GistRuleParserTest` 2/0/0/0, `SmartPoolMultiSubTest` 3/0/0/0, `SmartUniversalNodeParsingTest` 3/0/0/0, `SmartPoolDeduplicationTest` 2/0/0/0, `SmartPoolBalancerTest` 5/0/0/0, `SmartEphemeralPoolRunnerTest` 1/0/0/0. Арифметика сходится: 104 − (8+2+6+2+1) = 85 на 29 остальных наборов. Свежесть до прогона: XML mtime `12/26/2026 01:54:21`, новее исходников `AutoGroupMatcher.kt` 01:52:45, `AutoGroupMatcherTest.kt` 01:47:30, `ServerSmartPoolActivity.kt` 01:46:11, `SmartPoolManager.kt` 01:45:05 |
| 8 | Перепроверочный прогон Gradle | **ПОДТВЕРЖДЕНО** | См. §1.1 |
| 9 | Чистота | **ПОДТВЕРЖДЕНО** | `Get-ChildItem docs\reports`: `01-master-port-recon.md` (39365 б, 25.12 22:25:13), `02-master-port-P1.md` (24119 б, 26.12 01:08:22), `03-master-port-P1-acceptance.md` (18869 б, 01:27:08), `04-master-port-P2.md` (26575 б, 01:57:27) — ровно 01–04, `01` не переписывался (mtime старше всех). `Select-String -Pattern 'DIAG'` по обоим новым файлам → **0 строк**. `tmp-agents` до этапа 3 отсутствовал: его создала эта приёмка под `worklog-05.md`, удалён в конце этапа (см. §4) |
| 10 | «Известный красный» бенчмарк | **ПОДТВЕРЖДЕНО** (с оговоркой) | Утверждение отчёта 04 о зелёном бенчмарке верно по существу: `SmartPoolResourceBenchmarkTest` `tests="2" failures="0" errors="0"`, `benchmarkScalingAcrossLimits()` прошёл (до прогона `time="0.721"`, после перепрогона `time="0.805"` при пороге `assertTrue(configGenMs < 1000.0)` — `SmartPoolResourceBenchmarkTest.kt:52`, и `initMs < 500.0` — `:53`). **Приёмка никаких выводов из зелёного/красного состояния этого теста не делает**: это порог по времени (шумная метрика, в базовой линии `HANDOFF.md` §3 он был красным на 1160.37 мс), P2 не касается `SmartPoolConfigBuilder.buildMultiInboundConfig` и пути генерации конфига, поэтому ни зелёный, ни красный результат не является доказательством ни отсутствия, ни наличия регресса переноса. Расхождение чисел в цитате — см. R2 |

### 1.1. Пункт 8 — фактический перепроверочный прогон

Команда (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`, фоновая задача `bg_57`):

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

Итог: `exit 0`, хвост вывода:

```
SubscriptionUpdateCoordinatorTest > testZeroIntervalAllowsImmediateUpdate() PASSED
CrashReportPayloadTest > testTitleAndLabelsFormatting() PASSED
...
GistSyncMatrixFetcherTest > testGistSyncResultEvaluation() PASSED
BUILD SUCCESSFUL in 47s
28 actionable tasks: 28 executed
```

После перепрогона XML перезаписаны (mtime `12/26/2026 02:05:17`) с **теми же** числами:
34 файла, `tests=104 failures=0 errors=0 skipped=1`; `AutoGroupMatcherTest` 8/0/0/0 (`time=0.246`),
`SmartPoolNodeFilterTest` 2/0/0/0, `SmartRegexMatcherTest` 6/0/0/0, `SmartPoolResourceBenchmarkTest`
2/0/0/0 (`testPortRecyclingUnderLimit` 0.07, `benchmarkScalingAcrossLimits` 0.805),
`SmartSubOnlineIntegrationTest` 1/0/0/1 (`SKIPPED`). В консоли `SmartRegexMatcherTest` /
`SmartUniversalNodeParsingTest` / `GistRuleParserTest` — `PASSED`. Рабочее дерево после прогона не
изменилось (`git status --short` — тот же список из 21 строки, `build/` в него не попадает).
Чужих сборок и Gradle-lock на момент запуска не было (только два простаивающих Java-демона,
`Get-ChildItem app\build -Filter *.lock` → пусто).

## 2. Дефекты и замечания (приоритет)

| ID | Приоритет | Что | Что сделать |
|---|---|---|---|
| R4 | средний (риск поведения, решение заказчика) | С P2 **битый** фильтр больше не «пропускает всё»: `AutoGroupMatcher.getFilteredRoutingProxies` (`AutoGroupMatcher.kt:80–87`) при `compileSafe == null` ищет литеральную подстроку. До P2 `SmartRegexMatcher.filter` (`SmartRegexMatcher.kt:80–84`) возвращал все валидные узлы. Практический эффект: опечатка вида `DE[` даст 0 кандидатов (пул мёртв), `[VLESS` — узлы с литералом `[VLESS` в `"[TYPE] remarks"`. Поведение совпадает с `master` и объявлено в §2.3 отчёта 04, тест `testBrokenRegexFallsBackToLiteralSubstring` его фиксирует. Смежное следствие §2.2: якорные шаблоны (`^🇩🇪`, `^Russia`) перестали матчить, т.к. haystack теперь начинается с `[TYPE] ` | Заказчику выбрать: оставить master-паритет (как сейчас) или при `regex == null` возвращать `candidates` (одна строка в `AutoGroupMatcher.getFilteredRoutingProxies`, как и написано в §2.3 отчёта 04). До решения — не блокирует P2, но затрагивает живые подписки и должно быть закрыто до P10 |
| R1 | низкий (документационное) | Недокументированное расхождение с `master`: фильтр `master:53–56` (`if (configType == CUSTOM) true else !Utils.isPureIpAddress(server) \|\| Utils.isValidUrl(server)`) не перенесён. В clean-core валидность узла задаёт `SmartPoolNodeFilter.isValidProxyNode` (`SmartPoolNodeFilter.kt:23–41`), который IP-адреса **не** отбрасывает (комментарий строки 19: «Do not block private IPv4 ranges», требование `addr.contains(".") \|\| addr.contains(":")`, строка 41). Т.е. узел с `server = "1.2.3.4"` без валидного URL в clean-core остаётся кандидатом, а в master — нет. В §2 отчёта 04 (deviation 1–6) этого расхождения нет | Дописать в §2 отчёта 04 (или в HANDOFF) строкой; если фильтр pure-IP нужен — отдельным шагом (P3/P10) с тестом. Код P2 не меняет: опора на `SmartPoolNodeFilter` — это и было решение плана 01 §6 P2 |
| R2 | низкий (редакционное) | §4.3 отчёта 04 цитирует тайминги бенчмарка `time="0.757"` и `time="0.072"`, а в XML прогона §4.2 (mtime 01:54:21) фактические значения — `benchmarkScalingAcrossLimits` `0.721` и `testPortRecyclingUnderLimit` `0.165` (`time="0.889"` у набора). Похоже, цитата взята из предыдущего прогона (`bg_54`), а не из того, чьи XML перечислены в таблице. Числа шумные, вывод отчёта («бенчмарк в этом прогоне зелёный») не меняется | Ничего не переписывать (WORKFLOW §7); при желании — errata. Приёмка R2 не влияет ни на один вердикт |
| R3 | информационный | §4.3 отчёта 04 сообщает, что «слово-литерал из KDoc `AutoGroupMatcher.kt` убрано намеренно, чтобы grep-проверка приёмки давала 0». Фактически в `AutoGroupMatcher.kt:11` осталось «the master's **policy-group** config type» (через дефис) — `grep 'policyGroup'` даёт 0, `grep -i 'policy'` даёт 1. Подгонка под grep-строку вместо смысла: сам запрет соблюдён (`EConfigType.POLICYGROUP` не введён, полей `policyGroup*` нет, `git grep` по `app/src` — только эта строка KDoc) | Ничего; на будущее — судить по смыслу (`EConfigType.POLICYGROUP`, `policyGroup*`), а не по одному литералу |
| R5 | информационный | `getValidPoolCandidates` не передаёт `targetSubId` в чистый пайплайн (`SmartPoolManager.kt:114`), поэтому ветка `it.subscriptionId == targetSubId` в рабочем пути не исполняется — она покрыта только тестом `testGetFilteredRoutingProxiesScopedByTargetSubId`. Обоснование (guid-список уже отскоуплен, легаси-профили с пустым `subscriptionId`) в §1.2 отчёта 04 убедительно; семантика по подпискам не изменилась | Ничего; при появлении второго вызывающего с плоским списком (P3/P9) — использовать `targetSubId` осознанно |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest`** (наборы вне `com.v2ray.ang.smartpool.*`: `util.*`, `dto.*`,
   `core.*` и др.) — гонялся только фильтр по пакету smartpool, как и в отчёте 04; 34 набора — это
   ровно результат фильтра. Правки P2 (`AutoGroupMatcher`, `SmartPoolManager`, `ServerSmartPoolActivity`)
   в другие наборы не входят, но регресс по `CoreConfigCustomBuilder` (вызов на строке 19, тестами не
   покрыт) закрывается только полным прогоном в P10.
2. **`assembleFdroidDebug` и `lintFdroidDebug`** — не запускались (шаг P10). Подтверждены только
   компиляция Kotlin и unit-тесты; линт на новый `object`/KDoc/неиспользуемые импорты не смотрели.
3. **Поведение на устройстве**: Compose-экран `ServerSmartPoolActivity` (превью `SmartPoolMatchedList`,
   подсветка `isRegexError`, плейсхолдер `^(?!.*{flag:RU}).+$` в `FormTextField`) проверено чтением кода
   и юнит-тестами на чистом матчере; руками не открывалось, скриншота/логката нет.
4. **Живые подписки и Gist-правила**: эффект смены haystack на `"[TYPE] remarks"` (§2.2) и
   литерального fallback при битом фильтре (§2.3/R4) на реальных данных не проверялся;
   `make test_live` не запускался.
5. **Потребители из следующих шагов**: `ensurePolicyGroups` из `master` не переносился (§2.6),
   P3/P9 (`GistAutoRuleProvider`, Compose-редактор правил) ещё не подключены, поэтому
   `AutoGroupMatcher` в рабочем дереве сейчас вызывают только `SmartPoolManager` и UI-превью.
6. **Рекомендации §1/§2 отчёта 04 (§5.6)**: `SMART_POOL_CANDIDATES`/подобные кэши не вводились —
   не проверялось их отсутствие отдельно, т.к. план P2 их не требует.
7. **Метрика бенчмарка как показатель производительности** — не проверялось и не оценивалось
   (см. пункт 10 чек-листа и R2): порог времени шумный, к переносу P2 отношения не имеет.

## 4. Рекомендация

**P2 можно считать закрытым.** Вердикт по чек-листу: **10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО /
0 НЕ ПРОВЕРЕНО**. Переделывать в коде нечего:

- файлы и объёмы правок совпадают с отчётом 04 (`SmartPoolManager.kt` +2/−2,
  `ServerSmartPoolActivity.kt` +4/−3, два новых файла); `SmartRegexMatcher*`/`SmartPoolNodeFilter*`
  — ноль изменений;
- запреты заказчика соблюдены (0 совпадений по `POLICYGROUP|policyGroup|res/layout|BaseActivity|
  V2RayVpnService|V2rayConfigManager|Binding`, 0 `android.*`/`MmkvManager` в новом коде, каталога
  `res/layout/` в дереве нет);
- перенос соответствует `master` по сигнатурам и поведению, отклонения §2.1–2.6 согласованы с планом
  и запретами, дубля логики нет (`AutoGroupMatcher` — композиция существующих `SmartRegexMatcher` и
  `SmartPoolNodeFilter`, старая inline-цепочка в `SmartPoolManager` удалена);
- независимый форсированный прогон подтверждён: `BUILD SUCCESSFUL in 47s`, `28 actionable tasks:
  28 executed`, 34 набора / `tests=104` / `failures=0` / `errors=0` / `skipped=1`;
  `AutoGroupMatcherTest` 8/0/0/0.

Открытые хвосты, не блокирующие P2:

- **R4 (средний, к заказчику)** — решение по битому фильтру (литеральный поиск = master-паритет, но
  возможен пустой пул) и по якорным шаблонам из-за префикса `[TYPE] `; желательно закрыть до P10,
  проверив на живых подписках.
- **R1** — дописать в отчёт 04/`HANDOFF.md` недокументированное расхождение (фильтр pure-IP из
  `master:53–56`).
- **R2, R3, R5** — редакционные/информационные, действий не требуют.

Гигиена этапа: `E:\v2rayNG\tmp-agents\worklog-05.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; диагностических меток `DIAG05-*` не создавалось; код в рамках приёмки не правился
(единственный записанный файл — этот отчёт).
