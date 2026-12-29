package dev.rendercore.compat.iris;

/** Dependency-light checks for Iris and Distant Horizons attachment transitions. */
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

        require(IrisDepthAttachmentCompat.shouldSkipForState(null, true, false, false, false, false),
                "an unknown Iris shader-pack state must fail closed");
        require(!IrisDepthAttachmentCompat.shouldSkipForState(false, false, false, true, false, false),
                "Iris without an active shader pack must not block scaling");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, false, false, false, false, false),
                "an active shader pack must wait for the Iris target hook");
        require(!IrisDepthAttachmentCompat.shouldSkipForState(true, true, false, false, false, false),
                "a verified Iris adapter may allow scaling without DH");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, true, true, false, true, false),
                "an unavailable Iris adapter must block scaling");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, true, false, true, false, false),
                "DH integration must be verified before scaling");
        require(IrisDepthAttachmentCompat.shouldSkipForState(true, true, false, true, true, true),
                "a pending DH depth restoration must block the next scaled pass");
        require(IrisDepthAttachmentCompat.shouldConfirmReadyAfterResize(false),
                "a normally returned Iris resize may confirm the adapter");
        require(!IrisDepthAttachmentCompat.shouldConfirmReadyAfterResize(true),
                "an unavailable Iris adapter must never be marked ready");

        require(!IrisDepthAttachmentCompat.shouldClearDhReattachPending(false, true),
                "a DH return hook without a matching reconnect start must not clear pending state");
        require(!IrisDepthAttachmentCompat.shouldClearDhReattachPending(true, false),
                "an aborted DH reconnect must keep restoration pending");
        require(IrisDepthAttachmentCompat.shouldClearDhReattachPending(true, true),
                "a normally returned DH reconnect may clear restoration pending state");
        require(!IrisDepthAttachmentCompat.shouldSkipForState(true, true, false, true, true, false),
                "verified Iris and DH hooks may allow scaling");

        System.out.println("IrisDepthAttachmentCompatSmokeTest: PASS");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}