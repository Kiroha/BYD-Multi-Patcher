package com.bydspotifymanager.app;

import java.security.MessageDigest;

/**
 * Exact Hermes v98 profile for the original ABRP 7.1.8 / 6013 base APK.
 *
 * Locations were established by disassembling the supplied bundle, following the
 * named functions, their callers and object-shape/literal references. Full input
 * and output SHA-256 pins supplement complete instruction/literal assertions;
 * this class never scans an unknown bundle looking for matching byte sequences.
 * See tests/abrp/HERMES-PROFILES.md for provenance and semantic differences.
 */
final class AbrpHermes718 {
    static final int LENGTH = 19_064_304;
    private static final long MAGIC = 0x1f1903c103bc1fc6L;
    private static final String ORIGINAL_SHA256 =
            "1d3a0067b6afe50d2c46d99d272559f62f95922becb945ad33c29511127b67a9";

    // Indexed by (automatic appearance ? 2 : 0) | (native TTS ? 1 : 0).
    // Independent expected fixtures were generated from the inspected stock bytes.
    private static final String[] PATCHED_SHA256 = {
            "fefdcbaf2859833722c63991af5edbee787f24d4e29651481979ffd1614efbef",
            "d4c579b8a3aeea09f23a37d5f90d5ddf51a8a539107c2db67693f21d28d4aecc",
            "6493ada4e7548ef768a56aa300507f51886e1ef5d7e8dac006aeb78c843b4aaa",
            "cb222142d3ea74bf5b18a77dbb27313729cc28300bf7401a93ab79da2cc554b0"
    };

    private static final Edit[] LAYOUT = {
            // #4508 +0x164: BOTTOM_SHEET_MAX_WIDTH, LoadConstInt r0, 460 -> 360.
            edit("BOTTOM_SHEET_MAX_WIDTH", 0x008fe659,
                    "8c00cc010000", "8c0068010000"),
            // #36626 SettingsNavigationView +0x19b: panelWidth in r37.
            edit("settings panel width", 0x00cb4f17,
                    "8c25cc010000", "8c2568010000"),
            // #54539 +0xe4: map-padding panel-width fallback in r9.
            edit("map-padding width fallback", 0x00eab10b,
                    "8c09cc010000", "8c0968010000"),
            // #5880 +0x311 references shape 3191, literal buffer index 8223:
            // {position: 'absolute', width: 460, zIndex: null}.
            edit("large-screen style width", 0x00624447,
                    "515daa71cc01000001", "515daa716801000001"),
            // #54539 +0x14e / +0x194: Mov r5/r17, r18 -> existing zero r16/r14.
            edit("left camera padding", 0x00eab175, "100512", "100510"),
            edit("right camera padding", 0x00eab1bb, "101112", "10110e"),
            // #21364 buildSetCameraOptions +0x2b: LoadConstDouble r0, 0.8 -> 0.6.
            edit("rotating camera vertical bias", 0x00ac9de3,
                    "8d009a9999999999e93f", "8d00333333333333e33f"),

            // #26828 useCustomSafeAreaInsets changed in 7.1.8. Its Android path
            // chooses lg OR md (companion mode) before Math.max(bottom + xs, ...).
            // Both minimums must be 76dp. Automotive retains its nonzero native
            // bottom inset and receives 76dp when the native inset is zero.
            // r26 is unused in this function; LoadConstUndefined fills two bytes
            // so every branch target and function boundary stays unchanged.
            edit("Android bottom minimum", 0x00b2911a,
                    "44030e0ca5", "8b034c931a"),
            edit("companion bottom minimum", 0x00b29121,
                    "44030e0aae", "8b034c931a"),
            edit("Automotive bottom fallback", 0x00b291eb,
                    "440b0c0ca5", "8b0b4c931a"),

            // #38792 MapOverlays now uses the custom hook's bottom for the two
            // button stacks. Its separate landscape speed-display style still
            // reads spacing.lg at +0x563, so retain its 76dp override. r42 is
            // unused in this frame of 43 registers and fills the spare bytes.
            edit("landscape speed display bottom", 0x00d16c86,
                    "441b0c0fa5", "8b1b4c932a"),

            // #4620 DrivingContentUI +0x519: shape 2304 {flex, paddingTop}
            // -> existing shape 3190 {flex, paddingBottom}, same value buffer.
            edit("driving content style shape", 0x0090a41f,
                    "02070009000081b50200", "0207760c000081b50200"),
            // #4620 +0x528: spacing.sm -> 76; r21 is unused filler.
            edit("driving content bottom padding", 0x0090a42e,
                    "440a0a06da", "8b0a4c9315"),

            // #51224 t2: retain the higher snap heights; lower only heights[0]
            // by the existing 16dp row gap. r19 is unused filler, as in 7.1.7.
            edit("minimized snap spacing", 0x00e68873,
                    "440404005f", "8b08109313"),
            edit("minimized snap subtraction", 0x00e68878,
                    "45080401fad6", "260406089313"),
            edit("minimized snap value", 0x00e68882,
                    "5a050600", "5a050400")
    };

    // Device-settings initializer: shape 1271, 69 fields, value buffer 192129.
    // Field 11 uses stock string IDs system=37672 / automatic=612.
    private static final Edit APPEARANCE = edit("fresh appearance default", 0x006512ba,
            "512893", "516402");

    // Fields 36..67, exactly 22 bytes. Fields 49/50 become stock strings
    // native=37769 / en=36919. The facade treats en as a compatibility voice ID
    // and reports/speaks the selected Cerence locale, including fr-FR.
    // As in 7.1.7, releaseNotesVersion becomes null (first-run/no-version).
    // An extended Null run encodes fields 36/37 using two bytes, keeping the
    // literal buffer and all subsequent object values at their original offsets.
    // Field 68 autoPlayDrivingOrientation and all subsequent literals stay intact.
    private static final Edit TTS = edit("fresh native TTS aliases", 0x006512da,
            "01710000000021012212250226710100000025012103",
            "80022101221225528993379026710100000025012103");

    private AbrpHermes718() {}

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
            throw new IllegalArgumentException("Unexpected ABRP 7.1.8 Hermes bundle length");
        }
        long magic = 0;
        for (int i = 7; i >= 0; i--) magic = (magic << 8) | (input[i] & 0xffL);
        if (magic != MAGIC || readInt(input, 8) != 98 || readInt(input, 32) != LENGTH) {
            throw new IllegalArgumentException("Expected ABRP 7.1.8 Hermes bytecode v98 header");
        }
    }

    private static int readInt(byte[] input, int offset) {
        return (input[offset] & 0xff) | ((input[offset + 1] & 0xff) << 8)
                | ((input[offset + 2] & 0xff) << 16) | (input[offset + 3] << 24);
    }

    private static void requireDigest(byte[] input, String expectedHex, String state) throws Exception {
        byte[] actual = MessageDigest.getInstance("SHA-256").digest(input);
        if (!MessageDigest.isEqual(actual, hex(expectedHex))) {
            throw new IllegalArgumentException("ABRP 7.1.8 " + state + " Hermes SHA-256 mismatch");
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
                throw new IllegalArgumentException("Invalid ABRP 7.1.8 Hermes edit " + name);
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
                    throw new IllegalArgumentException("ABRP 7.1.8 Hermes profile mismatch at " + name);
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
