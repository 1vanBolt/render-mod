# RenderCore 0.2.0-dev

## UI
- Shortened long option and enum labels to prevent Sodium row overlap.
- Moved detailed explanations into hover tooltips written for non-technical users.
- Separated frame-generation provider from interpolation method.

## Frame-generation core
- Added standalone ARGB frame blending.
- Added motion-vector interpolation using renderer-provided dense motion fields.
- Added experimental CPU block-matching optical-flow estimation.
- Added x2–x6 pipeline for producing intermediate frame buffers.
- Added selectable strategies: frame blending, motion vectors, optical flow.
- Added provider preferences: Auto, RenderCore, FSR 3, XeSS, DLSS, MEASU.
- Added dependency-free smoke tests to the Gradle `check` task.

## Important limitations
- The frame-blending algorithm is CPU-only and not connected to Minecraft's render or presentation pipeline.
- These CPU algorithms are not connected to Minecraft rendering or presentation yet; vendor GPU backends are still absent.
- FSR/XeSS/DLSS/MEASU backends are not integrated.
- The in-game Frame Generation master toggle remains disabled until safe renderer/presentation integration exists.
- Render Scale, sharpness, dynamic resolution, HUD preservation and shadow scheduling remain stored preferences only.
