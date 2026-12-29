# Colorwheel / MakeUp Fallback Audit

**Scope:** Minecraft 1.21.1, NeoForge, Iris shaderpacks, Flywheel 1.0.x. This is a source-level compatibility audit to inform RenderCore's future Flywheel–Iris bridge. It does not install or modify any user mods and does not change runtime code.

## Executive summary

- MakeUp Ultra Fast is not listed among Colorwheel's currently officially supported shaderpacks and is not among the shaderpacks named in the current Colorwheel-Patcher support list.
- This does not mean MakeUp cannot work. In the Colorwheel developer's October 2025 announcement for fallback mode, the developer explicitly listed MakeUp Ultra Fast among shaderpacks tested with no major issues in that best-effort mode.
- Colorwheel 1.3.3 for MC 1.21.1 enables fallback mode by default. This is materially different from the original 1.1.0 behavior, where fallback was opt-in.
- Fallback is not equivalent to native shaderpack support: it reuses existing Iris shader programs and omits parts of Colorwheel's full material/fog/light/OIT shader composition. The upstream project explicitly warns that rendering issues remain possible.
- Colorwheel's shader-aware backend can remain eligible in fallback mode. Therefore the vanilla Flywheel instancing-to-off behavior observed with a shaderpack is not inevitable: it is what happens without a shader-aware backend such as Colorwheel or an equivalent integration.
- For RenderCore, MakeUp is a useful best-effort fallback test target, not a pack that should be advertised as fully supported without runtime validation.

## Evidence and source snapshot

Colorwheel source inspected on branch 1.21.1/dev, commit:

268455efe76666bb67300200d07a5ba02f680844

Relevant source files:
- common/src/main/java/dev/djefrey/colorwheel/ClrwlBackend.java
- common/src/main/java/dev/djefrey/colorwheel/mixin/iris/ProgramSetMixin.java
- common/src/main/java/dev/djefrey/colorwheel/compile/ClrwlPrograms.java
- common/src/main/java/dev/djefrey/colorwheel/compile/ClrwlPipelines.java
- common/src/main/java/dev/djefrey/colorwheel/shaderpack/ClrwlProgramId.java
- common/src/main/java/dev/djefrey/colorwheel/compile/transform/ClrwlTransformPatcher.java
- neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java

Public release evidence:
- Colorwheel 1.3.3 NeoForge 1.21.1 release notes say fallback mode is now enabled by default.
- Current Colorwheel description lists officially supported shaderpacks and separately lists third-party patched packs. MakeUp is not in either list.
- In the developer's October 12, 2025 fallback-mode announcement, MakeUp Ultra Fast is explicitly listed among packs tested without major issues in fallback mode. This is a historical developer test statement, not a guarantee for every current MakeUp version, Iris build, GPU, or mod combination.

## How fallback mode is selected

In ProgramSetMixin.injectInit:
1. Colorwheel attempts to load its own clrwl_gbuffers program.
2. If that program exists and is valid, Colorwheel loads its extension program family.
3. If it is absent/invalid, colorwheel$isFallbackMode is set to true.
4. It then resolves fallback Iris program sources for Colorwheel program IDs using their fallback mappings.

The fallback mappings in ClrwlProgramId include:
- Main gbuffers -> Iris Terrain
- Glint -> Iris ArmorGlint
- Translucent -> Iris Water
- Damaged block -> Iris DamagedBlock
- Shadow -> Iris Shadow
- Some specialized variants inherit a base Colorwheel program where applicable.

The result is a best-effort adaptation of existing shaderpack programs, not a shaderpack that implements Colorwheel's extension.

## What the fallback pipeline does and does not do

In ClrwlPrograms.createPipeline, the non-fallback pipeline composes Flywheel material fragment code, fog and light components, Iris compatibility code, the shaderpack's Colorwheel program, and the post-fragment/OIT path.

The fallback branch intentionally uses a smaller composition:
- Iris compatibility fragment code;
- the resolved existing Iris shader source;
- Colorwheel's pipeline fragment code;
- a fallback cutout/discard component.

It does not add the normal material fragment, fog, light, Colorwheel shaderpack extension, or full OIT composition used by the non-fallback branch. This is the technical reason fallback should not be described as equivalent to a pack with native Colorwheel support. The source also contains an explicit assumption in the fallback cutout component that output 0 is diffuse.

The shader transformation still maps common Iris/legacy inputs to Flywheel vertex inputs (including vertex position/color, light, mid-block and entity-related attributes), but this automated translation cannot recreate shaderpack-specific behavior that was never expressed through Colorwheel's extension.

## Why the custom backend can remain active

ClrwlBackend.isUsingCompatibleShaderPack returns true when an Iris pack is loaded and does not reject the pack merely because its ProgramSet is in fallback mode. It can emit an incompatibility warning, but fallback remains an eligible path.

The registered Colorwheel backends then apply capability gates:
- Instancing: GlCompat.SUPPORTS_INSTANCING && isUsingCompatibleShaderPack()
- Indirect: GlCompat.SUPPORTS_INDIRECT && isUsingCompatibleShaderPack() && hasEnoughShaderStorageUnits()

On non-Intel drivers, indirect receives higher priority than instancing when supported. The indirect path additionally checks the combined Colorwheel/Iris SSBO binding requirement against the hardware limit.

This provides a concrete explanation for the distinction in RenderCore diagnostics:
- Vanilla Flywheel suppresses its native instancing/indirect backends while a shaderpack is active.
- A shader-aware backend can register a separate backend that remains eligible and uses an adapted shader path.
- Merely detecting Iris or declaring shaderpack support in RenderCore provider metadata does not implement that path.

## RenderCore implications

1. Separate support levels in diagnostics. Report at least: no shader-aware bridge; native Colorwheel-extension pack; best-effort fallback pack; backend rejected by GL/SSBO capability; shader compilation failure.
2. Do not label MakeUp as officially supported. Record it as a historically developer-tested fallback candidate, with current target-stack runtime validation still required.
3. Keep fallback visibly distinct. A fallback backend should log its selected mode and warn that shaderpack effects may be incomplete. Never silently claim native support.
4. Do not disable the ordinary OpenGL path. Failure to initialize an Iris/Flywheel adapter must fall back independently without breaking RenderCore's regular OpenGL presentation, GUI, FancyMenu, HUD, or input.
5. Do not copy Colorwheel's internal hooks blindly. The upstream implementation is coupled to Flywheel's engine, Iris pipeline/program classes, vertex formats, render/shadow lifecycle, and shader composition. It is an architectural reference, not a stable public API.
6. Keep the Flywheel ABI question separate. This report does not verify the exact Flywheel 1.0.7-48 binary or resolve the inherited-method Mixin concern documented in the separate ABI audit.

## Suggested MakeUp validation matrix

Use a controlled test build and record the exact MakeUp archive, Iris build, Flywheel jar/version/owning mod, GPU/driver, and Colorwheel/bridge version.

| Test | What to verify |
|---|---|
| Static opaque contraption | Geometry, block light, normals, mid-block values |
| Moving contraption / Sable sub-level | No disappearing or transparent moving visuals |
| Translucent parts and train windows | Correct sorting/blending and water visibility |
| Entity/block-entity shadows | Shadow pass inclusion and expected toggles |
| Create lighting / emissive parts | No missing light or material-specific behavior |
| Shader reload / dimension change | Backend re-selection, resource cleanup, no stale programs |
| Unsupported shaderpack fallback | Clear warning and no hard crash if a shader program cannot compile |

Do not treat one successful scene as proof of full shaderpack compatibility.

## Evidence limitations

- The source audit is pinned to the upstream branch commit above, not a bytecode inspection of the exact Colorwheel 1.3.3 release JAR.
- The developer's MakeUp fallback test statement is historical and does not identify the exact MakeUp archive/build or the complete hardware/mod stack used.
- No current runtime test was performed with the user's Minecraft instance.
- This report does not establish that MakeUp works correctly with the user's exact Iris 1.8.14-beta.1, Flywheel 1.0.7-48, Veil, Sable, DH, Create Aeronautics, and GTX 1650 driver combination.
