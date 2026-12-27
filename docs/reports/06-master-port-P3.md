# 06. Этап 2 (реализация), кусок P3 — авто-правила из Gist и кэш блок-листа

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.3, §6 пункт **P3**, §7), `docs/reports/04-master-port-P2.md`, `05-master-port-P2-acceptance.md`,
`AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6), `docs/HANDOFF.md`. Эталон поведения — `master`:
`handler/GistRuleProvider.kt`, `dto/AutoGroupRule.kt`, `dto/SubscriptionItem.kt`,
`handler/AutoOutboundBuilder.kt` (`ensurePolicyGroups`, прочитан через `git show`).

## 0. Что сделано — сводка

| Пункт P3 | Статус | Файл |
|---|---|---|
| 1. `smartpool/gist/GistAutoRuleProvider.kt` (без `parsePoolJson`/`parseBlacklistJson`, без `syncQuickTileGists`) | сделано | новый файл |
| 2. `dto/entities/AutoGroupRule.kt` по мотивам `master:dto/AutoGroupRule.kt` | сделано | новый файл |
| 3. `SubscriptionItem`: `autoGroupRules`, `autoGroupGistUrl`, `lastGistRulesJson`, `blocklistGistUrl`, `lastBlocklistJson` | сделано (+5 строк, все с дефолтами) | `dto/entities/SubscriptionItem.kt` |
| 4. Маппинг правил → профили `EConfigType.SMART_POOL` (как `GistSyncManager.syncRulesToSmartPool`) | сделано | `GistAutoRuleProvider.buildPoolProfile/planPoolProfiles` |
| 5. Публичный вход `ensureSmartPoolRulesFor(subId)` | сделано, имя из задания | там же |
| 6. Тесты `GistAutoRuleProviderTest` | 16 кейсов, JUnit 5 | `app/src/test/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProviderTest.kt` |

Запреты заказчика соблюдены: `EConfigType.POLICYGROUP`/`policyGroup` не вводились; `res/layout/*.xml`,
`*Binding`, `BaseActivity`, RecyclerView-адаптеры, `V2RayVpnService`, `V2rayConfigManager`,
`V2RayServiceManager`, легаси-`MmkvManager` не возвращались. Роль авто-группы в clean-core играет
`EConfigType.SMART_POOL` — правила материализуются в пул-профили, как это уже делает
`GistSyncManager.syncRulesToSmartPool` для глобальных Gist-правил. `MmkvManager.kt` не менялся.

## 1. Правки по файлам

### 1.1 `V2rayNG/app/src/main/java/com/v2ray/ang/dto/entities/AutoGroupRule.kt` — новый

```kotlin
data class AutoGroupRule(
    var id: String = "",
    var remarks: String = "",
    var regex: String = "",
    var type: String = TYPE_LEAST_PING,
    var tolerance: Double? = DEFAULT_TOLERANCE,
    var interval: String? = DEFAULT_INTERVAL,
    var isFromGist: Boolean = false
) : Serializable {
    companion object {
        const val TYPE_LEAST_PING = "0"; const val TYPE_LEAST_LOAD = "1"
        const val TYPE_RANDOM = "2"; const val TYPE_ROUND_ROBIN = "3"
        const val DEFAULT_TOLERANCE = 50.0; const val DEFAULT_INTERVAL = "3m"
    }
}
```

Поля и значения — master (`type` 0…3), стиль clean-core: константы вместо комментария-легенды,
`Serializable` как у соседних `dto.gist.*`. Пакет — `dto.entities` (как требует план), поэтому
ссылок на мастерский пакет `com.v2ray.ang.dto.AutoGroupRule` не осталось.

### 1.2 `V2rayNG/app/src/main/java/com/v2ray/ang/dto/entities/SubscriptionItem.kt` — +5 строк

```diff
     var mimicryLang: String? = null,
+    var autoGroupRules: MutableList<AutoGroupRule> = mutableListOf(),
+    var autoGroupGistUrl: String? = null,
+    var lastGistRulesJson: String? = null,
+    var blocklistGistUrl: String? = null,
+    var lastBlocklistJson: String? = null,
 ) {
```

Сериализация — `JsonUtil.toJson`/`fromJsonSafe` (Gson) в `MmkvSubscriptionStorage`
(`encodeSubscription`/`decodeSubscription`). Все новые поля с дефолтами, поэтому:
(а) старые MMKV-записи без этих ключей читаются (Gson оставляет значения конструктора по умолчанию:
`mutableListOf()`/`null`); (б) у `SubscriptionItem` уже есть no-arg конструктор (все параметры с
дефолтами) — механика та же, что и для ранее добавленных `mimicry*`/`smartPool*` полей; (в) миграции
не нужны: `SubscriptionItem` не имеет `configVersion`, а неизвестные Gson-поля просто игнорируются.
Ключ `KEY_SUB_IDS`/список подписок не менялись — количество подписок то же.

### 1.3 `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProvider.kt` — новый

```kotlin
object GistAutoRuleProvider {
    const val POLICY_LOWEST_LATENCY = "lowest_latency"   // = SmartPoolUiState.POLICY_*
    const val POLICY_RANDOM = "random"
    const val POLICY_ROUND_ROBIN = "round_robin"

    data class GistRuleDto(remarks, regex, strategy, tolerance, interval)
    data class RuleResolution(rules, cacheJson, fromCache)

    fun mapStrategyToType(strategy: String?): String
    fun policyTypeFor(type: String?): String
    fun cacheBusterUrl(url: String): String
    fun parseRulesFromJson(json: String): List<AutoGroupRule>?        // null для пустого/битого JSON
    fun fetchAndParseRules(url: String, fetch: (String) -> String? = ::fetchGistContent): Pair<List<AutoGroupRule>?, String?>
    fun resolveRules(localRules: List<AutoGroupRule>, gistUrl: String?, cachedJson: String?,
                     fetch: (String) -> String? = ::fetchGistContent): RuleResolution
    fun buildPoolProfile(rule: AutoGroupRule, base: ProfileItem? = null, targetSubId: String = ""): ProfileItem
    fun planPoolProfiles(rules: List<AutoGroupRule>, existingProfiles: List<Pair<String, ProfileItem>>,
                         candidates: List<ProfileItem>, targetSubId: String = ""): List<Pair<String, ProfileItem>>
    fun fetchBlocklistContent(url: String, fetch: (String) -> String? = ::fetchGistContent): String?
    fun syncBlocklist(subId: String, fetch: (String) -> String? = ::fetchGistContent): Boolean
    fun ensureSmartPoolRulesFor(subId: String, fetch: (String) -> String? = ::fetchGistContent): Int
}
```

**Что взято из master построчно.**
- `parseRulesFromJson`: `GistRuleDto` (те же 5 полей), пропуск строк с пустыми `remarks`/`regex`,
  `tolerance ?: 50.0`, `interval ?: "3m"`, `isFromGist = true`, новый `id = Utils.getUuid()`.
  Пустой/битый JSON → `null` (master-паритет), в отличие от `GistSyncManager.parseRulesJson`
  (тот отдаёт `emptyList()`, и этим он и отличается по контракту — оба нужны).
- `mapStrategyToType`: `"least load"` → `"1"`, `"random"` → `"2"`, `"round robin"` → `"3"`, иначе `"0"`.
- `fetchAndParseRules`: `null to null` при пустом URL, пустом ответе и исключении; при успехе —
  `rules to json` (сырой payload уходит в `lastGistRulesJson`).
- `syncBlocklist` = master-овский `fetchBlocklistContent` + валидация и запись `lastBlocklistJson`.
- `ensurePolicyGroups(subId)` из master → `ensureSmartPoolRulesFor(subId)`: local+ gist-правила,
  кэш как fallback, затем запись профилей.

**Что намеренно не перенесено.** `parsePoolJson`/`parseBlacklistJson` (есть в `GistSyncManager`),
`syncQuickTileGists` (уедет в P5 вместе с `QuickTileResolver`), `subscribe`-логи, `MessageUtil`
(рестарт сервиса) и любой UI/Mmkv-легаси.

**Кэш-бастер** — как в master: `?nocache=<ms>`, а если в URL уже есть `?` — `&nocache=<ms>`
(вынесено в `cacheBusterUrl`, поэтому проверяется тестом без сети).

**Сеть — параметр `fetch`.** По умолчанию `fetchGistContent` = `GistSyncManager.fetchUrlContent(url)`
(`SmartSubFetcher.fetchRawContentWithCascade`), обёрнутый в `runCatching` + `LogUtil.e`. В тестах
подставляется стаб — ни одного реального запроса.

### 1.4 Маппинг правил → профили `EConfigType.SMART_POOL`

`buildPoolProfile(rule, base?, targetSubId)` — те же поля, что ставит
`GistSyncManager.syncRulesToSmartPool`:

| Поле профиля | Значение |
|---|---|
| `configType` | `EConfigType.SMART_POOL` |
| `remarks` | `rule.remarks` |
| `subscriptionId` | `SmartPoolConstants.SMART_POOL_GROUP_ID` |
| `server` / `serverPort` | `AppConfig.LOOPBACK` / `SmartPoolConstants.DISPATCHER_PORT` |
| `smartPoolFilterRegex` | `rule.regex` |
| `smartPoolPolicyType` | `policyTypeFor(rule.type)` |
| `smartPoolInterval` | `rule.interval ?: "3m"` |
| `smartPoolTolerance` | `rule.tolerance ?: 50.0` |
| `smartPoolTargetSubId` | `subId` правила (в master — `policyGroupSubscriptionId = subId`) |

`policyTypeFor`: `"2"` → `random`, `"3"` → `round_robin`, иначе `lowest_latency`. В clean-core
балансировщик/экран знает ровно три политики (`SmartPoolUiState.POLICY_*`), поэтому master-овский
`"1"` (Least Load) отображается на `lowest_latency` — отдельной «least load» политики в clean-core
нет и вводить её в P3 не входит (отклонение 2.3 ниже).

`planPoolProfiles(rules, existingProfiles, candidates, targetSubId)` — чистая функция планирования:
- существующий профиль переиспользуется **только** если он `SMART_POOL` и с теми же `remarks`
  (иначе — новый профиль, guid пустой, `encodeServerConfig` выдаст uuid);
- профили любого другого типа (`VLESS`, `CUSTOM`, `SMART_POOL` с другими `remarks`) в результат не
  попадают и не изменяются — чужие профили не перезаписываются;
- правило, не совпавшее ни с одним валидным кандидатом, пула не создаёт (master-паритет: группа
  создавалась только при `hasMatch`); кандидаты отбираются `AutoGroupMatcher.isValidForAutoGroup`
  (он же отсекает `SMART_POOL`/`CUSTOM`), сопоставление — `AutoGroupMatcher.matchProfile`
  (флаги-шорткаты `{flag}`/`{flag:XX}` и `"[TYPE] remarks"` из P2 переиспользованы, дубля нет);
- правила с одинаковыми `remarks` схлопываются в один пул (первое выигрывает).

`ensureSmartPoolRulesFor(subId)` (публичный вход, имя — как в задании):
1. `subId.isBlank()` или `!MmkvManager.isInitialized` → `0`;
2. `decodeSubscription(subId) ?: return 0`;
3. `resolveRules(localRules, autoGroupGistUrl, lastGistRulesJson, fetch)`;
4. пустой набор правил → `0` (ничего не пишется, без исключений);
5. иначе — обновить/сохранить `lastGistRulesJson` (если пришёл свежий payload) и `autoGroupRules`,
   `MmkvManager.encodeSubscription`;
6. `SmartPoolManager.ensureSmartPoolGroup()` (создаёт пул-подписку и раскладывает профили, как
   `syncRulesToSmartPool`), собрать кандидатов (`decodeServerList(subId)`) и существующие пул-профили;
7. `planPoolProfiles(...)` → `encodeServerConfig` на каждый запланированный профиль, вернуть число.

Безопасность при пустом/битом входе проверена тестами: нет URL → правил из Gist нет (кэш при
пустом URL игнорируется — master-паритет), нет кэша → 0 правил, битый JSON от сервера → fallback на
кэш, битый кэш → 0 правил (не бросает), без инициализированного хранилища (JVM-тест) → `0`.

### 1.5 `SubscriptionItem.lastBlocklistJson` и блок-лист

`syncBlocklist(subId, fetch)`: берёт `blocklistGistUrl`, тянет `fetchBlocklistContent`, валидирует
payload по общему DTO `dto.gist.GistBlacklistItem` (`JsonUtil.fromJsonSafe(...) != null`) и кладёт
сырой JSON в `lastBlocklistJson`, сохраняя подписку (`encodeSubscription`). Возвращает `true`, только
если кэш изменился. Разбор паттернов не дублируется — его делает `GistSyncManager.parseBlacklistJson`,
на него же завязан `GistBlacklistTest`. Тот же DTO и та же схема полей (`pattern`, `comment`) —
мастерского `GistBlockRuleDto` не заводил, чтобы у блок-листа не появилось двух схем.

## 2. Тесты — `GistAutoRuleProviderTest` (JUnit 5, 16 кейсов)

`V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProviderTest.kt`; JUnit Jupiter,
синтетические хосты `*.example.com`, фикстуры — `node(...)`/`rule(...)`, сеть только через стаб `fetch`.

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `testMapStrategyToType` | `least load`/`random`/`round robin` → `1`/`2`/`3`; регистр и пробелы; `round_robin`, `lowest_latency`, `null`, неизвестная строка → `0` |
| 2 | `testParseRulesFromJsonAppliesStrategyDefaultsAndSkipsIncompleteRows` | маппинг стратегии, дефолты `tolerance`/`interval`, `isFromGist = true`, непустой `id`; строки с пустыми `remarks`/`regex` пропущены |
| 3 | `testParseRulesFromJsonRejectsBlankAndBrokenJson` | `""`, `"   "`, `not json`, обрезанный массив → `null`; `[]` → пустой список |
| 4 | `testFetchAndParseRulesUsesCacheBustedUrlAndReturnsPayload` | в `fetch` пришёл URL с `?nocache=` (при `?raw=1` — `&nocache=`), результат `rules to json` |
| 5 | `testFetchAndParseRulesWithoutUrlOrOnFailure` | пустой URL — `fetch` не вызван; `null` от сервера и битый payload → `null to null` |
| 6 | `testResolveRulesPrefersFreshGistAndReportsCachePayload` | свежий Gist приоритетнее кэша, `cacheJson` = payload, локальные правила остаются, старые `isFromGist` выброшены |
| 7 | `testResolveRulesReadsCachedJsonWhenFetchFails` | чтение кэша `lastGistRulesJson`, `fromCache = true`, `cacheJson = null`, правила и поля из кэша |
| 8 | `testResolveRulesWithoutUrlIgnoresCache` | без `autoGroupGistUrl` кэш не читается (мастер-паритет), `isFromGist` отброшены, остаются только локальные |
| 9 | `testResolveRulesWithBrokenCacheGivesNoGistRules` | битый кэш → пустой список без исключения |
| 10 | `testBuildPoolProfileMapsRuleToSmartPool` | `SMART_POOL`, пул-группа, `LOOPBACK`/`DISPATCHER_PORT`, `smartPoolFilterRegex`, политика по типу (`random`/`round_robin`/`lowest_latency` для least load), дефолты, `smartPoolTargetSubId = subId` |
| 11 | `testPlanPoolProfilesKeepsReusedPoolSettings` | переиспользован существующий пул (guid сохранён), прочие его поля (`portLimit`, `validationMethod`) не сброшены |
| 12 | `testPlanPoolProfilesDoesNotOverwriteForeignProfiles` | чужой `VLESS` с теми же `remarks` и чужой пул не попадают в план и не мутируют; новый пул идёт с пустым guid |
| 13 | `testPlanPoolProfilesSkipsRuleWithoutMatchingCandidate` | правило без совпадений пула не создаёт; пул/`CUSTOM`-узел кандидатом не считается; совпавший узел даёт профиль с `targetSubId` |
| 14 | `testPlanPoolProfilesCollapsesDuplicateRemarks` | два правила с одинаковыми `remarks` → один пул, побеждает первое |
| 15 | `testFetchBlocklistContent` | пустой URL и пустой ответ → `null`; валидный payload возвращён, URL кэш-бастнут |
| 16 | `testEntryPointsAreSafeWithoutStorage` | `ensureSmartPoolRulesFor`/`syncBlocklist` при пустом id и без MMKV → `0`/`false`, без исключений |

Существующие тесты не менялись: `GistRuleParserTest` (2), `GistBlacklistTest` (1),
`GistPoolResolverTest` (1), `GistSyncMatrixFetcherTest` (3), `AutoGroupMatcherTest` (8) — ни один файл
не редактировался.

## 3. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0, JDK 17.
Параллельных сборок не запускал; посторонние фоновые задачи (в т.ч. старую `bg_44`) не трогал.

### 3.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

```
> Task :app:compileFdroidDebugKotlin
...
BUILD SUCCESSFUL in 9s
19 actionable tasks: 1 executed, 18 up-to-date
```

Предупреждений компилятора в моих файлах нет (в выводе — только ранее существовавшие `w:` в
`SettingsMigrationHelper`, `MainViewModel`, `SmartSubFetcher` и др.).

### 3.2. Точечный прогон тестов (фильтр по пакету smartpool)

Первая попытка прогона (`bg_60`, 36 с) упала **на компиляции теста**, не на логике:
`GistAutoRuleProviderTest.kt:146:32 Unresolved reference 'plus'` — в одном кейсе к одиночному
`AutoGroupRule` применялся `+` как к списку. Исправлено на `listOf(local, rule(...))`; повторный
прогон зелёный. Код провайдера не менялся.

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

`exit 0`, цитата хвоста:

```
GistAutoRuleProviderTest > testFetchAndParseRulesUsesCacheBustedUrlAndReturnsPayload() PASSED
GistAutoRuleProviderTest > testPlanPoolProfilesDoesNotOverwriteForeignProfiles() PASSED
GistAutoRuleProviderTest > testEntryPointsAreSafeWithoutStorage() PASSED
...
GistRuleParserTest > testRegexFlagExpansion() PASSED
GistSyncMatrixFetcherTest > testGistSyncResultEvaluation() PASSED
BUILD SUCCESSFUL in 43s
28 actionable tasks: 28 executed
```

В консоли виден также стектрейс `IllegalStateException: Expected BEGIN_ARRAY but was BEGIN_OBJECT` —
это ожидаемый `LogUtil.e` из моего же кейса `testParseRulesFromJsonRejectsBlankAndBrokenJson`
(битый JSON прогоняется через Gson намеренно); тест зелёный, это не падение.

### 3.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`
(mtime всех XML — `12/26/2026 02:28:53`, новее исходников: `GistAutoRuleProviderTest.kt` 02:27:45,
`GistAutoRuleProvider.kt` 02:23:13, `SubscriptionItem.kt` 02:22:01, `AutoGroupRule.kt` 02:21:29):

| Показатель | До P3 (база) | После P3 | Δ |
|---|---|---|---|
| файлов-наборов | 34 | **35** | +1 |
| `tests` | 104 | **120** | +16 |
| `failures` | 0 | **0** | 0 |
| `errors` | 0 | **0** | 0 |
| `skipped` | 1 | **1** | 0 |

По наборам:

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `smartpool.gist.GistAutoRuleProviderTest` (новый) | 16 | 0 | 0 | 0 |
| `smartpool.gist.GistRuleParserTest` | 2 | 0 | 0 | 0 |
| `smartpool.gist.GistPoolResolverTest` | 1 | 0 | 0 | 0 |
| `smartpool.gist.GistBlacklistTest` | 1 | 0 | 0 | 0 |
| `smartpool.gist.GistSyncMatrixFetcherTest` | 3 | 0 | 0 | 0 |
| `smartpool.AutoGroupMatcherTest` | 8 | 0 | 0 | 0 |
| `smartpool.SmartPoolNodeFilterTest` | 2 | 0 | 0 | 0 |
| `smartpool.SmartRegexMatcherTest` | 6 | 0 | 0 | 0 |
| `smartpool.SubscriptionMimicryTest` | 3 | 0 | 0 | 0 |
| `smartpool.SmartPoolResourceBenchmarkTest` | 2 | 0 | 0 | 0 |
| `smartpool.SmartSubOnlineIntegrationTest` | 1 | 0 | 0 | **1** |
| остальные 24 набора `smartpool.*` | 75 | 0 | 0 | 0 |
| **Итого: 35 файлов = 35 наборов** | **120** | **0** | **0** | **1** |

Арифметика сходится: 120 − 16 (новый набор) = 104 = база;
16 + 2 + 1 + 1 + 3 + 8 + 2 + 6 + 3 + 2 + 1 + 75 = 120.
Единственный `skipped` — прежний `SmartSubOnlineIntegrationTest` (живой сетевой тест, `SKIPPED`).
`SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits()` в этом прогоне
`tests=2 failures=0 errors=0`; ничего не трогал и никаких выводов из него не делаю (порог по времени).

### 3.4. Проверка запретов заказчика по своим файлам

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|V2rayConfig|V2RayVpnService|Binding|android\.'`
по `GistAutoRuleProvider.kt`, `AutoGroupRule.kt`, `GistAutoRuleProviderTest.kt`, `SubscriptionItem.kt`
→ **0 строк в каждом из четырёх файлов**. Импорты нового кода: `com.v2ray.ang.*` + `java.io.Serializable`,
`android.*` — ноль; каталога `res/layout/` в дереве нет и он не создавался; `MmkvManager.kt` не
менялся (правок в легаси-хранилище нет).

Файлы P3 в `git status --short`:
`M V2rayNG/app/src/main/java/com/v2ray/ang/dto/entities/SubscriptionItem.kt` (`+5/−0`),
`?? V2rayNG/app/src/main/java/com/v2ray/ang/dto/entities/AutoGroupRule.kt`,
`?? V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProvider.kt`,
`?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/gist/GistAutoRuleProviderTest.kt`,
плюс этот отчёт. Остальные строки `git status` — от P1/P2 и инфраструктуры (`docs/`, `AGENTS.md` и т.п.).

## 4. Отклонения от master и от плана (и почему)

**4.1. `ensurePolicyGroups` → `ensureSmartPoolRulesFor`, цель маппинга — `EConfigType.SMART_POOL`.**
Пункт 4 задания и план 01 §6 P3. `EConfigType.POLICYGROUP` и поля `policyGroup*` не вводились;
поведение мастера (создать/переиспользовать группу на правило и наполнить её) воспроизведено на
пул-профилях по образцу `GistSyncManager.syncRulesToSmartPool`. Имя входа взято из задания
дословно, потому что у него нет готового аналога в clean-core API (ближайшее — `syncRulesToSmartPool`,
но оно глобальное и без подписки).

**4.2. `AutoGroupRule` живёт в `dto.entities`.** Как требует задание и раскладка clean-core
(`dto/entities/ProfileItem.kt`, `SubscriptionItem.kt`); значение `type` и его нумерация — мастерские.
Легенда-комментарий `// 0: Least Ping, …` заменена константами `TYPE_*` — по ним же маппит
`mapStrategyToType`.

**4.3. Тип `"1"` (Least Load) отображается на политику `lowest_latency`.** В clean-core есть ровно три
политики (`SmartPoolUiState.POLICY_LOWEST_LATENCY/RANDOM/ROUND_ROBIN`), «least load» отсутствует и в P3
не вводится. Расширять балансировщик — отдельная задача; сейчас правило с `strategy: "least load"`
создаёт пул с политикой по наименьшей задержке, а не теряется.

**4.4. `smartPoolTargetSubId = subId` правила.** В master было `policyGroupSubscriptionId = subId`,
в `GistSyncManager.syncRulesToSmartPool` аналог — `smartPoolTargetSubId = rule.sourceGroup`. Для правил
подписки логично ограничить пул её узлами. Если `targetSubId` пуст, поле не выставляется (пул берёт
кандидатов без ограничения).

**4.5. Гейт «правило без совпадений пула не создаёт» сохранён** (`hasMatch` в master). Реализован
через `AutoGroupMatcher.matchProfile`/`isValidForAutoGroup` (P2), так что `{flag}`/`{flag:XX}` и
`"[TYPE] remarks"` работают одинаково с превью и балансировщиком. Практическое следствие: если узлы
подписки ещё не загружены, пул не появится — как и в master.

**4.6. Устаревшие пулы не удаляются.** Master в конце `ensurePolicyGroups` удалял сгенерированные
группы, у которых `description` кончается на `"Auto Filter"` и которые не попали в текущий прогон.
У пул-профилей clean-core такого маркера нет, а пулы, созданные руками, лежат в той же группе —
удалять их по признаку «нет в правилах» опасно (потеря пользовательских настроек). Поэтому P3 только
создаёт/обновляет пулы; чистка — вопрос P9 (там появится явный признак «из правила»).

**4.7. Одинаковые `remarks` схлопываются в один пул** (первое правило выигрывает). Master создавал
по группе на правило, а `SmartPoolManager.reconcileSmartPoolProfiles` затем всё равно удалял дубли
`SMART_POOL` с одинаковыми `remarks` — здесь то же самое сделано в планировщике, без лишней записи.

**4.8. Блок-лист — без своей схемы.** Мастерский `GistBlockRuleDto` не переносился: в clean-core уже
есть `dto.gist.GistBlacklistItem` и `GistSyncManager.parseBlacklistJson` (+ `GistBlacklistTest`).
`syncBlocklist` только валидирует payload по этому DTO и кладёт сырой JSON в `lastBlocklistJson`.
`parseBlacklistJson`/`parsePoolJson` не дублируются; `parseBlocklistFromJson` из master не перенесён
(его роль играет `GistSyncManager.parseBlacklistJson`).

**4.9. `mapStrategyToType` принимает и токены clean-core.** Кроме мастерских `"least load"/"random"/
"round robin"` понимает `least_load`, `lowest_load`, `round_robin` (и через `else` — `lowest_latency`),
регистр и пробелы не важны. Это надмножество: мастерский Gist-файл разбирается как раньше, а
clean-core-подобный (`strategy: "round_robin"`) не проваливается в `"0"`.

**4.10. `interval` из пустой строки становится `"3m"`.** Master оставлял `interval ?: "3m"`, т.е.
`""` оставалось пустым. Пустой интервал в `smartPoolInterval` ломает ожидания экрана/балансировщика,
поэтому пустая строка заменяется дефолтом (`rule.interval` очищается по `isNotBlank`).

**4.11. Провайдер не подключён к точке вызова.** Ни `AngSubscriptionUpdater`, ни `GistSyncManager` не
вызывают `ensureSmartPoolRulesFor`/`syncBlocklist`: явный Compose-вход («пересоздать пулы по
правилам») — это P9, а обновление по расписанию для плитки — P5. Подключать сюда означало бы
дёргать сеть на каждое обновление подписки без потребителя кэша: `lastBlocklistJson` пока никем не
читается (в master его читал `V2rayConfigManager`, которого в clean-core нет — правила маршрутизации
живут в `core/*`). Поля и методы готовы, хук — задача P5/P9.

**4.12. Ничего не логируется телами/заголовками.** В логах только счётчики (`n patterns`, `n profiles`)
и ошибки; URL с `nocache` не печатается, токенов/ссылок подписок в коде и отчёте нет.

## 5. НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (наборы вне `smartpool.*`: `util.*`, `dto.*`,
   `core.*`) не запускался — гонялся только фильтр по заданию. 35 наборов / 120 тестов — это ровно
   результат фильтра, а не полный набор приложения.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** не запускались (шаг P10). Подтверждены
   только компиляция Kotlin и unit-тесты; линт на новые файлы (KDoc, неиспользуемые импорты,
   `Serializable` без `serialVersionUID`) не смотрели.
3. **Живой Gist не запрашивался.** Все сетевые пути пройдены через стаб `fetch`; `fetchGistContent`
   (`GistSyncManager.fetchUrlContent` → `SmartSubFetcher.fetchRawContentWithCascade`) в тестах не
   исполнялся. Реальная совместимость с боевым Gist-файлом правил (формат, `?nocache=` на GitHub
   raw-URL, редиректы) не проверялась.
4. **Путь записи `ensureSmartPoolRulesFor`** (`encodeSubscription` → `ensureSmartPoolGroup` →
   `encodeServerConfig`) на JVM не исполнялся: при неинициализированном `MmkvManager` функция
   возвращает `0` (это и проверяет `testEntryPointsAreSafeWithoutStorage`). Связка «правила → реальные
   профили в MMKV» проверена только чтением кода и чистыми тестами `planPoolProfiles`.
5. **Обратная совместимость старых записей `SubscriptionItem`** в MMKV подтверждена рассуждением
   (все новые поля с дефолтами, Gson оставляет их при отсутствии ключей, no-arg конструктор уже
   используется полями `mimicry*`), но живой MMKV-раундтрип / Robolectric-теста на это нет.
6. **Потребители из P5/P9** (`QuickTileResolver`, Compose-редактор правил, кнопка «пересоздать пулы»,
   чтение `lastBlocklistJson` при генерации конфигурации) ещё не подключены; сквозной сценарий
   «подписка → правила → пул → балансировщик» на устройстве не проигрывался.
7. **Бенчмарк** `SmartPoolResourceBenchmarkTest` — не мой предмет: не трогал, выводов не делал (п. 3.3).
8. **Окружение**: ошибок `No buffer space available`/`bind` не было, сборки шли по очереди; висящий
   демон `gradlew` (наследующий stdout) — штатное поведение из `HANDOFF.md` §7, чужие задачи не
   завершал.
