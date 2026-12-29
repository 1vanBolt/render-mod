# Flywheel 1.0.7 ABI Audit

## Executive Summary

The current Flywheel `1.21.1/dev` source declares `NeoforgeMeshEmitter` with the two public `putBulkData` overloads that Colorwheel's NeoForge `v10006` mixin targets. Their descriptors match. A separate lifecycle issue is confirmed in the available source: the emitter mixin also injects into `prepareForBlock` and `end`, but both are declared only on the superclass `MeshEmitter`. Mixin 0.8.7 searches the target class's declared methods, not inherited methods; `require = 0` allows both hooks to be absent without an injection failure. On that source layout the emitter's `colorwheel$isTerrain` remains its initial `false`.

This is a **source-level finding, not a verified result for the exact `1.0.7-48` binary**. That artifact and an immutable source revision mapped to build 48 could not be obtained in this environment. Thus its class method table and the presence/absence of subclass overrides remain unverified. No runtime injection report is available. The separate `MeshEmitterManagerMixin` hooks target methods actually declared on the manager and are not affected by inherited-method resolution; however, the emitter mixin does not read the manager's flag.

The principal confirmed source-level concern is the inherited-method targeting combined with fail-open `require = 0`, which prevents the intended terrain flag transition on the inspected hierarchy. The two emitter overload hooks remain separately subject to optional local capture. No Iris `AbstractMethodError` is established: the available Iris source does not dispatch the other `BlockSensitiveBufferBuilder` methods on the Flywheel emitter.

## 1. Scope and Evidence Levels

This report compares:

- Flywheel's public `1.21.1/dev` source at commit `b6181168d8669210eb22ab094b000dae244da704`, whose `gradle.properties` declares Flywheel `1.0.7`.
- Colorwheel tag `1.3.3+1.21.1`, commit `268455efe76666bb67300200d07a5ba02f680844`, including its NeoForge `v10006` Mixin hooks.
- SpongePowered Mixin 0.8.7 source at commit `4053421aa10aaac6127d969028a29c94fe3054f6`. NeoForge 1.21.1 source declares `net.fabricmc:sponge-mixin:0.15.2+mixin.0.8.7`; the exact `21.1.219` artifact was not inspected to independently confirm its embedded dependency metadata.
- Iris `1.21.1` source at commit `eb7afb99f747cc8ed5ee4072119539035d33cefd`, where `MOD_VERSION` is `1.8.14`. This is not a verified source-to-artifact mapping for `1.8.14-beta.1`.
- The requested Flywheel `1.0.7-48` and Iris `1.8.14-beta.1` exact binaries, for which source/artifact mappings were not available.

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

### 3.1 Inherited-method injections and `require = 0`

In Flywheel `1.21.1/dev`, `MeshEmitter` declares `public void prepareForBlock()` and `public void end(ImmutableList.Builder<Model.ConfiguredMesh>)`. `NeoforgeMeshEmitter` extends `MeshEmitter` but does not override either method. The manager iterates its emitter instances and invokes these methods through the superclass API.

Mixin 0.8.7's `TargetSelectors.findRootTargets` scans `this.targetClassNode.methods` when resolving an `@Inject(method = "...")` selector. It does not walk the superclass hierarchy. `TargetClassContext.getTargetMethod` also requires the method node to belong to the target class node. Therefore, against the inspected class layout, the two method selectors in `NeoforgeMeshEmitterMixin` find no target methods. `InjectionInfo.parseRequirements` treats `require = 0` as zero required callbacks, and `TargetSelectors.validate` only rejects an empty match set when debug injector validation or a positive required count calls for it. With ordinary production settings, absence of these inherited targets is accepted and those injection callbacks are not installed.

This conclusion is confirmed for Mixin 0.8.7 and the inspected source hierarchy. It is not a claim about the exact Flywheel `1.0.7-48` class file until that binary is inspected; a subclass override in that exact build would change the result.

The effect is not merely an exceptional cleanup hole. On the inspected hierarchy, `NeoforgeMeshEmitterMixin.colorwheel$isTerrain` is initialized to `false` and neither transition runs, so it remains false throughout emitter reuse. The actual `prepareForBlock` method resets the emitter's buffer-selection cursor; the actual `end` builds meshes and clears internal buffer references. Neither operation updates the Mixin field. `colorwheel$beforePutBulkData` passes this field to `ColorwheelBufferBuilder.clrwlBeginBlock`; in Colorwheel's `BufferBuilderMixin`, that boolean controls whether block light emission is written to the Iris mid-block vertex field or replaced with `-1`. The supported source-level consequence is therefore missing terrain light-emission metadata on this emitter path; visible shader/render impact needs runtime testing.

The separate `MeshEmitterManagerMixin` targets `MeshEmitterManager.prepareForBlock()` and `MeshEmitterManager.end()`, both declared on that target class, so those selectors do match the inspected hierarchy. It maintains a different manager field and exposes an accessor. The NeoForge emitter mixin reads its own `colorwheel$isTerrain` field, not `MeshEmitterManagerAccessor.colorwheel$isTerrain()`, so manager-state updates do not repair the emitter flag in this source.

The other terrain setup path, NeoForge `flw.v10000.BakedModelBuffererMixin`, is not an alternate fix for Flywheel 1.0.7: Colorwheel's `MixinPlugin.shouldApplyMixin` selects `v10000` only for versions below 1.0.6, while the 1.0.7 source is routed to `v10006`. That legacy redirect uses `MeshEmitterAccessor` from the legacy `MeshEmitterMixin`; it is not the active 1.0.7 path.

On the inspected Flywheel lifecycle, the manager creates and retains emitters in its map, calls `prepareForBlock()` during repeated model building, and calls `end()` to flush each emitter. Since the emitter hooks do not apply, repeated use leaves the emitter flag at false rather than causing a stale-true state. If the exact binary instead declares/overrides either method and the hooks consequently apply, the code sets the flag only at `prepareForBlock` TAIL and clears it only at `end` TAIL: an exception in `end` before its TAIL can leave true for later reuse. That alternate case is conditional, not established for build 48.

### 3.2 Compatibility matrix

| Target | Evidence | Assessment |
|---|---|---|
| Flywheel 1.0.6 | Colorwheel `1.3.3+1.21.1` declares `flywheel_version = 1.0.6`; the `v10006` hooks specify the target class, descriptors, and buffer calls. No 1.0.6 binary was inspected. | Expected baseline for `v10006`; source-level hook contract is clear, exact binary ABI unverified here. |
| Flywheel 1.0.7-48 | Version selector parses the version to `1.0.7` and selects `v10006`. Available Flywheel `1.21.1/dev` source declares both matching overloads and target class. The exact `-48` artifact/source mapping was unavailable. | No mismatch in the available source comparison; exact build-specific ABI is **not verified**. |
| Colorwheel `v10006` | Pinned Colorwheel NeoForge source uses exact overload descriptors, target invocation descriptors, and local `BufferBuilder` capture. Its selector applies to all versions `>= 1.0.6`. | The hooks assume a wider ABI range than the source evidence establishes. Runtime validation is needed for `1.0.7-48`. |
| Mixin 0.8.7 | NeoForge 1.21.1 build source declares Mixin `0.15.2+mixin.0.8.7`; Mixin 0.8.7 source resolves injector targets only in the target `ClassNode` method list. Exact NeoForge 21.1.219 artifact metadata was not inspected. | The inherited-method conclusion is confirmed for Mixin 0.8.7; verify the exact target loader artifact as part of binary/runtime testing. |
| Iris 1.8.14-beta.1 | The Iris 1.21.1 source snapshot with base version 1.8.14 contains the interface and call sites described below, but no matching beta.1 binary/source mapping was available. Colorwheel's pinned source depends on Iris 1.8.8. | Exact beta compatibility remains **unverified**. No evidence supports claiming Iris calls missing interface methods on the Flywheel emitter. |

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

### FLYWHEEL-ABI-05 — Iris interface dispatch not confirmed on emitter

- **Severity:** Low
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`; Iris `BlockSensitiveBufferBuilder`.
- **Scenario:** The requested exact Iris `1.8.14-beta.1` binary/source mapping is unavailable, so its call graph cannot be proven from the release artifact.
- **Impact:** No `AbstractMethodError` or direct Iris invocation on the emitter is confirmed. The inspected Iris `1.8.14` source implements all five interface methods on `BufferBuilder`; it does not show calls to `overrideBlock`, `restoreBlock`, or `ignoreMidBlock` on the Flywheel emitter.
- **Why current protection is insufficient:** Colorwheel's pinned compile-time baseline is Iris `1.8.8`, and the available Iris source snapshot is not identified as beta.1. That leaves exact-build verification open, but does not itself establish a defect.
- **Recommendation:** Inspect the exact beta.1 artifact/source and instrument receiver types during the Mixin test; do not infer `AbstractMethodError` from interface shape alone.
- **Confidence:** No direct Iris call on Flywheel emitter found in the cited source. Exact beta-specific call graph remains unverified.

### FLYWHEEL-ABI-06 — Terrain-state hooks target inherited methods

- **Severity:** Medium
- **Location:** Colorwheel NeoForge `NeoforgeMeshEmitterMixin.java`, `injectBeginTerrain` and `injectEndTerrain`; Flywheel `MeshEmitter` and `NeoforgeMeshEmitter`.
- **Scenario:** Mixin targets `NeoforgeMeshEmitter`, but `prepareForBlock()` and `end(...)` are declared only on its superclass `MeshEmitter`.
- **Impact:** Mixin 0.8.7 does not select inherited methods in the target method list. With `require = 0`, both callbacks can be absent without a hard injection failure. The emitter flag remains false; Colorwheel's emitter path then marks Iris mid-block emission metadata as non-terrain (`-1`).
- **Why current protection is insufficient:** The target selector does not search superclasses, and zero required injections permits no matching target. The separate manager mixin updates a different field which the emitter mixin does not read.
- **Recommendation:** Attach state transitions to methods actually declared on the target, or read the manager's state through the existing accessor; set required injection counts for essential hooks. Confirm the exact build's method table and transformed class before treating this as a build-48 runtime finding.
- **Confidence:** Confirmed in Mixin 0.8.7 and inspected Flywheel/Colorwheel sources; exact Flywheel `1.0.7-48` bytecode and runtime impact remain unverified.

## 5. Iris Compatibility Assumptions

The Iris `1.21.1` source snapshot at `eb7afb99f747cc8ed5ee4072119539035d33cefd` declares `beginBlock`, `endBlock`, `overrideBlock`, `restoreBlock`, and `ignoreMidBlock` in `BlockSensitiveBufferBuilder`; Iris's `MixinBufferBuilder` implements all five on `BufferBuilder`.

Call-site review of that Iris source found:

| Interface method | Iris 1.8.14 source calls it on Flywheel emitter? | Evidence and actual receiver |
|---|---|---|
| `beginBlock` | No direct Iris call found. | Iris's Sodium integration calls a different `VertexEncoderInterface.beginBlock` on Sodium `BlockRenderer`/`DefaultFluidRenderer`. Colorwheel's `ModelBlockRendererMixin` calls `BlockSensitiveBufferBuilder.beginBlock` on the `VertexConsumer` passed to block tessellation; when that consumer is the Flywheel emitter, the target emitter mixin supplies this method. |
| `endBlock` | No direct Iris call found. | Colorwheel's `ModelBlockRendererMixin` calls it on that consumer in a `finally` block. Colorwheel's emitter mixin also calls it on the underlying `BufferBuilder` around each delegated `putBulkData` call. |
| `overrideBlock` | No call on Flywheel emitter found. | Iris's Sodium `MixinAbstractBlockRenderContext` invokes the distinct `VertexEncoderInterface.overrideBlock` on a Sodium `BlockRenderer`. |
| `restoreBlock` | No call on Flywheel emitter found. | Iris's Sodium context mixin invokes the distinct `VertexEncoderInterface.restoreBlock` on a Sodium `BlockRenderer`. |
| `ignoreMidBlock` | No live call found in the inspected Iris source. | The potential `BlockSensitiveBufferBuilder` call in `MixinChunkMeshBuildTask` is commented out; active Sodium code instead uses `ChunkVertexExtension` methods. |

Thus, the available source does not support a claim that Iris invokes the emitter's unimplemented `overrideBlock`, `restoreBlock`, or `ignoreMidBlock`, nor an `AbstractMethodError` claim. This conclusion concerns the inspected 1.8.14 source snapshot, not an exact `1.8.14-beta.1` binary.

The Iris 1.21.1 source sets base `MOD_VERSION = "1.8.14"` at the cited commit, but that does not identify the requested beta artifact. The exact beta source/binary was not located. Colorwheel's pinned source declares Iris `1.8.8`, so it is not direct validation of the requested beta.

## 6. Recommended Fail-Closed Adapter Contract

1. **Declare supported ABI tuples explicitly:** Minecraft/loader, Flywheel backend version, Flywheel API version when present, and Iris capability/version. Do not treat all `>= 1.0.6` releases as equivalent by default.
2. **Verify before applying hooks:** Confirm the expected emitter class, public methods and exact descriptors, plus exactly one expected delegated invocation per overload. Confirm the local `BufferBuilder` can be resolved at each injection site.
3. **Apply atomically:** Enable the emitter adapter only if every required check succeeds. On mismatch, disable this optional adapter as a whole and report the unsupported runtime clearly; do not silently apply only some of the hooks.
4. **Validate interface compatibility:** Ensure every Iris interface method that can be called on the emitter has a concrete implementation. Do not rely only on `@Pseudo` or interface presence.
5. **Make paired state changes exception-safe:** If begin/end metadata handling remains necessary, guarantee cleanup on exceptional exits while preserving the original exception.
6. **Exercise the exact released artifacts:** Keep the verified descriptors and transformed-class/injection evidence associated with the exact dependency build, not only a moving development branch.

## 7. Required Runtime / Binary Checks

1. Obtain the exact Flywheel `1.0.7-48` JAR and run `javap -p -s -v` on `NeoforgeMeshEmitter` and `MeshEmitter`; confirm whether the subclass actually declares/overrides `prepareForBlock` or `end`, and record descriptors, flags, and LocalVariableTable entries.
2. With the exact NeoForge/FML/Mixin dependency set, apply Colorwheel `v10006` and inspect transformation diagnostics/bytecode. Confirm whether the two inherited selectors are rejected, skipped, or target a subclass method, and verify all four `putBulkData` injection points/local captures.
3. Instrument or unit-test `colorwheel$isTerrain` on an emitter across manager `prepareForBlock`/`end` cycles. Verify its value and the emitted `ColorwheelBufferBuilder` light-emission byte.
4. Run block tessellation with Iris `1.8.14-beta.1` and Flywheel `1.0.7-48`; log the runtime receiver for all five `BlockSensitiveBufferBuilder` methods. Confirm whether Iris itself dispatches any of them to the emitter.
5. If the exact runtime declares emitter overrides and the transition hooks apply, force an exception before `MeshEmitter.end` returns and test whether a reused emitter retains `colorwheel$isTerrain = true`.
6. Exercise a controlled exception from delegated `BufferBuilder.putBulkData` and inspect whether per-buffer metadata cleanup occurs before propagation.

No runtime tests were run for this documentation-only audit.

## 8. References

### Flywheel

- [Flywheel `1.21.1/dev` source snapshot (`b6181168`)](https://github.com/Engine-Room/Flywheel/tree/b6181168d8669210eb22ab094b000dae244da704)
- [`NeoforgeMeshEmitter.java`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/neoforge/src/lib/java/dev/engine_room/flywheel/lib/model/baked/NeoforgeMeshEmitter.java#L15-L68)
- [`MeshEmitter.java`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitter.java#L16-L71)
- [`MeshEmitterManager.java`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/common/src/lib/java/dev/engine_room/flywheel/lib/model/baked/MeshEmitterManager.java#L18-L61)
- [`gradle.properties`](https://github.com/Engine-Room/Flywheel/blob/b6181168d8669210eb22ab094b000dae244da704/gradle.properties#L8-L26)

### Colorwheel

- [Colorwheel tag `1.3.3+1.21.1`, commit `268455efe76666bb67300200d07a5ba02f680844`](https://github.com/djefrey/Colorwheel/tree/268455efe76666bb67300200d07a5ba02f680844)
- [NeoForge `NeoforgeMeshEmitterMixin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10006/NeoforgeMeshEmitterMixin.java#L19-L159)
- [`MixinPlugin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/MixinPlugin.java#L11-L58)
- [`MeshEmitterManagerMixin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/mixin/flw/v10006/MeshEmitterManagerMixin.java#L12-L40)
- [NeoForge legacy `BakedModelBuffererMixin`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/flw/v10000/BakedModelBuffererMixin.java#L10-L21)
- [`ModelBlockRendererMixin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/mixin/mc/ModelBlockRendererMixin.java#L21-L59)
- [`BufferBuilderMixin.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/common/src/main/java/dev/djefrey/colorwheel/mixin/mc/BufferBuilderMixin.java#L29-L65)
- [`ClrwlNeoForgeXplat.java`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/java/dev/djefrey/colorwheel/neoforge/ClrwlNeoForgeXplat.java#L48-L129)
- [`gradle.properties`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/gradle.properties#L11-L31)
- [`colorwheel.neoforge.mixins.json`](https://github.com/djefrey/Colorwheel/blob/268455efe76666bb67300200d07a5ba02f680844/neoforge/src/main/resources/colorwheel.neoforge.mixins.json#L1-L19)

### Iris

- [Iris `1.21.1` source snapshot with `MOD_VERSION = 1.8.14` (`eb7afb99f747cc8ed5ee4072119539035d33cefd`)](https://github.com/IrisShaders/Iris/tree/eb7afb99f747cc8ed5ee4072119539035d33cefd)
- [`BlockSensitiveBufferBuilder.java`](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/vertices/BlockSensitiveBufferBuilder.java#L1-L13)
- [`MixinBufferBuilder.java`](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/mixin/vertices/MixinBufferBuilder.java#L190-L222)
- [`MixinAbstractBlockRenderContext.java`](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/compat/sodium/mixin/MixinAbstractBlockRenderContext.java#L21-L42)
- [`MixinChunkMeshBuildTask.java`](https://github.com/IrisShaders/Iris/blob/eb7afb99f747cc8ed5ee4072119539035d33cefd/common/src/main/java/net/irisshaders/iris/compat/sodium/mixin/MixinChunkMeshBuildTask.java#L55-L76)
- [Commit setting Iris `MOD_VERSION` to `1.8.14`](https://github.com/IrisShaders/Iris/commit/eb7afb99f747cc8ed5ee4072119539035d33cefd)

### Mixin

- [Mixin 0.8.7 source snapshot (`4053421aa10aaac6127d969028a29c94fe3054f6`)](https://github.com/SpongePowered/Mixin/tree/4053421aa10aaac6127d969028a29c94fe3054f6)
- [`TargetSelectors.findRootTargets`](https://github.com/SpongePowered/Mixin/blob/4053421aa10aaac6127d969028a29c94fe3054f6/src/main/java/org/spongepowered/asm/mixin/injection/selectors/TargetSelectors.java#L215-L253)
- [`TargetSelectors.validate`](https://github.com/SpongePowered/Mixin/blob/4053421aa10aaac6127d969028a29c94fe3054f6/src/main/java/org/spongepowered/asm/mixin/injection/selectors/TargetSelectors.java#L333-L350)
- [`InjectionInfo.parseRequirements` and `postInject`](https://github.com/SpongePowered/Mixin/blob/4053421aa10aaac6127d969028a29c94fe3054f6/src/main/java/org/spongepowered/asm/mixin/injection/struct/InjectionInfo.java#L392-L411)
- [NeoForge 1.21.1 source dependency version before the later Mixin update](https://github.com/NeoForged/NeoForge/blob/ea9161e47b7ebe6ffc34ce1b6cda0e17c6ee62ec/gradle.properties#L42)
