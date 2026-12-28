package fr.atelier.mobile;

import java.io.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.Collections;

/** Only fixed diagnostics may leave this class. Never log provider messages. */
final class KeyImport {
    static final class Problem extends Exception {
        Problem(String diagnostic){super(diagnostic);}
    }
    static KeyStore.PrivateKeyEntry read(InputStream input,char[] storePass,char[] keyPass,boolean baby)throws Problem{
        if(storePass.length==0)throw new Problem("P01 · Saisis le mot de passe du fichier PKCS#12.");
        KeyStore src;
        try{
            BufferedInputStream in=new BufferedInputStream(input);
            in.mark(8);
            int first=in.read(),second=in.read();
            in.reset();
            if(first<0)throw new Problem("P02 · Fichier vide.");
            if(first==254&&second==237)throw new Problem("P03 · Format JKS probable. Choisis l’original PKCS#12.");
            if(first=='P'&&second=='K')throw new Problem("P04 · Archive ZIP ou APK. Choisis le fichier .p12 ou .pfx.");
            if(first!=48)throw new Problem("P05 · Format inattendu. Choisis le fichier PKCS#12 binaire d’origine.");
            src=KeyStore.getInstance("PKCS12");
            src.load(in,storePass);
        }catch(Problem p){throw p;}
        catch(Exception e){throw new Problem("P06 · Ouverture impossible. Vérifie le mot de passe du fichier. Un fichier endommagé ou un format non pris en charge peut aussi causer ce message.");}
        String expected=baby?BabyRelease.CERT:ReleaseSigner.CERT;
        String alias=null;
        boolean hasPrivate=false,atelier=false,other=false;
        try{
            for(String a:Collections.list(src.aliases())){
                Certificate cert=src.getCertificate(a);
                if(!src.isKeyEntry(a)||cert==null)continue;
                hasPrivate=true;
                String fingerprint=LocalApk.fingerprint(cert);
                atelier|=ReleaseSigner.CERT.equals(fingerprint);
                other|=BabyRelease.CERT.equals(fingerprint);
                if(expected.equals(fingerprint)){
                    if(alias!=null)throw new Problem("P07 · Plusieurs entrées correspondent au même certificat.");
                    alias=a;
                }
            }
        }catch(Problem p){throw p;}
        catch(Exception e){throw new Problem("P08 · Lecture des certificats impossible.");}
        if(!hasPrivate)throw new Problem("P09 · Aucun certificat associé à une clé privée dans ce fichier.");
        if(alias==null){
            if(baby&&atelier)throw new Problem("P10 · Tu as sélectionné la clé Atelier. Choisis le fichier de My Babyphone.");
            if(!baby&&other)throw new Problem("P11 · Ce fichier correspond à My Babyphone. Utilise son bouton dédié.");
            throw new Problem("P12 · Fichier ouvert, mais le certificat attendu est absent. Aucun remplacement.");
        }
        try{
            PrivateKey key=(PrivateKey)src.getKey(alias,keyPass.length==0?storePass:keyPass);
            if(key==null)throw new GeneralSecurityException();
            return new KeyStore.PrivateKeyEntry(key,src.getCertificateChain(alias));
        }catch(Exception e){throw new Problem("P13 · Certificat conforme. Vérifie le mot de passe de la clé privée ou la compatibilité du format.");}
    }
    static void prove(PrivateKey key,Certificate cert)throws GeneralSecurityException{
        String alg=key.getAlgorithm();
        if(!"RSA".equals(alg)&&!"EC".equals(alg))throw new InvalidKeyException();
        byte[] challenge=new byte[32];new SecureRandom().nextBytes(challenge);
        Signature signature=Signature.getInstance("RSA".equals(alg)?"SHA256withRSA":"SHA256withECDSA");
        signature.initSign(key);signature.update(challenge);
        byte[] proof=signature.sign();
        Signature verifier=Signature.getInstance(signature.getAlgorithm());
        verifier.initVerify(cert);verifier.update(challenge);
        if(!verifier.verify(proof))throw new InvalidKeyException();
    }
}
