package com.bydspotifymanager.app;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Optional ABRP Google policies. Leaves all string/resource indices and unrelated nodes intact. */
final class AbrpGooglePolicyUtil {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String DISCOVERY = "com.google.firebase.components.ComponentDiscoveryService";
    private static final String[] FCM_REGISTRARS = {
            "com.google.firebase.components:com.google.firebase.messaging.FirebaseMessagingKtxRegistrar",
            "com.google.firebase.components:com.google.firebase.messaging.FirebaseMessagingRegistrar"
    };
    private static final String[] GMS_COMPONENTS = {
            "io.invertase.firebase.messaging.ReactNativeFirebaseMessagingHeadlessService",
            "io.invertase.firebase.messaging.ReactNativeFirebaseMessagingService",
            "io.invertase.firebase.messaging.ReactNativeFirebaseMessagingReceiver",
            "expo.modules.notifications.service.ExpoFirebaseMessagingService",
            "com.google.firebase.iid.FirebaseInstanceIdReceiver",
            "com.google.firebase.messaging.FirebaseMessagingService",
            "androidx.credentials.playservices.CredentialProviderMetadataHolder",
            "androidx.credentials.playservices.controllers.identityauth.HiddenActivity",
            "androidx.credentials.playservices.controllers.identitycredentials.IdentityCredentialApiHiddenActivity",
            "com.google.android.gms.auth.api.signin.internal.SignInHubActivity",
            "com.google.android.gms.auth.api.signin.RevocationBoundService",
            "com.android.billingclient.api.ProxyBillingActivity",
            "com.android.billingclient.api.ProxyBillingActivityV2",
            "com.google.mlkit.vision.codescanner.internal.GmsBarcodeScanningDelegateActivity",
            "com.google.android.gms.common.api.GoogleApiActivity",
            "com.google.android.play.core.common.PlayCoreDialogWrapperActivity"
    };
    private static final String[] ANALYTICS_COMPONENTS = {
            "com.google.android.gms.measurement.AppMeasurementReceiver",
            "com.google.android.gms.measurement.AppMeasurementService",
            "com.google.android.gms.measurement.AppMeasurementJobService"
    };
    private static final String[] ANALYTICS_FALSE = {
            "firebase_analytics_collection_enabled",
            "google_analytics_adid_collection_enabled",
            "google_analytics_ssaid_collection_enabled",
            "google_analytics_automatic_screen_reporting_enabled",
            "google_analytics_default_allow_analytics_storage",
            "google_analytics_default_allow_ad_storage",
            "google_analytics_default_allow_ad_user_data",
            "google_analytics_default_allow_ad_personalization_signals"
    };

    private AbrpGooglePolicyUtil() {}

    static byte[] patchManifest(byte[] input, boolean disablePlayServices, boolean disableAnalytics) {
        if (!disablePlayServices && !disableAnalytics) return input;
        Xml xml = new Xml(input);
        Map<String, Boolean> components = components(disablePlayServices, disableAnalytics);
        Map<String, Boolean> metadata = metadata(disablePlayServices, disableAnalytics);
        Map<String, Integer> seenComponents = counts(components);
        Map<String, Integer> seenMetadata = counts(metadata);
        Map<String, Integer> seenRegistrars = new LinkedHashMap<>();
        for (String name : FCM_REGISTRARS) seenRegistrars.put(name, 0);
        int dependencyCount = 0;
        ByteArrayOutputStream out = new ByteArrayOutputStream(input.length + 512);
        out.write(input, 0, xml.nodesStart);
        Deque<Node> parents = new ArrayDeque<>();
        for (Node node : xml.nodes) {
            String parent = parents.isEmpty() ? null : parents.peek().tag;
            if (node.type == 0x0102) {
                String name = node.stringAttribute("name");
                if (disablePlayServices && "meta-data".equals(node.tag)
                        && "service".equals(parent) && DISCOVERY.equals(parents.peek().stringAttribute("name"))
                        && seenRegistrars.containsKey(name)) {
                    seenRegistrars.put(name, seenRegistrars.get(name) + 1);
                    if (node.next == null || node.next.type != 0x0103 || !node.tag.equals(node.next.tag))
                        throw bad("FCM registrar must be an empty metadata element");
                    node.removed = true;
                    node.next.removed = true;
                }
                byte[] bytes = Arrays.copyOfRange(input, node.offset, node.offset + node.size);
                if ("application".equals(parent) && isComponent(node.tag) && components.containsKey(name)) {
                    seenComponents.put(name, seenComponents.get(name) + 1);
                    bytes = setBoolean(xml, node, bytes, "enabled", false, true);
                }
                if ("application".equals(parent) && "meta-data".equals(node.tag)) {
                    if (metadata.containsKey(name)) {
                        seenMetadata.put(name, seenMetadata.get(name) + 1);
                        bytes = setBoolean(xml, node, bytes, "value", metadata.get(name), false);
                    }
                    if (disablePlayServices && "com.google.mlkit.vision.DEPENDENCIES".equals(name)) {
                        dependencyCount++;
                        int attr = node.attribute("value");
                        if (attr < 0 || (input[attr + 15] & 255) != 3)
                            throw bad("ML Kit module dependencies must be a string");
                        int empty = xml.strings.indexOf("");
                        if (empty < 0) throw bad("Empty manifest string is missing");
                        int local = attr - node.offset;
                        put32(bytes, local + 8, empty);
                        put32(bytes, local + 16, empty);
                    }
                }
                if (!node.removed) out.write(bytes, 0, bytes.length);
                parents.push(node);
            } else {
                if (node.type == 0x0103) {
                    if (parents.isEmpty() || !parents.peek().tag.equals(node.tag)) throw bad("Unbalanced XML element");
                    parents.pop();
                }
                if (!node.removed) out.write(input, node.offset, node.size);
            }
        }
        if (!parents.isEmpty()) throw bad("Unclosed XML element");
        requireCounts(seenComponents, 1);
        requireCounts(seenMetadata, 1);
        if (disablePlayServices) {
            requireCounts(seenRegistrars, 1);
            if (dependencyCount != 1) throw bad("Expected one ML Kit dependency metadata element");
        }
        byte[] result = out.toByteArray();
        put32(result, 4, result.length);
        verifyManifest(result, disablePlayServices, disableAnalytics);
        return result;
    }

    static void verifyManifest(byte[] input, boolean disablePlayServices, boolean disableAnalytics) {
        if (!disablePlayServices && !disableAnalytics) return;
        Xml xml = new Xml(input);
        Map<String, Boolean> components = components(disablePlayServices, disableAnalytics);
        Map<String, Boolean> metadata = metadata(disablePlayServices, disableAnalytics);
        Map<String, Integer> seenComponents = counts(components), seenMetadata = counts(metadata);
        Deque<Node> parents = new ArrayDeque<>();
        int dependencyCount = 0;
        for (Node node : xml.nodes) {
            if (node.type == 0x0102) {
                String name = node.stringAttribute("name");
                String parent = parents.isEmpty() ? null : parents.peek().tag;
                if ("application".equals(parent) && isComponent(node.tag) && components.containsKey(name)) {
                    requireBoolean(node, "enabled", false);
                    seenComponents.put(name, seenComponents.get(name) + 1);
                }
                if ("application".equals(parent) && "meta-data".equals(node.tag)) {
                    if (metadata.containsKey(name)) {
                        requireBoolean(node, "value", metadata.get(name));
                        seenMetadata.put(name, seenMetadata.get(name) + 1);
                    }
                    if (disablePlayServices && "com.google.mlkit.vision.DEPENDENCIES".equals(name)) {
                        if (!"".equals(node.stringAttribute("value"))) throw bad("GMS scanner dependency remains active");
                        dependencyCount++;
                    }
                }
                if (disablePlayServices && "meta-data".equals(node.tag) && "service".equals(parent)
                        && DISCOVERY.equals(parents.peek().stringAttribute("name"))) {
                    for (String registrar : FCM_REGISTRARS)
                        if (registrar.equals(name)) throw bad("FCM discovery registrar remains enabled");
                }
                parents.push(node);
            } else if (node.type == 0x0103) {
                if (parents.isEmpty() || !parents.peek().tag.equals(node.tag)) throw bad("Unbalanced XML element");
                parents.pop();
            }
        }
        if (!parents.isEmpty()) throw bad("Unclosed XML element");
        requireCounts(seenComponents, 1);
        requireCounts(seenMetadata, 1);
        if (disablePlayServices && dependencyCount != 1) throw bad("ML Kit dependency policy is missing");
    }

    private static Map<String, Boolean> components(boolean gms, boolean analytics) {
        Map<String, Boolean> map = new LinkedHashMap<>();
        if (gms) for (String name : GMS_COMPONENTS) map.put(name, false);
        if (analytics) for (String name : ANALYTICS_COMPONENTS) map.put(name, false);
        return map;
    }

    private static Map<String, Boolean> metadata(boolean gms, boolean analytics) {
        Map<String, Boolean> map = new LinkedHashMap<>();
        if (gms) {
            map.put("firebase_messaging_auto_init_enabled", false);
            map.put("firebase_messaging_notification_delegation_enabled", false);
            // Analytics can remain enabled independently, but must not request the GMS ad ID.
            map.put("google_analytics_adid_collection_enabled", false);
            map.put("google_analytics_ssaid_collection_enabled", false);
        }
        if (analytics) {
            for (String name : ANALYTICS_FALSE) map.put(name, false);
            // This permanent switch takes precedence over a persisted or JS collection preference.
            map.put("firebase_analytics_collection_deactivated", true);
        }
        return map;
    }

    private static Map<String, Integer> counts(Map<String, Boolean> keys) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (String key : keys.keySet()) map.put(key, 0);
        return map;
    }

    private static void requireCounts(Map<String, Integer> counts, int expected) {
        for (Map.Entry<String, Integer> entry : counts.entrySet())
            if (entry.getValue() != expected) throw bad("Expected " + expected + " declaration(s) of " + entry.getKey()
                    + ", found " + entry.getValue());
    }

    private static boolean isComponent(String tag) {
        return "activity".equals(tag) || "service".equals(tag) || "receiver".equals(tag) || "provider".equals(tag);
    }

    private static void requireBoolean(Node node, String name, boolean value) {
        int offset = node.attribute(name);
        if (offset < 0 || (node.xml.bytes[offset + 15] & 255) != 0x12
                || i32(node.xml.bytes, offset + 16) != (value ? -1 : 0))
            throw bad("Unexpected policy boolean " + node.stringAttribute("name") + "/" + name);
    }

    private static byte[] setBoolean(Xml xml, Node node, byte[] bytes, String name, boolean value, boolean allowAdd) {
        int offset = node.attribute(name);
        if (offset >= 0) {
            if ((xml.bytes[offset + 15] & 255) != 0x12) throw bad("Expected literal boolean " + name);
            int local = offset - node.offset;
            put32(bytes, local + 8, -1);
            put32(bytes, local + 16, value ? -1 : 0);
            return bytes;
        }
        if (!allowAdd) throw bad("Required metadata value is missing");
        int nameIndex = xml.strings.indexOf(name), nsIndex = xml.strings.indexOf(ANDROID);
        if (nameIndex < 0 || nsIndex < 0 || xml.resourceId(nameIndex) != 0x0101000e)
            throw bad("Android enabled attribute resource identity is missing");
        int insertIndex = node.attrCount;
        for (int n = 0; n < node.attrCount; n++) {
            int otherName = i32(xml.bytes, node.attrStart + n * 20 + 4);
            if (Integer.compareUnsigned(xml.resourceId(otherName), 0x0101000e) > 0) { insertIndex = n; break; }
        }
        int local = node.attrStart - node.offset + insertIndex * 20;
        byte[] result = new byte[bytes.length + 20];
        System.arraycopy(bytes, 0, result, 0, local);
        System.arraycopy(bytes, local, result, local + 20, bytes.length - local);
        put32(result, 4, result.length);
        put16(result, 28, node.attrCount + 1);
        // idIndex/classIndex/styleIndex are one-based attribute positions.
        for (int p = 30; p <= 34; p += 2) {
            int index = u16(result, p);
            if (index > insertIndex) put16(result, p, index + 1);
        }
        put32(result, local, nsIndex);
        put32(result, local + 4, nameIndex);
        put32(result, local + 8, -1);
        put16(result, local + 12, 8);
        result[local + 15] = 0x12;
        put32(result, local + 16, value ? -1 : 0);
        return result;
    }

    static final class Xml {
        final byte[] bytes;
        final List<String> strings;
        final List<Node> nodes = new ArrayList<>();
        final int nodesStart, resourceStart, resourceCount;
        Xml(byte[] input) {
            bytes = input;
            if (input == null || input.length < 36 || u16(input, 0) != 3 || u16(input, 2) != 8
                    || i32(input, 4) != input.length) throw bad("Invalid binary XML header");
            Spotify89BinaryUtil.Pool pool = Spotify89BinaryUtil.parsePool(input, 8);
            strings = pool.strings;
            int offset = 8 + pool.size;
            if (offset + 8 > input.length || u16(input, offset) != 0x0180 || u16(input, offset + 2) != 8)
                throw bad("XML resource map is missing");
            int size = i32(input, offset + 4);
            if (size < 8 || (size & 3) != 0 || offset + size > input.length) throw bad("Invalid XML resource map");
            resourceStart = offset + 8;
            resourceCount = (size - 8) / 4;
            if (resourceId(strings.indexOf("name")) != 0x01010003
                    || resourceId(strings.indexOf("enabled")) != 0x0101000e
                    || resourceId(strings.indexOf("value")) != 0x01010024)
                throw bad("Android policy attribute resource identities changed");
            nodesStart = offset + size;
            offset = nodesStart;
            while (offset < input.length) {
                if (offset + 8 > input.length) throw bad("Truncated XML node");
                int nodeSize = i32(input, offset + 4);
                if (nodeSize < 8 || (nodeSize & 3) != 0 || offset + nodeSize > input.length) throw bad("Invalid XML node bounds");
                Node node = new Node(this, offset, nodeSize);
                if (!nodes.isEmpty()) nodes.get(nodes.size() - 1).next = node;
                nodes.add(node);
                offset += nodeSize;
            }
        }
        int resourceId(int index) { return index >= 0 && index < resourceCount ? i32(bytes, resourceStart + index * 4) : 0; }
        String string(int index) {
            if (index < 0 || index >= strings.size()) throw bad("Invalid XML string index");
            return strings.get(index);
        }
    }

    static final class Node {
        final Xml xml;
        final int offset, size, type, attrStart, attrCount;
        final String tag;
        Node next;
        boolean removed;
        Node(Xml xml, int offset, int size) {
            this.xml = xml; this.offset = offset; this.size = size;
            type = u16(xml.bytes, offset);
            if (type == 0x0102 || type == 0x0103) {
                if (size < (type == 0x0102 ? 36 : 24) || u16(xml.bytes, offset + 2) != 16)
                    throw bad("Malformed XML element");
                tag = xml.string(i32(xml.bytes, offset + 20));
            } else tag = null;
            if (type == 0x0102) {
                attrStart = offset + 16 + u16(xml.bytes, offset + 24);
                attrCount = u16(xml.bytes, offset + 28);
                if (u16(xml.bytes, offset + 26) != 20 || attrStart < offset + 36
                        || attrStart + 20L * attrCount > offset + size) throw bad("Malformed XML attributes");
                for (int n = 0; n < attrCount; n++) {
                    int a = attrStart + n * 20;
                    if (u16(xml.bytes, a + 12) != 8 || xml.bytes[a + 14] != 0) throw bad("Malformed XML typed value");
                    xml.string(i32(xml.bytes, a + 4));
                }
            } else { attrStart = -1; attrCount = 0; }
        }
        int attribute(String name) {
            int found = -1;
            for (int n = 0; n < attrCount; n++) {
                int a = attrStart + n * 20;
                int namespace = i32(xml.bytes, a);
                if (namespace >= 0 && ANDROID.equals(xml.string(namespace)) && name.equals(xml.string(i32(xml.bytes, a + 4)))) {
                    if (found >= 0) throw bad("Duplicate Android attribute " + name);
                    found = a;
                }
            }
            return found;
        }
        String stringAttribute(String name) {
            int a = attribute(name);
            if (a < 0) return null;
            int index = i32(xml.bytes, a + 8);
            if (index == -1 && (xml.bytes[a + 15] & 255) == 3) index = i32(xml.bytes, a + 16);
            return index < 0 ? null : xml.string(index);
        }
    }

    private static IllegalArgumentException bad(String message) { return new IllegalArgumentException("ABRP Google policy: " + message); }
    private static int u16(byte[] bytes, int p) { return Spotify89BinaryUtil.u16(bytes, p); }
    private static int i32(byte[] bytes, int p) { return Spotify89BinaryUtil.i32(bytes, p); }
    private static void put16(byte[] bytes, int p, int value) { Spotify89BinaryUtil.put16(bytes, p, value); }
    private static void put32(byte[] bytes, int p, int value) { Spotify89BinaryUtil.put32(bytes, p, value); }
}
