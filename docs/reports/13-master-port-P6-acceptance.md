# 13. Приёмка P6 (Quick Tile: UI настроек в Compose)

Ветка `clean-core`, дерево `E:\v2rayNG`. Код не правился: только чтение, команды, отчёт и временный
журнал `tmp-agents/worklog-13.md` (удалён). Проверялось заявленное в `docs/reports/12-master-port-P6.md`
против `docs/reports/01-master-port-recon.md` (§4 п.2, §6 пункт **P6**, §7),
`docs/reports/11-master-port-P5-acceptance.md` (§4), `docs/reports/08/09` (P4), `docs/reports/10` (P5),
`AGENTS.md`, `docs/WORKFLOW.md` (§5–§6), `docs/HANDOFF.md` и
`V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`.

## 0. Вердикт (10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО)

**P6 принят.** Все 10 пунктов чек-листа — `ПОДТВЕРЖДЕНО`, блокирующих дефектов нет; заявленные объёмы,
запреты, локализация и числа тестов совпали с фактом. Прогон перепроверен независимо:
`exit 0`, `BUILD SUCCESSFUL in 51s`, `28 actionable tasks: 28 executed`, XML (mtime `12/26/2026 04:52:12`
— мой прогон) дают **42 набора / tests=183 / failures=0 / errors=0 / skipped=1**, а без
`ui.settings.*` — **40 / 163 / 0 / 0 / 1** (база P5 не поехала). Шесть замечаний (R1–R6) —
не блокирующие, часть из них унаследована от master/предыдущих кусков и уже описана в §4 отчёта 12;
хвосты вынесены в P10.

## 1. Таблица пунктов чек-листа

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы и объёмы по отчёту | **ПОДТВЕРЖДЕНО** | `git diff --numstat`: `SettingsUiGroups.kt` **123/3**, `SettingsViewModel.kt` **91/0**, `SettingsActivity.kt` **27/1**, `res/values/arrays.xml` **7/3**, `res/values/strings.xml` **26/0**, `res/values-ru/strings.xml` **28/0**, `test/.../SettingsViewModelTest.kt` **78/0** (5 `@Test` = 1 старый + 4 новых). Новые: `ui/settings/QuickTileSettingsPlan.kt` **5069 Б**, `test/.../QuickTileSettingsPlanTest.kt` **11069 Б** (`git status --short` — `??`, размеры совпали с §3.4 отчёта 12). `AppConfig.kt` в P6 не тронут: его `+11/−0` — это блок `PREF_QS_TILE_*`/`QS_TILE_RESERVED_ID` из P1 (`AppConfig.kt:72–82`), новых констант нет |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|Binding\|DIAG'` по 6 файлам P6 (`QuickTileSettingsPlan.kt`, `SettingsViewModel.kt`, `SettingsUiGroups.kt`, `SettingsActivity.kt`, `QuickTileSettingsPlanTest.kt`, `SettingsViewModelTest.kt`) → **0** строк. `Test-Path V2rayNG\app\src\main\res\layout` → **False**. В `git status --short` нет ни одного нового `res/*.xml`; изменены только `arrays.xml` и два `strings.xml`, новых XML-экранов нет. UI — Compose + Material 3 (`Button`, `SettingsEditItem`, `SettingsSwitchItem`), `BaseComponentActivity` сохранён, RecyclerView/`*Binding` не появлялись |
| 3 | Чистота планировщика | **ПОДТВЕРЖДЕНО** | `QuickTileSettingsPlan.kt`: `^import android\.\|MmkvManager\|SettingsManager` → **0**; импорты (строки 3–6) — только `AppConfig`, `dto.entities.ProfileItem`, `service.QuickTileAutoUpdatePolicy`, `service.QuickTileResolver`. Объект `QuickTileSettingsPlan` (13–19) содержит три чистые функции (`visibility` 52–67, `plan` 81–103, `storedValue` 111–114) и три data-класса |
| 4 | Правила `ui/AGENTS.md` | **ПОДТВЕРЖДЕНО** (с замечаниями R1, R5) | **VM/StateFlow:** `SettingsViewModel.kt:25–34` — `MutableStateFlow` + `.asStateFlow()`; экран собирает `collectAsStateWithLifecycle()` (`SettingsActivity.kt:90–91`), результат применения — одноразовый `quickTileApplyResult` + `consumeQuickTileApplyResult()` в `LaunchedEffect` (`SettingsActivity.kt:102–112`). **Строки:** все подписи/описания/текст кнопки — `stringResource` (`SettingsUiGroups.kt:51,67,109,116,121,128,135,140,147,148,153,180`), тосты — ресурсные id (`toast_success`, `toast_invalid_update_interval`, оба уже были в дереве). **`contentDescription`:** иконок и иконочных кнопок в новом коде нет (`Icon\|painterResource\|contentDescription\|icon =` по `SettingsUiGroups.kt` → **0**), у `Button` доступное имя — его локализованный текст; `SettingsEditItem` вызывается без `icon`. **`rememberSaveable`** в новом коде не используется (**0** вхождений). **Бизнес-логика:** план/запись/`syncQsTile` — в VM (`SettingsViewModel.kt:55–104`), composable только рисует и зовёт колбэки; `QuickTileSettingsPlan.visibility(...)` — чистая функция. **Исключение (R1):** 7 полей держатся на `rememberMmkvString/Bool` (`SettingsUiGroups.kt:99–105`) — это существующий до P6 механизм того же файла (строки 40–45 в базе, `MmkvSettingsStorage.kt:27–49` пишет MMKV из `LaunchedEffect`), по букве `ui/AGENTS.md` composable не должен трогать `MmkvManager`; отклонение осознанное и описано в §4.6 отчёта 12, чужие группы не переписаны, новый код в тот же шаблон вписан |
| 5 | Локализация | **ПОДТВЕРЖДЕНО** (с замечанием R4) | Подсчёт по каждому ключу (`EN`/`RU` = вхождений объявления, `R.string`/`@string` = использований): 15 новых ключей — `qs_tile_mode_default/smart_pool/best_ping/regex/gist` (**EN=1, RU=1, `@string`=1** каждый, через `arrays.xml`) и `title_pref_qs_tile_regex/gist_url/rule_remarks/blocklist_url/interval/tolerance/auto_update`, `summary_pref_qs_tile_auto_update`, `title_pref_qs_tile_auto_update_interval`, `action_qs_tile_apply` (**EN=1, RU=1, `R.string`=1** каждый). Плюс 2 существовавших только в EN ключа локализованы в RU (`title_pref_qs_tile_mode`, `title_pref_qs_tile_target_smartpool`; **EN=1, RU=1, `R.string`=1**). Итого RU 17 = 15 + 2 — совпадает с `+28` (17 + 11 `mimicry_*` из P4). Лишних/неиспользуемых нет. `qs_tile_val_hint`/`qs_tile_config_desc` — **0 вхождений** в `app/src` (осознанно, §4.2 отчёта 12): по плану 01 §6 P6 они назывались, но задание «каждый ключ используется» с ними несовместимо (`SettingsEditItem` не имеет hint, у строки-описания нет слота); функциональная цель плана — поля режимов 3/4 видны и сохраняются — выполнена (`SettingsUiGroups.kt:107–158`) |
| 6 | Поведение режимов 3/4 | **ПОДТВЕРЖДЕНО** | **Видимость:** `QuickTileSettingsPlan.visibility` (52–67): `1` → выбор Smart Pool; `3` → regex + блок-лист + интервал/допуск; `4` → Gist URL + имя правила + блок-лист + интервал/допуск + авто-обновление с интервалом; `0`/`2`/неизвестный → ничего. В composable — те же условия (`SettingsUiGroups.kt:98, 107–157`), литерал `qsTileMode == "1"` заменён на `visibility(...).smartPoolTarget` (`:53`). **Применить:** `SettingsViewModel.applyQuickTileSettings` (65–104) = `planQuickTileSettings` (55–57) → при `!plan.valid` ничего не пишется и возвращается `INVALID_AUTO_UPDATE_INTERVAL` (66–70); иначе записи `PREF_QS_TILE_MODE` (74), `_TARGET_GUID` (75), `_VAL` через `storedValue` (76–79), `_AUTO_UPDATE` (80), `_AUTO_UPDATE_INTERVAL` (81–84), интервал/допуск только при `visibility.intervalTolerance` (86–87), блок-лист и чистка `_BLOCKLIST_JSON` при пустом URL (90–94), Gist URL/имя правила при `visibility.gist` (96–99), затем запись пула `plan.pool?.let { MmkvManager.encodeServerConfig(guid, profile) }` (100) и `SubscriptionUpdater.syncQsTile(getApplication())` (102). Пул строит только `QuickTileResolver.planGlobalPool` (`QuickTileSettingsPlan.kt:100` → `QuickTileResolver.kt:83–95`), второго планировщика нет. **Интервал как `Long`:** `plan.autoUpdateIntervalMinutes` — `Long`, вызывается перегрузка `encodeSettings(key, Long)` (`MmkvManager.kt:240`); потребитель читает `decodeSettingsLong(AppConfig.PREF_QS_TILE_AUTO_UPDATE_INTERVAL, DEFAULT_INTERVAL_MINUTES)` (`SubscriptionUpdater.kt:76–78`) — строка туда не пишется (отклонение §4.4 подтверждено). Интервал/допуск пула, наоборот, `String` и читаются как `String` (`QSTileService.kt:112–119`) — согласовано |
| 7 | Отклонения §4 отчёта 12 | **ПОДТВЕРЖДЕНО** (с замечаниями R1–R6) | **4.1** — `arrays.xml:204–212`: 5 подписей через `@string/qs_tile_mode_*` (EN-текст прежний: `Last Selected Profile`, `Smart Pool (Auto Group)`, `Best Ping Server`, `Global Regex Match`, `Gist-Based Global Targeting`), `qs_tile_mode_values` дополнен `3`/`4` (`:217–221`), значения не сдвинуты. **4.2** — см. п.5 (приемлемо). **4.3** — экран не ходит в сеть; ввод имени правила/Gist URL → `syncQsTile` → P5-синхронизация; пока `PREF_QS_TILE_VAL` пуст, режим 4 честно уходит на фолбэк «лучший пинг» (`QuickTileResolver.kt:70`). **4.4** — подтверждено выше. **4.5** — кнопка «Применить настройки плитки» внутри QS-блока (`SettingsUiGroups.kt:159–181`), экран не закрывается — сознательно, плитка часть общих настроек. **4.6** — см. R1. **4.7** — VM передаёт `Snapshot` из полей формы (`QuickTileSettingsPlan.kt:88–96`), профили из `decodeAllServerList()/decodeServerConfig()` под гвардом `MmkvManager.isInitialized` (`SettingsViewModel.kt:108–111`). **4.8** — одна таблица видимости, покрыта тестом. **4.9** — при невалидном интервале ни одного `encodeSettings` до `return` нет. **4.10** — в `InputDialog` действительно нет `KeyboardOptions` (`Dialog.kt:129–165`), `keyboardNumber` не влияет |
| 8 | Тесты: наборы и числа | **ПОДТВЕРЖДЕНО** | Из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (до моего прогона, mtime `12/26/2026 04:36:37`): **42 файла, tests=183, failures=0, errors=0, skipped=1**. Наборы: `ui.settings.QuickTileSettingsPlanTest` **15/0/0/0**, `ui.settings.SettingsViewModelTest` **5/0/0/0**, `service.QuickTileResolverTest` **14**, `service.QuickTileAutoUpdatePolicyTest` **7**, `smartpool.gist.GistAutoRuleProviderTest` **17** — всё как заявлено. Единственный `skipped` — прежний `SmartSubOnlineIntegrationTest` (живой сетевой). По `smartpool.*` + `service.*` без `ui.settings.*` — **40 файлов / 163 / 0 / 0 / 1** (сумма по XML; 183 − 15 − 5 = 163, 42 − 2 = 40) — регресса к базе P5 нет. `@Test` в исходниках: 15 / 5 / 14 / 7 / 17 — совпадает с XML |
| 9 | Перепроверка прогона | **ПОДТВЕРЖДЕНО** | `.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.settings.*" --tests "com.v2ray.ang.smartpool.*" --tests "com.v2ray.ang.service.*" --rerun-tasks --console=plain` (`$env:ANDROID_HOME='E:\Android\Sdk'`, из `E:\v2rayNG\V2rayNG`): **exit 0**, `BUILD SUCCESSFUL in 51s`, `28 actionable tasks: 28 executed`; `SettingsViewModelTest > applyQuickTileSettingsRejectsAnUnschedulableAutoUpdateInterval() PASSED`. XML после прогона (mtime `12/26/2026 04:52:12`, 42 файла): **42 / 183 / 0 / 0 / 1** и **40 / 163 / 0 / 0 / 1** |
| 10 | Чистота | **ПОДТВЕРЖДЕНО** | `tmp-agents` на старте приёмки **отсутствовала** (`tmp-agents ABSENT`; создана мной под журнал и удалена в конце). `docs/reports/` содержал `01`–`12` (12 файлов, все mtime до отчёта 12); `13` — этот отчёт. Меток `DIAG` в 6 файлах P6 → **0**. Состояние дерева после приёмки (`git status --short`): **47 строк — 27 `M` + 20 `??`** = те же 27/19, что были до приёмки, плюс один новый файл — этот отчёт (`docs/`); в `M`-части P6 принадлежат ровно 7 строк (п. 1), `AppConfig.kt`/`QSTileService.kt`/`SubscriptionUpdater.kt` — не из P6 |

## 2. Дефекты и замечания (приоритет)

| # | Приоритет | Место | Суть | Рекомендация |
|---|---|---|---|---|
| R1 | низкий (формальное отклонение от `ui/AGENTS.md`) | `SettingsUiGroups.kt:99–105` + `MmkvSettingsStorage.kt:27–49` | 7 полей QS держатся на `rememberMmkvString`/`rememberMmkvBool`, которые пишут MMKV из `LaunchedEffect` внутри composable; `ui/AGENTS.md`: «Composables must not mutate … `MmkvManager` directly». Это тот же приём, что уже был в файле до P6 (строки 40–45) и в `GistSettingsGroup`; бизнес-логика (план пула, `syncQsTile`, состояние интервала и результата) при этом в VM. Побочный эффект: правка любого QS-ключа шлёт `SettingsChangeManager.notifySettingChanged` → флаг перезапуска сервиса — как и для прочих настроек | Ничего в P6; если когда-то развязывать — отдельной задачей (перенести 7 полей в `SettingsViewModel` по образцу интервала, как в §4.4). В `HANDOFF.md` — строкой |
| R2 | низкий (UX/данные) | `SettingsViewModel.kt:80–84` | `PREF_QS_TILE_AUTO_UPDATE` и `PREF_QS_TILE_AUTO_UPDATE_INTERVAL` пишутся на любом режиме, а не только в 4. Сценарий: включил авто-обновление в режиме 4 с интервалом `5` (или оставил `5`), переключился на режим 3 (поле интервала скрыто) и нажал «Применить» → `plan.valid=false` (унаследованное от MMKV `autoUpdate=true` + текст `5` в VM), тост «Неверный интервал» покажет причину, но поле, которое надо исправить, не видно | Не блокирует (тост корректен, данные не пишутся). При желании: в режимах, где `visibility.autoUpdate == false`, писать `AUTO_UPDATE=false`/не валидировать интервал, либо показывать поле. P10 |
| R3 | низкий (покрытие) | `SettingsViewModel.kt:65–104` | Success-ветка `applyQuickTileSettings` (результат `APPLIED`, записи `encodeSettings`, `encodeServerConfig`, `syncQsTile`) не исполняется ни одним JVM-тестом: `MmkvSettingsStorage(private val storage: MMKV)` без гварда `isInitialized` (`MmkvSettingsStorage.kt:14–22`, `MmkvManager.kt:42,48`), на JVM упадёт по инфраструктуре. `ui/AGENTS.md` §Validation mapping требует тест на «every success … branch». Тестом закрыты ветка отказа и чистая часть (`plan`, 15 кейсов) | Не блокирует: чистая логика покрыта, обоснование в §5.4 отчёта 12. Хвост до P10: либо тонкая обёртка хранилища с фейком, либо принять как есть и зафиксировать в `HANDOFF.md` |
| R4 | информационное (план vs отчёт) | `res/values/strings.xml`, `values-ru/strings.xml` | `qs_tile_val_hint` и `qs_tile_config_desc` из плана 01 §6 P6 не заведены (§4.2 отчёта 12): их некуда использовать (`SettingsEditItem` без hint, у группы нет строки-описания), а задание требует «каждый ключ используется». Замена — реальные подписи полей и `summary_pref_qs_tile_auto_update` | Принять; поправку к плану отразить в `HANDOFF.md` (P10) |
| R5 | информационное (IME, унаследовано) | `SettingsActivity.kt:122`, `Dialog.kt:129–165` | Экран — `Column` c `verticalScroll` без `imePadding()`/`consumeWindowInsets`; ввод идёт через общий `InputDialog` (`AlertDialog` с `Column` без скролла и без `imePadding`). Правило `ui/AGENTS.md` §Interaction про IME формально не выполнено — но оно не выполнено и до P6, сам P6 ввёл только новые `SettingsEditItem`, тот же механизм | Не регресс P6; device-проверка IME/фокуса — хвост (см. §3). Массовая правка `InputDialog` — вне P6 |
| R6 | информационное (UX режима 4) | `QuickTileResolver.kt:70`, `GistAutoRuleProvider.kt:312–323` | В режиме 4 нет выбора правила из Gist / кнопки Fetch / превью совпавших (в master это было на экране, §4.3 отчёта 12). Пользователь вводит имя правила и Gist URL руками; при неверном имени `PREF_QS_TILE_VAL` останется пустым, и плитка молча уйдёт на фолбэк «лучший пинг». Приемлемо: сеть из экрана настроек не ходит, загрузка уже в P5 (`syncQuickTileGists`), кнопка «Применить» ставит задачу | Принять как осознанное отклонение; в `HANDOFF.md` — строкой «режим 4: правило вводится вручную, синхронизация по кнопке „Применить“» (P10) или отдельная задача на выбор правила (после P9, где появится экран авто-групп) |

## 3. Что НЕ ПРОВЕРЕНО и почему

Устройство/эмулятор в рамках приёмки не поднимались (`adb`/`make install` не запускались), поэтому
ничего из `ui/AGENTS.md` §Validation mapping, требующего рендера/взаимодействия, не проверено:

1. **Compose-часть в рантайме:** отображение полей по режимам 0…4 на реальном экране, диалоги ввода
   (`SettingsEditItem` → `InputDialog`), переключатель авто-обновления, кнопка «Применить настройки
   плитки», тосты успеха и ошибки.
2. **Персистентность и пересоздание:** «изменить поле → закрыть и заново открыть настройки → значение на
   месте», выживание после перезапуска Activity/приложения (у `SettingsScreen` — `rememberSaveable` для
   раскрытия групп, у полей — MMKV/VM; `rememberSaveable` в новом коде нет, т.е. незавершённый ввод
   интервала в VM не сохраняется при пересоздании Activity — по правилу он и должен быть transient).
3. **Доступность:** семантика строк `SettingsEditItem`/`SettingsSwitchItem` и кнопки, порядок фокуса,
   TalkBack, активация с D-pad/Enter/Space (иконок в новом коде нет — проверка `contentDescription`
   свелась к их отсутствию).
4. **IME и прокрутка (R5):** открыть клавиатуру, пройти от первого поля до кнопки не потеряв ввод.
5. **Темы:** светлая/тёмная, динамический цвет.
6. **Русская локаль в рендере:** подписи режимов из `arrays.xml` через `@string` и новые ключи —
   проверены только по ресурсам (XML разбирается, ключи на месте), не на экране.
7. **Успешная ветка `applyQuickTileSettings` на JVM** (R3) — требует инициализированного MMKV и
   WorkManager; проверена только чтением кода.
8. **Живой MMKV-раундтрип и создание профиля `Global QS Target`** из экрана — в JVM
   `MmkvManager.isInitialized == false`; проверены `plan` (тесты) и `planGlobalPool` (P5-тесты).
9. **Связка «Применить → WorkManager → Gist-синхронизация → `PREF_QS_TILE_VAL` → плитка»** — сеть в P6
   не используется; живого Gist не было (остаётся `НЕ ПРОВЕРЕНО` из P5 §3.4).
10. **Сборка/линт:** `:app:assembleFdroidDebug` и `:app:lintFdroidDebug` не запускались (шаг P10);
    подтверждены только компиляция (по факту успешного прогона unit-тестов, `compileFdroidDebugKotlin`
    входит в цепочку) и unit-тесты по фильтру. Полный `:app:testFdroidDebugUnitTest` (без фильтров,
    вкл. `util.*`, `dto.*`, `core.*`, `handler.*`) не гонялся — как и в P5.

## 4. Рекомендация

**P6 можно считать закрытым**: 10 из 10 пунктов — `ПОДТВЕРЖДЕНО`, блокирующих дефектов нет, объёмы и
числа совпали с отчётом 12 и независимо подтверждены перепрогоном (`exit 0`, `BUILD SUCCESSFUL in 51s`,
28 задач). Правок кода по итогам приёмки не требуется, цикл «этап 1 по дефектам» не нужен.

Что оставить хвостами:

- **до P10:** device-валидация Compose-части (п. 1–6 §3) — без неё `ui/AGENTS.md` не позволяет называть
  UI-изменение проверенным в рантайме; `:app:assembleFdroidDebug` и `:app:lintFdroidDebug` с отчётом;
  полный прогон `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`; записать в `HANDOFF.md`
  отклонения R1/R2/R3/R4/R6 и поправку к плану 01 §6 P6 (ключи `qs_tile_val_hint`/`qs_tile_config_desc`),
  а также расхождение нумерации режимов 1/2 с `master` (R6 приёмки P5).
- **до P9/P10:** рантайм-потребителя у `PREF_QS_TILE_BLOCKLIST_JSON` по-прежнему нет (хвост P3 R5) —
  кэш блок-листа пишется UI и Gist-синхронизацией, но в правила маршрутизации не попадает.
- **по желанию (P10):** R2 (не писать авто-обновление в режимах, где оно скрыто) и R3 (JVM-тест
  success-ветки через обёртку хранилища); выбор правила Gist в UI режима 4 — отдельной задачей вместе с
  экраном авто-групп P9, если заказчик захочет паритет с `master`.

Гигиена приёмки: рабочий журнал `E:\v2rayNG\tmp-agents\worklog-13.md` и опустевшая папка `tmp-agents`
удалены после написания отчёта; меток `DIAG13-*` не создавалось (`DIAG` по файлам P6 → 0); правок кода,
коммитов и изменений дерева (кроме этого отчёта и каталогов `build/` от моего прогона тестов) не было;
фоновых серверов и watcher'ов не оставлял.
