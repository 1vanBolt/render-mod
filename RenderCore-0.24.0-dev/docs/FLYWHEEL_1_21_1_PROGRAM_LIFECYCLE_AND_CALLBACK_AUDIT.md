# Flywheel 1.21.1 program lifecycle and callback contract audit

## Evidence boundary

RenderCore targets `dev.engine-room.flywheel:flywheel-neoforge-1.21.1:1.0.7-48`. The source cross-check below was read from the upstream Flywheel 1.21.1 release-line source revision `dbc2c6318e7626298948e6d75734350a2cd99044`. The new `FlywheelTargetBytecodeSmokeTest` additionally inspects class bytes loaded from the resolved test-runtime dependency. It verifies the target `PipelineCompiler` registers `ProgramStitcher.preLink` and contains the exact six vertex and seven fragment-output bindings; `ProgramStitcher.compile` forwards the pre-link lambda before `ProgramLinker.link` and reaches post-link afterward; `ProgramLinker.linkInternal` invokes the callback before `glLinkProgram`; and the cached-program deletion path reaches `GlProgram.deleteInternal` / `glDeleteProgram`. It does not prove artifact provenance or every method in the source audit.

Upstream files inspected:
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/ProgramLinker.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/CompilationHarness.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/gl/GlObject.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/gl/shader/GlProgram.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/PipelineCompiler.java`
- `common/src/backend/java/dev/engine_room/flywheel/backend/compile/core/Compile.java`

## Ownership findings

1. `ProgramLinker.link` creates a stock `GlProgram` only on its own stock path. It attaches compiled shaders, calls the supplied `preLink` callback, links, and deletes the stock wrapper on link failure.
2. `CompilationHarness` owns the `GlProgram` instances returned by its `KeyCompiler`, stores them in its `programs` map, and calls `GlObject.delete()` for each cached value during `delete()`.
3. `GlObject.delete()` calls `deleteInternal(handle)` and then invalidates the wrapper. Stock `GlProgram.deleteInternal` calls `glDeleteProgram(handle)`.
4. RenderCore's `IrisIntermediateProgramLinker` does not call `super.link`; it creates an Iris `ShaderInstance` through the factory and returns an `IrisShaderInstanceGlProgram`. Therefore it does not create a temporary stock `GlProgram` and does not transfer a native handle out of one.
5. `IrisShaderInstanceGlProgram.delete()` intentionally invalidates only the Flywheel-facing wrapper. It does not call `ShaderInstance.close()` or `glDeleteProgram`. Iris remains the native program owner.

Conclusion: the current Iris intermediate path has no stock-GlProgram-to-Iris-wrapper handle handoff. The added `FlywheelGlProgramHandleLease` is an isolated ownership primitive, not a fix for the current linker path. Do not wire it into this path unless a future design actually transfers a native handle between wrappers.

## Callback contract findings

`Compile.ProgramStitcher.compile` passes its `preLink` callback to `ProgramLinker.link`, then calls `postLink` on the returned program. The upstream `PipelineCompiler` configures both callbacks:

### preLink — currently not preserved by IrisIntermediateProgramLinker

The stock callback binds six vertex attributes before link:
- `_flw_aPos` -> 0
- `_flw_aColor` -> 1
- `_flw_aTexCoord` -> 2
- `_flw_aOverlay` -> 3
- `_flw_aLight` -> 4
- `_flw_aNormal` -> 5

It also binds the Flywheel fragment outputs before link:
- `_flw_outputColor` -> 0
- `_flw_depthRange_out` -> 0
- `_flw_coeffs0` -> 0
- `_flw_coeffs1` -> 1
- `_flw_coeffs2` -> 2
- `_flw_coeffs3` -> 3
- `_flw_accumulate` -> 0

`IrisIntermediateProgramLinker.link` currently ignores its `Consumer<GlProgram> preLink` argument. Calling it after the Iris `ShaderInstance` has already been created would be too late. This is a real compatibility gap for the six Flywheel vertex inputs unless the composed Iris vertex program and its `IrisVertexFormats.TERRAIN` path independently guarantee the same locations. The seven Flywheel fragment outputs are not part of the current composed Iris program: `IrisProgramSourceAdapter` retains Iris' original fragment source and directives. Do not treat Flywheel's output bindings as an Iris fragment-output requirement in this architecture.

A new isolated `FlywheelPreLinkBindingRecorder` prototype now executes the callback against a `GlProgram` recorder that captures attribute/output bindings without native GL calls and rejects unsupported operations. Its smoke test covers all six attributes, all seven fragment outputs, conflict rejection, and fail-closed behavior. This is only a contract-capture step: it does not yet apply the recorded locations to Iris GLSL and is not wired into the live linker.

The target callback is known from the audited source to contain only these binding calls. The recorder is not a sandbox for arbitrary callback code; direct static LWJGL calls cannot be intercepted. Its safety depends on the trusted target callback continuing to use only these `GlProgram` methods.

### postLink — invoked, but must be verified semantically

`Compile.ProgramStitcher.compile` does call `postLink.accept(key, out)` after the custom linker returns. Flywheel's post-link callback:
- calls `Uniforms.setUniformBlockBindings(program)`;
- binds the program;
- sets sampler bindings for `flw_diffuseTex`, `flw_overlayTex`, `flw_lightTex`, `_flw_depthRange`, `_flw_coefficients`, and `_flw_blueNoise`;
- invokes `pipeline.onLink()` and `contextShader.onLink(program)`;
- unbinds the program.

RenderCore's `IrisShaderInstanceGlProgram` wraps `ShaderInstance.getId()`, overrides `bind()` to call `ShaderInstance.apply()`, and inherits Flywheel's uniform-block/sampler helpers. In the target Iris source, `ShaderInstance` creation is delegated through `ShaderCreator.create(...)`; Iris builds a `ProgramSamplers` set for its own program and applies those bindings when the shader is used.

The target Flywheel callback's concrete post-link work is:

- `Uniforms.setUniformBlockBindings` assigns five Flywheel UBO blocks: frame, fog, options, player, and level.
- `program.bind()` makes the returned program current. For RenderCore's wrapper this runs `ShaderInstance.apply()`.
- Six common sampler uniforms are assigned: `flw_diffuseTex`, `flw_overlayTex`, `flw_lightTex`, `_flw_depthRange`, `_flw_coefficients`, and `_flw_blueNoise`.
- The instancing `Pipeline.onLink` additionally assigns `_flw_instances`, `_flw_lightLut`, and `_flw_lightSections`; the indirect pipeline callback is empty.
- `ContextShader.CRUMBLING` additionally assigns `_flw_crumblingTex`; DEFAULT and EMBEDDED have no extra post-link action.
- Finally, Flywheel calls `GlProgram.unbind()`.

The GL ordering itself is coherent for the wrapper: uniform-block bindings are set by program handle before `bind()`; sampler values are written after `ShaderInstance.apply()` has made that program current; then Flywheel unbinds. However, this is not yet a compatibility proof. The final Iris fragment stage is still the shaderpack fragment, so Flywheel fragment-only sampler names may resolve to `-1` and become no-ops. The three instancing samplers are expected to be used by the composed Flywheel vertex stage, but their actual active locations and texture-unit ownership must be verified against the final composed shader. Also, Iris may reapply its own sampler state on subsequent `ShaderInstance.apply()` calls; the Flywheel sampler assignments must survive that path.

The five UBO binding points do not themselves bind or update the Flywheel UBO buffers. The eventual DrawManager must bind/update the correct Flywheel uniform buffers every frame/draw, in addition to the Iris/Flywheel per-draw matrices and material uniforms. A Java callback being invoked is not proof that the GL state or texture/UBO contents are equivalent.

## Additional blocker before enabling Iris/Flywheel: texture-unit allocation collision

The target source snapshots expose a concrete texture-unit namespace conflict risk in the prospective Iris-backed instancing path. The current factory still has a fragment-stage gate and does not activate this path, so this is not a report of an observed live rendering failure.

Flywheel's `GlTextureUnit` maps `T0`–`T9` directly to texture units 0–9. Its `Samplers` constants are:

| Flywheel sampler | Unit |
|---|---:|
| diffuse / overlay / light | 0 / 1 / 2 |
| crumbling | 3 |
| instance buffer | 4 |
| light LUT | 5 |
| light sections | 6 |
| OIT depth range / coefficients / noise | 7 / 8 / 9 |

The Iris 1.8.14 target source defines `WORLD_RESERVED_TEXTURE_UNITS = {0, 1, 2}`. `ProgramSamplers.Builder` starts dynamic allocation at unit 0 and skips only reserved units, so its first dynamic sampler is assigned unit 3. Iris registers world depth samplers (`depthtex0`, `depthtex1`, `depthtex2`), render-target samplers (`colortex*`), DH depth samplers, noise, custom textures, and optional normal/specular samplers through this dynamic allocator.

The current Flywheel instancing `Pipeline.onLink` assigns `_flw_instances` to unit 4, `_flw_lightLut` to unit 5, and `_flw_lightSections` to unit 6. Iris can independently allocate its own active samplers to those same units. `ExtendedShader.apply()` calls `ProgramSamplers.update()` on every apply, so Iris rebinds its textures on the units it owns. The result can be a real alias: Flywheel vertex samplers and shaderpack samplers may sample the same unit while expecting different textures. Whether a particular shaderpack hits the collision depends on its active sampler set; the allocator does not reserve 4–6 for Flywheel.

For the currently published MakeUp Ultra Fast source snapshot checked during this audit (repository commit `fc8c63da1eed8d490ad61f8b9fb07ad7a2844c74`, version 9.6c), the `gbuffers_terrain.fsh` includes `common/solid_blocks_fragment.glsl`. That terrain fragment unconditionally declares and uses `gaux4` for fog; its `shadowtex0/1` and `shadowcolor0` declarations are behind `SHADOW_CASTING`, which is not defined by the terrain entry point. The `noisetex` sampler is used by other stages, not this terrain fragment. Iris' world sampler builder starts at unit 3, and the active `gaux4` alias is expected to consume unit 3; that particular MakeUp terrain source therefore does not, by itself, demonstrate a T4–T6 collision. The actual resolved shader's active-uniform set still needs runtime confirmation. Do not claim that MakeUp 9.6c is already broken by this collision.

The `IrisFlywheelDrawSubmission.submit` helper defines the intended draw ordering: it calls `program.bind()` first (which calls Iris `ShaderInstance.apply()` and `ProgramSamplers.update()`), then invokes `instanceSamplerSetup`, then draws. If the eventual DrawManager follows this helper and an Iris sampler has been allocated to T4/T5/T6, the later Flywheel texture bind overwrites that unit and the shaderpack fragment can sample the wrong texture. The inverse order would instead break Flywheel's vertex sampling. A shared/reserved unit namespace is required; draw ordering alone cannot solve it.

This is not fixed by setting Flywheel sampler uniforms once in `postLink`. Uniform values and texture-unit texture bindings are separate state, and Iris re-applies its own texture bindings later.

Candidate integration strategies:

1. **Per-RenderCore-program reservation:** make Iris reserve units 3–9 for RenderCore-owned Flywheel programs only, so Iris dynamic samplers start at 10. Do not globally waste those units for every ordinary shaderpack program. The DrawManager must bind Flywheel textures on the reserved units after Iris applies the shader.
2. **Shared allocation:** register Flywheel's active samplers through Iris' `ProgramSamplers.Builder`, then pass the allocated unit mapping to the Flywheel wrapper and DrawManager. This is architecturally cleaner but requires a supported seam into Iris' sampler-builder creation.
3. Do not ship a hard-coded remap without checking the active shaderpack sampler count, GL texture-unit limits, per-stage limits, and every texture binding site.

The lowest-risk first implementation candidate for the current vertex-only composition path is a per-program `ExtendedShader` constructor argument modification. It must not trust a stable-looking prefix in the caller-controlled shader name: the factory now brackets Iris' synchronous `createShader` / `createShadowShader` call with a same-thread, exact-name `FlywheelIrisShaderCreationScope`. A future constructor hook must require both the exact constructor name and the active scope, then pass `WORLD_RESERVED_TEXTURE_UNITS ∪ {4,5,6}` to `ProgramSamplers.builder`; ordinary Iris shader creation must retain the original {0,1,2} set. The current composed Flywheel vertex stage actively needs the instancing samplers on T4/T5/T6. Iris can still allocate its own dynamic fragment samplers at T3 and T7 upward, preserving more of the fragment-stage budget. Do not reserve T3 or T7–T9 for the current path unless a future integration actually composes Flywheel's fragment stage and proves those uniforms active.

Iris' `SamplerLimits.getMaxTextureUnits()` reads `GL_MAX_TEXTURE_IMAGE_UNITS`, not the combined-unit limit. Reserving 4–6 therefore reduces the unit indices available to Iris' fragment samplers; check the actual fragment-stage limit and active sampler count before accepting the shader. The DrawManager must bind Flywheel textures after Iris applies the shader. A shared dynamic allocator remains preferable if the renderer later needs arbitrary sampler layouts or lower texture-unit hardware.

Required runtime probe: with a shaderpack that actively uses multiple world-depth/custom samplers, record Iris sampler assignments and GL texture bindings before and after repeated `ShaderInstance.apply()` calls; verify Flywheel's instance buffer/light LUT/light sections remain distinct and correct. This check is mandatory before enabling the Iris/Flywheel backend. The current branch does not implement a reservation or remap and does not claim MakeUp compatibility. The prospective DrawManager path remains gated and is not runtime-enabled.

## Required next steps before enabling

1. Keep the resolved-Iris-artifact bytecode smoke test pinned to the exact `ExtendedShader` constructor descriptor, `ProgramSamplers.builder` descriptor, and `IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS` field owner/name/descriptor; re-audit before changing the constructor hook.
2. Prove the final Iris vertex shader's input locations match all six Flywheel attribute bindings, including extended layout variants.
3. Keep Flywheel fragment-output/OIT bindings out of the current Iris fragment stage. If a future backend owns Flywheel fragment shaders, separately prove its active output/draw-buffer mapping for every OIT mode.
4. Resolve the Iris/Flywheel texture-unit collision with a per-program reservation or shared sampler allocator; verify active sampler locations/units and repeated `ShaderInstance.apply()` behavior.
5. Verify the five Flywheel UBO buffers are bound and updated on the actual DrawManager path, not merely assigned program block indices.
6. Trace `pipeline.onLink` and `contextShader.onLink` under Iris' program bind/apply semantics.
7. Add a guarded runtime probe for sampler bindings, UBO state, and the post-link path before enabling the backend.
8. Keep the existing backend gate closed until all of the above and OpenGL integration validation pass.

## Current status

No renderer activation, gate bypass, or default change is included. The ABI and bytecode smoke tests run against the resolved test-runtime Flywheel dependency; the broader ownership and Iris integration conclusions remain partly source-contract analysis. No runtime validation with Iris, MakeUp, Create/Flywheel instancing, DH, or a real OpenGL driver is claimed.

## Exact Iris sampler-builder construction seam (Iris 1.8.14 / Minecraft 1.21.1 source)

The Iris 1.21.1 source was re-opened to inspect the concrete sampler-builder call site, rather than relying on the earlier high-level allocator summary.

- `IrisRenderingPipeline` delegates shader construction to `ShaderCreator.create(...)`.
- `ShaderCreator.create` constructs an `ExtendedShader` with the shader `name` supplied by the caller.
- `ExtendedShader(ResourceProvider, String name, ...)` directly executes:
  `ProgramSamplers.builder(this.getId(), IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS)`.
- The same constructor then passes that builder to `samplerCreator.accept(samplerBuilder, imageBuilder)`, builds the sampler set, and stores it on the shader.
- `ExtendedShader.apply()` calls `updateUniforms()`; that method calls `samplers.update()` on every apply. This confirms Iris rebinds its registered samplers on each shader application.
- The current RenderCore factory constructs a derived name as `derivedName + "_" + flywheelSources.vertexName() + "_" + flywheelSources.fragmentName()`, then passes that name to Iris' `createShader` / `createShadowShader` invokers. The prefix is caller-controlled through `derivedName`; it is not yet proven to be a globally unique, reserved namespace.

### Allocation behavior with a scoped reservation

Iris' `ProgramSamplers.Builder` copies the supplied reserved set, validates every reserved index against `SamplerLimits.getMaxTextureUnits()`, initializes `remainingUnits = maxTextureUnits - reservedTextureUnits.size()`, and chooses the first non-reserved index as `nextUnit`. After each active dynamic sampler, it increments `nextUnit` and skips consecutive reserved indices.

For the proposed scoped set `{0, 1, 2, 4, 5, 6}`, dynamic Iris samplers can therefore use T3, then T7 and above. This leaves Flywheel's T4/T5/T6 instance-buffer, light-LUT, and light-section slots untouched. The allocator's capacity accounting also subtracts all six reserved indices. If the device exposes fewer than seven fragment texture units, construction rejects the reservation; if active Iris samplers exceed the remaining capacity, the builder rejects the program rather than silently aliasing a unit.

This is a source-level allocator result, not a runtime proof that a given shaderpack's active sampler set fits. In particular, Iris' builder uses `GL_MAX_TEXTURE_IMAGE_UNITS` through `SamplerLimits`, so capacity must be measured for the actual fragment-stage limit and shaderpack.

### Implementation boundary and unresolved seam

The constructor call site is in Iris' `ExtendedShader`, not in RenderCore's `IrisRenderingPipelineAccessorMixin`. The current accessor only invokes `createShader` and `createShadowShader`; it does not expose a reserved-unit argument. A narrowly scoped mixin around the `ProgramSamplers.builder` invocation is therefore the likely implementation seam, but the discriminator must be robust:

1. Do not key solely on an arbitrary caller-provided name unless RenderCore first owns and validates a reserved prefix.
2. Prefer an explicit RenderCore-owned marker/name contract at the factory boundary, then match only that exact namespace in the Iris constructor hook.
3. Preserve Iris' original reserved units and add only T4/T5/T6 for the current vertex-only Flywheel composition.
4. Keep ordinary Iris shader names on the untouched original set.
5. Verify the exact Iris artifact/mixin target and local-variable capture strategy against the resolved dependency before writing the mixin. A source-tree match alone is insufficient to guarantee runtime injection compatibility.

No reservation mixin or runtime behavior change is included in this PR. The fragment-stage gate remains closed, the Iris/Flywheel path remains unactivated, and this section records the concrete source seam and constraints for a separately tested prototype.


## Isolated sampler reservation policy prototype

Added `FlywheelIrisSamplerReservationPolicy` and `FlywheelIrisSamplerReservationPolicySmokeTest`.

- The pure policy preserves the supplied Iris reservation set for ordinary programs.
- Only when a caller positively identifies a RenderCore-owned Flywheel program does the policy add T4/T5/T6.
- It rejects negative limits, null/invalid reserved indices, and Flywheel units outside the reported texture-unit limit.
- Its returned set is immutable.
- A small first-fit allocator model verifies that the scoped set produces T3, then T7+, while the ordinary Iris set remains unchanged.

The allocator model is explicitly a test aid, not Iris' implementation. This prototype is not wired into the shader factory, Iris constructor, or a Mixin. The current caller-controlled `derivedName` still does not provide a trustworthy positive discriminator; a future integration must introduce and validate a RenderCore-owned marker before passing the scoped flag. The smoke test is wired into Gradle `check`.


## Positive RenderCore shader-construction discriminator prototype

Added `FlywheelIrisShaderCreationScope` as a stricter alternative to trusting the caller-controlled `derivedName` string.

- `IrisFlywheelShaderFactory.create` enters a thread-local, exact-name scope immediately around the synchronous Iris `createShader` / `createShadowShader` call.
- A future Iris `ExtendedShader` constructor hook can positively identify the program only when both the constructor's name matches the active scope and construction occurs on the same thread.
- Nested construction scopes restore the previous marker; closing on another thread, closing out of order, or closing twice fails closed.
- The marker is not a string-prefix convention and cannot be activated merely by passing a matching `derivedName` outside the RenderCore factory call.
- A dependency-free smoke test covers exact matching, non-matching names, nested restoration, and scope cleanup; it is wired into Gradle `check`.

This remains a discriminator prototype only. No Iris constructor Mixin consumes it yet, and no sampler reservation is applied at runtime. The exact resolved Iris constructor bytecode and injection descriptor still need validation before adding that hook.


## Follow-up implementation: scoped Iris sampler reservation

The earlier "no reservation mixin" status above describes the state at the time of that audit and is superseded by the implementation now present in this branch.

`IrisExtendedShaderSamplerReservationMixin` modifies the reserved-set argument at the exact `ExtendedShader` constructor call to `ProgramSamplers.builder`. The constructor's shader-name argument is captured with MixinExtras `@Local(argsOnly = true)`, then checked against the active same-thread factory scope. Ordinary Iris shaders are unchanged; only the positively scoped RenderCore Flywheel program reserves T4/T5/T6.

A source-level reinspection found and corrected a critical parameter misunderstanding before enabling the hook: Iris calls `ProgramSamplers.builder(this.getId(), WORLD_RESERVED_TEXTURE_UNITS)`. The first argument is the GL program handle, not the available texture-unit count. The hook now reads the fragment-stage allocation limit from `SamplerLimits.get().getMaxTextureUnits()`, exactly as Iris' own Builder does. The Mixin plugin gates application on that API's exact method descriptors as well as the constructor and reserved-field ABI.

`IrisExtendedShaderSamplerMixinBytecodeSmokeTest` verifies the target constructor's first argument producer, the sampler-limit source used by the Mixin, exact injection descriptors, and args-only name capture. It is included in Gradle `check`. CI success confirms compile and bytecode smoke tests only; no in-game GL validation is claimed. The renderer gate remains closed.
