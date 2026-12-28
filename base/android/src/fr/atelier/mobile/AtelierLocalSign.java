package fr.atelier.mobile;

import android.content.Context;
import android.content.pm.PackageManager;
import java.io.*;
import java.util.concurrent.TimeUnit;
import com.android.apksig.ApkVerifier;

final class AtelierLocalSign {
    private static long installed(Context c) throws Exception {
        android.content.pm.PackageInfo p=c.getPackageManager().getPackageInfo(
                AtelierRecipe.PKG, PackageManager.GET_SIGNING_CERTIFICATES);
        android.content.pm.Signature[] signatures=p.signingInfo.getApkContentsSigners();
        if(signatures.length!=1 || !AtelierRecipe.CERT.equalsIgnoreCase(
                AtelierRecipe.hash(signatures[0].toByteArray())))
            throw new SecurityException("Certificat installé inattendu.");
        return p.getLongVersionCode();
    }
    private static void aligned(Context c,File f) throws Exception {
        File tool=new File(c.getApplicationInfo().nativeLibraryDir,"libzipalign.so");
        Process p=new ProcessBuilder(tool.toString(),"-c","-P","16","4",f.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
        try {
            if(!p.waitFor(90,TimeUnit.SECONDS)||p.exitValue()!=0)
                throw new IOException("APK non aligné. Utiliser une sortie Release alignée.");
        } finally { if(p.isAlive())p.destroyForcibly(); }
    }
    static String sign(Context c,File input,File out,String expected,long code)throws Exception {
        if(!input.isFile()||input.length()>PendingApkStore.MAX||out.exists())
            throw new IOException("Fichier absent, supérieur à 48 Mio ou destination occupée.");
        String sha=PendingApkStore.hash(input.toPath());
        LocalReleasePolicy.check(AtelierRecipe.PKG,installed(c),code,AtelierRecipe.version(code),expected,sha);
        LocalApk.Info src=LocalApk.inspect(c,input,false);
        if(src.code!=code)throw new IOException("Code de version différent de celui confirmé.");
        LocalReleasePolicy.check(src.pkg,installed(c),src.code,src.version,expected,sha);
        if(new ApkVerifier.Builder(input).build().verify().isVerified())
            throw new IOException("APK déjà signé. Aucune nouvelle signature.");
        aligned(c,input);
        ReleaseSigner.ready();
        ReleaseSigner.sign(input,out,false);
        LocalApk.Info signed=LocalApk.inspect(c,out,true);
        if(!AtelierRecipe.CERT.equalsIgnoreCase(signed.cert)||signed.code!=code||
                !src.pkg.equals(signed.pkg)||!src.version.equals(signed.version)||code<=installed(c))
            throw new SecurityException("Mise à jour incompatible.");
        aligned(c,out);
        return "APK Atelier "+signed.version+" signé et vérifié. Enregistre-le avant de quitter.\nSHA-256 du fichier signé\n"+PendingApkStore.hash(out.toPath());
    }
}
