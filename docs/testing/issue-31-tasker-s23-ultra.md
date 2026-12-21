# Issue 31 Tasker retest: S23 Ultra

## Result

On 2026-12-21, the Play Store-installed Tasker app successfully ran GAMA's
documented `Send Intent` broadcast through `TaskerReceiver` in 20 consecutive
cold-start runs on the S23 Ultra. The test alternated ten OpenGL requests and
ten Vulkan requests. Each run changed `debug.hwui.renderer` to the expected
value and wrote a fresh successful GAMA action-history entry with source
`Tasker`. The isolated WorkManager log contained 20 successful
`TaskerRendererWorker` completions, with no failure or retry entries.

A final cold-start Tasker run switched the device back to OpenGL. The saved
Tasker test task was then restored to request Vulkan.

This verifies the documented manual Tasker task on this S23 Ultra and Android
17 build. It does not prove reliability on every Android device, OEM policy,
Shizuku startup state, or Tasker profile trigger. In particular, the original
Pixel/S25+ failure was not reproduced on this device. The result is strong
device evidence, not proof that the integration works under every possible
condition.

## Test setup

- Device: Samsung SM-S918B (S23 Ultra)
- Android: 17, SDK 37
- GAMA: `com.popovicialinc.gama`, version 1.4, version code 13; workspace debug
  build installed
- Tasker: version 6.7.9, installed by `com.android.vending`
- Shizuku: running and authorized for GAMA
- Tasker setup: usage terms accepted, draw-over permission enabled, and battery
  optimization exemption enabled
- Tasker action: `Send Intent`, target `Broadcast Receiver`, action
  `com.popovicialinc.gama.ACTION_SET_RENDERER`, package
  `com.popovicialinc.gama`, class
  `com.popovicialinc.gama.TaskerReceiver`, and the current GAMA token in the
  `token` extra. The token is omitted from this report.
- GAMA process was killed before each run; the Task was then run from Tasker's
  own Task Edit screen using its Play control. No broadcast was sent directly
  with `adb am broadcast` during the 20-run sequence.

## Evidence collected

Before each Tasker run, the harness read `debug.hwui.renderer` and the current
GAMA action-history timestamp, ran `adb shell am kill
com.popovicialinc.gama`, and confirmed `adb shell pidof
com.popovicialinc.gama` returned no PID. It then tapped Tasker's Play control
with `adb shell input tap 140 3000`.

For each run, the harness waited for both the expected system property and a
new GAMA history entry. It required all of the following:

1. `debug.hwui.renderer` became `opengl` for an OpenGL request or `skiavk` for
   a Vulkan request.
2. `renderer_action_source` was `Tasker`.
3. `renderer_action_renderer` matched the request.
4. `renderer_action_success` was `true`.
5. `renderer_action_time` advanced from the pre-run value.
6. GAMA had no running process immediately before Tasker's Play control.

| Run | Requested | Before | After | Cold start | GAMA history | Result |
| ---: | --- | --- | --- | --- | --- | --- |
| 1 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 2 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 3 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 4 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 5 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 6 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 7 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 8 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 9 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 10 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 11 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 12 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 13 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 14 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 15 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 16 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 17 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 18 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |
| 19 | OpenGL | skiavk | opengl | yes | Tasker / OpenGL / true | pass |
| 20 | Vulkan | opengl | skiavk | yes | Tasker / Vulkan / true | pass |

After clearing logcat immediately before the sequence, ADB reported 20
`WM-WorkerWrapper` lines for `com.popovicialinc.gama.TaskerRendererWorker`:
20 `SUCCESS`, 0 `FAILURE`, and 0 `RETRY`. The separate final OpenGL restoration
run also passed and produced one additional `SUCCESS` entry.

At the end, the Tasker form was checked again: the action, renderer extra,
package, receiver class, and `Broadcast Receiver` target matched the documented
setup. The token field matched GAMA's current token; neither value is printed
here. The saved task was left targeting Vulkan while the device itself was
restored to OpenGL.

Relevant commands used during the repeated run:

```powershell
adb logcat -c
adb shell am kill com.popovicialinc.gama
adb shell pidof com.popovicialinc.gama
adb shell input tap 140 3000
adb shell getprop debug.hwui.renderer
adb shell run-as com.popovicialinc.gama cat shared_prefs/gama_prefs.xml
adb logcat -d -s WM-WorkerWrapper:I
```

The Tasker Play control was tapped only after the GAMA process check returned
no PID. The run harness changed the renderer extra in the actual Tasker action
between iterations and waited for the property and fresh GAMA history entry.

## Code change exercised

[`TaskerRendererWorker.kt`](../../app/src/main/java/com/popovicialinc/gama/TaskerRendererWorker.kt)
now polls for a ready privileged backend, allows Shizuku to settle briefly,
and retries transient backend or renderer failures instead of failing after a
single immediate readiness check.

## Build and checks

- `:app:assembleDebug` — succeeded before installation.
- `git diff --check` — passed after the code change and retest.

## Test-harness note

An initial check stopped as soon as the renderer property changed and briefly
read the previous action-history entry. Follow-up ADB reads showed that the
worker then completed successfully and committed the new history. The final
20-run harness waited for both property readback and the fresh history commit;
all 20 measured runs passed that stronger condition.

GPUWatch's overlay was force-stopped during setup because it obscured Tasker's
controls. GPUWatch was not used as evidence; renderer properties, GAMA history,
and WorkManager logs were used instead.
