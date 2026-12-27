# 19. Приёмка P9

Этап 3 (независимая приёмка) куска **P9** переноса `master` → `clean-core`: авто-группы —
Compose-редактор правил + хуки. Ветка `clean-core`, рабочее дерево `E:\v2rayNG`, HEAD `e0f0bddc`.
Код не правился: только чтение, `git show/diff/status/numstat`, `Select-String`, разбор JUnit XML
и один независимый прогон тестов. Основание: `docs/reports/01-master-port-recon.md` (§4, §6 P9, §7),
`docs/reports/18-master-port-P9.md` (заявленное), `06-master-port-P3.md` + `07-master-port-P3-acceptance.md`,
`17-master-port-P8-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§5–§6), `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`,
`.../service/AGENTS.md`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** — по десяти пунктам чек-листа §1.
Блокирующих дефектов нет. Вне JVM непроверяемых аспектов семь (§3). Независимый прогон тестов
повторён: `BUILD SUCCESSFUL in 51s`, `exit 0`, `28 actionable tasks: 28 executed`; XML перезаписаны
`12/26/2026 07:43:37` и пересчитаны — **52 файла, tests=280, failures=0, errors=0, skipped=1**, как
заявлено в отчёте 18. Замечания (§2) — книжные неточности отчёта 18, UX-ограничения и предсуществующий
техдолг; ни одно не требует правки кода P9 для закрытия этапа. Хвосты P3, заявленные закрытыми
(хук `ensureSmartPoolRulesFor`, чистка устаревших пулов, R1 — происхождение пула), подтверждаются кодом
и тестами.

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы и объёмы по отчёту | **ПОДТВЕРЖДЕНО** | Размеры/строки новых файлов совпали с отчётом 18: `AutoGroupRulesPlan.kt` 5809 Б / 126, `AutoGroupRulesViewModel.kt` 11072 / 250, `AutoGroupRulesScreen.kt` 13222 / 335, `AutoGroupRulesActivity.kt` 2006 / 46 — все `??` в `git status --short`. `git diff --numstat` (накопительно за порт): `AndroidManifest.xml` **23/0** (P9-часть — ровно **+3**: `<activity android:name=".ui.subscription.AutoGroupRulesActivity" …>` `:146-149`; +16 разрешений Nearby из P1, +1 P8-activity), `ProfileItem.kt` **4/1**, `AngSubscriptionUpdater.kt` **17/0**, `GistSyncManager.kt` **7/0**, `SubEditActivity.kt` **38/0**, `values/strings.xml` **86/0**, `values-ru/strings.xml` **88/0**. Ключей P9 в диффе строк: **24** в EN и **24** в RU (`Select-String 'auto_group'` по добавленным строкам). `@Test`: `AutoGroupRulesPlanTest` 13, `AutoGroupRulesViewModelTest` 14, `GistAutoRulePoolProvenanceTest` 9 — ровно как заявлено. Оговорка: `GistAutoRuleProvider.kt` (20674 Б / 442, mtime 07:10:51) **untracked** (создан в P3, коммитов нет) — его P9-дельта не диффается; заявленные функции в нём есть (п.5–6). |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|Binding\|DIAG'` по 12 файлам P9 (9 main + 3 тестовых) → **0 совпадений**. `Test-Path app/src/main/res/layout` → **False**. `Get-ChildItem -Recurse -Filter '*AutoGroupRecycler*'` → **0** (адаптер не переносился). Сохранённые в `master` XML-экраны не переносились: в диффе манифеста только `<activity>` без ссылки на layout. |
| 3 | Правила `ui/AGENTS.md` | **ПОДТВЕРЖДЕНО** | `AutoGroupRulesActivity.kt:20 class AutoGroupRulesActivity : BaseComponentActivity()`, `:25 override fun ScreenContent()`; `viewModel: AutoGroupRulesViewModel by viewModels()` (`:22`), `viewModel.load(subId)` в `onCreate` (`:26-29`). Состояние: `AutoGroupRulesViewModel.kt:99-100` `MutableStateFlow` → `asStateFlow()`; `AutoGroupRulesActivity.kt:29 val state by viewModel.state.collectAsStateWithLifecycle()` (`import androidx.lifecycle.compose.collectAsStateWithLifecycle`, `:8`). Идентичность по домену: `AutoGroupRulesScreen.kt:166 key(rule.id)`; `RuleEditor.ruleId` (`VM:58-62`); `upsert`/`remove`/`findById` — по `id` (`Plan:97-108`); порядок списка нигде не адресует правило (клик — `onEditRule(rule.id)`, `Screen:168`). Composable без IO/MMKV: греп `MmkvManager\|Dispatchers\|GistAutoRuleProvider\|SmartPoolManager\|SettingsManager` по `AutoGroupRulesScreen.kt` → **0**; suspend-действия VM — `withContext(Dispatchers.IO)` (`VM:165/195/224`), экран только зовёт колбэки, запуск — `lifecycleScope.launch` (`Activity:38-41`). Тексты — `stringResource` (все подписи/ошибки/диалог), тосты — `Context.getString`/ресурсы в `LaunchedEffect` (`Screen:71-81`); иконки с действием имеют локализованный `contentDescription` (`acc_add_auto_group_rule`, `acc_save`). Форма: `.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding().verticalScroll(...)` (`Screen:126-131`), список: `padding(innerPadding)` + `NavigationBarsSpacer()` (`Screen:163`, `:192`). `rememberSaveable` — единственный, для транзиентного `showDeleteConfirm` (`Screen:244`); поля формы живут в `RuleEditor`/VM, не в Composable. |
| 4 | Хуки и инварианты | **ПОДТВЕРЖДЕНО** | `AngSubscriptionUpdater.kt:92 ensureAutoGroupPools(it.guid, it.subscription)` — **после** `MmkvManager.encodeSubscription` (`:91`), в ветке успешного разбора; приватный метод `:142-146`: ранний выход при отсутствии правил и Gist (`:143`), затем `runCatching { GistAutoRuleProvider.ensureSmartPoolRulesFor(subId) }.onFailure { LogUtil.w(…) }`. **Новых корутин/scope/`GlobalScope` нет** — обычный вызов функции; `service/AGENTS.md` («каждая новая корутина — дочерняя…») не задействован. Поток обновления подписки не изменён: при отсутствии правил/Gist функция выходит на `:143` до провайдера; ошибка провайдера ловится на `:145-146` и не меняет `SubscriptionUpdateResult` (`:93`). Диспетчеры вызывающих подтверждены чтением: `SubscriptionUpdateService.kt:36-37 serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)` → `:130`; `SmartPoolSubAutoUpdater.kt:19 CoroutineScope(SupervisorJob() + Dispatchers.IO)` → `:63`; `SubscriptionsViewModel.kt:104-105 withContext(Dispatchers.IO)`; `MainActionHandler.kt:27 withContext(ioDispatcher)` при `MainViewModel.kt:34 ioDispatcher = Dispatchers.IO` → `MainServerOperations.kt:18-25`. Главный поток не задействован. |
| 5 | R1 (происхождение пулов) | **ПОДТВЕРЖДЕНО** | `dto/entities/ProfileItem.kt:79 var smartPoolRuleId: String? = null`, обнуляется в `duplicateIdentity()` (`:115`) — `+4/−1` ровно. Маркер ставится в `GistAutoRuleProvider.kt:165 profile.smartPoolRuleId = rule.id.trim().ifEmpty { base?.smartPoolRuleId }`. Идентичность — по маркеру: `planPoolProfiles` `:201 owned = existingPools.firstOrNull { it.second.smartPoolRuleId == ruleId }`; `byRemarks` используется **только** для legacy-правила без id и только к пулу без маркера (`:204 ruleId.isEmpty() -> byRemarks?.takeIf { it.second.smartPoolRuleId.isNullOrBlank() }`). Тихая перезапись снята: при совпадении `remarks` с чужим/ручным пулом правило **пропускается** с `LogUtil.w` «remarks already used by a pool that is not its own» (`:205-213`) — не перезапись. Обратная сторона подтверждена для второго источника: `GistSyncManager.kt:77-83` пропускает глобальное правило, если пул с такими `remarks` имеет непустой `smartPoolRuleId` (`LogUtil.w` «the pool profile belongs to a subscription auto rule»). Стабильность id: `stabilizeRuleIds` `:249-257` держит id Gist-правила по `remarks`+`regex`, иначе каждый fetch давал бы новые пулы/сирот. P3-паритет сохранён: `GistAutoRuleProviderTest` **17/17** в XML. Обратная сторона коллизии имён — §2 п.4. |
| 6 | Чистка устаревших пулов | **ПОДТВЕРЖДЕНО** | `GistAutoRuleProvider.stalePoolGuids` `:226-245`: пустой `targetSubId` → `emptyList()` (`:231`); отбор требует одновременно `configType == SMART_POOL`, `!smartPoolRuleId.isNullOrBlank()` (`:237`), `smartPoolRuleId !in keptRuleIds` (`:238`) и `smartPoolTargetSubId == targetSubId` (`:239`). Ручной пул (маркера нет) не попадает **никогда**; пул другой подписи — тоже. Применение: `:346-348 stale.forEach { MmkvManager.removeServer(it) }` + лог `planned/stale removed`. Пустой набор правил: `:326-329 gistConfigured = !subItem.autoGroupGistUrl.isNullOrBlank(); resolvedTrustworthy = !gistConfigured || resolution.cacheJson != null || resolution.fromCache; if (rules.isEmpty() && !resolvedTrustworthy) return 0` — при неудачном fetch без кэша ничего не удаляется. Тест `GistAutoRulePoolProvenanceTest.stalePoolsAreTheRulePoolsOfTheSubscriptionWhoseRuleIsGone` (`:150-170`): при `rules=[]`, `sub-a` → `["g1","g2"]`, ручной `g3 (ruleId=null)` и чужая подпись `g4` не возвращаются; `targetSubId="  "` → пусто. |
| 7 | Сверка с `master` | **ПОДТВЕРЖДЕНО** | `master:ui/AutoGroupEditActivity.kt`: поля формы — `remarks` (`:95`), `regex` (`:96`), стратегия 0…3 (`:42`, `:97`), `interval` (`:98`), `tolerance` (`:99`) = 4 поля + стратегия; в clean-core то же: `AutoGroupRulesPlan.Draft(remarks, regex, type, interval, tolerance)` + `TYPE_OPTIONS = ["0","1","2","3"]` (`Plan:17-39`). Дефолты: master сохраняет `toDoubleOrNull() ?: 50.0` (`:99`), `interval ?: null` (`:98`), а `AutoOutboundBuilder:125-126` применяет `rule.tolerance ?: 50.0` и `rule.interval ?: "3m"` ↔ clean-core `DEFAULT_TOLERANCE = 50.0`, `DEFAULT_INTERVAL = "3m"` (`AutoGroupRule.kt:21-22`, `buildPoolProfile:162-163`) — совпадает. Валидация **строже** master: master проверяет только пустые remarks (`:101-104`) и regex (`:105-108`), tolerance-мусор молча становится 50.0; clean-core `AutoGroupRulesPlan.errorsOf` (`Plan:66-77`) добавляет некомпилируемый regex (`AutoGroupMatcher.compileFilter(regex) == null`) и нечисловой tolerance — заявленное отклонение §6.2 отчёта 18 подтверждается кодом. CRUD: master — `subItem.autoGroupRules.add(AutoGroupRule(id = Utils.getUuid(), …))` (`:112-114`), правка — `find { it.id == ruleId }` (`:116-123`), удаление — `removeAll { it.id == ruleId }` (`:138`), после save/delete — `AutoOutboundBuilder.ensurePolicyGroups(subId)` (`:127`, `:140`); clean-core — `upsert`/`remove`/`findById` по `id` и `repository.ensurePools(subId)` после save/delete (`VM:180`, `:205`) — паритет. Превью: master фильтрует `configType != POLICYGROUP && != CUSTOM` (`:34`) и матчит `Regex(IGNORE_CASE)` с substring-fallback (`:77-88`) ↔ `AutoGroupMatcher.getFilteredRoutingProxies` (`AutoGroupMatcher:78-95`): исключает `SMART_POOL`/`CUSTOM` (`:44-48`), расширяет `{flag}`/`{flag:XX}` (`compileFilter:54-57`), тот же substring-fallback при некомпилируемом шаблоне (`:64-67`); битый regex даёт `Preview(regexInvalid = true)` вместо master-строки «Invalid Regex» (`:79-82`). Отклонения §6 отчёта 18 (один Compose-экран вместо списка+формы, удаление кнопкой вместо `del_config`, добавление иконкой топбара вместо FAB, вход только у сохранённой подписки, `blocklistGistUrl` не добавлен) подтверждаются `git diff` и кодом; `SmartPoolMatchedList` не менялся (`git status` по нему чист). |
| 8 | Тесты (XML) | **ПОДТВЕРЖДЕНО** | `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/`: **52 файла**, сумма **tests=280, failures=0, errors=0, skipped=1** (`com.v2ray.ang.smartpool.SmartSubOnlineIntegrationTest`, предсуществующий skip). Новые наборы: `ui.subscription.AutoGroupRulesPlanTest` **13/0/0/0**, `ui.subscription.AutoGroupRulesViewModelTest` **14/0/0/0**, `smartpool.gist.GistAutoRulePoolProvenanceTest` **9/0/0/0** — 36 итого. `smartpool.gist.GistAutoRuleProviderTest` **17/0/0/0** без изменений. `@Test`-аннотаций в файлах ровно 13/14/9/17. Существующие тесты P9 не правил: `git diff --stat -- V2rayNG/app/src/test` → изменены 3 файла (227 вставок), и греп `AutoGroup\|autoGroup` по их диффу → **0 строк** (`UtilsTest` — P1 base64, `SubscriptionMimicryTest` — P4, `SettingsViewModelTest` — P6); новые тестовые файлы — только `??` (untracked). |
| 9 | Перепроверка прогона | **ПОДТВЕРЖДЕНО** | Независимый прогон из `E:\v2rayNG\V2rayNG` с `$env:ANDROID_HOME='E:\Android\Sdk'`: `.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.*" --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain` → **`BUILD SUCCESSFUL in 51s`**, `exit 0`, `28 actionable tasks: 28 executed` (фоновая задача, 52 с). XML перезаписаны `12/26/2026 07:43:37`; пересчёт: 52 файла / 280 / 0 / 0 / 1 — совпало с состоянием до прогона (`07:27:39`). Свежесть до прогона: последняя правка исходников `07:26:47` (`AutoGroupRulesViewModelTest.kt`), т.е. прогон этапа 2 шёл **после** всех правок. |
| 10 | Чистота | **ПОДТВЕРЖДЕНО** | `Test-Path E:\v2rayNG\tmp-agents` до моего журнала → **False**. `docs/reports/` содержит 18 файлов 01–18 (`01-master-port-recon.md` … `18-master-port-P9.md`). Меток `DIAG` в файлах P9 → 0 (п.2; греп общий). `git status --short` до и после приёмки: 70 записей, состав тот же; единственные мои следы — рабочий журнал `tmp-agents/` (удалён) и этот отчёт внутри уже untracked `docs/`.

## 2. Дефекты и замечания (по приоритету)

**Блокирующих дефектов нет.** Ниже — замечания; ни одно не требует правки кода P9 для закрытия этапа.

### P2 — UX/поведение

1. **Черновик формы теряется при пересоздании Activity.** `AutoGroupRulesActivity.kt:26-29` вызывает
   `viewModel.load(subId)` в `onCreate` **безусловно**, а `AutoGroupRulesViewModel.load` (`:103-110`)
   пересоздаёт состояние целиком (`_state.value = AutoGroupRulesState(subId, rules)`) → открытый
   `editor` и набранный текст пропадают при повороте/смене конфигурации. Соседний экран того же
   порта это уже учитывает: `NearbySharingActivity.kt:62-64 if (savedInstanceState == null) viewModel.reset()`.
   Поведение совпадает с `master` (там поля тоже перечитывались из MMKV в `onCreate`), но
   `ui/AGENTS.md` §Validation mapping требует для recreation проверку «по доменному ID» — сейчас она
   даст пустую форму. Кандидат в P10: guard `savedInstanceState == null` (или `load` только при
   отсутствии загруженного `subId`).
2. **Коллизия имён «ручной/глобальный пул ↔ правило» молчалива для пользователя.**
   `planPoolProfiles:205-213` пропускает правило (в лог — `LogUtil.w`), если `remarks` уже занят пулом
   без своего маркера; зеркально `GistSyncManager.kt:77-83` пропускает глобальное правило, если пул
   занят правилом подписки. При этом `saveDraft` рапортует `RuleSaved` (`VM:186`), а пул не появляется
   и в списке правил всё выглядит сохранённым. Это осознанный выбор в пользу «не перезаписывать
   ручное» (§6.4 отчёта 18) и он лучше прежней тихой перезаписи P3, но пользователю стоит показать
   предупреждение (строка вида «имя занято другим пулом») — иначе диагностика только в logcat.

### P3 — книжные неточности отчёта 18 (документ, не код)

3. **`SubEditActivity.kt (+38/−0)` отнесено целиком к P9 (§0, §1.5).** Дифф накопительный: из 38
   добавленных строк к авто-группам относятся **24** (`import Intent`, `onManageAutoGroups` в
   Activity/сигнатуре/форме, `autoGroupGistUrl` + его запись в `buildSubItem`), остальные ~14 —
   из P4 (мимикрия: `viewModel`, `mimicryPresets`, `onSave/onDeleteMimicryPreset`). В §5 отчёта 18
   приведены верные накопительные числа; неточность только в атрибуции P9.
4. **`GistAutoRuleProvider.kt` в списке «изменённых» (§0, §2.1).** Файл **untracked** с P3 (в ветке
   нет коммитов порта), поэтому его P9-дельта не проверяема диффом — только чтением: `smartPoolRuleId`
   в `buildPoolProfile:165`, `owned`-идентичность и guard в `planPoolProfiles:201-213`,
   `stalePoolGuids:226-245`, `stabilizeRuleIds:249-257`, `resolvedTrustworthy:326-329` на месте.
5. **`AndroidManifest.xml (+3)` (§0) против `+23` (§5).** Оба числа верны в своих рамках (+3 — P9,
   +23 — накопительно), но в §0 не оговорено, как в 16-м отчёте; для P10 нужна одна методика.

### P3 — техдолг и покрытие

6. **Переиспользованный `SmartPoolMatchedList` приносит в экран правил нелокализованный текст и
   фиксированную светлую палитру.** `ui/server/SmartPoolMatchedList.kt:51` (`"Matched Proxies: … | Int: … | Tol: …"`)
   и `:62` (`"Нет подходящих узлов по текущему фильтру"`) — строки в коде; `:38-40`
   (`Color(0xFFFBECE1)`, `0xFFE9CDB7`, `0xFF2E221B`) — не из темы. Файл не менялся (проверено
   `git status`), компонент общий с `ServerSmartPoolActivity`, поэтому это не дефект P9, но на экране
   правил в русской локали и тёмной теме он выглядит чужеродно; `ui/AGENTS.md` требует для правок
   такого компонента рендер-проверок в темах/динамическом цвете — правок не было, но и проверок тоже.
7. **Вложенный `LazyColumn` держится на `heightIn`.** `SmartPoolMatchedList.kt:69`
   `LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp))` вложен в `verticalScroll`-колонку
   формы (`Screen:126-131`). Краша «infinity maximum height» нет именно из-за `heightIn`;
   снятие ограничения при будущей правке компонента уронит редактор — стоит комментарий/тест-заметка.
8. **`placeholder = "^(?=.*{flag:RU}).+$"` (`Screen:280`)** — видимый текст не через `stringResource`.
   Это regex-пример, а не переводимая фраза, но формально правило `ui/AGENTS.md` о текстах в
   Composable задето; тот же приём уже есть в соседних формах — на усмотрение P10.
9. **`load()` в VM читает и (при правилах без id) пишет MMKV синхронно в потоке вызывающего** —
   т.е. в main из `onCreate` (`VM:103-110` → `MmkvAutoGroupRulesRepository.loadRules/saveRules`).
   Согласуется с конвенцией проекта (`SubEditActivity.kt:68`, `ServerSmartPoolActivity.kt:34` читают
   MMKV в `onCreate`), MMKV — mmap, а не файловый IO; замечание на будущее, если `load` подрастёт
   (сейчас это N+1 `decodeServerConfig` по всем узлам подписки).
10. **Дефолт интервала «5m» для least-load из master-превью не воспроизведён.** В
    `master:AutoGroupEditActivity.kt:65` превью подписывало пустой интервал как `5m` для стратегии 1,
    а сохранялось всё равно `null` → `AutoOutboundBuilder:126 rule.interval ?: "3m"`. Clean-core везде
    показывает и пишет `3m` (`AutoGroupRule.DEFAULT_INTERVAL`) — **паритет по фактическому
    поведению**, отличие только в подсказке превью; отмечено, чтобы не считалось регрессом.

### Хвосты — осознанные отклонения (не дефекты)

11. Один Compose-экран вместо `AutoGroupListActivity` + `AutoGroupEditActivity` (RecyclerView + XML),
    добавление — иконка топбара (в master FAB), удаление — кнопка в форме (в master `del_config`),
    вход — только у сохранённой подписки, `blocklistGistUrl` в UI не добавлен и `syncBlocklist` не
    подключён (хвост P3-R5) — всё это §6 отчёта 18, подтверждается кодом/диффом.
12. Legacy-правила без id по-прежнему опознают свой пул по `remarks` (`planPoolProfiles:204`) —
    бэкенд для правил, созданных до P9/из старых данных и для зелёного P3-теста; тихой перезаписи
    чужого пула нет (только пул **без** маркера).

**Гигиена приёмки:** серверов и watcher'ов не поднимал, коммитов и правок кода не делал; единственное
изменение рабочего дерева — этот отчёт. `E:\v2rayNG\tmp-agents\worklog-19.md` и опустевшая папка
`tmp-agents` удалены; метки `DIAG19-1…6` существовали только в журнале и удалены вместе с ним (в
файлах проекта меток `DIAG` нет — §1 п.2).

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Compose-рантайм экрана — НЕ ПРОВЕРЕНО.** Рендер списка/формы, светлая/тёмная тема и
   динамический цвет, поворот и потеря черновика (§2 п.1), IME/`imePadding`, фокус/TalkBack/D-pad,
   русская локаль, `AppTopBar` с действиями и `isLoading` — на устройстве/эмуляторе не открывалось.
   Не проверено также, как выглядит карточка `SmartPoolMatchedList` в тёмной теме (§2 п.6).
2. **Реальный MMKV — НЕ ПРОВЕРЕНО.** Сохранение/удаление правила, выдача uuid при `load`, запись
   `autoGroupGistUrl`, чтение старых записей без `smartPoolRuleId`, фактическое удаление stale-пулов
   `MmkvManager.removeServer` — только JVM-логика (`FakeRepository`) и чистые функции провайдера.
3. **Настоящий Gist (сеть) — НЕ ПРОВЕРЕНО.** `fetchGistContent`, поведение `resolveRules` при
   неудачном fetch без кэша, `stabilizeRuleIds` на реальном payload, `cacheJson` → `lastGistRulesJson`
   — по коду и тестам с подставным `fetch`/кэшем, не на сети.
4. **Хук в потоке обновления подписки — НЕ ПРОВЕРЕНО.** `ensureAutoGroupPools` в
   `SubscriptionUpdateService`/`SmartPoolSubAutoUpdater` не исполнялся; вывод «не main-поток» и
   «сбой правил не ломает обновление» сделан чтением диспетчеров и `runCatching` (§1 п.4), не тестом.
5. **Проход при пустых правилах на реальном хранилище — НЕ ПРОВЕРЕНО.** Условие
   `rules.isEmpty() && !resolvedTrustworthy → return 0` (`:327-329`) подтверждено чтением и P3-тестом
   `testEntryPointsAreSafeWithoutStorage`; сценарий «последнее правило удалено, подпись с Gist, fetch
   упал» на живых данных не воспроизводился.
6. **Гонка «глобальный Gist ↔ правило подписки» — НЕ ПРОВЕРЕНО.** Guard в `GistSyncManager.kt:77-83`
   проверен чтением; JVM-теста на `syncRulesToSmartPool` не было и раньше, реальная гонка не
   воспроизводилась.
7. **Полный прогон, сборка и линт — НЕ ПРОВЕРЕНО (шаг P10):** `:app:testFdroidDebugUnitTest` без
   фильтров (каталог `test-results` — 52 XML только по фильтру `ui.*`+`smartpool.*`+`handler.*`, наборы
   `dto.*`, `util.*`, `service.*`, `core.*` в этих числах не видны), `:app:assembleFdroidDebug`,
   `:app:lintFdroidDebug` (читать отчёт, `abortOnError = false`), обновление `docs/HANDOFF.md`.

## 4. Рекомендация

**P9 можно считать закрытым.** Все десять пунктов чек-листа подтверждены доказательствами: файлы и
объёмы совпали, запреты заказчика соблюдены (0 совпадений, `res/layout` отсутствует, адаптер не
переносился), правила `ui/AGENTS.md` выполнены, хук — обычный вызов без новых корутин на IO-диспетчере
вызывающего, R1 закрыт явным маркером `smartPoolRuleId` с guard'ами в обе стороны, чистка
`stalePoolGuids` не трогает ручные пулы и чужие подписи, CRUD/валидация/превью сверены с `master`,
тесты зелёные — включая **независимо повторённый** прогон (`BUILD SUCCESSFUL in 51s`, 52 файла / 280 /
0 / 0 / 1, новые наборы 13/14/9, `GistAutoRuleProviderTest` 17/17 без правок).

Хвосты и кому они адресованы:

- **До P10 (дёшево, по желанию):** guard `savedInstanceState == null` в `AutoGroupRulesActivity.onCreate`
  (§2 п.1); предупреждение пользователю при коллизии имён «пул ↔ правило» (§2 п.2); комментарий про
  `heightIn(max = 280.dp)` в `SmartPoolMatchedList` (§2 п.7); привести атрибуцию `SubEditActivity.kt`
  и `GistAutoRuleProvider.kt` в отчёте 18 к факту (§2 пп.3–5).
- **До P10 (по плану 01 §6/§7):** полный `:app:testFdroidDebugUnitTest` без фильтров,
  `:app:assembleFdroidDebug`, `:app:lintFdroidDebug` с чтением отчёта, обновление `docs/HANDOFF.md`.
- **Вне JVM, переносится как `НЕ ПРОВЕРЕНО` P9:** Compose-рантайм редактора (темы, IME, TalkBack,
  ru-локаль, поворот), реальный MMKV, настоящий Gist, хук в сервисе обновления, гонка двух источников
  правил (§3 пп.1–6).
- **Отдельная задача (не блокирует P9):** локализация и темизация `SmartPoolMatchedList`
  (общий компонент с `ServerSmartPoolActivity`, трогать в P10 отдельным шагом — §2 п.6).
