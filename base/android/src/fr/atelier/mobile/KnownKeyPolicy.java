package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.security.*;
import java.security.cert.Certificate;

/** Fixed, audited original identities. A Drive file can never add an identity or grant. */
final class KnownKeyPolicy {
    static final class Spec {
        final String filename,label,alias,fingerprint;
        final boolean active;
        Spec(String f,String l,String a,String fp,boolean active){
            filename=f;label=l;alias=a;fingerprint=fp;this.active=active;
        }
    }
    static final Spec[] SPECS={
        new Spec("Atelier-signature.aam","Android Atelier","atelier-mobile","BC75BCFDDAA4B86499B02BED98103A77E03A1BCCDCBB0DC03C2F47F2669B44BC",true),
        new Spec("Atelier-MyBabyphone.aam","My Babyphone","babyphone-production","C85DA31A688F9091423D7CFD566465672677340341EB0F7624B9559F727D17F7",true),
        new Spec("Atelier-MyAuto-MyMirror.aam","My Auto / My Mirror","my-auto-mirror-production","C7811E5BFD891B33CCED9863E8EC901FAFCFAFB224DF25FCEC269B33DDFA95DF",true),
        new Spec("Atelier-MyWeather-historique.aam","My Weather (historique)","weather-historical","784F016FE059BAA4F4D0462E983E47A93C197137C5DA398B930E590F5450AB7C",false),
        new Spec(OpelRecipe.KEY_FILE,"My Opel Plus (nouvelle clé)",OpelRecipe.ALIAS,OpelRecipe.CERT,true),
        new Spec(ChromeRecipe.KEY_FILE,"My Chrome TV (clé permanente)",ChromeRecipe.ALIAS,ChromeRecipe.CERT,true),
        new Spec(GptTvRecipe.KEY_FILE,"My GPT TV (clé permanente)",GptTvRecipe.ALIAS,GptTvRecipe.CERT,true),
        new Spec(PortableRecipe.callProtect().keyFile,"My Call Protect (clé permanente)",PortableRecipe.callProtect().alias,PortableRecipe.callProtect().cert,true)
    };
    static boolean requiresRecipe(String id){
        if(id==null)return false;
        if(PortableRecipes.selected(id))return false;
        String n=id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        if("babyphone0944".equals(n)||MeteoRecipe.selected(id)||GptTvRecipe.selected(id)||ChromeRecipe.selected(id)||AutoRecipe.selected(id)||MirrorRecipe.selected(id)||OpelRecipe.selected(id)||AtelierRecipe.selected(id))return false;
        return Arrays.asList("babyphone","mybabyphone","weather","myweather","meteo","mymeteo","auto","myauto","mirror","mymirror","opel","opelplus","myopelplus","aasuite","aasuiteusb","companion","aashare","atelier","ateliermobile","androidatelier","androidateliermobile","atelierwindows","androidatelierwindows","chrometv","mychrometv","gpttv","mygpttv","chatgpttv","mychatgpttv","mycallprotect","callprotect").contains(n);
    }
    static String fingerprint(Certificate c)throws GeneralSecurityException{
        if(c==null)throw new GeneralSecurityException();
        return String.format(Locale.ROOT,"%064X",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(c.getEncoded())));
    }
    static void prove(PrivateKey k,Certificate c)throws GeneralSecurityException{
        if(k==null||c==null)throw new GeneralSecurityException();
        String alg=k.getAlgorithm();
        if(!"RSA".equals(alg)&&!"EC".equals(alg))throw new GeneralSecurityException();
        byte[] challenge=new byte[32];new SecureRandom().nextBytes(challenge);
        Signature s=Signature.getInstance("RSA".equals(alg)?"SHA256withRSA":"SHA256withECDSA");
        s.initSign(k);s.update(challenge);byte[] proof=s.sign();
        s.initVerify(c);s.update(challenge);
        if(!s.verify(proof))throw new GeneralSecurityException();
    }
    static KeyStore.PrivateKeyEntry open(byte[] sealed,char[] pass,Spec spec)throws Exception{
        byte[] raw=BackupCipher.open(new ByteArrayInputStream(sealed),pass);
        try{
            KeyStore src=KeyStore.getInstance("PKCS12");src.load(new ByteArrayInputStream(raw),pass);
            if(src.size()!=1)throw new GeneralSecurityException();
            String a=src.aliases().nextElement();
            if(!src.isKeyEntry(a)||!spec.fingerprint.equals(fingerprint(src.getCertificate(a))))throw new GeneralSecurityException();
            Key key=src.getKey(a,pass);if(!(key instanceof PrivateKey))throw new GeneralSecurityException();
            prove((PrivateKey)key,src.getCertificate(a));
            return new KeyStore.PrivateKeyEntry((PrivateKey)key,src.getCertificateChain(a));
        }finally{Arrays.fill(raw,(byte)0);}
    }
}
