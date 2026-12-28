package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import java.text.SimpleDateFormat;
import java.util.*;

final class ReleaseWorker {
    private final Context context;
    private final DriveQueue queue;
    private final SharedPreferences prefs;
    private final DriveAck.Writer api;
    private final String project,sha,grant,certificate;
    private final boolean durable,localOnly;
    private final SQLiteDatabase db;
    private final boolean baby;
    private String stage="interruption", ticketId="";
    private void timing(String phase,long ms){
        if(!ticketId.isEmpty()&&StageTiming.valid(phase,ms)){prefs.edit().putLong(StageTiming.key(ticketId,phase),ms).apply();BuildConsole.duration(prefs,ticketId,phase,ms);}
    }
    private void elapsed(String phase,long start){timing(phase,StageTiming.elapsed(start));}
    private void resetAttemptTiming(){
        SharedPreferences.Editor edit=prefs.edit();for(String phase:StageTiming.ATTEMPT)edit.remove(StageTiming.key(ticketId,phase));edit.apply();
    }
    private void checkpoint(String phase)throws InterruptedException{
        authorized();
        prefs.edit().putString("build_checkpoint",phase).putString("build_ticket",ticketId)
            .putInt("build_attempt",prefs.getInt("attempt:"+ticketId,0)).putString("phase:"+ticketId,phase).putLong("phase_at:"+ticketId,System.currentTimeMillis()/1000)
            .remove("error:"+ticketId).commit();
        BuildConsole.checkpoint(prefs,ticketId,phase);
    }
    ReleaseWorker(Context c,DriveQueue q,DriveAck.Writer writer,String project,String sha){this(c,q,writer,project,sha,"");}
    ReleaseWorker(Context c,DriveQueue q,DriveAck.Writer writer,String project,String sha,String certificate){
        context=c;queue=q;prefs=DrivePullJob.settings(c);api=writer;
        this.project=project;this.sha=sha;db=q.getWritableDatabase();
        this.certificate=certificate;durable=!certificate.isEmpty();localOnly=api==null;
        if(localOnly&&!durable)throw new IllegalArgumentException("Autorisation permanente requise");
        if(PortableRecipes.selected(project)&&(!durable||!SourceReferences.matches(project,sha)||!PortableRecipes.get(project).cert.equals(certificate)))throw new IllegalArgumentException("Recette Java : référence et autorisation permanente requises");
        if(MeteoRecipe.selected(project)&&(!durable||!SourceReferences.matches(project,sha)||!MeteoRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Recette My Météo : référence et autorisation permanente requises");
        if(GptTvRecipe.selected(project)&&(!durable||!SourceReferences.matches(project,sha)||!GptTvRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Recette My GPT TV : référence et autorisation permanente requises");
        if(ChromeRecipe.selected(project)&&(!durable||!SourceReferences.matches(project,sha)||!ChromeRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Recette My Chrome TV : référence et autorisation permanente requises");
        if(AutoRecipe.selected(project)&&(!durable||!AutoRecipe.SOURCE.equals(sha)||!AutoRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Recette My Auto : référence et autorisation permanente requises");
        if(MirrorRecipe.selected(project)&&(!durable||!SourceReferences.matches(project,sha)))throw new IllegalArgumentException("Recette My Mirror : référence et autorisation permanente requises");
        if(OpelRecipe.selected(project)&&(!durable||!SourceReferences.matches(project,sha)||!OpelRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Opel : référence et autorisation nouvelle signature requises");
        if(AtelierRecipe.selected(project)&&(!durable||!AtelierRecipe.CERT.equals(certificate)))throw new IllegalArgumentException("Atelier : autorisation permanente et clé originale requises");
        if(durable&&!SourceReferences.matches(project,sha))throw new IllegalArgumentException("Référence de sources différente");
        baby=durable?BabyRelease.PROJECT.equals(project):BabyRelease.selected(project,sha);
        grant=prefs.getString("release_grant","");
    }
    private boolean stillAuthorized(){
        if(Thread.currentThread().isInterrupted()||!prefs.getBoolean("active",false)||!prefs.getBoolean("ack_consent",false))return false;
        if(durable)return ProjectGrant.allowed(context,project,certificate);
        return !(BabyRelease.PROJECT.equals(project)&&(!baby||!grant.equals(prefs.getString("baby_grant",""))))
            &&!grant.isEmpty()&&grant.equals(prefs.getString("release_grant",""))
            &&project.equals(prefs.getString("project",""))&&sha.equals(prefs.getString("sha",""));
    }
    private void authorized()throws InterruptedException{if(!stillAuthorized())throw new InterruptedException();}
    private String checkedCertificate()throws Exception{
        authorized();
        String actual=ProjectSigning.ready(project);
        if(durable&&!certificate.equals(actual))throw new java.security.GeneralSecurityException("Certificat enregistré différent");
        return actual;
    }
    private String versionSlot(DriveTicket t){return "release_code:"+t.id;}
    private long releaseCode(DriveTicket t)throws IOException{
        if(!durable)return baby?BabyRelease.CODE:t.issued;
        long code=prefs.getLong(versionSlot(t),0);if(code<1||code>2100000000L)throw new IOException("Version non réservée");
        return code;
    }
    private long installedCode()throws Exception{
        if(baby)return BabyRelease.installedCode(context);
        android.content.pm.PackageInfo info;
        try{info=context.getPackageManager().getPackageInfo(PortableRecipes.selected(project)?PortableRecipes.get(project).pkg:MeteoRecipe.selected(project)?MeteoRecipe.PKG:GptTvRecipe.selected(project)?GptTvRecipe.PKG:ChromeRecipe.selected(project)?ChromeRecipe.PKG:AutoRecipe.selected(project)?AutoRecipe.PKG:MirrorRecipe.selected(project)?MirrorRecipe.PKG:OpelRecipe.selected(project)?OpelRecipe.PKG:AtelierRecipe.selected(project)?AtelierRecipe.PKG:OfflineProject.pkg(project),android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);}
        catch(android.content.pm.PackageManager.NameNotFoundException absent){return 0;}
        if(info.signingInfo==null)throw new java.security.GeneralSecurityException();
        android.content.pm.Signature[] certs=info.signingInfo.getApkContentsSigners();
        if(certs.length!=1)throw new java.security.GeneralSecurityException("Certificat de l’application installée différent");
        String installedCert=DriveMailbox.sha256(certs[0].toByteArray());
        if(!certificate.equalsIgnoreCase(installedCert)&&!(OpelRecipe.selected(project)&&OpelRecipe.migrationFingerprint(installedCert))&&!("my-call-protect".equals(project)&&"0F9063BACB5CEA9610182C658EBAD6837C51909918A05D77C47BA74651EF94FF".equalsIgnoreCase(installedCert)))
            throw new java.security.GeneralSecurityException("Certificat de l’application installée différent");
        return info.getLongVersionCode();
    }
    private void reserveVersion(DriveTicket t)throws Exception{
        if(!durable||prefs.contains(versionSlot(t)))return;
        long installed=installedCode(), last=prefs.getLong("last_release_code:"+project,0);
        if(baby)last=Math.max(last,context.getSharedPreferences("baby_local",0).getInt("code",0));
        else last=Math.max(last,Workshop.state(context).getLong(project+".code",0));
        last=Math.max(last,SourceReferences.floor(project));
        long code=baby?BabySources.next(installed,last):PortableRecipes.selected(project)?PortableRecipes.get(project).next(installed,last):MeteoRecipe.selected(project)?MeteoRecipe.next(installed,last):GptTvRecipe.selected(project)?GptTvRecipe.next(installed,last):ChromeRecipe.selected(project)?ChromeRecipe.next(installed,last):AutoRecipe.selected(project)?AutoRecipe.next(installed,last):MirrorRecipe.selected(project)?MirrorRecipe.next(installed,last):OpelRecipe.selected(project)?OpelRecipe.next(installed,last):AtelierRecipe.selected(project)?AtelierRecipe.next(installed,last):Math.max(t.issued,Math.max(installed,last)+1);
        if(code>2100000000L)throw new IOException();
        authorized();
        if(!prefs.edit().putLong(versionSlot(t),code).putLong("last_release_code:"+project,code).commit())throw new IOException();
    }
    private void progress(String message)throws InterruptedException{
        authorized();prefs.edit().putString("status",message).apply();
    }
    private String reserve(String key)throws Exception{
        String id=queue.reserved(key);
        if(id==null){
            authorized();
            id=api.allocate();
            if(!DriveInbox.FILE.matcher(id).matches())throw new IOException();
            queue.reserve(key,id);
        }
        return id;
    }
    private boolean claim(DriveTicket t)throws Exception{
        db.beginTransaction();
        try{
            authorized();
            long now=System.currentTimeMillis()/1000;
            if(t.issued>now||t.expires<=now||!"queued".equals(status(t.id)))return false;
            String job=new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+"-"+UUID.randomUUID().toString().substring(0,8);
            db.execSQL("INSERT INTO engine_jobs VALUES(?,?)",new Object[]{t.id,job});
            db.execSQL("UPDATE jobs SET state='running' WHERE id=?",new Object[]{t.id});
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
    private String status(String id){
        return android.database.DatabaseUtils.stringForQuery(db,"SELECT state FROM jobs WHERE id=?",new String[]{id});
    }
    private void checkPackage(Path apk,DriveTicket t)throws Exception{
        LocalApk.Info info=LocalApk.inspect(context,apk.toFile(),false);
        if(baby){
            if(!durable){BabyRelease.validate(info.pkg,info.code,info.version);return;}
            if(!BabyRelease.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!BabySources.version(info.code).equals(info.version))throw new IOException();
            return;
        }
        if(AtelierRecipe.selected(project)){
            if(!AtelierRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!AtelierRecipe.version(info.code).equals(info.version))throw new IOException();
            return;
        }
        if(OpelRecipe.selected(project)){
            if(!OpelRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!OpelRecipe.version(info.code).equals(info.version))throw new IOException();
            return;
        }
        if(PortableRecipes.selected(project)){PortableRecipe r=PortableRecipes.get(project);if(!r.pkg.equals(info.pkg)||info.code!=releaseCode(t)||!r.version(info.code).equals(info.version))throw new IOException();return;}
        if(MeteoRecipe.selected(project)){if(!MeteoRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!MeteoRecipe.version(info.code).equals(info.version))throw new IOException();return;}
        if(GptTvRecipe.selected(project)){if(!GptTvRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!GptTvRecipe.version(info.code).equals(info.version))throw new IOException();return;}
        if(ChromeRecipe.selected(project)){if(!ChromeRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!ChromeRecipe.version(info.code).equals(info.version))throw new IOException();return;}
        if(AutoRecipe.selected(project)){
            if(!AutoRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!AutoRecipe.version(info.code).equals(info.version))throw new IOException();return;
        }
        if(MirrorRecipe.selected(project)){
            if(!MirrorRecipe.PKG.equals(info.pkg)||info.code!=releaseCode(t)||!MirrorRecipe.version(info.code).equals(info.version))throw new IOException();
            return;
        }
        if(!OfflineProject.pkg(project).equals(info.pkg)||info.code!=releaseCode(t))throw new IOException();
    }
    private int trialWorkers(){
        if(!"agptest".equals(project)||baby)return 1;
        try{
            android.app.ActivityManager am=context.getSystemService(android.app.ActivityManager.class);
            android.os.PowerManager pm=context.getSystemService(android.os.PowerManager.class);
            if(am==null||pm==null||android.os.Build.VERSION.SDK_INT<29)return 1;
            android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            int thermal=pm.getCurrentThermalStatus();
            if(!prefs.contains("worker_mem_before:"+ticketId))prefs.edit().putLong("worker_mem_before:"+ticketId,info.availMem/(1024*1024)).putInt("worker_thermal_before:"+ticketId,thermal).apply();
            return WorkerTrial.choose(project,info.lowMemory,info.totalMem,info.availMem,thermal);
        }catch(RuntimeException unavailable){return 1;}
    }
    private boolean guardHeap(){
        try{
            if(!stillAuthorized())return false;
            if(BuildControl.stopped(ticketId)){prefs.edit().putBoolean("worker_user_stop:"+ticketId,true).apply();return false;}
            android.app.ActivityManager am=context.getSystemService(android.app.ActivityManager.class);
            android.os.PowerManager pm=context.getSystemService(android.os.PowerManager.class);
            if(am==null||pm==null||android.os.Build.VERSION.SDK_INT<29)return false;
            android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(info);
            int thermal=pm.getCurrentThermalStatus();long mem=info.availMem/(1024*1024);
            SharedPreferences.Editor e=prefs.edit();boolean changed=false;
            if(thermal>prefs.getInt("worker_thermal_peak:"+ticketId,-1)){e.putInt("worker_thermal_peak:"+ticketId,thermal);changed=true;}
            if(mem<prefs.getLong("worker_mem_min:"+ticketId,Long.MAX_VALUE)){e.putLong("worker_mem_min:"+ticketId,mem);changed=true;}
            boolean safe=HeapPolicy.canContinue(info.lowMemory,info.availMem,thermal);
            if(!safe){e.putBoolean("worker_guard_stop:"+ticketId,true);changed=true;}
            if(changed)e.apply();
            return safe;
        }catch(RuntimeException unavailable){prefs.edit().putBoolean("worker_guard_stop:"+ticketId,true).apply();return false;}
    }
    private void compile(DriveTicket t,byte[] zip,Path dir)throws Exception{
        android.app.ActivityManager am=context.getSystemService(android.app.ActivityManager.class);
        android.os.PowerManager pm=context.getSystemService(android.os.PowerManager.class);
        if(am==null||pm==null||android.os.Build.VERSION.SDK_INT<29)throw new IOException("Moteur · mémoire non vérifiable");
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(info);
        int thermal=pm.getCurrentThermalStatus();
        prefs.edit().putLong("worker_mem_before:"+ticketId,info.availMem/(1024*1024)).putInt("worker_thermal_before:"+ticketId,thermal).commit();
        if(!HeapPolicy.canStart(info.lowMemory,info.availMem,thermal))throw new IOException("Moteur · mémoire insuffisante pour JVM 2 Go");
        EngineSelector.Decision choice=EngineSelector.choose(context,project,sha);
        prefs.edit().putString("engine_choice:"+ticketId,choice.engine).putString("engine_choice_reason:"+ticketId,choice.reason).apply();
        BuildConsole.stage(prefs,ticketId,"Moteur "+choice.engine+" · "+choice.reason);
        if(EngineSelectorPolicy.NEW.equals(choice.engine)){
            long candidateStart=StageTiming.now();
            try{authorized();if(!guardHeap())throw new InterruptedException();Path output=dir.resolve("building.apk");String version=OpelRecipe.selected(project)?OpelRecipe.version(releaseCode(t)):ChromeRecipe.selected(project)?ChromeRecipe.version(releaseCode(t)):GptTvRecipe.selected(project)?GptTvRecipe.version(releaseCode(t)):MeteoRecipe.selected(project)?MeteoRecipe.version(releaseCode(t)):AutoRecipe.selected(project)?AutoRecipe.version(releaseCode(t)):MirrorRecipe.version(releaseCode(t));
                stage="compilation";CandidatePilot.productionBuild(context,project,sha,zip,releaseCode(t),version,output,label->{if(stillAuthorized()){prefs.edit().putString("status",label+" · "+project).apply();BuildConsole.stage(prefs,ticketId,label);}},this::guardHeap);authorized();checkPackage(output,t);ReleaseCheckpoint.commit(dir,"building.apk","ready.apk");EngineSelector.record(context,project,sha,EngineSelectorPolicy.NEW,StageTiming.elapsed(candidateStart));prefs.edit().putString("last_engine","Gradle 9.9.4 · AGP 9.5.3 · Release").apply();return;
            }catch(Exception failed){if(Thread.currentThread().isInterrupted()||failed instanceof InterruptedException||BuildControl.stopped(ticketId)||!stillAuthorized()||prefs.getBoolean("worker_guard_stop:"+ticketId,false)||prefs.getBoolean("worker_user_stop:"+ticketId,false))throw failed;
                String category=BuildFailure.category(failed,false);if(!"integrite_moteur".equals(category))EngineSelector.block(context,project,sha);if(!EngineSelectorPolicy.fallbackAllowed(category)||!guardHeap())throw failed;
                Files.deleteIfExists(dir.resolve("building.apk"));resetAttemptTiming();prefs.edit().putString("engine_choice:"+ticketId,EngineSelectorPolicy.OLD).putString("engine_choice_reason:"+ticketId,"Retour au moteur historique après incompatibilité candidat").apply();BuildConsole.stage(prefs,ticketId,"Moteur 8.13 · secours après incompatibilité candidat");
            }
        }
        long legacyStart=StageTiming.now();
        int workers=trialWorkers();
        if("agptest".equals(project))prefs.edit().putInt("worker_requested:"+ticketId,workers).apply();
        while(true){
            try{compileOnce(t,zip,dir,workers);EngineSelector.record(context,project,sha,EngineSelectorPolicy.OLD,StageTiming.elapsed(legacyStart));return;}
            catch(Exception failed){
                if(BuildControl.stopped(ticketId)||prefs.getBoolean("worker_user_stop:"+ticketId,false)){prefs.edit().putBoolean("worker_user_stop:"+ticketId,true).apply();throw failed;}
                if(prefs.getBoolean("worker_guard_stop:"+ticketId,false)||workers<=1||!WorkerTrial.fallback(failed,Thread.currentThread().isInterrupted()))throw failed;
                authorized();
                Files.deleteIfExists(dir.resolve("building.apk"));
                resetAttemptTiming();
                workers=1;
                BuildConsole.stage(prefs,ticketId,workers==2?"Essai quatre workers interrompu · retour à deux workers":"Essai parallèle interrompu · retour à un worker");
                prefs.edit().putBoolean("worker_fallback:"+ticketId,true).apply();
            }
        }
    }
    private void compileOnce(DriveTicket t,byte[] zip,Path dir,int workers)throws Exception{
        Path candidate=dir.resolve("building.apk");
        Path tools=Paths.get(context.getApplicationInfo().nativeLibraryDir);
        stage="compilation";
        progress("Compilation Release · "+project);
        try(InputStream asset=ToolStore.open(context,ToolPacks.JAVA);
            InputStream platform=ToolStore.open(context,ToolPacks.SDK);
            InputStream plugin=ToolStore.open(context,ToolPacks.AGP);
            InputStream recipe=context.getAssets().open(baby?"babyphone.gradle":PortableRecipes.selected(project)?"portable-java.gradle":MeteoRecipe.selected(project)?"meteo.gradle":GptTvRecipe.selected(project)?"gpt-tv.gradle":ChromeRecipe.selected(project)?"chrome.gradle":AutoRecipe.selected(project)?"auto.gradle":MirrorRecipe.selected(project)?"mirror.gradle":OpelRecipe.selected(project)?"opel-release.gradle":AtelierRecipe.selected(project)?"atelier-self.gradle":"atelier-agp.gradle");
            InputStream script=context.getAssets().open("offline.gradle");
            InputStream dexScript=context.getAssets().open("dex-cache.gradle")){
            OfflineProject source=new OfflineProject(project,releaseCode(t),zip,script,platform,candidate);
            if(durable&&baby)source.localVersion=(int)releaseCode(t);
            if(AutoRecipe.selected(project)||MirrorRecipe.selected(project))source.mirrorAssets=context.getAssets()::open;
            if(OpelRecipe.selected(project))source.opelReleaseAssets=name->context.getAssets().open("opel-test/"+name);
            if(AtelierRecipe.selected(project)){source.selfCertificate=ReleaseSigner.androidStore().getCertificate("atelier-mobile");source.selfInstalled=installedCode();source.selfLock=context.getAssets().open("atelier-self.lock");source.selfDependencyCache=context.getFilesDir().toPath().resolve("atelier-self-deps-v1");}
            source.babyTrial=baby;source.plugin=plugin;source.recipe=recipe;source.workers=workers;
            // Mirror retains its separately verified preconversion recipe. All other AGP recipes share compatible external DEX outputs.
            if(!AutoRecipe.selected(project)&&!MirrorRecipe.selected(project)){
                source.dexCacheDir=context.getFilesDir().toPath().resolve("dex-dependency-cache-v1");
                source.dexCacheScript=dexScript;
                Path seed=DexSeed.path(source.dexCacheDir);
                if(DexSeed.ready(seed,DexSeed.ATELIER_SHA))source.dexSeedPath=seed;
                else if(AtelierRecipe.selected(project))throw new IOException("Atelier · cache DEX vérifié absent");
            }
            source.taskBase=context.getNoBackupFilesDir().toPath();
            source.workerGuard=this::guardHeap;source.taskCacheAllowed=AtelierProjectSettings.taskCache(context,project)&&TaskCachePolicy.releaseAllowed(project,prefs.getBoolean("worker_fallback:"+ticketId,false));
            source.engineArchive=ToolPacks.JAVA.file(ToolStore.dir(context)).toPath();
            source.pluginArchive=ToolPacks.AGP.file(ToolStore.dir(context)).toPath();
            source.timing=this::timing;
            source.progress=label->{
                if(stillAuthorized()){
                    SharedPreferences.Editor e=prefs.edit().putString("status",label+" · "+project);
                    if(label.matches("Cache DEX commun · [0-9]{1,3} archives vérifiées réutilisées")){
                        int n=Integer.parseInt(label.split(" ")[4]);if(n>=1&&n<=128)e.putInt("dex_archives_reused:"+ticketId,n);
                    }else if(label.equals("Cache DEX commun · conversion nécessaire"))e.putInt("dex_archives_reused:"+ticketId,0);
                    e.apply();BuildConsole.stage(prefs,ticketId,label);
                }
            };
            String mode=EmbeddedGradle.build(asset,tools,context.getCacheDir().toPath(),null,source);
            prefs.edit().putString("last_engine",mode).apply();
            if(source.actualWorkers>0||source.heapMaxMiB>0){
                SharedPreferences.Editor e=prefs.edit().putInt("gradle_workers:"+ticketId,source.actualWorkers).putBoolean("task_cache_enabled:"+ticketId,source.taskCacheEnabled).putInt("task_cache_hits:"+ticketId,source.taskCacheHits).putInt("heap_max_mib:"+ticketId,source.heapMaxMiB).putBoolean("gradle_parallel:"+ticketId,source.parallelEnabled);
                try{
                    android.app.ActivityManager am=context.getSystemService(android.app.ActivityManager.class);
                    android.os.PowerManager pm=context.getSystemService(android.os.PowerManager.class);
                    if(am!=null&&pm!=null&&android.os.Build.VERSION.SDK_INT>=29){
                        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(info);
                        e.putLong("worker_mem_after:"+ticketId,info.availMem/(1024*1024)).putInt("worker_thermal_after:"+ticketId,pm.getCurrentThermalStatus());
                    }
                }catch(RuntimeException unavailable){}
                e.commit();
            }
        }
        checkPackage(candidate,t);
        ReleaseCheckpoint.commit(dir,"building.apk","ready.apk");
    }
    private void sign(DriveTicket t,Path dir)throws Exception{
        authorized();
        Path tools=Paths.get(context.getApplicationInfo().nativeLibraryDir);
        Path candidate=dir.resolve("ready.apk"),aligned=dir.resolve("aligned.apk");
        stage="alignment";
        long alignmentStart=StageTiming.now();
        checkPackage(candidate,t);
        Process p=new ProcessBuilder(tools.resolve("libzipalign.so").toString(),"-P","16","-f","4",candidate.toString(),aligned.toString())
            .redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
        try{
            if(!p.waitFor(90,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException();
        }finally{if(p.isAlive())p.destroyForcibly();}
        elapsed("alignment",alignmentStart);
        stage="signature";
        long signatureStart=StageTiming.now();
        progress("Signature locale et vérification");
        authorized();
        Files.deleteIfExists(dir.resolve("signing.apk"));
        if(durable){if(installedCode()>=releaseCode(t))throw new java.security.GeneralSecurityException("Version déjà installée ou dépassée");}
        else if(baby)BabyRelease.installed(context);
        checkedCertificate();
        ProjectSigning.sign(project,aligned.toFile(),dir.resolve("signing.apk").toFile());
        ReleaseCheckpoint.commit(dir,"signing.apk","signed.apk");
        Files.deleteIfExists(candidate);Files.deleteIfExists(aligned);
        elapsed("signature",signatureStart);
    }
    private String interrupted(String id,String reason)throws Exception{
        authorized();
        checkpoint("reconciliation");
        String key="reason:"+id;
        String old=queue.reserved(key);
        if(old==null)queue.reserve(key,id+"-"+reason);
        else reason=old.substring(id.length()+1);
        String result=reserve("result:"+id);
        String report="{\"schema\":1,\"id\":\""+id+"\",\"state\":\"reconcile\",\"stage\":\""+reason+"\"}";
        DriveRelease.publish(api,result,"RESULT-"+id+".json",report.getBytes("UTF-8"));
        db.execSQL("UPDATE jobs SET state='reconcile' WHERE id=?",new Object[]{id});
        return "Travail interrompu · "+reason+" · aucune relance automatique";
    }
    private String reject(DriveTicket t,String reason)throws Exception{
        authorized();
        checkpoint("refuse");
        String file=reserve("result:"+t.id);
        byte[] report=new org.json.JSONObject().put("schema",1).put("id",t.id).put("project",project)
            .put("source_sha256",sha).put("state","rejected").put("reason",reason).toString().getBytes("UTF-8");
        DriveRelease.publish(api,file,"RESULT-"+t.id+".json",report);
        db.execSQL("UPDATE jobs SET state='reconcile' WHERE id=?",new Object[]{t.id});
        return "Sources incompatibles avec le projet approuvé.";
    }
    String once()throws Exception{
        authorized();
        String id,state,request;
        long issued;
        try(Cursor rows=db.rawQuery("SELECT id,state,request,issued FROM jobs WHERE project=? AND sha=? AND "+
            "(state='running' OR (state='queued' AND issued<=? AND NOT EXISTS (SELECT 1 FROM pending_ack WHERE pending_ack.id=jobs.id))) "+
            "ORDER BY state DESC,issued LIMIT 1",new String[]{project,sha,Long.toString(System.currentTimeMillis()/1000)})){
            if(!rows.moveToFirst()){
                try(Cursor prev=db.rawQuery("SELECT state FROM jobs WHERE project=? AND sha=? ORDER BY rowid DESC LIMIT 1",new String[]{project,sha})){
                    if(prev.moveToFirst()){
                        if("published".equals(prev.getString(0)))return "Release publiée et relue sur Drive · "+project;
                        if("reconcile".equals(prev.getString(0)))return "Travail incertain · aucune recompilation automatique";
                    }
                }
                return "Release autorisée · attente du ticket pour "+project;
            }
            id=rows.getString(0);state=rows.getString(1);request=rows.getString(2);issued=rows.getLong(3);
        }
        DriveTicket t=new DriveTicket(request.getBytes("UTF-8"),id,project,sha,issued);
        if(t.issued!=issued)throw new IOException();
        Path dir=Files.createDirectories(context.getNoBackupFilesDir().toPath().resolve("release-"+id));
        Path apk=dir.resolve("signed.apk");
        ticketId=id;
        DrivePullJob.ownTicket(id);
        prefs.edit().putString("current_ticket",id).putString("active_ticket",id).apply();
        boolean queued="queued".equals(state);
        ReleaseCheckpoint.Next action=ReleaseCheckpoint.next(dir,queued);
        // Never replay a legacy/expired ticket or a ticket that reached publication.
        if(!queued&&action==ReleaseCheckpoint.Next.COMPILE&&!ReleaseCheckpoint.mayRetry(dir,durable,t.expires,System.currentTimeMillis()/1000,
                queue.reserved("reason:"+id)!=null||queue.reserved("result:"+id)!=null||
                queue.reserved("apk:"+id)!=null||queue.reserved("backup-apk:"+id)!=null))
            action=ReleaseCheckpoint.Next.RECONCILE;
        if(queued&&action!=ReleaseCheckpoint.Next.COMPILE)throw new IOException();
        // An online job prepares sources; an independent local job compiles and signs.
        // The handoff is private, bound to this ticket and survives process/network interruptions.
        boolean prepared=durable&&OfflineHandoff.ready(dir,sha);
        String localFailure=OfflineHandoff.failure(dir);
        if(localOnly&&(!prepared||!localFailure.isEmpty()))return "Attente du transfert Drive";
        if(!localOnly&&durable&&!localFailure.isEmpty())return interrupted(id,localFailure);
        if(!localOnly&&prepared&&(action==ReleaseCheckpoint.Next.COMPILE||action==ReleaseCheckpoint.Next.SIGN)){
            DrivePullJob.scheduleLocal(context);
            return "Source disponible · compilation locale programmée";
        }
        if(localOnly&&action==ReleaseCheckpoint.Next.RECONCILE){
            OfflineHandoff.fail(dir,"interruption");
            return "Limite de reprise atteinte · rapport à synchroniser";
        }
        if(action==ReleaseCheckpoint.Next.COMPILE){
            checkpoint("verification_cle");
            long keyStart=StageTiming.now();
            try{checkedCertificate();if(baby&&!durable)BabyRelease.installed(context);reserveVersion(t);elapsed("key",keyStart);}
            catch(InterruptedException e){throw e;}
            catch(Exception e){checkpoint("cle_ou_version_refusee");return baby?"Vérifie la clé My Babyphone et la version installée.":"Clé locale requise · onglet APK";}
            if(baby&&(AgpTrial.active()||context.getCacheDir().getUsableSpace()<2L*1024*1024*1024)){
                checkpoint("essai_local_ou_espace_insuffisant");return "Termine les essais locaux et prévois 2 Go libres.";
            }
            int maxSource=baby||AtelierRecipe.selected(project)?24*1024*1024:MeteoRecipe.selected(project)?MeteoRecipe.SOURCE_MAX:4*1024*1024;
            byte[] zip;
            if(localOnly){
                // No token refresh, HTTP or tool downloads in the local phase.
                long localStart=StageTiming.now();
                try{zip=OfflineHandoff.read(dir,sha,maxSource);}
                catch(IOException invalid){OfflineHandoff.fail(dir,"source_locale");return "Source locale invalide · rapport à synchroniser";}
                for(ToolPacks pack:ToolPacks.ANDROID)if(!pack.valid(pack.file(ToolStore.dir(context)))){
                    // Leave the ticket for the network worker to repair its tool/source preparation.
                    Files.deleteIfExists(dir.resolve("local-prepared"));
                    return "Module local manquant · récupération Drive requise";
                }
                elapsed("local_modules",localStart);
            }else{
            checkpoint("modules");
            long modulesStart=StageTiming.now();
            ToolStore.ensure(context,label->{if(stillAuthorized()){prefs.edit().putString("status",label).apply();BuildConsole.stage(prefs,ticketId,label);}},ToolPacks.ANDROID);
            elapsed("modules",modulesStart);
            checkpoint("telechargement_source");
            long sourceStart=StageTiming.now();
            progress("Contrôle de l’archive source sur Drive");
            java.util.function.Consumer<String> transferStatus=label->{if(stillAuthorized()){prefs.edit().putString("status",label).apply();BuildConsole.stage(prefs,ticketId,label);}};
            TransferMetrics sourceMetric=new TransferMetrics("Sources",transferStatus);
            try{
                zip=DirectSource.read(context,sha,maxSource,dir.resolve("source.zip"),sourceMetric);
                if(zip==null)zip=baby&&!durable?BabyDownload.read(new File(context.getCacheDir(),"baby-release.part"),api,transferStatus,sourceMetric):durable?
                DriveRelease.sourceDurable(api,sha,maxSource,dir.resolve("source.zip"),context.getCacheDir().toPath().resolve("source-cache-v2"),project,sourceMetric):
                DriveRelease.source(api,sha,baby?24*1024*1024:4*1024*1024,sourceMetric);sourceMetric.finish();}
            catch(DriveMailbox.Blocked e){
                if(durable&&("source_absente".equals(e.code)||"empreinte_differente".equals(e.code)||"reponse_trop_volumineuse".equals(e.code)))return reject(t,e.code);
                throw e;
            }
            if(durable&&baby){try{BabySources.validate(zip,context.getAssets().open("baby-files.txt"));}
                catch(Exception invalid){return reject(t,"source_incompatible");}}
            if(AtelierRecipe.selected(project)){
                try{AtelierRecipe.extract(zip,null,ReleaseSigner.androidStore().getCertificate("atelier-mobile"),installedCode(),releaseCode(t));}
                catch(Exception invalid){return reject(t,"source_atelier_non_signee_ou_incompatible");}
                Path cache=context.getFilesDir().toPath().resolve("atelier-self-deps-v1");
                java.util.Set<String> expected=AtelierRecipe.lock(context.getAssets().open("atelier-self.lock"));
                if(!AtelierRecipe.cacheReady(cache,expected)){
                    java.util.Set<String> delta=AtelierRecipe.deltaLock(context.getAssets().open("atelier-self-delta.lock"));
                    boolean incremental=AtelierRecipe.deltaEligible(cache,expected,delta);
                    progress(incremental?"Atelier · 20 bibliothèques conservées, 41 nouvelles ou modifiées":"Atelier · téléchargement unique des "+AtelierRecipe.LIBRARY_COUNT+" bibliothèques vérifiées");
                    TransferMetrics metric=new TransferMetrics("Bibliothèques",transferStatus);
                    String digest=incremental?AtelierRecipe.DEPENDENCIES_DELTA:AtelierRecipe.DEPENDENCIES;
                    Path depsFile=dir.resolve(incremental?"atelier-deps-delta.zip":"atelier-deps.zip");
                    byte[] pack=DriveRelease.sourceDurable(api,digest,24*1024*1024,depsFile,metric);metric.finish();
                    if(incremental)AtelierRecipe.seedDelta(pack,cache,expected,delta);else AtelierRecipe.seed(pack,cache,expected);
                    Files.deleteIfExists(depsFile);
                }
                progress("Atelier · "+AtelierRecipe.LIBRARY_COUNT+" bibliothèques locales vérifiées");
                Path dexCache=context.getFilesDir().toPath().resolve("dex-dependency-cache-v1");
                Path dexSeed=DexSeed.path(dexCache);
                if(!DexSeed.ready(dexSeed,DexSeed.ATELIER_SHA)){
                    progress("Atelier · téléchargement unique des dépendances DEX préconverties");
                    DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
                    TransferMetrics metric=new TransferMetrics("DEX",transferStatus);
                    byte[] pack=DriveRelease.sourceDurable(api,DexSeed.ATELIER_SHA,DexSeed.MAX,dir.resolve("atelier-dex-seed.zip"),metric);metric.finish();
                    DexSeed.install(dexSeed,DexSeed.ATELIER_SHA,pack);Files.deleteIfExists(dir.resolve("atelier-dex-seed.zip"));
                }
                progress("Atelier · archive DEX vérifiée et conservée");
            }
            elapsed("source",sourceStart);
            if(durable){
                prefs.edit().putLong("source_download_bytes:"+id,sourceMetric.bytes()).putLong("source_archive_bytes:"+id,zip.length).commit();
                if(sourceMetric.bytes()<zip.length)BuildConsole.stage(prefs,ticketId,"Source · cache différentiel vérifié");
            }
            checkpoint("sauvegarde_source");
            long backupStart=StageTiming.now();
            progress("Sauvegarde du projet sur Drive");
            if(durable){
                boolean copied=DriveRelease.backupSource(api,reserve("backup-source:"+id),"Projet-"+project+"-"+sha+".zip",sha,zip,dir.resolve("source-backup-read.zip"));
                prefs.edit().putBoolean("copy_source:"+id,copied).commit();
                BuildConsole.stage(prefs,ticketId,copied?"Sauvegarde source · copie Drive vérifiée":"Sauvegarde source · transfert vérifié");
            }else DriveRelease.publish(api,reserve("backup-source:"+id),"Projet-"+project+"-"+sha+".zip",zip);
            elapsed("backup_source",backupStart);
            checkpoint("source_sauvegardee");
            if(durable){
                OfflineHandoff.stage(dir,sha,maxSource);
                DrivePullJob.scheduleLocal(context);
                return "Source vérifiée · compilation locale programmée";
            }
            }
            authorized();
            int attempt=durable?ReleaseCheckpoint.begin(dir,queued):1;
            if(queued&&!claim(t))return "Ticket expiré ou déjà traité";
            prefs.edit().remove("last_engine").remove("engine_failure:"+id).remove("worker_user_stop:"+id).remove("dex_archives_reused:"+id).putInt("build_attempt",attempt).putInt("attempt:"+id,attempt).commit();
            resetAttemptTiming();
            BuildConsole.attempt(prefs,ticketId,attempt);
            checkpoint("compilation");
            long compileStart=StageTiming.now();
            try{BuildControl.begin(ticketId,project);try{compile(t,zip,dir);}finally{BuildControl.end(ticketId);}elapsed("compile",compileStart);checkpoint("apk_compile");}
            catch(InterruptedException stopped){throw stopped;}
            catch(Exception failed){
                if(Thread.currentThread().isInterrupted()||failed instanceof InterruptedIOException){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    // An interrupted stream without thread cancellation may be an actual IO timeout.
                }
                if(!Files.exists(apk)){
                    String category=prefs.getBoolean("worker_user_stop:"+ticketId,false)?"arret_demande":BuildFailure.category(failed,prefs.getBoolean("worker_guard_stop:"+ticketId,false));
                    prefs.edit().putString("engine_failure:"+id,category).commit();
                    if(failed instanceof MirrorDiagnostic){String detail=((MirrorDiagnostic)failed).detail;prefs.edit().putString("mirror_detail:"+id,detail).commit();if(AtelierRecipe.selected(project)&&!detail.isEmpty())BuildConsole.stage(prefs,id,"Diagnostic Gradle · "+detail);}
                    BuildConsole.engineFailure(prefs,id,category);
                    String diagnostic=failed.getMessage();
                    if(diagnostic!=null&&diagnostic.matches("Moteur · [A-Za-z0-9éèôâêà ·-]{1,160}"))
                        prefs.edit().putString("last_engine",diagnostic).apply();
                    if(localOnly){OfflineHandoff.fail(dir,stage);return "Compilation locale arrêtée · rapport à synchroniser";}
                    return interrupted(id,stage);
                }
            }
        }
        if(ReleaseCheckpoint.next(dir,false)==ReleaseCheckpoint.Next.SIGN){
            progress("APK compilé · reprise avant signature");
            checkpoint("signature");
            try{checkedCertificate();sign(t,dir);}
            catch(InterruptedException stopped){throw stopped;}
            catch(Exception bad){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                // A failed signature must never silently re-run at each mailbox tick.
                // Keep ready.apk and emit one terminal diagnostic; never publish signing.apk.
                checkpoint("signature_refusee");
                prefs.edit().putString("error:"+id,"signature_refusee").putLong("error_at:"+id,System.currentTimeMillis()/1000).commit();
                if(localOnly){OfflineHandoff.fail(dir,"signature");return "Signature refusée · APK compilé conservé, rapport à synchroniser";}
                return interrupted(id,"signature");
            }
        }
        if(!Files.isRegularFile(apk)||Files.size(apk)>((baby||AtelierRecipe.selected(project))?DriveRelease.MAX:12*1024*1024)){
            if(localOnly){OfflineHandoff.fail(dir,"interruption");return "APK local absent · rapport à synchroniser";}
            return interrupted(id,"interruption");
        }
        progress("Contrôle du certificat avant dépôt");
        long verifyStart=StageTiming.now();
        try{ReleaseSigner.verifyAs(apk.toFile(),checkedCertificate());checkPackage(apk,t);elapsed("verify_apk",verifyStart);}
        catch(InterruptedException stopped){throw stopped;}
        catch(Exception invalid){if(localOnly){OfflineHandoff.fail(dir,"verification");return "APK local refusé · rapport à synchroniser";}return interrupted(id,"verification");}
        if(localOnly){checkpoint("apk_signee_locale");return "APK signée localement · publication dès connexion";}
        byte[] content=Files.readAllBytes(apk);
        String digest=DriveMailbox.sha256(content);
        boolean resultPreviouslyReserved=queue.reserved("result:"+id)!=null;
        String file=reserve("apk:"+id),result=reserve("result:"+id);
        if(!DriveInbox.FILE.matcher(file).matches()||file.equals(result))throw new IOException();
        progress("Dépôt APK · contrôle de l’empreinte Drive");
        checkpoint("publication");
        long publishStart=StageTiming.now();
        DriveRelease.publish(api,file,"APK-"+id+".apk",content,durable?dir.resolve("apk-read.apk"):null);
        elapsed("publish_apk",publishStart);
        BuildConsole.stage(prefs,ticketId,"APK · taille et SHA-256 Drive vérifiés · sans retéléchargement");
        authorized();
        checkpoint("sauvegarde_apk");
        long backupApkStart=StageTiming.now();
        if(durable){
            boolean copied=DriveRelease.backupApk(api,file,"APK-"+id+".apk",reserve("backup-apk:"+id),"Projet-"+project+"-"+id+".apk",content,dir.resolve("apk-backup-read.apk"));
            prefs.edit().putBoolean("copy_apk:"+id,copied).commit();
            BuildConsole.stage(prefs,ticketId,copied?"Sauvegarde APK · copie Drive vérifiée":"Sauvegarde APK · transfert vérifié");
        }else DriveRelease.publish(api,reserve("backup-apk:"+id),"Projet-"+project+"-"+id+".apk",content);
        elapsed("backup_apk",backupApkStart);
        if(!durable&&grant.equals(prefs.getString("pause_grant",""))){
            authorized();
            if(prefs.edit().remove("pause_grant").commit())
                return "Essai en pause · APK relu. Vérifier la file maintenant pour terminer sans recompiler.";
        }
        progress("SHA-256 confirmé · dépôt du résultat");
        authorized();
        byte[] resultBytes=DriveRelease.result(id,project,sha,file,digest,checkedCertificate());
        if(durable){
            LocalApk.Info info=LocalApk.inspect(context,apk.toFile(),true);
            org.json.JSONObject receipt=new org.json.JSONObject(new String(resultBytes,"UTF-8"));
            receipt.put("app_id",info.pkg).put("version_code",info.code).put("version_name",info.version)
                .put("source_id",queue.reserved("backup-source:"+id));
            resultBytes=receipt.toString().getBytes("UTF-8");
        }
        if(prefs.contains("gradle_workers:"+ticketId)){
            int workers=prefs.getInt("gradle_workers:"+ticketId,1);
            org.json.JSONObject receipt=new org.json.JSONObject(new String(resultBytes,"UTF-8"));
            receipt.put("worker_guard_stop",prefs.getBoolean("worker_guard_stop:"+ticketId,false));
            if(prefs.contains("heap_max_mib:"+ticketId))receipt.put("heap_max_mib",prefs.getInt("heap_max_mib:"+ticketId,0)).put("gradle_parallel",prefs.getBoolean("gradle_parallel:"+ticketId,false));
            if(prefs.contains("task_cache_enabled:"+ticketId))receipt.put("task_cache_enabled",prefs.getBoolean("task_cache_enabled:"+ticketId,false)).put("task_cache_hits",prefs.getInt("task_cache_hits:"+ticketId,0));
            long min=prefs.getLong("worker_mem_min:"+ticketId,-1);int peak=prefs.getInt("worker_thermal_peak:"+ticketId,-1);
            if(min>=0&&min<=262144)receipt.put("memory_available_min_mib",min);if(peak>=0&&peak<=6)receipt.put("thermal_peak",peak);
            receipt.put("gradle_workers",workers).put("gradle_workers_requested",prefs.getInt("worker_requested:"+ticketId,workers)).put("worker_fallback",prefs.getBoolean("worker_fallback:"+ticketId,false));
            for(String phase:new String[]{"before","after"}){
                long mem=prefs.getLong("worker_mem_"+phase+":"+ticketId,-1);
                int heat=prefs.getInt("worker_thermal_"+phase+":"+ticketId,-1);
                if(mem>=0&&mem<=262144)receipt.put("memory_available_"+phase+"_mib",mem);
                if(heat>=0&&heat<=6)receipt.put("thermal_"+phase,heat);
            }
            resultBytes=receipt.toString().getBytes("UTF-8");
        }
        if(!resultPreviouslyReserved&&durable){
            org.json.JSONObject receipt=new org.json.JSONObject(new String(resultBytes,"UTF-8"));
            receipt.put("apk_drive_sha256_verified",true).put("apk_verify_readback_bytes",0);
            if(prefs.contains("dex_archives_reused:"+id))receipt.put("dex_archives_reused",prefs.getInt("dex_archives_reused:"+id,0));
            if(prefs.contains("source_download_bytes:"+id))receipt.put("source_download_bytes",prefs.getLong("source_download_bytes:"+id,0)).put("source_archive_bytes",prefs.getLong("source_archive_bytes:"+id,0));
            if(prefs.contains("copy_source:"+id))receipt.put("source_backup_drive_copy",prefs.getBoolean("copy_source:"+id,false));
            if(prefs.contains("copy_apk:"+id))receipt.put("apk_backup_drive_copy",prefs.getBoolean("copy_apk:"+id,false));
            resultBytes=receipt.toString().getBytes("UTF-8");
        }
        resultBytes=StageTiming.freezeReceipt(dir,resultBytes,StageTiming.snapshot(ticketId,prefs.getAll()),prefs.getInt("attempt:"+ticketId,0),resultPreviouslyReserved);
        checkpoint("publication_resultat");
        DriveRelease.publish(api,result,"RESULT-"+id+".json",resultBytes);
        // Both Drive APK and its independent backup have been verified; keep the local signed file until Android confirms installation.
        PendingApkStore.Entry pending=null;
        try{pending=PendingApkInstall.retain(context,id,project,apk.toFile(),digest,file,queue.reserved("backup-apk:"+id));}
        catch(Exception unavailable){BuildConsole.stage(prefs,ticketId,"APK local conservé dans la zone de reprise · installation différée");}
        db.execSQL("UPDATE jobs SET state='published' WHERE id=? AND state='running'",new Object[]{id});
        checkpoint("publie");
        BuildConsole.publishedSummary(prefs,ticketId,resultBytes);
        if(pending!=null){BuildConsole.stage(prefs,ticketId,"APK signé local · prêt à installer");PendingApkInstall.notifyReady(context,pending);}
        // Never delete the only local signed file if retaining it failed.
        try{if(pending!=null)Files.deleteIfExists(apk);Files.deleteIfExists(dir.resolve("compile-attempts"));Files.deleteIfExists(dir.resolve("compile-attempts.tmp"));for(String cached:new String[]{"source.zip","source.zip.part","source-backup-read.zip","source-backup-read.zip.part","apk-read.apk","apk-read.apk.part","apk-backup-read.apk","apk-backup-read.apk.part","local-prepared","local-prepared.tmp","local-failure","local-failure.tmp","timed-receipt.json","timed-receipt.tmp"})Files.deleteIfExists(dir.resolve(cached));Files.deleteIfExists(dir);}catch(IOException ignored){}
        return "Release publiée et relue sur Drive · "+project+" · SHA-256 "+digest;
    }
}
