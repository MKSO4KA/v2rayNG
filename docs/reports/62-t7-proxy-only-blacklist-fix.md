# Отчёт 62 — T7, этап 2: Gist-блоклист только в VPN-режиме (proxy-only его не применяет)

- Ветка `clean-core`, HEAD `616911df`, дерево на входе чистое.
- Требование владельца (дословно): «для работы только сокс на порту 10808 чёрный список с гиста можно не делать».
- Этап 2: код правился (`CoreConfigManager.kt`, `SmartPoolConfigBuilder.kt`, два тестовых файла), `gradle`
  запускался (точечные тесты, полный UNIT, линт, сборка APK), **на устройстве не работал**, коммитов/пушей нет.
- План — §4 отчёта 61 (`T7-1 … T7-6`), решения оркестратора по отчёту 61 выполнены полностью.

## §1. Что изменено

| Файл | Что | До → после |
|---|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt:178-199` | шов + условие + лог в `configureRouting` (путь A) | сигнатура `configureRouting(v2rayConfig, blacklistPatterns)` → `configureRouting(v2rayConfig, blacklistPatterns, applyGistBlacklist: Boolean = SettingsManager.isVpnMode())`; правило блоклиста добавлялось всегда при непустых паттернах → добавляется только при `applyGistBlacklist == true`; при `false` и непустых паттернах — одна INFO-строка `SmartPool: proxy-only mode — Gist blacklist skipped (patterns=N)` тегом `SmartPool` |
| `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt:10-12` | импорты | добавлены `com.v2ray.ang.handler.SettingsManager`, `com.v2ray.ang.smartpool.SmartPoolConstants` (`LogUtil` уже был) |
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt:46-57` | шов в `buildMultiInboundConfig` (путь B) | последним параметром после `blacklistPatterns` добавлен `applyGistBlacklist: Boolean = SettingsManager.isVpnMode()`; существующие вызовы не менялись (T7-3) |
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt:86-107` | условие + лог вокруг правила блоклиста | `if (blacklistDomains.isNotEmpty() \|\| blacklistIps.isNotEmpty()) { rules.add(RulesBean(outboundTag = block…)) }` → тот же внешний `if`, внутри `if (applyGistBlacklist) { …то же правило… } else { LogUtil.i(SmartPoolConstants.TAG, "SmartPool: proxy-only mode — Gist blacklist skipped (patterns=${blacklistPatterns.size})") }` |
| `V2rayNG/app/src/test/java/com/v2ray/ang/core/CoreConfigBlacklistProxyOnlyTest.kt` (новый, 3 теста) | тесты пути A | — → набор на шаблоне `assets/v2ray_config.json` |
| `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilderBlacklistTest.kt` (3 → 6 тестов) | +3 теста пути B | существующие 3 не менялись, дописаны `proxyOnlySkipsBlacklistRuleInPoolConfig`, `proxyOnlyKeepsRoutingPacksAndBlockOutbound`, `defaultAppliesBlacklistWhenCalledWithoutFlag` |

**Что НЕ изменено (сознательно, T7-4/T7-6):** `buildBlockOutbound` / `migrateBlockOutbound`
(`CoreConfigManager.kt:141-167`) — аутбаунд `block` остаётся в конфиге всегда; `GistSyncManager` и синк с Gist;
UI/Gist-настройки (`SettingsGistGroup`, `ModeSettingsGroup`, `arrays.xml`); `CoreConfigInboundBuilder`
(инбаунды, 10808, `PREF_ENABLE_LOCAL_PROXY`); `CoreDirectSocks`; `CoreConfigDnsBuilder` (DNS-пакет U1);
`CoreConfigCustomBuilder`, `SmartPoolManager`, `SmartEphemeralPoolRunner`, `SmartPoolDryRunValidator` (вызовы
идут с дефолтом); `SmartPoolStatusServer` (29998 `/status`, `/sweep`, `/log`, `/stream`); `SubUpdateSharedState`;
паки T3 (`BalancerRoutingMapper`, `SmartPoolRoutingPlan`); пробер/балансировщик/рекрутер; `LogUtil` и кольцо T8;
`CoreConfigInboundBuilder` и `AppConfig`; `libs.versions.toml`, ядро и AAR не пересобирались.

## §2. Как теперь работает

**Условие пропуска — `!SettingsManager.isVpnMode()`** (`handler/SettingsManager.kt:125-128`: режим `PREFIX_MODE`
не задан или равен `"VPN"` → VPN; выбранный в «Настройки → Режим работы» пункт `Proxy only` → `false`).
`needTun()`, «нет tun-инбаунда» и порт 10808 в условие не входят. Следствия:

- **VPN-режим, в т.ч. hev-TUN** (`PREF_USE_HEV_TUNNEL` — отдельная настройка, `isVpnMode()` остаётся `true`):
  блоклист применяется ровно как до правки;
- **proxy-only** (`Proxy only`, служба `CoreProxyOnlyService`): правило блоклиста не добавляется ни в путь A
  (обычный профиль), ни в путь B (`SMART_POOL`, который в proxy-only тоже возможен — стартует через
  `CoreProxyOnlyService` → `CoreConfigCustomBuilder` → `buildMultiInboundConfig`).

**Шов, а не проверка в теле.** Параметр `applyGistBlacklist: Boolean = SettingsManager.isVpnMode()` добавлен
последним в двух местах: `CoreConfigManager.configureRouting(...)` (`core/CoreConfigManager.kt:182-186`) и
`SmartPoolConfigBuilder.buildMultiInboundConfig(...)` (`smartpool/SmartPoolConfigBuilder.kt:50-57`). Дефолт
делает продакшн-поведением текущий режим и не требует правок у вызывающих (`CoreConfigManager.kt:62`,
`CoreConfigCustomBuilder.kt:23`, `SmartPoolManager.kt:200`, `SmartEphemeralPoolRunner.kt:119`,
`SmartPoolDryRunValidator.kt:34,66`); он же даёт JVM-тестам возможность передать `true`/`false` явно, потому что
в JVM без MMKV `isVpnMode()` всегда `true`.

**Обёрнуто только правило блоклиста.** В пути A (`CoreConfigManager.kt:194-203`) под условием — только вызов
`rules.add(0, RulesBean(outboundTag = TAG_BLOCKED, …))`; правило `PRIVATE_IP_LIST → direct` (`:205`) и
`CoreDirectSocks.prependRule` (`:207`, ставит `socks-10807 → direct-original` на индекс 0) — вне условия. В пути B
(`SmartPoolConfigBuilder.kt:86-107`) под условием — только добавление правила с `outboundTag = "block"`; правила
`in-3000X → out-3000X`, вставка паков T3, `PRIVATE_IP_LIST → direct` (`:171`) и `addDirectSocksExit` — вне
условия.

**Порядок правил.** Порядок не изменился: `socks-10807` (индекс 0) → блоклист (если применяется) →
`in-3000X → out-3000X` → паки T3 → `PRIVATE_IP_LIST → direct`. В proxy-only правило блоклиста просто не
занимает свою позицию: при 2 нодах и 0 паков в пути B `rules.size = 4` (2 ноды + private IP + direct socks)
вместо `5` в VPN-режиме; в пути A при пустом шаблоне и без 10807 остаётся 1 правило (private IP) вместо 2.

**Блок-аутбаунд `block` остаётся всегда.** `buildBlockOutbound` (`freedom` + `firewall[{action:block,
reply:{type:http}}]`) и `migrateBlockOutbound` не тронуты: в пути B аутбаунд добавляется безусловно
(`SmartPoolConfigBuilder.kt:170`), в пути A уже лежит в шаблоне `assets/v2ray_config.json`. Это нужно пакам T3
(`BalancerRoutingMapper.kt:32,147-149` маппит `blackhole`/`block*` в `outboundTag = "block"`) — в proxy-only
аутбаунд просто не используется правилами, если паков нет.

**INFO-лог о пропуске** — одна строка на сборку конфига, только когда блоклист реально был непустой и был
пропущен: `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: proxy-only mode — Gist blacklist skipped
(patterns=N)")` (`CoreConfigManager.kt:196`, `SmartPoolConfigBuilder.kt:104`). Тег `SmartPool` (его ловит
`make log` и кольцо `/log` T8), в строке только счётчик паттернов — ни доменов, ни адресов. В VPN-режиме новых
строк лога нет. Проверено в точечном прогоне: `I/SmartPool: SmartPool: proxy-only mode — Gist blacklist skipped
(patterns=2)`.

## §3. Тесты

**Новый набор `core/CoreConfigBlacklistProxyOnlyTest`** (`V2rayNG/app/src/test/java/com/v2ray/ang/core/`,
фикстура — `assets/v2ray_config.json`, `inbounds`/`outbounds` очищены до `block`, правила шаблона пусты):

1. `proxyOnlySkipsBlacklistOnProfilePath` — `configureRouting(config, patterns, applyGistBlacklist = false)`:
   правил с `outboundTag == block` нет, `rules.size == 1` (`PRIVATE_IP_LIST → direct`), аутбаунд `block` из
   шаблона на месте, в JSON нет `domain:rezvorck.github.io`.
2. `vpnModeKeepsBlacklistOnProfilePath` — `applyGistBlacklist = true`: первое правило `outboundTag = block`,
   `domain == patterns`, `ip == null`, `inboundTag == null`, `rules.size == 2`.
3. `defaultFollowsSettingsModeAndInJvmIsVpn` — вызов без нового аргумента (`configureRouting(config, patterns)`)
   в JVM даёт правило блоклиста (дефолт = `isVpnMode()`, без MMKV это `true`).

**Расширен `smartpool/SmartPoolConfigBuilderBlacklistTest` (3 → 6):**

4. `proxyOnlySkipsBlacklistRuleInPoolConfig` — `buildMultiInboundConfig(null, nodes(2), maxPorts = 2,
   blacklistPatterns = patterns, applyGistBlacklist = false)`: `rules.size == 4` (2 ноды + private IP + direct
   socks), ни одного правила с `block`, `socks-10807` на индексе 0, `rules[1]` — `in-3000X`, последнее правило —
   `PRIVATE_IP_LIST`, в `outbounds` 5 записей и `block` на месте, в JSON нет паттерна блоклиста.
5. `proxyOnlyKeepsRoutingPacksAndBlockOutbound` — proxy-only + пак с `outboundTag = "block"`: `rules.size == 5`
   (2 ноды + 1 пак + private IP + direct socks), правило пака на месте, `rules[1]` без домена (правила блоклиста
   нет), `socks-10807` на 0, у `block` — `freedom` + `firewall[action=block, reply.type=http]`.
6. `defaultAppliesBlacklistWhenCalledWithoutFlag` — вызов без флага: `rules.size == 5`, правило блоклиста на
   индексе 1, `domain == patterns`.

**Существующие тесты не менялись** и остались зелёными: `CoreConfigBlacklistRoutingTest` (2),
`SmartPoolConfigBuilderBlacklistTest` (3 старых), `SmartPoolConfigBuilderRoutingPackTest` (6),
`CoreConfigBlockOutboundTest`, `DirectSocksInboundTest`, `CoreConfigDnsRegionTest`, `CoreConfigProcessRuleTest`.

**Числа из XML** (`V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`, каталог удалён перед полным
прогоном, `--rerun-tasks --no-build-cache`, полный `:app:testFdroidDebugUnitTest` — `BUILD SUCCESSFUL in 1m 25s`):

```
suites=115 tests=667 failures=0 errors=0 skipped=1
```

Совпадает с ожиданием §7 отчёта 61 (база 114 / 661 → +1 набор / +6 тестов). По наборам:
`CoreConfigBlacklistProxyOnlyTest` tests=3, `SmartPoolConfigBuilderBlacklistTest` tests=6,
`CoreConfigBlacklistRoutingTest` tests=2. Точечный прогон четырёх наборов перед полным: 17 тестов, все `PASSED`.

## §4. clean-core / линт / сборка

- **clean-core (греп по изменённым и новым файлам, включая тестовые):** `POLICYGROUP|policyGroup|res/layout|
  BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG|\.protect\(|println\(` — **0
  попаданий** (проверено и по файлам целиком, и по добавленным строкам `git diff -U0 | Select-String '^\+'`).
  Новых `res/layout/*.xml`, `*Binding`, адаптеров RecyclerView и правок UI нет; унаследованные попадания в
  нетронутых файлах (`CoreOutboundTlsBuilder.kt`, `LogUtil.kt`) не затрагивались.
- **Линт:** `:app:lintFdroidDebug --console=plain` — **`BUILD SUCCESSFUL in 18m 29s`**, отчёт
  `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (и `.html`/`.xml`/`.sarif`), хвост отчёта:
  `0 errors, 289 warnings`; по XML (`lint-results-fdroidDebug.xml`): `errors=0 warnings=289 total=289` — ровно
  как в базе (289), новых ошибок и предупреждений нет.
- **Сборка:** `:app:assembleFdroidDebug --console=plain` — **`BUILD SUCCESSFUL in 1m 10s`**, `41 actionable
  tasks: 4 executed, 37 up-to-date`; APK в `V2rayNG\app\build\outputs\apk\fdroid\debug\`
  (`v2rayNG_2.3.10-fdroid_{arm64-v8a,armeabi-v7a,universal,x86,x86_64}.apk`, время сборки 00:56 по локальному
  времени машины, universal 75.3 МБ). Ядро/AAR не пересобирались, `libs.versions.toml` не тронут.
- В `git status` — только мои файлы (`M` три файла, `??` новый тест и этот отчёт); `V2rayNG/.kotlin/`, появившийся
  было как untracked во время сборки, в финальном `git status` не числится (артефакт Gradle, к правке отношения не
  имеет, не коммитится).

### §4.1. Команды прогонов (для воспроизведения)

```powershell
$env:ANDROID_HOME='E:\Android\Sdk'; cd E:\v2rayNG\V2rayNG
.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain   # 1m25s, BUILD SUCCESSFUL
.\gradlew.bat :app:lintFdroidDebug --console=plain                                          # 18m29s, 0 errors / 289 warnings
.\gradlew.bat :app:assembleFdroidDebug --console=plain                                       # 1m10s, BUILD SUCCESSFUL
```

Полный UNIT запускался после `Remove-Item -Recurse -Force V2rayNG\app\build\test-results\testFdroidDebugUnitTest`;
числа считаны из XML этого каталога. Два Gradle одновременно не запускались.

## §5. Отклонения от плана и решения

1. **Форма лога.** В §4 отчёта 61 INFO-строка предлагалась двух видов
   (`LogUtil.i(SmartPoolConstants.TAG, "proxy-only mode — Gist blacklist skipped (patterns=N)")` и
   `"SmartPool: proxy-only mode — …"`). Взята единая строка
   `SmartPool: proxy-only mode — Gist blacklist skipped (patterns=N)` тегом `SmartPool` в **обоих** путях —
   она же зафиксирована в §8 отчёта 61 как ожидаемая на приёмке (удобно грепать по `logcat`/`/log`).
2. **Где именно условие в пути A.** Вместо `if (applyGistBlacklist && patterns.isNotEmpty())` блок разложен
   на `if (!applyGistBlacklist) { if (patterns.isNotEmpty()) log } else if (domains.isNotEmpty() || ips.isNotEmpty())
   { rule }`: поведение то же, но лог печатается ровно один раз и только при непустом блоклисте (как требовал
   оркестратор), а разбор `domain:`/`ip:`/`geoip:` остался прежним. В пути B лог стоит внутри внешнего
   `if (blacklistDomains.isNotEmpty() || blacklistIps.isNotEmpty())` — эквивалентно непустым паттернам.
3. **Комментарии (T7-5).** Вместо одной строки над блоком добавлен короткий KDoc к обеим функциям
   (`CoreConfigManager.kt:177-181`, `SmartPoolConfigBuilder.kt:45-49`) — сигнатуры стали длиннее, и описание
   параметра рядом с ними читается лучше; поведение не затрагивает.
4. **Число тестов.** План §7 отчёта 61 (3 + 3) выполнен без изменений: +1 набор, +6 тестов → XML
   **115 / 667**, ровно как ожидалось; линт 0 / 289 — тоже без отклонений.
5. **`V2rayNG/.kotlin/`** — каталог сборки Gradle на диске (в финальном `git status` не числится); решения за
   оркестратором: удалить или добавить в `.gitignore` (я его не трогал и не коммитил).
6. **Время сборки линта** (18.5 мин) — не отклонение, а норма для этой машины; на итог не влияет.

## §6. Риски и что осталось

- **R1 (снят тестами):** знак/имя условия — VPN-ветка проверяется и явным `true`
  (`vpnModeKeepsBlacklistOnProfilePath`), и дефолтом (`defaultFollowsSettingsModeAndInJvmIsVpn`,
  `defaultAppliesBlacklistWhenCalledWithoutFlag`), и старыми `CoreConfigBlacklistRoutingTest` /
  `SmartPoolConfigBuilderBlacklistTest`.
- **R2 (снят тестом):** паки T3, ссылающиеся на `block`, — `proxyOnlyKeepsRoutingPacksAndBlockOutbound`.
- **R3 (снят тестами):** правило 10807 на индексе 0 в proxy-only — `proxyOnlySkipsBlacklistRuleInPoolConfig`
  (`rules[0].inboundTag == [socks-10807]`), `SmartPoolConfigBuilderRoutingPackTest` зелёный.
- **R4:** в JVM без MMKV `isVpnMode() == true`, поэтому «proxy-only» в тестах моделируется только явным
  `applyGistBlacklist = false`; тест, забывший флаг, докажет VPN-ветку. Учтено в именах/комментариях тестов.
- **R5 (открытый, вне T7):** `isVpnMode()` читается в момент сборки конфига; если пользователь переключит
  «Режим работы» при уже запущенной службе, конфиг перестроится только при следующем старте/перезапуске ядра.
  На приёмке переключать режим при остановленной службе (см. §7).
- **R6:** синк с Gist (`syncAllFromGist`) продолжает скачивать и хранить паттерны в proxy-only — это осознанно
  (скип только применения), см. §9.5 отчёта 61.
- **R7:** `SmartEphemeralPoolRunner` (скрытый пул обновления подписки) остался на дефолте: в proxy-only
  блоклист не применится, в VPN — применится; на обновление подписки не влияет.
- **Что осталось:** только приёмка на устройстве (этап 3, отчёт 63) — на `ca8fcf7` код ещё не проверялся;
  «не проверено на устройстве» = `НЕ ПРОВЕРЕНО`.

## §7. Чек-лист этапа 3 (отчёт 63) — устройство `ca8fcf7`, приложение `com.v2ray.ang.fdroid`

APK этапа 2: `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_universal.apk` (или по ABI),
`adb -s ca8fcf7 install -r <apk>`; подписка `import sub`; пробросы
`adb -s ca8fcf7 forward tcp:29998 tcp:29998` (+ `tcp:10808`, `tcp:10807`); `curl.exe` =
`C:\Program Files\Git\mingw64\bin\curl.exe`; `adb` = `E:\Android\Sdk\platform-tools\adb.exe`.

1. **VPN on (режим `VPN`, профиль пула или обычный).** Запустить службу. Для пула строки роутинга ядра видны
   только при временно поднятом `loglevel` (`SmartPoolConfigBuilder.kt:72`, `"error"` → `"info"`, не коммитить),
   иначе — по строке `SmartPool: built multi-inbound config: … rules=…` (только при `validNodes > 128`) и по
   `adb logcat`. Команда и ожидание (как в отчёте 46):
   ```
   curl.exe -sS -o NUL -w "%{http_code} exit" --socks5-hostname 127.0.0.1:10808 https://rezvorck.github.io/
   ```
   ожидается `000 exit 35` и в логе ядра `accepted tcp:rezvorck.github.io:443 [in-30XXX -> block]` (обычный
   профиль — правило с `outboundTag=block` и тот же exit 35).
2. **Переключение режима.** Остановить службу → «Настройки → Режим работы» (`title_mode`,
   `ui/settings/SettingsCoreAdvancedGroups.kt:57`) → `Proxy only` (`arrays.xml`, `mode_value = "Proxy only"`).
   В logcat при старте — `StartCore-Proxy`, без `StartCore-VPN` (`CoreProxyOnlyService`).
3. **VPN off (proxy-only).** Проверить: (а) в logcat/`/log` есть
   `SmartPool: proxy-only mode — Gist blacklist skipped (patterns=N)`; (б) та же команда `curl.exe …` даёт
   **не** exit 35 и **не** `000` из-за блока — соединение идёт (200/иная сетевая ошибка), в info-логе ядра
   `[…] -> out-30XXX`, строки `-> block` для `rezvorck.github.io` нет; (в) правил в конфиге на 1 меньше, чем в
   VPN-прогоне (`rules = nodes + 2` при 0 паков).
4. **Паки T3 (если применимо).** В proxy-only с выбранным паком на `block` конфиг стартует, паки работают,
   ядро не падает (аутбаунд `block` на месте — тест `proxyOnlyKeepsRoutingPacksAndBlockOutbound`).
5. **Возврат в VPN.** `VPN` → снова `[in-30XXX -> block]` и exit 35 на `rezvorck.github.io`.
6. **Целостность.** `curl.exe -sS --noproxy '*' http://127.0.0.1:29998/status` → 200/JSON; `/sweep` (пул);
   `/log` → 200 `text/plain` (кольцо T8); `/stream` → 200; `10808` (socks) → `curl --socks5 127.0.0.1:10808` на
   проверочный URL → 204; `10807` слушает в VPN-режиме при включённом локальном прокси; порты `30001+` живы;
   `adb -s ca8fcf7 logcat -d -s AndroidRuntime` → 0 `FATAL EXCEPTION`; в логах 0 `EMPTY pool` и 0
   `invalid filter regex`; пул `Overseas Auto` жив.
7. В отчёт 63 — цитаты logcat, коды выхода `curl`, ответы 29998, скриншот переключателя режима; временный
   `loglevel = "info"` откатить до сдачи; непроверенное писать как `НЕ ПРОВЕРЕНО`.

## §8. Состояние для следующего агента

- **HEAD:** `616911df`, ветка `clean-core`; коммитов/пушей нет. Изменены:
  `V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt`,
  `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilder.kt`,
  `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartPoolConfigBuilderBlacklistTest.kt`; добавлен
  `V2rayNG/app/src/test/java/com/v2ray/ang/core/CoreConfigBlacklistProxyOnlyTest.kt`; написаны
  `docs/reports/62-t7-proxy-only-blacklist-fix.md` и секция `## Этап 2 (отчёт 62)` в `docs/state/t7.md`;
  trace — `tmp-agents/trace-62.md` (не удалять). `tmp-agents/worklog-62.md` удалён.
- **Числа этапа 2:** UNIT XML — **115 наборов / 667 тестов / 0 failures / 0 errors / 1 skipped** (база 114 / 661);
  линт — **0 errors / 289 warnings** (база 0 / 289); `assembleFdroidDebug` — **BUILD SUCCESSFUL** (APK 00:56
  локального времени); clean-core по добавленным строкам — **0**.
- **Следующий номер отчёта — 63** (`docs/reports/63-t7-proxy-only-blacklist-acceptance.md`), этап 3:
  приёмка на устройстве `ca8fcf7` по §7 выше; код этапа 2 на устройстве **НЕ ПРОВЕРЕН**.
- **Открытые вопросы для оркестратора:** (1) `V2rayNG/.kotlin/` — удалить или в `.gitignore`;
  (2) вопрос §9.5 отчёта 61 (скачивать ли блоклист из Gist в proxy-only) — оставлено как есть (скачиваем,
  не применяем); (3) вопрос §9.6 (скрытый пул `SmartEphemeralPoolRunner`) — оставлен на дефолте.
