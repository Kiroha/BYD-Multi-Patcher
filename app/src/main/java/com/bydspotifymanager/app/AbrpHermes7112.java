package com.bydspotifymanager.app;

import java.security.MessageDigest;

/**
 * Exact original ABRP 7.1.12 / 6050 Hermes v98 profile.
 *
 * Every location is mapped to the supplied original's named functions, callers,
 * object shapes and literal buffers. Unknown input and all four output variants
 * are pinned by their complete SHA-256; this is not a pattern-scanning fallback.
 * See tests/abrp/HERMES7112.md for provenance and semantic/boundary checks.
 */
final class AbrpHermes7112 {
    static final int LENGTH = 19_124_588;
    private static final long MAGIC = 0x1f1903c103bc1fc6L;
    private static final String ORIGINAL_SHA256 =
            "7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8";

    // Indexed by (automatic appearance ? 2 : 0) | (native TTS ? 1 : 0).
    private static final String[] PATCHED_SHA256 = {
            "08bab8e574ef8c0684f9f943d5708fbacbea5be863554ee81a09f3dcfa6536b0",
            "e4a89e34cc6aed083b417e86e2e67552d79f22a8ab333b1e52e2a6ad59c890a4",
            "985e84965021bf92f8f33fec955ab3ea6b3974117c089be6223c349b0e0461bd",
            "1756918ded8d4a159fdf820c4731846e484abd3a0bff2226ad0535e15bf7fd78"
    };

    private static final Edit[] LAYOUT = {
            // Function 4518 +0x168: exported BOTTOM_SHEET_MAX_WIDTH, 460 -> 360dp.
            edit("BOTTOM_SHEET_MAX_WIDTH", 0x00903a49,
                    "8c00cc010000", "8c0068010000"),
            // Function 36667 SettingsNavigationView +0x19b: runtime panel width.
            edit("settings panel width", 0x00cc241f,
                    "8c25cc010000", "8c2568010000"),
            // Function 54573 +0xe4: map-padding panel width fallback.
            edit("map-padding width fallback", 0x00eba3b3,
                    "8c09cc010000", "8c0968010000"),
            // Function 5890 +0x32d: shape 3194 {position, width, zIndex}, literal 694710.
            edit("large-screen style width", 0x006cc58e,
                    "515baa71cc01000001", "515baa716801000001"),
            // Function 54573 +0x14e / +0x194: use dominating zero registers r16/r14.
            edit("left camera padding", 0x00eba41d,
                    "100512", "100510"),
            edit("right camera padding", 0x00eba463,
                    "101112", "10110e"),
            // Function 22957 buildSetCameraOptions +0x2b: rotating bias 0.8 -> 0.6.
            edit("rotating camera vertical bias", 0x00af1597,
                    "8d009a9999999999e93f", "8d00333333333333e33f"),
            // Function 26836 useCustomSafeAreaInsets: both Android branches need 76dp.
            // Automotive preserves a nonzero native bottom inset and uses 76dp when zero.
            // r26 is unused in the original frame; Undefined fills the spare two bytes.
            edit("Android bottom minimum", 0x00b33825,
                    "44030e0ca4", "8b034c931a"),
            edit("companion bottom minimum", 0x00b3382c,
                    "44030e0aad", "8b034c931a"),
            edit("Automotive bottom fallback", 0x00b338f6,
                    "440b0c0ca4", "8b0b4c931a"),
            // Function 38834 MapOverlays +0x563: landscape speed style has its own base.
            // Both left/right Add paths consume r27; button stacks use the safe-area hook.
            // r42 is unused in this 43-register frame and fills two spare bytes.
            edit("landscape speed display bottom", 0x00d248f3,
                    "441b0c0fa4", "8b1b4c932a"),
            // Function 4630 +0x561: shape 2308 {flex,paddingTop} -> 3193 {flex,paddingBottom}.
            // The value buffer 265591 is unchanged; r21 is unused filler.
            edit("driving content style shape", 0x0090fe96,
                    "020704090000770d0400", "0207790c0000770d0400"),
            edit("driving content bottom padding", 0x0090fea5,
                    "440a0a06d9", "8b0a4c9315"),
            // Function 51256 t2: subtract 16dp from only snap heights[0].
            // Higher snap heights retain their stock 16dp row gap; r19 is unused filler.
            edit("minimized snap spacing", 0x00e7732b,
                    "440404005f", "8b08109313"),
            edit("minimized snap subtraction", 0x00e77330,
                    "4508040108d7", "260406089313"),
            edit("minimized snap value", 0x00e7733a,
                    "5a050600", "5a050400")
    };

    // Fresh device-settings shape 1329 now has 67 fields (69 in 7.1.8).
    // Field 11: stock system string 37618 -> automatic 605; persisted settings win.
    private static final Edit APPEARANCE = edit("fresh appearance default", 0x0069181c,
            "51f292", "515d02");

    // Fields 35..65 occupy 22 bytes. Field 36 releaseNotesVersion becomes null.
    // Voice fields 48/49 become native 37716 / en 36895. The facade keeps en as a
    // compatibility ID and speaks the configured Cerence locale, including fr-FR.
    // An extended null run preserves the exact original footprint; final field 66
    // autoPlayDrivingOrientation='left' and all following literals stay intact.
    private static final Edit TTS = edit("fresh native TTS aliases", 0x0069183c,
            "01710000000021012212250226710100000024012103", "800221012212255254931f9026710100000024012103");

    private AbrpHermes7112() {}

    static byte[] patch(byte[] input, boolean automaticAppearance, boolean nativeTts) throws Exception {
        requireHeader(input);
        requireDigest(input, ORIGINAL_SHA256, "original");
        verifyFooter(input);
        byte[] output = input.clone();
        for (Edit edit : LAYOUT) edit.apply(output);
        APPEARANCE.applyOptional(output, automaticAppearance);
        TTS.applyOptional(output, nativeTts);
        repairFooter(output);
        verify(output, automaticAppearance, nativeTts);
        return output;
    }

    static void verify(byte[] input, boolean automaticAppearance, boolean nativeTts) throws Exception {
        requireHeader(input);
        for (Edit edit : LAYOUT) edit.require(input, true);
        APPEARANCE.require(input, automaticAppearance);
        TTS.require(input, nativeTts);
        verifyFooter(input);
        requireDigest(input, PATCHED_SHA256[(automaticAppearance ? 2 : 0) | (nativeTts ? 1 : 0)],
                "patched");
    }

    private static void requireHeader(byte[] input) {
        if (input == null || input.length != LENGTH) {
            throw new IllegalArgumentException("Unexpected ABRP 7.1.12 Hermes bundle length");
        }
        long magic = 0;
        for (int i = 7; i >= 0; i--) magic = (magic << 8) | (input[i] & 0xffL);
        if (magic != MAGIC || readInt(input, 8) != 98 || readInt(input, 32) != LENGTH) {
            throw new IllegalArgumentException("Expected ABRP 7.1.12 Hermes bytecode v98 header");
        }
    }

    private static int readInt(byte[] input, int offset) {
        return (input[offset] & 0xff) | ((input[offset + 1] & 0xff) << 8)
                | ((input[offset + 2] & 0xff) << 16) | (input[offset + 3] << 24);
    }

    private static void requireDigest(byte[] input, String expectedHex, String state) throws Exception {
        byte[] actual = MessageDigest.getInstance("SHA-256").digest(input);
        if (!MessageDigest.isEqual(actual, hex(expectedHex))) {
            throw new IllegalArgumentException("ABRP 7.1.12 " + state + " Hermes SHA-256 mismatch");
        }
    }

    private static byte[] footerDigest(byte[] input) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(input, 0, input.length - 20);
        return digest.digest();
    }

    private static void verifyFooter(byte[] input) throws Exception {
        byte[] expected = footerDigest(input);
        for (int i = 0; i < expected.length; i++) {
            if (input[input.length - 20 + i] != expected[i]) {
                throw new IllegalArgumentException("ABRP Hermes bytecode checksum mismatch");
            }
        }
    }

    private static void repairFooter(byte[] input) throws Exception {
        byte[] digest = footerDigest(input);
        System.arraycopy(digest, 0, input, input.length - 20, digest.length);
    }

    private static Edit edit(String name, int offset, String before, String after) {
        return new Edit(name, offset, hex(before), hex(after));
    }

    private static byte[] hex(String text) {
        byte[] result = new byte[text.length() / 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        }
        return result;
    }

    private static final class Edit {
        final String name;
        final int offset;
        final byte[] before;
        final byte[] after;

        Edit(String name, int offset, byte[] before, byte[] after) {
            if (before.length != after.length || offset < 0 || offset + before.length > LENGTH - 20) {
                throw new IllegalArgumentException("Invalid ABRP 7.1.12 Hermes edit " + name);
            }
            this.name = name;
            this.offset = offset;
            this.before = before;
            this.after = after;
        }

        void require(byte[] input, boolean patched) {
            byte[] expected = patched ? after : before;
            for (int i = 0; i < expected.length; i++) {
                if (input[offset + i] != expected[i]) {
                    throw new IllegalArgumentException("ABRP 7.1.12 Hermes profile mismatch at " + name);
                }
            }
        }

        void apply(byte[] input) {
            require(input, false);
            System.arraycopy(after, 0, input, offset, after.length);
        }

        void applyOptional(byte[] input, boolean enabled) {
            if (enabled) apply(input);
            else require(input, false);
        }
    }
}
