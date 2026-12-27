# BUGS — известные дефекты SmartPool (со слов заказчика и наблюдений)

Записи ведутся по мере поступления; каждая — с условиями воспроизведения. Ссылки на подписку —
`docs/sub.md` (файл в `.gitignore`, **никогда не коммитить**: содержит живой токен подписки).

---

## SP-1 (открыт, 2026-12-27). SmartPool: пулы пусты, даже при 256 портах, на подписке 100+ нод

**Со слов заказчика:**

> при включении смартпула по той вот подписке с 100+ нодами даже при 256 одновременных портах даёт
> сбой и почему-то все пулы — горячий, холодный, тёплый — пусты.

**Уточнения заказчика (2026-12-27):**

- Пул включался через **авто-группу `overseas auto` из Gist `rules.json`**
  (`GistAutoRuleProvider.buildPoolProfile`), а не через редактор профиля пула.
- «Сбой» наблюдался в двух формах: (1) «**smart pool dispatcher not reachable**»; (2) «**только один
  активный лидер, и он пинговался**». Логов заказчик не видел, значения в MMKV не смотрел.
- Форма (1) — это `errorStr = "SmartPool dispatcher unreachable"` из `CoreDelayTester.kt:44`:
  диспетчер поднят, но лидера в пуле нет, соединение на 10808 не обслуживается
  (`measureViaSmartPoolDispatcher` возвращает `-1`). Форма (2) — когда область подписки всё же
  оказалась корректной («Все группы»), кандидаты есть и один лидер появляется.
- **Третье наблюдение заказчика (2026-12-27):** на локальном статус-сервере `127.0.0.1:29998`
  (`SmartPoolStatusServer`) он видел **все ноды**, но у всех `пинг -1`; в других приложениях те же
  ноды работали. Его гипотезы: (а) устаревшее ядро — сабмодуль `AndroidLibXrayLite`, (б) мы что-то
  не так парсим и выбрасываем нужное.
  **Разбор по коду:** `SmartPoolBalancer` при создании ставит ноде
  `latencyMs = hist?.lastLatencyMs ?: -1L` (`SmartPoolBalancer.kt:71`) — то есть `-1` у всех нод
  означает, что ещё **ни одна проба не прошла успешно**; при этом `activeLeader = nodes[0]` выбирается
  даже без задержки, а `standbys` комплектуются только из `latencyMs > 0` (`:76-79`). Пробы идут через
  локальный socks-порт ноды: `probeLocalSocks(localPort)` → `probeSingleUrl("https://www.gstatic.com/generate_204", port)`
  (`SmartPoolProber.kt:228-255`, `TEST_URL_FALLBACK`). **Это ровно то, что даёт F6:** до исправления
  про́бер стартовал раньше ядра (`onCoreStarting` → `startSession` → `prober.start()` до того, как ядро
  откроет порты 30001+), первая же гонка `fastArrivalRace()` (`SmartPoolProber.kt:66-95`) проваливала
  все пробы → у всех нод `-1` → нет ни лидера с `latency > 0`, ни standby → диспетчер не обслуживает
  10808 → «dispatcher not reachable». После фикса F6 (пробы стартуют в `onCoreStarted()`) и это должно
  сняться. Ядро: `AndroidLibXrayLite` = `ea96a7f` (Xray-core v26.9.30, подмодуль обновлён 2026-10-01),
  то есть не «древнее», но актуальность и поддержку типов нод (33 `hysteria2`, 186 `vless`, 15 `ss`)
  надо проверить на устройстве вместе с `29998`.
  **Проверить в этапе 3:** `adb forward tcp:29998 tcp:29998` → `GET /status` до и после фикса
  (`latencyMs`, `leader`, `standbys`, наполнение тёплого/холодного), logcat на `FastStart` /
  `Active Ring calibrated` / `SmartPoolStatusServer listening`, слушающие порты 30001+, старт ядра
  на 234 inbound'ах, версия сабмодуля `AndroidLibXrayLite`.

**Условия воспроизведения:**

- Устройство: `ca8fcf7` (`RMX2063`, realme UI / Android 11, API 30) — подключено по adb.
- Подписка: `docs/sub.md` (сырой JSON подписки со списком нод, 100+ серверов).
- Настройки SmartPool: лимит портов = 256 (`maxPortLimit`), включён SmartPool-профиль подписки.
- Симптом: после включения — сбой; состояние пулов `горячий / тёплый / холодный` — все пусты.

**Состав подписки (снято 2026-12-27, декодировано в `docs/sub-nodes.txt`, файл в `.gitignore`):**

- 234 строки-ноды на 179 различных хостах (максимум 14 нод на один хост, хостов с более чем одной
  нодой — 26). После `SmartPoolNodeFilter.filterAndDeduplicate` остаётся ~205–216 кандидатов.
- Схемы: `vless` — 186, `hysteria2` — 33, `ss` — 15.
- Отдача эндпоинта: `Content-Encoding: gzip`, внутри base64 со списком нод; **без заголовков
  `User-Agent: v2raytun/android`, `X-HWID`, `X-Device-Model`, `X-Device-OS`, `X-Ver-OS`,
  `X-App-Version` эндпоинт отвечает `404 page not found`** — значения брать из mimicry-профиля
  `MimicryProfile.HAPP_DEFAULT` (`SmartRadarCapture.kt`) и заголовков `SmartSubFetcher.kt:387–393`.
- Лимит портов (`DEFAULT_PORT_LIMIT = 256`) кандидатов покрывает с запасом (~205–216 < 256),
  поэтому симптом «все пулы пусты» не объясняется нехваткой портов.

**Разведка (отчёты `docs/reports/21-sp1-recon.md`, `22-sp1-recon.md`):** главная причина — «подписка-цель»
профиля пула оказывается идентификатором самой группы пула `__smart_pool_group__`: он приходит из
`ServerSmartPoolActivity.kt:36-37` (`subscriptionId = SMART_POOL_GROUP_ID`), подставляется в
`SmartPoolUiState.fromProfileItem` (`SmartPoolUiState.kt:70`) и сохраняется в `smartPoolTargetSubId`
(`:46`), а затем `SmartPoolManager.kt:163` / `CoreConfigCustomBuilder.kt:17` читают
`MmkvManager.decodeServerList("__smart_pool_group__")` — там только `SMART_POOL`-профили, которые
`AutoGroupMatcher.isValidForAutoGroup` (`AutoGroupMatcher.kt:44`) отсеивает ⇒ 0 кандидатов ⇒ пустые пулы.
План исправления — `22-sp1-recon.md`, шаги `I1…I4`, `F1…F6`, `T1…T7`, `N1…N4`, `C1…C4`.

**Гипотезы для проверки (не подтверждены):**

1. Ядро (`libv2ray.aar`) не стартует или падает на конфиге с большим числом inbound'ов — смотреть
   `adb logcat -s GoLog:* com.v2ray.ang:* AndroidRuntime:*` и `SmartPool*`.
2. `SmartPoolConfigBuilder`/`SmartPoolBalancer` не наполняет пулы: ноды не проходят фильтр, либо
   рекрутер не получает кандидатов (проверить `SmartPoolRecruiter`, `SmartPoolNodeFilter`,
   `SmartPoolManager.getValidPoolCandidates` — с P2 фильтр применяется к `"[TYPE] remarks"`!).
3. Порты: диапазон `BASE_POOL_PORT … +256` конфликтует/занят, либо `DISPATCHER_PORT` не поднимается.
4. Таймауты прогрева: `SmartFastStart`/`SmartWarmPoolFlow` не успевают за время до первого запроса.

**Связанное:**

- Бенчмарк `SmartPoolResourceBenchmarkTest.benchmarkScalingAcrossLimits`: на 128 нодах генерация
  конфига укладывалась в порог 1000 мс не всегда (наблюдалось 1160 мс) — то есть на 300+ нодах
  `SmartPoolConfigBuilder.buildMultiInboundConfig` может быть узким местом по времени.
- С P2 фильтр пула матчится по строке `"[TYPE] remarks"`, а не по `remarks` (паритет с master):
  якорные шаблоны вида `^🇩🇪`/`^Russia` перестали матчить; битый regex (`DE[`) даёт литеральный
  поиск и может обнулить пул (см. отчёт `docs/reports/05-master-port-P2-acceptance.md`, R4).

**Как проверять (короткий цикл):**

```powershell
$adb = 'E:\Android\Sdk\platform-tools\adb.exe'
& $adb -s ca8fcf7 devices
& $adb -s ca8fcf7 logcat -c
# включить SmartPool в приложении (или через интент/настройки), затем:
& $adb -s ca8fcf7 logcat -d -s AndroidRuntime:* SmartPool:* GoLog:* com.v2ray.ang:*
```

Ожидаемый результат после исправления: с подпиской из `docs/sub.md` и лимитом 256 портов SmartPool
стартует без сбоя, `горячий` пул наполняется, `тёплый/холодный` наполняются по мере рекрутинга.
