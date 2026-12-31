// Dependency-free, read-only inspection of the retained real-app V7 isolated paid-test AAB.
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

public final class HeldRealAppV7Audit {
    static final String ANDROID = "http://schemas.android.com/apk/res/android";
    static final String MANIFEST = "base/manifest/AndroidManifest.xml";
    static final String PACKAGE = "org.syriacplatform";
    static final String ACTIVITY = "org.syriacplatform.MainActivity";
    static final long CAP = 100L * 1024 * 1024;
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

    static String UNSIGNED;
    static long UNSIGNED_BYTES;
    static final String DEPS="BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb";
    static final String UPLOAD_CERT="99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd";
    static String printable(String s) {
        if(s==null)return "(absent)";
        require(s.length()<=1024&&!s.chars().anyMatch(c->c<32||c==127),"Unexpected non-printable metadata");
        return s;
    }
    // Display non-security enum/reference values even if AAPT2 encodes them
    // using an unhandled primitive. Security-critical checks use value().
    static String display(Attribute a) {
        try{return printable(a.value());}
        catch(IllegalArgumentException e){return a.raw().isEmpty()?"(compiled value)":printable(a.raw())+" (raw)";}
    }
    static void show(Element e,int level) {
        require(level<=12,"Manifest depth");
        StringBuilder s=new StringBuilder("  ".repeat(level)+e.name);
        for(var attr:e.attributes.entrySet())s.append(" ").append(printable(attr.getKey())).append("=").append(display(attr.getValue()));
        System.out.println(s);
        for(Element c:e.children)show(c,level+1);
    }
    static void manifest(byte[] input) {
        Element m=element(input,0);
        require(m!=null&&m.name.equals("manifest"),"Unexpected manifest root");
        expect(m,"package",PACKAGE);expect(m,"android:versionCode","7");expect(m,"android:versionName","1.0-internal-library-paid-test");
        Element sdk=child(m,"uses-sdk"), app=child(m,"application");
        expect(sdk,"android:minSdkVersion","26");expect(sdk,"android:targetSdkVersion","36");
        expect(app,"android:allowBackup","false");expect(app,"android:usesCleartextTraffic","false");
        noOrFalse(app,"android:debuggable");noOrFalse(app,"android:testOnly");
        Set<String> permissions=new TreeSet<>();
        for(Element e:m.children)if(e.name.equals("uses-permission")||e.name.startsWith("uses-permission-sdk-")){
            String name=value(e,"android:name");require(name!=null&&!name.isEmpty(),"Missing permission name");
            permissions.add(name);
        }
        require(permissions.containsAll(Set.of("android.permission.INTERNET","com.android.vending.BILLING")),"Unexpected Internet/Billing permission policy");
        List<Element> launchers=new ArrayList<>();
        for(Element e:app.children)for(Element i:e.children)if(i.name.equals("intent-filter")&&
            i.children.stream().anyMatch(c->c.name.equals("category")&&"android.intent.category.LAUNCHER".equals(value(c,"android:name"))))launchers.add(e);
        require(launchers.size()==1,"Expected one launcher");
        Element launcher=launchers.get(0);
        require(launcher.name.equals("activity")&&(ACTIVITY.equals(value(launcher,"android:name"))||".MainActivity".equals(value(launcher,"android:name"))),"Unexpected launcher");
        expect(launcher,"android:exported","true");
        require(launcher.children.stream().anyMatch(i->i.name.equals("intent-filter")&&i.children.stream().anyMatch(c->c.name.equals("action")&&"android.intent.action.MAIN".equals(value(c,"android:name")))),"Unexpected launcher action");
        System.out.println("BINARY_MANIFEST:");
        show(m,0);
        System.out.println("BINARY_MANIFEST_IDENTITY_AND_BASIC_POLICY_OK / COMPONENTS AND PERMISSIONS REQUIRE REVIEW");
    }
    static Set<String> dependencies(byte[] b){
        List<Field> root=fields(b);
        Set<String> names=new TreeSet<>();
        int unparsed=0;
        for(Field f:many(root,1)){
            List<Field> item=fields(f.data);
            Field coordinate=one(item,1,2,false);
            if(coordinate==null){unparsed++;continue;}
            List<Field> coord=fields(coordinate.data);
            String group=string(coord,1),name=string(coord,2),version=string(coord,5);
            if(group.isEmpty()||name.isEmpty()||version.isEmpty()){unparsed++;continue;}
            require((group+":"+name+":"+version).matches("[A-Za-z0-9_.:+@-]{1,256}"),"Unexpected dependency coordinate");
            names.add(group+":"+name+":"+version);
        }
        require(!names.isEmpty()&&names.size()<2000,"Unexpected dependencies inventory");
        System.out.println("DEPENDENCIES="+names.size()+" / UNRESOLVED="+unparsed);
        for(String n:names)System.out.println("DEP="+n);
        require(names.contains("com.google.android.play:integrity:1.6.0"),"Expected Integrity SDK dependency missing");
        require(names.contains("com.android.billingclient:billing:9.1.0"),"Expected existing Billing SDK dependency missing");
        return names;
    }
    static String hash(byte[] bytes)throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static String fileHash(Path p,long size)throws Exception{
        require(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&!Files.isSymbolicLink(p)&&Files.size(p)==size,"Unexpected retained AAB type or size");
        try(InputStream in=Files.newInputStream(p)){return hash(in.readNBytes((int)size+1));}
    }
    static byte[] read(ZipFile z,ZipEntry e,long cap)throws Exception{
        require(e!=null&&!e.isDirectory()&&e.getSize()>=0&&e.getSize()<=cap,"Unexpected ZIP entry size/type");
        byte[] data;
        try(InputStream in=z.getInputStream(e)){data=in.readNBytes((int)e.getSize()+1);}
        CRC32 crc=new CRC32();crc.update(data);
        require(data.length==e.getSize()&&crc.getValue()==e.getCrc(),"ZIP entry length/CRC differs");
        return data;
    }
    record EntryPin(long bytes,String sha){}
    record DexResult(int classes,Set<String> own,boolean integrity,boolean billing){}
    static DexResult dex(byte[] b)throws Exception{
        require(b.length>=112&&new String(b,0,8,StandardCharsets.US_ASCII).matches("dex\n(035|037|038|039|040)\u0000"),"Unexpected DEX header");
        ByteBuffer buf=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        Adler32 adler=new Adler32();adler.update(b,12,b.length-12);
        require(Integer.toUnsignedLong(buf.getInt(8))==adler.getValue(),"DEX Adler32 differs");
        MessageDigest sha=MessageDigest.getInstance("SHA-1");sha.update(b,32,b.length-32);
        require(Arrays.equals(Arrays.copyOfRange(b,12,32),sha.digest()),"DEX header digest differs");
        require(buf.getInt(32)==b.length&&buf.getInt(36)==112&&buf.getInt(40)==0x12345678,"DEX header bounds");
        int nstr=buf.getInt(56),strOff=buf.getInt(60),ntypes=buf.getInt(64),typeOff=buf.getInt(68),nclass=buf.getInt(96),classOff=buf.getInt(100);
        require(nstr>0&&ntypes>0&&nclass>0&&strOff>=112&&typeOff>=112&&classOff>=112&&
                (long)strOff+4L*nstr<=b.length&&(long)typeOff+4L*ntypes<=b.length&&(long)classOff+32L*nclass<=b.length,"DEX index bounds");
        Set<String> own=new TreeSet<>();boolean integrity=false,billing=false;
        for(int i=0;i<nclass;i++){
            int t=buf.getInt(classOff+i*32);require(t>=0&&t<ntypes,"Class index bounds");
            int s=buf.getInt(typeOff+t*4);require(s>=0&&s<nstr,"String index bounds");
            int start=buf.getInt(strOff+s*4);require(start>=112&&start<b.length,"String offset bounds");
            ByteBuffer data=ByteBuffer.wrap(b);data.position(start);long count=varint(data);
            int p=data.position(),end=p;
            while(end<b.length&&b[end]!=0&&end-p<8192)end++;
            require(end<b.length&&b[end]==0&&count>0&&count<=end-p,"Invalid class descriptor");
            String desc=new String(b,p,end-p,StandardCharsets.UTF_8);
            if(desc.startsWith("Lorg/syriacplatform/")){
                require(!desc.startsWith("Lorg/syriacplatform/integritydiagnostic/")&&!desc.startsWith("Lorg/syriacplatform/internaldiagnostic/"),"Standalone diagnostic classes refused");
                own.add(desc);
            }
            if(desc.equals("Lcom/google/android/play/core/integrity/StandardIntegrityManager;"))integrity=true;
            if(desc.equals("Lcom/android/billingclient/api/BillingClient;"))billing=true;
        }
        return new DexResult(nclass,own,integrity,billing);
    }
    static Map<String,EntryPin> inspect(Path p,boolean print)throws Exception{
        require(fileHash(p,UNSIGNED_BYTES).equals(UNSIGNED),"Retained AAB pin differs");
        Map<String,EntryPin> entries=new TreeMap<>();
        Set<String> own=new TreeSet<>();int dexCount=0,classes=0,assets=0,nativeFiles=0,resources=0;boolean integrity=false,billing=false;
        long expanded=0;
        try(ZipFile z=new ZipFile(p.toFile(),StandardCharsets.UTF_8)){
            require(z.size()>0&&z.size()<=30000,"Archive entry count bound");
            for(var all=z.entries();all.hasMoreElements();){
                ZipEntry e=all.nextElement();String n=e.getName();String lower=n.toLowerCase(Locale.ROOT);
                require(n.matches("(BundleConfig[.]pb|BUNDLE-METADATA/[^\\\\:]+|base/[^\\\\:]+)")&&!n.contains("//")&&!n.matches(".*(^|/)[.][.]?(/|$).*")&&!n.endsWith("/")&&!entries.containsKey(n)&&!n.chars().anyMatch(c->c<32||c==127),"Unexpected ZIP path");
                require(!lower.matches(".*[.](p12|jks|keystore|pem|key|accdb|sqlite3?|db|zip|mp3|wav|m4a|mp4|pdf)$")&&
                    !lower.matches(".*(/|^)meta-inf/[^/]+[.](sf|rsa|dsa|ec)$")&&!lower.contains("/occasion-library/")&&!lower.contains("/remote-occasion-sandbox/")&&!lower.endsWith("/occasions.json"),"Unexpected private/content/signature path");
                require(e.getSize()>=0&&e.getSize()<=CAP&&expanded+e.getSize()<=350L*1024*1024,"Expanded bundle bound");
                byte[] b=read(z,e,CAP);expanded+=b.length;
                EntryPin pin=new EntryPin(b.length,hash(b));entries.put(n,pin);
                if(n.equals(MANIFEST))manifest(b);
                else if(n.equals(DEPS))dependencies(b);
                else if(n.matches("base/dex/classes[0-9]*[.]dex")){
                    DexResult d=dex(b);dexCount++;classes+=d.classes();own.addAll(d.own());integrity|=d.integrity();billing|=d.billing();
                    if(print)System.out.println("DEX="+n+" / CLASSES="+d.classes()+" / SHA256="+pin.sha());
                }else if(n.startsWith("base/assets/")){assets++;if(print)System.out.println("ASSET="+n+" / BYTES="+pin.bytes()+" / SHA256="+pin.sha());}
                else if(n.startsWith("base/lib/")){nativeFiles++;if(print)System.out.println("NATIVE="+n+" / BYTES="+pin.bytes()+" / SHA256="+pin.sha());}
                else if(n.startsWith("base/res/")){resources++;if(print&&n.startsWith("base/res/raw"))System.out.println("RAW_RESOURCE="+n+" / BYTES="+pin.bytes()+" / SHA256="+pin.sha());}
                else if(print&&n.startsWith("base/root/")&&!n.startsWith("base/root/META-INF/"))System.out.println("ROOT_FILE="+n+" / BYTES="+pin.bytes());
                else if(print&&n.startsWith("BUNDLE-METADATA/"))System.out.println("METADATA="+n+" / BYTES="+pin.bytes());
            }
        }
        require(entries.keySet().containsAll(Set.of("BundleConfig.pb",MANIFEST,DEPS,"base/resources.pb","base/dex/classes.dex")),"Required AAB entry missing");
        require(own.contains("Lorg/syriacplatform/MainActivity;")&&own.contains("Lorg/syriacplatform/PaidLibraryStartupModel;")&&
            own.contains("Lorg/syriacplatform/content/library/AndroidFirstFreeLibraryOwnerKt;")&&
            own.contains("Lorg/syriacplatform/OccasionLibraryPreviewModel;")&&
            own.contains("Lorg/syriacplatform/OccasionReleaseContentKt;")&&
            own.contains("Lorg/syriacplatform/content/library/AndroidInternalTestOccasionPaidPort;")&&integrity&&billing,"Real app launcher, Integrity or Billing SDK missing");
        require(fileHash(p,UNSIGNED_BYTES).equals(UNSIGNED),"AAB changed during review");
        StringBuilder frame=new StringBuilder();
        entries.forEach((n,pin)->frame.append(n).append('\t').append(pin.bytes()).append('\t').append(pin.sha()).append('\n'));
        System.out.println("RETAINED_PAYLOAD_INVENTORY_SHA256="+hash(frame.toString().getBytes(StandardCharsets.UTF_8)));
        System.out.println("AAB_ENTRIES="+entries.size()+" / EXPANDED_BYTES="+expanded+" / ASSETS="+assets+" / NATIVE="+nativeFiles+" / RESOURCES="+resources);
        System.out.println("DEX_FILES="+dexCount+" / CLASSES="+classes+" / REAL_APP_CLASSES="+own.size()+" / REAL APP LAUNCHER / STANDARD INTEGRITY AND BILLING SDK PRESENT");
        System.out.println("UNSIGNED_AAB_SHA256="+UNSIGNED);
        return entries;
    }
    // V7 changes only version, public test configuration, reviewed app DEX
    // and generated VCS/ART profiles. All other exact V6 bytes remain pinned.
    static final String V6_PIN="fd71fa3c3d15c3f70731af44e9a6827130685bd168b8178064dd2d8b5012955b";
    static final long V6_BYTES=15437341L;
    static final String PARCHMENT="base/assets/shhimo-parchment.jpg";
    static final long PARCHMENT_BYTES=404122L;
    static final String PARCHMENT_SHA="a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89";
    static final String BILLING="com.android.vending.BILLING";
    static final String PROFILE="BUNDLE-METADATA/com.android.tools.build.profiles/baseline.prof";
    static final String PROFILE_METADATA="BUNDLE-METADATA/com.android.tools.build.profiles/baseline.profm";
    static final Set<String> REVIEWED_PROFILES=Set.of(PROFILE,PROFILE_METADATA);
    static void checkProfile(String name,byte[] bytes){
        require(REVIEWED_PROFILES.contains(name),"Unexpected profile path");
        // AndroidX ProfileTranscoder binary ART profile/metadata headers.
        require(bytes.length>8&&bytes.length<=1500000&&bytes[0]=='p'&&bytes[1]=='r'&&
            bytes[2]==(name.equals(PROFILE)?'o':'m')&&bytes[3]==0&&bytes[7]==0&&
            bytes[4]>='0'&&bytes[4]<='9'&&bytes[5]>='0'&&bytes[5]<='9'&&bytes[6]>='0'&&bytes[6]<='9',
            "Unexpected ART profile header or size");
    }
    static Element normalizedManifest(byte[] b,String version,String name,boolean expectBilling){
        Element el=element(b,0);
        expect(el,"android:versionCode",version);expect(el,"android:versionName",name);
        Map<String,Attribute> attrs=new LinkedHashMap<>(el.attributes());
        attrs.remove("android:versionCode");attrs.remove("android:versionName");
        List<Element> children=new ArrayList<>();int count=0;
        for(Element e:el.children()){
            if(e.name().startsWith("uses-permission")&&BILLING.equals(value(e,"android:name"))){
                require(e.name().equals("uses-permission")&&e.attributes().keySet().equals(Set.of("android:name"))&&
                        e.children().isEmpty(),"Unexpected Billing permission shape");
                count++;
            }else children.add(e);
        }
        require(count==(expectBilling?1:0),"Expected exact Billing declaration");
        return new Element(el.name(),attrs,children);
    }
    static boolean dexName(String n){return n.matches("base/dex/classes([2-9][0-9]*)?[.]dex");}
    static void compareReviewedV6(Path v6,Path v7,Map<String,EntryPin> entries,String parchmentSha,String configSha)throws Exception{
        require(fileHash(v6,V6_BYTES).equals(V6_PIN)&&!Files.isSameFile(v6,v7),"Reviewed V6 baseline differs");
        require(PARCHMENT_SHA.equals(parchmentSha),"Approved parchment pin refused");
        require(new EntryPin(PARCHMENT_BYTES,PARCHMENT_SHA).equals(entries.get(PARCHMENT)),"Missing or differing approved parchment asset");
        try(ZipFile old=new ZipFile(v6.toFile(),StandardCharsets.UTF_8);ZipFile next=new ZipFile(v7.toFile(),StandardCharsets.UTF_8)){
            require(old.size()==241&&old.getEntry(PARCHMENT)!=null&&old.getEntry(CONFIG)==null,"Reviewed V6 baseline inventory differs");
            require(entries.containsKey(CONFIG),"Missing public test config");
            validateConfig(read(next,next.getEntry(CONFIG),1024),configSha);
            Set<String> seen=new TreeSet<>();
            List<String> unexpected=new ArrayList<>();
            int oldDex=0,newDex=0;
            for(var all=old.entries();all.hasMoreElements();){
                ZipEntry e=all.nextElement();String n=e.getName();
                require(seen.add(n),"Duplicate baseline entry");
                if(dexName(n)){oldDex++;continue;}
                EntryPin pin=entries.get(n);
                require(pin!=null,"Missing baseline entry: "+n);
                byte[] bytes=read(old,e,CAP);
                if(n.equals(MANIFEST)){
                    require(normalizedManifest(bytes,"6","1.0-internal-library-billing",true).equals(
                        normalizedManifest(read(next,next.getEntry(n),CAP),"7","1.0-internal-library-paid-test",true)),
                        "Manifest policy changed beyond version");
                }else if(REVIEWED_PROFILES.contains(n)){
                    checkProfile(n,bytes);checkProfile(n,read(next,next.getEntry(n),1500000));
                }else if(!n.equals("base/root/META-INF/version-control-info.textproto")&&
                    !pin.equals(new EntryPin(bytes.length,hash(bytes))))unexpected.add(n);
            }
            for(String n:entries.keySet()){
                if(dexName(n))newDex++;
                else if(!seen.contains(n)&&!n.equals(CONFIG))unexpected.add(n);
            }
            require(oldDex==3&&newDex>=2&&newDex<=5,"DEX inventory changed unexpectedly");
            for(int i=1;i<=newDex;i++)require(entries.containsKey("base/dex/classes"+(i==1?"":Integer.toString(i))+".dex"),"Noncontiguous DEX inventory");
            for(String n:unexpected)System.out.println("BASELINE_CHANGED="+n);
            require(unexpected.isEmpty(),"Unexpected non-DEX payload change");
        }
        require(fileHash(v6,V6_BYTES).equals(V6_PIN)&&fileHash(v7,UNSIGNED_BYTES).equals(UNSIGNED),"Artifact changed during review");
        System.out.println("V7 BASELINE MATCH / SAME MANIFEST POLICY, DEPENDENCIES, NATIVE, RESOURCES AND PRIOR ASSETS / EXACT PUBLIC TEST CONFIG ADDED");
        System.out.println("PARCHMENT_SHA256="+parchmentSha+" / BYTES="+PARCHMENT_BYTES);
        System.out.println("PUBLIC_CONFIG_SHA256="+configSha);
    }
    static final String CONFIG="base/assets/maddono-internal-paid.properties";
    static final String TESTER="sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c";
    static void validateConfig(byte[] b,String sha)throws Exception{
        require(b.length>0&&b.length<=1024&&sha.matches("[a-f0-9]{64}")&&hash(b).equals(sha),"Public configuration digest differs");
        String[] lines=new String(b,StandardCharsets.US_ASCII).split("\n",-1);
        require(lines.length==8&&lines[7].isEmpty()&&lines[0].equals("schema=1")&&
            lines[1].equals("versionCode=7")&&
            lines[2].equals("host=syriac-occasion-library-paid-test-879756913301.europe-west1.run.app")&&
            lines[3].equals("tester="+TESTER)&&
            lines[4].matches("receiptSpkiHex=3059301306072a8648ce3d020106082a8648ce3d03010703420004[0-9a-f]{128}")&&
            lines[5].matches("receiptPin=sha256:[0-9a-f]{64}")&&lines[6].matches("expiresAtMs=[0-9]{13}"),
            "Public configuration structure refused");
        byte[] spki=HexFormat.of().parseHex(lines[4].substring("receiptSpkiHex=".length()));
        require(KeyFactory.getInstance("EC").generatePublic(new java.security.spec.X509EncodedKeySpec(spki))
            instanceof java.security.interfaces.ECPublicKey,"Receipt key refused");
        String pin=hash(spki);
        require(lines[5].equals("receiptPin=sha256:"+pin)&&!TESTER.equals("sha256:"+pin)&&
            !pin.equals("f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd")&&
            !pin.equals("65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc"),"Receipt pin refused");
        long remaining=Long.parseLong(lines[6].substring("expiresAtMs=".length()))-System.currentTimeMillis();
        require(remaining>=600000L&&remaining<=86400000L,"Test lease is not live with sufficient remaining time");
    }
    public static void main(String[] args){
        try{
            if(args.length==3&&args[0].equals("--config-only")){
                Path config=Path.of(args[1]);long size=Files.size(config);
                require(size>0&&size<=1024&&fileHash(config,size).equals(args[2]),"Public config file refused");
                validateConfig(Files.readAllBytes(config),args[2]);
                System.out.println("V7 LIVE PUBLIC TEST CONFIG VERIFIED");return;
            }
            require(args.length==6,"Expected AAB path, digest, size, V6 baseline, parchment and public config digests");
            UNSIGNED=args[1];require(UNSIGNED.matches("[a-f0-9]{64}"),"Expected SHA-256");
            UNSIGNED_BYTES=Long.parseLong(args[2]);require(UNSIGNED_BYTES>0&&UNSIGNED_BYTES<=CAP,"Expected AAB size");
            var entries=inspect(Path.of(args[0]),true);
            compareReviewedV6(Path.of(args[3]),Path.of(args[0]),entries,args[4],args[5]);
            System.out.println("HELD REAL MADDONO V7 EXACT RETAINED INVENTORY / REVIEW BEFORE SIGNING");
        }catch(Exception e){System.err.println("STOP: V7 retained audit refused: "+e.getMessage());System.exit(1);}
    }
}
