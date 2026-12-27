# 23. Этап 2: исправление дефекта SP-1 (SmartPool — пустые пулы на подписке из 234 нод)

Репозиторий `E:\v2rayNG`, ветка `clean-core`, HEAD `8e794880` (рабочее дерево на входе чистое).
План — `docs/reports/22-sp1-recon.md` (разделы 6 «План»: I1…I4, F1…F6, T1…T7; критерии C2).
Код правился только `edit` / `apply_patch` / `write`; gradle запускался из `V2rayNG\`
(`ANDROID_HOME=E:\Android\Sdk`); телефон не трогался (ни одного `adb`); коммит не делался;
`docs/reports/01…22-*.md`, `docs/sub-nodes.*`, `docs/sub.md` не менялись.

---

## 1. Резюме

Сделаны все шаги этапа: наблюдаемость **I1–I4**, суть исправления **F1–F3**, устойчивость
**F5, F6**, тесты **T1, T2, T3, T5, T6, T7**. **F4** (поведение фильтра/R4: матчинг по `remarks`
и возврат всех кандидатов при битом regex) и связанный с ним **T4** сознательно **не делались** —
это решение заказчика, под него отдельная задача. Логика матчинга `AutoGroupMatcher` не
изменялась; `AutoGroupMatcherTest` остался 8 тестов.

Итог прогонов: полный `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` —
**69 наборов, tests=366, failures=0, errors=0, skipped=1** (354 + 12 новых), `BUILD SUCCESSFUL`;
`:app:assembleFdroidDebug` — `BUILD SUCCESSFUL`; `:app:lintFdroidDebug` — **0 errors, 296 warnings**
(базовый уровень P10 сохранён).

---

## 2. Изменения кода (файлы, функции, сигнатуры)

### I1 — лог кандидатов (видим при дефолтном `loglevel`)

`V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt`,
`fun getValidPoolCandidates(targetFilterRegex: String? = null, targetSubId: String? = null)`:
результат матчера положен в `val candidates`, после него — одна строка

```kotlin
LogUtil.i(SmartPoolConstants.TAG, "SmartPool: scope='${effectiveSubId.orEmpty()}' regex='${effectiveRegex.orEmpty()}' raw=${raw.size} cand=${candidates.size}")
```

Тег `SmartPool` (`SmartPoolConstants.TAG`) проходит `LogUtil.isEnabled` при `loglevel=warning`
(`LogUtil.kt:52-55` не менялся).

### I2 — `WARN` при пустом пуле

`SmartPoolManager.startSession`: сразу после `val limitedCandidates = candidates.take(portLimit)`,
**до** создания балансировщика и диспетчера —

```kotlin
if (limitedCandidates.isEmpty()) {
    LogUtil.w(
        SmartPoolConstants.TAG,
        "SmartPool: EMPTY pool for '${profile.remarks}' (candidates=${candidates.size}, targetSubId='${profile.smartPoolTargetSubId.orEmpty()}', subscriptionId='${profile.subscriptionId}', filterRegex='${profile.smartPoolFilterRegex.orEmpty()}', portLimit=$portLimit)"
    )
}
```

Поведение не менялось (исключение не бросается, сессия поднимается как раньше).

### I3 — тег `SmartPoolConstants.TAG` вместо `AppConfig.TAG`

`LogUtil.isEnabled` не трогался; заменён тег у стартовых `INFO` (и нескольких однотипных строк той
же подсистемы):

| Файл | Строки логов |
|---|---|
| `core/CoreConfigCustomBuilder.kt` | `buildV2rayCustomConfig`: «building multi-inbound config for … found N nodes (limit: …)» |
| `smartpool/SmartPoolManager.kt` | «proxies updated, leader is …», «starting session … pool size … portLimit», «active leader → …», «dispatcher listening on 127.0.0.1:10808», «manager stopped» |
| `smartpool/SmartPoolProber.kt` | «prober started …», «direct network baseline = …», «Active Ring calibrated …» |

В `SmartPoolProber.kt` удалён ставший неиспользуемым `import com.v2ray.ang.AppConfig`; в
`SmartPoolManager.kt` — `import com.v2ray.ang.AppConfig` (осталось `import …AppConfig.DEFAULT_SUBSCRIPTION_ID`).

### I4 — `WARN` при 0 inbound + тайминг генерации

`smartpool/SmartPoolConfigBuilder.kt`, `fun buildMultiInboundConfig(context: Context?, rawNodes:
List<ProfileItem>, maxPorts: Int = SmartPoolConstants.DEFAULT_PORT_LIMIT): V2rayConfig`:
- `deduped = SmartPoolNodeFilter.filterAndDeduplicate(rawNodes)` выделен в переменную; при
  `validNodes.isEmpty()` — `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: 0 inbound (raw=…, dedup=…, quarantined=…, maxPorts=…)")`;
- замер `val startedAtNs = System.nanoTime()` в начале; перед `return v2rayConfig` при
  `validNodes.size > 128` — `LogUtil.i` с `nodes/inbounds/outbounds/rules` и временем в мс;
- добавлен `import com.v2ray.ang.util.LogUtil`.

### F1 — `__smart_pool_group__` и пустой id никогда не считаются подпиской-целью

`SmartPoolManager`:

```kotlin
fun normalizeTargetSubId(raw: String?): String? =
    raw?.takeIf { it.isNotBlank() && it != SmartPoolConstants.SMART_POOL_GROUP_ID }
```

Применено в трёх местах плана:
- `getValidPoolCandidates`: `val effectiveSubId = normalizeTargetSubId(targetSubId ?: activeProfile?.smartPoolTargetSubId)`;
- `onCoreStarting`: `val targetSub = normalizeTargetSubId(profile.smartPoolTargetSubId) ?: normalizeTargetSubId(profile.subscriptionId)`,
  далее `getValidPoolCandidates(profile.smartPoolFilterRegex, targetSub.orEmpty())` и
  `SmartPoolSubAutoUpdater(targetSub.orEmpty(), subUpdateStr)`;
- `CoreConfigCustomBuilder.buildV2rayCustomConfig`: те же две нормализации (`targetSub` из
  `smartPoolTargetSubId`/`subscriptionId`) и `getValidPoolCandidates(config.smartPoolFilterRegex, targetSub.orEmpty())`.

Следствие: при `smartPoolTargetSubId = "__smart_pool_group__"` (старые профили) и при `""`/`null`
`effectiveSubId == null` ⇒ `getAllServerGuids()` ⇒ кандидаты = все валидные ноды всех подписок
(для подписки SP-1 ожидаемо ≈205–216 после дедупа); реальный `subId` авто-групп работает как
раньше.

### F2 — `ui/server/SmartPoolUiState.kt`

- `fromProfileItem` (`:70`): `targetSubId = SmartPoolManager.normalizeTargetSubId(profile.smartPoolTargetSubId) ?: ""`
  (в `profile.subscriptionId` больше не уходим ⇒ `__smart_pool_group__` в состоянии формы не попадает);
- `toProfileItem` (`:46`): `smartPoolTargetSubId = targetSubId.takeUnless { it == SmartPoolConstants.SMART_POOL_GROUP_ID }.orEmpty()`
  (пустое значение = «Все группы», пишется `""`, а не id группы);
- добавлен `import com.v2ray.ang.smartpool.SmartPoolManager`.

### F3 — `smartpool/gist/GistAutoRuleProvider.kt`, `buildPoolProfile(rule, base, targetSubId)`

```kotlin
profile.smartPoolTargetSubId = targetSubId.ifBlank { base?.smartPoolTargetSubId.orEmpty() }
```

вместо `if (targetSubId.isNotBlank()) profile.smartPoolTargetSubId = targetSubId`. Теперь поле
пишется **всегда**: пустой вход даёт `""` (а не `null`) и не затирает ранее сохранённый
`smartPoolTargetSubId` существующего профиля (`base != null`). Глобальный QS-пул
(`QuickTileResolver.planGlobalPool`) получает `""` ⇒ «Все группы».

### F5 — никаких inbound без своего outbound

`SmartPoolConfigBuilder.buildMultiInboundConfig`: `val outbound = CoreOutboundBuilder.convert(node)`
перенесён **до** построения `InboundBean`; при `outbound == null` —

```kotlin
LogUtil.w(SmartPoolConstants.TAG, "SmartPool: node '${node.remarks}' skipped for port $port: outbound conversion returned null (type=${node.configType.name})")
return@forEachIndexed
```

— ни inbound, ни outbound, ни routing-правило для такой ноды не добавляются; прежняя ветка
`if (outbound != null) { … }` заменена безусловным добавлением (outbound уже не null).

### F6 — пробы не поднимаются до старта ядра

`SmartPoolManager.startSession` получил параметр
`autoStart: Boolean = true` (5-й, после `enableDispatcher`); финальные
`statusServer?.start(); recruiter?.start(); prober?.start()` обёрнуты в `if (autoStart) { … }`.
`SmartPoolDispatcher` по-прежнему стартует внутри `startSession` (от ядра не зависит).
`onCoreStarting` вызывает `startSession(candidates, profile, enableDispatcher = true, autoStart = false)`;
запуск проб/рекрутера/статус-сервера остаётся в `onCoreStarted()` (после `isRunning()` в
`CoreServiceManager.launchCore`). Для тестов и внешних вызовов дефолт `autoStart = true` сохранён.

### F4 — сознательно НЕ делалось

`smartpool/AutoGroupMatcher.kt` (`profileHaystack`, `matchProfile`, `getFilteredRoutingProxies`) не
менялся: матчинг по `"[TYPE] remarks"`, литеральный fallback при битом regex и `AutoGroupMatcherTest`
(8 тестов) остались как в `clean-core`. Это решение заказчика по R4, под него — отдельная задача.
Симптом «якорный/битый фильтр пула обнуляет пул» после F1/F2 остаётся возможным и должен быть
разведён логом I1 (`raw > 0, cand = 0`) на этапе 3.

---

## 3. Тесты (T1…T7)

| Шаг | Файл | Что добавлено | Тестов |
|---|---|---|---|
| T1 | **новый** `app/src/test/java/com/v2ray/ang/smartpool/SmartPoolCandidateScopeTest.kt` | `testPoolGroupIdIsNotASubscriptionScope` (5 проверок `normalizeTargetSubId`), `testCandidatesFromPoolGroupMembersAreExcluded` (5 валидных нод + профиль `SMART_POOL` ⇒ 5 кандидатов, пула среди них нет) | 2 |
| T2 | **новый** `…/smartpool/SmartPoolUiStateTest.kt` | `poolProfileWithGroupSubscriptionShowsAllGroups`, `poolProfileWithSavedTargetKeepsThatTarget`, `toProfileItemNeverWritesPoolGroupId`, `toProfileItemKeepsRealSubscription` | 4 |
| T3 | `…/smartpool/gist/GistAutoRuleProviderTest.kt` (дополнен) | `globalPoolProfileHasBlankTargetSubId`, `globalPoolProfileKeepsExistingTarget` | +2 |
| T4 | — | **не делался** (F4 не делался) | 0 |
| T5 | **новый** `…/smartpool/SmartPoolManagerEmptyPoolTest.kt` | `testStartSessionWithEmptyCandidatesDoesNotThrow` (`startSession(emptyList(), profile, enableDispatcher = false, autoStart = false)` ⇒ `listAll()`/`getHotNodes()`/`getColdCandidates()` пусты, исключения нет; `finally { SmartPoolManager.stop() }`) | 1 |
| T6 | `…/smartpool/SmartPoolResourceBenchmarkTest.kt` (дополнен) | `benchmarkMultiInboundAt234Nodes` (234 синтетические ноды: `inbounds.size == 234`, порты 30001…30234, `outbounds.size >= 236` (факт 236), 234 правила с `inboundTag`, порог 2000 мс), `benchmarkEmptyPoolProducesZeroInbounds` (`inbounds.isEmpty()`, `outbounds.size == 2`) | +2 |
| T7 | `…/service/QuickTileResolverTest.kt` (дополнен) | `planGlobalPoolWritesBlankTargetSubId` (`smartPoolTargetSubId == ""`, `subscriptionId == SMART_POOL_GROUP_ID`); плюс под F3 два существующих ожидания `assertNull(profile.smartPoolTargetSubId)` заменены на `assertEquals("", …)` (`planGlobalPoolCreatesANewPoolFromTheSettingsSnapshot`, `planGlobalPoolRewritesTheStoredPoolKeepingItsGuidAndOtherSettings`) | +1 |

Арифметика: новые тесты `2 + 4 + 2 + 1 + 2 + 1 = 12`; новые наборы `3`
(`SmartPoolCandidateScopeTest`, `SmartPoolUiStateTest`, `SmartPoolManagerEmptyPoolTest`);
`354 + 12 = 366` тестов, `66 + 3 = 69` наборов.

Точечный прогон (до полного, перезаписал каталог результатов только 7 выбранными наборами —
`--tests`): `QuickTileResolverTest` 15/0/0, `AutoGroupMatcherTest` 8/0/0, `GistAutoRuleProviderTest`
19/0/0, `SmartPoolCandidateScopeTest` 2/0/0, `SmartPoolManagerEmptyPoolTest` 1/0/0,
`SmartPoolResourceBenchmarkTest` 4/0/0, `SmartPoolUiStateTest` 4/0/0 → `BUILD SUCCESSFUL in 1m 45s`.

Метрики бенчмарка из XML (`system-out` `SmartPoolResourceBenchmarkTest`): «Benchmark Scale 128/256/
512/1024 Nodes» — 214.69 / 166.10 / 98.64 / 93.59 мс, старый порог 1000 мс пройден;
`MultiInbound Config Gen Time (234 nodes): 39.2274 ms`.

---

## 4. Сборка, полный прогон тестов, линтер

### 4.1. Полный прогон тестов (последним, чтобы XML содержал полные числа)

Команда: `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
(из `E:\v2rayNG\V2rayNG`, `ANDROID_HOME=E:\Android\Sdk`).

```
BUILD SUCCESSFUL in 2m 18s
28 actionable tasks: 28 executed
```

Числа из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (сумма по всем файлам,
число файлов = число наборов):

```
files(suites)=69 tests=366 failures=0 errors=0 skipped=1
```

Проверенные наборы (из XML): `service.QuickTileResolverTest` 15/0/0, `smartpool.AutoGroupMatcherTest`
8/0/0, `smartpool.gist.GistAutoRuleProviderTest` 19/0/0, `smartpool.SmartPoolCandidateScopeTest`
2/0/0, `smartpool.SmartPoolManagerEmptyPoolTest` 1/0/0, `smartpool.SmartPoolResourceBenchmarkTest`
4/0/0, `smartpool.SmartPoolUiStateTest` 4/0/0. `skipped=1` — прежний `SmartSubOnlineIntegrationTest`
(не включался; `RUN_LIVE_TESTS` не задавался, живые сетевые тесты не запускались).

Базовые числа HANDOFF: 66 наборов / 354 теста / 0 failed / 1 skipped → **69 / 366 / 0 / 1**,
арифметика: `354 + 12 = 366`, `66 + 3 = 69`.

### 4.2. Сборка APK

Команда: `.\gradlew.bat :app:assembleFdroidDebug --console=plain`:

```
BUILD SUCCESSFUL in 26s
41 actionable tasks: 4 executed, 37 up-to-date
```

### 4.3. Линтер

Команда: `.\gradlew.bat :app:lintFdroidDebug --console=plain` (`abortOnError=false`, отчёт, а не падение):

```
BUILD SUCCESSFUL in 4m 9s
32 actionable tasks: 8 executed, 24 up-to-date
Wrote HTML report to file:///E:/v2rayNG/V2rayNG/app/build/reports/lint-results-fdroidDebug.html
Wrote SARIF report to file:///E:/v2rayNG/V2rayNG/app/build/reports/lint-results-fdroidDebug.sarif
```

Отчёт `app/build/reports/lint-results-fdroidDebug.txt` (хвост) и XML (`lint-results-fdroidDebug.xml`,
сгенерирован в этом же прогоне): **`0 errors, 296 warnings`**; XML: `issues=296 errors=0 warnings=296`;
топ: `UnusedResources x155`, `Untranslatable x91`, `GradleDependency x11`, `PluralsCandidate x7`,
`NewerVersionAvailable x6` — ровно базовый фон P10 (`0 errors / 296 warnings`), новых ошибок нет.

---

## 5. Отклонения от плана (и почему)

1. **`effectiveSubId` в `getValidPoolCandidates`** записан как
   `normalizeTargetSubId(targetSubId ?: activeProfile?.smartPoolTargetSubId)`, а не
   `normalizeTargetSubId(targetSubId) ?: normalizeTargetSubId(activeProfile?.…из плана. Причина:
   сохранить исходную семантику «явный не-`null` `targetSubId` перекрывает `activeProfile`»: при
   `targetSubId = ""` (явное «Все группы») формула из плана могла бы провалиться в fallback на
   цель ещё активного старого профиля. По той же причине `onCoreStarting` и
   `CoreConfigCustomBuilder` передают в `getValidPoolCandidates` `targetSub.orEmpty()`, а не `null`.
   Поведение для `null` не изменилось (`activeProfile` учитывается), для id группы — оба варианта
   дают «все группы».
2. **T5**: `startSession(emptyList(), profile, enableDispatcher = false, autoStart = false)` —
   добавлен `autoStart = false` (в плане только `enableDispatcher = false`), чтобы тест не поднимал
   сетевой baseline-зонд и статус-сервер на 29998; проверяемые утверждения те же.
3. **T2**: 4 теста вместо 3 — добавлен `poolProfileWithSavedTargetKeepsThatTarget`, чтобы F2 не
   теряла реальный `smartPoolTargetSubId` при чтении профиля (регресс-страховка).
4. **T4** не добавлен (F4 не делался); `AutoGroupMatcherTest` не менялся (8 тестов).
5. **I3**: кроме строк плана (`SmartPoolManager:192,196,208,257`, `SmartPoolProber:137,180`,
   `CoreConfigCustomBuilder:20`) тег заменён ещё в трёх однотипных `INFO` той же подсистемы:
   `SmartPoolManager` «proxies updated…» и `SmartPoolProber` «prober started…», «direct network
   baseline…» — чтобы все стартовые логи пула шли одним тегом.
6. **F3** потребовал поправить два существующих ожидания в `QuickTileResolverTest`
   (`assertNull(smartPoolTargetSubId)` → `assertEquals("", …)`): план это предвидел в разделе
   «Риск» F3. Ни один тест не удалён и не ослаблен по смыслу (ожидание стало точнее).
7. Новые файлы тестов лежат в пакете `com.v2ray.ang.smartpool` (включая `SmartPoolUiStateTest`,
   который импортирует класс из `com.v2ray.ang.ui.server`) — как в плане (пути `smartpool/…`).

---

## 6. Проверка чистоты

`git status --short` в `E:\v2rayNG` (кроме отчёта; `?? docs/reports/23-sp1-fix.md` — тоже
ожидаемый untracked, в выводе выше он появляется после записи этого файла):

```
 M V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigCustomBuilder.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolProber.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProvider.kt
 M V2rayNG/app/src/main/java/com/v2ray/ang/ui/server/SmartPoolUiState.kt
 M V2rayNG/app/src/test/java/com/v2ray/ang/service/QuickTileResolverTest.kt
 M V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolResourceBenchmarkTest.kt
 M V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProviderTest.kt
?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolCandidateScopeTest.kt
?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolManagerEmptyPoolTest.kt
?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolUiStateTest.kt
```

Греп-проверка по всем 12 изменённым/новым файлам (шаблон
`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`):

```
no forbidden patterns in 12 changed files
```

Диагностических меток `DIAG…` не добавлялось ни одной; `AndroidLibXrayLite/**`,
`hev-socks5-tunnel/**`, `res/layout/*`, манифест, gradle-файлы, `docs/reports/01…22-*.md`,
`docs/sub-nodes.*`, `docs/sub.md` не тронуты. Коммит не делался.

---

## 7. Что осталось непроверенным (этап 3, устройство)

1. **N1/N2/C3 на `ca8fcf7`**: после установки сборки — `SmartPool: scope='' regex='…' raw=N cand=M`
   (ожидаемо `cand` 205…216 для подписки SP-1), `WARN EMPTY pool` отсутствует, `pool.total ≥ 200`
   через ~60 с, `leader != null`; `0x05 0x05` уходит в прошлое.
2. **F6 на живом устройстве**: первый `fastArrivalRace` теперь идёт после `onCoreStarted()`
   (`isRunning() == true`), но фактическое время появления лидера и `SmartPool: active leader →`
   в логе — замер N4; на JVM не проверяется.
3. **Старт ядра на 234 inbound'ах** (FD-лимит, время `LoadJSONConfig`, `GoLog`) — N3.
4. **F4/R4 остаётся открытым**: якорный (`^🇩🇪`) или битый (`DE[`) фильтр в профиле пула всё ещё
   может дать 0 кандидатов; после I1 это будет видно (`raw > 0, cand = 0`) и должно быть разведено
   до принятия решения заказчиком.
5. **Реальные значения полей** `smartPoolTargetSubId`/`smartPoolFilterRegex` у профиля на
   устройстве и фактическое число нод в MMKV после импорта (дедуп) — по логу I1.
6. **Живые пробы / hysteria2-ноды / сеть** (`P5`) — вне JVM; живые тесты (`RUN_LIVE_TESTS`) не
   запускались.
7. **`docs/BUGS.md`** (запись о закрытии SP-1) и **HANDOFF** — не обновлялись: это работа
   оркестратора/приёмки, отчёт 23 лежит отдельно.
8. **Хвост фонового процесса**: задача `bg_1086` (первый точечный прогон Gradle) после
   `BUILD SUCCESSFUL` осталась «running» — демон Gradle держит stdout (известное поведение из
   HANDOFF §7); на сборку не влияет, следующие три запуска прошли на том же демоне. Остановлена
   командой `background_stop` (не завершилась за 2 с, помечена как interrupted).

