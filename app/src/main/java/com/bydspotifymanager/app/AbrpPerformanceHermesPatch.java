package com.bydspotifymanager.app;

import java.security.MessageDigest;

/** Optional removal of decorative 3D buildings from the bundled ABRP day/night styles. */
final class AbrpPerformanceHermesPatch {
    // Retarget only these two layout constructors to the existing {visibility:"none"}
    // literal. The shared "visible" string and literal buffers remain untouched.
    private static final Edit[] EDITS = {
            // #2624 ABRP day, building-3d.layout; preserve the original register and shape.
            new Edit(0x008640d8, "020dc904000055ed0100", "020dc9040000546c0500"),
            // #2625 ABRP night, building-3d.layout.
            new Edit(0x00869a64, "0204c904000055ed0100", "0204c9040000546c0500")
    };

    private AbrpPerformanceHermesPatch() {}

    static boolean supports(AbrpVersionProfile profile) {
        return profile == AbrpVersionProfile.VERSION_7112;
    }

    static byte[] patch(byte[] input, AbrpVersionProfile profile,
                        boolean automaticAppearance, boolean nativeTts,
                        boolean disableGooglePlayServices, boolean disableGoogleAnalytics,
                        boolean lightMap) throws Exception {
        requireSupported(profile, lightMap);
        AbrpGoogleHermesPatch.normalizeAndVerify(input, profile, automaticAppearance, nativeTts,
                disableGooglePlayServices, disableGoogleAnalytics);
        if (!lightMap) return input;
        byte[] output = input.clone();
        for (Edit edit : EDITS) {
            edit.require(output, edit.before);
            System.arraycopy(edit.after, 0, output, edit.offset, edit.after.length);
        }
        repairFooter(output);
        normalizeAndVerify(output, profile, automaticAppearance, nativeTts,
                disableGooglePlayServices, disableGoogleAnalytics, true);
        return output;
    }

    /** Restore this overlay before the existing Google/legacy complete-bundle verification. */
    static byte[] normalizeAndVerify(byte[] input, AbrpVersionProfile profile,
                                    boolean automaticAppearance, boolean nativeTts,
                                    boolean disableGooglePlayServices, boolean disableGoogleAnalytics,
                                    boolean lightMap) throws Exception {
        requireSupported(profile, lightMap);
        if (!lightMap) {
            return AbrpGoogleHermesPatch.normalizeAndVerify(input, profile, automaticAppearance,
                    nativeTts, disableGooglePlayServices, disableGoogleAnalytics);
        }
        if (input == null || input.length != AbrpHermes7112.LENGTH) {
            throw new IllegalArgumentException("Unexpected ABRP light-map Hermes length");
        }
        byte[] expected = footer(input);
        for (int i = 0; i < expected.length; i++) {
            if (input[input.length - 20 + i] != expected[i]) {
                throw new IllegalArgumentException("ABRP light-map Hermes checksum mismatch");
            }
        }
        byte[] normalized = input.clone();
        for (Edit edit : EDITS) {
            edit.require(normalized, edit.after);
            System.arraycopy(edit.before, 0, normalized, edit.offset, edit.before.length);
        }
        repairFooter(normalized);
        return AbrpGoogleHermesPatch.normalizeAndVerify(normalized, profile, automaticAppearance,
                nativeTts, disableGooglePlayServices, disableGoogleAnalytics);
    }

    private static void requireSupported(AbrpVersionProfile profile, boolean lightMap) {
        if (lightMap && !supports(profile)) {
            throw new IllegalArgumentException(
                    "La carte ABRP allégée nécessite l'original ABRP 7.1.12 / 6050 (ABRP 8.0.4 n'embarque plus les styles de carte et a son propre réglage de carte basse définition).");
        }
    }

    private static byte[] footer(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(data, 0, data.length - 20);
        return digest.digest();
    }

    private static void repairFooter(byte[] data) throws Exception {
        byte[] digest = footer(data);
        System.arraycopy(digest, 0, data, data.length - 20, digest.length);
    }

    private static final class Edit {
        final int offset;
        final byte[] before, after;

        Edit(int offset, String before, String after) {
            this.offset = offset;
            this.before = hex(before);
            this.after = hex(after);
            if (this.before.length != this.after.length) {
                throw new IllegalArgumentException("Invalid ABRP light-map edit");
            }
        }

        void require(byte[] data, byte[] expected) {
            for (int i = 0; i < expected.length; i++) {
                if (data[offset + i] != expected[i]) {
                    throw new IllegalArgumentException("ABRP light-map Hermes profile mismatch at " + offset);
                }
            }
        }

        private static byte[] hex(String value) {
            byte[] data = new byte[value.length() / 2];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
            }
            return data;
        }
    }
}
