package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;
import java.util.concurrent.TimeUnit;
import java.nio.file.*;
import java.util.function.Consumer;
import java.util.zip.*;

final class Workshop {
    static File dir(Context c,String p){return new File(c.getNoBackupFilesDir(),ProjectKey.pkg(p));}
    static File last(Context c,String p){return new File(dir(c,p),"release.apk");}
    static SharedPreferences state(Context c){return c.getSharedPreferences("workshop",0);}
    static void validate(Context c,String p,File apk,long code)throws Exception{
        LocalApk.Info info=LocalApk.inspect(c,apk,false);
        if(!ProjectKey.pkg(p).equals(info.pkg)||info.code!=code)throw new IOException("Moteur · version ou paquet inattendu");
        try(ZipFile zip=new ZipFile(apk)){
            if(zip.getEntry("classes.dex")==null)throw new IOException("Moteur · DEX absent");
        }
    }
    static String build(Context c,String p,Uri uri,Consumer<String> report)throws Exception{
        File dir=dir(c,p);Files.createDirectories(dir.toPath());
        String cert=ProjectSigning.ready(p);
        report.accept("Lecture des sources · "+p);
        byte[] zip=VaultSync.read(c,uri,4*1024*1024);
        String hash=DriveMailbox.sha256(zip);
        SharedPreferences prefs=state(c);
        long prev=Math.max(prefs.getLong(p+".code",0),DrivePullJob.settings(c).getLong("last_release_code:"+p,0));
        if(last(c,p).isFile()){
            ReleaseSigner.verifyAs(last(c,p),cert);
            LocalApk.Info old=LocalApk.inspect(c,last(c,p),false);
            if(!ProjectKey.pkg(p).equals(old.pkg))throw new IOException();
            prev=Math.max(prev,old.code);
            if(hash.equals(prefs.getString(p+".source",""))&&LocalRelease.digest(last(c,p)).equals(prefs.getString(p+".artifact",""))){
                report.accept("Sources identiques · APK vérifié");
                return archive(c,p,report);
            }
        }
        long code=Math.max(prev+1,System.currentTimeMillis()/1000);
        if(code>2100000000L)throw new IOException("Moteur · numéro de version invalide");
        if(c.getCacheDir().getUsableSpace()<2300000000L)return "Prévoir au moins 2,3 Go libres.";
        ToolStore.ensure(c,report,ToolPacks.ANDROID);
        File tmp=new File(dir,"building.apk"),aligned=new File(dir,"align.apk"),signed=new File(dir,"pending.apk");
        Files.deleteIfExists(tmp.toPath());Files.deleteIfExists(signed.toPath());
        try(InputStream asset=ToolStore.open(c,ToolPacks.JAVA);InputStream sdk=ToolStore.open(c,ToolPacks.SDK);
            InputStream agp=ToolStore.open(c,ToolPacks.AGP);InputStream recipe=c.getAssets().open("atelier-agp.gradle")){
            OfflineProject source=new OfflineProject(p,code,zip,null,sdk,tmp.toPath());
            source.plugin=agp;source.recipe=recipe;source.progress=report;
            source.timing=(phase,ms)->BuildConsole.duration(c.getSharedPreferences("local_agp",0),"local",phase,ms);
            Path nativeDir=Paths.get(c.getApplicationInfo().nativeLibraryDir);
            EmbeddedGradle.build(asset,nativeDir,c.getCacheDir().toPath(),null,source);
            validate(c,p,tmp,code);
            report.accept("Alignement et signature · "+p);
            Process proc=new ProcessBuilder(nativeDir.resolve("libzipalign.so").toString(),"-P","16","-f","4",tmp.getPath(),aligned.getPath())
                .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            try{if(!proc.waitFor(90,TimeUnit.SECONDS)||proc.exitValue()!=0)throw new IOException("Moteur · alignement impossible");}
            finally{if(proc.isAlive())proc.destroyForcibly();}
            ProjectSigning.sign(p,aligned,signed);validate(c,p,signed,code);
            String digest=LocalRelease.digest(signed);
            if(Thread.interrupted())throw new InterruptedException();
            Files.write(new File(dir,"source.tmp").toPath(),zip);
            ReleaseCheckpoint.commit(dir.toPath(),"source.tmp",hash+".zip");
            ReleaseCheckpoint.commit(dir.toPath(),"pending.apk","release.apk");
            prefs.edit().putString("last",p).putLong(p+".code",code).putString(p+".source",hash).putString(p+".artifact",digest).commit();
        }finally{tmp.delete();aligned.delete();signed.delete();}
        return archive(c,p,report);
    }
    static void upload(Context c,DriveAck.Writer api,String name,byte[] content)throws Exception{
        SharedPreferences prefs=state(c);
        String slot="file-"+name;
        String id=prefs.getString(slot,"");
        if(id.isEmpty()){
            id=api.allocate();if(!prefs.edit().putString(slot,id).commit())throw new IOException();
        }
        DriveRelease.publish(api,id,name,content);
    }
    static String archive(Context c,String p,Consumer<String> report){
        try{
            SharedPreferences prefs=state(c);
            File apk=last(c,p);
            ReleaseSigner.verifyAs(apk,ProjectSigning.ready(p));
            long code=prefs.getLong(p+".code",0);
            validate(c,p,apk,code);
            String sha=prefs.getString(p+".source","");
            if(!LocalRelease.digest(apk).equals(prefs.getString(p+".artifact","")))throw new IOException();
            byte[] zip=Files.readAllBytes(new File(dir(c,p),sha+".zip").toPath());
            if(!DriveMailbox.sha256(zip).equals(sha))throw new IOException();
            report.accept("Drive · sources puis APK");
            DriveAck.Writer api=VaultSync.api(c);
            String base="Projet-"+p+"-"+code;
            upload(c,api,base+".zip",zip);
            upload(c,api,base+".apk",Files.readAllBytes(apk.toPath()));
            return p+" · APK signé et sources vérifiés sur Drive · "+code;
        }catch(Exception e){return p+" · sauvegarde Drive non confirmée · utilise Synchroniser";}
    }
    static String export(Context c,String p,Uri target)throws Exception{
        File apk=last(c,p);ReleaseSigner.verifyAs(apk,ProjectSigning.ready(p));
        validate(c,p,apk,state(c).getLong(p+".code",0));
        try(OutputStream out=c.getContentResolver().openOutputStream(target,"wt")){Files.copy(apk.toPath(),out);}
        try(InputStream in=c.getContentResolver().openInputStream(target)){
            if(!LocalRelease.digest(apk).equals(BabySources.hash(in)))throw new IOException();
        }
        return "APK signé et vérifié · "+p;
    }
}
