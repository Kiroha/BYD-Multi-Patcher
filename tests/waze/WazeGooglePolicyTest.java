package com.bydspotifymanager.app;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipFile;

/** Corrupt real fixture declarations/bodies and require fail-closed behavior before APK output. */
public final class WazeGooglePolicyTest {
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        try (ZipFile stock = new ZipFile(directory.resolve("base.stock.apk").toFile())) {
            for (Object[] row : new Object[][]{
                    {"classes5.dex", 0x35e0be}, {"classes5.dex", 0x35e7a6},
                    {"classes5.dex", 0x3b1834}, {"classes7.dex", 0x50a132}}) {
                String name = (String) row[0];
                byte[] source = stock.getInputStream(stock.getEntry(name)).readAllBytes();
                byte[] before = source.clone();
                WazeGooglePolicy.patchDex(name, source);
                if (!Arrays.equals(source, before)) throw new AssertionError("Policy mutated caller input");
                source[(int) row[1]] ^= 1;
                try {
                    WazeGooglePolicy.patchDex(name, source);
                    throw new AssertionError("Changed native contract accepted: " + row[1]);
                } catch (IllegalArgumentException expected) { /* Original body is mandatory. */ }
            }
            byte[] manifest = stock.getInputStream(stock.getEntry("AndroidManifest.xml")).readAllBytes();
            byte[] patched = WazeGooglePolicy.patchManifest(manifest);
            try {
                WazeGooglePolicy.patchManifest(patched);
                throw new AssertionError("Missing original manifest targets accepted");
            } catch (IllegalArgumentException expected) { /* Counts are exact, not best effort. */ }
        }
        Method choose = WazePatchEngine.class.getDeclaredMethod("chooseProfile", String.class);
        choose.setAccessible(true);
        Object profile = choose.invoke(null, "5.24.0.1");
        Method patch = WazePatchEngine.class.getDeclaredMethod("patchBaseApk", File.class, File.class,
                profile.getClass(), boolean.class, boolean.class, boolean.class, boolean.class, WazePatchEngine.Progress.class);
        patch.setAccessible(true);
        Path output = directory.resolve("unsupported-google-policy.apk");
        if (Files.exists(output)) throw new AssertionError("Guard output must be absent before the check");
        try {
            patch.invoke(null, directory.resolve("base.stock.apk").toFile(), output.toFile(), profile,
                    true, false, false, true, (WazePatchEngine.Progress) message -> {});
            throw new AssertionError("Unsupported Google policy profile accepted");
        } catch (InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalArgumentException)) throw expected;
        }
        if (Files.exists(output)) throw new AssertionError("Rejected policy created an output APK");
        System.out.println("Waze Google native/manifest preimage guards and unsupported-profile rejection PASS");
    }
}
