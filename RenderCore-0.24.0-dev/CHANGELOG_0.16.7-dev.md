# RenderCore 0.16.7-dev

## Fixed
- Corrected the dedicated logger version string from the stale 0.16.5-dev value to 0.16.7-dev.
- Removed the problematic `GLFWVulkan.glfwCreateWindowSurface` call, which resolves a `VkInstance` method parameter from GLFW's bootstrap module and failed across NeoForge 1.21.1 classloader layers.
- Added a direct Windows Vulkan WSI path using `GLFWNativeWin32.glfwGetWin32Window`, `WinBase.GetModuleHandle`, and `KHRWin32Surface.vkCreateWin32SurfaceKHR`.
- Replaced GLFW's Vulkan extension helper with explicit availability checks for `VK_KHR_surface` and `VK_KHR_win32_surface`.
- Added an early diagnostic confirming whether `VkInstance` is visible to RenderCore's classloader.

## Still experimental
- The native Vulkan window remains a standalone clear-pass probe. It does not render Minecraft geometry or take over the game's visible window.
- No hot-switch, OpenGL window hiding, render-data bridge, or frame generation integration yet.

## Verification status
- Source and API usage statically reviewed against LWJGL Vulkan/Win32 bindings.
- ZIP integrity and config/resource structure checked.
- Full Gradle build and Minecraft runtime on Windows not performed in this environment.
