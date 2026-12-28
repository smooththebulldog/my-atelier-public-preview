package fr.atelier.mobile;
import android.content.Context;
import android.content.pm.PackageInfo;
import com.android.apksig.ApkVerifier;
import com.android.apksig.ApkSigner;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
final class LocalApk {
    static final class Info {
        final String pkg,version,cert;final long code;
        Info(String p,String v,long n,String c){pkg=p;version=v;code=n;cert=c;}
        public String toString(){return pkg+" · "+version+" ("+code+")\nSHA-256 certificat : "+cert;}
    }
    static String fingerprint(java.security.cert.Certificate c)throws Exception{
        StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(c.getEncoded()))s.append(String.format(Locale.ROOT,"%02X",b&255));return s.toString();
    }
    static Info inspect(Context c,File f,boolean signed)throws Exception{
        PackageInfo p=c.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),0);
        if(p==null)throw new IOException("Manifeste APK illisible");
        String cert="";
        if(signed){ApkVerifier.Result result=new ApkVerifier.Builder(f).build().verify();if(!result.isVerified()||result.getSignerCertificates().size()!=1)throw new IOException("Signature APK non valide ou plusieurs signataires");cert=fingerprint(result.getSignerCertificates().get(0));}
        return new Info(p.packageName,p.versionName,p.getLongVersionCode(),cert);
    }
    static Info sign(Context c,File candidate,File reference,File key,String alias,char[] storePass,char[] keyPass,File aligned,File output)throws Exception{
        Info ref=inspect(c,reference,true),source=inspect(c,candidate,false);
        if(!ref.pkg.equals(source.pkg)||source.code<=ref.code)throw new IOException("Package différent ou versionCode non supérieur à la référence");
        KeyStore ks=KeyStore.getInstance("PKCS12");try(InputStream in=new FileInputStream(key)){ks.load(in,storePass);}
        if(!ks.isKeyEntry(alias))throw new IOException("Alias de clé privée introuvable");
        java.security.cert.Certificate raw=ks.getCertificate(alias);
        if(raw==null||!fingerprint(raw).equals(ref.cert))throw new IOException("Clé différente de l’APK de référence");
        Key k=ks.getKey(alias,keyPass.length==0?storePass:keyPass);if(!(k instanceof PrivateKey))throw new IOException("Clé privée manquante");
        java.security.cert.Certificate[] chain=ks.getCertificateChain(alias);List<X509Certificate> certs=new ArrayList<>();for(java.security.cert.Certificate cert:chain)certs.add((X509Certificate)cert);
        String zipalign=new File(c.getApplicationInfo().nativeLibraryDir,"libzipalign.so").getAbsolutePath();
        Process process=new ProcessBuilder(zipalign,"-P","16","-f","4",candidate.getAbsolutePath(),aligned.getAbsolutePath()).redirectErrorStream(true).start();
        // zipalign normally produces no output without -v; avoid deadlock, with timeout.
        Thread drain=new Thread(()->{try(InputStream in=process.getInputStream()){byte[] b=new byte[4096];while(in.read(b)!=-1){}}catch(IOException ignored){}});drain.start();
        if(!process.waitFor(90,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();throw new IOException("Alignement trop long");}if(process.exitValue()!=0)throw new IOException("Alignement échoué");
        ApkSigner.SignerConfig config=new ApkSigner.SignerConfig.Builder(alias,(PrivateKey)k,certs).build();
        new ApkSigner.Builder(Collections.singletonList(config)).setInputApk(aligned).setOutputApk(output).setV4SigningEnabled(false).build().sign();
        Info result=inspect(c,output,true);JobPolicy.verifyUpdate(ref.pkg,ref.code,ref.cert,result.pkg,result.code,result.cert);return result;
    }
    // Native launcher entry point; no Termux or shell permission is needed by this stage.
    static void assembleResources(Context c,File framework,File manifest,File res,File dex,File output)throws Exception{
        File executable=new File(c.getApplicationInfo().nativeLibraryDir,"libaapt2.so");
        EmbeddedResourceBuild.assemble(executable.toPath(),framework.toPath(),manifest.toPath(),res.toPath(),dex.toPath(),c.getFilesDir().toPath(),output.toPath());
    }
    private LocalApk(){}
}
