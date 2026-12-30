# Отчёт 88 — T12, этап 1: разведка «догон 214 коммитов upstream 2dust + полное обновление xray»

Дата: 2026-12-30. Ветка `clean-core`, HEAD `9dbeed40` (дерево чистое), remote `origin` =
`MKSO4KA/v2rayNG`. Только чтение и анализ: код, ресурсы, сабмодули, устройство `ca8fcf7` не
трогались, Gradle/make не запускались, коммитов/веток/пушей нет.

## §1. Задача и источники

**Поручение владельца (дословно, по ходу T12):**

- «субагенты должны посмотреть, какие изменения в репозитории 2dust важные и что нам следует
  перенять (репо обновлялось ~216 раз); и AndroidLibXrayLite тоже, наверное, следует обновить —
  там тоже далеко убежало.»
- «Мы отстаём на 214 коммитов… после реализации пульта… сделали от этой ветки еще ветку и
  попытались там нагнать все 214 коммитов, и еще и xray полностью обновить. И если багов не будет, то
  оставить на моё усмотрение что делать дальше.»
- «сразу запусти T12: новая ветка от clean-core, догон всех 214 коммитов upstream 2dust + полное
  обновление xray, обычным циклом (этап 1 — отчёт 88 → этап 2 — 89 → этап 3 — 90). Учти в T12
  online_sub, частые обновления локальной подписки, наличие ui/tv в upstream и правило не
  восстанавливать запрещённое clean-core. Продолжай автономно до завершения плана.»
- «Пользователь говорит, что он смог получить подписку в группе из онлайн-режима, теперь в группах
  новая подписка online_sub, там нужные профили мимикрии и т.д. Теперь её можно автообновлять и т.д.
  и тестить тоже хз. Но можно оставить работу и с локальной хз, только учитывать, что локальный типа
  сервер, там тоже надо обновлять ноды по подписке, там многие ноды обновляются очень часто, типа
  раз в 10-20 минут.»

**Что это значит для T12 (и чем T12 отличается от U1):** U1 (отчёты 36, 41–43, 44/46) брал из
upstream *выборочно* — только P0+P1 (`U1-1…U1-10`). T12 — это **полный догон** рабочего дерева до
`upstream/master` (214 коммитов, `up 2.3.11 … up 2.4.9`), т.е. перенос всей функциональности,
фиксов, рефакторингов и UI-слоя, **кроме** запрещённого clean-core и кроме того, что конфликтует с
нашими контурами (SmartPool/SP-1/F4, T1–T11, U1). Плюс отдельная часть — «полное обновление xray».

**Источники (файлы):**

| Что | Файл |
|---|---|
| Рекон U1 (P0/P1/P2, конфликтные зоны, что не берём) | `docs/reports/36-u1-upstream-recon.md` |
| Что фактически перенесено в U1 | `docs/reports/41-u1-upstream-fix.md`, `42-…-b.md`, `43-…-c.md`, `44-u1-acceptance.md`, `45/46` |
| Состояние U1 (финальные числа) | `docs/state/u1.md` (255 строк) |
| Состояние T11 (D-pad, HomeScreen, флейвор `tv`) | `docs/state/t11.md`, `docs/reports/73…87` |
| Инварианты T1–T10 | `docs/state/t1.md … t10.md`, `docs/state/backlog.md` |
| Список 214 коммитов (рабочий дамп) | `tmp-agents/t12-upstream-214.txt` |
| Дамп `git diff --name-status clean-core upstream/master` | `tmp-agents/t12-diff-ns.txt` |

## §2. Факты о репозиториях (проверено 2026-12-30, сеть напрямую, без прокси)

### 2.1. `2dust/v2rayNG`

| Показатель | Значение |
|---|---|
| `git fetch https://github.com/2dust/v2rayNG.git master:refs/remotes/upstream/master` | успешно (подтянулись все теги, `1.10.0 … 2.4.9`) |
| `upstream/master` | **`49a17b3da81381fd7e22a23617f71a6bb4988831`** — «up 2.4.9», 2026-12-25 10:06:51 +0800 |
| `clean-core` HEAD | `9dbeed40d9338725517609308c92be0df80da452` («T11 closed (WARN accepted)…», 2026-12-30) |
| `git rev-list --count clean-core..upstream/master` | **214** (совпадает с числом из поручения) |
| `git rev-list --count upstream/master..clean-core` | **94** (наши коммиты T1–T11, U1) |
| merge-base | `a4dd3d08de80958701247b00a8a979131192d1b4` — «up 2.3.10», 2026-10-01 17:00:28 +0800 |
| Всего refs upstream | один: `refs/remotes/upstream/master` |
| Свежесть | SHA тот же, что был в U1 (отчёт 36) → **новых коммитов после 2026-12-25 нет**, «214» — актуальное число |

Т.е. апстрим не двигался с 25 декабря: догон = 214 коммитов от `a4dd3d08` (up 2.3.10) до `49a17b3d`
(up 2.4.9). Наша версия в `V2rayNG/app/build.gradle.kts:16-17` — `versionCode 750`,
`versionName "2.3.10"`; у апстрима — `769` / `2.4.9`.

### 2.2. `AndroidLibXrayLite` — **уже самый свежий, обновлять нечего**

| Показатель | Значение |
|---|---|
| Наш указатель сабмодуля | `00e805b705cbdb1bd935450e62bdf56558241e3c`, `git describe` = **`v26.12.22`**, дата коммита 2026-12-23 10:45:32 +0800 «Update Xray core and stats integration» |
| `git ls-remote …/AndroidLibXrayLite.git` | `HEAD` = `refs/heads/main` = **`00e805b…`** (совпадает с нашим), `refs/tags/v26.12.22` = `00e805b…` |
| Последний тег | `v26.12.22` (= наш указатель); до него `v26.12.11` (`2588aa7d`), `v26.12.2` (`00cddceb`) |
| Локальное состояние сабмодуля | `git status --short` пусто, ветка detached на `00e805b` |
| Версия xray-core в `AndroidLibXrayLite/go.mod` | `github.com/xtls/xray-core v1.260327.1-0.20261222153708-cb0b20ee851d` (go 1.27) |

**Внимание — расхождение с записями U1.** В `docs/state/u1.md` и в поручении фигурирует «xray-core
v26.11.9». Это **устаревшая запись**: `v26.11.9` было в предыдущем коммите сабмодуля (`b5a3770`,
2026-11-10), а сам `00e805b` (2026-12-23) поднял ядро до **`cb0b20ee851d`**. Проверено по факту в
собранном AAR (`V2rayNG/app/libs/libv2ray.aar`, 55 085 098 Б, 2026-12-28 07:08:33): строка
`github.com/xtls/xray-core\tv1.260327.1-0.20261222153708-cb0b20ee851d` найдена в
`jni/arm64-v8a/libgojni.so` (35 702 176 Б). Значит **в приложении на устройстве уже работает
xray-core v26.12.22**, а не v26.11.9. В отчётах 41–44 и в state это надо поправить (в этапе 2 —
одной строкой, и в приёмке 90 проверять `checkVersionX`).

### 2.3. `XTLS/Xray-core` (само ядро)

| Показатель | Значение |
|---|---|
| Последний релиз (GitHub API `/releases/latest`) | **`v26.12.22`** (published 2026-12-22 15:39:31Z), тег = `cb0b20ee851d7fd68a903756b0c6ae3cd6486349` |
| `refs/heads/main` | `d58322b5b82d05acbc155253b4a953b565caafda` (2026-12-30 06:28:47Z) — «WireGuard, MASQUE outbounds: Fix UDP response source address after sniffing (#7823)», 11+/3−, тега нет |
| Теги рядом | `v26.11.9` = `676eaf66f8f5…`, `v26.12.2`/`v26.12.11`/`v26.12.22` |
| Что в нашем AAR | `cb0b20ee851d` = **`v26.12.22`** (последний релиз) |

Вывод: «полное обновление xray» **уже выполнено** в U1-4 (фактически до v26.12.22). Единственное,
что новее, — один нетегированный коммит `main` (`d58322b5`, фикс адреса источника UDP-ответа для
WireGuard/MASQUE после sniffing) — он требует правки `go.mod` **сабмодуля** (расхождение с 2dust) и
пересборки `make core` (~14–17 мин). Рекомендация — **не тянуть** его в T12 (см. §5, Q-4).

### 2.4. `hev-socks5-tunnel` — отстаём, но это не xray-core

| Показатель | Значение |
|---|---|
| Наш указатель | `d9dca26c7ad0e494492244f0309e80ee583e739e` = **2.18.0** |
| Теги upstream (`heiher/hev-socks5-tunnel`) | … `2.18.0`, `2.19.0`, `2.19.1`, `2.19.2`, `2.19.3`, `2.20.0`, **`2.21.0`** |
| Что использует 2dust | `2.21.0` (`17c3cb8f`, 2026-12-15; до него `9d580255` 2.20.0, `0f961c54` 2.19.3; `552cc242` 2.19.1 был откатан `1b78a510`) |

Обновление `2.18.0 → 2.21.0` = `U1-12`, оркестратор отложил его в P2 (решение 7 в `docs/state/u1.md`).
В T12 — кандидат отдельной задачей (см. §6, T12-10), т.к. тянет `make tunnel` (~3 мин NDK) и сверку
ключей `hevc.conf` с нашим `service/TProxyService.kt`/`VpnBuilderHelper.kt`.

### 2.5. Прочие расхождения, которые важны для сборки

| Что | У нас (`clean-core`) | У upstream (`upstream/master`) |
|---|---|---|
| AGP | `9.4.1` | `9.5.3` (`9.5.0` #6375 → `9.5.2` → `9.5.3`; плюс `115f35f0` «Prepare for AGP 10 migration») |
| Kotlin | `2.4.20` | `2.5.0` (`9875fb1e`) |
| Compose BOM | `2026.09.00` | `2026.12.00` (`25e77a7a`) |
| Gradle wrapper | `9.8.0` | `9.9.4` (`3e25909b`) |
| coil | `3.6.3` | `3.7.0` (`d6701083`) — в U1 откачен: требует `compileSdk 37.1+` |
| `androidx.tv:tv-material` | нет | `1.1.0` (`tvMaterial`) |
| `play-services-nearby` | `19.3.0` (наш Nearby, T-«Nearby») | **удалён** (в апстриме Nearby нет) |
| `compileSdk` | `compileSdk = 37` | блок `compileSdk { … }` (новая DSL AGP 9.5) |
| `versionCode`/`versionName` | `750` / `2.3.10` | `769` / `2.4.9` |
| Флейвор `tv` | есть (`applicationIdSuffix .tv`, `TV_BUILD=true`, `DISTRIBUTION="TV"`) | **нет** (один app, TV-активность в манифесте рядом с телефонной) |
| `kotlin-android` plugin / `kotlin-gradle-plugin` | есть/нет | `kotlin-android` удалён, добавлен `kotlin-gradle-plugin` (в рамках AGP-10 подготовки) |
| Схема versionCode в `build.gradle.kts` | `(100*variant.versionCode + abi) + 5 000 000` (fdroid) | `5_000_000 + 100*base + abi` (fdroid) / `4_000_000 + base` (прочие) — **переписано** |

## §3. Обзор изменений upstream (214 коммитов) и что с ними делать

### 3.1. Группировка 214 коммитов по темам

Счёт по ключевым словам (один коммит может попасть в несколько групп; список — `tmp-agents/t12-upstream-214.txt`):

| Тема | Коммитов | Что внутри (ключевое) |
|---|---|---|
| **TV / D-pad UI** | 20 | `c84896f7` TV UI part 1 (D-pad main screen), `93f2d225`/`db8eebb7`/`71784daf`(revert), **Batch 1–8**: `33a36959`, `07b7cf59`, `8ac254ad`, `0e757b55`, `2ca7da8c`, `d0c7d9b4`, `40c85cc9`, `86338171`; `d1aca641`, `8ed89dd6`, `ff2affcc`, `387da8c2`, `deb7dfa0`, `ded725c3`, `dd335351`; `4c120d7d` (отделение TV от mobile) |
| **Сборка / зависимости / CI** | 38 | AGP 9.5.x, Kotlin 2.5.0, Compose BOM 2026.12.00, Gradle 9.8.1/9.8.2/9.9.2/9.9.3/9.9.4, coil 3.7.0, zxing 3.6.0, activity 1.13.1, core 1.20.0, lifecycle 2.11.1, mockito 5.25.0, gson 2.15.0, okhttp 5.5.1, `115f35f0` AGP-10 prep, `16268645` guard «AAR ↔ сабмодуль», `3e25909b`/`d341c6c0`/`d4720e23`/`3165bcf4`/`143ab036` (wrapper), CI-бампы `actions/*`, `test.yml` + revert |
| **Переводы** | 15 | az, ps, pt-BR, pt-PT, bqi, ru, vi, fa и т.д. (`#6679`, `#6607`, `#6604`, `#6577`, `#6568`, `#6548`, `#6537`, `#6536`, `#6349`, `#6302`, `#6341`, `#6528`, `#6592`…), `36874367`+revert `44a56f56` |
| **Релизы `up 2.x`** | 15 | `e1b73f2f` 2.3.11 … `49a17b3d` 2.4.9 (в каждом — бамп версии + `strings.xml`) |
| **Подписки / импорт v2rayN** | 22 | `1d28f586` (чистка/сортировка после теста), `10a9843d` (расширенные опции обновления), `a947749b` (кнопка обновления у подписки), `4d4cb71a`, `4395e2d1`, `30431ec2`, `15811812`, `bb59a71c`, `b8d13bf5`/`6e9dfe2a`/`591cc251` (инфо-бокс трафика), `d3d4c1ec`/`ecfc3891`/`904c9ace`/`b6f19bbc`/`35976757`/`fe8f0315`/`d3d4c1ec`, `b6ef9be4` (policy groups — **запрещено**), `eb148230` (стратегия балансировки policy-групп) |
| **DNS и маршрутизация** | 11 | `5fa043e9` (крупный DNS-блок), `ef06bac9`, `35f5c4e5`, `8bc76fc4`, `200225f7`, `71631de1`, `43c8b43e`, `a2f558da`, `5356020c`, `58fd1382`, `d4c3c796`/`8b4e966a`/`9c71c260` |
| **Root-режим** | 6 | `c5b59512`, `4c9c9afd`, `1828b827`, `5f7031fa`, `d999b932`, `61c4e40e` — **у нас нет root-контура**, переносить нечего |
| **Ядро/форматы профилей** | ~25 | `679d634b` **Mux**, `9a60ca10` **xdrive**, `b17fd69d` **MASQUE (+WARP)**, `1b45020c` **custom outbound JSON**, `3a2af091` port-hopping interval, `e10fafe6` udphop, `0969f2ad` DTO↔xray, `b925a50a` blackhole→freedom+firewall, `ffc96144` WireGuard, `ae441e51`/`278d6ec7` gecko, `07d95c11`/`fe332510`/`33737a3b` cert-pin, `9ec203cb`, `9e09f9bd`, `8b3145d4`, `141059d9` (proxy-chain списком) |
| **Прочее (WebDAV, update-checker, logcat, backup, QR, asset-менеджер, base64, локализация-Language)** | ~30 | `WebDavManager` (+183) и 4 фикса, `UpdateCheckerManager` (+106), `LogcatActivity`/`CoreTestService`, `ZipUtil`/бэкап, `c4d3edd5` (Language enum → опции), `acd876d0`/`c5d9141f` (Base64), `56897a6c`/`4c122425`/`1e5c694e`/`dedecf31` (geo-ассеты), `0a55a90f` (индикатор загрузки geo) |
| **Сабмодуль `AndroidLibXrayLite`** | 9 | `38c7948d`, `ea08ab06`, `ceafeb07`, `bfb299a4`, `0975991b`, `fa30dc1a`, `c8f373bd`, `58ca4cfe`, `a258ba8b` — все ведут к `00e805b` (у нас уже он) |
| **hev-socks5-tunnel** | 5 | `552cc242` 2.19.1 → revert `1b78a510` → `0f961c54` 2.19.3 → `9d580255` 2.20.0 → `17c3cb8f` 2.21.0 |
| **Рефакторинг UI/ViewModel-пакетов** | 7 | `409ce5c1`, `e0df2645`, `66e00376`, `71261914`, `f94622ac`, `38efb0b3`, `4c120d7d` — `ui/mobile/**`, `vm/**` |

### 3.2. Что уже взято в U1 (U1-1 … U1-10), а что осталось

Взято (детали — `docs/reports/41…43`): `96333136`+`c2247269` (U1-1 `util/HttpUtil.kt`),
`5cb002f6` (U1-2 WireGuard `defaultDns`), `1379905a` (U1-3 `parseDnsServers`), `00e805b` (U1-4
сабмодуль), `0969f2ad`+`b925a50a` (U1-5 DTO + `freedom.firewall`), `5fa043e9`/`ef06bac9`/`35f5c4e5`
(U1-6 DNS-пакет), `8bc76fc4`+`200225f7` (U1-7 per-app/DNS), `7179f083`+`ae441e51`+`fe332510`
(U1-8 Hysteria2 gecko/cert-pin), `4c76cc53` (U1-9 `FmtBase.getQueryParam`, `split("=", limit=2)`),
patch-версии `libs.versions.toml` (U1-10).

**Осталось (это и есть тело T12):**

1. **UI-слой upstream целиком** — `ui/mobile/**` (27 файлов) + `vm/**` (18) + `ui/tv/**` (59) +
   `ui/shortcut/**` (5) + `ui/TranslatorsActivity.kt`; на месте — наш `ui/main`, `ui/server`,
   `ui/settings`, `ui/subscription`, `ui/compose`, `ui/base`. Сюда же все правки поведения UI:
   инфо-бокс подписки, опции обновления подписки, кнопка обновления у подписки, «продолжение после
   пересоздания активности» (`8b3145d4`, `bef99868`, `69437bf4`, `a6f3ec05`, `a5e0be0c`, `2f0eff6c`,
   `a31bb97d`, `f5a0ce6f`, `e6112dec`, `58fd1382`), редакторы, `Menu`/`AppNotification` и т.д.
2. **Новые фичи профилей**: Mux (`679d634b`), xdrive (`9a60ca10`), MASQUE+WARP (`b17fd69d`),
   custom outbound JSON (`1b45020c`), WireGuard-фичи (`ffc96144`), port-hopping interval
   (`3a2af091`), udphop (`e10fafe6`), Mux-строки/переводы.
3. **Подписки**: `SubscriptionInfoParser`/`SubscriptionUsageInfo`, `b8d13bf5`/`6e9dfe2a`/`591cc251`,
   `1d28f586`, `10a9843d`, `a947749b`, `4d4cb71a`, `4395e2d1`, `30431ec2`, `15811812`, `bb59a71c`,
   `d3d4c1ec`, `ecfc3891`, `904c9ace`, `b6f19bbc`, `35976757`, `fe8f0315`, `fe8f0315`.
4. **Новые модули/классы**: `root/**` (5), `service/CoreRootService.kt`, `service/ProcessService.kt`,
   `handler/WebDavManager.kt`, `handler/UpdateCheckerManager.kt`, `handler/AppNotificationManager.kt`,
   `util/ZipUtil.kt`, `util/AppManagerUtil.kt`, `util/AppIconFetcher.kt`, `util/PackageUidResolver.kt`,
   `util/Base64Util.kt`, `dto/entities/{RulesetItem,SubscriptionUsageInfo,WebDavConfig,ProfileEntry,AssetUrlItem,AssetUrlCache}.kt`,
   `dto/{CheckUpdateResult,GitHubRelease,TranslatorsCredit}.kt`, `enums/{BalancerStrategyType,RoutingType}.kt`,
   `fmt/{CustomOutboundFmt,MasqueFmt}.kt`, `receiver/{TaskerReceiver,WidgetProvider}.kt`,
   `ui/shortcut/**`, `res/xml/{app_widget_provider,shortcuts}.xml`, `res/layout/widget_switch.xml`,
   `assets/{custom_routing_*,proxy_package_name,translators.json}`.
5. **Сборка/зависимости**: Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.4, Compose BOM 2026.12.00, coil 3.7.0,
   `androidx.tv:tv-material` 1.1.0, `kotlin-gradle-plugin`, `115f35f0` (AGP-10 prep), `16268645`
   (guard AAR↔сабмодуль), новая схема `versionCode`/имя APK.
6. **hev-socks5-tunnel 2.21.0**, рефакторинг `Language` (`c4d3edd5`), geo-ассеты
   (`56897a6c`, `4c122425`, `1e5c694e`, `dedecf31`, `0a55a90f`), Base64 (`acd876d0`, `c5d9141f`),
   правки DNS/маршрутизации сверх U1 (`71631de1`, `43c8b43e`, `a2f558da`, `5356020c`, `58fd1382`,
   `d4c3c796`, `8b4e966a`, `9c71c260`, `8b3145d4`, `9ec203cb`, `9e09f9bd`), `600bb254` (per-app
   switch → работающему сервису), `16268645`.

### 3.3. Масштаб расхождения (файлы)

`git diff --name-status clean-core upstream/master` — **711 записей**, из них в `V2rayNG/app/src/main`:
**174 A** (есть только у апстрима), **142 D** (есть только у нас), **63 M** (меняли оба),
**10 R** (переименования апстрима). В `V2rayNG/app/src/test`: 30 A, 110 D, 14 M.

**Только у апстрима (174), по каталогам:** `ui/tv/**` — 59 файлов (474 662 Б), `vm/**` — 18,
`ui/mobile/**` — 27 (включая `main/MainActivity.kt`, `settings/SettingsActivity.kt`,
`server/BaseServerActivity.kt`, `SubSettingActivity.kt`), `root/**` — 5, `service/{CoreRootService,ProcessService}.kt` — 2,
`ui/shortcut/**` — 5, `util/**` — 5, `handler/**` — 4, `dto/entities/**` — 6, `dto/**` — 3,
`enums/**` — 2, `fmt/**` — 2, `receiver/**` — 2, `res/drawable*` — 17, **`res/layout/widget_switch.xml` — 1**,
`res/xml/` — 2, `assets/` — 7, локали `values-az/ps/pt-rBR/pt-rPT` — 4.

**Только у нас (142):** `smartpool/**`, `contracts/**`, `ui/main/**` (кроме пересечений), `ui/compose/**`,
`ui/server/**`, `ui/settings/**`, `ui/subscription/**`, `ui/base/**`, `service/{QSTile*,QuickTile*,VpnBuilderHelper,DialerNativeService?,...}`,
`handler/{AngSubscriptionUpdater,AngConfigBatchImporter,AngConfigShareManager,OrphanProfileCleaner,
MmkvSettingsStorage,MmkvSubscriptionStorage,SubscriptionInfoParser?..}`, `core/{CoreDirectSocks,CoreProcessFinder,
CoreServiceReceiver,CoreOutboundProtocolBuilder,CoreOutboundTlsBuilder,CoreOutboundTransportBuilder,
CoreConfigCustomBuilder,CoreConfigDnsBuilder,CoreConfigDomainResolver,CoreConfigInboundBuilder,CoreDelayTester,
CoreNativeManager}.kt`, `ui/main/Nearby*`, `docs/**`, `scripts/ui/**`, тесты T1–T11.

**Меняли оба (63 в src/main + 11 res/assets/manifest) — это и есть конфликтные файлы merge:**
`AngApplication.kt`, `AppConfig.kt`, `core/{CoreConfigContextBuilder,CoreConfigManager,CoreOutboundBuilder,CoreServiceManager,LauncherManager}.kt`,
`dto/{CoreConfigContext,V2rayConfig,V2rayNShareItem,GroupMapItem}.kt`, `dto/entities/{ProfileItem,SubscriptionItem}.kt`,
`enums/{CoreResolvedType,EConfigType,Language,NetworkType}.kt`, `extension/{_Ext,ListExt,StringExt,ToastExt}.kt`,
`fmt/{Hysteria2Fmt,ShadowsocksFmt,SocksFmt,V2rayNFmt,VmessFmt,WireguardFmt}.kt`,
`handler/{AngConfigManager,CertificateFingerprintManager,MmkvManager,NotificationManager,ProfileReplacement,SettingsManager,SubscriptionUpdater}.kt`,
`helper/QRCodeScannerHelper.kt`, `receiver/BootReceiver.kt`, `service/{CoreTestService,CoreVpnService,DialerNativeService,QSTileService,RealPingWorkerService,SubscriptionUpdateService}.kt`,
`ui/UrlSchemeActivity.kt`, `util/{HttpUtil,JsonUtil,LogUtil,QRCodeDecoder,Utils}.kt`,
`AndroidManifest.xml`, `assets/v2ray_config.json`, `assets/v2ray_config_with_tun.json`,
`res/drawable/ic_rounded_corner_{active,inactive}.xml`, `res/values/arrays.xml`, `res/values/strings.xml`,
`res/values-{ru,ar,bn,bqi-rIR,fa,vi,zh-rCN,zh-rTW}/strings.xml`.
Итого конфликтных точек по коду — ~50 файлов, из них ~25 — «монолиты» апстрима
(`CoreConfigManager` +1326, `CoreOutboundBuilder` +857, `CoreServiceManager` +434, `AngConfigManager` +670,
`MmkvManager` +1080, `SettingsManager` +565, `V2rayConfig` +386), где автоматический merge невозможен
в принципе (см. §6 о способе догона).

### 3.4. Запрещённое clean-core в дереве `upstream/master` (грепы по `src/main`)

| Запрет | Что в upstream | Вывод |
|---|---|---|
| `res/layout/*.xml` | **`res/layout/widget_switch.xml`** — единственный | не брать; виджет-переключатель апстрима — вне T12 (наш QuickTile живёт иначе) |
| `*Binding` / ViewBinding | 0 файлов | чисто |
| `RecyclerView` / адаптеры | 0 файлов (в Composable-списках — `LazyColumn`) | чисто |
| `BaseActivity` | нет класса с таким именем; есть **`ui/mobile/server/BaseServerActivity.kt`** (наследник `AppCompatActivity` — это класс-предок экранов-редакторов апстрима, не наш `BaseActivity` из чистки) | файл апстрима можно переносить; но имя-«тёзка» требует, чтобы приёмка грепала `BaseActivity` по **нашим** путям, а не по `Base*` |
| `V2RayVpnService` | 0 | чисто |
| `V2RayServiceManager` | 0 | чисто |
| `V2rayConfigManager` | 1 файл — **только строка лога** `core/CoreOutboundBuilder.kt:714,877` (`LogUtil.w("V2rayConfigManager", …)`) | при переносе `CoreOutboundBuilder` тег заменить (как уже сделано в U1 для `CoreOutboundTransportBuilder.kt:138` → `AppConfig.TAG`) |
| `POLICYGROUP`/`policyGroup` | **12 файлов** (`CoreConfigContextBuilder`, `CoreConfigManager`, `V2rayNShareItem`, `ProfileItem`, `BalancerStrategyType`, `CoreResolvedType`, `EConfigType`, `extension/_Ext.kt`, `fmt/V2rayNFmt.kt`, `handler/MmkvManager.kt`, `ui/mobile/main/MainActivity.kt`, `MainImportMenu.kt`, `ServerGroupActivity.kt`, `ServerProxyChainActivity.kt`, `vm/SubEditViewModel.kt`) | **главный блокер догона**: policy-группы вплетены в `EConfigType`, `_Ext.kt`, `ProfileItem`, `V2rayNShareItem` — эти файлы нельзя брать целиком, только выборочно |
| `DIAG` (подстрока) | 0 файлов `src/main` | чисто |
| `VpnService.protect()` / `.protect(` | 0 | чисто |
| `println(` | 1 файл — `util/LogUtil.kt:59` (`Log.println(priority, tag, message)`), у нас **свой** `LogUtil.kt` (отличается: +11/−44, наши `System.err.println`/`println` в отладочной ветке — строки 90/93) | `util/LogUtil.kt` **не переносить** (наш формат `/log`/T8 и тело файла свои) |
| UI только Compose | upstream `ui/mobile/**` + `ui/tv/**` — Compose | ок, но архитектурно чужое (§4) |

**Чистые (free) кандидаты к прямому переносу — файлы `A`-списка, не задевающие запреты и наши
контуры:** `handler/SubscriptionInfoParser.kt`, `dto/entities/SubscriptionUsageInfo.kt`,
`dto/entities/RulesetItem.kt`, `dto/entities/AssetUrlItem.kt`, `AssetUrlCache.kt`,
`dto/{CheckUpdateResult,GitHubRelease,TranslatorsCredit}.kt`, `enums/RoutingType.kt`,
`enums/BalancerStrategyType.kt` (без policy-части), `fmt/MasqueFmt.kt`, `fmt/CustomOutboundFmt.kt`,
`util/Base64Util.kt`, `util/ZipUtil.kt`, `util/AppManagerUtil.kt`, `util/AppIconFetcher.kt`,
`util/PackageUidResolver.kt`, `handler/WebDavManager.kt`, `handler/UpdateCheckerManager.kt`,
`handler/AppNotificationManager.kt`, `service/ProcessService.kt`,
`dto/entities/{WebDavConfig,ProfileEntry}.kt`, `assets/translators.json`, `assets/proxy_package_name`,
`assets/custom_routing_*`, `res/drawable*/ic_*`, `res/xml/{shortcuts,app_widget_provider}.xml`.

**Требуют адаптации (переписать под наш код/Compose):** вся логика из «монолитов»
(`CoreConfigManager`, `CoreOutboundBuilder`, `AngConfigManager`, `MmkvManager`, `SettingsManager`,
`V2rayConfig`, `V2rayNShareItem`, `ProfileItem`, `EConfigType`, `_Ext.kt`, `V2rayNFmt`, `CoreVpnService`,
`SubscriptionUpdater`, `ProfileReplacement`, `Application`/`MainActivity`-обвязка), все правки UI-поведения
(инфо-бокс, обновление подписки, «пережить пересоздание»), Mux/xdrive/MASQUE/custom-outbound в наших
`core/CoreOutbound*Builder.kt` и наших Compose-формах `ui/server/**`.

**Пропустить (и почему):** `ui/tv/**` + `androidx.tv:tv-material` (см. §4); `vm/**` и `ui/mobile/**`
как *файлы* (рефакторинг пакетов `409ce5c1…` — у нас своя архитектура `ui/main`+`ui/main/MainViewModel`
без `MainContract`-класса из upstream); `root/**`, `CoreRootService.kt`, 6 коммитов root (у нас нет
root-контура); всё с `policyGroup` (`b6ef9be4`, `6fe3893b`, policy-часть `eb148230`/`5fa043e9`,
`resolveFallbackOutbounds`, `handlePolicyGroupResolvedOutbound`); `res/layout/widget_switch.xml` +
`receiver/WidgetProvider.kt` (виджет на Layout); `WebDavManager`/`UpdateCheckerManager` — крупные
отдельные фичи, если оркестратор не решит иначе (Q-5); 15 коммитов переводов — не берём, ru-строки
добавляем точечно; CI-воркфлоу апстрима; `util/LogUtil.kt`.

## §4. `ui/tv/**` upstream против нашего T11

### 4.1. Что у апстрима

- **59 файлов, 474 662 Б** в `ui/tv/**`: `main/{TvMainActivity,TvMainScreen,TvMainProfiles,TvMainTopBar,
  TvMainStatusBar,TvMainDrawer,TvMainDialogs,TvProfileGroup,TvGroupTab}.kt`,
  `compose/{DpadFocus,DpadReorder,TvControls,TvFormInput,TvFormTextField,TvListRowControls,TvMainDialogs,
  TvReorderableItem,TvSearchableOptionsDialog,TvTextField}.kt`, плюс экраны-активности
  `settings/`, `routing/`, `subscription/`, `server/` (редактор outbound), `assets/`, `backup/`,
  `logcat/`, `about/`, `updates/`, `scanner/`, `apppicker/`, `perappproxy/`.
- **`TvMainActivity : MainActivity()`** (`ui/tv/main/TvMainActivity.kt:34`) — наследует **телефонную**
  `ui.mobile.main.MainActivity`, переопределяет `@Composable MainContent(mainViewModel, onAction,
  onNavigate)` и подменяет представление; действия — `MainAction`/`MainDestination` из
  `ui.mobile.main.MainContract`, состояние — `vm.MainViewModel` (один общий `MainViewModel` на оба
  контура, ~18 ViewModel-классов в `vm/**`).
- D-pad-слой: `compose/DpadFocus.kt` (14 435 Б) — набор модификаторов и хелперов
  (`rememberLazyDpadFocus`, `Modifier.dpadFocusOutline`, `dpadClickable`, `dpadShortClickable`,
  `dpadLogicalHorizontalNavigation`, `dpadOrderedFocusNavigation`, `dpadPopupHorizontalNavigation`,
  `dpadBackNavigation`, `dpadVerticalFocusNavigation`, `dpadTopBarFocusNavigation`,
  `dpadRowActionNavigation`, `Key.isDpadActivationKey`, `adjacentDpadFocusTarget`,
  `rememberDpadFocusTargets`) + `DpadReorder.kt` (19 456 Б, перестановка строк пультом).
- Манифест: две активности — `.ui.mobile.main.MainActivity` (`LAUNCHER`) и
  `.ui.tv.main.TvMainActivity` (`LEANBACK_LAUNCHER`), **один APK без флейвора**.
- Зависимость `androidx.tv:tv-material:1.1.0` в `app/build.gradle.kts` (`implementation(libs.androidx.tv.material)`).
- 1 `res/layout/widget_switch.xml` — не про TV (виджет).

### 4.2. Что у нас (T11, принят на устройстве — отчёты 73–87)

- Флейвор **`tv`** (`build.gradle.kts:65-70`: `applicationIdSuffix ".tv"`, `DISTRIBUTION="TV"`,
  `TV_BUILD=true`), отдельный пакет `com.v2ray.ang.tv` (на устройстве 2.3.10 / 4000750).
- `ui/main/HomeGate.kt` (361 стр.) — разрешение «показывать ли домашний экран» по
  `PREF_HOME_SCREEN_ENABLED`/`TV_BUILD`, `ui/main/HomeScreen.kt` (445 стр.) — сам домашний экран с
  фокусом/логами `[HomeFocus]`, `ui/compose/Dpad.kt` (144) — D-pad-обвязка, `ui/compose/DpadBackPolicy.kt` (97) —
  двухступенчатый Back (C10), `ui/main/MainActivity.kt` (336), `MainDrawer.kt` (226),
  `MainBottomBar.kt` (172), `MainScreen.kt` (291), `MainViewModel.kt` (214), `MainTopBar.kt` (135),
  `MainServerPager*`, `MainTestCoordinator`, `MainGroupTab`, `MainImportMenu`, Nearby-экран и т.д.
- Никаких `ui/tv/**`, `Tv*`, `androidx.tv:tv-material` у нас нет; `androidx.tv-material` в
  `libs.versions.toml` отсутствует (совпадает с U1-20 «не брать tv-material»).
- T11-функциональность, завязанная на пульт: стартовый фокус на HomeScreen (`HomeFocus` логи,
  отчёты 85–86), возврат с MainScreen, `dpad_center` на переключателе/строке, «Настройки» с пульта,
  кольцо фокуса 5888 px (отчёт 87).

### 4.3. Что будет сломано при «догоне с `ui/tv`»

1. **Архитектурный разрыв**: `TvMainActivity` требует upstream-овских `ui.mobile.main.MainActivity`
   + `MainContract` (`MainAction`, `MainDestination`) + `vm.MainViewModel` + 18 `vm/*ViewModel`. У нас
   всего этого нет: наш `ui/main/MainActivity` переписан (336 строк) и **не** имеет `open fun
   MainContent(mainViewModel, onAction, onNavigate)`, наш `MainViewModel` (214) — свой, контракта
   `MainContract` с `MainAction`/`MainDestination` нет (есть `items/MainContract` — 63 строки с
   другим содержимым). Значит взять `ui/tv/**` «как есть» нельзя: нужен либо весь upstream-UI-слой
   (`ui/mobile/**` + `vm/**` = 45 файлов + все их экраны), либо переписывание 59 TV-файлов под наши
   `MainViewModel`/экраны — это фактически второй T11 с нуля.
2. **Потеря T11**: замена нашего `HomeScreen`/`HomeGate`/`Dpad`/`DpadBackPolicy` на upstream-овые
   отменит только что принятое на устройстве поведение (отчёты 73–87: старт-фокус, кольцо, возврат,
   `dpad_center` на VPN-переключателе, «Настройки» с пульта, двухступенчатый Back) и все его логи
   `[HomeFocus]`/`/log`; флейвор `tv` (`com.v2ray.ang.tv`) исчезнет вместе со схемой versionCode.
3. **Конфликт сборки**: `androidx.tv:tv-material 1.1.0` — новая зависимость (растёт APK, тянет
   `androidx.tv.*`/`compose`-варианты), а у нас `compileSdk 37` + Compose BOM 2026.09.00; в
   upstream BOM 2026.12.00 и AGP 9.5.3 — потребуется подъём BOM/AGP/Kotlin (U1-20), т.е. риск
   ломающей пересборки всего APK.

### 4.4. Варианты и рекомендация

| Вариант | Что значит | Оценка | Риск |
|---|---|---|---|
| **(а) не брать `ui/tv` вовсе** (пропустить 20 TV-коммитов) | 214 «догоняем» по функциональности, TV-часть апстрима остаётся невзятой; наш T11 живёт как есть | S (0 работы по TV) | **нет** — T11 не трогается; в отчёте 89/90 фиксируем осознанный пропуск `ui/tv/**` |
| **(б) взять адаптированно** (портировать идеи/хелперы из `DpadFocus.kt`/`DpadReorder.kt` на наш `Dpad.kt`) | точечно: реордер строк пультом, «логическая горизонталь» RTL, `dpadShortClickable`; **файлы апстрима не копируем** | M | средний (легко сломать принятый фокус) |
| **(в) заменить наш HomeScreen на upstream-овый** | тянуть `ui/mobile/**`+`vm/**`+`ui/tv/**`+`tv-material` (+BOM/AGP/Kotlin) | **XL** (недели) | **очень высокий**: отмена T11, новый APK-флейвор, риск приёмки |
| **(г) взять только `ui/tv/**` без `ui/mobile`/`vm`** | технически невозможно без переписывания 59 файлов | XL | высокий |

**Рекомендация: (а) — `ui/tv/**` и `androidx.tv:tv-material` в T12 не брать** (это же решение было в
отчёте 36 §6 п.1 и в решении 3 оркестратора про tv-material). Аргументы: (1) наш TV-контур (T11)
только что принят на устройстве, его нельзя ломать — прямое требование поручения; (2) выгода от
upstream-TV — только «единый MainViewModel на телефон и ТВ», а у нас уже есть работающий флейвор
`tv`; (3) стоимость — 59 файлов + 45 файлов соседнего слоя + BOM/AGP/Kotlin + новая зависимость;
(4) `ui/tv` ходит в `vm/**`, которых у нас нет, и в `MainContract`, которого у нас нет. Ветку (б)
имеет смысл рассмотреть как отдельную задачу **после** T12 (например, T13: «перенести
`dpadShortClickable`, `dpadLogicalHorizontalNavigation`, `DpadReorder`-идею в наш `Dpad.kt`»), с
отдельной приёмкой на `ca8fcf7`. Отдельно в отчёте 89/90 фиксируем: 20 TV-коммитов апстрима
**осознанно пропущены**; при этом 3 из них несут не-TT-шные фиксы и берутся по смыслу
(`d1aca641` «применять отложенные настройки при возврате», `4c120d7d` — нет, чисто TV-разделение;
см. §6, T12-9).

## §5. Обновление xray: что реально осталось сделать

### 5.1. Факты (см. §2.2–2.3)

- Сабмодуль `AndroidLibXrayLite` = `00e805b` = `main` = тег `v26.12.22` → **обновлять нечего**.
- Внутри него xray-core = `cb0b20ee851d` = тег **v26.12.22** = `releases/latest` → **ядро уже
  последнего релиза**; и это подтверждено в собранном `libv2ray.aar` (см. §2.2).
- Единственное, что новее, — один нетегированный коммит `XTLS/Xray-core` `main`: `d58322b5`
  (2026-12-30, «WireGuard, MASQUE outbounds: Fix UDP response source address after sniffing (#7823)»,
  +11/−3 в `proxy/wireguard/client.go` и `proxy/masque/client.go`). Он в **чужом** `go.mod`
  (сабмодуле) и требует (i) правки `AndroidLibXrayLite/go.mod` → расхождение с 2dust, (ii) `make core`
  ~14–17 мин, (iii) перепроверки WireGuard/MASQUE-профилей. Фикс касается **только** UDP-ответов
  WireGuard/MASQUE, у нас 0 профилей MASQUE (фича ещё не перенесена) — выгоды в T12 нет.

### 5.2. Что и как делать в T12 (шаги)

Так как сабмодуль и ядро уже на последнем релизе, шаги — **подтверждающие**, а не обновляющие:

1. **Проверка свежести (2 мин, сеть напрямую):**
   `git ls-remote https://github.com/2dust/AndroidLibXrayLite.git HEAD refs/heads/main refs/tags/v26.12.22`
   → ожидаем `00e805b…`; `git -C AndroidLibXrayLite describe --tags` → `v26.12.22`;
   `git ls-remote --tags https://github.com/XTLS/Xray-core.git` последний тег → `v26.12.22`
   (`cb0b20ee851d`). Если ответы совпали с §2 — **`make core`/`make deploy` в T12 не нужны** (ядро
   не менялось; пересборка только «на всякий случай» стоила бы 14–17 мин и 9 мин APK).
2. **Если оркестратор решит обновлять `xray-core` до `main` (`d58322b5`)** — порядок:
   `git -C AndroidLibXrayLite checkout -b t12/xray-main` (или правка без ветки) → в
   `AndroidLibXrayLite/go.mod` заменить `github.com/xtls/xray-core v1.260327.1-0.20261222153708-cb0b20ee851d`
   на `v1.260327.1-0.2026123014xxxx-d58322b5b82d` (псевдоверсия формата `v1.260327.1-0.YYYYMMDDHHMMSS-<sha>`) →
   `GOFLAGS=-mod=mod go mod tidy` в `AndroidLibXrayLite` (Go-модули кэшируются в
   `C:\Users\Administrator\go\pkg\mod\github.com\xtls\`, сеть напрямую — прокси 4007 больше не нужен) →
   `make core` (14–17 мин) → `make deploy` (AAR в `V2rayNG/app/libs/libv2ray.aar` + 4 ABI `.so`) →
   `./gradlew :app:assembleFdroidDebug :app:assembleTvDebug` → полный UNIT → приёмка на `ca8fcf7`.
   **Рекомендация: не делать** (Q-4).
3. **Проверки API `libv2ray` (только если сборка ядра всё же была):** `CoreController.startLoop(config, tunFd)`
   (сигнатура `String`/исключение), `CoreController.GetCallbackHandler/SetCallbackHandler/GetIsRunning/
   SetIsRunning`, `queryAllOutboundTrafficStats`, `Libv2ray.measureOutboundDelay`,
   `Libv2ray.checkVersionX()` — последнее даст на устройстве строку версии ядра: ожидаем
   `v26.12.22` (это же и подтвердит §2.2 в приёмке 90). Kotlin-правок под `00e805b` не потребовалось
   (подтверждено в U1-4: `CoreNativeManager`, `CoreServiceManager` компилируются как есть).
4. **`hev-socks5-tunnel`**: `2.18.0 → 2.21.0` — отдельная задача (T12-10, см. §6): `git -C
   hev-socks5-tunnel fetch --tags`, `git log --oneline 2.18.0..2.21.0` (разобрать, что менялось),
   `git -C hev-socks5-tunnel checkout 2.21.0` (указатель сабмодуля), `make tunnel` (~3 мин NDK),
   `make deploy`, сверка ключей `hevc.conf` с `service/TProxyService.kt` и `VpnBuilderHelper.kt`
   (наши файлы; upstream их не знает), проверка T1 (10807) и T9 (LAN sharing) на устройстве.
   Риск: изменённый формат конфига HEV / новые опции.
5. **Guard «AAR ↔ сабмодуль»** (`16268645`, апстрим отказался собирать с несовпадающим AAR):
   в `Makefile` (`make deploy`/`make core`) добавить сверку `git submodule status AndroidLibXrayLite`
   с версией, из которой собран `V2rayNG/app/libs/libv2ray.aar` (хотя бы по mtime/размеру и
   сохранённому SHA в файле-метке) — мелочь (S), снимает целый класс ошибок «ядро старое, код новый».
6. **Что поправить в документах** (этап 2, мелочь): в `docs/state/u1.md` и отчётах 41–44 запись
   «xray-core v26.11.9» заменить на `v26.12.22` (`cb0b20ee851d`), либо в `docs/state/t12.md` явно
   отметить, что фактические версии — `v26.12.22` / `AndroidLibXrayLite v26.12.22`.

### 5.3. Риски §5

- Пересборка ядра «на всякий случай» = 14–17 мин `make core` + ~9 мин APK + приёмка; при неизменном
  сабмодуле она даёт **тот же байт-в-байт** (по модулю времени сборки) AAR и новый шум в отчёте.
- Правка `go.mod` сабмодуля расходится с 2dust → следующий `Update AndroidLibXrayLite` из апстрима
  будет конфликтовать; кроме того `go mod tidy` может подтянуть и другие Go-модули.
- `make core` через прокси 4007 больше не работает (прокси умер) — запускать **без**
  `HTTPS_PROXY`/`GOPROXY=goproxy.cn`; Go-кэш тёплый в `C:\Users\Administrator\go\pkg\mod\github.com\xtls\`.
- AAR 55,08 МБ; ABI 4 шт., `useLegacyPackaging`/`extractNativeLibs` не менять (иначе APK растёт).

---

## §6. План этапа 2 (T12-1 … T12-14)

### 6.0. Способ догона: почему гибрид «merge + тематические T12-x», а не 214 cherry-pick и не «взять всё»

Опыт `git merge-tree --write-tree clean-core upstream/master` (сухой прогон, рабочее дерево не
тронуто, объект-дерево `39e20293` в БД): **134 конфликта** — `content` 50, `modify/delete` 39,
`file location` 23, `rename/delete` 16, `add/add` 4, `directory rename split` 2. Причина: на
merge-base `a4dd3d08` наши ветки **делили историю до up 2.3.10**; апстрим затем переименовал
`ui/compose → ui/mobile/compose`, `ui/main → ui/mobile/main/component`, `ui/server → ui/mobile/server`,
`ui/settings` и `ui/subscription` разнёс по разным каталогам, `ui/apppicker|checkupdate|logdaily → vm/`,
а мы те же файлы **правили на месте** (T1–T11). Отсюда `rename/delete` и `modify/delete` на
наших файлах, и 23 подсказки `file location` на файлах, добавленных нами после базы (`Dpad.kt`,
`DpadBackPolicy.kt`, `HomeGate.kt`, `HomeScreen.kt`, `MainActionHandler.kt`, `Nearby*`,
`ServerSmartPoolActivity.kt`, `SmartPoolUiState.kt` и др.).

| Вариант | Плюсы | Минусы | Вердикт |
|---|---|---|---|
| **214 `git cherry-pick`** | можно дропать отдельные коммиты | 160+ операций; каждый pick конфликтует в одних и тех же 50 файлах; порядок и «переезды» (rename) придётся воспроизводить; суммарно тот же объём работы | **нет** |
| **`git merge upstream/master` целиком, взяв всё** | быстро | втаскивает `ui/tv/**` (59), `vm/**` (18), `ui/mobile/**` (27), `root/**`, `policyGroup` в 12 файлах, `res/layout/widget_switch.xml`, `println(` в `LogUtil`, ломает T11 и архитектуру UI | **нет** |
| **Гибрид: один merge-коммит с drop-list + тематические T12-x поверх** | история и родство с upstream сохраняются (`upstream/master` становится 2-м родителем → будущие догоны дешевле); каждый запрет/наша зона решается один раз в merge; фичи потом переносятся по одной с полным прогоном UNIT/линта после каждой (понятно, что сломалось и чем откатить) | merge-коммит большой (touch ~700 файлов), но diff по смыслу — «только безопасные добавления» | **рекомендуется** |

**Фаза 1 — merge-коммит (T12-3)** с drop-list, чтобы после него дерево компилировалось и числа
UNIT/линта были не хуже базлайна:

- **оставить нашим (`git checkout --ours` + `git add`)**: все 50 `content`-конфликты в
  `core/*`, `handler/*`, `dto/*`, `enums/*`, `extension/*`, `fmt/*`, `service/*`, `util/*`,
  `ui/main/*`, `ui/subscription/*`, `AngApplication.kt`, `AppConfig.kt`, `AndroidManifest.xml`,
  `build.gradle.kts`, `libs.versions.toml`, `assets/v2ray_config*.json`, `res/values*/strings.xml`,
  `arrays.xml`; при этом **из upstream-версии построчно берём только то, что не тянет запрет и не
  меняет наши контуры** (для `SettingsManager`, `MmkvManager`, `AngConfigManager`, `CoreVpnService`,
  `QSTileService`, `HttpUtil`, `Utils`, `V2rayNShareItem`, `V2rayConfig`, `ProfileItem`,
  `SubscriptionItem`, `EConfigType`, `extension/_Ext.kt`, `Hysteria2Fmt`, `V2rayNFmt` — это ручная
  работа, и она вынесена в тематические T12-5…T12-11, а не в merge).
- **оставить нашими (не переименовывать)**: `ui/main/MainBottomBar.kt`, `MainContract.kt`,
  `MainGroupTab.kt`, `MainRepository.kt`, `ui/subscription/SubSettingActivity.kt` (upstream их
  «удалил» переименованием), `ui/compose/*` и `ui/main/Home*.kt`, `Nearby*`, `ui/server/*`
  (23 `file location` — принимать «оставить здесь», путь не менять).
- **не добавлять (upstream-only)**: `ui/tv/**` (59), `vm/**` (18), `ui/mobile/**` (27),
  `root/**` (5), `service/{CoreRootService,ProcessService}.kt`, `ui/shortcut/**` (5, clean-core их
  удалял), `res/layout/widget_switch.xml` + `receiver/WidgetProvider.kt`,
  `ui/TranslatorsActivity.kt`, `dto/entities/RulesetItem.kt` и `enums/BalancerStrategyType.kt`
  (modify/delete: clean-core удалил — вернуть можно только осознанно, вместе с T12-9/T12-7),
  `res/values-{az,ps,pt-rBR,pt-rPT}/strings.xml` (переводы не берём), `assets/custom_routing_*`
  (проверить, нужны ли: у нас свои паки T3), `handler/WebDavManager.kt`,
  `handler/UpdateCheckerManager.kt`, `handler/AppNotificationManager.kt`, `util/ZipUtil.kt`
  (это отдельные фичи — Q-5).
- **добавить как есть (чистые A-файлы, не зависящие от `vm/`/`ui/mobile`/root/TV)**:
  `handler/SubscriptionInfoParser.kt`, `dto/entities/SubscriptionUsageInfo.kt`,
  `dto/entities/{AssetUrlItem,AssetUrlCache}.kt`, `dto/{CheckUpdateResult,GitHubRelease,TranslatorsCredit}.kt`,
  `enums/RoutingType.kt`, `fmt/{MasqueFmt,CustomOutboundFmt}.kt`, `util/Base64Util.kt`,
  `util/PackageUidResolver.kt`, `util/AppManagerUtil.kt`, `util/AppIconFetcher.kt`,
  `res/drawable*/ic_*` (нужные иконки), `res/xml/shortcuts.xml` — **только если компилируются**;
  если файл тянет `vm/`/`ui/mobile`/`BaseServerActivity` — переносим его в T12-x, а не в merge.
- **тесты `add/add` (4)**: `CoreConfigProcessRuleTest`, `Hysteria2FmtTest`, `V2rayNFmtTest`,
  `DnsServerListTest` — **объединить** (наш U1-тест + апстримовый; дубли методов удалить).
  `RootProcessRunnerTest`/`RootProxyManagerTest`/`AppPickerViewModelTest`/`LogcatEntryTest`/
  `ProxyChainMembersTest`/`UserAssetViewModelTest` — **не добавлять** (root/vm/ui, которых у нас нет).

Проверка фазы 1: грепы по 7 запретам на `git diff --cached`-файлах = 0; `res/layout` пусто;
`assembleFdroidDebug` + `assembleTvDebug` = `BUILD SUCCESSFUL`; полный UNIT ≥ **126 наборов / 788
тестов / 0 failures / 0 errors / ≤1 skipped**; линт `0 errors` / ≤ **287 warnings**;
`scripts/ui/test_app_ui.py` = 103 OK. Откат: `git merge --abort` (до коммита) / `git revert -m 1 <sha>`.

**Фаза 2 — тематические задачи поверх merge-коммита.** Каждая — отдельный коммит, свой прогон
UNIT/линта/APK, откат `git revert <sha>`.

### 6.1. Таблица задач

| # | Что делать | Файлы | Проверки | Откат | Риск | Оценка |
|---|---|---|---|---|---|---|
| **T12-1** | Новая ветка от `clean-core`: `git checkout -b clean-core-upstream-20261230` (имя — Q-1); записать drop-list и решения в `docs/state/t12.md`; убедиться, что `upstream/master` = `49a17b3d` (fetch уже сделан) | только git + `docs/state/t12.md` | `git status` чист; ветка создана | `git branch -D` | нет | **S** |
| **T12-2** | Зависимости и сборка (Q-2). **Рекомендация: toolchain в T12 не поднимать** — оставить `agp 9.4.1`, `kotlin 2.4.20`, `composeBom 2026.09.00`, Gradle `9.8.0`, `coil 3.6.3`, свой `compileSdk = 37`, NDK не пинить (у нас установлен NDK `28.2.13676358`; апстрим пинит `30.0.16248370` — **нельзя** брать: сборка упадёт). **Не брать**: `androidx.tv:tv-material 1.1.0`, `115f35f0` (AGP-10 prep), новый `versionCode`-схему, удаление `play-services-nearby`, удаление флейвора `tv`. **Взять**: `kotlin-gradle-plugin` только если нужен для AGP 9.5 (нет); `16268645`-guard — в T12-14 | `V2rayNG/gradle/libs.versions.toml`, `V2rayNG/app/build.gradle.kts` (минимально) | `assembleFdroidDebug` + `assembleTvDebug`; UNIT; линт | `git revert` | средний (AGP/Compose-линт) | **S/M** |
| **T12-3** | Фаза 1: `git merge --no-commit --no-ff upstream/master`, разрешить 134 конфликта по §6.0 | ~700 файлов, реально ~60 файлов правок | грепы 7 запретов = 0; `res/layout` пусто; оба APK; UNIT ≥126/788/0/0/1; линт 0 / ≤287; `test_app_ui.py` 103 OK | `git merge --abort` / `git revert -m 1` | **высокий** (объём) | **L** (дробить на 2 батча: «только A-файлы + ресурсы» и «наши файлы остаются своими») |
| **T12-4** | Mux (`679d634b`): поля `ProfileItem`/`SubscriptionItem`, DTO, `AppConfig`, `CoreOutboundBuilder` (+81 стр.) — в наш `core/CoreOutboundProtocolBuilder.kt`/`CoreOutboundBuilder.kt`, `V2rayNShareItem` (+21), `fmt/VmessFmt`/`VLESS`-ссылки, **UI — Compose-поля в `ui/server/ServerCommonFields.kt` + `ServerUiState.kt`** (свитч в `SettingsActivity` не тащить), строки в `values/strings.xml` + `values-ru/strings.xml` | `dto/entities/ProfileItem.kt`, `dto/V2rayConfig.kt`, `core/CoreOutbound*.kt`, `dto/V2rayNShareItem.kt`, `AppConfig.kt`, `ui/server/*`, `strings.xml`(×2) | новый юнит-тест на mux в конфиге; UNIT; линт; оба APK; грепы | `git revert` | средний (ломает профили/ссылки) | **L** |
| **T12-5** | xdrive (`9a60ca10`) + MASQUE/WARP (`b17fd69d`): `EConfigType` (без policy), `NetworkType`, `dto/V2rayConfig.kt`, `fmt/{Xdrive?,MasqueFmt}.kt`, `core/CoreOutbound*`, `enums`; экран MASQUE — Compose по образцу `ui/server/ServerHysteria2*` (или отложить UI, только ядро+формат — Q-6) | 10–14 файлов | тесты `MasqueFmt`/`Xdrive` (порт апстримных 153 стр. по необходимости); UNIT; линт | `git revert` | средний | **L** |
| **T12-6** | Custom outbound JSON (`1b45020c`): сверить с нашим `core/CoreConfigCustomBuilder.kt` + `ui/server/ServerCustomConfigActivity.kt`, добрать недостающую логику (`fmt/CustomOutboundFmt.kt`, `CoreConfigContextBuilder`); не дублировать | `fmt/CustomOutboundFmt.kt`, `core/CoreConfig*`, `ui/server/ServerCustomConfig*` | UNIT (есть `ServerCustomConfigLineNumbers`?) + `assembleFdroidDebug` | `git revert` | средний | **M** |
| **T12-7** | Ядро/форматы, мелкие: `ffc96144` WireGuard-фичи, `3a2af091` глобальный port-hopping interval, `e10fafe6` udphop, `9ec203cb`, `9e09f9bd`, `8b3145d4`, `d4c3c796`, `8b4e966a`, `9c71c260`, `278d6ec7` (сброс gecko-размеров), `600bb254` (per-app switch → работающему сервису) | `core/CoreOutbound*Builder.kt`, `handler/SettingsManager.kt`, `AppConfig.kt`, `dto/V2rayConfig.kt`, `service/CoreVpnService.kt` | UNIT; линт; оба APK; на устройстве — T1/T3/T4 регресс | `git revert` | средний | **M** |
| **T12-8** | Подписки (крупный блок): `handler/SubscriptionInfoParser.kt` + `SubscriptionUsageInfo` (U1-11), `b8d13bf5`/`6e9dfe2a`/`591cc251` (инфо-бокс в нашей Compose-карточке группы), `10a9843d` (расширенные опции обновления), `a947749b` (кнопка обновления у подписки), `4d4cb71a`/`4395e2d1`/`30431ec2`/`bb59a71c`/`15811812` (обновление в `MainViewModel`/`MainRepository`, табы, кэш профилей), `1d28f586` (свитчи чистки/сортировки после теста), импорт v2rayN (`d3d4c1ec`, `ecfc3891`, `904c9ace`, `b6f19bbc`, `35976757`, `fe8f0315`, `a335ffe5`-связанные) | `handler/SubscriptionInfoParser.kt`(новый), `handler/{AngConfigManager,AngSubscriptionUpdater,SubscriptionUpdater,ProfileReplacement}.kt`, `handler/MmkvManager.kt` (хранилища), `ui/main/{MainViewModel,MainRepository,MainGroupTab,MainImportMenu}.kt`, `ui/subscription/*`, `dto/entities/SubscriptionItem.kt` | тест парсера (фикстуры заголовков); UNIT; линт; `test_app_ui.py`; на устройстве: `online_sub` + локальная подписка (см. §8) | `git revert` | **высокий** (подписки — ядро продукта; SP-1/F4) | **L** (дробить на 2–3: парсер+инфо-бокс / опции+кнопка+refresh / импорт v2rayN) |
| **T12-9** | Правила/DNS сверх U1: `71631de1` (уникальные ID правил), `43c8b43e` (импорт ruleset по URL), `a2f558da`, `5356020c`, `58fd1382`, `enums/RoutingType.kt`, `dto/entities/RulesetItem.kt` (если решим вернуть — **без** `policyGroup`) | `core/CoreConfigManager.kt`, `core/CoreConfigDnsBuilder.kt`, `handler/SettingsManager.kt`, `ui/settings/*` | UNIT (порядок правил T3-паков, `add(0,…)`); линт; на устройстве — T3 | `git revert` | средний (T3-паки) | **M** |
| **T12-10** | Geo-ассеты и Base64: `56897a6c`, `4c122425`, `1e5c694e`, `dedecf31`, `0a55a90f` (`handler/SettingsAssetHelper.kt` — в наших файлах asset-менеджера), `acd876d0`+`c5d9141f` (`util/Base64Util.kt`), `c4d3edd5` (Language enum → опции; только если расширяем языки — Q-7) | `handler/*Asset*`, `util/EncodingUtils.kt`/`util/Base64Util.kt`, `enums/Language.kt` | UNIT (`Base64` c BOM/переносами); линт | `git revert` | низкий | **M** |
| **T12-11** | `hev-socks5-tunnel` 2.18.0 → 2.21.0 (U1-12): `git -C hev-socks5-tunnel fetch --tags`, `git log 2.18.0..2.21.0`, `git checkout 2.21.0`, `make tunnel` (~3 мин), `make deploy` (4 ABI `.so`), сверка ключей `hevc.conf` с `service/TProxyService.kt`/`VpnBuilderHelper.kt` | сабмодуль `hev-socks5-tunnel`, `V2rayNG/app/libs/*/libhev-socks5-tunnel.so` | оба APK; UNIT; на устройстве: VPN поднимается, T1 (10807 → 204), T9 (LAN sharing) | `git revert` + вернуть указатель сабмодуля | средний | **M** |
| **T12-12** | Хвосты T11 (переносятся в T12): **D87-1** — строка `[HomeFocus] start focus ok` не пишется в `/log` (`ui/main/HomeScreen.kt:152` `if (!startFocusWanted(0L)) return@LaunchedEffect` — условие/`startFocusWanted` до вызова лога); **C10** (двухступенчатый Back при VPN выкл), **C11** (переключатель Gist с пульта), **C12** (профиль с routing pack `packs=1`), **«Настройки» с пульта** (`dpad_center` → `SettingsActivity`) — проверить и закрыть | `ui/main/HomeScreen.kt`, `ui/compose/DpadBackPolicy.kt` | UNIT; линт; на устройстве — прогон T11-фокуса | `git revert` | низкий | **M** |
| **T12-13** | Инфра: `16268645` guard «AAR ↔ сабмодуль» в `Makefile` (`make core`/`make deploy`); поправить в `docs/state/u1.md` запись «xray-core v26.11.9» → `v26.12.22` (`cb0b20ee851d`); уточнить в `docs/state/t12.md` фактические версии | `Makefile`, `docs/state/u1.md` | `make -n deploy` без ошибок | `git revert` | низкий | **S** |
| **T12-14** | Версия и релиз (Q-3): `versionName 2.3.10 → 2.4.9` / `versionCode 750 → 769` (или свой инкремент), синхронизировать `strings.xml` «version», проверить flевор `tv` (versionCode 4 000 750) | `V2rayNG/app/build.gradle.kts`, `res/values/strings.xml` | оба APK собираются, имена файлов верны | `git revert` | низкий | **S** |

Порядок: **T12-1 → T12-2 → T12-3 → T12-12 (хвосты T11 — быстро, до крупных работ) → T12-14 →
T12-4 → T12-5 → T12-6 → T12-7 → T12-8 (дробить) → T12-9 → T12-10 → T12-11 → T12-13**.
Каждая задача = `BUILD SUCCESSFUL` (оба APK, если затронут код/ресурсы общего слоя) + полный UNIT
(`:app:testFdroidDebugUnitTest --rerun-tasks`) + линт `:app:lintFdroidDebug` (0 errors) + грепы
запретов на изменённых файлах = 0/0. Ядро (`libv2ray.aar`) в T12 не пересобирается: сабмодуль
уже на `00e805b` (v26.12.22), лишний `make core` = 14–17 мин (см. §5).

### 6.2. Чего в T12 **не** делаем (и фиксируем в отчёте 89/90)

- `ui/tv/**` (59 файлов) и `androidx.tv:tv-material` — §4, рекомендация (а).
- `vm/**`, `ui/mobile/**` как файлы (рефакторинг пакетов `409ce5c1`, `e0df2645`, `66e00376`,
  `71261914`, `f94622ac`, `38efb0b3`, `4c120d7d`) — наша архитектура `ui/main`.
- `root/**`, `CoreRootService.kt`, 6 root-коммитов.
- `policyGroup`/`POLICYGROUP` во всех видах (`b6ef9be4`, `6fe3893b`, policy-часть `eb148230`,
  `5fa043e9`, `resolveFallbackOutbounds`, `handlePolicyGroupResolvedOutbound`).
- `res/layout/widget_switch.xml`, `receiver/WidgetProvider.kt`, `res/xml/app_widget_provider.xml`
  (виджет на Layout), `ui/shortcut/**` (clean-core их удалял: `ScStartActivity`, `ScStopActivity`,
  `ScSwitchActivity`, `ScScannerActivity`, `TaskerActivity`).
- 15 коммитов переводов, CI-воркфлоу апстрима, `1aa63296` (удаление `GEMINI.md`/`CLAUDE.md` — решение
  6 `docs/state/u1.md`), `util/LogUtil.kt` (в нём `Log.println(` — запрещённый шаблон).
- `756eb85a` (persist dynamic SOCKS port) — конфликт с T1/10808 (решение 4 U1).
- `115f35f0` (AGP-10 prep), `coil 3.7.0` (нужен `compileSdk 37.1`, а установлены `android-36` и
  `android-37.0`), `ndkVersion` `30.0.16248370` (у нас NDK `28.2.13676358`).
- `WebDavManager`, `UpdateCheckerManager`, `AppNotificationManager`, `util/ZipUtil.kt` — крупные
  отдельные фичи (Q-5); `CheckUpdateResult`/`GitHubRelease` — только если решим делать Update-checker.
- `xray-core` `main` (`d58322b5`) — Q-4.

## §7. Инварианты и риски

**Нельзя ломать (проверять после каждой T12-x):**

1. **T1**: локальный SOCKS 10807 (`CoreDirectSocks`, inbound 10807, только в VPN-режиме) + правило
   «0» (порядок правил); порты 10808/10809/29998/30001+ не задеты; `SettingsManager.getSocksPort()`
   / `refreshRuntimeSocksPort()` не переписаны upstream-ом (`756eb85a` не берём).
2. **SP-1/F4**: `smartpool/**` не трогаем вообще (upstream про него не знает); `AngSubscriptionUpdater`,
   `ProfileReplacement`, `OrphanProfileCleaner` — наши; правки подписок (T12-8) проверять прогоном
   SP-1/F4 и `docs/state/sp1.md`.
3. **T3**: паки роутинга балансеров (`smartpool/BalancerRouting*.kt`, `SmartPoolConfigBuilder`) —
   правила паков не должны перебиваться DNS-правилами upstream (T12-9: `add(0, …)` + тест порядка
   правил); `BalancerStrategyType` не «воскрешать» рядом с `EConfigType.SMART_POOL`.
4. **T4**: `/status` 29998, `/sweep`, телеметрия, ключ дедупа с `transport` — `smartpool/**` неприкосновенно.
5. **T8**: `/log` (наш `util/LogUtil.kt` — не менять на upstream-овый; помнить про `println(` в нём).
6. **T9**: LAN sharing — проверять вместе с `hev-socks5-tunnel` (T12-11).
7. **T10**: `scripts/ui/**` harness (103 OK) — при любой правке UI-обработчиков.
8. **T11**: `ui/main/HomeScreen.kt`, `HomeGate.kt`, `ui/compose/Dpad.kt`, `DpadBackPolicy.kt`,
   `MainActivity.kt`, `MainDrawer.kt`, `MainBottomBar.kt`, флейвор `tv` (`TV_BUILD=true`,
   `applicationIdSuffix .tv`), `PREF_HOME_SCREEN_ENABLED`, логи `[HomeFocus]` — не перезаписывать
   upstream-овыми путями (`ui/mobile/**`) и не удалять.
9. **Запреты clean-core**: `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеры,
   `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, `POLICYGROUP`/`policyGroup` рядом с
   `SMART_POOL`, подстрока `DIAG`, `VpnService.protect()`, `println(` в новом Kotlin; UI — только Compose.
10. **Числа:** UNIT ≥ 126 наборов / 788 тестов / 0 failures / 0 errors / ≤1 skipped; линт 0 errors /
    ≤287 warnings (новые предупреждения — только от нового кода, фиксировать в отчёте).

**Риски и ловушки:**

- **Объём merge-коммита**: 134 конфликта; самый безопасный способ — не «тянуть» в merge
  конфликтующие монолиты (`CoreConfigManager`, `CoreOutboundBuilder`, `CoreServiceManager`,
  `AngConfigManager`, `MmkvManager`, `SettingsManager`, `V2rayConfig`, `ProfileItem`,
  `SubscriptionItem`, `EConfigType`, `_Ext.kt`, `V2rayNFmt`, `Hysteria2Fmt`, `CoreVpnService`,
  `QSTileService`, `HttpUtil`, `Utils`, `AngApplication`, `AppConfig`) — оставить их «нашими», а
  upstream-логику переносить в T12-4…T12-10. Иначе merge сам станет L+ и приёмка не отделит причину.
- **`policyGroup` в shared-файлах**: `EConfigType.kt`, `extension/_Ext.kt`, `ProfileItem.kt`,
  `V2rayNShareItem.kt`, `BalancerStrategyType.kt`, `CoreResolvedType.kt` — брать upstream-версии
  целиком **нельзя** (12 файлов с policy). Каждое поле — вручную.
- **`renames` git**: 23 `file location` — git предлагает «переехать» нашим новым файлам
  (`Dpad.kt`, `Home*.kt`, `Nearby*`); принимать **не переезжать** (иначе пути T11 потеряются).
- **Крутить `git merge-tree` на живом репо нельзя** повторно без нужды: он пишет объекты в БД (без
  refs; безопасно), но на этапе 2 достаточно реального `git merge`.
- **Время**: `make core` = 14–17 мин, `make tunnel` ~3 мин, полный UNIT после большого merge/смены
  зависимостей — до 24 мин, `assembleFdroidDebug`+`assembleTvDebug` ~9–10 мин; лимит 1 ч на
  субагента → merge (T12-3) и T12-8 обязательно дробить на батчи по 20–40 мин.
- **Один Gradle за раз**: параллельная приёмка на `ca8fcf7` не должна идти одновременно со сборкой.
- **Только прямое подключение**: прокси 4007 умер; `git push`/`git fetch` — напрямую (remote `origin`
  `MKSO4KA/v2rayNG`). `git fetch https://github.com/2dust/...` уже работает напрямую.
- **Кэш Gradle/Maven**: смена BOM/Kotlin (если Q-2 решит иначе) = долгая первая сборка; без сети
  не собирается.
- **Устройство**: `ca8fcf7` — `com.v2ray.ang.fdroid` (MainScreen, VPN вкл, `Overseas Auto`, /status
  200, 10808 → 204) и `com.v2ray.ang.tv` 2.3.10/4000750 (VPN выкл); release `com.v2ray.ang` не тронут.
  Установка нового fdroid-APK перезапишет текущий debug (`adb install -r`), VPN при этом
  перезапускается — фиксировать «до/после».

## §8. План приёмки этапа 3 (отчёт 90) на `ca8fcf7`

**Подготовка:** `git diff` изменённых файлов → грепы 7 запретов = 0; `ls res/layout` = пусто;
`git submodule status` (`AndroidLibXrayLite 00e805b`, `hev-socks5-tunnel` — 2.18.0 или 2.21.0 после
T12-11, зафиксировать); UNIT XML ≥ 126/788/0/0/1; линт 0 errors; `assembleFdroidDebug` +
`assembleTvDebug` (размеры APK fdroid/tv, `versionName`/`versionCode`); `test_app_ui.py` = 103 OK.

**Установка:** `adb install -r` fdroid APK (поверх текущего, данные сохраняются) и tv APK
(`com.v2ray.ang.tv`) — по одному, с проверкой `dumpsys package` версии.

**Чек-лист (fdroid, `com.v2ray.ang.fdroid`):**

1. **Старт приложения и экраны:** `MainScreen` открывается; Drawer/BottomBar/группы; нет
   `FATAL EXCEPTION` в logcat (`adb logcat -s AndroidRuntime`).
2. **Подписки в группах (новое от владельца — `online_sub`):** группа `online_sub` (получена из
   онлайн-режима, профили мимикрии) видна; **обновление подписки работает** (кнопка обновления у
   подписки / расширенные опции / автообновление по интервалу) — зафиксировать, что после обновления
   профили мимикрии на месте, дублей нет, `Subscription-Userinfo`/трафик-инфо-бокс показывает
   значения (если T12-8 тащит инфо-бокс); **локальная подписка «сервер»** — тоже обновляется
   (ноды меняются каждые 10–20 мин): провести 2–3 обновления с интервалом ≥10 мин, убедиться, что
   `nodes/inbounds/outbounds/rules` пересчитываются, старые профили не копятся (SP-1/F4:
   `OrphanProfileCleaner`, дедуп), и что **после обновления локальной подписки SmartPool сам
   пересобирает пул** (лидер меняется, `aliveRatio` не падает в ноль).
3. **Ядро:** `Libv2ray.checkVersionX()` (или лог) → ожидаем **v26.12.22** (не v26.11.9 —
   зафиксировать факт, см. §2.2); служба поднимается (`tun0 10.10.14.1/30`), `nodes=… rules=…`,
   LISTEN `10807`, `10808`, `29998`, `30001+` (порт лидера меняется).
4. **T1:** `10807` socks/http → 204; `10808` socks → 204; `10809` нет; /status 200.
5. **T3:** пул/паки роутинга (`packs=1` профиль) — профиль с routing pack грузится, порядок правил
   сохранён (правило «0», `add(0, …)`), SMART_POOL-группа не «съедена» новыми DNS-правилами.
6. **T4:** `GET /status` (29998) 200 с JSON; `GET /sweep` 200 (`elapsedMs`, граница 54 000), повтор
   → 409 `{busy:true}`; счётчики probe/телеметрия не нули; `aliveRatio`, `stash`.
7. **T8:** `/log` отдаёт записи (наш `LogUtil`), `[HomeFocus]` строки присутствуют (это же — проверка
   D87-1 после T12-12).
8. **T9:** LAN sharing: включить, `192.168.x.x:10808` отвечает; выключить — правило хоста
   перестаёт действовать; **после T12-11 (hev 2.21.0) — повторить**.
9. **T10:** `python scripts/ui/test_app_ui.py` — 103 OK (уже на хосте, не на устройстве).
10. **T11 (флейвор `tv`, `com.v2ray.ang.tv`):** старт-фокус на HomeScreen (`[HomeFocus] start
    focus ok` — D87-1, после T12-12), кольцо фокуса, возврат на HomeScreen, `dpad_center` на
    VPN-переключателе, **C10** двухступенчатый Back при VPN выкл, **C11** переключатель Gist с пульта,
    **C12** профиль с routing pack (`packs=1`), **«Настройки» с пульта** (`dpad_center` → `SettingsActivity`).
11. **Новые фичи T12 (по факту выполнения):** Mux-поля (если T12-4) — профиль с mux подключается;
    порт-хопинг интервал (T12-7); Hysteria2 gecko/cert-pin (U1-8) — по наличию ссылок в подписках;
    MASQUE/xdrive (T12-5) — по возможности, иначе честный `НЕ ПРОВЕРЕНО`.
12. **Регрессы сервиса:** `FATAL EXCEPTION` 0, `EMPTY pool` 0, `invalid filter regex` 0; повторный
    старт/стоп ядра при активных замерах (U1 #212/#214) — без дедлока.

**Что честно помечать `НЕ ПРОВЕРЕНО`** (как в отчётах 44/46): если в подписках нет ссылок с
`obfs=gecko`, с MASQUE/xdrive, нет profиля с custom-outbound JSON; cert-pin без UI-вызова; квик-тaul
виджета; экраны `ui/server/*` для новых протоколов (если UI отложен). Отдельно: если `online_sub`
на устройстве окажется без нод мимикрии или без обновляемого формата — фиксировать фактическое
поведение и не выдавать за проверенное.

## §9. Вопросы оркестратору (с рекомендациями)

- **Q-1. Имя ветки.** Рекомендация: `clean-core-upstream-20261230` (дата в UTC) — не создаётся на
  этапе 1. Альтернативы: `clean-core-t12-dogon`, `clean-core-2.4.9`.
- **Q-2. Toolchain (Kotlin 2.5.0 / AGP 9.5.3 / Gradle 9.9.4 / Compose BOM 2026.12.00 / coil 3.7.0 /
  ndkVersion).** Рекомендация: **не поднимать** в T12 (оставить `agp 9.4.1`, `kotlin 2.4.20`,
  `composeBom 2026.09.00`, `gradle 9.8.0`, `coil 3.6.3`, `compileSdk = 37`, NDK не пинить). Причины:
  (1) `coil 3.7.0` требует `compileSdk 37.1` — установлены только `android-36` и `android-37.0`;
  (2) upstream пинит `ndkVersion 30.0.16248370` — у нас NDK `28.2.13676358`, сборка упадёт;
  (3) `115f35f0` (AGP-10 prep) — отдельный риск. Если после merge понадобится новая Compose-API —
  делаем отдельную задачу «BOM 2026.12.00» уже после T12-3, с собственным прогоном.
- **Q-3. Версия приложения.** Рекомендация: `versionName 2.4.9`, `versionCode 769` (паритет с
  upstream, чтобы `-r`-установка поверх работала и было понятно, догнали ли мы), флейвор `tv`
  остаётся на своей схеме (`4 000 750` + …) — проверить на устройстве, что `adb install -r` на
  `com.v2ray.ang.tv` не отказывает из-за versionCode. Альтернатива: свой инкремент `751`.
- **Q-4. `xray-core` `main` (`d58322b5`) — тянуть ли?** Рекомендация: **нет**: наш AAR уже на
  последнем релизе `v26.12.22` (`cb0b20ee851d`), `d58322b5` — нетегированный фикс UDP-источника для
  WireGuard/MASQUE (MASQUE у нас ещё нет), а его перенос = правка `go.mod` сабмодуля (расхождение с
  2dust) + `make core` 14–17 мин. Если оркестратор всё же хочет — это отдельная задача после T12-11.
- **Q-5. Крупные upstream-фичи вне «важного»: `WebDavManager` (+183, бэкап WebDAV),
  `UpdateCheckerManager` (+106, проверка обновлений по GitHub), `AppNotificationManager`,
  `util/ZipUtil.kt` (архив бэкапа), QR/сканирование из изображения (`7aada95d`, `a31bb97d`).**
  Рекомендация: **не тащить в T12**, зафиксировать как отдельные задачи (T13+). Исключение —
  `Logcat`-экран (`20d72732`), если оркестратор захочет.
- **Q-6. UI для новых протоколов (MASQUE/xdrive/Mux-поля).** Рекомендация: ядро+DTO+форматы+(тесты)
  — обязательно (T12-4/T12-5), UI — по возможности Compose-полями в `ui/server/*`; если время
  этапа 2 ограничено, UI-поля выносим в отдельную задачу и честно помечаем `НЕ ПРОВЕРЕНО`.
- **Q-7. Расширение языков (`c4d3edd5` Language-enum → опции) и переводы (15 коммитов).**
  Рекомендация: не брать; ru-строки добавляем только под свои новые ключи (пара «ключ + values-ru»).
- **Q-8. `ui/tv/**`.** Рекомендация (а) — пропустить, зафиксировать в отчётах 89/90 как осознанный
  пропуск; идеи `DpadFocus.kt`/`DpadReorder.kt` — отдельная задача T13 (если владелец захочет).

## §10. Состояние для следующего агента

**Сделано (этап 1 T12, только чтение/анализ, код не менялся):**

- Создан этот отчёт (`docs/reports/88-t12-upstream-xray-recon.md`), `docs/state/t12.md`,
  trace `tmp-agents/trace-88.md`; рабочие дампы (вне индекса): `tmp-agents/t12-upstream-214.txt`
  (214 строк «sha дата тема»), `tmp-agents/t12-diff-ns.txt` (`git diff --name-status clean-core
  upstream/master`, 711 строк).
- `git fetch` upstream выполнен (только `refs/remotes/upstream/master`; теги 1.7.34…2.4.9
  подтянулись в локальный тег-список). Рабочее дерево чистое, кроме `?? docs/reports/88-…`.

**Факты-числа (для следующих шагов):**

- `upstream/master` = `49a17b3d` («up 2.4.9», 2026-12-25), `clean-core..upstream/master` = **214**,
  `upstream/master..clean-core` = **94**, merge-base `a4dd3d08` («up 2.3.10», 2026-10-01).
- `AndroidLibXrayLite` = `00e805b` = `main` = тег `v26.12.22` → **обновлять нечего**;
  `xray-core` в go.mod = `v1.260327.1-0.20261222153708-cb0b20ee851d` = **тег v26.12.22** =
  `releases/latest`; в собранном `V2rayNG/app/libs/libv2ray.aar` (55 085 098 Б, 2026-12-28 07:08:33,
  `jni/arm64-v8a/libgojni.so` 35 702 176 Б) строка версии **подтверждена**. Запись «xray-core
  v26.11.9» в `docs/state/u1.md` и отчётах 41–44 — **устаревшая** (исправить в T12-13).
- `XTLS/Xray-core`: `releases/latest` = `v26.12.22`; `main` = `d58322b5` (2026-12-30, PR #7823).
- `hev-socks5-tunnel`: наш `d9dca26c` = **2.18.0**; upstream v2rayNG = **2.21.0** (`17c3cb8f`);
  последний тег `2.21.0`.
- Diff `clean-core → upstream/master`: **711** записей (src/main: 174 A / 142 D / 63 M / 10 R);
  upstream-only: `ui/tv` 59 (474 662 Б), `vm` 18, `ui/mobile` 27, `root` 5, `ui/shortcut` 5,
  `util` 5, `handler` 4, `res/layout` 1 (`widget_switch.xml`).
- Запреты в upstream `src/main`: `res/layout` 1; `policyGroup` — 12 файлов; `V2rayConfigManager` —
  строка лога в `CoreOutboundBuilder.kt:714,877`; `println(` — `util/LogUtil.kt:59`;
  `V2RayVpnService`/`DIAG`/`.protect(`/Binding/RecyclerView — **0**.
- Сухой merge (`git merge-tree --write-tree clean-core upstream/master`): **134** конфликта —
  content 50, modify/delete 39, file location 23, rename/delete 16, add/add 4,
  directory rename split 2.
- Версии: наш `agp 9.4.1` / `kotlin 2.4.20` / `composeBom 2026.09.00` / Gradle `9.8.0` /
  `coil 3.6.3` / `compileSdk = 37` / SDK: `android-36`, `android-37.0`, NDK `28.2.13676358`,
  build-tools 35/36; upstream — `agp 9.5.3` / `kotlin 2.5.0` / `composeBom 2026.12.00` /
  Gradle `9.9.4` / `coil 3.7.0` / `compileSdk { release(37) { minorApiLevel = 1 } }` /
  `ndkVersion 30.0.16248370` / `tvMaterial 1.1.0` / версия `769`/`2.4.9`; наш `750`/`2.3.10`.
- Масштаб тем: TV/D-pad 20, сборка/депсы/CI 38, переводы 15, релизы 15, подписки/импорт 22,
  DNS/маршруты 11, root 6, сабмодуль 9, hev 5, рефакторинг UI/VM 7, ядро/форматы ~25.

**Следующий номер отчёта — 89**, этап 2 T12 (реализация по плану §6). Первые шаги: **T12-1**
(ветка `clean-core-upstream-20261230`) → **T12-2** (Q-2: ничего не поднимать) → **T12-3**
(`git merge --no-commit --no-ff upstream/master`, drop-list §6.0, проверки фазы 1) → **T12-12**
(хвосты T11: D87-1 в `ui/main/HomeScreen.kt:152`, C10/C11/C12/«Настройки») → далее T12-4…T12-14.

**Ключевые файлы/строки для работы:** `V2rayNG/app/build.gradle.kts:16-17` (версия), `:52-70`
(флейворы `fdroid`/`playstore`/`tv`), `:137` (`compose = true`); `V2rayNG/gradle/libs.versions.toml`
(версии); `V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/HomeScreen.kt:152` (D87-1);
`ui/compose/Dpad.kt` (144), `ui/compose/DpadBackPolicy.kt` (97), `ui/main/HomeGate.kt` (361);
`handler/SettingsManager.kt` (`getSocksPort`/`parseDnsServers` — T1/U1-3);
`core/CoreOutboundProtocolBuilder.kt:138` (тег лога — образец замены `V2rayConfigManager`);
`util/LogUtil.kt:59,90,93` (`println` — не переносить upstream-версию);
`V2rayNG/app/libs/libv2ray.aar` (55 085 098 Б, v26.12.22);
`.gitmodules` (`AndroidLibXrayLite` `00e805b`, `hev-socks5-tunnel` `d9dca26c`).

**Ограничения этапа 1, которые не нарушались:** код/ресурсы/сабмодули/устройство не трогались;
Gradle/make не запускались; коммитов, веток и пушей нет; `docs/sub.md`, `docs/sub-nodes.b64`,
`docs/sub-nodes.txt` не читались.

