# Отчёт 89 — T12, этап 2 (партия 1): ветка, тулчейн без изменений, merge `upstream/master` (`49a17b3d`) с drop-list

Дата: 2026-12-30. Ветка: `clean-core-upstream-20261230` (создана от `clean-core` @ `cdebda5e`).
Состояние: **merge-состояние застейджено, НЕ закоммичено** (`MERGE_HEAD` = `upstream/master`
`49a17b3da81381fd7e22a23617f71a6bb4988831`) — merge-коммит с двумя родителями делает оркестратор.
Trace: `tmp-agents/trace-89.md`. Предыдущий отчёт: `docs/reports/88-t12-upstream-xray-recon.md`.

Партия 1 = **T12-1 + T12-2 + T12-3** (фаза 1 merge). T12-4…T12-14 — следующие партии (§6, §7).

## §1. Что сделано

1. **T12-1 — ветка.** `git checkout -b clean-core-upstream-20261230` от `clean-core` (`cdebda5e`).
   Проверено: `git rev-parse refs/remotes/upstream/master` =
   `49a17b3da81381fd7e22a23617f71a6bb4988831` (совпал с отчётом 88 — fetch не потребовался).
2. **T12-2 — тулчейн НЕ менялся (Q-2).** Файлы сборки возвращены к нашему `HEAD` целиком
   (`git checkout HEAD --`), т.е. оставлены как есть: `agp 9.4.1`, `kotlin 2.4.20`,
   `composeBom 2026.09.00`, Gradle `9.8.0`, `coil 3.6.3`, `compileSdk = 37`, NDK не пинится,
   `versionName 2.3.10` / `versionCode 750`, флейворы `fdroid`/`playstore`/`tv` наши,
   `libs.versions.toml` наш, `kotlin-android` плагин наш, `androidx.tv:tv-material` НЕ добавлен,
   `play-services-nearby` НЕ удалялся, новая схема `versionCode` апстрима НЕ взята.
   Также не взяты: `.gitignore` (апстрим его менял — возвращён наш), `.github/workflows/*`
   (CI апстрима, в т.ч. новый `test.yml` — не добавлен), `hev-socks5-tunnel` (указатель сабмодуля
   остался `d9dca26c` = 2.18.0; апстрим тянет 2.21.0 — это T12-11, не merge).
3. **T12-3 — merge.** Команда:
   `git merge --no-commit --no-ff -X ours -X no-renames upstream/master`
   (вариант из поручения: content-конфликты — наши; `--no-renames` выключил детект переименований
   апстрима, чтобы «переезды» `ui/compose|main|server|settings|subscription → ui/mobile/**`, `vm/**`
   не потащили наши файлы в чужие каталоги).

   Результат merge в индексе (до drop-list): **245 записей** — `A 155`, `M 65`, `D 8`, `R 17`;
   **неразрешённых конфликтов после `-X ours` — 43**: `UD 25` (мы изменили, апстрим удалил
   переименованием) и `DU 18` (апстрим изменил, мы удалили ещё в clean-core). Конфликтов
   `add/add` с `-X ours` не осталось (4 пары тестов из отчёта 88 §6.0 авто-мержились/решены в нашу
   пользу; см. §2.5), `content`-конфликты решены `-X ours` (наш вариант), `file location`/`rename`
   — восстановление наших путей (§2.2).

   Разрешение:
   - **UD 25 → наши** (`git checkout --ours` + `git add`): `ui/compose/{Components,Dialog,Menu,
     Scrollbar,SettingsItem}.kt`, `ui/main/{MainActivity,MainBottomBar,MainContract,MainDrawer,
     MainGroupTab,MainImportMenu,MainRepository,MainScreen,MainServerPager,MainTopBar,MainViewModel}.kt`,
     `ui/server/{BaseServerActivity,ProfileEditorResult,ServerCustomConfigActivity}.kt`,
     `ui/settings/{SettingsActivity,SettingsViewModel}.kt`, `ui/subscription/{SubEditActivity,
     SubSettingActivity}.kt`, `ui/AboutActivity.kt`, `ui/ScannerActivity.kt`.
   - **DU 18 → удалены** (`git rm -r -f`): `root/{RootManager,RootProxyManager}.kt`,
     `service/CoreRootService.kt`, `ui/TranslatorsActivity.kt`, `ui/shortcut/{ScScannerActivity,
     ScStartActivity,ScStopActivity,ScSwitchActivity,TaskerActivity}.kt`,
     `dto/entities/RulesetItem.kt`, `enums/BalancerStrategyType.kt`, `res/layout/widget_switch.xml`,
     тесты `root/{RootProcessRunnerTest,RootProxyManagerTest}`, `ui/apppicker/AppPickerViewModelTest`,
     `ui/logcat/LogcatEntryTest`, `ui/server/ProxyChainMembersTest`,
     `ui/userasset/UserAssetViewModelTest`.
   - **17 переименований апстрима (R) откатаны**: старый путь восстановлен из `HEAD`, новый удалён —
     наши файлы остались на своих местах (§2.2).
   - **Весь код `src/main` и `src/test` возвращён к нашему `HEAD`** (`git checkout HEAD --`), а из
     авто-вмерженных апстримных правок в `src/main` оставлены только 4 чистых additive-файла +
     3 drawable (§2.3), в тестах — 2 additive-теста (§2.3). Итоговый staged-diff против нашего
     `HEAD`: **только 9 добавленных файлов, 0 изменённых, 0 удалённых** (§3).

## §2. Drop-list (что решено по каждому классу)

### 2.1. Оставлено нашим (наш вариант, т.е. без изменений относительно `HEAD`)

Все 50 `content`-конфликтов и все авто-вмерженные правки наших файлов откатаны к нашему `HEAD`:
`core/*`, `handler/*`, `dto/*` и `dto/entities/*`, `enums/*`, `extension/*`, `fmt/*`, `service/*`,
`util/*` (в т.ч. `util/LogUtil.kt` — **наш**, апстримный с `Log.println(` не взят),
`ui/main/*`, `ui/compose/*`, `ui/server/*`, `ui/settings/*`, `ui/subscription/*`,
`ui/UrlSchemeActivity.kt`, `AngApplication.kt`, `AppConfig.kt`, `AndroidManifest.xml`,
`build.gradle.kts` (root и app), `libs.versions.toml`, `gradle.properties`, wrapper и `gradlew*`,
`assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json`,
`res/values*/strings.xml` (все локали + `values/strings.xml`), `res/values/arrays.xml`,
`res/drawable/ic_rounded_corner_{active,inactive}.xml`, `.gitignore`, `.github/workflows/*`,
`ui/AGENTS.md`, `ui/CLAUDE.md`, `ui/GEMINI.md`, `ui/compose/SnackBar.kt`,
`ui/main/{MainDataSource,MainServerRowModels,MainServiceEvent,MainTestRequests}.kt`.

Причина: upstream-логика этих файлов = T12-4…T12-10 (поштучно, с прогоном UNIT/линта), а в merge
она тянет `policyGroup` (12 файлов апстрима), `Language`-enum, `SnackBar`/Toast-переделку,
`ui/mobile`-импорты. См. отчёт 88 §6.0.

### 2.2. Не переименовывать (file location / rename — 17 пар апстрима откатаны)

| Старый (наш, восстановлен из HEAD) | Новый (апстрим, удалён) |
|---|---|
| `ui/base/{BaseComponentActivity,HelperBaseComponentActivity}.kt` | `ui/mobile/base/*` |
| `ui/base/{BaseViewModel,ViewModelEvent}.kt` | `vm/*` |
| `ui/compose/{FormFields,Theme}.kt` | `ui/mobile/compose/*` |
| `ui/main/MainDialogs.kt` | `ui/mobile/main/component/MainDialogs.kt` |
| `ui/server/{ServerHttp,ServerHysteria2,ServerShadowsocks,ServerSocks,ServerTrojan,ServerUiState,ServerVless,ServerVmess,ServerWireguard}*` | `ui/mobile/server/*` |
| `ui/subscription/SubscriptionsViewModel.kt` | `vm/SubscriptionsViewModel.kt` |

### 2.3. Добавлено additive (итого в индексе осталось 6 файлов; 3 drawable сняты по D3)

| Файл | Почему можно |
|---|---|
| `dto/entities/ProfileEntry.kt` | чистый data-class над нашим `ProfileItem` |
| `dto/entities/SubscriptionUsageInfo.kt` | чистый data-class (U1-11/инфо-бокс подписки) |
| `handler/SubscriptionInfoParser.kt` | чистые функции парсинга `Subscription-Userinfo`/`Profile-Title`/`Support-Url`/`Profile-Web-Page-Url`; зависит только от `SubscriptionUsageInfo` + `Base64Util` |
| `util/Base64Util.kt` | наш аналог вынесен в отдельный util (`kotlin.io.encoding.Base64`), используется парсером |
| `test/.../handler/SubscriptionInfoParserTest.kt` | тест парсера (самодостаточный, JUnit5) |
| `test/.../util/Base64UtilTest.kt` | тест `Base64Util` (самодостаточный) |
| ~~`res/drawable/ic_refresh_24dp.xml`, `res/drawable/ic_stopwatch_24dp.xml`, `res/drawable-night/ic_stopwatch_24dp.xml`~~ | **сначала взяты, затем удалены** (§4-D3): не используются и дали +2 `UnusedResources` в линте (289 > 287). Вернутся в T12-8 вместе с UI подписки |

### 2.4. Удалено / не взято (upstream-only; всего 236 файлов апстрима вне нашего `HEAD`)

| Что | Кол-во | Причина |
|---|---|---|
| `ui/tv/**` | 58 | Q-8: T11-контур наш (`HomeScreen`/`HomeGate`/`Dpad`), апстрим-TV требует `ui/mobile`+`vm`+`tv-material` |
| `ui/mobile/**` | 54 | рефакторинг пакетов апстрима, наша архитектура `ui/main`+`ui/compose` |
| `vm/**` | 21 | то же (18 новых + 3 откатанных переименования) |
| `ui/shortcut/**` | 5 | clean-core их удалял (Tasker/Sc* — вне T12) |
| `root/**` (код) | 5 | root-контура у нас нет |
| `service/{CoreRootService,ProcessService}.kt`, `receiver/{TaskerReceiver,WidgetProvider}.kt` | 4 | root/виджет |
| `res/layout/widget_switch.xml`, `res/xml/app_widget_provider.xml`, `res/xml/shortcuts.xml`, `fdroid/res/xml/shortcuts.xml` | 4 | `res/layout` запрещён; виджет/шорткаты не берём |
| `dto/entities/{RulesetItem,WebDavConfig,AssetUrlItem,AssetUrlCache}.kt`, `dto/{CheckUpdateResult,GitHubRelease,TranslatorsCredit}.kt`, `enums/{RoutingType,BalancerStrategyType}.kt`, `handler/{WebDavManager,UpdateCheckerManager,AppNotificationManager}.kt`, `util/{ZipUtil,AppManagerUtil,AppIconFetcher,PackageUidResolver}.kt`, `ui/TranslatorsActivity.kt`, `fmt/{CustomOutboundFmt,MasqueFmt}.kt` | 21 | Q-5/Q-6: отдельные фичи (WebDAV/update-checker/Zip/asset-manager) и новые протоколы (MASQUE/xdrive) — в T12-4…T12-10; `CustomOutboundFmt`/`MasqueFmt` требуют `EConfigType.CUSTOM_OUTBOUND`/`MASQUE` и `NetworkType.MASQUE`, которых у нас ещё нет → не компилируются |
| `res/drawable*/ic_{backup,check_update,logcat,per_apps,routing,qu_*,tv_arrow_back}_24dp.xml` | 14 | иконки экранов, которых у нас нет (в т.ч. TV-стрелка) |
| `assets/custom_routing_*` (5), `assets/{proxy_package_name,translators.json}` | 7 | наши паки роутинга — свои (T3); ассеты чужих экранов |
| `res/values-{az,ps,pt-rBR,pt-rPT}/strings.xml` | 4 | Q-7: переводы не берём |
| Апстримные тесты (24 шт.) | 24 | тестируют неперенесённый код (mux/xdrive/root/vm/ui-mobile/MASQUE/Language/Translators/JsonUtil-новинки/ZipUtil) → не компилируются; тесты придут вместе с кодом в T12-4…T12-10 |
| `.github/workflows/test.yml`, `CR.md`, `README.md` | 3 | CI/док апстрима |

### 2.5. Четыре add/add теста из отчёта 88 §6.0

`CoreConfigProcessRuleTest`, `Hysteria2FmtTest`, `V2rayNFmtTest`, `DnsServerListTest` — после
`-X ours` остались в **нашем** (U1-варианте): апстримные методы в них проверяют код, который в этой
партии не переносится (upstream-версии `CoreConfigManager`, `Hysteria2Fmt`, `V2rayNFmt`, DNS-билдера).
Объединение «наш + апстримный» переносится в T12-8/T12-9 вместе с соответствующим кодом (см. §6).

## §3. Проверки фазы 1

### 3.1. Git-состояние индекса (merge-состояние, не закоммичено)

- `git diff --name-only --diff-filter=U` — **пусто** (0 неразрешённых конфликтов);
  `git status --short` — только 6 строк `A ` (additive-файлы §2.3), ни `UU/AA/DD/DU/UD`;
  `?? docs/reports/89-…` (отчёт, вне индекса, как и раньше).
- `git rev-parse MERGE_HEAD` = `49a17b3da81381fd7e22a23617f71a6bb4988831` — merge-состояние на месте.
- `git diff --cached --stat` (против нашего `HEAD`): **6 files changed, 359 insertions(+)**;
  `--numstat`:

  | файл | + | − |
  |---|---|---|
  | `dto/entities/ProfileEntry.kt` | 6 | 0 |
  | `dto/entities/SubscriptionUsageInfo.kt` | 28 | 0 |
  | `handler/SubscriptionInfoParser.kt` | 121 | 0 |
  | `util/Base64Util.kt` | 62 | 0 |
  | `test/.../handler/SubscriptionInfoParserTest.kt` | 91 | 0 |
  | `test/.../util/Base64UtilTest.kt` | 51 | 0 |

  `git diff --cached --stat | tail`: `6 files changed, 359 insertions(+)`.
  (Промежуточное состояние индекса до drop-list — 245 записей, §1 п.3.)

### 3.2. Грепы запретов clean-core (по `git diff --cached`, т.е. по 6 добавленным файлам)

| Шаблон | Найдено |
|---|---|
| `POLICYGROUP` | 0 |
| `policyGroup` | 0 |
| `res/layout` | 0 |
| `Binding` (`*Binding`) | 0 |
| `BaseActivity` | 0 |
| `V2RayVpnService` | 0 |
| `V2rayConfigManager` | 0 |
| `V2RayServiceManager` | 0 |
| `DIAG` | 0 |
| `\.protect\(` | 0 |
| `println\(` | 0 |

Сверх списка проверено, что апстримные `policyGroup`-файлы (12 шт. по отчёту 88 §3.4) и
`util/LogUtil.kt` (апстримный `Log.println(`) в дерево не попали: `util/LogUtil.kt` — наш,
`BalancerStrategyType.kt` — удалён (`DU`), `EConfigType`/`ProfileItem`/`V2rayNShareItem`/`_Ext`/
`V2rayNFmt`/`CoreConfigManager`/`CoreConfigContextBuilder`/`MmkvManager` — наш вариант из `HEAD`.

### 3.3. Каталоги, которых быть не должно

| Каталог | Существует | Файлов |
|---|---|---|
| `V2rayNG/app/src/main/res/layout` | нет | 0 |
| `.../java/com/v2ray/ang/ui/tv` | нет | 0 |
| `.../java/com/v2ray/ang/ui/mobile` | нет | 0 |
| `.../java/com/v2ray/ang/vm` | нет | 0 |
| `.../java/com/v2ray/ang/root` | нет | 0 |
| `.../java/com/v2ray/ang/ui/shortcut` | нет | 0 |

### 3.4. Компиляция, UNIT

- `:app:compileFdroidDebugKotlin :app:compileFdroidDebugUnitTestKotlin` → `BUILD SUCCESSFUL` (1m58s).
- `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` (каталог
  `app/build/test-results/testFdroidDebugUnitTest` удалён перед прогоном) → `BUILD SUCCESSFUL`
  (2m50s). XML (`*.xml`): **128 наборов / 801 тест / 0 failures / 0 errors / 1 skipped**.
  Базлайн до T12: 126 / 788 / 0 / 0 / 1. Прирост: +2 набора, +13 тестов —
  `SubscriptionInfoParserTest` и `Base64UtilTest` (наши новые additive-файлы).

### 3.5. Линт

- `:app:lintFdroidDebug` → `BUILD SUCCESSFUL` (4m12s),
  `app/build/reports/lint-results-fdroidDebug.txt`: **0 errors**.
- Первый прогон на дереве с 3 новыми drawable дал **289 warnings** (базлайн 287): два новых —
  `UnusedResources` на `ic_refresh_24dp` / `ic_stopwatch_24dp`. Иконки удалены из индекса
  (§2.3, §4-D3); повторный прогон — см. §3.6 (число warnings).

### 3.6. APK (fdroid + tv)

- `:app:assembleFdroidDebug :app:assembleTvDebug` → `BUILD SUCCESSFUL in 1m 45s`
  (82 actionable tasks: 17 executed, 65 up-to-date; время прогона 1м45с, файлы APK записаны
  2026-12-30 23:49:49–23:49:59 локального времени).
- Размеры (baseline до T12 в скобках — совпали байт-в-байт, т.к. код дерева = нашему `HEAD`):

  | APK | Размер, Б |
  |---|---|
  | `v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 625 380 (34 625 380) |
  | `v2rayNG_2.3.10-fdroid_armeabi-v7a.apk` | 35 397 620 |
  | `v2rayNG_2.3.10-fdroid_universal.apk` | 80 053 165 |
  | `v2rayNG_2.3.10-fdroid_x86.apk` | 36 396 716 |
  | `v2rayNG_2.3.10-fdroid_x86_64.apk` | 35 926 494 |
  | `v2rayNG_2.3.10_arm64-v8a.apk` (флейвор `tv`) | 33 790 169 (33 790 169) |
  | `v2rayNG_2.3.10_armeabi-v7a.apk` | 34 562 409 |
  | `v2rayNG_2.3.10_universal.apk` | 79 217 954 |
  | `v2rayNG_2.3.10_x86.apk` | 35 561 505 |
  | `v2rayNG_2.3.10_x86_64.apk` | 35 091 283 |

  Версии/имена APK не менялись (`2.3.10`/`750`) — T12-14 впереди (Q-3: `2.4.9`/`769`).

### 3.6a. Финальный линт (после удаления 3 неиспользуемых иконок)

- `:app:lintFdroidDebug` → `BUILD SUCCESSFUL`; `lint-results-fdroidDebug.txt`:
  **0 errors / 287 warnings** (базлайн 287 → не хуже; топ-id: `UnusedResources` 153,
  `Untranslatable` 91, `PluralsCandidate` 7, `GradleDependency` 6, `NewerVersionAvailable` 4).

### 3.7. Обвязка T10

- `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` →
  `Ran 103 tests in 12.231s` / `OK` (**103 OK**, обвязка не тронута, `scripts/ui/**` не менялся).

## §4. Отклонения и решения

- **D1. Способ разрешения merge — `-X ours -X no-renames` вместо ручного разбора 134 конфликтов.**
  `-X ours` отдал нам все `content`- и `add/add`-конфликты; `-X no-renames` не дал git'у
  «переселить» наши файлы в `ui/mobile/**`/`vm/**` (иначе 17 пар переименований унесли бы наш код).
  Осталось 43 неразрешённых (`UD 25` → наши, `DU 18` → удалены) + 17 rename-пар (старый путь из
  `HEAD`, новый удалён). Отчёт 88 §6.0 допускал этот вариант.
- **D2. Авто-вмерженные (без конфликта) правки апстрима тоже откатаны к нашему `HEAD`.** В индекс
  merge'а попало 65 `M`-файлов, которые git слил без конфликта (в т.ч. `build.gradle.kts` с
  AGP 9.5.3/Kotlin 2.5.0, `libs.versions.toml`, `gradle-wrapper.properties` (Gradle 9.9.4),
  `gradlew*`, `.gitignore`, `.github/workflows/*`, `hev-socks5-tunnel` (2.21.0),
  `AndroidManifest.xml`, `assets/v2ray_config*.json`, все `res/values*/strings.xml` и `arrays.xml`,
  `AngApplication.kt`, `AppConfig.kt`, `Language.kt`, `ToastExt.kt`, `UrlSchemeActivity.kt`,
  `SettingsManager.kt`, `HttpUtil.kt`, `JsonUtil.kt`, `QRCodeDecoder.kt`, `ProfileReplacement.kt`,
  `144`-строчные правки fmt/handler и т.д.). Всё это возвращено к `HEAD`: иначе merge сам стал бы
  «T12-4…T12-10 в одном флаконе», с подъёмом тулчейна (запрет Q-2), с `ui/mobile`-импортами и
  `policyGroup`. Перенос каждой такой правки — тематические T12-x (§6).
- **D3. 3 новые иконки удалены.** `res/drawable/ic_refresh_24dp.xml`,
  `res/drawable/ic_stopwatch_24dp.xml`, `res/drawable-night/ic_stopwatch_24dp.xml` дали
  `UnusedResources` (+2 warnings → 289 > 287) и никем не использовались. Удалены; вернутся в T12-8
  вместе с UI подписки.
- **D4. `fmt/CustomOutboundFmt.kt` и `fmt/MasqueFmt.kt` не взяты** — требуют
  `EConfigType.CUSTOM_OUTBOUND` / `EConfigType.MASQUE` и `NetworkType.MASQUE`, которых у нас нет
  (T12-5/T12-6 добавят их вместе с DTO/ядром). Отложены.
- **D5. `handler/AppNotificationManager.kt`, `util/ZipUtil.kt`, `handler/WebDavManager.kt`,
  `handler/UpdateCheckerManager.kt`** — не взяты (Q-5).
- **D6. 4 add/add теста не объединены в этой партии.** После revert'а `src/test` к `HEAD` в них наш
  (U1) вариант; апстримные методы проверяют непереносимый код. Объединение — вместе с кодом
  (T12-9 для `Hysteria2FmtTest`/`V2rayNFmtTest`/`CoreConfigProcessRuleTest`, T12-8/9 для
  `DnsServerListTest`).
- **D7. Апстримные `ui/AGENTS.md`, `ui/CLAUDE.md`, `ui/GEMINI.md` (upstream их удалил) —
  восстановлены** (решение 6 `docs/state/u1.md`: `1aa63296` не берём).
- **D8. `profileEntry.kt`/`SubscriptionUsageInfo.kt`/`SubscriptionInfoParser.kt`/`Base64Util.kt`
  пока не используются** в коде приложения — это задел T12-8 (U1-11), покрыт двумя новыми
  тестами (13 тестов). Компилируются и не тянут `vm`/`ui/mobile`/root/TV.
- **D9. Ветка не запушена, merge не закоммичен** (по поручению): `MERGE_HEAD` на месте, индекс
  застейджен. `git merge --abort` не делался.
- **D10. Сабмодули не тронуты**: `AndroidLibXrayLite` = `00e805b` (v26.12.22, обновлять нечего),
  `hev-socks5-tunnel` = `d9dca26c` (2.18.0; апстримный 2.21.0 указатель откатан) — T12-11.

## §5. Риски и остатки

1. **«Догон» пока только исторический.** Merge-коммит с двумя родителями делает `upstream/master`
   предком ветки, но содержимое 214 коммитов НЕ перенесено: diff против `HEAD` = 6 добавленных
   файлов. Вся функциональность апстрима идёт тематическими T12-4…T12-14 (отчёт 88 §6.1). Это
   осознанный выбор §6.0; в отчёте 90 и в `docs/state/t12.md` это надо повторить, чтобы «догнали
   214 коммитов» не читалось как «перенесли 214 коммитов».
2. **Следующий merge с upstream потребует той же процедуры** (drop-list): ветка теперь родня
   upstream, но наши пути/архитектура не совпадают.
3. **Дублирование Base64-логики**: `util/Base64Util.kt` рядом с нашим `util/EncodingUtils.kt`/
   `JsonUtil` — на T12-10 свести (или явно оставить один).
4. **Мёртвые пока классы** (`SubscriptionInfoParser`, `SubscriptionUsageInfo`, `ProfileEntry`,
   `Base64Util`) — 4 файла в APK, ~217 строк; на T12-8 подключаются. Если оркестратор захочет
   «чистый merge» — их можно вынуть из merge-коммита и перенести в T12-8 (тогда UNIT вернётся к
   126/788).
5. **Не проверено на устройстве** ничего: эта партия — только дерево/индекс/сборка. `ca8fcf7` не
   трогался, APK на устройство не ставились (код идентичен базлайну, размеры APK совпали
   байт-в-байт).
6. **Зависший фоновый процесс Gradle** `bg_1365` (первый `compileFdroidDebugKotlin` напечатал
   `BUILD SUCCESSFUL`, но оболочка не завершилась; `background_stop` не смог убить). На прогоны не
   влиял (lint/assemble шли следом и завершились успешно), но при следующей партии стоит проверить
   `background_reap`/`Get-Process java`.

## §6. Дальше (следующие партии)

Порядок из отчёта 88 §6.1 (после merge-коммита оркестратора):

1. **T12-12 — хвосты T11** (быстро): D87-1 — `[HomeFocus] start focus ok` не пишется в `/log`
   (`ui/main/HomeScreen.kt:152`), C10 (двухступенчатый Back при VPN выкл), C11 (переключатель Gist
   с пульта), C12 (профиль с routing pack `packs=1`), «Настройки» с пульта (`dpad_center`).
2. **T12-14 — версия** (Q-3): `versionName 2.3.10 → 2.4.9`, `versionCode 750 → 769`, строки
   «version» в `values/strings.xml` (+`values-ru`).
3. **T12-4 — Mux** (`679d634b`): `ProfileItem`/`SubscriptionItem`/`V2rayConfig`/`AppConfig`,
   `core/CoreOutbound*Builder`, `V2rayNShareItem`, `fmt/{VmessFmt,VlessFmt}`, Compose-поля в
   `ui/server/*`, строки, тест `CoreOutboundBuilderMuxTest` (файл апстрима — вернуть).
4. **T12-5 — xdrive + MASQUE/WARP** (`9a60ca10`, `b17fd69d`): `EConfigType.MASQUE/CUSTOM_OUTBOUND`,
   `NetworkType.MASQUE`, `fmt/MasqueFmt.kt` + `MasqueFmtTest` (файлы уже готовы в апстриме —
   вернуть из `upstream/master`), `CoreOutboundBuilderXdriveTest`.
5. **T12-6 — custom outbound JSON** (`1b45020c`) + `fmt/CustomOutboundFmt.kt` + `CustomFmtTest`/
   `CustomOutboundFmtTest`, сверить с нашим `core/CoreConfigCustomBuilder.kt`.
6. **T12-7 — WireGuard-фичи, port-hopping interval, udphop, per-app switch, gecko-reset**.
7. **T12-8 — подписки (дробить на 2–3)**: подключить `SubscriptionInfoParser`/`SubscriptionUsageInfo`
   (U1-11) в `AngSubscriptionUpdater`/`SubscriptionUpdater`, инфо-бокс в Compose-карточке группы,
   расширенные опции обновления, кнопка обновления у подписки, чистка/сортировка после теста,
   импорт v2rayN, кэш профилей; иконки `ic_refresh_24dp`/`ic_stopwatch_24dp` вернуть сюда же;
   объединить `DnsServerListTest`.
8. **T12-9 — правила/DNS сверх U1**: уникальные ID правил, импорт ruleset по URL; объединить
   `Hysteria2FmtTest`, `V2rayNFmtTest`, `CoreConfigProcessRuleTest`; `dto/entities/RulesetItem.kt`
   только без `policyGroup`.
9. **T12-10 — geo-ассеты, Base64/Language**: `assets/custom_routing_*` (сверить с паками T3),
   свести `Base64Util` с нашим `EncodingUtils`; Q-7 — переводы/Language-enum не берём.
10. **T12-11 — `hev-socks5-tunnel` 2.18.0 → 2.21.0** + `make tunnel`/`make deploy`.
11. **T12-13 — инфра**: guard «AAR ↔ сабмодуль» (`16268645`) в `Makefile`; исправить
    «xray-core v26.11.9» → `v26.12.22` (`cb0b20ee851d`) в `docs/state/u1.md`.

Не берём (зафиксировано): `ui/tv/**` + `androidx.tv:tv-material` (Q-8), `vm/**`, `ui/mobile/**`,
`root/**`, `ui/shortcut/**`, `res/layout`, `policyGroup`, переводы (Q-7), WebDAV/update-checker/
`AppNotificationManager`/`ZipUtil`/QR (Q-5), `xray-core main` (Q-4), тулчейн (Q-2).

## §7. Состояние для следующего агента

**Что уже в ветке/индексе:**

- Ветка `clean-core-upstream-20261230` (от `clean-core` @ `cdebda5e`), **merge-состояние не
  закоммичено**: `MERGE_HEAD` = `49a17b3da81381fd7e22a23617f71a6bb4988831`; индекс застейджен;
  staged-diff против `clean-core` = 6 добавленных файлов (§3.1); неразрешённых конфликтов нет.
- Файлы в рабочем дереве: 6 новых (`ProfileEntry.kt`, `SubscriptionUsageInfo.kt`,
  `SubscriptionInfoParser.kt`, `Base64Util.kt` + 2 теста) и отчёт 89 (`??`).
- Сборка/тесты на этом состоянии зелёные: compile OK, UNIT 128/801/0/0/1, lint 0 / 287,
  assemble fdroid+tv OK, `test_app_ui.py` 103 OK.

**Что делать первым:**

1. Оркестратор: проверить `git status --short` (6 `A `), `git rev-parse MERGE_HEAD`, затем
   `git commit -F <msg>` (merge-коммит с двумя родителями; НЕ `git commit --amend`) и
   `git push -u origin clean-core-upstream-20261230`.
2. Следующая партия этапа 2: **T12-12** (хвосты T11) → **T12-14** (версия) → **T12-4** (Mux) →
   **T12-5** (xdrive+MASQUE) → **T12-6** → **T12-7** → **T12-8** (подписки, дробить) → **T12-9** →
   **T12-10** → **T12-11** (hev 2.21.0) → **T12-13**.
3. На каждую задачу: `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache`,
   `:app:lintFdroidDebug` (0 errors, ≤287 warnings — порог можно пересчитать, если новая фича
   добавляет легитимные ресурсы), `:app:assembleFdroidDebug :app:assembleTvDebug`, грепы 7 запретов
   по изменённым файлам = 0, `scripts/ui/test_app_ui.py` 103 OK при правках UI.
4. Проверить и почистить зависший процесс Gradle от этой партии (`background_reap` или
   `Get-Process java`) — перед первым прогоном Gradle.

**Тулчейн не менялся** (Q-2): agp 9.4.1 / kotlin 2.4.20 / composeBom 2026.09.00 / Gradle 9.8.0 /
coil 3.6.3 / compileSdk 37 / NDK 28.2.13676358, версия `750`/`2.3.10`, флейворы наши.

## Партия 2 (T12-12 + T12-14 + T12-13)

Дата: 2026-12-30. Ветка `clean-core-upstream-20261230`, HEAD `898eb916`, дерево чистое до старта.
Только правки в рабочем дереве, **без коммита**; устройство `ca8fcf7` не трогалось; тулчейн не
поднимался (agp 9.4.1 / kotlin 2.4.20 / BOM 2026.09.00 / Gradle 9.8.0 / coil 3.6.3 / compileSdk 37).
Запрещённое clean-core не возвращалось, новых зависимостей нет.

### 8.1. T12-12, D87-1 — строка `[HomeFocus] start focus ok` в `/log`

**Причина (подтверждена по коду):** `ui/main/HomeScreen.kt` начинал эффект стартового фокуса с
`if (!startFocusWanted(0L)) return@LaunchedEffect`. `startFocusWanted(0)` = `shouldProbeStartFocus(0)` =
`windowFocused && !hasAnyFocus`, т.е. эффект молча выходил именно тогда, когда фокус **уже** стоял на
экране — а на устройстве его обычно поднимает нудж `MainActivity.onWindowFocusChanged(hasFocus=true)`
(`android.R.id.content`) ещё до старта эффекта. Плюс тикеты `startFocusTicket` (ON_START, ON_RESUME,
смена фокуса окна) отменяют предыдущую итерацию эффекта в `delay()` сторожа, и строка не пишется
вообще.

**Правка (минимальная, чистое ядро — `HomeGate.kt`):**

- `HomeGate.kt`: новый чистый тип `enum class StartFocusLogOutcome { OK, FAILURE, NONE }`,
  `startFocusLogOutcome(focused, okLogged)` (фокус есть и ещё не писали → `OK`; фокус есть и уже
  писали → `NONE`; фокуса нет → `FAILURE`) и `startFocusOutcomeLogLine(outcome, stats, focused,
  windowFocused, viewFocused, elapsedMillis, viewSelfFocused, focusOwner): String?` — формат ok-строки
  прежний (`startFocusOkLogLine`, поля `probes/requestAccepted/moveFallbacks/viewFocusAsks/focused/
  windowFocused/viewFocused/viewSelfFocused/focusOwner/N ms`), отказ — прежняя `startFocusLogLine`.
- `HomeScreen.kt`: эффект больше не выходит при уже стоящем фокусе — пропускает только окно без
  фокуса (`if (!windowInfo.isWindowFocused) return@LaunchedEffect`); тогда сторож делает 0 пробов и
  пишет ровно одну ok-строку («фокус поднял нудж», `probes=0`). Флаг `startFocusOkLogged`
  (`remember { mutableStateOf(false) }`) держит ok-строку **одной на эпизод**: тикеты одного старта
  её не дублируют, а сброс идёт при потере фокуса окна (сворачивание) — на возврате экрана снова
  одна ok-строка. Строка отказа пишется как раньше.
- Поведение фокуса не менялось: `startFocusWanted`/`shouldRequestStartFocus`/`shouldProbeStartFocus`,
  сторож `watchStartFocus`, `retryFocus`, `probeStartFocus`, `plusViewFocusAsk`, `dpad`-рамка,
  нудж `MainActivity.onWindowFocusChanged` — без изменений; `SideEffect` с `DpadBackController`
  не тронут.

**Тесты (JVM, `app/src/test/.../ui/main/HomeLayoutFocusTest.kt`, +5):**

1. `a start focus that has landed writes exactly one ok line per episode` — `OK` затем `NONE`.
2. `an episode without focus keeps the failure line of report 82` — `FAILURE` при обоих `okLogged`.
3. `the ok line of an episode raised by the window nudge names every field of report 85` — ok-строка
   с `probes=0`, `focused=[toggle]`, `focusOwner=composeView`, `0 ms…`.
4. `an episode whose focus never landed writes the failure line and not the ok line` — отказ
   (`probes=81`, `focused=[]`, без `start focus ok`).
5. `an episode that already wrote its ok line gets no second line` — `NONE` → `null`.

### 8.2. T12-12, C10 — двухступенчатый Back при VPN выкл (проверка по коду)

Дефекта нет. `ui/compose/DpadBackPolicy.kt`: `BackContext` не содержит состояния сервиса
(`hasOverlay`, `isDrawerOpen`, `isFocusOnToggle`, `isHomeScreen`, `canReturnHome`), `resolveBack`
не читает ни `isRunning`, ни VPN/настройки (грепом по `ui/compose/*.kt` — 0 вхождений
`isRunning|isVpn|PREF_VPN`). Значит политика (`overlay → drawer → focus toggle → ReturnHome →
MoveTaskToBack`; на HomeScreen — сразу `MoveTaskToBack`) от VPN не зависит и при VPN выкл работает
так же. Покрытие — `DpadBackPolicyTest` (16 тестов, в т.ч. «start screen minimizes on the first
back», «main screen opened from the start screen returns home at the root»). Кода не менял.

### 8.3. T12-12, C11 — переключатель «Передавать конфиги Gist» с пульта (проверка по коду)

Дефекта нет. `ui/main/NearbySharingScreen.kt`: `NearbyGistToggle` рисуется в основном столбце
всегда (не за гейтом стадии), `Switch(checked=…, onCheckedChange=…, enabled=idle)` —
`Material3 Switch` с `onCheckedChange != null` сам focusable (`Modifier.toggleable`), на нём
`Modifier.dpadFocusRing()`; он идёт в порядке фокуса сразу за кнопкой «Принять» (`dpadFocusRing`),
стартовый фокус экрана — на кнопке «Отправить» (`sendFocusRequester`, `LaunchedEffect`) — не тронут.
`DPAD_CENTER`/Enter по сфокусированному `Switch` даёт `clickable`-обработку (toggle). Кода не
менял.

### 8.4. T12-12, «Настройки» с пульта (C13 отчёта 87)

**Найдено:** `ui/settings/SettingsActivity.kt` не имел ни стартового фокуса, ни нуджа фокуса окна
(в отличие от `MainActivity.onWindowFocusChanged`, отчёт 86) — на пульте, где окно в touch mode и
фокус не отдан фреймворком, экран «Настройки» был без точки входа для D-pad.

**Правка (минимальная):**

- `SettingsActivity.kt`: `override fun onWindowFocusChanged(hasFocus)` — тот же нудж
  `content.requestFocusFromTouch()` (`android.R.id.content`), что в `MainActivity`; в
  `SettingsScreen` — `FocusRequester` + `LaunchedEffect(Unit) { retryFocus(shouldRetry = { !hasAnyFocus })
  { runCatching { startFocusRequester.requestFocus() }.getOrDefault(false) } }`; `hasAnyFocus`
  снимается с `Modifier.onFocusChanged { hasAnyFocus = it.hasFocus }` на `Column` (пользователь,
  уже ушедший по списку, фокус не теряет). `retryFocus` — существующий чистый хелпер из
  `ui/main/HomeGate.kt` (без нового кода).
- `SettingsUiGroups.kt`: `UiSettingsGroup(..., modifier: Modifier = Modifier)` передаёт модификатор в
  `CollapsiblePreferenceGroupHeader` — стартовый фокус получает заголовок первой группы «UI»,
  `dpad_down` от него идёт по строкам.

Тест на чистую часть невозможен (вся правка — Compose/Android-фокус); JVM-часть (`retryFocus`)
уже покрыта (`HomeLayoutFocusTest`: «the FAB start focus keeps asking…», «the FAB start focus stops
as soon as the triangle holds the focus»). Проверка на устройстве — этап 3 (отчёт 90).

### 8.5. T12-12, C12 — профиль с routing pack `packs=1` (проверка по коду)

Дефекта нет (как и в отчётах 82/87). `smartpool/SmartPoolRoutingPlan.kt`: `applySelection()` при
непустом `smartPoolRoutingPackIds` пишет `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: routing packs
applied: packs=…, selected=…, added=…, dropped=…, capped=…")`; `rulesFor()` вызывает
`applySelection` (`SmartPoolManager.kt:201`, `core/CoreConfigCustomBuilder.kt:22`), а
`statusSummary()` (`SmartPoolManager.kt:297`) кладёт `packs`/`rules` в `routingSummary`, которое
`SmartPoolStatusServer.kt:353` отдаёт как `/status.routing`. На старте отчёта 87 `routing={packs:0,
rules:0}` — это профиль без выбранного пака, а не дефект. Кода не менял.

### 8.6. T12-14 — версия приложения (Q-3)

- `V2rayNG/app/build.gradle.kts:16-17`: `versionCode = 769`, `versionName = "2.4.9"`.
- Схема флейворов не менялась и даёт растущие коды: fdroid `5_000_000 + 100*versionCode + abi` →
  arm64-v8a **5_076_901** (было 5_075_001, на устройстве fdroid 2.3.10/750), tv
  `1_000_000*4 + versionCode` → **4_000_769** (было 4_000_750, на устройстве tv 2.3.10/4000750) —
  `adb install -r` пройдёт.
- Отображаемая версия берётся из `BuildConfig.VERSION_NAME` (`ui/AboutActivity.kt:64`,
  `util/HttpUtil.kt:62` UA), строк «2.3.10» в `res/values*/strings.xml` и в Kotlin-коде приложения
  **нет** (грепы по `res/**/*.xml` и `src/main/**/*.kt`: только fallback
  `smartpool/crash/CrashReportPayload.kt:20 getOrDefault("2.3.10")`, который трогать не стал —
  значение подставляется только если `BuildConfig` недоступен, тесты задают `appVersionName`
  явно).
- Имена APK после сборки (блок `applicationVariants.all` не менялся):
  `v2rayNG_2.4.9-fdroid_arm64-v8a.apk`, `v2rayNG_2.4.9_arm64-v8a.apk` — см. §8.9.

### 8.7. T12-13 — инфра

- **`Makefile`: guard «AAR ↔ сабмодуль» (по мотивам upstream `16268645`, #6608).** Добавлены
  переменные `SUBMODULE_CORE_POINTER` (`git ls-tree HEAD AndroidLibXrayLite`), `SUBMODULE_CORE_HEAD`
  (`git -C AndroidLibXrayLite rev-parse HEAD`), `AAR_STAMP = V2rayNG/app/libs/libv2ray.aar.commit`
  и цель `guard_aar` (`.PHONY`), включённая в `deploy: guard_aar`:
  - указатель сабмодуля ≠ записанному в родителе → `[FATAL]` + exit 1 (подсказка `git add AndroidLibXrayLite`);
  - `libv2ray.aar` нет → `[WARN]`;
  - штампа `.commit` нет (AAR принесён руками) → `[WARN]`, при `AAR_GUARD_STRICT=1` → `[FATAL]`;
  - штамп ≠ `HEAD` сабмодуля → `[FATAL]` («APK повезёт чужое ядро; пересоберите `make core`»);
  - штамп совпал → `[OK]`.
  `make core` после успешной сборки пишет штамп `$(APP_LIBS_DIR)/libv2ray.aar.commit`
  (`git -C AndroidLibXrayLite rev-parse HEAD`), `make deploy` перештамповывает его при копировании
  AAR, `make clean` штамп удаляет.
- **Проверки Makefile (msys bash):** `make -n core` — exit 0; `make -n deploy` — exit 0 (guard
  печатается первым); реальный `make guard_aar` на текущем дереве — `[WARN]` про отсутствующий
  штамп у существующего AAR, exit 0; с подложенным ложным штампом `deadbeef…` —
  `[FATAL] libv2ray.aar was built from deadbeef…, the submodule is at 00e805b…` + `Error 1`
  (тестовый штамп удалён).
- **`docs/state/u1.md`:** «xray-core v26.11.9» → «xray-core v26.12.22 `cb0b20ee851d`» (4 места:
  §решения п.2, U1-4 в батче A — с пояснением, что `v26.11.9` был предыдущим коммитом `b5a3770`,
  и две исторические ссылки на ядро). `docs/state/t12.md` — фактические версии уточнены в секции
  партии 2: сабмодуль `00e805b` = `v26.12.22` (`git describe --tags` = `v26.12.22`, он же
  `v26.12.22-8-g00e805b` при `describe` без тега), xray-core `v26.12.22` (`cb0b20ee851d`).

### 8.8. Проверки партии 2 (числа из артефактов)

| Проверка | Результат |
|---|---|
| `git status --short` | 8 `M`: `Makefile`, `V2rayNG/app/build.gradle.kts`, `HomeGate.kt`, `HomeScreen.kt`, `SettingsActivity.kt`, `SettingsUiGroups.kt`, `HomeLayoutFocusTest.kt`, `docs/state/u1.md` (+ этот отчёт и `docs/state/t12.md`) |
| UNIT `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` | **BUILD SUCCESSFUL** (2m38s); XML `test-results/testFdroidDebugUnitTest/*.xml`: **128 наборов / 806 тестов / 0 failures / 0 errors / 1 skipped** (было 128/801; +5 тестов D87-1) |
| Линт `:app:lintFdroidDebug` | **BUILD SUCCESSFUL** (4m52s); `lint-results-fdroidDebug.txt`: **0 errors / 287 warnings** (порог 287) |
| APK `:app:assembleFdroidDebug :app:assembleTvDebug` | **BUILD SUCCESSFUL** (8m03s): имена `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` (33 210 339 Б, 00:51:11), `v2rayNG_2.4.9_arm64-v8a.apk` (33 210 275 Б, 00:56:41); versionCode fdroid arm64 **5_076_901**, tv **4_000_769** |
| Грепы 7 запретов по изменённым файлам | 0 (`POLICYGROUP|policyGroup`, `res/layout`, `*Binding`, `BaseActivity`, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `V2RayServiceManager`, `VpnService.protect()`, `println(` — 0; единственное совпадение `DIAG` — уже существовавшая строка `SmartSubscriptionLiveDiagnosticsTest` в `Makefile:306`, не из этой партии) |
| `python -m unittest discover -s scripts/ui -p "test_app_ui.py"` | 103 OK (обвязка не тронута) |

### 8.9. APK

- `:app:assembleFdroidDebug :app:assembleTvDebug` → **BUILD SUCCESSFUL in 8m 03s**
  (82 actionable tasks: 16 executed, 66 up-to-date; сборка шла сразу после UNIT-прогона
  `--rerun-tasks`, поэтому dex пересобирались целиком).
- Имена, размеры и время записи (локальное, 2026-12-31):

  | APK | Размер, Б | Время |
  |---|---|---|
  | `fdroid/debug/v2rayNG_2.4.9-fdroid_arm64-v8a.apk` | 33 210 339 | 00:51:11 |
  | `fdroid/debug/v2rayNG_2.4.9-fdroid_armeabi-v7a.apk` | 33 982 579 | 00:51:11 |
  | `fdroid/debug/v2rayNG_2.4.9-fdroid_x86.apk` | 34 981 671 | 00:51:11 |
  | `fdroid/debug/v2rayNG_2.4.9-fdroid_x86_64.apk` | 34 511 453 | 00:51:59 |
  | `fdroid/debug/v2rayNG_2.4.9-fdroid_universal.apk` | 78 638 120 | 00:51:36 |
  | `tv/debug/v2rayNG_2.4.9_arm64-v8a.apk` | 33 210 275 | 00:56:41 |
  | `tv/debug/v2rayNG_2.4.9_armeabi-v7a.apk` | 33 982 515 | 00:56:45 |
  | `tv/debug/v2rayNG_2.4.9_x86.apk` | 34 981 611 | 00:56:35 |
  | `tv/debug/v2rayNG_2.4.9_x86_64.apk` | 34 511 393 | 00:56:39 |
  | `tv/debug/v2rayNG_2.4.9_universal.apk` | 78 638 060 | 00:56:45 |

- `output-metadata.json`: fdroid arm64 `versionCode=5076901`, v7a 5076902, x86_64 5076903, x86
  5076904, universal 5076900 (схема `5_000_000 + 100*769 + abi`); tv все ABI `versionCode=4000769`
  (схема `1_000_000*4 + 769`). Обе версии выше установленных на `ca8fcf7` (fdroid 2.3.10/750 →
  5_075_001, tv 2.3.10/4000750) → `adb install -r` пройдёт.
- Содержимое APK проверено (zipfile): 638 записей, `lib/arm64-v8a/libgojni.so` 35 702 168 Б
  (сжато 13 444 410), `classes*.dex` 20 файлов, `assets/` совпадает с `src/main/assets`
  (`v2ray_config.json`, `v2ray_config_with_tun.json`, `open_source_licenses.html`,
  `PublicSuffixDatabase.list`).
- Размеры меньше базлайна партии 1 (fdroid arm64 33 210 339 vs 34 625 380; tv arm64 33 210 275 vs
  33 790 169) — dex пересобраны с нуля после `--rerun-tasks` (инкрементальный debug-dex рос от
  прогона к прогону); содержимое (ядро, assets) на месте, к правкам партии отношения не имеет.

### 8.10. Отклонения и решения

- **D11.** Ok-строка `[HomeFocus] start focus ok` пишется **один раз на эпизод фокуса**: тикеты
  ON_START/ON_RESUME/окно в одном старте её не дублируют; при сворачивании (окно теряет фокус)
  эпизод закрывается, и возврат экрана даёт новую одну ok-строку. Строка отказа (`[HomeFocus] start
  focus: …`) осталась как была и пишется при каждом неуспешном эпизоде.
- **D12.** D87-1 сделан целиком на стороне `HomeScreen`: `MainActivity` не менялся (нудж фокуса окна
  остаётся как есть). Формат строки не менялся — поля те же, что требовались.
- **D13.** «Настройки» с пульта: выбран стартовый фокус на **заголовке** первой группы (сворачивание
  группы безопаснее случайного `dpad_center` по первому переключателю); экран при этом получил
  такой же нудж фокуса окна, как `MainActivity`. Остальные экраны настроек (`SubSettingActivity`,
  `AboutActivity`, редакторы) не трогал — вне задачи.
- **D14.** `CrashReportPayload` fallback `"2.3.10"` оставлен (не отображаемая версия; тесты задают
  значение явно).
- **D15.** `Makefile` не собирался вживую (`make core` ~14–17 мин) — проверены `make -n core`,
  `make -n deploy`, реальный `make guard_aar` и негативный сценарий с ложным штампом.

### 8.11. Что переносится дальше

Порядок не менялся (отчёт 88 §6.1, отчёт 89 §6): **T12-4** (Mux) → **T12-5** (xdrive + MASQUE/WARP)
→ **T12-6** (custom outbound JSON) → **T12-7** (WireGuard-фичи, port-hopping/udphop, per-app switch,
gecko) → **T12-8** (подписки, дробить; иконки `ic_refresh_24dp`/`ic_stopwatch_24dp` вернуть туда же)
→ **T12-9** (правила/DNS сверх U1) → **T12-10** (geo-ассеты, Base64/Language) → **T12-11**
(`hev-socks5-tunnel` 2.18.0 → 2.21.0 + `make tunnel`/`make deploy`). T12-13 закрыт этой партией
(кроме T12-11-хвоста `hev`-указателя). На этапе 3 (отчёт 90) на устройстве `ca8fcf7` проверить:
строку `[HomeFocus] start focus ok` в `/log` (A2b/A3b), C10/C11/C12 и «Настройки» с пульта
(`dpad_center` по пункту дровера → фокус на первом заголовке → `dpad_down`), `adb install -r`
fdroid 2.4.9 (5_076_901) и tv 2.4.9 (4_000_769).

### 8.12. Состояние для следующего агента

- Изменения партии 2 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `898eb916`): 8 `M`-файлов кода/сборки/доков + отчёт 89 и `docs/state/t12.md`. Коммит и push —
  оркестратор.
- Сборка/тесты зелёные на этом состоянии: UNIT **128/806/0/0/1**, линт **0/287**, оба APK собираются
  (см. §8.9), `test_app_ui.py` **103 OK**, `make -n core`/`make -n deploy`/`make guard_aar` OK.
- Тулчейн и версии библиотек не менялись; версия приложения — `769`/`2.4.9`.
- Устройство `ca8fcf7` не тронуто, APK на него не ставились.

---

## Партия 3 (T12-4 Mux)

Апстрим-коммит: **`679d634b` «Mux (#6534)»** (DHR60, 2026-12-23). В нашем дереве (clean-core) mux-кода
**не было вовсе** (ни `PREF_MUX_*`, ни `outbound.mux`, ни `MuxBean`, ни полей профиля) — портировано
целиком, сразу в новой апстримной схеме.

### 9.1. Что портировано

Апстрим `679d634b` переносит mux из **глобального** `outbound.mux` (`enabled/concurrency/xudpConcurrency`)
в **профильный** `outbound.settings.multiplex` (`maxInnerConns/xudpMaxInnerConns/xudpProxyUDP443/
maxReuseTimes/xudpMaxReuseTimes`) и убирает свитч mux из `SettingsActivity`/`TvSettingsForm`. У нас
глобального mux-свитча не было, поэтому «переезд» выразился в добавлении сразу профильной формы:

| Файл | Что сделано |
|---|---|
| `dto/entities/ProfileItem.kt` | +6 полей после `username`: `muxEnabled: Boolean?`, `muxMaxInnerConns: Int?`, `muxXudpMaxInnerConns: Int?`, `muxXudpProxyUDP443: String?`, `muxMaxReuseTimes: Int?`, `muxXudpMaxReuseTimes: Int?` (все nullable с дефолтом `null` → старые профили MMKV/JSON читаются без миграции) |
| `dto/V2rayConfig.kt` | `OutboundBean.OutSettingsBean`: новое поле `var multiplex: MuxBean? = null` + вложенный `data class MuxBean(maxInnerConns, xudpMaxInnerConns, xudpProxyUDP443, maxReuseTimes, xudpMaxReuseTimes)`; `outbound.mux` (как у апстрима до `679d634b`) не вводился |
| `AppConfig.kt` | +`DEFAULT_MUX_MAX_INNER_CONNS = "8"`, `DEFAULT_MUX_XUDP_MAX_INNER_CONNS = "8"` (апстрим в этом коммите удаляет `PREF_MUX_*` и `DEFAULT_MUX_XUDP_CONCURRENCY` — у нас их нет) |
| `core/CoreOutboundBuilder.kt` | `convert()` → `applyMuxSettings(outbound, profileItem)` (порт `updateOutboundWithGlobalSettings`): mux только для `vless`/`vmess` и только при `network != xhttp`; при `muxEnabled` пишется `settings.multiplex` (`maxInnerConns` по умолчанию 8 и `xudpMaxInnerConns` по умолчанию 8); при XTLS-flow (`vless` + непустой `flow`) TCP-пул не задаётся (`maxInnerConns`/`maxReuseTimes` = null) — «Vision владеет TCP-потоком»; `xudpProxyUDP443` проходит только как `reject|allow|skip`; выключенный mux/неподходящий протокол → `settings.multiplex = null`; исключение логируется `LogUtil.e` и роняет конвертацию (как у апстрима) |
| `core/CoreConfigManager.kt` | `postProcessForSpeedtest()` чистит `settings?.multiplex` у всех outbounds (апстрим: у всех, кроме xdrive; xdrive у нас появится в T12-5) — latency-конфиг измеряет голый outbound |
| `dto/V2rayNShareItem.kt` | +`MuxExtraObj: V2rayNMuxExtraShareItem?` с `Xray: Mux4Ray(Enabled, MaxInnerConns, XudpMaxInnerConns, XudpProxyUDP443, MaxReuseTimes, XudpMaxReuseTimes)`; `toProfileItem()` переносит их в 6 mux-полей профиля (закомментированный `// val MuxEnabled` убран, как в апстриме) |
| `ui/server/ServerUiState.kt` | +6 mux-параметров конструктора и `mutableStateOf`-свойств, запись в `toProfileItem()` и чтение в `fromProfileItem()` (`muxEnabled = initialConfig.muxEnabled == true`, дефолты `DEFAULT_MUX_*`, `muxXudpProxyUDP443` фильтруется по `reject|allow|skip`, иначе пусто) |
| `ui/server/ServerCommonFields.kt` | новая Compose-секция `CommonMuxFields(state)`: `SettingsSwitchItem` «Использовать мультиплексирование» + при включённом свитче 4 `FormTextField` (TCP max inner conns / TCP max reuse times / XUDP max inner conns / XUDP max reuse times, `KeyboardType.Number`) и `FormDropdownField` UDP/443 (`reject`/`allow`/`skip`) |
| `ui/server/ServerVlessActivity.kt`, `ui/server/ServerVmessActivity.kt` | `CommonMuxFields(uiState)` подключён между протокольными полями и `CommonNetworkFields` (как в апстриме — только VMESS/VLESS) |
| `res/values/strings.xml`, `res/values-ru/strings.xml` | +7 ключей `server_lab_mux_enabled`, `server_lab_summary_mux_enabled`, `server_lab_mux_max_inner_conns`, `server_lab_mux_max_reuse_times`, `server_lab_mux_xudp_max_inner_conns`, `server_lab_mux_xudp_max_reuse_times`, `server_lab_mux_xudp_proxy_udp443` (en+ru, остальные языки не тронуты) |
| `assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json` | убран устаревший блок `"mux": { "enabled": false }` у первого outbound (шаблон парсится в `V2rayConfig` без поля `mux`, как и раньше; правка = апстримной) |
| `test/.../core/CoreOutboundBuilderMuxTest.kt` (новый) | 6 JVM-тестов mux в конфиге: дефолтные пулы и отсутствие старых полей (`enabled/concurrency/xudpConcurrency`), профильные размеры пулов и reuse-лимиты, XTLS Vision (только XUDP-пул), выкл/XHTTP → секции нет, протокол без поддержки mux (trojan) → секции нет, недопустимое значение `xudpProxyUDP443` отбрасывается |
| `test/.../dto/V2rayNShareItemTest.kt` (новый) | 2 теста разбора share-JSON: `MuxExtraObj.Xray` → 6 mux-полей профиля; без `MuxExtraObj` все 6 полей остаются `null` |

Не тронуто: тулчейн, зависимости, `scripts/ui/**`, `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`,
`.gitignore`, `SettingsActivity`/`TvSettingsForm` (глобального mux-свитча у нас нет).

### 9.2. Тесты

- Полный JVM-прогон после удаления `app/build/test-results/testFdroidDebugUnitTest`:
  `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` → **BUILD SUCCESSFUL**;
  XML `test-results/testFdroidDebugUnitTest/*.xml`: **130 наборов / 814 тестов / 0 failures / 0 errors / 1 skipped**
  (было 128 / 806 / 0 / 0 / 1 → +2 набора и +8 тестов: `CoreOutboundBuilderMuxTest` 6 + `V2rayNShareItemTest` 2;
  skipped 1 — прежний).
- Первый прогон партии дал 1 падение в моём же тесте (`vlessVisionFlowOnlyConfiguresXudpPool`:
  `xudpMaxReuseTimes` не задавался в фикстуре) — фикстура дополнена, тест исправлен, не код.

### 9.3. Проверки (числа из артефактов)

| Проверка | Результат |
|---|---|
| `git status --short` | 16 `M` (14 файлов кода/ресурсов + этот отчёт + `docs/state/t12.md`) + 2 `??` (новые тесты) — см. §9.7 |
| UNIT `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` | **BUILD SUCCESSFUL** (1m50s); XML **130 / 814 / 0 / 0 / 1** |
| Линт `:app:lintFdroidDebug` | **BUILD SUCCESSFUL** (5m39s); `lint-results-fdroidDebug.txt`: **0 errors / 287 warnings / 2 hints** (порог warnings ≤287 соблюдён, упоминаний mux в предупреждениях нет) |
| APK `:app:assembleFdroidDebug :app:assembleTvDebug` | **BUILD SUCCESSFUL** (6m22s; 82 задачи: 21 executed, 61 up-to-date). `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` 34 206 717 Б (01:49:46), `v2rayNG_2.4.9_arm64-v8a.apk` (tv) 34 206 605 Б (01:55:14); versionCode fdroid arm64 **5_076_901**, tv **4_000_769** (схемы прежние). Остальные ABI: fdroid v7a 34 978 957 Б / 5_076_902, x86_64 35 507 831 Б / 5_076_903, x86 35 978 049 Б / 5_076_904, universal 79 634 498 Б / 5_076_900; tv v7a 34 978 845 Б, x86_64 35 507 723 Б, x86 35 977 941 Б, universal 79 634 390 Б (все 4_000_769). Рост к партии 2 (33 210 339 Б) — dex пересобран целиком после `--rerun-tasks`, к правкам отношения не имеет |
| Грепы 7 запретов clean-core по добавленным строкам (191 строка) | **0**: `POLICYGROUP|policyGroup` 0, `res/layout` 0, `Binding` 0, `BaseActivity` 0, `V2RayVpnService` 0, `V2rayConfigManager` 0, `V2RayServiceManager` 0, `DIAG` 0, `VpnService.protect` 0, `println(` 0 |
| `python -m unittest discover -s scripts/ui -p "test_app_ui.py"` | **103 OK** (10 с; обвязка не тронута) |

### 9.4. Отклонения

- **D16. Свитч mux в `SettingsActivity`/`TvSettingsForm` не переносился**: апстрим его в этом же коммите
  **удаляет** (mux стал профильным). У нас глобального mux-свитча не было — удалять нечего; `SettingsActivity`
  не трогался.
- **D17. `xdrive`-ветка `buildXdriveMux` не перенесена**: `NetworkType.XDRIVE` в нашем дереве ещё нет —
  это T12-5 (`9a60ca10`). В `applyMuxSettings` оставлено место под неё (сейчас «xdrive не нужен» = обычная
  ветка «не VLESS/VMESS → multiplex нет»); тест `CoreOutboundBuilderXdriveTest` (удаление теста на старую
  `buildXdriveMux`) не переносился — файла и функции у нас нет.
- **D18. `fmt/VmessFmt.kt` / `fmt/VlessFmt.kt` не менялись**: апстрим `679d634b` не добавляет mux в
  `vmess://`/`vless://`-ссылки вовсе (mux живёт только в профиле и в v2rayN-JSON `MuxExtraObj`), так что
  переносить нечего. Экспорт share-ссылок (`fmt/V2rayNFmt.kt`) тоже не тронут — апстрим его в этом коммите
  не менял (запись `MuxExtraObj` при экспорте остаётся будущей задачей, если T12-8 импорт/экспорт v2rayN
  её потребует).
- **D19. `CoreConfigManager.postProcessForSpeedtest`**: у апстрима `multiplex` чистится у всех outbounds,
  кроме xdrive; у нас — у всех (xdrive нет). Когда придёт T12-5, фильтр `.filter { it.streamSettings?.network !=
  NetworkType.XDRIVE.type }` надо вернуть.
- **D20. Дублирующий комментарий в `V2rayConfig.kt`** (`/* Upstream 679d634b: ... */`) — по стилю наших
  DTO-портов; в апстриме комментария нет.
- **D21. `xudpProxyUDP443` при пустом значении**: свитч/дропдаун в Compose-форме стартует с `""`, и такое
  значение не попадает в `settings.multiplex` (фильтр `reject|allow|skip`) — поведение совпадает с апстримом.
- **D22. `toProfileItem` пишет mux-поля для любого протокола** (как в апстриме) — mux применяется только
  к VLESS/VMESS при сборке outbound, остальные протоколы его игнорируют (покрыто тестом `trojan`).

### 9.5. Риски

- **Старые профили**: 6 новых полей — nullable с дефолтами, MMKV/JSON читаются как раньше; профили без mux
  дают `muxEnabled = null` → mux выключен, JSON конфига побайтово прежний (новых ключей в outbound нет).
- **Регресс ядра**: `settings.multiplex` попадает в outbound только при явно включённом свитче; для прочих
  профилей поле `null` и в JSON не пишется (Gson без `serializeNulls`). Протоколы vless/vmess/trojan/ss/
  hysteria2/wireguard/tun/freedom/block не затронуты — `CoreOutboundBuilder.convert` для них получает
  `multiplex = null`.
- **Satellite-поля**: `MuxBean` без `enabled`/`concurrency*`; xray-core в нашем `libv2ray.aar` (`v26.12.22`)
  уже понимает новую схему `multiplex` (апстрим `679d634b` шёл на том же поколении ядра). На устройстве
  не проверялось (T12-этап 3 — по решению оркестратора).
- **Линт**: новые строки используются только в Compose-форме — `UnusedResources` не ожидается (см. §9.3).

### 9.6. Что переносится дальше

Порядок не менялся (отчёт 88 §6.1, отчёт 89 §6, §8.11): **T12-5** (xdrive `9a60ca10` + MASQUE/WARP
`b17fd69d`; сюда же вернуть xdrive-ветку mux и фильтр в `postProcessForSpeedtest`) → **T12-6** (custom
outbound JSON `1b45020c`) → **T12-7** (WireGuard-фичи, port-hopping/udphop, per-app switch, gecko, сброс
размеров) → **T12-8** (подписки, дробить; сюда же `ic_refresh_24dp`/`ic_stopwatch_24dp` и, при
необходимости, экспорт `MuxExtraObj` в `fmt/V2rayN*`) → **T12-9** (правила/DNS сверх U1) → **T12-10**
(geo-ассеты, Base64/Language) → **T12-11** (`hev-socks5-tunnel` 2.18.0 → 2.21.0 + `make tunnel`/`make deploy`).

### 9.7. Состояние для следующего агента

- Изменения партии 3 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `062d310b`): `M` — `V2rayNG/app/src/main/assets/v2ray_config.json`, `.../v2ray_config_with_tun.json`,
  `AppConfig.kt`, `core/CoreConfigManager.kt`, `core/CoreOutboundBuilder.kt`, `dto/V2rayConfig.kt`,
  `dto/V2rayNShareItem.kt`, `dto/entities/ProfileItem.kt`, `ui/server/ServerCommonFields.kt`,
  `ui/server/ServerUiState.kt`, `ui/server/ServerVlessActivity.kt`, `ui/server/ServerVmessActivity.kt`,
  `res/values/strings.xml`, `res/values-ru/strings.xml`; `??` — `test/java/com/v2ray/ang/core/CoreOutboundBuilderMuxTest.kt`,
  `test/java/com/v2ray/ang/dto/V2rayNShareItemTest.kt`; плюс этот отчёт и `docs/state/t12.md`. Коммит и
  push — оркестратор.
- Сборка/тесты зелёные на этом состоянии: UNIT **130/814/0/0/1**, линт **0/287** (+2 hints), оба APK
  собираются (см. §9.3: fdroid arm64 34 206 717 Б vc 5_076_901, tv arm64 34 206 605 Б vc 4_000_769),
  `test_app_ui.py` **103 OK**.
- Тулчейн и версии библиотек не менялись; версия приложения — `769`/`2.4.9`.
- Устройство `ca8fcf7` не тронуто, APK на него не ставились; в этом дереве mux-настройки живут только в
  редакторе профиля (VMESS/VLESS) и в `settings.multiplex` outbound.

## Партия 4 (T12-5 xdrive + MASQUE)

### 10.1. Что портировано — xdrive (апстрим `9a60ca10`, «Add xdrive transport support #6464»)

Наше дерево = clean-core + 6 additive-файлов, у апстрима пути и раскладка другие: `StreamSettingsBean`
живёт в `dto/V2rayStreamSettings.kt` (не в `dto/V2rayConfig.kt`), outbound-билдеры разнесены на
`core/CoreOutboundBuilder.kt` + `CoreOutboundProtocolBuilder.kt` / `CoreOutboundTransportBuilder.kt` /
`CoreOutboundTlsBuilder.kt`, редактор профиля — Compose в `ui/server/*` (у апстрима
`ui/mobile/server/*`). Поэтому правки перенесены вручную по файлам.

- `enums/NetworkType.kt`: `+MASQUE("masque")`, `+XDRIVE("xdrive")` (построчно; `QUIC` по-прежнему
  закомментирован).
- `AppConfig.kt`: `+XDRIVE_SERVICE_GOOGLE_DRIVE = "google-drive"`.
- `dto/entities/ProfileItem.kt`: `+xdriveService: String?`, `+xdriveSecrets: String?`,
  `+xdriveExtra: String?` (все nullable → старые профили MMKV/JSON читаются без миграции).
- `dto/V2rayStreamSettings.kt` (у апстрима `dto/V2rayConfig.kt`): `XdriveSettingsBean` из
  `0969f2ad` **приведён к форме `9a60ca10`** — все поля optional (`service`/`remoteFolder`/`secrets`
  стали nullable, иначе extra-JSON не десериализовать), добавлены `segmentBytes`, `pollIntervalMs`,
  `sessionTtlSeconds`, `holeTimeoutMs`, `template: JsonObject?`, `s3: S3Bean(endpoint, region, bucket,
  pathStyle)`, `xmux: XmuxSettingsBean`; поле `StreamSettingsBean.xdriveSettings` уже было.
- `core/CoreOutboundBuilder.kt`:
  - `buildXdriveSettings(profileItem): StreamSettingsBean.XdriveSettingsBean?` — `xdriveExtra` →
    `JsonUtil.fromJsonSafe(XdriveSettingsBean)` (невалидный JSON/не объект → `null`), затем
    `xdriveService` (`trim`, пусто → `"google-drive"`, legacy-написание `"Google Drive"` → `"google-drive"`),
    `path` → `remoteFolder`, `xdriveSecrets` → `split(",")` → `trim`/`filter`/`ifEmpty { null }`.
  - `buildXdriveMux(maxInnerConns, xudpMaxInnerConns, xudpProxyUDP443, maxReuseTimes = null,
    xudpMaxReuseTimes = null): OutboundBean.OutSettingsBean.MuxBean` — как у апстрима (наша схема
    `settings.multiplex` из T12-4, а не старый `outbound.mux`): `maxInnerConns > 0` иначе
    `DEFAULT_MUX_MAX_INNER_CONNS` (8), `xudpMaxInnerConns >= 0` иначе `DEFAULT_MUX_XUDP_MAX_INNER_CONNS`
    (8), `xudpProxyUDP443` только `reject|allow` (пустое и `skip` → `null`), `maxReuseTimes`/
    `xudpMaxReuseTimes >= 0`.
  - `applyMuxSettings()`: **первая ветка — xdrive** — при `outbound.streamSettings?.network == xdrive`
    `settings.multiplex = buildXdriveMux(...)` **всегда** (профильный `muxEnabled` на xdrive не влияет:
    Xray-core не грузит xdrive-outbound без Mux); остальные протоколы/транспорты — как в партии 3.
  - `createInitOutbound()`: `+EConfigType.MASQUE` в общий список (`protocol = "masque"`).
- `core/CoreOutboundTransportBuilder.kt`: ветка `NetworkType.XDRIVE.type` →
  `streamSettings.xdriveSettings = CoreOutboundBuilder.buildXdriveSettings(profileItem)`; при `null` —
  `LogUtil.e(..., "Failed to build xdrive settings: extra is not a valid XDriveConfig JSON object")`.
  SNI не вычисляется (xdrive ходит в хранилище, `host` игнорируется) — как у апстрима.
- `core/CoreOutboundProtocolBuilder.kt` (`toOutboundVless`): `flow` обнуляется, если
  `profileItem.network == NetworkType.XDRIVE.type` (Xray-core отвергает VLESS `flow` на xdrive);
  для остальных транспортов `flow` не менялся.
- `core/CoreConfigManager.kt` (`postProcessForSpeedtest`): **возвращён фильтр xdrive** —
  `outbounds.filter { it.streamSettings?.network != NetworkType.XDRIVE.type }.forEach { it.settings?.multiplex = null }`
  (latency-тест по-прежнему снимает mux, но у xdrive его сохраняет); `+import enums.NetworkType`.
- UI Compose (`ui/server/*`):
  - `ServerUiState.kt`: `+xdriveService/xdriveSecrets/xdriveExtra` (конструктор, `mutableStateOf`,
    `fromProfileItem`, `toProfileItem`: пишутся только при `network == xdrive`, пустой сервис →
    `"google-drive"`).
  - `ServerCommonFields.kt`: `FieldOptions + xdriveServiceOptions`; `CommonNetworkFields`: для
    `xdrive` — `FormDropdownField` сервиса (`R.array.xdrive_service`, подпись
    `server_lab_xdrive_service`), **поле host скрыто** (как у апстрима), подпись поля path для xdrive —
    `server_lab_xdrive_remote_folder`, добавлены поля `server_lab_xdrive_secrets` и
    `server_lab_xdrive_extra`.
  - `BaseServerActivity.kt`: `rememberFieldOptions()` → `xdriveServiceOptions =
    stringArrayResource(R.array.xdrive_service).toList()`.
- `res/values/arrays.xml`: `networks` += `xdrive`; новый `string-array xdrive_service`
  (`google-drive`, `s3`, `template`, `local`, `translatable="false"`).
- `res/values/strings.xml` + `res/values-ru/strings.xml`: 4 ключа xdrive (`server_lab_xdrive_service`,
  `server_lab_xdrive_remote_folder`, `server_lab_xdrive_secrets`, `server_lab_xdrive_extra`) en+ru
  (тексты апстримные).
- Тесты: `test/.../core/CoreOutboundBuilderXdriveTest.kt` — 7 тестов из апстрима (`9a60ca10`) +
  3 наших (см. §10.3).

### 10.2. Что портировано — MASQUE/WARP (апстрим `b17fd69d`, «feat(profile): add MASQUE (+WARP) #6402»)

- `enums/EConfigType.kt`: `+MASQUE(12, AppConfig.MASQUE)` — **без `POLICYGROUP`/`PROXYCHAIN`/
  `CUSTOM_OUTBOUND`** (clean-core запрет; файл правился построчно, не копировался).
- `enums/NetworkType.kt`: `+MASQUE("masque")`.
- `AppConfig.kt`: `+MASQUE_LOCAL_ADDRESS_V4 = "172.16.0.2/32"`,
  `+MASQUE_LOCAL_ADDRESS_V6 = "2606:4700:110:8a36::2/128"`, `+MASQUE_LOCAL_REMOTE_DNS`,
  `+MASQUE = "masque://"`.
- `dto/entities/ProfileItem.kt`: `+headers: String?` (JSON-объект заголовков MASQUE).
- `dto/V2rayStreamSettings.kt`: `+StreamSettingsBean.masqueSettings: MasqueSettingsBean?` и сам
  `MasqueSettingsBean(host, path, user, pass, headers: Map<String,String>?, warp: WarpBean)` +
  `WarpBean(privateKey, publicKey, address: List<String>)` (у апстрима — в `dto/V2rayConfig.kt`).
- `core/CoreOutboundProtocolBuilder.kt`: `toOutboundMasque(profileItem): OutboundBean?` —
  `address = getServerAddress(...)`, `port`, `remoteDNS`; `localAddress`/`remoteDNS` делятся на IPv4/IPv6
  по `PREF_IPV6_ENABLED`, дефолты — `MASQUE_LOCAL_ADDRESS_V4/V6` и `MASQUE_LOCAL_REMOTE_DNS`; `warp`
  создаётся, когда задан `secretKey` или `publicKey`; `masqueSettings` = host/path/warp; `headers`
  парсятся строго (объект со строковыми значениями, иначе `LogUtil.e` + `return null`); далее
  `populateTransportSettings` → `populateTlsSettings` (TLS-only, `insecure = false`, `alpn` по умолчанию
  `h3`, `fingerPrint` только при `alpn == "h2"`, `echConfigList = null`, `publicKey = null`).
- `core/CoreOutboundBuilder.kt`: `convert()` → `EConfigType.MASQUE -> toOutboundMasque(profileItem)`;
  `createInitOutbound()` уже отдаёт `streamSettings`, поэтому MASQUE проходит общий mux-фильтр
  (не VLESS/VMESS → `multiplex = null`).
- `fmt/MasqueFmt.kt` (**новый**, из drop-list партии 1): `parse()`/`toUri()` 1:1 с апстримом —
  `masque://secret@host:port/?publickey=…&address=…&dns=…&alpn=…&host=…&path=…&headers=…`, пустой
  query → `null`, `alpn` по умолчанию `h3`, допустимы только `h2`/`h3`, пустой fragment → remarks
  `"none"`, `security = tls`, `network = masque`, `insecure = false`.
- `handler/AngConfigBatchImporter.kt`: `EConfigType.MASQUE.protocolScheme to MasqueFmt::parse` (наш
  парсер-реестр живёт здесь, у апстрима — в `AngConfigManager`); `handler/AngConfigShareManager.kt`:
  `EConfigType.MASQUE -> MasqueFmt.toUri(config)`.
- `handler/CertificateFingerprintManager.kt`: `fetchForManualFill()` — для MASQUE QUIC-запрос по ALPN
  (`"h2" !in alpn || "h3" in alpn`), иначе TLS (как у апстрима); `isFetchable()` не менялся (MASQUE
  всегда `security = tls`).
- UI Compose: `ui/server/ServerMasqueActivity.kt` (**новый экран**): basic-поля + MASQUE-поля
  (host, path, headers, remoteDNS с подсказкой, группа `WARP`: localAddress с подсказкой, privateKey,
  publicKey, finalMask) + TLS-секция (SNI, fingerprint только при `alpn == h2`, ALPN `h2|h3`);
  `validateProtocolConfig()` — строгая проверка `headers` (JSON-объект строк), `security = tls`,
  `insecure = false`, `alpn` нормализуется к `h2|h3`.
  `AndroidManifest.xml`: `<activity android:name=".ui.server.ServerMasqueActivity" …/>`;
  `ui/main/MainActivity.kt`: MASQUE в `importManually()` и `editServer()`;
  `ui/main/MainImportMenu.kt`: пункт `Masque` (`menu_item_import_config_manually_masque`).
- `ui/server/ServerUiState.kt`: `+headers` (пишется только при `configType == MASQUE`), дефолты
  `localAddress`/`remoteDNS` по `configType == MASQUE` (`MASQUE_LOCAL_*`), `isMasque` в `toProfileItem()`
  (secretKey/publicKey/localAddress/remoteDNS — как у `wireguard`).
- Строки en+ru: `server_lab_request_host_masque`, `server_lab_path_masque`,
  `server_lab_masque_warp_settings`, `server_lab_masque_warp_private_key`,
  `server_lab_masque_warp_public_key`, `menu_item_import_config_manually_masque`, а также
  отсутствовавшие у нас `server_lab_local_address_hint` и `server_lab_remote_dns_hint` (нужны
  `supportingText` экрана MASQUE).
- Тесты: `test/.../fmt/MasqueFmtTest.kt` — **порт `MasqueFmtTest` из `37f3b516` 1:1** (7 тестов:
  полный URI, дефолт `h3`, `h2`, отказ `h1`, пустой query, remarks `none`, round-trip).

### 10.3. Тесты

- `test/java/com/v2ray/ang/fmt/MasqueFmtTest.kt` — 7 (порт `37f3b516`).
- `test/java/com/v2ray/ang/core/CoreOutboundBuilderXdriveTest.kt` — 10: 7 из `9a60ca10`
  (dedicated-поля, extra+перекрытие, пустые поля/`google-drive`, невалидный extra, transport без SNI,
  transport при невалидном extra, trim секретов) + 3 наших:
  `xdriveMuxIsAlwaysEnabledAndCoercesRanges` (mux всегда включён, диапазоны: 0/отрицательные/`skip` →
  дефолты/`null`), `xdriveOutboundKeepsMultiplexAndDropsVlessFlow` (полный `convert()`: `flow` снят,
  `xdriveSettings` на месте, `multiplex` 8/8), `vlessFlowSurvivesOnOtherTransports` (tcp+vless flow не
  тронут, mux не появился).
- Итог набора: было 130 наборов / 814 тестов → стало 132 набора / 831 тест / 0 failures / 0 errors / 1 skipped (было 130/814; +2 набора, +17 тестов).
- Поймано прогоном: (а) фикстура xdrive-теста без `server`/`serverPort` → `NumberFormatException` в
  `convert()`; (б) `@BeforeAll`-глушилка `LogUtil.cachedMinPriority = Int.MAX_VALUE` (как в апстримном
  тесте) **протекала** в `SmartPoolLogUtilHookTest` (4 падения) → добавлен `@AfterAll` с восстановлением
  прежнего значения.

### 10.4. Числа (из артефактов)

- UNIT: `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` = **BUILD SUCCESSFUL**;
  `app/build/test-results/testFdroidDebugUnitTest/*.xml` = **132 набора / 831 тест / 0 failures /
  0 errors / 1 skipped** (порог ≥130/≥814 соблюдён; +2 набора, +17 тестов к партии 3).
- Линт: **0 errors / 287 warnings / 2 hints** (BUILD SUCCESSFUL 18m25s; `app/build/reports/lint-results-fdroidDebug.txt`, файл 03:34:45).
  Первый прогон дал 288 warnings: единственное новое — `UnusedResources`
  `R.string.server_lab_xdrive_remote_folder` (`values/strings.xml:148`). Строка подключена по назначению —
  как подпись поля path для xdrive в `ServerCommonFields.CommonNetworkFields` (как у апстрима в
  `BaseServerActivity`), после чего линт вернулся к 287; других новых предупреждений нет.
- APK: (BUILD SUCCESSFUL 6m56s) — `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` 34 209 397 Б, vc 5_076_901, файл 03:11:15; `v2rayNG_2.4.9_arm64-v8a.apk` (tv) 34 209 305 Б, vc 4_000_769, файл 03:14:19; остальные ABI: fdroid universal 79 637 178 Б, armeabi-v7a 34 981 637 Б, x86 35 980 729 Б, x86_64 35 510 511 Б; tv universal 79 637 090 Б, armeabi-v7a 34 981 545 Б, x86 35 980 641 Б, x86_64 35 510 423 Б.
- Грепы 7 запретов clean-core по добавленным строкам изменённых/новых файлов (841 строка) = **0**.
- `python -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` = **103 OK**.

### 10.5. Отклонения и решения

- **D23. `EConfigType.MASQUE` = 12, не 11.** У апстрима `MASQUE(11, …)`, но слот 11 у нас занят
  `SMART_POOL(11, "smartpool")` (clean-core). Взят следующий свободный — 12; значение используется
  только в intent-extra и `fromInt()` (`ProfileItem.configType` — enum, Gson пишет имя), миграции не
  требует. `POLICYGROUP`/`PROXYCHAIN`/`CUSTOM_OUTBOUND` из апстримного `EConfigType.kt` не добавлялись.
- **D24. Экрана MASQUE — свой TLS-блок, без рефакторинга `CommonStreamSecurityFields`.** Апстрим в том
  же коммите первым подкоммитом добавил в общий компонент параметры видимости
  (`showSecuritySelector`/`showFingerprint`/`showAllowInsecure`/`showEchConfigList`). У нас
  `CommonStreamSecurityFields(state, options, scope, buildProfileItem)` без флагов — менять общий
  компонент ради одного экрана не стал: `ServerMasqueActivity` рисует SNI/fingerprint/ALPN сама.
  Функционально то же (выбор security скрыт — всегда TLS, `allowInsecure` скрыт — всегда `false`,
  fingerprint только при `h2`).
- **D25. `toOutboundMasque` не мутирует `ProfileItem`.** Апстрим пишет в профиль
  `network/security/insecure/alpn`; у нас (как `toOutboundHysteria2`, T5-4) используется локальная
  копия `effective` — объект живёт в кэше профилей и в `SmartNodeState`.
- **D26. JSON-валидация `xdriveExtra` при сохранении не добавлена.** У апстрима она в
  `vm/ServerViewModel.kt` (пакета `vm/` у нас нет). У нас так же не валидируется `xhttpExtra`; невалидный
  `xdriveExtra` даёт outbound без `xdriveSettings` + `LogUtil.e` (поведение апстримного билдера).
- **D27. Share-ссылки xdrive не реализованы** — как и у апстрима: «xdrive has no official share-link
  standard yet»; профиль настраивается в редакторе и живёт в полном JSON-конфиге. `V2rayNShareItem`
  xdrive/MASQUE-полей не получил (апстрим их в этих коммитах не добавлял).
- **D28. `ui/tv/**` пропущен** (апстримные `TvOutboundDraft`/`TvOutboundProtocolFields` — у нас
  TV-редактора профилей нет вовсе).
- **D29. `toUri()` MASQUE:** `getQueryDic()` в нашем `FmtBase` не знает `NetworkType.MASQUE` (уходит в
  `else -> {}`), но `dicQuery["type"] = "masque"` пишется до `when` — round-trip проходит (тест
  `masqueUriRoundTrip`).
- **D30. Комментарии-маркеры** `/* Upstream … */` в DTO/коде — по стилю наших портов (партии 1–3).

### 10.6. Риски

- **Старые профили**: все новые поля nullable/с дефолтами — MMKV/JSON читаются как раньше; для
  не-xdrive/не-MASQUE профилей JSON конфига побайтово прежний (Gson без `serializeNulls`).
- **mux на xdrive**: `settings.multiplex` теперь пишется для xdrive **всегда** (в т.ч. когда
  `muxEnabled` выключен) — это требование ядра (Xray-core не грузит xdrive-outbound без Mux).
  В `postProcessForSpeedtest` mux у xdrive сохраняется. Ядро в нашем `libv2ray.aar` (`v26.12.22`)
  xdrive умеет (`9a60ca10` шёл на v26.11.9); **на устройстве не проверялось**.
- **`NetworkType.MASQUE` в `networks`-дропдауне не появился** (массив `networks` = транспорты
  VLESS/VMESS; MASQUE задаётся типом профиля) — выбор «masque» в VLESS-редакторе невозможен, как и у
  апстрима.
- **`EConfigType.MASQUE` в `when`-выражениях без `else`**: проверены все места (`convert`, `editServer`,
  `importManually`, `createInitOutbound`, `shareConfig`, `AngConfigBatchImporter`); `RealPingWorkerService`
  / `SettingsMigrationHelper` / `SmartSubFetcher` трактуют MASQUE как обычный TLS-профиль.
- **Линт**: 12 новых строковых ключей используются в Compose-экранах/меню — `UnusedResources` не
  ожидается (см. §10.4); новых зависимостей/тулчейн не менялись.
- **Откат**: `git revert` коммита партии (все изменения — в одном рабочем дереве, не закоммичены).

### 10.7. Что переносится дальше

Порядок не менялся (отчёт 88 §6.1, отчёт 89 §6/§9.6): **T12-6** (custom outbound JSON `1b45020c`;
сюда же `CustomOutboundFmtTest`/`CustomFmtTest` из `37f3b516`) → **T12-7** (ядро/форматы: WireGuard-фичи
`ffc96144`, port-hopping `3a2af091`/`e10fafe6`, `9ec203cb`, `9e09f9bd`, `8b3145d4`, `d4c3c796`,
`8b4e966a`, `9c71c260`, `278d6ec7`, `600bb254`, подсказки WireGuard `fc926f52`/`e75dd93e`) → **T12-15**
(JSON-дробные `fcacb9cf`) → **T12-8** (подписки, дробить на 3) → **T12-9** (правила/DNS) → **T12-10**
(geo-ассеты, Base64/Language) → **T12-11** (`hev-socks5-tunnel` 2.18.0 → 2.21.0).
Остаток по тестам форматов из `37f3b516`: `SocksFmtTest`, `TrojanFmtTest`, `VlessFmtTest`,
`VmessFmtTest`, `WireguardFmtTest` — в T12-7/T12-10 (адаптировать под наши `fmt/*`).

### 10.8. Состояние для следующего агента

- Изменения партии 4 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `9a6a6895`): `M` — `V2rayNG/app/src/main/AndroidManifest.xml`, `AppConfig.kt`,
  `core/CoreConfigManager.kt`, `core/CoreOutboundBuilder.kt`, `core/CoreOutboundProtocolBuilder.kt`,
  `core/CoreOutboundTransportBuilder.kt`, `dto/V2rayStreamSettings.kt`, `dto/entities/ProfileItem.kt`,
  `enums/EConfigType.kt`, `enums/NetworkType.kt`, `handler/AngConfigBatchImporter.kt`,
  `handler/AngConfigShareManager.kt`, `handler/CertificateFingerprintManager.kt`,
  `ui/main/MainActivity.kt`, `ui/main/MainImportMenu.kt`, `ui/server/BaseServerActivity.kt`,
  `ui/server/ServerCommonFields.kt`, `ui/server/ServerUiState.kt`, `res/values/arrays.xml`,
  `res/values/strings.xml`, `res/values-ru/strings.xml`; `??` — `fmt/MasqueFmt.kt`,
  `ui/server/ServerMasqueActivity.kt`, `test/.../core/CoreOutboundBuilderXdriveTest.kt`,
  `test/.../fmt/MasqueFmtTest.kt`; плюс этот отчёт и `docs/state/t12.md`. Коммит и push — оркестратор.
- Сборка/тесты на этом состоянии: UNIT **132/831/0/0/1**, линт 0/287 (+2 hints), оба APK собираются
  (fdroid arm64 34 209 397 Б vc 5_076_901 03:11:15, tv arm64 34 209 305 Б vc 4_000_769 03:14:19),
  `test_app_ui.py` **103 OK**, грепы запретов 0.
- Тулчейн/версии библиотек и приложения (`769` / `2.4.9`) не менялись; `scripts/ui/**`,
  `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`, `.gitignore` не трогались.
- Устройство `ca8fcf7` не тронуто, APK на него не ставились. Xdrive- и MASQUE-профили на устройстве
  **не проверялись** (этап 3, отчёт 90).

## Партия 5 (T12-15 + T12-6)

### 11.1. T12-15 — JSON-дробные (апстрим `fcacb9cf`, «Keep fractional numbers when saving JSON array subscriptions #6293»)

- `util/JsonUtil.kt` (`toJsonPretty`): `+import com.google.gson.ToNumberPolicy`; в `GsonBuilder` добавлен
  `.setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)`; сериализатор `Double` заменён с
  `JsonPrimitive(src?.toInt())` на
  `when (src) { null -> null; src.toLong().toDouble() -> JsonPrimitive(src.toLong()); else -> JsonPrimitive(src) }`
  — целое пишется как `Long` (больше не обрезается по `Int.MAX_VALUE`), дробное остаётся `Double`.
  Наш файл и апстримный совпадают по API (`toJson`/`fromJson`/`fromJsonSafe`/`toJsonPretty`/`parseString`/
  `parseHeadersToMap`) — правка 1:1, адаптация не потребовалась; комментарий-маркер `Upstream fcacb9cf`
  в коде.
- Тест: `test/java/com/v2ray/ang/util/JsonUtilTest.kt` (**новый**, порт апстримного `JsonUtilTest` 1:1,
  1 тест): `[{"port":443,"tolerance":0.4,"offset":-0.5,"timestamp":1700000000000,"name":"0.4"}]` →
  `toJsonPretty` → `443`, `0.4`, `-0.5`, `1700000000000`, строка `0.4` не тронута.
- Проверка риска (что `Int` не начал сериализоваться как `Double`):
  - `assets/v2ray_config*.json` — только читаются (`fromJson` в `CoreConfigManager.initV2rayConfig`),
    не изменялись;
  - `CoreConfigManager.toConfigResult` / `CoreConfigCustomBuilder.buildV2rayCustomConfig` /
    `SmartPoolConfigBuilder` пишут `V2rayConfig`, где все числовые поля — `Int?` (`port`, `mtu`, `level`,
    `alterId`, `concurrency`, `maxInnerConns`…): `Int` сериализуется прежним `Int`-адаптером Gson,
    `LONG_OR_DOUBLE` — стратегия **десериализации** объекта в `Number`/`Object` (и в `toJsonPretty`-билдере
    она к готовому дереву не применяется), а `Double`-адаптер срабатывает только на реальные `Double`;
  - существующие тесты на `toJsonPretty` (`CoreConfigBlacklistProxyOnlyTest`, `CoreConfigBlacklistRoutingTest`,
    `CoreConfigBlockOutboundTest`, `SmartPoolConfigBuilderBlacklistTest`) зелёные — вывод `V2rayConfig`
    не изменился;
  - единственное поведенческое изменение — дробные `Double` больше не превращаются в `Int` (ради этого
    правка и делалась: `0.4` раньше становилось `0`).

### 11.2. T12-6 — custom outbound JSON (апстрим `1b45020c`, «add support for importing custom outbound configurations from JSON and editing them #6401»)

**Сверка с нашим деревом.** До партии у нас уже было (эквивалент части апстрима):
`core/CoreConfigCustomBuilder.kt` — путь `EConfigType.CUSTOM` (в MMKV лежит **полный** JSON-конфиг,
он же отдаётся ядру), `ui/server/ServerCustomConfigActivity.kt` — Compose-редактор этого raw JSON
(с нумерацией строк), additive `dto/entities/ProfileEntry.kt` (пришёл с merge партии 1).
Нового в апстриме — профиль `CUSTOM_OUTBOUND`: в MMKV лежит **один объект-outbound**, а не полный
конфиг; ядру он отдаётся через обычный `buildUnifiedConfig` (не через custom-путь).

| Пункт `1b45020c` | У нас было | Действие |
|---|---|---|
| `dto/CoreConfigContext.kt`: `ResolvedOutbound.entry`/`resolvedEntries` (`ProfileEntry`) | `profile`/`resolvedProfiles` (`ProfileItem`) | **портировано** (`entry`/`resolvedEntries`; без guid нельзя прочитать raw outbound из MMKV) |
| `core/CoreConfigContextBuilder.kt`: `resolveOutbound(tag, ProfileEntry)`, `ProfileEntry(guid, config)` | `resolveOutbound(tag, ProfileItem)` | **портировано** (у нас нет policy-group/proxy-chain и маршрутных outbound-ов — только сигнатуры + гейт `CUSTOM`) |
| `core/CoreConfigManager.kt`: `convertProfile2Outbound(entry)` — `CUSTOM_OUTBOUND` → `decodeServerRaw(guid)` → `fromJsonSafe(OutboundBean)`; `buildOutbounds` по `resolvedEntries`; `remarks` из `entry.profile.remarks` | `CoreOutboundBuilder.convert(profile)` напрямую, `resolvedProfiles` | **портировано** (`convertProfile2Outbound` + `buildOutbounds` + `remarks`); `CoreConfigCustomBuilder` не трогали — `CUSTOM_OUTBOUND` идёт обычным путём, как у апстрима |
| `enums/EConfigType.kt`: `+CUSTOM_OUTBOUND(103, AppConfig.CUSTOM)` | нет | **портировано построчно** (файл не копировался; `POLICYGROUP(101)`/`PROXYCHAIN(102)` clean-core не добавлялись) |
| `extension/_Ext.kt`: `isComplexType()` += `CUSTOM_OUTBOUND` | `CUSTOM`, `SMART_POOL` | **портировано** |
| `fmt/CustomOutboundFmt.kt`: новый | нет | **портировано 1:1** (`parse(str): Pair<ProfileItem, String>`, `remarks = tag ?: now`, `server/serverPort` из outbound, `tag` → `TAG_PROXY`, raw = `toJsonPretty(toJson)` — та же нормализация) |
| `handler/AngConfigManager.kt`: ветка `!contains("outbounds") && contains("protocol")` в разборе custom-конфига | разбор живёт в `handler/AngConfigBatchImporter.kt` (`parseCustomConfigServer`) | **портировано** в наш `AngConfigBatchImporter` (ветка та же, `commitProfiles(listOf(ParsedProfile(config, rawOutbound)), …)`, `ProfileStorageException` пробрасывается; порядок ветвей: полный конфиг → bare outbound → `[Interface]` WireGuard — как у апстрима) |
| `handler/SettingsManager.kt`: ренейм `getServerViaRemarks` → `getProfileEntryViaRemarks` | **функции нет вовсе** (грепом по `src/main` — 0 совпадений; в clean-core маршрутных outbound-ов по remarks нет) | **не применимо**, файл не менялся |
| `ui/main/MainActivity.kt`: `editServer()` — `CUSTOM, CUSTOM_OUTBOUND -> ServerCustomConfigActivity` | только `CUSTOM` | **портировано** |
| `ui/server/ServerCustomConfigActivity.kt`: `configType`, ветка `CUSTOM_OUTBOUND` в сохранении, запись нормализованного raw | Compose-экран, всегда `CUSTOM`/`CustomFmt` | **портировано в наш Compose-экран**: `configType` из профиля (`… ?: CUSTOM`), заголовок `title = configType.toString()`, `saveServer(remarks, content, configType)` (для `CUSTOM_OUTBOUND` — `CustomOutboundFmt.parse` и в `encodeServerRaw` идёт **нормализованный** raw с `tag = proxy`; для `CUSTOM` — `CustomFmt.parse` + исходный текст, как было), `ProfileItem.create(configType)` для нового профиля |
| `ui/server/ServerProxyChainActivity.kt` | файла/типа нет (clean-core) | **не применимо** |

### 11.3. Тесты

- `test/java/com/v2ray/ang/util/JsonUtilTest.kt` — 1 (порт `fcacb9cf`, 1:1).
- `test/java/com/v2ray/ang/fmt/CustomFmtTest.kt` — 2 (порт `37f3b516`, 1:1: полный custom-конфиг с
  одним socks-outbound; пустые `outbounds` → `remarks` не пуст, `server`/`serverPort` = `null`).
- `test/java/com/v2ray/ang/fmt/CustomOutboundFmtTest.kt` — 2 (порт `37f3b516`, 1:1: `tag` → `remarks`,
  `configType == CUSTOM_OUTBOUND`, в raw `"tag": "proxy"`; пустой `{}` → `remarks` не пуст, тег всё равно
  `proxy`).
- Итог набора: было **132 набора / 831 тест** → стало **135 наборов / 836 тестов / 0 failures / 0 errors /
  1 skipped** (+3 набора, +5 тестов). Адаптация тестов не потребовалась — наш `CustomFmt.parse`,
  `OutboundBean` и `ProfileItem` совпали по контракту с апстримными.

### 11.4. Числа (из артефактов)

- UNIT: `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` = **BUILD SUCCESSFUL** (2m40s);
  XML `app/build/test-results/testFdroidDebugUnitTest/*.xml` = **135 наборов / 836 тестов / 0 failures /
  0 errors / 1 skipped** (порог ≥132/≥831 соблюдён).
- Линт: **0 errors / 287 warnings / 2 hints** (`:app:lintFdroidDebug` = BUILD SUCCESSFUL 6m56s;
  `app/build/reports/lint-results-fdroidDebug.txt`, файл 04:25:49) — порог ≤287 соблюдён, новых
  предупреждений (в т.ч. `UnusedResources`/`UnusedImport` по `JsonUtil`/`CUSTOM_OUTBOUND`) нет.
- APK: `:app:assembleFdroidDebug :app:assembleTvDebug` = **BUILD SUCCESSFUL** (6m46s);
  `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` **34 731 412 Б**, vc **5 076 901** (файл 04:29:51);
  `v2rayNG_2.4.9_arm64-v8a.apk` (tv) **34 209 305 Б**, vc **4 000 769** (файл 04:34:13);
  остальные ABI: fdroid universal 80 159 193 Б, armeabi-v7a 35 503 652 Б, x86 36 502 744 Б,
  x86_64 36 032 526 Б; tv universal 79 637 090 Б, armeabi-v7a 34 981 545 Б, x86 35 980 641 Б,
  x86_64 35 510 423 Б. Оба APK: 638 записей, `lib/arm64-v8a/libgojni.so` 35 702 168 Б,
  `zipalign -c 4` = Verification successful.
  **Примечание:** tv-APK по размеру совпадает с партией 4 (`34 209 305` Б), fdroid-APK на 522 015 Б
  больше; содержимое при этом то же (638 записей, dex-суммы двух флейворов различаются на ~650 Б,
  `resources.arsc` 476 972 vs 476 948) — разница целиком в паддинге упаковки (522 040 Б перед
  `resources.arsc`, `zipalign` его не считает ошибкой), к коду партии отношения не имеет.
- Грепы 7 запретов clean-core по добавленным строкам изменённых/новых файлов (**237** строк) = **0**
  (первый заход дал 1 попадание — слово `POLICYGROUP` в моём комментарии к `EConfigType.CUSTOM_OUTBOUND`;
  комментарий переписан, повторный греп по 237 строкам = 0).
- `python -m unittest discover -s scripts/ui -p "test_app_ui.py"` = **103 OK** (обвязка не трогалась;
  переподтверждено).

### 11.5. Отклонения и решения

- **D31. `EConfigType.CUSTOM_OUTBOUND` = 103** — то же значение, что у апстрима (свободно: у нас заняты
  1–12, 900). Файл правился построчно, `POLICYGROUP`/`PROXYCHAIN` не добавлялись.
- **D32. `ProfileEntry` в `CoreConfigContext`** принят целиком (как у апстрима), хотя в clean-core
  маршрутных outbound-ов по remarks нет: guid нужен `CoreConfigManager.convertProfile2Outbound`, чтобы
  прочитать raw outbound. Изменение внутреннее (`ResolvedOutbound` не сериализуется), затрагивает
  `CoreConfigContextBuilder`/`CoreConfigManager`.
- **D33. Ренейм `getServerViaRemarks` → `getProfileEntryViaRemarks` не выполнялся** — функции в нашем
  дереве нет; репозиториев/вызовов, которые её ожидали, тоже нет.
- **D34. `ServerCustomConfigActivity` остался Compose-экраном** (у апстрима — XML-вёрстка с
  `layoutBinding`): перенесена только логика (`configType`, ветка `CUSTOM_OUTBOUND`, `title`,
  `contentToSave`). `title` добавлен параметром `ServerCustomConfigScreen` (единственный вызов — сам файл).
- **D35. `CustomOutboundFmtTest` / `CustomFmtTest` перенесены 1:1 без адаптации** — контракты `parse`
  и DTO совпали; комментарий-маркер `Ported from upstream 37f3b516` в заголовках тестов.
- **D36. Шаринг `CUSTOM_OUTBOUND` не расширялся** (у апстрима в `1b45020c` тоже): `shareConfig` уходит в
  `else -> ""` (схема `CUSTOM` + пустое тело), `shareFullContent2Clipboard` отдаёт полный JSON-конфиг,
  как для `CUSTOM`.

### 11.6. Риски

- **Старые профили**: `EConfigType` — enum, в MMKV/Gson пишется именем, миграции не требует; новый тип
  появляется только из импорта bare-outbound JSON (`{"protocol": …}` без `outbounds`).
- **Импорт**: ветка `!contains("outbounds") && contains("protocol")` срабатывает только после ветки
  полного конфига (`inbounds`+`outbounds`+`routing`), поэтому обычные custom-конфиги (`CUSTOM`) идти
  прежним путём не перестанут; JSON без `protocol` (например, сломанный `{…}`) даёт `0` как раньше.
- **`{ "protocol": … }` с `inbounds`, но без `outbounds`** попадёт в новую ветку — как у апстрима
  (риск осознанный, поведение апстримное).
- **`CoreConfigContext.ResolvedOutbound`** изменил поля: компилятор проверил все использования (грепом
  по `resolvedProfiles`/`ResolvedOutbound` — только `CoreConfigContextBuilder` и `CoreConfigManager`).
- **Ядро**: outbound из raw JSON ядру отдаётся как есть (тег принудительно `proxy`);
  Xray-core `v26.12.22` любые outbound-ы принимает; **на устройстве не проверялось** (этап 3).
- **`Int`/`Double` в `toJsonPretty`**: `V2rayConfig` не затронут (см. §11.1); риск касается только
  JSON-подписок/конфигов с дробными числами — там теперь сохраняется дробь, а не `0` (исправление).
- **Откат**: `git revert` коммита партии (изменения — в одном рабочем дереве, не закоммичены).

### 11.7. Что переносится дальше

Порядок (отчёт 88 §6.1, отчёт 89 §6/§9.6/§10.7 + аддендум §6): **T12-7** (ядро/форматы: WireGuard-фичи
`ffc96144`, port-hopping `3a2af091`/`e10fafe6`, `9ec203cb`, `9e09f9bd`, `8b3145d4`, `d4c3c796`,
`8b4e966a`, `9c71c260`, `278d6ec7`, `600bb254`, подсказки WireGuard `fc926f52`/`e75dd93e`, при желании
`eed5e2d7` и `0b1ae2ae`) → **T12-8** (подписки, дробить на 3 партии: A — `SubscriptionInfoParser`/
`SubscriptionUsageInfo` + `fe8f0315` + `b6f19bbc` + `ecfc3891`/`d3d4c1ec`; B — `10a9843d` + `a947749b`;
C — `4d4cb71a`/`4395e2d1`/`30431ec2`/`bb59a71c`/`15811812` + `1d28f586` + `35976757`) → **T12-9**
(правила/DNS) → **T12-10** (Base64 `acd876d0`/`c5d9141f`, Language; geo-ассеты — **осознанный пропуск**,
правило владельца) → **T12-11** (`hev-socks5-tunnel` 2.18.0 → 2.21.0).
Остаток тестов форматов из `37f3b516`: `SocksFmtTest`, `TrojanFmtTest`, `VlessFmtTest`, `VmessFmtTest`,
`WireguardFmtTest` — в T12-7.
**T12-15 и T12-6 закрыты.**

### 11.8. Состояние для следующего агента

- Изменения партии 5 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `4bb89f53`): `M` — `core/CoreConfigContextBuilder.kt`, `core/CoreConfigManager.kt`,
  `dto/CoreConfigContext.kt`, `enums/EConfigType.kt`, `extension/_Ext.kt`,
  `handler/AngConfigBatchImporter.kt`, `ui/main/MainActivity.kt`,
  `ui/server/ServerCustomConfigActivity.kt`, `util/JsonUtil.kt`; `??` — `fmt/CustomOutboundFmt.kt`,
  `test/.../fmt/CustomFmtTest.kt`, `test/.../fmt/CustomOutboundFmtTest.kt`,
  `test/.../util/JsonUtilTest.kt`; плюс этот отчёт и `docs/state/t12.md`. Коммит и push — оркестратор.
- Сборка/тесты на этом состоянии: UNIT **135/836/0/0/1**, грепы запретов 0 (237 строк); линт и APK —
  см. §11.4; `test_app_ui.py` **103 OK**.
- Тулчейн/версии приложения (`769` / `2.4.9`) не менялись; `scripts/ui/**`, `AndroidLibXrayLite/**`,
  `hev-socks5-tunnel/**`, `.gitignore`, geo-ассеты не трогались.
- Устройство `ca8fcf7` не тронуто, APK на него не ставились. Профиль `CUSTOM_OUTBOUND` на устройстве
  **не проверялся** (этап 3, отчёт 90).

## Партия 6 (T12-7 ядро/форматы)

Ветка `clean-core-upstream-20261230` @ `87c8cb4f`; изменения — **в рабочем дереве, не закоммичены**.
Тулчейн, версия (`769` / `2.4.9`), `scripts/ui/**`, `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`,
`.gitignore`, geo-ассеты (правило владельца, `docs/state/t12.md`) — не трогались; устройство `ca8fcf7`
не трогалось.

### 12.1. По каждому SHA T12-7

| SHA | Что это | Взято | Файлы в нашем дереве |
|---|---|---|---|
| `37f3b516` | тесты форматов (8 файлов) | 5 из 8 (`CustomFmtTest`, `CustomOutboundFmtTest`, `MasqueFmtTest` взяты в партиях 4–5) | `test/.../fmt/{Socks,Trojan,Vless,Vmess,Wireguard}FmtTest.kt` (новые) |
| `9ec203cb` | сброс несовместимых TCP/KCP-заголовков при смене транспорта | да | `ui/server/ServerCommonFields.kt` |
| `9e09f9bd` | неактивный XHTTP extra не пишется в профиль | да | `ui/server/ServerUiState.kt` |
| `8b3145d4` | незавершённые значения полей переживают восстановление редактора | да | `ui/server/ServerUiState.kt` |
| `278d6ec7` | сброс gecko-размеров пакетов при смене обфускации Hysteria2 | да (с добором UI-части: переключателя обфускации в нашем дереве не было) | `ui/server/ServerHysteria2Activity.kt`, `ui/server/ServerUiState.kt`, строки ×2 |
| `fc926f52` | подсказка у `remoteDNS` WireGuard | да | `ui/server/ServerWireguardActivity.kt`, `fmt/WireguardFmt.kt` |
| `e75dd93e` | подсказка у локального адреса WireGuard + IPv6-endpoint | да | `ui/server/ServerWireguardActivity.kt`, `ui/server/ServerUiState.kt`, `fmt/WireguardFmt.kt`, `core/CoreOutboundProtocolBuilder.kt` |
| `ffc96144` | WireGuard-фичи нового ядра (`targetStrategy`, без `domainStrategy`, без «local») | да | `dto/V2rayConfig.kt`, `core/CoreOutboundProtocolBuilder.kt`, `res/values*/strings.xml` |
| `3a2af091` | глобальный интервал port hopping | да | `AppConfig.kt`, `handler/SettingsMigrationHelper.kt`, `core/CoreOutboundTransportBuilder.kt`, `ui/settings/SettingsCoreAdvancedGroups.kt`, строки ×2 |
| `e10fafe6` | udphop → `finalmask.udp` | да | `dto/V2rayStreamSettings.kt`, `core/CoreOutboundTransportBuilder.kt` |
| `d4c3c796` | убрать `expectIPs = geoipCn` у DNS-сервера для `cnDomains` | **не взято — н/п** | — |
| `8b4e966a` | `calculateRoutingRegionForDns` только по `direct`-паре | да (содержательная часть) | `core/CoreConfigDnsBuilder.kt`, тесты |
| `9c71c260` | общий extra `EXTRA_REFRESH_AFTER_IMPORT` | **не взято — н/п в исходном виде** | — |
| `600bb254` | per-app switch → работающему сервису | **не взято — н/п** | — |
| `eed5e2d7` | автоскролл после сортировки (опционально) | не взято (время) | — |
| `0b1ae2ae` | задержка до IP-lookup (опционально) | не взято (время) | — |

**`37f3b516` — тесты форматов.** Порт 1:1: `SocksFmtTest` (4), `TrojanFmtTest` (3), `VlessFmtTest` (3),
`VmessFmtTest` (4), `WireguardFmtTest` (4) — всего **18 тестов**. Адаптация одна: `VmessFmtTest` через
рефлексию выставляет `LogUtil.cachedMinPriority = Log.VERBOSE`, и без восстановления это значение
протекало в `SmartPoolLogUtilHookTest` (первый прогон упал ровно на нём: `LogUtil.i` чужого тега
перестал молчать) — добавлены сохранение/восстановление поля в `@BeforeEach`/`@AfterEach`.

**`9ec203cb`.** `FieldOptions.headerOptionsFor(network)` (`TCP → tcpHeaderOptions`, `KCP → kcpHeaderOptions`,
иначе `null`); смена сети в `FormDropdownField` при `network != state.network` сбрасывает `headerType` в
`"none"`, если он не входит в набор нового транспорта; `headerOptions` в `CommonNetworkFields` берётся из
`headerOptionsFor`, ветка-заглушка `else -> listOf("---")` убрана.

**`9e09f9bd`.** `toProfileItem`: `xhttpExtra = if (network == NetworkType.XHTTP.type) xhttpExtra.nullIfBlank()
else null` (раньше писался при любом транспорте).

**`8b3145d4`.** `ServerUiState.draftSnapshot()` (сохраняет скрытые поля `xhttpExtra`, `xdriveService/Secrets/Extra`,
`browserDialerMode` и `publicKeyReality`, когда `publicKey == null`) + `Saver` переведён на
`listSaver<ServerUiState, String>` с элементами `[json профиля, mtu, kcpMtu, kcpTti]`, чтобы незаполненные
или недописанные числа не превращались в `null` при восстановлении.

**`278d6ec7`.** В нашем дереве не было переключателя типа обфускации Hysteria2 (только поле
`obfsPassword`), поэтому перенесена и исправляемая UI-часть: в `ServerUiState` добавлены `obfs`,
`minPacketSize`, `maxPacketSize` (читаются в `fromProfileItem`, пишутся в `toProfileItem` только для
Hysteria2); в `ServerHysteria2Activity` — `FormDropdownField` `none/salamander/gecko`, поля пароля и (для
gecko) `min/max packet size`, а при смене типа обфускации gecko-размеры очищаются (логика фикса);
строки `server_obfs_type`, `server_lab_min_packet_size`, `server_lab_max_packet_size` — en + ru.
Сборка outbound (`CoreOutboundTransportBuilder`) уже учитывала `obfs/minPacketSize/maxPacketSize` из U1-8.

**`fc926f52` + `e75dd93e` (подсказки WireGuard).** `ServerWireguardActivity`: `supportingText` у локального
адреса (`server_lab_local_address_hint`, дефолт `V4,V6`) и у `remoteDNS` (`server_lab_remote_dns_hint`,
дефолт `WIREGUARD_LOCAL_REMOTE_DNS`) — сами строки уже были в дереве после партии 4 (MASQUE).
`WireguardFmt`: `localAddress`/`remoteDNS` по умолчанию `""` вместо подстановки констант; `ServerUiState`:
дефолт `localAddress` = `"$V4,$V6"`, в `fromProfileItem` — `localAddress/remoteDNS ?: ""`;
`parseWireguardConfFile` разбирает `[IPv6]:port`; `toOutboundWireguard` (наш адрес сборки WireGuard —
`CoreOutboundProtocolBuilder`, не `CoreOutboundBuilder`) при пустом списке адресов берёт `[V4, V6]` (дальше
фильтр по `PREF_IPV6_ENABLED`, как раньше). `WireguardFmtTest` (round-trip с явными значениями) проходит
без изменений.

**`ffc96144`.** `dto/V2rayConfig.kt`: `OutboundBean.targetStrategy`, удалён `OutSettingsBean.domainStrategy`
(в нашем дереве не использовался нигде — проверено грепом: `domainStrategy` есть только у
`sockopt`/`routing`); `CoreOutboundProtocolBuilder.toOutboundWireguard`: убрана ветка «`local`» (новое ядро
понимает её само), остался только фильтр IPv6; строки `server_lab_remote_dns` (en+ru): убрано упоминание
`"local"`.

**`3a2af091`.** `AppConfig.PREF_HYSTERIA_PORT_HOPPING_INTERVAL = "pref_hysteria_port_hopping_interval"`;
дефолт `"30"` — в `SettingsMigrationHelper.ensureDefaultSettings()` (наш аналог `SettingsManager.init`
апстрима: `SettingsManager` в нашем дереве не содержит `ensureDefaultValue`); поле
`title_pref_hysteria_port_hopping_interval` в Compose-группе `CoreSettingsGroup`
(`ui/settings/SettingsCoreAdvancedGroups.kt`, `SettingsEditItem`); `CoreOutboundTransportBuilder`:
`portHoppingInterval` профиля → глобальная настройка → `"30"`; строки en+ru.

**`e10fafe6`.** `dto/V2rayStreamSettings.kt`: `MaskSettingsBean` += `mode`, `interval`, `remotePorts`;
`QuicParamsBean` без `udpHop`/`UdpHopBean`. `CoreOutboundTransportBuilder` (Hysteria2): саламандра/gecko и
udphop собираются в один список `finalmask.udp` (udphop — `type="udphop"`,
`mode="intervallocal,intervalremote"`, `interval` = число или диапазон `min-max` с минимумом 5,
`remotePorts = portHopping`), `quicParams` остаётся с `brutalUp/Down` и `congestion`. KCP: порядок масок
приведён к апстримному (seed первым, header вторым, без `reverse`; в нашем коде результат был тем же —
это выравнивание кода, не изменение поведения).

**`8b4e966a`.** В нашем дереве region для DNS считает `CoreConfigDnsBuilder.routingRegionFromRulesets`
(вызов из `CoreConfigContextBuilder.calculateRoutingRegionForDns`), правила берутся из
`v2rayConfig.routing.rules`, а не из хранилища rulesets, поэтому из коммита взята содержательная часть:
у обоих правил пары требуется `outboundTag == AppConfig.TAG_DIRECT` (апстрим #6532). Фильтр `enabled`
(у нас нет `decodeRoutingRulesets`) и `excludeRegionDomains` в `buildDnsFromRoutingRules` (в нашем
`CoreConfigDnsBuilder.configureDns` нет правил-доменных DNS-серверов) — н/п. Тесты: в
`CoreConfigDnsRegionTest` паре задан `outboundTag = TAG_DIRECT` и добавлены 2 негативных кейса (ip-правило
с `TAG_PROXY`, domain-правило с `TAG_PROXY`); в `CoreConfigProcessRuleTest` глобальной паре задан
`TAG_DIRECT`. Порядок правил не затронут (`dnsRulesAreAppendedAndNeverPushTheDirectSocksRuleFromIndexZero`
зелёный).

### 12.2. Не взято и почему

- **`d4c3c796`** — н/п: в нашем дереве нет DNS-сервера с `domains = cnDomains` и `expectIPs = geoipCn`
  (DNS собирает `CoreConfigDnsBuilder.configureDns`: domestic-серверы с `finalQuery` + region-серверы с
  `expectIPs = ["geoip:<region>"]`). Удалять нечего, поведение DNS не изменилось; тесты порядка правил и
  `expectIPs` (`CoreConfigDnsRegionTest`) зелёные.
- **`9c71c260`** — н/п в исходном виде: в нашем дереве нет ни константы `EXTRA_REFRESH_AFTER_IMPORT`, ни
  `MainActivity.onNewIntent`; `UrlSchemeActivity` стартует `MainActivity` сразу и импортирует
  асинхронно (`AngConfigManager.importBatchConfig`). Перенос одной константы поведения не меняет;
  полноценный перенос (обновление списка после импорта по URL-scheme) — кандидат в T12-8 вместе с
  обновлением списка/`MainViewModel`.
- **`600bb254`** — н/п: per-app routing в нашем дереве отсутствует (`PREF_PER_APP_PROXY`,
  `PREF_BYPASS_APPS`, `PerAppProxyViewModel` нет — `vm/**` удалён clean-core), `VpnBuilderHelper.configurePerAppProxy`
  только исключает собственный пакет (`addDisallowedApplication`), переключателей per-app в настройках нет.
- **`eed5e2d7`**, **`0b1ae2ae`** (опциональные) — не взяты по времени, переносятся в партию 7/8.

### 12.3. Тесты

Новые наборы (порт `37f3b516`): `SocksFmtTest` (4), `TrojanFmtTest` (3), `VlessFmtTest` (3),
`VmessFmtTest` (4), `WireguardFmtTest` (4) — **+5 наборов / +18 тестов**.
Правки существующих: `CoreConfigDnsRegionTest` (паре `TAG_DIRECT` + 2 негативных кейса по `8b4e966a`,
то же число тестов), `CoreConfigProcessRuleTest` (глобальной паре `TAG_DIRECT`).
Юнит-тестов на UI-правки (Compose-состояние) в проекте нет — они проверяются сборкой, линтом и
компиляцией Compose-экранов; поведение outbound-части (udphop/маски) проверено компиляцией и разбором
diff с апстримом (тестов на гистерию в дереве нет).

### 12.4. Числа (из артефактов)

- **UNIT** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` (каталог
  `app/build/test-results/testFdroidDebugUnitTest` предварительно удалён) = **BUILD SUCCESSFUL**:
  XML **140 наборов / 854 теста / 0 failures / 0 errors / 1 skipped** (было 135/836/0/0/1; +5 наборов,
  +18 тестов).
- **Линт** `:app:lintFdroidDebug` = **BUILD SUCCESSFUL** (2m47s), `app/build/reports/lint-results-fdroidDebug.txt`:
  **0 errors / 287 warnings / 2 hints** (порог 287 соблюдён; предупреждений по добавленному коду нет).
- **APK** `:app:assembleFdroidDebug :app:assembleTvDebug` = **BUILD SUCCESSFUL** (2m16s):
  `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` 34 210 181 Б (vc 5_076_901, файл 05:39:47); `v2rayNG_2.4.9_arm64-v8a.apk`
  (tv) 34 209 981 Б (vc 4_000_769, файл 05:41:22); версия 2.4.9.
- **Обвязка** `python -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` = **103 OK** (9.2s).
- **Грепы 7 запретов clean-core** (`POLICYGROUP|policyGroup`, `res/layout`, `*Binding`, `BaseActivity`,
  `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `VpnService.protect()`,
  `println(`) по добавленным строкам diff (**267** строк) и по 5 новым тестам = **0**.

### 12.5. Отклонения и решения

1. **WireGuard-сборка живёт в `CoreOutboundProtocolBuilder`**, а не в `CoreOutboundBuilder` (как у
   апстрима) — правки `fc926f52`/`e75dd93e`/`ffc96144` внесены туда; `CoreOutboundBuilder` в нашем
   дереве содержит только `createInitOutbound`/mux/xdrive и не требует изменений.
2. **Настройки — Compose**: `SettingsActivity`-эквивалента нет; поле глобального интервала port hopping
   добавлено в `CoreSettingsGroup` (`ui/settings/SettingsCoreAdvancedGroups.kt`). Группы «Fragment»
   (куда апстрим ставит поле рядом) в нашем дереве нет вообще.
3. **Дефолт настройки** прописан в `SettingsMigrationHelper.ensureDefaultSettings()` (наш аналог
   `SettingsManager.init`), т.к. `ensureDefaultValue` в нашем `SettingsManager` отсутствует.
4. **`278d6ec7`** потребовал добора UI-части (переключатель обфускации + gecko-поля + 3 строки), которых
   в нашем дереве не было; без них фикс «сброса устаревших размеров» не имеет смысла.
5. **`8b4e966a`** применён к `CoreConfigDnsBuilder.routingRegionFromRulesets` (наша точка расчёта
   region) вместо апстримного `calculateRoutingRegionForDns` по `decodeRoutingRulesets`; существующие
   тесты пришлось дополнить `outboundTag = TAG_DIRECT` (у апстрима те же данные приходят из хранилища
   rulesets с тегом).
6. **Утечка `LogUtil.cachedMinPriority`** из `VmessFmtTest` (рефлексия портированного теста) ломала
   `SmartPoolLogUtilHookTest`; исправлено восстановлением значения в `@AfterEach`.

### 12.6. Риски

- **`8b4e966a` (поведение DNS).** Если у пользователя последние два глобальных правила — пара
  `geoip:<region>` / `geosite:<region>`, но с `outboundTag = proxy` (а не `direct`), регион больше не
  определяется → `PREF_DNS_VALIDATE_REGION` не добавляет region-серверы с `expectIPs`. Это осознанное
  поведение апстрима (#6532); на устройстве нужно проверить, что при `direct`-паре CN-домены резолвятся
  domestic-DNS с валидацией, а при `proxy`-паре — без region-серверов (этап 3, отчёт 90).
- **`d4c3c796` не применён**: наш DNS-блок не содержит сервера `domains = cnDomains` с
  `expectIPs = geoipCn` — если такой сервер когда-нибудь появится (T12-9), удаление `expectIPs` нужно
  повторить.
- **Hysteria2 `finalmask.udp` (`e10fafe6`)**: `quicParams.udpHop` больше не пишется; вместо него маска
  `udphop` с `mode = intervallocal,intervalremote`. Требует проверки на устройстве с профилем
  `portHopping` (наш APK несёт ядро v26.12.22 — апстрим делал фикс под это же поколение ядра).
- **KCP-маски** (`e10fafe6`): порядок масок выровнен с апстримом формально (поведение совпадало и до
  правки) — отдельного риска нет, но проверить kcp-профиль на устройстве стоит в общем регрессе T12-7.
- **WireGuard-дефолты**: пустой `localAddress`/`remoteDNS` в профиле теперь не заменяется константами в
  редакторе/формате, а подставляется при сборке outbound (`toOutboundWireguard`: `[V4, V6]` для адресов и
  `WIREGUARD_LOCAL_REMOTE_DNS` для DNS, с фильтром по IPv6). Профили, импортированные ранее, получат
  пустые поля в редакторе и увидят подсказку — поведение ядра то же.
- **`targetStrategy`** добавлен в DTO, но нигде не выставляется (как и у апстрима — только поле).
- **UI-правки (`9ec203cb`, `9e09f9bd`, `8b3145d4`, `278d6ec7`) юнит-тестами не покрыты** — только
  компиляция/линт; ручная проверка редакторов на устройстве остаётся на этап 3.

### 12.7. Что переносится дальше

Порядок: **T12-8** (подписки — дробить на 3 партии: A — `SubscriptionInfoParser`/`SubscriptionUsageInfo`
+ `fe8f0315` + `b6f19bbc` + `ecfc3891`/`d3d4c1ec`; B — `10a9843d` + `a947749b` + `4d4cb71a`/
`4395e2d1`/`30431ec2`/`bb59a71c`/`15811812` + `1d28f586`; C — `b8d13bf5`/`f94e9978`/`591cc251`/`6e9dfe2a`
инфо-бокс + возврат иконок `ic_refresh_24dp`/`ic_stopwatch_24dp`) → **T12-9** (правила/DNS сверх U1,
`6e3945ec`) → **T12-10** (Base64 `acd876d0`/`c5d9141f`, Language; geo-ассеты — осознанный пропуск) →
**T12-11** (`hev-socks5-tunnel` 2.18.0 → 2.21.0).
Не взято из T12-7 и переносится: `9c71c260` (обновление списка после импорта по URL-scheme — логично
класть в T12-8 рядом с обновлением списка), опциональные `eed5e2d7` (автоскролл после сортировки) и
`0b1ae2ae` (задержка до IP-lookup). **T12-7 закрыт** по всем коммитам, кроме перечисленных
н/п (`d4c3c796`, `600bb254`) и перенесённых.

### 12.8. Состояние для следующего агента

- Изменения партии 6 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `87c8cb4f`): `M` — `AppConfig.kt`, `core/CoreConfigDnsBuilder.kt`,
  `core/CoreOutboundProtocolBuilder.kt`, `core/CoreOutboundTransportBuilder.kt`, `dto/V2rayConfig.kt`,
  `dto/V2rayStreamSettings.kt`, `fmt/WireguardFmt.kt`, `handler/SettingsMigrationHelper.kt`,
  `ui/server/ServerCommonFields.kt`, `ui/server/ServerHysteria2Activity.kt`,
  `ui/server/ServerUiState.kt`, `ui/server/ServerWireguardActivity.kt`,
  `ui/settings/SettingsCoreAdvancedGroups.kt`, `res/values/strings.xml`, `res/values-ru/strings.xml`,
  `test/.../core/CoreConfigDnsRegionTest.kt`, `test/.../core/CoreConfigProcessRuleTest.kt`; `??` — 5 новых
  тестов форматов (`test/.../fmt/{Socks,Trojan,Vless,Vmess,Wireguard}FmtTest.kt`); плюс этот отчёт и
  `docs/state/t12.md`. Коммит и push — оркестратор.
- Числа на этом состоянии: UNIT **140/854/0/0/1**; линт — см. §12.4; APK — см. §12.4; `test_app_ui.py`
  **103 OK**; грепы запретов 0 (267 добавленных строк).
- Тулчейн/версия приложения (`769` / `2.4.9`) не менялись; устройство `ca8fcf7` не трогалось; на
  устройстве партия **не проверялась** (этап 3, отчёт 90).

## Партия 7 (T12-8 подписки, партия A)

Ветка `clean-core-upstream-20261230` @ `1eb5f750`; всё перенесено **вручную** в наши файлы
(у апстрима `ui/mobile/**` = наш `ui/**`, `vm/**` у нас нет). Изменения — **в рабочем дереве, не
закоммичены**. Апстрим-база: `refs/remotes/upstream/master` = `49a17b3d`.

### 13.1. Подключение additive-файлов: `SubscriptionInfoParser` + `SubscriptionUsageInfo` (апстрим `b8d13bf5`, только данные/вызовы/хранение, без UI)

`handler/SubscriptionInfoParser.kt` и `dto/entities/SubscriptionUsageInfo.kt` лежали в дереве с партии 1
(merge, отчёт 89 §2.3) и **никем не вызывались** — тест `SubscriptionInfoParserTest` (9 тестов) проверял
парсер в вакууме. Подключено по образцу `b8d13bf5` (в апстриме парсер зовёт `AngConfigManager.updateConfigViaSub`;
у нас путь обновления живёт в `AngSubscriptionUpdater`):

- `dto/entities/SubscriptionItem.kt`: `+usageInfo: SubscriptionUsageInfo? = null` — хранилище как у
  апстрима (JSON внутри элемента подписки в MMKV `SUB`), новых MMKV-хранилищ не заводилось.
- `dto/GroupMapItem.kt`: `+usageInfo: SubscriptionUsageInfo? = null` (тем же коммитом у апстрима) —
  поле-данные для будущего инфо-бокса; **UI его пока не читает** (партия C).
- `ui/main/MainViewModel.kt` (`setupGroupTab`): `GroupMapItem(guid, remarks, it.subscription.usageInfo)`.
- `util/HttpUtil.kt`: `getUrlContentWithUserAgent(request, onResponseHeaders: ((Headers) -> Unit)? = null)`
  — callback только на `isSuccessful` (как у апстрима); наш редирект-гард (`isSameOrigin`/`isHttpsDowngrade`,
  U1-1) не тронут.
- `smartpool/SubUpdateCycle.kt`: `SubFetchAttempt +headers: okhttp3.Headers? = null`.
- `smartpool/SmartSubFetcher.kt`: `fetchRawContentWithCascade(..., onResponseHeaders)`; заголовки прямого
  2xx снимаются в `fetchDirectResponse` и едут в `SubFetchAttempt`, каскад отдаёт их наружу. Уровни
  «через ноду»/эфемерный пул заголовков не несут — там callback не вызывается.
- `handler/AngSubscriptionUpdater.kt` (`updateConfigViaSub`): `captureUsageInfo` собирает
  `Subscription-Userinfo`, `Profile-Title`, `Support-Url`, `Profile-Web-Page-Url` → `SubscriptionInfoParser.parse(...)`;
  лог `📊 [Подписка] Данные аккаунта '<remarks>': used=… total=… expire=… title=… links=…` (без адресов/UUID);
  на успешном обновлении `it.subscription.usageInfo = usageInfo` перед `MmkvManager.encodeSubscription`.
- **Отклонение (осознанное):** запись только если заголовки реально пришли (`usageInfoHeadersSeen`). У
  апстрима обновление всегда прямое, и пустой разбор означает «панель сняла заголовки → бокс исчезает».
  В нашем каскаде подписка часто приходит через ноду/эфемерный пул (заголовков нет) — без флага такие
  обновления стирали бы уже собранные данные аккаунта. Семантика «панель перестала слать → чистим»
  сохранена: пустой разбор при **пришедших** заголовках обнуляет `usageInfo`.
- **Не тронуто:** мимикрия-заголовки (`applyMimicryProfile`), порядок уровней и ЧС цикла в
  `fetchRawContentWithCascade`/`SubUpdateCascade`, `AngConfigBatchImporter.parseBatchConfig` и
  `SubParseTelemetry` (строка `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` на месте),
  `GistSyncManager`, `SmartPoolManager` (`scope`/`normalizeTargetSubId`), `SmartPoolSubUpdateSharedState`.

### 13.2. `fe8f0315` — «Keep the default group when importing a link or QR code (#6635)»

- `handler/AngConfigBatchImporter.kt` (`commitProfiles`): `MmkvManager.saveServerProfiles(keyToProfile,
  rawConfigs, subid, append || subid.isBlank())` + KDoc параметра. Пустой `subid` (ссылка, QR, текст,
  `UrlSchemeActivity`) складывает профили в группу по умолчанию, а `append = false` вычищал её профили
  (кроме SMART_POOL) — теперь импорт без подписки ничего не заменяет; обновление подписки со своим
  `subid` по-прежнему заменяет свои профили.
- Тесты: `test/.../handler/SubscriptionIndexTest.kt` +2 — `importWithoutSubscriptionKeepsDefaultGroupAndSelection`,
  `subscriptionUpdateStillReplacesItsProfiles`. Инфраструктура теста приведена к апстримной: `main`,
  `profiles`, `raws`, `affiliations` — `MockMakers.SUBCLASS` (inline-мок не может `MMKV.lock/unlock` из
  `withProfileIndexLock`), в `@BeforeAll` добавлены хранилища `PROFILE_FULL_CONFIG`/`SERVER_RAW`/`SERVER_AFF`
  и предполётные `decodeServerConfig`/`decodeServerRaw`/`decodeServerAffiliationInfo`.
- **Адаптация ассертов:** наш `saveServerProfiles` не удаляет профили из `PROFILE_FULL_CONFIG` и не
  меняет `SELECTED_SERVER` (у апстрима это делает другой слой), поэтому проверки
  `removeValuesForKeys`/смены выбранного не переносились — проверяется состав `SUB_SERVERS_*` и
  неизменность `SELECTED_SERVER`.

### 13.3. `b6f19bbc` — «Set the destination subscription on imported v2rayN profiles (#6676)»

- `fmt/V2rayNFmt.kt` (`parse`): `profile.subscriptionId = subId`. Тест
  `importedProfilesBelongToTheImportingSubscription`.
- Поля `policyGroupSubscriptionId` из апстримного контекста — **н/п** (policy-group в clean-core вырезан).

### 13.4. `ecfc3891` — «skip unsupported v2rayn:// entries instead of the whole batch (#6463)»

- `dto/V2rayNShareItem.kt`: `toProfileItem(): ProfileItem?`, `else -> return null` вместо `error(...)`.
  Наши представимые `ConfigType`: 1–7, 9, 10; 8 (TUIC), 11 (AnyTLS), 13 (Naive/Custom), 101, 102 теперь
  пропускаются по одной записи, а не роняют весь `V2rayNFmt.parse` (и всю подписку вместе с ним).
- `fmt/V2rayNFmt.kt` (`parse`): неподдерживаемая запись пропускается сама по себе; **все** записи без
  `IndexId` сохраняются; дедуп по `IndexId` — первая побеждает (раньше все записи без `IndexId`
  склеивались в ключ `""` и выживала одна).
- **Н/п из коммита:** `policyGroupFilter`/`proxyChainProfileList` и правило «группа, у которой все
  перечисленные члены пропущены, отбрасывается» — в clean-core нет ни policy-group, ни proxy-chain
  (`EConfigType`/`ProfileItem` без соответствующих типов и полей), поэтому блок членов группы не
  переносился.
- Тесты: `test/.../fmt/V2rayNFmtTest.kt` +3 — `unsupportedConfigTypeSkipsOnlyThatEntry`,
  `entriesWithoutIndexIdAreAllKept`, `duplicateIndexIdKeepsFirstEntry`. Адаптация: без апстримного
  `mockStatic(Base64)` — наш `Utils.decode` → `EncodingUtils` декодирует через `java.util.Base64`
  (URL-safe + padding), в JVM это работает нативно.

### 13.5. `d3d4c1ec` — «show proxy chain members for v2rayN subscription imports (#6500)»: **н/п**

Proxy-chain в clean-core отсутствует (U1, отчёт 43): в `EConfigType`/`ProfileItem` нет `PROXYCHAIN`/
`proxyChainProfileList`, а наш `V2rayNFmt.parse` цепочек не собирает вовсе (`ConfigType = 102` после
`ecfc3891` просто пропускается). Единственная правка коммита — `profile.description =
remarks.joinToString(" -> ")` для `ConfigType == 102` — без самого типа неприменима.

### 13.6. `9c71c260` — «Bug fix» (обновление списка после импорта из intent): применён **по смыслу**

- `AppConfig.kt`: `EXTRA_REFRESH_AFTER_IMPORT = "$ANG_PACKAGE.extra.REFRESH_AFTER_IMPORT"` (как у апстрима).
- `ui/main/MainActivity.kt`: `onNewIntent` → `if (intent.getBooleanExtra(AppConfig.EXTRA_REFRESH_AFTER_IMPORT,
  false)) mainViewModel.onAction(MainAction.RefreshGroups)` (`MainActivity` объявлена с
  `launchMode="singleTask"`, поэтому повторный старт доставляет extra через `onNewIntent`, а не создаёт
  второй экран).
- `ui/UrlSchemeActivity.kt`: после успешного импорта (`count + countSub > 0`) вызывается
  `requestMainListRefresh()` (второй `startActivity(MainActivity)` с extra, ошибка логируется).
  Финальный блок переведён на `Dispatchers.Main + NonCancellable`: экран закрывается (`finish()`) сразу
  после старта `MainActivity`, импорт идёт асинхронно, и `lifecycleScope` отменяется на `ON_DESTROY` —
  иначе ни тост, ни запрос обновления не выполнялись бы.
- **Отклонение:** у апстрима импорт выполняется до `startActivity` и extra кладётся в тот же intent
  (`MainActivity` там получает его в `onNewIntent` с тем же смыслом). У нас порядок обратный (Main
  открывается сразу), поэтому extra отправляется вторым `startActivity` по завершении импорта.

### 13.7. Тесты

| Файл | SHA | Что проверяет | Тестов |
|---|---|---|---|
| `test/.../handler/SubscriptionIndexTest.kt` | `fe8f0315` | импорт без подписки не трогает группу по умолчанию и выбранный профиль; обновление подписки по-прежнему заменяет свои | +2 |
| `test/.../fmt/V2rayNFmtTest.kt` | `ecfc3891` | неподдерживаемый `ConfigType` пропускается по одной записи; записи без `IndexId` все сохраняются; дубль `IndexId` — первая побеждает | +3 |
| `test/.../fmt/V2rayNFmtTest.kt` | `b6f19bbc` | импортированный профиль получает `subscriptionId` подписки-импортёра | +1 |

`SubscriptionInfoParserTest` (9 тестов, партия 1) уже покрывал парсер; новых тестов на связку
«заголовки → `SubscriptionItem.usageInfo`» нет — путь сетевой (`OkHttp`), проверяется на устройстве
(`online_sub` + локальная подписка, §8 отчёта 88).

### 13.8. Числа (из артефактов)

- **UNIT** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` = **140 наборов / 860 тестов /
  0 failures / 0 errors / 1 skipped** (BUILD SUCCESSFUL; было 140/854/0/0/1, **+6 тестов**).
- **Линт** `:app:lintFdroidDebug` = BUILD SUCCESSFUL 3m:
  `app/build/reports/lint-results-fdroidDebug.txt` — **0 errors / 287 warnings / 2 hints** (порог 287
  соблюдён, новых предупреждений по нашим правкам нет).
- **APK** `:app:assembleFdroidDebug :app:assembleTvDebug` = **BUILD SUCCESSFUL** (1m36s), версия `2.4.9`:
  `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` **34 733 392 Б** (vc `5_076_900`, 06:30:58),
  `v2rayNG_2.4.9_arm64-v8a.apk` (tv) **34 733 211 Б** (vc `4_000_769`, 06:31:53); оба по 638 записей,
  сумма сжатых записей 33 143 276 / 33 143 248 Б, разница fdroid↔tv 181 Б (как в партии 6 — 200 Б).
  К партии 6 (+~523 КБ к обоим APK) — известный паддинг упаковки под выравнивание
  (в партии 5 он уже наблюдался: +522 040 Б перед `resources.arsc`), к коду партии отношения не имеет.
- **Грепы 7 запретов clean-core** по **260** добавленным строкам diff (`POLICYGROUP|policyGroup`,
  `res/layout`, `Binding`, `BaseActivity`, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
  `DIAG`, `VpnService.protect()`, `println(`) = **0**.
- **Обвязка** `python -m unittest discover -s scripts/ui -p "test_app_ui.py"` = **103 OK** (10.2s),
  скрипты обвязки не тронуты.

### 13.9. Отклонения и решения

1. **Точка подключения парсера — `AngSubscriptionUpdater.updateConfigViaSub`**, а не `AngConfigManager`
   (как у апстрима): наш путь обновления подписки целиком живёт в `AngSubscriptionUpdater`
   (`fetchRawContentWithCascade` → фолбэк `HttpUtil` → `parseConfigViaSub`).
2. **Захват заголовков в двух местах**: апстримный `HttpUtil.getUrlContentWithUserAgent(onResponseHeaders)`
   плюс проброс `onResponseHeaders` через наш мимикрия-каскад `SmartSubFetcher.fetchRawContentWithCascade`
   (иначе на штатном пути заголовки не доходили бы: `HttpUtil` — только фолбэк).
3. **`usageInfo` не обнуляется обновлением через ноду** (`usageInfoHeadersSeen`) — см. §13.1.
4. **Тестовая инфраструктура `SubscriptionIndexTest`** переведена на `MockMakers.SUBCLASS` для
   MMKV-моков (нужно для `withProfileIndexLock`); ассерты про `PROFILE_FULL_CONFIG`/`SELECTED_SERVER`
   адаптированы под наш `saveServerProfiles` (§13.2).
5. **`V2rayNFmtTest`** — без `mockStatic(Base64)`: наш декодер работает на `java.util.Base64`.

### 13.10. Риски

- **Подписки — ядро продукта (SP-1/F4).** Изменения минимальны и точечны: `append || subid.isBlank()`
  (только импорт без подписки), пропуск непредставимых записей `v2rayn://`, `subscriptionId` у
  импортированных профилей, запись `usageInfo`. Порядок уровней каскада, ЧС цикла, мимикрия-заголовки и
  телеметрия `SubParseTelemetry` не менялись.
- **`fe8f0315` меняет поведение импорта ссылки/QR в группу по умолчанию**: раньше профили группы
  по умолчанию заменялись новым импортом, теперь добавляются в начало списка. Это и есть цель фикса, но
  на устройстве стоит проверить, что вручную добавленные профили не «съедаются» импортом (этап 3).
- **`UrlSchemeActivity` + `NonCancellable`**: тост и запрос обновления теперь выполняются после
  `finish()` экрана; второй `startActivity(MainActivity)` — идемпотентный `onNewIntent` в singleTask-экране,
  но проверить на устройстве (холодный старт из ссылки и импорт при уже открытом приложении).
- **`usageInfo` в `GroupMapItem`** пока никем не читается (мёртвое поле до партии C) — риск только в
  размере JSON, который не сериализуется (GroupMapItem в MMKV не пишется).
- **Заголовки панели только с прямого уровня**: при обновлении через пул/эфемерный пул `usageInfo`
  остаётся от прошлого прямого обновления (может быть устаревшим). Для партии C это значит, что инфо-бокс
  может показывать данные прошлого успешного прямого обновления — учитывать при верстке (например,
  показывать `lastUpdated` рядом).

### 13.11. Что переносится дальше

- **T12-8 партия B:** `10a9843d` (расширенные опции обновления) + `a947749b` (кнопка обновления у
  подписки) + `30431ec2` (общий диалог обновления) + `4d4cb71a`/`4395e2d1`/`bb59a71c`/`15811812`
  (обновление в `MainViewModel`/`SubscriptionUpdateService`, обновление табов, кэш профилей) +
  `1d28f586` (свитчи чистки/сортировки после теста); опционально `eed5e2d7` (автоскролл после
  сортировки), `eedb287c` (редизайн табов групп — только если меняем наш `MainGroupTab`), `4ea9bd95`
  (диалог выбора в `SubEditActivity`).
- **T12-8 партия C:** `b8d13bf5`/`f94e9978`/`591cc251`/`6e9dfe2a` — инфо-бокс (трафик/срок/поддержка)
  в нашей Compose-карточке группы и в `SubSettingActivity`, используя уже готовые
  `SubscriptionItem.usageInfo`/`GroupMapItem.usageInfo`; вернуть иконки `ic_refresh_24dp` и
  `ic_stopwatch_24dp` (откачены в партии 1, отчёт 89 §2.3/D3).
- Дальше по плану: **T12-9** (правила/DNS сверх U1, `6e3945ec`) → **T12-10** (Base64 `acd876d0`/`c5d9141f`,
  Language; geo-ассеты — осознанный пропуск) → **T12-11** (`hev-socks5-tunnel` 2.18.0 → 2.21.0).
- Не взято из темы «парсинг подписки» (свип §3.2): `141059d9`, `b6ef9be4`, `eb148230` — запреты
  clean-core (`policyGroup`, proxy-chain), `904c9ace`/`35976757` — не входили в партию A (кандидаты в B).

### 13.12. Состояние для следующего агента

- Изменения партии 7 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `1eb5f750`): `M` — `AppConfig.kt`, `dto/GroupMapItem.kt`, `dto/V2rayNShareItem.kt`,
  `dto/entities/SubscriptionItem.kt`, `fmt/V2rayNFmt.kt`, `handler/AngConfigBatchImporter.kt`,
  `handler/AngSubscriptionUpdater.kt`, `smartpool/SmartSubFetcher.kt`, `smartpool/SubUpdateCycle.kt`,
  `ui/UrlSchemeActivity.kt`, `ui/main/MainActivity.kt`, `ui/main/MainViewModel.kt`, `util/HttpUtil.kt`,
  `test/.../fmt/V2rayNFmtTest.kt`, `test/.../handler/SubscriptionIndexTest.kt`; новых файлов нет; плюс
  этот отчёт и `docs/state/t12.md`. Коммит и push — оркестратор.
- Числа на этом состоянии: UNIT **140/860/0/0/1**; линт — §13.8; APK — §13.8; `test_app_ui.py` — §13.8;
  грепы запретов 0 (**260** добавленных строк).
- Тулчейн/версия приложения (`769` / `2.4.9`) не менялись; устройство `ca8fcf7` не трогалось; на
  устройстве партия **не проверялась** (этап 3, отчёт 90).

## Партия 8 (T12-8 подписки, партия B)

Ветка `clean-core-upstream-20261230` @ `0d82be74`; всё перенесено **вручную** в наши файлы
(у апстрима `ui/mobile/**` = наш `ui/**`, `vm/**` у нас нет). Изменения — **в рабочем дереве, не
закоммичены**. Апстрим-база: `refs/remotes/upstream/master` = `49a17b3d`. Подписки — ядро продукта
(SP-1/F4): `AngSubscriptionUpdater.fetchRawContentWithCascade` (мимикрия, каскад, `captureUsageInfo`
партии 7), `SubParseTelemetry` (строка `📋 [Sub] …`), `AngConfigBatchImporter`, `GistSyncManager`,
`SmartPoolManager` (`scope`/`normalizeTargetSubId`), `SmartPoolSubUpdateSharedState` не тронуты.

### 14.1. По каждому SHA партии B

**`30431ec2` «Share subscription update dialog and logic»** (общий диалог и логика обновления)

- Новый `ui/subscription/SubscriptionUpdateViewModel.kt` (у апстрима `vm/SubscriptionUpdateViewModel.kt`)
  — единственное место логики обновления подписки:
  - `getUpdatableSubscriptions()` — `MmkvManager.decodeSubscriptions().filter { enabled && url.isNotEmpty() }`;
  - `updateSubscriptionsOnly(subId, onLoadingStateChanged, onUpdated)` — `launchLoading`, тост по
    результату (`title_update_subscription_no_subscription` / `plurals.title_update_config_count` /
    `title_update_subscription_result`), `LogUtil.e` + `toastError(toast_failure)` на исключении,
    `Dispatchers.IO`; при `subId != null` ищет подписку и зовёт `AngConfigManager.updateConfigViaSub(subCache)`,
    иначе `updateConfigViaSubAll()`;
  - `updateSubscriptionsMore(subIds, onUpdated)` — фоновая задача через `MessageHelper.sendMsg2SubscriptionService`
    (`MSG_SUB_UPDATE_START`), `SettingsChangeManager.makeSetupGroupTab()`, тост `subscription_updater_job_tips`.
- Новый `ui/subscription/SubscriptionUpdateDialog.kt` (у апстрима `ui/mobile/compose/SubscriptionUpdateDialog.kt`)
  — один диалог для экрана подписок и главного экрана: список подписок с переключателями (по умолчанию
  выбраны все, `LazyColumn` высотой до 160.dp), ниже 4 прежних переключателя
  (`PREF_UPDATE_SUBSCRIPTION`, `PREF_AUTO_TEST_AFTER_UPDATE_SUBSCRIPTION`,
  `PREF_AUTO_REMOVE_INVALID_AFTER_TEST`, `PREF_AUTO_SORT_AFTER_TEST`), OK запускает `onUpdate(selectedSubIds)`.
  Компактная строка `SubscriptionSwitchItem` — на `Modifier.dpadFocusable(role = Role.Switch)` (наш
  пультовый стек, как в `SettingsItem.kt`), а не на голом `clickable` апстрима.
  Из `ui/subscription/SubSettingDialogs.kt` удалён прежний `UpdateSubscriptionDialog` (остались
  `SubscriptionShareAction`/`SubscriptionDeleteTarget`).
- `ui/base/BaseViewModel.kt`: `+fun setLoading(loading: Boolean)` (у апстрима `vm/BaseViewModel.kt`) —
  экран-владелец показывает `isLoading` из колбэка обновления.
- `ui/subscription/SubscriptionsViewModel.kt`: три прежних метода (`updateSubscriptions()`,
  `updateSubscriptionsOnly()`, `updateSubscriptionsMore()`) заменены делегированием общему VM
  (`getUpdatableSubscriptions()`, `updateSubscriptionsOnly(subId)`, `updateSubscriptionsMore(subIds)`),
  дублирующий код удалён.
- **Отклонение (осознанное):** у апстрима диалог берёт `updateViewModel: SubscriptionUpdateViewModel = viewModel()`
  и для этого в `app/build.gradle.kts` добавлена зависимость `lifecycle.viewmodel.compose`. Новых
  зависимостей мы не добавляем, поэтому диалог без собственного ViewModel: он получает
  `subscriptions: List<SubscriptionCache>` и `onUpdate: (List<String>) -> Unit` от экрана, а экран зовёт
  свой VM (`viewModel.updateSubscriptionsMore(subIds)` / `mainViewModel.updateSubscriptionsMore(subIds)`).
  Побочный плюс: перезагрузка списка после фонового обновления идёт через `onUpdated = { reload() }`
  экрана подписок, как у апстрима.
- **Отклонение:** в апстриме `SubscriptionUpdateViewModel.updateSubscriptions(...)` (диспетчер
  «авто-тест → фон, иначе локально») существовал только между `30431ec2` и `10a9843d` и был удалён
  самим `10a9843d`; переносим конечное состояние апстрима (см. 14.1 `10a9843d`).

**`10a9843d` «Add advanced subscription update options»** (быстрое обновление vs «ещё»)

- `ui/subscription/SubSettingActivity.kt`: кнопка `ic_restore_24dp` в топбаре заменена на меню
  `ic_more_vert_24dp` (`acc_more`) с двумя пунктами — `title_sub_update` (быстрое обновление всех:
  `onSubUpdate(null)`) и `title_sub_update_more` (диалог). `onSubUpdate` стал `(String?) -> Unit`.
  Диалог вызывается как `SubscriptionUpdateDialog(viewModel.getUpdatableSubscriptions(), { viewModel.updateSubscriptionsMore(it) }, …)`.
- `ui/main/MainImportMenu.kt`: `MainMoreMenuAction.UpdateSubscriptionsMore(R.string.title_sub_update_more)`
  (в конце списка, как у апстрима). TV-меню (`TvMainTopBar`) у нас нет — правки `tv/**` н/п.
- `ui/main/MainScreen.kt`: `showSubscriptionUpdateDialog`, пункт меню открывает диалог;
  `SubscriptionUpdateDialog(mainViewModel.getUpdatableSubscriptions(), { mainViewModel.updateSubscriptionsMore(it) }, …)`;
  диалог добавлен в `hasOverlay` (BACK/фокус, как у остальных диалогов экрана).
- `ui/main/MainViewModel.kt`: `MainAction.UpdateSubscriptions -> updateSubscriptionsOnly(uiState.value.selectedGroupId.ifEmpty { null })`
  (быстрое обновление выбранной группы или всех при выбранной группе «Все»); удалён прежний путь
  `actionHandler.updateSubs` → `MainServerOperations.updateSubscriptions`.
- Строки: `title_sub_update_more` (en: «Update subscription (More)», ru: «Обновить подписку (ещё)») и
  сокращённые `summary_pref_auto_test_after_update_subscription` / `summary_pref_auto_remove_invalid_after_test`
  — **только en+ru**, как и в партиях 1–7; у апстрима в этом же коммите те же строки переведены в
  9 локалей, наши `values-ar/bn/bqi-rIR/fa/vi/zh-rCN/zh-rTW` оставлены со старым текстом summary
  (`ExtraTranslation`/`MissingTranslation` в линте отключены; см. 14.5).
- **Не переносилось:** `app/build.gradle.kts`/`gradle/libs.versions.toml` (`lifecycle.viewmodel.compose` —
  новая зависимость, см. выше), `MainImportMenuTest` (у нас нет теста TV-меню — правка теста н/п),
  `res/values-*` прочих локалей (см. выше).

**`a947749b` «Add per-subscription refresh button»** (кнопка обновления у подписки)

- `ui/subscription/SubSettingActivity.kt`: в строке подписки с непустым URL — `IconButton` перед
  кнопкой «поделиться»: `onSubUpdate(subCache.guid)` (обновляется только эта подписка);
  `url` показывается в 2 строки (`maxLines = 2`); переключатель `enabled` скрыт у подписки без URL
  (у апстрима в этом же коммите). `SubSettingActivity.ScreenContent`: `onSubUpdate = { subId -> viewModel.updateSubscriptionsOnly(subId) }`.
- **Отклонение:** иконка кнопки — `ic_restore_24dp` (та же, что была у общей кнопки обновления), а не
  `ic_refresh_24dp`: иконки `ic_refresh_24dp`/`ic_stopwatch_24dp` откачены в партии 1 (отчёт 89 §2.3/D3) и
  возвращаются в партии C; `contentDescription` — `title_sub_update`.

**`4d4cb71a` «Handle subscription updates in MainViewModel»** + **`bb59a71c` «refresh main list after updating subscriptions»**

- В апстриме `4d4cb71a` вернул обновление в `MainViewModel.importConfigViaSub`, а `10a9843d` снова его
  убрал в общий VM — портируем **конечное** состояние `10a9843d` + смысл `4d4cb71a`:
  `ui/main/MainViewModel.kt` получил `getUpdatableSubscriptions()`, `updateSubscriptionsOnly(subId)`
  (лоадер через `setLoading`, тосты из общего VM, затем `SmartPoolManager.onProxiesUpdated(selectedGroupId)`
  → `setupGroupTab(forceRefresh = true)` → `refreshSelectedGuid()`) и `updateSubscriptionsMore(subIds)`
  (после запуска фоновой задачи — `setupGroupTab(forceRefresh = true)` + `refreshSelectedGuid()`).
- **`bb59a71c`:** `if (result.configCount > 0) SettingsChangeManager.makeSetupGroupTab()` — внутри общего
  `SubscriptionUpdateViewModel.updateSubscriptionsOnly`, т.е. работает и с экрана подписок, и с главного.
- `MainActionHandler.updateSubs`, `MainServerOperations.updateSubscriptions`, а за ними
  `MainDataSource.getSubscriptionItem/updateConfigViaSubAll/updateConfigViaSub` (+ их реализации в
  `MainRepository`) удалены как дубль общего пути; тест-фейк `MainServerOperationsTest` подтянут.
- **Отклонение:** `MainAction.UpdateGroupSubscription`/`MainAction.CancelTesting` из апстримного
  `4d4cb71a` у нас не заводились: `CancelTesting` у нас есть и используется, `UpdateGroupSubscription` не
  нужен (быстрое обновление берёт `selectedGroupId`). `SmartPoolManager.onProxiesUpdated(...)` (SP-1/F4)
  сохранён в обеих точках обновления — у апстрима его нет.

**`4395e2d1` «Refresh group tabs after subscription updates»**

- `AppConfig.kt`: `MSG_SUB_UPDATE_FINISH = 82`.
- `service/SubscriptionUpdateService.kt`: в `finally` последней задачи (когда `runningTasks == 0` и
  `activeWorkers` пуст) — `MessageHelper.sendMsg2UI(this, MSG_SUB_UPDATE_FINISH, "")` перед
  `stopForeground/stopSelf`.
- `ui/main/MainServiceEvent.kt`: `data object SubUpdateFinish`; `ui/main/MainRepository.kt`: маппинг
  `MSG_SUB_UPDATE_FINISH -> MainServiceEvent.SubUpdateFinish`; `ui/main/MainViewModel.kt`:
  `MainServiceEvent.SubUpdateFinish -> onSubscriptionUpdateFinished()` =
  `SmartPoolManager.onProxiesUpdated(selectedGroupId)` → `setupGroupTab(forceRefresh = true)` → `refreshSelectedGuid()`.
- Так как рассылка идёт в `BROADCAST_ACTION_ACTIVITY` (`MessageHelper.sendMsg2UI`), обновление
  подхватывается и после фонового/периодического обновления подписок, не начатого с экрана.

**`15811812` «Reuse cached profiles when switching subscription groups»**

- `ui/main/MainGroupManager.kt` (`loadGroup`): кэш-хит возвращается из мьютекса загрузки, а не из
  мьютекса кэша (`val cached = cacheMutex.withLock { groupDataCache[groupId] }; if (cached != null) return@withLock cached`).
- `ui/main/MainGroupManager.kt`: новый `applyMovedOrder(groupId, guids)` — переставляет закэшированные
  профили группы в новый порядок и (для группы подписки) дожидается незавершённой загрузки группы «Все»
  и сбрасывает её кэш (`groupLoadMutexes[""]?.withLock { cacheMutex.withLock { groupDataCache.remove("") } }`),
  потому что порядок «Все» — конкатенация списков подписок. Вызывается из
  `MainViewModel.moveServer` после `dataSource.encodeServerList` (у нас нет отдельного
  `MainAction.MoveServer` с очередью сохранений — адаптация к нашему `moveServer`).
- `ui/main/MainViewModel.kt`: `onTestsFinished(requestId, cancelled)` — `MeasureConfigCancelled` теперь
  идёт через него (снимает `bulk`, при `cancelled` сбрасывает `testCoordinator.cancelPendingTestResults()`,
  `resetTestStatus()`, чистит кэш групп и `setupGroupTab(forceRefresh = true)`); `MeasureConfigFinish`
  использует тот же `onTestsFinished`. Смысл апстрима сохранён: результаты, которые сервис сохранил до
  следующего флаша UI, видны в обоих представлениях.
- **Адаптация:** `reloadAllGroups(...)` апстрима у нас не нужен — после `clearCache()` каждая группа
  перечитывается из хранилища при следующем показе, а `setupGroupTab(true)` обновляет выбранную группу
  и табы.

**`1d28f586` «Add post-test cleanup and sorting switches»**

- `ui/settings/SettingsCoreAdvancedGroups.kt` (`AdvancedSettingsGroup`, наш «Расширенные»):
  `SettingsSwitchItem` для `PREF_AUTO_REMOVE_INVALID_AFTER_TEST` и `PREF_AUTO_SORT_AFTER_TEST` с уже
  существующими строками `title_pref_auto_*`/`summary_pref_auto_*` (у апстрима они добавлены в конец
  того же блока «Advanced»; у нас нет `ipApiUrl`/`realPingConcurrency`, блок короче).

### 14.2. Кандидаты `904c9ace`, `35976757` — **не взяты** (переносятся дальше)

- `904c9ace` «Find imported profiles in the Default group (#6443)» — правка `locateProfileGroupId` в
  апстримном `MainViewModel` (поиск группы импортированного профиля, когда он попал в группу по
  умолчанию). В нашем `MainViewModel.triggerLocateSelectedServer` этой логики нет (группа берётся из
  `profile.subscriptionId` и проверяется по `_uiState.value.groups`), а апстримный метод появился в
  другом коде локации (у нас `MainAction.LocateSelectedServer` + `locateTarget`). Перенос — отдельной
  правкой вместе с проверкой локации на устройстве.
- `35976757` «fix(import): refresh Main after external imports complete (#6440)» — `UrlSchemeActivity` +
  `MainActivity.onNewIntent`: частично уже закрыто партией 7 (перенос `9c71c260` по смыслу:
  `EXTRA_REFRESH_AFTER_IMPORT`, `onNewIntent` → `MainAction.RefreshGroups`, `requestMainListRefresh()`).
  Хвост `35976757` (перестройка `UrlSchemeActivity` на общий импорт-хелпер, 84 строки дифа) не
  переносился: у нас `UrlSchemeActivity` уже устроен иначе (`NonCancellable`, `requestMainListRefresh`).

### 14.3. Тесты

| Файл | SHA | Что проверяет | Тестов |
|---|---|---|---|
| `test/.../ui/main/MainGroupManagerCacheTest.kt` (новый) | `15811812` | кэш-хит `loadGroup` не декодирует профили повторно; `forceRefresh` пересобирает кэш; `applyMovedOrder` применяет новый порядок к кэшу группы, сбрасывает кэш «Все» и не создаёт кэш отсутствующей группы | +5 |
| `test/.../ui/main/MainServerOperationsTest.kt` | `4d4cb71a` | фейк `MainDataSource` приведён к интерфейсу без `getSubscriptionItem`/`updateConfigViaSub*` (2 прежних теста без изменений) | 0 (правка фейка) |

Новых тестов на UI-часть нет по правилам UI-гейда (Compose-семантика/фокус проверяются на устройстве):
выбор подписок в диалоге и пункты меню — `НЕ ПРОВЕРЕНО` (этап 3), `MainViewModel`/`SubscriptionsViewModel`
делегируют в общий VM без собственной логики (JVM-тест на `SubscriptionUpdateViewModel` требует
Android `Application` + тосты/`localizedContext`, как и у апстрима тестов нет). Проверка
`getUpdatableSubscriptions()`/`updateSubscriptionsMore()` остаётся на этап 3 (руками: экран подписок →
меню → «Обновить подписку (ещё)»).

### 14.4. Числа (из артефактов)

- **UNIT** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` = **141 набор / 865 тестов /
  0 failures / 0 errors / 1 skipped** (BUILD SUCCESSFUL 18m34s; XML
  `app/build/test-results/testFdroidDebugUnitTest` от 08:23:19 local; было 140/860/0/0/1, **+1 набор,
  +5 тестов** — `MainGroupManagerCacheTest`). Прогон повторён после правок линта.
- **Линт** `:app:lintFdroidDebug` = BUILD SUCCESSFUL 6m17s: `app/build/reports/lint-results-fdroidDebug.txt`
  (08:03:05 local) — **0 errors / 287 warnings / 2 hints** (порог 287 соблюдён). Первый прогон партии 8
  дал **289** warnings (+2): `ModifierParameter` в новом `SubscriptionUpdateDialog.kt`
  (`SubscriptionSwitchItem`: `modifier` переставлен первым необязательным параметром) и новый
  `UnusedResources` для `acc_update_subscriptions` (строка осталась без потребителя после переноса
  кнопки в меню `ic_more_vert_24dp`: удалена из `values/strings.xml` и 8 локалей — `values-ar`, `-bn`,
  `-bqi-rIR`, `-fa`, `-ru`, `-vi`, `-zh-rCN`, `-zh-rTW`; у апстрима строка тоже никем не используется,
  но у них другой бейзлайн линта). Новых `UnusedResources`/ошибок по нашим файлам в итоговом
  отчёте нет.
- **APK** `:app:assembleFdroidDebug :app:assembleTvDebug` = BUILD SUCCESSFUL 4m05s (версия `2.4.9`):
  - fdroid: `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` — **34 214 861 Б**, 08:25:45 local, `versionCode`
    **5076901** (`output-metadata.json`: universal 5076900, arm64-v8a 5076901, armeabi-v7a 5076902,
    x86_64 5076903, x86 5076904; universal 79 642 642 Б);
  - tv: `v2rayNG_2.4.9_arm64-v8a.apk` — **34 214 781 Б**, 08:28:23 local, `versionCode` **4000769**
    (все ABI; universal 79 642 566 Б).
  - Размер fdroid-APK вернулся к уровню партии 6 (34 210 181 Б): паддинг упаковки ~523 КБ, который
    наблюдался в партиях 5 и 7, — флейвор-зависимая разница содержимого, к коду партии отношения не
    имеет.
- **Грепы 7 запретов clean-core** по **653 добавленным строкам** (19 изменённых файлов `git diff -U0` +
  3 новых файла): `POLICYGROUP|policyGroup`, `res/layout`, `Binding`, `BaseActivity`, `V2RayVpnService`,
  `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `\.protect\(`, `println\(` — **0** попаданий.
- **Обвязка T10** `C:\Python314\python.exe -m unittest discover -s scripts\ui -p "test_app_ui.py"` =
  **Ran 103 tests in 8.939s — OK** (`scripts/ui/**` не тронуты).

### 14.5. Отклонения и решения

- **Новая зависимость не добавлялась:** `lifecycle.viewmodel.compose` (нужна апстримному
  `SubscriptionUpdateDialog` для `viewModel()`) в `app/build.gradle.kts` не вносилась — диалог получает
  список и колбэк от экрана (см. 14.1 `30431ec2`).
- **Иконка кнопки обновления подписки:** `ic_restore_24dp` вместо `ic_refresh_24dp` (иконка откачена в
  партии 1, возвращается в партии C).
- **Строки:** `title_sub_update_more` и сокращённые summary — только en+ru; остальные 7 локалей
  сохраняют прежний текст summary и не получают новую строку (у апстрима переведены все).
- **`acc_update_subscriptions` удалена** из всех 9 файлов строк (см. 14.4) — это единственное удаление
  ресурса в партии; альтернатива (оставить строку с +1 warning) ломала порог 287.
- **`SubscriptionsViewModel.updateSubscriptions()` удалён:** прежний диспетчер «авто-тест → фон, иначе
  локально» заменён конечным поведением апстрима: пункт меню «Обновить подписку» всегда делает
  локальное обновление (без авто-теста), а фоновая задача с тестом/чисткой/сортировкой запускается из
  диалога «Обновить подписку (ещё)» по выбранным подпискам. Переключатель
  `PREF_UPDATE_SUBSCRIPTION` теперь читает только `SubscriptionUpdateService` (как у апстрима).
- **`MainAction.UpdateSubscriptions`:** теперь `updateSubscriptionsOnly(...)` без `actionHandler.updateSubs`
  (удалён вместе с `MainServerOperations.updateSubscriptions`); тост результата — из общего VM
  (`title_update_subscription_no_subscription` / `plurals.title_update_config_count` /
  `title_update_subscription_result`), как у апстрима; прежний тост всегда был «result».
- **`SmartPoolManager.onProxiesUpdated`** вызывается и после быстрого обновления, и по
  `MSG_SUB_UPDATE_FINISH` — у апстрима аналога нет (наш SP-1/F4).
- **`15811812`:** часть про `moveServerInGroup`/очередь сохранений у нас отсутствует; перенесено то,
  что есть в нашем `moveServer` (`applyMovedOrder`), `reloadAllGroups` заменён на `setupGroupTab(true)`.

### 14.6. Риски

- **Фоновое обновление подписок:** цепочка `updateSubscriptionsMore` → `SubscriptionUpdateService` →
  `MSG_SUB_UPDATE_FINISH` → `MainRepository` → `MainViewModel.onSubscriptionUpdateFinished` проверяется
  только на устройстве (этап 3): остановка сервиса при `activeWorkers` непустом (тест-фаза) может
  отложить `MSG_SUB_UPDATE_FINISH`, а `startForeground`/`stopSelf` идут в том же `finally`.
- **`onSubscriptionUpdateFinished`** зовёт `SmartPoolManager.onProxiesUpdated` в основном потоке (как и
  прежний `MainAction.UpdateSubscriptions` в `onResult`) — при обновлении всех подписок это
  `differentialUpdate` + рекрутинг; поведение то же, что у прежнего пути, но проверить на устройстве
  (SP-1: лидер/пул после обновления подписки).
- **`getUpdatableSubscriptions()`/`getSubscriptions()`** читают MMKV в композиции диалога
  (`remember`-вызов метода VM) — как у апстрима; при открытии диалога разово, не в цикле рекомпозиции.
  Если список подписок меняется при открытом диалоге, он не обновится до переоткрытия (у апстрима то же).
- **`MeasureConfigCancelled -> onTestsFinished(cancelled = true)`**: раньше на отмену только сбрасывался
  статус; теперь снимается `bulk`, чистятся pending-результаты, кэш групп и `setupGroupTab(true)`. Это
  поведение апстрима; проверить на устройстве отмену массового теста из уведомления/кнопкой (результаты
  теста не должны теряться).
- **`applyMovedOrder`** ждёт `groupLoadMutexes[""]` — если в этот момент идёт загрузка группы «Все»,
  сохранение порядка ждёт её конца (в пределах одного `moveServer`); дедлока нет (мьютексы берутся в
  порядке `loadMutex` → `cacheMutex`, как в `loadGroup`).
- **Удаление `MainDataSource.getSubscriptionItem/updateConfigViaSub*`** меняет интерфейс —
  сторонних реализаций, кроме `MainRepository` и тест-фейка, в дереве нет (грепом проверено).

### 14.7. Что переносится дальше

- **T12-8 партия C:** `b8d13bf5`/`f94e9978`/`591cc251`/`6e9dfe2a` — инфо-бокс (трафик/срок/поддержка) в
  нашей Compose-карточке группы и в `SubSettingActivity` на уже готовых
  `SubscriptionItem.usageInfo`/`GroupMapItem.usageInfo`; вернуть иконки `ic_refresh_24dp` (и перевести
  на неё кнопку обновления подписки из `a947749b`) и `ic_stopwatch_24dp` (откачены в партии 1, отчёт 89
  §2.3/D3).
- Кандидаты партии B, не взятые сейчас: `904c9ace` (поиск импортированного профиля в группе по
  умолчанию), `35976757` (хвост перестройки `UrlSchemeActivity`, частично закрыт партией 7); опционально
  `eed5e2d7` (автоскролл после сортировки), `eedb287c` (редизайн табов групп — только если меняем наш
  `MainGroupTab`).
- Дальше по плану: **T12-9** (правила/DNS сверх U1, `6e3945ec` и др.) → **T12-10** (Base64
  `acd876d0`/`c5d9141f`, Language; geo-ассеты — осознанный пропуск по правилу владельца) → **T12-11**
  (`hev-socks5-tunnel` 2.18.0 → 2.21.0).

### 14.8. Состояние для следующего агента

- Изменения партии 8 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `0d82be74`): `M` 26 файлов — `AppConfig.kt`, `service/SubscriptionUpdateService.kt`,
  `ui/base/BaseViewModel.kt`, `ui/main/{MainActionHandler,MainDataSource,MainGroupManager,MainImportMenu,MainRepository,MainScreen,MainServerOperations,MainServiceEvent,MainViewModel}.kt`,
  `ui/settings/SettingsCoreAdvancedGroups.kt`,
  `ui/subscription/{SubSettingActivity,SubSettingDialogs,SubscriptionsViewModel}.kt`,
  `res/values{,-ar,-bn,-bqi-rIR,-fa,-ru,-vi,-zh-rCN,-zh-rTW}/strings.xml`,
  `test/.../ui/main/MainServerOperationsTest.kt`; новые файлы — `ui/subscription/SubscriptionUpdateViewModel.kt`,
  `ui/subscription/SubscriptionUpdateDialog.kt`, `test/.../ui/main/MainGroupManagerCacheTest.kt`; плюс
  этот отчёт и `docs/state/t12.md`. Коммит и push — оркестратор.
- Числа на этом состоянии: UNIT **141/865/0/0/1**; линт **0/287/2 hints**; APK fdroid arm64
  34 214 861 Б (vc 5076901), tv arm64 34 214 781 Б (vc 4000769); `test_app_ui.py` **103 OK**; грепы
  запретов 0 (**653** добавленных строк).
- Тулчейн/версия приложения (`769` / `2.4.9`) не менялись; `scripts/ui/**`, `AndroidLibXrayLite/**`,
  `hev-socks5-tunnel/**`, `.gitignore`, geo-ассеты не тронуты; устройство `ca8fcf7` не трогалось; на
  устройстве партия **не проверялась** (этап 3, отчёт 90).

## Партия 9 (T12-8 подписки, партия C)

Дата: 2026-12-31. Ветка `clean-core-upstream-20261230` @ `48f126ce` (партия 8). Изменения партии —
**в рабочем дереве, не закоммичены**; коммит и push — оркестратор. Тема: инфо-бокс подписки
(трафик, срок, ссылки панели) в Compose-карточке подписки + возврат иконок D3
(`ic_refresh_24dp`, `ic_stopwatch_24dp`).

### 15.1. По каждому SHA партии C

**`b8d13bf5` «Show subscription usage info box (traffic, expiry, support link) on subscription groups
(#6333)» — перенесено по смыслу (карточка подписки, не плавающая карточка над списком).**

- **Взято:** чистая модель `SubscriptionInfoUiModel` + `buildSubscriptionInfoUiModel(info, nowMillis)`
  (порог `TRAFFIC_WARNING_FRACTION = 0.9f`, `trafficLow`, `expired`, доля трафика 0..1, `total <= 0` →
  безлимит) — в нашем новом файле `ui/subscription/SubscriptionInfo.kt` (у апстрима
  `ui/mobile/main/MainSubscriptionInfo.kt`, удалён апстримом в `591cc251`); Compose-бокс
  `SubscriptionInfoBox` (трафик `used / total` или `used / Unlimited`, значок и срок/∞, кнопки поддержки
  и страницы подписки, полоса прогресса 4 dp с `error`-цветом при ≥90 %); `InfoIconButton`
  (иконка `ic_telegram_24dp` для Telegram-ссылки, иначе `ic_feedback_24dp`; страница — `ic_about_24dp`;
  `dpadFocusRing()` для пульта); открытие ссылки через `SubscriptionInfoParser.sanitizeLink` +
  `Utils.openUri` (метод `SubSettingActivity.openSubscriptionLink` — аналог `MainActivity.openSubscriptionLink`
  из этого коммита); строки `sub_info_open_support`, `sub_info_open_page`, `sub_info_traffic`
  (`translatable="false"`, `%1$s / %2$s`), `sub_info_unlimited` — en + ru; иконка
  `res/drawable/ic_refresh_24dp.xml`.
- **Куда встроено:** карточка подписки `SubSettingActivity` (как у апстрима после `6e9dfe2a`), бокс
  показывается **только при `usageInfo != null`**; при отсутствии заголовков панели карточка выглядит
  как раньше (плюс `lastUpdated` в нижней строке, см. 15.1 `6e9dfe2a`).
- **н/п (и почему):**
  - плавающая карточка над списком серверов в группе (`MainServerPager`/`MainScreen`: `Box`,
    `infoHeightPx`, `onSizeChanged`, `padding` списка на высоту карточки) — **у нас её нет и она не
    добавлялась**: апстрим сам удалил карточку с главного экрана в `591cc251` (issue #6404), итоговое
    место показа — карточка подписки (`6e9dfe2a`). Наш `ui/main/MainServerPager.kt` не менялся;
  - `MainAction.OpenSubscriptionLink` + ветка `MainActivity` + `MainContract` — карточки на главном
    экране нет, ссылки открываются со `SubSettingActivity` (`onOpenLink` → `openSubscriptionLink`),
    отдельное действие `MainAction` не заводилось;
  - `MainAction.UpdateGroupSubscription` + `importConfigViaSub(groupId)` в `MainViewModel` — у нас
    обновление подписки уже единое из партии B (`SubscriptionUpdateViewModel.updateSubscriptionsOnly(subId)`,
    `MainAction.UpdateSubscriptions` → `updateSubscriptionsOnly(selectedGroupId.ifEmpty { null })`),
    второй путь не добавлялся;
  - `GroupMapItem +usageInfo` — было добавлено партией A как заготовка под эту карточку; партией C
    удалено (см. `591cc251` ниже), т.к. UI читает `SubscriptionItem.usageInfo` напрямую;
  - `SubscriptionUsageInfo`, `SubscriptionInfoParser` (+`withWebPageFallback`/`sanitizeLink`/`isTelegramLink`),
    `SubscriptionItem.usageInfo`, `HttpUtil.getUrlContentWithUserAgent(onResponseHeaders)` и
    `SubscriptionInfoParserTest` — уже в дереве с партии A (отчёт 89 §13), дублей не создавалось.

**`f94e9978` «Info box: show infinity when there is no expiry; keep 'used / total' left-to-right in RTL
(#6356)» — перенесено.**

- `NO_EXPIRY_SYMBOL = "\u221E"` и `expiryLabel(expireMillis) { ... }`: срок без даты (нет `expire` в
  заголовке или `expire = 0`) показывается как `∞`, а не пропадает;
- `figuresStyle = typography.bodySmall.copy(textDirection = TextDirection.Ltr)` для трафика и срока —
  «used / total» не переворачивается в RTL-локалях (в нашей 9-локальной матрице RTL — `ar`, `fa`,
  `bqi-rIR`).

**`591cc251` «refactor(ui): remove subscription info card from main screen» — на главном экране н/п,
часть про `GroupMapItem` взята.**

- **Проверено:** инфо-карточки/`usageInfo` на главном экране у нас **нет и не было** — `MainScreen.kt`,
  `MainGroupTab.kt`, `MainServerPager.kt`, `MainContract.kt`, `MainActivity.kt` ничего не рисуют и не
  читают про `usageInfo` (грепом по `usageInfo` в `ui/main` — только `MainViewModel.setupGroupTab`);
  удалять с экрана нечего.
- **Взято:** `GroupMapItem` без поля `usageInfo` (файл `dto/GroupMapItem.kt` вернулся к
  `id`/`remarks`) и `MainViewModel.setupGroupTab` снова строит `GroupMapItem(it.guid, it.subscription.remarks)`
  — поле из партии A стало мёртвым после того, как бокс переехал в карточку подписки (апстрим удалил его
  тем же коммитом). `SubscriptionItem.usageInfo` (MMKV `SUB`) остался — его читает `SubSettingActivity`.
- **н/п:** `MainSubscriptionInfo.kt` и `MainSubscriptionInfoTest.kt` у нас не создавались (бокс сразу
  лёг в `ui/subscription/SubscriptionInfo.kt`); `TvMainProfiles`/`TvProfileGroup` — TV-контур апстрима,
  у нас свой (T11); `OpenSubscriptionLink` — см. `b8d13bf5`.

**`6e9dfe2a` «feat(subscription): display traffic info and enhance update flow in SubSettingActivity»
— перенесено в части отображения; «поток обновления» уже закрыт партией B.**

- **Взято:** карточка подписки перестроена в `Column`: верхняя строка (имя, url в 2 строки, кнопки
  обновления/поделиться/правки/удаления, свитч) + **инфо-бокс** + нижняя строка `bodySmall` с
  `lastUpdated` (в апстриме — трафик слева и `lastUpdated` справа в одной строке; у нас трафик и срок
  живут в боксе, `lastUpdated` — отдельной строкой справа); кнопка обновления подписки переведена с
  `ic_restore_24dp` на `ic_refresh_24dp` (как в итоговом `SubSettingActivity` апстрима).
- **Уже есть (партия B), не дублировалось:** `SubscriptionsViewModel.updateSubscriptionsOnly(subId)`
  вместо прежнего диспетчера `updateSubscriptions()` (апстримный рефактор `updateSubscriptions(subId)`
  в итоге свёлся к `updateSubscriptionsOnly(subId)` — так в `vm/SubscriptionsViewModel.kt` master и так
  у нас из `30431ec2`/`bb59a71c`); кнопка обновления одной подписки делает быстрое локальное
  обновление (`onSubUpdate(guid)` → `updateSubscriptionsOnly(subId)`), а не открывает диалог опций —
  ровно как в апстриме после `a947749b` (перенесён в партии B).
- **н/п:** `pendingUpdateSubId` (кнопка подписки открывала диалог опций обновления с предвыбранной
  подпиской) — это поведение апстрим сам заменил на прямой quick-update в `a947749b` (партия B);
  `SubscriptionsViewModel.updateSubscriptions(subId)` как отдельный метод — не заводился.

**Иконки D3 (`res/drawable/ic_refresh_24dp.xml`, `res/drawable/ic_stopwatch_24dp.xml`,
`res/drawable-night/ic_stopwatch_24dp.xml`) — возвращены, сверены с `upstream/master`.**

- `ic_refresh_24dp` — используется кнопкой обновления подписки в `SubSettingActivity` (бывший
  `ic_restore_24dp`; сам `ic_restore_24dp` остаётся в `NotificationManager` и `SubMimicrySection`);
  `drawable-night`-варианта у `ic_refresh_24dp` нет и у апстрима (иконка рисуется Compose-`Icon` с
  тинтом `LocalContentColor`), поэтому и у нас его нет.
- `ic_stopwatch_24dp` (+ `drawable-night` с белой заливкой) — в апстриме используется только в
  `ui/tv/main/TvMainTopBar.kt` (TV-топбар апстрима, которого у нас нет), поэтому у нас он стоит
  **значком срока** в инфо-боксе (`SubscriptionInfoBox`), иначе ресурс дал бы `UnusedResources` и сломал
  порог линта 287.

### 15.2. Тесты

| Файл | Что проверяет | Тестов |
|---|---|---|
| `test/.../ui/subscription/SubscriptionInfoTest.kt` (новый) | `buildSubscriptionInfoUiModel`: доля лимитного трафика (upload+download → `used`, 0.4), безлимит (`total=0` → `totalBytes=0`, `trafficFraction=null`), перерасход (clamp в 1.0 + `trafficLow`), срок `expire` сек → мс и `expired` в прошлом/будущем, `expire=0` → срока нет, `expiryLabel` → `∞` без срока и дата со сроком, перенос `title`/`supportUrl`/`webPageUrl` в модель | +7 |

Compose-рендер бокса и кнопок-ссылок JVM-тестами не покрывается (UI-гейд: проверка на устройстве, этап 3):
кнопки «поддержка»/«страница подписки» и `∞` — `НЕ ПРОВЕРЕНО` (руками: подписка с заголовками панели →
карточка в «Подписках» → ссылки открывают браузер/Telegram, без заголовков бокса нет).

### 15.3. Числа (из артефактов)

- **UNIT** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` = **142 набора / 872 теста /
  0 failures / 0 errors / 1 skipped** (BUILD SUCCESSFUL 1m34s; XML
  `app/build/test-results/testFdroidDebugUnitTest` от 09:36:02 local; было 141/865/0/0/1, **+1 набор,
  +7 тестов** — `SubscriptionInfoTest`).
- **Линт** `:app:lintFdroidDebug` = BUILD SUCCESSFUL 37s: `app/build/reports/lint-results-fdroidDebug.txt`
  (09:46:56 local) — **0 errors / 287 warnings / 2 hints** (порог 287 соблюдён, новых предупреждений
  нет: ни `UnusedResources` на `ic_refresh_24dp`/`ic_stopwatch_24dp`/`sub_info_*`, ни
  `ModifierParameter` в `SubscriptionInfo.kt`; повторный прогон после добора — тот же артефакт).
- **APK** `:app:assembleFdroidDebug :app:assembleTvDebug` = BUILD SUCCESSFUL 4m01s (версия `2.4.9`):
  - fdroid: `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` — **34 215 968 Б**, 09:57:05 local, `versionCode`
    **5076901** (`output-metadata.json`: universal 5076900, arm64-v8a 5076901, armeabi-v7a 5076902,
    x86_64 5076903, x86 5076904; universal 79 643 749 Б);
  - tv: `v2rayNG_2.4.9_arm64-v8a.apk` — **34 215 868 Б**, 10:00:25 local, `versionCode` **4000769**
    (все ABI; universal 79 643 653 Б).
  - К партии 8 (34 214 861 / 34 214 781 Б) — **+1 107 / +1 087 Б**: три новых drawable и новый
    `SubscriptionInfo.kt` с Compose-боксом.
- **Грепы 7 запретов clean-core** по **367 добавленным строкам** (10 файлов: `git diff -U0` +
  5 новых): `POLICYGROUP|policyGroup`, `res/layout`, `Binding`, `BaseActivity`, `V2RayVpnService`,
  `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `VpnService.protect`, `println(` — **0**.
- **Обвязка T10** `C:\Python314\python.exe -m unittest discover -s scripts\ui -p "test_app_ui.py"` =
  **Ran 103 tests in 9.671s — OK** (`scripts/ui/**` не тронуты).

### 15.4. Отклонения и решения

- **Место бокса — карточка подписки `SubSettingActivity`, а не плавающая карточка над списком серверов:**
  взято итоговое решение апстрима (`591cc251` убрал карточку с главного экрана, `6e9dfe2a` вывел трафик
  в карточку подписки); наша плавающая карточка не создавалась, `MainScreen`/`MainGroupTab`/
  `MainServerPager` не менялись.
- **`Profile-Title` (`SubscriptionInfoUiModel.title`) в боксе не выводится:** имя подписки (`remarks`)
  уже стоит заголовком карточки; поле перенесено в модель (тест), чтобы не дублировать заголовок.
- **`Profile-Web-Page-Url` с откатом на URL подписки** (`SubscriptionInfoParser.withWebPageFallback`)
  применяется в карточке подписки (в апстриме — в `MainViewModel` при сборке `GroupMapItem`): если
  панель не прислала страницу, кнопка «Открыть страницу подписки» ведёт на сам URL подписки (3x-ui/
  Marzban отдают по нему страницу аккаунта).
- **Нижняя строка карточки:** у апстрима `traffic` и `lastUpdated` в одной строке; у нас трафик, срок и
  ссылки — в `SubscriptionInfoBox`, `lastUpdated` — отдельной строкой `bodySmall` справа (визуальная
  раскладка, смысл тот же; `lastUpdated` больше не в левой колонке `bodyMedium`).
- **`GroupMapItem.usageInfo` удалено** (часть `591cc251`): поле партии A стало мёртвым — UI читает
  `SubscriptionItem.usageInfo`. В `docs/state/t12.md`/§13 отчёта оно упоминается как сделанное в
  партии A; здесь пометка, что поле снято.
- **Значок `ic_stopwatch_24dp` в инфо-боксе** (см. 15.1) — осознанное отличие от апстрима: у него
  иконка живёт в TV-топбаре, которого у нас нет.
- **Строки — только en + ru** (`sub_info_*`); остальные 7 локалей получат английский фолбэк (у апстрима
  переведены все; Q-7 — переводы не берём).

### 15.5. Риски

- **Тексты и переносы в карточке подписки на узких экранах:** трафик + `∞`/дата + две кнопки-ссылки в
  одной строке; при длинных значениях трафик обрезается (`TextOverflow.Ellipsis`), кнопки и срок
  остаются. Визуально проверить на устройстве (телефон/ТВ-пульт: фокус `dpadFocusRing` на кнопках
  ссылок).
- **Новые фокусируемые элементы в списке подписок** (2 кнопки-ссылки на подписку с `usageInfo`) — на
  ТВ-пульте меняется порядок обхода фокуса в карточке; проверить на устройстве вместе с T11-сценарием
  «Подписки».
- **Данные `usageInfo` появляются только после обновления подписки с прямым 2xx-ответом** (партия A:
  запись по `usageInfoHeadersSeen`); до первого обновления бокса нет — это ожидаемо, не баг.
- **`SubscriptionInfoParser.withWebPageFallback`** подставляет URL подписки в кнопку «страница»: URL
  содержит токен подписки — так же, как у апстрима (браузер панели ожидает его в адресе).
- **Открытие ссылок** идёт через `sanitizeLink` (`http`/`https`/`tg`) — как у апстрима; `Utils.openUri`
  ловит `ActivityNotFoundException`.

### 15.6. Что переносится дальше

- **T12-9** — правила/DNS сверх U1 (`71631de1`, `43c8b43e`, `a2f558da`, `5356020c`, `58fd1382`,
  `6e3945ec` — фильтр dropdown в нашем `FormFields.kt`; наш редактор правил живёт вне `ui/routing/**`,
  поэтому перенос ручной).
- **T12-10** — сужено (аддендум §6 п.8): `acd876d0` (Base64-декодер в `util/Base64Util.kt`) +
  `c5d9141f` (свести `Base64Util` с нашим `EncodingUtils`/`Utils`) + опционально `c4d3edd5` (Language
  enum, Q-7); geo-ассеты (`geoip`/`geosite`, `GEO_FILES_SOURCES`, `UserAsset`) — осознанный пропуск по
  правилу владельца, **не возвращать**.
- **T12-11** — `hev-socks5-tunnel` 2.18.0 → 2.21.0 (91 коммит; ключи `conf/main.yml`: two-stage UDP
  timeout, offloads; приёмка: указатель сабмодуля + прогон T1/T9).
- **Не взятые кандидаты** (остаются в списке): `904c9ace`, `35976757`, опционально `eed5e2d7`,
  `eedb287c`, `4ea9bd95`.

### 15.7. Состояние для следующего агента

- Изменения партии 9 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `48f126ce`): `M` — `ui/subscription/SubSettingActivity.kt`, `dto/GroupMapItem.kt`,
  `ui/main/MainViewModel.kt`, `res/values/strings.xml`, `res/values-ru/strings.xml`; новые —
  `ui/subscription/SubscriptionInfo.kt`, `test/.../ui/subscription/SubscriptionInfoTest.kt`,
  `res/drawable/ic_refresh_24dp.xml`, `res/drawable/ic_stopwatch_24dp.xml`,
  `res/drawable-night/ic_stopwatch_24dp.xml`; плюс этот отчёт и `docs/state/t12.md`.
- Числа на этом состоянии: UNIT **142/872/0/0/1**; линт **0 errors / 287 warnings / 2 hints**; APK
  **fdroid arm64 34 215 968 Б (vc 5076901), tv arm64 34 215 868 Б (vc 4000769)**; `test_app_ui.py`
  **103 OK**; грепы запретов 0 (**367** добавленных строк).
- Не тронуты: тулчейн, версия приложения (`769` / `2.4.9`), `scripts/ui/**`, `AndroidLibXrayLite/**`,
  `hev-socks5-tunnel/**`, `.gitignore`, geo-ассеты; устройство `ca8fcf7` не трогалось; на устройстве
  партия **не проверялась** (этап 3, отчёт 90).

## Партия 10 (T12-9 правила/DNS сверх U1)

Партия начата на ветке `clean-core-upstream-20261230` @ `64e232a9` (дерево чистое). Изменения —
**в рабочем дереве, не закоммичены**: 1 изменённый файл, 1 новый тест, плюс этот отчёт и
`docs/state/t12.md`.

### 16.1. Главный вывод: подсистемы, которую правят 5 из 6 SHA, в clean-core нет

Все пять «правиловых» коммитов T12-9 (`71631de1`, `43c8b43e`, `a2f558da`, `5356020c`, `58fd1382`)
правят **апстримный редактор routing-ruleset'ов**. В clean-core этой подсистемы нет — она удалена
в clean-core-рефакторинге `2bf20b3b` («refactor(core, build): restructure V2rayNG core builders…») и
в форке отсутствует целиком (проверено `git`-командами на `64e232a9`):

| Проверка | Результат |
|---|---|
| `git ls-files …/dto/entities/RulesetItem.kt` | **0** (файла нет) |
| `git ls-files …/enums/RoutingType.kt` | **0** (файла нет) |
| `git ls-files …/ui/routing/*`, `…/ui/mobile/*`, `…/vm/*` | **0 / 0 / 0** (каталогов нет) |
| `git ls-files …/assets/custom_routing*` (пресеты `WHITE/BLACK/GLOBAL/…`) | **0** |
| `git grep -i -E "RoutingType\|RulesetItem\|encodeRoutingRulesets\|decodeRoutingRulesets\|getPresetRoutingRulesets\|resetRoutingRulesets\|RoutingSettingsViewModel" -- V2rayNG/app/src/main` | **0 совпадений** |
| `handler/SettingsManager.kt` | только `routingRulesetsBypassLan()` — читает `PREF_VPN_BYPASS_LAN`, к ruleset-редактору отношения не имеет |
| `handler/MmkvManager.kt` | `encode/decodeRoutingRulesets` отсутствуют |
| `ui/settings/*` (6 файлов) | экрана правил роутинга нет; «редактор правил» в форке — это P9-экран авто-групп `ui/subscription/AutoGroupRules*.kt` (своя модель `dto/entities/AutoGroupRule.kt`, свой `withIds` в `AutoGroupRulesPlan`) |

Почему **не возвращаем** подсистему в этой партии:

1. Ограничение заказчика «ничего из удалённого возвращать нельзя» — так уже зафиксировано в отчёте 02
   §4.1: «Вводить удалённый master-класс `RulesetItem` запрещено ограничением заказчика». Тот же
   вывод в отчёте 42 §2 п.2: «В clean-core нет редактора routing-ruleset'ов… Расширять форк новым
   типом правил в этом батче было бы выходом за рамки (частый запрет „не восстанавливать
   clean-core“: ruleset-редактор и `res/layout`-UI — из удалённого набора)».
2. Возврат — это не «два файла», а целая подсистема: `RulesetItem` + `RoutingType` + пресеты
   `assets/custom_routing_{white,black,global,white_iran,white_russia}.json` + хранилище в
   `MmkvManager` + `SettingsManager.resetRoutingRulesets*/getPresetRoutingRulesets/saveRoutingRuleset` +
   Compose-экраны списка/редактирования правил + строки во всех локалях + `PREF_ROUTING_DOMAIN_STRATEGY`
   и `routing_domain_strategy` в `arrays.xml`. Это **L** и отдельная задача, а не T12-9 (**M**).
3. Без экрана и импорта перенесённые функции были бы мёртвым кодом: `ensureUniqueIds()` не вызывался
   бы ниоткуда, `resetRoutingRulesets*` — тоже (импорт правил возможен только из UI/буфера/QR).
4. Наши правила/DNS-инварианты от этого не страдают: `CoreConfigManager.configureRouting`
   (Gist-blacklist → `add(0,…)`, `PRIVATE_IP`, `CoreDirectSocks.prependRule` с `socks-10807` на
   индексе 0), `CoreConfigDnsBuilder` (в т.ч. `routingRegionFromRulesets`), `SmartPoolConfigBuilder`
   (порядок правил T3-паков) — **не тронуты вообще**, ни одной строки.

### 16.2. По каждому SHA

| SHA | Что делает у апстрима | Статус | Почему |
|---|---|---|---|
| `71631de1` | «Keep routing rule IDs unique after import (#6530)»: `RulesetItem.kt` +`ensureUniqueIds()`, вызов в `SettingsManager.resetRoutingRulesetsCommon`, `reload()` в `RoutingSettingsViewModel` | **н/п** | нет `RulesetItem`, `resetRoutingRulesets*`, `MmkvManager`-хранилища и самого экрана (§16.1); аналог в форке уже есть для авто-групп: `AutoGroupRulesPlan.withIds(stored){Utils.getUuid()}` + `AutoGroupRulesViewModel.load()` (P9) |
| `43c8b43e` | «support importing rulesets from network URL in clipboard and QR code»: `URLUtil.isNetworkUrl` → `HttpUtil.getUrlContent` → фолбэк через прокси (`httpPort`+socks-креды) → `resetRoutingRulesets(content)` | **н/п** | нет ни импорта ruleset'ов, ни `ui/routing/RoutingSettingsViewModel` (у нас нет `vm/**`); импорт подписок/ссылок из буфера и QR у нас свой (`MainImportMenu`, `UrlSchemeActivity`, `AngConfigBatchImporter`) и в этой партии не менялся |
| `a2f558da` | «Report failed routing rule imports and preset writes (#6629)»: `resetRoutingRulesets*` возвращают `List<RulesetItem>?` вместо `Boolean`, `ensureActive()` до фолбэка на прокси и перед заменой правил, `finishImport(saved)`, блокировка правок на время импорта, `ReorderableListItem(dragEnabled=)`, `reorderableDragHandle(enabled=)` | **н/п** (кроме одной пригодной крупицы, см. ниже) | всё это — про `SettingsManager.resetRoutingRulesets*` и экран `RoutingSettingScreen` (`ui/mobile/**`), которых нет. Крупица `ui/compose/Components.kt` (`reorderableDragHandle(enabled: Boolean = true)` + `ReorderableListItem(dragEnabled: Boolean = true)`) **не взята**: в форке нет ни одного списка, который блокируется на время импорта, — параметры остались бы без потребителя (кандидат «на будущее», если появится экран с импортом) |
| `5356020c` | «Recover when storage rejects a routing rule list edit (#6611)»: `check(saved)` после `MmkvManager.encodeRoutingRulesets(snapshot)` + откат `reloadInBackground()` при отказе | **н/п** | `encodeRoutingRulesets`, `publishRuleEdits`, `RoutingSettingsViewModel` в форке отсутствуют. Общий принцип «отказ хранилища → показать ошибку и не оставлять UI в неправде» в форке уже соблюдён в P9-редакторе (`AutoGroupRulesViewModelTest.aStorageThatCannotWriteKeepsTheRulesAndReportsIt`) и в партиях 7–8 (`saveSubscription` возвращает `Boolean`) |
| `58fd1382` | «Preserve unchanged domains in the phone routing editor (#6595)»: `resolveRoutingDomains(text, original)` — не парсить заново строку домейнов, в которой сохранённое regexp может содержать запятую | **н/п** | файл `ui/mobile/RoutingEditActivity.kt` в форке отсутствует (`ui/mobile/**` — drop-list партии 1), аналога «поля домейнов через запятую» в наших экранах нет (у авто-групп домен — одно regexp-поле `AutoGroupRule.regex`, оно не split'ится). При возврате редактора правил (отдельное решение) правку нужно взять в тот же батч |
| `6e3945ec` | «Filter editable dropdown options by typed text (#6390)»: фильтр опций редактируемого dropdown'а по набранному тексту + авто-открытие меню при вводе, тест `FormFieldsTest` | **перенесено** (адаптировано к нашему `FormFields.kt`) | наш `ui/compose/FormFields.kt` есть, потребитель тоже: `FormDropdownField(editable = true)` в `ui/subscription/SubEditActivity.kt:349,358` (поля `prevProfile`/`nextProfile` — подсказки имён профилей цепочки) — ровно тот сценарий #6389, ради которого коммит и делался |

### 16.3. `6e3945ec` — что именно изменено

`V2rayNG/app/src/main/java/com/v2ray/ang/ui/compose/FormFields.kt` (+30/−2):

- импорт `androidx.compose.runtime.remember`;
- `val visibleOptions = remember(value, options, editable) { if (editable) filterDropdownOptions(options, value) else options }`;
- `onValueChange` редактируемого поля: после `onValueChange(it)` —
  `expanded = filterDropdownOptions(options, it).isNotEmpty()` (меню открывается по вводу, если есть
  совпадение, и закрывается, если совпадений нет — пустое меню не показывается);
- меню перечисляет `visibleOptions` вместо `options`;
- новая `internal fun filterDropdownOptions(options: List<String>, query: String): List<String>`:
  пустой (или из одних пробелов) запрос и запрос, точно равный одной из опций, возвращают **весь**
  список (поле остаётся обычным пикером); иначе — опции, содержащие `query.trim()` в любом месте без
  учёта регистра, в исходном порядке.

Поведение нередактируемых dropdown'ов (`editable = false`, 29 вызовов в 14 файлах) не изменилось:
фильтр применяется только при `editable = true`. Никаких `res/layout`, `*Binding`, RecyclerView —
только Compose.

### 16.4. Файлы партии 10

| Файл | Что |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/compose/FormFields.kt` | **M** (+30/−2) — фильтр опций редактируемого dropdown'а (`6e3945ec`) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/ui/compose/FormFieldsTest.kt` | **новый** (44 строки) — 7 JVM-тестов `filterDropdownOptions` |

Не тронуто (проверено `git status` / `git diff --stat`): `core/CoreConfigManager.kt`,
`core/CoreConfigDnsBuilder.kt`, `core/CoreConfigContextBuilder.kt`, `handler/SettingsManager.kt`,
`handler/MmkvManager.kt`, `smartpool/**` (`SmartPoolConfigBuilder`), `ui/settings/**`,
`ui/main/**`, `ui/subscription/**`, строки/ресурсы, тулчейн, версия приложения, `scripts/ui/**`,
`AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`, `.gitignore`, geo-ассеты.

### 16.5. Тесты

- Новый набор `test/java/com/v2ray/ang/ui/compose/FormFieldsTest.kt` (JUnit 5, чистый JVM), 7 тестов:
  `blank query keeps every option`, `exact match keeps every option so the field still browses`,
  `query from the middle matches`, `every matching option is kept in its original order`,
  `query ignores case`, `query is trimmed before matching`, `unmatched query keeps nothing`.
  Перенос теста апстрима построчно (только имена методов — в стиле форка, backticks).
- Регресс правил/DNS (не менялись, прогнаны в общем прогоне): `CoreConfigDnsRegionTest`,
  `CoreConfigProcessRuleTest`, `SmartPoolConfigBuilderRoutingPackTest`, `JsonUtilTest`,
  `AutoGroupRulesViewModelTest`/`AutoGroupRulesPlanTest` — все PASSED.

### 16.6. Числа партии 10 (из артефактов)

- **UNIT** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` (каталог
  `test-results/testFdroidDebugUnitTest` предварительно удалён) = **BUILD SUCCESSFUL 2m02s**; XML
  (`app/build/test-results/testFdroidDebugUnitTest/*.xml`, 10:28:21 local) = **143 набора / 879 тестов
  / 0 failures / 0 errors / 1 skipped** (было 142/872 → **+1 набор / +7 тестов**; порог ≥142/≥872
  выполнен).
- **Линт** `:app:lintFdroidDebug --console=plain` = **BUILD SUCCESSFUL 2m29s**;
  `app/build/reports/lint-results-fdroidDebug.txt` (10:31:18 local) = **0 errors / 287 warnings /
  2 hints** (порог warnings ≤287 соблюдён; упоминаний `FormFields` в отчёте нет — новых
  предупреждений партия не добавила).
- **APK** `:app:assembleFdroidDebug :app:assembleTvDebug --console=plain` = **BUILD SUCCESSFUL 32s**
  (инкрементально; `dexBuilderFdroidDebug`/`mergeProjectDexFdroidDebug`/`packageFdroidDebug` и
  tv-аналоги исполнились, не UP-TO-DATE):
  - `fdroid/debug/v2rayNG_2.4.9-fdroid_arm64-v8a.apk` — **34 215 968 Б**, 10:32:25; `output-metadata.json`
    fdroid: `versionName 2.4.9`, `versionCode 5076900` (базовый; arm64-сплит — 5076901, как в
    партиях 8–9), `outputFile v2rayNG_2.4.9-fdroid_universal.apk` (79 643 749 Б);
  - `tv/debug/v2rayNG_2.4.9_arm64-v8a.apk` — **34 215 868 Б**, 10:32:41; `output-metadata.json` tv:
    `versionName 2.4.9`, `versionCode 4000769`; universal 79 643 653 Б.
  - Символ проверен в артефакте: `filterDropdownOptions` найден в dex внутри
    `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` (размеры совпали с партией 9 — совпадение, dex пересобран,
    mtime APK новые).
- **Грепы 7 запретов clean-core по добавленным строкам** (`git diff` `FormFields.kt` +90.. строк и
  новый `FormFieldsTest.kt`, всего **79** добавленных строк): `POLICYGROUP` 0, `policyGroup` 0,
  `res/layout` 0, `Binding` 0, `BaseActivity` 0, `V2RayVpnService` 0, `V2rayConfigManager` 0,
  `V2RayServiceManager` 0, `DIAG` 0, `protect(` 0, `println(` 0 — **итого 0**.
- **Обвязка T10**: `python -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"` →
  **Ran 103 tests in 10.567s — OK** (каталог `scripts/ui/**` не менялся).

### 16.7. Отклонения и решения (нужно подтверждение оркестратора/владельца)

1. **Пять из шести SHA T12-9 помечены «н/п»** — их подсистема (редактор routing-ruleset'ов) удалена
   в clean-core и по ограничению «ничего из удалённого не возвращаем» не восстанавливается
   (§16.1). Это **не** «перенесено в партию 11»: переносить нечего, пока не принято отдельное
   решение вернуть подсистему. Если решение будет «вернуть» — это отдельная задача **L**:
   `RulesetItem` (+`ensureUniqueIds` из `71631de1`), `RoutingType`, 5 пресетов
   `assets/custom_routing_*.json`, `MmkvManager.encode/decodeRoutingRulesets`,
   `SettingsManager.resetRoutingRulesets*/getPresetRoutingRulesets/saveRoutingRuleset` в редакции
   `a2f558da`, `ui/routing` Compose-экраны (список + редактор) с `ensureActive()` и
   `resolveRoutingDomains` (`58fd1382`), импорт по URL из буфера/QR (`43c8b43e`), откат при отказе
   хранилища (`5356020c`), блокировка правок на время импорта (`a2f558da` + `Components.kt`
   `dragEnabled`), `PREF_ROUTING_DOMAIN_STRATEGY`/`routing_domain_strategy`, строки en+ru; и только
   потом — все шесть SHA одним батчем. Оценка: **L** (2–3 партии), риск **высокий** (это ровно та
   зона T3-паков/`add(0,…)`, которую сейчас никто не трогает).
2. **`ui/compose/Components.kt` (`reorderableDragHandle(enabled=)`/`ReorderableListItem(dragEnabled=)`)
   из `a2f558da` не взят** — без блокируемого списка это параметры без потребителя. Кандидат на
   возврат вместе с экраном импорта (см. п.1).
3. **`enums/RoutingType.kt` / `dto/entities/RulesetItem.kt` не возвращались** — сверено: в дереве их
   нет (`git ls-files` = 0); вопрос `policyGroup`/`POLICYGROUP`/`BalancerStrategyType` не возникает
   (в апстримной версии `RulesetItem` на `49a17b3d` их и нет; `BalancerStrategyType` в форке
   отсутствует и не возвращается).
4. **Порядок приоритетов партии соблюдён не буквально:** по приоритету первым шёл `71631de1`, но он
   н/п (§16.2), поэтому фактически перенесён единственный применимый пункт — `6e3945ec` (последний в
   списке приоритетов).

### 16.8. Риски

- **Редактируемый dropdown (`SubEditActivity`, поля «прошлый/следующий профиль») теперь открывает
  меню при вводе.** На устройстве не проверялось (этап 3): нужно убедиться, что на узком экране
  меню с отфильтрованными подсказками не перекрывает поле ввода неудобно, и что ввод произвольного
  имени (не из списка) не мешает сохранить подписку (меню просто закрыто, `prevProfile`/`nextProfile`
  принимают любое значение).
- **D-pad/ТВ:** фильтр срабатывает только при `editable = true` (2 вызова в `SubEditActivity`);
  остальные 29 вызовов `FormDropdownField` идут с `editable = false` — обход фокуса на ТВ-пульте не
  менялся. Но клавиатурный ввод на ТВ в этих двух полях теперь тоже открывает меню — проверить в
  Т11-сценарии «Подписки».
- **Подсистема правил осталась без upstream-исправлений** (`71631de1`, `a2f558da`, `5356020c`,
  `58fd1382`, `43c8b43e`): практического риска нет, потому что в форке нет ни редактора, ни импорта
  ruleset'ов, но при будущем возврате редактора эти пять коммитов нужно взять **до** первого релиза
  с редактором.

### 16.9. Что переносится дальше

- **T12-10** — Base64/Language: `acd876d0` (`util/Base64Util.kt` — файл уже в дереве с партии 1,
  сверить с `EncodingUtils`), `c5d9141f` (свести `Base64Util` с нашим `EncodingUtils`/`Utils`);
  опционально `c4d3edd5` (Language enum, Q-7); geo-ассеты (`geoip`/`geosite`, `GEO_FILES_SOURCES`,
  `UserAsset`) — **осознанный пропуск по правилу владельца, не возвращать**.
- **T12-11** — `hev-socks5-tunnel` 2.18.0 → 2.21.0 (91 коммит; приёмка: указатель сабмодуля + прогон
  T1/T9 на устройстве).
- **Решение по редактору routing-ruleset'ов** (см. §16.7 п.1) — за владельцем/оркестратором: либо
  «не возвращаем» (тогда 5 SHA T12-9 закрываются как н/п навсегда), либо отдельная задача **L**.
- **Не взятые кандидаты** (остаются в списке): `904c9ace`, `35976757`, опционально `eed5e2d7`,
  `eedb287c`, `4ea9bd95`.

### 16.10. Состояние для следующего агента

- Изменения партии 10 — **в рабочем дереве, не закоммичены** (ветка `clean-core-upstream-20261230`
  @ `64e232a9`): `M` — `ui/compose/FormFields.kt` (+30/−2); новый —
  `test/.../ui/compose/FormFieldsTest.kt`; плюс этот отчёт (§16) и `docs/state/t12.md`
  («Этап 2 (отчёт 89) — партия 10»).
- Числа на этом состоянии: UNIT **143/879/0/0/1**; линт **0 errors / 287 warnings / 2 hints**; APK
  **fdroid arm64 34 215 968 Б (vc 5076901, metadata 5076900), tv arm64 34 215 868 Б (vc 4000769)**
  (2.4.9); `test_app_ui.py` **103 OK**; грепы запретов 0 (**79** добавленных строк).
- Не тронуты: тулчейн, версия приложения (`769` / `2.4.9`), правила/DNS-билдеры
  (`CoreConfigManager.configureRouting`, `CoreConfigDnsBuilder`, `SmartPoolConfigBuilder`),
  `scripts/ui/**`, `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**`, `.gitignore`, geo-ассеты;
  устройство `ca8fcf7` не трогалось; на устройстве партия **не проверялась** (этап 3, отчёт 90).
- Дальше по плану: **T12-10** (Base64) → **T12-11** (`hev-socks5-tunnel` 2.21.0) → приёмка этапа 3
  (отчёт 90).

## Партия 11 (T12-10 Base64 + T12-11 hev 2.21.0)

Ветка `clean-core-upstream-20261230` @ `ef0851a4`, дерево на старте чистое. Изменения **в рабочем
дереве, не закоммичены**; устройство `ca8fcf7` не трогалось.

### 17.1. T12-10 — Base64 (`acd876d0` + `c5d9141f`): сделано

- **Что было.** `Utils.decode/encode/tryDecodeBase64` — тонкие фасады над
  `util/EncodingUtils.kt` (там был свой декодер: `Regex("\\s+")` → `java.util.Base64` →
  `android.util.Base64` как 3-я/4-я попытка, ручная реконструкция padding `(4 − len % 4) % 4`,
  `trimEnd('=')` только во `decode`). Additive-файл `util/Base64Util.kt` из партии 1
  (порт `c5d9141f` 1:1, Kotlin-кодек `kotlin.io.encoding.Base64`,
  `PaddingOption.ABSENT_OPTIONAL` для обоих алфавитов) в дереве **уже был**, но использовался
  только в `handler/SubscriptionInfoParser.kt` (`decodeBase64: (String) -> String = Base64Util::decode`)
  и в `test/.../util/Base64UtilTest.kt` (4 теста).
- **Что сделано.** `util/EncodingUtils.kt` — `decode`, `tryDecodeBase64`, `encode` теперь
  делегируют в `Base64Util` (`decode(text) = Base64Util.decode(text)`,
  `tryDecodeBase64(text) = Base64Util.decode(text).takeIf { it.isNotEmpty() }`,
  `encode = Base64Util.encode(text, removePadding)`); удалены ставший ненужным
  `private val WHITESPACE_REGEX` и импорт `android.util.Base64`. Итог — та же комбинация, что у
  апстрима (`acd876d0` перевёл `Utils` на Kotlin-кодек + `c5d9141f` вынес в `Base64Util`), но
  **фасад `Utils.decode/encode/tryDecodeBase64` сохранён**: у нас на него опираются 19 файлов
  (`fmt/*`, `handler/AngConfigManager`, `handler/AngSubscriptionUpdater`, `smartpool/SmartSubFetcher`,
  `util/HttpUtil`, `ui/main/MainActivity`), апстрим же эти вызовы переписал на `Base64Util`
  напрямую — поведение идентично, потому что обе дороги ведут в `Base64Util`.
- **Новое поведение, которое пришло вместе с `acd876d0`:** снятие BOM (`trimStart('\uFEFF')`),
  удаление любых пробельных/переводов строк, оба алфавита (standard → URL-safe), опциональный
  padding и откат «срезать лишние `=`» (`aHR0c…bWw===`), `encode(removePadding = true)` →
  `PaddingOption.ABSENT`. `Utils.getDeviceIdForXUDPBaseKey()` по-прежнему на
  `android.util.Base64` (URL_SAFE | NO_PADDING) — как у апстрима, не менялось.
- **Тесты.** `test/.../UtilsTest.kt` **+4** (порт тестов `acd876d0` 1:1):
  `test_decode_urlSafeBatchWithoutPadding`, `test_decode_standardAlphabet`,
  `test_decode_withWhitespaceBomAndExtraPadding`, `test_decode_invalidInputReturnsEmpty`.
  Прежние 4 base64-теста `UtilsTest` (пробелы/переносы, без padding, URL-safe, невалидный вход)
  оставлены. `Base64UtilTest` (4) не менялся.
- **Не взято (зафиксировано):**
  - **`c4d3edd5`** (Language enum → опции) — **не взят**, решение Q-7 отчёта 88 (переписывает
    `Language`-перечисление и все места выбора языка; отдельная задача вне T12).
  - **geo-ассеты** (`geoip`/`geosite`, `GEO_FILES_SOURCES`, `ui/userasset/**`, коммиты `56897a6c`,
    `4c122425`, `1e5c694e`, `dedecf31`, `0a55a90f`, `3a363e9c`) — **осознанный пропуск по правилу
    владельца** (не возвращаем), в дереве их нет (`git grep GEO_FILES_SOURCES` = 0).
- **Риск.** Кодек Kotlin строже, чем `android.util.Base64` (последний игнорировал часть
  неалфавитных символов). Проверено общим прогоном: `ShadowsocksFmt`, `SocksFmt`, `VmessFmt`,
  `V2rayNFmt`, `SubscriptionInfoParser` и `UtilsTest` — все зелёные (883 теста), поведение
  невалидного входа (`"a"`, `"!!!not-base64!!!"`, пустая строка, `null`) сохранено.

### 17.2. T12-11 — `hev-socks5-tunnel` 2.18.0 → 2.21.0: сделано

- **Указатель сабмодуля.** Было `d9dca26c` (2.18.0), стало **`74a76b9e`** = тег **`2.21.0`**
  (`git -C hev-socks5-tunnel checkout 2.21.0`, HEAD `74a76b9`). Это **ровно тот коммит, что
  записан в `upstream/master`**: `git ls-tree upstream/master hev-socks5-tunnel` = `74a76b9eca60…`.
  Расхождение с отчётами 88 §2.4 и аддендумом §2.2, где назван `17c3cb8f`: **такого объекта в
  репозитории hev нет** (`git cat-file -t 17c3cb8f` → `fatal: Not a valid object name`) — в
  отчётах этапа 1 указан несуществующий SHA; фактический апстримный указатель и тег = `74a76b9`.
- **Объём.** `git rev-list --count 2.18.0..2.21.0` = **107** коммитов (в отчёте 88/аддендуме
  значилось 91 — фактическое число 107). Вложенные сабмодули hev подтянуты
  (`git submodule update --init --recursive`): `src/core` `d9c3901`, `third-part/lwip` `8115cd6`
  (2.2.1.12), `third-part/yaml` `0c82efd` (0.2.5.4), `third-part/hev-task-system` `9d9ecae` (5.13.0).
- **Что в них (по `git log`/diff 2.18.0..2.21.0):** two-stage UDP timeout для новых сессий
  (`5510895`), offloads — TSO/USO/jumbo (`767401d`, `7d60461`, `b1ce1e6`, `3f72d3d`), освобождение
  стека/памяти простаивающих сессий (`9b2c232`, `1883645`, `50d7b41`, `2442a20`, `5a9a6d7`), фикс
  залипания мелких TCP-записей на delayed ACK (#346 `77231cf`), фикс зависания остановки туннеля
  (#344 `e383949`), фикс `max-session-count` под churn (#339 `9bb1035`) и off-by-one (`867e1e5`),
  компактизация мелких пакетов (`70bced9`), `udp-new-timeout` в конфиге, hardening парсинга
  mapped-DNS (`149f7a2`), wintun ring capacity (Windows, `dff8778`), фиксы утечек fd
  (`a6aa701`, `86e33de`, `23f0ee7`), фикс зависания при невозможности создать задачу сессии
  (`da78370`), отказ от MSYS2/нативная Windows-сборка в апстриме (`cb1170d`, `c20a190`) — нас не
  касается, собираем NDK-шным `Android.mk`.
- **Сверка `hevc.conf` с нашим кодом (обязательная часть задачи).** Конфиг пишет только
  `service/TProxyService.kt::buildConfig()` (`VpnBuilderHelper.kt` hev-конфиг не трогает —
  `git grep hev|tunnel:` по `service/` даёт лишь `TProxyService.kt` и `service/AGENTS.md`). Наши
  ключи: `tunnel.mtu`, `tunnel.ipv4`, `tunnel.ipv6` (при `PREF_IPV6_ENABLED`),
  `socks5.port/address/udp/username/password`, `misc.tcp-read-write-timeout`,
  `misc.udp-read-write-timeout`, `misc.log-level`.
  - В `src/hev-config.c` 2.21.0 **все они на месте**, ни один не переименован и не удалён,
    обязательных новых ключей **нет** (`hev_config_reset()` задаёт дефолты для всего).
  - **Новые ключи 2.21.0 (все опциональные):** `tunnel.offload.{tso,uso,jumbo}` (булевы; дефолт —
    все три включены), `misc.udp-new-timeout` (мс, дефолт 10000 — «UDP timeout before a session is
    established»), `misc.wintun-ring-capacity` (только Windows, дефолт 512 KiB).
  - **Правки конфиг-билдера не потребовались:** `buildConfig()` в `upstream/master` (коммит-указатель
    `74a76b9`) **байт-в-байт совпадает с нашим** (`git show upstream/master:…/service/TProxyService.kt`
    — те же 14 `appendLine`, ни одного нового ключа). Мы намеренно оставлены 1:1 с апстримом.
- **Offload на Android — разобрано, риска в старте нет, но проверять на устройстве.** Проба
  полностью защитная (`src/hev-tunnel-linux.c::hev_tunnel_set_offload`): любой сбой
  (`TUNGETIFF`/`TUNGETVNETHDRSZ`/`TUNSETOFFLOAD`) и отсутствие `IFF_VNET_HDR` на fd → откат на
  плоские пакеты. У `VpnService`-fd `IFF_VNET_HDR` нет → в лог пойдёт
  `socks5 tunnel offload: -tso -uso +jumbo` и туннель работает обычными пакетами. Нюанс: флаг
  `JUMBO` выставляется **до** проверки `IFF_VNET_HDR` (`tun_offload = offload & JUMBO`), поэтому на
  Android он остаётся включённым и `hev-socks5-tunnel.c` вызывает `tcp_pcb_set_gso(pcb)` — сегменты
  до 64K пишутся в tun «плоскими» пакетами (расчёт поставщика: ядро их принимает; комментарий к
  ключу: «disable it if the traffic is forwarded to other interfaces» — у нас не forwarded).
  **Проверить на устройстве на этапе 3** (T1: 10807→204, VPN поднимается, T9 LAN sharing); если
  пойдут проблемы с крупными сегментами — добавить в `buildConfig()`
  `tunnel: offload: jumbo: false` (сейчас не добавляли, чтобы остаться 1:1 с апстримом).
- **Сборка.** `make tunnel` = **OK с первой попытки** (3m20s, NDK `28.2.13676358`,
  `APP_ABI="armeabi-v7a arm64-v8a x86 x86_64"`). `make deploy` = **OK**; `guard_aar`:
  `submodule HEAD` = `recorded pointer` = `00e805b705cbdb1bd935450e62bdf56558241e3c`, штампа
  `V2rayNG/app/libs/libv2ray.aar.commit` не было → **WARN** (не FATAL: `AAR_GUARD_STRICT` не задан),
  затем `deploy` сам перештамповал `libv2ray.aar.commit` = `00e805b7…`; guard **не сломан**, повторный
  `make deploy` даст `[OK]` (WARN снят). Побочно `deploy` перекопировал `libv2ray.aar` из
  `AndroidLibXrayLite` (55 085 098 Б — тот же, что был; `make core` не запускался).
- **`.so` (4 ABI, `V2rayNG/app/libs/<abi>/`, mtime 10:56 local):** `libhev-socks5-tunnel.so` —
  arm64-v8a **362 168 Б**, armeabi-v7a **247 852 Б**, x86 **347 308 Б**, x86_64 **360 344 Б**
  (+ `hev-socks5-tunnel-bin` 257 304 / 174 104 / 253 000 / 254 944 Б). В новом `.so` найдены строки
  2.21.0: `socks5 tunnel offload`, `udp-new-timeout`, `wintun-ring-capacity` —
  подтверждение, что собрался именно 2.21.0. `V2rayNG/app/libs` в `.gitignore` (строка 30),
  поэтому `git status` показывает только `M hev-socks5-tunnel` (указатель) + 2 Kotlin-файла.

### 17.3. Файлы партии 11

| Файл | Что |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/util/EncodingUtils.kt` | `M`, 35 строк диффа (делегирование в `Base64Util`, минус `WHITESPACE_REGEX` и импорт `android.util.Base64`) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/UtilsTest.kt` | `M`, +40 (4 теста из `acd876d0`) |
| `hev-socks5-tunnel` (gitlink) | `M`, `d9dca26` → `74a76b9` (2.21.0) |
| `docs/reports/89-t12-upstream-xray-fix.md` | этот раздел (§17) |
| `docs/state/t12.md` | секция «Этап 2 (отчёт 89) — партия 11» |

Сборка сабмодуля: `hev-socks5-tunnel` (+ его вложенные `src/core`, `third-part/lwip`,
`third-part/yaml`, `third-part/hev-task-system` подтянуты на коммиты 2.21.0), результат —
`V2rayNG/app/libs/<abi>/libhev-socks5-tunnel.so` (+ `hev-socks5-tunnel-bin`), `E:/v2rayNG/libs` и
`E:/v2rayNG/obj` (не в git).

### 17.4. Проверки партии 11 (числа из артефактов)

- **UNIT:** `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain` = **BUILD
  SUCCESSFUL 2m45s**; XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/` —
  **143 набора / 883 теста / 0 failures / 0 errors / 1 skipped** (было 143/879 — ровно +4 теста
  `UtilsTest`, наборов не прибавилось; `UtilsTest` — 14 тестов, все PASSED).
- **Грепы 7 запретов clean-core** по добавленным строкам изменённых файлов (**44** строки диффа) = **0**
  (`POLICYGROUP|policyGroup`, `res/layout`, `*Binding`, `BaseActivity`, `V2RayVpnService`,
  `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `.protect(`, `println(`).
- **Линт:** `:app:lintFdroidDebug` → `V2rayNG/app/build/reports/lint-results-fdroidDebug.txt`:
  **0 errors / 287 warnings / 2 hints** (порог 287 соблюдён).
- **Обвязка:** `python -m unittest discover -s scripts/ui -p "test_app_ui.py"` —
  **Ran 103 tests in 9.289s — OK**.
- **APK:** `:app:assembleFdroidDebug :app:assembleTvDebug` = **BUILD SUCCESSFUL 2m55s**
  (11:08:45–11:08:51 local): `v2rayNG_2.4.9-fdroid_arm64-v8a.apk` **34 215 968 Б** (11:08:48;
  `output-metadata.json`: versionCode **5076901** arm64-сплит, база 5076900, versionName `2.4.9`),
  `v2rayNG_2.4.9_arm64-v8a.apk` (tv) **34 215 868 Б** (11:08:45; versionCode **4000769**, `2.4.9`);
  universal 79 991 581 / 79 991 485 Б. Внутри обоих APK `lib/arm64-v8a/libhev-socks5-tunnel.so` =
  **362 168 Б** и содержит строки 2.21.0 (`socks5 tunnel offload` ×2, `udp-new-timeout`,
  `wintun-ring-capacity`), `libgojni.so` 35 702 168 Б (не менялся), 641 запись.
- **Сабмодуль:** `git -C hev-socks5-tunnel log --oneline -1` = `74a76b9`, `git submodule status`
  внутри hev — все 4 вложенных на коммитах 2.21.0 (без `+`/`-`).

### 17.5. Отклонения

1. **Фасад `Utils.decode/encode/tryDecodeBase64` оставлен** (апстрим его удалил, переведя вызовы на
   `Base64Util`): у нас на него завязаны 19 файлов clean-core; поведение то же (делегирование в
   `Base64Util`).
2. **`c4d3edd5` (Language) не взят** — Q-7; **geo-ассеты не возвращались** — правило владельца.
3. **Конфиг `hevc.conf` не менялся** — все наши ключи живы, новых обязательных нет, билдер
   апстрима 1:1 с нашим. `tunnel.offload` намеренно не задаём (дефолт апстрима).
4. **Указатель `17c3cb8f` из отчётов 88/аддендума не существует** в репозитории hev; фактический
   апстримный указатель и тег 2.21.0 = `74a76b9`; число коммитов в диапазоне — **107**, не 91.
5. `make deploy` заново скопировал `libv2ray.aar` из сабмодуля и **создал** штамп
   `V2rayNG/app/libs/libv2ray.aar.commit` (`00e805b7…`); файл в `.gitignore`, в git не попадёт.

### 17.6. Риски

- **Offload/jumbo на Android** (см. §17.2): проба защитная, но `JUMBO` остаётся включённым и на
  `VpnService`-fd (нет `IFF_VNET_HDR`) → сегменты до 64K в tun. Проверка на устройстве обязательна
  (этап 3); откат — одна строка в `buildConfig()` (`offload: jumbo: false`) или возврат указателя
  сабмодуля на `d9dca26` + `make tunnel && make deploy`.
- **Base64-кодек стал строже** (Kotlin вместо `android.util.Base64`) — все существующие тесты
  форматов/подписок зелёные; риск остаётся только для «мусорного» base64 из чужих подписок
  (раньше android-декодер мог молча игнорировать часть символов, теперь такой вход даёт `""`, и
  импорт падает на следующую ветку разбора — в `AngConfigBatchImporter` второй попытки
  `parseBatchConfig(server)` уже есть).
- **107 коммитов hev** меняют память/таймауты/стек-аллокатор (`hev-task-system` 5.13.0): нагрузочный
  сценарий на устройстве (долгий VPN, много сессий, T9 LAN sharing) — этап 3.

### 17.7. Что дальше

- **T12-этап 2 закрыт**: T12-1…T12-15 распределены по партиям 1–11 (T12-10 сужен до Base64 по
  правилу владельца и Q-7). Открытые решения за оркестратором/владельцем: **редактор
  routing-ruleset'ов** (отчёт §16.7 п.1, 5 SHA T12-9) — «не возвращаем» или отдельная задача **L**.
- **Этап 3 — приёмка на `ca8fcf7` (отчёт 90):** `adb install -r` сборки 2.4.9/769 (fdroid) и
  4_000_769 (tv); VPN поднимается на новом hev 2.21.0 (T1: 10807→204, T9 LAN sharing) → отдельно
  посмотреть крупные TCP-сегменты/стабильность сессий; `[HomeFocus] start focus ok` в `/log`;
  C10/C11/C12; «Настройки» с пульта; `online_sub` и локальная подписка (2–3 обновления, пересборка
  пула SmartPool); xdrive/MASQUE-профили; инфо-бокс подписки (Compose-рендер).
- Кандидаты, не взятые (из §16.9): `904c9ace`, `35976757`, `eed5e2d7`, `eedb287c`, `4ea9bd95`,
  `c4d3edd5`.

### 17.8. Состояние для следующего агента

- В рабочем дереве (не закоммичено, ветка `clean-core-upstream-20261230` @ `ef0851a4`):
  `M V2rayNG/app/src/main/java/com/v2ray/ang/util/EncodingUtils.kt`,
  `M V2rayNG/app/src/test/java/com/v2ray/ang/UtilsTest.kt`, `M hev-socks5-tunnel` (указатель
  `d9dca26` → `74a76b9`), `M docs/reports/89-t12-upstream-xray-fix.md`, `M docs/state/t12.md`.
  **Коммитить — оркестратору**; при коммите добавить `git add hev-socks5-tunnel` (указатель 2.21.0).
- Собранные 2.21.0 `.so` уже лежат в `V2rayNG/app/libs/<abi>/` (в `.gitignore`), APK этой партии
  собраны с ними; `hev-socks5-tunnel` и вложенные сабмодули — на коммитах 2.21.0 (detached).
- Числа на этом состоянии: UNIT **143/883/0/0/1**, линт **0 errors / 287 warnings / 2 hints**,
  `test_app_ui.py` **103 OK**; грепы запретов **0** (44 добавленные строки); APK — см. §17.4.
- Не тронуты: тулчейн, версия приложения (`769` / `2.4.9`), `AndroidLibXrayLite` (`00e805b`,
  `make core` не запускался), `scripts/ui/**`, `.gitignore`, geo-ассеты; устройство `ca8fcf7` не
  трогалось.
