# AGENTS.md — repository agent guide

Entry point for every agent working in `MKSO4KA/v2rayNG`. Before a task, read this file, then the
scoped guides below for the paths you are about to touch.

| Path | Guide |
|---|---|
| `V2rayNG/app/src/main/java/com/v2ray/ang/service/AGENTS.md` | service, daemon and service-adjacent code |
| `V2rayNG/app/src/main/java/com/v2ray/ang/ui/AGENTS.md` | all UI code (`ui/**`) |

Precedence: the root guide wins on anything it states; a scoped guide adds rules for its own paths
and wins for its own paths on UI/service architecture. When they disagree about a fact, the root
guide is the corrected one.

`.github/copilot-instructions.md` is only an adapter and points back here — do not duplicate rules
into it.

## What this repository is

Fork of v2rayNG: a V2Ray/Xray client for Android (Kotlin, Gradle, Compose for newer screens).

| Branch | Contents |
|---|---|
| `clean-core` | the working line. SmartPool subsystem (`com.v2ray.ang.smartpool`), rebuilt config core (`com.v2ray.ang.core`), Compose UI packages (`ui/main`, `ui/server`, `ui/settings`, `ui/subscription`, `ui/base`, `ui/compose`), entity DTOs in `dto/entities`. |
| `master` | fork features written against the older layout and not yet ported into `clean-core` (mimicry handler, QS-tile manager, auto groups, nearby sharing, MSYS2 build system). Read it for intent, not as a source of paths. |
| `backup/clean-core-pre-merge` | snapshot of `clean-core` taken before the `master` port started. Never edit, only read. |

Submodules `AndroidLibXrayLite` (Go core, builds `libv2ray.aar`) and `hev-socks5-tunnel` (C tun2socks)
are part of the build; `git submodule update --init --recursive` is required once per checkout.

## How work is organised

Tasks bigger than a single-file edit go through the three-stage pipeline described in
[`docs/WORKFLOW.md`](docs/WORKFLOW.md): **stage 1 recon + plan → stage 2 implementation → stage 3
independent acceptance**, one agent per stage, strictly sequential, with a loop back to stage 1 on
any defect found. The orchestrator does not edit code while a stage is running; it spawns a
self-contained prompt per agent, follows the agent with `background_wait`/`background_output`, and
reads the report itself instead of trusting a summary.

**Waiting for a subagent (owner's rule, mandatory since 2026-12-29):** every spawned subagent
(`spawn_agent`, `background: true` included) is awaited with a `background_wait` loop until the task
finishes (`still running` is normal — call `background_wait` again); only then read the result with
`background_output` and continue. **Never rely on `background_wake`** — it may not arrive (bg_1303
hit the 1 h limit and the wake was never delivered, the session idled for ~5 hours). **Do not end
the turn while a subagent is still running.** After a context compaction this rule is re-read from
`docs/WORKFLOW.md` §4 and here.

Every stage writes `docs/reports/NN-<slug>.md` (Russian, numbered `I1…`, `F1…`, `T1…`, `C1…` items)
and a temporary worklog `tmp-agents/worklog-NN.md` that is deleted before the stage finishes.

Two artifacts are kept alive **while** a stage runs, so any other agent can pick the work up without
waiting for the final report (owner requirement):

- **Trace** — `tmp-agents/trace-NN.md`, one line per step: `- 2026-12-27T14:33:05Z | edit | <file>`.
  UTC timestamp, the kind of step, what exactly. Append after every step and at least once per
  5 minutes while working. **Never delete it**: the orchestrator reads the tail to tell a live agent
  from a stalled one and to see what changed in the last five minutes.
- **Live plan/handoff** — `docs/state/<task>.md` (SP-1: `docs/state/sp1.md`). Read it first, then
  keep your own section updated as you go (`## Этап N (отчёт NN)`: done / in progress / next /
  blockers) — not only at the end.

## Build

Paths of this machine are in `V2rayNG/msys.properties` (`msys.android.home`, `msys.ndk.home`,
`msys.java.bin`) — the top-level Makefile reads them. `local.properties` is kept free of them:
Android lint validates that file and rejects unescaped Windows drive letters. From an MSYS2 shell:

```sh
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make check"     # toolchain report
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make tunnel"    # hev-socks5-tunnel (NDK, C)
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make core"      # libv2ray.aar (gomobile bind, slow)
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make deploy"    # copy artifacts into V2rayNG/app/libs
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make debug FLAVOR=fdroid"
```

The Go core needs module downloads: pass a proxy (this machine: `http://127.0.0.1:4007`-style SOCKS
`HTTPS_PROXY=socks5h://127.0.0.1:4007`) when the network blocks `proxy.golang.org`.

Gradle alone (after `make deploy` has put the AAR and `.so` files into `V2rayNG/app/libs`):

```powershell
$env:ANDROID_HOME = 'E:\Android\Sdk'
cd E:\v2rayNG\V2rayNG
.\gradlew.bat :app:assembleFdroidDebug --console=plain
```

Do not run two Gradle builds in the same checkout at once — they fight over `V2rayNG/app/build`.

## Tests and lint

```powershell
cd E:\v2rayNG\V2rayNG
.\gradlew.bat :app:testFdroidDebugUnitTest --console=plain
.\gradlew.bat :app:lintFdroidDebug --console=plain
```

- Unit tests are JUnit 5 (`useJUnitPlatform()`); suites live in `V2rayNG/app/src/test/java/com/v2ray/ang/**`.
- Test numbers come from the JUnit XML, not from console prose:
  `V2rayNG\app\build\test-results\testFdroidDebugUnitTest\*.xml` — sum `tests`, `failures`, `errors`,
  and count the files (one per suite).
- Gradle reports `UP-TO-DATE`/`FROM-CACHE` and keeps the old numbers unless you pass
  `--rerun-tasks --no-build-cache`.
- Lint is configured in `V2rayNG/app/build.gradle.kts` (`abortOnError = false`, `ExtraTranslation`
  and `MissingTranslation` disabled): a lint run reports, it does not fail the build. Fix what the
  report lists, do not mask it with a baseline.
- UI harness tests (pure Python, no device, fake adb):
  `C:\Python314\python.exe -m unittest discover -s E:\v2rayNG\scripts\ui -p "test_app_ui.py"`
  (or `C:\Python314\python.exe E:\v2rayNG\scripts\ui\test_app_ui.py -v`); expected `Ran 83 tests … OK`.

## Device

`adb` is at `E:\Android\Sdk\platform-tools\adb.exe` (not on PATH by default).

**Taps only inside v2rayNG (T10, owner's rule).** Every tap, swipe and text input on the device goes
through the harness — MCP server `v2rayng_ui` (`v2rayng_ui__app_status`, `focus_app`, `ui_dump`, `tap`,
`swipe`, `input_text`, `key`, `screenshot`) or, when the MCP tools are not visible, the fallback CLI
`C:\Python314\python.exe E:\v2rayNG\scripts\ui\app_ui.py status|focus|dump|tap|swipe|text|key|shot` via
`run_command`. Start with `app_status`: it checks that the device is online, the screen is awake
(`mWakefulness=Awake`), there is no keyguard and the foreground package is exactly
`com.v2ray.ang.fdroid` (any of its activities; the release package `com.v2ray.ang` is forbidden); the
coordinates come from a fresh `uiautomator dump` taken inside the same call, and the guard is repeated
right before `input`. Raw `adb shell input tap X Y`, `input keyevent HOME|RECENTS|POWER`, `am start` of
foreign packages and `monkey` without a package are forbidden; `keyevent 4` on the root screen leaves
the app for the previous one (incidents: `docs/reports/28-…:198`, `docs/reports/46-…:173`). An
`ok:false` from the harness is a stop with a reason (journal: `tmp-agents/ui-harness.log`), not a retry
by hand — bring the app back with `focus_app()` / `app_ui.py focus`. The only allowed foreign start is
`am start -a android.settings.SETTINGS` for the negative test, and nothing is tapped there.

```powershell
& 'E:\Android\Sdk\platform-tools\adb.exe' devices
& 'E:\Android\Sdk\platform-tools\adb.exe' logcat -d -s AndroidRuntime
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make install FLAVOR=fdroid"
C:\msys64\usr\bin\bash.exe -lc "cd /e/v2rayNG && make log"
```

`make install` picks the APK by the device ABI and falls back to `universal`; MIUI/HyperOS needs
the pushed-to-`Download` path it prints. `make log` clears logcat and streams the SmartPool tags.

**Stage 3 acceptance MUST run on the device (owner's rule).** The acceptance agent is obliged to do
real runs on `ca8fcf7` **inside the v2rayNG app** (debug `com.v2ray.ang.fdroid`, re-installed with
`adb install -r` from the APK built at that stage — otherwise acceptance runs on an old build and
proves nothing). Without such a run the acceptance does NOT count. Run everything: nodes (a real
subscription), pool behaviour (hot / warm / standbys / stash / cold, recruiter, balancer, dispatcher
10808, status 29998, ports 30001+). Test on ONE subscription — **`import sub`** (the owner's word
"group" means the subscription, not the `Overseas Auto` auto-group; if a SmartPool pool inside it is
driven by an auto-group, take that into account, but the base subscription for the test is
`import sub` and other groups/subscriptions are not needed). Explicitly rule out the "only one node,
the leader, is reachable" outcome: prove other nodes and pools work too. A checklist item not checked
on the device is `НЕ ПРОВЕРЕНО`, never `ПОДТВЕРЖДЕНО`.

## Rules for agents

- Edit files only with the file-editing tools (`edit`, `apply_patch`, `write`). Never rewrite a
  source file through a PowerShell pipeline (`Get-Content | Set-Content` once glued a Kotlin file
  into one line and cost an hour of recovery).
- Never commit or print secrets: `githubToken`, Gist tokens, subscription URLs, `keys.bin`,
  `*.jks`, `signing.properties`. Redact them in reports (`<redacted:len=N>`).
- PowerShell: do not add `2>&1` to commands (it wraps every error line in an `ErrorRecord` and
  mangles the message); read text with `-Encoding UTF8`; `Get-ChildItem | Select-Object Name`
  sometimes prints nothing — use `ForEach-Object { "$_" }`; `.ps1` files must be UTF-8 **with BOM**.
- A report is not proof. Numbers in a report must be reproducible from the XML, a command output
  quote, or a device log line.
- Unknown or unfinished work goes into the report as `НЕ ПРОВЕРЕНО` with the reason — never as done.
- A stage-3 acceptance without a real device run in the v2rayNG app does not count: the report has
  to show device evidence (logcat, `/status` on 29998, `curl` through 10808/10807, listening sockets,
  screenshots), obtained in the app on the subscription `import sub`, with more than just
  the leader node proven to work.
- Never tap blindly: any `input tap`/`swipe`/`text` goes through the harness (`v2rayng_ui__*` or
  `scripts/ui/app_ui.py`); an `ok:false` from it is a stop with a reason, not a retry by hand.
  `adb shell input tap X Y`, `input keyevent HOME|RECENTS|POWER` and `am start` of foreign packages
  are forbidden (the only exception is `am start -a android.settings.SETTINGS` for the negative test,
  with no taps on that screen).
- Keep `tmp-agents/trace-NN.md` and your section of `docs/state/<task>.md` up to date while you work;
  both outlive the stage. Deleting the trace is a defect, not tidiness.

## Documentation map

| Path | What it is |
|---|---|
| `docs/WORKFLOW.md` | pipeline, orchestrator loop, report/worklog contract, environment traps |
| `docs/HANDOFF.md` | state of the branch at hand-over, what is done and what is next |
| `docs/state/<task>.md` | live plan/handoff of a task in flight — every agent updates its stage section |
| `tmp-agents/trace-NN.md` | timestamped step trace of a running agent; read with `tail` for liveness |
| `docs/reports/NN-*.md` | per-stage reports, numbered in order, never edited afterwards |
| `V2rayNG/app/src/main/java/com/v2ray/ang/{ui,service}/AGENTS.md` | scoped code rules |
