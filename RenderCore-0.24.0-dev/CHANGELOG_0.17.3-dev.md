# RenderCore 0.17.3-dev

- Moved Vulkan acquire/submit/present to a dedicated presentation thread.
- Replaced the 5 ms client-thread acquire timeout with a 100 ms bounded wait on the worker thread.
- Added worker failure propagation and safe shutdown/join before Vulkan teardown.
- Prefer FIFO presentation for the first stable WSI test.
- Preserves the synthetic indexed cube path and existing OpenGL Minecraft fallback.
- Vulkan probe remains enabled by default, including config migration for existing installs.

This is a development source build. Full Gradle compilation and runtime validation remain to be performed on the target NeoForge/Windows setup.
