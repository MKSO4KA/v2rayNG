# 20. P10 — финальная сборка, полный прогон тестов, линтер, документация

Дата: 26.12.2026. Ветка `clean-core` (`E:\v2rayNG`). P10 выполнял оркестратор (долгие Gradle-прогоны
не влезают в часовой лимит субагента; этап 2 — агенты, приёмка — отдельные агенты, отчёты 01–19).

## 0. Итог

| Проверка | Команда | Результат |
|---|---|---|
| полный прогон тестов | `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` | **66 наборов / tests=354 / failures=0 / errors=0 / skipped=1**, `BUILD SUCCESSFUL in 57s`, 28 задач |
| сборка APK | `:app:assembleFdroidDebug` | **`BUILD SUCCESSFUL in 9m 4s`**, 41 задача (19 executed, 22 up-to-date), 5 APK (4 ABI + universal) |
| линтер (первый прогон) | `:app:lintFdroidDebug` | `BUILD SUCCESSFUL in 5m 29s`, **3 errors / 296 warnings** — 3 ошибки в новом Compose-коде |
| линтер (после правки) | `:app:lintFdroidDebug` | `BUILD SUCCESSFUL in 2m 15s`, **0 errors / 296 warnings** |

Единственный `skipped` — `SmartSubOnlineIntegrationTest` (сетевой/живой, он был skipped и до переноса).

## 1. Три ошибки линта и их исправление

Правило `LocalContextGetResourceValueCall` (из `androidx.compose.ui`): чтение ресурсов через
`LocalContext.current` в composable не configuration-aware (строка не обновится при смене конфигурации).

```
AutoGroupRulesScreen.kt:80  context.toastSuccess(context.getString(R.string.auto_group_rules_recreated, message.count))
SubMimicrySection.kt:255    context.toastSuccess(context.getString(R.string.mimicry_preset_applied, MimicryPresets.label(preset)))
SubMimicrySection.kt:278    context.toastSuccess(context.getString(R.string.mimicry_preset_saved, name))
```

Исправление (минимальное, поведение то же): строка-шаблон берётся через `stringResource(...)` на этапе
композиции и форматируется `.format(...)`:

- `AutoGroupRulesScreen.kt` — `val recreatedTemplate = stringResource(R.string.auto_group_rules_recreated)`,
  в `LaunchedEffect` → `context.toastSuccess(recreatedTemplate.format(message.count))`;
- `SubMimicrySection.kt` — `val presetAppliedTemplate = stringResource(R.string.mimicry_preset_applied)` и
  `val presetSavedTemplate = stringResource(R.string.mimicry_preset_saved)` рядом с диалогами, в колбэках →
  `.format(MimicryPresets.label(preset))` / `.format(name)`.

`LocalResources.current` не использовался: в Compose UI 1.7.6 (AAR в Gradle-кэше) его ещё нет.
После правки: `:app:compileFdroidDebugKotlin` + `:app:lintFdroidDebug` — `BUILD SUCCESSFUL in 2m 15s`,
отчёт `app/build/reports/lint-results-fdroidDebug.txt` → **`0 errors, 296 warnings`**.
Единственное предупреждение компилятора в затронутых файлах — унаследованный `LocalClipboardManager` (был до переноса).

## 2. Предупреждения линта (296, не блокируют)

Верхние группы: `UnusedResources` 155, `Untranslatable` 91, `GradleDependency` 11, `PluralsCandidate` 7,
`NewerVersionAvailable` 6, `IconColors` 4, `PermissionImpliesUnsupportedHardware` 3, `UnusedAttribute` 2.
Это унаследованный фон проекта (строки без перевода, устаревшие версии зависимостей, неиспользуемые
ресурсы) плюс новые string-ключи, которые `UnusedResources` пока считает неиспользуемыми через `@string/`
в `arrays.xml`/data-binding-подобных ссылках. Линт отчитывается, а не падает (`abortOnError = false`,
`ExtraTranslation`/`MissingTranslation` отключены) — разбирать отдельной задачей.

Сравнение с базой: до переноса было `3 errors / 283 warnings` (все три ошибки — от `local.properties`,
устранены переносом путей в `msys.properties`); после переноса — `0 errors / 296 warnings`.

## 3. Документация

- `AGENTS.md` — корневой гайд: ветки, карта доков, команды сборки/тестов/линта/adb, секреты, правила файлов.
- `docs/WORKFLOW.md` — конвейер (этап 1→2→3), шаблон промпта субагенту, цикл оркестратора и ожидания
  агентов, тесты/линтер/числа из XML, ловушки окружения.
- `docs/HANDOFF.md` — обновлён по итогам P1–P10: числа, таблица отчётов, открытые хвосты, «что не проверено»,
  грабли (включая утечку сокетов оркестратора и fallback-модель субагентов).

## 4. Состояние переноса `master` → `clean-core`

P1…P9 — реализованы (отчёты 02–18) и приняты независимыми приёмками 03–19: **у каждого 10 ПОДТВЕРЖДЕНО /
0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО**, блокирующих дефектов нет. P10 — этот отчёт.

Ключевые артефакты переноса:
- `smartpool/AutoGroupMatcher.kt` (флаги-шорткаты `{flag}`, `{flag:XX}`, `matchProfile`, `getFilteredRoutingProxies`),
- `smartpool/gist/GistAutoRuleProvider.kt` + `dto/entities/AutoGroupRule.kt` (авто-правила из Gist, `ensureSmartPoolRulesFor`),
- пресеты мимикрии (`MimicryProfile.name`, `encode/decodeMimicryPresets`, селектор в `SubMimicrySection`, `SubEditViewModel`),
- Quick Tile: `service/QuickTileResolver.kt`, `service/QuickTileAutoUpdatePolicy.kt`, `SubscriptionUpdater.syncQsTile`,
  `ui/settings/QuickTileSettingsPlan.kt` + QS-группа настроек,
- Nearby: `handler/NearbyPackageCodec.kt`, `NearbyPackageImportPlan.kt`, `NearbyPackageImporter.kt`,
  `ui/main/NearbySharingState.kt`, `NearbySharingViewModel.kt`, `NearbySharingScreen.kt`, `NearbySharingActivity.kt`,
- авто-группы: `ui/subscription/AutoGroupRulesPlan.kt`, `AutoGroupRulesViewModel.kt`, `AutoGroupRulesScreen.kt`,
  `AutoGroupRulesActivity.kt`, `ProfileItem.smartPoolRuleId`, чистка устаревших пулов, хук `ensureAutoGroupPools`.

Запреты заказчика соблюдены (проверено грепом на каждой приёмке): **0** совпадений
`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|Binding|DIAG`;
каталога `res/layout/` в дереве нет.

## 5. Что осталось (хвосты, перенесены в `docs/HANDOFF.md` §5)

1. R4 приёмки P2 — семантика фильтра: `"[TYPE] remarks"` + литеральный fallback для битого regex
   (нужно решение заказчика: якорные `^` больше не матчат).
2. P2 приёмки P9 — `AutoGroupRulesActivity` теряет черновик при повороте (нужен guard `savedInstanceState == null`);
   коллизия имён «ручной пул ↔ правило» видна только в logcat.
3. R1 приёмки P5 — `PREF_QS_TILE_LAST_UPDATE` пишется даже при неудачной выборке Gist.
4. R1 приёмки P4 — диалог «Сохранить пресет» предзаполняется именем последнего пресета.
5. R4 приёмки P5 — пакетный цикл `service` ⇄ `smartpool.gist`.
6. R1 приёмки P7 — `decodeJson` санитизирует только `profiles` (`null` в `guid`/`name`/`subscription` → NPE).
7. `SmartPoolMatchedList` — нелокализованные строки и фиксированная палитра.
8. Линт-фон: 296 warnings (строки/зависимости/неиспользуемые ресурсы).
9. Коммитов не делал: всё лежит в рабочем дереве `clean-core` (+ `backup/clean-core-pre-merge`).

## 6. НЕ ПРОВЕРЕНО (нужен телефон)

Всё, что вне JVM: Nearby между двумя устройствами с GMS, клики по Quick Tile и WorkManager,
поток обновления подписки с Gist, Compose-рантайм (темы, IME, TalkBack/D-pad, ru-локаль, поворот),
реальный MMKV-раундтрип новых ключей, живые подписки/живой Gist.
