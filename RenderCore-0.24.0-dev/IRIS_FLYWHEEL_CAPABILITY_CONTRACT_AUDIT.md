# Iris / Flywheel Capability Contract Audit

**Scope:** RenderCore 0.25 development baseline; Minecraft 1.21.1 / NeoForge 21.1.x; Iris 1.8.14 beta; Sodium 0.8.15; Flywheel 1.0.7-48; Create/Sable/Colorwheel. Documentation-only architecture audit. No runtime code, user configuration, or installed mods are changed.

## Executive finding

RenderCore currently exposes a single boolean, `RendererBackendProvider.supportsShaderPacks()`, and its built-in OpenGL provider returns true. This is a coarse statement about the backend's ability to coexist with shader packs. It does not prove that RenderCore integrates Flywheel's shader compilation, mesh/vertex formats, Iris pipeline lifecycle, shadow passes, or any particular shader pack.

The existing provider catalog is explicitly metadata-only. `RenderCoreIntegration.registerProviders()` registers providers but exposes no lifecycle for shader reload, Iris pipeline creation/destruction, Flywheel program reload, shadow rendering, or moving/sub-level geometry. Consequently, the current SPI is not yet a runtime contract for an Iris-aware Flywheel backend.

This is not necessarily a defect in the ordinary OpenGL provider: Iris owns shaderpack rendering in the existing game pipeline. It becomes a correctness problem only if the generic boolean is interpreted as evidence that RenderCore's optional integrations or third-party moving geometry are shader-aware.

## RenderCore source inspected

Baseline: `rendercore-0.25.0-dev`, commit `258af47b84d940a1df73d96156565fefeedcbfb9`.

Relevant files:
- `src/main/java/dev/rendercore/engine/RendererBackendProvider.java`
- `src/main/java/dev/rendercore/engine/RenderCoreIntegration.java`
- `src/main/java/dev/rendercore/engine/RenderCoreProviderCatalog.java`
- `src/main/java/dev/rendercore/engine/ProviderRegistry.java`
- `src/main/java/dev/rendercore/RenderCore.java`
- `src/main/java/dev/rendercore/client/RenderCoreClientEvents.java`
- `src/test/java/dev/rendercore/engine/UnifiedProviderCatalogSmokeTest.java`

Observed behavior:
1. `OpenGlBackend.supportsShaderPacks()` returns true.
2. `RenderCoreProviderCatalog` documents that third-party renderer mods remain external owners until they expose a supported integration API; the catalog does not initialize their native backends.
3. `RenderCore.registerIntegration()` invokes only `integration.registerProviders(providers())`.
4. The integration interface prohibits taking over another backend's device and off-thread GL calls, but has no shaderpack/Flywheel lifecycle callbacks.
5. The client event bridge currently registers frame-pre, GUI-post and world render-stage diagnostics; it is not an Iris/Flywheel integration bridge.
6. Existing provider smoke tests validate metadata and fail-closed provider selection, not shaderpack lifecycle or moving-geometry rendering.

## Why the single boolean is insufficient

These are distinct claims and should not be collapsed:

| Capability | What it actually means | Evidence needed |
|---|---|---|
| Shaderpack coexistence | RenderCore's normal OpenGL work can run while Iris owns the shaderpack | Runtime test of target/framebuffer/state ownership |
| Iris target awareness | RenderCore reads/writes the correct Iris-owned render targets and restores state | Exact target identity, resize/reload and state-restoration tests |
| Iris pipeline lifecycle | Integration responds safely to pipeline creation, reload, destruction and dimension changes | Version-gated lifecycle hooks and resource cleanup tests |
| Flywheel shader adaptation | Flywheel material programs are compiled/adapted for the active Iris pack | Program compiler hook, source transformation and shader compile evidence |
| Flywheel vertex/mesh compatibility | Required Iris/Flywheel vertex attributes and metadata survive mesh upload/draw | Exact ABI gate plus vertex-format and runtime data tests |
| Shadow-pass integration | Flywheel moving geometry participates in the correct shaderpack shadow path | Shadow pipeline hooks and in-game caster tests |
| Moving/sub-level compatibility | Sable/Create moving visuals render with correct targets, transforms, depth and blend state | Explicit sub-level/moving-object test scenes |
| Shaderpack-specific qualification | A named pack/version passes the supported scenes | Exact pack archive + exact runtime stack test |

A provider can truthfully support the first row while the remaining rows are unimplemented.

## Upstream architecture evidence

### Vanilla Flywheel behavior

In Flywheel's 1.21.1 development source, native instancing and indirect backends include a support predicate that rejects the built-in backend while a shader pack is active. This explains the observed vanilla fallback to `flywheel:off` when no shader-aware alternate backend is registered. It is not, by itself, proof of a crash or a RenderCore defect.

### Colorwheel

Colorwheel demonstrates the additional work required for a shader-aware alternate backend:
- custom backend registration and priority/capability selection;
- Flywheel shader source composition and program compilation;
- Iris shader source adaptation;
- mesh/vertex compatibility hooks;
- normal and shadow pass handling;
- explicit fallback mode for packs without Colorwheel's own shader extension;
- additional SSBO capability checks for the indirect path.

Its fallback mode is not equivalent to native pack support. The separate MakeUp fallback audit records the evidence and limitations.

### Iris Flywheel Compat

IrisFLW also hooks Flywheel program reload/compilation, mesh and vertex handling, Iris pipeline/program classes, shadow rendering, and Create-specific paths. Its strict Mixin requirements and internal API assumptions illustrate why a handful of generic callbacks or a boolean cannot safely represent this integration.

Neither upstream implementation should be copied blindly or treated as a stable public API. Both are architectural references with version-specific internal coupling.

## Proposed RenderCore contract shape

Do not replace the current boolean immediately without a compatibility/migration plan. Introduce a richer capability report alongside it, and keep it observational until an actual bridge is implemented.

Suggested immutable report dimensions:

- `shaderPackState`: NONE / ACTIVE / UNKNOWN
- `shaderPackSupportLevel`: COEXISTENCE_ONLY / FALLBACK_ADAPTED / NATIVE_EXTENSION / UNSUPPORTED / UNKNOWN
- `irisLifecycleState`: NOT_PRESENT / DETECTED_ONLY / HOOKED / FAILED
- `flywheelAbiState`: NOT_PRESENT / VERSION_SUPPORTED / ABI_VERIFIED / REJECTED / UNKNOWN
- `flywheelShaderState`: NOT_PRESENT / DEFAULT_ONLY / ADAPTED / COMPILE_FAILED / UNKNOWN
- `meshFormatState`: NOT_REQUIRED / VERIFIED / REJECTED / UNKNOWN
- `shadowIntegrationState`: NOT_REQUIRED / VERIFIED / UNAVAILABLE / FAILED / UNKNOWN
- `movingGeometryState`: NOT_REQUIRED / VERIFIED / UNVERIFIED / FAILED
- `selectedBackendId` and `fallbackReason`
- exact mod IDs/versions and owning mod-file IDs already available through runtime provenance diagnostics
- shaderpack identifier/version when Iris exposes it safely

These values must be evidence-backed. Do not infer VERIFIED from mod presence, dependency ranges, a provider's advertised boolean, or successful startup alone.

### Lifecycle responsibilities for a future bridge

A future optional module needs explicit, version-gated responsibilities for:
1. Detecting exact Iris, Sodium, Flywheel, Create, Sable and relevant addon versions/owning files.
2. Verifying target class/method descriptors and expected transformed bytecode before enabling internal hooks.
3. Observing Iris pipeline creation, reload, destruction and dimension transitions.
4. Observing Flywheel shader/program reload and backend selection.
5. Adapting required shader sources, material variants and vertex attributes without corrupting the pack's own programs.
6. Preserving framebuffer, viewport, matrices, depth/stencil, blend, cull, shader, texture and sampler state around RenderCore/Sable callbacks.
7. Participating in both world and shadow passes where required.
8. Logging the selected mode and a precise rejection/fallback reason.
9. Releasing every bridge-owned GL resource on reload, world unload and client shutdown.

Do not run GL operations from mod discovery or arbitrary registration callbacks. All GL work must execute on the render thread with the relevant context current.

## Fail-closed state machine

Suggested decision sequence:

1. No Iris shaderpack active: use the ordinary OpenGL/Flywheel path; no Iris bridge required.
2. Iris active, no Flywheel integration requested: coexistence only. Do not claim moving-geometry shader adaptation.
3. Iris and Flywheel detected: verify exact versions, ABI descriptors and hook targets.
4. ABI gate fails: keep RenderCore's ordinary OpenGL path and leave Flywheel's own fallback behavior intact; log the exact failed gate.
5. ABI gate passes: compile a minimal probe program and verify expected attributes/outputs before registering a shader-aware backend.
6. Native shader extension available: native-extension mode.
7. No native extension, but explicitly supported fallback translation succeeds: fallback-adapted mode with a warning.
8. Shader compilation, mesh format, target, or lifecycle validation fails: reject the bridge and restore the previous backend/target state.
9. A backend is not eligible until all required gates for that mode pass. Never leave a half-registered backend active after a failed reload.

The bridge must not change RenderCore's ordinary OpenGL presentation, native-resolution GUI, FancyMenu, JEI, HUD or input path when rejected.

## Required test gates

| Gate | Automated/source-level check | Runtime check |
|---|---|---|
| Version/ABI | Exact descriptors, owners, method visibility and Mixin target resolution | Startup logs identify selected adapter |
| Iris lifecycle | Hook target and descriptor tests | Shader reload, dimension transition, resource reload |
| Program adaptation | Deterministic source transform tests and compile fixtures | Active MakeUp shader compile and world draw |
| Vertex/mesh | Format/layout assertions, metadata mapping tests | Static and moving Create/Sable geometry |
| Shadow | Shadow variant/source generation tests | Moving caster and shadow-map update |
| State restoration | Scoped state contract tests | Compare GL state before/after callback |
| Fallback | Injected failures at each gate | No crash, no blank frame, vanilla Flywheel fallback |
| UI isolation | Existing overlay/input smoke tests | FancyMenu/JEI focus, overlays, mouse and keyboard |

A passing source audit or smoke test is not a substitute for in-game qualification.

## Recommended next implementation slice

The next safe code slice should not attempt to implement Colorwheel's full renderer. First add a diagnostic-only capability report and a pure-Java fail-closed decision resolver with tests. It should report COEXISTENCE_ONLY for the current built-in OpenGL provider while Iris/Flywheel bridge support is not verified. Only after that report is stable should a separate version-gated bridge module add lifecycle and shader hooks.

This keeps the ordinary OpenGL renderer stable and makes unsupported combinations visible without introducing fragile mixins prematurely.

## Evidence limitations

- This audit uses the current RenderCore branch source and upstream project source, not a runtime test of the user's installation.
- The exact Flywheel 1.0.7-48 binary has not yet been bytecode-inspected; the separate ABI audit records that unresolved question.
- Iris 1.8.14 beta, Sodium 0.8.15, Flywheel 1.0.7-48, Colorwheel, MakeUp, Veil, Sable, DH and Create/Aeronautics must be tested together before any target-stack support claim.
- The report does not claim that Colorwheel or IrisFLW is installed in the user's instance.
