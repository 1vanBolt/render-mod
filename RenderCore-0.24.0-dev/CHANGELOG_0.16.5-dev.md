# RenderCore 0.16.5-dev

## Build fix
- Fixes the reported failure in `verifyDistributableJar` under Gradle 8.10.2 with configuration cache enabled.
- Resolves the `jar` archive provider during task configuration and declares it as an input of the verification task.
- The task action reads only its declared input (`TaskInputs`) and logger; it no longer calls `tasks.named('jar')` or reaches back into the Gradle build script during execution.
- Keeps the existing ModDevGradle Jar-in-Jar packaging model: the regular `jar` task is the distributable and includes `META-INF/jarjar`.

## User-provided build evidence for 0.16.4-dev
- `compileJava`, `test`, `jar`, and `assemble` completed successfully.
- All listed smoke tests passed.
- Only `verifyDistributableJar` failed because its task action accessed the Gradle script's task container while configuration cache was enabled.

## Verification status
- Source and ZIP structure checked in this environment.
- Full Gradle build and runtime Vulkan test must still be confirmed on the Windows development instance.
