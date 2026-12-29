# RenderCore 0.23.1-dev - Temporal GL error isolation

## Fixed / diagnostics

- Preserve the queried source depth texture's unsized `GL_DEPTH_COMPONENT` internal format rather than silently coercing it to `GL_DEPTH_COMPONENT24`.
- Use `GL_FLOAT` when allocating history textures with unsized depth format.
- Check OpenGL errors immediately after temporal history FBO setup and color/depth blit.
- Add separate error boundaries for camera motion vectors, experimental optical flow, temporal composite, GPU timer-query completion and GL state restoration.
- Log and clear pre-existing GL errors at temporal stage boundaries so a sticky error is not automatically blamed on the later fullscreen composite.

## Verification

- Source inspection and patch applied against the archived `0.23.0-dev` source tree.
- All main/test Java files passed JDK 21 parser validation (`PARSE_OK`); this validates syntax, not dependency type resolution.
- Unified provider catalog smoke test passed (`backends=3`, `upscalers=7`, `sharpeners=2`, `framegen=3`, `shadows=1`).
- Full Gradle build and in-game validation are not yet confirmed for this patch.


### APIRender source analysis (2026-12-28)

- Added `docs/APIRENDER_PORT_MAP.md` with the Java class migration map, early LWJGL bootstrap constraints, world-render overlap risks, licensing notes and phased integration plan.
- Confirmed the supplied APIRender source archive contains Java sources and native DLLs, but not the native DX12/Vulkan/DX11 engine source or native build project.
- Updated the unified architecture roadmap: Java-side integration can proceed; native engine modification remains blocked on source/build access or an author-supported integration package.
