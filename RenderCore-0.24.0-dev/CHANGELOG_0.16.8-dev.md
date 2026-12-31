# RenderCore 0.16.8-dev

## Fixes
- Fixed HINSTANCE lookup to use the one-argument LWJGL 3.3.3 method `WinBase.GetModuleHandle(ByteBuffer)`. The old two-argument call did not exist in the project's pinned LWJGL version and prevented `compileJava` from completing.
- Updated `RenderCore.VERSION` and `mod_version` to `0.16.8-dev`, keeping the dedicated log header aligned with the artifact version.

## Scope
- Compile fix only. Vulkan instance creation, Win32 surface creation, swapchain presentation, and runtime class loading still require in-game verification.
