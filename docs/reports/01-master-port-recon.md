# 01. Разведка: перенос master в clean-core

Этап 1 (разведка + план). Код не менялся; все команды — читающие (`git log/show/diff/grep/merge-tree`).
База веток: `cf333917` (2026-04-30, "up 2.1.4"); ветка в работе — `clean-core`, рабочее дерево = `clean-core`.

## 0. Резюме

- `master` = 20 коммитов, 57 изменённых путей относительно базы `cf333917`; `clean-core` = 465 путей.
  Пересечение — **32 пути** (16 `changed in both`, 1 `added in both`, 15 `removed in local`).
- `git merge master` в `clean-core` **неприменим**: 15 modify/delete вернут удалённые в `clean-core`
  XML/Activity-версии (`V2RayVpnService`, `V2rayConfigManager`, `MainActivity.xml`, `activity_*.xml`, `menu_main.xml`)
  и поломают новое ядро. Переносим **вручную по смыслу** (AGENTS.md: master читать «for intent, not as a source of paths»).
- В `clean-core` уже есть: мимикрия (`SubMimicrySection`, `MimicryProfile`, `SmartRadarCapture`), Quick Tile
  (`service/QSTileService`, режимы 0/1/2), Gist (`smartpool/gist/*` → SMART_POOL), авто-группы в форме
  SmartPool (`SmartPoolManager`, `SmartPoolNodeFilter`, `SmartPoolConfigBuilder`, `ServerSmartPoolActivity`),
  MSYS2-сборка (`Makefile` 444 строки). Эти части **не переносим** — иначе дубли.
- Уникально и требует переноса: Nearby-шаринг, конфигуратор Quick Tile (режимы Regex / Gist + авто-обновление),
  `GistRuleProvider` (авто-правила и блок-лист), `AutoOutboundBuilder` (флаги-шорткаты и фильтрация прокси),
  пресеты мимикрии (`MimicryPreset` + хранение), мелкие фиксы `Utils.decode` / `LogUtil` / `HttpUtil`.
- Ключевой барьер: в `clean-core` **нет `res/layout/` и нет `BaseActivity`** — весь мастерский UI
  (`AutoGroupListActivity`, `AutoGroupEditActivity`, `QsTileConfigActivity`, `NearbySharingActivity`) написан
  на XML+ViewBinding и должен быть **переписан в Compose**.
- План: **10 шагов** `P1…P10`, от независимых (DTO/утилиты/константы) к связным (сервисы, затем Compose-экраны).

## 1. Коммиты master по фичам

`git log --oneline master ^clean-core` — 20 коммитов (новые сверху):

| # | SHA | Сообщение (сокр.) | Фича |
|---|---|---|---|
| 1 | `0084cc1c` | Update NearBy | Nearby-шаринг |
| 2 | `5223fda4` | MimicryHandler… QuickTileManager… MainActivity… Zero-Comment Policy | Мимикрия + Quick Tile + чистка комментариев |
| 3 | `ec60d581` | -_- | доводка (мимикрия/QS/UI) |
| 4 | `754cd60d` | Update for mine AI scripts | Makefile/скрипты |
| 5 | `1db5893d` | add interactive android app build pipeline | Makefile (интерактивная сборка) |
| 6–11 | `81733cad`, `77ab740b`, `e3ce047e`, `6e7715c0`, `dc0a803a`, `a0addf61` | Update ×6 | авто-группы, Gist-правила, политика-группы, UI |
| 12 | `55a57e9e` | Update README.md | README |
| 13 | `71acb4f9` | Add missing files and fix logic | добивка файлов (Nearby/QS/Gist) |
| 14 | `640e7be3` | Commit alpha version | alpha-срез фич |
| 15–16 | `f629d70a`, `8ce41283` | feat: automate policy groups and implement professional MSYS2 build system | AutoGroup* + `AutoOutboundBuilder` + Makefile |
| 17 | `b2dee344` | Clean up project: ignore personal scripts and reset submodules | `.gitignore`, `.gitmodules` |
| 18 | `9039750d` | Add build scripts and project configuration | Makefile, `compile-hevtun.sh`, `gradle.properties` |
| 19 | `0fea0f6b` | Major update: added scripts and linked updated library | `AndroidLibXrayLite` pointer, `build.gradle.kts` |
| 20 | `66db13df` | Relinked submodules to my forks | `.gitmodules` (форки MKSO4KA) |

Группировка по фичам и файлам (57 путей, `git diff --name-status cf333917 master`):

- **A. Мимикрия** — `handler/MimicryHandler.kt` (new, 177), `dto/MimicryPreset.kt` (new, 15),
  `res/layout/dialog_mimicry.xml`, `res/drawable/{bg_radar_circle,radar_sweep}.xml`,
  правки `ui/SubEditActivity.kt` (+492), `res/layout/activity_sub_edit.xml`, `res/values/strings.xml`
  (блоки `mimicry_*`, `sub_setting_*`), `util/HttpUtil.kt` (custom headers), `util/Utils.kt` (base64),
  `util/LogUtil.kt` (DEBUG-guard), `handler/MmkvManager.kt` (`MIMICRY_PRESETS`).
- **B. Quick Tile** — `handler/QuickTileManager.kt` (new, 38), `ui/QsTileConfigActivity.kt` (new, 339),
  `res/layout/activity_qs_tile_config.xml`, `res/layout/dialog_qs_tile_config.xml`,
  `AppConfig.kt` (13 констант `PREF_QS_TILE_*`, `QS_TILE_RESERVED_ID`),
  `handler/SubscriptionUpdater.kt` (`syncQsTile`, ветка worker `QS_TILE_RESERVED_ID`),
  `ui/MainActivity.kt` (пункт меню), `strings.xml` (`qs_tile_*`).
- **C. Авто-группы / политика-группы** — `dto/AutoGroupRule.kt`, `handler/AutoOutboundBuilder.kt` (142),
  `dto/ProfileItem.kt` (`policyGroupTolerance/Interval`), `dto/SubscriptionItem.kt`
  (`autoGroupRules`, `autoGroupGistUrl`, `lastGistRulesJson`, `blocklistGistUrl`, `lastBlocklistJson`),
  `handler/AngConfigManager.kt` (POLICYGROUP в `shareConfig`, `ensurePolicyGroups` на обновлении подписки),
  `handler/MmkvManager.kt` (`removeServerViaSubid` не трогает POLICYGROUP, `decodeAllServerList().distinct()`),
  `handler/NotificationManager.kt` (активный узел policy-group в заголовке),
  `ui/AutoGroup{List,Edit}Activity.kt`, `ui/AutoGroupRecyclerAdapter.kt`,
  `res/layout/{activity_auto_group_list,activity_auto_group_edit,item_recycler_auto_group}.xml`,
  `ui/ServerGroupActivity.kt` (редактор policy-group), `viewmodel/MainViewModel.kt`, `strings.xml`.
- **D. Gist-правила** — `handler/GistRuleProvider.kt` (new, 178: rules/blocklist/`syncQuickTileGists`).
- **E. Nearby-шаринг** — `ui/NearbySharingActivity.kt` (new, 296), `dto/NearbyPackageDto.kt`,
  `util/GzipUtil.kt` (new, 21), `res/layout/activity_nearby_share.xml`,
  `res/values/strings_nearby.xml`, `AndroidManifest.xml` (10 permission + 4 `<activity>`),
  `gradle/libs.versions.toml` + `app/build.gradle.kts` (`play-services-nearby:19.3.0`),
  `MmkvManager.encodeMimicryPresets/decodeMimicryPresets`.
- **F. Сборка/инфраструктура** — `Makefile` (new, 362), `compile-hevtun.sh`, `.gitignore`, `.gitmodules`
  (URL форков), `README.md`, `gradle.properties`, `build.gradle.kts` (signing из `local.properties`, `lint{}`),
  `AndroidLibXrayLite` (указатель сабмодуля).
- **G. Zero-Comment cleanup** — массовое удаление KDoc/комментариев в `MmkvManager`, `SettingsManager`,
  `V2rayConfigManager`, `V2RayServiceManager`, `V2RayVpnService`, `MainActivity`, `MainRecyclerAdapter`,
  `SubEditActivity`, `ServerGroupActivity`. Не фича — отбрасываем.

## 2. Инвентарь master-only файлов

Судьба в `clean-core` проверена `Test-Path` по рабочему дереву и `git diff --name-status cf333917 clean-core`.

| Путь в `master` | Статус | В `clean-core` |
|---|---|---|
| `dto/AutoGroupRule.kt` | A | нет → новый файл (под авто-правила) |
| `dto/MimicryPreset.kt` | A | нет → **дубль** `smartpool/MimicryProfile` |
| `dto/NearbyPackageDto.kt` | A | нет → новый (с адаптацией типов) |
| `handler/AutoOutboundBuilder.kt` | A | нет → логика частично есть в `smartpool/*` |
| `handler/GistRuleProvider.kt` | A | нет → дубль части `smartpool/gist/GistSyncManager` |
| `handler/MimicryHandler.kt` | A | нет → дубль `smartpool/SmartRadarCapture` |
| `handler/QuickTileManager.kt` | A | нет → частично `service/QSTileService` |
| `ui/AutoGroupListActivity.kt` | A | нет → Compose-экран |
| `ui/AutoGroupEditActivity.kt` | A | нет → Compose-экран |
| `ui/AutoGroupRecyclerAdapter.kt` | A | нет → не нужен (Compose list) |
| `ui/QsTileConfigActivity.kt` | A | нет → Compose-экран/секция настроек |
| `ui/NearbySharingActivity.kt` | A | нет → Compose-экран |
| `util/GzipUtil.kt` | A | нет → перенести как есть |
| `res/layout/activity_{auto_group_list,auto_group_edit,nearby_share,qs_tile_config}.xml`, `dialog_mimicry.xml`, `dialog_qs_tile_config.xml`, `item_recycler_auto_group.xml` | A | каталога `res/layout/` в `clean-core` **нет вообще** → не переносить |
| `res/drawable/{bg_radar_circle,radar_sweep}.xml` | A | нет → нужен только для XML-диалога (не переносить) |
| `res/values/strings_nearby.xml` | A | нет → перенести (или влить в `strings.xml`) |
| `.gitmodules` | M | не менялся в `clean-core` (`2dust/…`, `heiher/…`) → спорно, см. §5 |
| `V2rayNG/gradle.properties` | M | не менялся в `clean-core`; в master только удалены комментарии → авто-merge, отклоняем |
| `Makefile` | A (added in both) | **есть** свой, 444 строки (свои цели) |
| `dto/ProfileItem.kt` | M | переехал → `dto/entities/ProfileItem.kt` (policyGroup-полей нет) |
| `dto/SubscriptionItem.kt` | M | переехал → `dto/entities/SubscriptionItem.kt` (mimicry-поля уже есть как `mimicry*`) |
| `handler/V2RayServiceManager.kt` | M | **удалён** → `core/CoreServiceManager.kt`, `smartpool/*` |
| `handler/V2rayConfigManager.kt` | M | **удалён** → `core/CoreConfigManager.kt` + `core/CoreConfig*Builder.kt` |
| `service/V2RayVpnService.kt` | M | **удалён** → `service/CoreVpnService.kt` |
| `ui/MainActivity.kt` | M | переехал → `ui/main/MainActivity.kt` (Compose) |
| `ui/MainRecyclerAdapter.kt` | M | **удалён** → `ui/main/MainServerItemRow.kt`, `MainServerPager.kt` |
| `ui/ServerGroupActivity.kt` | M | **удалён** → группы в `ui/main/MainGroupManager.kt`, `ui/subscription/*` |
| `ui/SubEditActivity.kt` | M | переехал → `ui/subscription/SubEditActivity.kt` + `SubMimicrySection.kt` |
| `viewmodel/MainViewModel.kt` | M | переехал → `ui/main/MainViewModel.kt` (`MainAction`/`MainContract`) |
| `res/layout/activity_{main,server_group,sub_edit}.xml` | M | **удалены** (Compose) |
| `res/menu/menu_main.xml` | M | **удалён** → `ui/main/MainTopBar.kt`, `MainDrawer.kt`, `MainImportMenu.kt` |
| `README.md` | M | **удалён** в `clean-core` (доки в `docs/`, `AGENTS.md`) |
| `AndroidLibXrayLite` | M | указатель `ea96a7f9` (clean-core) vs `a0c689d3` (master) |

## 3. Что уже есть в clean-core (не переносить дубли)

Проверено по коду рабочего дерева (`clean-core`), не по именам файлов.

- **Мимикрия** — `smartpool/SmartRadarCapture.kt` (`data class MimicryProfile`, `HAPP_DEFAULT`, `start/stop`,
  разбор заголовков), `smartpool/SmartRadarDialog.kt`, `ui/subscription/SubMimicrySection.kt` (Compose-секция:
  9 полей + Happ-пресет + Радар + Copy/Paste JSON), `dto/entities/SubscriptionItem.kt`
  (`mimicryModel/Hwid/Os/OsVer/AppVer/Encoding/Locale/Lang`, `toMimicryProfile()`, `applyMimicryProfile()`),
  `strings.xml` (`mimicry_*`, `sub_setting_*`), тесты `smartpool/SubscriptionMimicryTest.kt`,
  `smartpool/SmartRadarCaptureTest.kt`. → `MimicryHandler.kt`, `MimicryPreset.kt`, `dialog_mimicry.xml`,
  `activity_sub_edit.xml` **не переносим**.
- **Quick Tile** — `service/QSTileService.kt` (режимы: `"0"` последний выбранный, `"1"` Smart Pool с
  `PREF_QS_TILE_TARGET_GUID`, `"2"` best ping; `attachBaseContext` с локалью, `MessageHelper`,
  `LauncherManager.startServiceFromToggle`), `AppConfig.PREF_QS_TILE_MODE` + `PREF_QS_TILE_TARGET_GUID`,
  `ui/settings/SettingsUiGroups.kt` (Compose: `SettingsListItem` по `array/qs_tile_mode_entries` + выбор
  Smart Pool), `arrays.xml` (`qs_tile_mode_entries/values` = 0,1,2), `strings.xml`
  (`title_pref_qs_tile_mode`, `title_pref_qs_tile_target_smartpool`).
  → уже есть каркас; переносим только **новые режимы и их хранение**, не сам Tile.
- **Gist** — `smartpool/gist/GistSyncManager.kt` (`PREF_GIST_BLACKLIST`, `PREF_GIST_RULES_CACHE`,
  `parseRulesJson/parsePoolJson/parseBlacklistJson`, `syncRulesToSmartPool` → профили `EConfigType.SMART_POOL`,
  `syncAllFromGist`), `GistPoolResolver.kt`, `GistSyncMatrixFetcher.kt`, `dto/gist/{GistRuleItem,GistPoolItem,GistBlacklistItem}.kt`,
  `ui/settings/SettingsGistGroup.kt`, тесты `GistRuleParserTest`, `GistBlacklistTest`, `GistPoolResolverTest`,
  `GistSyncMatrixFetcherTest`. → `GistRuleProvider` целиком **не тащим** (другая адресация: POLICYGROUP + QS tile).
- **Авто-группы / политика-групп** — `enums/EConfigType.SMART_POOL(11)`, `smartpool/SmartPoolManager.kt`
  (`ensureSmartPoolGroup`, `reconcileSmartPoolProfiles`, `getValidPoolCandidates`, `startSession`),
  `SmartPoolNodeFilter.filterAndDeduplicate`, `SmartPoolConfigBuilder.buildMultiInboundConfig`,
  `SmartPoolDispatcher/Balancer/Prober/Recruiter/SubAutoUpdater`, `SubscriptionUpdateCoordinator`
  (дедуп обновлений подписки), `ui/server/ServerSmartPoolActivity.kt` + `SmartPoolMatchedList.kt`
  (превью совпавших прокси), `ProfileItem.smartPoolFilterRegex/Interval/Tolerance/PolicyType/TargetSubId/PortLimit`.
  Grep `policyGroup|POLICYGROUP|PolicyGroup` по `app/src` — **0 совпадений**: `EConfigType.POLICYGROUP`
  в `clean-core` отсутствует полностью.
- **Уведомления** — `NotificationManager.updateTitle()` + `SmartPoolManager.currentLeaderRemarks` /
  `getNotificationTitle()` («⚡ Smart Pool → leader»).
- **Сборка** — `Makefile` (444 строки; цели `all check assets tunnel core deploy test test_crash test_live
  log monitor clean interactive_prep debug release build_all diff install install-wifi install-v8a`).

Итог: из 57 мастерских путей **~25 не переносятся вовсе** (дубли + XML-разметка + чистка комментариев).

## 4. Уникальные фичи master, требующие переноса

1. **Nearby-шаринг (P7–P8).** `NearbySharingActivity` (Google Nearby Connections `P2P_STAR`, serviceId
   `com.v2ray.ang.NEARBY_SYNC`, pairing-token 6 симв. + QR, приём/отдача пакета), `NearbyPackageDto`,
   `GzipUtil` (gzip сжатие JSON), `play-services-nearby:19.3.0`, 10 permission в манифесте, `strings_nearby.xml`.
   В `clean-core` нет ни Nearby, ни `GzipUtil`. Требует Compose-переписывания; зависимости в `NearbyPackageDto`
   надо перепривязать: `ProfileItem` → `dto.entities.ProfileItem`, `SubscriptionCache` → `dto.entities.SubscriptionCache`,
   а `rulesets: List<RulesetItem>` в `clean-core` **не существует** (grep `Ruleset` по `main/java` даёт только
   `SettingsManager.routingRulesetsBypassLan` и `VpnBuilderHelper`; `RulesetItem` не объявлен — **НЕ ПРОВЕРЕНО**,
   уточнить в P1 и, если типа нет, поле `rulesets` из DTO выкинуть), `mimicryPresets` → `MimicryProfile`.
2. **Конфигуратор Quick Tile (P5–P6).** Режимы `3` (Regex Match) и `4` (Gist-based), глобальная
   политика-группа `"Global QS Target"`, ключи `PREF_QS_TILE_VAL/INTERVAL/TOLERANCE/GIST_URL/RULE_REMARKS/
   BLOCKLIST_URL/BLOCKLIST_JSON/AUTO_UPDATE/AUTO_UPDATE_INTERVAL/LAST_UPDATE`, `QS_TILE_RESERVED_ID`,
   `SubscriptionUpdater.syncQsTile` + ветка worker `QS_TILE_RESERVED_ID` → `GistRuleProvider.syncQuickTileGists()`,
   `QuickTileManager.resolveQsTileTarget()/getQtStatusTextAsync()`.
3. **Gist-авто-правила и блоклист (P3).** `GistRuleProvider` (`fetchAndParseRules`, `parseRulesFromJson`
   с `mapStrategyToType("least load"→"1" …)`, `syncBlocklist`, `fetchBlocklistContent`, `parseBlocklistFromJson`)
   + кэш `lastGistRulesJson`/`lastBlocklistJson` в `SubscriptionItem`.
4. **Логика авто-фильтра прокси (P2).** `AutoOutboundBuilder`: `expandFlagShorthands` (`{flag}`,
   `{flag:XX}` → региональные индикаторы), `isValidForAutoGroup` (не POLICYGROUP, есть server),
   `matchProfile` (строка `"[TYPE] remarks"`), `getFilteredRoutingProxies(filter, targetSubId)`,
   `ensurePolicyGroups(subId)` (создание/переиспользование/удаление профилей `"… Auto Filter"`).
5. **Пресеты мимикрии (P4).** `MimicryPreset` + `MmkvManager.encodeMimicryPresets/decodeMimicryPresets`
   (`KEY_MIMICRY_PRESETS = "MIMICRY_PRESETS"`, mainStorage), селектор/сохранение пресета в UI подписки.
   В `clean-core` есть только `HAPP_DEFAULT` и Copy/Paste JSON — хранилища пресетов нет.
6. **Мелкие исправления (P1).** `Utils.decode()` — удаление пробелов/переводов строк перед base64 и
   добор `=` до кратности 4; `LogUtil.isEnabled` — отсечение `< Log.INFO` в не-DEBUG; `HttpUtil` —
   `getUrlContentWithCustomHeaders(...)` (заголовки мимикрии, чистка `br`/`deflate` из `Accept-Encoding`,
   ручной gzip через `GzipSource`). Логирование тел/заголовков из master **не переносить** (секреты в logcat).
7. **Инфраструктура (P1/P10).** `androidManifest` permissions и `play-services-nearby`; строка
   `implementation(libs.play.services.nearby)`. `Makefile`, `compile-hevtun.sh`, `.gitignore`, `gradle.properties`,
   `build.gradle.kts` signing — **не переносить** (у `clean-core` свои).

## 5. Разрешение конфликтов (32 пути пересечения)

Источник: `git merge-tree cf333917 clean-core master` (16 `changed in both`, 1 `added in both`,
15 `removed in local`) ∩ `git diff --name-status` обеих веток. Рекомендация = что делать при ручном порте
(сам merge не выполняется).

| # | Путь | Тип конфликта | Рекомендация |
|---|---|---|---|
| 1 | `.gitignore` | changed in both | **clean-core**; при желании дописать `*.keystore`, `obj/`, `run_gomobile_safe.go`. `*.json` из master **не брать** (скроет фикстуры/JSON-ресурсы) |
| 2 | `AndroidLibXrayLite` | changed in both (сабмодуль) | **clean-core** (`ea96a7f9`). В master указатель `a0c689d3` из «Relinked submodules to my forks»; менять — только осознанно (ломает воспроизводимость сборки ядра) |
| 3 | `V2rayNG/app/build.gradle.kts` | changed in both | **clean-core** (Compose, JUnit5, `useJUnitPlatform`, lint-настройки). Из master взять **только** `implementation(libs.play.services.nearby)` в рамках P1 (P7). Signing из `local.properties` — отдельным решением, не в этом порту |
| 4 | `AndroidManifest.xml` | changed in both | **clean-core** + добавить (P1) 10 Nearby-permission; `<activity>` — только под **новые Compose-экраны** с их реальными именами, не `.ui.NearbySharingActivity`/`.ui.QsTileConfigActivity` |
| 5 | `AppConfig.kt` | changed in both | **clean-core** + (P1) блок констант QS: `PREF_QS_TILE_VAL/_INTERVAL/_TOLERANCE/_GIST_URL/_RULE_REMARKS/_BLOCKLIST_URL/_BLOCKLIST_JSON/_AUTO_UPDATE/_AUTO_UPDATE_INTERVAL/_LAST_UPDATE`, `QS_TILE_RESERVED_ID`; `PREF_QS_TILE_MODE`/`_TARGET_GUID` уже есть. DNS-«правку» master (`…:f9f9`→`…:f8f9`) **не брать** — это регресс |
| 6 | `handler/AngConfigManager.kt` | changed in both | **clean-core** (файл переписан). Master: `EConfigType.POLICYGROUP -> ""` в `shareConfig`, `AutoOutboundBuilder.ensurePolicyGroups` (стр. 492, 552), `selectedConfig.policyGroupSubscriptionId` (499) — по решению P3/P9 переносить хуки вручную в `clean-core`-версию или в `SmartPoolManager`/`GistSyncManager` |
| 7 | `handler/MmkvManager.kt` | changed in both | **clean-core** (разделён на `MmkvStorage`/`MmkvSettingsStorage`/`MmkvSubscriptionStorage`). Из master нужны только `encodeMimicryPresets`/`decodeMimicryPresets` + `KEY_MIMICRY_PRESETS` (P4); `removeServerViaSubid`, не задевающий POLICYGROUP, нужен лишь при POLICYGROUP-подходе; `encodeSubscription(): String` — сверить сигнатуру (НЕ ПРОВЕРЕНО в этой разведке) |
| 8 | `handler/NotificationManager.kt` | changed in both | **clean-core**: заголовок даёт `SmartPoolManager.getNotificationTitle()`/`updateTitle`, а per-node трекинг из master (`externalActiveNodeName`, `nodeLatencyMap`, `[V2rayNG] Active: …`) дублирует лидер-логику SmartPool |
| 9 | `handler/SettingsManager.kt` | changed in both | **clean-core**: в master только удаление KDoc/комментариев (Zero-Comment) |
| 10 | `handler/SubscriptionUpdater.kt` | changed in both | **clean-core** (свой `scheduleOne` без `intervalMinutes/lastUpdated`). Из master взять **только** `syncQsTile()` + ветку worker `QS_TILE_RESERVED_ID` → `GistRuleProvider.syncQuickTileGists()`, адаптировав к clean-core-сигнатурам (P5) |
| 11 | `util/HttpUtil.kt` | changed in both | **clean-core** + (P1) `getUrlContentWithCustomHeaders(...)` и ручной gzip через `GzipSource`; подробные `LogUtil.d` тел/заголовков **не брать** |
| 12 | `util/LogUtil.kt` | changed in both | **clean-core** + одна строка из master: `if (priority < Log.INFO && !BuildConfig.DEBUG) return false` (P1) |
| 13 | `util/Utils.kt` | changed in both | **clean-core** + (P1) `decode()`/`tryDecodeBase64()`: чистка `\s+` и добор `=` до кратности 4 (покрыть тестом `UtilsTest`) |
| 14 | `res/values/strings.xml` | changed in both | **clean-core** + добавить только нужные ключи: `strings_nearby.xml` (P7), режимы QS (P6). Блоки `mimicry_*`/`sub_setting_model|hwid|os|osver|appver|encoding|locale|lang` **не брать** — в `clean-core` уже `mimicry_*` строки 435–449. Дубли `title_auto_group_*` — не брать, если экраны называются иначе |
| 15 | `gradle/libs.versions.toml` | changed in both | **clean-core** + (P1) `playServicesNearby = "19.3.0"` и `play-services-nearby` в `[libraries]` |
| 16 | `compile-hevtun.sh` | changed in both | **clean-core** (+66 строк, своя версия; master лишь косметика −26/+21) |
| 17 | `Makefile` | added in both | **clean-core** (444 строки, свои цели `test/test_crash/test_live/log/monitor/install-*`); `diff` из master не брать (сломан по WORKFLOW §6) |
| 18 | `README.md` | removed in local | **clean-core** (файл удалён; документация в `docs/`, `AGENTS.md`) |
| 19 | `dto/ProfileItem.kt` | removed in local (→ `dto/entities/ProfileItem.kt`) | **clean-core**; `policyGroupTolerance/policyGroupInterval` — только при POLICYGROUP-подходе (см. P3) |
| 20 | `dto/SubscriptionItem.kt` | removed in local (→ `dto/entities/SubscriptionItem.kt`) | **clean-core** (mimicry-поля уже есть). Из master — `autoGroupRules/autoGroupGistUrl/lastGistRulesJson/blocklistGistUrl/lastBlocklistJson` (P3), с адаптацией `AutoGroupRule` к своему пакету |
| 21 | `handler/V2RayServiceManager.kt` | removed in local (→ `core/CoreServiceManager.kt`) | **clean-core**; из master — только `QuickTileManager`-вызовы, но они идут в `QSTileService` (P5) |
| 22 | `handler/V2rayConfigManager.kt` | removed in local (→ `core/CoreConfigManager.kt` + builders) | **clean-core** (в master только Zero-Comment) |
| 23 | `service/V2RayVpnService.kt` | removed in local (→ `service/CoreVpnService.kt`) | **clean-core** (в master Zero-Comment + логи удалены) |
| 24 | `ui/MainActivity.kt` | removed in local (→ `ui/main/MainActivity.kt`) | **clean-core**; точки входа master (пункт меню QS, Nearby, переход в AutoGroup) реализовать через `MainAction`/`MainViewModel` (P6–P9) |
| 25 | `ui/MainRecyclerAdapter.kt` | removed in local (→ `ui/main/MainServerItemRow.kt`, `MainServerPager.kt`) | **clean-core** (Compose-строки) |
| 26 | `ui/ServerGroupActivity.kt` | removed in local (→ `ui/main/MainGroupManager.kt`, `ui/subscription/*`) | **clean-core**; превью policy-group (master) заменено на `ServerSmartPoolActivity` + `SmartPoolMatchedList` |
| 27 | `ui/SubEditActivity.kt` | removed in local (→ `ui/subscription/SubEditActivity.kt` + `SubMimicrySection.kt`) | **clean-core**; из master — только пресеты мимикрии (P4) и вход в авто-правила (P9) |
| 28 | `viewmodel/MainViewModel.kt` | removed in local (→ `ui/main/MainViewModel.kt`) | **clean-core** (`MainAction`/`MainContract`; в master из файла вырезали 116 строк) |
| 29 | `res/layout/activity_main.xml` | removed in local | **clean-core** (каталога `res/layout/` нет) |
| 30 | `res/layout/activity_server_group.xml` | removed in local | **clean-core** |
| 31 | `res/layout/activity_sub_edit.xml` | removed in local | **clean-core** |
| 32 | `res/menu/menu_main.xml` | removed in local (→ `ui/main/MainTopBar.kt`, `MainDrawer.kt`, `MainImportMenu.kt`) | **clean-core** (действующих пунктов в master нет — diff = завершающий перевод строки) |

## 6. План шагов P1…P10

Порядок: независимые ресурсы/DTO → чистая логика → сервисы → Compose-UI. Каждый шаг ≈ 40–60 мин.
Правило: правки только `edit`/`apply_patch`/`write`; новые/изменённые файлы — в стиле `clean-core`
(Compose, без XML-разметки и `BaseActivity`).

**P1. Фундамент: DTO, константы, зависимости, утилиты.**
Файлы: `AppConfig.kt` (константы QS), `gradle/libs.versions.toml`, `app/build.gradle.kts`
(`implementation(libs.play.services.nearby)`), `src/main/AndroidManifest.xml` (Nearby-permission),
`util/GzipUtil.kt` (new), `dto/NearbyPackageDto.kt` (new, на `dto.entities.ProfileItem`,
`dto.entities.SubscriptionCache`, `smartpool.MimicryProfile`; поле `rulesets` — убрать, если `RulesetItem` нет),
`util/LogUtil.kt` (DEBUG-guard), `util/Utils.kt` (`decode`/`tryDecodeBase64`).
Что меняется: добавления, существующая логика не тронута. Ожидаемый результат: `:app:compileFdroidDebugKotlin`
проходит, существующие тесты зелёные, добавлены `GzipUtilTest` и `NearbyPackageDtoTest`.
Риск: низкий; главный — тип `RulesetItem` (в `clean-core` не объявлен).

**P2. Логика фильтрации прокси и флаги-шорткаты.**
Файлы: `smartpool/SmartRegexMatcher.kt` или `SmartPoolNodeFilter.kt` (+ новый `smartpool/AutoGroupMatcher.kt`
по мотивам `AutoOutboundBuilder`), тесты `SmartPoolNodeFilterTest`/`SmartRegexMatcherTest`.
Что меняется: `expandFlagShorthands`, `isValidForAutoGroup` (аналог — `SmartPoolManager.getValidPoolCandidates`),
`matchProfile("[TYPE] remarks")`, `getFilteredRoutingProxies(filter, targetSubId)`.
Результат: чистая логика без Android-зависимостей + 6–8 новых JUnit5-кейсов (`{flag}`, `{flag:RU}`, битый regex,
пустой фильтр, `targetSubId`). Риск: средний — не сломать `filterAndDeduplicate` (на нём 6 тестов SmartPool).

**P3. Авто-правила из Gist и кэш блок-листа.**
Файлы: новый `smartpool/gist/GistAutoRuleProvider.kt` (перенос `GistRuleProvider` без `parsePoolJson`/`parseBlacklistJson`,
которые уже есть в `GistSyncManager`; без `syncQuickTileGists`, который уедет в P5),
`dto/entities/AutoGroupRule.kt` (new), `dto/entities/SubscriptionItem.kt` (+`autoGroupRules`, `autoGroupGistUrl`,
`lastGistRulesJson`, `blocklistGistUrl`, `lastBlocklistJson`), `MmkvManager` при необходимости.
Решение по маппингу: **правила → профили `EConfigType.SMART_POOL`** (как `GistSyncManager.syncRulesToSmartPool`),
`EConfigType.POLICYGROUP` **не вводить** (иначе два конкурирующих механизма и конфликт в `AngConfigManager`/`NotificationManager`).
Результат: `ensureSmartPoolRulesFor(subId)` + тесты `GistAutoRuleProviderTest` (стратегия→тип, чтение кэша,
невалидный JSON). Риск: средний (схема DTO в `SubscriptionItem` — затронет сериализацию MMKV).

**P4. Пресеты мимикрии.**
Файлы: `handler/MmkvManager.kt` (`MIMICRY_PRESETS`, `encodeMimicryPresets`, `decodeMimicryPresets` — работать с
`smartpool.MimicryProfile`), `ui/subscription/SubMimicrySection.kt` (селектор пресетов + «Сохранить пресет»),
`strings.xml` (2–3 ключа). Результат: пресеты сохраняются/применяются; `SubscriptionMimicryTest` расширен
(round-trip списка, пустой список, битый JSON). Риск: низкий (Compose-мелочь, но следить за `rememberSaveable`).

**P5. Quick Tile: сервисная часть (режимы 3/4, авто-обновление).**
Файлы: `AppConfig.kt` (ключи из P1), новый `service/QuickTileResolver.kt` (перенос `QuickTileManager`:
`resolveQsTileTarget` для mode 0…4 без обращений к MMKV — передавать снапшот, чтобы тестировать на JVM),
`service/QSTileService.kt` (вызов resolver + ветки 3/4), `handler/SubscriptionUpdater.kt` (`syncQsTile` + ветка worker),
`smartpool/gist/GistAutoRuleProvider.kt` (`syncQuickTileGists`), `arrays.xml` (`qs_tile_mode_entries/values` +2 значения).
Результат: плитка умеет regex/gist-режим, задачи авто-обновления планируются; новые тесты `QuickTileResolverTest`
(5 режимов × валидные/пустые значения) и `SubscriptionUpdaterQsTileTest` (политика планирования). Риск: высокий —
`QSTileService` и `SubscriptionUpdater.UpdateTask` (сервисный AGENTS: не ломать `onStartCommand`, идемпотентность,
foreground до чтения конфигурации).

**P6. Quick Tile: UI настроек (Compose).**
Файлы: `ui/settings/SettingsUiGroups.kt` (расширить блок QS: режимы 3/4 + поле regex/интервал/толерантность/gist-URL/
блоклист/авто-обновление), `strings.xml` (ключи `qs_tile_mode_regex/gist`, `qs_tile_val_hint`, `qs_tile_config_desc`).
Результат: настройки сохраняются в MMKV через `rememberMmkvString/rememberMmkvBool`, после возврата на экран
режим виден; `SettingsViewModelTest` дополнен. Риск: средний — доступность (ui/AGENTS.md: семантика, `stringResource`).

**P7. Nearby: ядро (упаковка/импорт, без UI).**
Файлы: новый `ui/main/NearbySyncViewModel.kt` (или `handler/NearbyPackageCodec.kt`) —
сериализация `NearbyPackageDto`, `GzipUtil.compress/decompress`, применение пакета
(`encodeSubscription`, `encodeServerConfig`, `encodeMimicryPresets`), плюс `AndroidManifest` permissions из P1.
Результат: пакет собирается/разбирается в JVM-тестах (`NearbyPackageCodecTest`), импорт не дублирует профили.
Риск: средний — зависимости на `MmkvManager` (в тестах — только чистые функции кодека).

**P8. Nearby: Compose-экран и точка входа.**
Файлы: `ui/main/NearbySharingScreen.kt` + `MainActivity`/`MainDrawer`/`MainImportMenu` (пункт «Nearby Share»),
`strings_nearby.xml`. Результат: два экрана (отправка с QR токена, приём со сканированием через `ScannerActivity`),
состояние в ViewModel, `Dispatchers.IO` для сети. Риск: высокий — нельзя проверить в JVM; потребуется устройство
с Google Play Services (иначе `НЕ ПРОВЕРЕНО`).

**P9. Авто-группы: Compose-редактор правил.**
Файлы: новый `ui/subscription/AutoGroupRulesScreen.kt` + `SubscriptionsViewModel` (или `SubSettingActivity`),
вход из `ui/subscription/SubEditActivity.kt`; превью совпавших — переиспользовать `ui/server/SmartPoolMatchedList.kt`.
Результат: CRUD правил в `SubscriptionItem.autoGroupRules`, кнопка «пересоздать SmartPool-правила» → P3.
Риск: средний — не тащить `AutoGroupRecyclerAdapter`/XML; правила по доменному `id`, а не по позиции.

**P10. Финальная сборка, линт, документация.**
Файлы: правки по результатам линта, `docs/HANDOFF.md`, `AGENTS.md` (таблица фич, если нужно).
Результат: `:app:testFdroidDebugUnitTest` зелёный (числа из XML), `:app:assembleFdroidDebug` — `BUILD SUCCESSFUL`,
`lintFdroidDebug` — отчёт без новых ошибок; в отчёте — что осталось `НЕ ПРОВЕРЕНО` (device-only).

## 7. План проверки и приёмки

Базовая линия (до правок, снять в P1): 52 файла `V2rayNG/app/src/test/java/com/v2ray/ang/**`, JUnit 5,
`useJUnitPlatform()`; числа — только из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`
(сумма `tests`, `failures`, `errors`, число файлов = число наборов).

Команды (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`):
1. `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` — без
   `--rerun-tasks --no-build-cache` Gradle отдаст `UP-TO-DATE`/`FROM-CACHE`.
2. `.\gradlew.bat :app:assembleFdroidDebug --console=plain` — ожидается `BUILD SUCCESSFUL`.
3. `.\gradlew.bat :app:lintFdroidDebug --console=plain` — отчёт `app/build/reports/lint-results-fdroidDebug.html`
   (`abortOnError = false`, `MissingTranslation`/`ExtraTranslation` отключены — читать отчёт, не полагаться на «зелено»).
4. Ядро не пересобирается от `assembleDebug`: если тронуты `AndroidLibXrayLite/**` или `hev-socks5-tunnel/**`
   (P1 трогает указатель сабмодуля — **не трогает**), нужны `make tunnel` / `make core` / `make deploy` из MSYS2.

Тесты по шагам (новые/обновляемые):
- P1: `GzipUtilTest` (roundtrip, пустой массив), `NearbyPackageDtoTest` (JSON без секретов), `UtilsTest`
  (+4 кейса base64: пробелы/переводы строк, отсутствующий padding, URL-safe, невалидный вход).
- P2: `SmartPoolNodeFilterTest`/`SmartRegexMatcherTest` (+`{flag}`, `{flag:RU}`, битый regex, пустой фильтр,
  `targetSubId`).
- P3: `GistAutoRuleProviderTest` (маппинг стратегий `least load/random/round robin`, кэш `lastGistRulesJson`,
  пустой/битый JSON, отсутствие перезаписи чужих профилей).
- P4: `SubscriptionMimicryTest` (+round-trip списка пресетов, пустой список).
- P5: `QuickTileResolverTest` (mode 0…4 × пусто/валидно), `SubscriptionUpdaterQsTileTest` (чистая функция
  решения о планировании).
- P7: `NearbyPackageCodecTest` (сжатие→разжатие, импорт без дублей).
- P6/P8/P9: JVM-тесты только на state/маппинг (ViewModel), UI — вручную.

Приёмка (что должно быть в отчётах этапа 2/3):
- XML: сумма `tests` = база + новые тесты, `failures=0`, `errors=0`, файлов-наборов = 52 + новые.
- Цитата `BUILD SUCCESSFUL` из `assembleFdroidDebug`; отчёт линта приложен отдельным пунктом.
- Отсутствие `policyGroup`/`POLICYGROUP` в новом коде (иначе дубль `SMART_POOL`), отсутствие новых `res/layout/*`
  и `BaseActivity`/`*Binding` (правило Compose из `ui/AGENTS.md`).
- Секреты: в логах нет тел/заголовков ответов (не тащить `LogUtil.d` из master-`HttpUtil`); в отчётах
  ссылки и токены — `<redacted:len=N>`.
- Ручные/устройство-зависимые проверки (помечать `НЕ ПРОВЕРЕНО`, если не прогонялись): плитка Quick Settings
  в кликах (режимы 0…4), Nearby между двумя устройствами с GMS, TalkBack и фокус на новых Compose-экранах,
  восстановление состояния после пересоздания Activity по доменному `id`.
