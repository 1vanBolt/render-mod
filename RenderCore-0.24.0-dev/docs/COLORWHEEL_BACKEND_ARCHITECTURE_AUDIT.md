# Colorwheel 1.21.1 Backend Architecture Audit

## Status

Source-level architecture audit only. No Colorwheel JAR was installed, no RenderCore production code was changed, and no Minecraft runtime test was performed.

Audited upstream branch: djefrey/Colorwheel, branch 1.21.1/dev. The public release listing separately identifies Colorwheel 1.3.3 for NeoForge 1.21.1. Do not treat this branch as byte-for-byte proof of the published release artifact.

## Executive finding

Colorwheel is a concrete reference for the architectural gap identified in RenderCore's Flywheel/Iris work: it registers its own Flywheel Backend objects and supplies a complete custom Flywheel Engine plus backend-specific draw managers. It does not merely force the stock Flywheel GPU backend predicates to return true, and it does not depend on RenderCore's current per-draw wrapper helper.

The design:

- ClrwlBackend registers two SimpleBackend instances: colorwheel:instancing and colorwheel:indirect.
- Each backend's engineFactory constructs ClrwlEngine with a distinct DrawManagerFactory.
- ClrwlEngine implements Flywheel's Engine through Colorwheel's ExtendedEngine contract and owns frame planning, visualization contexts, light/environment storage, render-origin updates, Iris pipeline selection, pass dispatch, cleanup, and fallback.
- The draw managers own shader programs, framebuffers, material submission, and backend-specific instancing/indirect draw execution.
- Colorwheel shaderpack programs are a first-class extension contract. It reads a Colorwheel program family from the shaderpack and can fall back to selected existing programs; this is not equivalent to injecting Flywheel's normal generated fragment into an Iris shaderpack program.

## Backend registration and selection

Source: common/src/main/java/dev/djefrey/colorwheel/ClrwlBackend.java.

The instancing backend is registered with SimpleBackend.builder(), an engineFactory that constructs ClrwlEngine with ClrwlInstancedDrawManager, priority 500, and a support predicate requiring GlCompat.SUPPORTS_INSTANCING plus Colorwheel's current-pack predicate. Its registry ID is colorwheel:instancing.

The indirect backend is registered similarly, but constructs ClrwlIndirectDrawManager, requires GlCompat.SUPPORTS_INDIRECT, a compatible/fallback-accepted shaderpack, and sufficient shader-storage binding capacity. Its priority provider deliberately de-prioritizes indirect on Intel and favors it on other drivers. This is a useful policy pattern, not a value RenderCore should copy blindly.

Both backend objects are static fields. Colorwheel.init(hasFlywheel) calls ClrwlBackend.init(); class initialization evaluates the static field initializers, which perform the actual register(...) calls. The init() method itself is empty. This loading-order detail must be verified before adopting a similar registration trigger.

## Engine lifecycle and Iris ownership

Source: common/src/main/java/dev/djefrey/colorwheel/engine/ClrwlEngine.java.

The engine is not a thin adapter around the stock Flywheel engine. It owns:

- Iris current shaderpack and dimension-specific ProgramSet capture at engine construction;
- a backend-specific draw manager created from ShaderSources, ShaderPack, ProgramSet, and fallback-mode state;
- Flywheel frame-plan composition with light-storage work;
- render-origin tracking and invalidation;
- visualization contexts and instancer providers for world, block-entity, entity, and embedded visuals;
- frame preparation, shadow culling, Iris pipeline lookup, solid/translucent/shadow pass dispatch, and crumbling dispatch;
- GL state restoration around render and crumbling entry points;
- deletion of draw manager, light storage, and environment storage;
- fallback that requests a world renderer rebuild if the Iris pipeline is unexpected or drawing fails.

The engine dispatches to IrisRenderingPipeline and explicitly separates shadow, solid, and translucent contexts. This is the scale of lifecycle ownership required for a real Iris-native backend.

## Draw-manager split

Colorwheel has independent instancing and indirect draw managers. The indirect manager owns its indirect buffers, storage-buffer bindings, shader programs, framebuffers, depth-pyramid/culling path, and pass submission. The instancing manager has a separate instance texture and instanced draw path.

This is the key contrast with the existing RenderCore helpers audited in PR #78: those helpers model a narrow per-draw uniform bridge, while Colorwheel provides a full backend-specific submission pipeline. The Colorwheel indirect path is therefore an architectural reference for the missing Flywheel indirect ABI integration, not evidence that RenderCore's existing helper can be adapted by changing a few uniforms.

Colorwheel's draw managers also own material-to-program keying, per-draw material state, framebuffer selection, Iris pass-specific uniforms, and lifecycle of pipeline-specific resources. RenderCore must not assume that Flywheel's IndirectCullingGroup.submit path can be intercepted and repaired solely at the fragment-link boundary.

## Shaderpack contract and fallback

Source: common/src/main/java/dev/djefrey/colorwheel/mixin/iris/ProgramSetMixin.java and ClrwlBackend.java.

Colorwheel reads dedicated Colorwheel shaderpack programs during Iris ProgramSet construction. If the required Colorwheel base program exists, it loads the associated program family and optional shadow-distortion compute program. If not, it marks the pack as fallback mode and resolves a limited fallback program chain from existing Iris programs.

Backend support is gated on whether an Iris pack is loaded and whether the selected program set is in Colorwheel fallback mode / accepted by configuration. Storage-buffer binding capacity is checked against Iris pack buffer-object bindings before the indirect backend is considered supported.

This is not proof that arbitrary shaderpacks render correctly. The current upstream Colorwheel listing's official shaderpack-support list does not include MakeUp. A third-party mirror claims MakeUp Ultra Fast was tested with Create, but that conflicts with the current official list and is not strong enough evidence to mark it supported. Treat MakeUp as unverified for this exact stack. Colorwheel's own documentation says shaderpacks need Colorwheel programs for native support; its Patcher can apply author-maintained patches, and fallback mode is an explicit compatibility path rather than a universal correctness guarantee.

## Target-version and environment caveats

The audited 1.21.1/dev Gradle properties declare:

- Minecraft 1.21.1;
- NeoForge 21.1.219;
- Iris 1.8.8;
- Flywheel 1.0.6;
- Create 6.0.10-280;
- Sable 1.1.3;
- Veil 3.6.2.

The user's target environment differs: NeoForge 21.1.265, Iris 1.8.14 beta.1, and the audited RenderCore Flywheel source snapshot is 1.0.7-48. The public Modrinth listing shows Colorwheel 1.3.3 for NeoForge 1.21.1 and says its 1.3.3 update includes a fix involving Emberlens >= 1.8.13 for the instancing backend, a Vista/indirect fix, and fallback mode enabled by default. These release notes are not a substitute for inspecting the exact 1.3.3 JAR or matching release source commit.

Do not claim compatibility with the user's precise mod stack until the exact artifact metadata, Iris/Flywheel binary contracts, Mixin application, shaderpack behavior, and OpenGL runtime have been tested.

## What RenderCore should take from this

1. Backend activation is a separate project layer. Define a RenderCore-owned Flywheel backend with an explicit engine lifecycle; do not keep trying to activate the stock backend by modifying only its support predicate.
2. Separate backend selection from shaderpack eligibility. Detect Iris pipeline presence, shaderpack program capability, OpenGL feature level, SSBO limits, and backend capability independently. Fail closed if any contract is missing.
3. Own the DrawManager contract. Instancing and indirect should have distinct submission implementations if their buffer/command ABIs differ. Do not route indirect draws through the current instancing uniform wrapper.
4. Use Iris pass/framebuffer ownership explicitly. Treat solid, translucent, shadow, crumbling, and OIT as separate capability tiers. Preserve/restore GL state and framebuffer contracts around each pass.
5. Treat shaderpack support as an explicit extension. A generic fallback can be useful, but it must be reported as fallback and validated per shaderpack. MakeUp must be a named test target, not assumed compatible.
6. Keep the first RenderCore backend narrow. Prefer a small solid opaque instancing tier on OpenGL first; defer indirect, OIT, crumbling, shadows, Sable, and unknown material roles until their contracts are separately implemented and tested.

## Licensing / implementation reuse

Colorwheel's repository states that its code is LGPL-3.0 and that it uses glsl-transformer under AGPL-3.0; it also contains code based on Flywheel under MIT. This audit is architectural analysis only. Do not copy or port Colorwheel implementation code into RenderCore without a separate license/dependency review, particularly for the AGPL-licensed transformer and any shaderpack patches (which the repository explicitly excludes from its code license statement).

## Sources

- Colorwheel README: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/README.md
- Backend registration: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/common/src/main/java/dev/djefrey/colorwheel/ClrwlBackend.java
- Engine lifecycle: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/common/src/main/java/dev/djefrey/colorwheel/engine/ClrwlEngine.java
- Iris ProgramSet integration: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/common/src/main/java/dev/djefrey/colorwheel/mixin/iris/ProgramSetMixin.java
- NeoForge dependency declarations: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/neoforge/build.gradle
- Version declarations: https://github.com/djefrey/Colorwheel/blob/1.21.1/dev/gradle.properties
- Colorwheel 1.3.3 NeoForge 1.21.1 release listing and official shaderpack list: https://www.curseforge.com/minecraft/mc-mods/colorwheel
- Third-party MakeUp test claim (not treated as authoritative): https://www.piglixmcmods.dev/resource/1254143
- Colorwheel architecture documentation: https://djefrey.github.io/colorwheel/whatis/colorwheel/
