# Отчёт 42 — этап 2 U1, батч B: U1-5, U1-7, U1-6

Ветка `clean-core`, HEAD `b4d8ed97`, рабочее дерево правилось без коммитов. Устройство `ca8fcf7` не
трогалось, ядро (`make core`/`make tunnel`) не пересобиралось, `libv2ray.aar` (52,53 МБ, 07:08:33,
xray-core v26.11.9) не менялся.

## §1. Что изменено

### U1-5 — DTO `V2rayConfig`/`StreamSettingsBean` (upstream `0969f2ad`, `b925a50a`) и `block` = `freedom` + `firewall`

| Файл | Что |
|---|---|
| `dto/V2rayStreamSettings.kt` | `StreamSettingsBean`: +`method: String?`, +`rawSettings: TcpSettingsBean?`, +`xdriveSettings: XdriveSettingsBean?`; `SockoptBean`: +`addressPortStrategy: String?`; `TlsSettingsBean`: +`rejectUnknownSni`, +`curvePreferences: List<String>?`, +`echSockopt: SockoptBean?`, +`useSystemCA`; новый вложенный `StreamSettingsBean.XdriveSettingsBean` (`service`, `remoteFolder`, `secrets`, `concurrency`, `flushIntervalMs`, `maxPollIntervalMs`, `eagerWindowMs`, `segmentBytes`, `pollIntervalMs`, `xmux`) + `XmuxSettingsBean` (6 полей `Any?`). Поля перенесены один в один из `0969f2ad`. |
| `dto/V2rayConfig.kt` | `OutboundBean.OutSettingsBean`: +`firewall: List<FreedomFirewallBean>?`; вложенные `FreedomFirewallBean` (`action`, `network`, `port`, `ip`, `delay`, `logLevel`, `reply`) и `ReplyBean` (`type = "none"`, `customResponseData`) — как в `b925a50a`. |
| `assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json` | аутбаунд `block`: было `"protocol": "blackhole"` с `"response": {"type": "http"}`, стало `"protocol": "freedom"` + `"settings": {"firewall": [{"action": "block", "reply": {"type": "http"}}]}` (тег `block` не менялся). |
| `core/CoreConfigManager.kt` | новые `internal fun buildBlockOutbound(streamSettings)` (freedom + firewall, тег `AppConfig.TAG_BLOCKED`) и `internal fun migrateBlockOutbound(v2rayConfig)` (если в конфиге/шаблоне под `TAG_BLOCKED` ещё `blackhole`, аутбаунд заменяется на `buildBlockOutbound`, `streamSettings` сохраняется); вызов `migrateBlockOutbound` в `buildUnifiedConfig` после `configureRouting`. `blackhole` в коде не используется. |
| `smartpool/SmartPoolConfigBuilder.kt` | `block`-аутбаунд пула теперь `CoreConfigManager.buildBlockOutbound(StreamSettingsBean())` вместо `OutboundBean(protocol = "blackhole", tag = "block", …)`; количество и порядок аутбаундов не изменились. |

### U1-7 — per-app/DNS-политика (upstream `8bc76fc4`, `200225f7`)

В clean-core нет `RulesetItem`, `PackageUidResolver` и `SettingsManager.canUseProcessRouting()` (проверено
`grep`: тип `RulesetItem` отсутствует, см. `NearbyPackageDtoTest`: «в clean-core нет типа RulesetItem»),
поэтому перенесён **инвариант**, а не структуры апстрима:

| Файл | Что |
|---|---|
| `core/CoreConfigManager.kt` | `internal fun buildUserRule(rule: RulesBean, resolveUids: (List<String>) -> List<String>): RulesBean?` — аналог `096...`/`8bc76fc4`: если `process` непуст, он заменяется результатом `resolveUids`; пустой результат → правило **отбрасывается** (`return null`), а не превращается в правило для всех приложений. `internal fun sanitizeAppScopedRules(rules)` = `mapNotNull { buildUserRule(it) { emptyList() } }`: в clean-core нет резолва package→UID, поэтому любое app-scoped правило не может совпасть и не должно расширяться. `internal fun appliesToAllApps(rule)` = `rule.process.isNullOrEmpty()` — аналог `RulesetItem.appliesToAllApps` из `200225f7`. |
| `smartpool/SmartPoolConfigBuilder.kt` | правила выбранных T3-паков перед вставкой в `routing.rules` проходят `CoreConfigManager.sanitizeAppScopedRules` (вставка осталась на прежнем месте — сразу после последнего `in-3000X` правила, выше private-IP; порядок T1/T3 не менялся). |
| `core/CoreConfigDnsBuilder.kt` | `routingRegionFromRulesets` выбирает регион только по правилам, проходящим `CoreConfigManager.appliesToAllApps` — app-scoped правило не может выбрать резолвер для остальных приложений (аналог `200225f7` для DNS-политики). |

LAN-политика в clean-core (`SettingsManager.routingRulesetsBypassLan()` → `PREF_VPN_BYPASS_LAN`,
`VpnBuilderHelper.configureNetworkSettings`) от правил не зависит — утечки app-specific исключения в неё
нет по построению (см. §2, §6).

### U1-6 — DNS-пакет (upstream `5fa043e9`, `ef06bac9`, `35f5c4e5`), только DNS-часть

| Файл | Что |
|---|---|
| `AppConfig.kt` | +`PREF_DNS_VALIDATE_REGION = "pref_dns_validate_region"`, +`PREF_DNS_PARALLEL_QUERY = "pref_dns_parallel_query"`, +`PREF_DNS_SERVE_STALE = "pref_dns_serve_stale"`. |
| `dto/V2rayConfig.kt` | `DnsBean`: +`disableFallbackIfMatch` (`ef06bac9`), +`serveStale` (`5fa043e9`), `enableParallelQuery` стал `var`; `DnsBean.ServersBean`: +`finalQuery` (`35f5c4e5`). |
| `dto/CoreConfigContext.kt` | +`routingRegion: String? = null` (позиция как в апстриме — после `isCustom`). |
| `core/CoreConfigDnsBuilder.kt` | `configureDns(v2rayConfig, routingRegion, validateRegion, serveStale, parallelQuery)` — параметры по умолчанию читают три `PREF_DNS_*` (`validateRegion` default `true`, `serveStale`/`parallelQuery` default `false`). Порядок серверов: регион-валидированные domestic+remote (`domains = ["geosite:<region>"]`, `expectIPs = ["geoip:<region>"]`, `skipFallback = true`; domestic с тегом `TAG_DOMESTIC_DNS`, remote без тега) → domestic-серверы (`tag = TAG_DOMESTIC_DNS`, у последнего `finalQuery = true`) → remote-серверы. `DnsBean`: `disableFallbackIfMatch = true`, `serveStale`, `enableParallelQuery`. `routingRegionFromRulesets(rules)` — регион из последней пары `ip = [geoip:X]` + `domain = [geosite:X]` при совпадении X и только среди правил без app-условия. Правило `inboundTag = [domestic-dns] → direct` и правило `inboundTag = [dns-module] → proxy` **добавляются в конец** `routing.rules` (в апстриме `ef06bac9` делал `rules.add(0, …)` — у нас это нарушило бы инвариант T1/T3, см. §6). |
| `core/CoreConfigContextBuilder.kt` | `internal fun calculateRoutingRegionForDns(rules): String?` — точка входа апстрима (`calculateRoutingRegionForDns`), делегирует `CoreConfigDnsBuilder.routingRegionFromRulesets`. |
| `core/CoreConfigManager.kt` | `buildUnifiedConfig`: `configureDns(v2rayConfig, routingRegion = CoreConfigContextBuilder.calculateRoutingRegionForDns(v2rayConfig.routing.rules))`. |
| `res/values/strings.xml`, `res/values-ru/strings.xml` | 3 пары строк: `title_/summary_pref_dns_validate_region`, `title_/summary_dns_parallel_query`, `title_/summary_dns_serve_stale` (en + ru). |
| `ui/settings/SettingsCoreAdvancedGroups.kt` | в Compose-группе `CoreSettingsGroup` (`ui/settings/SettingsActivity.kt` — только Compose) добавлены три `SettingsSwitchItem` на `rememberMmkvBool(PREF_DNS_*, …)`, по образцу апстрима `5fa043e9`. |

### Что осталось от U1-5 без изменений кода

`CoreConfigOutbound*`, `CoreOutboundTransportBuilder` и т.п. не менялись: новые поля DTO — чистый
паспорт под будущие U1-13/U1-14 (xdrive/MASQUE/custom outbound), как и в апстриме `0969f2ad`.

## §2. Что НЕ перенесено и почему

1. **Policy-group-часть U1-6 (`5fa043e9`) — запрещена.** Не перенесены `collectRoutingDomainRulesForDns`,
   `handlePolicyGroupResolvedOutbound`, `resolveFallbackOutbounds`, `policyGroupBalancerTags` и весь
   `POLICYGROUP`/`policyGroup`-код. В clean-core policy-групп нет (греп изменённых файлов по
   `POLICYGROUP|policyGroup` — 0/0, §5).
2. **`RulesetItem`, `PackageUidResolver`, `SettingsManager.canUseProcessRouting()` (U1-7).** В clean-core
   нет редактора routing-ruleset'ов и нет резолва package→UID (тип `RulesetItem` в форке отсутствует, см.
   `NearbyPackageDtoTest.kt:107` «в clean-core нет типа RulesetItem — поле не переносим»). Поэтому
   `8bc76fc4` перенесён как инвариант `buildUserRule`/`sanitizeAppScopedRules` в `CoreConfigManager`, а
   `appliesToAllApps` — как `CoreConfigManager.appliesToAllApps`. Расширять форк новым типом правил в этом
   батче было бы выходом за рамки (частый запрет «не восстанавливать clean-core»: ruleset-редактор и
   `res/layout`-UI — из удалённого набора).
3. **`SettingsManager.routingRulesetsBypassLan()` из `200225f7`** не менялся: в апстриме правка касалась
   фильтра `RulesetItem.appliesToAllApps` по правилам; в clean-core функция читает только явную настройку
   `PREF_VPN_BYPASS_LAN` (`"2"` = не обходить LAN), от routing-правил не зависит вообще — app-specific
   исключению некуда протекать в LAN-политику. Для custom-конфигов правило то же (`SettingsManager`
   правил не разбирает).
4. **UI апстрима (`SettingsActivity.kt` — миграция на Compose-форму `SettingsForm`) не копировался.**
   В clean-core настройки — Compose (`ui/settings/SettingsCoreAdvancedGroups.kt`), поэтому три свитча
   добавлены туда (`SettingsSwitchItem`), без `res/layout`, `*Binding`, `BaseActivity`.
5. **`fakedns`-домены (часть `5fa043e9`)** не переносились: в апстриме они строятся из
   `configContext.routingDomainRules` (per-outbound domain rules), которых в clean-core нет; наш
   `configureFakeDns` поведение прежнее (FakeDNS при `PREF_LOCAL_DNS_ENABLED && PREF_FAKE_DNS_ENABLED`).
6. **`buildDnsFromRoutingRules`/`buildDnsValidateRegionFromRoutingRules` из `ef06bac9`/`5fa043e9`** —
   в clean-core нет `routingDomainRules` (`configContext.routingDomainRules`), поэтому DNS-серверы
   строятся из настроек как раньше (`SettingsManager.getRemoteDnsServers()` /
   `getDomesticDnsServers()`), а из пакета перенесены: `disableFallbackIfMatch`, `finalQuery`, единый
   тег `domestic-dns`, регион-валидация по `expectIPs`, `serveStale` и `enableParallelQuery` из
   настроек, регион из пары `geoip:`/`geosite:`.
7. **U1-8 / U1-9 / U1-10** (Hysteria2/gecko, `V2rayNFmt`, patch-зависимости) — батч C, не трогал.

## §3. Тесты

Новые наборы (JUnit 5, чистый JVM):

| Файл | Что проверяет |
|---|---|
| `test/java/com/v2ray/ang/core/CoreConfigBlockOutboundTest.kt` | оба assets-шаблона: нет `blackhole`, `block` = `freedom` + `firewall[0].action = block`, `reply.type = http`; миграция legacy `blackhole`-аутбаунда (`CoreConfigManager.migrateBlockOutbound`) сохраняет `streamSettings`, JSON не содержит `blackhole` и содержит `"firewall"`; `direct`-аутбаунд не трогается; сериализация/десериализация `StreamSettingsBean` с новыми полями (`method`, `rawSettings`, `xdriveSettings`/`xmux`, `addressPortStrategy`, `rejectUnknownSni`, `curvePreferences`, `echSockopt`, `useSystemCA`). |
| `test/java/com/v2ray/ang/core/CoreConfigProcessRuleTest.kt` | порт `CoreConfigProcessRuleTest` апстрима: пустой UID-резолв → правило отбрасывается (`null`), глобальное правило без `process` сохраняется; частичный резолв сохраняет UID и domain/outboundTag; `sanitizeAppScopedRules`/`appliesToAllApps`; app-scoped правило пака не попадает в конфиг пула (и `socks-10807` остаётся на индексе 0); app-scoped пара не выбирает регион DNS. |
| `test/java/com/v2ray/ang/core/CoreConfigDnsRegionTest.kt` | регион из последней пары `geoip:X`+`geosite:X` (совпадение, несовпадение, меньше двух, несколько записей); регион-валидированные серверы (`domains=geosite:<region>`, `expectIPs=geoip:<region>`, `skipFallback`, теги) появляются только при `validateRegion = true` и непустом регионе; `serveStale`/`enableParallelQuery` из параметров-настроек, `disableFallbackIfMatch = true`; `finalQuery` только у последнего domestic-сервера; DNS-правила добавляются в конец, `socks-10807 → direct-original` остаётся индексом 0, правило `domestic-dns → direct` идёт перед `dns-module → proxy`. |

Прогоны (числа — из XML `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`):

- первый фильтрованный прогон `:app:testFdroidDebugUnitTest --tests "com.v2ray.ang.core.*"` **упал на
  компиляции**: `SmartPoolConfigBuilder.kt:149 Unresolved reference 'CoreConfigManager'` (забыт импорт
  после переноса вызова в `SmartPoolConfigBuilder`) — исправлено (добавлен
  `import com.v2ray.ang.core.CoreConfigManager`), `BUILD FAILED` зафиксирован как есть;
- **полный прогон** `.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`
  (первый, до правки теста): `484 tests completed, 1 failed, 1 skipped`, `BUILD FAILED in 2m 49s`;
  упал только новый `CoreConfigBlockOutboundTest.streamAndTlsSettingsKeepSyncedXrayFields` —
  `assertEquals(4, …maxConnections)` против `Any?`-поля, Gson читает число как `Double` (4.0);
  исправлено в тесте (`assertEquals(4.0, …)`);
- **полный прогон (последний, после правки):** `BUILD SUCCESSFUL in 1m 11s`, из XML
  `V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`:
  **90 наборов / 484 теста / 0 failures / 0 errors / 1 skipped** (было в батче A: 87 / 470 / 0 / 0 / 1;
  +3 набора и +14 тестов — `CoreConfigBlockOutboundTest` (4), `CoreConfigProcessRuleTest` (5),
  `CoreConfigDnsRegionTest` (5)). Существующие наборы `DirectSocksInboundTest`,
  `SmartPoolConfigBuilderRoutingPackTest`, `SmartPoolResourceBenchmarkTest`, `SmartPoolSecurityAuthTest`,
  `Core*Test`, `V2rayConfig*` — зелёные (в общем прогоне).

## §4. Линт и сборка

- **Линт:** `.\gradlew.bat :app:lintFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 3m 54s`,
  `V2rayNG/app/build/reports/lint-results-fdroidDebug.txt` (08:25:32): последняя строка —
  **`0 errors, 296 warnings`** (как в батче A: 0 errors / 296 warnings).
- **Сборка:** `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 3m 48s`;
  APK в `V2rayNG/app/build/outputs/apk/fdroid/debug/`: `v2rayNG_2.3.10-fdroid_universal.apk` 75,22 МБ
  (08:29:15) + 4 ABI (`arm64-v8a` 31,89 / `armeabi-v7a` 32,63 / `x86` 33,58 / `x86_64` 33,14 МБ, 08:29:14–20).
  `libv2ray.aar` (52,53 МБ, 07:08:33) не пересобирался; `make core`/`make tunnel` не запускались.
- Порядок прогонов: фильтрованный `--tests "com.v2ray.ang.core.*"` — `BUILD FAILED` на компиляции
  (`SmartPoolConfigBuilder.kt:149`, забытый импорт) → исправлено → полный UNIT (неудача одного нового
  теста на `Double`/`Int`) → исправлено → полный UNIT (зелёный, 90/484/0/0/1) → `lintFdroidDebug` →
  `assembleFdroidDebug`. Все три последних — `EXIT=0`.

## §5. Clean-core греп

Каждый изменённый/новый файл: `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → 0, `\.protect\(` → 0:

| Файл | совпадения | `.protect(` |
|---|---|---|
| `AppConfig.kt` | 0 | 0 |
| `dto/V2rayConfig.kt` | 0 | 0 |
| `dto/V2rayStreamSettings.kt` | 0 | 0 |
| `dto/CoreConfigContext.kt` | 0 | 0 |
| `core/CoreConfigManager.kt` | 0 | 0 |
| `core/CoreConfigDnsBuilder.kt` | 0 | 0 |
| `core/CoreConfigContextBuilder.kt` | 0 | 0 |
| `smartpool/SmartPoolConfigBuilder.kt` | 0 | 0 |
| `ui/settings/SettingsCoreAdvancedGroups.kt` | 0 | 0 |
| `res/values/strings.xml` | 0 | 0 |
| `res/values-ru/strings.xml` | 0 | 0 |
| `assets/v2ray_config.json` | 0 | 0 |
| `assets/v2ray_config_with_tun.json` | 0 | 0 |
| `test/.../core/CoreConfigBlockOutboundTest.kt` | 0 | 0 |
| `test/.../core/CoreConfigProcessRuleTest.kt` | 0 | 0 |
| `test/.../core/CoreConfigDnsRegionTest.kt` | 0 | 0 |

`res/layout/*.xml` не создавались, UI — только Compose.

## §6. Отклонения и риски

1. **Порядок правил T1/T3 соблюдён.** Новый DNS-код **не** вставляет правила в индекс 0: правило
   `inboundTag = [domestic-dns] → direct` и правило `inboundTag = [dns-module] → proxy` добавляются в
   конец `routing.rules` (`rules.add(...)`), тогда как апстрим `ef06bac9` делал `rules.add(0, …)`.
   В `configureRouting` порядок не менялся: blacklist (в 0) → `PRIVATE_IP_LIST → direct` → в самом конце
   `CoreDirectSocks.prependRule` (индекс 0). В `SmartPoolConfigBuilder` вставка правил T3-паков осталась
   между последним `in-3000X` и private-IP, `CoreDirectSocks.prependRule` — последним. Покрыто
   `CoreConfigDnsRegionTest.dnsRulesAreAppendedAndNeverPushTheDirectSocksRuleFromIndexZero`,
   `CoreConfigProcessRuleTest.appScopedPackRuleNeverReachesThePoolConfig`, существующими
   `DirectSocksInboundTest` / `SmartPoolConfigBuilderRoutingPackTest` (у них `rules.first()` —
   `socks-10807`).
   Замечание (не регресс этого батча): в VPN-режиме `CoreConfigDnsBuilder.configureLocalDns` исторически
   делает `rules.add(0, inboundTag=[tun|socks], port=53 → dns-out)`; это поведение не менялось.
2. **`CoreConfigContext.routingRegion` пока всегда `null`** на реальном конфиге: в clean-core нет
   пользовательских routing-ruleset'ов, а правила, из которых строится конфиг (blacklist-Gist,
   `PRIVATE_IP_LIST`, socks-10807, T3-паки), пары `geoip:X`+`geosite:X` не дают (маппер паков
   отбрасывает `geosite:`). Регион-валидация включается, только если такая пара появится в правилах;
   отсутствие региона ничего не ломает (поведение DNS как раньше + `disableFallbackIfMatch`, `finalQuery`,
   `serveStale`, `enableParallelQuery` из настроек).
3. **`enableParallelQuery` по умолчанию стал `false`** (было жёстко `true`): теперь это
   `PREF_DNS_PARALLEL_QUERY`, default `false` — как в апстриме `5fa043e9`. На устройствах пользователя
   это меняет поведение DNS до включения настройки.
4. **Тег DNS-серверов**: было `domestic-dns_<index>` на каждый сервер и правило с их списком в
   `inboundTag`; стало единый тег `domestic-dns` на всех domestic-серверах и одно правило
   `inboundTag = [domestic-dns]` (как в `ef06bac9`).
5. **`blackhole` → `freedom` + `firewall`**: старые custom-конфиги пользователей не переписываются
   (`CoreConfigCustomBuilder` возвращает raw JSON как есть); миграция `migrateBlockOutbound` работает
   только для шаблонных конфигов (`buildUnifiedConfig`). Шаблоны в assets уже мигрированы.
6. **Время сборки**. Компиляция `compileFdroidDebugKotlin` после батча A заняла ~14 мин до ошибки;
   полный UNIT может не успеть в часовой лимит — см. §7/§8 о фактическом состоянии.

## §7. Что осталось

- **Батч C** (следующий агент): **U1-8** (Hysteria2: `7179f083` дефолтный порт, `ae441e51`+`278d6ec7`
  gecko, cert-pin `07d95c11`/`33737a3b`/`fe332510`), **U1-9** (`4c76cc53` split query на первом `=`),
  **U1-10** (patch-версии `libs.versions.toml` без Kotlin/AGP/Compose BOM/tv-material).
- **Не сделано в этом батче:** см. §2 (policy-group-часть U1-6 запрещена; `RulesetItem`-инфраструктура
  U1-7 в clean-core отсутствует; fakedns-домены из `5fa043e9`).
- **Чек-лист этапа 3** (отчёт 36 §8, на `ca8fcf7`): 1) грепы = 0 и `res/layout/*.xml` нет; 2) `make
  core`/`make deploy` не нужны (ядро уже v26.11.9) + `assembleFdroidDebug` → `BUILD SUCCESSFUL`;
  3) полный UNIT ≥ 437 тестов, 0 failures/errors, ≤ 1 skipped; 4) `lintFdroidDebug` → 0 errors;
  5) `adb install -r` APK; 6) `import sub` — трафик идёт, работает не только лидер; 7) U1-1: подписка с
  редиректом — заголовки не утекают на чужой origin, HTTPS→HTTP отклоняется; 8) U1-4: ядро стартует,
  `checkVersionX`, туннель поднят, SP-1 (категории пула, `/status` 29998), рекрутер/балансировщик живы;
  9) **U1-6**: DNS-настройки (3 свитча) сохраняются и применяются в конфиге (`serveStale`,
  `enableParallelQuery`, `disableFallbackIfMatch`, `finalQuery`, `domestic-dns`); **U1-5**: в рабочем
  конфиге `block` = `freedom` + `firewall`, `blackhole` нет; 10) U1-8 — когда будет перенесён;
  11) T1: `curl --socks5 127.0.0.1:10807 https://www.gstatic.com/generate_204` → 204, 10808/29998/30001+
  живы; 12) T3: паки роутинга балансеров применяются; 13) T4: счётчики probe растут, `/sweep` отвечает,
  дедуп учитывает транспорт; 14) регресс SP-1/F4 без крашей в logcat.
- **Коммит** — за оркестратором (я не коммитил и не пушил).

## §8. Состояние для следующего агента

- **HEAD:** `b4d8ed97` (не менялся; коммитов нет, всё в рабочем дереве `clean-core`).
- **Что готово:** батч B целиком — **U1-5** (DTO `V2rayConfig`/`V2rayStreamSettings` по `0969f2ad` +
  `FreedomFirewallBean` по `b925a50a`; `block` = `freedom` + `firewall` в обоих assets-шаблонах, в
  `CoreConfigManager.buildBlockOutbound`/`migrateBlockOutbound` и в `SmartPoolConfigBuilder`;
  `blackhole` в нашем коде не осталось), **U1-7** (`CoreConfigManager.buildUserRule`,
  `sanitizeAppScopedRules`, `appliesToAllApps`; `SmartPoolConfigBuilder` отбрасывает app-scoped правила
  паков; регион DNS берётся только из правил без app-условия), **U1-6** (DNS-пакет: три `PREF_DNS_*` в
  `AppConfig`, `DnsBean` `disableFallbackIfMatch`/`serveStale`/`enableParallelQuery`,
  `ServersBean.finalQuery`, регион-валидация `geoip:`/`geosite:` в `CoreConfigDnsBuilder`,
  `CoreConfigContext.routingRegion` + `CoreConfigContextBuilder.calculateRoutingRegionForDns`, правило
  `domestic-dns → direct` в конец `routing.rules` (не в 0), строки en/ru и три Compose-свитча в
  `CoreSettingsGroup`).
- **Числа:** полный UNIT — **90 наборов / 484 теста / 0 failures / 0 errors / 1 skipped**
  (`V2rayNG/app/build/test-results/testFdroidDebugUnitTest/*.xml`); линт — **0 errors, 296 warnings**;
  `assembleFdroidDebug` — `BUILD SUCCESSFUL`, APK 08:29:14–20. Clean-core грепы всех 16 файлов — 0/0.
- **Файлы:** изменены `V2rayNG/app/src/main/assets/v2ray_config.json`, `v2ray_config_with_tun.json`,
  `java/com/v2ray/ang/AppConfig.kt`, `core/CoreConfigManager.kt`, `core/CoreConfigDnsBuilder.kt`,
  `core/CoreConfigContextBuilder.kt`, `dto/V2rayConfig.kt`, `dto/V2rayStreamSettings.kt`,
  `dto/CoreConfigContext.kt`, `smartpool/SmartPoolConfigBuilder.kt`,
  `ui/settings/SettingsCoreAdvancedGroups.kt`, `res/values/strings.xml`,
  `res/values-ru/strings.xml`; новые тесты `test/java/com/v2ray/ang/core/CoreConfigBlockOutboundTest.kt`,
  `CoreConfigProcessRuleTest.kt`, `CoreConfigDnsRegionTest.kt`. `tmp-agents/worklog-42.md` не создавался,
  `tmp-agents/trace-42.md` оставлен. Рабочие логи прогонов: `tmp-agents/test-full.log`,
  `tmp-agents/lint.log`, `tmp-agents/assemble.log` (можно удалить).
- **Где остановился:** все три прогона (`testFdroidDebugUnitTest`, `lintFdroidDebug`,
  `assembleFdroidDebug`) завершены успешно; далее — только отчёт/state/trace.
- **Что дальше:** батч C — **U1-8** (Hysteria2: дефолтный порт `7179f083`, gecko `ae441e51`+`278d6ec7`,
  cert-pin `07d95c11`/`33737a3b`/`fe332510`), **U1-9** (`V2rayNFmt` split query, `4c76cc53`), **U1-10**
  (patch-версии `libs.versions.toml` без Kotlin/AGP/Compose BOM/tv-material); затем этап 3 на `ca8fcf7`
  по чек-листу отчёта 36 §8 (обязательно реальный прогон в приложении, не только UNIT).
- **Не сделано / отложено:** policy-group-часть U1-6 (запрещена), fakedns-домены из `5fa043e9`
  (нет `routingDomainRules`), `RulesetItem`/`PackageUidResolver` инфраструктура U1-7 (нет в clean-core,
  перенесён инвариант), `routingRegion` на реальном конфиге пока `null` (нет пользовательских
  ruleset-пары `geoip:`/`geosite:`).
- **Блокеры:** нет. Устройство `ca8fcf7` не трогалось, ядро не пересобиралось. Риски для этапа 3:
  `enableParallelQuery` теперь по умолчанию `false` (было всегда `true`) и тег DNS-серверов единый
  `domestic-dns` — проверить DNS в приложении; `block` теперь `freedom`+`firewall` — проверить, что
  блокировка по Gist-blacklist реально режет трафик (ответ `http`-типа) на устройстве.
