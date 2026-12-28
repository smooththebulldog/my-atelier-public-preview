package fr.atelier.mobile;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.*;
import java.util.*;

public final class DrivePullJob extends JobService {
    private static final int ID=31116;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    // Every scheduled job owns only its own future and current ticket.  A stopped
    // network poll must never mark or cancel a local build on the shared worker.
    private final ConcurrentMap<Integer,RelayRunScope> tasks=new ConcurrentHashMap<>();
    static void ownTicket(String id){RelayRunScope.ownTicket(id);}
    private static String ownTicket(){return RelayRunScope.ticket();}
    static SharedPreferences settings(Context c){
        return c.getSharedPreferences("drive_pull",MODE_PRIVATE);
    }
    static void enable(Context c,String project,String sha){
        enable(c,project,sha,false);
    }
    static void enable(Context c,String project,String sha,boolean release){enable(c,project,sha,release,false);}
    static void enable(Context c,String project,String sha,boolean release,boolean testPause){
        if(c.getSharedPreferences("native_settings_v2",MODE_PRIVATE).getString("verified_google","").isEmpty())
            throw new IllegalArgumentException("Vérifie le compte Google avant d’activer le relais.");
        if(!DriveTicket.validProfile(project,sha))throw new IllegalArgumentException("Profil ou SHA-256 invalide");
        if(PortableRecipes.selected(project)||MeteoRecipe.selected(project)||GptTvRecipe.selected(project)||ChromeRecipe.selected(project)||AutoRecipe.selected(project)||MirrorRecipe.selected(project)||OpelRecipe.selected(project)||AtelierRecipe.selected(project))throw new IllegalArgumentException("Recette dédiée : autorisation permanente requise.");
        if(release&&BabyRelease.PROJECT.equals(project)&&!BabyRelease.selected(project,sha))
            throw new IllegalArgumentException("Empreinte My Babyphone incorrecte");
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        stopLegacy(c);
        String grant=release?java.util.UUID.randomUUID().toString():"";
        settings(c).edit().putString("baby_grant",BabyRelease.selected(project,sha)?grant:"").putString("release_grant",grant).putString("pause_grant",testPause?grant:"").putString("project",project).putString("sha",sha)
            .putBoolean("ack_consent",true).putBoolean("active",true).remove("current_ticket").remove("last_engine").putString("status","Réception programmée.").apply();
        JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,DrivePullJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
            .setPeriodic(15*60*1000L).build();
        if(scheduler.schedule(job)!=JobScheduler.RESULT_SUCCESS){
            disable(c);
            throw new IllegalStateException("Planification impossible");
        }
    }
    static void enablePermanent(Context c,String project)throws Exception{
        if(MeteoRecipe.selected(project))MeteoRecipe.requireInstalledCertificate(c);
        String fp=ProjectSigning.ready(project);
        ProjectGrant.enable(c,project,fp);
        SharedPreferences p=settings(c);
        p.edit().putBoolean("active",true).putBoolean("ack_consent",true)
            .putString("status","Projet autorisé durablement · "+project).commit();
        schedule(c);
        if(!DriveStatusJob.enabled(c))DriveStatusJob.enable(c);
    }
    static void revokePermanent(Context c,String project){
        ProjectGrant.revoke(c,project);
        if(ProjectGrant.projects(c).isEmpty()&&settings(c).getString("project","").isEmpty())disable(c);
    }
    static void restore(Context c){
        if(settings(c).getBoolean("active",false)&&!c.getSharedPreferences("native_settings_v2",0).getString("verified_google","").isEmpty()
            &&c.getSystemService(JobScheduler.class).getPendingJob(ID)==null)schedule(c);
        if(settings(c).getBoolean("active",false)&&!ProjectGrant.projects(c).isEmpty()){
            try(DriveQueue q=new DriveQueue(c)){
                if(q.hasLocalHandoff(c))scheduleLocal(c);
                if(q.localOutcome(c))scheduleDelivery(c);
            }catch(RuntimeException ignored){/* Periodic Drive recovery remains scheduled. */}
        }
    }
    private static void schedule(Context c){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,DrivePullJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15*60*1000L).build();
        if(scheduler.schedule(job)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Planification impossible");
    }
    static void scheduleLocal(Context c){
        if(!settings(c).getBoolean("active",false)||BabyTransferService.activeRunning(c))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(ID+2)==null){
            JobInfo job=new JobInfo.Builder(ID+2,new ComponentName(c,DrivePullJob.class))
                .setPersisted(true).setMinimumLatency(0).build();
            if(js.schedule(job)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Planification locale impossible");
        }
    }
    static void scheduleDelivery(Context c){
        if(!settings(c).getBoolean("active",false)||BabyTransferService.activeRunning(c))return;
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(ID+1)==null){
            long delay=Math.max(0,settings(c).getLong("until",0)-System.currentTimeMillis());
            JobInfo job=new JobInfo.Builder(ID+1,new ComponentName(c,DrivePullJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setMinimumLatency(delay).build();
            if(js.schedule(job)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Synchronisation différée");
        }
    }
    static void resumeOnLaunch(android.app.Activity c){
        try{restore(c);}catch(RuntimeException refused){return;}
        if(BabyTransferService.enabled(c)){BabyTransferService.resumeFromVisible(c);return;}
        SharedPreferences p=settings(c);
        if(!p.getBoolean("active",false)||p.getLong("until",0)>System.currentTimeMillis())return;
        if(p.getLong("last_open_resume",0)>System.currentTimeMillis()-60000)return;
        try(DriveQueue queue=new DriveQueue(c)){
            if(queue.pendingTargets().isEmpty())return;
            p.edit().putLong("last_open_resume",System.currentTimeMillis()).apply();
            now(c);
        }catch(Exception ignored){/* The persistent periodic relay remains scheduled. */}
    }
    static void now(Context c){
        SharedPreferences p=settings(c);
        if(!p.getBoolean("active",false))throw new IllegalArgumentException("Active le relais avant de vérifier la file.");
        if(p.getLong("until",0)>System.currentTimeMillis())throw new IllegalStateException("Quota Drive · reprise différée.");
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(!ProjectGrant.projects(c).isEmpty()||!p.getString("release_grant","").isEmpty()){
            c.startForegroundService(new Intent(c,BabyTransferService.class));
            return;
        }
        if(scheduler.getPendingJob(ID+1)!=null)return;
        p.edit().putString("status","Vérification demandée à Android").apply();
        JobInfo job=new JobInfo.Builder(ID+1,new ComponentName(c,DrivePullJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).build();
        if(scheduler.schedule(job)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Planification impossible");
    }
    static void disable(Context c){
        ProjectGrant.clear(c);stopLegacy(c);
    }
    private static void stopLegacy(Context c){
        BabyTransferService.disable(c);
        settings(c).edit().remove("project").remove("sha").remove("baby_grant").remove("pause_grant").remove("release_grant").putBoolean("ack_consent",false).putBoolean("active",false).putString("status","Réception désactivée.").apply();
        c.getSystemService(JobScheduler.class).cancel(ID);
        c.getSystemService(JobScheduler.class).cancel(ID+1);
        c.getSystemService(JobScheduler.class).cancel(ID+2);
    }
    public boolean onStartJob(JobParameters params){
        SharedPreferences p=settings(this);
        boolean local=params.getJobId()==ID+2;
        // While the explicitly opted-in foreground service owns the build cycle,
        // do not start a parallel JobScheduler cycle (including previously queued jobs).
        if(!p.getBoolean("active",false)||BabyTransferService.activeRunning(this)||(!local&&p.getLong("until",0)>System.currentTimeMillis()))return false;
        RelayRunScope run=new RelayRunScope(local);
        run.task=new FutureTask<>(()->{
            run.enter();
            try{
                if(!BabyTransferService.activeRunning(this)){
                    if(local)processLocal(getApplicationContext(),p);else process(getApplicationContext(),p);
                }
            }finally{
                RelayRunScope.leave();
                if(tasks.remove(params.getJobId(),run)&&!Thread.currentThread().isInterrupted())jobFinished(params,false);
            }
            return null;
        });
        // Register before enqueueing: onStopJob must be able to cancel the exact run.
        RelayRunScope previous=tasks.putIfAbsent(params.getJobId(),run);
        if(previous!=null)return false;
        WORK.execute(run.task);
        return true;
    }
    static <T> Future<T> runBench(Callable<T> action){return WORK.submit(action);}
    static Future<?> foreground(Context c,Runnable done){
        return WORK.submit(()->{
            new RelayRunScope(true).enter();
            try{
                SharedPreferences p=settings(c);
                if(p.getBoolean("active",false)&&(!ProjectGrant.projects(c).isEmpty()||!p.getString("release_grant","").isEmpty())){
                    // Resume already authenticated and verified work BEFORE touching the network.
                    // This future belongs to the foreground service, not a network-constrained job.
                    boolean hadLocal;
                    try(DriveQueue q=new DriveQueue(c)){hadLocal=q.hasLocalHandoff(c);}
                    processLocal(c,p);
                    if(!Thread.currentThread().isInterrupted())process(c,p);
                    if(!hadLocal&&!Thread.currentThread().isInterrupted())processLocal(c,p);
                    if(!Thread.currentThread().isInterrupted())FastJavaBench.automatic(c);
                    /* Opel uses the explicit signed relay. */
                }
            }finally{RelayRunScope.leave();done.run();}
        });
    }
    private static void processLocal(Context context,SharedPreferences p){
        ownTicket("");
        if(!p.getBoolean("active",false)||!p.getBoolean("ack_consent",false))return;
        try(DriveQueue queue=new DriveQueue(context)){
            for(String[] target:queue.localTargets(context)){
                String cert=ProjectGrant.cert(context,target[0]);
                if(cert.isEmpty())continue;
                String message=new ReleaseWorker(context,queue,null,target[0],target[1],cert).once();
                if(!Thread.currentThread().isInterrupted()&&p.getBoolean("active",false))p.edit().putString("status",message).apply();
                break; // Same serialized worker for local and network paths; no duplicate builds.
            }
            if(!Thread.currentThread().isInterrupted()&&queue.localOutcome(context))scheduleDelivery(context);
        }catch(InterruptedException stopped){recordFailure(p,"interruption_locale");Thread.currentThread().interrupt();}
        catch(Exception e){recordFailure(p,"traitement_local_interrompu");}
    }
    private static void process(Context context,SharedPreferences p){
            ownTicket("");
            if(p.getLong("until",0)>System.currentTimeMillis()||!p.getBoolean("active",false))return;
            String message;
            String duplicate="";
            String phase="file locale";
            p.edit().remove("active_ticket").putString("status","Lecture de Relais-OPPO").apply();
            try(DriveQueue queue=new DriveQueue(context)){
                String project=p.getString("project",""),sha=p.getString("sha","");
                List<String> permanent=ProjectGrant.projects(context);
                String account=context.getSharedPreferences("native_settings_v2",MODE_PRIVATE).getString("verified_google","");
                if(account.isEmpty())throw new DriveMailbox.Blocked("connexion_requise");
                phase="connexion Google";
                DriveAck.Writer api=new DriveGoogleAuth(context).workerClient(new android.accounts.Account(account,"com.google"));
                phase="accès au dossier";
                DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
                queue.waiting(System.currentTimeMillis()/1000);
                try{SourceReferenceRelay.process(context,account,api,queue);}catch(InterruptedException stopped){throw stopped;}catch(Exception deferred){/* Source synchronization is independent of previously authorized jobs. */}
                phase="liste des demandes";
                for(DriveInbox.TicketRef ref:DriveInbox.discover(api,DriveTicket.FOLDER)){
                    if(Thread.currentThread().isInterrupted()||!p.getBoolean("active",false))return;
                    if(queue.known(ref.ticket))continue;
                    try{
                        phase="lecture des demandes";
                        byte[] raw=DriveMailbox.readTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
                        DriveTicket ticket=null;
                        for(String approved:permanent){
                            try{ticket=new DriveTicket(raw,ref.ticket,approved,"",System.currentTimeMillis()/1000);break;}
                            catch(IllegalArgumentException notThisProject){}
                        }
                        if(ticket==null&&DriveTicket.validProfile(project,sha))ticket=new DriveTicket(raw,ref.ticket,project,sha,System.currentTimeMillis()/1000);
                        if(ticket==null)continue;
                        if(Thread.currentThread().isInterrupted()||!p.getBoolean("active",false))return;
                        if(!queue.enqueue(ticket)){
                            duplicate=ticket.id.substring(0,8);
                            String prior=queue.publishedDuplicate(ticket.project,ticket.sha);
                            if(!prior.isEmpty()&&!ProjectGrant.cert(context,ticket.project).isEmpty())
                                publishDuplicate(context,queue,api,ticket,prior);
                        }
                        else {p.edit().putString("current_ticket",ticket.id).putString("status","Demande enregistrée").apply();BuildConsole.received(p,ticket.id,ticket.project);}
                    }catch(IllegalArgumentException refused){
                        // Invalid or unapproved ticket. Never log the payload.
                    }catch(DriveMailbox.Blocked e){
                        if(!("fichier_non_autorise".equals(e.code)||"metadonnees_invalides".equals(e.code)
                            ||"empreinte_differente".equals(e.code)||"reponse_trop_volumineuse".equals(e.code)))throw e;
                    }
                }
                if(Thread.currentThread().isInterrupted()||!p.getBoolean("active",false))return;
                phase="accusés de réception";
                if(p.getBoolean("ack_consent",false)&&DriveTicket.validProfile(project,sha))queue.flush(api,project,sha);
                List<String[]> pending=queue.pendingTargets();
                for(String[] target:pending)if(!ProjectGrant.cert(context,target[0]).isEmpty())queue.flush(api,target[0],target[1]);
                phase="traitement Release";
                message="Relais actif · "+permanent.size()+" projet(s) permanent(s) · "+queue.waiting(System.currentTimeMillis()/1000)+" en attente";
                boolean handled=false;
                for(String[] target:pending){
                    String cert=ProjectGrant.cert(context,target[0]);
                    if(!cert.isEmpty()){
                        message=new ReleaseWorker(context,queue,api,target[0],target[1],cert).once();handled=true;break;
                    }
                }
                if(!handled&&!p.getString("release_grant","").isEmpty()&&DriveTicket.validProfile(project,sha))
                    message=new ReleaseWorker(context,queue,api,project,sha).once();
                if(!duplicate.isEmpty())message+=" · "+duplicate+" ignoré (même projet et sources déjà enregistrés)";
                p.edit().remove("failures").remove("until").apply();
            }catch(DriveMailbox.Blocked e){
                recordFailure(p,e.code);
                message=DriveFeedback.describe(e.code);
                if("quota_temporaire".equals(e.code)||"stockage_plein".equals(e.code)){
                    int failures=Math.min(10,p.getInt("failures",0)+1);
                    long seconds=Math.max(900,Math.max(e.retryAfter,DriveMailbox.retrySeconds(failures,null)));
                    p.edit().putInt("failures",failures).putLong("until",System.currentTimeMillis()+seconds*1000).commit();
                    message+=" Réception en attente.";
                }
            }catch(InterruptedException stop){recordFailure(p,"interruption");Thread.currentThread().interrupt();return;}
            catch(Exception e){
                String cause=e instanceof java.net.SocketTimeoutException?"délai réseau dépassé":
                    e instanceof java.net.UnknownHostException||e instanceof java.net.SocketException?"connexion indisponible":"réception interrompue";
                recordFailure(p,e instanceof java.io.IOException?"io_interrompue":"traitement_interrompu");
                message=phase+" · "+cause+". Prochaine vérification périodique prévue.";
            }
            if(!Thread.currentThread().isInterrupted() && p.getBoolean("active",false)){
                p.edit().putString("status",message).apply();

            }

    }
    private static void recordFailure(SharedPreferences p,String code){
        recordFailure(p,code,ownTicket());
    }
    private static void recordFailure(SharedPreferences p,String code,String id){
        if(DriveStatusTicket.ID.matcher(id).matches()&&code.matches("[a-z0-9_]{1,60}")){
            if(!code.startsWith("android_stop_")&&p.getString("error:"+id,"").startsWith("android_stop_"))return;
            p.edit().putString("error:"+id,code).putLong("error_at:"+id,System.currentTimeMillis()/1000).commit();BuildConsole.failure(p,id);
        }
    }
    private static void publishDuplicate(Context c,DriveQueue queue,DriveAck.Writer api,DriveTicket ticket,String prior)throws Exception{
        if(ProjectGrant.cert(c,ticket.project).isEmpty()||!settings(c).getBoolean("active",false))return;
        String slot="duplicate:"+ticket.id;
        String id=queue.reserved(slot);
        if(id==null){id=api.allocate();if(!DriveInbox.FILE.matcher(id).matches())throw new java.io.IOException();queue.reserve(slot,id);}
        byte[] report=new org.json.JSONObject().put("schema",1).put("id",ticket.id).put("project",ticket.project)
            .put("source_sha256",ticket.sha).put("state","duplicate").put("previous_id",prior)
            .toString().getBytes("UTF-8");
        DriveRelease.publish(api,id,"RESULT-"+ticket.id+".json",report);
        queue.markDuplicate(ticket);
    }
    public boolean onStopJob(JobParameters params){
        RelayRunScope run=tasks.get(params.getJobId());
        if(run!=null&&tasks.remove(params.getJobId(),run)){
            SharedPreferences p=settings(this);
            int reason=android.os.Build.VERSION.SDK_INT>=31?params.getStopReason():-1;
            String ticket=run.ticket;
            p.edit().putInt("last_job_stop",reason)
                .putLong("last_job_stop_at",System.currentTimeMillis()/1000)
                .putString("last_job_stop_scope",run.local?"local":"network")
                .putString("last_job_stop_ticket",ticket).commit();
            // A queued poll has no ticket. Never attribute its cancellation to a
            // different worker or to a previously completed build.
            recordFailure(p,"android_stop_"+Math.max(0,reason),ticket);
            run.cancel();
        }
        return settings(this).getBoolean("active",false)&&!BabyTransferService.activeRunning(this);
    }
}
