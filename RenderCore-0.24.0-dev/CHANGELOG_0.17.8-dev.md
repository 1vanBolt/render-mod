# RenderCore 0.17.8-dev

## Fix
- Removed the unsupported `BGFXPlatformData.queue(long)` call. The project is pinned to LWJGL bgfx 3.3.3, and the user's compiler confirmed that this method is not present in that version's generated Java binding.
- Kept the existing explicit Direct3D 12 bgfx initialization path and dependency versions unchanged.

## Verification status
- Source-level patch applied and inspected.
- Gradle build not run in this environment; the user must confirm whether any subsequent compiler errors remain.
