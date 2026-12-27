# 30. T3 — разведка и план: не выбрасывать `routing` из групп-балансеров (агрегирующих групп) и применять его в SmartPool-группах

Этап 1 конвейера по задаче **T3**. Код **не правился**, сборка/тесты/линт **не запускались**, телефон
не трогался. Отчёт на русском; секреты (URL подписки, токены, адреса и UUID нод) не печатались;
`docs/sub-nodes.b64` не открывался.

- Репозиторий: `E:\v2rayNG`, ветка `clean-core`, HEAD `a3d26c1f` (дерево на входе: чистое; на выходе
  добавлены только `docs/state/t3.md` и этот отчёт; `tmp-agents/` в `.gitignore`).
- Проверенные числа проекта: **70 наборов / 378 тестов / 0 падений / 0 ошибок / 1 пропущен**
  (пересчитано из `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`), линт
  **0 errors / 296 warnings**.
- Артефакты этапа: `tmp-agents/trace-30.md` (оставлен), `docs/state/t3.md` (создан),
  `tmp-agents/worklog-30.md` (удалён в конце).

---

## 1. Задача и требования владельца

Дословно (из `docs/state/backlog.md`, секция T3):

1. «…чтобы он если есть возможность из агрегирующих групп роутинг добавлял … там есть некоторые
   группы балансеры. так вот, чтобы из них роутинг (групп может быть несколько) уникальный роутинг
   чтобы был … в плане нам добавить роутинг такой хз как в смартпуле.»
2. «не, ты не так понял. там есть балансеры. В балансерах, огромный конфиг содержащий кучу нод. мы их
   парсим, но типа какой момент, роутинг сейчас мы выкидываем просто, а я бы хотел его не выкидывать.»
3. «…чтобы роутинг от групп балансиров был как бы в отдельную пачку дропался и в настройках smart pool
   групп можно было его выбрать как tolerance и т.д. там был бы как бы выпадающий список и там откуда
   из какого балансера (они зачастую подписаны) и просто чтобы можно было выбранный набор роутинг
   правил применялся. один или несколько сразу, как список с селекторами … Как это будет реализовано
   не знаю.»

**Обязательные пункты «как владелец видит результат»:**

| № | Требование |
|---|---|
| О1 | `routing` из групп-балансеров **собирать в отдельную «пачку»** (набор наборов правил), а не выбрасывать |
| О2 | В **настройках SmartPool-групп** (там, где `tolerance`) — **выпадающий список с мультивыбором**: видно, **из какого балансера** набор (балансеры зачастую подписаны), можно выбрать **один или несколько сразу**; выбранные наборы применяются |
| О3 | Реализация (хранение «пачки», применение) — на усмотрение этапов 1/2 |
| О4 | **Свой уникальный роутинг на каждую группу** (их может быть несколько), по аналогии с тем, как SmartPool строит роутинг |

---

## 2. Что реально есть в коде и в данных (перепроверено)

### 2.1. Откуда в систему попадает JSON с балансерами

Реальные пути (все проверены чтением):

1. **Обновление подписки.** `handler/AngSubscriptionUpdater.kt:45-68` качает контент через
   `SmartSubFetcher.fetchRawContentWithCascade` (прямой запрос с mimicry-заголовками → через активное
   ядро → эфемерный пул) и вызывает `parseConfigViaSub(configText, subId, false)` (`:99-120`):
   - сначала построчный разбор URI (`AngConfigBatchImporter.parseBatchConfig`, `:36-56`) — для
     vless/vmess/trojan/ss/hysteria2/wireguard/socks и `v2rayN`-формата;
   - если 0 — `SmartSubFetcher.parseNodesFromPayload(server)` (`:103`) — **это и есть путь JSON**:
     `parseNodesFromText` видит `{`/`[` и уходит в `parseJsonOutbounds` → `extractOutboundsFromJson`;
   - если всё ещё 0 — `AngConfigBatchImporter.parseCustomConfigServer` (`:65-105`): если в тексте есть
     `inbounds`+`outbounds`+`routing`, весь JSON становится **одним** профилем `CUSTOM` (`CustomFmt`) с
     сохранением `raw`. То есть *целый конфиг* не теряет `routing` только в том случае, когда ноды из
     него **не** вытащились; как только `SmartSubFetcher` разобрал `outbounds` в ноды, ветка `CUSTOM`
     уже не выполняется и `routing` пропадает.
2. **Ручной импорт** (`AngConfigBatchImporter.parseCustomConfigServer`, `:67`) — тот же
   `SmartSubFetcher.parseNodesFromPayload`.
3. **Gist-контент** (`smartpool/gist/GistSyncManager.kt:21`, `GistSyncMatrixFetcher.kt:42,95`) — качается
   тем же `fetchRawContentWithCascade`, но парсится как правила/пулы/блэклист, не как ноды.
4. **Кэш подписок** `subs/`/MMKV: ноды хранятся уже как `ProfileItem` (JSON-конфиг подписки целиком
   нигде не складывается — значит пачку надо сохранять явно, «в свой файл/ключ»; см. §3.3).

**Вывод:** единственная точка, где JSON-конфиг балансера превращается в ноды, — `SmartSubFetcher`.
`routing` теряется **именно там**; восстанавливать его надо на этом же шаге, потому что оригинальный
текст конфига после разбора нигде не сохраняется.

Формат, который разбирает `SmartSubFetcher` (`extractOutboundsFromJson`), — это «Happ/sing-box/Xray
подобный» JSON: массив конфигов или один объект; `outbounds[]` с `protocol`/`type`
(`vless|vmess|trojan|shadowsocks|hysteria2|wireguard|socks` — реальные ноды), группы
`selector|urltest|loadbalance|fallback` (их `outbounds[]` — теги-таргеты), а также служебные
`freedom|blackhole|direct|block|dns`. Владелец описывает ровно такой конфиг: «огромный конфиг
содержащий кучу нод» + группы-балансеры + свой `routing`.

### 2.2. Где именно теряется `routing` (файл:строка)

| Файл | Строки | Что делает | Что теряется |
|---|---|---|---|
| `smartpool/SmartSubFetcher.kt` | `parseNodesFromText` (ветка JSON), `parseJsonOutbounds:97-113`, `isGenericTag`, `extractOutboundsFromJson:124-176` | читает только `root["outbounds"]`, для групп — их `outbounds[]` (таргеты), строит `ProfileItem` | **`root["routing"]` не читается вообще** (`rules`, `balancers`, `domainStrategy`, `observatory`, что угодно) |
| `handler/AngSubscriptionUpdater.kt` | `:45-68` | после `parseConfigViaSub` пишет хэш нод, обновляет `lastUpdated`, запускает gist-синк | сюда `routing` даже не доходит |
| `handler/AngConfigBatchImporter.kt` | `:65-105` (`:85` — условие «inbounds+outbounds+routing») | запасная ветка «весь конфиг = один CUSTOM» — срабатывает **только если** ноды не разобрались | — |
| `dto/V2rayConfig.kt:140-163`, `dto/V2rayRoutingConfig.kt:3-24` | `RoutingBean(domainStrategy, rules)`; `RulesBean` уже имеет `domain, ip, port, sourcePort, network, source, user, inboundTag, protocol, attrs, outboundTag, balancerTag` | DTO **не содержит** `balancers` (нет `BalancingRule`), нет `observatory`/`routing.balancers[].selector` | структура `routing.balancers` в DTO не описать, только сырым JSON |

### 2.3. Как SmartPool сейчас строит роутинг (образец «уникального роутинга на группу»)

`smartpool/SmartPoolConfigBuilder.kt` (`buildMultiInboundConfig`, `:56-155`):

- берёт шаблон `v2ray_config.json` (или `DEFAULT_TEMPLATE`, `:30-39`) — там `inbounds[0]` с `tag:
  in-template`, `port: 10808`, `socks`, `noauth`, `sniffing`;
- `inbounds.clear()/outbounds.clear()/routing.rules.clear()`, `routing.domainStrategy = "IPIfNonMatch"`
  (`:73-74`);
- **blacklist** из `GistSyncManager.getSavedBlacklistPatterns()` (`:76-93`) → одно правило
  `outboundTag: "block"` (`domain`/`ip`) — **первое** в списке;
- на каждую ноду: inbound `in-3000X` (socks, `auth=password`, `accounts=[ang_internal_pool, uuid]`,
  `sniffing` on), outbound `out-3000X` (`CoreOutboundBuilder.convert`), правило
  `inboundTag=[in-3000X] → outboundTag=out-3000X` (`:95-142`);
- добавляет `direct` (freedom) и `block` (blackhole) (`:144-145`);
- `PRIVATE_IP_LIST → direct` (`:146`);
- `addDirectSocksExit` (`:147-171`) → `CoreDirectSocks.addInboundAndOutbound` + `prependRule` (правило
  10807 встаёт на **позицию 0**).

Итого на 150 нодах: `inbounds=151` (150 + `socks-10807`), `outbounds=153` (150 + `direct` + `block` +
`direct-original`), `rules=153` (1 blacklist + 150 inboundTag + 1 private + 1 за 10807) — совпадает с
логом приёмки (отчёт 29 §3.1).

### 2.4. Где живут настройки SmartPool-группы и где `tolerance`

- `dto/entities/ProfileItem.kt:71-79`: `smartPoolFilterRegex`, `smartPoolInterval`,
  `smartPoolTolerance`, `smartPoolPolicyType`, `smartPoolValidationMethod`,
  `smartPoolSubUpdateInterval`, `smartPoolPortLimit`, `smartPoolTargetSubId`, `smartPoolRuleId`.
  `duplicateIdentity()` (`:103-118`) исключает `smartPoolRuleId`, остальные поля — часть идентичности.
- `dto/entities/AutoGroupRule.kt:10-35`: `id, remarks, regex, type, tolerance (DEFAULT_TOLERANCE=50.0),
  interval, isFromGist`.
- `dto/gist/GistRuleItem.kt:3-13`: `remarks, regex, strategy, interval, tolerance=30.0,
  validationMethod, portLimit, subUpdateInterval, sourceGroup`.
- `smartpool/gist/GistAutoRuleProvider.kt`: `GistRuleDto` (`:40-47`), `parseRulesFromJson` (`:88-113`),
  `buildPoolProfile` (`:155-168`) — переносит `tolerance` и др. в `ProfileItem`;
  `planPoolProfiles` (`:180-215`) — провенанс по `smartPoolRuleId`; `ensureSmartPoolRulesFor`
  (`:250-300`) — материализация правил подписки в SMART_POOL-профили.
- `smartpool/gist/GistSyncManager.kt:63-100` `syncRulesToSmartPool` — глобальные Gist-правила; тоже
  пишет `smartPoolTolerance`.
- Использование `tolerance`: `SmartPoolManager.kt:237-244` (`profile.smartPoolTolerance ?: 30.0` →
  `SmartPoolProber`, `SmartPoolRecruiter`), `SmartPoolBalancer.kt:169,182,194-195,309,350,370`,
  `SmartPoolProber.kt:95,180,217`, `SmartPoolRecruiter.kt:85,93,128`,
  `service/QuickTileResolver.kt:131-148` (переносит `smartPoolTolerance` между профилями),
  `service/QSTileService.kt:116-120`.
- UI: `ui/server/ServerSmartPoolActivity.kt` (118 строк, Compose, `BaseComponentActivity`) — поля
  `FormTextField`/`FormDropdownField` для remarks/policy/группы/regex/portLimit/interval/**tolerance**/
  validation/updateInterval; состояние — `ui/server/SmartPoolUiState.kt:13-66`
  (`fromProfileItem`, `toProfileItem`). Компоненты: `ui/compose/FormFields.kt:76` `FormDropdownField`
  (**один выбор**), `ui/compose/Dialog.kt:207` `SelectListDialog` (**один выбор**, `RadioButton`).
  Мультивыбора в проекте нет — его надо добавить (Compose, без xml).
- Строки: `res/values/strings.xml:413-426` (`smartpool_*`), есть `values-ru` (и ещё ~10 локалей).
  `lint` отключает `ExtraTranslation`/`MissingTranslation`, так что новые ключи можно добавить только в
  `values/strings.xml` (и по желанию в `values-ru`).

### 2.5. Как настройки пула доезжают до конфига ядра

`core/CoreConfigCustomBuilder.kt:16-25` (ветка `EConfigType.SMART_POOL`): читает `ProfileItem` из MMKV,
берёт `smartPoolTargetSubId`/`smartPoolFilterRegex`/`smartPoolPortLimit`,
`SmartPoolManager.getValidPoolCandidates(...)` → `SmartPoolConfigBuilder.buildMultiInboundConfig(...)`
→ `ConfigResult(content = json)`. Плюс `SmartPoolManager.startSession(profile)` (`:200-250`) —
балансер/проба/рекрутер по тому же `ProfileItem`. Значит **новое поле профиля** (`smartPoolRoutingPack…`)
само доедет до сборки конфига через ветку `SMART_POOL`, если передать его в builder.

Другие вызовы `buildMultiInboundConfig` (нужно сохранить их компиляцию и поведение):
`SmartEphemeralPoolRunner.kt:53`, `SmartPoolDryRunValidator.kt:34,66` — там профиля нет, значит
параметр должен быть **со значением по умолчанию** (пустой список).

### 2.6. Данные и хранилище

- MMKV: профили — `MmkvManager.encodeServerConfig(guid, ProfileItem)` (JSON Gson, новые поля
  бэкенд-совместимы); настройки — `encodeSettings(key, jsonString)` / `decodeSettingsString(key)`
  (так хранятся `PREF_GIST_BLACKLIST`, `PREF_GIST_RULES_CACHE`, `sub_nodes_hash_<guid>`).
- `SubscriptionItem` (`dto/entities/SubscriptionItem.kt`): 25 полей, из них JSON-кэши —
  `autoGroupRules`, `autoGroupGistUrl`, `lastGistRulesJson`, `blocklistGistUrl`, `lastBlocklistJson`.
  Подходящее место для «пачки» **по подписке**, но список паков нужен и в UI пула, у которого
  `smartPoolTargetSubId` может быть пустым («Все группы»), поэтому один общий ключ настроек проще
  (см. §3.3).
- `subs/` — кэш подписок, оригинальный JSON конфига не хранится.

### 2.7. Инварианты прошлых задач, которые нельзя сломать

Из `docs/reports/26-t1-port-10807-recon.md` §9 (прочитано целиком) и `docs/reports/29-…` §2:

- 10808 (тег `socks`, auth/udp/sniffing/routeOnly/listen), 29998, 29999, 30001+1024 — байт-в-байт;
- **порядок и состав существующих routing-правил** (blacklist→block, PRIVATE_IP→direct,
  domestic-dns→direct, dns-module→proxy, port 53 → dns-out) — в обычном пути; в пути SmartPool —
  blacklist, затем 150 inboundTag, затем PRIVATE_IP→direct, а правило 10807 **на позицию 0**;
- default-маршрут: `proxy` в пути A, `out-30001`… в пути B;
- `SmartPoolDispatcher`, `SmartPoolBalancer`, `SmartPoolProber`, `SmartPoolRecruiter`,
  `SmartPoolStatusServer` — правок не требуют;
- SP-1/F4: `scope/regex/raw=468/cand=150`, RU-нод 0, `EMPTY pool`/`invalid filter regex` — 0;
- авто-группы и провенанс (`smartPoolRuleId`), gist-синк (`syncRulesToSmartPool`,
  `ensureSmartPoolRulesFor`), Quick Tile (`QuickTileResolver`);
- запрет clean-core: **никаких** `res/layout/*.xml`, `*Binding`, `BaseActivity`,
  RecyclerView-адаптеров, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
  `POLICYGROUP`/`policyGroup` рядом с `SmartPool`, `DIAG`, `VpnService.protect()`. Приёмка грепает
  изменённые файлы → должно быть **0**.

---

## 3. Ответы на вопросы разведки (проектные решения)

### 3.1. Что из `routing` имеет смысл переносить в конфиг пула

Правило `routing.rules[]` в чужом конфиге — это `{domain|ip|port|network|protocol|inboundTag|…} →
outboundTag|<balancerTag>`. В конфиге пула существуют только теги `out-3000X`, `direct`, `block`,
`direct-original`, `socks-10807`. Отсюда отображение цели правила:

| Цель в чужом конфиге | Как распознать | В пуле | Почему |
|---|---|---|---|
| `balancerTag` (тег из `routing.balancers[]`) или тег группы-селектора/urltest | тег ∈ группы/балансеры | **правило отбрасывается** | «через балансер» в пуле = «через текущего лидера», т.е. дефолтный маршрут; правило дублирует дефолт и только раздувает список |
| тег реальной ноды/`proxy`/`proxy-N` | тег ∈ outbounds-ноды | **отбрасывается** | в пуле нельзя прибить домен к конкретной ноде: её порт и лидер выбираются динамически |
| `freedom`/`direct`/`direct-*` | `protocol == freedom`, тег похож на direct | `outboundTag = "direct"` | прямой выход в пуле есть (`direct`) |
| `blackhole`/`block`/`block-*` | `protocol == blackhole` | `outboundTag = "block"` | блокировка в пуле есть (`block`) |
| `dns` (outbound) | `protocol == dns` | **отбрасывается** | в пуле нет dns-outbound; DNS пула = `tcp+local://1.1.1.1:53` + `UseIPv4` (`SmartPoolSecurityAuthTest` это фиксирует) |
| правила с непустым `inboundTag` | `inboundTag != null` | **отбрасываются** | их inbounds (`inbound-10808`, `dns-in`, …) в пуле не существуют; inbounds пула уже покрыты правилами `in-3000X` |

Имена/подписи: «балансер зачастую подписан» → берём `remarks|name|ps` у группы-селектора с тем же
тегом, иначе `routing.balancers[].tag`, иначе `root.remarks|name|ps`, иначе `"<тег> (без имени)"`.

**`routing.balancers[]` / `observatory`:** в конфиг пула **не переносим** — Xray-балансировщик поверх
`outboundTag`-ов пула сломал бы диспетчер 10808/статус 29998 (лидер и порты — зона SmartPool). В
`V2rayConfig.RoutingBean` DTO для `balancers` нет и добавлять его **не нужно**: он используется только
как источник имён/распознавания тегов при извлечении (сырой JSON).

**`routing.domainStrategy`:** **не переносим**. В пуле он жёстко `"IPIfNonMatch"` (тест-инвариант
поведения SP; менять глобально нельзя), в обычном пути — `"AsIs"`. Значение из пака логируется как
`dropped:domainStrategy` и игнорируется.

**Что переносим — итого:** правила-«bypass» (`→ direct`) и правила-«block» (`→ block`) из выбранных
наборов, с полями из белого списка: `domain`, `ip`, `port`, `network`, `protocol` (`type="field"`).
Поля `source`, `sourcePort`, `user`, `attrs` — отбрасываются (в пуле нет пользователей/процессов, а
`attrs` — служебное для Xray-сопоставления по TLS-атрибутам, риск ошибки конфига). Правило, у которого
после очистки не осталось ни одного матчера, отбрасывается.

### 3.2. Порядок правил (критично!)

Правила-паки вставляются **после** всех правил `in-3000X → out-3000X` и **до** `PRIVATE_IP_LIST →
direct`. Итоговый порядок в пуле:

1. `socks-10807 → direct-original` (позиция 0, T1 — не трогаем);
2. blacklist → `block` (как сейчас);
3. 150 правил `inboundTag=in-3000X → out-3000X` (как сейчас);
4. **правила выбранных паков** (новое);
5. `PRIVATE_IP_LIST → direct` (как сейчас).

Если поставить паки **выше** п.3, доменные правила пака перехватят трафик портов 30001+ и лидер
перестанет работать (утечка мимо выбранной ноды). Поэтому п.4 строго после п.3 — это отдельный тест
порядка.

### 3.3. Как хранить «пачку»

Рекомендуемый вариант — **один ключ настроек MMKV** `PREF_BALANCER_ROUTING_PACK =
"smartpool_balancer_routing_pack_v1"` со значением JSON-массивом:

```json
[ { "id": "rp_<sha1(tag|rules)[:16]>", "label": "<имя балансера>", "sourceSubId": "<guid>",
    "sourceRemarks": "<имя подписки>", "ruleCount": 12, "capturedAt": 1766000000000,
    "rules": [ { "domain": ["domain:example.com"], "outboundTag": "direct" } ] } ]
```

- Почему один ключ, а не поле `SubscriptionItem`: список паков читает **экран SmartPool-группы**, у
  которого `smartPoolTargetSubId` может быть пустым («Все группы»); плоский список с `sourceSubId`
  даёт «из какого балансера + из какой подписки» и не зависит от выбранной подписки.
- Почему не файл в `subs/`: MMKV уже используется для `PREF_GIST_BLACKLIST`/`PREF_GIST_RULES_CACHE`,
  запись атомарна, а файлы кэша подписок привязаны к `guid` и перезаписываются импортом.
- Обновление: при каждом успешном разборе JSON-подписки паки этой подписки **заменяются целиком**
  (сначала удаляем все записи с `sourceSubId == subId`, потом добавляем новые), паки других подписок не
  трогаются. Так «протухшие» паки не копятся.
- Лимиты на подписку: ≤ 32 пака, ≤ 500 правил в паке (первое, что войдёт), суммарный размер значения
  ≤ 256 КБ; при превышении — обрезаем и пишем `WARN`.
- `id` — стабильный хэш (`sha1(tag + "\n" + JSON правил)[:16]`), не зависит от порядка пулов и времени:
  обновил подписку → тот же балансер → тот же `id` → выбор пользователя сохраняется.

**Выбор пользователя** — поле `ProfileItem.smartPoolRoutingPackIds: String? = null` (CSV id, как
`smartPoolInterval`). Пустое = «паки не применять» (поведение ровно как сейчас). Заодно
`AutoGroupRule.routingPackIds: String? = null` и `GistRuleItem.routingPacks: List<String>? = null`
(опционально), чтобы авто-группы/gist могли задавать набор; при пустом значении у правила —
существующий выбор профиля **не затирается**.

### 3.4. Как применять (без поломки SP-1/F4/T1)

- `SmartPoolConfigBuilder.buildMultiInboundConfig(context, rawNodes, maxPorts, routingPacks:
  List<RulesBean> = emptyList())` — новый параметр **со значением по умолчанию**: все существующие
  вызовы (`SmartEphemeralPoolRunner`, `SmartPoolDryRunValidator`, тесты) компилируются и работают как
  раньше.
- Вставка паков: `v2rayConfig.routing.rules.addAll(indexAfterNodeRules, mappedRules)`; индекс =
  `rules.indexOfLast { it.inboundTag?.isNotEmpty() == true } + 1` (при отсутствии таких правил — в
  конец). `PRIVATE_IP_LIST → direct` остаётся последним, `CoreDirectSocks.prependRule` — на 0.
- `domainStrategy` не меняется (`IPIfNonMatch`).
- Дедупликация: ключ = `domain.sorted() + ip.sorted() + port + network + protocol + outboundTag`; при
  двух выбранных паках дубликат остаётся один (первый). Кап: не более **200** добавленных правил на
  конфиг (дальше — обрезка с `WARN`), чтобы `rules` не улетали в тысячи и Xray стартовал за прежние
  ~0.3 с (`built multi-inbound config … in 313,5 ms`).
- Валидация: `domain`-элементы допускаются только с известными Xray-префиксами
  (`domain:`, `full:`, `regexp:`, `geosite:`, `keyword:`, `substr:`, `ext:`, `dotless:`); `regexp:`
  дополнительно проверяется `Regex(...)`; `geosite:`/`ext:` консервативно **отбрасываются** (в Xray
  это требует подключённых dat-файлов, которых пул не включает). Любое исключение при разборе пака =
  пак не применяется целиком, `WARN` в лог, пул строится как обычно.
- **Уникальность на группу (О4):** у каждого SMART_POOL-профиля свой
  `smartPoolRoutingPackIds`, поэтому каждый пул получает свой набор правил: база (`blacklist`,
  `PRIVATE_IP`, `10807`) + его паки. Плюс каждый агрегирующий конфиг даёт несколько паков со своими
  именами — «свой уникальный роутинг на каждую группу» выполняется на обоих уровнях.
- Наблюдаемость: одна строка `LogUtil.i(TAG, "SmartPool: routing packs applied: packs=${N},
  selected=${ids}, added=${A}, dropped=${D} (inbound=${…}, proxy=${…}, dns=${…}, empty=${…}, invalid=${…}),
  capped=${C}")` и счётчик в существующей строке `built multi-inbound config` (`rules=` уже есть).

### 3.5. UI (Compose, без xml/BaseActivity/RecyclerView)

- `ui/server/SmartPoolUiState.kt`: новые поля `routingPackIds: Set<String>` и
  `routingPackOptions: List<RoutingPackOption>` (id, label, `sourceRemarks`, `ruleCount`), в
  `fromProfileItem` — маппинг из `profile.smartPoolRoutingPackIds` (пересечение с существующими id),
  в `toProfileItem` — обратная склейка CSV (пустой набор → `null`).
- `ui/server/ServerSmartPoolActivity.kt`: рядом с полем `tolerance` —
  `FormMultiSelectField(label = R.string.smartpool_routing_packs, selected = uiState.routingPackIds,
  options = uiState.routingPackOptions, onSelectionChange = { uiState.routingPackIds = it })`:
  это то же поле-«выпадашка», а по клику — `AlertDialog` со списком `Checkbox`-ов (каждый пункт:
  «`<Имя балансера>` — `<подписка>`, правил: N»), `OK`/`Отмена`. Пустой список — поле `enabled = false`
  с `supportingText` «Наборов роутинга нет: обновите JSON-подписку с балансерами».
- Новый компонент — `FormMultiSelectField` в `ui/compose/FormFields.kt` (или новый файл
  `ui/compose/MultiSelectField.kt`): Compose + Material 3, `OutlinedTextField(readOnly = true)` +
  `AlertDialog` с `LazyColumn` и `Checkbox`; a11y — один фокусный узел на строку с
  `Role.Checkbox` и `toggleable`, локализованные `contentDescription`; строки ключуются `id` пака
  (не индексом) — по `ui/AGENTS.md`.
- Новые строки: `smartpool_routing_packs`, `smartpool_routing_packs_none`,
  `smartpool_routing_packs_summary` (например `%1$d из %2$d`), `smartpool_routing_packs_empty_hint`,
  `smartpool_routing_packs_apply` — в `res/values/strings.xml` (+ `values-ru`).
- Чтение хранилища: `ServerSmartPoolActivity` уже делает `remember { MmkvManager.decode… }` — держим
  ту же схему (загрузка паков один раз в `remember`, без чтения MMKV внутри composable-полей), или,
  если оркестратор захочет строго по `ui/AGENTS.md`, — маленький `SmartPoolRoutingPlan.packOptions()`
  в `smartpool/`, вызываемый из Activity (не из composable), с JVM-тестом.
- `QuickTileResolver` (`:126-148`): при клонировании профиля нужно переносить и
  `smartPoolRoutingPackIds` — иначе Quick Tile-пул потеряет выбор; иначе оставить `null` (не трогать)
  осознанно.

---

## 4. План изменений (этап 2)

Все шаги — в ветке `clean-core`; запрещённые clean-core сущности не используются.

### T3-1. Модель «пачки» — `smartpool/BalancerRoutingPack.kt` (новый файл)
- `data class BalancerRoutingPack(val id: String, val label: String, val sourceSubId: String,
  val sourceRemarks: String, val rules: List<Map<String, Any?>>, val capturedAt: Long)`;
- `fun ruleCount() = rules.size`;
- сериализация через `JsonUtil` (Gson) — как `SubscriptionItem`/`GistRuleItem`, `Serializable` не нужен.
- **Ожидаемый результат:** один тип для извлечения, хранения, UI и маппинга. **Риск:** низкий.

### T3-2. Извлечение `routing` — `smartpool/BalancerRoutingExtractor.kt` (новый файл)
- `fun extractRoutingPacks(root: Map<*, *>, sourceSubId: String, sourceRemarks: String): List<BalancerRoutingPack>`
  — чистая функция без Android/MMKV (тестируется на JVM).
- Алгоритм: `root["routing"]` → `rules` (список) + `balancers` (список тегов `tag`); карта
  `tag → Kind` из `root["outbounds"]`: `selector|urltest|loadbalance|fallback` → `PROXY`,
  `freedom|direct` → `DIRECT`, `blackhole|block` → `BLOCK`, `dns` → `DNS`, реальные ноды → `NODE`;
  карта имён `tag → remarks|name|ps` (с fallback `root.remarks|name|ps`).
- Группировка: по `balancerTag` правила (тег балансера = имя пака) или по `outboundTag`, если тег —
  группа-селектор; правила без `balancerTag` и без тега-группы собираются в пак `"<root.remarks>:
  общий"` (или `happ_node: routing`, если имя пустое); если и он пуст — паков нет.
- `id = "rp_" + sha1(label + "\n" + canonicalJson(rules)).take(16)`; лимиты: ≤ 32 паков, ≤ 500 правил
  в паке.
- **Ожидаемый результат:** по JSON с 2–3 балансерами — 2–3 пака с читаемыми именами. **Риск:** низкий
  (чистая функция, ни один существующий вызов не меняется).

### T3-3. Хранилище паков — `smartpool/BalancerRoutingPackStore.kt` (новый файл)
- `const val PREF = "smartpool_balancer_routing_pack_v1"`;
- `fun saveForSubscription(subId: String, subRemarks: String, packs: List<BalancerRoutingPack>): Int`
  — фильтрует существующие по `sourceSubId`, добавляет новые, пишет `MmkvManager.encodeSettings`,
  возвращает число сохранённых паков (0, если `MmkvManager.isInitialized == false` — как в
  `GistSyncManager`);
- `fun list(): List<BalancerRoutingPack>`, `fun find(ids: Collection<String>): List<BalancerRoutingPack>`
  (порядок — как в `ids`), `fun clear()` (для тестов).
- **Ожидаемый результат:** пачка живёт после перезапуска приложения и переживает обновление других
  подписок. **Риск:** низкий.

### T3-4. Крючок в импорт подписки — `handler/AngSubscriptionUpdater.kt`
- В `parseConfigViaSub` (или прямо в `updateConfigViaSub` после `parseConfigViaSub`, но до
  `LogUtil.i("📋 [Подписка] Распарсено …")`): получить сырой payload и вызвать
  `BalancerRoutingExtractor.extractFromPayload(server)` → `BalancerRoutingPackStore.saveForSubscription(it.guid,
  it.subscription.remarks, packs)`; залогировать `📦 [RoutingPack] Подписка '<remarks>': паков N
  (правил M)`.
- Для URI-подписок (191–234 строки, как на устройстве сейчас) extractor возвращает пустой список —
  ни одной лишней записи в MMKV, поведение и логи прежние.
- Альтернативная точка — `SmartSubFetcher.parseJsonOutbounds`, но она возвращает `List<ProfileItem>`
  без `subId`; менять её сигнатуру нельзя (её зовут 3 места и тесты), поэтому извлечение вызывается
  рядом, на том же тексте.
- **Ожидаемый результат:** обновление JSON-подписки с балансерами наполняет пачку; на текущей
  устройства-подписке — no-op. **Риск:** низкий-средний (правка горячего пути обновления подписки —
  строго в `runCatching`, ошибка извлечения не должна ломать обновление).

### T3-5. Поле выбора в профиле и правилах
- `dto/entities/ProfileItem.kt:79` (+1 поле) `var smartPoolRoutingPackIds: String? = null`
  (`duplicateIdentity()` не трогаем — поля `null` у всех старых профилей, дедупликация не меняется).
- `dto/entities/AutoGroupRule.kt` `var routingPackIds: String? = null`;
  `dto/gist/GistRuleItem.kt` `var routingPacks: List<String>? = null`;
  `GistAutoRuleProvider.GistRuleDto` — `val routingPacks: List<String>? = null`.
- `GistAutoRuleProvider.buildPoolProfile` (`:155-168`): `profile.smartPoolRoutingPackIds =
  rule.routingPackIds?.takeIf { it.isNotBlank() } ?: base?.smartPoolRoutingPackIds` (не затирать
  выбор, если правило его не задаёт); `parseRulesFromJson` переносит `routingPacks` из JSON.
- `GistSyncManager.syncRulesToSmartPool` (`:63-100`): `profile.smartPoolRoutingPackIds =
  rule.routingPacks?.joinToString(",")?.takeIf { it.isNotBlank() } ?: profile.smartPoolRoutingPackIds`.
- **Ожидаемый результат:** выбор живёт в профиле пула, переносится в авто-группах. **Риск:** средний
  — правки в провенансе gist-правил; существующие тесты `GistAutoRuleProviderTest`,
  `GistAutoRulePoolProvenanceTest`, `GistRuleParserTest` должны остаться зелёными (новые поля
  опциональны).

### T3-6. Маппер правил — `smartpool/BalancerRoutingMapper.kt` (новый файл)
- `fun map(packs: List<BalancerRoutingPack>, maxRules: Int = 200): MappedRouting`
  (`data class MappedRouting(val rules: List<RulesBean>, val added: Int, val dropped: Map<String, Int>, val capped: Int)`).
- `enum class OutboundKind { PROXY, DIRECT, BLOCK, DNS, NODE }`; `fun kindOf(protocol, tag)`.
- Отображение по таблице §3.1; белый список полей `domain|ip|port|network|protocol`; выравнивание
  «голых» матчеров Xray (для `domain`/`ip` допустимы префиксы, без префикса — как есть); проверка
  `regexp:`-паттернов; дедупликация по нормализованному ключу; кап `maxRules`; любое исключение —
  `dropped["invalid"]++` (никогда не пробрасывать).
- **Ожидаемый результат:** «прокси/нодовые/dns/inboundTag-правила» не попадают в конфиг, «direct/block»
  попадают один раз. **Риск:** средний — слишком строгая/мягкая фильтрация; закрывается тестами.

### T3-7. Вставка правил в конфиг пула — `smartpool/SmartPoolConfigBuilder.kt`
- `buildMultiInboundConfig(context: Context?, rawNodes: List<ProfileItem>, maxPorts: Int =
  SmartPoolConstants.DEFAULT_PORT_LIMIT, routingPacks: List<RulesBean> = emptyList()): V2rayConfig`
  (параметр последний, со значением по умолчанию).
- После цикла по нодам (`:142`) и **до** `PRIVATE_IP_LIST → direct` (`:146`):
  `if (routingPacks.isNotEmpty()) { val at = v2rayConfig.routing.rules.indexOfLast { !it.inboundTag.isNullOrEmpty() } + 1;
  v2rayConfig.routing.rules.addAll(at, routingPacks) }`.
- Лог: `SmartPool: routing packs applied: packs=…, added=…, dropped=…, capped=…` (только когда паки
  непустые) + в существующую строку `built multi-inbound config … rules=` ничего не добавляем (там уже
  есть `rules`).
- `addDirectSocksExit`/`CoreDirectSocks.prependRule` не трогаем — правило 10807 остаётся на позиции 0.
- **Ожидаемый результат:** при пустом выборе конфиг **байт-в-байт** прежний (`rules=153` на 150
  нодах); при выбранных паках правила появляются после node-правил. **Риск:** высокий по инвариантам
  → закрывается тестами на порядок и на равенство при пустом списке.

### T3-8. Передача выбора в сборку — `core/CoreConfigCustomBuilder.kt`
- В ветке `SMART_POOL` (`:17-24`): `val packIds = config.smartPoolRoutingPackIds?.split(",")…`,
  `val mapped = BalancerRoutingMapper.map(BalancerRoutingPackStore.find(packIds))` (несуществующие id
  игнорируются с `WARN` «пак не найден, выбор устарел»), `buildMultiInboundConfig(ctx, candidates,
  limit, mapped.rules)`.
- **Ожидаемый результат:** выбранные паки влияют на стартующее ядро. **Риск:** низкий.

### T3-9. UI настроек SmartPool-группы
- `ui/compose/FormFields.kt` (или новый `ui/compose/MultiSelectField.kt`): `@Composable fun
  FormMultiSelectField(label, selectedIds: Set<String>, options: List<Pair<String,String>>,
  onSelectionChange: (Set<String>) -> Unit, enabled: Boolean, supportingText: String?)` — readOnly
  `OutlinedTextField` + `AlertDialog` с `LazyColumn` `Checkbox`-строк (ключ — id), кнопки
  OK/Отмена; a11y по `ui/AGENTS.md`.
- `ui/server/SmartPoolUiState.kt`: `routingPackIds: Set<String>`, `routingPackOptions:
  List<SmartPoolRoutingPackOption>` (`data class SmartPoolRoutingPackOption(val id: String, val label: String)`),
  `routingPacksSummary(): String`; `toProfileItem` → CSV или `null`; `fromProfileItem` → id ∩ существующие.
- `ui/server/ServerSmartPoolActivity.kt`: загрузить опции (`remember { SmartPoolRoutingPlan.options() }`
  — тонкая обёртка над стором), вставить поле **сразу после** `FormTextField(... tolerance ...)`:
  `FormMultiSelectField(...)`, placeholder/supportingText при пустом списке.
- `res/values/strings.xml` (+ `values-ru`): `smartpool_routing_packs`,
  `smartpool_routing_packs_none`, `smartpool_routing_packs_summary`, `smartpool_routing_packs_hint`,
  `smartpool_routing_packs_dialog_title`, `action_apply` (если ещё нет).
- **Ожидаемый результат:** в редакторе пула рядом с `tolerance` видно список «балансер — подписка,
  правил N», можно отметить 0/1/несколько, сохранение пишет `smartPoolRoutingPackIds`. **Риск:**
  средний (UI + a11y), без xml/BaseActivity/RecyclerView.

### T3-10. Тесты (JUnit 5) — см. §7

### T3-11. Сборка/тесты/линт/чистота (делает этап 2)
- `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
- `.\gradlew.bat :app:lintFdroidDebug --console=plain`
- `.\gradlew.bat :app:assembleFdroidDebug --console=plain`
- грепы чистоты по изменённым файлам: `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → **0**.

### T3-12 (необязательно, если останется время)
- В `/status` (`SmartPoolStatusServer`) добавить `routing: {"packs":N,"rules":M}` — помогает приёмке;
  не обязателен, т.к. в статусе и так видно `rules` через лог сборки. Рекомендация: **сделать**, это
  4 строки и снимает вопрос «а точно ли применилось на устройстве».

---

## 5. Риски

| ID | Риск | Оценка | Что делать |
|---|---|---|---|
| R1 | Чужое правило/`regexp:`-паттерн валиден для Xray «на вид», но ломает старт ядра → пул не поднимется на телефоне | средняя | T3-6: белый список полей+префиксов, проверка `regexp:`, отбрасывание `geosite:`/`ext:`, отбрасывание всего пака при исключении; T3-7: ловим всё до сборки; на устройстве — старт пула с выбранным паком |
| R2 | Правила пака встанут **выше** правил `in-3000X` и перехватят трафик пула | высокая по последствиям | T3-7: вставка после последнего `inboundTag`-правила; отдельный тест порядка |
| R3 | Пустой выбор паков изменит конфиг (порядок/состав правил, `rules` ≠ 153) | высокая | T3-7: при `routingPacks.isEmpty()` в код не входит ни одна ветка; тест «байт-в-байт при пустом списке» на 2 и 150 нодах |
| R4 | Правило пака «→ direct» уводит домен мимо пула и владелец воспримет это как «сломалось» | по замыслу | В отчёте этапа 2 и в тексте-подсказке UI: «правила из пака применяются как есть»; на устройстве проверить, что заблокированные домены блокируются, а обычные идут через лидера |
| R5 | Раздувание конфига (пак на 300–500 правил × 2–3 пака) → Xray стартует дольше 2 с, тормоза | средняя | Кап 200 правил на конфиг, дедупликация, бенчмарк-тест `benchmarkMultiInboundAt234Nodes` с паками; замер времени в логе |
| R6 | Поле в `ProfileItem` меняет `duplicateIdentity()` / сериализацию MMKV | низкая | Поле `null` по умолчанию; Gson игнорирует отсутствующее поле; тест «старый профиль без поля читается» |
| R7 | Gist-синк/авто-группы затирают выбор пака в профиле | средняя | T3-5: переносить `routingPackIds` из правила, иначе сохранять существующее значение профиля |
| R8 | UI-правило `ui/AGENTS.md` (composable не читает MMKV) | средняя | Загрузка опций в Activity/`SmartPoolRoutingPlan`, а не в composable; JVM-тест на план |
| R9 | Выбранный пак исчез после обновления подписки (id другой) | низкая | `id` — стабильный хэш; при резолве несуществующие id игнорируются + `WARN`; в UI неотмеченные id просто не показываются |
| R10 | Чужие правила с `inboundTag`/нодами/`dns` тихо теряются, владелец ждёт их эффекта | средняя | Счётчики `dropped` в лог + абзац в отчёте этапа 2 «что из routing не переносится и почему» |
| R11 | Локализация: новые строки только в `values/strings.xml` | низкая | `ExtraTranslation`/`MissingTranslation` отключены; добавить `values-ru` по желанию |
| R12 | Живая сессия пула при обновлении подписки (как в отчёте 29 §3.1) | низкая | Паки применяются при следующей сборке конфига; на устройстве проверить перезапуск пула после смены выбора |

---

## 6. Что НЕ должно измениться (инварианты)

1. **SP-1/F4:** `scope='' regex='…' raw=468 cand=150`, RU-нод 0, `EMPTY pool` — 0, `invalid filter regex` — 0.
2. **T1 (10807):** правило `socks-10807 → direct-original` **на позиции 0**, тег/порт/UDP/sniffing,
   `CoreDirectSocks` без правок; 10807 работает и при обычном профиле, и при пуле.
3. **Порты и сервисы:** 10808, 29998, 29999, 30001+1024; `SmartPoolDispatcher`, `SmartPoolBalancer`,
   `SmartPoolProber`, `SmartPoolRecruiter`, `SmartPoolStatusServer` — без правок.
4. **Конфиг пула без выбранных паков — байт-в-байт прежний:** `nodes=150, inbounds=151,
   outbounds=153, rules=153`, `domainStrategy=IPIfNonMatch`, `dns.queryStrategy=UseIPv4`.
5. **Порядок существующих правил:** blacklist→block, `in-3000X→out-3000X`, `PRIVATE_IP_LIST→direct`;
   меняется только вставкой блока паков между 3 и 4 (и только если паки выбраны).
6. **Путь A (обычный профиль):** `configureRouting` (`AsIs`, blacklist на 0, private IP, `prependRule`)
   — без правок.
7. **Авто-группы и провенанс:** `smartPoolRuleId`/`planPoolProfiles`/`stalePoolGuids`/`ensureSmartPoolRulesFor`
   — поведение прежнее (новое поле необязательное).
8. **Gist-синк и Quick Tile:** `syncRulesToSmartPool`, `GistSyncManager.syncAllFromGist`,
   `QuickTileResolver.planGlobalPool` — логика прежняя.
9. **Дедупликация нод и хэш подписки** (`SmartNodeHasher`, `sub_nodes_hash_<guid>`) — не трогаем.
10. **Запрет clean-core:** ни `res/layout/*.xml`, ни `*Binding`, ни `BaseActivity`, ни
    RecyclerView-адаптеров, ни `POLICYGROUP`/`policyGroup`, ни `DIAG`, ни `VpnService.protect()`.

---

## 7. План проверки (этап 2 → этап 3)

**Базовая линия (зафиксирована сегодня, пересчитано из XML):** наборов **70**, тестов **378**,
failures **0**, errors **0**, skipped **1**; линт **0 errors / 296 warnings**.

**Новые наборы (ожидается `suites = 74+`, `tests ≥ 405`):**

| Набор | Что проверяет | Ожидание |
|---|---|---|
| `smartpool/BalancerRoutingExtractorTest` (новый, ~9 тестов) | JSON с 2 балансерами + selector/urltest + freedom/blackhole/dns: число паков, имена (из `remarks` селектора, из тега, из `root.remarks`, «без имени»), `id` стабилен при перестановке outbounds, лимиты (33 пака → 32; 600 правил → 500), пустой/битый `routing`, URI-подпись → 0 паков | `packs=2`, у каждого `ruleCount>0`; на URI-тексте `extractFromPayload` → `emptyList()` |
| `smartpool/BalancerRoutingMapperTest` (новый, ~12) | `balancerTag`/тег-селектора → drop; тег ноды/`proxy` → drop; `inboundTag` → drop; `dns` → drop; freedom → `direct`; blackhole → `block`; белый список полей (лишние выкинуты); `geosite:`/`ext:` выкинуты; битый `regexp:` → пак отброшен; правило без матчеров → drop; дедупликация двух паков; кап 200 | счётчики `added/dropped/capped` как в ассертах; порядок правил = порядок паков |
| `smartpool/SmartPoolConfigBuilderRoutingPackTest` (новый, ~6) | 2 ноды, пустой список паков → те же `rules=…` и тот же JSON, что до правки; паки встают **после** всех `inboundTag`-правил и **до** `PRIVATE_IP_LIST→direct`; правило 10807 всё ещё на позиции 0; `domainStrategy` = `IPIfNoMatch`-независимо от пака; 150 нод + 200 правил собираются < 2000 мс | `rules = 3 (2 node + 1 private) + 1 (10807) + N`, индекс 10807 = 0, индекс private = последний |
| `smartpool/BalancerRoutingPackStoreTest` (новый, ~4, без MMKV — на чистой логике фильтрации/мерджа) | заменяет паки только своей подписки, чужие сохраняет, `find` соблюдает порядок id и игнорирует неизвестные | 2 подписки → паки обеих; повторное сохранение не дублирует |
| `smartpool/SmartPoolUiStateTest` (существующий, +2 теста) | `fromProfileItem` → `routingPackIds` (пересечение с опциями, неизвестные id отброшены), `toProfileItem` → CSV/`null` | пустой выбор → `null`, не `""` |

**Существующие тесты, которые не должны измениться:** `SmartPoolSecurityAuthTest` (inbounds 2, 10807,
`UseIPv4`), `SmartPoolResourceBenchmarkTest` (empty pool → `inbounds=1, outbounds=3`), `AutoGroupMatcherTest`,
`SmartPoolDeduplicationTest`, `SmartPoolBalancerTest`, `GistAutoRuleProviderTest`,
`GistAutoRulePoolProvenanceTest`, `GistRuleParserTest`, `QuickTileResolverTest`, `DirectSocksInboundTest`.

**Итоговые числа после этапа 2 (занести в отчёт 31/32):** наборов **74–75**, тестов **≥ 405**,
failures **0**, errors **0**, skipped **1**; линт **0 errors**, warnings **≤ 296** (новых issue нет).
Команды — из `E:\v2rayNG\V2rayNG` с `$env:ANDROID_HOME='E:\Android\Sdk'`, обязательно с
`--rerun-tasks --no-build-cache`.

---

## 8. Чек-лист этапа 3 (устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`)

> Требование заказчика (дословно): приёмка **обязана** прогнать всё на реальном устройстве `ca8fcf7`
> **внутри приложения v2rayNG** (`adb install -r` из APK **этого** этапа), тестировать **на подписке
> `import sub`** (пул, который приложение строит по этой подписке; если он ведётся авто-группой
> `Overseas Auto` — учесть это, но базовая подписка именно **`import sub`**, остальные группы и
> подписки не нужны), и обязательно исключить «доступна только одна нода-лидер». Пункт, не
> проверенный на устройстве, пишется как `НЕ ПРОВЕРЕНО`.

**Важная оговорка для этапа 3.** Реальная подписка `import sub` на устройстве — это **URI-список**
(191 нода в отчёте 29 §1), в ней **нет** JSON с балансерами. Поэтому паки на устройстве проверяются на
**синтетической JSON-подписке** с 2–3 «балансерами» и своим `routing`, розданной локально
(`python -m http.server 8099` + `adb reverse tcp:8099 tcp:8099`, методика из отчёта 29 §1); это и есть
подписка `import sub` (её URL/содержимое на время прогона, как в отчёте 29 §1, либо её копия с тем же
именем), а не какая-то посторонняя группа. Фикстуру готовит этап 3 сам (в `tmp-agents/`), секреты не
нужны. Пункты, которые проверяются на живой `import sub` (150 нод пула), — это регрессия: пул, лидеры,
порты, 10807.

Подготовка: собрать `:app:assembleFdroidDebug`, `adb install -r` APK (debug `com.v2ray.ang.fdroid`),
`make log`, `adb forward tcp:29998 tcp:29998`.

| № | Проверка | Ожидание |
|---|---|---|
| 1 | Установка APK этапа 2 (`adb install -r`), запуск приложения, `FATAL EXCEPTION` в logcat | 0 совпадений, `lastUpdateTime` свежий |
| 2 | **Базовая линия:** подписка `import sub` → пул стартует (пул, который приложение строит по этой подписке; если он ведётся авто-группой `Overseas Auto` — это тот же пул, базовая подписка — `import sub`) при **пустом** `smartPoolRoutingPackIds` | лог: `nodes=150, inbounds=151, outbounds=153, rules=153`, `dispatcher 10808`, `status 29998`, `direct socks 10807` |
| 3 | Синтетическая JSON-подписка `import sub` (2–3 балансера + `routing`): локальный сервер + обновление подписки в UI | `📋 Распарсено N узлов` + `📦 [RoutingPack] Подписка '…': паков 2 (правил M)`; вкладка `(N)` |
| 4 | Открыть редактор пула по подписке `import sub` (если пул ведётся авто-группой `Overseas Auto` — её редактор) → поле выбора рядом с `tolerance` | виден **выпадающий список** с именами балансеров и подписью, из какой подписки; можно отметить **несколько** чекбоксами; пустой список — поле неактивно с подсказкой |
| 5 | Выбрать **один** пак, сохранить, перезапустить пул | лог: `routing packs applied: packs=1, added=A, dropped=D`; `rules=153+A`; ядро стартует, `EMPTY pool` — 0 |
| 6 | Выбрать **два** пака, сохранить | `packs=2`, `added` ≤ суммы, дубликаты не размножились (дедуп), `rules` выросла; рост < 200 |
| 7 | Правило `block` из пака реально применяется: домен/имя из фикстуры в `block`-правиле | `curl --socks5-hostname 127.0.0.1:10808 https://<домен из пака>` → ошибка/connection reset; контрольный домен (`https://www.gstatic.com/generate_204`) → **204** |
| 8 | Правило `direct` из пака (если фикстура его содержит) не рвёт пул, `direct`-домен доступен, лидер работает | `204` для контрольного домена; `GET /status` 200 |
| 9 | **Порядок/выживаемость:** при выбранных паках трафик через 10808 идёт через лидера (счётчик `activeConnections`/трафик лидера растёт), а правила `in-3000X` не перехвачены паками | `/status` до/после 5 запросов: `activeConnections` меняется, лидер жив |
| 10 | Убрать выбор (0 паков), сохранить, перезапустить | `rules=153` снова, поведение как в п.2 |
| 11 | **Свой роутинг на каждую группу:** у двух разных SmartPool-пулов подписки `import sub` (например, пул, ведомый авто-группой `Overseas Auto`, и второй пул/авто-группа той же подписки; если пул один — создать второй пул по той же подписке `import sub` вручную) выбрать **разные** паки | у первого `rules=153+A`, у второго `rules=153+B`, `A ≠ B`; списки правил у групп различны в логе/конфиге |
| 12 | **Персистентность:** перезапуск приложения (или перезагрузка ПК-выхода из тени), снова открыть редактор пула | выбор на месте, у группы сохранился тот же набор |
| 13 | **Регрессия SP-1/F4** на живой подписке `import sub`: `raw=468 cand=150`, RU-нод 0, `EMPTY pool`/`invalid filter regex` — 0 | как в отчёте 29 п.12 |
| 14 | **Регрессия T1:** `curl --socks5-hostname 127.0.0.1:10807 …generate_204` → **204**, `-x http://127.0.0.1:10807` → **204**; `grep 2A37 /proc/net/tcp` → ровно 1 LISTEN | 204/204, 1 LISTEN |
| 15 | **Пулы, не только лидер:** `/status` 9+ снимков: `total=150`, `leader` **сменяется** (≥2 разных порта), `standbys=8` со `latencyMs>0`, `stash` наполняется, `recruiter` пишет в лог, `Active Ring calibrated` растёт | как в отчёте 29 §2 п.3–8; исключить «только лидер» — показать 2+ разных лидера и `standbys` |
| 16 | **Порты и FD:** `/proc/net/tcp` — 150 LISTEN в `30001…30150`; 10808 (`2A38`), 29998 (`752E`), 10807 (`2A37`); `ls /proc/<pid>/fd | wc -l` и `limits` | 150 портов, FD < 1000 при лимите 32768 |
| 17 | **Устойчивость при смене лидера** с выбранным паком: 3 запроса через 10808 с интервалом 20 с | все 204 (или 200), `FATAL EXCEPTION` — 0 |
| 18 | **Невалидный пак не ломает пул:** в локальной фикстуре добавить заведомо битое правило (`regexp: "["`) и пак с `inboundTag`; выбрать их | ядро стартует, `dropped/invalid` > 0 в логе, пул жив, `EMPTY pool` — 0 |
| 19 | **Чистота clean-core:** греп изменённых файлов этапа 2 на `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` | **0** совпадений |
| 20 | **Тесты/линт (по XML/HTML, не по словам):** `suites`, `tests`, `failures=0`, `errors=0`, `skipped=1`; линт | ≥74 наборов / ≥405 тестов / 0 падений; линт 0 errors, warnings ≤ 296 |
| 21 | Уборка: остановить локальный http-сервер, `adb forward/reverse --remove-all`, удалить фикстуры в `tmp-agents/`; приложение оставить установленным | — |

---

## 9. Открытые вопросы (решение может принять оркестратор без владельца)

| № | Вопрос | Варианты | Рекомендация |
|---|---|---|---|
| В1 | Где хранить «пачку» | (а) ключ настроек MMKV `smartpool_balancer_routing_pack_v1`; (б) поле `SubscriptionItem` | **(а)** — экран пула может смотреть «Все группы», плоский список с `sourceSubId` проще и не меняет `SubscriptionItem` |
| В2 | Судьба правила, чья цель — балансер/селектор/нода (т.е. «прокси») | (а) отбросить; (б) маппить на `direct`; (в) оставлять без `outboundTag` | **(а)** — в пуле это дефолтный маршрут (лидер), правило избыточно; узлы пула нельзя прибить к ноде |
| В3 | `domainStrategy` пака | (а) игнорировать; (б) применять, если задан | **(а)** — в пуле жёстко `IPIfNonMatch`, иначе меняется поведение SP |
| В4 | Gist/авто-правила несут выбор паков? | (а) да (`AutoGroupRule.routingPackIds`, `GistRuleItem.routingPacks`); (б) только вручную в редакторе | **(а)**, но необязательным полем (обратная совместимость) |
| В5 | Кап правил на конфиг | 200 / 500 / без капа | **200** правил и ≤ 500 в паке |
| В6 | Показывать ли в `/status` число паков/правил (T3-12) | да / нет | **да** — 4 строки, упрощает приёмку |
| В7 | Кто отвечает за синтетическую JSON-фикстуру | этап 2 (в тестах) / этап 3 (в `tmp-agents/`) | этап 2 кладёт фикстуру-строку в JVM-тест; этап 3 делает свою для устройства |

---

## 10. Состояние для следующего агента

- **Что сделано (этап 1, отчёт 30):** прочитаны `docs/WORKFLOW.md`, `AGENTS.md`,
  `docs/state/backlog.md` (T3), отчёты 26 (§7–§10) и 29; перепроверен код: `SmartSubFetcher.kt`
  (единственная точка разбора JSON-подписки с балансерами; `routing` теряется в
  `parseJsonOutbounds`/`extractOutboundsFromJson`), `AngSubscriptionUpdater.kt`,
  `AngConfigBatchImporter.kt`, DTO (`V2rayConfig.RoutingBean`, `V2rayRoutingConfig.RoutingBean` — нет
  `balancers`), `SmartPoolConfigBuilder.kt`, `CoreConfigCustomBuilder.kt`, `CoreConfigManager.kt`,
  `CoreDirectSocks.kt`, `SmartPoolManager.kt`, `ProfileItem.kt`, `AutoGroupRule.kt`, `GistRuleItem.kt`,
  `GistAutoRuleProvider.kt`, `GistSyncManager.kt`, UI (`ServerSmartPoolActivity.kt`,
  `SmartPoolUiState.kt`, `ui/compose/FormFields.kt`, `Dialog.kt`, `strings.xml`), `ui/AGENTS.md`.
  Пересчитаны тесты из XML: **70/378/0/0/1**. Код **не правился**, gradle/make/телефон не трогались
  (только `git status/branch/log/grep`).
- **Что осталось:** этап 2 — реализовать `T3-1…T3-12` (новые файлы: `BalancerRoutingPack.kt`,
  `BalancerRoutingExtractor.kt`, `BalancerRoutingPackStore.kt`, `BalancerRoutingMapper.kt`,
  опционально `SmartPoolRoutingPlan.kt`; правки: `AngSubscriptionUpdater.kt`, `ProfileItem.kt`,
  `AutoGroupRule.kt`, `GistRuleItem.kt`, `GistAutoRuleProvider.kt`, `GistSyncManager.kt`,
  `SmartPoolConfigBuilder.kt`, `CoreConfigCustomBuilder.kt`, `SmartPoolUiState.kt`,
  `ServerSmartPoolActivity.kt`, `ui/compose/FormFields.kt` (или новый `MultiSelectField.kt`),
  `res/values/strings.xml` (+`values-ru`)); тесты — 4 новых набора + расширение
  `SmartPoolUiStateTest`. Затем этап 3 — чек-лист §8 (21 пункт) на `ca8fcf7`, включая синтетическую
  JSON-подписку с балансерами (реальная подписка устройства — URI-список, паков в ней нет).
- **Блокеры:** нет.
- **Что проверить оркестратору:** решения по §9 (В1–В7); предупредить этап 2, что
  `SmartPoolConfigBuilder.buildMultiInboundConfig` зовут 3 места (нужен параметр со значением по
  умолчанию), что новые строки идут только в `res/values/strings.xml` (линт `ExtraTranslation`
  отключён), и что паки нельзя вставлять выше правил `in-3000X` (R2).

---

*Отчёт 30, этап 1 задачи T3. Trace — `tmp-agents/trace-30.md` (оставлен), состояние — `docs/state/t3.md`.*

