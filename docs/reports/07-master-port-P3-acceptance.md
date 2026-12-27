# 07. Приёмка P3 (перенос master → clean-core)

Этап 3 (независимая приёмка), кусок **P3**: авто-правила из Gist и кэш блок-листа. Код **не правился**:
только чтение, `git status/diff/show`, `Select-String`, ripgrep и один перепрогон Gradle.
Основание: `docs/reports/01-master-port-recon.md` (§4 п.3, §6 **P3**, §7), `docs/reports/06-master-port-P3.md`,
`docs/reports/04-master-port-P2.md`, `05-master-port-P2-acceptance.md`, `AGENTS.md`, `docs/WORKFLOW.md`
(§5–§6), `docs/HANDOFF.md`. Ветка `clean-core`, рабочее дерево `E:\v2rayNG`,
окружение `$env:ANDROID_HOME='E:\Android\Sdk'`.

## 0. Вердикт

**10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО** по пунктам чек-листа приёмки.
Блокирующих дефектов нет. Пять замечаний R1–R5 (одно — к заказчику, до P9) и одно информационное R6
(обоснованность расхождения §4.3) — в §2. Вне чек-листа НЕ ПРОВЕРЕНО: полный прогон, `assembleFdroidDebug`,
`lintFdroidDebug`, живой Gist, раундтрип MMKV, поведение на устройстве (см. §3).

## 1. Таблица пунктов чек-листа

| # | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы по отчёту 06 | **ПОДТВЕРЖДЕНО** | `git status --short` (24 строки): P3 — ровно 4 пути: `M V2rayNG/app/src/main/java/com/v2ray/ang/dto/entities/SubscriptionItem.kt`, `?? .../dto/entities/AutoGroupRule.kt`, `?? .../smartpool/gist/GistAutoRuleProvider.kt`, `?? .../test/.../smartpool/gist/GistAutoRuleProviderTest.kt`. `git diff --numstat SubscriptionItem.kt` → `5 0` (заявлено `+5/−0`). Размеры: `GistAutoRuleProvider.kt` 12393 б (294 строки), `AutoGroupRule.kt` 1011 б, тест 14260 б (16 `@Test`). Прочие строки `git status` — P1/P2/инфраструктура (`.gitignore`, `Makefile`, `AGENTS.md`, `docs/`, `GzipUtil.kt`, `NearbyPackageDto.kt`, `AutoGroupMatcher.kt`) |
| 2 | Запреты заказчика и чистота JVM | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|Binding\|DIAG'` по четырём файлам P3 → **0 совпадений в каждом**. По всему `app/src/main/java` `POLICYGROUP\|policyGroup` → **0 строк**. `Select-String '^import android\.'` по тем же файлам → **0** (импорты `GistAutoRuleProvider.kt:3–14`: `com.v2ray.ang.*` + `java.io.Serializable` в `AutoGroupRule.kt:3`). `Test-Path V2rayNG\app\src\main\res\layout` → `False`. `MmkvManager.kt` в `git status` отсутствует (легаси-хранилище не тронуто) |
| 3 | Смысл переноса vs `master` | **ПОДТВЕРЖДЕНО** (R2, R4) | Эталон `git show master:.../handler/GistRuleProvider.kt`. `parseRulesFromJson` (`GistAutoRuleProvider.kt:84–107`): тот же 5-польный `GistRuleDto` (строки 39–45 ↔ `master` 15–21), пропуск строк с пустыми `remarks`/`regex`, `tolerance ?: 50.0`, `interval ?: "3m"`, `isFromGist = true`, `id = Utils.getUuid()` (строка 92 ↔ `master:53`), `null` на пустом/битом JSON (строка 85, `runCatching … getOrNull() ?: return null` ↔ `master:39–60`). `mapStrategyToType` (`:55–61`) — мастер-нумерация `least load→1`, `random→2`, `round robin→3`, иначе `0`, плюс задокументированные (§4.9) токены clean-core. `cacheBusterUrl` (`:69–72`) — `?nocache=`/`&nocache=` как `master:30–34`. `fetchAndParseRules` (`:109–120`) — `null to null` при пустом URL/пустом ответе/битом payload. `syncQuickTileGists` в порте **отсутствует** (поиск `syncQuickTileGists` по `app/src` → 0 строк; отложено в P5 по §6 P3 плана 01). `parsePoolJson`/`parseBlacklistJson` **не продублированы**: в `GistAutoRuleProvider.kt` их нет, оба живут в `GistSyncManager.kt:31` и `:38`; `parseBlocklistFromJson` не перенесён (§4.8). Расхождения §4.1–4.12 отчёта 06 сверены — все обоснованы, кроме недокументированного trim (R2) |
| 4 | Маппинг правил → профили `SMART_POOL` | **ПОДТВЕРЖДЕНО** (R1) | `buildPoolProfile` (`GistAutoRuleProvider.kt:147–163`) ставит ровно те же поля, что `GistSyncManager.syncRulesToSmartPool` (`GistSyncManager.kt:63–97`): `configType = SMART_POOL` (`ProfileItem.create`, `:152`), `remarks` (`:153`), `subscriptionId = SMART_POOL_GROUP_ID` (`:154` ↔ `GistSyncManager.kt:79`), `server = AppConfig.LOOPBACK` (`:155` ↔ `:80`), `serverPort = DISPATCHER_PORT` (`:156` ↔ `:81`, `SmartPoolConstants.kt:5` = 10808), `smartPoolFilterRegex` (`:157` ↔ `:82`), `smartPoolPolicyType` (`:158`), `smartPoolInterval` (`:159`), `smartPoolTolerance` (`:160`), `smartPoolTargetSubId` (`:161`). Все поля существуют в `ProfileItem.kt:71–78`. Второго механизма нет: `POLICYGROUP` в дереве не вводился, аналога `ensurePolicyGroups` из master нет. Отличия от `syncRulesToSmartPool` — только задокументированные: политика через `policyTypeFor` (§4.3, `:63–67`), `targetSubId` из подписки (§4.4), проверка `isNotBlank()` перед записью `smartPoolTargetSubId` (`:161`), плюс гейт по совпадениям и reuse по `remarks` (R1) |
| 5 | Совместимость MMKV-DTO | **ПОДТВЕРЖДЕНО** (R3) | `SubscriptionItem.kt:27–31` — все 5 полей с дефолтами: `autoGroupRules: MutableList<AutoGroupRule> = mutableListOf()`, `autoGroupGistUrl/lastGistRulesJson/blocklistGistUrl/lastBlocklistJson: String? = null`. Все параметры конструктора (`:6–31`) имеют значения по умолчанию, значит Kotlin генерирует параметрless-конструктор — механика уже работает для ранее добавленных `mimicry*` (`:19–26`). Сериализация — Gson: `MmkvSubscriptionStorage.kt:45` `JsonUtil.toJson(subItem)`, `:55` `JsonUtil.fromJsonSafe(json, SubscriptionItem::class.java)` (`JsonUtil.kt:46–54` — ловит исключение и отдаёт `null`). Отсутствующие в старой записи ключи оставляются значениями конструктора, неизвестные ключи Gson игнорирует — миграция не нужна, ключ `KEY_SUB_IDS` не менялся (`MmkvSubscriptionStorage.kt:59`). `SubscriptionItem` не `Serializable` и не `Parcelable` — `@SerializedName` нигде в файле не используется, добавление его только для новых полей нарушило бы единообразие; `AutoGroupRule` помечен `Serializable` (`AutoGroupRule.kt:17`), как соседние `dto/gist/GistRuleItem.kt:16`, `GistBlacklistItem.kt:8`. Живой раундтрип не прогонялся — §3 |
| 6 | Безопасность на границах | **ПОДТВЕРЖДЕНО** | Пустой/отсутствующий URL: `resolveRules` (`:128–130`) отдаёт только локальные правила, кэш игнорируется (тест 8); `fetchAndParseRules` (`:114`) — `null to null` без вызова `fetch` (тест 5). Битый JSON: `parseRulesFromJson` (`:84–88`) → `null` (тест 3: `""`, `"   "`, `not json`, обрезанный массив); битый payload от сервера → fallback на кэш (тест 7 — при валидном кэше) и 0 правил при битом кэше (тест 9). Гейт «правило без совпадений пула не создаёт»: `:187` `validCandidates.none { AutoGroupMatcher.matchProfile(it, rule.regex) } continue`, кандидаты отфильтрованы `:180` `AutoGroupMatcher.isValidForAutoGroup` (отсекает `SMART_POOL`/`CUSTOM`, `AutoGroupMatcher.kt:42–46`) — тест 13. Сеть только через параметр `fetch` (дефолт `::fetchGistContent`, `:74–79`): в тестах — лямбды, реальных запросов нет; хосты синтетические `*.example.com`. Без инициализированного хранилища — `:215` и `:244` (`!MmkvManager.isInitialized`) → `false`/`0` (тест 16). `runCatching` вокруг `fetch` в `fetchAndParseRules` (`:116`), `fetchBlocklistContent` (`:200`) и `fetchGistContent` (`:74`) — исключения наружу не выходят |
| 7 | Тесты: наборы и числа JUnit XML | **ПОДТВЕРЖДЕНО** | Каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest`: **35 файлов = 35 наборов**, сумма `tests=120 failures=0 errors=0 skipped=1` — совпадает с §3.3 отчёта 06. По наборам: `smartpool.gist.GistAutoRuleProviderTest` **16/0/0/0** (в файле ровно 16 `@Test`), `gist.GistRuleParserTest` 2/0/0/0, `gist.GistBlacklistTest` 1/0/0/0, `gist.GistPoolResolverTest` 1/0/0/0, `gist.GistSyncMatrixFetcherTest` 3/0/0/0, `smartpool.AutoGroupMatcherTest` 8/0/0/0, единственный skipped — `SmartSubOnlineIntegrationTest` 1/0/0/1. Арифметика: 120 − 16 = 104 (база P2, принята в отчёте 05). До перепрогона mtime всех XML `12/26/2026 02:28:53`, новее исходников (`GistAutoRuleProviderTest.kt` 02:27:45, `GistAutoRuleProvider.kt` 02:23:13, `SubscriptionItem.kt` 02:22:01, `AutoGroupRule.kt` 02:21:29) |
| 8 | Перепроверочный прогон Gradle | **ПОДТВЕРЖДЕНО** | См. §1.1 |
| 9 | Чистота | **ПОДТВЕРЖДЕНО** | `Test-Path tmp-agents` → `False` на старте приёмки (создавался только под `worklog-07.md`, удалён в конце — §4). `Get-ChildItem docs\reports`: `01-master-port-recon.md`, `02-master-port-P1.md`, `03-master-port-P1-acceptance.md`, `04-master-port-P2.md`, `05-master-port-P2-acceptance.md`, `06-master-port-P3.md` — ровно 01–06 (+ этот 07). `Select-String 'DIAG'` по трём новым файлам P3 → **0** |
| 10 | «Не подключён к точке вызова» | **ПОДТВЕРЖДЕНО** (не критично для P3) | ripgrep по `V2rayNG/app/src` (`ensureSmartPoolRulesFor\|syncBlocklist\|GistAutoRuleProvider\|autoGroupRules\|autoGroupGistUrl\|lastGistRulesJson\|lastBlocklistJson\|blocklistGistUrl`): упоминания — только `SubscriptionItem.kt:27–31`, сам `GistAutoRuleProvider.kt` и тест. Ни `AngSubscriptionUpdater`, ни `SubscriptionUpdater`, ни `GistSyncManager`, ни Compose-экраны не вызывают `ensureSmartPoolRulesFor`/`syncBlocklist`; `lastBlocklistJson`/`lastGistRulesJson` никто не читает. По плану 01 §6 P3 «Результат: `ensureSmartPoolRulesFor(subId)` + тесты» — подключение не входило; хук — P9 (кнопка «пересоздать пулы»), `syncQuickTileGists` — P5. Оценка: **не критично для P3**, но до P9 код остаётся мёртвым (см. §2 R5, §4) |

### 1.1. Пункт 8 — фактический перепроверочный прогон

Команда (из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`, фоновая задача `bg_64`):

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

Итог: `exit 0`, хвост вывода:

```
GistSyncMatrixFetcherTest > testBlankUrlReturnsEmpty() PASSED
GistSyncMatrixFetcherTest > testGistSyncResultEvaluation() PASSED
BUILD SUCCESSFUL in 44s
28 actionable tasks: 28 executed
```

Первый запуск (`bg_63`) упал не на сборке, а на моей команде: при `cwd = E:\v2rayNG\V2rayNG` строка
начиналась с `cd E:\v2rayNG`, поэтому `.\gradlew.bat` не нашёлся (`CommandNotFoundException`). Повторный
запуск из правильного каталога — зелёный. Чужих сборок и `*.lock` в `V2rayNG\app\build` на момент
старта не было (два простаивающих java-демона), ничего не убивалось.

После перепрогона XML перезаписаны (mtime `12/26/2026 02:42:19`) с **теми же** числами: 35 файлов,
`tests=120 failures=0 errors=0 skipped=1`; `GistAutoRuleProviderTest` 16/0/0/0, `GistRuleParserTest` 2,
`GistBlacklistTest` 1, `GistPoolResolverTest` 1, `GistSyncMatrixFetcherTest` 3, `AutoGroupMatcherTest` 8,
`SmartSubOnlineIntegrationTest` 1/0/0/1. Рабочее дерево не изменилось (`git status --short` — те же
24 строки); упомянутый в отчёте 06 `IllegalStateException: Expected BEGIN_ARRAY` — ожидаемый `LogUtil.e`
из кейса с битым JSON, в XML набор зелёный.

## 2. Дефекты и замечания (приоритет)

Блокирующих дефектов нет. Ни одно замечание не требует правки кода ради закрытия P3.

| ID | Приоритет | Что | Что сделать |
|---|---|---|---|
| R1 | средний (риск поведения, решение заказчика — до P9) | Идентичность пул-профиля — только `remarks`: `GistAutoRuleProvider.kt:189` `existingPools.firstOrNull { it.second.remarks == rule.remarks }`. Два следствия. (а) Ручной пул пользователя с теми же `remarks`, что у правила, будет молча перезаписан (`smartPoolFilterRegex`/политика/интервал/допуск/`smartPoolTargetSubId`), хотя §1.4 отчёта 06 говорит «чужие профили не перезаписываются» — это верно только для профилей с другим `remarks` (тест 12 проверяет именно такой случай). (б) `GistSyncManager.syncRulesToSmartPool` (`GistSyncManager.kt:76`) использует тот же признак в той же группе `SMART_POOL_GROUP_ID`, поэтому глобальное Gist-правило и подписочное правило с одинаковыми `remarks` будут перетирать друг друга (кто позже записал). В `master` группа искалась по паре `remarks + policyGroupFilter` (`AutoOutboundBuilder.ensurePolicyGroups`), т.е. при смене фильтра создавался новый профиль | До P9 (когда появится UI/кнопка «пересоздать пулы» и оба пути станут живыми) ввести явный признак происхождения (например, поле `source`/префикс в `remarks` или отдельный список guid) либо сознательно принять last-writer-wins и записать это в `HANDOFF.md`. Код P3 не меняю |
| R2 | низкий (документационное) | В `parseRulesFromJson` добавлен `.trim()` для `remarks` и `regex` (`GistAutoRuleProvider.kt:90–91`); в `master` (`GistRuleProvider.kt:48–56`) проверялось `isNullOrBlank()` без обрезки, значения писались как есть. В §4 отчёта 06 задокументирован только `interval` (п. 4.10), про trim нет. Практический эффект: шаблон с намеренным ведущим/хвостовым пробелом (редко, но, например, `" RU "`) в порте станет другим | Дописать строкой в §4 отчёта 06 или в `HANDOFF.md`; если хочется строгого паритета — `trim()` оставить только для проверки на пустоту, а в правило писать исходный `regex`. Не блокирует |
| R3 | низкий (производительность/шум записи) | `parseRulesFromJson` каждый раз выдаёт новые `id` (`Utils.getUuid()`, строка 92 — как в master), поэтому `subItem.autoGroupRules != resolution.rules` (`:260`) истинно почти всегда и `MmkvManager.encodeSubscription` (`:264`) вызывается на каждом прогоне даже при неизменном payload (при этом `lastGistRulesJson` не меняется — сравнение на `:256`). Master писал подписку безусловно, так что это не регресс, а унаследованный шум | Ничего; при P9 — сохранять `id` по `remarks`/`regex` или сравнивать правила без `id`. Не блокирует |
| R4 | информационное | В одном пакете `smartpool.gist` теперь две схемы правил: `GistAutoRuleProvider.GistRuleDto` (5 полей, master-совместимая, `null` на битом JSON) и `dto.gist.GistRuleItem` (9 полей, дефолты `lowest_latency`/`20s`/`30.0`/`validationMethod`/`portLimit`/`subUpdateInterval`/`sourceGroup`, контракт «битый JSON → `emptyList()`»). Дубля парсинга нет — контракты и наборы полей разные, оба нужны; но внешне схемы похожи | Зафиксировать в `HANDOFF.md` одной строкой, чтобы на P5/P9 их не склеили в одну (иначе потеряются либо дефолты `GistRuleItem`, либо `null`-контракт мастера) |
| R5 | информационное | `lastBlocklistJson` и `lastGistRulesJson` сейчас никто не читает: grep по `app/src` — только запись в `GistAutoRuleProvider.kt:224`/`:257`. Потребителя кэша блок-листа (в master — `V2rayConfigManager`, которого в clean-core нет) нет до P9; `parseBlocklistFromJson` не переносился осознанно (§4.8). Заявлено в §4.11 и §5.6 отчёта 06 — соответствует факту | Ничего до P9; при подключении убедиться, что читается `SubscriptionItem.lastBlocklistJson` (подписка), а не `GistSyncManager`-настройки (глобальный ключ `PREF_GIST_BLACKLIST`) — это два разных источника |
| R6 | информационное | Расхождение §4.3 (тип `"1"` Least Load → политика `lowest_latency`) проверено на потребителях: `SmartPoolUiState.kt:58–60` объявляет ровно три политики, `ServerSmartPoolActivity.kt:66–75` для любого иного значения даёт `POLICY_LOWEST_LATENCY` (ветка `else`), `SmartPoolUiState.kt:71` — тоже `?: POLICY_LOWEST_LATENCY`. Т.е. даже если бы в `smartPoolPolicyType` попало `"1"`, балансировщик/экран всё равно вели бы себя как `lowest_latency`. Данные правила при этом не теряются: `AutoGroupRule.type` хранит мастер-номер `"1"` (`GistAutoRuleProvider.kt:97`, `AutoGroupRule.kt:26`), маппинг происходит только при материализации профиля (`:158`) | Ничего; когда/если в clean-core появится политика Least Load — достаточно расширить `policyTypeFor` (`:63–67`), правила уже несут верный `type` |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest`** (наборы вне `com.v2ray.ang.smartpool.*`: `util.*`, `dto.*`,
   `core.*` и др.) — гонялся только фильтр по пакету, как и в отчётах 04/06; 35 наборов / 120 тестов —
   это ровно результат фильтра. Регресс вне `smartpool.*` (в т.ч. `SubscriptionItem` в `SubscriptionMimicryTest`
   внутри фильтра покрыт, а `core.*`/`util.*` — нет) закрывается полным прогоном в P10.
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** — не запускались (шаг P10 плана 01 §7).
   Подтверждены только компиляция Kotlin в составе тестовой задачи и unit-тесты; линт на новые файлы
   (KDoc, неиспользуемые импорты, `Serializable` без `serialVersionUID`) не смотрели.
3. **Живой Gist.** Все сетевые пути пройдены через стаб `fetch`; `fetchGistContent` (`GistSyncManager.fetchUrlContent`
   → `SmartSubFetcher.fetchRawContentWithCascade`) в тестах не исполнялся. Реальная совместимость с боевым
   Gist-файлом правил/блок-листа (формат, `?nocache=` на GitHub raw, редиректы, лимиты) не проверялась.
4. **Путь записи `ensureSmartPoolRulesFor`** (`encodeSubscription` → `SmartPoolManager.ensureSmartPoolGroup`
   → `encodeServerConfig`) на JVM не исполнялся: без инициализированного `MmkvManager` функция возвращает `0`
   (`GistAutoRuleProvider.kt:244`, это и проверяет тест 16). Связка «правила → реальные профили в MMKV»
   проверена чтением кода (`MmkvManager.kt:92–105`: пустой guid → `Utils.getUuid()`, профиль попадает в
   список группы по `subscriptionId`) и чистыми тестами `planPoolProfiles`.
5. **Обратная совместимость старых записей `SubscriptionItem`** в MMKV подтверждена рассуждением по коду
   (все 5 полей с дефолтами, все параметры конструктора с дефолтами → no-arg конструктор Kotlin, Gson
   оставляет значения, `fromJsonSafe` ловит исключения); Robolectric-теста или живого раундтрипа старой
   записи нет.
6. **Поведение на устройстве**: сквозной сценарий «подписка → Gist-правила → пул-профиль → балансировщик»
   не проигрывался; потребителей из P5/P9 (`QuickTileResolver`, Compose-редактор правил, кнопка
   «пересоздать пулы», чтение `lastBlocklistJson` при генерации конфигурации) ещё нет.
7. **Бенчмарк** `SmartPoolResourceBenchmarkTest` (`tests=2 failures=0 errors=0`) — не предмет P3,
   выводов из него не делаю (порог по времени, шумная метрика).

## 4. Рекомендация

**P3 можно считать закрытым.** Вердикт по чек-листу: **10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО /
0 НЕ ПРОВЕРЕНО**. Переделывать в коде нечего:

- файлы и объёмы правок совпадают с отчётом 06 (`SubscriptionItem.kt` +5/−0, три новых файла, 16 `@Test`);
- запреты заказчика соблюдены (0 совпадений по `POLICYGROUP|policyGroup|res/layout|BaseActivity|
  V2RayVpnService|V2rayConfigManager|Binding|DIAG`, 0 `android.*`-импортов, каталога `res/layout/` нет,
  `MmkvManager.kt` не тронут);
- перенос соответствует `master` по контрактам (`parseRulesFromJson` → `null`, `mapStrategyToType` — надмножество
  мастерского, `?nocache=`/`&nocache=`, `null to null` на сбое), дубля парсинга нет (`parsePoolJson`/
  `parseBlacklistJson` остались в `GistSyncManager`, `syncQuickTileGists` отложен в P5);
- маппинг правил в `EConfigType.SMART_POOL` повторяет `GistSyncManager.syncRulesToSmartPool` поле-в-поле,
  второго конкурирующего механизма (`POLICYGROUP`) в дереве нет;
- независимый форсированный прогон подтверждён: `exit 0`, `BUILD SUCCESSFUL in 44s`,
  `28 actionable tasks: 28 executed`; 35 наборов / `tests=120` / `failures=0` / `errors=0` / `skipped=1`;
  `GistAutoRuleProviderTest` 16/0/0/0 — числа до и после перепрогона совпали и совпали с заявленными.

«Не подключён к точке вызова» — **не дефект P3**: план 01 §6 P3 требовал только `ensureSmartPoolRulesFor(subId)`
и тесты, подключение отнесено к P9 (кнопка) и P5 (`syncQuickTileGists`). Держать это в хвостах, а не чинить
сейчас: дёргать сеть на каждое обновление подписки без потребителя кэша смысла нет.

Хвосты, не блокирующие P3:

- **R1 (средний, к заказчику, до P9)** — идентичность пула по `remarks`: решить между явным признаком
  происхождения и осознанным last-writer-wins; иначе ручные пулы и два источника правил (глобальный Gist и
  подписка) будут перетирать настройки друг друга.
- **R2** — дописать в отчёт 06/`HANDOFF.md` недокументированный `.trim()` для `remarks`/`regex` (или
  привести к мастер-паритету).
- **R3, R4, R5, R6** — редакционные/информационные: лишняя запись подписки из-за новых `id`, две схемы
  правил в одном пакете, мёртвый кэш блок-листа до P9, обоснованность маппинга `"1"` → `lowest_latency`.
- **К P10** — полный прогон тестов, `assembleFdroidDebug`, `lintFdroidDebug` и живая проверка на устройстве
  (сценарий «подписка → правила → пул → балансировщик») после подключения точек вызова в P5/P9.

Гигиена этапа: рабочий журнал `E:\v2rayNG\tmp-agents\worklog-07.md` и опустевшая папка `tmp-agents`
удалены после написания отчёта; диагностических меток `DIAG07-*` не создавалось; код в рамках приёмки не
правился (единственный записанный файл — этот отчёт).
