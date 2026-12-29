# RenderCore 0.16.2-dev

## Fixed
- Fixed Java compilation ambiguity in both `vkEnumerateDeviceExtensionProperties` calls. LWJGL 3.3.3 exposes overloads taking either `ByteBuffer` or `CharSequence`; the optional layer-name argument is now explicitly cast to `(ByteBuffer) null`.
- No rendering behavior or Vulkan lifecycle behavior was intentionally changed.

## Verification
- Source inspection confirms both ambiguous calls use the explicit overload.
- Archive integrity and source/configuration consistency are checked when packaging.
- Full Gradle compilation and in-game Vulkan initialization still require confirmation on the Windows development machine.


Superseded by 0.16.3-dev: the runtime exposed a packaging issue where the production artifact did not make LWJGL Vulkan visible to the NeoForge mod classloader.
