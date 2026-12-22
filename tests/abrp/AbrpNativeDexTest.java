package com.bydspotifymanager.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.Adler32;
import java.util.zip.ZipFile;

/** Real DEX regression: original 7.1.8/7.1.12/8.0.4 base.apk files and optional patched 7.1.7. */
public final class AbrpNativeDexTest {
    private static final String STOCK_TTS = "Landroid/speech/tts/TextToSpeech;";
    private static final String BYD_TTS = "Landroid/speech/tts/TextToSpeeci;";
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (args.length < 1) throw new IllegalArgumentException("Expected original 7.1.8/7.1.12/8.0.4 base.apk [more fixtures]");
        for (String path : args) {
            try (ZipFile apk = new ZipFile(Path.of(path).toFile())) {
                byte[] classes2 = apk.getEntry("classes2.dex") == null ? null : read(apk, "classes2.dex");
                if (classes2 != null && classes2.length == 8_824_140) {
                    // 8.0.4 / 6166: three stock DEX files, all three patch targets in classes2.dex.
                    check(apk.getEntry("classes3.dex") != null && apk.getEntry("classes4.dex") == null,
                            "8.0.4 ships exactly three stock DEX files (hook DEX slot classes4.dex is free)");
                    check(sha256(classes2).equals("d1759d6a987a1f9f27a7a7d924c829474cc467501c75d390637fb21a8ca5b57a"),
                            "8.0.4 classes2.dex SHA-256");
                    exercise(classes2, classes2, classes2, 804);
                    exerciseComposition(classes2, "8.0.4");
                } else if (apk.getEntry("classes3.dex") == null) {
                    byte[] shared = read(apk, "classes2.dex");
                    check(shared.length == 9_153_268, "7.1.12 shared fixture length");
                    exercise(shared, shared, shared, 7112);
                    exerciseComposition(shared, "7.1.12");
                } else {
                    byte[] main = read(apk, "classes3.dex"), location = read(apk, "classes5.dex"), tts = read(apk, "classes7.dex");
                    if (main.length == 9_249_332) {
                        check(location.length == 10_570_612 && tts.length == 9_019_904, "7.1.8 fixture lengths");
                        exercise(main, location, tts, 718);
                    } else {
                        check(main.length == 9_239_100, "7.1.7 fixture length");
                        exercisePatched717(apk);
                    }
                }
            }
        }
        System.out.println("PASS " + checks + " real native DEX checks");
    }

    private static void exercisePatched717(ZipFile apk) throws Exception {
        // No stock 7.1.7 fixture was supplied. Restore only the known native edits in
        // the supplied patched artifact, and prove patching reproduces those bytes.
        byte[] patchedMain = read(apk, "classes3.dex"), patchedLocation = read(apk, "classes5.dex"), patchedTts = read(apk, "classes7.dex");
        AbrpDexUtil.verifyMainApplicationSubclassable(patchedMain);
        AbrpDexUtil.verifyAndroidLocationManagerForced(patchedLocation);
        AbrpDexUtil.verifyTextToSpeechRedirect(patchedTts);
        byte[] main = patchedMain.clone(), location = patchedLocation.clone(), tts = patchedTts.clone();
        int definition = mainDefinition(main);
        put32(main, definition + 4, i32(main, definition + 4) | 0x10);
        putWords(location, 0x1aa1b0, 0x001a, 0x62fe, 0x0162, 0x05ca, 0x106e, 0x1af8, 0x0001, 0x010a, 0x0928);
        putWords(location, 0x2ccd60, 0x0062, 0x7a4e, 0x0133, 0x0005, 0x0162, 0x78d0, 0x0111,
                0x0238, 0x0005, 0x0162, 0x78cf, 0x0111, 0x0162, 0x78d0, 0x0111);
        putWords(location, 0x2dd3a8, 0x0071, 0x0bf2, 0x0000, 0x000c, 0x2154, 0x7b2e, 0x011f, 0x004d,
                0x206e, 0x0bf3, 0x0010, 0x000a, 0x0039, 0x0004, 0x1012, 0x000f, 0x0012, 0x000f);
        putWords(location, 0x2ea4d8, 0x2133, 0x000d);
        int ttsIndex = stringIndex(tts, BYD_TTS);
        replaceString(tts, ttsIndex, STOCK_TTS);
        main = DexUtil.repair(main); location = DexUtil.repair(location); tts = DexUtil.repair(tts);
        exercise(main, location, tts, 717);
        check(Arrays.equals(patchedMain, AbrpDexUtil.makeMainApplicationSubclassable(main)), "7.1.7 MainApplication bytes preserved");
        check(Arrays.equals(patchedLocation, AbrpDexUtil.forceAndroidLocationManager(location)), "7.1.7 location bytes preserved");
        check(Arrays.equals(patchedTts, AbrpDexUtil.redirectTextToSpeechToByd(tts)), "7.1.7 TTS bytes preserved");
    }

    private static void exercise(byte[] main, byte[] location, byte[] tts, int version) throws Exception {
        byte[] mainBefore = main.clone(), locationBefore = location.clone(), ttsBefore = tts.clone();
        int definition = mainDefinition(main);
        byte[] mainPatched = AbrpDexUtil.makeMainApplicationSubclassable(main);
        AbrpDexUtil.verifyMainApplicationSubclassable(mainPatched);
        check(i32(mainPatched, definition + 4) == (i32(main, definition + 4) & ~0x10), "Only final flag removed");
        unchangedElsewhere(main, mainPatched, new int[][]{{8,32},{definition+4,definition+8}});
        checksum(mainPatched);
        reject(() -> AbrpDexUtil.makeMainApplicationSubclassable(mainPatched), "Repatch of MainApplication rejected");

        boolean latest = version == 718, merged = version == 7112, v804 = version == 804;
        int mapbox = v804 ? 0x31bd7c : merged ? 0x2d836c : latest ? 0x1abf54 : 0x1aa1b0;
        int route = v804 ? 0x3795f4 : merged ? 0x335b50 : latest ? 0x2d1fe8 : 0x2ccd60;
        int gms = v804 ? 0x38bd8c : merged ? 0x345cd0 : latest ? 0x2e2630 : 0x2dd3a8;
        int gmsWords = merged || v804 ? 16 : 18;
        // Background if-ne: insns + 36 on 7.1.x, insns + 188 on 8.0.4 (insns 0x39af08).
        int background = v804 ? 0x39afc4 : merged ? 0x352184 : latest ? 0x2ef760 : 0x2ea4d8;
        int mapboxMethod = v804 ? 0x357d : merged ? 0x4fe9 : latest ? 0x1c29 : 0x1c00;
        int androidField = v804 ? 0x16e7 : merged ? 0x2d63 : latest ? 0x05a8 : 0x05a2;
        int gpsString = v804 ? 0xab2e : merged ? 0xaf93 : latest ? 0xbe45 : 0xbcff;
        int locationTag = v804 ? 0x57c0 : merged ? 0x6050 : latest ? 0x6384 : 0x62fe;
        // 8.0.4 R8 registers: tag v3, type v5, provider v7, availability flag v0 (7.1.12: tag v0, type v6, provider v8, flag v1).
        int tagWord = v804 ? 0x031a : 0x001a, flagWord = v804 ? 0x0012 : 0x0112;
        int typeWord = merged ? 0x0662 : 0x0562, providerWord = merged ? 0x081a : 0x071a;
        int platformField = v804 ? 0x28ed : merged ? 0x3f43 : latest ? 0x7923 : 0x78d0;
        byte[] locationPatched = AbrpDexUtil.forceAndroidLocationManager(location);
        AbrpDexUtil.verifyAndroidLocationManagerForced(locationPatched);
        words(locationPatched, mapbox, tagWord, locationTag, typeWord, androidField, providerWord,
                gpsString, flagWord, 0x0000, 0x0928);
        words(locationPatched, route, 0x0062, platformField, 0x0011);
        words(locationPatched, gms, 0x0012, 0x000f);
        words(locationPatched, background, 0, 0);
        unchangedElsewhere(location, locationPatched, new int[][]{{8,32},{mapbox+4,mapbox+16},{route,route+30},{gms,gms+gmsWords*2},{background,background+4}});
        checksum(locationPatched);
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(locationPatched), "Location repatch rejected");
        reject(() -> AbrpDexUtil.verifyAndroidLocationManagerForced(location), "Stock location cannot pass patched verification");
        for (int tamper : new int[]{mapbox, mapbox + 12, route, gms, background}) {
            byte[] undone = locationPatched.clone(); undone[tamper] ^= 1;
            reject(() -> AbrpDexUtil.verifyAndroidLocationManagerForced(undone), "Patched location tamper at " + Integer.toHexString(tamper));
        }
        for (int anchor : new int[]{mapbox,route,gms,background}) {
            byte[] damaged = location.clone(); damaged[anchor] ^= 1;
            reject(() -> AbrpDexUtil.forceAndroidLocationManager(damaged), "Original instruction guard at " + Integer.toHexString(anchor));
        }
        byte[] badMethod = location.clone();
        int methodId = i32(badMethod,92) + 8 * mapboxMethod;
        badMethod[methodId] ^= 1;
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(badMethod), "Method owner guard");
        byte[] badCode = location.clone(); put32(badCode, mapbox-4, 1);
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(badCode), "Code item size guard");
        byte[] badField = location.clone();
        int fieldId = i32(badField,84) + 8 * androidField;
        badField[fieldId] ^= 1;
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(badField), "Field owner guard");
        byte[] badArgs = location.clone(); badArgs[mapbox - 14] ^= 1; // code_item ins_size
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(badArgs), "Code item argument-count guard");
        byte[] badString = location.clone();
        badString[stringStart(badString, gpsString)] = 'x';
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(badString), "GPS string index guard");

        AbrpDexUtil.verifyTextToSpeechStock(tts);
        Set<String> expectedTtsApi = Set.of(
                "<init>(Landroid/content/Context;Landroid/speech/tts/TextToSpeech$OnInitListener;)V",
                "<init>(Landroid/content/Context;Landroid/speech/tts/TextToSpeech$OnInitListener;Ljava/lang/String;)V",
                "getDefaultEngine()Ljava/lang/String;", "getEngines()Ljava/util/List;",
                "getVoice()Landroid/speech/tts/Voice;", "getVoices()Ljava/util/Set;",
                "setAudioAttributes(Landroid/media/AudioAttributes;)I", "setLanguage(Ljava/util/Locale;)I",
                "setOnUtteranceProgressListener(Landroid/speech/tts/UtteranceProgressListener;)I",
                "setPitch(F)I", "setSpeechRate(F)I", "setVoice(Landroid/speech/tts/Voice;)I",
                "shutdown()V", "speak(Ljava/lang/CharSequence;ILandroid/os/Bundle;Ljava/lang/String;)I", "stop()I");
        check(methodSignatures(tts,STOCK_TTS).equals(expectedTtsApi), "All fifteen stock TTS ABI references match facade contract");
        int ttsIndex = stringIndex(tts, STOCK_TTS), text = stringStart(tts, ttsIndex);
        byte[] ttsPatched = AbrpDexUtil.redirectTextToSpeechToByd(tts);
        AbrpDexUtil.verifyTextToSpeechRedirect(ttsPatched);
        check(ttsIndex == stringIndex(ttsPatched, BYD_TTS), "TTS type string index remains stable");
        check(methodSignatures(ttsPatched,BYD_TTS).equals(expectedTtsApi), "All fifteen redirected TTS ABI references remain stable");
        unchangedElsewhere(tts, ttsPatched, new int[][]{{8,32},{text,text+STOCK_TTS.length()}});
        checksum(ttsPatched);
        reject(() -> AbrpDexUtil.redirectTextToSpeechToByd(ttsPatched), "TTS repatch rejected");
        reject(() -> AbrpDexUtil.verifyTextToSpeechRedirect(tts), "Stock TTS cannot pass patched verification");
        reject(() -> AbrpDexUtil.verifyTextToSpeechStock(ttsPatched), "Patched TTS cannot pass stock verification");
        check(Arrays.equals(main,mainBefore) && Arrays.equals(location,locationBefore) && Arrays.equals(tts,ttsBefore), "Inputs preserved");
        reject(() -> AbrpDexUtil.makeMainApplicationSubclassable(resize(main)), "Unknown MainApplication version rejected");
        reject(() -> AbrpDexUtil.forceAndroidLocationManager(resize(location)), "Unknown location version rejected");
        reject(() -> AbrpDexUtil.redirectTextToSpeechToByd(resize(tts)), "Unknown TTS version rejected");
    }

    /** MainApplication/GPS/TTS now share one DEX; all edit orders must compose exactly. */
    private static void exerciseComposition(byte[] original, String label) throws Exception {
        byte[] expected = null;
        for (int[] order : new int[][]{{0,1,2},{0,2,1},{1,0,2},{1,2,0},{2,0,1},{2,1,0}}) {
            byte[] patched = original;
            for (int patch : order) {
                patched = switch (patch) {
                    case 0 -> AbrpDexUtil.makeMainApplicationSubclassable(patched);
                    case 1 -> AbrpDexUtil.forceAndroidLocationManager(patched);
                    case 2 -> AbrpDexUtil.redirectTextToSpeechToByd(patched);
                    default -> throw new AssertionError();
                };
            }
            AbrpDexUtil.verifyMainApplicationSubclassable(patched);
            AbrpDexUtil.verifyAndroidLocationManagerForced(patched);
            AbrpDexUtil.verifyTextToSpeechRedirect(patched);
            checksum(patched);
            if (expected == null) expected = patched;
            check(Arrays.equals(expected,patched), label + " edit order produces identical final DEX");
        }
        byte[] gpsOnly = AbrpDexUtil.forceAndroidLocationManager(original);
        AbrpDexUtil.verifyTextToSpeechStock(gpsOnly);
        check((i32(gpsOnly,mainDefinition(gpsOnly)+4)&0x10)!=0, "GPS-only retains final class with no hook");
        byte[] mainAndGps = AbrpDexUtil.forceAndroidLocationManager(AbrpDexUtil.makeMainApplicationSubclassable(original));
        AbrpDexUtil.verifyTextToSpeechStock(mainAndGps);
        AbrpDexUtil.verifyMainApplicationSubclassable(mainAndGps);
        checks++;
    }

    /** Decode actual DEX method/prototype tables independently of production's layout guards. */
    private static Set<String> methodSignatures(byte[] dex, String owner) {
        Set<String> signatures = new TreeSet<>();
        for (int i=0;i<i32(dex,88);i++) {
            int id=i32(dex,92)+8*i;
            if (!owner.equals(typeAt(dex,u16(dex,id)))) continue;
            int proto=i32(dex,76)+12*u16(dex,id+2);
            StringBuilder signature=new StringBuilder(stringAt(dex,i32(dex,id+4))).append('(');
            int parameters=i32(dex,proto+8);
            if (parameters!=0) for (int j=0;j<i32(dex,parameters);j++)
                signature.append(typeAt(dex,u16(dex,parameters+4+2*j)));
            signatures.add(signature.append(')').append(typeAt(dex,i32(dex,proto+4))).toString());
        }
        return signatures;
    }
    private static String typeAt(byte[] dex,int index) { return stringAt(dex,i32(dex,i32(dex,68)+4*index)); }
    private static String stringAt(byte[] dex,int index) {
        int start=stringStart(dex,index),end=start;
        while(dex[end]!=0) end++;
        return new String(dex,start,end-start,StandardCharsets.UTF_8);
    }
    private static int u16(byte[] dex,int p) { return (dex[p]&255)|((dex[p+1]&255)<<8); }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder out = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) out.append(String.format("%02x", b & 255));
        return out.toString();
    }
    private static byte[] resize(byte[] source) {
        byte[] copy = Arrays.copyOf(source,source.length+4); put32(copy,32,copy.length); return copy;
    }
    private static void checksum(byte[] bytes) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-1"); sha.update(bytes,32,bytes.length-32);
        check(Arrays.equals(Arrays.copyOfRange(bytes,12,32),sha.digest()), "SHA-1 repaired");
        Adler32 adler = new Adler32(); adler.update(bytes,12,bytes.length-12);
        check(Integer.toUnsignedLong(i32(bytes,8)) == adler.getValue(), "Adler32 repaired");
    }
    private static void unchangedElsewhere(byte[] before, byte[] after, int[][] allowed) {
        check(before.length == after.length, "DEX length preserved");
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            boolean accepted = false;
            for (int[] region : allowed) if (i >= region[0] && i < region[1]) accepted = true;
            if (!accepted) throw new AssertionError("Unexpected DEX write at 0x" + Integer.toHexString(i));
        }
        checks++;
    }
    private static int mainDefinition(byte[] dex) {
        int string = stringIndex(dex,"Lcom/iternio/abrpapp/MainApplication;"), type = -1;
        for (int i = 0; i < i32(dex,64); i++) if (i32(dex,i32(dex,68)+4*i)==string) type=i;
        for (int i = 0; i < i32(dex,96); i++) {
            int definition=i32(dex,100)+32*i;
            if (i32(dex,definition)==type) return definition;
        }
        throw new AssertionError("MainApplication definition absent");
    }
    private static int stringIndex(byte[] dex, String sought) {
        for (int i = 0; i < i32(dex,56); i++) {
            int start=stringStart(dex,i), end=start; while (dex[end]!=0) end++;
            if (sought.equals(new String(dex,start,end-start,StandardCharsets.UTF_8))) return i;
        }
        throw new AssertionError("DEX string absent: " + sought);
    }
    private static int stringStart(byte[] dex, int index) {
        int p=i32(dex,i32(dex,60)+4*index); while ((dex[p++]&0x80)!=0) {} return p;
    }
    private static void replaceString(byte[] dex, int index, String replacement) {
        byte[] text=replacement.getBytes(StandardCharsets.UTF_8); System.arraycopy(text,0,dex,stringStart(dex,index),text.length);
    }
    private static byte[] read(ZipFile apk, String entry) throws Exception {
        try (java.io.InputStream in=apk.getInputStream(apk.getEntry(entry))) { return in.readAllBytes(); }
    }
    private static int i32(byte[] b,int p) { return (b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16)|(b[p+3]<<24); }
    private static void put32(byte[] b,int p,int value) { for(int i=0;i<4;i++) b[p+i]=(byte)(value>>>(8*i)); }
    private static void putWords(byte[] b,int p,int... values) { for (int value:values) { b[p++]=(byte)value; b[p++]=(byte)(value>>>8); } }
    private static void words(byte[] b,int p,int... expected) {
        for (int word:expected) { check(((b[p]&255)|((b[p+1]&255)<<8))==word,"Patched instruction at "+Integer.toHexString(p)); p+=2; }
    }
    private static void check(boolean value,String message) { if(!value) throw new AssertionError(message); checks++; }
    private static void reject(Action action,String message) throws Exception {
        try { action.run(); throw new AssertionError(message); } catch (IllegalArgumentException expected) { checks++; }
    }
    private interface Action { void run() throws Exception; }
}
