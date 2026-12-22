package com.bydspotifymanager.app;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.zip.*;
public class WazeValidation {
    public static void main(String[] args) throws Exception {
        File bundle = new File(args[0]);
        var validation = WazePatchEngine.validateSource(bundle);
        if (!validation.ok || !validation.tested) throw new AssertionError(validation.detail);
        System.out.println("Exact supplied Waze bundle: " + validation.displayVersion() + ", tested=" + validation.tested);
        Path base = Path.of(args[1], "base.stock.apk");
        try (ZipFile z = new ZipFile(bundle); var in = z.getInputStream(z.getEntry("base.apk"))) {
            Files.copy(in, base, StandardCopyOption.REPLACE_EXISTING);
        }
        Method choose = WazePatchEngine.class.getDeclaredMethod("chooseProfile", String.class);
        choose.setAccessible(true);
        Object profile = choose.invoke(null, validation.versionName);
        Method m = WazePatchEngine.class.getDeclaredMethod("patchBaseApk", File.class, File.class, profile.getClass(), boolean.class, boolean.class, boolean.class, boolean.class, WazePatchEngine.Progress.class);
        m.setAccessible(true);
        boolean latest = Waze5255Profile.VERSION.equals(validation.versionName);
        boolean stable = BuildConfigData.WAZE_SUPPORTED_VERSION.equals(validation.versionName);
        // Google compatibility (bit 4) is accepted only by the exact 5.25.5.0 profile.
        for (int mask = 0; mask < (latest ? 8 : 4); mask++) {
            File target = Path.of(args[1], "base.patched." + mask + ".apk").toFile();
            m.invoke(null, base.toFile(), target, profile, false, (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0,
                    (WazePatchEngine.Progress)System.out::println);
            if (stable) assertReportBottomClearance(target);
            System.out.println("Production patchBaseApk PASS mask=" + mask + "; force fallback disabled.");
        }
        if (latest) {
            WazeProfileGuardTest.main(args);
        }
    }

    private static void assertReportBottomClearance(File apk) throws Exception {
        try (ZipFile z = new ZipFile(apk); var in = z.getInputStream(z.getEntry("classes7.dex"))) {
            byte[] dex = in.readAllBytes();

            // SubmenuButtons: the old 16dp padding slot is repurposed as y=-56dp offset.
            int buttons = 0x4ae72e;
            int yOffset = buttons + 42;
            if (dex.length <= yOffset + 3
                    || (dex[yOffset] & 0xff) != 0x15
                    || (dex[yOffset + 1] & 0xff) != 0x0a
                    || (dex[yOffset + 2] & 0xff) != 0x60
                    || (dex[yOffset + 3] & 0xff) != 0xc2) {
                throw new AssertionError("Waze report action row was not moved upward by 56dp");
            }

            // ItemsGrid: sparse one-row menus must use the same weighted-height path as full menus.
            int sparseBranch = 0x4aebe2;
            if (dex.length <= sparseBranch + 3
                    || (dex[sparseBranch] & 0xff) != 0x29
                    || (dex[sparseBranch + 1] & 0xff) != 0x00
                    || (dex[sparseBranch + 2] & 0xff) != 0x10
                    || (dex[sparseBranch + 3] & 0xff) != 0x00) {
                throw new AssertionError("Waze sparse report grid was not bottom-anchored");
            }
        }
    }

}
