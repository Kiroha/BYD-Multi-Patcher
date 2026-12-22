package com.bydspotifymanager.app;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Real, user-supplied 8.0.4 fixture checks. No proprietary APK/bundle is distributed. */
public final class Hermes804Test {
    // Reviewed edit bounds, excluding the regenerated SHA-1 footer (offset, length).
    private static final int[][] LAYOUT_BOUNDS = {
            {0xa8ef43, 6}, {0xba4551, 6}, {0x11f02f4, 6}, {0x11f053b, 6}, {0x11f035e, 3},
            {0x11f03a4, 3}, {0xa8266f, 10}, {0xdad06e, 5}, {0xdad075, 5}, {0xdad151, 5},
            {0x101e07e, 5}, {0x101df32, 5}, {0xb4e9bd, 10}, {0xb4e9cc, 5}
    };
    private static final int[] APPEARANCE_BOUND = {0x83aa18, 3};
    private static final int[][] TTS_BOUNDS = {{0x83aa36, 18}, {0x10d6fde, 4}};
    private static final String[] EXPECTED_804 = {
            "134252a502ca36269248876fe9dbdae42b86a06e3756aca6dcb14ef01206e97d",
            "fc4c4204440f03964d5c96217749f8b3cbabd5d141664989adfbff74f50b2da8",
            "9e9dc5368463c1c16e41fc5bb61b6b207bccd00b167cd2cd7a39b5aa1556c6c0",
            "1bf144030857554e7312510f465e6cfd1dc2f80130d36dd50b4ad4a05d92a553"
    };
    // Settings shape 991 (literal 413030): field indexes and string ids of the 8.0.4 string table.
    private static final int SETTINGS_START = 0x83aa06, SETTINGS_END = 0x83aa5b, FIELDS = 75;
    private static final int DISPLAY_MODE = 12, RELEASE_NOTES = 37, VOICE_ENGINE = 52, VOICE_ID = 53;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: Hermes804Test original-804-base.apk-or-bundle");
        byte[] original = readMember(Path.of(args[0]), "assets/index.android.bundle");
        check(sha256(original).equals("4c3b84a018fb7658f437813fb836dd07cc4db551c167001b30f29fa481993e7b"),
                "authentic 8.0.4 fixture");
        // Dispatch is by exact length: it must not collide with 7.1.12 (19,124,588) or 7.1.7/7.1.8 (21,850,384).
        check(AbrpHermes804.LENGTH == original.length && original.length != 19_124_588
                && original.length != 21_850_384, "8.0.4 length is unique");
        byte[] preserved = original.clone();
        List<Object> stockSettings = literalValues(original, SETTINGS_START, FIELDS, SETTINGS_END);
        for (int option = 0; option < 4; option++) {
            boolean automatic = (option & 2) != 0, nativeTts = (option & 1) != 0;
            byte[] patched = AbrpPatchUtil.patchHermesBundle(original, automatic, nativeTts);
            AbrpPatchUtil.verifyPatchedHermes(patched, automatic, nativeTts);
            check(patched.length == original.length && Arrays.equals(original, preserved),
                    "length/input preservation");
            check(sha256(patched).equals(EXPECTED_804[option]), "independent expected patched bytes");
            verifyFooter(patched);
            int changed = assertDiffBounds(original, patched, automatic, nativeTts);
            verifyLayoutSemantics(patched);
            List<Object> changedSettings = literalValues(patched, SETTINGS_START, FIELDS, SETTINGS_END);
            for (int field = 0; field < FIELDS; field++) {
                Object expected = stockSettings.get(field);
                if (automatic && field == DISPLAY_MODE) expected = "string:5966";
                if (nativeTts && field == RELEASE_NOTES) expected = null;
                if (nativeTts && field == VOICE_ENGINE) expected = "string:32981";
                if (nativeTts && field == VOICE_ID) expected = "string:32729";
                check(Objects.equals(expected, changedSettings.get(field)),
                        "fresh device-settings field " + field + " options=" + option);
            }
            verifySharedLiteralConsumer(original, patched, nativeTts);
            System.out.println("variant auto=" + automatic + " tts=" + nativeTts + " changed bytes=" + changed);
            // Wrong options must not certify an output; neither may a second patch.
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(patched, !automatic, nativeTts));
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(patched, automatic, !nativeTts));
            expectFailure(() -> AbrpPatchUtil.patchHermesBundle(patched, automatic, nativeTts));
            byte[] corrupt = patched.clone();
            corrupt[0x20000] ^= 1;
            repairFooter(corrupt); // A correct HBC footer must not bypass the profile pin.
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(corrupt, automatic, nativeTts));
            // Light map is 7.1.12-only: 8.0.4 has no embedded styles and its own low-detail setting.
            check(Arrays.equals(AbrpPerformanceHermesPatch.normalizeAndVerify(patched,
                    AbrpVersionProfile.VERSION_804, automatic, nativeTts, false, false, false), patched),
                    "light map off keeps 8.0.4 bundle");
            try {
                AbrpPerformanceHermesPatch.patch(patched, AbrpVersionProfile.VERSION_804,
                        automatic, nativeTts, false, false, true);
                throw new AssertionError("light map must be rejected on 8.0.4");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("7.1.12") && expected.getMessage().contains("8.0.4"),
                        "clear light-map rejection message");
            }
        }
        byte[] tampered = original.clone();
        tampered[0x20000] ^= 1;
        repairFooter(tampered);
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(tampered, true, true));
        byte[] badFooter = original.clone();
        badFooter[badFooter.length - 1] ^= 1;
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(badFooter, true, true));
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(new byte[original.length], true, true));
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(new byte[99], true, true));
        expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(null, true, true));
        expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(new byte[99], true, true));
        // Right length but wrong version byte (valid footer) is a header rejection.
        byte[] version = original.clone();
        version[8] = 98;
        repairFooter(version);
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(version, true, true));
        System.out.println("PASS original 8.0.4: all 4 Hermes variants, settings semantics, shared literal consumer,"
                + " exact edit bounds, footer, light-map rejection, repatch/tamper/unknown rejection");
    }

    private static void verifyLayoutSemantics(byte[] bundle) {
        ByteBuffer data = ByteBuffer.wrap(bundle).order(ByteOrder.LITTLE_ENDIAN);
        // Width constants: LoadConstInt (0x8c) of 360 instead of 460.
        for (int[] site : new int[][]{{0xa8ef43, 0}, {0xba4551, 0}, {0x11f02f4, 0x0b}, {0x11f053b, 0x13}}) {
            check((bundle[site[0]] & 255) == 0x8c && (bundle[site[0] + 1] & 255) == site[1]
                    && data.getInt(site[0] + 2) == 360, "panel width constant is 360dp at 0x" + Integer.toHexString(site[0]));
        }
        // Camera padding: Mov r13,r19 where r19 is the dominating LoadConstZero (0x97).
        for (int[] site : new int[][]{{0x11f035e, 0x11f0347}, {0x11f03a4, 0x11f038d}}) {
            check((bundle[site[0]] & 255) == 0x10 && bundle[site[0] + 1] == 13 && bundle[site[0] + 2] == 19,
                    "camera padding reads r19");
            check((bundle[site[1]] & 255) == 0x97 && bundle[site[1] + 1] == 19, "r19 is LoadConstZero");
        }
        check((bundle[0xa8266f] & 255) == 0x8d && bundle[0xa82670] == 3 && data.getDouble(0xa82671) == 0.6,
                "rotating follow-padding default is 0.6");
        // Insets: LoadConstUInt8 dst,76 + LoadConstUndefined filler, same destinations as the stock reads.
        int[][] inset = {{0xdad06e, 9, 26}, {0xdad075, 9, 26}, {0xdad151, 12, 26},
                {0x101e07e, 50, 67}, {0x101df32, 44, 67}, {0xb4e9cc, 8, 20}};
        for (int[] site : inset) {
            check((bundle[site[0]] & 255) == 0x8b && (bundle[site[0] + 1] & 255) == site[1]
                    && (bundle[site[0] + 2] & 255) == 76 && (bundle[site[0] + 3] & 255) == 0x93
                    && (bundle[site[0] + 4] & 255) == site[2], "76dp inset at 0x" + Integer.toHexString(site[0]));
            for (int nativeBottom : new int[]{0, 12, 80}) {
                check(Math.max(nativeBottom + 4, bundle[site[0] + 2] & 255) == Math.max(nativeBottom + 4, 76),
                        "bottom minimum preserves larger native insets");
            }
        }
        // The driving content shape changes only paddingTop -> paddingBottom, keeping the value buffer.
        check(data.getInt(0xb4e9bd + 2) == 2858 && data.getInt(0xb4e9bd + 6) == 148039,
                "driving content retains values and selects the existing bottom-padding shape");
    }

    /** #51734 shares the settings literal's null-run bytes; its decode must never change. */
    private static void verifySharedLiteralConsumer(byte[] original, byte[] patched, boolean nativeTts) {
        ByteBuffer before = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer after = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN);
        int operand = 0x10d6fde, base = 0x7d5ca0;
        check(before.getInt(operand) == 413095, "stock consumer index");
        check(after.getInt(operand) == (nativeTts ? 232306 : 413095), "repointed consumer index");
        List<Object> stock = literalPrefix(original, base + before.getInt(operand), 6);
        List<Object> now = literalPrefix(patched, base + after.getInt(operand), 6);
        check(stock.equals(Arrays.asList(null, null, false, false, false, null)) && stock.equals(now),
                "shared literal consumer #51734 decodes identically");
    }

    private static List<Object> literalValues(byte[] input, int start, int count, int end) {
        ByteBuffer buffer = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
        List<Object> result = decode(buffer, start, count);
        check(buffer.position() == end, "settings buffer ends at its original boundary");
        return result;
    }

    private static List<Object> literalPrefix(byte[] input, int start, int count) {
        return decode(ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN), start, count);
    }

    // Hermes literal runs: tag nibble + run length; the VM only reads the values it needs.
    private static List<Object> decode(ByteBuffer buffer, int start, int count) {
        buffer.position(start);
        List<Object> result = new ArrayList<>();
        while (result.size() < count) {
            int first = buffer.get() & 0xff, tag = (first >>> 4) & 7, run = first & 15;
            if ((first & 128) != 0) run = (run << 8) | (buffer.get() & 0xff);
            check(run > 0, "valid literal run");
            for (int i = 0; i < run && result.size() < count; i++) {
                Object value;
                switch (tag) {
                    case 0: value = null; break;
                    case 1: value = Boolean.TRUE; break;
                    case 2: value = Boolean.FALSE; break;
                    case 3: value = buffer.getDouble(); break;
                    case 4: value = "string:" + buffer.getInt(); break;
                    case 5: value = "string:" + (buffer.getShort() & 0xffff); break;
                    case 6: value = "undefined"; break;
                    case 7: value = buffer.getInt(); break;
                    default: throw new AssertionError("Unknown literal tag");
                }
                result.add(value);
            }
        }
        return result;
    }

    private static int assertDiffBounds(byte[] before, byte[] after, boolean automatic, boolean nativeTts) {
        int changed = 0;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            changed++;
            boolean allowed = i >= before.length - 20;
            for (int[] range : LAYOUT_BOUNDS) allowed |= i >= range[0] && i < range[0] + range[1];
            if (automatic) allowed |= i >= APPEARANCE_BOUND[0] && i < APPEARANCE_BOUND[0] + APPEARANCE_BOUND[1];
            if (nativeTts) for (int[] range : TTS_BOUNDS) allowed |= i >= range[0] && i < range[0] + range[1];
            check(allowed, "unexpected edited byte at 0x" + Integer.toHexString(i));
        }
        check(changed > 40 && changed < 200, "bounded edit count " + changed);
        return changed;
    }

    private static byte[] readMember(Path path, String member) throws Exception {
        if (path.toString().endsWith(".apk")) {
            try (ZipFile zip = new ZipFile(path.toFile())) {
                ZipEntry entry = zip.getEntry(member);
                check(entry != null, "fixture member " + member);
                try (java.io.InputStream input = zip.getInputStream(entry)) { return input.readAllBytes(); }
            }
        }
        return Files.readAllBytes(path);
    }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder text = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            text.append(String.format("%02x", value & 0xff));
        }
        return text.toString();
    }

    private static void verifyFooter(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(bytes, 0, bytes.length - 20);
        check(Arrays.equals(digest.digest(), Arrays.copyOfRange(bytes, bytes.length - 20, bytes.length)),
                "valid HBC SHA-1 footer");
    }

    private static void repairFooter(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(bytes, 0, bytes.length - 20);
        System.arraycopy(digest.digest(), 0, bytes, bytes.length - 20, 20);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void expectFailure(Throwing action) throws Exception {
        try { action.run(); throw new AssertionError("Expected profile rejection"); }
        catch (IllegalArgumentException expected) { /* Expected validation failure. */ }
    }

    private interface Throwing { void run() throws Exception; }
}
