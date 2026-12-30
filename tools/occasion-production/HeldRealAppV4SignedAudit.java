// Verify the signed copy against every byte of the exact retained, reviewed
// original, and verify each JAR signature against the pinned upload certificate.
// No key, password, signing, extraction or network access in this verifier.
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

public final class HeldRealAppV4SignedAudit {
    static final String ORIGINAL="52835237bfb94afa5c7d98e881c7b6010d22d78359da755bd51f9d6ddddc1aa7";
    static final String PAYLOAD="5aa07507bad25f5b67db349c090edfaf6390fba2c343471ed02ad6a5b9eaa5a0";
    static final String CERT="99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd";
    static final long ORIGINAL_BYTES=15029551L, MAX=100L*1024*1024;
    static final Set<String> SIGNATURE=Set.of("META-INF/MANIFEST.MF","META-INF/MADDONO.SF","META-INF/MADDONO.RSA");
    static void require(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
    record Pin(long size,String sha){}
    static byte[] sha(byte[] b)throws Exception{return MessageDigest.getInstance("SHA-256").digest(b);}
    static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(sha(b));}
    static long plain(Path p,long max)throws Exception{
        require(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&!Files.isSymbolicLink(p),"Unexpected artifact type");
        long size=Files.size(p);require(size>0&&size<=max,"Artifact size outside bound");return size;
    }
    static String fileHash(Path p,long max)throws Exception{
        long size=plain(p,max);
        try(InputStream in=Files.newInputStream(p)){
            byte[] b=in.readNBytes((int)size+1);require(b.length==size,"Artifact size changed");return hash(b);
        }
    }
    static byte[] read(ZipFile z,ZipEntry e,long cap)throws Exception{
        require(e!=null&&!e.isDirectory()&&e.getSize()>=0&&e.getSize()<=cap,"Unexpected ZIP entry size/type");
        byte[] b;
        try(InputStream in=z.getInputStream(e)){b=in.readNBytes((int)e.getSize()+1);}
        CRC32 crc=new CRC32();crc.update(b);
        require(b.length==e.getSize()&&crc.getValue()==e.getCrc(),"Payload length/CRC differs");
        return b;
    }
    static Map<String,Pin> source(Path p)throws Exception{
        require(plain(p,MAX)==ORIGINAL_BYTES&&fileHash(p,MAX).equals(ORIGINAL),"Original AAB pin differs");
        Map<String,Pin> result=new TreeMap<>();long expanded=0;
        try(ZipFile z=new ZipFile(p.toFile(),StandardCharsets.UTF_8)){
            require(z.size()==240,"Original entry count differs");
            for(var it=z.entries();it.hasMoreElements();){
                ZipEntry e=it.nextElement();String n=e.getName();
                require(!SIGNATURE.contains(n)&&!result.containsKey(n)&&!n.chars().anyMatch(c->c<32||c==127),"Unexpected original entry");
                byte[] b=read(z,e,MAX);expanded+=b.length;
                require(expanded<=38557750L,"Expanded bytes exceeded");
                result.put(n,new Pin(b.length,hash(b)));
            }
        }
        require(expanded==38557750L&&result.size()==240,"Original contents differ");
        StringBuilder frame=new StringBuilder();
        result.forEach((n,pin)->frame.append(n).append('\t').append(pin.size()).append('\t').append(pin.sha()).append('\n'));
        require(hash(frame.toString().getBytes(StandardCharsets.UTF_8)).equals(PAYLOAD),"Reviewed entry inventory digest differs");
        return result;
    }
    static void verify(Path original,Path signed,Path cert)throws Exception{
        Map<String,Pin> expected=source(original);
        long size=plain(signed,MAX);String digest=fileHash(signed,MAX);
        long certSize=plain(cert,65536);
        require(!Files.isSameFile(original,signed)&&!Files.isSameFile(original,cert)&&!Files.isSameFile(signed,cert),"Artifacts must be distinct");
        byte[] der=Files.readAllBytes(cert);
        require(der.length==certSize&&hash(der).equals(CERT),"Upload certificate pin differs");
        X509Certificate c=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        require(Arrays.equals(c.getEncoded(),der)&&c.getPublicKey() instanceof RSAPublicKey rsa&&rsa.getModulus().bitLength()==3072&&
            c.getSubjectX500Principal().equals(c.getIssuerX500Principal()),"Unexpected certificate format/key");
        c.checkValidity();c.verify(c.getPublicKey());
        try(JarFile jar=new JarFile(signed.toFile(),true)){
            Set<String> all=new HashSet<>(expected.keySet());all.addAll(SIGNATURE);
            require(jar.size()==all.size(),"Signed entry count differs");
            Set<String> seen=new HashSet<>();
            for(var it=jar.entries();it.hasMoreElements();){
                JarEntry e=it.nextElement();require(all.contains(e.getName())&&!e.isDirectory()&&seen.add(e.getName()),"Unexpected signed entry");
            }
            require(seen.equals(all),"Signed inventory differs");
            Manifest mf=jar.getManifest();
            require(mf!=null&&mf.getEntries().keySet().equals(expected.keySet()),"Signature manifest inventory differs");
            for(String n:SIGNATURE)read(jar,jar.getJarEntry(n),1024*1024);
            for(var entry:expected.entrySet()){
                String n=entry.getKey();Pin pin=entry.getValue();JarEntry e=jar.getJarEntry(n);
                byte[] b=read(jar,e,MAX);
                require(b.length==pin.size()&&hash(b).equals(pin.sha()),"Signed payload differs");
                require(Base64.getEncoder().encodeToString(sha(b)).equals(mf.getAttributes(n).getValue("SHA-256-Digest")),"Signed manifest entry digest differs");
                CodeSigner[] signers=e.getCodeSigners();
                require(signers!=null&&signers.length==1&&signers[0].getTimestamp()==null,"Unexpected number or type of signers");
                var chain=signers[0].getSignerCertPath().getCertificates();
                require(chain.size()==1&&Arrays.equals(chain.get(0).getEncoded(),der),"Unexpected upload signer");
            }
        }
        require(plain(original,MAX)==ORIGINAL_BYTES&&fileHash(original,MAX).equals(ORIGINAL)&&
            fileHash(cert,65536).equals(CERT)&&plain(signed,MAX)==size&&fileHash(signed,MAX).equals(digest),"Artifact changed during audit");
        System.out.println("SIGNED AAB: EXACT 240 PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER");
        System.out.println("UPLOAD_CERT_SHA256="+CERT);
        System.out.println("SIGNED_AAB_SHA256="+digest);
        System.out.println("SIGNED_AAB_BYTES="+size);
    }
    public static void main(String[] args){
        try{
            require(args.length==3,"Expected original, signed copy, public certificate");
            verify(Path.of(args[0]),Path.of(args[1]),Path.of(args[2]));
        }catch(Exception e){System.err.println("STOP: V4 signed verification refused: "+e.getMessage());System.exit(1);}
    }
}
