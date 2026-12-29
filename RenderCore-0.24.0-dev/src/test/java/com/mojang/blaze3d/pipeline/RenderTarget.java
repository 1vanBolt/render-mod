package com.mojang.blaze3d.pipeline;

/**
 * Test-classpath placeholder for Minecraft's RenderTarget type.
 *
 * The render-hook smoke test never creates or invokes a RenderTarget. The production
 * API keeps its strongly typed Minecraft references; this placeholder only lets the
 * dependency-light test JVM resolve the record component type without bootstrapping
 * the full NeoForge/Minecraft runtime. It is isolated to src/test and is never packaged.
 */
public abstract class RenderTarget {
}
