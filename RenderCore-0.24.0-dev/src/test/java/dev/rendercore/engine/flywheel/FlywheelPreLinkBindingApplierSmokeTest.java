package dev.rendercore.engine.flywheel;

/** Validates declaration-aware Flywheel location application without a GL context. */
public final class FlywheelPreLinkBindingApplierSmokeTest {
    private FlywheelPreLinkBindingApplierSmokeTest() {
    }

    public static void main(String[] args) {
        appliesVertexInputLocation();
        appliesFragmentOutputLocation();
        preservesMatchingExplicitLocation();
        rejectsConflictsAndAmbiguity();
        rejectsMultiDeclaratorLocationCollisions();
        preservesPreprocessorDirectives();
        rejectsUnsafeDirectiveRelocation();
        rejectsDirectiveBeforeVersion();
        rejectsMissingDeclarationsAndUnsupportedVersions();
        System.out.println("FlywheelPreLinkBindingApplierSmokeTest: PASS");
    }

    private static FlywheelPreLinkBindingRecorder.Bindings bindings(String attribute, int attributeLocation,
                                                                      String output, int outputLocation) {
        return FlywheelPreLinkBindingRecorder.capture(program -> {
            program.bindAttribLocation(attribute, attributeLocation);
            program.bindFragDataLocation(output, outputLocation);
        });
    }

    private static void appliesVertexInputLocation() {
        String source = """
                #version 330
                #define RC_VERTEX 1
                in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source, bindings("_flw_aPos", 4, "_flw_outputColor", 0),
                FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(result.accepted(), "vertex input should be transformed: " + result.failure());
        require(result.source().contains("layout") && result.source().contains("location")
                        && result.source().contains("_flw_aPos"),
                "AST output must contain explicit vertex input location");
        require(result.source().contains("#define RC_VERTEX 1"), "macro directive must survive AST printing");
    }

    private static void appliesFragmentOutputLocation() {
        String source = """
                #version 330
                out vec4 _flw_outputColor;
                void main() { _flw_outputColor = vec4(1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source, bindings("_flw_aPos", 0, "_flw_outputColor", 2),
                FlywheelPreLinkBindingApplier.Stage.FRAGMENT);
        require(result.accepted(), "fragment output should be transformed: " + result.failure());
        require(result.source().contains("location") && result.source().contains("_flw_outputColor"),
                "AST output must contain explicit fragment output location");
    }

    private static void preservesMatchingExplicitLocation() {
        String source = """
                #version 330
                layout(location = 3) in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source, bindings("_flw_aPos", 3, "_flw_outputColor", 0),
                FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(result.accepted(), "matching explicit location should be accepted: " + result.failure());
    }

    private static void rejectsConflictsAndAmbiguity() {
        String conflict = """
                #version 330
                layout(location = 1) in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var conflicting = FlywheelPreLinkBindingApplier.apply(conflict,
                bindings("_flw_aPos", 3, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!conflicting.accepted()
                        && conflicting.failure() == FlywheelPreLinkBindingApplier.Failure.EXISTING_LOCATION_CONFLICT,
                "different existing location must fail closed");

        String collision = """
                #version 330
                layout(location = 3) in vec3 unrelatedInput;
                in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos + unrelatedInput, 1.0); }
                """;
        var colliding = FlywheelPreLinkBindingApplier.apply(collision,
                bindings("_flw_aPos", 3, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!colliding.accepted()
                        && colliding.failure() == FlywheelPreLinkBindingApplier.Failure.EXISTING_LOCATION_COLLISION,
                "unrelated declaration occupying requested location must fail closed");

        String multiple = """
                #version 330
                in vec3 _flw_aPos, otherInput;
                void main() { gl_Position = vec4(_flw_aPos + otherInput, 1.0); }
                """;
        var ambiguous = FlywheelPreLinkBindingApplier.apply(multiple,
                bindings("_flw_aPos", 3, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!ambiguous.accepted()
                        && ambiguous.failure() == FlywheelPreLinkBindingApplier.Failure.MISSING_OR_AMBIGUOUS_DECLARATION,
                "multi-declarator target must fail closed");
    }

    private static void rejectsMultiDeclaratorLocationCollisions() {
        String source = """
                #version 330
                layout(location = 3) in vec3 unrelatedInput, secondInput;
                in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos + unrelatedInput + secondInput, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source,
                bindings("_flw_aPos", 3, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!result.accepted()
                        && result.failure() == FlywheelPreLinkBindingApplier.Failure.EXISTING_LOCATION_COLLISION,
                "multi-declarator declaration occupying requested location must fail closed");
    }

    private static void preservesPreprocessorDirectives() {
        String source = """
                #version 330
                #extension GL_ARB_explicit_attrib_location : enable
                #define RC_TEMP 1
                #undef RC_TEMP
                #define RC_TEMP 1
                #pragma optimize(on)
                in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source,
                bindings("_flw_aPos", 4, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(result.accepted(), "shader with supported preprocessor directives should transform: " + result.failure());
        require(result.source().contains("#extension GL_ARB_explicit_attrib_location : enable"),
                "extension directive must survive AST printing");
        require(result.source().contains("#define RC_TEMP 1"), "define directive must survive AST printing");
        require(count(result.source(), "#define RC_TEMP 1") == 2,
                "repeated directives must retain their original multiplicity and order");
        require(result.source().indexOf("#define RC_TEMP 1") < result.source().indexOf("#undef RC_TEMP")
                        && result.source().lastIndexOf("#define RC_TEMP 1") > result.source().indexOf("#undef RC_TEMP"),
                "preprocessor directive order must be preserved");
        require(result.source().contains("#undef RC_TEMP"), "undef directive must survive AST printing");
        require(result.source().contains("#pragma optimize(on)"), "pragma directive must survive AST printing");
    }

    private static void rejectsUnsafeDirectiveRelocation() {
        String source = """
                #version 330
                in vec3 _flw_aPos;
                #define RC_LATE 1
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source,
                bindings("_flw_aPos", 4, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!result.accepted()
                        && result.failure() == FlywheelPreLinkBindingApplier.Failure.UNSUPPORTED_DIRECTIVE_LAYOUT,
                "mid-shader preprocessor directive must not be relocated to the prefix");
    }

    private static void rejectsDirectiveBeforeVersion() {
        String source = """
                #define RC_EARLY 1
                #version 330
                in vec3 _flw_aPos;
                void main() { gl_Position = vec4(_flw_aPos, 1.0); }
                """;
        var result = FlywheelPreLinkBindingApplier.apply(source,
                bindings("_flw_aPos", 4, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!result.accepted()
                        && result.failure() == FlywheelPreLinkBindingApplier.Failure.UNSUPPORTED_DIRECTIVE_LAYOUT,
                "directive before #version must fail closed");
    }

    private static int count(String source, String token) {
        int count = 0;
        int offset = 0;
        while ((offset = source.indexOf(token, offset)) >= 0) {
            count++;
            offset += token.length();
        }
        return count;
    }

    private static void rejectsMissingDeclarationsAndUnsupportedVersions() {
        String missing = "#version 330\nvoid main() { gl_Position = vec4(0.0); }";
        var absent = FlywheelPreLinkBindingApplier.apply(missing,
                bindings("_flw_aPos", 0, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!absent.accepted()
                        && absent.failure() == FlywheelPreLinkBindingApplier.Failure.MISSING_OR_AMBIGUOUS_DECLARATION,
                "missing binding declaration must fail closed");

        String oldVersion = "#version 120\nattribute vec3 _flw_aPos; void main() { gl_Position = vec4(_flw_aPos, 1.0); }";
        var unsupported = FlywheelPreLinkBindingApplier.apply(oldVersion,
                bindings("_flw_aPos", 0, "_flw_outputColor", 0), FlywheelPreLinkBindingApplier.Stage.VERTEX);
        require(!unsupported.accepted()
                        && unsupported.failure() == FlywheelPreLinkBindingApplier.Failure.UNSUPPORTED_VERSION,
                "legacy GLSL without core explicit locations must fail closed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
