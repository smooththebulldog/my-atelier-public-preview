package fr.atelier.mobile;

import android.security.keystore.KeyProperties;
import android.security.keystore.KeyProtection;
import com.android.apksig.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

final class ReleaseSigner {
    static final String CERT="BC75BCFDDAA4B86499B02BED98103A77E03A1BCCDCBB0DC03C2F47F2669B44BC";
    private static final String NAME="atelier-mobile";
    static KeyStore androidStore()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }
    static void install(KeyStore.PrivateKeyEntry entry,boolean baby)throws Exception{
        String name=baby?BabyRelease.ALIAS:NAME;
        String expected=baby?BabyRelease.CERT:CERT;
        if(!expected.equals(LocalApk.fingerprint(entry.getCertificate())))throw new GeneralSecurityException();
        PrivateKey key=entry.getPrivateKey();
        KeyStore dst=androidStore();
        if(dst.containsAlias(name)){
            try{ready(baby);}
            catch(Exception e){throw new KeyImport.Problem("P16 · Une entrée locale existe déjà et son contrôle a échoué. Aucune modification.");}
            return;
        }
        store(dst,name,entry);
        try{ready(baby);}
        catch(Exception e){
            dst.deleteEntry(name);
            throw new KeyImport.Problem("P17 · Signature de contrôle refusée par Android. Import annulé.");
        }
    }
    static void store(KeyStore dst,String name,KeyStore.PrivateKeyEntry entry)throws Exception{
        PrivateKey key=entry.getPrivateKey();
        KeyProtection.Builder policy=new KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA512);
        if("RSA".equals(key.getAlgorithm()))policy.setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS);
        else if(!"EC".equals(key.getAlgorithm()))throw new GeneralSecurityException();
        dst.setEntry(name,entry,policy.build());
    }
    static void forgetBaby()throws Exception{androidStore().deleteEntry(BabyRelease.ALIAS);}
    static void forget()throws Exception{androidStore().deleteEntry(NAME);}
    static void check(KeyStore ks,boolean baby)throws Exception{
        String alias=baby?BabyRelease.ALIAS:NAME, expected=baby?BabyRelease.CERT:CERT;
        if(!ks.isKeyEntry(alias)||!expected.equals(LocalApk.fingerprint(ks.getCertificate(alias))))throw new GeneralSecurityException();
    }
    static void ready()throws Exception{ready(false);}
    static void ready(boolean baby)throws Exception{
        KeyStore ks=androidStore();
        String alias=baby?BabyRelease.ALIAS:NAME;
        if(!ks.containsAlias(alias))throw new KeyImport.Problem("P18 · Aucune clé locale pour ce profil. Utilise le bouton d’import.");
        check(ks,baby);
        KeyImport.prove((PrivateKey)ks.getKey(alias,null),ks.getCertificate(alias));
    }
    static void sign(File aligned,File out,boolean baby)throws Exception{
        signWith(androidStore(),null,aligned,out,baby);
    }
    static void signWith(KeyStore ks,char[] pass,File aligned,File out)throws Exception{
        signWith(ks,pass,aligned,out,false);
    }
    private static void signWith(KeyStore ks,char[] pass,File aligned,File out,boolean baby)throws Exception{
        check(ks,baby);
        String alias=baby?BabyRelease.ALIAS:NAME;
        signAs(ks,pass,alias,aligned,out);
        verify(out,baby);
    }
    static void signAs(KeyStore ks,char[] pass,String alias,File aligned,File out)throws Exception{
        PrivateKey k=(PrivateKey)ks.getKey(alias,pass);
        X509Certificate cert=(X509Certificate)ks.getCertificate(alias);
        ApkSigner.SignerConfig signer=new ApkSigner.SignerConfig.Builder(alias,k,Collections.singletonList(cert)).build();
        int minSdk=ApkSigningPolicy.minSdk(aligned);
        new ApkSigner.Builder(Collections.singletonList(signer)).setInputApk(aligned).setOutputApk(out)
            .setV4SigningEnabled(false).setV1SigningEnabled(ApkSigningPolicy.needsV1(minSdk))
            .setV2SigningEnabled(true).setV3SigningEnabled(true).setMinSdkVersion(minSdk).build().sign();
    }
    static void verify(File apk,boolean baby)throws Exception{
        String expected=baby?BabyRelease.CERT:CERT;
        verifyAs(apk,expected);
    }
    static void verifyAs(File apk,String expected)throws Exception{
        ApkVerifier.Result result=new ApkVerifier.Builder(apk).build().verify();
        if(!result.isVerified()||result.getSignerCertificates().size()!=1||
           !expected.equals(LocalApk.fingerprint(result.getSignerCertificates().get(0))))throw new GeneralSecurityException();
    }
}
