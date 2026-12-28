package fr.atelier.mobile;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;
public final class DotCallActivity extends Activity {
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::checkUnlock;
    private long deadline;
    private boolean resumed,done;
    static Notification.Action notificationAction(Context c){
        PendingIntent launch=PendingIntent.getActivity(c,31564,new Intent(c,DotCallActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action.Builder b=new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c,R.drawable.ui_dot_mic),"Ouvrir Dot",launch);
        if(Build.VERSION.SDK_INT>=31)b.setAuthenticationRequired(true);
        return b.build();
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){done=true;finish();return;}
        deadline=SystemClock.elapsedRealtime()+6000;
        TextView message=new TextView(this);message.setText("Ouverture de Dot…");message.setGravity(Gravity.CENTER);message.setTextSize(16);setContentView(message);
    }
    @Override protected void onResume(){super.onResume();resumed=true;queue(0);}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused&&resumed)queue(0);}
    @Override protected void onPause(){resumed=false;h.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){done=true;h.removeCallbacks(tick);super.onDestroy();}
    private void queue(long delay){if(done||!resumed||isFinishing())return;h.removeCallbacks(tick);h.postDelayed(tick,delay);}
    private void checkUnlock(){
        if(done||!resumed||isFinishing()||isDestroyed())return;
        KeyguardManager km=getSystemService(KeyguardManager.class);
        // Notification authentication is handled by Android. Wait for keyguard dismissal and focus;
        // never force, bypass or initiate an unlock. Unknown lock state is treated as locked.
        boolean keyguardLocked=km==null||km.isKeyguardLocked(),deviceLocked=km==null||km.isDeviceLocked();
        int result=DotUnlockPolicy.decide(resumed,hasWindowFocus(),keyguardLocked,deviceLocked,SystemClock.elapsedRealtime(),deadline);
        if(result==DotUnlockPolicy.WAIT){queue(100);return;}
        done=true;h.removeCallbacks(tick);
        if(result==DotUnlockPolicy.EXPIRE){Toast.makeText(this,"Déverrouille le téléphone puis touche Ouvrir Dot.",Toast.LENGTH_LONG).show();finish();return;}
        try{
            Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/dots")).setPackage("com.openai.chatgpt").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(i.resolveActivity(getPackageManager())==null)i=getPackageManager().getLaunchIntentForPackage("com.openai.chatgpt");
            if(i==null)throw new IllegalStateException("ChatGPT indisponible");
            // Recheck immediately before the single navigation.
            if(km!=null&&!km.isKeyguardLocked()&&!km.isDeviceLocked()&&hasWindowFocus()&&resumed)startActivity(i);
            else Toast.makeText(this,"Réessaie après le déverrouillage.",Toast.LENGTH_SHORT).show();
        }catch(RuntimeException refused){Toast.makeText(this,"ChatGPT indisponible. Aucun appel lancé.",Toast.LENGTH_LONG).show();}
        finish();
    }
}
