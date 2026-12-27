# 04. Этап 2 (реализация), кусок P2 — логика фильтрации прокси и флаги-шорткаты

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.4, §6 пункт **P2**, §7), `docs/reports/02-master-port-P1.md`, `03-master-port-P1-acceptance.md`,
`AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6). Эталон поведения — `master`:
`handler/AutoOutboundBuilder.kt` (прочитан через `git show`).

## 0. Что сделано — сводка

| Пункт P2 | Статус | Файл |
|---|---|---|
| 1. `expandFlagShorthands` (`{flag}`, `{flag:XX}`) | сделано (чистая функция) | `smartpool/AutoGroupMatcher.kt` (новый) |
| 2. `isValidForAutoGroup` | сделано, переиспользует `SmartPoolNodeFilter.isValidProxyNode` | там же |
| 3. `matchProfile` по `"[TYPE] remarks"` | сделано (2 перегрузки, сигнатура master + удобная) | там же |
| 4. `getFilteredRoutingProxies(filter, targetSubId)` | сделано чистым пайплайном; существующий `getValidPoolCandidates` **делегирует** в него (дубля нет) | `AutoGroupMatcher.kt`, `smartpool/SmartPoolManager.kt` |
| 5. Превью SmartPool = балансировщик | сделано (2 строки + импорт) | `ui/server/ServerSmartPoolActivity.kt` |
| 6. Тесты JUnit 5 (+6–8 кейсов) | 8 кейсов, новый файл | `app/src/test/java/com/v2ray/ang/smartpool/AutoGroupMatcherTest.kt` |

Никаких Android-зависимостей в новом коде нет: `AutoGroupMatcher` не импортирует ни `android.*`,
ни `MmkvManager`, ни `Context` — он работает со списком `ProfileItem`, который ему передают,
поэтому проверяется на JVM без Robolectric/стабов.

Запреты заказчика соблюдены: `res/layout/*.xml`, `*Binding`, `BaseActivity`, RecyclerView-адаптеров,
`V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager` и легаси `MmkvManager` не возвращалось;
`POLICYGROUP`/`policyGroup` не вводились ни строкой (в новом коде — 0 совпадений, см. §4.3); роль
группы в clean-core играет `EConfigType.SMART_POOL`.

## 1. Правки по файлам

### 1.1 `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/AutoGroupMatcher.kt` — новый, чистый объект

```kotlin
object AutoGroupMatcher {
    fun expandFlagShorthands(regex: String): String
    fun profileHaystack(profile: ProfileItem): String           // "[TYPE] remarks"
    fun isValidForAutoGroup(profile: ProfileItem?): Boolean
    fun compileFilter(filter: String?): Regex?
    fun matchProfile(profile: ProfileItem, processedRegex: String, regex: Regex?): Boolean
    fun matchProfile(profile: ProfileItem, filter: String?): Boolean
    fun getFilteredRoutingProxies(
        profiles: List<ProfileItem>,
        filter: String? = null,
        targetSubId: String? = null
    ): List<ProfileItem>
}
```

**`expandFlagShorthands`.** Поведение из `AutoOutboundBuilder`:
`{flag}` → `[\uD83C\uDDE6-\uD83C\uDDFF]{2}` (любая пара региональных индикаторов),
`{flag:XX}` → конкретный флаг страны. В master `{flag:XX}` заменялся **только** эмодзи
(`String(Character.toChars(0x1F1E6 + (code[0] - 'A'))) + …`). Здесь второй шаг делегирован
`SmartRegexMatcher.expandFlagMacros(...)`, который уже умеет это в clean-core и даёт **надмножество**
master-варианта: эмодзи + синонимы страны (`Russia`, `Россия`, `РФ`, `RU`, …) + `[RU]` в скобках.
Так сделано намеренно: Gist-правила и `GistRuleParserTest` (`matches(ruRegex, "Russia Premium 1")`)
уже опираются на синонимы, и сужение до одного эмодзи было бы регрессом. Регистр кода страны
не важен (`{flag:de}` → 🇩🇪), как и в master.

**`isValidForAutoGroup`.** Аналог master-предиката, но опирающийся на существующий отбор clean-core:
отсекает `EConfigType.SMART_POOL` (в master — `POLICYGROUP`) и `EConfigType.CUSTOM`, затем
возвращает `SmartPoolNodeFilter.isValidProxyNode(profile)` (хост/порт/зарезервированные и локальные
адреса, «пустышки» вроде `daysleft`/`traffic`). Функции не дублируются — вся валидация узла живёт
в `SmartPoolNodeFilter` и покрыта `SmartPoolNodeFilterTest`.

**`matchProfile`.** Как в master: строка поиска `"[${configType.name}] ${remarks}"`
(`profileHaystack`), совпадение — `regex.containsMatchIn(haystack)`, а если шаблон не скомпилирован
(`regex == null`) — регистронезависимая подстрока `haystack.contains(processedRegex, ignoreCase = true)`.
Перегрузка `matchProfile(profile, filter)` — удобная: пустой/пробельный фильтр матчит всё,
иначе разворачивает шорткаты и компилирует (`SmartRegexMatcher.compileSafe`).

**`getFilteredRoutingProxies`.** Чистый пайплайн ровно в том порядке, в котором он нужен балансировщику:
валидность (`isValidForAutoGroup`) → `targetSubId` (`profile.subscriptionId == targetSubId`,
пустой/пробельный `targetSubId` = без ограничения) → фильтр по `"[TYPE] remarks"` → дедупликация по
физическому endpoint через `SmartPoolNodeFilter.filterAndDeduplicate(matched, null)` (переиспользована,
включая правило «auto-именованная копия получает remarks реального узла»).

### 1.2 `smartpool/SmartPoolManager.kt` — `getValidPoolCandidates` делегирует

Было (`строки 111–114`):
```kotlin
val raw = allGuids.mapNotNull { MmkvManager.decodeServerConfig(it) }
    .filter { it.configType != EConfigType.SMART_POOL && it.configType != EConfigType.CUSTOM }
return SmartPoolNodeFilter.filterAndDeduplicate(raw, effectiveRegex)
```
Стало:
```kotlin
val raw = allGuids.mapNotNull { MmkvManager.decodeServerConfig(it) }
// The guid list above already scopes the subscription, so the profile field is not re-checked here.
return AutoGroupMatcher.getFilteredRoutingProxies(raw, effectiveRegex)
```
**Что выбрано и почему (пункт 4 задания).** В clean-core уже был Mmkv-зависимый метод, делающий ту
же работу (`getValidPoolCandidates(targetFilterRegex, targetSubId)`), но он не тестируется на JVM
(читает `MmkvManager` и подхватывает fallback из `activeProfile`/выбранного сервера). Чтобы не плодить
два параллельных фильтра, я **не оставлял** старый пайплайн рядом с новым: единственная реализация
фильтрации/отбора теперь в `AutoGroupMatcher.getFilteredRoutingProxies`, а `getValidPoolCandidates`
остался тонкой Mmkv-обёрткой (выбор guid-списка и effective-значений). Логика `effectiveSubId`/
`effectiveRegex` не тронута.

`targetSubId` из `getValidPoolCandidates` **не передаётся** в чистый пайплайн (аргумент по умолчанию
`null`): при `effectiveSubId` guid-список и так берётся из `MmkvManager.decodeServerList(effectiveSubId)`,
а повторная проверка `profile.subscriptionId == effectiveSubId` могла бы отбросить валидные узлы
с несинхронным полем (легаси-профили с пустым `subscriptionId`). Так поведение по подпискам осталось
прежним; сам параметр `targetSubId` в чистом методе реализован и покрыт тестом
`testGetFilteredRoutingProxiesScopedByTargetSubId` (он нужен вызывающим, у которых на руках плоский
список профилей, как в master-овском `decodeAllServerList()`).

### 1.3 `ui/server/ServerSmartPoolActivity.kt` — превью и валидация на том же матчере

- `derivedStateOf { SmartPoolNodeFilter.filterAndDeduplicate(allNodes, uiState.filterRegex) }`
  → `derivedStateOf { AutoGroupMatcher.getFilteredRoutingProxies(allNodes, uiState.filterRegex) }`
  (строка 51) — иначе превью совпавших узлов и балансировщик разошлись бы по строке поиска;
- валидация поля фильтра: `SmartRegexMatcher.compileSafe(it) == null`
  → `AutoGroupMatcher.compileFilter(it) == null` (строка 82) — теперь `{flag}`/`{flag:XX}`
  не подсвечиваются как ошибка, а битый шаблон подсвечивается так же, как раньше;
- импорты: убраны ставшие ненужными `SmartPoolNodeFilter` и `SmartRegexMatcher`, добавлен
  `AutoGroupMatcher` (строки 16–20). Больше в файле они не использовались (проверено grep).

Других правок в UI нет: экраны правил авто-групп и их сохранение — шаги P3/P9.

### 1.4 Тесты — `AutoGroupMatcherTest.kt` (JUnit 5, 8 кейсов)

`V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/AutoGroupMatcherTest.kt`, JUnit Jupiter,
`ProfileItem.create(EConfigType.VLESS)` + синтетические хосты `*.example.com` (никаких реальных
адресов/токенов). Фикстуры-хелпер `node(remarks, server, port, type, subId)`.

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `testExpandGenericFlagShorthand` | `{flag}` → `[\uD83C\uDDE6-\uD83C\uDDFF]{2}`; матч узла с флагом, не-матч узла без флага |
| 2 | `testExpandSpecificFlagShorthand` | `{flag:RU}` содержит 🇷🇺 и `Russia`; `{flag:de}` (нижний регистр) → 🇩🇪; матч `🇷🇺`/`Russia`, не-матч `🇩🇪` при фильтре `{flag:RU}` |
| 3 | `testMatchProfileUsesTypeAndRemarksHaystack` | `^\[VLESS\] Moscow #1$` матчится, `^\[VMESS\]` и `^Moscow` — нет; 3-аргументная перегрузка с `regex = null` даёт подстрочный fallback |
| 4 | `testEmptyFilterMatchesEveryValidNode` | пустой/пробельный фильтр матчит всё, `compileFilter("   ") == null` |
| 5 | `testBrokenRegexFallsBackToLiteralSubstring` | битый шаблон `[VLESS`: `compileFilter` = `null`, матч по подстроке `[VLESS`, пайплайн не бросает и отдаёт только VLESS-узел |
| 6 | `testIsValidForAutoGroupExcludesGroupsAndCustomConfigs` | `null`, `SMART_POOL`, `CUSTOM`, `127.0.0.1`, пустой порт → `false`; валидный VLESS → `true` |
| 7 | `testGetFilteredRoutingProxiesScopedByTargetSubId` | `sub-a`/`sub-b`/`null`/пробелы + совместный фильтр `{flag:DE}` с `sub-a` |
| 8 | `testGetFilteredRoutingProxiesDeduplicatesByEndpoint` | дедуп по endpoint, `Auto / Балансировщик` получает remarks реального узла; `{flag:DE}` оставляет один узел |

Существующие тесты не трогались: `SmartPoolNodeFilterTest` (2 теста), `SmartRegexMatcherTest`
(6 тестов), `SmartPoolMultiSubTest`, `SmartUniversalNodeParsingTest` и остальные — ни один файл
тестов, кроме нового, не изменялся, `SmartPoolNodeFilter.filterAndDeduplicate` и `SmartRegexMatcher`
по коду не менялись.

## 2. Отклонения от master и от плана (и почему)

**2.1. `getFilteredRoutingProxies` — чистая функция со списком на входе, а не чтение из `MmkvManager`.**
В master метод сам зовёт `MmkvManager.decodeAllServerList()/decodeServerConfig()` и возвращает
`List<Pair<String, ProfileItem>>` (GUID → профиль). В clean-core GUID-список — забота вызывающего,
поэтому новый метод принимает `List<ProfileItem>` и возвращает `List<ProfileItem>`; GUID-обёртка —
прежний `getValidPoolCandidates`. Это то, что делает логику JVM-тестируемой (аналог решения P1 с
`EncodingUtils`).

**2.2. Строка поиска в пуле стала `"[TYPE] remarks"` (было `remarks`).** Следствие перевода
`getValidPoolCandidates` на общий пайплайн: фильтр теперь видит тип конфига, как в master
(`matchProfile`). Для contains-шаблонов (`.*DE.*`, `^(?!.*{flag:RU}).+$`, `{flag:XX}`) поведение то же,
что и раньше; для шаблонов, привязанных к началу строки (`^🇩🇪`) — они теперь матчат `[VLESS] 🇩🇪 …`
только если учитывают префикс. Превью в `ServerSmartPoolActivity` переведено на тот же матчер, поэтому
рассогласования «превью ≠ балансировщик» нет.

**2.3. Битый regex теперь трактуется как литеральная подстрока (как в master), а не «фильтр
игнорируется».** Раньше `SmartRegexMatcher.compileSafe` возвращал `null`, и `SmartRegexMatcher.filter`
отдавал **все** профили. Теперь (master-parity) шаблон, который не компилируется, сравнивается как
регистронезависимая подстрока (`matchProfile(profile, processedRegex, null)`). Практический эффект:
опечатка в фильтре (`[VLESS`) больше не «пропускает всё», а ищет литерал; поле фильтра в UI
по-прежнему подсвечивается ошибкой (`isRegexError`), но сохранение не блокируется (как и до P2).
Если на приёмке решат, что пул важнее не обнулять при битом regex — это одна строка в
`getFilteredRoutingProxies` (вернуть `candidates` вместо фильтрации при `regex == null`); сейчас
сделано master-поведение.

**2.4. Регистронезависимость.** Master компилировал фильтр с `RegexOption.IGNORE_CASE`. Здесь
компиляция идёт через `SmartRegexMatcher.compileSafe`, где регистр управляется явно
(`(?i)` → `(?iu)` в `normalizePattern`), а по умолчанию шаблон регистрозависим. Так сохранена
существующая семантика clean-core (её используют Gist-правила и валидация в UI) и одинаковость
превью/балансировщика; код страны в `{flag:XX}` регистронезависим в любом случае.

**2.5. `CUSTOM` в `isValidForAutoGroup` исключён.** В master `CUSTOM` допускался
(`hasServer = configType == CUSTOM || !server.isNullOrEmpty()`, позже — проверка URL). В clean-core
`getValidPoolCandidates` всегда исключал `CUSTOM` из пула (`it.configType != EConfigType.CUSTOM`),
поэтому предикат сохраняет именно это поведение — иначе UI показывал бы узлы, которые балансировщик
никогда не возьмёт.

**2.6. `ensurePolicyGroups` из master не переносился.** Создание/переиспользование/удаление профилей
«… Auto Filter» в master опирается на `EConfigType.POLICYGROUP` и `profile.policyGroup*`, которых в
clean-core нет и вводить их запрещено; роль группы играет `SMART_POOL`. Эта логика относится к шагам
P3/P9 (правила из Gist → профили `SMART_POOL`, уже есть `GistSyncManager.syncRulesToSmartPool`)
и в перечень P2 не входила.

## 3. Что НЕ делалось (рамки P2)

- Не переносились `GistRuleProvider`, `AutoGroupRule` DTO, поля `autoGroup*` в `SubscriptionItem`
  (P3), `QuickTileManager`/`QuickTileResolver` (P5), Nearby (P7–P8), пресеты мимикрии (P4),
  Compose-экраны авто-групп (P9), `HttpUtil.getUrlContentWithCustomHeaders` (§4.6 разведки).
- Не менялись `SmartRegexMatcher` и `SmartPoolNodeFilter` (их API и семантика — контракт существующих
  тестов и Gist-правил); `filterAndDeduplicate` по-прежнему используется как есть.
- Не вводились `policyGroup`/`POLICYGROUP`, `res/layout/*`, `*Binding`, `BaseActivity`,
  `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`, легаси `MmkvManager`.
- Не запускались: полный прогон всех наборов, `assembleFdroidDebug`, `lintFdroidDebug` (см. §5).

## 4. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0, JDK 17.

### 4.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

```
> Task :app:compileFdroidDebugKotlin
BUILD SUCCESSFUL in 7s
19 actionable tasks: 1 executed, 18 up-to-date
```

Это был первый прогон после правок (`SmartPoolManager.kt`, `ServerSmartPoolActivity.kt`,
новый `AutoGroupMatcher.kt`). Позже, после косметической правки KDoc в `AutoGroupMatcher.kt`
(убрано слово-литерал из комментария, см. §4.3), компиляция и тесты перезапущены вместе — см. §4.2;
задача `:app:compileFdroidDebugKotlin` при этом выполнилась заново (`28 actionable tasks: 28 executed`).

### 4.2. Точечный прогон тестов (фильтром по пакету smartpool)

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin :app:testFdroidDebugUnitTest `
  --tests "com.v2ray.ang.smartpool.*" --rerun-tasks --console=plain
```

Итог: `exit 0`, цитата:

```
> Task :app:compileFdroidDebugKotlin
...
> Task :app:testFdroidDebugUnitTest
...
BUILD SUCCESSFUL in 51s
28 actionable tasks: 28 executed
```

Строки моего набора в консоли (все `PASSED`) и в XML (`tests=8`):

```
AutoGroupMatcherTest > testExpandGenericFlagShorthand() PASSED
AutoGroupMatcherTest > testExpandSpecificFlagShorthand() PASSED
AutoGroupMatcherTest > testMatchProfileUsesTypeAndRemarksHaystack() PASSED
AutoGroupMatcherTest > testEmptyFilterMatchesEveryValidNode() PASSED
AutoGroupMatcherTest > testBrokenRegexFallsBackToLiteralSubstring() PASSED
AutoGroupMatcherTest > testIsValidForAutoGroupExcludesGroupsAndCustomConfigs() PASSED
AutoGroupMatcherTest > testGetFilteredRoutingProxiesScopedByTargetSubId() PASSED
AutoGroupMatcherTest > testGetFilteredRoutingProxiesDeduplicatesByEndpoint() PASSED
```

Предыдущий прогон того же фильтра (до правки KDoc, `bg_54`) дал те же числа: `BUILD SUCCESSFUL in 1m 3s`,
34 набора, 104 теста, 0 падений. Исправлять в коде до/после этих прогонов ничего не пришлось —
первый же прогон был зелёным.

### 4.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`
(XML перезаписаны прогоном §4.2, mtime `01:54:21` — новее всех изменённых исходников,
`AutoGroupMatcher.kt` `01:52:45`, `AutoGroupMatcherTest.kt` `01:47:30`):

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `smartpool.AutoGroupMatcherTest` (новый) | 8 | 0 | 0 | 0 |
| `smartpool.SmartPoolNodeFilterTest` | 2 | 0 | 0 | 0 |
| `smartpool.SmartRegexMatcherTest` | 6 | 0 | 0 | 0 |
| `smartpool.SmartPoolResourceBenchmarkTest` | 2 | 0 | 0 | 0 |
| `smartpool.SmartSubOnlineIntegrationTest` | 1 | 0 | 0 | 1 |
| остальные 29 наборов `smartpool.*` | 85 | 0 | 0 | 0 |
| **Итого: 34 файла = 34 набора** | **104** | **0** | **0** | **1** |

Существующие наборы, завязанные на фильтрацию/матчинг, зелёные и не изменялись:
`SmartPoolNodeFilterTest` 2/0/0/0, `SmartRegexMatcherTest` 6/0/0/0 (в т.ч.
`testAutoAnchoringFiltersRussianNodesEvenWithoutCaret`, `testDoubleEscapedBackslashesNormalization`,
`testStopWordsFiltering`), `GistRuleParserTest` 2/0/0/0, `SmartPoolMultiSubTest` 3/0/0/0,
`SmartUniversalNodeParsingTest` 3/0/0/0, `SmartPoolDeduplicationTest` 2/0/0/0, `SmartPoolBalancerTest` 5/0/0/0.

Отдельно про известный «красный» вне задачи: `SmartPoolResourceBenchmarkTest` в этом прогоне
**прошёл** — `benchmarkScalingAcrossLimits()` `time="0.757"`, `testPortRecyclingUnderLimit()` `time="0.072"`,
`failures="0" errors="0"`. Я его не трогал и не подгонял (порог по времени — величина плавающая,
у прежних прогонов 1160 мс при пороге 1000 мс); это не моя заслуга и не гарантия.

Проверка запретов заказчика по своим правкам (`git diff` по `SmartPoolManager.kt` и
`ServerSmartPoolActivity.kt` + `Select-String` по двум новым файлам):
`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|Binding` → **0 совпадений**
(слово-литерал из KDoc `AutoGroupMatcher.kt` убрано намеренно, чтобы grep-проверка приёмки давала 0).
Импорт `android.*` в новых файлах — 0.

Файлы, изменённые в этом куске (в `git status --short` к остальным, ещё от P1):
`M V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartPoolManager.kt` (`+2/−2`),
`M V2rayNG/app/src/main/java/com/v2ray/ang/ui/server/ServerSmartPoolActivity.kt` (`+4/−3`),
`?? V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/AutoGroupMatcher.kt` (новый),
`?? V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/AutoGroupMatcherTest.kt` (новый),
плюс этот отчёт (`docs/reports/04-master-port-P2.md`).

## 5. НЕ ПРОВЕРЕНО и почему

1. **Полный прогон `:app:testFdroidDebugUnitTest`** (все 55 наборов, включая `util.*`, `dto.*`, `core.*`)
   не запускался — по заданию гонялся только фильтр `com.v2ray.ang.smartpool.*`. Наборы вне `smartpool`
   не перепроверены, хотя мои правки в них не входят: `getValidPoolCandidates` вызывается из
   `CoreConfigCustomBuilder`, `SmartEphemeralPoolRunner`, `SmartPoolManager` — из них тестами покрыт
   `SmartEphemeralPoolRunnerTest` (1/0/0/0, зелёный), `CoreConfigCustomBuilder` тестами не покрыт.
2. **`:app:assembleFdroidDebug`** — не запускалась (шаг P10); подтверждена только компиляция Kotlin
   (`compileFdroidDebugKotlin`) и unit-тесты.
3. **`:app:lintFdroidDebug`** — не запускался; возможные замечания к новому `object`/KDoc не смотрели.
4. **Поведение на устройстве** — превью совпавших узлов в `ServerSmartPoolActivity` и подсветка
   `isRegexError` проверены только чтением кода и юнит-тестами на чистом матчере; Compose-экран
   (`FormTextField` + `SmartPoolMatchedList`) руками не открывался. Скриншот/лог устройства — нет.
5. **Практический эффект изменений семантики фильтра в пуле** (§2.2, §2.3): что реальные подписки и
   Gist-правила дают те же (или более широкие) наборы кандидатов, на живых данных не проверялось;
   живые тесты (`make test_live`) не запускались.
6. **Потребители `getFilteredRoutingProxies` из будущих шагов** (P3 → профили `SMART_POOL` из Gist-правил,
   P9 → Compose-редактор правил) — ещё не подключены; API `AutoGroupMatcher` будет использован там,
   `ensurePolicyGroups` из master не переносился (§2.6).
7. **Внешняя сеть/окружение**: на этом куске сетевых ошибок (`No buffer space available`, `bind`) не
   воспроизводилось — все задачи шли `UP-TO-DATE`/из локального кеша; чужие фоновые задачи (в т.ч. старую
   `bg_44`) не трогал и параллельных сборок в одном checkuote не запускал.
