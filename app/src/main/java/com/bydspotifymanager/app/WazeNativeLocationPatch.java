package com.bydspotifymanager.app;

import java.security.MessageDigest;
import java.util.Arrays;

import static com.bydspotifymanager.app.WazePatchEngine.dexFindMethodIndex;
import static com.bydspotifymanager.app.WazePatchEngine.dexFindTypeIndex;
import static com.bydspotifymanager.app.WazePatchEngine.dexReadUleb128;
import static com.bydspotifymanager.app.WazePatchEngine.dexU16;
import static com.bydspotifymanager.app.WazePatchEngine.dexU32;

/** GPS compatibility for the exact original Waze 5.25.5.0; called before layout edits. */
final class WazeNativeLocationPatch {
    private WazeNativeLocationPatch() {}

    static byte[] patch(String entry, byte[] input) throws Exception {
        // Waze already binds its mobile location interface to the Android LocationManager listener.
        if ("classes5.dex".equals(entry)) {
            requireMethod(input, 55356, "Lcom/waze/location/ai;", "a", "Lcom/waze/location/x;");
            requireBody(input, 55356, 0x464db8, 4, 53,
                    "6dbff55e0b564e26378537d3808e408d465c793c598f43720a3f512b4bf22526");
            return input;
        }
        if ("classes7.dex".equals(entry)) {
            requireMethod(input, 23189, "Lcom/waze/mobile/b;", "invoke", "Ljava/lang/Object;",
                    "Ljava/lang/Object;", "Ljava/lang/Object;");
            requireBody(input, 23189, 0x1df790, 19, 1112,
                    "6d3148c2cd536f648183d7be2d37f1eb6fe4697778234235af440e774e505c99");
            return input;
        }
        if (!"classes6.dex".equals(entry)) throw bad("Unexpected DEX " + entry);

        requireMethod(input, 50826, "Lcom/waze/location/z;", "c", "Ljava/lang/Object;",
                "Landroid/content/Context;", "Lh/c/e;");
        requireBody(input, 50826, 0x35144c, 9, 158,
                "f3c610e2ff9cfa5c0cbf4f04f2ad8c2444ae61c625e8be5514916c40aed3a094");
        requireMethod(input, 50540, "Lcom/waze/location/as;", "invokeSuspend", "Ljava/lang/Object;", "Ljava/lang/Object;");
        requireBody(input, 50540, 0x353998, 5, 194,
                "54d3ce937162d8e596b00cf7e489ea03c9ac4686d216955af1aca660ab7c9ddf");
        requireMethod(input, 50827, "Lcom/waze/location/z;", "d", "Z", "Landroid/content/Context;");
        requireBody(input, 50827, 0x3513d0, 2, 17,
                "fb36be64f599b5307b34eccd4dfb2b7fa363e9533340feab980f39ab22cd6e32");
        requireMethod(input, 50828, "Lcom/waze/location/z;", "e", "Z", "Landroid/content/Context;");
        requireBody(input, 50828, 0x351404, 2, 27,
                "d6473faef9bdf1fd933bfdf645c0670063c7d9b3f054fd22048da4313b7ef687");
        requireMethod(input, 50782, "Lcom/waze/location/m;", "<init>", "V", "Z", "Lcom/google/android/gms/common/api/z;");
        if (dexFindTypeIndex(input, "Lcom/waze/location/m;") != 5965) throw bad("Settings result type changed");
        requireMethod(input, 9403, "Lcom/waze/ch/a/a;", "start", "V");
        requireBody(input, 9403, 0x40b960, 14, 126,
                "b3265cc34ae783c610092a4fc89d0ad070eb366470ae5e377e09a1cb85daaa2f");
        if (dexU32(input, 0x3515a0) != 145 || dexU16(input, 0x3515a4) != 10
                || dexU16(input, 0x3515a6) != 1 || dexU16(input, 0x3515a8) != 1
                || input[0x3515aa] != 40) throw bad("Settings exception handler changed");

        byte[] output = input.clone();
        // v7 is the real Context. Keep the coroutine prologue and original exception fallback.
        // Return the existing result object, with false for denied fine permission or disabled GPS.
        int[] settings = {
                0x1071, 50827, 7, 0x010a,       // z.d(context) -> v1: ACCESS_FINE_LOCATION granted
                0x0138, 6,                    // if (!v1) skip the GPS check
                0x1071, 50828, 7, 0x010a,       // z.e(context) -> v1: Android GPS provider enabled
                0x0622, 5965, 0x0212,           // new m in v6; v2 = null Google resolution
                0x3070, 50782, 0x0216, 0x0611, 0 // m(v1, null); return v6; alignment nop
        };
        for (int i = 0; i < settings.length; i++) put16(output, 0x3514ec + i * 2, settings[i]);
        // DEX splits the source-level try around suspension. Include the new synchronous calls
        // in its existing catch-all (0x3514ac), which returns m(false, null) on platform errors.
        put16(output, 0x3515a0, 72);
        put16(output, 0x3515a2, 0);
        put16(output, 0x3515a4, 83);
        // The modern permission screen already has an Android settings action and onStart refresh.
        // Send its Google-resolution action to that same block, preserving all other permission states.
        put16(output, 0x353a4c, 0x0029);
        put16(output, 0x353a4e, 0xffeb); // goto/16 0x353a22: LOCATION_SOURCE_SETTINGS
        return output; // The engine repairs the DEX and APK checksums after its remaining edits.
    }

    static void requireMethod(byte[] dex, int index, String owner, String name,
                                      String result, String... parameters) {
        if (dexFindMethodIndex(dex, owner, name, result, parameters) != index)
            throw bad("Method identity changed: " + owner + "." + name);
    }

    static void requireBody(byte[] dex, int method, int code, int registers, int words,
                                    String expectedHash) throws Exception {
        if (dexU16(dex, code) != registers || dexU32(dex, code + 12) != words)
            throw bad("Code layout changed for method " + method);
        byte[] body = Arrays.copyOfRange(dex, code, code + 16 + words * 2);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
        StringBuilder actual = new StringBuilder(64);
        for (byte value : digest) actual.append(String.format(java.util.Locale.ROOT, "%02x", value));
        if (!expectedHash.equals(actual.toString())) throw bad("Code body changed for method " + method);

        // Resolve the declaration independently of its pinned offset; referenced method_ids alone are insufficient.
        int declarations = 0, classes = dexU32(dex, 0x60), start = dexU32(dex, 0x64);
        for (int c = 0; c < classes; c++) {
            int offset = dexU32(dex, start + c * 32 + 24);
            if (offset == 0) continue;
            int[] cursor = {offset};
            int fields = dexReadUleb128(dex, cursor) + dexReadUleb128(dex, cursor);
            int direct = dexReadUleb128(dex, cursor), virtual = dexReadUleb128(dex, cursor);
            for (int f = 0; f < fields; f++) { dexReadUleb128(dex, cursor); dexReadUleb128(dex, cursor); }
            for (int count : new int[]{direct, virtual}) {
                int index = 0;
                for (int m = 0; m < count; m++) {
                    index += dexReadUleb128(dex, cursor);
                    dexReadUleb128(dex, cursor);
                    int declaredCode = dexReadUleb128(dex, cursor);
                    if (index == method) {
                        if (declaredCode != code) throw bad("Code ownership changed for method " + method);
                        declarations++;
                    }
                }
            }
        }
        if (declarations != 1) throw bad("Method declaration count " + declarations);
    }

    private static void put16(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) value;
        bytes[offset + 1] = (byte) (value >>> 8);
    }

    private static IllegalArgumentException bad(String detail) {
        return new IllegalArgumentException("Waze native GPS compatibility: " + detail);
    }
}
