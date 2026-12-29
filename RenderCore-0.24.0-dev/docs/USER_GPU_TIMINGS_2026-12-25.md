# User GPU timing observations — 2026-12-25

Test system reported by the runtime log: NVIDIA GeForce GTX 1650, NVIDIA driver 566.14, OpenGL 3.3.0. Output target: 1920x1080. Render Scale: 35% (672x378 source).

Observed per-draw GPU timings while FSR 1 was selected:

| Pass | Observed average range | Approximate cost |
|---|---:|---|
| EASU | 0.396–0.534 ms | reconstruction |
| CAS | 0.171–0.216 ms | sharpening |
| RCAS | 0.178–0.221 ms | sharpening |

These are ranges across the visible five-second log summaries, not a controlled benchmark. Approximate sum of the two serial draw passes is about 0.57–0.75 ms, excluding CPU setup, render-target work and the world render itself. CAS and RCAS have similar measured GPU cost in this test; image quality should decide between them.

No completed Bicubic/Lanczos GPU timing summaries were present in this excerpt, so it does not establish which spatial filter is fastest. FrameLedger varied substantially and included long frame intervals (over one second), so its FPS values cannot be used to rank the upscalers from this run.

The log also showed CAS statistics continuing after the active pipeline changed to RCAS. This was stale rolling data, not evidence that both sharpeners were running in the same frame. 0.8.0-dev resets statistics and advances the query epoch on pipeline changes and target-size changes.

## Next controlled comparison

Use one fixed camera, scene, weather, shader configuration and Render Scale; wait 15 seconds after each change and collect GPU Pass Timing for at least 30 seconds. Toggle timing off/on or change pipeline between runs. Capture Bicubic, Lanczos 2, FSR 1 + CAS, and FSR 1 + RCAS separately. Compare the GPU pass timings first; compare FrameLedger only under the same settled scene.
