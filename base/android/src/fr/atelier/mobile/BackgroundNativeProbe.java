package fr.atelier.mobile;

import android.app.job.*;
import android.content.*;
import android.os.PersistableBundle;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;

public final class BackgroundNativeProbe extends JobService {
    private static final int JOB_ID=17039;
    private static final String PREFERENCES="native_probe_job";
    private static final Object LOCK=new Object();
    private Future<?> future;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();

    public static String schedule(Context c) {
        synchronized(LOCK){
            SharedPreferences p=prefs(c);
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            if(scheduler==null)return "Planificateur Android indisponible.";
            if(scheduler.getPendingJob(JOB_ID)!=null)return "Un essai est déjà en attente ou en cours.";
            String id=UUID.randomUUID().toString();
            if(!p.edit().putString("id",id).putString("state","queued").putString("report","Essai en attente d’Android.").commit())
                return "Impossible d’enregistrer l’essai.";
            PersistableBundle extras=new PersistableBundle();
            extras.putString("id",id);
            try{
                JobInfo job=new JobInfo.Builder(JOB_ID,new ComponentName(c,BackgroundNativeProbe.class))
                    .setMinimumLatency(5000).setPersisted(true).setRequiresStorageNotLow(true).setExtras(extras).build();
                if(scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS)return "Essai planifié. Tu peux quitter Atelier et revenir consulter le résultat.";
            }catch(RuntimeException ignored){}
            set(p,"error","Android a refusé la planification.");
            return "Android a refusé la planification.";
        }
    }

    public static String status(Context c){
        synchronized(LOCK){
            SharedPreferences p=prefs(c);
            String state=p.getString("state","");
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            if(("running".equals(state)||"queued".equals(state))&&scheduler!=null&&scheduler.getPendingJob(JOB_ID)==null)
                set(p,"interrupted","Essai interrompu par Android. Tu peux en programmer un nouveau.");
            return p.getString("report","Aucun essai en arrière-plan enregistré.");
        }
    }

    public static void cancel(Context c){
        synchronized(LOCK){
            set(prefs(c),"cancelled","Essai annulé.");
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            if(scheduler!=null)scheduler.cancel(JOB_ID);
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        final String id=params.getExtras().getString("id");
        final SharedPreferences p=prefs(this);
        synchronized(LOCK){
            if(!NativeJobState.mayStart(p.getString("state",""),p.getString("id",""),id))return false;
            if(!set(p,"running","Essai en cours."))return false;
        }
        future=worker.submit(()->{
            String result;
            String state;
            try(InputStream dex=getAssets().open("native-probe.dex")){
                File tool=new File(getApplicationInfo().nativeLibraryDir,"libaapt2.so");
                result=NativeEngineProbe.test(tool.toPath(),getCacheDir().toPath(),dex);
                state="done";
            }catch(Exception e){
                result="Échec du test natif : "+e.getClass().getSimpleName()+" — "+String.valueOf(e.getMessage());
                state="error";
            }
            boolean finished=false;
            synchronized(LOCK){
                if(NativeJobState.mayFinish(p.getString("state",""),p.getString("id",""),id)){
                    set(p,state,result);finished=true;
                }
            }
            if(finished)jobFinished(params,false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters p){
        if(future!=null)future.cancel(true);
        synchronized(LOCK){
            SharedPreferences pref=prefs(this);
            if(NativeJobState.mayFinish(pref.getString("state",""),pref.getString("id",""),p.getExtras().getString("id")))
                set(pref,"interrupted","Android a interrompu l’essai. Aucun nouveau lancement automatique.");
        }
        return false;
    }

    @Override public void onDestroy(){worker.shutdownNow();super.onDestroy();}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFERENCES,Context.MODE_PRIVATE);}
    private static boolean set(SharedPreferences p,String state,String report){
        return p.edit().putString("state",state).putString("report",report).commit();
    }
}
