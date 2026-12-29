package dev.rendercore.engine.capability;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Read-only runtime probe for the Flywheel emitter lifecycle ABI.
 *
 * <p>This probe deliberately does not load optional classes during static initialization,
 * invoke Flywheel methods, apply Mixins, or touch OpenGL. It reports both Java-level
 * declaration ownership and compiler-generated bridge methods visible in the runtime
 * class file, which is the method inventory a bytecode Mixin selector actually scans.</p>
 */
public final class FlywheelEmitterAbiProbe {
    public static final String EMITTER_CLASS =
            "dev.engine_room.flywheel.lib.model.baked.NeoforgeMeshEmitter";
    public static final String EXPECTED_SUPERCLASS =
            "dev.engine_room.flywheel.lib.model.baked.MeshEmitter";
    public static final String END_PARAMETER =
            "com.google.common.collect.ImmutableList$Builder";

    private FlywheelEmitterAbiProbe() {
    }

    public enum MethodOwnership {
        DECLARED_ON_TARGET,
        SYNTHETIC_BRIDGE_ON_TARGET,
        INHERITED_FROM_EXPECTED_SUPERCLASS,
        INHERITED_FROM_OTHER_SUPERCLASS,
        MISSING,
        UNKNOWN
    }

    public enum State {
        EXPECTED_INHERITED_LIFECYCLE,
        SYNTHETIC_BRIDGE_LIFECYCLE,
        DIRECT_LIFECYCLE,
        INCOMPATIBLE,
        NOT_PRESENT,
        UNKNOWN
    }

    public record MethodResult(String name, String descriptor, MethodOwnership ownership,
                               String declaringClass) {
        public MethodResult {
            declaringClass = declaringClass == null ? "unknown" : declaringClass;
        }
    }

    public record Report(State state, String emitterClass, String superclass,
                         boolean expectedSuperclassIsPackagePrivate,
                         MethodResult prepareForBlock, MethodResult end, String reason) {

        public String format() {
            return "FlywheelEmitterABI"
                    + " | state=" + state
                    + " | emitter=" + emitterClass
                    + " | superclass=" + superclass
                    + " | superclassPackagePrivate=" + expectedSuperclassIsPackagePrivate
                    + " | prepareForBlock=" + prepareForBlock.ownership()
                    + "@" + prepareForBlock.declaringClass()
                    + " | end=" + end.ownership()
                    + "@" + end.declaringClass()
                    + " | reason=" + reason;
        }
    }

    /** Inspect the active Flywheel class without initializing it. */
    public static Report inspect(ClassLoader loader) {
        ClassLoader effectiveLoader = loader == null
                ? FlywheelEmitterAbiProbe.class.getClassLoader() : loader;
        try {
            Class<?> emitter = Class.forName(EMITTER_CLASS, false, effectiveLoader);
            return inspectClass(emitter, EXPECTED_SUPERCLASS, END_PARAMETER);
        } catch (ClassNotFoundException exception) {
            return unavailable(State.NOT_PRESENT, "Flywheel NeoForge emitter class was not found");
        } catch (LinkageError | RuntimeException exception) {
            return unavailable(State.UNKNOWN,
                    "Flywheel emitter metadata could not be inspected: " + exception.getClass().getSimpleName());
        }
    }

    static Report inspectClass(Class<?> emitterClass, String expectedSuperclass, String endParameter) {
        if (emitterClass == null) return unavailable(State.UNKNOWN, "Emitter class was null");

        Class<?> parent = emitterClass.getSuperclass();
        String parentName = parent == null ? "none" : parent.getName();
        boolean expectedParentIsPackagePrivate = parent != null
                && parent.getName().equals(expectedSuperclass)
                && !Modifier.isPublic(parent.getModifiers());

        MethodResult prepare = findMethod(emitterClass, expectedSuperclass,
                "prepareForBlock", new String[0], "()V");
        MethodResult end = findMethod(emitterClass, expectedSuperclass,
                "end", new String[]{endParameter},
                "(L" + endParameter.replace('.', '/') + ";)V");

        boolean expectedInherited = prepare.ownership() == MethodOwnership.INHERITED_FROM_EXPECTED_SUPERCLASS
                && end.ownership() == MethodOwnership.INHERITED_FROM_EXPECTED_SUPERCLASS;
        boolean syntheticBridge = prepare.ownership() == MethodOwnership.SYNTHETIC_BRIDGE_ON_TARGET
                && end.ownership() == MethodOwnership.SYNTHETIC_BRIDGE_ON_TARGET;
        boolean direct = prepare.ownership() == MethodOwnership.DECLARED_ON_TARGET
                && end.ownership() == MethodOwnership.DECLARED_ON_TARGET;

        State state = expectedInherited ? State.EXPECTED_INHERITED_LIFECYCLE
                : syntheticBridge ? State.SYNTHETIC_BRIDGE_LIFECYCLE
                : direct ? State.DIRECT_LIFECYCLE : State.INCOMPATIBLE;
        String reason;
        if (expectedInherited) {
            reason = "Both lifecycle methods are inherited from MeshEmitter and are not declared "
                    + "in the emitter class file. A Mixin targeting only NeoforgeMeshEmitter must "
                    + "not assume inherited methods are selectable in the target class.";
        } else if (syntheticBridge) {
            reason = "Both lifecycle methods are compiler-generated synthetic bridge declarations "
                    + "on NeoforgeMeshEmitter. Mixin 0.8.7 scans targetClassNode.methods without "
                    + "filtering synthetic methods, so exact name/descriptor selectors can match "
                    + "these bytecode declarations; runtime injector application remains to be verified.";
        } else if (direct) {
            reason = "Both lifecycle methods are declared directly on the emitter target.";
        } else {
            reason = "The observed lifecycle method ownership or descriptors differ from the expected ABI; "
                    + "do not enable an adapter based on this probe alone.";
        }

        return new Report(state, emitterClass.getName(), parentName,
                expectedParentIsPackagePrivate, prepare, end, reason);
    }

    private static MethodResult findMethod(Class<?> target, String expectedSuperclass,
                                           String name, String[] parameterTypes, String descriptor) {
        Class<?> current = target;
        boolean first = true;
        try {
            while (current != null) {
                for (Method method : current.getDeclaredMethods()) {
                    if (!method.getName().equals(name) || method.getReturnType() != void.class
                            || !Modifier.isPublic(method.getModifiers())) {
                        continue;
                    }
                    Class<?>[] actualParameters = method.getParameterTypes();
                    if (actualParameters.length != parameterTypes.length) continue;
                    boolean matches = true;
                    for (int i = 0; i < actualParameters.length; i++) {
                        if (!actualParameters[i].getName().equals(parameterTypes[i])) {
                            matches = false;
                            break;
                        }
                    }
                    if (!matches) continue;

                    MethodOwnership ownership = first
                            ? method.isBridge() && method.isSynthetic()
                                    ? MethodOwnership.SYNTHETIC_BRIDGE_ON_TARGET
                                    : MethodOwnership.DECLARED_ON_TARGET
                            : current.getName().equals(expectedSuperclass)
                                    ? MethodOwnership.INHERITED_FROM_EXPECTED_SUPERCLASS
                                    : MethodOwnership.INHERITED_FROM_OTHER_SUPERCLASS;
                    return new MethodResult(name, descriptor, ownership, current.getName());
                }
                current = current.getSuperclass();
                first = false;
            }
        } catch (LinkageError | SecurityException exception) {
            return new MethodResult(name, descriptor, MethodOwnership.UNKNOWN,
                    exception.getClass().getSimpleName());
        }
        return new MethodResult(name, descriptor, MethodOwnership.MISSING, "none");
    }

    private static Report unavailable(State state, String reason) {
        MethodResult missingPrepare = new MethodResult("prepareForBlock", "()V",
                state == State.UNKNOWN ? MethodOwnership.UNKNOWN : MethodOwnership.MISSING, "none");
        MethodResult missingEnd = new MethodResult("end",
                "(Lcom/google/common/collect/ImmutableList$Builder;)V",
                state == State.UNKNOWN ? MethodOwnership.UNKNOWN : MethodOwnership.MISSING, "none");
        return new Report(state, "unavailable", "unknown", false,
                missingPrepare, missingEnd, reason);
    }
}