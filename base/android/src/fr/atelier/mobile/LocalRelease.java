package fr.atelier.mobile;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.concurrent.TimeUnit;
import java.nio.file.Files;

final class LocalRelease {
    static File dir(Context c){return new File(c.getNoBackupFilesDir(),"baby-release");}
    static File last(Context c){return new File(dir(c),"My-Babyphone.apk");}
    static LocalApk.Info verify(Context c,File f)throws Exception{
        LocalApk.Info i=LocalApk.inspect(c,f,true);
        if(!BabyRelease.CERT.equals(i.cert)||!BabyRelease.PKG.equals(i.pkg)||
            !BabySources.version(i.code).equals(i.version)||i.code<83||i.code<BabyRelease.installedCode(c))
            throw new IOException("Moteur · version ou certificat incompatible");
        return i;
    }
    static String digest(File f)throws Exception{
        try(InputStream in=new FileInputStream(f)){return BabySources.hash(in);}
    }
    static String export(Context c,Uri target)throws Exception{
        File file=last(c);
        LocalApk.Info info=verify(c,file);
        try(OutputStream out=c.getContentResolver().openOutputStream(target,"wt")){
            if(out==null)throw new IOException();
            Files.copy(file.toPath(),out);
        }
        try(InputStream in=c.getContentResolver().openInputStream(target)){
            if(in==null||!digest(file).equals(BabySources.hash(in)))throw new IOException("Copie non vérifiée");
        }
        return "My Babyphone "+info.version+" · copie vérifiée. Ouvre le fichier APK dans Fichiers pour installer la mise à jour.";
    }
    static void sign(Context c,File apk,int code,String key)throws Exception{
        File dir=dir(c);
        Files.createDirectories(dir.toPath());
        File aligned=new File(dir,"aligned.apk"),signed=new File(dir,"pending.apk");
        Files.deleteIfExists(signed.toPath());
        try{
            Process p=new ProcessBuilder(new File(c.getApplicationInfo().nativeLibraryDir,"libzipalign.so").getPath(),
                "-P","16","-f","4",apk.getPath(),aligned.getPath()).redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            try{if(!p.waitFor(90,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException("Moteur · alignement impossible");}
            finally{if(p.isAlive())p.destroyForcibly();}
            ReleaseSigner.sign(aligned,signed,true);
            if(verify(c,signed).code!=code||BabyRelease.installedCode(c)>=code)throw new IOException("Moteur · version dépassée");
            String hash=digest(signed);
            if(Thread.interrupted())throw new InterruptedException();
            ReleaseCheckpoint.commit(dir.toPath(),"pending.apk",last(c).getName());
            c.getSharedPreferences("baby_local",0).edit().putString("source",key).putString("apk",hash).putInt("code",code).commit();
        }finally{aligned.delete();signed.delete();}
    }
}
