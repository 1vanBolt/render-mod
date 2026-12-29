package dev.rendercore.nativebackend;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Runs before client mixins and, critically, before Minecraft initializes LWJGL OpenGL. */
public final class RenderCoreMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {
        try {
            NativeRendererBootstrap.runEarly();
        } catch (Throwable error) {
            System.err.println("[RenderCore/NativeBootstrap] Unhandled bootstrap failure; keeping vanilla OpenGL: " + error);
            System.setProperty("rendercore.native.state", NativeRendererState.FALLBACK_OPENGL.name());
            System.setProperty("rendercore.native.backend", "opengl");
            System.setProperty("rendercore.native.detail", error.toString());
        }
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".FlywheelFlwProgramsMixin")
                || mixinClassName.endsWith(".FlywheelPipelineCompilerMixin")) {
            return isFlywheelIrisRuntimePresent();
        }
        return true;
    }

    private static boolean isFlywheelIrisRuntimePresent() {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();
        return isPresent("net.irisshaders.iris.api.v0.IrisApi", loader)
                && isPresent("dev.engine_room.flywheel.backend.compile.FlwPrograms", loader)
                && isPresent("dev.engine_room.flywheel.backend.compile.PipelineCompiler", loader);
    }

    private static boolean isPresent(String className, ClassLoader loader) {
        try {
            Class.forName(className, false, loader);
            return true;
        } catch (ClassNotFoundException | LinkageError | SecurityException ignored) {
            return false;
        }
    }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
