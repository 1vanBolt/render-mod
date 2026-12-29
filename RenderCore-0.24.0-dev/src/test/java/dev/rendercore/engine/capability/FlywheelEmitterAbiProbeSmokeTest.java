package dev.rendercore.engine.capability;

/** Dependency-free checks for reflective Flywheel emitter method-ownership detection. */
public final class FlywheelEmitterAbiProbeSmokeTest {
    private FlywheelEmitterAbiProbeSmokeTest() {
    }

    public static void main(String[] args) {
        FlywheelEmitterAbiProbe.Report inherited = FlywheelEmitterAbiProbe.inspectClass(
                FakeNeoforgeMeshEmitter.class,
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

        FakeNeoforgeMeshEmitter fixture = new FakeNeoforgeMeshEmitter();
        require(fixture != null, "Fixture must be constructible without optional mod classes");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class FakeImmutableListBuilder {
    }

    private static class FakeMeshEmitter {
        public void prepareForBlock() {
        }

        public void end(FakeImmutableListBuilder builder) {
        }
    }

    private static final class FakeNeoforgeMeshEmitter extends FakeMeshEmitter {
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
