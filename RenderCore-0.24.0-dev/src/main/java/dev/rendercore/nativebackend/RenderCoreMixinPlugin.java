package dev.rendercore.nativebackend;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.IOException;
import java.io.InputStream;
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
        if (mixinClassName.endsWith(".FlywheelMeshHelperMixin")
                || mixinClassName.endsWith(".FlywheelMeshPoolMixin")
                || mixinClassName.endsWith(".FlywheelPooledMeshMixin")) {
            return isFlywheelExtendedMeshRuntimePresent();
        }
        if (mixinClassName.endsWith(".IrisFlywheelSamplerReservationMixin")
                || mixinClassName.endsWith(".IrisProgramSamplersBuilderMixin")) {
            return isIrisFlywheelSamplerRuntimePresent();
        }
        if (mixinClassName.endsWith(".IrisRenderingPipelineAccessorMixin")) {
            ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
            ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();
            return isFlywheelIrisRuntimePresent()
                    && hasField(loader, "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
                            "resolver", "Lnet/irisshaders/iris/shaderpack/programs/ProgramFallbackResolver;")
                    && hasMethod(loader, "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
                            "createShader", "(Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSource;Lnet/irisshaders/iris/shaderpack/loading/ProgramId;Lnet/irisshaders/iris/gl/blending/AlphaTest;Lcom/mojang/blaze3d/vertex/VertexFormat;Lnet/irisshaders/iris/gl/state/FogMode;ZZZZZ)Lnet/minecraft/client/renderer/ShaderInstance;",
                            false)
                    && hasMethod(loader, "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
                            "createShadowShader", "(Ljava/lang/String;Lnet/irisshaders/iris/shaderpack/programs/ProgramSource;Lnet/irisshaders/iris/shaderpack/loading/ProgramId;Lnet/irisshaders/iris/gl/blending/AlphaTest;Lcom/mojang/blaze3d/vertex/VertexFormat;ZZZZ)Lnet/minecraft/client/renderer/ShaderInstance;",
                            false);
        }
        if (mixinClassName.endsWith(".IrisRenderingPipelineLifecycleMixin")) {
            ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
            ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();
            return isFlywheelIrisRuntimePresent()
                    && hasMethod(loader, "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
                            "<init>", "(Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;)V", false)
                    && hasMethod(loader, "net.irisshaders.iris.pipeline.IrisRenderingPipeline",
                            "destroy", "()V", false);
        }

        return true;
    }

    private static boolean isIrisFlywheelSamplerRuntimePresent() {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();
        String builder = "net.irisshaders.iris.gl.program.ProgramSamplers$Builder";
        return isFlywheelIrisRuntimePresent()
                && hasInvocation(loader, "net.irisshaders.iris.pipeline.programs.ExtendedShader",
                        "<init>", "net/irisshaders/iris/gl/program/ProgramSamplers", "builder",
                        "(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;")
                && hasMethod(loader, "net.irisshaders.iris.gl.program.ProgramSamplers",
                        "builder", "(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;", true)
                && hasMethod(loader, builder,
                        "build", "()Lnet/irisshaders/iris/gl/program/ProgramSamplers;", false)
                && hasMethod(loader, builder, "addExternalSampler", "(I[Ljava/lang/String;)V", false)
                && hasField(loader, builder, "program", "I")
                && hasField(loader, builder, "reservedTextureUnits", "Lcom/google/common/collect/ImmutableSet;");
    }

    private static boolean hasInvocation(ClassLoader loader, String className, String methodName,
                                           String owner, String invokedName, String descriptor) {
        String resourceName = className.replace('.', '/') + ".class";
        try (InputStream input = loader.getResourceAsStream(resourceName)) {
            if (input == null) return false;
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node.methods.stream()
                    .filter(method -> method.name.equals(methodName))
                    .flatMap(method -> {
                        java.util.List<org.objectweb.asm.tree.MethodInsnNode> calls = new java.util.ArrayList<>();
                        for (org.objectweb.asm.tree.AbstractInsnNode instruction : method.instructions) {
                            if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode call) {
                                calls.add(call);
                            }
                        }
                        return calls.stream();
                    })
                    .anyMatch(call -> call.owner.equals(owner)
                            && call.name.equals(invokedName)
                            && call.desc.equals(descriptor));
        } catch (IOException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean hasClassResource(ClassLoader loader, String className) {
        String resourceName = className.replace('.', '/') + ".class";
        try (InputStream input = loader.getResourceAsStream(resourceName)) {
            return input != null;
        } catch (IOException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean isFlywheelExtendedMeshRuntimePresent() {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();
        return isFlywheelIrisRuntimePresent()
                && hasMethod(loader, "dev.engine_room.flywheel.lib.model.baked.MeshHelper",
                        "blockVerticesToMesh",
                        "(Lcom/mojang/blaze3d/vertex/MeshData;Ljava/lang/String;)Ldev/engine_room/flywheel/lib/model/SimpleQuadMesh;",
                        true)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "<init>", "()V", false)
                && hasField(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "vertexView", "Ldev/engine_room/flywheel/lib/vertex/VertexView;")
                && hasField(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "vbo", "Ldev/engine_room/flywheel/backend/gl/buffer/GlBuffer;")
                && hasField(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "indexPool", "Ldev/engine_room/flywheel/backend/engine/IndexPool;")
                && hasMethod(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "bind", "(Ldev/engine_room/flywheel/backend/gl/array/GlVertexArray;)V", false)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.engine.MeshPool",
                        "alloc", "(Ldev/engine_room/flywheel/api/model/Mesh;)Ldev/engine_room/flywheel/backend/engine/MeshPool$PooledMesh;", false)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.engine.MeshPool$PooledMesh",
                        "byteSize", "()I", false)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.engine.MeshPool$PooledMesh",
                        "vertexCount", "()I", false);
    }

    private static boolean isFlywheelIrisRuntimePresent() {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader loader = contextLoader != null ? contextLoader : RenderCoreMixinPlugin.class.getClassLoader();

        // Inspect class resources instead of Class.forName: loading a Mixin target from
        // shouldApplyMixin could define it before Mixin has a chance to transform it.
        return hasMethod(loader, "net.irisshaders.iris.api.v0.IrisApi",
                        "getInstance", "()Lnet/irisshaders/iris/api/v0/IrisApi;", true)
                && hasMethod(loader, "net.irisshaders.iris.api.v0.IrisApi",
                        "isShaderPackInUse", "()Z", false)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.compile.FlwPrograms",
                        "reload", "(Lnet/minecraft/server/packs/resources/ResourceManager;)V", true)
                && hasMethod(loader, "dev.engine_room.flywheel.backend.compile.PipelineCompiler",
                        "deleteAll", "()V", true);
    }

    private static boolean hasMethod(ClassLoader loader, String className,
                                     String methodName, String descriptor, boolean requireStatic) {
        String resourceName = className.replace('.', '/') + ".class";
        try (InputStream input = loader.getResourceAsStream(resourceName)) {
            if (input == null) return false;
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node,
                    ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node.methods.stream().anyMatch(method ->
                    method.name.equals(methodName)
                            && method.desc.equals(descriptor)
                            && (((method.access & Opcodes.ACC_STATIC) != 0) == requireStatic));
        } catch (IOException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private static boolean hasField(ClassLoader loader, String className,
                                    String fieldName, String descriptor) {
        String resourceName = className.replace('.', '/') + ".class";
        try (InputStream input = loader.getResourceAsStream(resourceName)) {
            if (input == null) return false;
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node,
                    ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node.fields.stream().anyMatch(field ->
                    field.name.equals(fieldName) && field.desc.equals(descriptor));
        } catch (IOException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
