# RenderCore Flywheel/Iris Backend Architecture Proposal

## Status and scope

Architecture proposal only. This document does not implement a backend, change runtime behavior, add dependencies, or claim MakeUp compatibility. It is based on the RenderCore Flywheel/Iris audits in PRs #77, #78, and #79 and the Colorwheel source-level architecture audit.

Target environment for eventual validation: Minecraft 1.21.1, NeoForge 21.1.265, Java 21, Sodium 0.8.15, Iris 1.8.14 beta.1, Flywheel source/API snapshot 1.0.7-48, OpenGL first, MakeUp shaderpack, Distant Horizons 3.4.1. Exact runtime compatibility is not established by this proposal.

## Executive decision

RenderCore should own a dedicated Flywheel backend integration rather than attempt to activate the stock Flywheel GPU backends while shaderpack mode is active.

The integration should have four independently testable layers:

1. Backend registration and capability selection.
2. Engine lifecycle and Iris pipeline/pass coordination.
3. Backend-specific DrawManager implementations (instancing and indirect are separate).
4. Shaderpack/material compatibility contracts with fail-closed eligibility.

Do not start by implementing both GPU submission paths. First deliver a narrow opaque solid-pass instancing tier, with a safe fallback to Flywheel's existing non-GPU path. Indirect should be a separate follow-up after the 36-byte command/SSBO/draw-ID/varying contract is implemented end-to-end.

## Proposed module boundaries

### 1. Backend registration

Suggested package: rendercore.compat.flywheel.backend

Responsibilities:

- Register RenderCore-owned Flywheel Backend instances through the supported Flywheel registry API.
- Keep registration idempotent and safe if Flywheel is absent.
- Avoid touching private Flywheel backend fields or mutating stock support predicates.
- Publish explicit backend IDs, for example rendercore:iris_instancing and rendercore:iris_indirect.
- Ensure registration occurs after the relevant Flywheel classes and compatibility environment are available, without eagerly loading Iris-only classes on installations without Iris.
- Provide deterministic priority and a reasoned rejection record for each candidate backend.

Registration alone must not claim support. The support predicate should be a cheap, side-effect-free capability check. Expensive or shaderpack-specific validation belongs in an explicit preparation stage before backend activation.

### 2. Capability model

Suggested types:

- FlywheelBackendCapabilities
- IrisPipelineCapabilities
- ShaderpackProgramCapabilities
- RenderCoreBackendDecision
- BackendRejectionReason

Capability dimensions must remain separate:

- Flywheel present and supported API revision.
- Iris present, active, and correct pipeline implementation available.
- OpenGL feature level and required extensions.
- Instancing support vs indirect draw support.
- Shader-storage buffer and binding limits.
- Shaderpack program contract and output compatibility.
- Material eligibility for the actual draw.
- Pass eligibility (solid, translucent, shadow, crumbling, OIT).
- Known external integrations that may already own the Flywheel backend.

Do not collapse these into one boolean such as shaderpackInUse. A loaded shaderpack is not equivalent to a compatible shaderpack.

Every decision should have a machine-readable reason. Example outcomes:

- ACCEPT: Iris pipeline available, shaderpack contract validated, GL capabilities sufficient, material eligible.
- REJECT_SHADERPACK_CONTRACT: required program/inputs/outputs cannot be proven.
- REJECT_GL_CAPABILITY: required GL capability or SSBO binding count missing.
- REJECT_PASS: pass not in the implemented tier.
- REJECT_MATERIAL: unsupported blend, cutout, lighting, overlay, fog, or material behavior.
- REJECT_EXTERNAL_OWNER: another backend is already registered/selected and RenderCore cannot safely coexist.

### 3. Engine lifecycle

Suggested type: IrisFlywheelEngine (implements the Flywheel Engine contract for the pinned target API).

The engine should own or coordinate:

- dimension/world lifecycle;
- render origin and invalidation;
- Flywheel visualization and instancer contexts;
- frame preparation and ordering;
- Iris pipeline and shaderpack generation identity;
- pass-specific dispatch;
- DrawManager lifecycle;
- GL state and framebuffer boundaries;
- safe fallback and world-renderer rebuild when the pipeline changes.

Do not capture shaderpack/program objects once and assume they remain valid forever. Detect shaderpack reload, dimension pipeline replacement, and resource reload. Invalidate and rebuild DrawManager resources at a defined lifecycle boundary.

The Engine must not perform GL resource creation in the backend support predicate. Create resources on the correct render thread and dispose them on reload/world teardown.

### 4. DrawManager split

Suggested contract: RenderCoreFlywheelDrawManager.

Separate implementations:

- IrisInstancedDrawManager — first implementation target.
- IrisIndirectDrawManager — later implementation target.

Shared responsibilities may include material eligibility, pass identity, resource lifecycle, diagnostics, and GL state scopes. Do not share the draw ABI by pretending instanced and indirect submission are the same.

#### Instanced first tier

Initial supported scope:

- OpenGL path.
- Iris active.
- Solid opaque pass only.
- No OIT, crumbling, shadow, translucent, or unknown material roles.
- Default/no-op material fragment behavior only, until an audited adapter covers more semantics.
- Material state must not overwrite Iris-owned blend/depth/output state.
- All active Flywheel samplers reserved through the audited sampler bridge.
- Complete shader interface validation before program use.

The current RenderCore draw wrapper helper is not proof of a functioning backend. It may become a component of the instanced manager only after its caller, lifecycle, and shader ABI are wired and tested.

#### Indirect follow-up

Must preserve Flywheel's actual indirect contract, including:

- draw SSBO record layout and 36-byte command stride;
- indexed indirect command fields;
- model and matrix indices;
- packed fog/cutout and material properties;
- gl_DrawID + _flw_baseDraw indexing;
- _flw_packedMaterial flat varying transport;
- base instance sourced from indirect command / GL base-instance semantics;
- Flywheel-owned material setup ordering and GL state implications.

The current IrisFlywheelDrawUniforms model is not a substitute for this contract. Do not route indirect through the instanced per-draw uniform bridge.

## Shaderpack compatibility: generic first, native extension optional

RenderCore's baseline must not require Colorwheel or a RenderCore-specific shaderpack fork.

Use two explicit compatibility modes:

### A. Generic Iris adapter

A generic adapter may be enabled only when source/program inspection proves the required Iris program stages, vertex outputs, fragment inputs, uniforms/samplers, render targets, and material semantics are compatible. Unknown constructs fail closed.

This is the desired route for MakeUp, but MakeUp support is not established. Treat MakeUp as a required test target and do not infer support from Colorwheel's compatibility list or from shaderpack name alone.

### B. Native RenderCore shaderpack extension

Optionally define a documented RenderCore shaderpack program family for packs that opt in. This can provide predictable program variants and explicit capability declarations. It must remain optional; the absence of this extension should fall back to generic validation or the stock Flywheel fallback.

Do not require Colorwheel shaderpack directives or copy Colorwheel's patching mechanism.

## Iris state ownership

For each draw/pass, define an explicit state boundary:

1. Capture the Iris-owned state that the integration is permitted to disturb.
2. Bind the required program and backend resources.
3. Apply only the minimal Flywheel material state proven safe for this tier.
4. Submit draws.
5. Restore the required framebuffer/program/texture and GL state invariants in finally-style cleanup.

Avoid applying broad Flywheel material state after Iris has configured its pass if that state can override blend, depth, write masks, culling, or output routing. If state ownership cannot be proven for a material, reject that material before any GL mutation.

Solid, translucent, shadow, crumbling, and OIT are separate contracts. Passing one does not grant another.

## External backend coexistence

Colorwheel demonstrates that a third-party backend can register its own Flywheel backends. RenderCore must not assume it is the only integration.

Before activation:

- enumerate registered backends through public Flywheel APIs where possible;
- identify whether another backend is selected for the active shaderpack;
- avoid duplicate visualizations or double submission;
- do not silently override a backend with higher priority;
- provide a diagnostic that names the selected backend and the rejection/selection reason.

If the public API cannot identify selected backend safely, use a conservative coexistence policy and do not activate RenderCore concurrently.

## Diagnostics

Add a backend diagnostics section to the RenderCore telemetry overlay and rendercore.log:

- selected backend ID;
- Flywheel and Iris API/runtime versions;
- current shaderpack identity and reload generation (avoid sensitive file paths);
- active pass;
- accepted/rejected capability checks with reasons;
- draw manager implementation;
- eligible/rejected material counts and first rejection reason;
- program compile/link outcome;
- framebuffer/state restoration failures;
- fallback reason and transition count.

Diagnostics must be low-overhead and must not add per-draw log spam. Aggregate counters and emit transition-level events.

## Test and implementation sequence

### Phase 0 — API and coexistence preflight

- Pin exact Flywheel 1.0.7-48 and Iris 1.8.14 beta.1 API/source contracts.
- Confirm backend registry API and classloading behavior.
- Determine how selected backend is exposed and how third-party backend registration is observed.
- Verify RenderCore mixin plugin guards and optional-mod classloading.

Exit criterion: written API/registration fixture and no unresolved private-field assumptions.

### Phase 1 — backend skeleton

- Register a no-op RenderCore backend with conservative support predicate.
- Construct and dispose a minimal Engine.
- Add decision diagnostics.
- Verify fallback path remains functional.
- Test without Iris, with Iris but no shaderpack, and with an incompatible shaderpack.

Exit criterion: no crashes, no duplicate rendering, deterministic fallback, correct classloading.

### Phase 2 — opaque solid instancing

- Wire the real compilation path and program-key role mapping.
- Implement actual DrawManager submission.
- Integrate sampler reservations and interface validation.
- Add material eligibility gate before GL mutation.
- Preserve Iris pass state.

Exit criterion: fixture tests and OpenGL runtime tests pass; no visual corruption or state leaks.

### Phase 3 — MakeUp validation

- Test the exact MakeUp release and settings.
- Verify world, entities, block entities, Create contraptions, fog, lighting, shadows, and resource reload.
- Record known unsupported materials and safe fallback behavior.
- Test with Distant Horizons separately and together.

Exit criterion: reproducible test report on the user's target stack. No blanket shaderpack support claim.

### Phase 4 — indirect backend

- Implement separate indirect command/SSBO ABI.
- Validate draw-ID rebasing and packed-material varying transport.
- Prove material setup and Iris state ordering.
- Add capability/limit checks and pass-level rejection.
- Test on NVIDIA GTX 1650 OpenGL first; compare Intel only if needed.

Exit criterion: no ABI mismatch, no GL errors, no dropped/duplicated instances, and stable frame-time behavior.

### Phase 5 — expanded pass/material support

Add translucent, shadows, crumbling, OIT, and Sable-related paths only as separately specified and tested capabilities. Each new tier gets its own acceptance tests.

## Acceptance criteria for the first runtime milestone

- Minecraft 1.21.1 / NeoForge 21.1.265 starts with and without Iris.
- No shaderpack: existing fallback behavior is unchanged.
- Iris + MakeUp: backend either activates only after the generic contract is proven or reports a precise rejection and falls back safely.
- No active Flywheel backend conflict with Colorwheel or other integrations.
- No framebuffer, blend, depth, sampler, or shader-state leakage after RenderCore draw submission.
- No crash during shaderpack reload, dimension change, world exit, or resource reload.
- Diagnostic overlay identifies selected backend and why it was accepted/rejected.
- Performance is measured against the same scene and settings; no FPS gain is claimed without repeatable measurements.

## Explicit non-goals

- Copying Colorwheel code or importing its AGPL-licensed glsl-transformer.
- Replacing Flywheel wholesale.
- Forcing stock Flywheel support predicates to accept shaderpack mode.
- Enabling all materials or passes in the first implementation.
- Claiming MakeUp compatibility based on shaderpack name, fallback mode, or third-party reports.
- Shipping a runtime JAR before the combined test build and user-requested validation.

## Related work

- PR #77 — Flywheel material eligibility provenance audit.
- PR #78 — Flywheel indirect backend Iris activation seam audit.
- PR #79 — Colorwheel Flywheel/Iris backend architecture audit.
