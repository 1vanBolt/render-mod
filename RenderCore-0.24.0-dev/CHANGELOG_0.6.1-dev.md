# RenderCore 0.6.1-dev

## Sharpening pipeline improvements

- Decoupled sharpening from spatial reconstruction with `Auto`, `Off`, `CAS adaptive`, and `FSR1 RCAS` modes.
- `Auto` preserves the 0.6.0 behavior: FSR 1 uses RCAS; other filters remain unsharpened.
- Added an AMD FidelityFX CAS five-tap sharpen-only fragment pass, adapted from the official AMD reference, that can follow Bilinear, Nearest, Bicubic, Lanczos 2, or FSR 1.
- Added a separate RCAS noise-suppression control while retaining the previous 0.6.0 output at 100%.
- Added an explicit Bilinear compositor path when CAS/RCAS is enabled, while keeping Minecraft's native linear blit as the unsharpened baseline.
- Preserved native HUD composition, scaled world target, and safe linear fallback.

## Known limits

- CAS is spatial sharpening only; it does not reconstruct missing geometry or replace temporal AA.
- The CAS pass uses the five-tap sharpen-only path, not CAS's optional scaling kernel. Upscaling remains the selected reconstruction filter.
- GPU timing is not yet instrumented; FrameLedger still measures total frame intervals, not isolated GPU pass cost.
- Full Gradle build and in-game validation on NVIDIA GTX 1650 remain to be tested.
