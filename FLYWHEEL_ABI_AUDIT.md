# Flywheel 1.0.7 ABI Audit

## Executive Summary

The current Flywheel `1.21.1/dev` source declares `NeoforgeMeshEmitter` with the two public `putBulkData` overloads that Colorwheel's NeoForge `v10006` mixin targets. The descriptors embedded in the mixin exactly match those source declarations. Colorwheel selects `v10006` for every parsed Flywheel library version greater than or equal to `1.0.6`, so a version string `1.0.7-48` selects this hook family.

This is a **source-level match, not a verified ABI for the exact `1.0.7-48` binary**. The exact artifact is published in the Create Maven repository (coordinates: `dev.engine-room.flywheel:flywheel-neoforge-1.21.1:1.0.7-48`) and is indexed as an 854 KB JAR, but the available retrieval path in this audit environment did not provide the binary for inspection. No immutable upstream source revision mapped to build 48 was identified. Therefore, exact bytecode access flags, emitted descriptors, and local-variable tables remain unverified. No source-level descriptor mismatch was found.

The main compatibility risk is fail-open injection configuration: the version selector has no upper bound, and the emitter injections use `require = 0` with `LocalCapture.CAPTURE_FAILSOFT`. A future ABI or local-layout change can silently disable one or more hooks while Colorwheel still treats the version as supported. Cleanup is also injected only after the delegated call returns normally.

## 1. Scope and Evidence Levels

This report compares:

- Flywheel's public `1.21.1/dev` source at commit `b6181168d8669210eb22ab094b000dae244da704`, whose `gradle.properties` declares Flywheel `1.0.7`.
- Colorwheel tag `1.3.3+1.21.1`, commit `268455efe76666bb67300200d07a5ba02f680844`, including its NeoForge `v10006` Mixin hooks.
- The requested Flywheel `1.0.7-48` and Iris `1.8.14-beta.1` runtime versions, for which an exact artifact-to-source mapping was not available.

**Verified from source** means the claim is visible in the pinned source tree. It does not imply the exact release JAR was inspected. **Unverified** means the release binary or its corresponding source revision was not available to compare.

## 2. Flywheel ABI

### 2.1 Type and access declarations in the available 1.0.7 source

`neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/NeoforgeMeshEmitter.java` declares:

- `public class NeoforgeMeshEmitter extends MeshEmitter implements VertexConsumer`.
- A package-private constructor.
- Two public `putBulkData` methods.
- A private `getBuffer(BakedQuad)` helper returning `BufferBuilder`.

The superclass in `common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitter.java` is package-private. It manages its `BufferBuilder` instances but does not declare either `putBulkData` overload. Thus the relevant methods are declared directly on `NeoforgeMeshEmitter`, not inherited from `MeshEmitter`.

### 2.2 Descriptors and source-derived local slots

| Method | JVM descriptor | Access in source | Source-derived `BufferBuilder` local slot |
|---|---|---|---:|
| `putBulkData(PoseStack.Pose, BakedQuad, float red, float green, float blue, float alpha, int packedLight, int packedOverlay)` | `(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFII)V` | `public` | 9 |
| `putBulkData(PoseStack.Pose, BakedQuad, float[] brightness, float red, float green, float blue, float alpha, int[] lightmap, int packedOverlay, boolean readAlpha)` | `(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;[FFFFF[IIZ)V` | `public` | 11 |

Slot numbers above are derived from the source method parameters and the local declaration `BufferBuilder bufferBuilder = getBuffer(quad)`: slot 0 is `this`, followed by each JVM argument slot. They are **not a `javap`-verified LocalVariableTable**. The exact binary's debug metadata, compiler output, and Mixin local analysis remain unverified.

The source methods delegate to the corresponding `BufferBuilder.putBulkData` overload when the selected buffer is non-null. The Colorwheel Mixin's target-call descriptors match those calls. Parameter names are not part of JVM descriptors; for example, Colorwheel calls the final boolean `readExistingColor`, while the Flywheel source names it `readAlpha`.

## 3. Colorwheel `v10006` Assumptions

The Colorwheel 1.21.1 NeoForge configuration lists `flw.v10006.NeoforgeMeshEmitterMixin`. The mixin targets `dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter` and injects at the two `BufferBuilder.putBulkData` invocation sites using the exact descriptors above.

`MixinPlugin.shouldApplyMixin` compares the parsed Flywheel library version against `1.0.6` and applies `v10006` when the version is greater than or equal to that value. `ClrwlNeoForgeXplat` parses the first three numeric components from the mod/API version string and selects the greater of the API and backend versions. Consequently, `1.0.7-48` parses as `1.0.7` and selects `v10006`; the `-48` suffix does not constrain the Mixin family.

The tagged Colorwheel source declares `flywheel_version = 1.0.6` and `iris_version = 1.8.8`. Its hooks therefore document the expected ABI and compile-time baseline, but do not by themselves prove the exact Flywheel `1.0.7-48` or Iris `1.8.14-beta.1` runtime ABI.

### 3.1 Compatibility matrix

| Target | Evidence | Assessment |
|---|---|---|
| Flywheel 1.0.6 | Colorwheel `1.3.3+1.21.1` declares `flywheel_version = 1.0.6`; the `v10006` hooks specify the target class, descriptors, and buffer calls. No 1.0.6 binary was inspected. | Expected baseline for `v10006`; source-level hook contract is clear, exact binary ABI unverified here. |
| Flywheel 1.0.7-48 | Version selector parses the version to `1.0.7` and selects `v10006`. Available Flywheel `1.21.1/dev` source declares both matching overloads and target class. The exact `-48` artifact/source mapping was unavailable. | No mismatch in the available source comparison; exact build-specific ABI is **not verified**. |
| Colorwheel `v10006` | Pinned Colorwheel NeoForge source uses exact overload descriptors, target invocation descriptors, and local `BufferBuilder` capture. Its selector applies to all versions `>= 1.0.6`. | The hooks assume a wider ABI range than the source evidence establishes. Runtime validation is needed for `1.0.7-48`. |
| Iris 1.8.14-beta.1 | No matching immutable release tag/source mapping was found. The current Iris `1.21.1` branch reports base `MOD_VERSION = 1.8.14`, but does not identify the requested beta build. Colorwheel's pinned source depends on Iris `1.8.8`. | Exact beta compatibility is **unverified**. The source-level interface and integration assumptions are described below. |

## 4. Fragile or Unsafe Mixin Points

### FLYWHEEL-ABI-01 — Unbounded version-family selection

- **Severity:** Medium
- **Location:** Colorwheel `common/src/main/java/dev/djefrey/colorwheel/MixinPlugin.java`, `shouldApplyMixin`; `neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/ClrwlNeoForgeXplat.java`, `getFlywheelLibVersion`.
- **Scenario:** Any Flywheel version parsed as `>= 1.0.6`, including `1.0.7-48` and future versions, selects `v10006`. The selector does not verify the target methods or limit the family to known-compatible releases.
- **Impact:** If a later Flywheel release changes the emitter class, overload descriptor, invocation target, or local flow, the selected Mixin may be partially or wholly ineffective.
- **Why current protection is insufficient:** Version comparison checks only the first three numeric components; it is not an ABI/capability check. `@Pseudo` makes the target optional but does not establish that the expected methods exist.
- **Recommendation:** Gate integration on a tested version/ABI allowlist or perform explicit class/method/invocation capability checks before enabling the adapter. Do not equate “version >= 1.0.6” with “same ABI.”
- **Confidence:** Confirmed selector behavior from source; failure for `1.0.7-48` is not confirmed.

### FLYWHEEL-ABI-02 — Fail-open exact-descriptor injections

- **Severity:** Medium
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`, both `putBulkData` begin/end injection pairs.
- **Scenario:** A target method or delegated invocation changes, or the method remains but its invocation site no longer matches the specified `BufferBuilder.putBulkData` descriptor.
- **Impact:** Iris block metadata setup/cleanup can silently stop running for one overload or both, yielding incomplete vertex metadata when those hooks are needed.
- **Why current protection is insufficient:** All four injections use `require = 0`; the two capture points also use `LocalCapture.CAPTURE_FAILSOFT`. A missing target or failed local capture is therefore not guaranteed to fail startup.
- **Recommendation:** Validate the actual transformed target for each supported Flywheel ABI. For a required integration, enforce expected injection counts and fail initialization of that adapter with an explicit compatibility diagnostic rather than silently proceeding with partial hooks.
- **Confidence:** Confirmed injection configuration; impact depends on the exact artifact and affected rendering path.

### FLYWHEEL-ABI-03 — Local `BufferBuilder` capture is compiler/layout-sensitive

- **Severity:** Low
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`, `LocalCapture.CAPTURE_FAILSOFT` handlers; Flywheel `NeoforgeMeshEmitter.putBulkData`.
- **Scenario:** A compiler or source change alters the local variable's scope/type/flow, or another transformation changes locals at the injection point, even when the method descriptor remains unchanged.
- **Impact:** The injected handlers may fail local capture and be skipped, or capture behavior may diverge from the source-derived expectation.
- **Why current protection is insufficient:** The mixin relies on a captured local `BufferBuilder`; the exact `1.0.7-48` LocalVariableTable and transformed bytecode have not been inspected. `CAPTURE_FAILSOFT` permits a non-fatal failure.
- **Recommendation:** Inspect the exact binary and transformed class with `javap -p -s -v`/Mixin diagnostics, and validate the captured local at both invocation sites. Prefer an explicit accessor/adapter seam over local capture if the integration can be redesigned.
- **Confidence:** Source-derived slot expectations; exact local-variable layout unverified.

### FLYWHEEL-ABI-04 — Cleanup is only injected after normal return

- **Severity:** Low
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`, `injectEnd_putBulkDataA/B` at `At.Shift.AFTER`.
- **Scenario:** `BufferBuilder.putBulkData` throws after the matching begin hook has called `BlockSensitiveBufferBuilder.beginBlock`.
- **Impact:** The matching `endBlock` call is not reached for that invocation. Stale block metadata may remain in the buffer until later state changes; persistence and visible consequences require runtime confirmation.
- **Why current protection is insufficient:** The pair is implemented as separate before/after injections, not a `try/finally` around the delegated call.
- **Recommendation:** Make metadata cleanup exception-safe, or prove that the target call cannot throw after setup. Any cleanup strategy must preserve the original exception.
- **Confidence:** Control flow is confirmed from source; occurrence and rendering impact are runtime-dependent.

### FLYWHEEL-ABI-05 — Iris interface version assumption

- **Severity:** Low
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`; Iris `BlockSensitiveBufferBuilder`.
- **Scenario:** The exact Iris `1.8.14-beta.1` interface differs from the compile-time `1.8.8` baseline used by the pinned Colorwheel source, and Iris invokes an added interface method on the mixed-in emitter.
- **Impact:** The Colorwheel Mixin implements `beginBlock` and `endBlock`. The current Iris `1.21.1` branch also declares `overrideBlock`, `restoreBlock`, and `ignoreMidBlock`; an invocation of an unimplemented interface method on the emitter could fail with `AbstractMethodError`.
- **Why current protection is insufficient:** The exact beta source mapping was not found. The current Iris branch is not proof of the beta artifact, and Colorwheel's dependency baseline is `1.8.8`. No source evidence found here shows those three additional methods being invoked on this emitter.
- **Recommendation:** Verify the exact Iris beta interface and call sites, then ensure the mixed-in emitter provides every method that Iris can dispatch to it, or avoid claiming that it implements the broader interface.
- **Confidence:** Interface shape is confirmed in current Iris source; mismatch or runtime failure for the requested beta is unverified.

### FLYWHEEL-ABI-06 — Terrain flag reset depends on `end`

- **Severity:** Low
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`, `injectBeginTerrain` and `injectEndTerrain`.
- **Scenario:** `prepareForBlock` returns and sets `colorwheel$isTerrain = true`, then `end` does not complete normally.
- **Impact:** The flag can remain true for subsequent work performed by the same emitter. Whether the emitter is reused on this path is not established by this source comparison.
- **Why current protection is insufficient:** The reset is injected at `end`'s `TAIL` and uses `require = 0`; there is no exception/finally reset.
- **Recommendation:** Tie the flag to a lifecycle that is guaranteed to close, and verify exception and reuse behavior in the target build.
- **Confidence:** Injection/control flow confirmed; emitter reuse and resulting impact unverified.

## 5. Iris Compatibility Assumptions

Colorwheel's NeoForge hook imports `net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder`, applies it to the Flywheel emitter, and calls only `beginBlock(...)` and `endBlock()` in the emitter-specific methods. The Iris `1.21.1` source currently available defines those methods plus `overrideBlock(int)`, `restoreBlock()`, and `ignoreMidBlock(boolean)`. Iris's `MixinBufferBuilder` implements the interface on `BufferBuilder`.

The official Iris `1.21.1` branch at `12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3` has `MOD_VERSION = "1.8.14"`, introduced in commit `eb7afb99f747cc8ed5ee4072119539035d33cefd`; however, that does not identify the requested `1.8.14-beta.1` artifact. The exact beta source/binary was not located. Colorwheel's pinned source declares Iris `1.8.8`, so it is not direct validation of `1.8.14-beta.1`.

No conclusion that Iris `1.8.14-beta.1` is incompatible is supported by the available source. The interface/call-site uncertainty is a compatibility risk requiring exact source or runtime verification.

## 6. Recommended Fail-Closed Adapter Contract

1. **Declare supported ABI tuples explicitly:** Minecraft/loader, Flywheel backend version, Flywheel API version when present, and Iris capability/version. Do not treat all `>= 1.0.6` releases as equivalent by default.
2. **Verify before applying hooks:** Confirm the expected emitter class, public methods and exact descriptors, plus exactly one expected delegated invocation per overload. Confirm the local `BufferBuilder` can be resolved at each injection site.
3. **Apply atomically:** Enable the emitter adapter only if every required check succeeds. On mismatch, disable this optional adapter as a whole and report the unsupported runtime clearly; do not silently apply only some of the hooks.
4. **Validate interface compatibility:** Ensure every Iris interface method that can be called on the emitter has a concrete implementation. Do not rely only on `@Pseudo` or interface presence.
5. **Make paired state changes exception-safe:** If begin/end metadata handling remains necessary, guarantee cleanup on exceptional exits while preserving the original exception.
6. **Exercise the exact released artifacts:** Keep the verified descriptors and transformed-class/injection evidence associated with the exact dependency build, not only a moving development branch.

## 7. Required Runtime / Binary Checks

1. Obtain the exact Flywheel `1.0.7-48` JAR and run `javap -p -s -v` on `NeoforgeMeshEmitter` and `MeshEmitter`; record access flags, declared methods, descriptors, superclass, and LocalVariableTable entries.
2. Apply the Colorwheel `v10006` mixin with the exact Flywheel artifact and inspect Mixin diagnostics/transformed bytecode to confirm all four injections match once and both captured locals resolve as `BufferBuilder`.
3. Run a small block-model build with both `putBulkData` overloads under Iris `1.8.14-beta.1`; verify `beginBlock`/`endBlock` behavior and that no unsupported interface method is dispatched on the emitter.
4. Exercise a controlled exceptional exit from the delegated `BufferBuilder.putBulkData` call and inspect whether metadata is cleared before the exception propagates.
5. Repeat with the Flywheel API module absent/present and with the nearest unsupported Flywheel version to verify that the adapter either fully enables or explicitly declines compatibility.

No runtime tests were run for this documentation-only audit.

## 8. References

### Flywheel

- [Flywheel `1.21.1/dev` source snapshot (`b6181168`)](https://github.com/Engine-Room/Flywheel/tree/b6181168d8669210eb22ab094b000dae244da704)
- [`NeoforgeMeshEmitter.java`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/NeoforgeMeshEmitter.java#L15-L68)
- [`MeshEmitter.java`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitter.java#L16-L71)
- [`gradle.properties`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/gradle.properties#L8-L26)

### Colorwheel

- [Colorwheel tag `1.3.3+1.21.1`, commit `268455efe76666bb67300200d07a5ba02f680844`](https://github.com/djefrey/Colorwheel/tree/268455efe76666bb67300200d07a5ba02f680844)
- [NeoForge `NeoforgeMeshEmitterMixin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java#L19-L159)
- [`MixinPlugin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/MixinPlugin.java#L11-L58)
- [`ClrwlNeoForgeXplat.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/ClrwlNeoForgeXplat.java#L48-L129)
- [`gradle.properties`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/gradle.properties#L11-L31)
- [`colorwheel.neoforge.mixins.json`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/resources/colorwheel.neoforge.mixins.json#L1-L19)

### Iris

- [Iris `1.21.1` branch snapshot (`12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3`)](https://github.com/IrisShaders/Iris/tree/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3)
- [`BlockSensitiveBufferBuilder.java`](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/vertices/BlockSensitiveBufferBuilder.java#L1-L13)
- [`MixinBufferBuilder.java`](https://github.com/IrisShaders/Iris/blob/12ea3bf16b39c0a70ec31dc9de1483c77bd3ccc3/common/src/main/java/net/irisshaders/iris/mixin/vertices/MixinBufferBuilder.java#L190-L222)
- [Commit setting Iris `MOD_VERSION` to `1.8.14`](https://github.com/IrisShaders/Iris/commit/eb7afb99f747cc8ed5ee4072119539035d33cefd)


## 4.1 Additional confirmed issue — inherited terrain lifecycle selectors

The earlier FLYWHEEL-ABI-06 entry described a reset that depends on end() being reached. That is incomplete: the target-resolution behavior in the Mixin version used by NeoForge 21.1.265 indicates that both terrain lifecycle injections are not selected in the first place.

Colorwheel's NeoforgeMeshEmitterMixin targets NeoforgeMeshEmitter and declares @Inject(method = "prepareForBlock", ...) and @Inject(method = "end", ...). In the inspected Flywheel source, both methods are declared by its superclass MeshEmitter; they are inherited by NeoforgeMeshEmitter, not declared in that target class.

Mixin 0.8.7's injector selector implementation makes the relevant behavior explicit:
- TargetSelectors.findRootTargets() iterates only this.targetClassNode.methods while selecting the root target methods.
- TargetSelectors.findMethod() likewise searches only this.targetClassNode.methods.
- Neither search walks the Java superclass hierarchy.
- The source is pinned at [TargetSelectors.java, Mixin 0.8.7](https://github.com/SpongePowered/Mixin/blob/0.8.7/src/main/java/org/spongepowered/asm/mixin/injection/selectors/TargetSelectors.java#L210-L322).

NeoForge 21.1.265 uses the Mixin 0.8.7 family (net.fabricmc:sponge-mixin:0.16.4+mixin.0.8.7); see its [dependency metadata](https://mvnrepository.com/artifact/net.neoforged/neoforge/21.1.265/dependencies). The exact user's runtime log should still be captured in the test build, but this is the expected transformer implementation for the target loader version.

**Conclusion:** for this target class and Mixin 0.8.7, the inherited-only prepareForBlock and end selectors do not resolve to the superclass declarations. Their require = 0 setting allows the missing target to be silently accepted. Therefore:
- colorwheel$isTerrain = true in the prepareForBlock injection is not applied;
- colorwheel$isTerrain = false in the end injection is not applied either;
- the earlier exception/reset/reuse scenario is secondary: the lifecycle toggles are absent even on the ordinary path.

This is a source/transformer-level finding, not a captured runtime trace from the packaged mod stack. The exact Flywheel 1.0.7-48 binary still needs inspection to verify that its method ownership has not changed from the inspected 1.21.1/dev source.

**Recommended correction:** move the lifecycle hooks to a mixin targeting the class that actually declares the methods (MeshEmitter), if the package-private target can be safely targeted by name in the selected Mixin configuration, or choose another verified injection seam that exists directly on NeoforgeMeshEmitter. Add a transformed-class test that asserts the lifecycle hooks are present and execute exactly once. Do not merely change require while leaving the target selector unchanged.

### Revised status for FLYWHEEL-ABI-06

- **Severity:** Medium (the intended terrain classification is not established by these hooks).
- **Confidence:** High for Mixin 0.8.7 target-selection semantics and the inspected source method ownership; exact packaged Flywheel bytecode and runtime transformation remain unverified.
- **Impact caveat:** the practical rendering consequence depends on how Colorwheel consumes colorwheel$isTerrain elsewhere; do not infer a specific visual artifact without tracing that consumer or running a targeted test.


### 4.2 Trace of the terrain flag consumer and the separate manager mixin

A follow-up trace confirms that the emitter-local terrain flag is not merely diagnostic state. In Colorwheel's NeoforgeMeshEmitterMixin, the field is passed to ColorwheelBufferBuilder.clrwlBeginBlock(..., colorwheel$isTerrain, ...). Colorwheel's BufferBuilderMixin stores that boolean and uses it when writing Iris MID_BLOCK_ELEMENT metadata: when the flag is true it writes the block's light-emission value; when false it writes -1.

Sources:
- [NeoforgeMeshEmitterMixin.java](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java)
- [BufferBuilderMixin.java](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/mixin/mc/BufferBuilderMixin.java)

Colorwheel also has a distinct MeshEmitterManagerMixin targeting Flywheel's MeshEmitterManager. That class directly declares prepareForBlock() and end(), so those manager-level injections do have matching methods in the inspected Flywheel source. However, the mixin's boolean is stored on the manager and exposed through MeshEmitterManagerAccessor.colorwheel$isTerrain(). A repository-wide code search of the pinned Colorwheel tag found no call site of that accessor outside its declaration and implementation. It does not set the separate colorwheel$isTerrain field on NeoforgeMeshEmitterMixin.

Therefore, the manager mixin does not repair the missing emitter-level lifecycle state in the inspected v10006 path. The likely functional consequence is that the emitter passes false to clrwlBeginBlock for terrain, so BufferBuilderMixin writes -1 instead of the block light-emission value into the mid-block element for those Flywheel vertices. This is a source-derived consequence; the visible shader/rendering symptom still requires a runtime test with an Iris shader that consumes the relevant mid-block data.

This narrows the finding: the missing hooks are not proven to break all block metadata or all Flywheel rendering. They specifically appear to disable Colorwheel's terrain-specific mid-block emission value on this emitter path.


### 4.3 Minimal source-level remediation design (not implemented)

The method ownership suggests a narrow repair that avoids relying on inherited-method injection against the subclass:

1. Add a dedicated Mixin targeting the declaring superclass by string target: dev.engine_room.flywheel.lib.model.baked.MeshEmitter.
2. Put the terrain boolean on that superclass Mixin (or expose it through a small accessor interface implemented by the superclass Mixin).
3. Inject prepareForBlock() and end(...) on this declaring class, with required injection counts validated against the exact Flywheel ABI.
4. In NeoforgeMeshEmitterMixin.colorwheel$beforePutBulkData, read the inherited state through the accessor rather than maintaining a second subclass-only flag.
5. Keep the existing MeshEmitterManagerMixin state separate unless a real consumer is added; it is not a substitute for per-emitter state.

Why this is structurally preferable:
- MeshEmitter.prepareForBlock() and MeshEmitter.end(...) are actual declarations in the inspected Flywheel source.
- MeshEmitterManager.prepareForBlock() iterates all emitter instances and invokes each emitter's prepareForBlock().
- MeshEmitterManager.end() iterates the same emitters and invokes each emitter's end(...).
- Thus a Mixin on the declaring emitter superclass would toggle state on each actual emitter instance, rather than a single manager-level flag.

Caveats before implementation:
- MeshEmitter is package-private. A string-target Mixin may target it, but the exact Mixin/NeoForge environment must be validated; source-level feasibility is not a runtime guarantee.
- The end(...) injection should reset in a finally-safe way if any relevant code path can throw before the injected point. A HEAD reset may be safer than TAIL for state cleanup, but only after verifying that all meshes have consumed the state before end() begins.
- The superclass Mixin must not duplicate or shadow a second colorwheel$isTerrain field on the subclass.
- Build a transformed-bytecode test that confirms both hooks are present on MeshEmitter, then a runtime test that checks terrain and non-terrain values reaching ColorwheelBufferBuilder.clrwlBeginBlock.
- Verify against the exact Flywheel 1.0.7-48 JAR before calling this a version-compatible fix.

No runtime code was changed by this audit.
