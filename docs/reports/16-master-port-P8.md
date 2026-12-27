# 16. Этап 2 (реализация), кусок P8 — Nearby: Compose-экран и точка входа

Ветка `clean-core`, рабочее дерево `E:\v2rayNG`. Основание: `docs/reports/01-master-port-recon.md`
(§4 п.1, §6 пункт **P8**, §7), `docs/reports/14-master-port-P7.md` + `15-master-port-P7-acceptance.md`
(ядро Nearby готово; «Рекомендация» приёмки P7 — вызовы `import()/collect()` вне UI-потока и в
`runCatching`, байты только через `NearbyPackageCodec.encode`, лимит BYTES-payload ~32 КБ, замечание
R1 про `null`-поля), `docs/reports/13-master-port-P6-acceptance.md` (правила Compose-приёмки),
`V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md`, `AGENTS.md`, `docs/WORKFLOW.md` (§3, §5, §6),
`docs/HANDOFF.md`. Эталон поведения — `master`: `git show master:.../ui/NearbySharingActivity.kt`,
`res/layout/activity_nearby_share.xml`, `res/values/strings_nearby.xml`, пункт меню `10001` в
`MainActivity` (XML-экран **не переносился**).

## 0. Что сделано — сводка

| Пункт задания P8 | Статус | Файл |
|---|---|---|
| 1. Compose-экран Nearby: «Отправить» (collect → encode → транспорт, токен + QR) и «Принять» (байты → decode → сводка → подтверждение → import) | сделано, 2 новых файла | `ui/main/NearbySharingScreen.kt` (8522 Б), `ui/main/NearbySharingActivity.kt` (8426 Б) |
| 2. ViewModel: `StateFlow`, IO на `Dispatchers.IO`/`Default`, `runCatching` вокруг `collect()/import()/decode`, никакого MMKV/кодека из composable | сделано, новый файл | `ui/main/NearbySharingViewModel.kt` (10586 Б) + чистая модель `ui/main/NearbySharingState.kt` (4911 Б) |
| 3. Точка входа в меню, не ломая существующие пункты и `MainImportMenuTest` | сделано, 3 правки | `MainContract.kt` (+1), `MainImportMenu.kt` (+2/−1), `MainActivity.kt` (+5) |
| 4. Строки: все тексты в `values/strings.xml` и `values-ru/strings.xml`, каждый ключ используется | сделано, +35 ключей в каждой локали | `res/values/strings.xml` (393→428), `res/values-ru/strings.xml` (364→399) |
| 5. JVM-тесты на state/маппинг (без GMS и без Android-Context) | сделано, +25 кейсов в 2 новых наборах | `test/.../ui/main/NearbySharingStateTest.kt` (8), `NearbySharingViewModelTest.kt` (17) |
| 6. `<activity>` в манифесте под Compose-имя | сделано, +3 строки | `AndroidManifest.xml` |

Запреты заказчика соблюдены: `POLICYGROUP`/`policyGroup` не вводились (0 совпадений грепом по всем
шести новым файлам), `res/layout/*.xml` (каталога нет — `Test-Path` → `False`), `*Binding`,
`BaseActivity`, RecyclerView-адаптеры, `V2RayVpnService`/`V2rayConfigManager`/`V2RayServiceManager`,
легаси-`MmkvManager` не возвращались; UI — только Compose. Ядро P7 и константы P5/P6 не тронуты:
`NearbyPackageCodec.kt`/`NearbyPackageImporter.kt`/`NearbyPackageImportPlan.kt` имеют прежние mtime
(`05:13:39`/`05:13:04`/`05:15:54`, окно P7), `PREF_QS_TILE_*`/`QSTileService`/`SubscriptionUpdater`
не правились.

## 1. Правки по файлам

### 1.1 `ui/main/NearbySharingState.kt` — чистая модель (без Android-логики)

Всё, что можно проверить на JVM, вынесено сюда; это не ViewModel и не имеет зависимостей от
`MmkvManager`/GMS:

```kotlin
object NearbySharingProtocol {
    const val SERVICE_ID = "com.v2ray.ang.NEARBY_SYNC"   // тот же id, что в master
    const val BYTES_PAYLOAD_MAX = 32 * 1024
    fun fitsPayload(sizeBytes: Int): Boolean = sizeBytes in 1..BYTES_PAYLOAD_MAX
}
enum class NearbyRole { Sender, Receiver }
enum class NearbyStage { Idle, Preparing, Advertising, Discovering, Connecting, Transferring,
                         AwaitingConfirmation, Importing, Completed, Failed }
sealed interface NearbyFailure { NothingToSend; PayloadTooLarge(sizeBytes); PackagingFailed;
    ScanCancelled; BlankToken; UnusablePackage; ImportUnavailable; ImportFailed(detail); TransportFailed(detail) }
data class NearbyImportPreview(addedProfiles, addedSubscriptions, addedSettings, addedMimicryPresets,
    skippedProfiles, skippedSubscriptions, skippedSettings, skippedMimicryPresets,
    reassignedProfiles, unreadableProfiles) { val added; val skipped; companion fun of(plan, unreadableProfiles) }
data class NearbySharingState(role, stage, pairingToken, qrCode: Bitmap?, payloadBytes, preview, report, failure)
object NearbyPairingToken { const val LENGTH = 6; fun fromUuid(UUID); fun generate() }
fun NearbyPackageDto.carriesAnything(): Boolean
```

- **Токен сопряжения** — как в master: `UUID.randomUUID().toString().substring(0, 6).uppercase()`,
  здесь `fromUuid(uuid)` + `generate()`; шестисимвольный, из `0-9A-F`.
- **Лимит payload** (`NearbySharingProtocol.fitsPayload`) — ровно та проверка, которую просила
  приёмка P7: 32 КБ на один `Payload.Type.BYTES`, `0` байт тоже не отправляем.
- **Сводка «будет добавлено / пропущено / переназначено»** — `NearbyImportPreview.of(plan,
  unreadableProfiles)`: счётчики берутся из того же `NearbyPackageImportPlan.Plan`, которым потом
  пишет `NearbyPackageImporter.import`, плюс `unreadableProfiles` = `NearbyPackageCodec.Decoded.droppedProfiles`.

### 1.2 `ui/main/NearbySharingViewModel.kt` — состояние и вся работа с данными

```kotlin
class NearbySharingViewModel(application: Application) : BaseViewModel(application) {
    val state: StateFlow<NearbySharingState>            // collectAsStateWithLifecycle() на экране
    fun outgoingPayload(): ByteArray?                   // байты для транспорта
    suspend fun prepareOutgoing(): ByteArray?           // collect() → encode() → QR токена
    fun onReceiveTokenScanned(token: String?): String?
    fun onConnecting(); fun onTransferring(); fun onTransferFinished(); fun onTransportFailed(detail)
    suspend fun onPayloadReceived(payload: ByteArray?)  // decode() → preview, без записи
    suspend fun confirmImport()                         // import() в runCatching → report
    fun reset(); fun onScreenStopped()
}
```

- `_state: MutableStateFlow<NearbySharingState>` + `.asStateFlow()`; экран собирает
  `collectAsStateWithLifecycle()` — как требует `ui/AGENTS.md`.
- **Потоки:** `prepareOutgoing`, `onPayloadReceived`, `confirmImport` объявлены `suspend` и сами
  делают `withContext(Dispatchers.IO)`; QR-битмап считается на `Dispatchers.Default`
  (`QRCodeDecoder.createQRCode(token, 512)`), в snapshot-состояние UI не пишется.
- **`Dispatchers.IO` + `runCatching` вокруг всего опасного:** `NearbyPackageImporter.collect()`,
  `NearbyPackageCodec.encode()`, `NearbyPackageCodec.decode()`, `NearbyPackageImportPlan.plan()`
  (через `readPreview`), `NearbyPackageImporter.import()`, создание QR. Это прямой ответ на
  «Рекомендацию» приёмки P7 и на R1: пакет с `null` внутри секции теперь даёт
  `NearbyFailure.UnusablePackage` / `ImportFailed`, а не падение приложения (закреплено тестом
  `aPackageWithANullEntryIsReportedInsteadOfCrashingTheImport`; см. §3.3).
- **Байты — только через `NearbyPackageCodec`**: `encode` в `prepareOutgoing`, `decode` в
  `onPayloadReceived`; своего gzip/JSON в экране нет.
- **Отправка:** `prepareOutgoing` → `NearbyPackageImporter.collect()`; `null` →
  `PackagingFailed`, пустой пакет (`carriesAnything() == false`) → `NothingToSend`, `encode` → байты
  → проверка `fitsPayload` → `PayloadTooLarge(bytes.size)` при превышении. После этого состояние
  `Advertising` с токеном, QR и `payloadBytes`.
- **Приём:** `onPayloadReceived` → `decode` → `plan(dto, localSnapshot(dto))` → `NearbyImportPreview`
  → стадия `AwaitingConfirmation` (ещё ничего не записано). `confirmImport` → `import(dto)` в
  `runCatching` → `Completed` с `NearbyPackageImporter.Result` (или `ImportUnavailable`/`ImportFailed`).
- **`localSnapshot`** читает профили/подписки/пресеты и локальные значения ключей настроек **под
  гвардом `MmkvManager.isInitialized`**, повторяя приватный `snapshot()` импортёра (в P7 он
  `private`, а трогать ядро P7 было запрещено). В KDoc это отмечено явно: превью обязано считать
  то же, что сделает запись.
- **Состояние в VM, а не в Activity:** транспортные колбэки только двигают стадии
  (`onConnecting/onTransferring/onTransferFailed/onTransferFinished`), `onScreenStopped()` гасит
  живую передачу при уходе экрана в фон, но сохраняет полученный пакет, ждущий подтверждения.

### 1.3 `ui/main/NearbySharingScreen.kt` — экран (только рендер)

- `NearbySharingScreen(viewModel, onBackClick, onSendClick, onReceiveClick, onConfirmImport,
  onCancelReceive)`; состояние — `viewModel.state.collectAsStateWithLifecycle()`. Composable не
  делает IO/MMKV/кодек/транспорт — только `stringResource` и колбэки.
- `Scaffold` + `AppTopBar(title = stringResource(R.string.title_nearby_share))`; содержимое —
  `Column` с `verticalScroll` + `verticalScrollbar` + `NavigationBarsSpacer()`.
- Блоки по состоянию: статус (`NearbyStatusText` → `nearby_status_*` / `nearby_failure_*`), у
  отправителя — `nearby_token_label` и QR (`Image(bitmap = qrCode.asImageBitmap(),
  contentDescription = null)` — у картинки нет действия, имя даёт текстовая строка токена),
  кнопки `nearby_send`/`nearby_receive` (активны только в `Idle/Completed/Failed`), при
  `preview != null` — сводка (`nearby_preview_title/addeded/skipped/reassigned/unreadable`) и
  кнопки `nearby_action_import` / переиспользованная `action_cancel`, при `report != null` —
  итог (`nearby_result_*`).
- Новых XML-разметок, иконок-без-имени, `rememberSaveable` (незавершённого transient-состояния у
  экрана нет) и текстовых полей (правило IME не применимо) нет.

### 1.4 `ui/main/NearbySharingActivity.kt` — транспорт Nearby Connections

- Наследует `HelperBaseComponentActivity` (нужны `launchQRCodeScanner` и хелперы) — как требует
  `ui/AGENTS.md`; `private val viewModel: NearbySharingViewModel by viewModels()`.
- **Транспорт — как в master:** `Strategy.P2P_STAR`, `serviceId =
  NearbySharingProtocol.SERVICE_ID`, отправитель `startAdvertising(token, …)`, приёмник
  `launchQRCodeScanner` → `onReceiveTokenScanned(scanResult)` → `startDiscovery(serviceId, …)`,
  совпадение по `info.endpointName == pairingToken`, `requestConnection(Build.MODEL, …)`,
  `acceptConnection(endpointId, payloadCallback)`, `Payload.fromBytes(...)`.
- Клиент GMS создаётся лениво (`by lazy { Nearby.getConnectionsClient(this) }`) и трогается только
  с первого нажатия: экран открывается и на устройстве без Play Services.
- **Разрешения:** `registerForActivityResult(RequestMultiplePermissions())`; список — 6 штук
  (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, на S+ `BLUETOOTH_SCAN/ADVERTISE/CONNECT`, на
  TIRAMISU+ `NEARBY_WIFI_DEVICES`), при отказе — тост `nearby_permission_denied`. Отличие от master
  (там `NEARBY_WIFI_DEVICES` просился уже на S+ и на Android 12/12L всегда приходил отказом) —
  см. §2.6.
- `onStop` → `stopNearby()` (как master: `stopAllEndpoints/stopAdvertising/stopDiscovery`) и
  `viewModel.onScreenStopped()`; `stopNearby()` не создаёт клиент, если транспорт не запускался.
- Готовность отправки определяется `PayloadTransferUpdate.Status.SUCCESS` вместо мастерской
  `delay(3000)` (§2.7).

### 1.5 Точка входа

- `MainContract.kt`: `MainAction.OpenNearbyShare` (рядом с `ImportQRcode/ImportClipboard/ImportConfigLocal`).
- `MainImportMenu.kt`: пункт `ImportMenuAction.Nearby(R.string.title_nearby_share,
  MainAction.OpenNearbyShare)` — последним в меню «+» (import/export-меню главного экрана), как
  master держал «Nearby» в меню главного экрана. `ServerMenuAction`/`MainMoreMenuAction` не
  менялись, поэтому `MainImportMenuTest` (4 кейса) остаётся зелёным без правок.
- `MainActivity.kt`: ветка `MainAction.OpenNearbyShare -> openNearbyShare()`; метод открывает
  `NearbySharingActivity` через существующий `settingsActivityLauncher`, чтобы после импорта с
  другого устройства обновились группы/настройки и при необходимости перезапустился сервис.

### 1.6 Строки

+35 ключей в `values/strings.xml` (393→428 `<string>`) и столько же в `values-ru/strings.xml`
(364→399): `title_nearby_share`, `nearby_send`, `nearby_receive`, `nearby_status_*` (10),
`nearby_failure_*` (9), `nearby_permission_denied`, `nearby_token_label`, `nearby_preview_*` (5),
`nearby_action_import`, `nearby_result_*` (4). Проверено скриптом: у каждого ключа `EN=1, RU=1` и
`R.string.<key>` ≥ 1 в `app/src/main/java` (`title_nearby_share` — 2: меню и заголовок экрана);
лишних/неиспользуемых нет. Кнопка «Отмена» переиспользует существующий `action_cancel` (EN/RU).

### 1.7 Манифест

`<activity android:name=".ui.main.NearbySharingActivity" android:exported="false" />` (+3 строки)
рядом с `ScannerActivity`. Разрешения Nearby уже лежали в манифесте с P1 — не добавлялись.

## 2. Отклонения от master и от плана 01 (и почему)

**2.1. XML-экран заменён Compose-экраном, `HelperBaseActivity` → `HelperBaseComponentActivity`.**
Требование `clean-core` (`ui/AGENTS.md`): никаких `res/layout`, `*Binding`, `BaseActivity`.
Поведение (режимы, токен, QR, транспорт, порядок импорта) перенесено по смыслу; сеттер
`setContentView`/`findViewById` не переносился.

**2.2. `res/values/strings_nearby.xml` не создавался.** План 01 §6 упоминал отдельный файл; задание
P8 требует «все тексты — в `values/strings.xml` и `values-ru/strings.xml`». Четыре мастерских ключа
(`title_nearby_share`, `nearby_send`, `nearby_receive`, `nearby_status_idle`) переехали с теми же
именами, но с нормальными EN-значениями по умолчанию (в master три из четырёх были по-русски в
`values/`) и с русскими в `values-ru/`.

**2.3. Приём стал двухшаговым: сводка → подтверждение → импорт.** В master `payloadCallback`
писал всё сразу. Здесь `onPayloadReceived` только декодирует и показывает
«будет добавлено / пропущено / переназначено» (по `NearbyPackageImportPlan.plan`), а запись идёт
по нажатию «Импортировать» через `NearbyPackageImporter.import()` — так требует задание, и так
пользователь видит, что изменится, до записи.

**2.4. Пакеты больше 32 КБ не отправляются.** Master отправлял `Payload.fromBytes(compressed)` без
проверки; при большом числе профилей Nearby такой payload не принимает (риск, зафиксированный в
§7.5 приёмки P7). Здесь `NearbySharingProtocol.fitsPayload` отсекает пакет до начала
рекламы с понятной ошибкой `nearby_failure_payload_too_large` («пакет N байт, Nearby передаёт не
больше 32768»). Разбиение на несколько payload/файловый payload — не сделано (отдельная задача
транспорта, см. §6).

**2.5. Пустой пакет не отправляется.** Если у устройства нет ни профилей, ни подписок, ни пресетов
(`carriesAnything() == false`), кнопка «Отправить» даёт `NothingToSend` вместо отправки пустого
JSON. В master уходил gzip пустого пакета.

**2.6. `NEARBY_WIFI_DEVICES` запрашивается только на Android 13+.** Master включал его в список уже
с `Build.VERSION_CODES.S`; на API 31/32 такого разрешения нет, и запрос всегда возвращал отказ,
блокируя Nearby на Android 12/12L. Исправлено.

**2.7. Завершение отправки — по `PayloadTransferUpdate.Status.SUCCESS`, а не по `delay(3000)`.**
Мастерский таймер мог оборвать передачу на медленном канале и наоборот ждать лишнее.

**2.8. Секций `rulesets` и `settings` в пакете нет** — решения P1/P7 (в `clean-core` нет
`RulesetItem`; настройки device-local и в исходящий пакет не идут). Экран этого не меняет.

**2.9. Ограничение размера payload и токен — в чистом `NearbySharingState.kt`, а не в Activity.**
Это даёт JVM-тесты на лимит/токен без устройства.

**2.10. IO-работа VM — `suspend`-функции с `withContext(Dispatchers.IO)`, запускаемые из
`lifecycleScope` Activity, а не `viewModelScope.launch`.** `ui/AGENTS.md` разрешает оба места
запуска; выбор сделан ради тестируемости: `viewModelScope` требует `Dispatchers.Main`, которого в
JVM-тестах нет (`kotlinx-coroutines-test` в зависимостях проекта отсутствует). Состояние всё равно
принадлежит VM, а тесты вызывают методы через `runBlocking(Dispatchers.IO)`.

**2.11. QR-битмап лежит в UI-состоянии (`NearbySharingState.qrCode: Bitmap?`), но строится в VM на
`Dispatchers.Default`.** Прецедент в `clean-core` — `MainUiState.shareQRCodeBitmap`; composable
только рисует (`asImageBitmap()`), правилу «composable не делает bitmap-работу» это соответствует.

**2.12. `localSnapshot` в VM дублирует приватный `snapshot()` из `NearbyPackageImporter`.** Трогать
файлы P7 было запрещено, а превью обязано считать по тому же снимку; в KDoc указано, что функции
должны совпадать.

## 3. Тесты (+25 кейсов, JUnit 5, без GMS, без устройства и без Android-Context)

### 3.1 `app/src/test/java/com/v2ray/ang/ui/main/NearbySharingStateTest.kt` — новый, 8 кейсов

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `aPairingTokenIsTheFirstSixCharactersOfTheUuidInUpperCase` | `fromUuid(3f2504e0-…)` → `"3F2504"` (формат master) |
| 2 | `aGeneratedPairingTokenIsSixUpperCaseHexCharacters` | длина 6, только `0-9A-F` |
| 3 | `differentUuidsGiveDifferentTokens` | разные UUID → разные токены (без случайности в тесте) |
| 4 | `aPayloadFitsUpToTheNearbyByteLimitAndNeverWhenEmpty` | `fitsPayload`: 1 и 32768 — да, 0 и 32769 — нет; лимит = `32 * 1024` |
| 5 | `aPackageCarriesSomethingOnlyWithProfilesSubscriptionsOrPresets` | `carriesAnything()`: пустые/`null`-секции и одни настройки — нет; профиль/подписка — да |
| 6 | `thePreviewCountsWhatThePlanAddsAndWhatItSkips` | превью по `Plan`: 1 профиль добавлен, 1 пропущен, 1 настройка добавлена, 1 пропущена, итого `added=2`, `skipped=2`, `reassigned=0`, `unreadable=1` |
| 7 | `thePreviewCountsProfilesThatMoveToTheDefaultGroup` | профиль с неизвестной подпиской → `reassignedProfiles=1`, профиль всё равно добавлен |
| 8 | `thePreviewOfAnEmptyPackageIsZeroEverywhere` | пустой пакет → все счётчики 0 |

### 3.2 `app/src/test/java/com/v2ray/ang/ui/main/NearbySharingViewModelTest.kt` — новый, 17 кейсов

ViewModel создаётся на JVM как `NearbySharingViewModel(mock<Application>())` (тем же приёмом, что
`SettingsViewModelTest`), `MmkvManager.isInitialized == false`, поэтому сторона хранилища отвечает
«недоступно», а GMS/транспорт не участвует вовсе.

| # | Тест | Что проверяет |
|---|---|---|
| 1 | `theScreenStartsIdle` | начальное состояние: `Idle`, роль/токен/QR/превью/отчёт/ошибка пусты |
| 2 | `aCancelledQrScanIsReportedAsCancelled` | `onReceiveTokenScanned(null)` → `Failed`/`ScanCancelled`, роль Receiver |
| 3 | `aQrCodeWithoutATokenIsNotAToken` | `"   "` → `Failed`/`BlankToken`, токен не записан |
| 4 | `aScannedTokenStartsDiscoveryUnderThatToken` | `"  AB12CD  "` → `"AB12CD"`, `Discovering`, роль Receiver |
| 5 | `aReceivedPackageShowsWhatTheImportWouldDo` | `encode(dto)` → `onPayloadReceived` → `AwaitingConfirmation`, превью 2 профиля + 1 настройка = `added 3`, `skipped 0` (хранилище в тесте пустое), отчёта ещё нет |
| 6 | `bytesThatAreNotAPackageEndInAFailureInsteadOfACrash` | не-gzip байты → `Failed`/`UnusablePackage`, превью `null` |
| 7 | `aPayloadOfAnUnknownProfileTypeKeepsTheRestOfThePackage` | `TUIC` выброшен, `VLESS` приехал: `addedProfiles=1`, `unreadableProfiles=1` |
| 8 | `aPackageWithANullFieldInAProfileIsReportedInsteadOfCrashing` | R1: профиль без `subscriptionId` (Gson/Unsafe → `null`) → `Failed`/`UnusablePackage`, а не исключение |
| 9 | `aPackageWithANullEntryIsReportedInsteadOfCrashingTheImport` | R1: `"subscriptions": [null]` → `Failed`/`UnusablePackage`, а не NPE из `plan()` |
| 10 | `confirmingWithoutAReceivedPackageChangesNothing` | `confirmImport()` без пакета → состояние не меняется |
| 11 | `confirmingAPackageWithoutStorageReportsThatTheImportIsUnavailable` | `import()` вернул `null` → `Failed`/`ImportUnavailable`, превью сброшено |
| 12 | `packingWithoutStorageFailsInsteadOfSendingAnEmptyPayload` | `prepareOutgoing()` без MMKV → `null`, `Failed`/`PackagingFailed`, токен 6 символов, QR `null`, `outgoingPayload()` `null` |
| 13 | `aTransportFailureIsShownWithTheDetailItCameWith` | `onTransportFailed("boom")` → `Failed`/`TransportFailed("boom")` |
| 14 | `aFailedTransportDoesNotKeepThePayload` | `onTransportFailed(null)` — `detail` может быть `null` |
| 15 | `aSentPayloadCompletesTheSenderWithoutAReport` | `onTransferFinished()` → `Completed`, `report == null` (отправитель ничего не писал) |
| 16 | `leavingTheScreenEndsALiveTransferButKeepsAReceivedPackage` | `onScreenStopped()` в `Discovering` → `Idle`; в `AwaitingConfirmation` — состояние и превью сохранены |
| 17 | `resetClearsTheTokenThePackageAndTheFailure` | `reset()` → `Idle`, пустые токен/роль/превью/ошибка/`outgoingPayload()` |

### 3.3 Что из этого закрывает замечания приёмки P7

- **R1** (NPE на `null` внутри секций) — тесты 8 и 9: экран отвечает `UnusablePackage` вместо
  падения; `import()` дополнительно обёрнут в `runCatching` в `confirmImport()` (ветка
  `ImportFailed(detail)`).
- **«Размер payload ~32 КБ»** — тест 4 (`fitsPayload`) + ветка `PayloadTooLarge` в
  `prepareOutgoing()`.
- **«`import()`/`collect()` вне UI-потока и в `runCatching`»** — §1.2; на JVM проверяются сами
  исходы (`PackagingFailed`, `ImportUnavailable`), не поток.

## 4. Сборка и тесты — фактические результаты

Окружение: `$env:ANDROID_HOME = 'E:\Android\Sdk'`, команды из `E:\v2rayNG\V2rayNG`, Gradle 9.8.0,
JDK 17. Параллельных сборок не запускал, чужие процессы и зомби-задачу `bg_44` не трогал, серверов и
watcher'ов не поднимал; ошибок `No buffer space available`/`bind` в этом заходе не было.

### 4.1. Компиляция main

```powershell
.\gradlew.bat :app:compileFdroidDebugKotlin --console=plain
```

Фоновая задача `bg_89`, `exit 0`, хвост вывода:

```
> Task :app:compileFdroidDebugKotlin

BUILD SUCCESSFUL in 25s
19 actionable tasks: 12 executed, 7 up-to-date
```

Предупреждений компилятора в моих файлах нет (в `w:` — только прежние: `SmartRadarDialog`/
`SubMimicrySection` `LocalClipboardManager`, `MainViewModel` unchecked cast, `ServerCustomConfigActivity`
safe call; в `warn:` — штатные ресурсы без default-значения из прошлых шагов).

### 4.2. Точечный прогон тестов

```powershell
.\gradlew.bat :app:testFdroidDebugUnitTest --tests "com.v2ray.ang.ui.*" `
  --tests "com.v2ray.ang.handler.*" --rerun-tasks --console=plain
```

Первый прогон (`bg_90`, `exit 1`): **115 тестов, 1 падение** — только мой новый кейс
`aPayloadOfAnUnknownProfileTypeKeepsTheRestOfThePackage`: фикстура была нереалистичной (профиль без
`subscriptionId`, Gson/Unsafe кладёт `null`, `plan()` разыменовывает поле). Тест переписан на полный
профиль (как его сериализует кодек) и рядом добавлен отдельный кейс на такое «null-поле» (тест 8
§3.2). Второй прогон (`bg_91`, `exit 0`):

```
SettingsViewModelTest > applyQuickTileSettingsRejectsAnUnschedulableAutoUpdateInterval() PASSED
NearbySharingStateTest > thePreviewCountsWhatThePlanAddsAndWhatItSkips() PASSED
NearbySharingViewModelTest > aPackageWithANullEntryIsReportedInsteadOfCrashingTheImport() PASSED

BUILD SUCCESSFUL in 43s
28 actionable tasks: 28 executed
```

### 4.3. Числа из JUnit XML

Каталог `E:\v2rayNG\V2rayNG\app\build\test-results\testFdroidDebugUnitTest\`, mtime всех XML —
`12/26/2026 05:55:29` (мой прогон, `--rerun-tasks`):

| Набор | tests | failures | errors | skipped |
|---|---|---|---|---|
| `ui.main.NearbySharingStateTest` (**новый**) | **8** | 0 | 0 | 0 |
| `ui.main.NearbySharingViewModelTest` (**новый**) | **17** | 0 | 0 | 0 |
| `handler.NearbyPackageCodecTest` (P7) | 17 | 0 | 0 | 0 |
| `handler.NearbyPackageImportPlanTest` (P7) | 19 | 0 | 0 | 0 |
| `handler.OrphanProfileCleanerTest` | 8 | 0 | 0 | 0 |
| `handler.ProfileReplacementTest` | 8 | 0 | 0 | 0 |
| `handler.SubscriptionIndexTest` | 6 | 0 | 0 | 0 |
| `ui.main.MainImportMenuTest` | 4 | 0 | 0 | 0 |
| `ui.main.MainServerOperationsTest` | 2 | 0 | 0 | 0 |
| `ui.main.MainTestRequestsTest` | 4 | 0 | 0 | 0 |
| `ui.main.ServerDeleteTargetTest` | 2 | 0 | 0 | 0 |
| `ui.ScannerActivityTest` | 1 | 0 | 0 | 0 |
| `ui.settings.QuickTileSettingsPlanTest` | 15 | 0 | 0 | 0 |
| `ui.settings.SettingsViewModelTest` | 5 | 0 | 0 | 0 |
| **Итого (14 файлов = 14 наборов)** | **116** | **0** | **0** | **0** |

`@Test` в исходниках: `NearbySharingStateTest` — 8, `NearbySharingViewModelTest` — 17 (совпадает с
XML). Из 116 тестов 25 — новые (мои), 91 — существующие (`ui.*` + `handler.*`); `MainImportMenuTest`
прошёл без правок (4/4), т.е. меню не сломано. Прежняя база P7 (7 наборов / 68) в этих числах
расширена фильтром `ui.*` — каталог XML перезаписан прогоном с фильтрами, полного прогона без
фильтров не было (см. §6.1).

## 5. Проверка запретов заказчика

`Select-String -CaseSensitive:$false 'POLICYGROUP|policyGroup|res/layout|BaseActivity|Binding|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG'`
по шести новым файлам (`NearbySharingState.kt`, `NearbySharingViewModel.kt`, `NearbySharingScreen.kt`,
`NearbySharingActivity.kt`, `NearbySharingStateTest.kt`, `NearbySharingViewModelTest.kt`) → **0 строк**
в каждом. `Test-Path V2rayNG\app\src\main\res\layout` → **False**. `git status --short` по моим путям:
новые — `ui/main/NearbySharing{State,ViewModel,Screen,Activity}.kt` и два тестовых файла (все `??`);
изменённые из P8 — `AndroidManifest.xml` (+3 строки), `MainActivity.kt` (+5), `MainContract.kt` (+1),
`MainImportMenu.kt` (+2/−1), `res/values/strings.xml` (+35 ключей), `res/values-ru/strings.xml` (+35).
Остальные `M`-пути в `git status` — из P1–P6 (не мои: mtime `≤ 04:34:48`). Ядро P7 не тронуто
(`NearbyPackageCodec.kt` 4732 Б `05:13:39`, `NearbyPackageImporter.kt` 4633 Б `05:13:04`,
`NearbyPackageImportPlan.kt` 7158 Б `05:15:54` — те же размеры и время, что в приёмке P7). Коммитов не
делал.

## 6. НЕ ПРОВЕРЕНО и почему

1. **Полный `:app:testFdroidDebugUnitTest` (без фильтров)** — не запускался (полный прогон ~34 мин).
   Каталог `test-results` перезаписан фильтрованным прогоном (14 XML). Наборы `smartpool.*`,
   `service.*`, `core.*`, `dto.*`, `util.*`, `com.v2ray.ang.*` в этих числах не видны; косвенно — они
   не мои и мною не затронуты (изменённых общих файлов у меня 6, все — меню/манифест/строки;
   компиляция main зелёная). **Требуется полный прогон на P10.**
2. **`:app:assembleFdroidDebug` и `:app:lintFdroidDebug`** — не запускались (шаг P10). Подтверждены
   только компиляция Kotlin и unit-тесты по фильтру. Линт на новый экран/Activity/строки не смотрели.
3. **Транспорт Nearby (Google Play Services) — НЕ ПРОВЕРЕНО.** В JVM не поднять: `Nearby.getConnectionsClient`,
   `startAdvertising/startDiscovery/requestConnection/acceptConnection/sendPayload`, `Payload.fromBytes`
   и колбэки не исполнялись ни разу. Нужны **два телефона с GMS** (или эмуляторы с Play Services):
   реклама с токеном, обнаружение по `endpointName`, подключение, передача, `Status.SUCCESS`.
4. **Разрешения на устройстве — НЕ ПРОВЕРЕНО.** Диалог `RequestMultiplePermissions` для 6 разрешений,
   ветка отказа (тост), выдача `BLUETOOTH_*` на Android 12+/14+ и `NEARBY_WIFI_DEVICES` на 13+
   проверяются только руками.
5. **QR токена на устройстве — НЕ ПРОВЕРЕНО.** `QRCodeDecoder.createQRCode(token, 512)` в VM на
   `Dispatchers.Default` и `asImageBitmap()` в `Image` компилируются, но не рендерились; связка
   «QR → `ScannerActivity` → токен → discovery» не проверялась вживую.
6. **Живая запись импорта и `collect()` на устройстве — НЕ ПРОВЕРЕНО** (как и в P7): на JVM
   `MmkvManager.isInitialized == false`, поэтому проверены исходы отказов, а не сама запись. Превью на
   реальном хранилище (`localSnapshot` с настоящими профилями/подписками/пресетами) и совпадение его
   счётчиков с `Result` после `import()` — только по коду.
7. **Лимит 32 КБ на реальном пакете** — известен только расчётом: если у пользователя много профилей,
   gzip может превысить лимит, и тогда экран откажет с `PayloadTooLarge`; разбиение на несколько
   payload/файловый payload (риск из §7.5 приёмки P7) не реализовано.
8. **Compose-часть в рантайме (`ui/AGENTS.md` §Validation mapping) — НЕ ПРОВЕРЕНО:** рендер экрана в
   светлой/тёмной теме и динамическом цвете, семантика и порядок фокуса TalkBack, активация кнопок с
   D-pad/Enter/Space, поведение при пересоздании Activity (`rememberSaveable` в новом коде нет —
   transient-состояния у экрана нет, всё в VM), возврат из `ScannerActivity` (наш `onStop` →
   `onScreenStopped`), прокрутка и отсутствие полей ввода (правило IME не применимо).
9. **Русская локаль в рендере** — новые ключи проверены только по ресурсам (XML разбирается, ключи в
   обеих локалях), не на экране.
10. **`docs/HANDOFF.md`** не обновлялся (шаг P10).

## 7. Гигиена этапа

Рабочий журнал `E:\v2rayNG\tmp-agents\worklog-16.md` и опустевшая папка `tmp-agents` удалены после
написания отчёта; меток `DIAG16-*` не создавалось (греп `DIAG` по моим файлам → 0); правок через
PowerShell-пайплайны не было (только `write`/`edit`); серверов и watcher'ов не поднимал; коммитов не
делал. Отчёт писался в два приёма (`write` + один `edit`).
