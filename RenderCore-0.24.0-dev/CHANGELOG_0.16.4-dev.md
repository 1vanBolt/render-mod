# RenderCore 0.16.4-dev

## Fixes
- Fixes the Gradle build failure caused by configuring `archiveClassifier` on ModDevGradle's `JarJar` task. In ModDevGradle 2.0.x, `JarJar` is a `DefaultTask` that creates a directory containing `META-INF/jarjar/metadata.json` and embedded dependency JARs; it is not an archive task.
- Removes the invalid `tasks.named("jarJar") { archiveClassifier = ... }` configuration.
- Keeps the standard `jar` task as the sole distributable mod archive. ModDevGradle automatically wires the JarJar output directory into the Java `jar` task.
- Changes `verifyDistributableJar` to inspect `jar.archiveFile` and verify the actual distributable JAR contains Jar-in-Jar metadata and the LWJGL Vulkan 3.3.3 embedded JAR.
- Retains `additionalRuntimeClasspath` for the Minecraft 1.21.1 development run.

## Expected artifacts
- `rendercore-0.16.4-dev.jar` — install this.
- `rendercore-0.16.4-dev-sources.jar` — sources only; do not install.

## Verification
- Static build-script checks and archive structure checks performed.
- Full Gradle build and Minecraft runtime test have not been performed in this authoring environment.
