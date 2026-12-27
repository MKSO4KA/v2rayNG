# 15. Приёмка P7 (Nearby: ядро — кодек пакета и импорт без дублей, без UI)

Ветка `clean-core`, дерево `E:\v2rayNG`. Код не правился: только чтение, команды, отчёт и временный
журнал `tmp-agents/worklog-15.md` (удалён). Проверялось заявленное в `docs/reports/14-master-port-P7.md`
против `docs/reports/01-master-port-recon.md` (§4 п.1, §6 пункт **P7**, §7),
`docs/reports/02-master-port-P1.md` (там `NearbyPackageDto`/`GzipUtil`),
`docs/reports/12-master-port-P6.md` + `13-master-port-P6-acceptance.md` (как принимали Compose-кусок),
`AGENTS.md`, `docs/WORKFLOW.md` (§5–§6), `docs/HANDOFF.md`, эталон `master`
(`git show master:V2rayNG/app/src/main/java/com/v2ray/ang/ui/NearbySharingActivity.kt`).

## 0. Вердикт (10 ПОДТВЕРЖДЕНО / 0 НЕ ПОДТВЕРЖДЕНО / 0 НЕ ПРОВЕРЕНО)

**P7 принят.** Все 10 пунктов чек-листа — `ПОДТВЕРЖДЕНО`, блокирующих дефектов нет.
Пять новых путей на месте и с заявленными размерами (`NearbyPackageCodec.kt` 4732 Б,
`NearbyPackageImportPlan.kt` 7158 Б, `NearbyPackageImporter.kt` 4633 Б,
`NearbyPackageCodecTest.kt`, `NearbyPackageImportPlanTest.kt`), существующие файлы не тронуты
(mtime всех `M`-путей ≤ `12/26/2026 04:34:48` — окно P6, окно P7 — `05:13:04…05:15:54`).
Запреты заказчика — 0 совпадений, `res/layout/` нет. Формат провода и набор полей совпали с
`master`; отклонения §2 отчёта 14 согласуются с планом и запретами, «импорт без дублей» реально
не дублирует (профили — `duplicateIdentity()`, подписки — `guid`, пресеты — имя). Прогон перепроверен
независимо: **exit 0, `BUILD SUCCESSFUL in 42s`, 28 задач, XML (mtime `12/26/2026 05:25:38`) —
7 наборов / tests=68 / failures=0 / errors=0 / skipped=0** — ровно как заявлено. Три замечания
(R1–R3) не блокирующие. Подтверждено и замечание про каталог `test-results`: в нём **7 XML вместо
42** — база P6 (42 набора / 183 теста) требует полного прогона на P10.

## 1. Таблица пунктов чек-листа

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| 1 | Файлы по отчёту: 5 новых путей, существующие не менялись | **ПОДТВЕРЖДЕНО** | `git status --short` (51 строка: 27 `M` + 24 `??` = 21 файл + 3 каталога `test/.../dto/`, `test/.../util/`, `docs/`) — P7 принадлежат ровно 5 `??`: `handler/NearbyPackageCodec.kt` (4732 Б, `05:13:39`), `handler/NearbyPackageImportPlan.kt` (7158 Б, `05:15:54`), `handler/NearbyPackageImporter.kt` (4633 Б, `05:13:04`), `test/.../handler/NearbyPackageCodecTest.kt` (`05:14:13`), `test/.../handler/NearbyPackageImportPlanTest.kt` (`05:15:00`) — размеры совпали с §0/§1 отчёта 14 байт-в-байт. Чужих правок нет: **все** `M`-пути имеют mtime ≤ `04:34:48` (последний — `SettingsViewModelTest.kt` из P6), `AndroidManifest.xml` — `12/25/2026 22:55:55` (P1), `docs/reports/14` — `05:19:48`. Ни одного `M`/`??` в окне P7, кроме этих пяти. Оговорка: коммитов в ветке не было с базы (`e0f0bddc`), поэтому атрибуция — по mtime и по содержимому (§2–§4) |
| 2 | Запреты заказчика | **ПОДТВЕРЖДЕНО** | `Select-String -CaseSensitive:$false 'POLICYGROUP\|policyGroup\|res/layout\|BaseActivity\|V2RayVpnService\|V2rayConfigManager\|V2RayServiceManager\|Binding\|DIAG'` по всем пяти файлам → **0** строк. `Test-Path V2rayNG\app\src\main\res\layout` → **False**; в `git status` нет новых `res/*.xml`. XML-экрана, адаптеров, `*Binding`, `BaseActivity` в новых файлах нет; в дереве по-прежнему 61 файл тестов, новых каталогов `ui/**` P7 не создавал |
| 3 | Чистота ядра | **ПОДТВЕРЖДЕНО** | `NearbyPackageCodec.kt` и `NearbyPackageImportPlan.kt`: `^import android\.` → **0**; импорты — `Gson/Json*`, `NearbyPackageDto`, `EConfigType`, `GzipUtil` (Codec:3–10) и DTO/сущности/`MimicryProfile` (Plan:3–6). `MmkvManager` в этих двух файлах — единственное совпадение `Plan.kt:27` в KDoc (`[MmkvManager.decodeMimicryPresetsJson]`), кода нет. `NearbyPackageImporter.kt`: `if (!MmkvManager.isInitialized) return null` в `collect()` (`:49`) и в `import()` (`:63`) — гвард на обоих путях (чтение и запись); после него — только `decodeSubscriptions/decodeAllServerList/decodeServerConfig/decodeMimicryPresets/decodeSettingsString` (94–102) и `encodeSubscription/encodeServerConfig/encodeSettings/encodeMimicryPresets` (66–70) |
| 4 | Сверка с `master` | **ПОДТВЕРЖДЕНО** (замечание R3) | Формат провода: `master/NearbySharingActivity.kt:181` `GzipUtil.decompress(bytes)` → `Gson().fromJson(json, NearbyPackageDto)` (183); отправка — `Gson().toJson(dto)` → `toByteArray` → `GzipUtil.compress` (233–235) + `Payload.fromBytes` (238); приём/отдача: `Codec.encode` = `GzipUtil.compress(encodeJson(...).toByteArray(UTF_8))` (`:37–38`), `decode` = `decompress` → `decodeJson` (`:44–48`). Поля DTO `master` (231): `profiles, subscriptions, rulesets, settings, mimicryPresets` → в `clean-core` `profiles, subscriptions, settings, mimicryPresets` (`NearbyPackageDto.kt:7–12`), `rulesets` убран решением P1 (§4.1 отчёта 02) — мастерский пакет с `rulesets` читается (тест 12). `settings` пустые и там, и там (master:228 `mutableMapOf<String, String>()`; Importer:53 `emptyMap()`). Вызовы записи — те же, что в `payloadCallback` (master:186–198). Отклонения §2 отчёта 14 сверены по одному: 2.1 (дубли) — `Plan.kt:107,112` + тест «a second import … adds nothing»; 2.2 — `Plan.kt:131` (`local[key] != null` → пропуск); 2.3 — `Codec.kt:96` + 3 теста на drop; 2.4 — `Plan.kt:117` → `copy(subscriptionId = "")` → `getSubscriptionId("")` = `DEFAULT_SUBSCRIPTION_ID` (`AppConfig.kt:18` `"__default_subscription__"`, `MmkvSubscriptionStorage.kt:13`) → профиль виден в `decodeAllServerList()` (`MmkvManager.kt:80–85`); 2.5 — `rulesets` не заводится; 2.6 — `Plan.kt:93–98` (пустой guid — пропуск, а не `Utils.getUuid()` из `MmkvSubscriptionStorage.kt:44`); 2.7 — `Importer.kt:69–71` аддитивно; 2.8 — `settings` в исходящем пакете пусты; 2.9 — `play-services-nearby` в коде не используется (grep `nearby` по `app/src/main/java` → только 4 файла P7 и DTO). «Импорт без дублей» идентичности: профили — `Plan.kt:107,112` `ProfileItem.duplicateIdentity()` (игнорирует `remarks/description/subscriptionId/addedTime/configVersion`, `ProfileItem.kt:107–113`), дубли внутри пакета тоже (`seen` пополняется по ходу); подписки — `Plan.kt:92–99` по `guid.trim()`; настройки — `Plan.kt:131`; пресеты — `Plan.kt:143–153` trim + `lowercase()` |
| 5 | Безопасность границ | **ПОДТВЕРЖДЕНО** (замечание R1) | Пустой пакет: `decode` → `Decoded` с пустыми секциями (тест `test_empty_package_roundtrip`), `plan` → `isEmpty` (тест «an empty package plans nothing»). `null`-секции: `test_package_with_null_sections_roundtrip` (`profiles/subscriptions/settings/mimicryPresets` остаются `null`) и «null sections are treated as empty» (`dto.*.orEmpty()` в `Plan.kt:63–66`). Битый gzip/JSON: `decode(null)`, `ByteArray(0)`, не-gzip, обрезанный payload, gzip с `{"profiles": [` и с `[1,2,3]`/`"text"` → `null` (`Codec.kt:44–49,51–54`, тесты 6–10); исключения наружу не выходят (`runCatching`). Неизвестный `EConfigType`: `Codec.kt:90–96` — профиль выбрасывается и считается (`Decoded.droppedProfiles`), пакет приезжает; тесты 13–14 (`TUIC` в этом билде закомментирован — `EConfigType.kt:16`) и 15 (`"vless"` → `VLESS`, `dropped=0`). Подписка с пустым guid — `Plan.kt:92–98` (`""`, `"   "` → пропуск), тест 9. Профиль без существующей подписки: `Plan.kt:117–121` → `subscriptionId = ""` + `reassignedProfiles`, тесты 17–19 (пустой `subscriptionId` не считается переназначением). «Битый base64» — **не применимо**: в тракте `master` payload — сырые байты gzip (`Payload.fromBytes`, 238), base64 в P7 нет (QR/токен — P8) |
| 6 | Манифест | **ПОДТВЕРЖДЕНО** | `git diff --stat -- V2rayNG/app/src/main/AndroidManifest.xml` → `1 file changed, 16 insertions(+)` (блок `<!-- Nearby Share permissions -->`: 8 однострочных permission + `BLUETOOTH_SCAN` и `NEARBY_WIFI_DEVICES` с `neverForLocation`); `uses-permission` всего **19**; удалений и `<activity>` нет. P7 манифест не трогал: его mtime `12/25/2026 22:55:55`, окно P7 — `12/26/2026 05:13–05:15`. `play-services-nearby` на месте: `libs.versions.toml:25` (`19.3.0`), `:67`, `app/build.gradle.kts:233`; в коде P7 не используется — ожидаемо (P8) |
| 7 | Тесты: наборы и числа | **ПОДТВЕРЖДЕНО** | XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` (до моего прогона, mtime `12/26/2026 05:17:00`): **7 файлов = 7 наборов, tests=68, failures=0, errors=0, skipped=0** — `handler.NearbyPackageCodecTest` 17, `handler.NearbyPackageImportPlanTest` 19, `handler.OrphanProfileCleanerTest` 8, `handler.ProfileReplacementTest` 8, `handler.SubscriptionIndexTest` 6, `dto.NearbyPackageDtoTest` 5, `util.GzipUtilTest` 5 (5+17+19+8+8+6+5=68). `@Test` в исходниках: 17 / 19 / 8 / 8 / 6 / 5 / 5 — совпало с XML по каждому набору |
| 8 | Перепроверка прогона | **ПОДТВЕРЖДЕНО** | Из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`: `.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.dto.*" --tests "com.v2ray.ang.util.*" --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain` (фоновая задача `bg_87`) → **exit 0**, `BUILD SUCCESSFUL in 42s`, `28 actionable tasks: 28 executed`; в выводе `ALL` новые кейсы `PASSED` (напр. `a second import of the same package adds nothing() PASSED`, `a profile pointing at an unknown subscription moves to the default group() PASSED`). XML после прогона (mtime `12/26/2026 05:25:38` — мой прогон): 7 файлов, tests=68, failures=0, errors=0, skipped=0 |
| 9 | Замечание про каталог XML | **ПОДТВЕРЖДЕНО** | В `app\build\test-results\testFdroidDebugUnitTest\` сейчас **7 XML** (а не 42): все 7 — из фильтрованного прогона (mtime `05:17:00` до моего, `05:25:38` после). База P6 (42 набора / 183 / 0 / 0 / 1, отчёт 13 §1 п.8) в P7 не перепрогонялась; в дереве при этом **61** файл тестов (`app/src/test/java/com/v2ray/ang/**`), т.е. наборы на месте — потерян только каталог результатов. Фильтр `com.v2ray.ang.util.*` зацепил лишь `GzipUtilTest`: `UtilsTest`/`HttpUtilTest`/`NetUtilsLanTest` лежат в пакете `com.v2ray.ang`, а не `…util` — согласуется с §5.3 отчёта 14 |
| 10 | Чистота | **ПОДТВЕРЖДЕНО** | `Test-Path E:\v2rayNG\tmp-agents` на старте приёмки → **False** (создана мной под журнал и удалена в конце). `docs/reports/` — 14 файлов `01`…`14` (mtimes `22:25`…`05:19`); `15` — этот отчёт. Меток `DIAG` в пяти файлах P7 → **0** (тот же греп п.2); временных меток в дереве не осталось |

## 2. Дефекты и замечания (приоритет)

| # | Приоритет | Место | Суть | Рекомендация |
|---|---|---|---|---|
| R1 | низкий (устойчивость к чужому JSON) | `NearbyPackageCodec.kt:66–88` + `NearbyPackageImportPlan.kt:92,148` | `decodeJson` санитизирует **только** `profiles` (drop неизвестного `configType`). Вложенные `null` в остальных секциях не чистятся: Gson кладёт `null` в non-null поле Kotlin, и тогда `subscription.guid.trim()` (`Plan.kt:92`) или `preset.name.trim()` (`Plan.kt:148`) бросят NPE уже в `plan()`, а `"subscription": null` у подписки даст NPE в `MmkvManager.encodeSubscription` (`Importer.kt:66`). В `master` было то же самое (прямой `forEach` по `dto`, master:185–198) — регресса нет, но и защиты нет. Нормальный пакет от другого v2rayNG таких полей не содержит | Не блокирует. При желании — в P8 обернуть `import()` в `runCatching` на стороне экрана (показать «Import error»), либо добавить в `withoutUnreadableProfiles` фильтр записей `subscriptions`/`mimicryPresets` с пустыми обязательными полями. Зафиксировать в `HANDOFF.md` (P10) |
| R2 | низкий (покрытие) | `NearbyPackageImporter.kt:48–102` | Сторона записи (`collect`/`import`: `encodeSubscription`/`encodeServerConfig`/`encodeSettings`/`encodeMimicryPresets`, счётчики, `snapshot`) не исполняется ни одним JVM-тестом: оба входа под гвардом `MmkvManager.isInitialized`, а в unit-тестах MMKV не поднимается (`isInitialized == false` → `null`). Проверено чтением кода (вызовы и порядок совпали с master, master:186–198) и по чистой части (`NearbyPackageImportPlanTest`, 19 кейсов) | Не блокирует: осознанное разделение «чистые решения — тестами, запись — кодом» описано в §1.4/§7.3 отчёта 14. Хвост до P8/P10: либо фейк-хранилище как в R3 приёмки P6, либо принять как есть и записать в `HANDOFF.md` |
| R3 | информационное (текст отчёта) | `docs/reports/14-master-port-P7.md` §6 | Фраза «`git status --short` по моим путям — только 5 файлов `??` (`NearbyPackageDto.kt` из P1 + 3 `main` + 2 `test`)»: 3+2=5 — это и есть пути P7, а `NearbyPackageDto.kt` из P1 в их число не входит (иначе 6). По факту: 5 новых путей P7 + DTO/GzipUtil из P1, ни одного `M` | Ничего не править (отчёты этапов не редактируются); при желании уточнить в `HANDOFF.md` (P10) |

## 3. Что НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest` (без фильтров)** — не запускался ни в P7, ни в этой приёмке.
   Каталог `test-results` перезаписан фильтрованным прогоном (7 XML из 42), поэтому база P6
   (42 набора / 183 / 0 / 0 / 1) в эти числах не видна и не подтверждается. Косвенно: наборы на месте
   (61 файл тестов в дереве), изменённых существующих файлов P7 не вносил, новых зависимостей у
   старого кода нет. **Требуется полный прогон на P10.**
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** — не запускались (шаг P10). Подтверждены
   компиляция Kotlin (входит в цепочку unit-тестов, `28 actionable tasks: 28 executed`) и unit-тесты по
   фильтру. Линт по неиспользуемым пока публичным API (`encode`/`decode`/`encodeJson`/`decodeJson`/
   `collect`/`import`, `Decoded`, `Result`) не смотрели.
3. **`NearbyPackageImporter.collect()`/`import()` в рантайме** (R2) — на JVM недостижимы из-за гварда
   `MmkvManager.isInitialized`: проверены чтением кода. Живая запись подписок/профилей/настроек/пресетов,
   счётчики результата и видимость импортированных профилей в группе по умолчанию — только по коду
   (цепочка `Plan.kt:117` → `getSubscriptionId("")` → `DEFAULT_SUBSCRIPTION_ID` → `decodeAllServerList()`
   прослежена, см. §1 п.4).
4. **Кросс-версийная совместимость с живым пакетом `master`** — сверка только по исходнику
   `NearbySharingActivity.kt` (формат и поля совпали) и на синтетическом JSON с `rulesets` (тест 12).
   Пакета, реально снятого с устройства на `master`, не было.
5. **NPE на явных `null` внутри секций** (R1) — вывод из чтения кода (`Codec.kt:66–88` чистит только
   `profiles`, `Plan.kt:92,148` разыменовывают `guid`/`name`), эмпирически не воспроизводился:
   отдельный тест на такой JSON я не писал (код в приёмке не правится).
6. **Транспорт Nearby** (`play-services-nearby`, `P2P_STAR`, `serviceId`, pairing-токен, QR, разрешения,
   лимит BYTES-payload) — P8; в P7 кода транспорта нет, зависимость только объявлена (P1).
7. **Поведение на устройстве** (шаринг между двумя телефонами, появление подписок/пресетов в UI,
   отсутствие дублей в списке после повторного шаринга) — экрана ещё нет, телефон не поднимался.
8. **`docs/HANDOFF.md`** не обновлялся (шаг P10); `strings_nearby.xml`/строки не заводились (P8).

## 4. Рекомендация

**P7 можно считать закрытым**: 10 из 10 пунктов — `ПОДТВЕРЖДЕНО`, блокирующих дефектов нет, объёмы,
запреты, формат провода и числа совпали с отчётом 14 и независимо подтверждены перепрогоном
(`exit 0`, `BUILD SUCCESSFUL in 42s`, 28 задач, XML 7/68/0/0/0). Правок кода по итогам приёмки не
требуется, цикл «этап 1 по дефектам» не нужен.

Что оставить хвостами:

- **до P10 (обязательно):** полный `:app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache` —
  каталог `test-results` сейчас содержит 7 XML вместо 42, база P6 (42 / 183 / 0 / 0 / 1) не
  перепроверена; `:app:assembleFdroidDebug` и `:app:lintFdroidDebug` с отчётом; зафиксировать в
  `HANDOFF.md` отклонения §2 отчёта 14 (в т.ч. «настройки только отсутствующие ключи», «неизвестный
  `configType` выбрасывается», «переназначение в группу по умолчанию», отсутствие секции `rulesets`) и
  замечания R1–R3.
- **до P8:** экран/ViewModel должны вызывать `NearbyPackageImporter.import()`/`collect()` **вне** UI-потока
  и в `runCatching` (R1 — чужой JSON с `null` может бросить NPE); отдавать байты только через
  `NearbyPackageCodec.encode` (единственное место формата); учесть, что gzip-пакет с большим числом
  профилей может не влезть в один BYTES-payload Nearby (~32 КБ) — вопрос транспорта, не кодека.
- **по желанию (P8/P10):** R2 — JVM-тест стороны записи через фейк-хранилище; R1 — санитизация
  `subscriptions`/`mimicryPresets` в `withoutUnreadableProfiles`.

Гигиена приёмки: рабочий журнал `E:\v2rayNG\tmp-agents\worklog-15.md` и опустевшая папка `tmp-agents`
удалены после написания отчёта; временных меток в дереве не осталось (`DIAG` по файлам P7 → 0);
правок кода, коммитов и изменений дерева (кроме этого отчёта и каталогов `build/` от моего прогона
тестов) не было; фоновых серверов и watcher'ов не оставлял.
