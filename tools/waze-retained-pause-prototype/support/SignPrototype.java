import java.nio.file.*;import java.security.*;import java.security.cert.X509Certificate;import java.util.*;import com.android.apksig.*;
public class SignPrototype {
static final String EXPECTED="f89da77153d77ad520d3be6110ab28f857d25d0c3d41dfaabbb3f6a58e5365ab";
static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
public static void main(String[] a)throws Exception {
Path dir=Path.of(a[0]);Properties p=new Properties();try(var in=Files.newInputStream(dir.resolve("signing.properties"))){p.load(in);}char[] secret=p.getProperty("password").toCharArray();p.clear();
try{KeyStore k=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(dir.resolve("signing.p12"))){k.load(in,secret);}String alias="byd_spotify_manager_spotifyplus";X509Certificate cert=(X509Certificate)k.getCertificate(alias);if(!EXPECTED.equals(hash(cert.getEncoded())))throw new SecurityException("Installed signer mismatch");
PrivateKey key=(PrivateKey)k.getKey(alias,secret);
var config=new ApkSigner.SignerConfig.Builder("BYD Multi Patcher",key,Collections.singletonList(cert)).build();
new ApkSigner.Builder(Collections.singletonList(config)).setInputApk(Path.of(a[1]).toFile()).setOutputApk(Path.of(a[2]).toFile()).setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true).setMinSdkVersion(24).build().sign();
var result=new ApkVerifier.Builder(Path.of(a[2]).toFile()).setMinCheckedPlatformVersion(24).build().verify();
if(!result.isVerified()||!result.isVerifiedUsingV2Scheme()||!result.isVerifiedUsingV3Scheme())throw new SecurityException("Signature verification failed: "+result.getErrors());
if(result.getSignerCertificates().size()!=1||!EXPECTED.equals(hash(result.getSignerCertificates().get(0).getEncoded())))throw new SecurityException("Output signer mismatch");
System.out.println("VERIFIED v1="+result.isVerifiedUsingV1Scheme()+" v2="+result.isVerifiedUsingV2Scheme()+" v3="+result.isVerifiedUsingV3Scheme()+" certificate_sha256="+EXPECTED+" apk_sha256="+hash(Files.readAllBytes(Path.of(a[2]))));
}finally{Arrays.fill(secret,'\0');}
}}
