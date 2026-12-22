package com.bydspotifymanager.app;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.Adler32;

/** Pinned native integration guards for the original ABRP 7.1.12/6050 DEX layout. */
final class AbrpGoogleNativePolicy {
    private static final Guard BILLING = new Guard("classes.dex", 10_243_524, 27005, 4123940,
            "Lcom/dooboolab/rniap/RNIapModule;", "initConnection", "(Lcom/facebook/react/bridge/Promise;)V",
            7, 155, "8ae641f26d7d29734791ff9e5b8734ae9420ac867f5a75e365f2f226eac37c13", 5,
            new int[]{0x1012, 0, 0, 0, 0, 0, 0, 0});
    private static final Guard GOOGLE_SIGN_IN = new Guard("classes2.dex", 9_153_268, 31147, 3551708,
            "Lcom/margelo/nitro/swe/iternio/reactnativeautoplay/HybridSignInTemplate;", "isGoogleSignInAvailable", "()Z",
            5, 26, "a93fcf86fb531f7357c9c4a7c1ffe98330eda16c5ff1b617417e3b7d8a9be097", 0,
            new int[]{0x0012, 0x000f});
    private static final Guard FCM_CONSTANTS = new Guard("classes2.dex", 9_153_268, 45729, 4544968,
            "Lio/invertase/firebase/messaging/ReactNativeFirebaseMessagingModule;", "getConstants", "()Ljava/util/Map;",
            4, 64, "436020f9f411f6056650e1767623fc88e126e4e770e7c78b69dc046fb92a69c1", 0,
            // HashMap map = new HashMap(); Boolean disabled = Boolean.valueOf(false);
            // Return the same three bridge keys without looking up the removed FCM component.
            Arrays.copyOf(new int[]{0x0022, 0x2735, 0x1070, 0xc624, 0x0000,
                    0x0112, 0x1071, 0xc240, 0x0001, 0x010c,
                    0x021a, 0xb4a4, 0x306e, 0xc62f, 0x0120,
                    0x021a, 0xb4fd, 0x306e, 0xc62f, 0x0120,
                    0x021a, 0xb5de, 0x306e, 0xc62f, 0x0120, 0x0011}, 64));
    private static final Guard[] GUARDS = {BILLING, GOOGLE_SIGN_IN, FCM_CONSTANTS};

    private AbrpGoogleNativePolicy() {}

    static byte[] patchDex(String entry, byte[] input, boolean disablePlayServices) throws Exception {
        if (!disablePlayServices || !("classes.dex".equals(entry) || "classes2.dex".equals(entry))) return input;
        byte[] output = input.clone();
        for (Guard guard : GUARDS) if (guard.entry.equals(entry)) {
            guard.requireIdentity(input);
            if (!guard.originalHash.equals(hash(input, guard.code, 16 + guard.words * 2)))
                throw bad("Unexpected native method body " + guard.owner + "." + guard.name);
            for (int n = 0; n < guard.replacement.length; n++)
                put16(output, guard.code + 16 + (guard.wordOffset + n) * 2, guard.replacement[n]);
        }
        repairChecksums(output);
        verifyDex(entry, output, true);
        return output;
    }

    static void verifyDex(String entry, byte[] input, boolean disablePlayServices) throws Exception {
        if (!disablePlayServices || !("classes.dex".equals(entry) || "classes2.dex".equals(entry))) return;
        for (Guard guard : GUARDS) if (guard.entry.equals(entry)) {
            guard.requireIdentity(input);
            for (int n = 0; n < guard.replacement.length; n++)
                if (u16(input, guard.code + 16 + (guard.wordOffset + n) * 2) != guard.replacement[n])
                    throw bad("Native guard is missing " + guard.name);
            // Restore only our replaced words, then require the complete original code item.
            byte[] restored = Arrays.copyOfRange(input, guard.code, guard.code + 16 + guard.words * 2);
            for (int n = 0; n < guard.originalWords.length; n++)
                put16(restored, 16 + (guard.wordOffset + n) * 2, guard.originalWords[n]);
            if (!guard.originalHash.equals(hash(restored, 0, restored.length)))
                throw bad("Unexpected bytes outside the native guard " + guard.name);
        }
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        sha1.update(input, 32, input.length - 32);
        if (!Arrays.equals(Arrays.copyOfRange(input, 12, 32), sha1.digest())) throw bad("DEX SHA-1 mismatch");
        Adler32 adler = new Adler32(); adler.update(input, 12, input.length - 12);
        if (i32(input, 8) != (int) adler.getValue()) throw bad("DEX Adler32 mismatch");
    }

    private static final class Guard {
        final String entry, owner, name, prototype, originalHash;
        final int length, method, code, registers, words, wordOffset;
        final int[] replacement, originalWords;
        Guard(String entry, int length, int method, int code, String owner, String name, String prototype,
              int registers, int words, String originalHash, int wordOffset, int[] replacement) {
            this.entry = entry; this.length = length; this.method = method; this.code = code;
            this.owner = owner; this.name = name; this.prototype = prototype; this.registers = registers;
            this.words = words; this.originalHash = originalHash; this.wordOffset = wordOffset;
            this.replacement = replacement;
            if ("initConnection".equals(name)) originalWords = new int[]{0x5054, 0x3bbe, 0x5154, 0x3bbf,
                    0x206e, 0xa443, 0x0010, 0x000a};
            else if ("isGoogleSignInAvailable".equals(name)) originalWords = new int[]{0x0062, 0x3e8f};
            else originalWords = new int[]{0x0022, 0x2735, 0x1070, 0xc624, 0x0000,
                    0x0071, 0x3a35, 0x0000, 0x010c, 0x1154,
                    0x2149, 0x106e, 0xca6f, 0x0001, 0x010a,
                    0x1071, 0xc240, 0x0001, 0x010c, 0x021a,
                    0xb4a4, 0x306e, 0xc62f, 0x0120, 0x0071, 0x3a35,
                    0x0000, 0x010c, 0x106e, 0xc32f, 0x0001, 0x0071, 0xe4e4,
                    0x0000, 0x010a, 0x1071, 0xc240, 0x0001, 0x010c,
                    0x021a, 0xb4fd, 0x306e, 0xc62f, 0x0120,
                    0x0071, 0x3a35, 0x0000, 0x010c, 0x1154, 0x2147,
                    0x1071, 0xe4e7, 0x0001, 0x010a, 0x1071, 0xc240,
                    0x0001, 0x010c, 0x021a, 0xb5de, 0x306e, 0xc62f, 0x0120, 0x0011};
        }
        void requireIdentity(byte[] bytes) {
            if (bytes == null || bytes.length != length || bytes[0] != 'd' || bytes[1] != 'e'
                    || bytes[2] != 'x' || bytes[3] != '\n' || i32(bytes, 32) != bytes.length
                    || i32(bytes, 36) != 112 || i32(bytes, 40) != 0x12345678) throw bad("Unexpected DEX profile " + entry);
            int methodCount = i32(bytes, 88), methodStart = i32(bytes, 92);
            if (method >= methodCount || methodStart < 112 || methodStart + methodCount * 8L > bytes.length)
                throw bad("Invalid method_ids");
            int p = methodStart + method * 8;
            if (!owner.equals(type(bytes, u16(bytes, p))) || !name.equals(string(bytes, i32(bytes, p + 4)))
                    || !prototype.equals(prototype(bytes, u16(bytes, p + 2)))) throw bad("Native method identity changed " + name);
            if ("getConstants".equals(name)) {
                if (!"Ljava/util/HashMap;".equals(type(bytes, 0x2735))
                        || !"isAutoInitEnabled".equals(string(bytes, 0xb4a4))
                        || !"isDeliveryMetricsExportToBigQueryEnabled".equals(string(bytes, 0xb4fd))
                        || !"isNotificationDelegationEnabled".equals(string(bytes, 0xb5de)))
                    throw bad("FCM constants type/key identity changed");
                requireMethodRef(bytes, 0xc624, "Ljava/util/HashMap;", "<init>", "()V");
                requireMethodRef(bytes, 0xc240, "Ljava/lang/Boolean;", "valueOf", "(Z)Ljava/lang/Boolean;");
                requireMethodRef(bytes, 0xc62f, "Ljava/util/HashMap;", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");
            } else if ("initConnection".equals(name)) {
                requireMethodRef(bytes, 0x2212, "LNg/p;", "l", "(Lcom/facebook/react/bridge/Promise;Ljava/lang/String;Ljava/lang/String;)V");
                if (!"E_NOT_PREPARED".equals(string(bytes, 0x2897))) throw bad("Billing rejection code identity changed");
            }
            if (code < 112 || code + 16L + words * 2L > bytes.length || (code & 3) != 0
                    || u16(bytes, code) != registers || u16(bytes, code + 6) != 0 || i32(bytes, code + 12) != words)
                throw bad("Native code item layout changed " + name);
            // Confirm this method_id is actually declared with this code_off, rather than just referenced.
            int classes = i32(bytes, 96), classStart = i32(bytes, 100), found = 0;
            if (classes < 0 || classStart < 112 || classStart + classes * 32L > bytes.length) throw bad("Invalid class_defs");
            for (int n = 0; n < classes; n++) {
                int c = classStart + n * 32;
                if (!owner.equals(type(bytes, i32(bytes, c)))) continue;
                int[] cursor = {i32(bytes, c + 24)};
                if (cursor[0] == 0) throw bad("Method class data is missing");
                int staticFields = uleb(bytes, cursor), instanceFields = uleb(bytes, cursor);
                int direct = uleb(bytes, cursor), virtual = uleb(bytes, cursor);
                for (int k = 0; k < staticFields + instanceFields; k++) { uleb(bytes, cursor); uleb(bytes, cursor); }
                for (int count : new int[]{direct, virtual}) {
                    int index = 0;
                    for (int k = 0; k < count; k++) {
                        index += uleb(bytes, cursor); uleb(bytes, cursor); int declaredCode = uleb(bytes, cursor);
                        if (index == method) { if (declaredCode != code) throw bad("Native code ownership mismatch"); found++; }
                    }
                }
            }
            if (found != 1) throw bad("Native method declaration count " + found);
        }
    }

    private static void requireMethodRef(byte[] bytes, int index, String owner, String name, String descriptor) {
        int count = i32(bytes, 88), start = i32(bytes, 92);
        if (index < 0 || index >= count || start < 112 || start + count * 8L > bytes.length) throw bad("Invalid method reference");
        int p = start + index * 8;
        if (!owner.equals(type(bytes, u16(bytes, p))) || !name.equals(string(bytes, i32(bytes, p + 4)))
                || !descriptor.equals(prototype(bytes, u16(bytes, p + 2)))) throw bad("Native reference identity changed " + owner + "." + name);
    }

    private static String prototype(byte[] bytes, int index) {
        int count = i32(bytes, 72), start = i32(bytes, 76);
        if (index < 0 || index >= count || start < 112 || start + count * 12L > bytes.length) throw bad("Invalid proto_ids");
        int p = start + index * 12, parameters = i32(bytes, p + 8);
        StringBuilder out = new StringBuilder("(");
        if (parameters != 0) {
            if (parameters < 112 || parameters + 4L > bytes.length) throw bad("Invalid parameter list");
            int size = i32(bytes, parameters);
            if (size < 0 || parameters + 4L + size * 2L > bytes.length) throw bad("Invalid parameter list size");
            for (int n = 0; n < size; n++) out.append(type(bytes, u16(bytes, parameters + 4 + n * 2)));
        }
        return out.append(')').append(type(bytes, i32(bytes, p + 4))).toString();
    }
    private static String type(byte[] bytes, int index) {
        int count = i32(bytes, 64), start = i32(bytes, 68);
        if (index < 0 || index >= count || start < 112 || start + count * 4L > bytes.length) throw bad("Invalid type_ids");
        return string(bytes, i32(bytes, start + index * 4));
    }
    private static String string(byte[] bytes, int index) {
        int count = i32(bytes, 56), start = i32(bytes, 60);
        if (index < 0 || index >= count || start < 112 || start + count * 4L > bytes.length) throw bad("Invalid string_ids");
        int[] p = {i32(bytes, start + index * 4)}; uleb(bytes, p); int end = p[0];
        while (end < bytes.length && bytes[end] != 0) end++;
        if (end == bytes.length) throw bad("Unterminated DEX string");
        return new String(bytes, p[0], end - p[0], StandardCharsets.UTF_8);
    }
    private static int uleb(byte[] bytes, int[] p) {
        int value = 0;
        for (int n = 0; n < 5; n++) {
            if (p[0] < 0 || p[0] >= bytes.length) throw bad("ULEB outside DEX");
            int b = bytes[p[0]++] & 255;
            if (n == 4 && (b & 0xf0) != 0) throw bad("ULEB overflow");
            value |= (b & 127) << (n * 7);
            if ((b & 128) == 0) return value;
        }
        throw bad("Unterminated ULEB");
    }
    private static String hash(byte[] bytes, int offset, int size) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256"); digest.update(bytes, offset, size);
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
    private static void repairChecksums(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1"); digest.update(bytes, 32, bytes.length - 32);
        System.arraycopy(digest.digest(), 0, bytes, 12, 20);
        Adler32 adler = new Adler32(); adler.update(bytes, 12, bytes.length - 12); put32(bytes, 8, (int) adler.getValue());
    }
    private static IllegalArgumentException bad(String message) { return new IllegalArgumentException("ABRP native Google policy: " + message); }
    private static int u16(byte[] bytes, int offset) { return Spotify89BinaryUtil.u16(bytes, offset); }
    private static int i32(byte[] bytes, int offset) { return Spotify89BinaryUtil.i32(bytes, offset); }
    private static void put16(byte[] bytes, int offset, int value) { Spotify89BinaryUtil.put16(bytes, offset, value); }
    private static void put32(byte[] bytes, int offset, int value) { Spotify89BinaryUtil.put32(bytes, offset, value); }
}
