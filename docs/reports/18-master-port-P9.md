# 18. Этап 2 (реализация), кусок P9 — авто-группы: Compose-редактор правил и подключение хуков

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4, §6 пункт **P9**, §7), `docs/reports/06-master-port-P3.md` + `07-master-port-P3-acceptance.md`
(провайдер готов, не подключён; «устаревшие пулы не удаляются»; R1 — идентичность пула только по
`remarks`), `docs/reports/16-master-port-P8.md` + `17-master-port-P8-acceptance.md`,
`13-master-port-P6-acceptance.md`, `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`, `AGENTS.md`,
`docs/WORKFLOW.md` (§3, §5, §6), `docs/HANDOFF.md`. Эталон поведения — `master`:
`git show master:.../ui/AutoGroupEditActivity.kt`, `AutoGroupListActivity.kt`, `AutoGroupRecyclerAdapter.kt`,
`res/layout/activity_auto_group_{list,edit}.xml`, `SubEditActivity.kt` (вход и Gist URL),
`handler/AutoOutboundBuilder.kt` (`ensurePolicyGroups`). XML и адаптеры **не переносились**.

## 0. Что сделано — сводка

| Пункт задания P9 | Статус | Файл |
|---|---|---|
| 1. Compose-редактор правил: список, добавление/редактирование/удаление, превью совпавших (`SmartPoolMatchedList`), кнопка «Пересоздать правила Smart Pool» → `ensureSmartPoolRulesFor(subId)` | сделано | `ui/subscription/AutoGroupRulesPlan.kt`, `AutoGroupRulesViewModel.kt`, `AutoGroupRulesScreen.kt`, `AutoGroupRulesActivity.kt` |
| 1a. Вход из подписки | сделано | `ui/subscription/SubEditActivity.kt` (пункт + поле Gist URL) |
| 2. Правила по доменному идентификатору (`rule.id`), а не по позиции | сделано | `AutoGroupRulesPlan` (`findById`/`upsert`/`remove`), `RuleEditor.ruleId`, `key(rule.id)` |
| 3a. Хук `GistAutoRuleProvider.ensureSmartPoolRulesFor(subId)` | сделано | `handler/AngSubscriptionUpdater.kt` (`updateConfigViaSub` → `ensureAutoGroupPools`), плюс кнопка и save/delete в редакторе |
| 3b. Чистка «устаревших» пул-профилей + R1 (явный признак происхождения, ручные пулы не перезаписываются) | сделано | `ProfileItem.smartPoolRuleId`, `GistAutoRuleProvider.{buildPoolProfile,planPoolProfiles,stalePoolGuids,stabilizeRuleIds,ensureSmartPoolRulesFor}`, `GistSyncManager.syncRulesToSmartPool` |
| 4. JVM-тесты | 3 новых набора, 36 тестов | `ui/subscription/AutoGroupRulesPlanTest.kt` (13), `AutoGroupRulesViewModelTest.kt` (14), `smartpool/gist/GistAutoRulePoolProvenanceTest.kt` (9) |

Запреты заказчика соблюдены: `POLICYGROUP`/`policyGroup` не вводились; `res/layout/` (каталога нет,
`Test-Path` → `False`), `*Binding`, `BaseActivity`, RecyclerView-адаптеры, `V2RayVpnService`,
`V2rayConfigManager`, `V2RayServiceManager`, легаси-`MmkvManager` не возвращались; UI — только Compose,
правила маппятся в `EConfigType.SMART_POOL`. Ядро P2/P5/P6/P7/P8 не переписывалось: `AutoGroupMatcher`,
`QuickTileResolver`, `QSTileService`, `NearbyPackage*` не правились, их API только используются.

## 1. Новые файлы

### 1.1 `ui/subscription/AutoGroupRulesPlan.kt` (5809 Б, 126 строк) — чистая модель

```kotlin
object AutoGroupRulesPlan {
    val TYPE_OPTIONS: List<String>            // "0","1","2","3" (master-нумерация)
    data class Draft(remarks, regex, type, interval, tolerance)   // как поля формы
    data class Errors(remarks, regex, regexInvalid, tolerance) { val hasAny }
    data class Preview(nodes: List<ProfileItem>, regexInvalid: Boolean)
    fun draftOf(rule: AutoGroupRule): Draft
    fun errorsOf(draft: Draft): Errors
    fun toRule(draft: Draft, id: String, existing: AutoGroupRule? = null): AutoGroupRule
    fun upsert(rules, rule): List<AutoGroupRule>   // по id
    fun remove(rules, ruleId): List<AutoGroupRule> // по id
    fun findById(rules, ruleId): AutoGroupRule?
    fun withIds(rules, newId: () -> String): List<AutoGroupRule>
    fun preview(candidates: List<ProfileItem>, regex: String): Preview
}
```

- `errorsOf`: пустые `remarks`/`regex`, некомпилируемый regex (`AutoGroupMatcher.compileFilter(regex) == null`),
  нечисловой `tolerance` (пустой — допустим, даёт `DEFAULT_TOLERANCE`). Регулярка проверяется тем же
  компилятором, которым её потом компилирует балансировщик.
- `toRule`: тримит поля, `interval` пустой → `null`, `tolerance` → `toDoubleOrNull() ?: 50.0`; при
  редактировании сохраняет `isFromGist` (`existing`).
- `preview`: `AutoGroupMatcher.getFilteredRoutingProxies(candidates, regex)` — то же сопоставление, что у
  балансировщика; пустой фильтр = все кандидаты; `SMART_POOL`/`CUSTOM` в кандидаты не попадают; битый regex
  → `Preview(regexInvalid = true)` без списка (в master было «Invalid Regex»).

### 1.2 `ui/subscription/AutoGroupRulesViewModel.kt` (11072 Б, 250 строк)

```kotlin
interface AutoGroupRulesRepository { loadRules; saveRules; loadCandidates; ensurePools }
object MmkvAutoGroupRulesRepository : AutoGroupRulesRepository      // SubscriptionItem.autoGroupRules + GistAutoRuleProvider
sealed interface AutoGroupRulesMessage { RuleSaved; RuleDeleted; StorageUnavailable; PoolsRecreated(count) }
data class RuleEditor(ruleId: String, isNew: Boolean, draft, errors)
data class AutoGroupRulesState(subId, rules, editor, preview, isWorking, message)
class AutoGroupRulesViewModel @JvmOverloads constructor(application, repository = MmkvAutoGroupRulesRepository)
```

- Состояние — `MutableStateFlow` → `asStateFlow()`; экран собирает `collectAsStateWithLifecycle()`.
- `load(subId)` читает правила подписки и её кандидатов (гвард `MmkvManager.isInitialized`), правилам без
  id выдаёт uuid и сохраняет; `startAddRule()`/`startEditRule(ruleId)` открывают `RuleEditor` по доменному
  id; `updateDraft` пересчитывает ошибки и превью; `cancelEdit`; `saveDraft()`/`deleteRule(ruleId)`/
  `recreateSmartPoolRules()` — `suspend` + `withContext(Dispatchers.IO)` (в них запись в MMKV и вызов
  `GistAutoRuleProvider.ensureSmartPoolRulesFor(subId)`, который может ходить в сеть за Gist);
  `consumeMessage()`.
- `saveDraft`/`deleteRule` сохраняют правила в `SubscriptionItem.autoGroupRules` и сразу зовут
  `ensurePools(subId)` — как master звал `AutoOutboundBuilder.ensurePolicyGroups(subId)` после save/delete;
  после провайдера список правил перечитывается (в нём появляются правила из Gist).
- Репозиторий — seam для JVM-тестов (fake в тесте); в проде единственная реализация — MMKV + провайдер.

### 1.3 `ui/subscription/AutoGroupRulesScreen.kt` (13222 Б, 335 строк) — Compose

- `AutoGroupRulesScreen(state, onBackClick, onAddRule, onEditRule, onDeleteRule, onDraftChange, onSaveRule, onRecreateRules, onMessageShown)`.
- Список: `Column` + `key(rule.id)` (ключ по доменному id), строка показывает remarks, «из Gist» для
  `isFromGist`, стратегию/интервал/допуск (`auto_group_rules_summary` = `%1$s · %2$s · %3$s`) и regex
  моноширинным; клик по строке → `onEditRule(rule.id)`; ниже — `Button` «Пересоздать правила Smart Pool».
- Форма: `FormTextField` (remarks, regex с `supportingText`-ошибкой, интервал, допуск), `FormDropdownField`
  стратегии (4 подписи), превью — **переиспользованный** `ui/server/SmartPoolMatchedList(matchedNodes,
  interval, tolerance)`; кнопка «Удалить» (только у сохранённого правила) с `DeleteConfirmDialog`.
- Все тексты — `stringResource`; иконки с действием имеют локализованный `contentDescription`
  (`acc_add_auto_group_rule`, `acc_save`, `acc_back`); форма — в `verticalScroll` с `consumeWindowInsets`
  и `imePadding()`; `AppTopBar` с `isLoading = state.isWorking`.
- Композабл не трогает MMKV/провайдер: только рендер `state` и колбэки; тост по `state.message` — в
  `LaunchedEffect`, затем `onMessageShown()`.

### 1.4 `ui/subscription/AutoGroupRulesActivity.kt` (2006 Б, 46 строк) + манифест

`class AutoGroupRulesActivity : BaseComponentActivity()`, `subId` из `intent.getStringExtra("subId")`,
`viewModel: AutoGroupRulesViewModel by viewModels()`, `viewModel.load(subId)` в `onCreate`,
`ScreenContent()` собирает `state` и маршрутизирует события в VM (`lifecycleScope.launch` для suspend-
действий); «назад» в открытом редакторе закрывает редактор (`cancelEdit`), иначе `finish()`.
Манифест: `<activity android:name=".ui.subscription.AutoGroupRulesActivity"
android:windowSoftInputMode="stateUnchanged|adjustResize" android:exported="false" />` (+3 строки).

### 1.5 Вход из подписки — `ui/subscription/SubEditActivity.kt` (+38/−0)

- `SubEditScreen(..., onManageAutoGroups: (() -> Unit)? = null, ...)`; Activity передаёт колбэк через
  `Intent(this, AutoGroupRulesActivity::class.java).putExtra("subId", editSubId)` **только для сохранённой
  подписки** (`editSubId.isNotEmpty()`), для новой пункт скрыт.
- В форме после `sub_setting_filter` — `SettingsMenuItem` «Правила авто-групп» и `FormTextField`
  «Gist URL правил авто-групп» (`rememberSaveable`, пишется в `buildSubItem()` как
  `subItem.autoGroupGistUrl = autoGroupGistUrl.trim()`; остальные поля `buildSubItem` берёт из свежей
  записи MMKV, поэтому правила, сохранённые из редактора, не затираются).

### 1.6 Строки — `values/strings.xml` и `values-ru/strings.xml`, +24 ключа в каждой

`sub_setting_auto_group_rules[_summary]`, `sub_setting_auto_group_gist_url`, `title_auto_group_rules`,
`title_auto_group_rule`, `acc_add_auto_group_rule`, `auto_group_remarks`, `auto_group_regex`, `auto_group_type`,
`auto_group_type_{least_ping,least_load,random,round_robin}`, `auto_group_rules_empty`,
`auto_group_rules_from_gist`, `auto_group_rules_summary`, `auto_group_rules_recreate`,
`auto_group_rules_recreated`, `auto_group_rules_storage_unavailable`, `auto_group_rule_delete_confirm`,
`auto_group_error_{remarks,regex,regex_invalid,tolerance}`. Проверено скриптом: у каждого ключа `EN=1`,
`RU=1`, использований `R.string.<key>` ≥ 1; `keys=24 bad=0`.

## 2. Хвосты P3, закрытые в P9

### 2.1 `ProfileItem.smartPoolRuleId` — явный признак происхождения (решение R1)

`dto/entities/ProfileItem.kt` (+4/−1): новое nullable-поле `var smartPoolRuleId: String? = null` рядом с
прочими `smartPool*`; в `duplicateIdentity()` оно обнуляется вместе с `remarks`/`description`
(метаданные, не влияющие на соединение). Gson-сериализация в MMKV обратная совместимость сохраняет:
старые записи читаются с `null`, `null` в JSON не пишется.

- `buildPoolProfile` ставит `smartPoolRuleId = rule.id` (если id правила пуст — сохраняет маркер `base`).
- Ручной пул (`ServerSmartPoolActivity`) и пул глобальной Gist-синхронизации маркера не имеют.
- **R1(a)**: правило больше не забирает чужой/ручной пул — при совпадении `remarks` с пулом без своего
  маркера правило пропускается с `LogUtil.w` («remarks already used by a pool that is not its own»),
  а не перезаписывает его (раньше P3 молча перезаписывал).
- **R1(b)**: `GistSyncManager.syncRulesToSmartPool` (+7) пропускает правило, чьи `remarks` заняты пулом с
  непустым `smartPoolRuleId` (пул подписки), с логом — два источника правил больше не перетирают друг
  друга в одну сторону.
- Идентичность пула правила — по `smartPoolRuleId == rule.id`, а не по `remarks`: переименование правила
  переименовывает его пул, не оставляя сирот. Fallback по `remarks` остался только для правил с пустым id
  (устаревшие/legacy-данные) и только к пулам без маркера — на этом держится зелёный P3-тест
  `testPlanPoolProfilesKeepsReusedPoolSettings` (его правила создаются без id).

### 2.2 Чистка устаревших пулов

- `GistAutoRuleProvider.stalePoolGuids(rules, existingProfiles, targetSubId)` — чистая функция: guid'ы
  `SMART_POOL`-профилей, у которых `smartPoolRuleId` непуст, `smartPoolTargetSubId == targetSubId` и
  такого id нет среди текущих правил. Ручные пулы (маркера нет) и пулы другой подписки не возвращаются
  никогда; пустой `targetSubId` → пустой список.
- `ensureSmartPoolRulesFor` после записи плана вызывает `MmkvManager.removeServer(guid)` для каждого
  stale-guid и логирует `planned`/`stale removed`.
- Разрешён проход при **пустом** наборе правил, если резолюция достоверна (`autoGroupGistUrl` пуст, либо
  пришёл свежий payload `cacheJson`, либо разобран кэш `fromCache`) — иначе удаление последнего правила
  не убирало бы его пул; при неудачном fetch без кэша функция по-прежнему возвращает 0 и ничего не трогает.

### 2.3 Стабильные id Gist-правил (`stabilizeRuleIds`)

`parseRulesFromJson` (P3, master-паритет) выдаёт Gist-правилам новый uuid на каждый разбор, а владение
пулом теперь идёт по id правила — без стабилизации каждый fetch Gist создавал бы новые пулы и удалял
старые. `stabilizeRuleIds(previous, incoming)` переносит id ранее сохранённых `isFromGist`-правил с теми же
`remarks`+`regex`; локальные правила сохраняют свой id. Заодно частично закрыт P3-R3 (лишняя запись
подписки из-за меняющихся id).

### 2.4 Хук `ensureSmartPoolRulesFor(subId)`

- **`handler/AngSubscriptionUpdater.kt` (+17)**: в `updateConfigViaSub` в ветке успешного разбора, после
  `MmkvManager.encodeSubscription(it.guid, it.subscription)` (важно: после записи, иначе подписка затёрла
  бы обновлённые провайдером `autoGroupRules`/`lastGistRulesJson`), вызывается приватный
  `ensureAutoGroupPools(it.guid, it.subscription)`:
  - выходит сразу, если у подписки нет правил и нет `autoGroupGistUrl` — путь обновления всех остальных
    подписок не меняется и в сеть за Gist не ходит;
  - иначе — `runCatching { GistAutoRuleProvider.ensureSmartPoolRulesFor(subId) }` с `LogUtil.w` на ошибке:
    сбой правил не ломает результат обновления подписки.
- Потоки: это обычный вызов функции, **новых корутин не создаётся** (соблюдение `service/AGENTS.md`:
  сервис не плодит независимые scope). Все вызовы `updateConfigViaSub` идут не с main-потока:
  `SubscriptionUpdateService.updateSingle` — `serviceScope` (`Dispatchers.IO`), `SubscriptionsViewModel.
  updateSubscriptionsOnly` — `withContext(Dispatchers.IO)`, `MainActionHandler.updateSubs` —
  `withContext(ioDispatcher)`, `SmartPoolSubAutoUpdater` — `CoroutineScope(SupervisorJob() + Dispatchers.IO)`,
  `AngConfigManager.importBatchConfig` ← `MainActionHandler.importBatch` (IO).
- Кроме хука, провайдер зовётся: кнопкой «Пересоздать правила Smart Pool» (на IO в VM) и после
  save/delete правила в редакторе (master parity).
- `syncBlocklist` не подключён: у `lastBlocklistJson` до сих пор нет потребителя (хвост P3-R5), сеть ради
  мёртвого кэша не дёргается; поле `blocklistGistUrl` в UI не добавлялось.

## 3. Тесты (+36 JUnit 5, без устройства и без Android-Context)

- `ui/subscription/AutoGroupRulesPlanTest.kt` (13): пустой черновик, `{flag:RU}` валиден / `[VLESS`
  невалиден, допуск числом/пустым/мусором, маппинг с тримом и дефолтами, сохранение `isFromGist` при
  редактировании, round-trip `draftOf`/`toRule`, неизвестная стратегия → дефолт, `upsert` по id и
  добавление, `remove` по id и по неизвестному id, `findById`, `withIds` (id только пустым), превью через
  `AutoGroupMatcher` (фильтр/пусто/группы и CUSTOM не кандидаты), битый regex.
- `ui/subscription/AutoGroupRulesViewModelTest.kt` (14): `mock<Application>()` + `FakeRepository`;
  начальное состояние, выдача id правилу без id, `startAddRule` (свежий id, дефолтный черновик, превью),
  `startEditRule` по id и по неизвестному id, `cancelEdit`, отклонение черновика без remarks/regex и с
  битым regex (ничего не пишется), успешное сохранение (правило, id, поля, `RuleSaved`, `ensurePools`
  вызван), редактирование на месте с сохранением id, удаление по id + игнор неизвестного id, удаление
  открытого правила закрывает редактор, недоступное хранилище → `StorageUnavailable` и правок нет,
  `recreateSmartPoolRules` → `PoolsRecreated(3)`, `consumeMessage`, превью следует за regex.
- `smartpool/gist/GistAutoRulePoolProvenanceTest.kt` (9): маркер в `buildPoolProfile` (в т.ч. наследование
  маркера `base`), переиспользование своего пула по id после переименования, ручной пул не перезаписан,
  пул другого правила не забран, legacy-правило без id по `remarks`, новый пул с пустым guid и id правила,
  `stalePoolGuids` (свой/чужой sub, ручной, без target, пустой `targetSubId`), `stabilizeRuleIds`
  (id сохраняются, смена regex → новый id, локальное правило нетронуто, нет предыдущих → как есть).

## 4. Сборка и тесты — фактические результаты

```
$env:ANDROID_HOME = 'E:\Android\Sdk'; cd E:\v2rayNG\V2rayNG
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
...
BUILD SUCCESSFUL in 32s
19 actionable tasks: 1 executed, 18 up-to-date
```
(первая попытка была красной: `AutoGroupRulesScreen.kt:274 COMPOSABLE_INVOCATION` — `@Composable`
`typeLabel` вызывался внутри `map`-лямбды; заменено на не-`@Composable` `typeLabelRes(type): Int` +
явный список `stringResource(...)`; новые строки `w:` в моих файлах отсутствуют.)

```
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.*" --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain
...
BUILD SUCCESSFUL in 53s
28 actionable tasks: 28 executed
```
(первый прогон: `280 tests completed, 1 failed, 1 skipped` — падал мой же тест
`AutoGroupRulesViewModelTest.editingAStoredRuleKeepsItsIdAndUpdatesItInPlace`: черновик строился из
правила с дефолтными полями, а не из сохранённого; исправлено в тесте, повтор — зелёный.)

Числа — только из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:

- **52 файла, `tests=280`, `failures=0`, `errors=0`, `skipped=1`** (единственный skip —
  `SmartSubOnlineIntegrationTest`, был до меня; шумный `SmartPoolResourceBenchmarkTest` не трогался).
- Новые наборы P9 — **3 файла / 36 тестов**, все зелёные:
  `ui.subscription.AutoGroupRulesPlanTest` = 13, `ui.subscription.AutoGroupRulesViewModelTest` = 14,
  `smartpool.gist.GistAutoRulePoolProvenanceTest` = 9.
- Арифметика сходится: 280 = 244 (до P9 в этом фильтре) + 36; 52 = 49 + 3.
- Подмножество `ui.*` + `handler.*` (фильтр прогона P8): **16 файлов / 143 теста** против базы P8
  **14 / 116** → +2 файла / +27 тестов = 13 + 14 (два новых ui-набора). `smartpool.*`: 36 файлов / 137
  тестов (P3: 35 / 120; +7 в `SubscriptionMimicryTest` из P4, +1 в `GistAutoRuleProviderTest` из P5,
  +9 новый `GistAutoRulePoolProvenanceTest`).
- P3-тест `GistAutoRuleProviderTest` прошёл без изменений (17/17) — правки `planPoolProfiles` оставили
  legacy-поведение для правил без id; ни один существующий тест не менялся.

## 5. Проверка запретов (греп по всем моим файлам, main + test)

`Select-String -Pattern 'POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|Binding|DIAG'`
— **0 совпадений** в 9 изменённых файлах main и 3 новых тестовых; каталог `app/src/main/res/layout`
отсутствует (`Test-Path` → `False`); `DIAG18-*` меток в дереве нет. Изменённых/новых файлов без нужды:
`git diff --numstat` — `AndroidManifest.xml` +23 (P1-permissions, P8-activity и моя activity),
`strings.xml` +86 и `values-ru/strings.xml` +88 (P4+P6+P8 + мои 24 ключа), `SubEditActivity.kt` +38,
`ProfileItem.kt` +4/−1, `GistSyncManager.kt` +7, `AngSubscriptionUpdater.kt` +17; новые:
`ui/subscription/AutoGroupRules{Plan,ViewModel,Screen,Activity}.kt` и 3 тестовых файла.

## 6. Отклонения от master / плана

1. **Форма UI**: master — `AutoGroupListActivity` (RecyclerView + XML) и `AutoGroupEditActivity` (XML), у
   меня один Compose-экран `AutoGroupRulesActivity`: список ↔ форма по `state.editor`; удаление — кнопкой в
   форме (в master — пункт меню `del_config`), добавление — иконкой в топбаре (в master — FAB). Поведение
   то же, файлы и адаптер не переносились.
2. **Валидация строже master**: `regex` обязан компилироваться, `tolerance` обязан быть числом (у master
   молча 50.0), ошибки — у полей (`supportingText`), а не тостами. Пустые remarks/regex — как в master
   (не сохраняется).
3. **Превью** — переиспользован `ui/server/SmartPoolMatchedList` без изменений; в нём унаследованные
   захардкоженные строки («Matched Proxies: …», «Нет подходящих узлов по текущему фильтру») — не мой
   код, компонент общий с `ServerSmartPoolActivity` и не правился. При невалидном regex превью не
   рисуется (ошибка у поля).
4. **R1**: вместо осознанного last-writer-wins введён явный маркер происхождения
   `ProfileItem.smartPoolRuleId`; ручные пулы и пулы другого правила/источника не перезаписываются (правило
   пропускается с логом), чистка удаляет только помеченные пулы своей подписи, у которых правила больше
   нет. Обратная сторона: если пользователь вручную назвал пул так же, как правило, правило не создаст
   пул (в логе — причина); это сознательный выбор в пользу «не перезаписывать ручное».
5. **`ensureSmartPoolRulesFor` при пустом наборе правил**: теперь проходит (и чистит свои пулы), но только
   при достоверной резолюции; при неудачном Gist-fetch без кэша — как раньше `return 0` без записи.
   P3-тест `testEntryPointsAreSafeWithoutStorage` (0 без MMKV) остался зелёным.
6. **Gist-id стабилизированы** (`stabilizeRuleIds`) — отклонение от «uuid на каждый разбор» P3, но иначе
   владение пулом по id правила ломается на каждом обновлении Gist (это же закрывает половину P3-R3).
7. **Вход в редактор** виден только у сохранённой подписки (в master кнопка была всегда, но при пустом
   `subId` сохранение правила молча ничего не делало).
8. **`autoGroupGistUrl` в UI** добавлено в `SubEditActivity` (master parity); `blocklistGistUrl` в UI не
   добавлялось, `syncBlocklist` не подключён (см. §2.4).
9. **Тестируемость VM**: `AutoGroupRulesRepository` + `@JvmOverloads`-конструктор — единственная новая
   абстракция; в проде реализация одна (`MmkvAutoGroupRulesRepository`). В тестах MMKV не
   инициализируется, Android-main-диспетчера нет: `suspend`-методы VM ждутся `runBlocking(Dispatchers.IO)`.
10. Превью и ошибки считаются в VM синхронно в `updateDraft` (фильтр по сотням узлов, как в
    `ServerSmartPoolActivity`); IO-операции (MMKV, провайдер/Gist) — на `Dispatchers.IO`.

## 7. Что НЕ проверено

- `assembleFdroidDebug`, `lintFdroidDebug`, полный тестовый прогон без фильтра — не запускались (P10).
- UI в рантайме: рендер и темы, поворот/recreate, клавиатура/IME и `imePadding`, фокус/TalkBack/D-pad,
  русская локаль, `AppTopBar` с действиями — на устройстве/эмуляторе не открывалось.
- Реальный MMKV: сохранение/удаление правил, `ensureSmartPoolRulesFor` с настоящим Gist (сеть), удаление
  устаревших пул-профилей на реальном хранилище, `ProfileItem.smartPoolRuleId` в JSON старых записей —
  только JVM-логика и fake-репозиторий.
- `AngSubscriptionUpdater.ensureAutoGroupPools` в потоке обновления подписки (в т.ч. что обновление не
  замедляется при настроенном Gist) — покрыто только рассуждением по диспетчерам вызывающих, не тестом.
- `GistSyncManager.syncRulesToSmartPool` guard: реальная гонка «глобальный Gist ↔ правило подписки» на
  данных не воспроизводилась (JVM-теста на `syncRulesToSmartPool` не было и раньше).
- Правка `SmartPoolMatchedList` не делалась, его захардкоженные строки остаются как есть.

## 8. Гигиена

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-18.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; метки `DIAG18-N` не вводились; чужие процессы/фоновые задачи не трогались, зомби
`bg_44` проигнорирован, параллельные сборки не запускались; сокетных ошибок (`No buffer space
available`/`bind`) в этом куске не было.

