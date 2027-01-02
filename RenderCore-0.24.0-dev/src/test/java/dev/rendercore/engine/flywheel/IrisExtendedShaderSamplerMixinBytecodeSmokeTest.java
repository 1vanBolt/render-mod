package dev.rendercore.engine.flywheel;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.util.List;
import java.util.Objects;

/**
 * Guards the runtime Mixin against a subtle but fatal ABI mistake:
 * ProgramSamplers.builder's first argument is a GL program handle, not a
 * texture-unit limit. The limit must come from Iris' SamplerLimits singleton.
 */
public final class IrisExtendedShaderSamplerMixinBytecodeSmokeTest {
    private static final String MIXIN_CLASS =
            "dev/rendercore/mixin/IrisExtendedShaderSamplerReservationMixin.class";
    private static final String TARGET_CLASS =
            "net/irisshaders/iris/pipeline/programs/ExtendedShader.class";
    private static final String LIMITS_CLASS =
            "net/irisshaders/iris/gl/sampler/SamplerLimits.class";
    private static final String BUILDER_CLASS =
            "net/irisshaders/iris/gl/program/ProgramSamplers$Builder.class";
    private static final String CREATOR_CLASS =
            "net/irisshaders/iris/pipeline/programs/ShaderCreator.class";
    private static final String PIPELINE_CLASS =
            "net/irisshaders/iris/pipeline/IrisRenderingPipeline.class";
    private static final String TARGET_CONSTRUCTOR =
            "(Lnet/minecraft/server/packs/resources/ResourceProvider;Ljava/lang/String;"
                    + "Lcom/mojang/blaze3d/vertex/VertexFormat;Z"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/framebuffer/GlFramebuffer;"
                    + "Lnet/irisshaders/iris/gl/blending/BlendModeOverride;"
                    + "Lnet/irisshaders/iris/gl/blending/AlphaTest;"
                    + "Ljava/util/function/Consumer;Ljava/util/function/BiConsumer;Z"
                    + "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;"
                    + "Ljava/util/List;Lnet/irisshaders/iris/uniforms/custom/CustomUniforms;)V";
    private static final String BUILDER =
            "(ILjava/util/Set;)Lnet/irisshaders/iris/gl/program/ProgramSamplers$Builder;";

    private IrisExtendedShaderSamplerMixinBytecodeSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        ClassLoader loader = IrisExtendedShaderSamplerMixinBytecodeSmokeTest.class.getClassLoader();
        ClassNode mixin = read(loader, MIXIN_CLASS);
        ClassNode target = read(loader, TARGET_CLASS);
        ClassNode limits = read(loader, LIMITS_CLASS);
        ClassNode builder = read(loader, BUILDER_CLASS);
        ClassNode creator = read(loader, CREATOR_CLASS);
        ClassNode pipeline = read(loader, PIPELINE_CLASS);

        MethodNode constructor = method(target, "<init>", TARGET_CONSTRUCTOR);
        MethodInsnNode builderCall = null;
        for (AbstractInsnNode instruction = constructor.instructions.getFirst();
             instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode call
                    && call.getOpcode() == Opcodes.INVOKESTATIC
                    && call.owner.equals("net/irisshaders/iris/gl/program/ProgramSamplers")
                    && call.name.equals("builder")) {
                if (builderCall != null) throw new AssertionError("Multiple ProgramSamplers.builder calls");
                builderCall = call;
                if (!BUILDER.equals(call.desc)) {
                    throw new AssertionError("Unexpected ProgramSamplers.builder descriptor: " + call.desc);
                }
            }
        }
        if (builderCall == null) throw new AssertionError("Exact ExtendedShader constructor lost builder call");

        AbstractInsnNode prior = previousCode(builderCall);
        if (!(prior instanceof org.objectweb.asm.tree.FieldInsnNode field)
                || !field.owner.equals("net/irisshaders/iris/samplers/IrisSamplers")
                || !field.name.equals("WORLD_RESERVED_TEXTURE_UNITS")) {
            throw new AssertionError("Expected Iris reserved set immediately before ProgramSamplers.builder");
        }
        prior = previousCode(prior);
        if (!(prior instanceof MethodInsnNode getProgram)
                || !getProgram.name.equals("getId")
                || !getProgram.desc.equals("()I")) {
            throw new AssertionError("ProgramSamplers.builder first argument is no longer ShaderInstance.getId()");
        }

        String shaderCreatorDescriptor = null;
        for (MethodNode candidate : creator.methods) {
            if (!candidate.name.equals("create")) continue;
            if (hasInvocation(candidate, "net/irisshaders/iris/pipeline/programs/ExtendedShader",
                    "<init>", TARGET_CONSTRUCTOR)) {
                if (shaderCreatorDescriptor != null) {
                    throw new AssertionError("Multiple ShaderCreator.create methods construct ExtendedShader");
                }
                shaderCreatorDescriptor = candidate.desc;
            }
        }
        if (shaderCreatorDescriptor == null) {
            throw new AssertionError("ShaderCreator.create no longer synchronously constructs ExtendedShader");
        }
        if (!hasNamedMethodInvocation(pipeline, "createShader",
                        "net/irisshaders/iris/pipeline/programs/ShaderCreator", "create", shaderCreatorDescriptor)
                || !hasNamedMethodInvocation(pipeline, "createShadowShader",
                        "net/irisshaders/iris/pipeline/programs/ShaderCreator", "create", shaderCreatorDescriptor)) {
            throw new AssertionError("Iris world/shadow shader creation no longer calls ShaderCreator synchronously");
        }

        method(limits, "get", "()Lnet/irisshaders/iris/gl/sampler/SamplerLimits;");
        method(limits, "getMaxTextureUnits", "()I");

        MethodNode builderConstructor = method(builder, "<init>", "(ILjava/util/Set;)V");
        if (!hasInvocation(builderConstructor, "net/irisshaders/iris/gl/sampler/SamplerLimits",
                "get", "()Lnet/irisshaders/iris/gl/sampler/SamplerLimits;")
                || !hasInvocation(builderConstructor, "net/irisshaders/iris/gl/sampler/SamplerLimits",
                "getMaxTextureUnits", "()I")
                || !hasFieldAccess(builderConstructor, "remainingUnits")
                || !hasFieldAccess(builderConstructor, "nextUnit")
                || !hasFieldAccess(builderConstructor, "reservedTextureUnits")) {
            throw new AssertionError("Iris sampler Builder no longer derives capacity from SamplerLimits and reserved set");
        }
        MethodNode dynamicSampler = method(builder, "addDynamicSampler",
                "(Lnet/irisshaders/iris/gl/texture/TextureType;Ljava/util/function/IntSupplier;"
                        + "Lnet/irisshaders/iris/gl/sampler/GlSampler;Z"
                        + "Lnet/irisshaders/iris/gl/state/ValueUpdateNotifier;[Ljava/lang/String;)Z");
        if (!hasFieldAccess(dynamicSampler, "remainingUnits")
                || !hasFieldAccess(dynamicSampler, "nextUnit")
                || !hasFieldAccess(dynamicSampler, "reservedTextureUnits")
                || !hasInvocationNamed(dynamicSampler, "contains", "(Ljava/lang/Object;)Z")) {
            throw new AssertionError("Iris dynamic sampler allocator no longer skips reserved units/capacity");
        }

        AnnotationNode mixinAnnotation = annotation(mixin.visibleAnnotations,
                "Lorg/spongepowered/asm/mixin/Mixin;");
        Object targets = value(mixinAnnotation, "targets");
        if (!(targets instanceof List<?> targetList)
                || !targetList.contains("net.irisshaders.iris.pipeline.programs.ExtendedShader")
                || !Boolean.FALSE.equals(value(mixinAnnotation, "remap"))) {
            throw new AssertionError("Mixin must target the exact non-remapped Iris ExtendedShader class");
        }

        MethodNode handler = method(mixin, "rendercore$reserveFlywheelVertexSamplers",
                "(Lorg/spongepowered/asm/mixin/injection/invoke/arg/Args;Ljava/lang/String;)V");
        AnnotationNode modifyArgs = annotation(handler.visibleAnnotations,
                "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;");
        if (modifyArgs == null) throw new AssertionError("Missing @ModifyArgs");
        if (!Boolean.FALSE.equals(value(modifyArgs, "remap"))) {
            throw new AssertionError("@ModifyArgs target must remain non-remapped");
        }
        if (!TARGET_CONSTRUCTOR.equals(singleStringValue(value(modifyArgs, "method")))) {
            throw new AssertionError("@ModifyArgs no longer targets the exact ExtendedShader constructor");
        }
        AnnotationNode at = nestedAnnotation(value(modifyArgs, "at"));
        if (!"INVOKE".equals(value(at, "value"))
                || !("Lnet/irisshaders/iris/gl/program/ProgramSamplers;builder" + BUILDER)
                        .equals(value(at, "target"))
                || !Boolean.FALSE.equals(value(at, "remap"))) {
            throw new AssertionError("@ModifyArgs invocation target changed");
        }

        List<AnnotationNode>[] parameterAnnotations = handler.invisibleParameterAnnotations;
        AnnotationNode local = parameterAnnotations == null || parameterAnnotations.length < 2
                ? null : annotation(parameterAnnotations[1], "Lcom/llamalad7/mixinextras/sugar/Local;");
        if (local == null && handler.visibleParameterAnnotations != null
                && handler.visibleParameterAnnotations.length > 1) {
            local = annotation(handler.visibleParameterAnnotations[1],
                    "Lcom/llamalad7/mixinextras/sugar/Local;");
        }
        if (local == null || !Boolean.TRUE.equals(value(local, "argsOnly"))) {
            throw new AssertionError("Shader-name capture must use @Local(argsOnly = true)");
        }

        boolean readsSamplerLimits = false;
        boolean readsTextureLimit = false;
        boolean readsBuilderReservedSet = false;
        boolean writesBuilderReservedSet = false;
        for (AbstractInsnNode instruction = handler.instructions.getFirst();
             instruction != null; instruction = instruction.getNext()) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            if (call.owner.equals("net/irisshaders/iris/gl/sampler/SamplerLimits")
                    && call.name.equals("get") && call.desc.equals("()Lnet/irisshaders/iris/gl/sampler/SamplerLimits;")) {
                readsSamplerLimits = true;
            }
            if (call.owner.equals("net/irisshaders/iris/gl/sampler/SamplerLimits")
                    && call.name.equals("getMaxTextureUnits") && call.desc.equals("()I")) {
                readsTextureLimit = true;
            }
            if (call.owner.equals("org/spongepowered/asm/mixin/injection/invoke/arg/Args")
                    && call.name.equals("get") && call.desc.equals("(I)Ljava/lang/Object;")) {
                AbstractInsnNode index = previousCode(instruction);
                if (!isIntegerConstant(index, 1)) {
                    throw new AssertionError("Mixin must read only Args[1] (reserved Set), never Args[0] (program handle)");
                }
                readsBuilderReservedSet = true;
            }
            if (call.owner.equals("org/spongepowered/asm/mixin/injection/invoke/arg/Args")
                    && call.name.equals("set") && call.desc.equals("(ILjava/lang/Object;)V")) {
                AbstractInsnNode index = instruction;
                for (int i = 0; i < 5; i++) index = previousCode(index);
                if (!isIntegerConstant(index, 1)) {
                    throw new AssertionError("Mixin must replace Args[1] (reserved Set), never Args[0]");
                }
                writesBuilderReservedSet = true;
            }
        }
        if (!readsSamplerLimits || !readsTextureLimit || !readsBuilderReservedSet || !writesBuilderReservedSet) {
            throw new AssertionError("Mixin does not use Iris' real sampler limit and only replace reserved Set: "
                    + "limits=" + readsSamplerLimits + "/" + readsTextureLimit
                    + ", argsRead=" + readsBuilderReservedSet + ", argsWrite=" + writesBuilderReservedSet);
        }

        System.out.println("IrisExtendedShaderSamplerMixinBytecodeSmokeTest: PASS");
        System.out.println("  ProgramSamplers.builder first arg = ShaderInstance.getId()");
        System.out.println("  sampler limit source = SamplerLimits.get().getMaxTextureUnits()");
        System.out.println("  constructor shader name = @Local(argsOnly = true)");
        System.out.println("  Iris Builder allocator = SamplerLimits + reserved-unit skip");
    }

    private static ClassNode read(ClassLoader loader, String resource) throws Exception {
        try (InputStream input = loader.getResourceAsStream(resource)) {
            if (input == null) throw new AssertionError("Missing class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static boolean hasInvocation(MethodNode method, String owner, String name, String descriptor) {
        for (AbstractInsnNode instruction = method.instructions.getFirst();
             instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode call
                    && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasInvocationNamed(MethodNode method, String name, String descriptor) {
        for (AbstractInsnNode instruction = method.instructions.getFirst();
             instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode call
                    && call.name.equals(name) && call.desc.equals(descriptor)) return true;
        }
        return false;
    }

    private static boolean hasFieldAccess(MethodNode method, String name) {
        for (AbstractInsnNode instruction = method.instructions.getFirst();
             instruction != null; instruction = instruction.getNext()) {
            if (instruction instanceof org.objectweb.asm.tree.FieldInsnNode field
                    && field.name.equals(name)) return true;
        }
        return false;
    }

    private static boolean hasNamedMethodInvocation(ClassNode type, String methodName,
                                                     String owner, String name, String descriptor) {
        return type.methods.stream().filter(candidate -> candidate.name.equals(methodName))
                .anyMatch(candidate -> hasInvocation(candidate, owner, name, descriptor));
    }

    private static MethodNode method(ClassNode type, String name, String descriptor) {
        return type.methods.stream()
                .filter(candidate -> candidate.name.equals(name) && candidate.desc.equals(descriptor))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing method " + type.name + "." + name + descriptor));
    }

    private static AnnotationNode annotation(List<AnnotationNode> annotations, String descriptor) {
        if (annotations == null) return null;
        return annotations.stream().filter(value -> value.desc.equals(descriptor)).findFirst().orElse(null);
    }

    private static Object value(AnnotationNode annotation, String name) {
        if (annotation == null || annotation.values == null) return null;
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (Objects.equals(annotation.values.get(i), name)) return annotation.values.get(i + 1);
        }
        return null;
    }

    private static String singleStringValue(Object value) {
        if (value instanceof String string) return string;
        if (value instanceof List<?> list && list.size() == 1 && list.get(0) instanceof String string) {
            return string;
        }
        throw new AssertionError("Expected one method descriptor string, got " + value);
    }

    private static AnnotationNode nestedAnnotation(Object value) {
        if (value instanceof AnnotationNode annotation) return annotation;
        if (value instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof AnnotationNode annotation) {
            return annotation;
        }
        throw new AssertionError("Expected nested @At annotation, got " + value);
    }

    private static AbstractInsnNode previousCode(AbstractInsnNode instruction) {
        AbstractInsnNode previous = instruction.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        if (previous == null) throw new AssertionError("Unexpected beginning of instruction stream");
        return previous;
    }

    private static boolean isIntegerConstant(AbstractInsnNode instruction, int expected) {
        if (instruction == null) return false;
        if (instruction instanceof IntInsnNode value) return value.operand == expected;
        if (instruction.getOpcode() == Opcodes.ICONST_0) return expected == 0;
        if (instruction.getOpcode() == Opcodes.ICONST_1) return expected == 1;
        if (instruction.getOpcode() == Opcodes.ICONST_2) return expected == 2;
        if (instruction.getOpcode() == Opcodes.ICONST_3) return expected == 3;
        if (instruction.getOpcode() == Opcodes.ICONST_4) return expected == 4;
        if (instruction.getOpcode() == Opcodes.ICONST_5) return expected == 5;
        return false;
    }
}
