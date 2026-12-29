// Dependency-free, strict read-only audit of the exact reviewed v2 AAB.
// AAPT2 proto XML field numbers: frameworks/base/tools/aapt2/Resources.proto.
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAPublicKey;
import java.util.jar.*;
import java.util.*;
import java.util.zip.*;

public final class HeldProductionIntegrityV2BundleAudit {
    static final String ANDROID = "http://schemas.android.com/apk/res/android";
    static final String MANIFEST = "base/manifest/AndroidManifest.xml";
    static final String PACKAGE = "org.syriacplatform";
    static final String ACTIVITY = "org.syriacplatform.integritydiagnostic.IntegrityActivity";
    static final long CAP = 4 * 1024 * 1024;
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
            Field ref = one(value, 1, 2, false);
            Field str = one(value, 2, 2, false);
            Field rawStr = one(value, 3, 2, false);
            Field prim = one(value, 7, 2, false);
            if (ref != null) {
                require(str == null && rawStr == null && prim == null, "Ambiguous reference");
                String name = string(fields(ref.data),3);
                require(!name.isEmpty(), "Missing resource reference name");
                compiled = "@" + name;
            } else if (str != null || rawStr != null) {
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

    static void attrs(Element e, Map<String,String> expected) {
        require(e.attributes.keySet().equals(expected.keySet()), "Unexpected manifest attributes: " + e.name);
        expected.forEach((k,v) -> expect(e,k,v));
    }
    static void manifest(byte[] input) {
        Element m = element(input,0);
        require(m.name.equals("manifest") && m.children.size() == 3, "Unexpected root manifest elements");
        attrs(m,Map.of("package",PACKAGE,"android:versionCode","2","android:versionName","1.0-internal-integrity",
            "android:compileSdkVersion","36","platformBuildVersionCode","36","android:compileSdkVersionCodename","16","platformBuildVersionName","16"));
        Element sdk=child(m,"uses-sdk"), permission=child(m,"uses-permission"), app=child(m,"application");
        attrs(sdk,Map.of("android:minSdkVersion","26","android:targetSdkVersion","36"));
        attrs(permission,Map.of("android:name","android.permission.INTERNET"));
        require(sdk.children.isEmpty() && permission.children.isEmpty(), "SDK/permission child refused");
        attrs(app,Map.of("android:allowBackup","false","android:usesCleartextTraffic","false","android:extractNativeLibs","false",
            "android:appComponentFactory","androidx.core.app.CoreComponentFactory","android:label","@string/app_name",
            "android:supportsRtl","true","android:theme","@android:style/Theme.Material.Light.NoActionBar"));
        require(app.children.size()==3,"Unexpected application component");
        Element meta=child(app,"meta-data");
        attrs(meta,Map.of("android:name","com.google.android.gms.version","android:value","@integer/google_play_services_version"));
        require(meta.children.isEmpty(),"Unexpected metadata child");
        List<Element> activities=app.children.stream().filter(e->e.name.equals("activity")).toList();
        require(activities.size()==2,"Wrong activity count");
        Element launcher=activities.stream().filter(e->ACTIVITY.equals(value(e,"android:name"))).findFirst().orElseThrow();
        Element dialog=activities.stream().filter(e->"com.google.android.play.core.common.PlayCoreDialogWrapperActivity".equals(value(e,"android:name"))).findFirst().orElseThrow();
        attrs(launcher,Map.of("android:name",ACTIVITY,"android:exported","true"));
        attrs(dialog,Map.of("android:name","com.google.android.play.core.common.PlayCoreDialogWrapperActivity",
            "android:exported","false","android:stateNotNeeded","true","android:theme","@style/Theme.PlayCore.Transparent"));
        require(launcher.children.size()==1 && dialog.children.isEmpty(),"Unexpected activity children");
        Element intent=child(launcher,"intent-filter");
        attrs(intent,Map.of());
        require(intent.children.size()==2,"Unexpected launcher filter");
        Element action=child(intent,"action"), category=child(intent,"category");
        attrs(action,Map.of("android:name","android.intent.action.MAIN"));
        attrs(category,Map.of("android:name","android.intent.category.LAUNCHER"));
        require(action.children.isEmpty()&&category.children.isEmpty(),"Unexpected launcher children");
    }

    static final String UNSIGNED = "6018ecf97b41b5a957c6e2c82a274fb567b42f70cb915afdf23e0d547b114194";
    static final String UPLOAD_CERT = "99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd";
    static final long UNSIGNED_BYTES=582823, EXPANDED=1389123;
    record EntryPin(long length,String sha) {}
    // Exact 53 reviewed entry digests from the actual uploaded unsigned v2.
    static final Map<String,EntryPin> PAYLOAD=Map.ofEntries(
        Map.entry("BundleConfig.pb",new EntryPin(628L,"cbf72df6cc62efe33e3e0ec476bad8178c53615a884a55f0fb12141b84e70699")),
        Map.entry("BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb",new EntryPin(2050L,"27f9de90d31ae15d1586d3a3cf3da0f325a69cfdabbf5b67eaf6145d052c23de")),
        Map.entry("BUNDLE-METADATA/com.android.tools.build.gradle/app-metadata.properties",new EntryPin(56L,"a4cde468796db5bb88c3cb7bc02a5a914e213cfe31f79ba436ca34bbe52fe6ea")),
        Map.entry("BUNDLE-METADATA/com.android.tools/d8.json",new EntryPin(78L,"7af19218228922693db9f25700be736b9e0c48df3698951392c5c2942d7362d4")),
        Map.entry("base/dex/classes.dex",new EntryPin(1335268L,"4005956a85393bf8307085a2509d8eacf32c3734c6eca32513e8a79ef5a7a9fc")),
        Map.entry("base/root/META-INF/androidx.activity_activity.version",new EntryPin(6L,"59854984853104df5c353e2f681a15fc7924742f9a2e468c29af248dce45ce03")),
        Map.entry("base/root/META-INF/androidx.arch.core_core-runtime.version",new EntryPin(6L,"c28fcca53637bc88e124af1725df13cb98c69dedefd62fb3cdbe1cdb6b760624")),
        Map.entry("base/root/META-INF/androidx.core_core.version",new EntryPin(6L,"1e5b51cde515396a9fa762909cf8ca6584ccc564b325d2eebeea76175fe95c4d")),
        Map.entry("base/root/META-INF/androidx.customview_customview.version",new EntryPin(6L,"59854984853104df5c353e2f681a15fc7924742f9a2e468c29af248dce45ce03")),
        Map.entry("base/root/META-INF/androidx.fragment_fragment.version",new EntryPin(6L,"1575e1af4a95f12f70b4ee6a6adce8160953d93ea17dc2611b90883ccc3ad3b8")),
        Map.entry("base/root/META-INF/androidx.lifecycle_lifecycle-livedata-core.version",new EntryPin(6L,"c28fcca53637bc88e124af1725df13cb98c69dedefd62fb3cdbe1cdb6b760624")),
        Map.entry("base/root/META-INF/androidx.lifecycle_lifecycle-livedata.version",new EntryPin(6L,"c28fcca53637bc88e124af1725df13cb98c69dedefd62fb3cdbe1cdb6b760624")),
        Map.entry("base/root/META-INF/androidx.lifecycle_lifecycle-runtime.version",new EntryPin(6L,"c89b87c262e9d5ffd20e73aac74a1772adcc9f5a21682cc33adcf5086e5fef5c")),
        Map.entry("base/root/META-INF/androidx.lifecycle_lifecycle-viewmodel.version",new EntryPin(6L,"c89b87c262e9d5ffd20e73aac74a1772adcc9f5a21682cc33adcf5086e5fef5c")),
        Map.entry("base/root/META-INF/androidx.loader_loader.version",new EntryPin(6L,"59854984853104df5c353e2f681a15fc7924742f9a2e468c29af248dce45ce03")),
        Map.entry("base/root/META-INF/androidx.savedstate_savedstate.version",new EntryPin(6L,"59854984853104df5c353e2f681a15fc7924742f9a2e468c29af248dce45ce03")),
        Map.entry("base/root/META-INF/androidx.versionedparcelable_versionedparcelable.version",new EntryPin(6L,"1575e1af4a95f12f70b4ee6a6adce8160953d93ea17dc2611b90883ccc3ad3b8")),
        Map.entry("base/root/META-INF/androidx.viewpager_viewpager.version",new EntryPin(6L,"59854984853104df5c353e2f681a15fc7924742f9a2e468c29af248dce45ce03")),
        Map.entry("base/root/core-common.properties",new EntryPin(58L,"b5153b8b6a843b0124253522a2eaba79840c92803d67cda1ccdff6b86e9a2eb7")),
        Map.entry("base/root/integrity.properties",new EntryPin(54L,"e3d9ba4ed25412f646998764675117e347e40e416b14a0460ffc2519a7d41f42")),
        Map.entry("base/root/play-services-basement.properties",new EntryPin(82L,"f104c265304c046ad9ba4807df8a0537204caf35dae11cc090cd8a34be6ee1da")),
        Map.entry("base/root/play-services-tasks.properties",new EntryPin(76L,"e82b1e7f5fbe3788895488f92aee879f1c431fc100fc7f337d429f213971dd88")),
        Map.entry("base/res/drawable-v21/notification_action_background.xml",new EntryPin(2222L,"a945b30663e1792e108a9b1ceb6330e646516267ec40034b54e11db46adda09f")),
        Map.entry("base/res/drawable/notification_bg.xml",new EntryPin(751L,"daf50f51f4b95184e6f365a1800360adfcf0741ab01d0c13540581e286077801")),
        Map.entry("base/res/drawable/notification_bg_low.xml",new EntryPin(753L,"efccc50d444b3643256b5f71d069edf8b206091c2e2d7ef6580a1bbd38118b6c")),
        Map.entry("base/res/drawable/notification_icon_background.xml",new EntryPin(314L,"58554709acc2d9c8317a23b14d2e3ff3c80657295509d5e66477651359a9b13f")),
        Map.entry("base/res/drawable/notification_tile_bg.xml",new EntryPin(319L,"801c3caddba413475e2b2a1b78fbd35964d8afe2722c15502aaabaa61cf0a5c3")),
        Map.entry("base/res/drawable-mdpi-v4/notification_bg_low_normal.9.png",new EntryPin(215L,"2f7fbda0ba6e53e9a47e2fc0e24e32c447c613a5808c2d6285dc651e83a07ad7")),
        Map.entry("base/res/drawable-mdpi-v4/notification_bg_low_pressed.9.png",new EntryPin(223L,"e17761ed280edd93d7141bd504b70f9e9e15a8652288d9e6333bf4ce964ef844")),
        Map.entry("base/res/drawable-mdpi-v4/notification_bg_normal.9.png",new EntryPin(215L,"a8676a1793ac8310ffb12986232df66df092d29c242aeedc2b73556c010d38dc")),
        Map.entry("base/res/drawable-mdpi-v4/notification_bg_normal_pressed.9.png",new EntryPin(223L,"99c14d6855b8be296d58017d3751b8dc849c47b6d1d80ab614ff9075080e461b")),
        Map.entry("base/res/drawable-mdpi-v4/notify_panel_notification_icon_bg.png",new EntryPin(98L,"0d773e62c756422313262846c787e58f67e0ee87e45e1ae9942002e816c4cb9e")),
        Map.entry("base/res/drawable-hdpi-v4/notification_bg_low_normal.9.png",new EntryPin(212L,"21f0b55280be10b187ceff8edef4a5a7047683e6e9fcf47de410aa3839f41094")),
        Map.entry("base/res/drawable-hdpi-v4/notification_bg_low_pressed.9.png",new EntryPin(225L,"42aee0b03883e94df5e543348a397d1302c1b8221895871a83b81899f5a9647b")),
        Map.entry("base/res/drawable-hdpi-v4/notification_bg_normal.9.png",new EntryPin(212L,"0c6328c7b2420570a7ec38b3beb3bac9a29d895ac1ab7239315aba7266418593")),
        Map.entry("base/res/drawable-hdpi-v4/notification_bg_normal_pressed.9.png",new EntryPin(225L,"18b328d8017e677d5aad3dbd66bae356b5cac978c6f0670938ea648e51d0eb66")),
        Map.entry("base/res/drawable-hdpi-v4/notify_panel_notification_icon_bg.png",new EntryPin(107L,"8430ec003e003f3f2ba2f78d48fd150e25407667e530e82e87a7d4841c0fd676")),
        Map.entry("base/res/drawable-xhdpi-v4/notification_bg_low_normal.9.png",new EntryPin(221L,"3e09afa21c45372c035598c017c8fb405a6d678e6cb84dc857581cb3b40e482d")),
        Map.entry("base/res/drawable-xhdpi-v4/notification_bg_low_pressed.9.png",new EntryPin(252L,"20343222f9f79dd565c3a2248494d452e70820ac1c437173c38badd45f962afd")),
        Map.entry("base/res/drawable-xhdpi-v4/notification_bg_normal.9.png",new EntryPin(221L,"559bf783d765c02338e97952bdc9c6689c7ff99090b8c9813369118da8b080f0")),
        Map.entry("base/res/drawable-xhdpi-v4/notification_bg_normal_pressed.9.png",new EntryPin(247L,"d27af435101ca4cbec0c840bd30687918cd39eb83aab1487420855623a45998b")),
        Map.entry("base/res/drawable-xhdpi-v4/notify_panel_notification_icon_bg.png",new EntryPin(138L,"b44eeda34d7a529c2fe55719eb098fa29707caa91d18de06a7a775d6e6bcf973")),
        Map.entry("base/res/layout/custom_dialog.xml",new EntryPin(828L,"d8b226113fa2fbea58a31feedcdeb3b395c97d55ae3e8b69665c835f05f0f9bb")),
        Map.entry("base/res/layout-v21/notification_action.xml",new EntryPin(2216L,"836c335c7dc8087246d1f6e8c36c7b63ef44f077106146bfb8684c9bd3e06190")),
        Map.entry("base/res/layout-v21/notification_action_tombstone.xml",new EntryPin(2677L,"e4530272a9a1598fda094323ad02fd1cb4bd89bc8539bdb3adce7e43adc26639")),
        Map.entry("base/res/layout-v21/notification_template_custom_big.xml",new EntryPin(6318L,"49fdb5321728c402e7905915be07db5f56ae13f31dd3c0adb099e1527b55ebab")),
        Map.entry("base/res/layout-v21/notification_template_icon_group.xml",new EntryPin(2432L,"222e483548115a50f055a808a4876dd7a64e7589b4a47c856ecd919bd4659e83")),
        Map.entry("base/res/layout/notification_template_part_chronometer.xml",new EntryPin(643L,"234a75a94182d07ddd9ed41d60d027b56fca7128eec93dbbb8a2d0af5249f07c")),
        Map.entry("base/res/layout/notification_template_part_time.xml",new EntryPin(630L,"9f9f17298c15374cc30c07c25561d2b79c3449ea952e94a95f9c4c7874073bf1")),
        Map.entry("base/root/META-INF/com/android/build/gradle/app-metadata.properties",new EntryPin(56L,"a4cde468796db5bb88c3cb7bc02a5a914e213cfe31f79ba436ca34bbe52fe6ea")),
        Map.entry("base/root/META-INF/version-control-info.textproto",new EntryPin(46L,"38d377afa76b6364e5bf551cf4ffec1a881a46102a0047f523fbf148e0df6928")),
        Map.entry("base/manifest/AndroidManifest.xml",new EntryPin(3010L,"e8bc4ca66acd383b0ce136fdf98b96d20e5a3387ed5418f186d27ec64a02fe63")),
        Map.entry("base/resources.pb",new EntryPin(24446L,"de2ac8472b25e87a2713ab22eb288981710344b76f34c056d817a2c8cf7d650d")));

    static final Set<String> SIGNATURE=Set.of("META-INF/MANIFEST.MF","META-INF/MADDONO.SF","META-INF/MADDONO.RSA");
    static byte[] sha(byte[] bytes) throws Exception { return MessageDigest.getInstance("SHA-256").digest(bytes); }
    static String hex(byte[] bytes) throws Exception { return HexFormat.of().formatHex(sha(bytes)); }
    static void plain(Path p,long cap) throws IOException {
        require(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&!Files.isSymbolicLink(p)&&Files.size(p)>0&&Files.size(p)<=cap,"Unexpected input file");
    }
    static String fileHash(Path p,long cap) throws Exception {
        plain(p,cap);
        try(InputStream in=Files.newInputStream(p)){
            byte[] b=in.readNBytes((int)cap+1);
            require(b.length<=cap,"Input exceeds bound");
            return hex(b);
        }
    }
    static byte[] read(ZipFile z,ZipEntry e,long cap) throws IOException {
        require(e!=null&&!e.isDirectory()&&e.getSize()>0&&e.getSize()<=cap,"Unexpected ZIP entry type/size");
        byte[] data;
        try(InputStream in=z.getInputStream(e)){data=in.readNBytes((int)e.getSize()+1);}
        CRC32 crc=new CRC32();crc.update(data);
        require(data.length==e.getSize()&&crc.getValue()==e.getCrc(),"ZIP entry length/CRC mismatch");
        return data;
    }
    static byte[] payload(ZipFile z,ZipEntry e) throws Exception {
        EntryPin p=PAYLOAD.get(e.getName());
        require(p!=null&&e.getSize()==p.length(),"Unexpected entry: "+e.getName());
        byte[] b=read(z,e,CAP);
        require(hex(b).equals(p.sha()),"Payload digest differs: "+e.getName());
        return b;
    }
    static void inventory(ZipFile z,Set<String> expected) {
        require(z.size()==expected.size(),"ZIP entry count differs");
        Set<String> seen=new HashSet<>();
        for(var it=z.entries();it.hasMoreElements();){
            ZipEntry e=it.nextElement();
            require(!e.isDirectory()&&expected.contains(e.getName())&&seen.add(e.getName()),"Unexpected/duplicate ZIP entry");
        }
        require(seen.equals(expected),"ZIP inventory differs");
    }
    static void dependencies(byte[] b) {
        List<Field> root=fields(b);
        Set<String> names=new TreeSet<>();
        for(Field f:many(root,1)){
            List<Field> item=fields(f.data), coord=fields(one(item,1,2,true).data);
            String group=string(coord,1), name=string(coord,2), version=string(coord,5);
            require(!group.isEmpty()&&!name.isEmpty()&&!version.isEmpty(),"Missing dependency coordinate");
            require(names.add(group+":"+name+":"+version),"Duplicate dependency coordinate");
            byte[] embeddedDigest=one(fields(one(item,2,2,true).data),1,2,true).data;
            require(embeddedDigest.length==32,"Dependency digest length");
        }
        require(names.size()==21&&names.contains("com.google.android.play:integrity:1.6.0")&&
            names.contains("com.google.android.play:core-common:2.0.4")&&names.contains("com.google.android.gms:play-services-basement:18.9.0")&&
            names.contains("com.google.android.gms:play-services-tasks:18.2.0")&&
            names.stream().allMatch(n->n.startsWith("androidx.")||n.startsWith("com.google.android.play:")||n.startsWith("com.google.android.gms:")),
            "Dependency inventory differs");
    }

    static void dex(byte[] b) throws Exception {
        require(b.length==1335268&&Arrays.equals(Arrays.copyOfRange(b,0,8),new byte[]{100,101,120,10,48,51,56,0}),"DEX header differs");
        ByteBuffer buf=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        Adler32 adler=new Adler32();adler.update(b,12,b.length-12);
        require(Integer.toUnsignedLong(buf.getInt(8))==adler.getValue(),"DEX Adler32 differs");
        require(Arrays.equals(Arrays.copyOfRange(b,12,32),MessageDigest.getInstance("SHA-1").digest(Arrays.copyOfRange(b,32,b.length))),"DEX header digest differs");
        require(buf.getInt(32)==b.length&&buf.getInt(36)==112&&buf.getInt(40)==0x12345678,"DEX header bounds");
        int nstr=buf.getInt(56), strOff=buf.getInt(60), ntypes=buf.getInt(64), typeOff=buf.getInt(68), nclass=buf.getInt(96), classOff=buf.getInt(100);
        require(nstr==12325&&ntypes==2141&&nclass==1400&&strOff>=112&&typeOff>=112&&classOff>=112&&
            (long)strOff+4L*nstr<=b.length&&(long)typeOff+4L*ntypes<=b.length&&(long)classOff+32L*nclass<=b.length,"DEX index bounds");
        Set<String> appClasses=new TreeSet<>();
        for(int i=0;i<nclass;i++){
            int t=buf.getInt(classOff+i*32);require(t>=0&&t<ntypes,"Class type index");
            int s=buf.getInt(typeOff+t*4);require(s>=0&&s<nstr,"Type string index");
            int start=buf.getInt(strOff+s*4);require(start>=112&&start<b.length,"Type string offset");
            ByteBuffer data=ByteBuffer.wrap(b);data.position(start);long count=varint(data);
            int p=data.position(),end=p;
            while(end<b.length&&b[end]!=0&&end-p<1024)end++;
            require(end<b.length&&b[end]==0&&count==end-p,"Unexpected class descriptor");
            String desc=new String(b,p,end-p,StandardCharsets.US_ASCII);
            if(desc.startsWith("Lorg/syriacplatform/"))appClasses.add(desc);
            require(!desc.startsWith("Lcom/android/billingclient/"),"Unexpected Billing SDK class");
        }
        Set<String> own=new HashSet<>(Set.of("Lorg/syriacplatform/integritydiagnostic/IntegrityActivity;",
            "Lorg/syriacplatform/integritydiagnostic/ProofEnvelope;","Lorg/syriacplatform/integritydiagnostic/R;",
            "Lorg/syriacplatform/integritydiagnostic/R$string;"));
        for(int i=0;i<8;i++)own.add("Lorg/syriacplatform/integritydiagnostic/IntegrityActivity$$ExternalSyntheticLambda"+i+";");
        require(own.equals(appClasses),"Unexpected SyriacPlatform class definitions");
    }
    static void unsigned(Path p) throws Exception {
        require(Files.size(p)==UNSIGNED_BYTES&&fileHash(p,CAP).equals(UNSIGNED),"Retained v2 AAB pin differs");
        try(ZipFile z=new ZipFile(p.toFile(),StandardCharsets.UTF_8)){
            inventory(z,PAYLOAD.keySet());
            long expanded=0;
            for(var it=z.entries();it.hasMoreElements();){
                ZipEntry e=it.nextElement();
                byte[] b=payload(z,e);expanded+=b.length;
                switch(e.getName()){
                    case MANIFEST -> manifest(b);
                    case "base/dex/classes.dex" -> dex(b);
                    case "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb" -> dependencies(b);
                    case "base/root/integrity.properties" -> require(new String(b,StandardCharsets.US_ASCII).equals(
                        "version=1.6.0\nclient=integrity\nintegrity_client=1.6.0\n"),"SDK version metadata differs");
                }
            }
            require(expanded==EXPANDED,"Expanded size differs");
        }
        require(Files.size(p)==UNSIGNED_BYTES&&fileHash(p,CAP).equals(UNSIGNED),"AAB changed during audit");
    }
    record Result(String hash,long bytes) {}
    // expectedCert is an internal parameter for isolated disposable-key tests only.
    // The actual CLI always uses the one registered production upload certificate.
    static Result signed(Path original,Path signed,Path cert,String expectedCert) throws Exception {
        unsigned(original);plain(signed,CAP);plain(cert,65536);
        require(!Files.isSameFile(original,signed)&&!Files.isSameFile(original,cert)&&!Files.isSameFile(signed,cert),"Files must be distinct");
        long size=Files.size(signed);String before=fileHash(signed,CAP);
        byte[] der;
        try(InputStream in=Files.newInputStream(cert)){der=in.readNBytes(65537);}
        require(der.length<=65536&&hex(der).equals(expectedCert),"Public upload certificate pin mismatch");
        X509Certificate certificate=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        require(Arrays.equals(der,certificate.getEncoded())&&certificate.getPublicKey() instanceof RSAPublicKey rsa&&
            rsa.getModulus().bitLength()==3072&&certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal()),"Unexpected certificate encoding/key");
        certificate.checkValidity();certificate.verify(certificate.getPublicKey());
        try(JarFile jar=new JarFile(signed.toFile(),true)){
            Set<String> expected=new HashSet<>(PAYLOAD.keySet());expected.addAll(SIGNATURE);
            inventory(jar,expected);
            Manifest mf=jar.getManifest();
            require(mf!=null&&mf.getEntries().keySet().equals(PAYLOAD.keySet()),"Signed manifest inventory mismatch");
            for(String n:SIGNATURE)read(jar,jar.getJarEntry(n),65536);
            for(String n:PAYLOAD.keySet()){
                JarEntry e=jar.getJarEntry(n);
                byte[] b=payload(jar,e); // Complete read activates JarFile signature validation.
                require(Base64.getEncoder().encodeToString(sha(b)).equals(mf.getAttributes(n).getValue("SHA-256-Digest")),"JAR digest differs");
                CodeSigner[] signers=e.getCodeSigners();
                require(signers!=null&&signers.length==1&&signers[0].getTimestamp()==null,"Missing/multiple/timestamp signer");
                var chain=signers[0].getSignerCertPath().getCertificates();
                require(chain.size()==1&&Arrays.equals(chain.get(0).getEncoded(),der),"Unexpected upload signer");
            }
        }
        require(Files.size(original)==UNSIGNED_BYTES&&fileHash(original,CAP).equals(UNSIGNED)&&
            fileHash(cert,65536).equals(expectedCert)&&Files.size(signed)==size&&fileHash(signed,CAP).equals(before),"File changed during audit");
        return new Result(before,size);
    }
    public static void main(String[] args){
        try{
            if(args.length==2&&args[0].equals("--unsigned")){
                Path p=Path.of(args[1]);require(p.toString().endsWith(".aab"),"Expected AAB path");unsigned(p);
                System.out.println("RETAINED V2 EXACT SHA-256 / 582823 BYTES / 53 FILES / 21 DEPENDENCIES / BINARY MANIFEST AND DEX VERIFIED");
                System.out.println("APP_ID="+PACKAGE+" / VERSION_CODE=2 / VERSION_NAME=1.0-internal-integrity / MIN_SDK=26 / TARGET_SDK=36");
                System.out.println("MANIFEST: INTERNET ONLY / SINGLE EXPORTED LAUNCHER / NONEXPORTED PLAY CORE DIALOG / NO BACKUP OR CLEARTEXT");
                System.out.println("DEX: 1400 CLASS DEFINITIONS / 12 ISOLATED APP CLASSES / PLAY INTEGRITY 1.6.0");
                System.out.println("UNSIGNED_AAB_SHA256="+UNSIGNED);
                System.out.println("HELD MADDONO V2 RETAINED UNSIGNED AAB VERIFIED / NO SIGNING / NO UPLOAD");
            }else if(args.length==4&&args[0].equals("--signed")){
                Path original=Path.of(args[1]),out=Path.of(args[2]),cert=Path.of(args[3]);
                require(original.toString().endsWith(".aab")&&out.toString().endsWith(".aab")&&cert.toString().endsWith(".cer"),"Unexpected artifact extension");
                Result r=signed(original,out,cert,UPLOAD_CERT);
                System.out.println("SIGNED AAB: EXACT 53 PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER");
                System.out.println("UPLOAD_CERT_SHA256="+UPLOAD_CERT);
                System.out.println("SIGNED_AAB_SHA256="+r.hash());
                System.out.println("SIGNED_AAB_BYTES="+r.bytes());
            }else throw new IllegalArgumentException("Use --unsigned AAB or --signed ORIGINAL SIGNED CERT");
        }catch(Exception e){
            System.err.println("STOP: Held v2 bundle audit refused. "+e.getMessage());
            System.exit(1);
        }
    }
}
