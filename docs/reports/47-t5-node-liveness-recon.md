# 47 — T5, этап 1: разведка «почему ноды не работают — мы ломаем или хосты мёртвые»

**Задача T5 (слова владельца, дословно):**

> «80% ладно, тоже можно. Но проверить, они не работают потому что мы их сломали парсингом или еще как? Или просто мёртвые хосты?»

Порог живости 0,80 владелец принимает; требуется **объяснить причину** «мёртвых» нод числами: это наш
слой (парсинг подписки/шар-ссылок, дедуп, поля-типы, конвертация в outbound JSON, дефолты
`allowInsecure`/`security`/`sni`/`fp`/`alpn`/`flow`/`headerType`/`obfs`/`salamander`/`serviceName`/`mode`),
или это действительно мёртвые хосты провайдера.

**Условия этапа 1.** Репозиторий `E:\v2rayNG`, ветка `clean-core`, HEAD `f257301e`, дерево на входе
чистое. Только чтение и счётчики: код не правился, `gradle`/`make`/`adb`/`go run` не запускались,
коммитов/пушей нет (только этот отчёт, `docs/state/t5.md`, `tmp-agents/trace-47.md`). Секреты
(`docs/sub.md`, `docs/sub-nodes.b64`) не читались; в отчёте — только счётчики и классы полей, адреса
хостов/UUID/URL подписки — `<redacted>`. Собственные счётчики сняты разовым скриптом по устаревшему
дампу `docs/sub-nodes.txt` (236 строк = 2 служебные + 234 URI), скрипт удалён после прогона.

**Clean-core запреты (для этапа 2, проверяются грепом):** никаких `res/layout/*.xml`, `*Binding`,
`BaseActivity`, адаптеров RecyclerView, `V2RayVpnService`, `V2rayConfigManager`, `V2RayServiceManager`,
`POLICYGROUP`/`policyGroup` рядом с `EConfigType.SMART_POOL`, строки `DIAG` (в т.ч. в комментариях и
логах), `VpnService.protect()`; UI только Compose; `master` не мержить.

---

## §1. Цель и ограничения

**Цель T5:** получить числами ответ на вопрос владельца — «ноды не работают, потому что мы их сломали
парсингом/конвертацией или потому что хосты мёртвые». Порог живости 0,80 владелец принимает, поэтому
задача не «поднять `aliveRatio`», а **классифицировать причину отказов** и уметь независимо
перепроверить часть «мёртвых» нод вне нашего конвертера.

**Ограничения этапа 1** — только чтение и счётчики (см. выше). **Рамки этапа 2:** правки только в
`V2rayNG/app/src/main/java/com/v2ray/ang/**` и тестах `V2rayNG/app/src/test/java/**`; ядро
(`AndroidLibXrayLite`, `hev-socks5-tunnel`, `libv2ray.aar`) не пересобирается; UI не добавляется;
`/status` и `/sweep` только расширяются новыми ключами; секреты в лог не попадают.

---

## §2. Что уже известно (проверено по отчётам 33/40/44/46)

| Прогон (отчёт) | Срез / пул | `aliveRatio` | `alive/probed` | `/sweep elapsedMs` | Сеть прогона |
|---|---|---|---|---|---|
| 40 (T4, приёмка) | 288 URI → `cand=212` | **0,87–0,88** (10 мин `/status`), `/sweep` 0,79–0,81 | 185/212 (`alive=184…187`, `dead=25…28`, `unprobed=0`) | 15 284…15 898 (граница 54 000), 409 за 17 мс | egress **FI** |
| 44 (U1, приёмка) | тот же срез 288/212 | **0,55–0,60** | 118/212 (`dead=94`) | 18 725 | egress **RU** (Ростелеком) |
| 46 (U1, повтор) | тот же срез 288/212 | **0,41–0,45** | 87/212 (`dead=125`), `/sweep` 96/212 | 19 880 | egress **RU** (`178.66.159.232`) |

Разбивки из отчёта 46 §3.3 (11:35 MSK, 212 нод):
`byProtocol`: `vless 53/162 (0.33)`, `hysteria2 25/37 (0.68)`, `shadowsocks 9/10 (0.9)`, `trojan 0/3`;
`byNetwork`: `grpc 1/19 (0.05)`, `xhttp 14/49 (0.29)`, `ws 5/15 (0.33)`, `tcp 66/127 (0.52)`,
`httpupgrade 1/1`, `raw 0/1`.
Для сравнения, отчёт 40 §3.2 (сеть FI): `byProtocol` `vless 122/162 (0.75)`, `hysteria2 35/37 (0.95)`,
`shadowsocks 10/10`, `trojan 3/3`; `byNetwork` `grpc 12/19 (0.63)`, `tcp 104/127 (0.82)`, `ws 11/15 (0.73)`,
`xhttp 41/49 (0.84)`, `httpupgrade 1/1`, `raw 1/1`.

**Ключевое наблюдение:** тот же срез, тот же код, тот же APK-путь — разница 0,87 (FI) против
0,41–0,45 (RU) в **2 раза** и по одним и тем же протоколам (`grpc` 0,63→0,05, `xhttp` 0,84→0,29,
`ws` 0,73→0,33, `tcp` 0,82→0,52), при живых `hysteria2` (0,68–0,95). Такой профиль падения
(массово TCP-подобные транспорты, менее — UDP/QUIC `hysteria2`) указывает на **сетевой путь от
хост-машины к нодам**, а не на детерминированную ошибку конвертера: ошибка конвертера дала бы
нулевой `aliveRatio` по одному классу независимо от сети. Цифр, подтверждающих это причиной,
**нет** — проба не различает стадий отказа (§3.3).

**Прошлые подозреваемые (отчёт 33, T4 recon):**
1. `toOutboundVmess`: `it.security = profileItem.method` — латентный баг; в срезе 234 URI vmess=0
   (в другом срезе vmess=9).
2. `toOutboundHysteria2` мутирует `ProfileItem` (`network=HYSTERIA`, `alpn="h3"`).
3. `allowInsecure` жёстко выключен (`core/CoreOutboundTlsBuilder.kt:22`) — «HotFix».
4. 55 нод «(AI)» (23,5%) режет Gist-regex пула — это правило владельца, не сбой парсера.
5. `xhttp` 55/234, hy2 `salamander` 26/33 — «экзотика», требует замера.
6. Дедуп 234 → 215 (без транспорта в ключе); после T4-7 (транспорт в ключе) — 218.

**Как устроена проба сейчас:** `SmartPoolProber.doProbe` (`SmartPoolProber.kt:36`) → `probeFunc ?: probeLocalSocks`
(`:326`) → `probeSingleUrl("https://www.gstatic.com/generate_204", localPort, …)` (`:362`); **любая**
причина отказа (нет бюджета, не тот метод SOCKS, не тот ответ auth, `REP != 0`, таймаут, TLS, статус
HTTP не 2xx/3xx, исключение) возвращает `-1L`. Классификации нет: `SmartNodeState` знает только
`probeCount`, `lastProbeAt`, `lastProbeOk` (`SmartPoolBalancer.kt:8–27`).

---

## §3. Находки в коде: полный путь ноды и места, где её можно сломать

### 3.1 Путь данных (файл:строка)

| # | Шаг | Где | Что происходит |
|---|---|---|---|
| 1 | Загрузка подписки | `smartpool/SmartSubFetcher.kt` (`fetchRawContentWithCascade`) | OkHttp с mimicry-заголовками → fallback через ядро → эфемерный пул; gzip-декомпрессия (`decompressIfNeeded`), опц. AES-GCM |
| 2 | Разбор payload | `SmartSubFetcher.kt:56` `parseNodesFromPayload` → `:84` `parseNodesFromText` | кандидаты «как есть» и base64-декодированный; JSON-ветка (`{`/`[`) → `parseJsonOutbounds` (`:124`) / `extractOutboundsFromJson` (`:151`) / `createProfileFromOutboundMap` (`:200`); URI-ветка — построчно по схемам (`:101–111`): `vless`, `vmess`, `trojan`, `ss`, `hysteria2`, `wireguard`, `socks`; каждая строка в `runCatching` |
| 3 | Поля шар-ссылок | `fmt/FmtBase.kt:43` `getQueryParam`, `:57` `getItemFormQuery` | `type`→`network` (дефолт `tcp`), `headerType`, `host`, `path`, `seed`, `mtu`, `tti`, `quicSecurity/key`, `mode`→`mode` **и** `xhttpMode`, `serviceName`, `authority`, `extra`→`xhttpExtra`, `fm`→`finalMask`, `security` (всё кроме `tls`/`reality` → `null`), `insecure|allowInsecure|allow_insecure` (только `"1"`/`"0"`), `sni`, `fp`, `alpn`, `ech`, `vcn`, `pcs`, `pbk`, `sid`, `spx`, `pqv`, `flow` |
| 4 | Схемы отдельно | `VlessFmt.kt:20`; `VmessFmt.kt:23` (base64-JSON) и `:159` `parseVmessStd`; `Hysteria2Fmt.kt:20`; `ShadowsocksFmt.kt:19`/`:29` sip002/`:77` legacy; `TrojanFmt` | hy2: `security=tls`, `network=hysteria`, порт по умолчанию `AppConfig.DEFAULT_PORT=443` (`AppConfig.kt:237`), `obfs` (`salamander`/`gecko`), `obfs-password`, `minPacketSize/maxPacketSize`, `mport`, `pinSHA256`→`pinnedCA256`; vmess: `scy`→`method` (дефолт `auto`), `net`→`network`, `type`→`headerType`, `tls`→`security`, `net=grpc` → `mode/serviceName/authority` из `type/path/host`; ss: `plugin=obfs=http` → `headerType=http`, `obfs-host`→`host` |
| 5 | Валидность | `SmartPoolNodeFilter.kt:22` `isValidProxyNode` | порт 1…65535, хост не loopback/служебный, есть `.` или `:`; отсекает имена «осталось/дней/трафик/подписка до/days left» без точки |
| 6 | Дедуп | `SmartPoolNodeFilter.kt:42` `extractPhysicalEndpointKey`, `:57` `filterAndDeduplicate` | ключ: `proto://host:port#u=(password|username)#k=(pbk|sni|host)#n=network#p=path#h=host#s=serviceName`; в лог `SmartPool: [Filter] invalid=… dedup=A->B` |
| 7 | Скоуп и regex пула | `SmartPoolManager.kt:113` `getValidPoolCandidates` → `AutoGroupMatcher` | профили подписки → regex пула (в т.ч. `\(ai\)\|\bai\b`) → `cand` |
| 8 | Конфиг ядра | `SmartPoolManager.kt:164` `generateMultiInboundJson` → `SmartPoolConfigBuilder.kt:45` `buildMultiInboundConfig` (`:96` `forEachIndexed`, `:103` `CoreOutboundBuilder.convert(node)`) | порт `30001+i`, inbound `in-3000X` (socks + пароль пула), outbound `out-3000X`, правило `in-3000X → out-3000X`; null-конверт → лог `node '…' skipped` (`:107`) и нода исчезает (порт не создаётся) |
| 9 | Outbound JSON | `core/CoreOutboundBuilder.kt:11` → `CoreOutboundProtocolBuilder.kt` (`toOutboundVmess:17`, `toOutboundVless:30`, `toOutboundShadowsocks:44`, `toOutboundTrojan:57`, `toOutboundHysteria2:132`), `CoreOutboundTransportBuilder.kt:24` `populateTransportSettings`, `CoreOutboundTlsBuilder.kt:15` `populateTlsSettings` | поля: адрес/порт/id/encryption/flow/security/tls(reality)/ws/httpupgrade/xhttp(host,path,mode,extra)/h2/grpc(multiMode,serviceName,authority)/kcp+mkcp-legacy/hysteria2(`hysteriaSettings{version:2,auth}` + `finalmask.quicParams` + `finalmask.udp[salamander|gecko]`) |
| 10 | Проба | `SmartPoolProber.kt:36` `doProbe` → `:326` `probeLocalSocks` → `:362` `probeSingleUrl`; `:88` `fastArrivalRace` (18 нод, 1500 мс), `:179` `probeActiveRing`, `:289` `sweepColdCandidatesFairly`, `:224` `fullSweep` (12 параллельно, 3000 мс), `:277` `runInitialSweepOnce` (2500 мс) | SOCKS5 user/pass → CONNECT на домен тестового URL → TLS (для https) → `GET` → статус 200…399 → `rtt = now-start`; `markProbe(rtt)` в 5 местах: Prober `:96, :190, :240, :308`, Recruiter `SmartPoolRecruiter.kt:130` |
| 11 | `/status` | `SmartPoolStatusServer.kt:117` `buildStatusJson`, `:66` маршрут `/sweep`, `:92` `respondSweep` | ключи `leader/standbys/stash/cold/recruiter/pool/memory/probe[/routing]` |

### 3.2 Что сейчас есть в `SmartNodeState` и `/status` (база, которую нельзя ломать)

- `SmartNodeState` (`SmartPoolBalancer.kt:8–27`): `profile, localPort, latencyMs, failCount, cooldownUntil,
  isBanned, hash, firstSeenTime, lastSuccessTime, probeCount, lastProbeAt, lastProbeOk`; `markProbe(rtt)`
  ставит только `probeCount++/lastProbeAt/lastProbeOk`. `isDead()` — `failCount >= 24` (`:34`);
  `effectiveRTT()` — `Long.MAX_VALUE` при `latencyMs <= 0` (`:39`).
- `/status` (`SmartPoolStatusServer.kt:117–200`): `leader{remarks,port,latencyMs,failCount,protocol,server,
  isAvailable,lastProbeOk}`; `standbys[]` — те же 8; `stash[]{remarks,port,latencyMs,protocol,lastProbeOk}`;
  `cold[]{remarks,port,latencyMs,failCount,protocol,server,isAvailable,cooldownRemainingSec,probed,
  probeCount,lastProbeAt,lastProbeOk}`; `recruiter{worstStandbyRTT,stashSize}`; `pool{total,available,
  inCooldown,activeConnections,baselineLatencyMs}`; `memory{javaHeapMb,nativeHeapMb}`;
  `probe{total,probed,unprobed,alive,dead,aliveRatio,byProtocol{key:{total,probed,alive,dead,unprobed,
  aliveRatio}},byNetwork{…}}` (`SmartPoolProbeStats.summary/:523`, `groupBy/:497`); `routing` — опционально.
- `/sweep` (`:66`, `respondSweep:92`): `SweepResult{elapsedMs,total,alive,dead,unprobed,aliveRatio,
  byProtocol,byNetwork,deadByProtocol}`, 409 `{"busy":true}` при single-flight.
- **Чего нет:** стадии отказа, времени отказа, класса исключения, `rtt` до отказа, разбивки
  «признак → живых/мёртвых», и — главное — проба **никак не отличает** «нода мертва» от «не вышло
  у нас».

### 3.3 Собственные счётчики по срезу `docs/sub-nodes.txt` (234 URI)

Считано скриптом только по агрегатам (без адресов/UUID):
`vless 186 · hysteria2 33 · ss 15`; уникальных хостов 179, хостов с >1 нодой 26 (макс 14 нод на хост).
`security`: reality 126, tls 63, none 2, пусто 43 (33 hy2 + 10 без `security`); `type`: tcp 81 (плюс
отсутствующий `type` 58 → `tcp`), xhttp 55, grpc 25, ws 13, httpupgrade 2; `flow=xtls-rprx-vision` 83;
`fp`: firefox 134, chrome 36, edge 11, qq 4, random 1, без fp 48; `alpn`: h2 19, `h2,http/1.1` 19, h3 12,
`http/1.1` 11, без alpn 173; xhttp `mode`: auto 28, packet-up 23, stream-one 2, stream-up 2; xhttp `extra`:
есть 40, нет 15; hy2 `obfs=salamander` 26; `insecure=0` 11, **`insecure=1` — 0**; `pcs` 2; `pbk` 126.

**Дедуп (моя репродукция `extractPhysicalEndpointKey`): 234 → 218** (совпадает с отчётом 33: «с
транспортом в ключе было бы 218»). Если в ключ добавить `security/flow/headerType/alpn/fp/obfs/
obfs-password/xmode/authority/sid/spx/pcs/extra`, остаётся **229**, т.е. **11 нод (4,7% среза)
теряются сейчас** в 8 группах коллизий, различающихся `spx` (4 группы), `extra` (2), `security` (2),
`insecure` (2 — `""` vs `"0"`, одно и то же `false`), `headerType` (1), `alpn` (1), `sid` (1); ещё 3 ноды —
полные дубли. Эти 11 — **не «мёртвые», а не доехавшие до пула**: они не видны ни в `cand`, ни в
`aliveRatio`.

### 3.4 Конкретные подозреваемые (проверено по коду, не на устройстве)

1. **`allowInsecure` жёстко `false`** — `core/CoreOutboundTlsBuilder.kt:22` (`val allowInsecure = false`),
   при `profileItem.insecure == true && pinnedCA256.isNullOrEmpty()` пишется лог-строка
   `[HotFix] Node '…': disabled deprecated allowInsecure …` в `SmartPoolLogRingBuffer` (`:16–21`).
   Следствие: нода с самоподписанным сертификатом (или с `insecure=1`) заведомо падает на TLS.
   В срезе 234 URI: `insecure=0` у 11, **`insecure=1` — 0** → сегодня это не причина, но после
   ротации подписки такие ноды появятся и будут гарантированно «мертвы». `pinnedCA256` (`pcs`, 2 ноды)
   проходит отдельным полем `pinnedPeerCertSha256` и не страдает.
2. **`toOutboundVmess`: `it.security = profileItem.method`** — `core/CoreOutboundProtocolBuilder.kt:20`
   (`OutSettingsBean.security` по умолчанию `null`, `dto/V2rayConfig.kt:77`). Для URI-vmess `method` =
   `scy` или `DEFAULT_SECURITY="auto"` (`VmessFmt.kt:56–57`, `AppConfig.kt:238`) → корректно; для
   `vmess://` std-URI (`VmessFmt.kt:159`) `method="auto"` → корректно. **Но** в JSON-ветке
   (`SmartSubFetcher.kt:200` `createProfileFromOutboundMap`) `method` берётся из `users[0].encryption`
   с дефолтом `"none"` (v2ray-конвенция «auto») → в outbound уедет `security: "none"`, а сервер ждёт
   `auto`/`aes-128-gcm` → handshake-ошибка и «мёртвая» нода. Латентно для JSON-подписок и
   sing-box-конфигов (`ob["method"]` — это метод shadowsocks, для vmess бессмыслен).
   В текущем срезе 234 URI: vmess=0, в срезе отчёта 40 — vmess=1 URI → сегодня не причина.
3. **`toOutboundHysteria2` мутирует `ProfileItem`** — `core/CoreOutboundProtocolBuilder.kt:135–136`
   (`profileItem.network = "hysteria"`, `profileItem.alpn = "h3"`). Три следствия: (i) объявленный в
   ссылке `alpn=h3,h2` затирается на `h3` (в срезе 12 hy2 с `alpn=h3` — совпадает, но не гарантия);
   (ii) мутируется объект, живущий в `SmartNodeState.profile` (и, возможно, в кэше профилей);
   (iii) `SmartPoolProbeStats.networkKey` читает `profile.network` (`SmartPoolProber.kt:494`) →
   hy2-ноды должны попадать в корзину `hysteria`.
   **Наблюдение по отчётам 40/44/46:** в `probe.byNetwork` ключа `hysteria` нет, а суммы сходятся к
   212 (`grpc 19 + tcp 127 + ws 15 + xhttp 49 + httpupgrade 1 + raw 1`), т.е. 37 hy2-нод посчитаны в
   `tcp`; при `byProtocol.hysteria2 = 35/37` это значит, что в рантайме `profile.network` у hy2 пуст
   (теряется при сохранении/чтении профиля) либо вырезка отчёта неполна. Для T5 это важно: корзина
   `byNetwork` для hy2 сейчас недостоверна. Проверяется одним JVM-тестом (`parse` hy2 URI →
   `JsonUtil.toJson`/`fromJson` → `network`), без изменения поведения конвертации.
4. **`xhttp`** — `CoreOutboundTransportBuilder.kt` (`NetworkType.XHTTP`): `host`, `path`, `mode`
   (`profileItem.xhttpMode`), `extra = JsonUtil.parseString(profileItem.xhttpExtra)` — невалидный JSON в
   `extra` тихо превращается в `null`. В срезе: xhttp 55, `extra` есть у 40, `mode` auto 28 / packet-up 23
   / stream-one 2 / stream-up 2. Живучесть в отчёте 40 — 41/49 (0,84), в 46 — 14/49 (0,29): зависит от
   сети, а не от конвертера (при поломке конвертера было бы 0 в обеих).
5. **`cin.skipBytes(skipLen + 2)` в пробе** — `SmartPoolProber.kt:429`. `DataInputStream.skipBytes`
   имеет право пропустить **меньше** запрошенного: остаток адреса/порта попадёт в TLS-handshake (или в
   строку статуса для http), дав `SSLHandshakeException`/`no_status` → живая нода записывается
   `lastProbeOk=false`. Кандидат на ложные «смерти» (частота неизвестна). Лечится `readFully` в буфер.
6. **Один тестовый URL на всю пробу** — `probeSingleUrl(…)` берёт `customTestUrls` (из Gist) или
   `TEST_URL_FALLBACK = https://www.gstatic.com/generate_204` (`SmartPoolConstants.kt:24`). Нода,
   которая не достаёт именно этот URL (DNS/гео/фильтр провайдера), помечается мёртвой. Ветка
   нескольких URL в `probeLocalSocks` (`:326–360`) уже есть, но по умолчанию список из одного.
7. **Учётные данные пула** — `SmartPoolManager.getPoolAuthCredentials()` (`SmartPoolManager.kt:33–35`)
   = `INTERNAL_POOL_USER` + `poolSessionToken`, новый `UUID` на сессию. Проба читает их перед каждым
   вызовом (`:329`) → рассинхрона с конфигом быть не должно; но лог ядра
   `rejected proxy/socks: no matching auth method` в прошлых прогонах был — при приёме этапа 3 стоит
   отдельно проверить, что после перезапуска сессии пробы идут с тем же токеном (иначе все
   `socks_auth`).
8. **JSON-ветка разбора** (`SmartSubFetcher.kt:200` `createProfileFromOutboundMap`) — читает меньше
   полей, чем URI-ветка: `tls.alpn` не читается (только `streamSettings.tlsSettings.alpn`), `utls.enabled`
   игнорируется, `mux`/`packet_encoding` не переносятся, `wormhole`/`xhttp` sing-box-поля частично.
   Для JSON-подписок это потенциальная потеря `alpn`/`flow`; в текущей подписке провайдер отдаёт
   URI-список (`schemes=vless:…,hysteria2:…,ss:…`), поэтому ветка не задействована.
9. **Ключ дедупа без признаков TLS/flow/alpn/obfs** — см. §3.3: 11 нод среза (4,7%) не доезжают до
   пула; среди потерянных есть различия `security` (2 группы), `alpn`, `headerType`, `spx`, `extra`.
   Это не «мёртвые», а «отсутствующие» — но в `aliveRatio` они не попадают вообще (знаменатель —
   число доехавших нод).

### 3.5 Что именно проба не различает (все точки выхода `-1`, `SmartPoolProber.kt:362–456`)

| Строка | Условие `-1` | Что это означает на самом деле |
|---|---|---|
| `:376` | бюджет исчерпан до `connect` | проба не успела начаться (перегрузка/таймаут) |
| `:377` | `s.connect(127.0.0.1:localPort)` бросил | **наша сторона**: пул-порт не слушает / ядро не приняло / таймаут входа в ядро (`ConnectException`, `SocketTimeoutException`) |
| `:390` | `arm()` возвратил `false` | бюджет исчерпан на `connect` |
| `:395` | приветствие SOCKS ≠ `05 02` | ядро ответило другим методом аутентификации (`05 00`/`05 FF`) → `socks_greeting` |
| `:405`, `:410` | ответ на user/pass ≠ `01 00` | несовпадение `poolSessionToken` → `socks_auth` |
| `:419`, `:425` | `CONNECT`-ответ: `REP != 0` (нет чтения `REP` в лог) | **самая информативная точка**: `REP` 0x01…0x08 (общая ошибка, запрет правилом, недоступность сети, хост недоступен, отказ в соединении, TTL) — это уже ответ ноды/ядра; код сейчас теряется |
| `:428`, `:432`, `:435`, `:440` | бюджет исчерпан перед `skipBytes`/TLS/записью | таймаут на чтении ответа ядра/ноды |
| `:436` | `sslSock.startHandshake()` бросил | TLS: сертификат/SNI/ALPN/протокол/`allowInsecure` (`SSLHandshakeException`) |
| `:447` | `readLine()` вернул `null` | соединение закрыто без ответа (сброс на стороне ноды/ядра) |
| `:450` | статус HTTP вне 200…399 | нода/ядро ответили, но не тем (например, 403 от провайдера/фейк-веба) |

Все исключения гасятся одним `runCatching { … }.getOrDefault(-1L)` в конце `probeSingleUrl` — **класс
исключения теряется**; `probeLocalSocks` возвращает `-1L` наружу. `SmartNodeState.markProbe(rtt)`
(`SmartPoolBalancer.kt:23–27`) фиксирует только `probeCount/lastProbeAt/lastProbeOk`. Ни стадии, ни
времени до отказа, ни кода SOCKS, ни класса исключения в состоянии и в `/status` **нет**.

---

## §4. План этапа 2: `T5-1 … T5-9`

Цель этапа 2 — **не поднять `aliveRatio`**, а сделать отказ измеримым и проверить подозреваемых; любые
правки поведения (дедуп, `allowInsecure`, мутация hy2) — отдельными пунктами и только по решению
оркестратора (§9).

**T5-1 (P1). Классификация стадии отказа пробы.**
Файлы: `smartpool/SmartPoolProber.kt:326–456` (`probeLocalSocks`, `probeSingleUrl`),
`smartpool/SmartPoolBalancer.kt:8–27` (`SmartNodeState`, `markProbe`).
Ввести неизменяемый `ProbeOutcome(rttMs, stage, socksRep, errorClass, failMs)` и
`suspend fun probeOutcome(localPort, timeoutMs): ProbeOutcome` в `SmartPoolProber`; `probeSingleUrl`
возвращает `ProbeOutcome` вместо `Long`; публичный `doProbe(...): Long` остаётся (обёртка над
`probeOutcome().rttMs`) — обратная совместимость и `probeFunc` в тестах не ломаются.
Словарь стадий (латиница, короткие константы): `ok`, `connect`, `socks_greeting`, `socks_auth`,
`socks_connect` (плюс `socksRep` 0…8), `tls`, `http_status`, `no_status`, `budget`, `io`.
`markProbe` получает перегрузку `markProbe(rtt: Long, stage: String? = null, failMs: Long = 0,
socksRep: Int? = null, errorClass: String? = null)`; **старые поля и их смысл не меняются**
(`probeCount/lastProbeAt/lastProbeOk` по-прежнему только от `rtt > 0`), новые поля в `SmartNodeState`:
`lastFailStage: String? = null`, `lastFailMs: Long = 0`, `lastFailAt: Long = 0`,
`lastSocksRep: Int? = null`, `lastProbeError: String? = null` (только `javaClass.simpleName`, **без
`message`** — в сообщениях бывают хост/порт).
Ожидаемый результат: у каждой `probed && !lastProbeOk` ноды известна стадия и `failMs`.
Риск: средний — не трогать `latencyMs/failCount/effectiveRTT/healthScore`; `markProbe(rtt)`-перегрузку
сохранить, чтобы 5 существующих мест (`Prober:96,190,240,308`, `Recruiter:130`) и тесты компилировались
без правок.

**T5-2 (P1). `/status` и `/sweep`: новые ключи (старые не менять).**
Файл: `smartpool/SmartPoolStatusServer.kt:117–200` (`buildStatusJson`), `SmartPoolProber.kt:224`
(`fullSweep`, `SweepResult.toJsonMap`), `SmartPoolProbeStats` (`:487`).
Добавить **в конец** секции `probe`: `failStages{"socks_connect":N,"tls":N,…}` (только по
`probed && !lastProbeOk`), `byProtocolFail{"vless":{"socks_connect":N,…}}`, `byTrait{…}` (см. T5-3),
`failMsAvg` (среднее `failMs` по мёртвым, целое). В `cold[]` — **после** `lastProbeOk`:
`lastFailStage`, `lastFailMs`, `lastFailAt`, `lastSocksRep`, `lastProbeError` (пустые у живых:
`null`/0). В `leader/standbys[]/stash[]` — не добавлять (компактность), кроме `lastFailStage` при
желании. В ответ `SweepResult` — `failStages`, `byProtocolFail`, `byTrait`, `failMsAvg` (новые ключи
после `deadByProtocol`).
Ожидаемый результат: `/status` отвечает «сколько нод и **на каком шаге** упали» без adb-логов.
Риск: средний — размер JSON (`cold[]` +5 полей × 203 ≈ +8–10 КБ; при необходимости ограничиться 3
полями). Важно: `lastProbeOk` перестаёт быть последним ключом `cold[]` — это осознанное изменение
порядка (старые ключи сохраняют взаимный порядок), зафиксировать в §5 и в отчёте этапа 2.

**T5-3 (P1). Сопоставление «упавшая нода ↔ живая» по признакам.**
Файл: `smartpool/SmartPoolProber.kt:487+` (`SmartPoolProbeStats`.
Чистая функция `traitBuckets(nodes): Map<String, Map<String, Any>>` — корзины по строковому ключу
признака: `protocol:<p>`, `network:<n>`, `security:<s|none>`, `flow:<f|none>`, `obfs:<o|none>`,
`headerType:<h|none>`, `xhttpMode:<m|none>`, `alpn:<a|none>`, `fp:<f|none>`, `extra:<yes|no>`,
`insecure:<true|false>`, `sni:<yes|no>`, `pbk:<yes|no>`; значения — как в `groupBy`
(`total/probed/alive/dead/unprobed/aliveRatio`). Ограничение размера: только корзины с `total >= 3` и
top-20 по `total`. Использовать в `/status` (`probe.byTrait`) и `/sweep` (`byTrait`).
Ожидаемый результат: видно системное отличие: например `security:tls → 10/60`, `security:reality →
110/120`, `obfs:salamander → 25/26`, `network:xhttp → 14/49`; если какой-то признак даёт 0 % при 90 % у
остальных — это наш конвертер, а не хосты.
Риск: низкий (чистая функция, только чтение `ProfileItem`).

**T5-4 (P2). Проверка подозреваемых JVM-тестами (поведение не менять без решения, §9).**
Новые тесты (или правки существующих): `SmartNodeVmessOutboundTest` (`toOutboundVmess` →
`settings.security` для URI-vmess и для JSON-outbound с `encryption:"none"`),
`CoreOutboundAllowInsecureTest` (`insecure=true` → `tlsSettings.allowInsecure == false`, `pcs` жив),
`CoreOutboundHysteria2MutationTest` (фиксирует, что `toOutboundHysteria2` мутирует `network`/`alpn`),
`Hysteria2NetworkRoundTripTest` (parse hy2 URI → `JsonUtil.toJson/fromJson` → `network`, ответ на
наблюдение §3.4-3), `SmartPoolDedupTraitKeyTest` (то же для дедупа, §3.3).
Ожидаемый результат: подозреваемые переведены из «гипотез» в «падает/не падает тест».

**T5-5 (P2). Починка `skipBytes` в пробе.**
Файл: `SmartPoolProber.kt:428–430`. Заменить `cin.skipBytes(skipLen + 2)` на `readFully` в `ByteArray`
(`cin.readFully(ByteArray(skipLen + 2))`). Ожидаемый результат: нет ложных TLS/`no_status` от
недопропущенных байтов. Риск: низкий; поведение меняется только в том, что проба стала корректнее.
Тест: fake-SOCKS-сервер, отдающий ответ по 1 байту.

**T5-6 (P2, решение оркестратора). Ключ дедупа с признаками.**
Файл: `smartpool/SmartPoolNodeFilter.kt:42–55` (`extractPhysicalEndpointKey`). Добавить в ключ
`security`, `flow`, `alpn`, `fp`, `obfs`, `obfsPassword` (хэш, не открытым текстом), `xhttpMode`,
`headerType`, `sid`, `spx`, `extra` (хэш). Ожидаемый результат: 234 → 229 (+11 нод, 4,7 % среза),
`cand` вырастет (212 → ~215–223 на срезе отчёта 40), порты до `30000+cand`. Инвариант
`nodes == cand`, `rules = cand + 3` сохраняется. Риск: средний — меняются ожидания тестов
(`SmartPoolNodeFilterTest`, `SmartPoolDeduplicationTest`, `SmartPoolMultiSubTest`,
`SmartPoolNodeFilterTransportDedupTest`) и числа приёмки (порты/`cand`); согласовать с владельцем.

**T5-7 (P2). Тестовый URL в `/sweep` и `/status` + второй URL.**
Файл: `SmartPoolProber.kt:326–360` (`probeLocalSocks` — многоURL-ветка уже есть),
`SmartPoolConstants.kt:22–26`. Ожидаемо: в `SweepResult`/`probe` — `testUrls` (публичные строки,
без секретов) и `failStages` по URL, если URL > 1; второй URL включается только если задано
`customTestUrls` пусто — оставить как есть, но зафиксировать в `probe.testUrls[0]`, чтобы при
разборе было видно, **куда** ходили. Риск: низкий (один публичный URL в JSON).

**T5-8 (P3, вне приложения). Независимая перепроверка «мёртвых» нод.**
Скрипт `tmp-agents/t5-crosscheck.py` (в репозиторий не коммитить, в конце удалить) по свежему срезу
(`tmp-agents/real-sub.b64` пишет `tmp-agents/check_real_sub.py`, только счётчики):
(1) TCP-connect `host:port` напрямую с ПК (таймаут 3 с) — «хост недоступен / порт закрыт / connect ок»;
(2) для `security=tls` — TLS-handshake с нужным SNI (без данных протокола) — «сертификат/ALPN»;
(3) для `security=reality` — только грубая оценка (`ssl`-отпечаток не как uTLS), вывод — «не проверить
этим способом»;
(4) `xray-core` (Go есть: `C:\Program Files\Go\bin\go.exe`, модули через
`HTTPS_PROXY=socks5h://127.0.0.1:4007`): вытащить outbound-конфиг из ссылки (через наш же
`toOutbound*` в JVM-тесте → JSON), запустить `xray run` с локальным socks-инбаундом и проверить
`curl --socks5-hostname` — это «внешний клиент», независимый от нашего ядра.
Ожидаемый результат: таблица «N нод: connect ок/нет, TLS ок/нет, xray ок/нет» пересечённая с нашим
`failStages`. Только на устройстве: реальные пул-порты `127.0.0.1:3000X`, поведение Android-ядра
(`libv2ray.aar`), сетевой путь телефона.

**T5-9 (P3). Одна строка лога со стадиями.**
Файл: `SmartPoolProber.kt:224` (`fullSweep`, строка `📊 [Sweep]`). Дописать в конец
`failStages=…` (top-3) и `byTraitTop=…` (одна корзина), обрезая строку до ~400 символов.
Ничего построчного — 1 строка на обмер.

**Бюджет пробы и sweep не утяжеляются:** классификация только переиспользует уже открытый сокет и
существующие точки выхода; ни одного нового соединения/DNS; `SWEEP_TIMEOUT_MS = 3000`,
`SWEEP_CONCURRENCY = 12`, `INITIAL_SWEEP_TIMEOUT_MS = 2500` (`Prober:45–48`) не меняются; инвариант
`elapsedMs ≤ ceil(N/12) × 3000` (54 000 мс для 212) сохраняется; `probe.failStages` и `byTrait` считаются
по уже собранным данным (`O(N)` по 256 нодам).

---

## §5. Инварианты — что не должно измениться (список для приёмки)

1. **`/status` формат:** ключи верхнего уровня `leader, standbys, stash, cold, recruiter, pool, memory,
   probe[, routing]`; внутри `leader/standbys/stash/cold` — прежний набор полей **и их взаимный
   порядок**; новые поля только в конце (порядок `lastProbeOk` → новые — осознанное изменение,
   фиксируется в отчёте этапа 2). В `probe` — прежние `total, probed, unprobed, alive, dead,
   aliveRatio, byProtocol, byNetwork` с прежними значениями.
2. **Формула `alive`:** `alive = count { probeCount > 0 && lastProbeOk }`, `ratio = round(alive/total*100)/100`
   (`SmartPoolProbeStats.summary/:523`, `ratio`) — не меняется; `unprobed` = `probeCount == 0`.
3. **Правило N1 (отчёт 40):** `latencyMs == -1` только при `probed=false` или `lastProbeOk=false`;
   `latencyMs` у живой ноды не обнуляется неудачным обмером; `failCount` при успехе = 0.
4. **`/sweep`:** HTTP 200 с `{elapsedMs,total,alive,dead,unprobed,aliveRatio,byProtocol,byNetwork,
   deadByProtocol}` (+ новые ключи в конце); при параллельном вызове — HTTP 409 `{"busy":true}`;
   single-flight; `elapsedMs ≤ ceil(N/12) × 3000`; обмер **не** меняет лидера/стендби/ринг.
5. **Политика F4:** выбор лидера/стендби/ротации/кулдаунов, `effectiveRTT` (`Long.MAX_VALUE` при
   `latencyMs <= 0`), `healthScore`, рекрутёр (cutoff-проба не переводит ноду в `lastProbeOk=false` —
   D4-остаток) — не меняются.
6. **Правила роутинга пула:** порядок `socks-10807` (индекс 0) → блоклист → `in-3000X → out-3000X` →
   паки → `PRIVATE_IP_LIST`; при `packs=0` — `rules = cand + 3`; `nodes == cand`; `in-3000X` на
   `30001+i`.
7. **Порты:** `10807` (direct socks), `10808` (диспетчер), `29998` (`/status`, `/sweep`),
   `30001…30000+cand` без пропусков; `10809` нет.
8. **Телеметрия подписки/фильтра:** формат `📋 [Sub] lines=… uri=… parsed=… failed=… schemes=…` и
   `SmartPool: [Filter] invalid=… dedup=…` не меняется (приёмка сверяет строки дословно).
9. **Clean-core:** в изменённых файлах 0 совпадений по `POLICYGROUP|policyGroup|res/layout|BaseActivity|
   V2RayVpnService|V2rayConfigManager|V2RayServiceManager|DIAG` и `\.protect\(`; UI не трогаем; ядро
   (`AndroidLibXrayLite`, `hev-socks5-tunnel`, `libv2ray.aar`) не пересобирается.
10. **Секреты:** в логах и в `/status` — только числа, имена стадий/признаков, публичные URL
    теста-цели и `javaClass.simpleName`; URL подписки, UUID, адреса хостов, токены — никогда.

---

## §6. Риски

- **R1. Ложная классификация.** Стадия описывает **где** упали, а не **почему**: сброс соединения
  ядром и сброс нодой одинаково выглядят как `no_status`; `REP=0x04` может прийти и от ядра (оно не
  смогло подключиться к ноде), и от ноды. Митигация: не называть стадию причиной в отчётах, хранить
  `errorClass` рядом; в отчёте этапа 3 явно писать «стадия = точка отказа».
- **R2. Секреты в `errorClass`/сообщениях.** `message` исключений содержит адреса/порты/имена.
  Митигация: хранить только `simpleName` (`SocketTimeoutException` и т.п.), `message` не логировать.
- **R3. Рост лога.** Только одна строка `📊 [Sweep]` (+≤ 200 символов) на обмер; построчно —
  ничего. `logcat` в прогоне отчёта 46 — 4739 строк за сессию; прирост < 1 %.
- **R4. Размер `/status`.** `cold[]` получает +5 полей (`lastFailStage/lastFailMs/lastFailAt/
  lastSocksRep/lastProbeError`) × 203 ≈ +8–10 КБ; `probe.byTrait` — до 20 корзин × ~80 байт;
  `byProtocolFail` — ≤ 4×10 записей. Если JSON станет > 45 КБ — урезать до 3 полей в `cold[]`.
- **R5. Влияние на `aliveRatio`/балансировщик/рекрутёр.** T5-1…T5-5, T5-7, T5-9 не меняют формулу
  `alive`, `markProbe(rtt)`, `latencyMs`, `failCount` → числа `aliveRatio` не должны сдвинуться
  (ожидание: `alive` в пределах ±2 нод «мигания»). T5-6 (расширенный дедуп) **меняет** `cand` и все
  числа `alive/total` — только отдельным пунктом с обновлением ожиданий.
- **R6. Производительность sweep.** Классификация не добавляет соединений и таймаутов; `arm()` и
  бюджет те же. Ожидание: `elapsedMs` 15–20 с при 212 нодах (как в отчётах 40/44/46), не хуже.
  Проверка: `SmartPoolSweepParallelTest`, `SmartPoolSweepDeadlineTest`, `SmartPoolFullSweepTest`.
- **R7. Память.** +5 полей на `SmartNodeState` (3 × Long/Int + 2 строки из ограниченного набора) →
  < 20 КБ на 256 нод. Нет новых потоков/корутин.
- **R8. Совместимость с существующими проверками.** `SmartPoolStatusProbeSectionTest`,
  `SmartPoolProbeStatsTest`, `SmartPoolFullSweepTest`, `SmartPoolStatusProbeSectionTest` и скрипты
  приёмки читают старые ключи — новые поля не должны менять их значения и типы.
- **R9. Компиляция/тесты.** Изменение `markProbe`/`probeSingleUrl` может задеть 5 мест вызова
  (`Prober:96,190,240,308`, `Recruiter:130`) и тесты, вызывающие `markProbe(-1L)`. Митигация:
  перегрузка `markProbe(rtt: Long)` с прежней сигнатурой и `doProbe(...): Long` без изменений.
- **R10. Независимая перепроверка (T5-8).** Требует внешней сети (с ПК — RU-выход) и Go-модулей;
  не должна попадать в зелёный UNIT-прогон (отдельный скрипт, сетевые тесты — только под
  `RUN_LIVE_TESTS=true`). Секреты: скрипт печатает только счётчики, не адреса.
- **R11. Неверная интерпретация `byNetwork` для hy2** (наблюдение §3.4-3): если hy2-ноды числятся в
  `tcp`, разбивка «tcp» смешивает TCP-транспорты и QUIC. До выяснения в отчёте этапа 3 указывать
  `byProtocol` как основной срез.

---

## §7. План проверки (этап 2)

База на входе (отчёт 46 §3.5, XML `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml`):
**95 наборов / 519 тестов / 0 failures / 0 errors / 1 skipped**; линт **0 errors / 289 warnings**.

Команды (после правок, из `E:\v2rayNG\V2rayNG`, `$env:ANDROID_HOME='E:\Android\Sdk'`):
`.\gradlew.bat :app:testFdroidDebugUnitTest --rerun-tasks --no-build-cache --console=plain`,
`.\gradlew.bat :app:lintFdroidDebug --console=plain`,
`.\gradlew.bat :app:assembleFdroidDebug --console=plain`; числа — только из XML, каталог
`app/build/test-results/testFdroidDebugUnitTest` удалять перед прогоном.

Новые наборы (ожидаемые имена и что проверяют):
- `SmartPoolProbeStageTest` (T5-1, T5-5) — fake-SOCKS-сервер на `ServerSocket(0)` (127.0.0.1):
  (1) полный ответ → `stage=ok, rtt>0`; (2) `REP=0x05` → `stage=socks_connect, socksRep=5`;
  (3) приветствие `05 00` → `stage=socks_greeting`; (4) ответ auth `01 01` → `stage=socks_auth`;
  (5) молчание дольше бюджета → `stage=io|budget`, `rtt=-1`; (6) closed port → `stage=connect`;
  (7) ответ, отдаваемый по 1 байту (проверка `skipBytes`→`readFully`) → `stage=ok`.
- `SmartPoolStatusFailStageTest` (T5-2) — `/status`: `probe.failStages` сумма = `probe.dead`;
  `cold[].lastFailStage` заполнен у `lastProbeOk=false`; **старые ключи и их порядок** проверяются
  (по образцу `SmartPoolStatusProbeSectionTest`); `/sweep` JSON содержит `failStages/byTrait` + старые 9 ключей.
- `SmartPoolProbeTraitBucketsTest` (T5-3) — чистая функция: 5–6 нод с разными `security/obfs/network`
  → корзины считаются; корзины с `total < 3` отсутствуют; `aliveRatio` в корзине = `alive/total`.
- `SmartNodeVmessOutboundTest`, `CoreOutboundAllowInsecureTest`, `CoreOutboundHysteria2MutationTest`,
  `Hysteria2NetworkRoundTripTest` (T5-4) — фиксируют поведение конвертера.
- `SmartPoolDedupTraitKeyTest` (T5-6, если принят) — ноды с одинаковыми proto/host/port/user/sni и
  разными `security`/`flow`/`alpn` → 2 ноды.

Ожидаемые числа после этапа 2: наборов **95 + N**, тестов **519 + M**, failures 0, errors 0,
skipped 1; линт 0 errors (warnings могут вырасти на несколько единиц, не errors);
`assembleFdroidDebug` → `BUILD SUCCESSFUL`.

**Как избежать флаков:** только loopback (`ServerSocket(0)` → эфемерный порт, `Socket`), явные
таймауты (`withTimeout(3000)`/`CountDownLatch` с верхней границей), никакой внешней сети и DNS;
`repeat(3)` вместо `Thread.sleep`-гонок; не полагаться на порядок параллельных проб (использовать
`assertEquals` по множествам/счётчикам); у fake-сервера отдельный поток, закрываемый в `finally`.

---

## §8. Чек-лист этапа 3 (устройство `ca8fcf7`, **в приложении** v2rayNG)

> Требование владельца: реальные прогоны **внутри приложения v2rayNG** (debug `com.v2ray.ang.fdroid`,
> APK **этого этапа** через `adb install -r`), подписка **`import sub`**, проверить, что работает
> **не только лидер**. Пункт, не проверенный на устройстве, — `НЕ ПРОВЕРЕНО`, а не `ПОДТВЕРЖДЕНО`.
> Порог владельца: **80 % принимается**; ниже — **разбор причины, а не только вердикт**.

1. `adb -s ca8fcf7 install -r` APK этапа; свежий `lastUpdateTime`, `versionName=2.3.10`.
2. Статика: UNIT XML → 95+N / 519+M / 0 failures / 0 errors / 1 skipped; линт 0 errors;
   `assembleFdroidDebug` BUILD SUCCESSFUL; clean-core грепы изменённых файлов = 0.
3. В приложении: `import sub`, профиль `Overseas Auto`, VPN поднят; лог старта: `[Filter] invalid=…
   dedup=…`, `raw=… cand=…`, `built multi-inbound config: nodes=…, inbounds=…, outbounds=…, rules=…`,
   `nodes == cand`, `rules = cand + 3` при `packs=0`.
4. `curl http://127.0.0.1:29998/status` → есть новые ключи: `probe.failStages` (сумма == `probe.dead`),
   `probe.byProtocolFail`, `probe.byTrait`, `cold[].lastFailStage/lastFailMs/lastProbeError`; **старые
   ключи и порядок не изменились** (сверить с §3.2); `lastProbeOk` на месте.
5. `GET /sweep` → HTTP 200, `elapsedMs ≤ 54 000` (212 нод; ожидание 15–20 с), в теле `failStages`,
   `byProtocolFail`, `byTrait` + старые 9 ключей; конкурентный второй `/sweep` → 409 `{"busy":true}`
   (t < 0.1 с).
6. **Главный разбор (ответ владельцу):** из `probe.failStages` + `byProtocolFail` + `byTrait` заполнить
   таблицу: стадия → сколько нод; признак → `alive/dead/aliveRatio`. Критерии:
   **PASS** — `aliveRatio ≥ 0.80` **и** стадии распределены так, что доля «наших» стадий
   (`connect`, `socks_greeting`, `socks_auth`) < 2 %; **WARN** — 0.70…0.80 с разбором (какие стадии/признаки
   дали ≥ 50 % `dead`); **FAIL** — < 0.70 **или** есть признак с `aliveRatio < 0.2` при ≥ 0.9 у остальных
   (это наш конвертер/ядро, а не хосты). Ниже 80 % — обязательный разбор по признакам, а не вердикт.
7. **Независимая перепроверка (T5-8):** 20 нод (по 5 из разных стадий/протоколов) прогнать с ПК:
   TCP-connect + TLS-handshake + (где возможно) `xray` outbound; свести: «мёртв и снаружи» (провайдер/сеть
   прогона) vs «только у нас» (наш баг). Таблица только со счётчиками, без адресов.
8. **Подозреваемые:** `byProtocolFail` — есть ли класс с 0 % живых (vmess/`security=method`,
   `insecure=1`, `obfs=salamander`); `byTrait` — `security:tls` vs `reality`, `alpn`, `fp`, `flow`.
   Ожидание по отчётам 40/44/46: hy2 жив (0,68–0,95) — не сломан; xhttp/grpc/ws проседают вместе с
   сетью, а не в 0.
9. **Не регресс:** `10808 socks → 204`, `10807 socks/http → 204`, egress `10808` ≠ домашний IP,
   лидер меняется, стендби 8/8, «не только лидер» (3+ порта `3000X` → 204), LISTEN = `30001…30000+cand`
   + `10807/10808/29998`, `FATAL EXCEPTION`/`EMPTY pool`/`invalid filter regex` — 0, в строке
   `📊 [Sweep]` нет адресов/UUID/URL подписки.
10. **Уборка:** `adb -s ca8fcf7 forward --remove-all`, `reverse --remove-all`, `http.server` остановить,
    временные файлы удалить, `worklog-49.md` удалить, `trace-49.md` и `docs/state/t5.md` оставить,
    приложение оставить установленным, `git status --short` — только отчёт/state/trace.

---

## §9. Открытые вопросы (с рекомендацией)

- **Q1. Порог FAIL.** Рекомендация: `≥ 0.80` — PASS (владелец принял), `0.70…0.80` — WARN с разбором,
  `< 0.70` — FAIL. Владелец сказал «80 % ладно, тоже можно» — значит 0,80 это не FAIL.
- **Q2. Делать ли T5-6 (расширенный ключ дедупа, +11 нод)?** Рекомендация: **да, но отдельным пунктом**
  после T5-1…T5-3, с обновлением ожиданий тестов и чисел приёмки (`cand`/порты); иначе 4,7 % нод
  остаются «невидимыми» и в `aliveRatio` не входят.
- **Q3. Чинить ли `allowInsecure=false`?** Рекомендация: **в T5 не трогать** — это сознательный
  «HotFix» против отказа Xray-ядра; в текущем срезе `insecure=1` = 0; после ротации подписки такие ноды
  будут падать — вынести владельцу отдельным решением (безопасность vs живость).
- **Q4. Чинить ли мутацию hy2 (`network`/`alpn`)?** Рекомендация: **да, минимально** — не мутировать
  `ProfileItem` (локальные копии значений в `populateTransportSettings`/`populateTlsSettings`), плюс
  `Hysteria2NetworkRoundTripTest`; это же может объяснить отсутствие `hysteria` в `byNetwork`.
- **Q5. Сравнимость прогонов 0,87 (FI) vs 0,41 (RU).** Рекомендация: этап 3 обязан фиксировать сеть
  прогона (egress IP/страна через `10807`, как в отчёте 46 §3.2) рядом с числами; `failStages` сделать
  основным ответом — он покажет, одинаковы ли причины в двух сетях. Если у владельца есть возможность
  прогнать в обеих сетях — это лучший контроль.
- **Q6. Тест-цель пробы.** Рекомендация: оставить `gstatic/generate_204` и добавить резервный URL
  только при пустом `customTestUrls` (ветка уже есть), фиксируя в `/status` список использованных
  публичных URL; таймауты/параллельность не менять.
- **Q7. Как отдавать ответ владельцу.** Рекомендация: в отчёте этапа 3 — таблица «признак → alive/
  total» и «стадия → count», одна строка-вывод: «ноды не работают потому что <стадия> у <признак>,
  это <наш баг | сеть прогона | мёртвые хосты>».

---

## §10. Состояние для следующего агента

- **Сделано (этап 1, отчёт 47):** прослежен путь ноды от разбора payload до пробы и `/status` с
  `файл:строка` (§3.1); зафиксирована база `/status` и `SmartNodeState` (§3.2); сняты собственные
  счётчики по `docs/sub-nodes.txt` (234 URI; дедуп 234→218 текущим ключом и 234→229 при расширенном
  ключе; 11 нод теряются как «различающиеся признаками, которых нет в ключе»); разобраны 9 конкретных
  подозреваемых (§3.4) и 12 точек `-1` без классификации (§3.5); предложен план `T5-1…T5-9` (§4) с
  классификацией стадии отказа, признаковыми корзинами, независимой перепроверкой, проверкой
  подозреваемых и без утяжеления sweep; инварианты (§5), риски R1–R11 (§6), план проверки (§7),
  чек-лист этапа 3 (§8), вопросы с рекомендациями (§9).
- **Не сделано (и не могло быть):** код не правился, `gradle`/`lint`/`assemble` не запускались (база
  чисел взята из отчёта 46 §3.5: **95 / 519 / 0 / 0 / 1 skipped**, линт **0 errors / 289 warnings**);
  устройство не трогалось; свежий срез реальной подписки `tmp-agents/check_real_sub.py` **не
  запрашивался** (внешняя сеть) — счётчики сняты по устаревшему дампу `docs/sub-nodes.txt`;
  `docs/sub.md` и `docs/sub-nodes.b64` не читались; `tmp-agents/t5-stats.py` удалён после прогона.
- **Что осталось проверить:** (1) наблюдение §3.4-3 (`byNetwork` без `hysteria`) — JVM-тест
  `Hysteria2NetworkRoundTripTest`; (2) частота ложных отказов из-за `skipBytes` (§3.4-5) — после T5-5
  сравнить `failStages` до/после на устройстве; (3) реальные `failStages` в сети FI и RU — это и есть
  ответ владельцу; (4) независимая перепроверка T5-8 на ПК.
- **Файлы и номера:** этот отчёт — `docs/reports/47-t5-node-liveness-recon.md`; trace —
  `tmp-agents/trace-47.md` (не удалять); state — `docs/state/t5.md`; worklog не создавался.
  **Следующий отчёт этапа 2 — 49** (`48` занят другим агентом, `44/45/46` — U1, не переиспользовать).
  Чужие файлы (`docs/reports/48-*`, `docs/state/t6.md`, `tmp-agents/trace-48.md`) не трогались.
- **HEAD `f257301e`, ветка `clean-core`;** в дереве — только `docs/reports/47-…`, `docs/state/t5.md`
  (и игнорируемый `tmp-agents/trace-47.md`). Коммитов и пушей нет.


