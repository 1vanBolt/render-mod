package dev.rendercore.engine.flywheel;

/** Dependency-free checks for the positive, synchronous shader-ownership marker. */
public final class FlywheelIrisShaderCreationScopeSmokeTest {
    private FlywheelIrisShaderCreationScopeSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        check(!FlywheelIrisShaderCreationScope.owns("rendercore_test"),
                "no shader is owned outside a scope");

        try (FlywheelIrisShaderCreationScope.Scope ignored =
                     FlywheelIrisShaderCreationScope.enter("rendercore_flywheel_block")) {
            check(FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                    "exact active name is owned");
            check(!FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_other"),
                    "different name is not owned");
            check(!FlywheelIrisShaderCreationScope.owns(null),
                    "null name is not owned");

            try (FlywheelIrisShaderCreationScope.Scope nested =
                         FlywheelIrisShaderCreationScope.enter("rendercore_flywheel_shadow")) {
                check(FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_shadow"),
                        "nested scope temporarily owns its exact name");
                check(!FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                        "outer name is not active inside nested scope");
            }
            check(FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                    "closing nested scope restores outer ownership");

            try (FlywheelIrisShaderCreationScope.Scope sameName =
                         FlywheelIrisShaderCreationScope.enter("rendercore_flywheel_block")) {
                check(FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                        "nested scope with the same name is still positively scoped");
            }
            check(FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                    "same-name nested scope restores the exact outer frame");
        }

        check(!FlywheelIrisShaderCreationScope.owns("rendercore_flywheel_block"),
                "closing outer scope clears ownership");

        FlywheelIrisShaderCreationScope.Scope outer =
                FlywheelIrisShaderCreationScope.enter("outer");
        FlywheelIrisShaderCreationScope.Scope inner =
                FlywheelIrisShaderCreationScope.enter("inner");
        check(rejectsClose(outer), "out-of-order close is rejected");
        inner.close();
        outer.close();
        check(rejectsClose(outer), "duplicate close is rejected");

        check(rejectsBlankName(), "blank names are rejected");
        System.out.println("FlywheelIrisShaderCreationScopeSmokeTest: PASS");
    }

    private static boolean rejectsClose(FlywheelIrisShaderCreationScope.Scope scope) {
        try {
            scope.close();
            return false;
        } catch (IllegalStateException expected) {
            return true;
        }
    }

    private static boolean rejectsBlankName() {
        try {
            FlywheelIrisShaderCreationScope.enter("  ");
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
