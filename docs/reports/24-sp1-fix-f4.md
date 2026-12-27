# 24 — SP-1, этап 2: F4 (дефект R4), семантика фильтра SmartPool / автогрупп

- Ветка: `clean-core`, HEAD на старте: `3ecc7a5c` (рабочее дерево чистое).
- Предыдущий отчёт: `docs/reports/23-sp1-fix.md` (SP-1 без F4): `suites=69 tests=366 failures=0
  errors=0 skipped=1`, линт `0 errors / 296 warnings`.
- Задание: решение оркестратора из `docs/state/sp1.md` §4 и `docs/reports/22-sp1-recon.md`
  (разделы `F4` / `T4`). Коммит — оркестратор; устройство (`ca8fcf7`) не трогалось.
- Секреты не читались и в отчёт/тесты не переносились: `docs/sub-nodes.b64` не открывался,
  `docs/sub-nodes.txt` не использовался. Все remarks в тестах синтетические.
- Рабочий журнал `tmp-agents/worklog-24.md` не создавался; trace — `tmp-agents/trace-24.md`
  (оставлен на месте).

## 1. Что сделано

### 1.1. Матчинг по `remarks` (пункт 1 задания)

Было: `AutoGroupMatcher.matchProfile(profile, processedRegex, regex)` проверял только
`profileHaystack(profile)` = `"[TYPE] remarks"`. Заякоренные шаблоны вида `^🇩🇪`, `^Germany`,
`^Russia` или рыночные правила владельца с `^…$` не совпадали никогда: haystack начинается с
`"[VLESS] "`, а не с флага.

Стало (`AutoGroupMatcher.matchProfile`):

```kotlin
fun matchProfile(profile: ProfileItem, processedRegex: String, regex: Regex?): Boolean {
    if (regex == null) return true
    return regex.containsMatchIn(profileHaystack(profile)) || regex.containsMatchIn(profile.remarks)
}
```

Проверка аддитивная: профиль считается совпавшим, если шаблон совпал **по `"[TYPE] remarks"`
ИЛИ по `profile.remarks`**. Для шаблонов без якорей (в т.ч. `RU/RB Auto` и `Overseas Auto` из
gist'а) поведение не меняется — они матчились подстрокой и продолжают; `"[TYPE] "` в haystack
по-прежнему доступен (`^\[VLESS\] …` работает как раньше — регресс-защита в тесте).

Через `matchProfile` идут оба потребителя: превью (`AutoGroupRulesPlan`) и боевой подбор
(`AutoGroupMatcher.getFilteredRoutingProxies` ← `SmartPoolManager.getValidPoolCandidates`),
поэтому семантика превью и балансировщика осталась единой.

### 1.2. Битый шаблон больше не обнуляет пул (пункт 2 задания)

Было: `SmartRegexMatcher.compileSafe(pattern)` возвращал `null`, и:
- `AutoGroupMatcher.matchProfile` падал в литеральный поиск `haystack.contains(processedRegex)`
  — шаблон `DE[` не находил ничего ⇒ пул молча пустой (симптом R4);
- `SmartRegexMatcher.matches(pattern, text)` возвращал `false` (никого);
- `SmartRegexMatcher.filter(pattern, profiles)` уже возвращал `profiles` — то есть `matches()`
  и `filter()` расходились.

Стало:
- `SmartRegexMatcher.compileSafe` логирует невалидный шаблон один раз на шаблон:
  `LogUtil.w(SmartPoolConstants.TAG, "SmartRegexMatcher: invalid filter regex, filter treated as
  not set: '<шаблон>' (<причина>)")`; учёт уже отчитанных шаблонов — `ConcurrentHashMap.newKeySet<String>()`
  в `private fun warnInvalidPattern(pattern, error)`. Тег — `SmartPool` (`SmartPoolConstants.TAG`),
  чтобы WARN был виден при любом `PREF_LOGLEVEL` (в `LogUtil.isEnabled` для тега `SmartPool`
  порог — `INFO`). В JVM-тестах `android.util.Log` недоступен, `LogUtil` уходит в `println`
  (`W/SmartPool: …`), это видно в выводе теста.
- `SmartRegexMatcher.matches(pattern, text)` при невалидном шаблоне возвращает `true`
  («фильтр не задан»), как и `filter()`.
- `AutoGroupMatcher.matchProfile` при `regex == null` возвращает `true` для всех кандидатов;
  литеральный substring-fallback удалён полностью (мёртвого кода не осталось).
- `AutoGroupMatcher.getFilteredRoutingProxies` при невалидном шаблоне отдаёт всех валидных
  кандидатов (после `isValidForAutoGroup` / скоупа по `targetSubId` / дедупа по endpoint'у).
- UI-валидация не пострадала: `AutoGroupRulesPlan` и `ServerSmartPoolActivity` определяют
  «шаблон не компилируется» по-прежнему через `compileFilter(pattern) == null` — красная рамка
  и сообщение об ошибке остаются, но пул больше не пустеет.

### 1.3. Что НЕ трогалось (пункты 3–4 задания)

- `expandFlagShorthands`, `expandFlagMacros`, `normalizePattern` — без изменений.
- Области отчёта 23: `SmartPoolManager.normalizeTargetSubId`, `SmartPoolUiState`,
  `GistAutoRuleProvider.buildPoolProfile`, `SmartPoolConfigBuilder`, `SmartPoolProber` — не тронуты.
- `AndroidLibXrayLite/**`, `hev-socks5-tunnel/**` — не тронуты.

## 2. Изменённые файлы и сигнатуры

| Файл | Изменение |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/AutoGroupMatcher.kt` | `matchProfile(profile, processedRegex, regex)` — матч по haystack ИЛИ remarks, `regex == null ⇒ true`; литеральный fallback удалён; обновлены KDoc `matchProfile`/`getFilteredRoutingProxies` |
| `V2rayNG/app/src/main/java/com/v2ray/ang/smartpool/SmartRegexMatcher.kt` | `compileSafe` — `onFailure { warnInvalidPattern(…) }`; новый `private fun warnInvalidPattern(pattern: String, error: Throwable)`; `private val warnedInvalidPatterns: MutableSet<String>`; `matches(pattern, text)` — при невалидном шаблоне `true` |
| `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/AutoGroupMatcherTest.kt` | новые `testAnchoredRuleMatchesRemarks`, `testOwnerRuRbAutoRule`, `testOwnerOverseasAutoRule`; `testBrokenRegexFallsBackToLiteralSubstring` → `testBrokenRegexFallsBackToAllCandidates`; правка `testMatchProfileUsesTypeAndRemarksHaystack` (8 → 11 тестов) |
| `V2rayNG/app/src/test/java/com/v2ray/ang/smartpool/SmartRegexMatcherTest.kt` | новый `testInvalidPatternIsTreatedAsNoFilter`, импорт `assertNull` (6 → 7 тестов) |
| `docs/state/sp1.md` | секция `## Этап 2 (отчёт 24) — F4` |
| `docs/reports/24-sp1-fix-f4.md` | этот отчёт |

Публичные сигнатуры не менялись: `matchProfile(profile, processedRegex, regex)`,
`matchProfile(profile, filter)`, `compileFilter`, `getFilteredRoutingProxies`,
`SmartRegexMatcher.compileSafe/matches/filter` — те же имена, типы и арность. Новое — только
`private` помощники в `SmartRegexMatcher`.

## 3. Тесты `T4` (синтетические remarks)

`AutoGroupMatcherTest`:
- `testAnchoredRuleMatchesRemarks` — `^🇩🇪`, `^Germany`, `^Russia` теперь матчат по remarks
  (`^🇩🇪` — да, `^Germany` для `🇩🇪 Germany #1` — нет, для `Germany #3` — да); `^🇷🇺` различает
  RU/DE; `^\[VLESS\] 🇩🇪 Germany #1$` и `^\[VMESS\]` — регресс-защита матчинга по haystack;
  `getFilteredRoutingProxies(nodes, "^🇩🇪")` возвращает ровно немецкий узел.
- `testOwnerRuRbAutoRule` — реальное правило владельца `RU/RB Auto`
  (`^(?=.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд])).+$`): матчит
  `🇷🇺 Moscow #1` и `Russia Premium 1`, не матчит `🇷🇺 Russia 5d left`,
  `🇷🇺 Москва осталось 3 дня` и `🇩🇪 Germany #1`; `getFilteredRoutingProxies` даёт ровно 2 узла.
- `testOwnerOverseasAutoRule` — реальное правило владельца `Overseas Auto`
  (`^(?!.*{flag:RU})(?!.*(?i)(?:…|\(ai\)|\bai\b)).+$`): матчит `🇩🇪 Germany #1` и
  `Netherlands #2`, не матчит `🇷🇺 Moscow #1`, `Russia Fast TCP`, `[RU] Premium Server` и
  `🇫🇮 Finland (ai)`.
- `testBrokenRegexFallsBackToAllCandidates` — `DE[` и `[VLESS` не компилируются
  (`compileFilter(…) == null`), `matchProfile` = `true` для VLESS и VMESS, `getFilteredRoutingProxies`
  возвращает **оба** узла (раньше — пустой список / один); `matchProfile(profile, "DE[", null)` = `true`.
- `testMatchProfileUsesTypeAndRemarksHaystack` — обновлён: `^\[VLESS\] Moscow #1$` = `true`,
  `^\[VMESS\]` = `false`, `Moscow` и `(?i)moscow` = `true`, `berlin` = `false`. Прежние
  `assertFalse(^Moscow)` и пара ассертов на литеральный fallback (`matchProfile(vless, "moscow", null)`)
  удалены — они закрепляли старое поведение.

`SmartRegexMatcherTest`:
- `testInvalidPatternIsTreatedAsNoFilter` — `compileSafe("DE[") == null`, `matches("DE[", …)` = `true`
  для обоих узлов, `filter("DE[", profiles)` возвращает **все** профили (как и до правки — теперь
  закреплено тестом), `filter(null, …)`/`filter("   ", …)` — все, `matches(null/"   ", …)` = `true`.

Число наборов не изменилось (69): новых файлов тестов нет.

## 4. Прогоны и числа из XML

Фильтрованный прогон (промежуточные, для отладки):
`.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.smartpool.AutoGroupMatcherTest" --tests "com.v2ray.ang.smartpool.SmartRegexMatcherTest"` — `BUILD SUCCESSFUL in 7s`
(первый заход дал 1 failed: новый ассерт `matchProfile(vless, "moscow")` — regex регистрозависим,
исправлено на `"Moscow"` + `"(?i)moscow"`).

Полный прогон (`--rerun-tasks --no-build-cache`, последним, чтобы XML остался полным):

```
> Task :app:testFdroidDebugUnitTest
…
BUILD SUCCESSFUL in 1m 50s
28 actionable tasks: 28 executed
```

Числа — сумма по `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`:

```
suites=69 tests=370 failures=0 errors=0 skipped=1
```

Арифметика: `366 (отчёт 23) + 4 = 370`, наборов `69 = 69`.
+4 = `AutoGroupMatcherTest` 8 → 11 (**+3**: `testAnchoredRuleMatchesRemarks`,
`testOwnerRuRbAutoRule`, `testOwnerOverseasAutoRule`) и `SmartRegexMatcherTest` 6 → 7
(**+1**: `testInvalidPatternIsTreatedAsNoFilter`). `skipped=1` — тот же единственный skip, что и
в отчёте 23 (не связан с правками).

Сборка APK:

```
> Task :app:assembleFdroidDebug
BUILD SUCCESSFUL in 21s
41 actionable tasks: 3 executed, 38 up-to-date
```

## 5. Линт

```
.\gradlew.bat :app:lintFdroidDebug --console=plain
…
> Task :app:lintReportFdroidDebug
Wrote HTML report to file:///E:/v2rayNG/V2rayNG/app/build/reports/lint-results-fdroidDebug.html
Wrote SARIF report to file:///E:/v2rayNG/V2rayNG/app/build/reports/lint-results-fdroidDebug.sarif

> Task :app:lintFdroidDebug
…
BUILD SUCCESSFUL in 4m 49s
32 actionable tasks: 8 executed, 24 up-to-date
```

Итог отчёта `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt` (последняя строка):

```
0 errors, 296 warnings
```

Это ровно фон отчёта 23 (`0 errors / 296 warnings`) — новых ошибок и предупреждений правки не
добавили. Отдельно проверено, что в отчёте нет ни одного issue на изменённые файлы: `Select-String`
по `lint-results-fdroidDebug.txt` на `SmartRegexMatcher|AutoGroupMatcher` — **0 совпадений**.
Линтер отчитывается, а не падает (`abortOnError=false`), сборка остаётся `BUILD SUCCESSFUL`.

## 6. Греп-проверка чистоты изменённых файлов

`Select-String` по четырём изменённым `.kt` на
`POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG`
— **0 совпадений** (вывод пустой). `DIAG<N>`-меток не добавлялось, удалённого в `clean-core`
не возвращалось.

## 7. Отклонения от задания

1. **Ассерт про «флаг РФ».** В задании для `RU/RB Auto` сказано «матчит узел с флагом RU без
   ост/left/remain/expire/day и не матчит узел с флагом РФ». Буквально это противоречиво (флаг РФ
   и флаг RU — один и тот же 🇷🇺), поэтому покрыто оба прочтения: правило **матчит** `🇷🇺`-узел и
   текстовый синоним `Russia`, и **не матчит** RU-узел с «осталось/left» и не-RU узел (`🇩🇪`), а
   исключение RU-узлов проверяется на правиле `Overseas Auto`.
2. **Устаревшие ассерты.** Кроме двух кейсов, названных в `T4`, пришлось убрать два ассерта
   `matchProfile(vless, "moscow"/"berlin", null)` — они проверяли удалённый литеральный fallback
   и по новой семантике (`regex == null ⇒ true`) не имеют смысла. Само поведение «`null`-regex ⇒
   все» закреплено в `testBrokenRegexFallsBackToAllCandidates`.
3. **`LogUtil.w` вместо `println`.** В JVM-тестах `android.util.Log` не замокан: `LogUtil.log`
   ловит исключение через `runCatching` и печатает `W/SmartPool: …` в stdout. Это ожидаемо и
   видно в выводе `testBrokenRegexFallsBackToAllCandidates`.
4. **Порог логирования.** Для тега `SmartPool` `LogUtil.isEnabled` пропускает всё ≥ INFO, поэтому
   WARN о битом шаблоне виден при любом `PREF_LOGLEVEL` — отдельной настройки не добавлялось.
5. `expandFlagShorthands` / `expandFlagMacros` / `normalizePattern` не менялись — для пункта 1
   этого не потребовалось.

## 8. Состояние для следующего агента

- Код F4 в рабочем дереве (не закоммичен): `AutoGroupMatcher.kt`, `SmartRegexMatcher.kt` + два
  теста. Коммит — оркестратор.
- Проверки этапа 3 (`ca8fcf7`), которые теперь особенно важны:
  1. `smartPoolFilterRegex` в MMKV после авто-группы `overseas auto` — убедиться, что пришёл
     именно regex правила из `rules.json` (с `{flag:RU}`, `(?i)` и `^…$`), а `smartPoolTargetSubId`
     = `""` (это отчёт 23, F3); с F4 такой шаблон обязан давать непустой пул.
  2. `SmartPool: scope='…' regex='…' raw=… cand=…` (I1) — теперь ожидаем `cand > 0` для
     `overseas auto`. Если `cand = 0` при валидном regex — разбирать haystack/remarks на реальных
     данных, а не фильтр.
  3. Если в logcat появится `W/SmartPool: SmartRegexMatcher: invalid filter regex, filter treated
     as not set: '…'` — это значит, что владелец сохранил битый шаблон; пул при этом **не пустой**
     (все кандидаты), а правило нужно починить в UI (валидация там уже краснеет).
  4. Наполнение тёплого/холодного пула и число лидеров (`/status` на 29998), `PREF_DYNAMIC_SOCKS_PORT`,
     попадание `blacklist.json` в routing-правила — из §6 `docs/state/sp1.md`, к F4 не относятся.
  5. Быстрая проверка семантики на устройстве: авто-группа `overseas auto` не должна включать
     RU-узлы (в т.ч. текстовые `Russia`/`РФ`/`[RU]`) и узлы с `(ai)`/`\bai\b`, а `RU/RB Auto` —
     не должна включать узлы с «осталось»/`5d left`.
- Остаётся на оркестраторе: коммит ветки, обновление `docs/BUGS.md` / `docs/HANDOFF.md` (их не
  трогал).
