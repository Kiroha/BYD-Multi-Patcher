package com.bydspotifymanager.app;

import java.security.MessageDigest;

/**
 * Exact original ABRP 8.0.4 / 6166 Hermes v99 profile.
 *
 * Every location is mapped to the supplied original's named functions, callers,
 * object shapes and literal buffers. Unknown input and all four output variants
 * are pinned by their complete SHA-256; this is not a pattern-scanning fallback.
 * See tests/abrp/HERMES804.md for provenance and semantic/boundary checks.
 */
final class AbrpHermes804 {
    static final int LENGTH = 22_846_760;
    private static final long MAGIC = 0x1f1903c103bc1fc6L;
    private static final String ORIGINAL_SHA256 =
            "4c3b84a018fb7658f437813fb836dd07cc4db551c167001b30f29fa481993e7b";

    // Indexed by (automatic appearance ? 2 : 0) | (native TTS ? 1 : 0).
    private static final String[] PATCHED_SHA256 = {
            "134252a502ca36269248876fe9dbdae42b86a06e3756aca6dcb14ef01206e97d",
            "fc4c4204440f03964d5c96217749f8b3cbabd5d141664989adfbff74f50b2da8",
            "9e9dc5368463c1c16e41fc5bb61b6b207bccd00b167cd2cd7a39b5aa1556c6c0",
            "1bf144030857554e7312510f465e6cfd1dc2f80130d36dd50b4ad4a05d92a553"
    };

    private static final Edit[] LAYOUT = {
            // Function 2721 +0x20f: exported BOTTOM_SHEET_MAX_WIDTH (env slot 2), 460 -> 360dp.
            edit("BOTTOM_SHEET_MAX_WIDTH", 0x00a8ef43,
                    "8c00cc010000", "8c0068010000"),
            // Module 6392 +0x284: env slot 28, read only by SettingsNavigationView #41983
            // (panelWidth = isLargeScreen ? env[28] : windowWidth). 460 -> 360dp.
            edit("settings panel width", 0x00ba4551,
                    "8c00cc010000", "8c0068010000"),
            // Function 62608 t16 (map-padding effect) +0x133 / +0x37a: panel width fallback
            // `env[13] ?? 460` before the panel is measured. +0x37a is new in 8.0.4.
            edit("map-padding width fallback", 0x011f02f4,
                    "8c0bcc010000", "8c0b68010000"),
            edit("map-padding second width fallback", 0x011f053b,
                    "8c13cc010000", "8c1368010000"),
            // Function 62608 +0x19d / +0x1e3: use the dominating LoadConstZero r19.
            edit("left camera padding", 0x011f035e,
                    "100d19", "100d13"),
            edit("right camera padding", 0x011f03a4,
                    "100d19", "100d13"),
            // Function 2619 +0x120e: DEFAULT_FOLLOW_PADDING_RATIO (env slot 40) 0.8 -> 0.6.
            // Portrait phone driving still gets the stock 0.7 DRIVING_FOLLOW_PADDING_RATIO.
            edit("rotating camera vertical bias", 0x00a8266f,
                    "8d039a9999999999e93f", "8d03333333333333e33f"),
            // Function 30327 useCustomSafeAreaInsets: both Android arms need 76dp.
            // Automotive keeps a nonzero native inset (stock adds theme.lg to it) and
            // uses 76dp when zero. r26 is unused in this 28-register frame; Undefined
            // fills the two spare bytes.
            edit("Android bottom minimum", 0x00dad06e,
                    "4409100dab", "8b094c931a"),
            edit("companion bottom minimum", 0x00dad075,
                    "4409100bb3", "8b094c931a"),
            edit("Automotive bottom fallback", 0x00dad151,
                    "440c0c0dab", "8b0c4c931a"),
            // Function 45466 MapOverlays +0xb40: landscape speed style base (r50 = theme.lg)
            // feeding both left/right Add paths. r67 is unused in this 68-register frame.
            edit("landscape speed display bottom", 0x0101e07e,
                    "44321d16ab", "8b324c9343"),
            // MapOverlays +0x9f4 (8.0.4 only): drivingLandscapeBottom row bottom base
            // r44 = isAndroidAutomotive ? hook.bottom : theme.lg; same filler r67.
            edit("landscape overlay row bottom", 0x0101df32,
                    "442c1916ab", "8b2c4c9343"),
            // Function 5137 +0x38f: CompanionLandscapeSheet stylesheet container
            // shape 2181 {flex,paddingTop} -> 2858 {flex,paddingBottom}; value buffer
            // 148039 is unchanged. +0x39e: theme.sm -> 76; r20 is unused filler.
            edit("driving content style shape", 0x00b4e9bd,
                    "02058508000047420200", "02052a0b000047420200"),
            edit("driving content bottom padding", 0x00b4e9cc,
                    "44080806dc", "8b084c9314")
    };

    // Fresh device-settings shape 991 has 75 fields (literal 413030, initializer #2686).
    // Field 12 displayMode: stock system string 33913 -> automatic 5966; persisted settings win.
    private static final Edit APPEARANCE = edit("fresh appearance default", 0x0083aa18,
            "517984", "514e17");

    // Fields 37..53 occupy 18 bytes. Field 37 releaseNotesVersion becomes null (frees 4 bytes),
    // fields 38..51 are re-encoded unchanged, and voice fields 52/53 become native 32981 / en 32729.
    // Hermes shares literal-buffer suffixes: the run header at 0x83aa47 is also the start of
    // #51734's 6-value literal (index 413095). That consumer is repointed to the identical
    // decode at index 232306 so its object keeps {null,null,false,false,false,null}.
    private static final Edit[] TTS = {
            edit("fresh native TTS aliases", 0x0083aa36,
                    "710000000021012212237108000000112302", "0121012212237108000000112352d580d97f"),
            edit("fresh native TTS literal consumer #51734", 0x010d6fde,
                    "a74d0600", "728b0300")
    };

    private AbrpHermes804() {}

    static byte[] patch(byte[] input, boolean automaticAppearance, boolean nativeTts) throws Exception {
        requireHeader(input);
        requireDigest(input, ORIGINAL_SHA256, "original");
        verifyFooter(input);
        byte[] output = input.clone();
        for (Edit edit : LAYOUT) edit.apply(output);
        APPEARANCE.applyOptional(output, automaticAppearance);
        for (Edit edit : TTS) edit.applyOptional(output, nativeTts);
        repairFooter(output);
        verify(output, automaticAppearance, nativeTts);
        return output;
    }

    static void verify(byte[] input, boolean automaticAppearance, boolean nativeTts) throws Exception {
        requireHeader(input);
        for (Edit edit : LAYOUT) edit.require(input, true);
        APPEARANCE.require(input, automaticAppearance);
        for (Edit edit : TTS) edit.require(input, nativeTts);
        verifyFooter(input);
        requireDigest(input, PATCHED_SHA256[(automaticAppearance ? 2 : 0) | (nativeTts ? 1 : 0)],
                "patched");
    }

    private static void requireHeader(byte[] input) {
        if (input == null || input.length != LENGTH) {
            throw new IllegalArgumentException("Unexpected ABRP 8.0.4 Hermes bundle length");
        }
        long magic = 0;
        for (int i = 7; i >= 0; i--) magic = (magic << 8) | (input[i] & 0xffL);
        if (magic != MAGIC || readInt(input, 8) != 99 || readInt(input, 32) != LENGTH) {
            throw new IllegalArgumentException("Expected ABRP 8.0.4 Hermes bytecode v99 header");
        }
    }

    private static int readInt(byte[] input, int offset) {
        return (input[offset] & 0xff) | ((input[offset + 1] & 0xff) << 8)
                | ((input[offset + 2] & 0xff) << 16) | (input[offset + 3] << 24);
    }

    private static void requireDigest(byte[] input, String expectedHex, String state) throws Exception {
        byte[] actual = MessageDigest.getInstance("SHA-256").digest(input);
        if (!MessageDigest.isEqual(actual, hex(expectedHex))) {
            throw new IllegalArgumentException("ABRP 8.0.4 " + state + " Hermes SHA-256 mismatch");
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
                throw new IllegalArgumentException("Invalid ABRP 8.0.4 Hermes edit " + name);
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
                    throw new IllegalArgumentException("ABRP 8.0.4 Hermes profile mismatch at " + name);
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
