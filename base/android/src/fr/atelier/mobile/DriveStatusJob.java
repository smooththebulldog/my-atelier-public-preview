package fr.atelier.mobile;

import android.app.job.*;
import android.content.*;
import android.content.pm.PackageInfo;
import android.os.Build;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.Map;

/** Private Drive status relay, independent from compilation and signing. */
public final class DriveStatusJob extends JobService {
    private static final int PERIODIC=31241, IMMEDIATE=31242;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private final ConcurrentMap<Integer,Future<?>> tasks=new ConcurrentHashMap<>();
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("drive_status_v1",MODE_PRIVATE);}
    private static String account(Context c){return c.getSharedPreferences("native_settings_v2",MODE_PRIVATE).getString("verified_google","");}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static String label(Context c){return enabled(c)?prefs(c).getString("summary","Diagnostic distant activé."):"Diagnostic distant désactivé.";}
    static void enable(Context c){
        if(account(c).isEmpty())throw new IllegalArgumentException("Connecte Google Drive avant d’activer le diagnostic.");
        if(!prefs(c).edit().putBoolean("enabled",true).putString("summary","Diagnostic programmé.").commit())throw new IllegalStateException("Enregistrement impossible.");
        if(!schedulePeriodic(c)){disable(c);throw new IllegalStateException("Planification impossible.");}
        now(c);
    }
    static void disable(Context c){
        prefs(c).edit().putBoolean("enabled",false).putString("summary","Diagnostic distant désactivé.").commit();
        JobScheduler js=c.getSystemService(JobScheduler.class);
        js.cancel(PERIODIC);js.cancel(IMMEDIATE);
    }
    static boolean schedulePeriodic(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);
        return js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,DriveStatusJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15*60*1000L).build())==JobScheduler.RESULT_SUCCESS;
    }
    static void restore(Context c){
        if(enabled(c)&&!account(c).isEmpty()&&c.getSystemService(JobScheduler.class).getPendingJob(PERIODIC)==null)schedulePeriodic(c);
    }
    static void now(Context c){
        if(!enabled(c))throw new IllegalArgumentException("Active le diagnostic distant.");
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(IMMEDIATE)==null&&js.schedule(new JobInfo.Builder(IMMEDIATE,new ComponentName(c,DriveStatusJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).build())!=JobScheduler.RESULT_SUCCESS)
            throw new IllegalStateException("Planification impossible.");
    }
    @Override public boolean onStartJob(JobParameters p){
        if(!enabled(this)||account(this).isEmpty())return false;
        int id=p.getJobId();
        tasks.put(id,WORK.submit(()->{try{process(getApplicationContext());}
            finally{if(!Thread.currentThread().isInterrupted())jobFinished(p,false);}}));
        return true;
    }
    @Override public boolean onStopJob(JobParameters p){
        Future<?> f=tasks.remove(p.getJobId());if(f!=null)f.cancel(true);return enabled(this);
    }
    static Future<?> activePoll(Context c){return WORK.submit(()->{if(enabled(c))process(c);});}
    private static boolean allowed(Context c,String a){return enabled(c)&&a.equals(account(c))&&!Thread.currentThread().isInterrupted();}
    private static void process(Context c){
        SharedPreferences p=prefs(c);String a=account(c);
        if(a.isEmpty()||!allowed(c,a)||p.getLong("until",0)>System.currentTimeMillis())return;
        try{
            DriveAck.Writer api=new DriveGoogleAuth(c).workerClient(new android.accounts.Account(a,"com.google"));
            DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
            try{AtelierControl.publish(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(DriveMailbox.Blocked sharedLimit){throw sharedLimit;}catch(Exception deferred){/* Independent signed receipt. */}
            try{PushWake.publish(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(DriveMailbox.Blocked sharedLimit){throw sharedLimit;}catch(Exception deferred){/* Push receipt cannot prevent the normal relay. */}
            try{RemoteCatalogue.process(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(Exception deferred){/* Catalogue is independent of status/update/build. */}
            try{RecipeRelay.process(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(Exception deferred){/* Signed recipe import is independent of builds and other controls. */}
            try{RemoteConsole.process(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(DriveMailbox.Blocked sharedLimit){throw sharedLimit;}catch(Exception deferred){/* Console is independent. */}
            try{PushRelay.refresh(c);PushRelay.publish(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(Exception deferred){/* Optional FCM registration must not break Drive. */}
            try{OfflineDiagnostic.backup(c,a,api);}catch(InterruptedException stopped){throw stopped;}catch(Exception deferred){/* Keep pending reports for next successful poll. */}
            long now=System.currentTimeMillis()/1000;
            // Keep each receipt while its request could still be accepted.
            for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith("receipt_")&&entry.getValue() instanceof String){
                try{if(new JSONObject((String)entry.getValue()).getLong("expires")<=now-7*86400L)p.edit().remove(entry.getKey()).commit();}
                catch(Exception malformed){p.edit().remove(entry.getKey()).commit();}
            }
            int answered=0;
            for(DriveInbox.TicketRef ref:DriveInbox.discoverStatus(api,DriveTicket.FOLDER)){
                if(!allowed(c,a))return;
                if(answered>=4)break;
                String key="receipt_"+ref.ticket;
                // Previously completed IDs can never execute again; skip their payload on active polls.
                String prior=p.getString(key,"");
                if(!prior.isEmpty())try{if(new JSONObject(prior).optBoolean("done"))continue;}catch(org.json.JSONException ignored){}
                try{
                    byte[] raw=DriveMailbox.readStatusTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
                    now=System.currentTimeMillis()/1000;
                    DriveStatusTicket ticket=DriveStatusTicket.parse(raw,ref.ticket,now);
                    String requestHash=DriveMailbox.sha256(raw);
                    String saved=p.getString(key,"");
                    JSONObject record;
                    if(!saved.isEmpty()){
                        record=new JSONObject(saved);
                        if(!requestHash.equals(record.optString("request_sha"))||record.optBoolean("done"))continue;
                    }else{
                        if(!allowed(c,a))return;
                        // Do not create a second result after reinstall or an edited/replayed ID.
                        String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = 'STATUS-RESULT-"+ticket.id+".json'";
                        String path="/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
                            "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29";
                        JSONObject listing=new JSONObject(new String(api.get(path,65536),StandardCharsets.UTF_8));
                        JSONArray existing=listing.getJSONArray("files");
                        if(existing.length()>0||listing.has("nextPageToken"))continue;
                        if(!allowed(c,a))return;
                        PackageInfo info=c.getPackageManager().getPackageInfo(c.getPackageName(),0);
                        int count=0;for(ToolPacks pack:ToolPacks.ANDROID)if(pack.complete(ToolStore.dir(c)))count++;
                        String report=DriveStatusTicket.report(ticket,info.versionName,info.getLongVersionCode(),
                            Build.VERSION.SDK_INT,count,DrivePullJob.settings(c).getBoolean("active",false),now);
                        // Information only: project names and public certificate fingerprints; no accounts or keys.
                        JSONObject enriched=new JSONObject(report);
                        JSONObject projects=new JSONObject();
                        for(String name:ProjectGrant.projects(c))projects.put(name,ProjectGrant.cert(c,name));
                        enriched.put("permanent_projects",projects);
                        String selectedProject=DriveProjectCatalog.selected(c);
                        enriched.put("selected_project",selectedProject).put("remote_catalogue_enabled",DriveProjectCatalog.remoteEnabled(c));
                        if(!selectedProject.isEmpty()){
                            DriveProjectCatalog.Entry e=DriveProjectCatalog.entry(c,selectedProject);
                            enriched.put("selected_project_name",e.name).put("selected_project_source_id",e.source).put("selected_project_recipe_ready",DriveProjectCatalog.ready(e.id));
                        }
                        enriched.put("module_progress",ToolStore.progress(c));
                        try{enriched.put("my_meteo_installed",MeteoRecipe.installedInfo(c));}catch(Exception unavailable){enriched.put("my_meteo_installed","non_verifie");}
                        try{enriched.put("known_keys",KnownKeyRecovery.status(c));}catch(Exception unavailable){enriched.put("known_keys","non_verifie");}
                        SharedPreferences build=DrivePullJob.settings(c);
                        try(DriveQueue queue=new DriveQueue(c)){enriched.put("tickets",queue.statusSnapshot(build));}
                        enriched.put("build_ticket",build.getString("build_ticket",""));
                        enriched.put("build_attempt",build.getInt("build_attempt",0));
                        enriched.put("build_checkpoint",build.getString("build_checkpoint",""));
                        enriched.put("job_stop_reason",build.getInt("last_job_stop",-1));
                        enriched.put("job_stop_at",build.getLong("last_job_stop_at",0));
                        enriched.put("job_stop_scope",build.getString("last_job_stop_scope",""));
                        enriched.put("job_stop_ticket",build.getString("last_job_stop_ticket",""));
                        enriched.put("service_stop",build.getString("service_stop",""));
                        enriched.put("service_stop_at",build.getLong("service_stop_at",0));
                        enriched.put("active_mode_enabled",BabyTransferService.enabled(c));
                        enriched.put("active_mode_running",BabyTransferService.activeRunning(c));
                        enriched.put("active_last_poll",build.getLong("active_last_poll",0));
                        SharedPreferences ui=c.getSharedPreferences("ui_perf_v1",0);
                        long measured=ui.getLong("measured_at",0);
                        if(measured>0)enriched.put("ui_performance",new JSONObject().put("startup_predraw_ms",ui.getLong("startup_predraw_ms",-1)).put("atelier_process_pss_kib",ui.getLong("pss_kib",-1)).put("measured_at",measured));
                        enriched.put("java_bench",FastJavaBench.status(c));
                        enriched.put("opel_compile_trial",OpelTrial.status(c));
                        String lastEngine=DrivePullJob.settings(c).getString("last_engine","");
                        if(lastEngine.length()<=180&&lastEngine.matches("[\\p{L}0-9 ·-]+"))enriched.put("last_engine_diagnostic",lastEngine);
                        enriched.put("remote_updates_enabled",RemoteUpdate.enabled(c));
                        enriched.put("remote_update_last_id",RemoteUpdate.prefs(c).getString("last_id",""));
                        enriched.put("remote_update_last_code",RemoteUpdate.prefs(c).getLong("last_code",0));
                        enriched.put("remote_update_state",RemoteUpdate.prefs(c).getString("last_state",""));
                        String probe=c.getSharedPreferences("direct_metrics_v1",0).getString("last","");
                        if(!probe.isEmpty())try{enriched.put("direct_https",new JSONObject(probe));}catch(Exception ignored){}
                        try{enriched.put("live_diagnostics",LiveDiagnostics.snapshot(c));}catch(Exception unavailable){enriched.put("live_diagnostics_unavailable",true);}
                        report=enriched.toString();
                        String output=api.allocate();
                        if(!DriveInbox.FILE.matcher(output).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
                        record=new JSONObject().put("request_sha",requestHash).put("expires",ticket.expires)
                            .put("file",output).put("report",report).put("done",false);
                        if(!p.edit().putString(key,record.toString()).commit())throw new IllegalStateException("Enregistrement impossible.");
                    }
                    if(!allowed(c,a)||System.currentTimeMillis()/1000>=ticket.expires)return;
                    DriveRelease.publish(api,record.getString("file"),"STATUS-RESULT-"+ticket.id+".json",
                        record.getString("report").getBytes(StandardCharsets.UTF_8));
                    record.put("done",true);
                    if(!p.edit().putString(key,record.toString()).putString("summary","Diagnostic publié et relu.").commit())throw new IllegalStateException("Enregistrement impossible.");
                    answered++;
                }catch(IllegalArgumentException refused){/* malformed, expired or out-of-scope request */}
                catch(DriveMailbox.Blocked e){
                    if(!("fichier_non_autorise".equals(e.code)||"metadonnees_invalides".equals(e.code)
                      ||"empreinte_differente".equals(e.code)||"reponse_trop_volumineuse".equals(e.code)))throw e;
                }
            }
            if(allowed(c,a))RemoteUpdate.backgroundNotice(c,a,api);
            if(allowed(c,a)&&answered==0)p.edit().putString("summary","Vérification terminée · aucune demande nouvelle.").apply();
            p.edit().remove("until").apply();
        }catch(DriveMailbox.Blocked e){
            if(allowed(c,a))p.edit().putString("summary",DriveFeedback.describe(e.code))
                .putLong("until",System.currentTimeMillis()+1000*Math.max(60,e.retryAfter)).apply();
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(Exception e){if(allowed(c,a))p.edit().putString("summary","Diagnostic interrompu · reprise à la prochaine vérification.").apply();}
    }
}
