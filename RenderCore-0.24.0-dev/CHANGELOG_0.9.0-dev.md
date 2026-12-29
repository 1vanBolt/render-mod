# RenderCore 0.9.0-dev

## Temporal input acquisition and FG capability groundwork

- Added `TemporalFrameTracker` with defensive copies of the event's full model-view/projection matrices, camera pose, dimension, render target size and frame timing. It invalidates metadata history on resize, dimension changes, frame gaps and camera cuts/teleports.
- Added `TemporalInputMonitor` at `RenderLevelStageEvent.Stage.AFTER_LEVEL`; observes the current world color/depth texture handles and reports which temporal inputs are still missing.
- Added opt-in `TemporalColorHistory`: two GPU textures and framebuffer objects are used in a ping-pong layout. Each completed world color target is blitted into the next history slot; the API exposes the previous-frame texture before the new copy. No GPU readback to CPU memory.
- Added `HistoryCopy` to the optional non-blocking OpenGL GPU pass timer.
- Added Frame Generation capability diagnostics for AMD FSR SR/FG, NVIDIA DLSS SR/FG/MFG, and Intel XeSS-FG. These are hardware/API reports only; SDK runtimes are not initialized.
- Added Temporal Input Monitor, Capture Color History (experimental), and Frame Gen Readiness Monitor controls. The color-history capture is off by default.
- Added dependency-free smoke tests for temporal metadata invalidation and GPU/API capability gating. `System.nanoTime()` is treated as an arbitrary-origin monotonic clock, so a negative initial timestamp is valid as long as subsequent samples increase.

## Still not implemented

- FSR 2.3.4 / FSR 3.1.6 temporal resolve is not connected. The history texture is captured and retained, but is not sampled by a reconstruction shader.
- No depth normalization/export, camera jitter injection/export, camera reprojection field, per-object motion vectors or reactive/transparency mask.
- No generated-frame composition, swapchain/present hook or live frame pacing. Existing CPU frame-interpolation algorithms remain offline prototypes.
- No AMD FidelityFX SDK, NVIDIA Streamline/DLSS or Intel XeSS SDK is integrated.

## Validation status

- Pure Java temporal tracker and capability-report smoke tests pass.
- Temporal tracker, capability report, OpenGL color-history resource code, monitor, configuration and GPU timer Java sources compile against local Minecraft/NeoForge/LWJGL API stubs.
- JSON language files parse and source archive integrity is checked.
- Full Gradle build, runtime GL behavior on NVIDIA 566.14, shaderpack interaction and in-game color-history validity remain unverified; install only into a duplicate Prism instance.
