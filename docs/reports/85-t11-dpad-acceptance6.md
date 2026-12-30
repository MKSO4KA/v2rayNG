# Отчёт 85 — этап 3 T11-ка: переприёмка №5 на устройстве `ca8fcf7` (отчёты 83, 84 / HEAD `1783cf89`)

Дата: 2026-12-30 (UTC), хост `E:\v2rayNG`, ветка `clean-core`, HEAD `1783cf89`, дерево до прогона чистое.
Проверял: агент 3 (переприёмка №5). Код не правился, коммитов и пушей нет.

## §1. Подготовка

**Чем шёл.** Обвязка — только CLI `C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py --target com.v2ray.ang.fdroid|com.v2ray.ang.tv …`
(MCP `v2rayng_ui__*` устарел: в нём нет `dpad_*` и `--target`, поэтому им не пользовался). `adb` в PATH хоста нет —
брал `E:\Android\Sdk\platform-tools\adb.exe` (тот же путь зашит в `app_ui.py`), только для `install -r`, `am force-stop`,
`dumpsys`, `logcat`, `forward`. `curl` — `C:\Program Files\Git\mingw64\bin\curl.exe`; локальный HTTP — с `--noproxy '*'`,
SOCKS — без него. Ни одного сырого `adb shell input` / `input keyevent` / `am start` стороннего пакета не было (T10):
все тапы, свайпы, ввод и клавиши — через `app_ui.py`; меню ⋮ не открывалось. Анализ скриншотов — своим скриптом
(пиксели `#f97910` вне бокса иконки `[380,200,700,520]`, bbox и площадь), временные скрипты удалены при уборке.

**APK (пересборка не требовалась).**

| билд | файл | размер | mtime local |
|---|---|---|---|
| fdroid | `V2rayNG\app\build\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk` | 34 105 073 Б | 17:14:01 |
| tv | `V2rayNG\app\build\outputs\apk\tv\debug\v2rayNG_2.3.10_arm64-v8a.apk` | 33 790 169 Б | 17:14:36 |

Оба новее исходников (`DrawerFocusTest.kt` 17:06:48, `HomeGateTest.kt` 17:06:20, `strings.xml` 17:05:47).

**Установка (`adb -s ca8fcf7 install -r`).**

| пакет | результат | lastUpdateTime (local) | versionName / versionCode |
|---|---|---|---|
| `com.v2ray.ang.tv` | `Success` | 2026-12-30 17:31:35 | 2.3.10 / 4000750 |
| `com.v2ray.ang.fdroid` | `Success` | 2026-12-30 17:31:51 | 2.3.10 / 5075001 |

После установки `tun0` на устройстве отсутствовал — оба VPN оказались выключены (переустановка сняла службу).
Устройство: `ca8fcf7`, 1080×2400, `Awake`, keyguard нет, WLAN `MKSO4KA_5`. `adb forward tcp:29998 tcp:29998` поднят
для `/status` и `/log` (без запущенного VPN сервер 29998 не слушает — `curl` отдаёт 000; это не дефект).
Отдельно зафиксировано для отчёта: MCP-обвязка `v2rayng_ui__*` не использовалась — в ней нет `dpad_*` и `--target`,
весь прогон шёл через CLI `app_ui.py` (он их поддерживает).

## §2. Вердикты

| № | Пункт | Вердикт | Доказательство |
|---|---|---|---|
| A1 | D2 сц. 1 (TV: `install -r` → `focus --wake` → рамка на кнопке VPN) | **FAIL** | `shots/ui-85-tv-sc1.png` / `ui-85-tv-now.png`: рамки `#f97910` вне бокса иконки **0 px**; `/log` 14:32:51.692Z: `[HomeFocus] start focus: probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20295 ms` |
| A2 | **D2 сц. 3** (TV: «Свернуть приложение» → возврат в окно → рамка 5888–6060 px → `dpad_center` → VPN вкл) | **FAIL** (2 раза) | `ui-85-tv-sc3-a.png`: **0 px**; `ui-85-tv-sc3-b.png`: 1244 px и `ui-85-tv-sc3-c.png`: 952 px — это фоновое свечение (bbox `[320,140,760,580]`, не рамка); `/log` 14:43:48.670Z и 14:54:26.569Z: `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20242 / 20354 ms`; `dpad_center` при отсутствии фокуса ничего не делает (desc остаётся «VPN выключен») |
| A3 | D2 сц. 2 (TV: `am force-stop` → `focus --wake` → рамка → `dpad_center` → VPN вкл, `/status` 200) | **ПОДТВЕРЖДЕНО** | `shots/ui-85-tv-sc2.png`: рамка **6124 px**, bbox `[313,133,767,587]`; после `dpad_center` desc «VPN включён», `/status` → **200** |
| B4a | Кнопка возврата на HomeScreen, TV, с пульта | **ПОДТВЕРЖДЕНО** | дровер TV: 6 пунктов, последний «Стартовый экран для пульта» `[133,1098,554,1143]`; 5 × `dpad_down` → рамка **8468 px** `[25,1062,784,1177]` (`ui-85-tv-drawer-last.png`); `dpad_center` → HomeScreen, desc «VPN включён», рамка на кнопке VPN **8892 px** `[313,133,767,587]` (`ui-85-tv-return.png`) |
| B4b | То же **тапом** по пункту (TV) | **FAIL (наблюдение)** | `tap --text "Стартовый экран для пульта"` → HomeScreen (desc «VPN включён») есть, но рамки нет: 1388 px (свечение); `/log` 15:04:44.555Z: `[HomeFocus] probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20297 ms` |
| B6 | Кнопка возврата, fdroid, флаг **выкл** — пункта в дровере нет | **ПОДТВЕРЖДЕНО** | дровер fdroid (флаг выкл): 5 пунктов — Группы, Настройки, Предложения, О приложении, Синхронизация через Nearby; «Стартовый экран для пульта» отсутствует |
| B5 | Кнопка возврата, fdroid, флаг **вкл** | **ПОДТВЕРЖДЕНО** | «Настройки → Стартовый экран для пульта» → `key back` → главный стал HomeScreen (desc «VPN включён», пулы, «Открыть приложение», «Свернуть приложение»); «Открыть приложение» → MainScreen → дровер с пульта → **6** пунктов → 5 × `dpad_down` → рамка **8468 px** `[25,1062,784,1177]` (`ui-85-fd-drawer-last-on.png`) → `dpad_center` → HomeScreen, рамка на кнопке VPN **8884 px** `[313,133,767,587]` (`ui-85-fd-return.png`) |
| B7a | Н2 (границы дровера) | **ПОДТВЕРЖДЕНО** | fdroid: открытие — рамка «Группы» **6863 px** `[25,480,784,595]`; 4 × `dpad_down` → последний **8468 px** `[25,946,784,1061]`; 5-й `dpad_down` — рамка **там же** (8468 px, не 0 px) (`ui-85-fd-drawer-last2.png`); TV: 6-й `dpad_down` — рамка остаётся на «Стартовый экран для пульта» (8468 px, `ui-85-tv-drawer-last2.png`) |
| B7b | Н3 (имена пунктов в `[DrawerFocus]`) | **ПОДТВЕРЖДЕНО** | fdroid: `[DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], 106 ms` (PID 12834); TV: `… focus accepted=true, focused=[Subscriptions], 104 ms` |
| B7c | Н4 (FAB в фокусе 1556 px после `install -r` на fdroid) | **FAIL (наблюдение)** | `ui-85-fd-first.png` (сразу после `install -r` + `focus --wake`) и `ui-85-fd-forcestop.png` (после `am force-stop` + `focus --wake`): в области FAB `[900,2190,1079,2340]` пикселей `#f97910` — **0** |
| C8 | D4 п. 6: «Группы» → `SubSettingActivity`, «Настройки» → `SettingsActivity`, `key back` | **ПОДТВЕРЖДЕНО частично** | «Группы» **с пульта**: дровер (dpad) → 4 × `dpad_up` → `dpad_center` → `foreground_activity=com.v2ray.ang.ui.subscription.SubSettingActivity`, `key back` → `MainActivity`; «Настройки» — тапом по пункту дровера → `com.v2ray.ang.ui.settings.SettingsActivity`, `key back` → `MainActivity`. Открытие «Настройки» именно `dpad_center` не повторял |
| C9 | B3 HomeScreen по флагу на телефоне | **ПОДТВЕРЖДЕНО частично** | флаг вкл → главный HomeScreen: щит (desc «VPN включён»), пулы «✓ Overseas Auto / RU/RB Bridge / RU/RB Auto», кнопки «Открыть приложение» `[33,2028,1047,2127]` и «Свернуть приложение» `[33,2144,1047,2243]` — в пределах окна 2292 px; «Открыть приложение» → MainScreen. Стартовый фокус на кнопке VPN в момент переключения флага **не встал** (`ui-85-fd-home.png`: 952 px, только свечение). Тап «Свернуть приложение», `key back` на HomeScreen и `key back` с MainScreen → HomeScreen не прогонялись на fdroid (см. §5) |
| C10 | Двухступенчатый Back с VPN выкл (fdroid) | **НЕ ПРОВЕРЕНО** | не осталось времени |
| C11 | Gist с пульта (B4) | **НЕ ПРОВЕРЕНО** | не осталось времени |
| C12 | Профиль с pack (`packs=1`) | **НЕ ПРОВЕРЕНО** | не осталось времени |

**Общий вердикт переприёмки №5: FAIL.** Главный пункт (D2 сц. 3) на свежем APK `1783cf89` по-прежнему не работает,
сц. 1 тоже; сц. 2 работает. Мини-фикс №5 не закрыл D2; мини-фикс №6 (кнопка возврата) с пульта работает в обоих
билдах, но после **тапа** по пункту и после включения флага стартовый фокус на HomeScreen не встаёт (тот же корень,
что у D2).

## §3. Факты

### D2, TV-билд (`com.v2ray.ang.tv`, 2.3.10/4000750, PID 32591 / 4912)

| сцена | что делал | рамка `#f97910` вне бокса иконки | строка `/log` (`[HomeFocus]`) |
|---|---|---|---|
| сц. 1 | `install -r` → `focus --wake` (из `com.oppo.launcher`) → `shot` | **0 px** | 14:32:51.692Z: `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20295 ms` |
| сц. 3 (1) | `tap «Свернуть приложение»` [540,2194] → foreground `com.oppo.launcher` → `focus --wake` 805 мс → `shot` | **0 px** (`ui-85-tv-sc3-a.png`) | 14:43:48.670Z: `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20242 ms` |
| сц. 3 (2) | то же при включённом VPN → `shot` ×2 | 1244 px / 952 px — фоновое свечение (bbox `[320,140,760,580]`), не рамка | 14:54:26.569Z: `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20354 ms` |
| сц. 2 | `am force-stop` → `focus --wake` 2836 мс → `shot` | **6124 px**, bbox `[313,133,767,587]` | новой строки нет (см. ниже) |

**Что именно сработало:** в сц. 3 и сц. 1 — **ничего**: `requestAccepted=0`, `moveFallbacks=0`, `focused=[]`,
`windowFocused=true`, **`viewFocused=false`**. То есть окно по мнению Compose в фокусе, но Android-вид
(`AndroidComposeView`) фокус так и не получил, и ни одна из 81 пробы (FocusRequester → moveFocus(Enter) →
moveFocus(Next)) не была принята; `if (!view.hasFocus()) view.requestFocus()` результата не дал — `viewFocused`
остался `false` на протяжении всех 20.2–20.4 с. В сц. 2 фокус встал (рамка есть), но строки `[HomeFocus]` в `/log`
для успешных запусков не появилось (ни после сц. 2 в 14:47, ни после возврата с пульта в 15:01) — строка ложится в
кольцо только у неудачного прогона (81 проба); числа `requestAccepted`/`moveFallbacks`/`viewFocused` для успешного
старта на устройстве не наблюдались (наблюдение O1).

Дополнительно на TV при отсутствии стартового фокуса: `key dpad_center` — **ничего** (desc остаётся «VPN выключен»);
`key dpad_down` — рамка уходит на строку пула «✓ Overseas Auto», **10822 px** `[33,668,1046,762]`;
`key dpad_up` — рамка возвращается на кнопку VPN, **6124 px** `[313,133,767,587]`; после этого `dpad_center` включает
VPN («VPN включён»), `/status` 200. То есть D-pad-навигация и отрисовка рамки на кнопке в TV-билде исправны — не
работает именно *стартовый* фокус после возврата/холодного старта.

Примечание: «Свернуть приложение» на TV вернул на `com.oppo.launcher` (fdroid в фоне не был после переустановки) —
на сценарий это не влияет, окно TV-приложения после `focus --wake` возвращается тем же путём.

### Кнопка возврата на HomeScreen (отчёт 84)

- **TV, с пульта.** MainScreen → `dpad_up` (фокус на гамбургере `[8,124,107,223]`) → `dpad_center` → дровер (6 пунктов) →
  5 × `dpad_down` → рамка **8468 px** `[25,1062,784,1177]` на «Стартовый экран для пульта» → 6-й `dpad_down` — рамка
  остаётся → `dpad_center` → **HomeScreen**, desc «VPN включён», рамка на кнопке VPN **8892 px** `[313,133,767,587]`.
- **TV, тапом.** `tap --text "Стартовый экран для пульта"` [343,1120] → HomeScreen отрисован, но рамки **нет**
  (1388 px — свечение), `/log` 15:04:44.555Z: `probes=81, requestAccepted=0, moveFallbacks=0, focused=[], windowFocused=true, viewFocused=false, 20297 ms`.
- **fdroid, флаг выкл.** Дровер: 5 пунктов, пункта возврата нет.
- **fdroid, флаг вкл.** «Настройки → Стартовый экран для пульта» (переключатель) → `key back` → главный экран сразу
  HomeScreen (флаг перечитан в `onResume`) — тут стартовый фокус на кнопке VPN **не встал** (`ui-85-fd-home.png`: 952 px);
  далее «Открыть приложение» → MainScreen → дровер с пульта → 6 пунктов → 5 × `dpad_down` → рамка 8468 px
  `[25,1062,784,1177]` → `dpad_center` → HomeScreen, рамка на кнопке VPN **8884 px** `[313,133,767,587]`.

### Н2 / Н3 / Н4

- **Н2** — подтверждено (см. §2, B7a): границы на последнем пункте держат фокус и на TV (6-й `dpad_down`), и на fdroid
  (5-й `dpad_down`): рамка 8468 px остаётся, фокус в 0 px не уходит; `dpad_up` возвращает.
- **Н3** — подтверждено: `[DrawerFocus] drawer opened: focus accepted=true, focused=[Subscriptions], 106 ms` (fdroid) и
  `… 104 ms` (TV) — имена пунктов, а не `SnapshotMapKeySet@…`.
- **Н4** — **не подтверждено**: после `install -r` + `focus --wake` (и повторно после `am force-stop` + `focus --wake`)
  в области FAB `[900,2190,1079,2340]` пикселей `#f97910` — 0, рамки 1556 px нет (`ui-85-fd-first.png`,
  `ui-85-fd-forcestop.png`). FAB запускается тапом (`tap --desc "Запустить службу"`) → `/status` 200.

### D4 п. 6

«Группы» с пульта (`dpad_center` в открытом с пульта дровере) → `com.v2ray.ang.ui.subscription.SubSettingActivity`,
`key back` → `MainActivity`. «Настройки» (тапом по пункту дровера) → `com.v2ray.ang.ui.settings.SettingsActivity`,
`key back` → `MainActivity`.

### B3 (частично)

HomeScreen на телефоне по флагу: щит/облако с desc «VPN включён»/«VPN выключен», три пула (`✓ Overseas Auto`,
`RU/RB Bridge`, `RU/RB Auto`), кнопки «Открыть приложение» и «Свернуть приложение» в пределах окна (низ 2213 < 2292),
«Открыть приложение» → MainScreen. Стартовый фокус в момент включения флага не встал (см. выше).

## §4. Дефекты

- **D2-ост (главный, не закрыт).** TV-билд, сц. 3 и сц. 1: после возврата в окно (`Свернуть приложение` → `focus --wake`)
  и после холодного старта сразу после `install -r` стартовый фокус на кнопку VPN не встаёт: за 20.2–20.4 с все 81 проба
  отбиты (`requestAccepted=0, moveFallbacks=0, focused=[]`), `windowFocused=true`, но `viewFocused=false` — Android-вид
  `AndroidComposeView` фокус не получает, и `view.requestFocus()` (мини-фикс №5, `94428ff4`) этого не меняет.
  Доказательства: `tmp-agents/shots/ui-85-tv-sc1.png`, `ui-85-tv-sc3-a.png`, `ui-85-tv-sc3-b.png`, `ui-85-tv-sc3-c.png`;
  `/log` 14:32:51.692Z, 14:43:48.670Z, 14:54:26.569Z. Пользовательский эффект: после возврата в приложение пультом
  кнопка VPN не активна — первый `dpad_center` ничего не делает (нужно сначала толкнуть `dpad_down`/`dpad_up`).
- **D2-тап (следствие того же корня).** TV, возврат на HomeScreen тапом по пункту дровера → рамки нет; `/log`
  15:04:44.555Z (те же нули, `viewFocused=false`). fdroid, после включения флага «Стартовый экран для пульта» главный
  экран HomeScreen — рамки на кнопке VPN нет (`ui-85-fd-home.png`: 952 px, только свечение).
- **Н4 (наблюдение).** fdroid: после `install -r` и после `am force-stop` FAB без рамки (0 px `#f97910` в области
  `[900,2190,1079,2340]`) — `retryFocus(20 × 100 мс)` из мини-фикса №5 на устройстве не подтверждается.
- Наблюдение O1 (не дефект, но мешает приёмке): `[HomeFocus]` пишется в `/log` только у неудачного прогона (81 проба);
  для успешного старта строки нет — по `/log` нельзя подтвердить `requestAccepted`/`moveFallbacks`/`viewFocused` в
  успешном случае.

## §5. Что НЕ ПРОВЕРЕНО и почему

- **C10** двухступенчатый Back с VPN выкл (fdroid, фокус на строке пула → `key back` → FAB → `key back` → сворачивание)
  — не прогонялось: лимит времени (за 55 мин приоритет был D2 ×3, кнопка возврата в трёх режимах, Н2–Н4, D4 п. 6).
- **C11** переключатель Gist с пульта в `NearbySharingActivity` — не прогонялось (то же).
- **C12** профиль с routing pack (`packs=1` в `/log`) — не прогонялось (то же).
- **B3 полностью**: тап «Свернуть приложение» и `key back` на HomeScreen, `key back` с MainScreen → HomeScreen на
  fdroid — не прогонялись (на TV «Свернуть приложение» проверено — уходит на лаунчер).
- **«Настройки» с пульта** (`dpad_center` по пункту дровера) — открыто тапом; с пульта открывались «Группы».
- **D2 сц. 3 «рамка не появилась — проба до ~60 с»** — `shot`-серия из двух снимков (сразу и позже) + `/log` с 81
  пробой за 20.4 с; отдельная 60-секундная серия не делалась, потому что проба-сторож сама отработала полные 20.2 с
  и записала `focused=[]`.
- Линт/юнит-числа (XML, unittest, clean-core-грепы, `git diff` по неизменяемым путям) в этом прогоне **не перепроверял**:
  кода не меняли, сборок не запускал (лимит времени; в отчёте 84 §4 они уже зафиксированы — 126/783/0/0/1, 287 warnings).

## §6. Состояние устройства и уборка

| что | как | результат |
|---|---|---|
| TV VPN | `tap --desc "VPN включён"` на TV HomeScreen | выключен (desc «VPN выключен») |
| fdroid | на переднем плане (`status`: `foreground=com.v2ray.ang.fdroid`) | да |
| fdroid VPN | включён (тап по FAB `Запустить службу`) | `/status` 200 |
| пул | `Overseas Auto` (в HomeScreen «✓ Overseas Auto», TV-логи: sweep total=256, лидеры меняются — Germany Hysteria2-3 и др.) | да |
| флаг «Стартовый экран для пульта» | включался и выключался через «Настройки → Стартовый экран для пульта»; главный экран вернулся к MainScreen | **выкл** |
| тумблер LAN | не трогал | выкл |
| `adb forward` | `adb -s ca8fcf7 forward --remove-all`, `reverse --remove-all` | сняты |
| временные файлы | удалены `tmp-agents/frame85.py`, `colors85.py`, `bbox85.py`, `cluster85.py`, `box85.py`, `diff85.py`, `worklog-85.md` (не создавался); остались `tmp-agents/trace-85.md`, `tmp-agents/ui-harness.log`, `tmp-agents/shots/` | чисто |
| приложения | оба установлены (см. §1) | да |
| release `com.v2ray.ang` | не трогал | не тронут |
| `git status --short` | только `docs/reports/85-t11-dpad-acceptance6.md` и `docs/state/t11.md` | да |

## §7. Состояние для следующего агента

- **T11 закрывать НЕЛЬЗЯ.** Переприёмка №5 — **FAIL**: D2 сц. 3 не работает (как и сц. 1), Н4 не подтверждён; кнопка
  возврата с пульта и с тапом — см. §2/§4 (с пульта работает, тапом — HomeScreen без фокуса).
- **Следующий номер отчёта — 86** (этап 4 T11: мини-фикс №7 по D2: смотреть, почему `AndroidComposeView` не получает
  Android-фокус — `viewFocused=false` при `windowFocused=true`, `requestAccepted=0`; вероятные направления:
  `view.requestFocus()` до прикрепления view / `isFocusableInTouchMode` / фокус на уровне окна `Window.setDecorFitsSystemWindows`,
  или `focusManager.moveFocus(FocusDirection.Enter)` из корня композиции, или запрос фокуса через `FocusRequester` +
  `restoreFocus` после `onWindowFocusChanged`; плюс Н4 на fdroid и, по желанию, лог `[HomeFocus]` и для успешного прогона).
- Остаток чек-листа для отчёта 86: C10 (двухступенчатый Back с VPN выкл), C11 (Gist с пульта), C12 (`packs=1`),
  «Настройки» с пульта, B3 полностью (тап «Свернуть приложение», `key back` на HomeScreen и с MainScreen→HomeScreen).
- Стенд: fdroid на переднем плане, VPN вкл, пул `Overseas Auto`, `/status` 200; TV VPN выкл; флаг «Стартовый экран
  для пульта» выкл; LAN выкл; forward/reverse сняты.
- Время: в консоли агента часы показывали 14:29:29Z (застывшие), фактические метки брал из шелла хоста и логов
  устройства (14:29–15:25Z); в отчёте времена — по шеллу/логам устройства.

## §8. Напоминания правил

- **T10 (первостепенное):** все тапы, свайпы, ввод и клавиши — только через обвязку (`app_ui.py --target …`);
  никаких `adb shell input tap|swipe|text`, `input keyevent HOME|RECENTS|POWER`, `am start` сторонних пакетов;
  `ok:false` — стоп, а не обход сырым adb; меню ⋮ (PopupWindow) не открывать.
- **Один VPN за раз:** перед прогоном одного билда включать/выключать VPN в другом только через обвязку. Сейчас:
  TV VPN выкл, fdroid VPN вкл.
- **Долгие команды — в фон и `background_wait`** (в этом прогоне из-за коротких вызовов обвязки фон не понадобился).
- SOCKS-проба — `curl --socks5-hostname 127.0.0.1:10808 http://cp.cloudflare.com/generate_204` **без** `--noproxy '*'`
  (и `adb forward tcp:10808`); локальный HTTP (`/status`, `/log`) — с `--noproxy '*'` через `adb forward tcp:29998 tcp:29998`.
- `docs/sub.md` не читать; Gradle без нужды не запускать; числа UNIT — только из XML; без `2>&1`; `-Encoding UTF8`.
