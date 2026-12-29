# RenderCore 0.15.0-dev

## First selectable temporal reconstruction path

- Exposes `RenderCore Camera Reprojection` as the first available temporal method in Sodium settings.
- Selecting it enables the existing camera-reprojection pass; selecting `Not Connected` disables it. If Render Scale is still 100%, selection automatically sets it to 75%.
- Removes unavailable FSR 2/3/FSR Upscaling 4 ML entries from the selectable provider list rather than presenting them as options.
- Migrates existing 0.13/0.14 configs that enabled the old `temporalReconstructionEnabled` checkbox to the new provider selection.
- Keeps experimental Optical Flow off by default; the default temporal path uses camera reprojection + depth rejection + neighborhood clamp + stability guard.
- Validates the native output framebuffer before compositing, explicitly selects its color attachment, and treats GL draw errors as a failed resolve so the existing spatial upscaler fallback runs.
- Adds a final direct GPU framebuffer blit fallback to the actual Minecraft main target (linear color + nearest depth, with optional compatible stencil), avoiding a potentially wrong `blitToScreen()` destination.
- Updates RU/EN tooltips to state scope and limitations: static geometry only; no native moving-object vectors; possible ghosting; not AMD FSR 2/3.

## Verification

- Actual config + enum sources compiled with JDK 21 against a minimal logger stub; provider selection, 75% auto-scale and 0.14 config migration smoke tests passed.
- RU/EN localization JSON parsed successfully with required-key and duplicate-key validation.
- Full Gradle build and Minecraft/NVIDIA runtime validation were not possible here: Gradle is not installed and the environment cannot resolve external hosts to download it.
- The build must be run with JDK 21 on the user's Windows environment; runtime quality still needs in-game A/B testing.
