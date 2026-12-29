# RenderCore 0.6.0-dev

## Spatial upscaling and image reconstruction

- Added a GPU fullscreen spatial compositor for the live reduced-resolution world target.
- Added AMD FidelityFX Super Resolution 1 EASU edge-adaptive upscaling.
- Added optional FSR 1 contrast-adaptive sharpening, controlled by the Sharpness setting. The sharpening pass is paired with EASU and is not run alone on other filters.
- Added Nearest, Bicubic (Catmull-Rom), and Lanczos 2 spatial filters for A/B comparison.
- `Auto` selects FSR 1; `Bilinear` keeps the previous Minecraft linear-blit path.
- Added safe OpenGL state capture/restore, intermediate framebuffer validation, and automatic linear fallback if shader compilation or compositing fails.
- Temporal FSR 2/3/4, XeSS and DLSS are not implemented in this milestone; they are intentionally not exposed as working choices.

## Validation status

- Java source structure and resource JSON are checked.
- Shader sources are reviewed as GLSL 3.30/4.20 and loaded/compiled at runtime by the OpenGL driver.
- A full Gradle build and in-game shader compilation have not been run in this environment. Test on a duplicate Prism instance before replacing the known-working RenderCore build.
