# 31. T3 — этап 2: паки роутинга из балансеров, выбор в настройках SmartPool-группы

Этап 2 конвейера по задаче **T3**. Реализованы `T3-1…T3-12` из §4 отчёта 30 с решениями
оркестратора В1–В7. Устройство (`ca8fcf7`) **не трогалось**, коммитов нет.
Ветка `clean-core`, вход HEAD `2feb4e31` (дерево чистое).

- **Тесты (из XML, полный прогон `--rerun-tasks --no-build-cache`):** наборов **75**, тестов **422**,
  failures **0**, errors **0**, skipped **1** (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`,
  сумма `tests/failures/errors`, число файлов = число наборов). База была 70/378/0/0/1.
- **Линт (`lintFdroidDebug`):** **0 errors / 296 warnings** (`lint-results-fdroidDebug.xml`:
  `total=296`, errors=0, warnings=296), новых issue на изменённых файлах нет (см. §5).
- **Сборка (`assembleFdroidDebug`):** `BUILD SUCCESSFUL` (см. §4).
- **Чистота clean-core:** греп изменённых файлов по
  `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
  → **0 совпадений** (грепнуты все 27 изменённых/новых `.kt`/`.xml` из `git status --short`).

---

## 1. Что изменено (файлы, функции, сигнатуры)

### 1.1. Новые файлы (`smartpool/`)

| Файл | Что содержит |
|---|---|
| `smartpool/BalancerRoutingPack.kt` | `data class BalancerRoutingPack(id, label, sourceSubId, sourceRemarks, rules: List<Map<String, Any?>>, capturedAt)` (`:21`), `ruleCount()` (`:30`), `KEY_TARGET_PROTOCOL = "_targetProtocol"` (`:34`), лимиты `MAX_PACKS_PER_SUBSCRIPTION = 32` (`:36`), `MAX_RULES_PER_PACK = 500` (`:37`). `Serializable`. |
| `smartpool/BalancerRoutingExtractor.kt` | `extractFromPayload(payload, sourceSubId, sourceRemarks)` (`:38`: один объект, массив объектов, URI/пустое → `[]`), `extractRoutingPacks(root, …)` (`:64`), `extractInternal` (`:70`), `normalizeRule` (`:159`), `packId(label, rules)` (`:195`). Чистый Kotlin+Gson, без Android/MMKV. |
| `smartpool/BalancerRoutingMapper.kt` | `OutboundKind { PROXY, DIRECT, BLOCK, DNS, NODE }`, `kindOf(protocol, tag)` (`:65`), `MappedRouting(rules, added, dropped, capped)` (`:43`), `map(packs, maxRules = 200)` (`:87`), `mapRule` (`:132`), `cleanDomains` (`:187`). Никогда не бросает. |
| `smartpool/BalancerRoutingPackStore.kt` | `PREF = "smartpool_balancer_routing_pack_v1"` (`:21`), `list()` (`:28`), `parse` (`:33`), `mergeForSubscription` (`:48`), `selectFrom` (`:65`), `trimToSize` (`:75`), `saveForSubscription` (`:97`), `find` (`:119`), `clear`. Лимит значения `MAX_VALUE_BYTES = 256 КБ`, всего паков `MAX_TOTAL_PACKS = 128`. |
| `smartpool/SmartPoolRoutingPlan.kt` | `PackOption(id, label, sourceRemarks, ruleCount)`, `parseIds(csv)` (`:23`), `options(packs)`, `packOptions()` (`:30`), `applySelection(packIdsCsv, reader)` (`:38`), `rulesFor(csv)` (`:63`), `statusSummary(csv)` (`:69`). Здесь же единственная INFO-строка про применённые паки. |

### 1.2. Изменённые файлы

| Файл:строка | Что сделано |
|---|---|
| `smartpool/SmartPoolConfigBuilder.kt:44-49` | `buildMultiInboundConfig(context, rawNodes, maxPorts = …, routingPacks: List<RulesBean> = emptyList())` — новый **последний параметр со значением по умолчанию**; все 3 вызова и тесты компилируются без правок. |
| `smartpool/SmartPoolConfigBuilder.kt:146-152` | Паки вставляются после последнего правила с непустым `inboundTag` и до `PRIVATE_IP_LIST → direct`. Если `inboundTag`-правил нет — в конец текущего списка (после blacklist). `domainStrategy` пула не тронут (`"IPIfNonMatch"`), `CoreDirectSocks.prependRule` по-прежнему ставит 10807 на позицию 0. |
| `core/CoreConfigCustomBuilder.kt:22-23` | Ветка `EConfigType.SMART_POOL`: `SmartPoolRoutingPlan.rulesFor(config.smartPoolRoutingPackIds)` → 4-й аргумент билдера. |
| `smartpool/SmartPoolManager.kt:167` | `generateMultiInboundJson` передаёт правила выбора `activeProfile?.smartPoolRoutingPackIds`. |
| `smartpool/SmartPoolManager.kt:253` | `startSession`: `sServer.routingSummary = SmartPoolRoutingPlan.statusSummary(profile.smartPoolRoutingPackIds)`. |
| `smartpool/SmartPoolStatusServer.kt:25,158` | `@Volatile var routingSummary: Map<String, Any?>?`; в `/status` добавляется `"routing": {"packs": N, "rules": M}` **только если** выбор не пуст (формат остальных полей не изменён). |
| `dto/entities/ProfileItem.kt:81` | `var smartPoolRoutingPackIds: String? = null` (CSV id, как `smartPoolInterval`); `duplicateIdentity()` не тронут. |
| `dto/entities/AutoGroupRule.kt:18` | `var routingPackIds: String? = null`. |
| `dto/gist/GistRuleItem.kt:15` | `var routingPacks: List<String>? = null`. |
| `smartpool/gist/GistAutoRuleProvider.kt:43,117,187` | `GistRuleDto.routingPacks`; `parseRulesFromJson` → `routingPackIds` (CSV, пустое → `null`); `buildPoolProfile`: `rule.routingPackIds?.trim()?.takeIf{…}?.let { profile.smartPoolRoutingPackIds = it }` — правило без выбора **не затирает** выбор профиля. |
| `smartpool/gist/GistSyncManager.kt:96-102` | `syncRulesToSmartPool`: `rule.routingPacks` → `profile.smartPoolRoutingPackIds` (пустое — не трогает поле). |
| `handler/AngSubscriptionUpdater.kt:70,106-124` | `captureRoutingPacks(configText, subId, subRemarks)` сразу после `parseConfigViaSub`: `BalancerRoutingExtractor.extractFromPayload` → `BalancerRoutingPackStore.saveForSubscription`, лог `📦 [RoutingPack] Подписка '…': паков N (правил M)`. Всё в `runCatching`, URI-подписка → 0 паков и **ни одной записи в MMKV**. |
| `service/QuickTileResolver.kt:139,151` | `samePoolSettings`/`applyPoolSettings` переносят `smartPoolRoutingPackIds` (Quick Tile-пул не теряет выбор). |
| `ui/server/SmartPoolUiState.kt:37,40,62,81,96-100,107` | `routingPackIds: Set<String>`, `routingPackOptions: List<SmartPoolRoutingPackOption>`; `toProfileItem` → CSV или `null`; `fromProfileItem(profile, fallbackSubId, routingPackOptions)` → пересечение с известными id (если список опций не задан — сохранённый выбор не теряется). `data class SmartPoolRoutingPackOption(id, label, sourceRemarks, ruleCount)`. |
| `ui/server/ServerSmartPoolActivity.kt:46-60,107-118` | `remember { SmartPoolRoutingPlan.packOptions() }` (чтение стора — в Activity, не в composable), строки строк `MultiSelectOption`, поле `FormMultiSelectField` **сразу после** `tolerance`; пустой список → `enabled = false` + подсказка `…_empty_hint`. |
| `ui/compose/MultiSelectField.kt` (новый) | `MultiSelectOption(id, text)` (`:38`), `FormMultiSelectField(label, value, selectedIds, options, onSelectionChange, …)` (`:54`): readOnly `OutlinedTextField` + `AlertDialog` с `LazyColumn` (`key = { it.id }`), строки — `toggleable(role = Role.Checkbox)` + `Checkbox(onCheckedChange = null)` (один фокусный узел на строку), кнопки `action_ok`/`action_cancel`. Compose/Material 3, без xml/BaseActivity/RecyclerView. |
| `res/values/strings.xml:427-432`, `res/values-ru/strings.xml:447-452` | `smartpool_routing_packs`, `…_none`, `…_summary` (`Selected: %1$d/%2$d` / `Выбрано: %1$d/%2$d`), `…_empty_hint`, `…_dialog_title`, `…_option` (`%1$s — %2$s, rules: %3$d`). Обе локали заполнены. |

### 1.3. Что из `routing` переносится (и что нет) — по В2/В3

- `balancerTag` / группа-селектор (`selector|urltest|loadbalance|fallback`, в т.ч. `routing.balancers[].tag`)
  / реальная нода → правило **отбрасывается** (`dropped:proxy`): в пуле это дефолтный маршрут (лидер).
- `freedom`/`direct*` → `outboundTag = "direct"`; `blackhole`/`block*` → `outboundTag = "block"`.
- `dns` → drop (`dropped:dns`); правило с `inboundTag` → drop (`dropped:inbound`).
- Поля `source/sourcePort/user/attrs` — отбрасываются; правило без матчеров → `dropped:empty`.
- `domain`: только `domain:`, `full:`, `regexp:`, `keyword:`, `substr:`, `dotless:` и «голые» домены;
  `geosite:`/`ext:` и незнакомый `foo:`-префикс выкидываются; `regexp:` проверяется `Regex(...)` — битый
  шаблон отбрасывает **весь пак** (`dropped:invalid++`, WARN в лог), пул строится без него.
- `domainStrategy` пака игнорируется (В3), в пуле остаётся жёсткий `IPIfNonMatch`.
- Дедупликация по `domain|ip|port|network|protocol|outboundTag`; кап **200** добавленных правил на
  конфиг (`capped`), ≤ 500 правил в паке, ≤ 32 пака на подписку (В5/В1).

### 1.4. Хранилище и живучесть выбора (В1)

- Один ключ настроек MMKV `smartpool_balancer_routing_pack_v1` (JSON-массив паков).
- Успешный разбор подписки: паки **этой** подписки заменяются целиком, паки других подписок не
  трогаются; лишняя запись не делается, если у подписки паков не было и нет.
- `id = "rp_" + sha1(label + "\n" + канонический JSON правил)[:16]` — не зависит от порядка
  `outbounds`, поэтому выбор переживает обновление подписки (`BalancerRoutingExtractorTest.packIdIsStableWhenOutboundsAreReordered`).

---

## 2. Наблюдаемость (для этапа 3)

- При применении выбора при сборке конфига пула (тег `SmartPool`):
  `SmartPool: routing packs applied: packs=N, selected=id1,id2, added=A, dropped=D (inbound=…, proxy=…, dns=…, empty=…, invalid=…), capped=C` — `SmartPoolRoutingPlan.applySelection`.
- При разборе JSON-подписки: `📦 [RoutingPack] Подписка '<remarks>': паков N (правил M)`.
- Устаревший выбор (пак исчез): `SmartPool: routing packs not found (stale selection ignored): …` (WARN).
- Битый пак: `SmartPool: routing pack '<label>' skipped: invalid regexp: …` (WARN) или
  `📦 [RoutingPack] Не удалось разобрать routing …` (WARN) — пул при этом строится как обычно.
- `/status` (29998): `"routing": {"packs": N, "rules": M}` (В6).
- Сборка пула: прежняя строка `built multi-inbound config: nodes=…, inbounds=…, outbounds=…, rules=…`.

---

## 3. Тесты

Новые наборы (JUnit 5, JVM, `isVpnMode() == true`, MMKV не инициализирована):

| Набор | Тестов | Что проверяет |
|---|---|---|
| `smartpool/BalancerRoutingExtractorTest` | 10 | 2 балансера + общий пак (3 пака с именами `Happ Big: auto-bal`, `Manual Balancer`, `Happ Big: общий`), провенанс, стабильность `id` при перестановке `outbounds`, `_targetProtocol` (freedom/vless/selector), URI-подпись → 0 паков, битый/пустой `routing` → 0, имя `auto-bal (без имени)`/`happ_node: routing`, массив конфигов → 5 паков, 33 пака → 32, 600 правил → 500. |
| `smartpool/BalancerRoutingMapperTest` | 16 | drop по `balancerTag`/селектору/ноде/`inboundTag`/`dns`; `freedom → direct`, `blackhole → block`; белый список полей (`source/sourcePort/user/attrs` = null); `geosite:`/`ext:` выкинуты; битый `regexp:` отбрасывает пак целиком (`invalid=1`, `added=0`); правило без матчеров → `empty`; дедупликация двух паков; кап 200 (`capped=50` из 250); порядок «пак за паком»; `kindOf` по имени тега; пустой выбор. |
| `smartpool/SmartPoolConfigBuilderRoutingPackTest` | 6 | пустой список паков → **тот же JSON** и те же правила, что и без параметра (`rules=4` на 2 нодах); паки на позициях 3..4 (после последнего `in-3000X` = индекс 2) и до `PRIVATE_IP` (индекс 5); 10807 на позиции 0 при паках; `domainStrategy == "IPIfNonMatch"`; паки не меняют `inbounds/outbounds`; 150 нод + 200 правил собираются **< 2000 мс** (`rules=352`). |
| `smartpool/BalancerRoutingPackStoreTest` | 5 | merge заменяет только свою подписку и сохраняет чужую; дубликат id → одна запись, свежий провенанс; `selectFrom` соблюдает порядок id и игнорирует неизвестные; `trimToSize` режет старые паки, а пак больше бюджета → `null`; без MMKV `saveForSubscription → 0`, `list()/find() → []`. |
| `smartpool/SmartPoolRoutingPlanTest` | 5 | `parseIds` (trim/пустые/дубли), `options` (имя, подписка, число правил), `applySelection` маппит только выбранный пак и игнорирует неизвестный id, пустой выбор не читает стор, `statusSummary` = 0/0. |
| `smartpool/SmartPoolUiStateTest` (+2) | 6 | `fromProfileItem` оставляет только существующие id паков; `toProfileItem` → CSV `rp_a,rp_b` и `null` при пустом выборе (не `""`). |

Существующие инварианты зелёные: `SmartPoolSecurityAuthTest` (inbounds 2, 10807, `UseIPv4`),
`SmartPoolResourceBenchmarkTest` (пул без паков → inbounds 1/outbounds 3), `DirectSocksInboundTest`,
`GistAutoRuleProviderTest`, `GistAutoRulePoolProvenanceTest`, `GistRuleParserTest`,
`AutoGroupMatcherTest`, `SmartPoolDeduplicationTest`, `SmartPoolBalancerTest`, `QuickTileResolverTest` —
и весь остальной прогон (75 наборов / 422 теста / 0 падений / 0 ошибок / 1 пропуск).

---

## 4. Сборка и линт

```
> Task :app:assembleFdroidDebug
BUILD SUCCESSFUL in 34s
41 actionable tasks: 5 executed, 36 up-to-date
```
(`.\\gradlew.bat :app:assembleFdroidDebug --console=plain`, `ANDROID_HOME=E:\\Android\\Sdk`)

Линт: `total=296, errors=0, warnings=296` (база — 296 warnings / 0 errors; новых issue нет).

---

## 5. Отклонения от плана и почему

1. **`SmartPoolRoutingPlan.kt` (пятый новый файл, не в списке §4 отчёта 30).** Нужен, чтобы чтение
   выбранных паков и INFO-строка жили в одном месте, а UI и тесты могли работать без MMKV
   (`options(packs)`, `parseIds`, `applySelection(…, reader)` инъектируемы). В плане он был
   «опционально» (`SmartPoolRoutingPlan.packOptions()` в §3.5).
2. **Имя пака для группы без `remarks`.** Реализовано `tagNames[owner] ?: "<root.remarks>: <tag>" ?:
   "<tag> (без имени)"` (и `"<root.remarks>: общий"` / `"happ_node: routing"` для общего пака) — это
   совпадает с «из какого балансера + из какой подписки» в UI и с примерами §3.1. Чисто «тег без
   префикса подписки» не используется: на UI строка и так выглядит как `<label> — <подписка>, правил: N`.
3. **`SmartPoolStatusServer`** получил поле `routing` только когда выбор не пуст (не ломает прежний
   JSON и его потребителей; В6 «не ломать формат существующих полей»).
4. **`SmartPoolManager.generateMultiInboundJson`** тоже передаёт правила выбора — в плане был только
   `CoreConfigCustomBuilder`, но иначе путь `generateMultiInboundJson` разошёлся бы с путём запуска.
5. **Строка `smartpool_routing_packs_summary`** изначально была `%1$d of %2$d selected`, линт дал
   новый `PluralsCandidate` (297 warnings вместо 296) — переформулировано в `Selected: %1$d/%2$d`
   (`Выбрано: %1$d/%2$d`), вернулось к 296.
6. **`FormMultiSelectField`** вынесен в отдельный `ui/compose/MultiSelectField.kt` (вариант «или новый
   файл» из T3-9), чтобы не раздувать `FormFields.kt`. Внутри — `OutlinedTextField(enabled = false)` в
   `Box.clickable` (readOnly-поле иначе перехватывает клик), поэтому цвета disabled-состояния
   переопределены для темы/динамического цвета.

---

## 6. Что не проверено (НЕ ПРОВЕРЕНО) и риски

- **Устройство не трогалось** (запрет этапа 2): на телефоне не проверены старт пула с паками, UI-поле и
  чекбоксы, `/status.routing`, реальные `block`/`direct`-эффекты, порты/FD — всё это чек-лист этапа 3 (§8
  отчёта 30).
- **Тема/динамический цвет/ TalkBack** для `FormMultiSelectField` — не проверялись (нет устройства/эмулятора
  в этом этапе; `ui/AGENTS.md` требует такой проверки перед принятием UI-изменения).
- **Реальный JSON-балансер с устройства не прогонялся**: фикстура в тестах синтетическая (2 балансера,
  selector/urltest, freedom/blackhole/dns). Что реальный формат `routing` владельца укладывается в
  эту схему (массив `rules` + `balancers[]`/`outbounds[]` с `tag`) — проверяется этапом 3.
- **Риск R1** (чужой валидный «на вид» `regexp:` ломает старт ядра) закрыт консервативной валидацией и
  отбрасыванием всего пака, но на живом ядре не проверен.
- **Риск R4** (правило `direct` из пака уводит домен мимо пула) — по замыслу; в UI подсказки об этом нет
  (только перечисление наборов).
- **Риск R8-UI:** экран SmartPool-группы пишет выбор в профиль при сохранении (`saveSmartPool`), как и
  остальные поля; перезапуск пула после смены выбора — этап 3.
- Пакеты **DEX-сборки не менялись** (`AndroidLibXrayLite`/`hev-socks5-tunnel` не трогались), `make deploy`
  не нужен — `assembleFdroidDebug` собран на текущих `app/libs`.
- Полный прогон тестов после последней правки строк (`Selected: %1$d/%2$d`) — выполнялся ещё раз
  последним; числа в шапке отчёта взяты из XML именно после него (см. §4 и шапку).

---

## 7. Состояние для следующего агента (этап 3)

**Готово (этап 2):**
- Код и тесты в ветке `clean-core`, рабочее дерево — только мои файлы (см. §1), коммита нет.
- Сборка `assembleFdroidDebug` зелёная, `lintFdroidDebug` — 0 errors / 296 warnings, тесты
  75/422/0/0/1 (XML).

**Что проверить на устройстве `ca8fcf7` (приложение `com.v2ray.ang.fdroid`, `adb install -r` APK
этого этапа; подписка `import sub`):**
1. Базовая линия без паков: `nodes=150, inbounds=151, outbounds=153, rules=153`, `dispatcher 10808`,
   `status 29998`, `direct socks 10807`; `/status` без поля `routing` (выбор пуст).
2. Синтетическая JSON-подписка `import sub` с 2–3 балансерами и `routing` (локальный
   `python -m http.server 8099` + `adb reverse tcp:8099 tcp:8099`): в логе
   `📋 [Подписка] Распарсено N узлов…` и `📦 [RoutingPack] Подписка '…': паков 2 (правил M)`.
3. Редактор пула: поле `Наборы роутинга из балансеров` рядом с `tolerance`, внутри — чекбоксы с
   подписью `<балансер> — <подписка>, правил: N`; выбрать один/два, сохранить, перезапустить пул.
   Ожидание в логе: `SmartPool: routing packs applied: packs=1, selected=rp_…, added=A, dropped=D (inbound=…, proxy=…, dns=…, empty=…, invalid=…), capped=C`,
   затем `rules=153+A`, ядро стартует, `EMPTY pool` — 0.
4. `/status` (29998): появилось `"routing": {"packs": 1, "rules": A}`; при пустом выборе поля нет.
5. Порядок/выживаемость: трафик через 10808 идёт через лидера (правила `in-3000X` не перехвачены);
   `block`-домен из пака реально блокируется, контрольный `generate_204` → 204; `10807` отвечает 204.
6. Битый пак в фикстуре (`regexp: "["`, правило с `inboundTag`): пул стартует, в логе
   `routing pack '…' skipped: invalid regexp…` и `dropped … invalid=1`, `EMPTY pool` — 0.
7. Персистентность: перезапуск приложения — выбор в редакторе на месте; обновление подписки с тем же
   балансером сохраняет выбор (`id` — хэш содержимого пака).
8. Свой роутинг на группу: два SmartPool-профиля с разными паками → разные `rules`/`added` в логе.

**Команды:** тесты/линт/сборка — как в §4; логи — `make log` (тег `SmartPool` виден всегда, INFO+);
`adb forward tcp:29998 tcp:29998`, `curl http://127.0.0.1:29998/status`.

**Ожидания в логах в одну строку:** `SmartPool: routing packs applied: packs=…, selected=…, added=…,
dropped=… (inbound=…, proxy=…, dns=…, empty=…, invalid=…), capped=…` (только при непустом выборе) и
`📦 [RoutingPack] Подписка '<имя>': паков N (правил M)` при обновлении JSON-подписки.

**Что осталось решить оркестратору:** ничего блокирующего; если этап 3 захочет другой текст подсказки
или показ выбранных паков в списке профилей — это правки только `strings.xml`/`ServerSmartPoolActivity`.
