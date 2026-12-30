# Отчёт 89-аддендум — T12: свип 214 коммитов upstream по трём темам владельца + проверка «версия ядра новая»

Дата: 2026-12-30. Ветка `clean-core-upstream-20261230`, HEAD `062d310b`. **Только чтение**: код,
ресурсы, сабмодули не менялись, Gradle/make не запускались, устройство `ca8fcf7` не трогалось,
коммитов/пушей нет. Объекты upstream читались через `git show <sha>` / `git log --name-only` /
`git show --stat` (refs/remotes/upstream/master = `49a17b3d`), параллельная правка другого агента в
рабочем дереве не затрагивалась. Отчёт: `docs/reports/89-t12-addendum-sweep.md`;
trace: `tmp-agents/trace-89-addendum.md`. `docs/reports/89-t12-upstream-xray-fix.md` и
`docs/state/t12.md` не трогал.

## §1. Цель и источники

**Поручение владельца (дословно):** «Напиши ему еще так, что нам помимо нагона основного репозитория
от 2dust надо было еще нагнать androidlibxrayLite или как оно там, субмодуль крч, чтобы версия ядра
была новой, и если есть от hevsocks чёт там. И типа проверить, нет ли в этих 200 коммитах с копейками
изменения логики парсинга подписики и т.д. какого-нибудь нового хз, маршрута что-ли не знаю. Чет
типа чего-нибудь нового для ядра и т.д.»

Три вопроса: (1) свежесть ядра и сабмодулей; (2) есть ли в 214 коммитах изменения логики парсинга
подписки/импорта; (3) есть ли изменения маршрутизации/DNS/правил и чего-то нового для ядра, чего нет
в плане T12-4…T12-11.

**Источники:**

| Что | Файл / команда |
|---|---|
| Отчёт 88 (факты, субмодули, обзор 214, план T12-1…T12-14, §6.2 «чего не делаем») | `docs/reports/88-t12-upstream-xray-recon.md` (725 стр.) |
| Отчёт 89 (партии 1–2: merge-коммит с drop-list, T12-12/13/14, 6 additive-файлов) | `docs/reports/89-t12-upstream-xray-fix.md` (580 стр.) |
| Список 214 коммитов | `tmp-agents/t12-upstream-214.txt` (214 стр.) |
| 711 строк `diff --name-status` | `tmp-agents/t12-diff-ns.txt` |
| U1 (что фактически взято в U1-1…U1-10 и что — «не применимо») | `docs/state/u1.md`, `docs/reports/41/42/43-u1-upstream-fix*.md` |
| Детали коммитов | `git log --reverse --format="@@%h\|%ad\|%s" --date=short --name-only a4dd3d08..upstream/master` (214 коммитов, 1454 строки) |
| Субмодуль ядра и гиго-модуль xray | `git submodule status`, `git -C AndroidLibXrayLite …, go.mod`, `git ls-remote`, GitHub API `/releases/latest` |
| `hev-socks5-tunnel` | `git -C hev-socks5-tunnel describe --tags`, `git -C hev-socks5-tunnel log --oneline 2.18.0..2.21.0` |

**Диапазон свипа.** Диапазон `clean-core-upstream-20261230..upstream/master` дал **0** коммитов:
merge уже закоммичен, `upstream/master` — предок ветки. Поэтому свип сделан по исходному диапазону
`a4dd3d08..upstream/master` = **214 коммитов** (`git rev-list --count` = 214, совпадает с отчётом 88 и
поручением): от merge-base `a4dd3d08` («up 2.3.10») до `49a17b3d` («up 2.4.9»).

## §2. Субмодули / ядро (проверка «версия ядра новая»)

### 2.1. Факты (команды и вывод, 2026-12-30, сеть напрямую)

**`git submodule status`** (в `E:\v2rayNG`):

```
 00e805b705cbdb1bd935450e62bdf56558241e3c AndroidLibXrayLite (v26.11.9-8-g00e805b)
 d9dca26c7ad0e494492244f0309e80ee583e739e hev-socks5-tunnel (2.18.0)
```

**AndroidLibXrayLite — обновлять нечего:**

| Проверка | Вывод |
|---|---|
| `git ls-remote https://github.com/2dust/AndroidLibXrayLite.git HEAD refs/heads/main refs/tags/v26.12.22` | `00e805b705cbdb1bd935450e62bdf56558241e3c` HEAD; `… refs/heads/main`; `… refs/tags/v26.12.22` — **все три = `00e805b…`** |
| `git -C AndroidLibXrayLite log -1 --format="%H%n%ad%n%s"` | `00e805b705cbdb1bd935450e62bdf56558241e3c` / `Wed Dec 23 10:45:32 2026 +0800` / «Update Xray core and stats integration» |
| `git -C AndroidLibXrayLite describe --tags` | **`v26.12.22`** |
| `AndroidLibXrayLite/go.mod` | `go 1.27`; `github.com/xtls/xray-core v1.260327.1-0.20261222153708-cb0b20ee851d` → ядро `cb0b20ee851d` |

**xray-core — уже последний релиз:**

| Проверка | Вывод |
|---|---|
| GitHub API `/repos/XTLS/Xray-core/releases/latest` | `tag_name` = **`v26.12.22`**, published 2026-12-22T15:39:31Z |
| `git ls-remote --tags https://github.com/XTLS/Xray-core.git "refs/tags/v26.12*" "refs/tags/v26.11*"` | `676eaf66… refs/tags/v26.11.9`, **`cb0b20ee851d7fd68a903756b0c6ae3cd6486349 refs/tags/v26.12.22`** — совпадает с `go.mod` сабмодуля |
| Строка версии в `V2rayNG/app/libs/libv2ray.aar` | `github.com/xtls/xray-core\tv1.260327.1-0.20261222153708-cb0b20ee851d` в `jni/arm64-v8a/libgojni.so` (проверено в отчёте 88 §2.2, там же размеры AAR 55 085 098 Б) |

Т.е. в приложении **уже работает xray-core v26.12.22**, а не «v26.11.9» (ошибка записей U1
исправлена в партии 2 отчёта 89: `docs/state/u1.md` и `docs/state/t12.md`).

**Почему «Update AndroidLibXrayLite» в 214 коммитах (9 шт.) ничего не меняют.** Коммиты
`a258ba8b`, `58ca4cfe`, `c8f373bd`, `fa30dc1a`, `0975991b`, `bfb299a4`, `ceafeb07`, `ea08ab06`,
`38c7948d` — это бампы указателя сабмодуля внутри upstream; последний (`38c7948d`, 2026-12-23) и ведёт
к `00e805b`. Наш указатель уже `00e805b`, поэтому все 9 покрыты одной строкой «наше = upstream».

**hev-socks5-tunnel — отстаём на 3 минорных версии:**

| Проверка | Вывод |
|---|---|
| `git -C hev-socks5-tunnel describe --tags` | **`2.18.0`** (`d9dca26c`, «HevConfig: Bump up to 2.18.0.») |
| `git -C hev-socks5-tunnel tag -l "2.2*"` | локально есть теги до **`2.21.0`** включительно (`2.19.0…2.19.3`, `2.20.0`, `2.21.0`) — `fetch --tags` в сабмодуле не потребовался |
| `git -C hev-socks5-tunnel log --oneline 2.18.0..2.21.0` | **91 коммит** (от `069c3ee` до `74a76b9` «HevConfig: Bump up to 2.21.0.») |
| В upstream 2dust | 5 коммитов: `552cc242` (2.19.1) → revert `1b78a510` → `0f961c54` (2.19.3) → `9d580255` (2.20.0) → `17c3cb8f` (2.21.0, 2026-12-15) |

**Что реально изменилось в 2.18.0..2.21.0 (по логу, сгруппировано):**

- **Конфиг/версии:** `HevConfig: Bump up to 2.19.0/2.19.1/2.19.2/2.19.3/2.20.0/2.21.0`; `HevConfig: Add
  configs for tunnel offloads`, `HevConfig: Use macros for constant definitions` (новые ключи
  конфига!), `max-session-count` (`9bb1035`, `867e1e5` off-by-one), `wintun-ring-capacity` (Windows).
- **Новые опции/тайминги:** `HevSocks5SessionUDP: Add two-stage timeout for new sessions` (`5510895`,
  `conf/main.yml` +2 ключа), `b047d23`/`1aeea18` (оптимизация UDP/TCP send/recv), offloads
  (`767401d`, `b1ce1e6` jumbo segments, `3f72d3d` копирование TCP-заголовков в linear-часть,
  7d60461 configs for offloads).
- **Память/стаки:** серия «release idle stack memory» / «swap out the stack while idle» /
  «keep the stack released while idle» (`9b2c232`, `1883645`, `2442a20`, `5a9a6d7`, `0bdd856`),
  `HevTaskSystem` обновления (12+ бампов), `70bced9` compact small packets, `b75cdde` отключение
  memory allocator slice.
- **Фиксы корректности:** `77231cf`/`4702e9a` «Fix small TCP writes stalling up to 250 ms (delayed
  ACK)», `d8a32b2` «Disable Nagle on both relayed sides», `e383949` «Fix tunnel stop hanging on
  sessions that were just opened», `da78370` «Fix hang when a session task can't be created»,
  `fc3f900` (адрес UDP-фрейма по фактической длине), `6bbb7a7` (проверка длины адреса при
  коалесцинге датаграмм), `f95ab69` (фиксированный буфер датаграмм), `a825da0` (fallback на меньшие
  TCP-сегменты при ENOBUFS), `17057e2` (UDP: отправка по одной датаграмме при провале GSO),
  `149f7a2` (Harden query parsing в MappedDNS), `0166c47` (free узла тем же аллокатором),
  `a6aa701` (release read buffer on fini), `86e33de` (лог-fd), `23f0ee7` (не течь fd в up/down
  скрипты), `0ce6bcf` (release lwIP state on exit).
- **Third-party:** LwIP (7 бампов), YAML (3), HevTaskSystem (много).
- **Сборка/CI/Windows:** `15d810b` (merge workflows + snapshot release), `f25382d`, `cb1170d`
  (убрать MSYS2), `c20a190` (native Windows), `63ab28c` (disable stack clash protection),
  `2cdc169` (musl-cross), тесты (`8d4c6fd`, `786edc8`, `f619ff8`, `80957ec`, `3417a24`, `5dd258f`).

**Вывод по hev:** обновление 2.18.0 → 2.21.0 — это **не только бамп версии**: появились новые ключи
конфига (`conf/main.yml`: two-stage UDP timeout, offloads) и фиксы (delayed ACK, hang при
остановке, память). Для нас это по-прежнему **T12-11** (`make tunnel` ~3 мин + `make deploy` +
сверка ключей `hevc.conf` в нашем `service/TProxyService.kt` / `VpnBuilderHelper.kt` + прогон T1
(10807) и T9 (LAN sharing) на устройстве). Риск: неизвестные ключи в нашем генерируемом конфиге
не ломают парсер (`HevConfig` игнорирует незнакомое?), но новые дефолты (idle stack release,
Nagle off, delayed-ACK фикс) меняют поведение туннеля — нужна приёмка на устройстве.

### 2.2. Ответ владельцу (одной строкой каждому)

- **«Надо было нагнать AndroidLibXrayLite, чтобы версия ядра была новой»** — **уже самое свежее**:
  сабмодуль `00e805b` = `main` = тег **`v26.12.22`**; внутри xray-core `cb0b20ee851d` = тег
  **`v26.12.22`** = `releases/latest`; это подтверждено и собранным AAR. Обновлять нечего, `make core`
  не нужен (единственное, что новее — один нетегированный коммит `main` `d58322b5`, отчёт 88 §5,
  решение — не брать).
- **«И если есть от hevsocks чёт там»** — **да, есть**: `hev-socks5-tunnel` у нас `2.18.0`
  (`d9dca26c`), у 2dust `2.21.0` (`17c3cb8f`), разрыв 91 коммит с новыми ключами конфига и фиксами.
  Это задача **T12-11** (ещё не сделана; указатель сабмодуля в merge-коммите намеренно оставлен
  `d9dca26c`, отчёт 89 §1 п.2).
- **«Проверить, нет ли изменений логики парсинга подписики, маршрута, нового для ядра»** — см. §3–§6:
  в трёх темах **80** коммитов из 214; **9 пробелов** (в основном мелочи/тесты/UI-опции), ни одного
  крупного пропущенного блока логики, кроме `fcacb9cf` (JSON-подписки с дробными числами, 10 строк).

## §3. Свип 214 коммитов по трём темам владельца

### 3.1. Методика и счёт

Классификация — **по фактически изменённым файлам** (`git log --name-only`, 1454 строки), а не по
словам в subject: просмотрены все 214 коммитов (файлы + `git show --stat`, у спорных — полный diff).
Один коммит мог бы попасть в несколько тем; чтобы счёт сходился, каждый отнесён в **одну** основную
тему.

| Группа | Коммитов |
|---|---|
| **Тема 1 — парсинг подписки / импорт / форматы ссылок** | **31** |
| **Тема 2 — маршрутизация / DNS / правила** | **22** |
| **Тема 3 — новое для ядра (протоколы, DTO, транспорт, geo/base64/JSON ядра)** | **27** |
| Итого в трёх темах (уникальных) | **80** |
| Вне трёх тем (TV 22, сборка/CI/зависимости 32, релизы `up 2.x` 15, переводы/языки 15, рефакторинг `ui/mobile`+`vm` и «пережить пересоздание» 15, сабмодуль ядра 9, root 7, hev 5, прочее 14) | **134** |
| **Всего** | **214** |

### 3.2. Тема 1 — логика парсинга подписки и импорта (31 коммит)

| SHA | Дата | Тема (как в апстриме) | Что меняет (файлы) | Где учтено | Вердикт |
|---|---|---|---|---|---|
| `fcacb9cf` | 2026-10-06 | Keep fractional numbers when saving JSON array subscriptions (#6293) | `util/JsonUtil.kt` (+`ToNumberPolicy.LONG_OR_DOUBLE`, сериализатор `Double`: целое → Long, дробное — как Double), `t:JsonUtilTest.kt` (+24) | **нигде** | **пробел** (см. §5-G1) |
| `96333136` | 2026-11-24 | fix(http): prevent subscription header leaks across redirects (#6437) | `util/HttpUtil.kt` | **U1-1** | взято |
| `c2247269` | 2026-12-14 | Reject malformed download URLs before constructing OkHttp requests (#6628) | `util/HttpUtil.kt` | **U1-1** | взято |
| `4c76cc53` | 2026-11-10 | fix(fmt): split share link query pairs on the first '=' only (#6413) | `fmt/FmtBase.kt`, `t:FmtBaseTest`, `t:ShadowsocksFmtTest` | **U1-9** | взято |
| `7179f083` | 2026-10-28 | Use the default port for Hysteria2 links without a port (#6358) | `fmt/Hysteria2Fmt.kt`, тест | **U1-8** | взято |
| `b8d13bf5` | 2026-10-22 | Show subscription usage info box (traffic, expiry, support link) (#6333) | 25 файлов: `handler/SubscriptionInfoParser.kt`, `dto/entities/SubscriptionUsageInfo.kt`, `dto/GroupMapItem.kt`, `dto/entities/SubscriptionItem.kt`, `handler/AngConfigManager.kt`, `ui/main/MainSubscriptionInfo.kt`, `MainScreen/MainServerPager/MainActivity/MainContract`, строки | **additive** (парсер+DTO уже в merge-коммите, отчёт 89 §2.3) + **T12-8** (интеграция/UI) | запланировано |
| `f94e9978` | 2026-11-01 | Info box: infinity when no expiry; 'used / total' left-to-right in RTL (#6356) | `ui/main/MainSubscriptionInfo.kt` | **T12-8** (идёт вместе с инфо-боксом) | запланировано |
| `bb59a71c` | 2026-10-22 | fix(subscription): refresh main list after updating subscriptions (#6329) | `ui/subscription/SubscriptionsViewModel.kt` | **T12-8** | запланировано |
| `b6f19bbc` | 2026-12-24 | Set the destination subscription on imported v2rayN profiles (#6676) | `fmt/V2rayNFmt.kt` (`profile.subscriptionId = subId`) | **T12-8** (список отчёта 89 §6) | запланировано |
| `ecfc3891` | 2026-11-24 | fix(sub): skip unsupported `v2rayn://` entries instead of the whole batch (#6463) | `dto/V2rayNShareItem.kt`, `fmt/V2rayNFmt.kt`, тест | **T12-8** | запланировано |
| `d3d4c1ec` | 2026-11-24 | fix(sub): show proxy chain members for v2rayN subscription imports (#6500) | `fmt/V2rayNFmt.kt`, тест | **T12-8** (часть про chain — н/п) | запланировано |
| `141059d9` | 2026-11-13 | fix(chain): store proxy chain members as a list (#6438) | `core/CoreConfigContextBuilder.kt`, `dto/V2rayNShareItem.kt`, `ProfileItem.kt`, `fmt/V2rayNFmt.kt`, `SettingsManager.kt`, `ServerProxyChainActivity.kt` | U1: **«не применимо»** (в clean-core нет proxy-chain), отчёт 43 §U1-пробелы | осознанно пропущено |
| `b6ef9be4` | 2026-11-12 | fix(sub): stop duplicating subscription policy groups on every update (#6426) | `handler/MmkvManager.kt`, `handler/ProfileReplacement.kt`, тест | запрет clean-core (`policyGroup`), отчёт 88 §6.2 | осознанно пропущено |
| `eb148230` | 2026-12-22 | Preserve the load-balancing strategy of imported v2rayN policy groups (#6648) | `dto/V2rayNShareItem.kt`, `enums/BalancerStrategyType.kt`, `handler/MmkvManager.kt` | запрет clean-core (`policyGroup`, `BalancerStrategyType`) | осознанно пропущено |
| `591cc251` | 2026-11-26 | refactor(ui): remove subscription info card from main screen | 10 файлов: `ui/main/MainSubscriptionInfo.kt`, `MainActivity`, `MainContract`, `MainScreen`, `MainServerPager`, `MainViewModel`, `TvMainProfiles`, `TvProfileGroup`, `GroupMapItem`, тест | **T12-8** (перенос инфо-карточки в настройки подписки) | запланировано |
| `6e9dfe2a` | 2026-11-26 | feat(subscription): display traffic info and enhance update flow in SubSettingActivity | `ui/subscription/SubSettingActivity.kt`, `SubscriptionsViewModel.kt` | **T12-8** | запланировано |
| `30431ec2` | 2026-11-28 | Share subscription update dialog and logic | `ui/mobile/compose/SubscriptionUpdateDialog.kt` (новый), `SubSettingActivity`, `MainScreen`, `vm/{BaseViewModel,MainViewModel,SubscriptionUpdateViewModel,SubscriptionsViewModel}` | **T12-8** | запланировано |
| `4d4cb71a` | 2026-12-04 | Handle subscription updates in MainViewModel | `MainContract`, `MainScreen`, `vm/MainViewModel` | **T12-8** | запланировано |
| `10a9843d` | 2026-12-05 | Add advanced subscription update options | 20 файлов: `SubSettingActivity`, `SubscriptionUpdateDialog`, `MainImportMenu`, `MainScreen`, `TvMainTopBar`, `vm/{MainViewModel,SubscriptionUpdateViewModel,SubscriptionsViewModel}`, строки ×10 | **T12-8** | запланировано |
| `a947749b` | 2026-12-05 | Add per-subscription refresh button | `ui/mobile/SubSettingActivity.kt` | **T12-8** | запланировано |
| `1d28f586` | 2026-12-06 | Add post-test cleanup and sorting switches | `ui/mobile/SettingsActivity.kt` (+14) | **T12-8** | запланировано |
| `4395e2d1` | 2026-12-06 | Refresh group tabs after subscription updates | `AppConfig.kt`, `service/SubscriptionUpdateService.kt`, `MainContract`, `vm/MainViewModel` | **T12-8** | запланировано |
| `15811812` | 2026-12-14 | Reuse cached profiles when switching subscription groups (#6616) | `vm/MainViewModel.kt` | **T12-8** | запланировано |
| `904c9ace` | 2026-11-23 | Find imported profiles in the Default group (#6443) | `ui/main/MainViewModel.kt` | **T12-8** | запланировано |
| `35976757` | 2026-11-23 | fix(import): refresh Main after external imports complete (#6440) | `ui/UrlSchemeActivity.kt`, `ui/main/MainActivity.kt` | **T12-8** | запланировано |
| `fe8f0315` | 2026-12-15 | Keep the default group when importing a link or QR code (#6635) | `handler/AngConfigManager.kt`, `t:SubscriptionIndexTest.kt` (+71) | **T12-8** | запланировано |
| `37f3b516` | 2026-12-07 | Add tests for proxy configuration formats | 8 тестов: `fmt/{CustomFmt,CustomOutboundFmt,MasqueFmt,SocksFmt,TrojanFmt,VlessFmt,VmessFmt,WireguardFmt}Test.kt` (+737) | **нигде** | **пробел** (§5-G3) |
| `acd876d0` | 2026-12-23 | Improve Base64 decoding compatibility | `util/Utils.kt` (декодер: padding/URL-safe/переносы), `t:UtilsTest.kt` (+40) | **T12-10** | запланировано |
| `c5d9141f` | 2026-12-23 | Extract Base64 utility | 15 файлов: `util/Base64Util.kt` (новый), `ShadowsocksFmt`, `SocksFmt`, `V2rayNFmt`, `VmessFmt`, `AngConfigManager`, `SubscriptionInfoParser`, `MainActivity`, `Utils`, тесты | **additive** (`util/Base64Util.kt` уже в merge-коммите) + **T12-10** (свести с нашим `EncodingUtils`) | запланировано |
| `eedb287c` | 2026-10-22 | Redesign subscription group tabs as a floating pill bar with count badges (#6336) | `ui/main/MainGroupTab.kt` | **нигде** | **пробел** (§5-G5, UI) |
| `eed5e2d7` | 2026-12-01 | feat: scroll to top automatically after sorting by test results (#6517) | `ui/mobile/main/component/MainServerPager.kt`, `vm/MainViewModel.kt` | **нигде** | **пробел** (§5-G6, UI) |

Итог по теме 1: **изменения логики парсинга/импорта есть** — 31 коммит. Крупные блоки: парсер
`Subscription-Userinfo`/`Profile-Title` (уже additive), расширенные опции обновления подписки
(`10a9843d`), общий диалог обновления (`30431ec2`), кнопка обновления у подписки (`a947749b`),
кэш профилей (`15811812`), импорт `v2rayn://` (устойчивость `ecfc3891`, `d3d4c1ec`, `fe8f0315`,
`b6f19bbc`), Base64 (`acd876d0`/`c5d9141f`), JSON-подписки с дробными числами (`fcacb9cf` — **не
покрыт**). Всё, кроме 3 пробелов выше, распределено по U1-1/U1-8/U1-9, additive и T12-8/T12-10.

### 3.3. Тема 2 — маршрутизация / DNS / правила (22 коммита)

| SHA | Дата | Тема | Что меняет (файлы) | Где учтено | Вердикт |
|---|---|---|---|---|---|
| `5fa043e9` | 2026-11-25 | Fix DNS and add features (#6522) | 16 файлов: `core/{CoreConfigManager,CoreConfigContextBuilder}`, `dto/{V2rayConfig,CoreConfigContext}`, `AppConfig`, `ui/settings/SettingsActivity`, строки ×10 | **U1-6** (DNS-часть; policy-часть не берём) | взято |
| `ef06bac9` | 2026-11-16 | Fix dns (#6462) | `core/CoreConfigManager.kt`, `dto/V2rayConfig.kt` | **U1-6** | взято |
| `35f5c4e5` | 2026-11-01 | Try fix dns (#6376) | `core/CoreConfigManager.kt`, `dto/V2rayConfig.kt` | **U1-6** | взято |
| `d4c3c796` | 2026-11-23 | Fix (#6483) | `core/CoreConfigManager.kt`: у DNS-сервера для `cnDomains` убран `expectIPs = geoipCn` (1 строка) | **T12-7** | запланировано |
| `8b4e966a` | 2026-11-26 | Fix (#6532) | `core/CoreConfigContextBuilder.kt` (`calculateRoutingRegionForDns`: только `enabled`-rulesets и оба `outboundTag == direct`), `core/CoreConfigManager.kt` (`buildDnsFromRoutingRules(... excludeRegionDomains)`, `buildDnsValidateRegionFromRoutingRules(... validateRegion)`) | **T12-7** | запланировано |
| `9c71c260` | 2026-11-24 | Bug fix | `AppConfig.kt` (`EXTRA_REFRESH_AFTER_IMPORT`), `ui/UrlSchemeActivity.kt`, `ui/main/MainActivity.kt` (общий extra для `onNewIntent`) | **T12-7** | запланировано |
| `1379905a` | 2026-11-30 | fix: trim whitespace when parsing comma-separated DNS settings (#6556) | `handler/SettingsManager.kt`, `t:handler/DnsServerListTest.kt` | **U1-3** | взято |
| `8bc76fc4` | 2026-12-14 | Skip process-scoped rules when no UID can match (#6615) | `core/CoreConfigManager.kt`, `t:CoreConfigProcessRuleTest.kt` | **U1-7** | взято |
| `200225f7` | 2026-12-14 | Keep app-specific routing exceptions out of global DNS and LAN policy (#6614) | `core/{CoreConfigContextBuilder,CoreConfigManager}`, `dto/entities/RulesetItem.kt`, `handler/SettingsManager.kt`, `t:GlobalRuleScopeTest.kt` | **U1-7** | взято |
| `71631de1` | 2026-11-25 | Keep routing rule IDs unique after import (#6530) | `dto/entities/RulesetItem.kt` (+18), `handler/SettingsManager.kt`, `ui/routing/RoutingSettingsViewModel.kt` | **T12-9** | запланировано |
| `43c8b43e` | 2026-11-24 | feat(routing): support importing rulesets from network URL in clipboard and QR code | `ui/routing/RoutingSettingActivity.kt`, `RoutingSettingsViewModel.kt` | **T12-9** (у нас нет `ui/routing` — адаптировать) | запланировано |
| `a2f558da` | 2026-12-14 | Report failed routing rule imports and preset writes (#6629) | `handler/SettingsManager.kt`, `ui/mobile/RoutingSettingActivity`, `ui/mobile/compose/Components.kt`, `vm/RoutingSettingsViewModel` | **T12-9** | запланировано |
| `5356020c` | 2026-12-15 | Recover when storage rejects a routing rule list edit (#6611) | `vm/RoutingSettingsViewModel.kt` | **T12-9** | запланировано |
| `58fd1382` | 2026-12-08 | Preserve unchanged domains in the phone routing editor (#6595) | `ui/mobile/RoutingEditActivity.kt` | **T12-9** (адаптировать/пропустить, см. §5-G4) | запланировано |
| `600bb254` | 2026-12-13 | Apply Per-app Routing switch changes to the running service (#6609) | `vm/PerAppProxyViewModel.kt` (27 строк) | **T12-7** | запланировано (проверить наш per-app) |
| `6fe3893b` | 2026-10-06 | Fix policy group fallback isolation (#6283) | `core/CoreConfigManager.kt` | запрет clean-core (`policyGroup`) | осознанно пропущено |
| `3a363e9c` | 2026-12-09 | Update Iran-v2ray-rules source to FDeghy fork (#6596) | `AppConfig.kt`: `GEO_FILES_SOURCES` `Chocolate4U/Iran-v2ray-rules` → `FDeghy/Iran-v2ray-rules` | **нигде** | **пробел** (§5-G2) |
| `756eb85a` | 2026-12-01 | Persist the dynamic SOCKS port | `AppConfig.kt`, `handler/SettingsManager.kt` | решение 4 U1: конфликт с T1 (10807/10808) — **не берём** | осознанно пропущено |
| `6e3945ec` | 2026-11-10 | Filter editable dropdown options by typed text (#6390) | `ui/compose/FormFields.kt`, `t:ui/compose/FormFieldsTest.kt` | **нигде** | **пробел** (§5-G7, UI) |
| `4ea9bd95` | 2026-11-11 | Use dialogs to select outbound profiles | `ui/routing/RoutingEditActivity.kt`, `ui/server/ServerGroupActivity.kt`, `ServerProxyChainActivity.kt`, `ui/subscription/SubEditActivity.kt` | **нигде** | **пробел** (§5-G4, UI; у нас нет `RoutingEditActivity`/`ServerGroupActivity`/`ServerProxyChainActivity`) |
| `25e69438` | 2026-11-11 | Add searchable proxy chain member selection | `ui/compose/ServerSelectListDialog.kt` (новый), `ui/server/ServerProxyChainActivity.kt` | **нигде** | **пробел** (§5-G4; proxy-chain в clean-core нет) |
| `3d1063ac` | 2026-11-11 | Adjust UI | `ui/server/ServerProxyChainActivity.kt` | **нигде** | осознанно пропущено (proxy-chain) |

Итог по теме 2: DNS/маршрутизация в 214 коммитах действительно менялись, но **вся логика ядра**
уже разобрана в U1-3/U1-6/U1-7 (DNS-пакет `5fa043e9`/`ef06bac9`/`35f5c4e5`, trim DNS, per-app
исключения, process-scoped правила). Сверх U1 осталось: 6 мелких правок (T12-7), 5 правок
редактора правил (T12-9) и 5 пробелов (2 содержательных — `3a363e9c` geo-source, `6e3945ec`
dropdown — и 3 UI-editor'а).

### 3.4. Тема 3 — новое для ядра (27 коммитов)

| SHA | Дата | Тема | Что меняет (файлы) | Где учтено | Вердикт |
|---|---|---|---|---|---|
| `0969f2ad` | 2026-11-13 | feat: synchronize V2rayConfig with Xray-core (#6434) | `dto/V2rayConfig.kt` | **U1-5** | взято |
| `b925a50a` | 2026-12-25 | Migrate `blackhole` to `freedom` outbound with blocking `firewall` (#6683) | `assets/v2ray_config*.json`, `dto/V2rayConfig.kt` | **U1-5** | взято |
| `5cb002f6` | 2026-11-01 | fix: crash on WireGuard profiles with empty remote DNS (#6379) | `core/CoreOutboundBuilder.kt` | **U1-2** | взято |
| `ffc96144` | 2026-10-06 | feat(wireguard): add features from the new core version (#6290) | `core/CoreOutboundBuilder.kt`, `dto/V2rayConfig.kt`, строки ×9 | **T12-7** | запланировано |
| `e10fafe6` | 2026-11-08 | Fix udphop (#6417) | `core/CoreOutboundBuilder.kt`, `dto/V2rayConfig.kt` | **T12-7** | запланировано |
| `3a2af091` | 2026-11-26 | feat: add global port hopping interval setting | 14 файлов: `AppConfig`, `core/CoreOutboundBuilder`, `handler/SettingsManager`, `ui/settings/SettingsActivity`, строки ×9 | **T12-7** | запланировано |
| `ae441e51` | 2026-11-10 | Support gecko obfs for Hysteria 2 (#6406) | 17 файлов: `CoreOutboundBuilder`, `V2rayConfig`, `ProfileItem`, `fmt/Hysteria2Fmt`, `ui/server/ServerHysteria2Activity`, `ServerUiState`, строки | **U1-8** | взято |
| `278d6ec7` | 2026-12-15 | Clear stale Gecko packet sizes when changing Hysteria2 obfuscation (#6646) | `ui/mobile/server/ServerHysteria2Activity.kt` | **T12-7** | запланировано |
| `33737a3b` | 2026-11-10 | Add certificate pin fetching for Hysteria2 | `ui/server/ServerHysteria2Activity.kt` | **U1-8c**: уже есть в нашем `CertificateFingerprintManager.fetchForManualFill` (отчёт 43 §U1-8c); UI-ветка удалена чисткой | взято по смыслу / UI н/п |
| `07d95c11` | 2026-12-22 | Discard stale certificate lookups and use the same guard for Hysteria2 (#6651) | `ui/mobile/server/ServerHysteria2Activity.kt`, `vm/ServerViewModel.kt` | **U1-8c**: не применимо (нет `vm/ServerViewModel`), отчёт 43 §115/§274 | осознанно пропущено |
| `fe332510` | 2026-11-30 | Preserve SNI when fetching certificate fingerprints (#6553) | `handler/CertificateFingerprintManager.kt` | **U1-8** | взято |
| `1b45020c` | 2026-11-11 | add support for importing custom outbound configurations from JSON and editing them (#6401) | `core/{CoreConfigContextBuilder,CoreConfigManager}`, `dto/{CoreConfigContext,entities/ProfileEntry}`, `enums/EConfigType`, `extension/_Ext`, `fmt/CustomOutboundFmt.kt` (новый), `handler/{AngConfigManager,SettingsManager}`, `ui/main/MainActivity`, +2 | **T12-6** (+ `dto/entities/ProfileEntry.kt` уже additive) | запланировано |
| `b17fd69d` | 2026-11-11 | feat(profile): add MASQUE (+WARP) protocol support (#6402) | 25 файлов: `AndroidManifest.xml`, `AppConfig`, `core/CoreOutboundBuilder`, `dto/V2rayConfig`, `ProfileItem`, `enums/{EConfigType,NetworkType}`, `fmt/MasqueFmt.kt` (новый), `handler/{AngConfigManager,CertificateFingerprintManager}`, `ui/server/*`, строки | **T12-5** | запланировано |
| `9a60ca10` | 2026-11-26 | Add xdrive transport support (#6464) | 20 файлов: `AppConfig`, `core/{CoreConfigManager,CoreOutboundBuilder}`, `dto/V2rayConfig`, `ProfileItem`, `enums/NetworkType`, `ui/server/{BaseServerActivity,ServerUiState}`, строки | **T12-5** | запланировано |
| `679d634b` | 2026-12-23 | Mux (#6534) | 28 файлов: `assets/v2ray_config*.json`, `AppConfig`, `core/{CoreConfigManager,CoreOutboundBuilder}`, `dto/{V2rayConfig,V2rayNShareItem,ProfileItem}`, `handler/SettingsManager`, `ui/mobile/SettingsActivity`, fmt-ы, строки | **T12-4** | запланировано |
| `4bdf0b31` | 2026-12-25 | Update Mux translation resource keys | `res/values{,-ps,-pt-rBR,-pt-rPT}/strings.xml` | **T12-4** (строки) | запланировано |
| `9ec203cb` | 2026-12-15 | Reset incompatible TCP and KCP headers on transport change (#6645) | `ui/mobile/server/BaseServerActivity.kt` | **T12-7** | запланировано |
| `9e09f9bd` | 2026-12-22 | Exclude inactive XHTTP extras from saved outbound profiles (#6650) | `ui/mobile/server/ServerUiState.kt` | **T12-7** | запланировано |
| `8b3145d4` | 2026-12-18 | Preserve unfinished outbound values when restoring the editor (#6644) | `ui/mobile/server/ServerUiState.kt` | **T12-7** | запланировано |
| `fc926f52` | 2026-11-01 | ui(wireguard): clearer hint for the remoteDNS field + locales (#6381) | `fmt/WireguardFmt.kt`, `ui/server/ServerWireguardActivity.kt`, строки ×12 | **нигде** | **пробел** (§5-G8, UI-мелочь) |
| `e75dd93e` | 2026-11-10 | ui(wireguard): clearer hint for the local address field + locales (#6391) | `core/CoreOutboundBuilder.kt`, `fmt/WireguardFmt.kt`, `ui/server/{ServerUiState,ServerWireguardActivity}`, строки ×14 | **нигде** | **пробел** (§5-G8) |
| `0b1ae2ae` | 2026-11-10 | Show connection delay before IP lookup | `core/CoreServiceManager.kt`, `ui/main/MainViewModel.kt` | **нигде** | **пробел** (§5-G9) |
| `56897a6c` | 2026-12-22 | Retry missing Geo assets from the previous GitHub release (#6658) | `util/HttpUtil.kt`, `vm/UserAssetViewModel.kt` | **T12-10** (у нас нет UserAsset — н/п, §5) | запланировано / н/п |
| `4c122425` | 2026-12-14 | Preserve downloaded assets when saving a source fails (#6630) | `handler/MmkvManager.kt`, `ui/mobile/UserAssetUrlActivity`, `ui/tv/assets/TvUserAssetUrlActivity`, `vm/UserAssetUrlViewModel` | **T12-10** (н/п без UserAsset) | запланировано / н/п |
| `1e5c694e` | 2026-12-13 | Keep downloaded assets when saving an unchanged source (#6610) | `vm/UserAssetUrlViewModel.kt` | **T12-10** (н/п) | запланировано / н/п |
| `dedecf31` | 2026-11-10 | Fix geo asset replacement reporting success on rename failure (#6419) | `ui/userasset/UserAssetViewModel.kt`, тест | **T12-10** (н/п) | запланировано / н/п |
| `0a55a90f` | 2026-11-25 | feat(userasset): add downloading indicator for geo files | `ui/userasset/{UserAssetActivity,UserAssetViewModel}.kt`, тест | **T12-10** (н/п) | запланировано / н/п |
| `acd876d0` | 2026-12-23 | Improve Base64 decoding compatibility | `util/Utils.kt`, `t:UtilsTest.kt` | **T12-10** (учтён в теме 1, не входит в 27) | запланировано |
| `c5d9141f` | 2026-12-23 | Extract Base64 utility | см. тему 1 | **additive** + **T12-10** (учтён в теме 1, не входит в 27) | запланировано |

**Ключевой факт для владельца по «новому для ядра»:** всё «ядерное» (DTO↔xray `0969f2ad`,
`freedom.firewall` `b925a50a`, Mux, xdrive, MASQUE/WARP, custom outbound JSON, WireGuard-фичи,
port-hopping/udphop, Hysteria2 gecko/cert-pin, Base64) **уже есть в плане** (U1-2/U1-5/U1-8 и
T12-4/T12-5/T12-6/T12-7/T12-10). Не покрыты только: JSON-дробные (`fcacb9cf`), тесты форматов
(`37f3b516`), подсказки WireGuard (`fc926f52`, `e75dd93e`), «delay before IP lookup» (`0b1ae2ae`) и
geo-источник (`3a363e9c`).

### 3.5. Вне трёх тем (134 коммита) — краткая сводка

| Группа | Кол-во | Коммиты (ключевые) | Статус |
|---|---|---|---|
| Сборка / зависимости / CI | 32 | `143ab036`, `3165bcf4`, `d4720e23`, `d341c6c0`, `3e25909b` (wrapper), `9a7df0d0`/`2ce6c64c` (AGP 9.5.0/9.5.2), `9875fb1e` (Kotlin 2.5.0), `25e77a7a`/`f0957d51` (Compose BOM), `115f35f0` (AGP-10 prep), `16268645` (guard AAR↔сабмодуль → **T12-13, сделано**), бампы actions/библиотек, `d14cbbdc`/`9e94b1fc`/`651b5b30`/`cfb8df03` (`test.yml`) | Q-2: тулчейн не поднимаем; `16268645` взят в T12-13 |
| TV UI (part 1 + Batch 1–8 + settings/revert) | 22 | `c84896f7`, `93f2d225`, `71784daf`(revert), `4c120d7d`, `db8eebb7`, `33a36959`, `07b7cf59`, `8ac254ad`, `0e757b55`, `2ca7da8c`, `d0c7d9b4`, `40c85cc9`, `86338171`, `dd335351`, `ded725c3`, `deb7dfa0`, `387da8c2`, `ff2affcc`, `8ed89dd6`, `d1aca641`, `66e00376`, `c4d3edd5` (языки → см. ниже) | Q-8: `ui/tv/**` не берём (наш T11) |
| Переводы / языки | 15 | `36874367`+revert `44a56f56`, `e1b190d8`, `59ff8760`, `40b8706c`, `92fe7e98`, `2e5b39c7`, `047199dc`, `39bcc141`, `986ab30e`, `a8a12b90`, `1bf35b60`, `423e852a`, `9428ea82`, `d9e46006`; `c4d3edd5` (Language enum → опции UI) | Q-7: переводы не берём; `c4d3edd5` → **T12-10** |
| Релизы `up 2.x` | 15 | `e1b73f2f` 2.3.11 … `49a17b3d` 2.4.9 (во всех — только `app/build.gradle.kts`) | **T12-14** (версия уже `2.4.9`/`769`) |
| Рефакторинг `ui/mobile/**` + `vm/**` и «пережить пересоздание» | 15 | `409ce5c1`, `38efb0b3`, `f94622ac`, `71261914`, `e0df2645`, `1f46fff2`, `bf6e1161`, `e6112dec`, `ca405b63`, `f412d381`, `20d72732`, `b06061ed`, `7aada95d`, `a31bb97d`, `f5a0ce6f` | Q-8: архитектурно чужие; см. §5 про `1f46fff2` |
| Сабмодуль `AndroidLibXrayLite` | 9 | `a258ba8b`, `58ca4cfe`, `c8f373bd`, `fa30dc1a`, `0975991b`, `bfb299a4`, `ceafeb07`, `ea08ab06`, `38c7948d` | **U1-4** / уже `00e805b` |
| Root | 7 | `61c4e40e`, `4c9c9afd`, `1828b827`, `5f7031fa`, `a272f0e8`, `d999b932`, `c5b59512` | у нас нет root-контура |
| `hev-socks5-tunnel` | 5 | `552cc242`, `1b78a510`, `0f961c54`, `9d580255`, `17c3cb8f` | **T12-11** |
| Прочее | 14 | `4a1510eb` (виджет), `6214bc19`, `adabaa84`, `a66365cf`, `89f0f3a1`/`cc074f0b` (полоса подключения), `4a17f084` (снекбары → in-app), `a5e0be0c`, `a6f3ec05`, `69437bf4`, `bef99868`, `2f0eff6c`, `9d1cfada` (язык после холодного старта), `1aa63296` (удалить `GEMINI.md`/`CLAUDE.md` — решение 6 U1: не берём) | Q-5/UI-слой; `4a17f084` → отложено (Q-5) |
| **Итого** | **134** | | |

## §4. Что уже взято в U1 (U1-1…U1-10) и в партиях 1–2 — закрыто

| Задача | Коммиты / SHA | Что перенесено | Статус |
|---|---|---|---|
| **U1-1** | `96333136`, `c2247269` | `util/HttpUtil.kt`: заголовки подписки не текут через редиректы; отклонение битых download-URL до OkHttp | закрыто |
| **U1-2** | `5cb002f6` | `core/CoreOutboundBuilder.kt`: WireGuard с пустым remote DNS не падает (fallback на IPv4 дефолт) | закрыто |
| **U1-3** | `1379905a` | `handler/SettingsManager.kt`: trim в `parseDnsServers` | закрыто |
| **U1-4** | `00e805b` (= `v26.12.22`) + 9 бампов сабмодуля | ядро xray-core `cb0b20ee851d` = `v26.12.22`; пересборка не требуется | закрыто |
| **U1-5** | `0969f2ad`, `b925a50a` | `dto/V2rayConfig.kt` синхронизирован с xray-core; `blackhole` → `freedom` + `firewall` | закрыто |
| **U1-6** | `5fa043e9`, `ef06bac9`, `35f5c4e5` | DNS-пакет: билдеры DNS, валидация региона, `dns.hosts`, опции настроек (без policy-части) | закрыто |
| **U1-7** | `8bc76fc4`, `200225f7` | process-scoped правила без UID; app-specific исключения не вытекают в глобальный DNS/LAN | закрыто |
| **U1-8** (+8c) | `7179f083`, `ae441e51`, `fe332510`, `33737a3b`, `07d95c11` | Hysteria2: дефолтный порт, gecko obfs, SNI при cert-pin; `33737a3b` уже есть в нашем `CertificateFingerprintManager`; `07d95c11` — н/п (нет `vm/ServerViewModel`) | закрыто (с оговоркой) |
| **U1-9** | `4c76cc53` | `fmt/FmtBase.kt`: `split("=", limit=2)` в query-парах ссылок | закрыто |
| **U1-10** | patch-версии `libs.versions.toml` | точечные бампы библиотек | закрыто |
| **Партия 1 (T12-3, merge)** | `49a17b3d` как 2-й родитель | merge-коммит с drop-list; additive: `handler/SubscriptionInfoParser.kt`, `dto/entities/SubscriptionUsageInfo.kt`, `dto/entities/ProfileEntry.kt`, `util/Base64Util.kt` + 2 теста (13 тестов) — покрывает парсерную часть `b8d13bf5` и `c5d9141f` | закрыто |
| **Партия 2** | T12-12/13/14 | хвосты T11 (D87-1, стартовый фокус в `SettingsActivity`), guard `Makefile` (`16268645`), версия `769`/`2.4.9`, исправление «v26.11.9» → `v26.12.22` в `docs/state/u1.md`/`t12.md` | закрыто |

## §5. Пробелы (не покрыто ни U1, ни T12-4…T12-11)

Проверено грепом SHA по `docs/reports/88`, `89`, `docs/state/t12.md`, `docs/state/u1.md`,
`docs/reports/41/42/43/44`. Найдено **9 коммитов** вне покрытия (плюс отдельно отмечены «н/п»
группы geo-ассетов, см. 5.2). Крупных пропущенных блоков логики нет — пробелы точечные.

### 5.1. Пробелы с рекомендацией

| # | SHA | Тема | Что именно теряем | Рекомендация |
|---|---|---|---|---|
| **G1** | `fcacb9cf` (2026-10-06) | 1 | `util/JsonUtil.kt`: **JSON-подписки/конфиги с дробными числами** — апстрим добавил `ToNumberPolicy.LONG_OR_DOUBLE` и сериализатор `Double` (целое → Long, дробное → как Double). Без этого целые числа в JSON-конфиге пишутся как `1.0` и ядро может не принять, а дробные — терялись. Наш `util/JsonUtil.kt` в дереве есть и **не содержит** этой правки. +24 строки теста | **Взять**: новая подзадача **T12-15** (или в T12-8 первой правкой, т.к. это разбор JSON-подписок). Файл — наш (`util/JsonUtil.kt`), конфликтов с нашими контурами нет, риск низкий, 10 строк кода + тест; проверить, что наш `JsonUtilTest` не конфликтует с апстримным (`a66365cf` Gson 2.15.0 — у нас Gson другой версии, метод `setObjectToNumberStrategy` есть с 2.8.9) |
| **G2** | `3a363e9c` (2026-12-09) | 2 | `AppConfig.GEO_FILES_SOURCES`: источник Iran-правил `Chocolate4U/Iran-v2ray-rules` → `FDeghy/Iran-v2ray-rules`. У нас **нет** `GEO_FILES_SOURCES` и нет загрузчика geo-ассетов (UserAsset удалён чисткой) | **Осознанный пропуск сейчас** (нечего менять — источника нет). Если гео-ассеты вернутся — брать вместе с ними. Внести в T12-10 как «н/п: нет `GEO_FILES_SOURCES`» |
| **G3** | `37f3b516` (2026-12-07) | 1/3 | 8 новых тестов форматов: `CustomFmtTest`, `CustomOutboundFmtTest`, `MasqueFmtTest`, `SocksFmtTest`, `TrojanFmtTest`, `VlessFmtTest`, `VmessFmtTest`, `WireguardFmtTest` (+737 строк). Ни один не пришёл с merge (отчёт 89 §2.4: 24 апстримных теста не взяты) | **Взять частично**: `SocksFmtTest`, `TrojanFmtTest`, `VlessFmtTest`, `VmessFmtTest`, `WireguardFmtTest` — к нашим `fmt/*` (адаптировать под наши `ProfileItem`/форматы); `CustomOutboundFmtTest`, `MasqueFmtTest`, `CustomFmtTest` — в T12-5/T12-6 вместе с кодом. Оценка S/M, даёт +тесты форматов (сейчас их мало) |
| **G4** | `4ea9bd95`, `25e69438`, `3d1063ac` (2026-11-11) | 2 | Диалоги выбора outbound-профиля в редакторах (`RoutingEditActivity`, `ServerGroupActivity`, `ServerProxyChainActivity`, `SubEditActivity`), новый `ui/compose/ServerSelectListDialog.kt` | **Осознанный пропуск / отдельная задача**: у нас нет `ui/routing/**`, `ui/server/ServerGroupActivity.kt`, `ServerProxyChainActivity.kt` (проверено `Test-Path` по нашему дереву — файлов нет; proxy-chain в clean-core отсутствует, отчёт 43). Единственная применимая точка — `ui/subscription/SubEditActivity.kt` (у нас есть): перенести туда диалог выбора — по желанию, как часть T12-8 |
| **G5** | `eedb287c` (2026-10-22) | 1 | Редизайн табов групп подписки («floating pill bar» с бейджами счётчиков) — `ui/main/MainGroupTab.kt` (наш файл есть) | **Осознанный пропуск** (косметика UI, наш `MainGroupTab` свой) или **T12-16** после T12-8. Не влияет на логику |
| **G6** | `eed5e2d7` (2026-12-01) | 1 | Автоскролл к началу списка после сортировки по результатам теста — `MainServerPager.kt`, `MainViewModel.kt` (наши файлы есть) | **Взять по желанию** (10–15 строк, UX-мелочь): добавить в T12-7 или T12-8. Риск низкий |
| **G7** | `6e3945ec` (2026-11-10) | 2 | Фильтрация опций редактируемого dropdown по набранному тексту — `ui/compose/FormFields.kt` (наш файл есть), + тест `FormFieldsTest.kt` | **Взять** в T12-9/T12-10 (небольшая правка нашего Compose-поля + новый JVM-тест). Польза: редакторы правил/профилей с длинными списками |
| **G8** | `fc926f52`, `e75dd93e` (2026-11-01/10) | 3 | Подсказки у полей WireGuard (`remoteDNS`, локальный адрес) + строки в 12 локалях; в `CoreOutboundBuilder` — только форматирование/проверка | **Взять строки в T12-7** (WireGuard-фичи и так в T12-7): добавить `strings.xml` + `values-ru`, поправить подсказки в нашем `ServerWireguard`-экране. Логики ядра не меняет |
| **G9** | `0b1ae2ae` (2026-11-10) | 3 | Показывать задержку подключения до запроса IP — `core/CoreServiceManager.kt`, `ui/main/MainViewModel.kt` | **Взять по желанию** (T12-7) или **осознанный пропуск** (косметика статуса соединения; наши `CoreServiceManager`/`MainViewModel` — свои, правка ручная) |

### 5.2. Группы «не применимо» (не пробелы, но фиксируем)

| Коммиты | Почему не применимо | Кто решает |
|---|---|---|
| `56897a6c`, `4c122425`, `1e5c694e`, `dedecf31`, `0a55a90f` (geo-ассеты, экран UserAsset) | В нашем дереве **нет** `ui/userasset/**`, нет `UserAssetViewModel`/`UserAssetUrlViewModel`, нет `GEO_FILES_SOURCES` (грепы по `V2rayNG/app/src/main/java`: 0 совпадений; чистка удалила user-asset менеджер). T12-10 в отчёте 88 §6.1 упоминает эти SHA — если geo-загрузчик не возвращаем, T12-10 сводится к `acd876d0`/`c5d9141f` (Base64) и `c4d3edd5` (Language, Q-7) | Оркестратор: сузить T12-10 в `docs/state/t12.md` |
| `4c122425` (часть в `handler/MmkvManager.kt`) | Единственный наш файл в этой группе — `MmkvManager.kt`; остальное — чужие vm | при желании взять только `MmkvManager`-часть |
| `141059d9`, `d3d4c1ec` (часть про chain), `25e69438`, `3d1063ac` | proxy-chain в clean-core нет (отчёт 43 §91/§274, `docs/state/u1.md` §138) | зафиксировано в U1 |
| `b6ef9be4`, `eb148230`, `6fe3893b`, policy-часть `5fa043e9` | `policyGroup`/`POLICYGROUP`/`BalancerStrategyType` — запрет clean-core (отчёт 88 §3.4, §6.2) | зафиксировано |
| `756eb85a` | Персист динамического SOCKS-порта конфликтует с T1 (10807) | решение 4 U1 |
| `07d95c11` | Нет `vm/ServerViewModel` (отчёт 43 §115) | зафиксировано в U1-8c |
| `1f46fff2` («Code clean», 39 файлов) | Содержит косметические правки в `core/CoreConfigContextBuilder.kt`, `CoreConfigManager.kt`, `CoreOutboundBuilder.kt`, `ProfileItem.kt`, `MasqueFmt.kt`, `HttpUtil.kt` (в основном переносы строк/`if`-условия; проверено `git show` по нашим путям — **поведение не меняется**) | осознанный пропуск (часть правок придёт с T12-4…T12-7 по файлам) |

### 5.3. Итог §5

- **9 пробелов**: 1 содержательный (`fcacb9cf`, JSON-дробные), 1 тестовый (`37f3b516`), 1 про
  geo-источник (`3a363e9c`, н/п), 1 диалоги выбора (`4ea9bd95`+`25e69438`+`3d1063ac`, в основном
  н/п), 4 UI-мелочи (`eedb287c`, `eed5e2d7`, `6e3945ec`, `fc926f52`+`e75dd93e`), 1 поведение статуса
  (`0b1ae2ae`).
- Крупных пропущенных блоков **нет**: все значимые изменения парсинга/импорта, DNS/маршрутизации и
  ядра разложены по U1-1…U1-9, additive merge-коммита и T12-4/T12-5/T12-6/T12-7/T12-8/T12-9/T12-10.

## §6. Рекомендации по плану (T12-4…T12-11 + новые подзадачи)

1. **T12-15 (новая, S): `fcacb9cf` — JSON-дробные в `util/JsonUtil.kt`.** Взять первым в партии
   подписок (до T12-8): `ToNumberPolicy.LONG_OR_DOUBLE` + сериализатор `Double` (целое → `JsonPrimitive(Long)`,
   дробное — `JsonPrimitive(Double)`), + тест из апстрима. Риск: проверить, что `assets/v2ray_config*.json`
   и `CoreConfigManager.generateJsonConfig` не начинают сериализовать `Int` как `Double` (типы в
   `V2rayConfig` — `Int?`, поэтому LONG_OR_DOUBLE для них не изменит вывод); проверить UNIT
   `JsonUtilTest` (наш + апстримный merge).
2. **T12-4 (Mux, `679d634b` + `4bdf0b31`)** — без изменений плана; добавить в приёмку, что
   `assets/v2ray_config*.json` (Mux-правила `mux.enabled/padding/concurrency`) **не** перезаписывают
   наши U1-5 (`freedom`/`firewall`) значения: у нас в assets уже апстримные `v2ray_config*.json`
   не взяты (отчёт 89 §2.1) — при T12-4 брать только `mux`-часть diff, а не файл целиком.
3. **T12-5 (xdrive `9a60ca10` + MASQUE/WARP `b17fd69d`)** — добавить сюда `MasqueFmtTest`
   (`37f3b516`); проверить, что `NetworkType.MASQUE`/`EConfigType.MASQUE` добавляются без
   `policyGroup` (апстримный `EConfigType.kt` содержит `POLICYGROUP` — брать построчно, не файлом).
4. **T12-6 (custom outbound JSON `1b45020c`)** — добавить `CustomOutboundFmtTest` и `CustomFmtTest`
   из `37f3b516`; `dto/entities/ProfileEntry.kt` уже в дереве (additive), `CoreConfigContext` —
   наш файл (править точечно).
5. **T12-7 (ядро/форматы, мелкое)** — уточнить список SHA:
   - уже в плане: `ffc96144`, `3a2af091`, `e10fafe6`, `9ec203cb`, `9e09f9bd`, `8b3145d4`,
     `d4c3c796`, `8b4e966a`, `9c71c260`, `278d6ec7`, `600bb254`;
   - **добавить**: `fc926f52` + `e75dd93e` (подсказки WireGuard + строки; логика — только в
     `CoreOutboundBuilder` гигиена `ifEmpty`), `eed5e2d7` (автоскролл после сортировки, опционально),
     `0b1ae2ae` (delay до IP-lookup, опционально);
   - **риск по `d4c3c796`**: удаление `expectIPs = geoipCn` из DNS-сервера для `cnDomains` меняет
     поведение DNS (наш T3-пак и `parseDnsServers` U1-3) — после правки прогнать тест порядка правил и
     проверить на устройстве, что CN-домены резолвятся через domestic DNS;
   - **риск по `8b4e966a`**: `calculateRoutingRegionForDns` теперь учитывает только `enabled`
     rulesets и требует `outboundTag == TAG_DIRECT` у двух последних — наши T3-паки балансеров
     (`SmartPoolRoutingPlan`, `rulesFor()`) добавляют правила; проверить, что они не попадают в
     «два последних» и не ломают выбор region.
   - **`600bb254`**: в нашем дереве per-app живёт не в `vm/PerAppProxyViewModel` — найти наш путь
     (грепом `PREF_PER_APP_PROXY` / `PerApp` в `ui/settings`), применить «переключатель per-app →
     работающему сервису» в наш код.
6. **T12-8 (подписки, дробить на 2–3 партии)** — уточнения:
   - партия A: `fcacb9cf` (T12-15) + подключение `SubscriptionInfoParser`/`SubscriptionUsageInfo`
     (additive) в `AngConfigManager`/`SubscriptionUpdater` + `fe8f0315` (Default group) +
     `b6f19bbc` (subscriptionId при импорте v2rayN) + `ecfc3891`/`d3d4c1ec` (устойчивость парсинга
     `v2rayn://`);
   - партия B: `10a9843d` (расширенные опции обновления) + `a947749b` (кнопка обновления у подписки)
     + `30431ec2` (общий диалог) + `4d4cb71a`/`4395e2d1`/`bb59a71c`/`15811812` (обновление в
     `MainViewModel`/`SubscriptionUpdateService`, кэш профилей) + `1d28f586` (свитчи чистки/сортировки
     после теста);
   - партия C: `b8d13bf5` + `f94e9978` + `591cc251` + `6e9dfe2a` (инфо-бокс трафика/срока/поддержки
     в нашей Compose-карточке и в `SubSettingActivity`), иконки `ic_refresh_24dp`/`ic_stopwatch_24dp`
     (откачены в партии 1, отчёт 89 §2.3/D3) вернуть сюда;
   - опционально: `eed5e2d7` (скролл после сортировки), `eedb287c` (редизайн табов групп — только
     если решим менять наш `MainGroupTab`), `4ea9bd95` (диалог выбора в `SubEditActivity`);
   - **риск**: подписки — ядро продукта (SP-1/F4); `AngSubscriptionUpdater`/`ProfileReplacement`/
     `OrphanProfileCleaner` — наши, апстримные версии `ProfileReplacement` тянут `policyGroup`
     (`b6ef9be4` — не берём). `fe8f0315` меняет `addProfile` → проверить `SubscriptionIndexTest`
     (новый тест апстрима — вернуть вместе с правкой).
7. **T12-9 (правила/DNS сверх U1)** — без изменений (`71631de1`, `43c8b43e`, `a2f558da`,
   `5356020c`, `58fd1382`); **добавить** `6e3945ec` (фильтр dropdown в нашем `FormFields.kt`);
   учесть, что `ui/routing/**` у нас нет — весь редактор правил живёт иначе, поэтому `43c8b43e`,
   `a2f558da`, `5356020c`, `58fd1382` — ручной перенос логики в наш экран (не копирование файлов).
8. **T12-10 (geo-ассеты, Base64, Language)** — **сузить**: у нас нет UserAsset/geo-загрузчика и
   `GEO_FILES_SOURCES`, поэтому `56897a6c`, `4c122425` (кроме `MmkvManager`), `1e5c694e`,
   `dedecf31`, `0a55a90f`, `3a363e9c` — **н/п**; остаётся `acd876d0` (декодер Base64 — перенести
   в наш `util/Base64Util.kt`, который уже additive) + `c5d9141f` (свести `Base64Util` с нашим
   `util/EncodingUtils`/`Utils`, отчёт 89 §5 п.3) + `c4d3edd5` (Language enum — только если
   расширяем языки, Q-7).
9. **T12-11 (`hev-socks5-tunnel` 2.18.0 → 2.21.0)** — подтверждено по логу (§2.1): 91 коммит,
   новые ключи конфига (`conf/main.yml`: two-stage UDP timeout, offloads), фиксы delayed ACK /
   остановки туннеля / памяти. Добавить в приёмку: (i) ключи, которые генерирует наш
   `TProxyService`/`VpnBuilderHelper`, остаются валидными; (ii) прогон T1 (10807 → 204),
   T9 (LAN sharing), обычное соединение; (iii) `git -C hev-socks5-tunnel describe --tags` = `2.21.0`
   и обновлённый указатель сабмодуля в коммите.
10. **T12-13** закрыт (guard `Makefile`, `16268645`); хвост — обновление указателя `hev` в T12-11.
11. **В `docs/state/t12.md`** добавить строку про аддендум: «свип 214 коммитов по трём темам
    владельца: 80 коммитов в темах (31/22/27), 9 пробелов (G1–G9), рекомендации — T12-15 (`fcacb9cf`),
    сужение T12-10, дополнение T12-7/T12-9».

## §7. Состояние для следующего агента

- **Ничего не изменено**: код, ресурсы, сабмодули, `docs/reports/89-t12-upstream-xray-fix.md`,
  `docs/state/t12.md`, устройство `ca8fcf7` — не тронуты. Написаны только этот отчёт и
  `tmp-agents/trace-89-addendum.md`. Gradle/make не запускались, коммитов/пушей нет.
- **Проверено по факту (2026-12-30):**
  - `git submodule status`: `00e805b… AndroidLibXrayLite (v26.11.9-8-g00e805b)`,
    `d9dca26c… hev-socks5-tunnel (2.18.0)`;
  - `git ls-remote …/AndroidLibXrayLite.git`: `HEAD` = `refs/heads/main` = `refs/tags/v26.12.22` =
    `00e805b…`; `go.mod`: xray-core `v1.260327.1-0.20261222153708-cb0b20ee851d`; `describe --tags` =
    `v26.12.22`;
  - XTLS `releases/latest` = `v26.12.22`, тег `v26.12.22` = `cb0b20ee851d…` → **ядро уже свежее**;
  - `hev-socks5-tunnel`: `describe --tags` = `2.18.0`, локально теги до `2.21.0`, `log 2.18.0..2.21.0`
    = **91 коммит** (описание изменений — §2.1);
  - диапазон свипа `a4dd3d08..upstream/master` = **214 коммитов** (ветка `clean-core-upstream-20261230`
    уже содержит `upstream/master` в предках — range `HEAD..upstream/master` пуст);
  - три темы: **80** коммитов (тема 1 — 31, тема 2 — 22, тема 3 — 27), вне тем — 134;
  - пробелы: **9** (G1 `fcacb9cf`, G2 `3a363e9c`, G3 `37f3b516`, G4 `4ea9bd95`+`25e69438`+`3d1063ac`,
    G5 `eedb287c`, G6 `eed5e2d7`, G7 `6e3945ec`, G8 `fc926f52`+`e75dd93e`, G9 `0b1ae2ae`).
- **Что делать дальше (по приоритету):**
  1. Оркестратор: решить по G1 (`fcacb9cf`) — завести **T12-15** (S, 10 строк + тест) и решить,
     брать ли G3/G7 (тесты форматов, фильтр dropdown), G6/G9 (UX-мелочи), оставить ли G4/G5/G2
     как осознанные пропуски.
  2. Уточнить `docs/state/t12.md`: сузить T12-10 (geo-ассеты н/п — нет UserAsset/GEO_FILES_SOURCES),
     дополнить T12-7 (`fc926f52`, `e75dd93e`, опционально `eed5e2d7`/`0b1ae2ae`), T12-8 (партии A/B/C,
     вернуть иконки), T12-9 (`6e3945ec`).
  3. Продолжить план партий этапа 2: **T12-4** (Mux) → **T12-5** (xdrive+MASQUE) → **T12-6** →
     **T12-7** → **T12-8** (дробить) → **T12-9** → **T12-10** (сузить) → **T12-11** (hev 2.21.0).
- **Не читалось/не проверялось:** `docs/sub.md`, `docs/sub-nodes.b64`, `docs/sub-nodes.txt` (запрет);
  `V2rayNG/app/libs/libv2ray.aar` заново не распаковывался (ссылка на отчёт 88 §2.2); сеть для
  `hev-socks5-tunnel` не требовалась (теги уже локальные); сборки/тесты не запускались (read-only
  режим); поведение на устройстве не проверялось.
