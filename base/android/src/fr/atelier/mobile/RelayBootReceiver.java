package fr.atelier.mobile;
import android.content.*;
/** Runs only after Android delivers boot-completed (normally after first unlock). */
public final class RelayBootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){String action=i.getAction();if(!Intent.ACTION_BOOT_COMPLETED.equals(action)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))return;PendingApkInstall.sweep(c);DriveStatusJob.restore(c);DrivePullJob.restore(c);if(RelayStore.enabled(c)){if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))RelayStore.prefs(c).edit().remove("last_heartbeat").remove("ready_comment").apply();RelayStore.status(c,"Redémarrage · tentative de reprise");RelayService.start(c);}}
}
