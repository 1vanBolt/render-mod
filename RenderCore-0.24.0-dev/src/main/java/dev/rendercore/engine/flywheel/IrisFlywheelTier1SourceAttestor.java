package dev.rendercore.engine.flywheel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.HexFormat;

/**
 * Attests the exact Flywheel 1.0.7-48 source resources and instance layout used
 * by the narrow Tier 1 candidate policy.
 *
 * <p>Callers must provide the resolved resource contents after resource-pack
 * resolution. Resource IDs alone are not sufficient because resources can be
 * overridden. Hashes are computed over UTF-8 content after CRLF-to-LF
 * normalization; no whitespace trimming or GLSL rewriting is performed.</p>
 */
public final class IrisFlywheelTier1SourceAttestor {
    private static final Map<String, String> COMMON_SOURCE_SHA256 = Map.of(
            "flywheel:material/default.vert",
            "d7932fb89d814d6875075d04fd34b052b1a303142dd178f7b627dbf387bae687",
            "flywheel:material/default.frag",
            "504e09efeb6990f6b838f9a76589e94368e2c4c8f07dac51c3cac6cf0b476dd7",
            "flywheel:light/smooth_when_embedded.glsl",
            "701cb4f6b711979debd124cd662d19d6c286c5bae458b5a193aa8c08c3a02dfe",
            "flywheel:fog/none.glsl",
            "03cf3dd96640749229aee95c56dcb15d8324ac74b2cf12bc8b17d83b4488f165",
            "flywheel:cutout/off.glsl",
            "12c03c5ab87a6085e6af6bd47fd461dac416aa49a5b80e622b294f7461d51518"
    );

    private static final Map<String, InstanceContract> INSTANCE_CONTRACTS = Map.of(
            "flywheel:instance/transformed.vert", new InstanceContract(
                    "829b0c44e931fbbf004ad10e0bd146d9daaf099bb1232a741939789b5dabc609",
                    "size=76;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0"),
            "flywheel:instance/posed.vert", new InstanceContract(
                    "f6c0c2ba8d464d75823b76f00a54d9acf7b5f20d020d53a8889186036f7cd824",
                    "size=112;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|pose:float_mat4@12+64/0|normal:float_mat3@76+36/0"),
            "flywheel:instance/oriented.vert", new InstanceContract(
                    "d11968fcfc8e79b10f0f2abf9155e805ae7f0c2df434f4bd27395f0182a7ab01",
                    "size=52;align=4;color:normalized_ubyte[4]@0+4/0|overlay:short[2]@4+4/0|light:ushort[2]@8+4/0|position:float[3]@12+12/0|pivot:float[3]@24+12/0|rotation:float[4]@36+16/0")
    );

    private IrisFlywheelTier1SourceAttestor() {
    }

    public enum Failure {
        UNSUPPORTED_INSTANCE_SHADER,
        MISSING_SOURCE,
        SOURCE_HASH_MISMATCH,
        INSTANCE_LAYOUT_MISMATCH
    }

    public static final class Result {
        private final Set<Failure> failures;
        private final Set<String> verifiedResources;
        private final String instanceVertexShader;

        private Result(Set<Failure> failures, Set<String> verifiedResources, String instanceVertexShader) {
            this.failures = Set.copyOf(failures);
            this.verifiedResources = Set.copyOf(verifiedResources);
            this.instanceVertexShader = instanceVertexShader;
        }

        public Set<Failure> failures() {
            return failures;
        }

        public Set<String> verifiedResources() {
            return verifiedResources;
        }

        public String instanceVertexShader() {
            return instanceVertexShader;
        }

        public boolean sourceAttested() {
            return !failures.contains(Failure.MISSING_SOURCE)
                    && !failures.contains(Failure.SOURCE_HASH_MISMATCH)
                    && !failures.contains(Failure.UNSUPPORTED_INSTANCE_SHADER);
        }

        public boolean instanceLayoutAttested() {
            return !failures.contains(Failure.INSTANCE_LAYOUT_MISMATCH)
                    && !failures.contains(Failure.UNSUPPORTED_INSTANCE_SHADER);
        }

        public boolean verified() {
            return failures.isEmpty();
        }
    }

    public static Result inspect(Map<String, String> resolvedSourceContents,
                                 String instanceVertexShader,
                                 String instanceLayoutSignature) {
        java.util.Objects.requireNonNull(resolvedSourceContents, "resolvedSourceContents");
        java.util.EnumSet<Failure> failures = java.util.EnumSet.noneOf(Failure.class);
        java.util.LinkedHashSet<String> verified = new java.util.LinkedHashSet<>();

        InstanceContract instance = INSTANCE_CONTRACTS.get(instanceVertexShader);
        if (instance == null) {
            failures.add(Failure.UNSUPPORTED_INSTANCE_SHADER);
            return new Result(failures, verified, instanceVertexShader);
        }

        for (Map.Entry<String, String> expected : COMMON_SOURCE_SHA256.entrySet()) {
            verify(expected.getKey(), expected.getValue(), resolvedSourceContents, failures, verified);
        }
        verify(instanceVertexShader, instance.sourceSha256(), resolvedSourceContents, failures, verified);

        if (!instance.layoutSignature().equals(instanceLayoutSignature)) {
            failures.add(Failure.INSTANCE_LAYOUT_MISMATCH);
        }
        return new Result(failures, verified, instanceVertexShader);
    }

    public static Set<String> requiredResourceIds(String instanceVertexShader) {
        InstanceContract instance = INSTANCE_CONTRACTS.get(instanceVertexShader);
        if (instance == null) return Set.of();
        java.util.LinkedHashSet<String> resources = new java.util.LinkedHashSet<>(COMMON_SOURCE_SHA256.keySet());
        resources.add(instanceVertexShader);
        return Set.copyOf(resources);
    }

    public static String sha256(String source) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalize(source).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static void verify(String resourceId, String expectedHash,
                               Map<String, String> sources,
                               Set<Failure> failures, Set<String> verified) {
        String source = sources.get(resourceId);
        if (source == null) {
            failures.add(Failure.MISSING_SOURCE);
            return;
        }
        if (!expectedHash.equals(sha256(source))) {
            failures.add(Failure.SOURCE_HASH_MISMATCH);
            return;
        }
        verified.add(resourceId);
    }

    private static String normalize(String source) {
        if (source == null) throw new IllegalArgumentException("source must not be null");
        return source.replace("\r\n", "\n");
    }

    private record InstanceContract(String sourceSha256, String layoutSignature) {
    }
}
