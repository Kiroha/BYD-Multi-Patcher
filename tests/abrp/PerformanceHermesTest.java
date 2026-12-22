package com.bydspotifymanager.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.ZipFile;

/** Original-artifact composition, bounds and authentication checks for the light-map overlay. */
public final class PerformanceHermesTest {
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 3) {
            throw new IllegalArgumentException("PerformanceHermesTest original-7112-base.apk-or-bundle"
                    + " [output-light-map.bundle [original-718-base.apk-or-bundle]]");
        }
        byte[] original = read(Path.of(args[0]));
        check(hash(original).equals("7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8"),
                "authentic 7.1.12 original");
        for (int legacy = 0; legacy < 4; legacy++) {
            boolean auto = (legacy & 2) != 0, tts = (legacy & 1) != 0;
            byte[] baseline = AbrpPatchUtil.patchHermesBundle(original, auto, tts);
            for (int google = 0; google < 4; google++) {
                boolean gms = (google & 1) != 0, analytics = (google & 2) != 0;
                byte[] prior = AbrpGoogleHermesPatch.patch(baseline, AbrpVersionProfile.VERSION_7112,
                        auto, tts, gms, analytics);
                byte[] preserved = prior.clone();
                for (int light = 0; light < 2; light++) {
                    boolean enabled = light != 0;
                    byte[] output = AbrpPerformanceHermesPatch.patch(prior, AbrpVersionProfile.VERSION_7112,
                            auto, tts, gms, analytics, enabled);
                    check(Arrays.equals(prior, preserved), "input preserved");
                    if (!enabled) check(output == prior, "disabled path preserves bytes and allocation");
                    int changes = 0;
                    for (int i = 0; i < prior.length - 20; i++) {
                        if (prior[i] == output[i]) continue;
                        check(enabled && ((i >= 0x8640de && i < 0x8640e2)
                                || (i >= 0x869a6a && i < 0x869a6e)), "only the two layout buffer indices change");
                        changes++;
                    }
                    check(changes == (enabled ? 6 : 0), "exact changed-byte count");
                    check(Arrays.equals(baseline, AbrpPerformanceHermesPatch.normalizeAndVerify(output,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, enabled)),
                            "normalization authenticates the full legacy bundle");
                    fails(() -> AbrpPerformanceHermesPatch.normalizeAndVerify(output,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, !enabled));
                    byte[] corrupt = output.clone();
                    corrupt[0x20000] ^= 1;
                    repairFooter(corrupt);
                    fails(() -> AbrpPerformanceHermesPatch.normalizeAndVerify(corrupt,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, enabled));
                    byte[] badFooter = output.clone();
                    badFooter[badFooter.length - 1] ^= 1;
                    fails(() -> AbrpPerformanceHermesPatch.normalizeAndVerify(badFooter,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, enabled));
                    byte[] partial = output.clone();
                    partial[0x8640de] ^= 1;
                    repairFooter(partial);
                    fails(() -> AbrpPerformanceHermesPatch.normalizeAndVerify(partial,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, enabled));
                    if (enabled) fails(() -> AbrpPerformanceHermesPatch.patch(output,
                            AbrpVersionProfile.VERSION_7112, auto, tts, gms, analytics, true));
                    if (legacy == 3 && google == 3 && enabled && args.length >= 2) {
                        Files.write(Path.of(args[1]), output);
                        Files.write(Path.of(args[1] + ".prior.bundle"), prior);
                    }
                }
            }
        }
        for (AbrpVersionProfile old : new AbrpVersionProfile[]{
                AbrpVersionProfile.VERSION_717, AbrpVersionProfile.VERSION_718}) {
            check(!AbrpPerformanceHermesPatch.supports(old), "old profiles explicitly unsupported");
            fails(() -> AbrpPerformanceHermesPatch.patch(null, old, false, false, false, false, true));
            fails(() -> AbrpPerformanceHermesPatch.normalizeAndVerify(null, old,
                    false, false, false, false, true));
        }
        if (args.length == 3) {
            byte[] old = read(Path.of(args[2]));
            for (int legacy = 0; legacy < 4; legacy++) {
                boolean auto = (legacy & 2) != 0, tts = (legacy & 1) != 0;
                byte[] baseline = AbrpPatchUtil.patchHermesBundle(old, auto, tts);
                check(AbrpPerformanceHermesPatch.patch(baseline, AbrpVersionProfile.VERSION_718,
                        auto, tts, false, false, false) == baseline, "7.1.8 disabled path unchanged");
                check(AbrpPerformanceHermesPatch.normalizeAndVerify(baseline, AbrpVersionProfile.VERSION_718,
                        auto, tts, false, false, false) == baseline, "7.1.8 verifier unchanged");
            }
        }
        System.out.println("PASS light-map Hermes: 32 compositions, disabled-byte identity, exact change bounds,"
                + " complete normalized authentication, option mismatch, repaired-footer tamper,"
                + " partial edit, footer/repatch and unsupported-profile rejection; optional 7.1.8 regression");
    }

    private static byte[] read(Path path) throws Exception {
        if (!path.toString().endsWith(".apk")) return Files.readAllBytes(path);
        try (ZipFile zip = new ZipFile(path.toFile())) {
            return zip.getInputStream(zip.getEntry("assets/index.android.bundle")).readAllBytes();
        }
    }

    private static String hash(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder output = new StringBuilder();
        for (byte value : digest) output.append(String.format("%02x", value & 255));
        return output.toString();
    }

    private static void repairFooter(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(data, 0, data.length - 20);
        System.arraycopy(digest.digest(), 0, data, data.length - 20, 20);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void fails(Action action) throws Exception {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection");
    }

    private interface Action { void run() throws Exception; }
}
