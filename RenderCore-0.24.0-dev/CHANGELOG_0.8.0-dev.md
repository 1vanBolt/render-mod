# RenderCore 0.8.0-dev

## GPU timing correctness
- Timing statistics start a fresh epoch when the selected spatial filter/sharpening path or input/output dimensions change.
- Old CAS samples no longer remain in the log after switching to RCAS (and vice versa).
- Timing summaries include the active pipeline signature for repeatable A/B testing.

## Settings UI
- Shortened sharpening labels and values to prevent row text overlap (`Sharpening` / `CAS` / `RCAS`; Russian `Режим резкости` / `CAS` / `RCAS`).
- Disabled preset, temporal-upscaler, frame-generation and shadow-scheduler settings that only stored preferences or had no live renderer integration.
- Added a disabled temporal-provider selector showing FSR 2.3.4, FSR 3.1.6 and FSR Upscaling 4.1.2 as planned/locked backends.
- Tooltips state why the temporal backend is locked.

## Temporal upscaling direction
- The current spatial OpenGL 3.3 path remains unchanged and is the only selectable live upscaler.
- No FSR 2/3/4 temporal image reconstruction is claimed in this build.
- Actual FSR 2.3/3.1 integration requires current color, depth, jitter, per-pixel motion vectors and valid history. FSR 3.1 upscaling is the recommended first temporal target; frame generation remains a separate later phase.
- The current NVIDIA GTX 1650 / OpenGL 3.3 setup cannot use AMD's official DX12/Vulkan SDK backend directly; a separate GL-compatible implementation/port is required.
