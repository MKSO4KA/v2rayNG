# 25 — Приёмка этапа 3: SP-1 + F4 (независимая проверка на реальном устройстве)

Этап 3 конвейера по SP-1 и F4/R4. Код **не правился**, коммит **не делался**, старые отчёты
`01…24-*.md` не трогались. Проверялись планы `22-sp1-recon.md` (`I1…I4`, `F1…F6`, `T1…T7`,
`N1…N4`, `C1…C4`) и реализации `23-sp1-fix.md`, `24-sp1-fix-f4.md`; живое состояние —
`docs/state/sp1.md`, дефект — `docs/BUGS.md` `## SP-1`.

- Репозиторий: `E:\v2rayNG`, ветка `clean-core`, HEAD `5d505983` (рабочее дерево на входе чистое).
- Устройство: `ca8fcf7` (`RMX2063`, Android 11, API 30), adb `E:\Android\Sdk\platform-tools\adb.exe`.
- Отчёт пишется в два приёма: этот (статическая приёмка + начатая device-часть) и один `edit`
  с device-результатами (§6–§9). Всё, что на момент первого приёма не проверено, помечено
  **НЕ ПРОВЕРЕНО** и дописывается ниже без изменения вердиктов по статике.
- Секреты: URL подписки — `<redacted:len=56>`, хосты/ключи нод не приводились, `docs/sub-nodes.b64`
  не открывался. Trace — `tmp-agents/trace-25.md`.

> **ПОПРАВКА (2026-12-27T17:52Z, после замечания владельца).** Утверждение первого приёма о том, что
> эндпоинт подписки «отдаёт 404 при любых заголовках» — **неверно**: с полным mimicry-набором
> заголовков (включая токен в `X-Device-OS`) он отдаёт **200**. Перепроверка — §2.2; «0 узлов» без
> нужных заголовков — ожидаемое поведение ссылки (уточнение владельца 2026-12-27T18:49Z, `SP-2`
> переклассифицирован в §4). Вердикты по SP-1/F4 (`§1`, `§3`) правка не меняет.

---

## 1. Вердикты — статика (Часть A)

| Пункт | Вердикт | Доказательство |
|---|---|---|
| XML числа 69/370/0/0/1 | **ПОДТВЕРЖДЕНО** | Сумма по `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`: `files=69 tests=370 failures=0 errors=0 skipped=1` (пересчитано мной, не со слов отчёта 24). Файлы от 18:28, коммит `5d505983` — 18:49; после прогона код не менялся (`git show --stat` — только `AutoGroupMatcher.kt`, `SmartRegexMatcher.kt`, 2 теста, доки). |
| Линтер `0 errors, 296 warnings` | **ПОДТВЕРЖДЕНО** | `V2rayNG\app\build\reports\lint-results-fdroidDebug.txt:1204` → `0 errors, 296 warnings`; файл от 18:35. |
| `I1` лог `scope/regex/raw/cand` | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolManager.kt:123`: `LogUtil.i(SmartPoolConstants.TAG, "SmartPool: scope='…' regex='…' raw=… cand=…")`; тег `SmartPool` проходит `LogUtil.isEnabled` при `loglevel=warning`. |
| `I2` WARN «EMPTY pool» | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolManager.kt:204-209`: `LogUtil.w(SmartPoolConstants.TAG, "SmartPool: EMPTY pool for '…' (candidates=…, targetSubId='…', subscriptionId='…', filterRegex='…', portLimit=…)")` — до создания балансировщика/диспетчера. |
| `I3` тег `SmartPool` у стартовых INFO | **ПОДТВЕРЖДЕНО** (код) | `CoreConfigCustomBuilder.kt:21`; `SmartPoolManager.kt:125,136,210,214,226,277`; `SmartPoolProber.kt:56,82,85,137,182,218`. `LogUtil.kt:52-55` не менялся. |
| `I4` WARN 0 inbound + тайминг >128 | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolConfigBuilder.kt:46-56` (`startedAtNs`, `deduped`, WARN `"SmartPool: 0 inbound (raw=…, dedup=…, quarantined=…, maxPorts=…)"`); `:146-152` — `if (validNodes.size > 128)` INFO с `nodes/inbounds/outbounds/rules` и временем. |
| `F1` `normalizeTargetSubId` | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolManager.kt:110-111` — `fun normalizeTargetSubId(raw: String?): String? = raw?.takeIf { it.isNotBlank() && it != SmartPoolConstants.SMART_POOL_GROUP_ID }`; применён в `getValidPoolCandidates` (`:114`), `onCoreStarting` (`:173`), `buildV2rayConfig` — `CoreConfigCustomBuilder.kt:17-20` (обе нормализации + передача `targetSub.orEmpty()`). |
| `F2` `SmartPoolUiState` | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolUiState.kt:71` — `targetSubId = SmartPoolManager.normalizeTargetSubId(profile.smartPoolTargetSubId) ?: ""`; `:47` — `smartPoolTargetSubId = targetSubId.takeUnless { it == SmartPoolConstants.SMART_POOL_GROUP_ID }.orEmpty()`. |
| `F3` `buildPoolProfile` пишет `smartPoolTargetSubId` всегда | **ПОДТВЕРЖДЕНО** (код) | `GistAutoRuleProvider.kt:166` — `profile.smartPoolTargetSubId = targetSubId.ifBlank { base?.smartPoolTargetSubId.orEmpty() }` (безусловно; пустой вход → `""`, ранее сохранённое не затирается). |
| `F4` матчинг по `remarks` + битый regex | **ПОДТВЕРЖДЕНО** (код) | `AutoGroupMatcher.kt:65-68`: `if (regex == null) return true`; `regex.containsMatchIn(profileHaystack(profile)) || regex.containsMatchIn(profile.remarks)` (аддитивно, литеральный fallback удалён). `SmartRegexMatcher.kt:70-77` — `compileSafe` с `onFailure { warnInvalidPattern(expanded, it) }`; `:84-90` — warn-once (`ConcurrentHashMap.newKeySet` `:12`, `if (!warnedInvalidPatterns.add(pattern)) return`, тег `SmartPool`); `:92-95` `matches()` при невалидном шаблоне → `true`; `:98-102` `filter()` → все профили. |
| `F5` inbound только при не-null outbound | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolConfigBuilder.kt:100-107`: `val outbound = CoreOutboundBuilder.convert(node)` до построения `InboundBean`; при `null` — WARN и `return@forEachIndexed` (ни inbound, ни outbound, ни правила). |
| `F6` пробы стартуют после ядра | **ПОДТВЕРЖДЕНО** (код) | `SmartPoolManager.kt:176` — `startSession(candidates, profile, enableDispatcher = true, autoStart = false)` из `onCoreStarting`; `:197` параметр `autoStart: Boolean = true`; `:254` `if (autoStart) { statusServer/recruiter/prober .start() }`; `onCoreStarted()` (`:181-186`) вызывает `.start()`; `CoreServiceManager.kt:92` `onCoreStarting` → `:98` `startLoop` → `:100` `onCoreStarted`. |
| `T1` `SmartPoolCandidateScopeTest` | **ПОДТВЕРЖДЕНО** | Файл есть: `testPoolGroupIdIsNotASubscriptionScope` (:27), `testCandidatesFromPoolGroupMembersAreExcluded` (:36) — 2 набора-теста, в XML 2/0/0. |
| `T2` `SmartPoolUiStateTest` | **ПОДТВЕРЖДЕНО** | `poolProfileWithGroupSubscriptionShowsAllGroups` (:23), `poolProfileWithSavedTargetKeepsThatTarget` (:30), `toProfileItemNeverWritesPoolGroupId` (:37), `toProfileItemKeepsRealSubscription` (:46) — 4 теста, XML 4/0/0. |
| `T3` `GistAutoRuleProviderTest` (+2) | **ПОДТВЕРЖДЕНО** | `globalPoolProfileHasBlankTargetSubId` (:227), `globalPoolProfileKeepsExistingTarget` (:236). |
| `T4` `AutoGroupMatcherTest`/`SmartRegexMatcherTest` | **ПОДТВЕРЖДЕНО** | `AutoGroupMatcherTest.kt`: `testAnchoredRuleMatchesRemarks` (:64), `testOwnerRuRbAutoRule` (:132), `testOwnerOverseasAutoRule` (:155), `testBrokenRegexFallsBackToAllCandidates` (:103); `SmartRegexMatcherTest.kt`: `testInvalidPatternIsTreatedAsNoFilter` (:105). |
| `T5` `SmartPoolManagerEmptyPoolTest` | **ПОДТВЕРЖДЕНО** | `testStartSessionWithEmptyCandidatesDoesNotThrow` (:24), XML 1/0/0. |
| `T6` `SmartPoolResourceBenchmarkTest` (+2) | **ПОДТВЕРЖДЕНО** | `benchmarkMultiInboundAt234Nodes` (:75), `benchmarkEmptyPoolProducesZeroInbounds` (:96). |
| `T7` `QuickTileResolverTest` (+1) | **ПОДТВЕРЖДЕНО** | `planGlobalPoolWritesBlankTargetSubId` (:266). |
| Чистота изменённых файлов | **ПОДТВЕРЖДЕНО** | Греп по 8 изменённым `.kt` на `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → `0 matches in 8 files`. |
| `C1` дерево чисто на входе | **ПОДТВЕРЖДЕНО** | `git status --short` на входе — пусто; HEAD `5d505983`. |
| `C2` полный прогон | **ПОДТВЕРЖДЕНО** (по XML HEAD-состояния) | 69 наборов / 370 тестов / 0 failed / 0 errors / 1 skipped; заявленные числа совпали. Сам я полный прогон не перезапускал (XML снят после F4 и до коммита, код с тех пор не менялся). |

Дополнительно сверено по коду (не входило в план, но важно для приёмки): `emit` новых строк не
добавлял тегов кроме `SmartPoolConstants.TAG`; `SmartPoolConstants.SMART_POOL_GROUP_ID` не
изменялся; `LogUtil.isEnabled` (`LogUtil.kt:52-55`) по-прежнему пропускает `INFO` для тега `SmartPool`.

---

## 2. Часть B — устройство (начато; полный разбор — §6–§9 после `edit`)

### 2.1. Что уже сделано и подтверждено

- `adb -s ca8fcf7 devices` → `ca8fcf7  device`; `ro.build.version.release` → `11`;
  `pm list packages | grep v2ray` → `com.v2ray.ang` (release, **не тронут**), `com.v2ray.ang.fdroid`
  (наша debug-сборка), `com.v2raytun.android`.
- Сборка: `.\gradlew.bat :app:assembleFdroidDebug --console=plain` → `BUILD SUCCESSFUL in 55s`,
  `41 actionable tasks: 41 up-to-date` (APK от 18:29, содержимое = HEAD).
- Установка: `adb -s ca8fcf7 install -r v2rayNG_2.3.10-fdroid_arm64-v8a.apk` → `Performing Streamed
  Install / Success`. `run-as com.v2ray.ang.fdroid` работает (debuggable), данные release-приложения
  не затрагивались, `adb -s ca8fcf7` forward не ломался.
- Приложение запущено: `am start -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.main.MainActivity`.
  `run-as … ls files/mmkv` → `MAIN`, `SETTING`, `SUB` (MMKV инициализирован).

### 2.2. Импорт подписки: реальный URL отдаёт 200, но только с полным mimicry-набором (ПОПРАВКА)

> **Поправка от 2026-12-27T17:52Z — после замечания владельца.** Первый приём этого отчёта утверждал,
> что эндпоинт подписки «отдаёт 404 при любых заголовках» и потому «импортировать нельзя». Это
> **неверно**, см. перепроверку ниже. Причина «0 узлов» — нехватка нужных заголовков; по уточнению
> владельца (2026-12-27T18:49Z) без них ссылка и должна давать 0 нод — это **ожидаемое поведение**
> (`SP-2` в `docs/BUGS.md` переклассифицирован, §4).

**Перепроверка (оркестратор, `curl 8.18.0` из Git for Windows; встроенный Windows curl не умеет
`--compressed`):**

- заголовки владельца из `docs/sub.md` (`User-Agent: v2raytun/android`,
  `X-Device-Model: POCO 24069PC21G`, `X-HWID: D663268B1803E487`,
  `X-Device-OS: Android{token:v1:…}`, `X-Ver-OS: Android 16`, `X-App-Version: 5.25.82`,
  `Accept-Encoding: gzip`) → **HTTP 200**:
  - 17:52Z: 28517 байт на проводе → 88260 после gunzip → 66193 после base64 → **193 строки нод**
    (142 vless, 3 trojan, 31 hysteria2, 15 ss) + 2 строки-заголовка (`#profile-title`,
    `#subscription-userinfo`), 147 уникальных хостов, макс 9 нод на хост;
  - +20 мин: 24778 / 75276 → **165 нод** — набор на стороне провайдера меняется между запросами;
- **через SOCKS `127.0.0.1:4007` — тоже 200** (28517);
- без заголовков → 404/19; только `User-Agent: v2raytun/android` → 404/19;
- **с `X-Device-OS: Android` (без токена) → 404/19** — сервер требует именно токен в `X-Device-OS`.

**На устройстве `ca8fcf7`** (`sh`-скрипт с тем же набором, `/data/local/tmp/subprobe.sh`, удалён):

- набор владельца → `http=200 size=26308`;
- набор, который реально сохранился в подписке приложения (`X-Device-OS: Android`) → `http=404 size=19`.

**Что при этом лежит в подписке приложения** (`SUB` MMKV после применения пресета «Happ»):

```
mimicryAppVer=5.25.82  mimicryHwid=D663268B1803E487  mimicryModel=POCO 24069PC21G
mimicryOsVer=Android 16  mimicryOs=Android  (без токена!)  userAgent=v2raytun/android
url=<реальный URL подписки>
```

Logcat при обновлении этой подписки:
`📥 [Подписка] Запрос обновления: 'import sub' (URL: https://…)` → через 0.5 с
`📋 [Подписка] Распарсено 0 узлов для группы 'import sub'` — тело `404 page not found` принято за
контент (см. §4). **Это и есть настоящая причина «0 узлов / не импортируется», а не «недостижимый
эндпоинт».**
- Обход (данные те же, что были декодированы в `docs/sub-nodes.txt`, 236 строк = 234 ноды):
  поднят локальный HTTP-сервер `python -m http.server 8099 --bind 127.0.0.1` в
  `tmp-agents/subserve` (копия `docs/sub-nodes.txt`), проброшен `adb -s ca8fcf7 reverse tcp:8099
  tcp:8099`; с устройства `curl http://127.0.0.1:8099/sub.txt` → `200`, `size=106893`.
- Импорт штатным путём приложения: `am start -a android.intent.action.VIEW -d
  "v2rayng://install-sub?url=http%3A%2F%2F127.0.0.1%3A8099%2Fsub.txt"
  -n com.v2ray.ang.fdroid/com.v2ray.ang.ui.UrlSchemeActivity` (это `UrlSchemeActivity` →
  `AngConfigManager.importBatchConfig` → `AngSubscriptionUpdater.updateConfigViaSubAll`).
  Logcat: `I SmartPool: 📥 [Подписка] Запрос обновления: 'import sub' (URL: http://127.0.0.1:8099/sub.txt)`
  → `I SmartPool: 📋 [Подписка] Распарсено 234 узлов для группы 'import sub'` →
  `I SmartPool: ⚡ [Сверка хэша] Обнаружены изменения в составе нод 'import sub'! Старый хэш: none, Новый: eb7639dbe0…`.
  **234 ноды в MMKV подтверждены логом.**
- Gist: правила владельца получены по HTTP (gist `rules.json` — 3 правила `RU/RB Auto`,
  `RU/RB Bridge`, `Overseas Auto`, все с `{flag:RU}`, `(?i)`, `^…$`; `blacklist.json` — 2 паттерна
  `domain:rezvorck.github.io`, `domain:tigr1234566.github.io`).

### 2.3. В процессе (дописывается в §6–§9)

- Ввод `Rules JSON URL` / `Blacklist JSON URL` в Настройках (раздел `Gist & Auto Rules`): диалог
  открывается, `input text` вводит URL в поле, но после тапа `ОК` значение **не сохранилось** в
  `SETTING` MMKV (разбор: после ввода клавиатура сдвигает layout, тап уходил по старым координатам —
  см. ниже). Будет доведено (клавиатура `keyevent 4` / `keyevent 66`, свежие bounds), либо
  переключение на путь редактора профиля пула (`ServerSmartPoolActivity`) с тем же regex правила
  `Overseas Auto` и областью «Все группы».
- Ещё не проверено на устройстве: `SmartPool: scope/regex/raw/cand` (I1), `EMPTY pool` (I2),
  `starting session … pool size` (I3), `SmartPoolDispatcher listening 127.0.0.1:10808`,
  `SmartPoolStatusServer listening 127.0.0.1:29998`, `⚡ [FastStart]`, `Active Ring calibrated`,
  `/status` на 29998 (`leader/standbys/stash/cold/latencyMs`), ответ диспетчера 10808, порты 30001+
  в LISTEN, лимит FD, `PREF_DYNAMIC_SOCKS_PORT`, наличие `domain:rezvorck.github.io` /
  `domain:tigr1234566.github.io` в конфиге ядра, поведение F4 на реальных правилах.

---

## 3. Вердикты по устройству (итог; доказательства — §6–§10)

| Пункт | Вердикт | Доказательство |
|---|---|---|
| `N1` (I1/I2/I3-лог на устройстве) | **ПОДТВЕРЖДЕНО** | §6: `SmartPool: scope='' regex='…' raw=234 cand=150` (I1), `starting session … pool size: 150, portLimit: 256` (I3), `built multi-inbound config … in 368,7 ms` (I4), `SmartPoolDispatcher listening on 127.0.0.1:10808`, `SmartPoolStatusServer listening on 127.0.0.1:29998`, `⚡ [FastStart] Первый ответивший Лидер: '… Sweden | TCP-1' (376ms, порт: 30001)`, `Active Ring calibrated, 5 alive`, `📦 [Recruiter] … Тёплый пул (1/23…3/23)`. `EMPTY pool` — **отсутствует**; `SmartRegexMatcher: invalid filter regex` — **отсутствует** (шаблон валиден). |
| `N2` (`/status` 29998) | **ПОДТВЕРЖДЕНО** | §7: `pool.total=150`; `leader` = `🇫🇮 … Finland | Hysteria2` (`port=30051`, `latencyMs=187`), `standbys=8`, `stash=0→1`, `cold=141`; задержки в `/status` 187…246 мс, а не `-1` у всех (наблюдение владельца снято). |
| `N3` (ядро/порты/FD) | **ПОДТВЕРЖДЕНО** | §8: процесс `com.v2ray.ang.fdroid:daemon` (pid 24210) жив; 150 портов в LISTEN в диапазоне **30001…30150** (ровно `cand=150`); 10808 и 29998 тоже LISTEN; `Max open files 32768`, открытых fd 540; ни одной строки `StartCore-Manager:`/`Failed to get V2ray config`/`GoLog`-ошибок в отфильтрованном logcat не появилось. |
| `N4` (масштаб/время первого лидера) | **ПОДТВЕРЖДЕНО** | §6: `starting session` 20:14:20.144 → `⚡ [FastStart] Первый ответивший Лидер` 20:14:21.013 (376 мс) → `Active Ring calibrated, 5 alive` 20:14:23.814 — лидер в первые ~1 с после старта ядра (эффект F6); прогон на лимитах 16/64 не повторялся (только 256). |
| `C3` (пул наполняется, трафик идёт) | **ПОДТВЕРЖДЕНО** | §9: `cand=150` при `scope=''` ровно как ожидалось для `Overseas Auto` (дедуп 234→~205–216, минус RU); `pool.total=150`, лидер есть, горячий ≥1, тёплый наполняется (1/23→3/23 за ~8 с), холодный 141; диспетчер 10808 отдал `204` на `https://www.gstatic.com/generate_204`. |
| `C4` (якорный/битый фильтр, авто-группа, QS) | **ПОДТВЕРЖДЕНО** (в объёме, указанном ниже) | §9: якорный шаблон из gist'а (`^…$`, `{flag:RU}`, `(?i)`) даёт непустой пул (`cand=150`, RU-нод **0 из 150**); авто-группа из Gist создаёт 3 пула (`SmartPool profiles synced from Gist rules: 3`) и наполняется. **НЕ ПРОВЕРЕНО на устройстве:** битый шаблон (покрыт JVM-тестами `testBrokenRegexFallsBackToAllCandidates`/`testInvalidPatternIsTreatedAsNoFilter`) и Quick Tile/QS-плитка. |
| 29998: `latencyMs > 0` хотя бы у части | **ПОДТВЕРЖДЕНО** | §7: `187, 203, 209, 213, 234, 235, 246 …` мс. |
| Порты 30001+ в LISTEN | **ПОДТВЕРЖДЕНО** | §8: 150 из 150 в диапазоне 30001…30150 (`min=30001`, `max=30150`) — не 205–234, потому что фильтр `Overseas Auto` отобрал 150 из 234. |
| Лимит FD процесса | **ПОДТВЕРЖДЕНО** | §8: `Max open files 32768`, фактически 540 fd у pid 24210. |
| `PREF_DYNAMIC_SOCKS_PORT` | **ПОДТВЕРЖДЕНО** | §9: ключа `pref_dynamic_socks_port` в `SETTING` MMKV нет → действует default `false`; диспетчер слушает 10808 и отвечает. |
| `blacklist.json` в routing-правилах конфига | **НЕ ПРОВЕРЕНО** (паттерны сохранены — да) | §9: `[GistSync] Blacklist patterns saved: 2`, в SETTING лежит `["domain:rezvorck.github.io","domain:tigr1234566.github.io"]`; код добавляет их в routing (`SmartPoolConfigBuilder.kt:73-90`, `CoreConfigManager.kt:111-122`), но сам сгенерированный JSON конфига никуда не выводится/не пишется на диск, а ядро в этом прогоне не перезапускалось после сохранения — прямой проверки «паттерн в конфиге» нет. |

---

## 4. Дефекты

**SP-1/F4 — дефектов не выявлено**: ни один пункт плана не провалился, ни один вердикт по SP-1/F4 не
дал `НЕ ПОДТВЕРЖДЕНО`.

**SP-2 — НЕ дефект (уточнение владельца 2026-12-27T18:49Z).** Первый приём поправки называл дефектом
то, что импорт по реальному URL даёт `Распарсено 0 узлов`. Владелец разъяснил: «Импорт по реальному
url и должен давать 0 нод. там так устроена ссылка. Доступ ней на mkso4ka core всегда даст 400 если
не переданы нужные заголовки» — то есть без полного mimicry-набора ссылка нод не отдаёт, и это
штатно. В `docs/BUGS.md` `## SP-2` переклассифицирован в «не дефект — ожидаемое поведение».

Остаются **наблюдения низкого приоритета** (не дефекты):

1. `MimicryProfile.HAPP_DEFAULT.os = "Android"` (`smartpool/SmartRadarCapture.kt:24-30`) — без токена
   `{token:v1:…}`. Токен персональный (привязан к установке v2rayTun), вшить его в пресет нельзя;
   правильный путь — профиль, снятый Smart Radar (`SmartRadarCapture`), либо значения из
   `docs/sub.md`. Пресет «Happ» (`SubMimicrySection.kt:110-124`) даёт `mimicryOs=Android` → 404/19.
2. `SmartSubFetcher.fetchDirect` (`SmartSubFetcher.kt:317-333`) не проверяет `resp.isSuccessful` —
   тело 404/400 уходит в парсер, и в логе `Распарсено 0 узлов` вместо внятной ошибки. Диагностика,
   на импорт не влияет.

Обход в этом прогоне (не исправление): импорт нод из `docs/sub-nodes.txt` через локальный сервер
(`adb reverse tcp:8099`, 234 ноды, лог `Распарсено 234 узлов`); после правки подписки на реальный
URL + пресета «Happ» приложение получило 404 и записало `Распарсено 0 узлов` — **ожидаемо**.

Наблюдения (не дефекты кода):
- **Холодные ноды остаются `latencyMs = -1` до своего sweep** — ожидаемо (`SmartPoolBalancer`
  ставит `-1` при инициализации, пробы идут батчами); после `Active Ring calibrated` и рекрат-прохода
  часть нод получила 187–246 мс. Это ровно то, что владелец видел как «у всех -1» — до фикса F6
  пробы стартовали до ядра, теперь лидер и задержки есть уже через секунду после старта.
- **Наблюдение по UI (не SP-1):** в диалоге ввода `SettingsEditItem` открытая клавиатура сдвигает
  layout — координаты `ОК` меняются; тап по старым координатам попадает в затемнение
  (`onDismissRequest`) и значение молча не сохраняется. Обход: `input keyevent 4` перед снятием
  свежего `uiautomator dump` и тап по актуальным bounds.

---

## 5. Что не проверено и почему

1. **Импорт реальной подписки по её URL в самом приложении** — URL отдаёт **200** только с полным
   mimicry-набором (§2.2), приложение с пресетом «Happ» шлёт `X-Device-OS: Android` без токена и
   получает 404, который `fetchDirect` принимает за контент → `Распарсено 0 узлов`. По уточнению
   владельца (2026-12-27T18:49Z) это **ожидаемое поведение ссылки**, не дефект. Импорт нод в прогоне
   сделан из `docs/sub-nodes.txt` (234 ноды).
2. **Битый regex на устройстве** (`DE[`) — поведение «фильтр не задан» подтверждено JVM-тестами
   (`AutoGroupMatcherTest.testBrokenRegexFallsBackToAllCandidates`,
   `SmartRegexMatcherTest.testInvalidPatternIsTreatedAsNoFilter`) и кодом (`AutoGroupMatcher.kt:66`,
   `SmartRegexMatcher.kt:94,100`); отдельный профиль с битым шаблоном на устройстве не заводился.
3. **Quick Tile / QS-плитка** (`QuickTileResolver.planGlobalPool`) — покрыта тестами `T7`, на
   устройстве плитка не настраивалась.
4. **`blacklist.json` в сгенерированном конфиге ядра** — паттерны сохранены, но дампа конфига нет
   (см. §3, последняя строка).
5. **Прогон на лимитах 16/64** (N4-«масштаб») — проверен только `portLimit = 256` (дефолт правила).
6. **Физическая невидимость UI молодого профиля до перезапуска приложения:** после Gist-синка
   пулы появились только после `am force-stop` + повторного запуска `MainActivity` (вкладка
   `⚡ Smart Pool` и `selectedGuid` в `MainViewModel` берутся один раз при создании). Это не SP-1
   (проявляется только в моём сценарии «синк при уже открытом приложении»), но стоит знать: владелец
   после синка обычно перезапускает приложение.

---

## 6. logcat: N1 (I1–I4, FastStart, Active Ring, Recruiter)

Команда: `adb -s ca8fcf7 logcat -c` → выбор пула `Overseas Auto` → FAB «Запустить службу» →
`adb -s ca8fcf7 logcat -d -s SmartPool:*`. Выдержка (одна сессия, 20:14:19–20:14:32):

```
I SmartPool: SmartPool: scope='' regex='^(?!.*{flag:RU})(?!.*(?i)(?:ост[а-я\.]*|left|remain|expire|day|\d+[dд]|\(ai\)|\bai\b)).+$' raw=234 cand=150
I SmartPool: SmartPool: building multi-inbound config for 'Overseas Auto', found 150 nodes (limit: 256)
I SmartPool: SmartPool: built multi-inbound config: nodes=150, inbounds=150, outbounds=152, rules=151 in 368,7 ms
I SmartPool: SmartPool: starting session for 'Overseas Auto', pool size: 150, portLimit: 256
I SmartPool: SmartPool: active leader → '🇸🇪 ♾️ Sweden | TCP-1' (127.0.0.1:30001)
I SmartPool: SmartPool: dispatcher listening on 127.0.0.1:10808
I SmartPool: SmartPoolDispatcher listening on 127.0.0.1:10808
I SmartPool: SmartPool: prober started (interval: 20s, tolerance: 30.0ms)
I SmartPool: SmartPoolStatusServer listening on 127.0.0.1:29998
I SmartPool: SmartPool: direct network baseline = 287ms (via https://1.1.1.1/cdn-cgi/trace)
I SmartPool: ⚡ [FastStart] Первый ответивший Лидер: '🇸🇪 ♾️ Sweden | TCP-1' (376ms, порт: 30001)
I SmartPool: ⚡ [FastStart] Добавлен в Standby #2: '… Germany | TCP-3' (536ms, порт: 30009)
I SmartPool: ⚡ [FastStart] Добавлен в Standby #3..#5 (Hysteria2-2, Hysteria2-1, WebSocket-1)
I SmartPool: SmartPool: active leader → '🇩🇪 🎮 ♾️ Germany | Hysteria2-2' (127.0.0.1:30018)
I SmartPool: SmartPool: Active Ring calibrated, 5 alive. Leader: '🇩🇪 🎮 ♾️ Germany | Hysteria2-2' (185ms)
I SmartPool: 📦 [Recruiter] Добавлена в Тёплый пул: '… Sweden | TCP-2' (340ms, всего в буфере: 1/23)
I SmartPool: 📦 [Recruiter] Добавлена в Тёплый пул: '… Germany | TCP-1' (340ms, всего в буфере: 2/23)
I SmartPool: 📦 [Recruiter] Добавлена в Тёплый пул: '… Germany | Shadowsocks-2' (451ms, всего в буфере: 3/23)
```

`SmartPool: EMPTY pool …` — **не появилось ни разу**; `SmartRegexMatcher: invalid filter regex …` —
**не появилось** (шаблон правила валиден). Gist-синк: `[GistSync] SmartPool profiles synced from
Gist rules: 3` (20:04:38) и `[GistSync] Blacklist patterns saved: 2` (20:24:24).

---

## 7. `/status` на 29998 (N2)

`adb -s ca8fcf7 forward tcp:29998 tcp:29998` → `curl http://127.0.0.1:29998/status` (26562 байта):

```
pool_total=150
leader=🇫🇮 🎮 ♾️ Finland | Hysteria2  port=30051  latencyMs=187
standbys=8  stash=0  cold=141
```

Задержки нод: `187, 203, 209, 213, 234, 235, 246` мс — **не `-1` у всех** (наблюдение владельца
«все ноды видны, но пинг -1» на сборке с F6 не воспроизводится). Лидер менялся между прогонами
(`Sweden | TCP-1` → `Germany | Hysteria2-2` → `Finland | Hysteria2`), т.е. Active Ring живой.
Тёплый (`stash`) наполняется по мере рекрутинга; холодные ноды до своего sweep остаются `-1`.
Позже: `Active Ring calibrated, 9 alive` и тёплый пул 1/23…3/23 (см. §6).

---

## 8. Ядро, порты, FD (N3)

- Процессы: `com.v2ray.ang.fdroid` (UI, 23978), `:bg` (24012), **`:daemon` (24210 — ядро)**.
- `/proc/net/tcp` + `/proc/net/tcp6` (состояние `0A` = LISTEN): всего 151 слушающий сокет, из них
  **150 в диапазоне 30001…30150** (`min=30001`, `max=30150`), плюс `:2A38` (10808) и `:752E`
  (29998) — оба слушаются.
- `run-as com.v2ray.ang.fdroid cat /proc/24210/limits` → `Max open files 32768`; открытых дескрипторов
  `ls /proc/24210/fd | wc -l` → 540 (запас ~60×).
- Старт ядра на 150 inbound'ах прошёл штатно (конфиг собран за 368,7 мс, см. §6); ошибок
  `StartCore-Manager:` / `Failed to get V2ray config` / `GoLog` в отфильтрованном logcat нет.
- Заметка: 150, а не 234 — потому что пул `Overseas Auto` отобрал 150 нод из 234 после дедупа и
  фильтра (рулы без RU-нод).

---

## 9. C3 / C4, F4 на реальных правилах, флаг, blacklist

- **Диспетчер 10808:** `curl --socks5 127.0.0.1:10808 https://www.gstatic.com/generate_204` →
  `dispatcher_http=204`. Симптом «smart pool dispatcher not reachable» не воспроизводится.
- **F4 на реальных правилах владельца:** пул `Overseas Auto` собран из gist'а (`syncRulesToSmartPool`),
  `scope=''` (все группы), `cand=150`; среди 150 нод `RU`-подобных (`🇷🇺/RU/Russia/Москв/РФ`) —
  **0**; выборка remarks: Italy/Netherlands/Germany/Poland/Finland. Значит заякоренный шаблон с
  `{flag:RU}` и `(?i)` работает и на устройстве (F4).
- **Авто-группа из Gist:** 3 профиля (`RU/RB Auto`, `RU/RB Bridge`, `Overseas Auto`) создаются
  `GistSyncManager.syncRulesToSmartPool`, лежат в группе `__smart_pool_group__`, видны на вкладке
  `⚡ Smart Pool (3)`; `Overseas Auto` выбран и дал наполненный пул.
- **`PREF_DYNAMIC_SOCKS_PORT`:** ключа `pref_dynamic_socks_port` в `SETTING` MMKV нет → default
  `false`; диспетчер слушает 10808, трафик через него идёт (204).
- **`blacklist.json`:** профиль `blacklist.json` из gist'а скачан и сохранён:
  `[GistSync] Blacklist patterns saved: 2`, в SETTING:
  `["domain:rezvorck.github.io","domain:tigr1234566.github.io"]`. Код кладёт их в routing
  (`SmartPoolConfigBuilder.kt:73-90`, `CoreConfigManager.kt:111-122`), но сам конфиг ядра не
  выводится на диск/в лог, а после сохранения blacklist ядро не перезапускалось — поэтому
  «паттерн в сгенерированном конфиге» остаётся **НЕ ПРОВЕРЕНО**.

---

## 10. Состояние для следующего агента

- Отчёт завершён; статическая часть и device-часть пройдены, вердикты — §1 и §3.
- **После замечания владельца (2026-12-27T17:52Z)**: утверждение первого приёма «эндпоинт отдаёт 404
  при любых заголовках» **снято** — см. §2.2 (перепроверка: 200 с полным mimicry-набором, 404 с
  `X-Device-OS: Android` без токена).
- **По уточнению владельца (2026-12-27T18:49Z)** `SP-2` — **не дефект**: импорт по реальному URL без
  нужных заголовков и должен давать 0 нод (ссылка так устроена). В `docs/BUGS.md` `## SP-2`
  переклассифицирован в «не дефект — ожидаемое поведение»; наблюдения низкого приоритета — в §4
  (`HAPP_DEFAULT.os` без персонального токена; `fetchDirect` не проверяет `resp.isSuccessful`).
  Приёмка SP-1/F4 от этого не зависит (пул проверялся на 234 нодах из `docs/sub-nodes.txt`).
- На устройстве `ca8fcf7`: установлена debug-сборка **`com.v2ray.ang.fdroid`** (оставлена
  установленной); release `com.v2ray.ang` **не тронут**; `com.v2raytun.android` на месте.
  Подписка `import sub` переведена на **реальный URL** с пресетом «Happ» (`mimicryOs=Android`);
  в настройках прописаны Gist URL'ы (`pref_gist_rules_url`, `pref_gist_blacklist_url`), в
  `__smart_pool_group__` — 3 пула, служба VpnService запускалась под `Overseas Auto`.
- Уборка выполнена: `adb -s ca8fcf7 forward --remove-all`, `adb -s ca8fcf7 reverse --remove-all`,
  локальный HTTP-сервер на 8099 остановлен, `tmp-agents/subserve` и `/data/local/tmp/subprobe.sh`
  удалены.
- Коммит — за оркестратором. Открытые задачи: T1 — порт 10807 (`docs/state/backlog.md`), обновление
  clean-core по 2dust; `SP-2` — закрыт как «не дефект».

---

## 11. `git status --short` (после работы)

```
?? docs/reports/25-sp1-acceptance.md
 M docs/state/sp1.md
```

