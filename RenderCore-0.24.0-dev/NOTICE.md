# Third-party notices and provenance

- Sodium Config API: compile-time API dependency, not copied or shaded. Copyright and license remain with CaffeineMC/Sodium. Source tag: `mc1.21.1-0.8.15`.
- Vira: design/behavior reference. Vira's public CurseForge listing identifies MIT licensing. No Vira source code is included in this foundation archive. If Vira code is ported later, copy its exact MIT notice and retain attribution.
- RenderScale: the scoped main-render-target swap and filtered blit approach in `WorldRenderScaler` is adapted from the MIT-licensed RenderScale project by Zolo101. Source: https://github.com/Zolo101/RenderScale (1.21.1 support). The RenderCore implementation has been adapted to its own configuration, diagnostics and failure handling. See `THIRD_PARTY_LICENSES/RenderScale-MIT.txt`.
- GGTU: feature/behavior reference only. The public project is marked ARR (All Rights Reserved). No GGTU source or binary is included. Do not copy its implementation into RenderCore without explicit permission from the author.
- AMD FSR, Intel XeSS and NVIDIA DLSS/Streamline: future optional integrations only. No vendor SDK code or binaries are included.


## AMD FidelityFX Super Resolution 1

RenderCore includes a GLSL adaptation of the AMD FSR 1 EASU spatial upscaling and RCAS sharpening algorithms. The applicable MIT license is included at `THIRD_PARTY_LICENSES/AMD-FSR1-MIT.txt`.

## AMD FidelityFX Contrast Adaptive Sharpening

RenderCore includes a GLSL fragment adaptation of the five-tap sharpen-only CAS path from AMD's FidelityFX-CAS reference implementation. The input/output transform uses AMD's documented gamma-2.0 approximation for UNORM images. The applicable MIT license is included at `THIRD_PARTY_LICENSES/AMD-FidelityFX-CAS-MIT.txt`. Upstream source: https://github.com/GPUOpen-Effects/FidelityFX-CAS.
- APIRender: its current CurseForge project page identifies the project as LGPL-3.0-only. This milestone contains no APIRender source, classes, shaders or native binaries. APIRender is only represented by an external-provider descriptor. Project page: https://www.curseforge.com/minecraft/mc-mods/apirender.
- GGTU: the distinct 1.21.1 NeoForge release is marked ARR on Modrinth. This milestone contains no GGTU source or binary. Project/version: https://modrinth.com/mod/ggtu/version/1.2.5+mc1.21.1. The source link currently points to a separate NeoGGTU 26.3 codebase licensed GPL-3.0; that license is not assumed to cover the 1.21.1 ARR artifact.
