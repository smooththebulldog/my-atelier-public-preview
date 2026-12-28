package fr.atelier.mobile;
import android.content.Context;
import android.content.pm.PackageManager;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;

final class ProjectSigning {
    static boolean fixed(String p){return PortableRecipes.selected(p)||ProjectKey.legacy(p)||BabyRelease.PROJECT.equals(p)||MeteoRecipe.selected(p)||GptTvRecipe.selected(p)||ChromeRecipe.selected(p)||AutoRecipe.selected(p)||MirrorRecipe.selected(p)||OpelRecipe.selected(p)||AtelierRecipe.selected(p);}
    static String alias(String p){
        if(PortableRecipes.selected(p))return PortableRecipes.get(p).alias;
        if(MeteoRecipe.selected(p))return MeteoRecipe.ALIAS;
        if(GptTvRecipe.selected(p))return GptTvRecipe.ALIAS;
        if(ChromeRecipe.selected(p))return ChromeRecipe.ALIAS;
        if(OpelRecipe.selected(p))return OpelRecipe.ALIAS;
        if(AutoRecipe.selected(p)||MirrorRecipe.selected(p))return MirrorRecipe.ALIAS;
        if(BabyRelease.PROJECT.equals(p))return BabyRelease.ALIAS;
        if(ProjectKey.legacy(p)||AtelierRecipe.selected(p))return "atelier-mobile";
        return ProjectKey.pkg(p);
    }
    static String ready(String p)throws Exception{
        if(KnownKeyPolicy.requiresRecipe(p))throw new GeneralSecurityException("Recette dédiée requise");
        PortableRecipe portable=PortableRecipes.get(p);
        if(portable!=null){KeyStore ks=ReleaseSigner.androidStore();if(!ks.isKeyEntry(portable.alias)||!portable.cert.equals(LocalApk.fingerprint(ks.getCertificate(portable.alias))))throw new GeneralSecurityException("Clé permanente du projet requise");KeyImport.prove((PrivateKey)ks.getKey(portable.alias,null),ks.getCertificate(portable.alias));return portable.cert;}
        boolean baby=BabyRelease.PROJECT.equals(p);
        if(MeteoRecipe.selected(p)){KeyStore ks=ReleaseSigner.androidStore();if(!ks.isKeyEntry(MeteoRecipe.ALIAS)||!MeteoRecipe.CERT.equals(LocalApk.fingerprint(ks.getCertificate(MeteoRecipe.ALIAS))))throw new GeneralSecurityException("Clé permanente My Météo requise");KeyImport.prove((PrivateKey)ks.getKey(MeteoRecipe.ALIAS,null),ks.getCertificate(MeteoRecipe.ALIAS));return MeteoRecipe.CERT;}
        if(GptTvRecipe.selected(p)){KeyStore ks=ReleaseSigner.androidStore();if(!ks.isKeyEntry(GptTvRecipe.ALIAS)||!GptTvRecipe.CERT.equals(LocalApk.fingerprint(ks.getCertificate(GptTvRecipe.ALIAS))))throw new GeneralSecurityException("Clé permanente My GPT TV requise");KeyImport.prove((PrivateKey)ks.getKey(GptTvRecipe.ALIAS,null),ks.getCertificate(GptTvRecipe.ALIAS));return GptTvRecipe.CERT;}
        if(ChromeRecipe.selected(p)){KeyStore ks=ReleaseSigner.androidStore();if(!ks.isKeyEntry(ChromeRecipe.ALIAS)||!ChromeRecipe.CERT.equals(LocalApk.fingerprint(ks.getCertificate(ChromeRecipe.ALIAS))))throw new GeneralSecurityException("Clé permanente My Chrome TV requise");KeyImport.prove((PrivateKey)ks.getKey(ChromeRecipe.ALIAS,null),ks.getCertificate(ChromeRecipe.ALIAS));return ChromeRecipe.CERT;}
        if(OpelRecipe.selected(p)){
            KeyStore ks=ReleaseSigner.androidStore();
            if(!ks.isKeyEntry(OpelRecipe.ALIAS)||!OpelRecipe.CERT.equals(LocalApk.fingerprint(ks.getCertificate(OpelRecipe.ALIAS))))
                throw new GeneralSecurityException("Nouvelle clé My Opel Plus requise");
            KeyImport.prove((PrivateKey)ks.getKey(OpelRecipe.ALIAS,null),ks.getCertificate(OpelRecipe.ALIAS));
            return OpelRecipe.CERT;
        }
        if(AutoRecipe.selected(p)||MirrorRecipe.selected(p)){
            KeyStore ks=ReleaseSigner.androidStore();
            if(!ks.isKeyEntry(MirrorRecipe.ALIAS)||!MirrorRecipe.CERT.equals(LocalApk.fingerprint(ks.getCertificate(MirrorRecipe.ALIAS))))
                throw new GeneralSecurityException("Clé d’origine My Auto / My Mirror requise");
            KeyImport.prove((PrivateKey)ks.getKey(MirrorRecipe.ALIAS,null),ks.getCertificate(MirrorRecipe.ALIAS));
            return MirrorRecipe.CERT;
        }
        if(fixed(p)){
            ReleaseSigner.ready(baby);
            return baby?BabyRelease.CERT:ReleaseSigner.CERT;
        }
        KeyStore ks=ReleaseSigner.androidStore();
        String a=alias(p);
        X509Certificate cert=(X509Certificate)ks.getCertificate(a);
        if(cert==null||!ProjectKey.subject(p).equals(cert.getSubjectX500Principal()))throw new GeneralSecurityException();
        KeyImport.prove((PrivateKey)ks.getKey(a,null),cert);
        return LocalApk.fingerprint(cert);
    }
    static void sign(String p,File in,File out)throws Exception{
        String fp=ready(p);
        ReleaseSigner.signAs(ReleaseSigner.androidStore(),null,alias(p),in,out);
        ReleaseSigner.verifyAs(out,fp);
    }
    static synchronized String unlock(Context c,String p,char[] pass,boolean create)throws Exception{
        KeyStore ks=ReleaseSigner.androidStore();
        String a=alias(p);
        if(ks.containsAlias(a)){ready(p);return "Clé locale déjà vérifiée.";}
        PortableRecipe portable=PortableRecipes.get(p);
        if(portable!=null){
            KnownKeyPolicy.Spec spec=new KnownKeyPolicy.Spec(portable.keyFile,portable.name,portable.alias,portable.cert,true);
            byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);
            KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);
            if(ks.containsAlias(a))throw new GeneralSecurityException("Clé déjà présente");
            ReleaseSigner.store(ks,a,entry);try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}
            return "Clé permanente de "+portable.name+" restaurée et vérifiée.";
        }
        if(MeteoRecipe.selected(p)){MeteoRecipe.requireInstalledCertificate(c);KnownKeyPolicy.Spec spec=KnownKeyPolicy.SPECS[3];byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);if(ks.containsAlias(a))throw new GeneralSecurityException("Clé déjà présente");ReleaseSigner.store(ks,a,entry);try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}return "Clé permanente My Météo restaurée et vérifiée.";}
        if(GptTvRecipe.selected(p)){KnownKeyPolicy.Spec spec=KnownKeyPolicy.SPECS[6];byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);if(ks.containsAlias(a))throw new GeneralSecurityException("Clé déjà présente");ReleaseSigner.store(ks,a,entry);try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}return "Clé permanente My GPT TV restaurée et vérifiée.";}
        if(ChromeRecipe.selected(p)){KnownKeyPolicy.Spec spec=KnownKeyPolicy.SPECS[5];byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);if(ks.containsAlias(a))throw new GeneralSecurityException("Clé déjà présente");ReleaseSigner.store(ks,a,entry);try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}return "Clé permanente My Chrome TV restaurée et vérifiée.";}
        if(OpelRecipe.selected(p)){
            KnownKeyPolicy.Spec spec=KnownKeyPolicy.SPECS[4];
            byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);
            KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);
            if(ks.containsAlias(a))throw new GeneralSecurityException("Clé déjà présente");
            ReleaseSigner.store(ks,a,entry);
            try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}
            return "Nouvelle clé My Opel Plus restaurée et vérifiée.";
        }
        if(AutoRecipe.selected(p)||MirrorRecipe.selected(p)){
            KnownKeyPolicy.Spec spec=KnownKeyPolicy.SPECS[2];
            byte[] sealed=DriveVault.fetch(VaultSync.api(c),spec.filename,DriveVault.KEYS);
            KeyStore.PrivateKeyEntry entry=KnownKeyPolicy.open(sealed,pass,spec);
            ReleaseSigner.store(ks,a,entry);
            try{ready(p);}catch(Exception e){ks.deleteEntry(a);throw e;}
            return "Clé originale My Auto / My Mirror restaurée.";
        }
        if(fixed(p))return VaultSync.restore(c,DriveVault.name(BabyRelease.PROJECT.equals(p)),pass);
        DriveAck.Writer api=VaultSync.api(c);
        String n=ProjectKey.name(p);
        byte[] sealed;
        try{sealed=DriveVault.latest(api,n);}
        catch(DriveVault.Missing missing){
            if(!create)return "Aucune sauvegarde. Création réservée à une application jamais publiée.";
            try{c.getPackageManager().getPackageInfo(a,0);return "Application déjà installée. Création refusée.";}
            catch(PackageManager.NameNotFoundException absent){}
            if(c.getSharedPreferences("project_certs",0).contains(a))return "Certificat déjà enregistré. Restaure la sauvegarde d’origine.";
            byte[] generated=DriveVault.seal(ProjectKey.create(p),pass);
            ProjectKey.open(p,generated,pass);
            VaultSync.send(api,n,generated);
            sealed=DriveVault.latest(api,n);
            if(!MessageDigest.isEqual(generated,sealed))throw new IOException();
        }
        KeyStore.PrivateKeyEntry entry=ProjectKey.open(p,sealed,pass);
        String fp=LocalApk.fingerprint(entry.getCertificate());
        android.content.SharedPreferences prefs=c.getSharedPreferences("project_certs",0);
        if(!fp.equals(prefs.getString(a,fp)))throw new GeneralSecurityException();
        if(ks.containsAlias(a))throw new GeneralSecurityException();
        ReleaseSigner.store(ks,a,entry);
        try{
            if(!fp.equals(ready(p))||!prefs.edit().putString(a,fp).commit())throw new GeneralSecurityException();
        }catch(Exception e){ks.deleteEntry(a);throw e;}
        return "Clé de "+p+" retrouvée et vérifiée. Signature automatique prête.";
    }
}
