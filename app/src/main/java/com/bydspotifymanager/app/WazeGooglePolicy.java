package com.bydspotifymanager.app;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

import static com.bydspotifymanager.app.WazeNativeLocationPatch.requireBody;
import static com.bydspotifymanager.app.WazeNativeLocationPatch.requireMethod;

/** Optional, exact-profile GMS entry-point policy; shared Firebase and server contracts stay intact. */
final class WazeGooglePolicy {
    private static final String DISCOVERY = "com.google.firebase.components.ComponentDiscoveryService";
    static final Set<String> REMOVED_COMPONENTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "com.google.firebase.iid.FirebaseInstanceIdReceiver",
            "com.google.firebase.messaging.FirebaseMessagingService",
            "com.waze.push.WazeFirebaseMessagingService",
            "com.google.android.gms.auth.api.signin.internal.SignInHubActivity",
            "com.google.android.gms.auth.api.signin.RevocationBoundService")));
    static final Set<String> REMOVED_REGISTRARS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "com.google.firebase.components:com.google.firebase.messaging.FirebaseMessagingRegistrar",
            "com.google.firebase.components:com.google.firebase.iid.Registrar")));

    private WazeGooglePolicy() {}

    static byte[] patchDex(String entry, byte[] input) throws Exception {
        if ("classes6.dex".equals(entry)) return input;
        byte[] output = input.clone();
        if ("classes5.dex".equals(entry)) {
            requireMethod(input, 55416, "Lcom/waze/lu;", "invokeSuspend", "Ljava/lang/Object;", "Ljava/lang/Object;");
            requireBody(input, 55416, 0x35e098, 4, 81,
                    "9698aaacbb27aa47c37af7a083721d1f9bb9099eed6e2c280a066d0499d796e0");
            // Only the AdsID case returns its existing nullable fallback. Case 0 loads Waze resources.
            words(output, 0x35e0be, 0x0212, 0x0211);

            requireMethod(input, 55428, "Lcom/waze/lv;", "c", "Ljava/lang/Object;", "Lcom/waze/lv;", "Lh/c/e;");
            requireBody(input, 55428, 0x35e218, 25, 1374,
                    "31a52d9a9316f11645ff1bb4a0c2e195c437c5eb1bf94ca5326f96db22f61f11");
            // Skip the complete lazy FCM factory lookup, token Task and listener, then resume startup.
            words(output, 0x35e7a6, 0x0029, 0x0037);

            requireMethod(input, 43957, "Lcom/waze/authentication/ai;", "a", "Lcom/google/android/gms/auth/a/a/h;");
            requireBody(input, 43957, 0x3b1824, 4, 33,
                    "b679b2cb4a008588f57c41bac2eeb52edbcb8e8d49cf826a4f5ead30f77e78eb");
            // The credential repository already handles a null Block Store client and uses its local delegate.
            words(output, 0x3b1834, 0x0012, 0x0011);
        } else if ("classes7.dex".equals(entry)) {
            requireMethod(input, 53326, "Lcom/waze/uid/state_impl/b/n;", "f", "V", "Lcom/waze/uid/e/e;");
            requireBody(input, 53326, 0x50a11c, 14, 320,
                    "b335fd588170039f3be18c5f2e5c1db117ac2641fe8c016977189d3ff40faa91");
            requireMethod(input, 53029, "Lcom/waze/uid/e/f;", "j", "Z");
            // Keep super.onEnterState(event), then take Waze's existing cancellation/next-option path.
            // This avoids creating CredentialManager or issuing Google authorization requests.
            words(output, 0x50a132, 0x106e, 53029, 0x000c, 0x000e);
        } else throw new IllegalArgumentException("Unexpected Waze Google policy DEX: " + entry);
        return output; // Engine repairs checksums after the unchanged layout/GPS/EV/microphone pipeline.
    }

    private static void words(byte[] bytes, int offset, int... values) {
        for (int value : values) {
            bytes[offset++] = (byte) value;
            bytes[offset++] = (byte) (value >>> 8);
        }
    }

    static byte[] patchManifest(byte[] input) {
        AbrpGooglePolicyUtil.Xml xml = new AbrpGooglePolicyUtil.Xml(input);
        Deque<AbrpGooglePolicyUtil.Node> parents = new ArrayDeque<>();
        Map<String, Integer> removed = new LinkedHashMap<>();
        for (String name : REMOVED_COMPONENTS) removed.put(name, 0);
        for (String name : REMOVED_REGISTRARS) removed.put(name, 0);
        ByteArrayOutputStream out = new ByteArrayOutputStream(input.length);
        out.write(input, 0, xml.nodesStart);
        int skippingDepth = 0;
        for (AbrpGooglePolicyUtil.Node node : xml.nodes) {
            if (node.type == 0x0102) {
                String name = node.stringAttribute("name");
                String parent = parents.isEmpty() ? null : parents.peek().tag;
                boolean component = "application".equals(parent)
                        && ("service".equals(node.tag) || "receiver".equals(node.tag) || "activity".equals(node.tag))
                        && REMOVED_COMPONENTS.contains(name);
                boolean registrar = "meta-data".equals(node.tag) && "service".equals(parent)
                        && DISCOVERY.equals(parents.peek().stringAttribute("name")) && REMOVED_REGISTRARS.contains(name);
                if (component || registrar) {
                    if (skippingDepth != 0) throw new IllegalArgumentException("Nested Waze Google policy target");
                    removed.put(name, removed.get(name) + 1);
                    skippingDepth = parents.size() + 1;
                }
                parents.push(node);
                if (skippingDepth == 0) out.write(input, node.offset, node.size);
            } else if (node.type == 0x0103) {
                if (parents.isEmpty() || !node.tag.equals(parents.peek().tag))
                    throw new IllegalArgumentException("Unbalanced Waze manifest");
                if (skippingDepth == 0) out.write(input, node.offset, node.size);
                if (skippingDepth == parents.size()) skippingDepth = 0;
                parents.pop();
            } else if (skippingDepth == 0) out.write(input, node.offset, node.size);
        }
        if (!parents.isEmpty()) throw new IllegalArgumentException("Unclosed Waze manifest");
        for (Map.Entry<String, Integer> entry : removed.entrySet())
            if (entry.getValue() != 1) throw new IllegalArgumentException("Expected exactly one Waze Google target: " + entry);
        byte[] result = out.toByteArray();
        Spotify89BinaryUtil.put32(result, 4, result.length);
        new AbrpGooglePolicyUtil.Xml(result); // Verify the resulting chunk and attribute bounds.
        return result;
    }

    static void patchApkManifest(File apk) throws Exception {
        File temporary = File.createTempFile("waze-google-policy-", ".apk", apk.getAbsoluteFile().getParentFile());
        boolean replaced = false;
        try {
            boolean manifestFound = false;
            try (ZipFile source = new ZipFile(apk);
                 AbrpInstallEngine.CountingOutputStream counted = new AbrpInstallEngine.CountingOutputStream(new FileOutputStream(temporary));
                 ZipOutputStream zip = new ZipOutputStream(counted)) {
                Enumeration<? extends ZipEntry> entries = source.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    byte[] data;
                    try (InputStream in = source.getInputStream(entry)) { data = readEntry(in); }
                    if ("AndroidManifest.xml".equals(entry.getName())) {
                        if (manifestFound) throw new IOException("Duplicate Waze manifest");
                        manifestFound = true;
                        data = patchManifest(data);
                    }
                    AbrpInstallEngine.writeEntry(zip, counted.count, entry, data);
                }
            }
            if (!manifestFound) throw new IOException("Waze manifest not found");
            Files.move(temporary.toPath(), apk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            replaced = true;
        } finally {
            if (!replaced && !temporary.delete()) temporary.deleteOnExit();
        }
    }

    private static byte[] readEntry(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        IoUtil.copy(in, out);
        return out.toByteArray();
    }
}
