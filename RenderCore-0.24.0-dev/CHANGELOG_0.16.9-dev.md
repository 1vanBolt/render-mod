# RenderCore 0.16.9-dev

## Fixes
- Fixed Vulkan initialization exhausting the LWJGL `MemoryStack` while enumerating devices and creating the swapchain/render resources.
- Split initialization into separate stack scopes for instance creation, Win32 surface creation, physical-device enumeration, logical-device creation, swapchain creation, render-pass creation, command resources and synchronization objects.
- Added nested per-adapter and per-queue-family stack scopes so temporary Vulkan structs are reclaimed before the next adapter is inspected.
- Kept the Vulkan extension-property query in its own stack scope, preventing repeated adapter enumeration from accumulating native stack allocations.
- Added Vulkan initialization phase logs to identify the exact stage of any subsequent driver/backend failure.
- Updated `RenderCore.VERSION`, Gradle artifact version and probe window title to `0.16.9-dev`.

## Runtime status
- Source-level fix only. Full Gradle build and in-game Vulkan instance/surface/swapchain startup must still be confirmed on the Windows test machine.
