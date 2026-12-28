package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.math.BigInteger;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

final class ProjectKey {
    static boolean legacy(String p){
        return "agptest".equals(p)||"reprise".equals(p)||"demo".equals(p);
    }
    static String pkg(String p){
        if(!p.matches("[a-z][a-z0-9-]{0,62}")||legacy(p)||BabyRelease.PROJECT.equals(p)||PortableRecipes.selected(p)||MeteoRecipe.selected(p)||GptTvRecipe.selected(p)||ChromeRecipe.selected(p)||AutoRecipe.selected(p)||MirrorRecipe.selected(p)||OpelRecipe.selected(p)||AtelierRecipe.selected(p)||KnownKeyPolicy.requiresRecipe(p))throw new IllegalArgumentException();
        return OfflineProject.pkg(p);
    }
    static String name(String p){return "Cle-"+pkg(p)+".aam";}
    static X500Principal subject(String p){return new X500Principal("CN="+pkg(p));}
    static KeyStore.PrivateKeyEntry create(String p)throws Exception{
        X500Principal subject=subject(p);
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        KeyPair pair=generator.generateKeyPair();
        long now=System.currentTimeMillis();
        byte[] der=new JcaX509v3CertificateBuilder(subject,new BigInteger(150,new SecureRandom()).add(BigInteger.ONE),
            new Date(now-86400000L),new Date(now+40L*366*86400000),subject,pair.getPublic())
            .build(new JcaContentSignerBuilder("SHA256withRSA").build(pair.getPrivate())).getEncoded();
        X509Certificate cert=(X509Certificate)java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        cert.verify(pair.getPublic());
        return new KeyStore.PrivateKeyEntry(pair.getPrivate(),new X509Certificate[]{cert});
    }
    static KeyStore.PrivateKeyEntry open(String p,byte[] encrypted,char[] pass)throws Exception{
        byte[] raw=BackupCipher.open(new ByteArrayInputStream(encrypted),pass);
        try{
            KeyStore ks=KeyStore.getInstance("PKCS12");
            ks.load(new ByteArrayInputStream(raw),pass);
            if(ks.size()!=1)throw new GeneralSecurityException();
            String a=ks.aliases().nextElement();
            X509Certificate cert=(X509Certificate)ks.getCertificate(a);
            if(!subject(p).equals(cert.getSubjectX500Principal()))throw new GeneralSecurityException();
            cert.verify(cert.getPublicKey());
            PrivateKey k=(PrivateKey)ks.getKey(a,pass);
            KeyImport.prove(k,cert);
            return new KeyStore.PrivateKeyEntry(k,new X509Certificate[]{cert});
        }finally{Arrays.fill(raw,(byte)0);}
    }
}
