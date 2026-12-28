# Отчёт 36 — U1, этап 1: разведка upstream `2dust/v2rayNG` + `AndroidLibXrayLite`

Дата: 2026-12-28. Репозиторий: `E:\v2rayNG`, ветка **`clean-core`**, HEAD `fc6b09ed`.
Агент: этап 1 (только чтение; ничего не менял, gradle/make/устройство не трогал — параллельно работал
этап 3 задачи T4 на `ca8fcf7`).

---

## §1. Что сравнивалось

| Что | Значение |
|---|---|
| `clean-core` (наш) | HEAD `fc6b09ed`, 38 своих коммитов после базы |
| upstream | `2dust/v2rayNG` **master** = `49a17b3d` «up 2.4.9» (2026-12-25 10:06 +0800), заведён в `refs/remotes/upstream/master` (fetch через `socks5h://127.0.0.1:4007`, ветку не переключал) |
| merge-base | `a4dd3d08` «up 2.3.10» (2026-10-01) — от него считаем «новое» |
| Коммитов `clean-core..upstream/master` | **214** (владелец называл ~216 — сходится) |
| Коммитов `upstream/master..clean-core` | 38 (наши, чистота + SmartPool + T1/T3/T4) |
| Диапазон дат upstream | 2026-10-06 … 2026-12-25; релизы **2.3.11 … 2.4.9** |
| Локальный `master` | `0084cc1c` (2026-05-12) — отстаёт от upstream на **532** коммита; его 20 фич уже перенесены отчётами 01–20 |
| Объём diff | 565 файлов, +41 829 / −37 001 (включая наши удаления и их TV UI) |
| `AndroidLibXrayLite` | наш `ea96a7f` (**v26.9.30**), upstream `main` `00e805b` (2026-12-23) — **15 коммитов** вперёд |
| xray-core в go.mod | наш `v1.260327.1-0.20260930…b26a91de4f32` → их `v1.260327.1-0.20261222…cb0b20ee851d`, Go 1.27 |
| `hev-socks5-tunnel` | наш `d9dca26` (**2.18.0**); у 2dust — **2.21.0** (`17c3cb8f`); в heiher теги 2.19.0, 2.19.1, 2.19.2, 2.19.3, 2.20.0, 2.21.0 |
| Артефакты ядра | `V2rayNG/app/libs/libv2ray.aar` 52.1 МБ от 25.12.2026; `libs/{arm64-v8a,armeabi-v7a,x86,x86_64}`; пересборка — `make core` (~14 мин) / `make tunnel` (~3 мин) / `make deploy` |

Зависимости (наш `V2rayNG/gradle/libs.versions.toml` → upstream):

| | наш | upstream |
|---|---|---|
| AGP | 9.4.1 | **9.5.3** |
| Gradle wrapper | 9.8.0 | **9.9.4** |
| Kotlin | 2.4.20 | **2.5.0** |
| Compose BOM | 2026.09.00 | **2026.12.00** |
| coreKtx | 1.19.1 | 1.20.0 |
| activity | 1.13.0 | 1.13.1 |
| lifecycle | 2.11.0 | 2.11.1 |
| okhttp | 5.5.0 | 5.5.1 |
| gson | 2.14.0 | 2.15.0 |
| zxing core | 3.5.4 | 3.6.0 |
| coil | 3.6.3 | 3.7.0 |
| mockito | 5.24.0 | 5.25.0 |
| прочее | — | `androidx.tv-material 1.1.0`, `lifecycle-viewmodel-compose`, `kotlin-gradle-plugin` (для TV UI) |

---

## §2. Значимые изменения upstream по темам и вердикты

Вердикты: **П** — перенять как есть/почти как есть; **А** — перенять адаптированно (переписать под
clean-core/Compose/наше ядро); **О** — отклонить; **З** — только знать (информационно).

### 2.1. Безопасность сети, HTTP, подписки

| Коммит | Что | Вердикт |
|---|---|---|
| `96333136` (#6437) | **Утечка заголовков подписки** (`requestHeaders`, токены) при редиректе: кастомные заголовки и `Proxy-Authorization` раньше уходили на любой хост; теперь только при том же origin (scheme+host+port), плюс запрет HTTPS→HTTP, плюс отказ от `IOException` при `resolveLocation == null` в пользу `toHttpUrlOrNull()`. В логе больше не печатается значение заголовка | **П (P0, безопасность)** — `util/HttpUtil.kt`. Наш `HttpUtil.kt` содержит ту же уязвимость: `applyEmbeddedBasicAuthHeader(currentUrl, …)` и `headersMap` применяются в цикле редиректов без проверки origin, `Proxy-Authorization` — там же (строки 52–86) |
| `c2247269` (#6628) | Отклонять некорректные URL загрузки до создания `OkHttp Request` (иначе падение на `toHttpUrl()`/NPE) | **А (P0)** — тем же заходом в `HttpUtil.kt` |
| `4c76cc53` (#6413) | Шаринг-ссылка: split query на **первом** `=` (пароли/`remark` с `=` больше не ломаются) | **А (P1)** — `fmt/V2rayNFmt.kt` (у нас `V2rayNFmt.kt` есть, сверить `split("=")` в `parseLink`) |
| `1379905a` (#6556) | DNS-список с пробелами: `"1.1.1.1, 8.8.8.8"` — второй адрес молча отбрасывался | **П (P1)** — **наш баг подтверждён**: `SettingsManager.kt:77-91` делает `split(",").filter { isPureIpAddress(it) … }` **без trim** |
| `acd876d0` + `c5d9141f` | `kotlin.io.encoding.Base64` с `ABSENT_OPTIONAL`, BOM/пробелы, выделен `util/Base64Util.kt` | **З / частично П** — наш `util/EncodingUtils.kt:34-51` уже чистит пробелы и пробует `java.util.Base64` + Android `Base64`; баг маловероятен, но тест на `decode` с BOM/переносами стоит добавить (P2) |
| `fcacb9cf` (#6293) | JSON-массив в подписке: дробные числа `123.0` не превращать в `123` | **З** (низкий приоритет; у нас подписки парсит `handler/AngConfigManager`/`SmartSubFetcher`) |

### 2.2. Ядро, DTO `V2rayConfig`, outbound-транспорты

| Коммит | Что | Вердикт |
|---|---|---|
| `0969f2ad` (#6434) | Синхронизация `dto/V2rayConfig.kt` с Xray-core (+30 строк): `StreamSettingsBean.method`, `rawSettings`, `xdriveSettings`, `SockoptBean.addressPortStrategy`, `TlsSettingsBean.rejectUnknownSni/curvePreferences/echSockopt/useSystemCA`, `XdriveSettingsBean` | **А (P1, дёшево)** — DTO-поля безопасны, нужны для MASQUE/xdrive/finalmask; чистка их не запрещает |
| `b925a50a` (#6683) | `blackhole` outbound → `freedom` с `firewall:[{action:"block", reply:{type:"http"}}]` (`assets/v2ray_config*.json` + `FreedomFirewallBean` в DTO) | **А (P1)** — у нас конфиг собирается кодом (`core/*`), а не из assets: добавить `freedom.firewall` в DTO и в построитель `block`-аутбайда (проверить `CoreConfigManager`/`CoreConfigDnsBuilder`, где сейчас `TAG_BLOCKED`/`blackhole`) |
| `679d634b` (#6534) | **Mux** как профильная настройка: `ProfileItem` +7, `V2rayConfig` DTO, `AppConfig`, `CoreOutboundBuilder` (81 строка), `V2rayNShareItem` (+21, mux в ссылке), удаление глобального свитча из Settings, UI VLESS/VMess, строки | **А (P2)** — ядро+DTO+шаринг переносить; UI — на Compose-поля (`ui/server/ServerCommonFields.kt`, `ServerUiState.kt`), `SettingsActivity`-часть не тащить |
| `ae441e51` (#6406) | **gecko obfs для Hysteria2** (+ `ProfileItem`, `Hysteria2Fmt`, DTO, тест `Hysteria2FmtTest`) | **П/А (P1)** — компактно, есть готовый тест |
| `278d6ec7` (#6646) | Сброс устаревших `gecko.packetSize` при смене обфускации | **П (P2)** — следом за gecko |
| `9ec203cb` (#6645) | Сброс несовместимых TCP/KCP-заголовков при смене транспорта | **А (P2)** |
| `9e09f9bd` (#6650) | Не сохранять неактивные XHTTP-extra поля в outbound-профиль | **А (P2)** |
| `7179f083` (#6358) | Дефолтный порт для Hysteria2-ссылок без порта | **П (P1, дёшево)** — `fmt/Hysteria2Fmt.kt` |
| `07d95c11` (#6651) | Отбрасывать устаревшие ответы certificate-lookup и тот же guard для Hysteria2 | **А (P1)** — `handler/CertificateFingerprintManager.kt` у нас есть |
| `fe332510` (#6553) + `33737a3b` | Сохранить SNI при получении SHA-256 сертификата; pin-запрос для Hysteria2 | **А (P1)** |
| `9a60ca10` (#6464) | Транспорт **xdrive** (+`ProfileItem`, `NetworkType`, `CoreOutboundBuilder`, тест 153 стр.) | **А (P2)** — DTO+builder+enum+тест; UI-часть (`BaseServerActivity`) — по желанию |
| `b17fd69d` (#6402) | Протокол **MASQUE (+WARP)**: `EConfigType`, `NetworkType`, `fmt/MasqueFmt.kt`, `CoreOutboundBuilder`, `AndroidManifest` (+4), экран `ServerMasqueActivity` | **А (P2)** — ядро/формат/парсер; экран — Compose по образцу `ServerHysteria2Activity`; манифест-часть сверить (не возвращает ли удалённое) |
| `1b45020c` (#6401) | Импорт/редактирование **custom outbound JSON** (+`fmt/CustomOutboundFmt.kt`, `CoreConfigContextBuilder` 112 стр., `CoreConfigManager`) | **А (P2)** — у нас уже есть `CoreConfigCustomBuilder.kt` и `ui/server/ServerCustomConfigActivity.kt`: сверить, что из апстрим-логики нам реально не хватает, и не дублировать |
| `e10fafe6` (#6417) | `udphop` fix | **А (P1)** — проверить, есть ли `udphop` в нашем `CoreOutboundTransportBuilder` |
| `3a2af091` | Глобальный интервал port-hopping (настройка) | **А (P2)** |
| `5cb002f6` (#6379) | **Краш** WireGuard-профиля с пустым remote DNS | **А (P0)** — проверить наш `WireGuardBean()` в `CoreOutboundBuilder`/`CoreOutboundProtocolBuilder` (у нас peers создаются пустым `WireGuardBean()`) |
| `ffc96144` (#6290) | WireGuard: фичи нового ядра (`ProfileItem`, builder, fmt) | **А (P2)** |
| `e75dd93e`, `fc926f52` | Подсказки в UI WireGuard + локали | **О (P2 косметика)** либо позже |

### 2.3. DNS и маршрутизация (ядро)

| Коммит | Что | Вердикт |
|---|---|---|
| `5fa043e9` (#6522) | Крупный DNS-блок: `routingRegion` (по последним двум ruleset: `geoip:X` + `geosite:X`), `buildDnsValidateRegionFromRoutingRules`, отключение CN-режима при `PREF_DNS_VALIDATE_REGION=false`, `serveStale`, `enableParallelQuery` как настройка, `fakedns`-домены без жёсткого `geosite:cn`, новые строки настроек | **А (P1, крупное)** — наш `core/CoreConfigDnsBuilder.kt` (89 строк) — **слим-версия**: нет region-валидации, `enableParallelQuery = true` жёстко, `fakedns` без доменов. Это реальная функциональная дыра; переносить в наш `CoreConfigDnsBuilder` + `CoreConfigContextBuilder` (`routingRegion`) + настройки, **без** `POLICYGROUP`-части (`resolveFallbackOutbounds`) |
| `ef06bac9` (#6462), `35f5c4e5` (#6376) | Фиксы DNS-конфига (порядок серверов, `hosts`, `disableFallbackIfMatch`) | **А (P1)** — в том же пакете |
| `d4c3c796` (#6483), `8b4e966a` (#6532), `9c71c260` | Мелкие фиксы core/handler | **А (P1/P2)** — построчно сверить с нашим кодом (коммиты «Fix» без описания) |
| `8bc76fc4` (#6615) | Не добавлять process-scoped правила, если ни один UID не может совпасть | **А (P1)** — `core/CoreConfigManager` (у нас per-app список ведётся в `CoreVpnService`/`VpnBuilderHelper`), есть готовый тест `CoreConfigProcessRuleTest` |
| `200225f7` (#6614) | App-specific routing-исключения не должны попадать в глобальный DNS/LAN-политику (`RulesetItem`, `SettingsManager`) | **А (P1)** |
| `6fe3893b` (#6283) | Изоляция fallback'а policy-групп | **О** — про `POLICYGROUP` (запрещён в clean-core) |
| `c5b59512`, `4c9c9afd`, `1828b827`, `5f7031fa` | Root-режим: DNAT DNS-запросов (LAN/устройство), IPv6-fallback, hot-spot DNS | **З** — у нас **нет пакета `root/` и `CoreRootService`**, портировать нечего |
| `d999b932` (#6581) | `CoreRootService`: запуск ядра не на main-потоке + 343 строки тестов | **З** — класса нет; принцип (не блокировать main) учесть в нашем `CoreVpnService`, если где-то остался синхронный старт ядра |

### 2.4. Сервис, per-app, VPN

| Коммит | Что | Вердикт |
|---|---|---|
| `600bb254` (#6609) | Переключатель Per-app Routing применяется к работающему сервису (`vm/PerAppProxyViewModel`) | **З** — у нас нет `vm/` и `PerAppProxyViewModel`; у нас per-app живёт в `CoreVpnService`/`VpnBuilderHelper` — сравнить поведение «сменить список при работающем VPN» (P2, отдельная задача) |
| `16268645` (#6608) | CI отказывается собирать с `libv2ray.aar`, не совпадающим с сабмодулем | **А (P0-инфра, рекомендация)** — перенести проверку в наш `Makefile` (`make deploy`/`make core`: сверять `git submodule status AndroidLibXrayLite` с версией AAR), иначе легко получить «ядро старое, код новый» |
| `4a1510eb`, `4a17f084` | Новый стиль свитчей; snackbar → in-app notifications | **О/З** — косметика, у нас своя Compose-реализация (`ui/compose/SnackBar.kt`) |

### 2.5. Подписки, импорт, авто-обновление

| Коммит | Что | Вердикт |
|---|---|---|
| `1d28f586` | Свитчи «чистка после теста» и «сортировка по результатам теста» | **А (P2)** — настройки+хвост тест-координатора (`MainTestCoordinator`) |
| `10a9843d` | Расширенные опции обновления подписки (диалог) | **А (P2)** — у нас `ui/subscription/SubSettingDialogs.kt` / `SubscriptionsViewModel` |
| `a947749b`, `4395e2d1`, `4d4cb71a`, `30431ec2` | Кнопка обновления у подписки, обновление табов/списка после обновления, обновление в `MainViewModel`, общий диалог обновления | **А (P2)** — конфликтует с нашей архитектурой `ui/main/*` (у нас `MainViewModel`, `MainRepository`, `MainDataSource`) — переносить по поведению, не копипастой |
| `b8d13bf5`, `6e9dfe2a`, `591cc251` | Инфо-бокс подписки (трафик/срок/ссылка поддержки), строка трафика; карточка убрана с главного | **А (P2)** — данные уже парсит `handler/SubscriptionInfoParser.kt` (см. ниже) |
| `d3d4c1ec`, `ecfc3891`, `b6f19bbc`, `904c9ace`, `35976757`, `fe8f0315` | Импорт v2rayN-подписок: цепочки, пропуск неподдерживаемых `v2rayn://` вместо отмены всей пачки, целевая подписка у импортированных профилей, поиск профиля в группе Default, обновление Main после внешнего импорта, дефолтная группа при импорте | **А (P1/P2)** — по частям; те, что завязаны на `POLICYGROUP` (`eb148230`, `b6ef9be4`), — **О** |
| `b6ef9be4` (#6426) | Дублирование subscription policy groups при каждом обновлении (`handler/ProfileReplacement.kt`) | **О** — policy groups запрещены. Но идею чистого хелпера `ProfileReplacement` (+23 строки, с тестом) можно взять как рефакторинг, если он не тянет POLICYGROUP |
| `eb148230` (#6648) | Стратегия балансировки импортируемых v2rayN policy-групп (`BalancerStrategyType` +4) | **А (P2, только enum)** — сам `BalancerStrategyType` нам полезен (T3/балансеры), policy-группы — нет |
| `56897a6c` (#6658), `4c122425`, `1e5c694e`, `5356020c` | Докачка пропавших geo-ассетов с прошлого релиза; не терять скачанные ассеты при ошибке сохранения; не трогать неизменённый источник; восстановление после ошибки записи списка правил | **А (P2)** — `handler/SettingsAssetHelper.kt`, `SettingsManager`, `MmkvManager` (у нас свои) |
| `71631de1` (#6530) | Уникальные ID правил роутинга после импорта | **А (P1)** — касается `dto/entities/RulesetItem.kt` (**у нас его нет** — сверить, чем у нас представлены ruleset'ы) |
| `43c8b43e` | Импорт ruleset по URL из буфера/QR | **А (P2)** — `ui/settings`/`ui/main` |
| `a2f558da` (#6629) | Сообщать об ошибках импорта правил и записи пресетов | **А (P2)** |
| `15811812`, `bb59a71c` | Переиспользовать кэш профилей при смене групп; обновлять Main после обновления подписок | **А (P2)** |
| `96333136`-семейство (`c2247269`) | см. §2.1 | **П (P0)** |

### 2.6. Новые файлы upstream, которых у нас нет (кандидаты)

| Файл | Что | Вердикт |
|---|---|---|
| `handler/SubscriptionInfoParser.kt` (+121) | Разбор `Subscription-Userinfo`/`profile-title`/support-url | **А (P1)** — полезно и независимо |
| `handler/UpdateCheckerManager.kt` (+106), `dto/CheckUpdateResult.kt`, `dto/GitHubRelease.kt`, `dto/TranslatorsCredit.kt` | Проверка обновлений приложения по GitHub | **З/А (P2)** — у нас своя сборка/форк, автопроверка версии 2dust может вводить в заблуждение; решает оркестратор |
| `handler/WebDavManager.kt` (+183), `dto/entities/WebDavConfig.kt` | Бэкап в WebDAV | **З (P2)** — крупная фича, не входит в «важное»
| `handler/AppNotificationManager.kt` (+48) | In-app уведомления | **З** |
| `util/ZipUtil.kt` (+284), `util/PackageUidResolver.kt`, `util/AppManagerUtil.kt`, `util/AppIconFetcher.kt` | Бэкап-архив, UID/пакеты для per-app, иконки | **З/А (P2)** |
| `dto/entities/RulesetItem.kt` (+34), `dto/entities/SubscriptionUsageInfo.kt` (+28) | Новые сущности | **А** вместе с `71631de1`/`b8d13bf5` |
| `core/CoreRootService.kt` (+214), `service/ProcessService.kt` (+52), `root/**` | Root-режим | **О** — у нас нет root-контура |
| `ui/tv/**` (~130 файлов) | Android TV UI (batches 1–8) | **О** — тянет `androidx.tv-material`, отдельный D-pad контур; не наш UI |

### 2.7. Прочее

| Коммит | Вердикт |
|---|---|
| `409ce5c1`, `e0df2645`, `66e00376`, `71261914`, `f94622ac`, `38efb0b3`, `4c120d7d`, `e0df2645` | **О** — рефакторинг пакетов `ui/mobile/**`, `ui/tv/**`, `vm/*` (у нас `ui/main`, `ui/server`, `ui/settings`, `ui/subscription`, `ui/base`, `ui/compose`) |
| `c4d3edd5` (Language enum → драйвер опций) | **З/А (P2)** — у нас уже есть `enums/Language.kt`; сравнить, нужно ли расширять список языков |
| `1aa63296` (удалить `GEMINI.md`/`CLAUDE.md`) | **З** — у нас есть `service/GEMINI.md`, `service/CLAUDE.md`, `ui/GEMINI.md`, `ui/CLAUDE.md`; можно удалить отдельной мелкой задачей оркестратора (на код не влияет) |
| Переводы (`#6679`, `#6607`, `#6604`, `#6577`, `#6568`, `#6548`, `#6528`, `#6536`, `#6537`, `#6349`, `#6302`, `#6286`+revert) | **О** — не берём (ru-строки добавляем точечно под свои фичи) |
| CI (`cfb8df03`, `7a819c71` и т.п.), `test.yml`/`Revert` | **З** |
| `d6701083`…`3e25909b` (deps) | см. §5, шаг U1-20 про зависимости |

---

## §3. Конфликтные зоны (с нашими фичами и с удалённым чисткой)

Масштаб расхождения по нашим рабочим каталогам (`git diff --stat clean-core upstream/master`,
знак «−» = файл есть только у нас):

| Зона | Объём | Почему конфликтно |
|---|---|---|
| `core/CoreConfigManager.kt` | +1326 | Наш файл — слим-ядро; upstream-логика размазана по его же монолиту |
| `core/CoreOutboundBuilder.kt` | +857 | У нас разбит на `CoreOutboundProtocolBuilder/TlsBuilder/TransportBuilder` (их у upstream нет) |
| `core/CoreServiceManager.kt` | +434 | Наши `CoreDirectSocks.kt` (T1), `CoreProcessFinder.kt`, `CoreServiceReceiver.kt` upstream не знает |
| `core/CoreConfigCustomBuilder/DnsBuilder/DomainResolver/InboundBuilder.kt`, `CoreDelayTester.kt` | −70…−126 | Наши файлы; апстрим-правки в них **не переносятся копипастой** — только по смыслу |
| `handler/AngConfigManager.kt` | +670 | Наш поделён на `AngConfigBatchImporter`, `AngConfigShareManager`, `AngSubscriptionUpdater`, `OrphanProfileCleaner` |
| `handler/MmkvManager.kt` | +1080 | У нас добавлены `MmkvSettingsStorage`/`MmkvSubscriptionStorage`, Gist-ключи; права `settings`/подписки свои |
| `handler/SettingsManager.kt` | +565 | **Здесь же `getSocksPort()`/`refreshRuntimeSocksPort()` (T1, диспетчер 10808)** и DNS-геттеры |
| `dto/V2rayConfig.kt` | +386 | Общая точка для всех DTO-шагов; каждое поле — ручной merge |
| `dto/V2rayRoutingConfig.kt`, `dto/V2rayStreamSettings.kt`, `dto/V2rayInboundConfig.kt` | −63/−186/−33 | Наши версии отличаются (T3 балансиры опираются на `V2rayRoutingConfig.balancerTag`) |
| `dto/entities/ProfileItem/SubscriptionItem` | 43/44 | У нас `smartPoolTolerance`, `smartPoolRuleId`, `mimicry`, авто-группы — **не затирать** |
| `dto/entities/AutoGroupRule.kt`, `dto/gist/*` | −33/−17/−10/−8 | Только наши (Gist-интеграция, авто-группы) |
| `service/CoreVpnService.kt` | +169 | Наш VPN-вход; upstream правит его вместе с `CoreRootService`/`ProcessService` (у нас их нет) |
| `service/QSTileService.kt`, `QuickTileResolver.kt`, `QuickTileAutoUpdatePolicy.kt`, `VpnBuilderHelper.kt` | −109/−152/−63/−66 | Только наши (P5/P6-порт, VPN-билдер) |
| `ui/**` | 173 файла, +19026 | У upstream `ui/mobile/**`, `ui/tv/**`, `vm/**`; у нас `ui/main`, `ui/server`, `ui/settings`, `ui/subscription`, `ui/base`, `ui/compose`. Автоматический merge невозможен |
| `res/values*/strings.xml` | +384 | Конфликт на каждом ключе: добавлять свои строки **в конец** блока, ru-строки — парой |
| `build.gradle.kts` | 148 строк | У них `androidx.tv-material`, TV-конфигурации |
| `proguard-rules.pro`, `settings.gradle.kts` | 0 | Совпадают — трогать не нужно |
| `smartpool/**`, `contracts/**` | — | **Только наши**: upstream про SmartPool/Gist/паки роутинга не знает, пересечений нет |
| `AndroidManifest.xml` | большой | У них `QUERY_ALL_PACKAGES`, `ui.mobile.*`, LEANBACK; у нас Nearby-разрешения, `ui.main.MainActivity` |

Пересечения с нашими фичами (проверять при переносе):

- **T1 (10807)**: `756eb85a` «Persist the dynamic SOCKS port» правит ровно `getSocksPort()` —
  если брать, то только убедившись, что `DISPATCHER_PORT = 10808` не меняется, а 10807
  (`CoreDirectSocks`/inbound 10807) остаётся отдельным портом. Рекомендация: **не брать** в рамках
  U1 (наша T1-реализация уже стабильна, апстрим-правка — про случайный порт динамического socks).
- **T3 (паки роутинга балансеров)**: `eb148230` добавляет значения в `BalancerStrategyType` — сверить
  сигнатуру/значения с `smartpool/BalancerRoutingExtractor.kt` и `SmartPoolConfigBuilder.kt`;
  правила из паков не должны перебиваться новыми `routing.rules` из DNS-пакета (вставлять DNS-правила
  в начало списка так же, как сейчас — `add(0, …)` — и покрыть тестом порядка правил).
- **T4 (счётчики/`/sweep`/телеметрия/дедуп)**: `smartpool/**` не трогаем вообще; правки
  `SettingsManager.parseDnsServers`/`getDomesticDnsServers` не должны менять формат `PREF_DNS_*`.
- **SP-1/F4**: `AngSubscriptionUpdater` и `ProfileReplacement` — наши; upstream-правки подписок
  переносить только поведенчески, с прогоном тестов SP-1/F4.

---

## §4. Сабмодули

### 4.1. `AndroidLibXrayLite` — **обновлять** (рекомендуется, P0-инфра)

`ea96a7f` (v26.9.30) → `00e805b` (2026-12-23), **15 коммитов**:

| Коммит | Что |
|---|---|
| `0a02333`, `1be1e62`, `76a6e21`, `be55727`, `2ffe5f7`, `b5a3770` | Пять обновлений xray-core: **v26.10.10 → v26.10.17 → v26.10.21 → v26.10.29 → v26.10.31 → v26.11.9** |
| `1f3e2c5` (#209) | Утечка памяти в `doStartLoop` при ошибке старта (вызывается `doShutdown()`) |
| `b80e254` (#213) | Валидация и ограничение TLS/QUIC certificate-probe (таймауты, длина host, `certProbeHost`) |
| `e23aca4` (#210) | CVE zstd `CVE-2026-116591` + обновление Go-зависимостей |
| `d676eb8` (#211) | **GO-2026-6278** + обновление Go-зависимостей |
| `98da831` (#217) | Документация сборки Android + hardening загрузки geo |
| `00cddce` (#215) | Гонки в Android-колбэках process/asset (`atomic.Pointer`, `mobileAssetsEnabled`) |
| `7a02090` (#212) | **Дедлоки старт/стоп и гонки в traffic stats** (переписан `CoreController`: `mu`/`instance`/`stats`/`probeContext`/`probes`/`notifying`) |
| `2588aa7` (#214) | Таймаут HTTP-probe и **отмена активных probe при остановке ядра** |
| `00e805b` | «Update Xray core and stats integration» — финальная связка нового ядра + `corestats` |

**Контракт Java-API (пакет `libv2ray`)**: то, что мы зовём, сохраняется —
`Libv2ray.initCoreEnv(assetPath, deviceId)`, `Libv2ray.checkVersionX()`,
`Libv2ray.measureOutboundDelay(config, testUrl)`, `Libv2ray.newCoreController(handler)`,
`Libv2ray.reconcileBrowserDialer(dialerAddr)`, `CoreController.registerProcessFinder`,
`startLoop(config, tunFd)`, `stopLoop()`, `isRunning`, `queryAllOutboundTrafficStats()`.
Добавлено: `CoreController.GetCallbackHandler()`, `SetCallbackHandler`, `GetIsRunning()`,
`SetIsRunning(bool)` (no-op — оставлен для совместимости); `StartLoop` теперь возвращает `error`
(в Java — исключение/`String`-сигнатура gomobile; **проверить при сборке**,
`CoreServiceManager.kt:98` вызывает `coreController.startLoop(result.content, tunFd)` и ожидает
совместимую сигнатуру). Внутри — `startCore(...)`/`newProbeInstance(...)`.

**Важно для нас**: наш `CoreNativeManager`/`CoreServiceManager` (`core/CoreNativeManager.kt:8-94`,
`core/CoreServiceManager.kt:37-165`) работают с `CoreController` **в процессе** (не как отдельный
процесс), а SmartPool гоняет пробы через `Libv2ray.measureOutboundDelay`/`CoreDelayTester` — правки
#212/#214 (дедлоки и отмена probe при остановке) прямо про наш сценарий «останов ядра при активных
замерах» (T4/SP-1). `libv2ray_utils.go` и `libv2ray_certSha256.go` переписаны: probe теперь
`context.Context`-aware.

**Риски**: `make core` ~14 мин (Go-модули через `HTTPS_PROXY=socks5h://127.0.0.1:4007`,
GOPROXY `goproxy.cn`); AAR сейчас 52.1 МБ — размер может вырасти; ABI 4 шт.
(`armeabi-v7a & arm64-v8a & x86 & x86_64`), `useLegacyPackaging`/`extractNativeLibs` — не менять;
после `make deploy` обязательна `assembleFdroidDebug` + прогон на устройстве (T3/T4-приёмка ловит
«ядро новое, поведение другое»). Вердикт: **да, обновлять до `00e805b`** — но отдельным шагом
(U1-4), с прогоном полного UNIT и прогоном на `ca8fcf7`.

### 4.2. `hev-socks5-tunnel` — **обновлять** (рекомендуется, отдельный шаг U1-12)

Наш `d9dca26` = **2.18.0**; 2dust использует **2.21.0** (`17c3cb8f`, до того `9d580255` 2.20.0,
`0f961c54` 2.19.3, `552cc242` 2.19.1). В `heiher/hev-socks5-tunnel` есть теги 2.19.0, 2.19.1,
2.19.2, 2.19.3, 2.20.0, 2.21.0 (коммиты между 2.18.0 и 2.21.0 не разбирал — отдельный шаг, нужен
`git fetch` тегов + `git log 2.18.0..2.21.0`).

**Риски**: изменившиеся опции конфига HEV, которые пишет наш `service/TProxyService.kt` и
`VpnBuilderHelper.kt`; `make tunnel` (~3 мин, NDK); тот же `Android.mk`-контур; 4 ABI.
Вердикт: **обновлять после AndroidLibXrayLite** (или вместе), проверив `hevc.conf`/ключи конфига и
T1 (10807 не должен ломаться).

---

## §5. План этапа 2 (U1-1 … U1-21)

Оценки: S — до 20 мин работы агента, M — 20–60 мин, L — >1 ч (дробить).

### P0 — безопасность, краши, совместимость

| # | Файл(ы), что сделать | Тест | Риск | Оценка |
|---|---|---|---|---|
| **U1-1** | `util/HttpUtil.kt`: порт `96333136` — считать origin один раз, применять `requestHeaders` и `Proxy-Authorization` только при совпадении scheme+host+port, запрет HTTPS→HTTP, `toHttpUrlOrNull()` вместо строкового `resolveLocation`, не логировать значение заголовка; + `c2247269` — отбраковывать некорректный URL до `Request.Builder`. Выделить чистый хелпер `isSameOrigin(a: HttpUrl, b: HttpUrl)` | новый `util/HttpRedirectGuardTest` (JUnit5, без сети, на OkHttp `HttpUrl`) + гон всего UNIT (`testFdroidDebugUnitTest`) | средний (сеть подписок) | M |
| **U1-2** | `core/CoreOutboundBuilder.kt` / `CoreOutboundProtocolBuilder.kt`: `5cb002f6` — пустой `remoteDNS` WireGuard не должен ронять конфиг (проверить `WireGuardBean()` в `peers`, дефолт); `570`-тест на пустые строки | новый `CoreOutboundWireguardEmptyDnsTest` | низкий | S |
| **U1-3** | `handler/SettingsManager.kt:77-91`: `1379905a` — `parseDnsServers` с `trim()` (вынести `internal fun`), переиспользовать в трёх геттерах | `handler/DnsServerListTest` (по образцу апстрима) | низкий | S |
| **U1-4** | Сабмодуль: `git -C AndroidLibXrayLite checkout 00e805b` (обновить pointer), `make core` → `make deploy`, `assembleFdroidDebug`; проверить сигнатуру `startLoop` и что `CoreNativeManager` компилируется без правок | сборка `BUILD SUCCESSFUL`, полный UNIT, установка на `ca8fcf7` | **высокий по времени** (14 мин сборка ядра + 9 мин APK) | L |

### P1 — функциональность

| # | Файл(ы), что сделать | Тест | Риск | Оценка |
|---|---|---|---|---|
| **U1-5** | `dto/V2rayConfig.kt`: порт `0969f2ad` (поля `method`, `rawSettings`, `xdriveSettings`, `addressPortStrategy`, `rejectUnknownSni`, `curvePreferences`, `echSockopt`, `useSystemCA`, `XdriveSettingsBean`) + `b925a50a` (`FreedomFirewallBean`); в `core/CoreConfigManager.kt` — `block`-аутбаунд как `freedom` + `firewall` (у нас `TAG_BLOCKED`, `blackhole` не использовать) | тест сериализации DTO (`V2rayConfig` → JSON) + тест, что конфиг блокировки содержит `firewall` | низкий/средний | M |
| **U1-6** | DNS-пакет `5fa043e9`/`ef06bac9`/`35f5c4e5` в `core/CoreConfigDnsBuilder.kt` + `core/CoreConfigContextBuilder.kt` (`routingRegion` по последним двум ruleset `geoip:`/`geosite:`), `PREF_DNS_VALIDATE_REGION`/`PREF_DNS_SERVE_STALE`/`PREF_DNS_PARALLEL_QUERY` в `AppConfig.kt`, строки в `values/strings.xml` + `values-ru/strings.xml` (2 ключа×2 локали); **без** policy-group-части | новый `CoreConfigDnsRegionTest` (region из ruleset, выкл. валидации, `serveStale`, порядок правил `add(0,…)`) | средний (правила роутинга — пересмотреть T3-паки) | L (дробить на 2 куска) |
| **U1-7** | Per-app/DNS-политика: `8bc76fc4` (не добавлять process-правила при пустом UID-списке), `200225f7` (app-specific исключения не попадают в глобальный DNS/LAN) — в наш `CoreVpnService`/`CoreConfigManager` | `CoreConfigProcessRuleTest` (порт апстрима) | средний | M |
| **U1-8** | Hysteria2: `7179f083` дефолтный порт в `fmt/Hysteria2Fmt.kt`; `ae441e51`+`278d6ec7` gecko obfs (`ProfileItem`, `Hysteria2Fmt`, `CoreOutboundBuilder`, DTO); `07d95c11`/`33737a3b`/`fe332510` cert-pin/SNI (`CertificateFingerprintManager`, тесты апстрима `Hysteria2FmtTest`) | `Hysteria2FmtTest` + `CertificateFingerprint` тесты | низкий | M |
| **U1-9** | `fmt/V2rayNFmt.kt`: `4c76cc53` split query на первом `=`; `141059d9` — только если у нас есть proxy-chain поля в `V2rayNShareItem.kt` (сверить) | `V2rayNFmtTest` | низкий | S |
| **U1-10** | Обновление patch-зависимостей `V2rayNG/gradle/libs.versions.toml`: okhttp 5.5.1, gson 2.15.0, zxing core 3.6.0, coil 3.7.0, coreKtx 1.20.0, activity 1.13.1, lifecycle 2.11.1, mockito 5.25.0 (**без** Kotlin/AGP/Compose BOM/tv-material) | `assembleFdroidDebug` + UNIT + lint | средний (Compose-линт) | M |
| **U1-11** | `handler/SubscriptionInfoParser.kt` (новый, +121) + `dto/entities/SubscriptionUsageInfo.kt` — парсинг `Subscription-Userinfo`/заголовков подписки (нужно и для `b8d13bf5`) | юнит-тест парсера (фикстуры заголовков) | низкий | M |

### P2 — функциональность и косметика

| # | Что | Оценка |
|---|---|---|
| **U1-12** | `hev-socks5-tunnel` 2.18.0 → 2.21.0 (`git fetch` тегов, `git log 2.18.0..2.21.0`, сверка конфига с `TProxyService`/`VpnBuilderHelper`), `make tunnel`, `make deploy` | L |
| **U1-13** | Mux (`679d634b`): `ProfileItem`, `V2rayConfig`, `CoreOutboundBuilder`, `V2rayNShareItem`, `AppConfig`; UI — поля в `ui/server/ServerCommonFields.kt`/`ServerUiState.kt` (не `SettingsActivity`-свитч) | L |
| **U1-14** | xdrive (`9a60ca10`), MASQUE (`b17fd69d`), custom outbound (`1b45020c`) — по одному шагу: DTO+`fmt`+`CoreOutboundBuilder`+`enums`+тест; экраны — Compose | L/L/M |
| **U1-15** | `e10fafe6` udphop fix + `3a2af091` глобальный интервал port-hopping (`SettingsManager`/`AppConfig`/строки) | M |
| **U1-16** | Подписки: `1d28f586`, `10a9843d`, `a947749b`, `4395e2d1`, `4d4cb71a`, `15811812`, `bb59a71c`, `30431ec2` — по поведению в `ui/main/*`, `ui/subscription/*` | M–L |
| **U1-17** | `71631de1` (уникальные ID правил), `43c8b43e` (импорт ruleset по URL), `a2f558da` (ошибки импорта правил/пресетов), `56897a6c`/`4c122425`/`1e5c694e`/`5356020c` (geo-ассеты) | M |
| **U1-18** | WireGuard: `ffc96144` фичи нового ядра; подсказки `e75dd93e`/`fc926f52` (локали) | M |
| **U1-19** | Мелкие фиксы редакторов: `9ec203cb`, `9e09f9bd`, `d4c3c796`, `8b4e966a`, `9c71c260`, `acd876d0` (тесты base64) | M |
| **U1-20** | (опционально, рискованно) Kotlin 2.5.0 + AGP 9.5.3 + Gradle 9.9.4 + Compose BOM 2026.12.00 + `115f35f0` (подготовка к AGP 10) | L |
| **U1-21** | `c4d3edd5` (Language enum → опции UI) — только если нужно расширить языки; `1aa63296` — удалить `GEMINI.md`/`CLAUDE.md` (у нас 4 файла, на код не влияет); `16268645` — guard «AAR ↔ версия сабмодуля» в `Makefile` | S |

Порядок для этапа 2: **U1-1 → U1-2 → U1-3 → U1-4 → U1-5 → U1-6 → U1-7 → U1-8 → U1-9 → U1-10 →
U1-11 → (P2 по желанию)**. Каждый кусок — отдельный `BUILD SUCCESSFUL` + полный UNIT.

---

## §6. Что НЕ берём и почему

1. **Android TV UI** — `ui/tv/**` (~130 файлов), `androidx.tv-material`, `c84896f7`, `db8eebb7`,
   `93f2d225`, `0e757b55`, `8ac254ad`, `07b7cf59`, `33a36959`, `2ca7da8c`, `d0c7d9b4`, `40c85cc9`,
   `86338171`, `387da8c2`, `1d28f586`-TV-часть, `d1aca641` и прочие «TV UI Batch 1–8». Отдельный
   контур (D-pad), новая зависимость, наш UI — Compose-телефон.
2. **Рефакторинг пакетов** `ui/mobile/**`, `vm/**`, `409ce5c1`, `e0df2645`, `66e00376`, `71261914`,
   `f94622ac`, `38efb0b3`, `4c120d7d`.
3. **Всё с `POLICYGROUP`/`policyGroup`** (запрещено чисткой; приёмка грепает):
   `handlePolicyGroupResolvedOutbound`, `resolveFallbackOutbounds`, `6fe3893b`, `b6ef9be4`,
   policy-часть `eb148230`, `5fa043e9`-часть `collectRoutingDomainRulesForDns` (политики),
   policy-часть в `AngConfigManager`/`MmkvManager`.
4. **Root-режим** — `root/**`, `CoreRootService.kt`, `ProcessService.kt`, `c5b59512`, `4c9c9afd`,
   `1828b827`, `5f7031fa`, `d999b932` (у нас нет root-контура).
5. **`res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеры, `V2RayVpnService`,
   `V2rayConfigManager`, `V2RayServiceManager`, `DIAG`, `VpnService.protect()`** — ничего из этого
   апстрим-перенос не должен вернуть; приёмка грепает все изменённые файлы.
6. **Компоненты Compose-экранов апстрима, завязанные на их ViewModel-пакеты** — переносим
   поведение, не файлы.
7. **Косметика UI** (`4a1510eb`, `4a17f084`, `89f0f3a1`, `cc074f0b`, `eedb287c`, `591cc251`,
   `adabaa84`) — не входит в «важное»; отдельные задачи, если владелец захочет.
8. **Переводы** (12 PR) и **CI-workflow** апстрима — не переносим (кроме идеи guard'а из
   `16268645`, см. U1-21).
9. **WebDAV/бэкап** (`WebDavManager`, `WebDavConfig`) и **проверка обновлений GitHub**
   (`UpdateCheckerManager`) — крупные отдельные фичи, не U1.
10. **`756eb85a`** (persist dynamic SOCKS port) — пересекается с T1/10808, не берём без отдельного
    решения.

---

## §7. Риски и инварианты (что должно остаться неизменным)

Инварианты, которые этап 2/3 обязаны перепроверить после каждого куска:

- **SP-1** (SmartPool: hot/warm/standby/stash/cold, рекрутер, балансировщик, диспетчер 10808,
  статус 29998, порты 30001+) и **F4** — без изменений.
- **T1**: локальный SOCKS-выход `127.0.0.1:10807` (freedom-outbound, только в VPN-режиме);
  порты 10808/10809/29998/30001+ не задеты.
- **T2** (полная приёмка SmartPool) и **T3** (паки роутинга балансеров, мультивыбор в
  настройках SmartPool-группы).
- **T4**: счётчики probe, полный `/sweep`, телеметрия парсера, `transport` в ключе дедупа.
- **Тесты:** базовое состояние после T4 — **80 наборов / 437 тестов / 0 failures / 0 errors /
  1 skipped** (skip — `SmartSubOnlineIntegrationTest`); **линт: 0 errors / 296 warnings**.
  Любой шаг U1 не должен ухудшать эти числа; новые наборы — только добавлять.
- Ядро не пересобирается `assembleDebug`: после U1-4/U1-12 обязательны `make core`/`make tunnel`/
  `make deploy`.
- Один Gradle в чек-ауте за раз (идёт параллельная приёмка T4).

---

## §8. Чек-лист этапа 3 (приёмка на устройстве `ca8fcf7`)

1. `git diff` изменённых файлов: грепы
   `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
   → **0**; `\.protect\(` → **0**; `res/layout/*.xml` в дереве отсутствуют.
2. Полная сборка: `make core` (если менялись сабмодули), `make tunnel` (если менялся hev),
   `make deploy`, затем `assembleFdroidDebug` → `BUILD SUCCESSFUL`; проверить, что в
   `V2rayNG/app/libs` лежит свежий `libv2ray.aar` (дата/размер) и `.so` во всех 4 ABI.
3. Полный UNIT `--rerun-tasks --no-build-cache` → числа из XML: **≥ 437 тестов**, 0 failures,
   0 errors, ≤1 skipped; число наборов ≥ 80.
4. `lintFdroidDebug` → **0 errors** (warnings не выросли существенно относительно 296).
5. Установка на `ca8fcf7`: `adb install -r` APK этапа (debug `com.v2ray.ang.fdroid`).
6. В приложении на подписке `import sub`: подключение, трафик идёт, работает **не только лидер**
   (проверить ≥2–3 нод/пула).
7. **U1-1**: подписка с редиректом — заголовки не утекают на чужой origin (лог/прокси), HTTPS→HTTP
   редирект отклоняется.
8. **U1-4/U1-12**: ядро стартует, `checkVersionX`, туннель поднят, прогон SP-1 (категории пула,
   `/status` 29998), рекрутер/балансировщик работают.
9. **U1-6** (если перенесён DNS-пакет): DNS-резолв идёт (сайты открываются, `fakedns` не ломает),
   переключение `PREF_DNS_VALIDATE_REGION`/`serveStale`/`parallel` меняет конфиг (`/status`/лог).
10. **U1-8** (если перенесён): Hysteria2-нода с gecko/без порта коннектится; cert-pin запрос
    возвращает SHA-256.
11. **T1**: `curl --socks5 127.0.0.1:10807 https://www.gstatic.com/generate_204` → 204 при
    включённом VPN; 10808/29998/30001+ живы.
12. **T3**: паки роутинга балансеров применяются (мультивыбор в настройках SmartPool-группы).
13. **T4**: счётчики probe растут, `/sweep` отвечает, дедуп учитывает транспорт.
14. Регресс-прогон SP-1/F4: смена подписок/групп, авто-группы, Quick Tile, Nearby-экран открываются
    без крашей (logcat `AndroidRuntime` пуст).

---

## §9. Открытые вопросы (рекомендации оркестратору, чтобы решить без владельца)

1. **Объём U1 на этап 2.** 214 коммитов не перенести за один цикл. Рекомендация: **P0 + P1**
   (U1-1…U1-11) как задача U1, P2 — отдельными задачами (U2, U3, …) по одной теме. Иначе этап 2
   растянется на дни.
2. **Обновление ядра (`U1-4`)**: делать **первым** (до кодовых переносов) или **последним**?
   Рекомендация: **первым** — тогда все переносы проверяются на новом ядре, и не придётся
   пересобирать дважды. Но `make core` ~14 мин + `assembleDebug` ~9 мин — стоит отдельного «куска».
3. **Kotlin 2.5.0 / AGP 9.5.3 / Compose BOM 2026.12.00** (U1-20) — брать или нет? Рекомендация:
   **отложить** (риск для линта/Compose API и 9-минутных сборок), взять только patch-версии (U1-10).
4. **`756eb85a` (dynamic SOCKS port)** — брать? Рекомендация: **не брать** (конфликт с T1/10808).
5. **`SubscriptionInfoParser` + инфо-бокс подписки (U1-11/U1-16)** — нужно ли владельцу? Если нет
   явного запроса — можно отложить в P2.
6. **Удаление `GEMINI.md`/`CLAUDE.md`** (`1aa63296`) — делает оркестратор (правки доков — его
   зона), не этап 2.
7. **`hev-socks5-tunnel` 2.21.0** — нужен ли отдельный прогон `git log 2.18.0..2.21.0` перед
   решением? Рекомендация: да, в начале куска U1-12.

---

## §10. Состояние для следующего агента

- **Сделано (этап 1, только чтение):** fetch `2dust/v2rayNG master` → `refs/remotes/upstream/master`
  (`49a17b3d`) и `AndroidLibXrayLite main` → `refs/remotes/upstream/main` (`00e805b`) через
  `socks5h://127.0.0.1:4007`; разобраны 214 коммитов и 15 коммитов сабмодуля; вердикты и план —
  этот отчёт; живое состояние — `docs/state/u1.md`; trace — `tmp-agents/trace-36.md` (не удалять).
  Ветка и рабочее дерево не менялись, коммитов нет, устройство не трогалось.
- **Не сделано (осознанно):** не разбирал построчно коммиты `d4c3c796`, `8b4e966a`, `9c71c260`
  («Fix» без описания) — это работа этапа 2 при переносе; не фетчил теги `hev-socks5-tunnel`
  (нужно для U1-12); не проверял наличие `udphop`/`xdrive`/proxy-chain полей в нашем коде
  (этап 2 сверит при переносе).
- **Где остановился:** отчёт 36 записан, `docs/state/u1.md` создан, worklog удалён.
- **Что осталось проверить оркестратору:** ответить на §9 (объём U1, порядок с U1-4), затем
  запустить этап 2 на кусок U1-1…U1-3 (быстрые P0-правки, S-оценки).

