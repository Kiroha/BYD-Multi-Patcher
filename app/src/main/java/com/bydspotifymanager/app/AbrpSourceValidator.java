package com.bydspotifymanager.app;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Validates the exact ABRP bundle currently supported by the ABRP profile. */
final class AbrpSourceValidator {
    static final class Validation {
        final boolean ok;
        final String detail;
        final int apkCount;
        final AbrpVersionProfile profile;

        Validation(boolean ok, String detail, int apkCount) {
            this(ok, detail, apkCount, null);
        }

        Validation(boolean ok, String detail, int apkCount, AbrpVersionProfile profile) {
            this.profile = profile;
            this.ok = ok;
            this.detail = detail;
            this.apkCount = apkCount;
        }
    }

    private AbrpSourceValidator() {}

    static Validation validateSource(File apkm) {
        if (apkm == null || !apkm.isFile()) {
            return new Validation(false, "ABRP APKM file not found.", 0);
        }

        File baseTmp = null;
        try (ZipFile bundle = new ZipFile(apkm)) {
            int apkCount = 0;
            Set<String> apkNames = new LinkedHashSet<>();
            for (Enumeration<? extends ZipEntry> entries = bundle.entries(); entries.hasMoreElements();) {
                String name = entries.nextElement().getName();
                if (name.endsWith(".apk")) {
                    apkCount++;
                    if (name.contains("/") || !apkNames.add(name)) {
                        return new Validation(false, "ABRP APKM contains nested or duplicate APK entries.", apkCount);
                    }
                }
            }
            ZipEntry infoEntry = bundle.getEntry("info.json");
            if (infoEntry == null) {
                return new Validation(false, "This is not the supported APKMirror ABRP bundle: info.json is missing.", apkCount);
            }
            JSONObject info;
            try (InputStream in = bundle.getInputStream(infoEntry)) {
                info = new JSONObject(new String(IoUtil.readAll(in), StandardCharsets.UTF_8));
            }
            String packageName = info.optString("pname", "");
            String versionName = info.optString("release_version", "");
            long versionCode = info.optLong("versioncode", -1L);
            AbrpVersionProfile profile = AbrpVersionProfile.find(versionName, versionCode);
            if (!BuildConfigData.ABRP_PACKAGE.equals(packageName) || profile == null) {
                return new Validation(false, "Expected original ABRP " + AbrpVersionProfile.SUPPORTED_LABEL
                        + " but found " + (versionName.isEmpty() ? "unknown" : versionName)
                        + " (" + versionCode + ") · " + packageName + ".", apkCount);
            }

            if (!apkNames.equals(profile.apkNames)) {
                return new Validation(false, "ABRP APKM variant mismatch for " + profile.versionName
                        + ": expected exactly " + profile.apkNames.size() + " APK files ("
                        + (profile == AbrpVersionProfile.VERSION_7112 ? "arm64-v8a + arm-v7a" : "universal")
                        + ", 120-640dpi, 24 languages); found " + apkCount + ".", apkCount);
            }

            ZipEntry baseEntry = bundle.getEntry("base.apk");
            if (baseEntry == null) {
                return new Validation(false, "This is not an ABRP APKM bundle: base.apk is missing.", apkCount);
            }
            baseTmp = File.createTempFile("abrp_base_", ".apk", apkm.getParentFile());
            try (InputStream in = new BufferedInputStream(bundle.getInputStream(baseEntry));
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(baseTmp))) {
                IoUtil.copy(in, out);
            }
            String baseHash = IoUtil.sha256(baseTmp);
            if (!profile.baseSha256.equalsIgnoreCase(baseHash)) {
                return new Validation(false, "ABRP base.apk does not match the selected original APKMirror " + profile.versionName + " bundle. SHA-256: "
                        + baseHash, apkCount);
            }
            try (ZipFile base = new ZipFile(baseTmp)) {
                if (base.getEntry("AndroidManifest.xml") == null || base.getEntry("resources.arsc") == null
                        || base.getEntry("classes.dex") == null) {
                    return new Validation(false, "ABRP base.apk is missing required Android app files.", apkCount);
                }
                byte[] manifest = IoUtil.readAll(base.getInputStream(base.getEntry("AndroidManifest.xml")));
                Spotify89ManifestUtil.VersionInfo version = Spotify89ManifestUtil.versionInfo(manifest);
                if (!profile.versionName.equals(version.name) || profile.versionCode != version.code
                        || !Spotify89ManifestUtil.scanStrings(manifest).contains(BuildConfigData.ABRP_PACKAGE)) {
                    return new Validation(false, "ABRP manifest identity does not match bundle metadata.", apkCount);
                }
            }
            return new Validation(true, "Verified original ABRP " + profile.versionName
                    + " APKM · " + (profile == AbrpVersionProfile.VERSION_7112 ? "ARM" : "universal")
                    + " 120-640dpi · " + apkCount + " APK splits", apkCount, profile);
        } catch (Exception e) {
            return new Validation(false, e.getClass().getSimpleName() + ": " + e.getMessage(), 0);
        } finally {
            if (baseTmp != null && !baseTmp.delete()) baseTmp.deleteOnExit();
        }
    }
}
