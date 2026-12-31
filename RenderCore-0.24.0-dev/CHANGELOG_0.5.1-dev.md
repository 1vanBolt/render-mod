# RenderCore 0.5.1-dev

## Fixes
- Fixed startup `IllegalClassLoadError` caused by loading `MinecraftMainRenderTargetAccess` from the reserved `dev.rendercore.mixin` package.
- Moved the plain Java accessor bridge to `dev.rendercore.accessor`; the actual `@Mixin` accessor remains in `dev.rendercore.mixin` and implements that bridge.
- Updated `WorldRenderScaler` to cast `Minecraft` to the bridge interface outside the mixin package.

## Notes
- This fixes the reported mixin-package classloading failure. It does not by itself prove in-game rendering compatibility or successful full Gradle compilation.
