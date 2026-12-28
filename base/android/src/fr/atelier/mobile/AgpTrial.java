package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Application-scoped local trial, independent of the Drive queue. */
final class AgpTrial {
    private static final ExecutorService work=Executors.newSingleThreadExecutor();
    private static volatile boolean running,stopping;
    private static volatile Thread current;
    private static long start,step;
    private static String phase;
    static boolean active(){return running||OpelTrial.active();}
    private static SharedPreferences state(Context c){return c.getSharedPreferences("local_agp",0);}
    static synchronized String label(Context c){
        if(!running){
            SharedPreferences p=state(c);
            if(p.getBoolean("unfinished",false))return "Compilation interrompue · dernière étape connue : "+p.getString("last","démarrage");
            return p.getString("last","Aucune compilation locale enregistrée.");
        }
        long now=SystemClock.elapsedRealtime();
        return (stopping?"Arrêt demandé":phase)+" · "+duration(now-start)+"\nDernier changement il y a "+duration(now-step);
    }
    private static String duration(long ms){return (ms/60000)+" min "+((ms/1000)%60)+" s";}
    static synchronized void cancel(){
        if(!running)return;
        stopping=true;
        if(current!=null)current.interrupt();
    }
    private static synchronized void progress(Context c,String message){
        if(!running||stopping)return;
        phase=message;step=SystemClock.elapsedRealtime();
        state(c).edit().putString("last",message).apply();
        BuildConsole.stage(state(c),"local",message);
    }
    static void begin(Context activity){begin(activity,null);}
    static void begin(Context activity,android.net.Uri pack){begin(activity,pack,false);}
    static void begin(Context activity,android.net.Uri pack,boolean drive){begin(activity,pack,drive,false);}
    static void begin(Context activity,android.net.Uri pack,boolean drive,boolean release){begin(activity,pack,drive,release,null);}
    static synchronized void begin(Context activity,android.net.Uri pack,boolean drive,boolean release,String project){beginInternal(activity,pack,drive,release,project,false);}
    static synchronized void beginCandidate(Context activity){beginInternal(activity,null,false,false,null,true);}
    static synchronized void beginCandidateTv(Context activity){beginInternal(activity,null,false,false,"candidate-tv",true);}
    static synchronized void beginCandidateMeteo(Context activity){beginInternal(activity,null,false,false,"candidate-meteo",true);}
    static synchronized void beginCandidateSelf(Context activity){beginInternal(activity,null,false,false,"candidate-self",true);}
    static synchronized void beginCandidateBaby(Context activity){beginInternal(activity,null,false,false,"candidate-baby",true);}
    static synchronized void beginCandidateVehicles(Context activity){beginInternal(activity,null,false,false,"candidate-vehicles",true);}
    private static synchronized void beginInternal(Context activity,android.net.Uri pack,boolean drive,boolean release,String project,boolean candidate){
        if(running||OpelTrial.active()||(candidate&&NextEngineStore.importRunning()))return;
        Context c=activity.getApplicationContext();
        running=true;stopping=false;start=step=SystemClock.elapsedRealtime();
        phase=candidate?"Préparation de l’essai candidat":release?"Préparation de la mise à jour":"Préparation du module Android";
        state(c).edit().putBoolean("unfinished",true).putString("last",phase).apply();
        BuildConsole.localBegin(state(c));BuildConsole.stage(state(c),"local",phase);
        work.execute(()->{
            String outcome="Compilation interrompue";
            try{
                synchronized(AgpTrial.class){
                    current=Thread.currentThread();
                    if(stopping)throw new InterruptedException();
                }
                if(candidate)outcome="candidate-tv".equals(project)?CandidatePilot.qualifyTv(c,label->progress(c,label)):"candidate-meteo".equals(project)?CandidatePilot.qualifyMeteo(c,label->progress(c,label)):"candidate-vehicles".equals(project)?CandidatePilot.qualifyVehicles(c,label->progress(c,label)):"candidate-baby".equals(project)?CandidatePilot.qualifyFast(c,"baby",label->progress(c,label)):"candidate-self".equals(project)?CandidatePilot.qualifyFast(c,"self",label->progress(c,label)):CandidatePilot.run(c,label->progress(c,label));
                else if(project!=null)outcome=Workshop.build(c,project,pack,label->progress(c,label));
                else outcome=run(c,pack,drive,release);
            }catch(InterruptedException e){outcome="Compilation annulée";}
            catch(DriveMailbox.Blocked e){outcome=DriveFeedback.describe(e.code);}
            catch(Exception e){
                String msg=e.getMessage();
                outcome=msg!=null&&msg.matches("Moteur · [A-Za-z0-9éèôâêà ·-]{1,160}")?msg:"Échec AGP";
            }finally{
                synchronized(AgpTrial.class){
                    Thread.interrupted();
                    if(stopping)outcome="Compilation annulée";
                    String result=outcome+" · "+duration(SystemClock.elapsedRealtime()-start)+"\nDernière étape · "+phase;
                    state(c).edit().putString("last",result).putBoolean("unfinished",false).commit();
                    BuildConsole.localEnd(state(c));
                    current=null;running=false;stopping=false;
                }
            }
        });
    }
    private static String done(Context c,String status){
        if(!c.getSharedPreferences("native_settings_v2",0).getBoolean("apk_sync",true))return status;
        progress(c,"Sauvegarde de l’APK sur Drive");
        try{return status+" · "+VaultSync.archive(c);}
        catch(Exception e){return status+" · Drive non confirmé · utilise Synchroniser le dernier APK";}
    }
    private static String run(Context c,android.net.Uri pack,boolean drive,boolean release)throws Exception{
        boolean baby=drive||pack!=null;
        File parent=c.getCacheDir();
        if(release){
            progress(c,"Contrôle de la clé et de la version installée");
            try{ReleaseSigner.ready(true);}
            catch(Exception e){return "APK → Tester ou importer la clé My Babyphone → Importer";}
            try{BabyRelease.installedCode(c);}
            catch(Exception e){return "Certificat installé incompatible · installation conservée";}
        }
        byte[] downloaded=null;
        SourceReference sourceRef=release?SourceReferences.get(BabyRelease.PROJECT):null;
        if(drive){
            progress(c,"Connexion à Relais-OPPO");
            String name=c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");
            if(name.isEmpty())return "Choisis et vérifie ton compte Google dans Connexion Google Drive.";
            DriveAck.Writer api=new DriveGoogleAuth(c).workerClient(new android.accounts.Account(name,"com.google"));
            downloaded=sourceRef==null?BabyDownload.read(new File(parent,"baby044.part"),api,label->progress(c,label)):DriveRelease.referenceSource(api,sourceRef.sourceId,sourceRef.sha,SourceReferences.archiveLimit(BabyRelease.PROJECT));
            progress(c,"ZIP vérifié · préparation My Babyphone");
        }
        ToolStore.ensure(c,label->progress(c,label),ToolPacks.ANDROID);
        File apk=File.createTempFile("agp-", ".apk",parent);
        java.nio.file.Files.delete(apk.toPath());
        try(InputStream fixture=drive?new ByteArrayInputStream(downloaded):baby?c.getContentResolver().openInputStream(pack):c.getAssets().open("agp-demo.zip");
            InputStream sdk=ToolStore.open(c,ToolPacks.SDK);
            InputStream engine=ToolStore.open(c,ToolPacks.JAVA);
            InputStream plugin=ToolStore.open(c,ToolPacks.AGP);
            InputStream recipe=c.getAssets().open(baby?"babyphone.gradle":"atelier-agp.gradle")){
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            byte[] buffer=new byte[4096];
            for(int n;!drive&&(n=fixture.read(buffer))!=-1;){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                if(data.size()+n>24*1024*1024)throw new IOException("Moteur · archive trop grande");
                data.write(buffer,0,n);
            }
            byte[] bytes=drive?downloaded:data.toByteArray();
            int code=0;
            String key="";
            if(release){
                progress(c,"Contrôle des sources et du dernier APK");
                if(drive&&sourceRef==null)OfflineProject.verifyBaby(bytes);
                if(!SourceReferences.matches(BabyRelease.PROJECT,DriveMailbox.sha256(bytes)))return "ZIP refusé · utilise les sources synchronisées";
                try{key="recipe1-"+BabySources.validate(bytes,c.getAssets().open("baby-files.txt"));}
                catch(Exception e){return "ZIP refusé · conserve les bibliothèques, le manifeste et les ressources du projet de référence";}
                SharedPreferences history=c.getSharedPreferences("baby_local",0);
                File last=LocalRelease.last(c);
                long installed=BabyRelease.installedCode(c);
                long saved=Math.max(SourceReferences.floor(BabyRelease.PROJECT),Math.max(history.getInt("code",0),DrivePullJob.settings(c).getLong("last_release_code:"+BabyRelease.PROJECT,0)));
                if(last.isFile()){
                    try{
                        LocalApk.Info old=LocalRelease.verify(c,last);
                        saved=Math.max(saved,old.code);
                        if(old.code>=SourceReferences.floor(BabyRelease.PROJECT)&&key.equals(history.getString("source",""))&&LocalRelease.digest(last).equals(history.getString("apk","")))
                            {
                                try{VaultSync.remember(c,bytes,key);}catch(Exception unavailable){}
                                return done(c,"Sources inchangées · APK "+old.version+" signé et revérifié");
                            }
                    }catch(Exception ignored){}
                }
                code=BabySources.next(installed,saved);
            }
            if(parent.getUsableSpace()<2L*1024*1024*1024)return "Espace insuffisant · prévoir 2 Go libres";
            OfflineProject source=new OfflineProject("agptest",1,bytes,null,sdk,apk.toPath());
            source.localVersion=code;
            source.babyTrial=baby;source.plugin=plugin;source.recipe=recipe;
            source.progress=label->progress(c,label);
            source.timing=(phaseKey,ms)->BuildConsole.duration(state(c),"local",phaseKey,ms);
            String mode=EmbeddedGradle.build(engine,new File(c.getApplicationInfo().nativeLibraryDir).toPath(),parent.toPath(),null,source);
            progress(c,"Vérification du paquet");
            LocalApk.Info info=LocalApk.inspect(c,apk,false);
            if(release){
                if(!BabyRelease.PKG.equals(info.pkg)||info.code!=code||!BabySources.version(code).equals(info.version))return "Paquet inattendu";
                progress(c,"Signature et vérification de My Babyphone");
                try{LocalRelease.sign(c,apk,code,key);}
                catch(InterruptedException e){throw e;}
                catch(Exception e){return "Échec de signature ou de contrôle · vérifie la clé et la version installée";}
                try{VaultSync.remember(c,bytes,key);}catch(Exception unavailable){}
                return done(c,"My Babyphone "+info.version+" signé et vérifié");
            }
            if(baby)return "fr.mybabyphone.app".equals(info.pkg)&&info.code==82?
                    "My Babyphone 0.9.44 · APK non signé et WebRTC contrôlés. Aucun envoi.":"Paquet inattendu";
            if(!OfflineProject.pkg("agptest").equals(info.pkg)||info.code!=1)return "Paquet inattendu";
            return mode+" · APK local non signé contrôlé. Aucun envoi.";
        }finally{apk.delete();}
    }
}
