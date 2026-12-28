package fr.atelier.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.net.Uri;
import android.content.pm.LauncherApps;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.widget.*;
import java.lang.ref.WeakReference;

/** Explicitly enabled, one-minute on-device pilot. No remote or automatic startup. */
public final class DotVoicePilotActivity extends Activity {
    private static WeakReference<DotVoicePilotActivity> active=new WeakReference<>(null);
    static final String LAUNCH="fr.atelier.mobile.dot.pilot.LAUNCH";
    static final String WHEN="detected_elapsed";
    private final Handler h=new Handler(Looper.getMainLooper());
    private boolean resumed, pending, opened;
    private long deadline;
    private TextView status;
    private Spinner sensitivity;
    private final Runnable tick=this::checkPending;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(20),dp(20),dp(20));
        TextView title=new TextView(this);title.setText("OK Dot · ouverture vocale");title.setTextSize(24);box.addView(title);
        TextView intro=new TextView(this);
        intro.setText("Dis « OK Dot » : My Atelier ouvre notre conversation Dot. Touche ensuite le téléphone pour appeler. Écoute locale de 60 secondes maximum et trois essais ; micro activé uniquement après ton appui. Aucun enregistrement conservé. Écran verrouillé : notification avec authentification.");
        intro.setTextSize(15);box.addView(intro);
        status=new TextView(this);status.setTextSize(16);status.setPadding(0,dp(16),0,dp(16));box.addView(status);
        button(box,"Tester ouverture Dot",()->{if(stopBeforeManual())return;openDot();});
        button(box,"Activer OK Dot · 60 secondes",()->startPilot(false));
        TextView local=new TextView(this);local.setText("Domotique vocale : dis « OK Dot », attends le bip ou « dis ton ordre », puis « allume le Chromecast ». Tu peux aussi dire la phrase complète. Après la réponse, dis à nouveau OK Dot. Écoute volontaire jusqu’à arrêt, sans relance au démarrage ; Android peut interrompre l’écoute. Pendant un appel, utilise Firebase ; si le service reste actif, l’écoute reprend ensuite. Aucun contrôle de prises, de serrures ou de chauffage.");local.setTextSize(15);box.addView(local);
        button(box,"Activer la domotique vocale · jusqu’à arrêt",()->startPilot(true));
        TextView silent=new TextView(this);silent.setText("Mode silencieux Vosk : dis seulement « OK Dot », attends le signal Android, puis donne ton ordre. Le détecteur français fonctionne hors ligne. Le mode classique reste disponible.");silent.setTextSize(15);box.addView(silent);
        TextView tune=new TextView(this);tune.setText("Sensibilité du mot-clé (appliquée au prochain démarrage)");box.addView(tune);
        sensitivity=new Spinner(this);
        String[] modes={"Sans filtre (référence)","Sensible","Équilibré · recommandé","Strict"};
        sensitivity.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,modes));
        sensitivity.setSelection(Math.max(0,Math.min(3,configuredWakeMode(this))));
        box.addView(sensitivity);
        button(box,"Activer la domotique vocale silencieuse",()->startPilot(true,true));
        button(box,"Mesures de l’écoute silencieuse",()->new AlertDialog.Builder(this).setTitle("Diagnostic Vosk").setMessage(DotVoicePilotService.wakeMetrics(this)).setPositiveButton("Fermer",null).show());
        button(box,"Arrêter l’écoute",this::stopPilot);
        button(box,"Diagnostiquer les accès publics",this::diagnose);
        button(box,"Tester la commande vocale publique",()->{if(stopBeforeManual())return;testVoiceCommand();});
        button(box,"Retour à My Atelier",this::finish);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);setContentView(scroll);
        update(DotVoicePilotService.currentStatus());
        if(b==null&&LAUNCH.equals(getIntent().getAction())){
            long detected=getIntent().getLongExtra(WHEN,-1),now=SystemClock.elapsedRealtime();
            if(detected>=0&&now>=detected&&now-detected<=120000){pending=true;deadline=now+6000;update("Ouverture de notre conversation Dot…");}
            else update("Détection expirée. Lance un nouvel essai.");
        }
    }
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private void button(LinearLayout box,String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setOnClickListener(v->action.run());box.addView(b,new LinearLayout.LayoutParams(-1,-2));}
    @Override protected void onResume(){super.onResume();resumed=true;active=new WeakReference<>(this);if(pending)queue();}
    @Override protected void onPause(){resumed=false;h.removeCallbacks(tick);if(active.get()==this)active.clear();super.onPause();}
    @Override protected void onDestroy(){h.removeCallbacks(tick);if(active.get()==this)active.clear();super.onDestroy();}
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f&&pending&&resumed)queue();}
    private void queue(){h.removeCallbacks(tick);h.postDelayed(tick,100);}
    private void checkPending(){
        if(!resumed||!pending||opened||isFinishing())return;
        if(SystemClock.elapsedRealtime()>=deadline){pending=false;update("Déverrouille le téléphone et réessaie avec le bouton.");return;}
        if(!canOpen()){queue();return;}
        pending=false;openDot();
    }
    private void update(String value){if(status!=null)status.setText(value);}
    static void report(String text){DotVoicePilotActivity a=active.get();if(a!=null&&a.resumed)a.update(text);}
    private boolean canOpen(){
        KeyguardManager km=getSystemService(KeyguardManager.class);
        return DotVoicePilotPolicy.launch(resumed,hasWindowFocus(),km==null||km.isKeyguardLocked(),km==null||km.isDeviceLocked(),true);
    }
    /** Only the visible Activity may launch; no background activity workaround. */
    static int detectedWhileVisible(){
        DotVoicePilotActivity a=active.get();
        if(a==null||!a.canOpen())return 0;
        return a.openDot()?1:2;
    }
    private Intent dotIntent(){return new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/dots")).setPackage("com.openai.chatgpt");}
    private Intent voiceIntent(){return new Intent(Intent.ACTION_VOICE_COMMAND).setPackage("com.openai.chatgpt");}
    private boolean publicHandler(Intent intent){
        try{
            android.content.pm.ResolveInfo info=getPackageManager().resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY);
            return info!=null&&info.activityInfo!=null&&"com.openai.chatgpt".equals(info.activityInfo.packageName)&&info.activityInfo.exported&&info.activityInfo.enabled&&
                (info.activityInfo.permission==null||checkSelfPermission(info.activityInfo.permission)==PackageManager.PERMISSION_GRANTED);
        }catch(RuntimeException refused){return false;}
    }
    private boolean openDot(){
        if(!canOpen()){update("Déverrouille le téléphone avant d’ouvrir Dot.");return false;}
        Intent intent=dotIntent();
        if(!publicHandler(intent)){update("Lien Dot non exposé par ChatGPT ; aucune autre conversation ouverte.");return false;}
        try{
            if(!canOpen())return false;
            opened=true;update("Ouverture de la conversation Dot demandée, appel manuel.");
            startActivity(intent);return true;
        }catch(RuntimeException refused){opened=false;update("Android n’a pas autorisé l’ouverture de Dot.");return false;}
    }
    private boolean stopBeforeManual(){
        if(DotVoicePilotService.listening()){stopPilot();update("Écoute arrêtée. Retouche le bouton pour lancer le test.");return true;}
        return false;
    }
    private String availability(Intent i){return publicHandler(i)?"accès déclaré":"non exposé ou protégé";}
    private void diagnose(){
        String version="indisponible";try{version=getPackageManager().getPackageInfo("com.openai.chatgpt",0).versionName;}catch(Exception ignored){}
        boolean launcher=false;try{LauncherApps apps=getSystemService(LauncherApps.class);launcher=apps!=null&&apps.hasShortcutHostPermission();}catch(RuntimeException ignored){}
        String diagnostic="ChatGPT : "+version+"\nLien Dot : "+availability(dotIntent())+
            "\nACTION_ASSIST : "+availability(new Intent(Intent.ACTION_ASSIST).setPackage("com.openai.chatgpt"))+
            "\nACTION_VOICE_COMMAND : "+availability(voiceIntent())+
            "\nHôte de raccourcis : "+(launcher?"oui":"non")+
            "\nUn accès déclaré ne prouve pas l’appel Dot. Aucun raccourci privé ni privilège demandé.";
        new AlertDialog.Builder(this).setTitle("Accès publics ChatGPT").setMessage(diagnostic).setPositiveButton("Fermer",null).show();
    }
    private void testVoiceCommand(){
        if(!canOpen()){update("Déverrouille le téléphone avant le test.");return;}
        Intent intent=voiceIntent();
        if(!publicHandler(intent)){update("ACTION_VOICE_COMMAND non exposée par ChatGPT. Aucun lancement.");return;}
        try{
            if(!canOpen())return;
            update("ACTION_VOICE_COMMAND transmise. Vérifie si ChatGPT ouvre un appel classique ou Dot.");
            startActivity(intent);
        }catch(RuntimeException refused){update("Android a refusé la commande vocale publique.");}
    }
    private static int configuredWakeMode(Activity a){return Math.max(0,Math.min(3,a.getSharedPreferences("DotVoicePilotActivity",MODE_PRIVATE).getInt("wake_mode",2)));}
    static boolean startSilentShortcut(Activity a,boolean resumed,int micRequest,int noticeRequest,java.util.function.Consumer<String> report){
        if(DotVoicePilotService.callMode(a)){report.accept("Conversation audio active : utilise Firebase pendant l’appel.");return false;}
        if(DotVoicePilotService.listening()){report.accept("Écoute déjà active.");return false;}
        if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(a)){report.accept("Reconnaissance strictement locale indisponible.");return false;}
        if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},micRequest);return false;}
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},noticeRequest);return false;}
        NotificationManager nm=a.getSystemService(NotificationManager.class);DotVoicePilotService.ensureChannel(a);
        NotificationChannel channel=nm==null?null:nm.getNotificationChannel(DotVoicePilotService.CHANNEL);
        if(nm==null||!nm.areNotificationsEnabled()||channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE){report.accept("Active les notifications pour garder le contrôle du micro.");return false;}
        KeyguardManager km=a.getSystemService(KeyguardManager.class);
        if(!DotVoicePilotPolicy.launch(resumed,a.hasWindowFocus(),km==null||km.isKeyguardLocked(),km==null||km.isDeviceLocked(),true)){report.accept("Déverrouille le téléphone avant d’activer l’écoute.");return false;}
        try{a.startForegroundService(new Intent(a,DotVoicePilotService.class).setAction(DotVoicePilotService.START_SILENT).putExtra(DotVoicePilotService.SENSITIVITY,configuredWakeMode(a)-1));report.accept("Démarrage de l’écoute silencieuse…");return true;}
        catch(RuntimeException denied){report.accept("Android a refusé le lancement du micro.");return false;}
    }
    private void startPilot(boolean home){startPilot(home,false);}
    private void startPilot(boolean home,boolean silent){
        if(home&&DotVoicePilotService.callMode(this)){update("Conversation audio active : utilise Firebase pendant l’appel.");return;}
        if(DotVoicePilotService.listening()){update("Écoute déjà active. Arrête-la avant de changer de mode.");return;}
        if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){update("Reconnaissance strictement locale indisponible sur cet appareil. Aucun mode en ligne utilisé.");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},71);return;
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},72);return;
        }
        NotificationManager nm=getSystemService(NotificationManager.class);
        DotVoicePilotService.ensureChannel(this);
        NotificationChannel channel=nm==null?null:nm.getNotificationChannel(DotVoicePilotService.CHANNEL);
        if(nm==null||!nm.areNotificationsEnabled()||channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE){
            update("Active les notifications de cet essai pour garder le contrôle du micro.");return;
        }
        if(!canOpen()){update("Ouvre l’essai sur l’écran déverrouillé.");return;}
        try{Intent start=new Intent(this,DotVoicePilotService.class).setAction(silent?DotVoicePilotService.START_SILENT:home?DotVoicePilotService.START_HOME:DotVoicePilotService.START);
            if(silent){int mode=sensitivity.getSelectedItemPosition();getPreferences(MODE_PRIVATE).edit().putInt("wake_mode",mode).apply();start.putExtra(DotVoicePilotService.SENSITIVITY,mode-1);}
            startForegroundService(start);update("Démarrage de l’écoute locale…");}
        catch(RuntimeException denied){update("Android a refusé le lancement du micro.");}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){
        super.onRequestPermissionsResult(code,p,grants);
        if(code==71||code==72)update(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED?"Autorisation accordée. Touche Activer OK Dot pour lancer l’écoute.":"Autorisation refusée ; le micro reste désactivé.");
    }
    private void stopPilot(){
        stopService(new Intent(this,DotVoicePilotService.class));
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm!=null)nm.cancel(DotVoicePilotService.RESULT_ID);
        pending=false;h.removeCallbacks(tick);update("Écoute arrêtée.");
    }
}
