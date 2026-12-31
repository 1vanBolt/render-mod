## Purpose

Implementation workspace for connecting RenderCore's existing Iris intermediate compilation harness to Flywheel's real instancing shader reload path.

## Pinned upstream ABI

Source inspected at Flywheel `Engine-Room/Flywheel`, branch `1.21.1/dev`, commit `b6181168d8669210eb22ab094b000dae244da704`. This is a source snapshot, not byte-for-byte verification of the published `1.0.7-48` artifact.

In `backend/compile/PipelineCompiler.java`, the target factory is reached from the package-private static method:

```java
static PipelineCompiler create(
    ShaderSources sources,
    Pipeline pipeline,
    List<SourceComponent> vertexComponents,
    List<SourceComponent> fragmentComponents,
    Collection<String> extensions)
```

Its JVM descriptor is:

```
(Ldev/engine_room/flywheel/backend/glsl/ShaderSources;
 Ldev/engine_room/flywheel/backend/compile/Pipeline;
 Ljava/util/List;
 Ljava/util/List;
 Ljava/util/Collection;)
Ldev/engine_room/flywheel/backend/compile/PipelineCompiler;
```

Inside that method the terminal builder call is:

```java
.harness(pipeline.compilerMarker(), sources)
```

The invoked method is the instance method
`Compile.ProgramStitcher.harness(String, ShaderSources)`, with erased descriptor:

```
(Ljava/lang/String;Ldev/engine_room/flywheel/backend/glsl/ShaderSources;)
Ldev/engine_room/flywheel/backend/compile/core/CompilationHarness;
```

`Compile.ProgramStitcher<K>` implements `CompilationHarness.KeyCompiler<K>`; the receiver itself must be passed through as the compiler. The original implementation returns `new CompilationHarness<>(marker, sources, this)`.

## Intended implementation

- Target the `PipelineCompiler.create(...)` call to `Compile.ProgramStitcher.harness(marker, sources)`.
- Replace the returned harness only for the exact `instancing` marker and the supported Flywheel/Iris ABI.
- Leave `indirect` on Flywheel's original harness.
- Preserve the original `ProgramStitcher` receiver as the `KeyCompiler`; do not recreate or wrap the source builder.
- Avoid mutating Flywheel's private final `PipelineCompiler.harness` field after construction.
- Preserve resource reload, cache invalidation, and reusable `deleteAll()` semantics fixed in PR #87.
- Guard Mixin application through the existing optional-mod/version compatibility boundary.
- Keep all optional Flywheel types isolated from RenderCore's normal startup path.

## Mixin safety requirements

- The Mixin plugin must inspect the target class resource, not `Class.forName` the target before Mixin transformation.
- Verify the exact static `PipelineCompiler.create` descriptor and the exact `ProgramStitcher.harness` invocation descriptor before applying the redirect.
- The redirect handler must preserve the receiver and both arguments unchanged when routing is not selected.
- An unknown marker, absent Iris, absent Flywheel, or mismatched method shape must leave Flywheel's original harness path intact.
- Never route `indirect` through the instancing adapter.
- The replacement harness must preserve the source `ShaderSources` and the exact `ProgramStitcher` compiler instance.
- The existing harness `delete()` implementation is reusable, not terminal; see PR #87.

## Acceptance criteria

- No Flywheel classes load when Flywheel is absent.
- No Mixin target is applied to an unknown Flywheel version or changed method shape.
- Instancing harness factory receives the correct marker and resource source.
- Indirect harness remains unchanged.
- Harness reuse after material fog/cutout source expansion remains valid.
- Automated source/fixture tests cover marker routing and unsupported ABI fail-closed behavior.

## Safety boundary

This PR does not activate a new backend or change backend selection. It only wires the compilation seam. Shaderpack capability remains false until the later eligibility and Engine/DrawManager work is complete. A replacement factory must not return a no-op program while a backend claims support.

## Validation

- Target source descriptors verified against Flywheel commit `b6181168d8669210eb22ab094b000dae244da704`.
- Exact published Flywheel 1.0.7-48 JAR bytecode and in-game Mixin application are not yet attested.
- No implementation or runtime claim is made by this documentation update.
