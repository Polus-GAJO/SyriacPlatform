// Dependency-free, read-only check of the exact unsigned first internal AAB.
// AAPT2 proto XML field numbers: frameworks/base/tools/aapt2/Resources.proto.
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

public final class HeldProductionInternalBundleAudit {
    static final String ANDROID = "http://schemas.android.com/apk/res/android";
    static final String MANIFEST = "base/manifest/AndroidManifest.xml";
    static final String PACKAGE = "org.syriacplatform";
    static final String ACTIVITY = "org.syriacplatform.internaldiagnostic.IdentityActivity";
    static final long CAP = 16 * 1024 * 1024;
    static void require(boolean ok, String why) { if (!ok) throw new IllegalArgumentException(why); }
    record Field(int n, int w, long num, byte[] data) {}
    static long varint(ByteBuffer b) {
        long v = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            require(b.hasRemaining(), "Truncated protobuf");
            int x = b.get() & 255;
            require(shift != 63 || x <= 1, "Protobuf overflow");
            v |= (long)(x & 127) << shift;
            if ((x & 128) == 0) return v;
        }
        throw new IllegalArgumentException("Protobuf varint overflow");
    }
    static List<Field> fields(byte[] input) {
        ByteBuffer b = ByteBuffer.wrap(input);
        ArrayList<Field> result = new ArrayList<>();
        while (b.hasRemaining()) {
            require(result.size() < 8192, "Too many protobuf fields");
            long tag = varint(b);
            require(tag > 0 && tag <= Integer.MAX_VALUE, "Bad protobuf tag");
            int n = (int)(tag >>> 3), w = (int)(tag & 7);
            require(n > 0, "Invalid protobuf field");
            if (w == 0) result.add(new Field(n, w, varint(b), null));
            else if (w == 2 || w == 1 || w == 5) {
                long size = w == 2 ? varint(b) : w == 1 ? 8 : 4;
                require(size >= 0 && size <= b.remaining(), "Truncated protobuf field");
                byte[] data = new byte[(int)size]; b.get(data);
                result.add(new Field(n, w, 0, data));
            } else throw new IllegalArgumentException("Unsupported protobuf wire type");
        }
        return result;
    }
    static Field one(List<Field> fields, int n, int w, boolean needed) {
        Field picked = null;
        for (Field f : fields) if (f.n == n) {
            require(picked == null && f.w == w, "Duplicate or malformed protobuf field");
            picked = f;
        }
        require(!needed || picked != null, "Missing protobuf field");
        return picked;
    }
    static List<Field> many(List<Field> fields, int n) {
        ArrayList<Field> out = new ArrayList<>();
        for (Field f : fields) if (f.n == n) {
            require(f.w == 2, "Bad repeated protobuf field"); out.add(f);
        }
        return out;
    }
    static String string(List<Field> fields, int n) {
        Field f = one(fields, n, 2, false);
        if (f == null) return "";
        try { return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(f.data)).toString(); }
        catch (CharacterCodingException e) { throw new IllegalArgumentException("Invalid protobuf UTF-8"); }
    }
    record Attribute(String raw, String compiled, boolean hasCompiled) {
        String value() {
            require(!hasCompiled || compiled != null, "Unsupported compiled scalar");
            require(compiled == null || raw.isEmpty() || raw.equals(compiled), "Attribute raw/compiled mismatch");
            return compiled == null ? raw : compiled;
        }
    }
    record Element(String name, Map<String,Attribute> attributes, List<Element> children) {}
    static Attribute attribute(List<Field> f) {
        String raw = string(f, 3);
        Field item = one(f, 6, 2, false);
        String compiled = null;
        if (item != null) {
            List<Field> value = fields(item.data);
            require(value.stream().filter(x -> x.n >= 1 && x.n <= 7).count() == 1, "Ambiguous compiled value");
            Field str = one(value, 2, 2, false);
            Field rawStr = one(value, 3, 2, false);
            Field prim = one(value, 7, 2, false);
            if (str != null || rawStr != null) {
                require(str == null || rawStr == null, "Ambiguous compiled attribute");
                require(prim == null, "Ambiguous compiled attribute");
                compiled = string(fields((str != null ? str : rawStr).data), 1);
            } else if (prim != null) {
                List<Field> primitive = fields(prim.data);
                Field integer = one(primitive, 6, 0, false), bool = one(primitive, 8, 0, false);
                if (integer != null) compiled = Long.toString(integer.num);
                if (bool != null) {
                    require(integer == null && (bool.num == 0 || bool.num == 1), "Bad boolean primitive");
                    compiled = bool.num == 1 ? "true" : "false";
                }
            }
        }
        return new Attribute(raw, compiled, item != null);
    }
    static Element element(byte[] xml, int depth) {
        require(depth < 12, "Unexpected manifest depth");
        List<Field> node = fields(xml);
        Field text = one(node, 2, 2, false);
        if (text != null) {
            // Actual AAPT2 output retains indentation as child XmlNodes.
            // Permit only XML whitespace; never hide an element or other data.
            require(depth > 0 && node.stream().allMatch(f -> f.n == 2 || f.n == 3),
                "Unexpected manifest text node structure");
            one(node, 3, 2, false); // optional source position
            for (byte b : text.data)
                require(b == ' ' || b == '\t' || b == '\r' || b == '\n', "Unexpected manifest text");
            return null;
        }
        List<Field> el = fields(one(node, 1, 2, true).data);
        require(string(el, 2).isEmpty(), "Unexpected element namespace");
        String name = string(el, 3);
        require(!name.isEmpty(), "Missing manifest element name");
        Map<String,Attribute> attrs = new LinkedHashMap<>();
        for (Field a : many(el, 4)) {
            List<Field> f = fields(a.data);
            String ns = string(f, 1), key = string(f, 2);
            require(!key.isEmpty() && (ns.isEmpty() || ns.equals(ANDROID)), "Unexpected attribute namespace");
            require(attrs.put((ns.isEmpty() ? "" : "android:") + key, attribute(f)) == null, "Duplicate manifest attribute");
        }
        List<Element> children = new ArrayList<>();
        for (Field c : many(el, 5)) {
            Element child = element(c.data, depth + 1);
            if (child != null) children.add(child);
        }
        return new Element(name, attrs, children);
    }
    static String value(Element el, String key) {
        Attribute a = el.attributes.get(key);
        return a == null ? null : a.value();
    }
    static void expect(Element el, String key, String expected) {
        require(expected.equals(value(el,key)), "Manifest refused: " + el.name + " " + key);
    }
    static void noOrFalse(Element el, String key) {
        String v = value(el,key);
        require(v == null || "false".equals(v), "Manifest refused: " + el.name + " " + key);
    }
    static Element child(Element el, String name) {
        List<Element> matches = el.children.stream().filter(x -> x.name.equals(name)).toList();
        require(matches.size() == 1, "Expected exactly one " + name);
        return matches.get(0);
    }
    static void manifest(byte[] input) {
        Element m = element(input,0);
        require(m.name.equals("manifest") && m.children.size() == 2, "Unexpected manifest elements/permission");
        expect(m,"package",PACKAGE);
        expect(m,"android:versionCode","1");
        expect(m,"android:versionName","1.0-internal-identity");
        require(value(m,"split") == null && value(m,"android:sharedUserId") == null, "Unexpected split/shared identity");
        Element sdk = child(m,"uses-sdk"), app = child(m,"application");
        expect(sdk,"android:minSdkVersion","26"); expect(sdk,"android:targetSdkVersion","36");
        require(sdk.children.isEmpty(), "Unexpected SDK children");
        expect(app,"android:allowBackup","false");
        expect(app,"android:usesCleartextTraffic","false");
        noOrFalse(app,"android:debuggable");
        noOrFalse(app,"android:testOnly");
        require(value(app,"android:name") == null && app.children.size() == 1, "Unexpected application component");
        Element activity = child(app,"activity");
        expect(activity,"android:name",ACTIVITY); expect(activity,"android:exported","true");
        require(activity.children.size() == 1, "Unexpected activity children");
        Element intent = child(activity,"intent-filter");
        require(intent.children.size() == 2, "Unexpected intent filter");
        Element action = child(intent,"action"), category = child(intent,"category");
        expect(action,"android:name","android.intent.action.MAIN");
        expect(category,"android:name","android.intent.category.LAUNCHER");
        require(action.children.isEmpty() && category.children.isEmpty(), "Unexpected launcher elements");
    }
    // Operator inventory, 2026-12-29, from actual successful standalone build.
    // This exact digest is NOT a permission or a signature.
    static final String RETAINED_SHA256 = "63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79";
    static final long RETAINED_BYTES = 6710;
    static final String D8 = "BUNDLE-METADATA/com.android.tools/d8.json";
    static final String BUNDLE_APP_META = "BUNDLE-METADATA/com.android.tools.build.gradle/app-metadata.properties";
    static final String ROOT_APP_META = "base/root/META-INF/com/android/build/gradle/app-metadata.properties";
    static final String ROOT_VCS_META = "base/root/META-INF/version-control-info.textproto";
    static final Map<String,Long> RETAINED_ENTRIES = Map.of(
        "BundleConfig.pb", 628L,
        "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb", 97L,
        BUNDLE_APP_META, 56L,
        D8, 78L,
        "base/dex/classes.dex", 6532L,
        ROOT_APP_META, 56L,
        ROOT_VCS_META, 46L,
        MANIFEST, 2000L,
        "base/resources.pb", 148L);
    static final byte[] EXPECTED_D8 = ("{\"options\":{\"minApiLevel\":\"26\",\"isDebugModeEnabled\":false},"
        + "\"version\":\"9.0.32\"}").getBytes(StandardCharsets.UTF_8);
    static final Set<String> REQUIRED = Set.of("BundleConfig.pb", MANIFEST, "base/dex/classes.dex", "base/resources.pb");
    static final Set<String> META = Set.of(
        BUNDLE_APP_META, D8, ROOT_APP_META, ROOT_VCS_META,
        "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb",
        "BUNDLE-METADATA/com.android.tools.build.gradle/gradle-metadata.pb",
        "BUNDLE-METADATA/com.android.tools.build.bundletool/BundleToolVersion.pb",
        "BUNDLE-METADATA/com.android.tools.build.profiles/baseline.prof",
        "BUNDLE-METADATA/com.android.tools.build.profiles/baseline.profm");
    static boolean permittedFile(String n) { return REQUIRED.contains(n) || META.contains(n); }
    static boolean permittedDirectory(String n) {
        return REQUIRED.stream().anyMatch(x -> x.startsWith(n)) || META.stream().anyMatch(x -> x.startsWith(n));
    }
    static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] b = new byte[8192]; long total = 0;
            for (int n; (n = in.read(b)) != -1;) {
                total += n; require(total <= CAP, "AAB file exceeds bound");
                digest.update(b,0,n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    static String utf8Metadata(byte[] bytes) throws CharacterCodingException {
        String value = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        require(value.codePoints().noneMatch(c -> Character.isISOControl(c) && c != 10 && c != 13 && c != 9),
            "Unexpected binary/control data in compiler metadata");
        return value;
    }
    static void appMetadata(byte[] bytes) throws Exception {
        require(bytes.length == 56, "App metadata size refused");
        List<String> lines = utf8Metadata(bytes).lines().toList();
        require(lines.size() == 2 &&
            lines.stream().filter(l -> l.matches("appMetadataVersion=[0-9]+[.][0-9]+")).count() == 1 &&
            lines.contains("androidGradlePluginVersion=9.0.1"), "Unexpected AGP app metadata");
    }
    static String audit(Path file, boolean retained) throws Exception {
        require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(file)
            && file.getFileName().toString().endsWith(".aab") && Files.size(file) > 0 && Files.size(file) <= CAP,
            "Not a bounded regular AAB");
        long fileLength = Files.size(file);
        String before = sha256(file);
        if (retained) require(fileLength == RETAINED_BYTES && before.equals(RETAINED_SHA256),
            "Retained AAB length/SHA-256 differs; preserve it, do not rebuild");
        Set<String> names = new HashSet<>();
        long total = 0;
        byte[] manifest = null, bundleAppMeta = null, rootAppMeta = null;
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement(); String n = e.getName();
                require(names.size() < 64 && names.add(n) && !n.contains("\\") && !n.startsWith("/")
                    && !n.contains("..") && !n.contains("//"), "Unexpected ZIP path or duplicate entry");
                if (e.isDirectory()) {
                    require(!retained && permittedDirectory(n) && e.getSize() == 0, "Unexpected bundle directory: " + n);
                    continue;
                }
                require(permittedFile(n), "Unexpected bundle entry (including assets, signatures, modules, libraries): " + n);
                long size = e.getSize();
                if (retained) require(RETAINED_ENTRIES.containsKey(n) && RETAINED_ENTRIES.get(n) == size,
                    "Retained exact entry inventory mismatch: " + n);
                require(size >= 0 && size <= CAP && total + size <= CAP, "Bundle output exceeds bound");
                total += size;
                byte[] bytes;
                try (InputStream in = zip.getInputStream(e)) { bytes = in.readNBytes((int)size + 1); }
                CRC32 crc = new CRC32(); crc.update(bytes);
                require(bytes.length == size && crc.getValue() == e.getCrc(), "ZIP readback/CRC refused");
                if (n.equals(MANIFEST)) {
                    require(size > 0 && size <= 256 * 1024, "Manifest size refused");
                    manifest = bytes;
                } else if (n.equals("base/dex/classes.dex")) {
                    require(bytes.length >= 112 && new String(bytes,0,4,StandardCharsets.US_ASCII).equals("dex\n")
                        && new String(bytes,StandardCharsets.ISO_8859_1).contains("Lorg/syriacplatform/internaldiagnostic/IdentityActivity;"),
                        "Expected identity activity DEX not found");
                } else if (n.equals(D8)) {
                    require(Arrays.equals(bytes, EXPECTED_D8), "Unreviewed D8 compiler metadata");
                } else if (n.equals(BUNDLE_APP_META)) {
                    appMetadata(bytes); bundleAppMeta = bytes;
                } else if (n.equals(ROOT_APP_META)) {
                    appMetadata(bytes); rootAppMeta = bytes;
                } else if (n.equals(ROOT_VCS_META)) {
                    require(size == 46 && !utf8Metadata(bytes).isBlank(), "Unexpected VCS metadata");
                } else if (REQUIRED.contains(n)) require(size > 0, "Required bundle entry empty");
            }
        }
        require(names.containsAll(REQUIRED) && manifest != null, "Missing base bundle entries");
        if (retained) require(names.equals(RETAINED_ENTRIES.keySet()), "Incomplete retained exact entry inventory");
        if (rootAppMeta != null) require(bundleAppMeta != null && Arrays.equals(rootAppMeta,bundleAppMeta),
            "AGP root/bundle metadata differ");
        manifest(manifest);
        String after = sha256(file);
        require(Files.size(file) == fileLength && before.equals(after), "AAB changed during audit");
        return after;
    }
    public static void main(String[] args) {
        try {
            boolean retained = args.length == 2 && args[0].equals("--review-retained");
            require(retained || args.length == 1, "Provide the unsigned candidate AAB path or --review-retained path");
            Path file = Path.of(args[retained ? 1 : 0]).toAbsolutePath().normalize();
            String digest = audit(file, retained);
            if (retained) System.out.println("RETAINED EXACT SHA-256 / 6710 BYTES / 9 FILES / D8 RELEASE METADATA VERIFIED");
            System.out.println("APP_ID=" + PACKAGE);
            System.out.println("VERSION_CODE=1");
            System.out.println("VERSION_NAME=1.0-internal-identity");
            System.out.println("MIN_SDK=26 / TARGET_SDK=36");
            System.out.println("MANIFEST: SINGLE LAUNCHER / NO PERMISSIONS / NO BACKUP / NONDEBUGGABLE");
            System.out.println("BUNDLE: BASE ONLY / NO ASSETS OR NATIVE LIBRARIES / NO SIGNATURE ENTRIES");
            System.out.println("UNSIGNED_AAB_SHA256=" + digest);
            System.out.println("UNSIGNED_AAB_BYTES=" + Files.size(file));
            System.out.println("UNSIGNED_AAB_PATH=" + file);
            System.out.println("HELD MADDONO INTERNAL AAB VERIFIED / UNSIGNED / NOT UPLOADED");
        } catch (Exception e) {
            System.err.println("STOP: Held unsigned bundle audit refused. " + e.getMessage());
            System.exit(1);
        }
    }
}
