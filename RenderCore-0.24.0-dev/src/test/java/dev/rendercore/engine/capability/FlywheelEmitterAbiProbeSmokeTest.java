package dev.rendercore.engine.capability;

/** Dependency-free checks for reflective Flywheel emitter method-ownership detection. */
public final class FlywheelEmitterAbiProbeSmokeTest {
    private FlywheelEmitterAbiProbeSmokeTest() {
    }

    public static void main(String[] args) {
        FlywheelEmitterAbiProbe.Report inherited = FlywheelEmitterAbiProbe.inspectClass(
                FakeInheritedEmitter.class,
                FakeMeshEmitter.class.getName(),
                FakeImmutableListBuilder.class.getName());
        require(inherited.state() == FlywheelEmitterAbiProbe.State.EXPECTED_INHERITED_LIFECYCLE,
                "Inherited lifecycle methods must be identified on the expected superclass");
        require(inherited.expectedSuperclassIsPackagePrivate(),
                "The expected package-private superclass must be reported");
        require(inherited.prepareForBlock().ownership()
                        == FlywheelEmitterAbiProbe.MethodOwnership.INHERITED_FROM_EXPECTED_SUPERCLASS,
                "prepareForBlock must report inherited ownership");
        require(inherited.end().ownership()
                        == FlywheelEmitterAbiProbe.MethodOwnership.INHERITED_FROM_EXPECTED_SUPERCLASS,
                "end must report inherited ownership");

        FlywheelEmitterAbiProbe.Report syntheticBridge = FlywheelEmitterAbiProbe.inspectClass(
                FakeNeoforgeMeshEmitter.class,
                FakeMeshEmitter.class.getName(),
                FakeImmutableListBuilder.class.getName());
        require(syntheticBridge.state() == FlywheelEmitterAbiProbe.State.SYNTHETIC_BRIDGE_LIFECYCLE,
                "Public subclasses of package-private emitters must detect compiler-generated bridge methods");
        require(syntheticBridge.prepareForBlock().ownership()
                        == FlywheelEmitterAbiProbe.MethodOwnership.SYNTHETIC_BRIDGE_ON_TARGET,
                "prepareForBlock must identify a synthetic bridge declared on the target");
        require(syntheticBridge.end().ownership()
                        == FlywheelEmitterAbiProbe.MethodOwnership.SYNTHETIC_BRIDGE_ON_TARGET,
                "end must identify a synthetic bridge declared on the target");

        FlywheelEmitterAbiProbe.Report direct = FlywheelEmitterAbiProbe.inspectClass(
                FakeDirectEmitter.class,
                FakeMeshEmitter.class.getName(),
                FakeImmutableListBuilder.class.getName());
        require(direct.state() == FlywheelEmitterAbiProbe.State.DIRECT_LIFECYCLE,
                "Direct declarations must be distinguished from inherited declarations");

        FlywheelEmitterAbiProbe.Report missing = FlywheelEmitterAbiProbe.inspectClass(
                FakeBrokenEmitter.class,
                FakeMeshEmitter.class.getName(),
                FakeImmutableListBuilder.class.getName());
        require(missing.state() == FlywheelEmitterAbiProbe.State.INCOMPATIBLE,
                "Missing lifecycle methods must fail closed");

        FlywheelEmitterAbiProbe.Report unexpectedParent = FlywheelEmitterAbiProbe.inspectClass(
                FakeWrongParentEmitter.class,
                FakeMeshEmitter.class.getName(),
                FakeImmutableListBuilder.class.getName());
        require(unexpectedParent.state() == FlywheelEmitterAbiProbe.State.INCOMPATIBLE,
                "Methods inherited from an unexpected superclass must fail closed");
        require(unexpectedParent.prepareForBlock().ownership()
                        == FlywheelEmitterAbiProbe.MethodOwnership.INHERITED_FROM_OTHER_SUPERCLASS,
                "Unexpected inherited ownership must be identified");

        FlywheelEmitterAbiProbe.Report absent = FlywheelEmitterAbiProbe.inspect(
                new ClassLoader(FlywheelEmitterAbiProbeSmokeTest.class.getClassLoader()) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                        if (FlywheelEmitterAbiProbe.EMITTER_CLASS.equals(name)) {
                            throw new ClassNotFoundException(name);
                        }
                        return super.loadClass(name, resolve);
                    }
                });
        require(absent.state() == FlywheelEmitterAbiProbe.State.NOT_PRESENT,
                "Missing optional Flywheel classes must produce a diagnostic, not an exception");

        FakeNeoforgeMeshEmitter fixture = new FakeNeoforgeMeshEmitter();
        require(fixture != null, "Fixture must be constructible without optional mod classes");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static class FakeImmutableListBuilder {
    }

    static class FakeMeshEmitter {
        public void prepareForBlock() {
        }

        public void end(FakeImmutableListBuilder builder) {
        }
    }

    private static final class FakeInheritedEmitter extends FakeMeshEmitter {
    }

    public static final class FakeNeoforgeMeshEmitter extends FakeMeshEmitter {
    }

    private static class FakeOtherMeshEmitter {
        public void prepareForBlock() {
        }

        public void end(FakeImmutableListBuilder builder) {
        }
    }

    private static final class FakeWrongParentEmitter extends FakeOtherMeshEmitter {
    }

    private static final class FakeDirectEmitter {
        public void prepareForBlock() {
        }

        public void end(FakeImmutableListBuilder builder) {
        }
    }

    private static final class FakeBrokenEmitter {
    }
}