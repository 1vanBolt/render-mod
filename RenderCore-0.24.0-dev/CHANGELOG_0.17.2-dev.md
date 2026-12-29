# RenderCore 0.17.2-dev

## Fixes
- Fixed the Vulkan frame-pacing debug log call to pass the required verbosity flag to `RenderCoreLog.debug(String, boolean)`.
- Kept the probe enabled by default for new configs and preserved the existing config migration behavior.
- Synchronized the mod version, Vulkan window title, and Vulkan application/engine version metadata to 0.17.2-dev / 0.17.2.

## Validation
- Source-level audit confirms all `RenderCoreLog.debug` calls provide both required arguments.
- ZIP integrity and source/config consistency checks passed.
- A full Gradle build and in-game Vulkan run have not been performed in this environment.
