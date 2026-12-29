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

        System.out.println("IrisDepthAttachmentCompatSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
