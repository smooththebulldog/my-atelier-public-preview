package fr.atelier.mobile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class InstallDiagnosticReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){InstallDiagnostic.receive(c,i);}
}
