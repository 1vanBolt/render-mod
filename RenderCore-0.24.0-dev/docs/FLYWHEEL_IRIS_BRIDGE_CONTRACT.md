# Flywheel–Iris Bridge Contract (RenderCore 0.26)

Status: design specification only. No Flywheel or Iris runtime hooks are implemented by this document.

## Purpose

Define the minimum safe contract for an optional RenderCore integration that lets Flywheel-backed moving geometry render inside an Iris shader-pack pipeline. The bridge must not replace Flywheel's engine or RenderCore's ordinary OpenGL path. It must fail closed: if any required ABI, shader, vertex-layout, pass-lifecycle, or GL capability check fails, the bridge must not register an active backend and must leave the upstream Flywheel fallback behavior intact.

This is a compatibility design, not a claim that the user's current modpack is already supported.

## Evidence and version confidence

| Component | Target observed in user's environment / milestone | Evidence status | Required gate |
|---|---|---|---|
| Minecraft | 1.21.1 | Target fixed | Exact game mappings at compile time |
| NeoForge | 21.1.265 | Target fixed | Exact loader/API build |
| Java | 21 | Target fixed | Runtime/build target 21 |
| Sodium | 0.8.15 | Target fixed | Verify active renderer hooks and target ownership |
| Iris | 1.8.14 beta | User target; bridge source baselines are older | Exact Iris ABI and pipeline lifecycle audit |
| Shader pack | MakeUp | User target; not explicitly confirmed in upstream IrisFLW/Colorwheel tested lists | Dedicated shader-pack qualification; no inferred support |
| Flywheel | NTM embeds 1.0.7-48; Create may supply another copy/version | Runtime provenance partly observed; exact source/binary equivalence unresolved | Resolve one effective Flywheel class origin and verify ABI fingerprints |
| IrisFLW | 1.21.1 NeoForge branch compiled against Flywheel 1.0.6; runtime metadata permits >=1.0.6 | Source inspected; 1.0.7-48 compatibility unverified | Treat as reference only, not a compatibility guarantee |
| Colorwheel | 1.3.3 for 1.21.1 NeoForge; source branch 1.21.1/dev | Architecture inspected; MakeUp support unproven | Capability and shader-pack gates below |

### Important source-derived facts

- Flywheel's built-in instancing and indirect backends report unsupported while a shader pack is active. Their support predicates include `!ShadersModHelper.isShaderPackInUse()`.
- Flywheel instancing requires OpenGL 3.3 or `ARB_shader_bit_encoding` according to the inspected `GlCompat` implementation.
- Flywheel indirect rendering requires OpenGL 4.6 or its full required extension set; GPU model alone is not proof.
- IrisFLW registers a shader-aware instancing backend and adapts shader compilation, mesh/vertex formats, shadow rendering, and Create integration. It is not merely a backend registration hook.
- Colorwheel's indirect backend is a substantially deeper path: GPU transforms, compute culling, depth pyramid, indirect command generation, and separate shadow handling. It also reserves ten SSBO binding points in the inspected implementation.
- The inspected source branches are not byte-for-byte proof of the exact Flywheel 1.0.7-48 and Iris 1.8.14 beta binaries. Runtime ABI compatibility remains unverified.

### Iris bridge baseline gap — explicit gate

The inspected IrisFLW NeoForge branch and Colorwheel 1.21.1 branch both declare Iris 1.8.8 and Sodium 0.6.13 in their build configuration. The target environment uses Iris 1.8.14-beta.1 and Sodium 0.8.15. Iris' 1.8.14-beta.1 release notes explicitly state that the release updates to Sodium 0.8.

This is a meaningful integration-baseline gap, not evidence that the APIs definitely broke. It means:
1. Do not treat successful compilation against Iris 1.8.8 / Sodium 0.6.13 as proof of compatibility with the target stack.
2. Re-audit exact Iris pipeline classes, constructors, accessors, lifecycle methods, shader-program creation and shadow hooks against Iris 1.8.14-beta.1.
3. Re-check Sodium-owned renderer hooks and class origins against Sodium 0.8.15.
4. Keep every Iris-dependent mixin/version adapter disabled until its exact target descriptors and injection points pass validation.
5. The Colorwheel/IrisFLW implementations remain architectural references only; no direct binary compatibility claim is made.

## Non-negotiable invariants

1. Ordinary RenderCore OpenGL rendering works when Iris is absent.
2. With Iris present but the bridge unavailable, RenderCore must not seize Iris/Flywheel shader ownership.
3. No backend becomes selectable until every required adapter reports ready.
4. Any bridge failure returns control to the existing Flywheel backend manager/fallback; never leave a partially registered backend.
5. The bridge does not call GL from watchdog/background threads. All GL work stays on the owning render context/thread.
6. No global shader-pack assumptions: MakeUp, other shader packs, shader reloads, and no-shader mode are distinct states.
7. RenderCore must not assume it owns Iris, Sodium, Flywheel, DH, or mod-issued GL state.
8. UI remains native-resolution and outside the bridge: FancyMenu screens, overlays, JEI screens/search, keyboard focus, mouse capture and input routing must remain unchanged.
9. Do not copy upstream source until its license and notice obligations are reviewed. Reimplement against documented contracts where possible.
10. No forced mod removal, config edits, or silent changes to user's installed versions.

## Bridge lifecycle

The bridge uses a one-way readiness progression. A stage may only advance after its complete validation succeeds.

| State | Required work | Failure behavior |
|---|---|---|
| ABSENT | Iris/Flywheel presence discovery without eager class loading | Keep normal OpenGL path |
| DISCOVERED | Identify exact mod versions, class origins, loader, and effective Flywheel implementation | Mark integration unavailable; log reason |
| ABI_VALIDATED | Validate expected classes, methods, descriptors, accessors, mappings, and version fingerprint | Do not apply optional mixins / do not register backend |
| GL_VALIDATED | Query context version, extensions, limits, formats, and required SSBO binding capacity on render thread | Select only a backend whose requirements pass |
| PIPELINE_READY | Bind to a known Iris pipeline generation and shader-pack identity; confirm required programs and pass callbacks exist | Wait for reload or disable bridge |
| MESH_READY | Confirm vertex layout, material metadata, light/overlay fields, and mesh upload compatibility | Do not submit Flywheel geometry through bridge |
| REGISTERED | Register a backend only after all previous gates pass | Remove/disable registration before returning |
| ACTIVE | Render supported world and shadow passes with per-pass ownership | On any unrecoverable error, stop bridge submissions and fall back safely |
| STOPPING | Stop submissions, detach listeners/hooks, release bridge-owned GL resources on render thread | Defer GL deletion if context is unavailable; never issue GL from shutdown hook |
| STOPPED | No callbacks, backend registrations, or owned live GL resources remain | Safe to reinitialize after a fresh resource/pipeline lifecycle |

A resource reload or Iris pipeline replacement invalidates PIPELINE_READY and all later states. Re-enter at PIPELINE_READY only after revalidating the new pipeline generation. A Flywheel class-origin/version change requires returning to DISCOVERED and repeating ABI validation.

## Adapter boundaries

### 1. Flywheel ABI adapter

Responsibilities:
- Resolve the effective Flywheel mod and classloader origin.
- Verify exact runtime version and a small set of required class/method/field descriptors.
- Isolate version-specific internal access behind one adapter implementation per verified ABI family.
- Verify backend registration and lifecycle callbacks are still compatible before activation.

Forbidden:
- Guessing compatibility from Minecraft version alone.
- Reflective best-effort calls that silently skip required hooks.
- Mixing classes from two Flywheel jars/class origins.

### 2. Iris pipeline adapter

Responsibilities:
- Observe pipeline creation, replacement, destruction, shader-pack enable/disable, and resource reload.
- Expose explicit callbacks for world/gbuffer and shadow pass entry/exit only where the active Iris version provides a verified integration point.
- Track pipeline generation so stale programs/textures cannot be used after reload.
- Report whether the current shader pack has the bridge's required program contract.

Forbidden:
- Assuming MakeUp supports Flywheel custom programs because another pack does.
- Treating shader-pack presence as proof that the bridge pipeline is ready.
- Leaving shadow rendering active after the corresponding pipeline is destroyed.

### 3. Shader adapter

Responsibilities:
- Compile or obtain Flywheel material programs through the active Iris shader-pack pipeline.
- Preserve material variants and required uniforms/samplers: fog, cutout, light, overlay, render type, shadow state, and any material-specific data.
- Validate program link status and required uniform/block/sampler bindings before publishing a program set.
- Keep program objects scoped to the pipeline generation.

Failure must disable the bridge backend, not substitute a partially linked shader.

### 4. Mesh and vertex adapter

Responsibilities:
- Validate Flywheel's mesh layout against the shader pipeline's expected vertex format.
- Preserve position, color, UV, light, overlay, normal, material and block-sensitive metadata as applicable.
- Make byte-size/stride calculations match the actual uploaded format.
- Ensure moving/sub-level visuals use the same compatible layout path as ordinary Flywheel instances.

This adapter is a separate requirement from shader compilation. A valid shader program does not prove that Sable/Aeronautics moving geometry has valid vertex data.

### 5. GL capability adapter

Query on the active render context:
- GL vendor, renderer, version and GLSL version.
- Required extensions for the selected Flywheel path.
- `GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS` and binding collisions/reservations.
- Required texture formats, image load/store, compute, indirect draw and DSA capabilities.
- Limits needed by the selected backend.

Do not select Colorwheel-style indirect rendering solely because the GPU is NVIDIA or because the device advertises OpenGL 4.x. The entire required feature set and binding budget must pass.

### 6. Backend registration adapter

- Register only after ABI, GL, pipeline, shader, and mesh adapters are ready.
- Use a unique RenderCore-owned identifier.
- Do not overwrite or mutate Flywheel's built-in backend descriptors.
- Preserve upstream backend priority/selection semantics outside the active bridge case.
- Unregister or make the bridge unsupported before destroying its engine/program resources.

## Pass ownership contract

| Pass | Bridge responsibility | Required validation |
|---|---|---|
| Main gbuffers/world | Submit supported Flywheel moving instances into Iris-owned world pipeline | Correct framebuffer, depth, viewport, material and fog |
| Shadow | Submit only when the active shader pack exposes a verified shadow contract | Correct shadow matrices, atlas, culling and pass ordering |
| Translucent/OIT | Disabled until explicit material and ordering contract exists | No accidental opaque fallback or sorting corruption |
| First-person hand | Do not intercept by default | Vanilla/Iris hand path remains intact |
| Shader composites/final | Never own Iris final composition | No double-composite or target swap |
| DH LOD | No direct ownership in bridge v1 | DH target/depth lifecycle remains external |
| GUI/HUD | Never intercept | Native resolution, input/focus and overlay behavior unchanged |

A bridge pass must restore every GL state it changes in a `finally`-equivalent scope. It must not restore a stale snapshot over state intentionally changed by Iris after the bridge callback. Prefer narrow state ownership over blanket snapshots.

## Backend selection policy

1. Prefer the least complex verified backend that meets the active requirements.
2. Instancing is the initial bridge target because it has a lower capability floor than indirect rendering.
3. Indirect/occlusion-culling is a later optional backend and requires its own independent qualification, SSBO budget check, depth-pyramid correctness, and shadow-path tests.
4. If shader pack is unsupported or unrecognized, do not assume generic fallback shaders are correct. Use the existing Flywheel behavior.
5. If the bridge is unavailable, the rest of RenderCore remains enabled; only the Flywheel shader-aware optimization is unavailable.

## Compatibility matrix (current evidence)

| Runtime combination | Expected bridge state | Confidence |
|---|---|---|
| OpenGL + Sodium, no Iris | ABSENT; RenderCore normal path | High as architectural requirement; runtime still needs qualification |
| Iris 1.8.14 beta + MakeUp + Flywheel 1.0.7-48 | Disabled until exact ABI and shader-pack contract pass | Unverified |
| Iris + a shader pack explicitly qualified by the bridge | Candidate for instancing after all gates pass | Conditional |
| Colorwheel indirect on a context lacking any required indirect feature | Disabled; no indirect backend registration | High from capability-gated architecture |
| Iris resource reload / shader-pack switch | Invalidate pipeline and rebuild; otherwise fallback | Required behavior |
| Sable/Aeronautics moving/sub-level geometry | Candidate only after mesh adapter test | Unverified |
| DH active | Bridge must not own DH passes/targets | Required boundary; runtime unverified |
| FancyMenu/JEI screens and overlays | No bridge activity; native UI remains intact | Required invariant; runtime unverified |

## Runtime qualification plan

Run with identical camera, world, settings and shader-pack configuration. Compare bridge disabled vs enabled.

1. No Iris: baseline world, resize, resource reload, world unload and shutdown.
2. Iris + MakeUp: world, shadow, first-person hand, shader reload, pack switch and disable/re-enable.
3. Flywheel static instances: opaque, cutout, translucent and light/overlay materials.
4. Create contraption and Aeronautics moving geometry.
5. Sable wheels/cart and other sub-level visuals, separately from ordinary blocks.
6. Shadow-map movement, camera movement, time-of-day change and dimension transition.
7. DH LOD boundary and depth/occlusion behavior while bridge is active.
8. FancyMenu/JEI main menu, in-world UI, search, focus, keyboard and mouse interaction.
9. Repeated resource reload, window resize, world unload and client shutdown; verify no stale GL IDs or callbacks.

Record exact jar versions, class origins, GL/GLSL strings, extensions, SSBO binding limit, shader-pack name, pipeline generation, selected backend, fallback reason, render scale, output dimensions, frame-time percentiles and log excerpts.

## Implementation sequence

1. Finish exact runtime provenance audit for Flywheel 1.0.7-48 and Iris 1.8.14 beta.
2. Build a no-op discovery/diagnostic adapter with no mixins and no backend registration.
3. Add ABI fingerprint tests against the exact supported jars.
4. Add pipeline lifecycle observation with no geometry submission.
5. Add shader adapter and shader contract tests.
6. Add vertex/mesh adapter tests.
7. Register a gated instancing backend.
8. Qualify MakeUp and moving-object paths in-game.
9. Consider indirect backend only after instancing is stable and its independent capability budget is proven.

## Exit criteria

- Unsupported versions or shader packs fail closed with a precise diagnostic reason.
- No bridge mixin failure prevents Minecraft from starting when the bridge is optional.
- No stale Iris program/texture is used after a pipeline reload.
- No missing, transparent, incorrectly lit or mis-shadowed moving geometry in the qualified matrix.
- No GL state leakage into Iris, Sodium, DH, vanilla rendering, FancyMenu or JEI.
- Ordinary OpenGL and no-Iris operation remain unchanged.
- Runtime tests and frame-time evidence accompany any implementation PR.

## Explicit non-goals

- Implementing DX12 or replacing LWJGL/OpenGL.
- Copying IrisFLW or Colorwheel source before license review.
- Supporting every shader pack through an unverified generic shader path.
- Rewriting Flywheel's engine or replacing Create's renderer.
- Touching ScalableLux, Spark, or JEI internals.
- Claiming source inspection as runtime compatibility proof.
