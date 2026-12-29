# Отчёт 66 — этап 3 T9: приёмка тумблера «Разрешать соединения из LAN» (10808/10807)

- **Задача:** T9, этап 3 (приёмка). Ветка `clean-core`, HEAD `a66fc63e` («T9 stage 2 (report 65): allow-LAN toggle — 10808 and 10807 listen on 0.0.0.0 when PREF_PROXY_SHARING is on, Compose switch added»).
- **Код не правился, коммитов и пушей нет.** Изменены только артефакты: этот отчёт, `docs/state/t9.md`, `tmp-agents/trace-66.md`.
- **Вердикт: `PASS`** — тумблер работает на реальном устройстве внутри приложения v2rayNG (debug `com.v2ray.ang.fdroid`, APK пересобран из текущего состояния и установлен через `install -r`), лишние порты наружу не открылись, регрессии и статика целы.
- **Trace:** `tmp-agents/trace-66.md`.

---

## §1 Подготовка

### 1.1 Сборка и установка (пересобранный APK)

Рабочее дерево `E:\v2rayNG` было чистым, HEAD `a66fc63e`, ветка `clean-core`.

Первый прогон `:app:assembleFdroidDebug` дал `BUILD SUCCESSFUL in 14s`, но **все задачи UP-TO-DATE** при APK с mtime `04:55:30` (сборка этапа 2), то есть APK был старше коммита (`2026-12-29T05:03:22+03:00`). Чтобы гарантировать «пересобранный из текущего состояния», выходные APK были удалены и сборка повторена:

```
Remove-Item app\build\outputs\apk\fdroid\debug\*.apk -Force
.\gradlew.bat :app:assembleFdroidDebug --console=plain
→ BUILD SUCCESSFUL in 22s, 41 actionable tasks: 1 executed, 40 up-to-date
→ v2rayNG_2.3.10-fdroid_arm64-v8a.apk  33113528 байт  2026-12-29 05:10:50
```

Установка на устройство `ca8fcf7` (RMX2063, Android 11):

```
adb -s ca8fcf7 install -r ...\outputs\apk\fdroid\debug\v2rayNG_2.3.10-fdroid_arm64-v8a.apk
→ Performing Streamed Install / Success
dumpsys package com.v2ray.ang.fdroid:
  versionName=2.3.10   lastUpdateTime=2026-12-29 05:11:29
```

До установки было `lastUpdateTime=2026-12-29 01:12:13` (APK отчёта 63) — заменено, как и требовалось.

После `install -r` процесс приложения перезапустился, служба погасла (`/status` → `000`), а foreground оказался `com.android.settings`. Через `v2rayng_ui__app_status` зафиксировано `is_target:false`, затем `v2rayng_ui__focus_app()` (без `wake`) вернул `com.v2ray.ang.fdroid / MainActivity` (`is_target:true`, `wakefulness: Awake`, `keyguard:false`). Служба поднята **через обвязку**: `v2rayng_ui__tap(desc="Запустить службу")` → `/status` 200, пул `total=158`.

`FATAL EXCEPTION` — 0 в `logcat -b crash` и 0 в основном буфере (проверялось дважды: сразу после установки и в конце прогона).

### 1.2 Как ходил в UI (только обвязка `v2rayng_ui__*`)

Все тапы, свайпы и `back` — исключительно через MCP-обвязку (`v2rayng_ui__app_status`, `focus_app`, `ui_dump`, `tap`, `swipe`, `key`); сырой `adb shell input ...` не использовался ни разу, сторонние пакеты не открывались, меню переполнения ⋮ не трогалось (D-1). Для сокращения объёма контекста позиции/тексты экрана дополнительно снимались тем же меню-обвязочным CLI (`scripts/ui/app_ui.py dump`) с фильтрацией в PowerShell — это тот же самый harness, только чтение.

Особенности навигации по настройкам (может пригодиться следующему агенту):

- Экран «Настройки» — `Column + verticalScroll` (в дампе `android.widget.ScrollView`, `scrollable=true`), секции **сворачиваемые**: `UiSettingsGroup`, `VpnSettingsGroup`, **`CoreSettingsGroup`** («Настройки ядра»), `AdvancedSettingsGroup` («Расширенные настройки»), `GistSettingsGroup`, `ModeSettingsGroup` («Настройки режима») — порядок из `SettingsActivity.kt:122-135`.
- Свайп в обвязке — `input swipe x1 y1 x2 y2 300`, поэтому есть флинг: `swipe(up, 0.8)` от верха пролетает секцию «Ядро» и оставляет в «Расширенных настройках»; внизу списка свайп `up` не двигает экран вообще (упор в конец) — это не отказ обвязки.
- Надёжный путь к тумблеру: войти в настройки с самого верха и сделать **один `swipe(direction="up", fraction=0.5)`** — попадаешь ровно в секцию «Настройки ядра», строка «Разрешать соединения из LAN» оказывается в верхней трети экрана.
- `checked` в MCP-дампе не отдаётся, поэтому состояние свитча проверялось read-only чтением сырого `uiautomator dump` через `adb shell` (без тапов): узлы с `checkable="true"` и их `checked`/`bounds`.

Итоговая навигация: `tap(desc="Открыть меню навигации")` → `tap(text="Настройки")` → `swipe(up, 0.5)` → `tap(text="Разрешать соединения из LAN")` → `key("back")`.

---

## §2 Вердикты

| # | Пункт чек-листа | Вердикт | Доказательство (кратко) |
|---|---|---|---|
| 1 | Сборка из текущего состояния + `install -r` + старт | **ПОДТВЕРЖДЕНО** | APK 05:10:50 (33 113 528 Б) после удаления выходов; `install -r` → Success; `lastUpdateTime=2026-12-29 05:11:29`, `versionName=2.3.10`; `/status` 200; FATAL 0 (§1.1) |
| 2 | Исходное (тумблер off): `/proc/net/tcp{,6}` на loopback, с ноута refused 10808 и 10807 | **ПОДТВЕРЖДЕНО** | `tcp4 0100007F:2A37 LISTEN`, `tcp6 ::ffff:127.0.0.1:2A38 LISTEN`; с ноута `curl --socks5-hostname 192.168.1.10:10808` и `:10807` — exit 7 (§3.1) |
| 3 | Включение тумблера через обвязку, перезапуск службы, INFO про LAN в `/log` | **ПОДТВЕРЖДЕНО** | свитч `checked=false` → `checked=true` (bounds `[950,585][1036,665]`); после `back` в `/log`: `direct socks 0.0.0.0:10807`, `dispatcher listening on 0.0.0.0:10808`, `LAN sharing on — socks listen=0.0.0.0 (10808)` (§3.2) |
| 4 | VPN+пул, тумблер вкл: с ноута 204 через 10808 и 10807 (socks+http), `/proc` 0.0.0.0 | **ПОДТВЕРЖДЕНО** | 204/204/204; `tcp6 0000…0000:2A37` и `0000…0000:2A38` LISTEN; локально 204/204/204 (§3.3) |
| 4а | 29998 и 30001… с ноута refused, 10809 нет | **ПОДТВЕРЖДЕНО** | с ноута: 29998 `000` exit 7; socks 30001/30035/30054/30147 exit 7; 10809 http и socks exit 7; в `/proc` порта `2A39` нет; 29998 и все `30001…30158` в `/proc` на loopback (§3.5) |
| 5 | Proxy-only (тумблер вкл): с ноута 10808 → 204, 10807 отсутствует; возврат VPN-режима | **ПОДТВЕРЖДЕНО** | proxy-only: `tcp6 0000…:2A38` есть, `2A37` в `/proc` нет; с ноута 10808 → 204, 10807 exit 7, локально 10808 → 204; после возврата VPN с ноута снова 204/204 (§3.4) |
| 6 | Выключение тумблера через обвязку → снова refused, `/proc` 127.0.0.1, локально 204 | **ПОДТВЕРЖДЕНО** | свитч `checked=true` → `checked=false`; `/log` `127.0.0.1:10807` / `127.0.0.1:10808`; `/proc` `0100007F:2A37` и `::ffff:127.0.0.1:2A38`; с ноута exit 7/7; локально 204/204 (§3.6) |
| 7 | Регрессии: 10808/10807 socks+http, 10809, `/status`, `/`, `/stream`, `/log`, `/sweep`, порты, `rules = cand+3`, лидер, FATAL/EMPTY/regex | **ПОДТВЕРЖДЕНО** | 204/204/204, 10809 exit 7; `/status` 200 — все 10 секций; `/` 200, `/stream` 200, `/log` 200 `text/plain`, `/sweep` 200 (18.15 с); 158 cand-листенеров `30001…30158` + 10807 + 10808 + 29998; `built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161`; лидер менялся многократно; FATAL 0, `EMPTY pool` 0, `invalid filter regex` 0 (§3.7) |
| 8 | Статика: UNIT, линт, clean-core греп | **ПОДТВЕРЖДЕНО** | UNIT **119 / 685 / 0 / 0 / 1** (каталог `test-results\testFdroidDebugUnitTest` удалён перед прогоном); линт **0 errors, 287 warnings**; греп по 12 файлам: policy 0, `.protect(` 0, `println(` 0 (§3.8) |
| 9 | Итоговое состояние и уборка | **ПОДТВЕРЖДЕНО** | тумблер off; `tun0 10.10.14.1/30`, `CoreVpnService` в `dumpsys activity services`; foreground `MainActivity`; `forward --list` пуст, `reverse` снят; `git status --short` пуст до записи отчёта (§6) |

**Итоговый вердикт: `PASS`.** Ни одного `НЕ ПРОВЕРЕНО` в пунктах чек-листа нет; ограничения, которые всё же остались, перечислены в §5.

---

## §3 Факты

### 3.1 Исходное состояние — тумблер выключен (дефолт)

`v2rayng_ui__app_status`: `foreground=com.v2ray.ang.fdroid`, `foreground_activity=…MainActivity`, `is_target:true`, `safe_to_tap:true`, `wakefulness: Awake`, `keyguard:false`.

`/proc` (после подъёма службы через обвязку, VPN-режим, профиль пула `Overseas Auto`, подписка `import sub`):

```
/proc/net/tcp   LISTEN: 0100007F:2A37   (= 127.0.0.1:10807)
/proc/net/tcp6  LISTEN: 0000000000000000FFFF00000100007F:2A38   (= ::ffff:127.0.0.1:10808)
/proc/net/tcp6  LISTEN: 0000000000000000FFFF00000100007F:752E   (= ::ffff:127.0.0.1:29998)
```

С ноута (`192.168.1.12`, телефон `192.168.1.10`, Wi-Fi, **без** `--noproxy`):

```
curl -m 5 --socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204  → exit 7 (connection refused)
curl -m 5 --socks5-hostname 192.168.1.10:10807 https://www.gstatic.com/generate_204  → exit 7 (connection refused)
```

### 3.2 Включение тумблера через обвязку

Сырой `uiautomator dump` (read-only), узел свитча в секции «Настройки ядра»:

- **до:** `<node … checkable="true" checked="false" clickable="true" enabled="true" … bounds="[950,585][1036,665]">`, строка «Разрешать соединения из LAN» `bounds="[33,553][481,598]"` (и summary «Другие устройства могут подключаться, используя ваш IP-адрес, чтобы использовать локальный прокси…»);
- действие: `v2rayng_ui__tap(text="Разрешать соединения из LAN")` → `tap [257, 575]`, `foreground_before=foreground_after=com.v2ray.ang.fdroid`;
- **после:** тот же узел `checked="true"`, `bounds="[950,585][1036,665]"` (в списке `checkable`-узлов экрана состояние изменилось только у него).

`v2rayng_ui__key("back")` → `foreground_after=com.v2ray.ang.fdroid` (warn не выдавался, из приложения не вышли). Служба перезапустила конфиг сама (`SettingsChangeManager → makeRestartService`), `/status` 200 без ручных действий.

`/log` (INFO, тег `SmartPool`) сразу после перезапуска конфига:

```
2026-12-29T02:27:30.963Z INFO SmartPool[7805] SmartPool: direct socks 0.0.0.0:10807 → direct-original (udp=true, sniff=true)
2026-12-29T02:27:31.203Z INFO SmartPool[7805] SmartPool: dispatcher listening on 0.0.0.0:10808
2026-12-29T02:27:31.203Z INFO SmartPool[7805] SmartPool: LAN sharing on — socks listen=0.0.0.0 (10808)
2026-12-29T02:27:31.204Z INFO SmartPool[7805] SmartPoolDispatcher listening on 0.0.0.0:10808
2026-12-29T02:27:31.287Z INFO SmartPool[7805] SmartPoolStatusServer listening on 127.0.0.1:29998
```

Последняя строка — важный негативный контроль: `29998` при включённом LAN-sharing остаётся на `127.0.0.1`.

### 3.3 VPN + пул, тумблер включён

`/proc` (LISTEN):

```
/proc/net/tcp6  00000000000000000000000000000000:2A37   (= [::]:10807, все интерфейсы)
/proc/net/tcp6  00000000000000000000000000000000:2A38   (= [::]:10808, все интерфейсы)
/proc/net/tcp6  0000000000000000FFFF00000100007F:752E   (= ::ffff:127.0.0.1:29998 — loopback)
/proc/net/tcp   0100007F:7531 … 0100007F:75CE            (= 127.0.0.1:30001…30158 — cand, loopback)
```

С ноута:

```
socks5-hostname 192.168.1.10:10808 https://www.gstatic.com/generate_204  → 204  (SmartPoolDispatcher)
socks5-hostname 192.168.1.10:10807 https://www.gstatic.com/generate_204  → 204  (CoreDirectSocks, xray inbound)
-x http://192.168.1.10:10807       https://www.gstatic.com/generate_204  → 204  (HTTP через 10807)
```

Локально (через `adb forward`, как раньше): `127.0.0.1:10808` socks → 204, `127.0.0.1:10807` socks → 204, `http://127.0.0.1:10807` → 204.

Итог пункта: 10808 в VPN+пул обслуживает диспетчер, 10807 — direct-socks inbound ядра; оба слушают все интерфейсы и отдают 204.

### 3.4 Proxy only (тумблер остаётся включён)

Переключение только через обвязку: `tap(desc="Остановить службу")` → меню → «Настройки» → свайп до «Настройки режима» → `tap(text="Режим")` → диалог «Режим»: `VPN` / `Прокси` / `Отмена` → `tap(text="Прокси")` → `key("back")` → `tap(desc="Запустить службу")`.

Proxy-only, `/proc` LISTEN (без cand-диапазона): только `tcp6 0000…0000:2A38` (10808, все интерфейсы); `2A37` **отсутствует** (10807 в proxy-only не поднимается по `shouldEnable`).

С ноута: `192.168.1.10:10808` socks → **204** (xray socks path A, `listen=0.0.0.0` из `CoreConfigInboundBuilder`), `192.168.1.10:10807` → exit 7. Локально `127.0.0.1:10808` → 204.

В `/log` той же сессии видно, что в proxy-only конфиг собирается без direct-socks inbound: `built multi-inbound config: nodes=158, inbounds=158, outbounds=160, rules=159, directSocks=socks-10807 in 91,6 ms` (02:35:07), против `nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807` в VPN+пул.

Возврат VPN-режима тем же путём (`Режим` → `VPN` → `back` → `Запустить службу`): `/status` 200, `/proc` снова `0000…:2A37` и `0000…:2A38`, с ноута `10808` → 204 и `10807` → 204.

### 3.5 Что осталось закрытым (LAN-негативы)

| Цель с ноута (`192.168.1.10`) | Результат |
|---|---|
| `http://192.168.1.10:29998/status` | `000`, exit 7 (refused) |
| socks 30001 / 30035 / 30054 / 30147 | exit 7 у всех |
| `http://192.168.1.10:10809/` | `000`, exit 7 |
| socks 10809 | exit 7 |
| порт 10809 в `/proc/net/tcp{,6}` | отсутствует (`:2A39` нет) |

То есть при включённом тумблере наружу вышли ровно два порта — 10808 и 10807; статус-сервер и пул-порты остались на loopback.

### 3.6 Выключение тумблера обратно

`tap(text="Разрешать соединения из LAN")` → свитч `checked=false`, `bounds="[950,596][1036,676]"`; `key("back")` → перезапуск конфига; `/status` 200.

```
/proc/net/tcp   LISTEN: 0100007F:2A37                       (10807 → loopback)
/proc/net/tcp6  LISTEN: 0000000000000000FFFF00000100007F:2A38   (10808 → ::ffff:127.0.0.1)
/proc/net/tcp6  LISTEN: 0000000000000000FFFF00000100007F:752E   (29998 → loopback)
/log: "SmartPool: direct socks 127.0.0.1:10807 → direct-original (udp=true, sniff=true)"
      "SmartPool: dispatcher listening on 127.0.0.1:10808"
      "SmartPoolDispatcher listening on 127.0.0.1:10808"
```

С ноута: `10808` exit 7, `10807` exit 7. Локально: `127.0.0.1:10808` → 204, `127.0.0.1:10807` → 204.

### 3.7 Регрессии (VPN-режим, тумблер выкл)

- Транспорт: `127.0.0.1:10808` socks → 204; `127.0.0.1:10807` socks → 204; `http://127.0.0.1:10807` → 204; `127.0.0.1:10809` → `000` exit 7.
- `GET /status` → 200, ключи: `leader,standbys,stash,cold,recruiter,pool,memory,probe,subUpdate,routing` (все 10 секций на месте). Значения на момент проверки: `leader.port=30035`, `standbys=2`, `stash=1`, `cold=153`, `recruiter=1`, `pool.total=158`.
- `GET /` → 200; `GET /stream` → 200; `GET /log` → 200 с `Content-Type: text/plain; charset=utf-8`; `GET /sweep` → **200** (18.15 с; первый заход с `-m 10` не уложился — 409 busy не понадобился).
- Порты LISTEN: **158** cand-листенеров `30001…30158` (все `0100007F`) + `10807` + `10808` + `29998`. Нод в пуле 158 — совпадает.
- Конфиг: `SmartPool: built multi-inbound config: nodes=158, inbounds=159, outbounds=161, rules=161, directSocks=socks-10807 in 89,3 ms` → `rules = nodes + 3` (161 = 158 + 3), как и требовалось.
- Смена лидера: в `/log` за прогон десятки записей `active leader → …` (например 02:27:31 Sweden 30001 → 02:27:32 Germany 30010 → 02:27:33 Germany 30018 → 02:27:35 France 30035 → 02:30:32 Italy 30092 → 02:35:07 Sweden 30001 → 02:35:36 Netherlands 30049 → …), то есть лидер менялся заведомо ≥2 раз; в живом `/status` лидер отличался от стартового (30054 → 30035 → 30049 → 30035).
- `FATAL EXCEPTION`: 0 (crash-буфер и main-буфер). `EMPTY pool`: 0. `invalid filter regex`: 0 (в `/log`, 2401 строка).

### 3.8 Статика

- **UNIT:** каталог `V2rayNG\app\build\test-results\testFdroidDebugUnitTest` удалён, затем `.\gradlew.bat :app:testFdroidDebugUnitTest` → `BUILD SUCCESSFUL in 51s`, 28 задач. Сумма по XML: **119 наборов / 685 тестов / 0 failures / 0 errors / 1 skipped** — совпадает с заявленным на HEAD.
- **Линт:** `.\gradlew.bat :app:lintFdroidDebug` → `BUILD SUCCESSFUL in 12s`; `lint-results-fdroidDebug.txt`: **`0 errors, 287 warnings`**.
- **clean-core греп** по 12 файлам (`AppConfig.kt`, `CoreConfigInboundBuilder.kt`, `CoreDirectSocks.kt`, `SmartPoolConfigBuilder.kt`, `SmartPoolDispatcher.kt`, `SmartPoolManager.kt`, `SettingsCoreAdvancedGroups.kt`, `DirectSocksInboundTest.kt`, `CoreConfigAllowLanTest.kt`, `AllowLanPrefDefaultTest.kt`, `SmartPoolConfigBuilderAllowLanTest.kt`, `SmartPoolDispatcherBindTest.kt`; все 12 найдены): `POLICYGROUP|policyGroup|res/layout|BaseActivity|V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` → **0**, `\.protect\(` → **0**, `println\(` → **0**.

---

## §4 Дефекты

**Дефектов не найдено.** Поведение совпало с описанием этапа 2 (отчёт 65): 10808/10807 слушают `0.0.0.0` только при `PREF_PROXY_SHARING=true`, 10807 существует только в VPN-режиме, 29998/in-3000X остались на loopback, 10809 не поднимается (fdroid, `Utils.isXray()==true`).

Наблюдения (не дефекты, для сведения):

1. После `install -r` foreground на устройстве оказался `com.android.settings` (устройство было не на нашем экране) — `focus_app()` вернул приложение; на вердикт это не влияет.
2. Свайпы в настройках имеют флинг (`input swipe … 300`), а у нижней границы списка свайп `up` вообще не двигает экран — это особенность прокрутки, не отказ обвязки. Для повторяемости: один `swipe(up, 0.5)` от самого верха настроек.
3. `SmartPool`-пул продолжает работать и в proxy-only (в `/log` те же строки `Active Ring calibrated`, `Recruiter`), но 10807 в этом режиме не поднимается — как и описано в отчёте 65.
4. В `/log` кольцевой буфер переживает перезапуски службы (видны строки прошлых PID 7009/20453) — при разборе лога надо смотреть на PID.

---

## §5 Что НЕ ПРОВЕРЕНО и почему

- **Тумблер при `PREF_ENABLE_LOCAL_PROXY=false` (дизейбл свитча).** В UI не переключался: пункт чек-листа этого не требовал, а поведение `enabled = (isVpn && useHev) || localProxyEnabled` проверено только чтением кода (`SettingsCoreAdvancedGroups.kt:38`) и статикой. Риск низкий, но на устройстве не прогонялось.
- **Реальный трафик через туннель под нагрузкой** (длительный soak, параллельные клиенты с ноута, скорость) — вне чек-листа T9; проверялось только «доходит ли 204» и живость пула.
- **Поведение при смене сети на телефоне / после перезагрузки** (тумблер сохраняется, LAN открывается заново) — вне чек-листа; MMKV-персистентность префа покрыта JVM-тестом `AllowLanPrefDefaultTest`.
- **`10807` в proxy-only на других путях** (например, если пользователь включит `PREF_ENABLE_LOCAL_PROXY` иначе) — проверен только фактический режим из настроек.

---

## §6 Состояние устройства и уборка

- Тумблер «Разрешать соединения из LAN» — **выкл** (дефолт), подтверждено свитчем `checked=false` и `/proc` на loopback.
- Режим — **VPN**, служба работает (`CoreVpnService` в `dumpsys activity services`), интерфейс `tun0 10.10.14.1/30` поднят, пул жив (158 нод).
- Foreground — `com.v2ray.ang.fdroid / MainActivity`, `is_target:true`.
- Установлен APK: `lastUpdateTime=2026-12-29 05:11:29`, `versionName=2.3.10` (`v2rayNG_2.3.10-fdroid_arm64-v8a.apk`, 33 113 528 Б, собран 05:10:50). Приложение оставлено установленным; release-пакет `com.v2ray.ang` не трогался.
- `adb -s ca8fcf7 forward --remove-all` и `reverse --remove-all` выполнены, `forward --list` пуст.
- Временные файлы не создавались; `tmp-agents/worklog-66.md` не создавался (удалять нечего). Сохранены `tmp-agents/trace-66.md`, `tmp-agents/ui-harness.log`, `tmp-agents/shots/`.
- `git status --short` до записи артефактов — пусто; после записи должны появиться только `docs/reports/66-t9-allow-lan-acceptance.md` и `docs/state/t9.md`. Коммитов и пушей не было.

---

## §7 Состояние для следующего агента

**T9 можно закрывать: вердикт `PASS`.** Тумблер «Разрешать соединения из LAN» реализован и проверен на реальном устройстве внутри debug-приложения v2rayNG: при выключенном тумблере 10808/10807 слушают loopback и с ноута получают `refused`; включённый через UI тумблер переводит 10808 (VPN+пул — `SmartPoolDispatcher`, proxy-only — xray socks) и 10807 (`CoreDirectSocks`, socks и http) на `0.0.0.0` и даёт 204 с ноута `192.168.1.10`; `29998`, `30001…30158` и `10809` наружу не открываются; выключение возвращает loopback; регрессии (`/status`, `/`, `/stream`, `/log`, `/sweep`, порты, `rules=cand+3`, смена лидера) и статика (UNIT 119/685/0/0/1, линт 0/287, clean-core 0/0/0) целы.

Устройство оставлено в рабочем состоянии по умолчанию (VPN, пул `Overseas Auto`, тумблер выкл), пробросы сняты. Если понадобится повторить приёмку: путь в UI — меню навигации → «Настройки» → один `swipe(up, 0.5)` → строка «Разрешать соединения из LAN»; локальные проверки — `adb forward tcp:10808 tcp:10808 tcp:10807 tcp:10807 tcp:29998 tcp:29998`, LAN-проверки — без `--noproxy` (иначе SOCKS игнорируется и получается ложный 204).
