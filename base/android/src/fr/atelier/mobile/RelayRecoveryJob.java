package fr.atelier.mobile;
import android.app.job.*;import java.util.concurrent.*;
/** Deferred network recovery; no prohibited dataSync foreground-service boot start. */
public final class RelayRecoveryJob extends JobService {
 private ExecutorService executor;private Future<?> future;
 @Override public boolean onStartJob(JobParameters p){if(!RelayStore.enabled(this)||RelayService.running)return false;executor=Executors.newSingleThreadExecutor();future=executor.submit(()->{try{new RelayEngine(this).poll();}catch(Exception e){RelayStore.status(this,"Récupération reportée");}finally{if(!Thread.currentThread().isInterrupted())jobFinished(p,false);executor.shutdown();}});return true;}
 @Override public boolean onStopJob(JobParameters p){if(future!=null)future.cancel(true);if(executor!=null)executor.shutdownNow();return RelayStore.enabled(this);}
 @Override public void onDestroy(){if(executor!=null)executor.shutdownNow();super.onDestroy();}
}
