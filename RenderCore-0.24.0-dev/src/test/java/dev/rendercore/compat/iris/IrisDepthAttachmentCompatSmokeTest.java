package dev.rendercore.compat.iris;

/** Dependency-light checks for Iris depth texture identity/version transitions. */
public final class IrisDepthAttachmentCompatSmokeTest {
    private IrisDepthAttachmentCompatSmokeTest() {
    }

    public static void main(String[] args) {
        require(!IrisDepthAttachmentCompat.requiresVersionBump(7, 7, 3, 3),
                "same texture and version must not force a reattachment");
        require(!IrisDepthAttachmentCompat.requiresVersionBump(7, 9, 3, 4),
                "an already changed version must use Iris' normal reattachment path");
        require(IrisDepthAttachmentCompat.requiresVersionBump(7, 9, 3, 3),
                "a changed texture with an unchanged version must force reattachment");
        require(IrisDepthAttachmentCompat.requiresVersionBump(0, 9, 0, 0),
                "a zero-initialized target must still detect a different texture identity");

        require(IrisDepthAttachmentCompat.shouldSkipForState(null, true, false),
                "an unknown Iris shader-pack state must fail closed");
        require(!IrisDepthAttachmentCompat.shouldSkipForState(false, false, false),
                "Iris without an active shader pack must not block scaling");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, false, false),
                "an active shader pack must wait for the adapter's first verified target");
        require(!IrisDepthAttachmentCompat.shouldSkipForState(true, true, false),
                "a verified adapter may allow scaling with an active shader pack");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, true, true),
                "an unavailable adapter must block scaling even after a prior successful hook");

        System.out.println("IrisDepthAttachmentCompatSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
