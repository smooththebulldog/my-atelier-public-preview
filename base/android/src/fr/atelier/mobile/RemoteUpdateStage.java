package fr.atelier.mobile;
import android.app.job.*;import android.content.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;
/** Signed direct update: download in a network-constrained job, never opens Android UI. */
public final class RemoteUpdateStage extends JobService {
 private static final int JOB=31243;private static final AtomicBoolean ACTIVE=new AtomicBoolean();
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor();private Future<?> task;
 static boolean active(){return ACTIVE.get();}
 static void schedule(Context c){
  if(MainActivity.isUpdateVisible()||!RemoteUpdate.allowed(c,RemoteUpdate.account(c))||active()||RemoteUpdate.direct(c,RemoteUpdate.account(c))==null)return;
  if("ready_to_install".equals(RemoteUpdate.prefs(c).getString("last_state","")))return;
  JobScheduler js=c.getSystemService(JobScheduler.class);if(js==null||js.getPendingJob(JOB)!=null)return;
  js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,RemoteUpdateStage.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).setBackoffCriteria(30000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
 }
 @Override public boolean onStartJob(JobParameters p){
  final Context c=getApplicationContext();final String a=RemoteUpdate.account(c);final RemoteUpdateTicket t=RemoteUpdate.direct(c,a);
  if(t==null||MainActivity.isUpdateVisible()||!RemoteUpdate.allowed(c,a)||!RemoteUpdate.idle(c)||active())return false;
  task=WORK.submit(()->{if(!ACTIVE.compareAndSet(false,true)){jobFinished(p,false);return;}boolean retry=false;boolean staged=false;try{
    RemoteUpdate.preparing(c,t);LocalApk.Info info=AtelierUpdate.prepare(c,t);
    if(info!=null&&!Thread.currentThread().isInterrupted()&&RemoteUpdate.allowed(c,a)&&t.valid(System.currentTimeMillis()/1000,RemoteUpdate.current(c)))staged=true;
   }catch(AtelierUpdate.DirectRequired waiting){RemoteUpdate.state(c,"waiting_direct_file");retry=RemoteUpdate.allowed(c,a)&&RemoteUpdate.direct(c,a)!=null;}
    catch(InterruptedException stopped){Thread.currentThread().interrupt();}
    catch(Exception e){RemoteUpdate.state(c,"prepare_failed_"+e.getClass().getSimpleName());retry=RemoteUpdate.allowed(c,a)&&RemoteUpdate.direct(c,a)!=null;}
   finally{ACTIVE.set(false);if(!Thread.currentThread().isInterrupted()){if(staged)RemoteUpdate.staged(c,a,t);jobFinished(p,retry);}}});return true;
 }
 @Override public boolean onStopJob(JobParameters p){if(task!=null)task.cancel(true);return RemoteUpdate.direct(this,RemoteUpdate.account(this))!=null&&RemoteUpdate.allowed(this,RemoteUpdate.account(this));}
}
