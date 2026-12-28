package fr.atelier.mobile;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.*;
import java.util.concurrent.Future;

/** Explicitly enabled, visible dataSync session. Android may stop this bounded service. */
public final class BabyTransferService extends Service {
    private static final String CHANNEL="baby_release",STOP="fr.atelier.mobile.STOP_ACTIVE_MODE";
    private static final int NOTICE=31120;
    private static final String ENABLED="active_mode_enabled";
    private static volatile boolean running;
    private static volatile BabyTransferService instance;
    private boolean pushBuild;
    /** Never starts a new service from a push. Reuses the active session safely. */
    static boolean kick(Context c,boolean build){BabyTransferService service=instance;if(service==null||!activeRunning(c)||!canRun(c))return false;service.handler.post(()->{if(service.stopped||!activeRunning(service)||!canRun(service))return;
        if(service.statusTask==null||service.statusTask.isDone())service.statusTask=DriveStatusJob.activePoll(service.getApplicationContext());else try{DriveStatusJob.now(service);}catch(RuntimeException deferred){}
        if(build){if(service.task==null)service.beginWork();else service.pushBuild=true;}
    });return true;}
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Future<?> task,statusTask;
    private android.os.PowerManager.WakeLock wake;
    private boolean stopped;
    static boolean enabled(Context c){return DrivePullJob.settings(c).getBoolean(ENABLED,false);}
    static boolean activeRunning(Context c){return running&&enabled(c);}
    static boolean notificationsAllowed(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(CHANNEL);
        return nm.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    static boolean canRun(Context c){
        return ActiveSessionPolicy.canRun(enabled(c),DrivePullJob.settings(c).getBoolean("active",false),
            !ProjectGrant.projects(c).isEmpty(),notificationsAllowed(c));
    }
    static String label(Context c){
        if(!enabled(c))return "Mode Atelier actif désactivé";
        return activeRunning(c)?"Mode Atelier actif · vérification régulière":"Mode Atelier actif autorisé · service en pause";
    }
    static void enable(Activity a){
        if(!DrivePullJob.settings(a).getBoolean("active",false)||ProjectGrant.projects(a).isEmpty())
            throw new IllegalArgumentException("Autorise d’abord un projet dans le relais Drive.");
        if(!notificationsAllowed(a))throw new IllegalArgumentException("Autorise les notifications My Atelier.");
        if(!DrivePullJob.settings(a).edit().putBoolean(ENABLED,true).commit())throw new IllegalStateException("Enregistrement impossible.");
        try{a.startForegroundService(new Intent(a,BabyTransferService.class));}
        catch(RuntimeException e){DrivePullJob.settings(a).edit().putString("service_stop","démarrage refusé par Android").putLong("service_stop_at",System.currentTimeMillis()/1000).apply();}
    }
    static void disable(Context c){
        DrivePullJob.settings(c).edit().putBoolean(ENABLED,false).commit();
        c.stopService(new Intent(c,BabyTransferService.class));
    }
    /** Called only by a visible Activity; not by the boot receiver or a remote ticket. */
    static void resumeFromVisible(Activity a){
        if(!canRun(a)||running)return;
        try{a.startForegroundService(new Intent(a,BabyTransferService.class));}
        catch(RuntimeException e){DrivePullJob.settings(a).edit().putString("service_stop","démarrage refusé par Android").putLong("service_stop_at",System.currentTimeMillis()/1000).apply();}
    }
    private Notification notice(){
        Intent open=new Intent(this,MainActivity.class);
        Intent stop=new Intent(this,BabyTransferService.class).setAction(STOP);
        PendingIntent page=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent end=PendingIntent.getService(this,31120,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(enabled(this)?"My Atelier · mode actif":"My Atelier · Release")
            .setContentText(enabled(this)?"Relais Drive et compilation locale":"Compilation et publication Drive en cours")
            .setContentIntent(page).addAction(DotCallActivity.notificationAction(this)).addAction(0,"Arrêter le mode actif",end).setOnlyAlertOnce(true).setOngoing(true).build();
    }
    public IBinder onBind(Intent intent){return null;}
    public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null&&STOP.equals(intent.getAction())){stopped=true;disable(this);stopSelf();return START_NOT_STICKY;}
        if(running){
            if(enabled(this)&&canRun(this)){
                startForeground(NOTICE,notice());
                DrivePullJob.settings(this).edit().putBoolean("active_mode_running",true).apply();
                handler.removeCallbacks(tick);handler.post(tick);
            }
            return START_NOT_STICKY;
        }
        if(enabled(this)&&!canRun(this)){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Compilation Atelier",NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null,null);channel.enableVibration(false);nm.createNotificationChannel(channel);
        try{startForeground(NOTICE,notice());}
        catch(RuntimeException refused){DrivePullJob.settings(this).edit().putString("service_stop","démarrage refusé par Android").putLong("service_stop_at",System.currentTimeMillis()/1000).apply();stopSelf();return START_NOT_STICKY;}
        running=true;stopped=false;instance=this;
        DrivePullJob.settings(this).edit().putBoolean("active_mode_running",enabled(this)).remove("service_stop").apply();
        handler.post(tick);
        return START_NOT_STICKY;
    }
    private void beginWork(){
        wake=getSystemService(android.os.PowerManager.class).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"Atelier:release");
        wake.acquire(75*60*1000L);
        task=DrivePullJob.foreground(getApplicationContext(),()->handler.post(()->{
            releaseWake();task=null;
            if(stopped)return;
            if(!enabled(this)){stopSelf();return;}
            if(pushBuild&&canRun(this)){pushBuild=false;beginWork();}
        }));
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(stopped)return;
            boolean mode=enabled(BabyTransferService.this);
            if(mode&&!canRun(BabyTransferService.this)){stopSelf();return;}
            if(mode){
                DrivePullJob.settings(BabyTransferService.this).edit().putLong("active_last_poll",System.currentTimeMillis()/1000).apply();
                // Do not wait for a long local build to reply to a status request, and do not queue duplicates.
                if(statusTask==null||statusTask.isDone())statusTask=DriveStatusJob.activePoll(getApplicationContext());
            }
            if(task==null)beginWork();
            if(mode)handler.postDelayed(this,ActiveSessionPolicy.nextDelay(SystemClock.elapsedRealtime(),0));
        }
    };
    public void onTimeout(int id,int type){
        DrivePullJob.settings(this).edit().putString("service_stop","limite Android").putLong("service_stop_at",System.currentTimeMillis()/1000).commit();
        stopped=true;handler.removeCallbacksAndMessages(null);stopSelf();
    }
    private void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();wake=null;}
    public void onDestroy(){
        stopped=true;running=false;if(instance==this)instance=null;handler.removeCallbacksAndMessages(null);
        if(task!=null)task.cancel(true);
        if(statusTask!=null)statusTask.cancel(true);
        releaseWake();DrivePullJob.settings(this).edit().putBoolean("active_mode_running",false).apply();
        // Resume staged local work via the independent no-network scheduler
        // if Android stops the foreground service; do not start a new service.
        try{DrivePullJob.restore(this);}catch(RuntimeException ignored){}
        super.onDestroy();
    }
}
