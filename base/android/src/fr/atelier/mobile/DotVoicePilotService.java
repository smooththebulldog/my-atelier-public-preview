package fr.atelier.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import android.speech.tts.*;
import android.media.AudioManager;
import java.util.Locale;
import java.util.ArrayList;

/** Voluntary on-device wake/command session; no boot, remote start or hidden microphone. */
public final class DotVoicePilotService extends Service {
    static final String START="fr.atelier.mobile.dot.pilot.START";
    static final String START_HOME="fr.atelier.mobile.dot.pilot.START_HOME";
    static final String START_SILENT="fr.atelier.mobile.dot.pilot.START_SILENT";
    static final String STOP="fr.atelier.mobile.dot.pilot.STOP";
    static final String CHANNEL="dot_voice_pilot_v1";
    static final int ACTIVE_ID=31568, RESULT_ID=31569;
    private static volatile boolean running;
    private static volatile String status="Inactif. Aucun micro ouvert.";
    static boolean listening(){return running;}
    static String currentStatus(){return status;}
    static final String SENSITIVITY="wake_sensitivity";
    private static volatile VoiceWakeMetrics lastMetrics;
    private VoiceWakeMetrics metrics;
    private int sensitivity;
    static String wakeMetrics(Context c){VoiceWakeMetrics m=lastMetrics;return m==null?"Active le mode silencieux pour mesurer.":m.report(c);}
    private final Handler h=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private volatile boolean done;
    private boolean detected,homeMode,silentMode;
    private SilentWakeDetector wake;
    private final Runnable commandWindow=this::expireCommandWindow;
    private TextToSpeech tts;
    private final VoiceHomeSession homeSession=new VoiceHomeSession();
    private volatile long homeCycle;
    private boolean signalPending;
    private int busyRetries;
    static boolean callMode(Context c){AudioManager a=c.getSystemService(AudioManager.class);return a==null||a.getMode()!=AudioManager.MODE_NORMAL;}
    private boolean pausedForCall;
    private long normalSince;
    private String pendingVoiceResult;
    private final Runnable listenTask=this::listen;
    private final Runnable callGuard=new Runnable(){public void run(){
        if(done||!homeMode||!running)return;
        if(!notificationsVisible()){end("Notification indisponible · écoute arrêtée.");return;}
        if(callMode(DotVoicePilotService.this)){normalSince=0;pauseForCall();}
        else if(pausedForCall&&!detected){
            long now=SystemClock.elapsedRealtime();
            if(normalSince==0)normalSince=now;
            else if(now-normalSince>=1500L)resumeAfterCall();
        }
        if(!done){h.removeCallbacks(this);h.postDelayed(this,500L);}
    }};
    private void pauseForCall(){
        if(done||!running||!homeMode)return;
        if(pausedForCall)return;
        pausedForCall=true;normalSince=0;homeSession.reset();signalPending=false;
        h.removeCallbacks(listenTask);h.removeCallbacks(commandWindow);stopWake();closeRecognizer();
        if(tts!=null){String result=pendingVoiceResult;closeTts();finishHome(result==null?"Retour vocal suspendu.":result,homeCycle);}
        else publish("Écoute suspendue pendant l’appel · reprise quand le micro sera libre.");
    }
    private void resumeAfterCall(){
        if(done||!running||!homeMode||!pausedForCall||detected||callMode(this)||!notificationsVisible())return;
        pausedForCall=false;normalSince=0;homeSession.reset();signalPending=false;busyRetries=0;
        publish("Microphone libre · écoute reprise. Dis « OK Dot ».");
        h.removeCallbacks(listenTask);h.postDelayed(listenTask,150L);
    }
    private int sessions, generation;
    private long deadline, recognizedAt;
    private final Runnable timeout=()->end("Essai terminé : délai atteint, microphone arrêté.");
    private boolean notificationsVisible(){NotificationManager n=getSystemService(NotificationManager.class);return n!=null&&n.areNotificationsEnabled()&&n.getNotificationChannel(CHANNEL)!=null&&n.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;}
    static void ensureChannel(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm!=null)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"OK Dot · essai local",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||STOP.equals(intent.getAction())){end("Écoute arrêtée.");return START_NOT_STICKY;}
        if((!START.equals(intent.getAction())&&!START_HOME.equals(intent.getAction())&&!START_SILENT.equals(intent.getAction()))||running){if(!running)stopSelf();return START_NOT_STICKY;}
        silentMode=START_SILENT.equals(intent.getAction());homeMode=silentMode||START_HOME.equals(intent.getAction());
        if(homeMode&&callMode(this)){end("Micro utilisé en mode communication. Utilise Firebase pendant ton appel.");return START_NOT_STICKY;}
        if(Build.VERSION.SDK_INT<31||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){
            end("Reconnaissance locale indisponible, micro non lancé.");return START_NOT_STICKY;
        }
        ensureChannel(this);NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm==null||!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL)==null||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){end("Notifications indisponibles, essai annulé.");return START_NOT_STICKY;}
        try{
            startForeground(ACTIVE_ID,activeNotification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            running=true;done=false;detected=false;
            sensitivity=Math.max(-1,Math.min(2,intent.getIntExtra(SENSITIVITY,1)));metrics=silentMode?new VoiceWakeMetrics(this,sensitivity):null;if(metrics!=null)lastMetrics=metrics;sessions=0;busyRetries=0;pausedForCall=false;normalSince=0;homeSession.reset();signalPending=false;deadline=SystemClock.elapsedRealtime()+60000;
            nm.cancel(RESULT_ID);publish(homeMode?"Domotique vocale active · dis « OK Dot ».":"Écoute locale active · dis « OK Dot ».");
            if(!homeMode)h.postDelayed(timeout,60000);if(homeMode)h.postDelayed(callGuard,500L);listen();
        }catch(RuntimeException refused){end("Android a refusé le service microphone.");}
        return START_NOT_STICKY;
    }
    private Notification activeNotification(){
        PendingIntent open=PendingIntent.getActivity(this,31568,new Intent(this,DotVoicePilotActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,31569,new Intent(this,DotVoicePilotService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ui_dot_mic).setContentTitle("My Atelier · OK Dot").setContentText(homeMode?status:"Essai local actif · 60 s maximum").setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(0,"Arrêter l’écoute",stop).build();
    }
    private void listen(){
        if(done||detected||!running||recognizer!=null)return;
        if(homeMode&&callMode(this)){pauseForCall();return;}
        if(homeMode&&pausedForCall)return;
        if(silentMode&&!homeSession.armed(SystemClock.elapsedRealtime())){startWake();return;}
        if(!homeMode&&!DotVoicePilotPolicy.retry(sessions,SystemClock.elapsedRealtime(),deadline)){end("Essai terminé, aucun mot-clé reconnu. Microphone arrêté.");return;}
        closeRecognizer();sessions++;final int thisGeneration=++generation;
        try{
            // Explicit on-device service; no generic recognizer or network fallback.
            if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){end("Reconnaissance locale indisponible.");return;}
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean valid(){return !done&&!detected&&running&&thisGeneration==generation&&(homeMode||SystemClock.elapsedRealtime()<deadline);}
                @Override public void onReadyForSpeech(Bundle p){
                    if(!valid()||!homeMode)return;
                    if(homeSession.armed(SystemClock.elapsedRealtime())){
                        if(metrics!=null)metrics.ready();
                        publish("OK Dot entendu · dis ton ordre.");
                        if(signalPending){signalPending=false;if(!silentMode)signalReady();}
                    } else {signalPending=false;publish("Domotique vocale active · dis « OK Dot ».");}
                }
                @Override public void onBeginningOfSpeech(){}
                @Override public void onRmsChanged(float rms){}
                @Override public void onBufferReceived(byte[] bytes){}
                @Override public void onEndOfSpeech(){}
                @Override public void onPartialResults(Bundle b){}
                @Override public void onEvent(int type,Bundle b){}
                @Override public void onError(int error){
                    if(!valid())return;
                    closeRecognizer();
                    if(homeMode&&callMode(DotVoicePilotService.this)){pauseForCall();return;}
                    if(silentMode){if(metrics!=null)metrics.command(false);h.removeCallbacks(commandWindow);homeSession.reset();signalPending=false;busyRetries=0;if(error==SpeechRecognizer.ERROR_NO_MATCH||error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT)next();else end("Reconnaissance de l’ordre indisponible · écoute arrêtée.");}
                    else if(error==SpeechRecognizer.ERROR_NO_MATCH||error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){busyRetries=0;next();}
                    else if(homeMode&&error==SpeechRecognizer.ERROR_RECOGNIZER_BUSY&&++busyRetries<=3)h.postDelayed(listenTask,busyRetries*1000L);
                    else end(error==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE||error==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED?"Modèle vocal français local indisponible ; aucun basculement réseau.":"Reconnaissance locale interrompue (code "+error+"). Microphone arrêté.");
                }
                @Override public void onResults(Bundle b){
                    if(!valid())return;
                    ArrayList<String> results=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String phrase=results!=null&&!results.isEmpty()?results.get(0):null;
                    boolean match=DotVoicePilotPolicy.matches(phrase);
                    closeRecognizer(); // never persist or report recognized speech
                    busyRetries=0;
                    if(homeMode){
                        if(callMode(DotVoicePilotService.this)){pauseForCall();return;}
                        if(silentMode){h.removeCallbacks(commandWindow);if(!homeSession.armed(SystemClock.elapsedRealtime())){homeSession.reset();next();return;}}
                        VoiceHomeSession.Result decision=homeSession.accept(phrase,SystemClock.elapsedRealtime());
                        if(decision.command!=null){if(metrics!=null)metrics.command(true);acceptHome(decision.command);return;}
                        if(metrics!=null)metrics.command(false);
                        if(decision.armed&&silentMode){homeSession.reset();next();return;}
                        if(decision.armed){signalPending=true;publish("OK Dot entendu · attends le signal puis dis ton ordre.");h.postDelayed(listenTask,200L);return;}
                        publish("Commande non reconnue · attente de « OK Dot ».");
                        next();
                    }else if(match)accept();else next();
                }
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"fr-FR");
            request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            request.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            request.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            recognizer.startListening(request);
        }catch(RuntimeException e){end("Impossible de démarrer la reconnaissance locale.");}
    }
    private void expireCommandWindow(){if(!done&&silentMode){if(metrics!=null)metrics.command(false);homeSession.reset();signalPending=false;closeRecognizer();h.removeCallbacks(listenTask);h.postDelayed(listenTask,200L);}}
    private void startWake(){
        if(done||!running||pausedForCall||detected||wake!=null)return;
        publish("Attente silencieuse · dis « OK Dot ».");
        wake=new SilentWakeDetector(this,sensitivity,metrics,(source,heard,cancelled,failed)->h.post(()->{
            if(wake!=source)return;wake=null;
            if(done||!running||detected)return;
            if(callMode(this)){pauseForCall();return;}
            if(pausedForCall)return;
            if(failed){end("Détecteur local indisponible. Réactive le mode classique si nécessaire.");return;}
            if(heard&&!cancelled){
                if(metrics!=null)metrics.wake();
                homeSession.accept("OK Dot",SystemClock.elapsedRealtime());signalPending=false;
                publish("OK Dot détecté · attends le signal Android, puis dis ton ordre.");
                h.removeCallbacks(commandWindow);h.postDelayed(commandWindow,VoiceHomeSession.WINDOW_MS);
                h.postDelayed(listenTask,150L);
            }else h.postDelayed(listenTask,200L);
        }));
        wake.start();
    }
    private void stopWake(){SilentWakeDetector detector=wake;if(detector!=null)detector.cancel();}
    private void next(){if(!homeMode&&!DotVoicePilotPolicy.retry(sessions,SystemClock.elapsedRealtime(),deadline))end("Essai terminé, mot-clé non détecté. Microphone arrêté.");else h.postDelayed(listenTask,homeMode?650L:500L);}
    private void signalReady(){
        if(done||callMode(this))return;
        try{
            android.media.ToneGenerator tone=new android.media.ToneGenerator(AudioManager.STREAM_NOTIFICATION,25);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,90);
            // Independent timeout releases the tone even when the session is stopped.
            new Handler(Looper.getMainLooper()).postDelayed(tone::release,180L);
        }catch(RuntimeException refused){}
    }
    private void accept(){
        if(done||detected||homeMode)return;detected=true;recognizedAt=SystemClock.elapsedRealtime();h.removeCallbacks(timeout);
        closeRecognizer();publish("OK Dot détecté · microphone libéré.");
        // Give the recognition service time to relinquish its input before launching ChatGPT.
        h.postDelayed(()->{
            if(done)return;
            int result=DotVoicePilotActivity.detectedWhileVisible();
            end(result==1?"OK Dot détecté ; ouverture de notre conversation demandée.":result==2?"OK Dot détecté ; lien Dot indisponible ou refusé.":"OK Dot détecté ; touche la notification pour ouvrir Dot.");
            if(result==0)postResult();
        },350);
    }
    private void acceptHome(VoiceHomePolicy.Command command){
        if(done||detected)return;
        if(callMode(this)){pauseForCall();return;}
        detected=true;h.removeCallbacks(timeout);h.removeCallbacks(listenTask);h.removeCallbacks(commandWindow);stopWake();
        closeRecognizer();
        publish("Commande domotique reconnue · microphone libéré.");
        // One explicit action at a time; no replay. On uncertain timeout, stop rather than overlap.
        long cycle=++homeCycle;
        h.postDelayed(()->{if(!done&&cycle==homeCycle)end("Commande non confirmée. Écoute arrêtée pour éviter un doublon.");},40000L);
        new Thread(()->{
            String result=VoiceHomeExecutor.execute(this,command,()->!done&&cycle==homeCycle&&!callMode(this));
            h.post(()->{if(!done&&cycle==homeCycle)speakHome(result,cycle);});
        },"voice-home-local").start();
    }
    private void speakHome(String result,long cycle){
        if(done||cycle!=homeCycle)return;
        pendingVoiceResult=result;publish(result);
        if(callMode(this)||pausedForCall){finishHome(result,cycle);return;}
        try{
            tts=new TextToSpeech(this,code->h.post(()->{
                if(done||cycle!=homeCycle||tts==null)return;
                try{
                    if(code!=TextToSpeech.SUCCESS||callMode(this)){finishHome(result,cycle);return;}
                    android.speech.tts.Voice chosen=null;
                    java.util.Set<android.speech.tts.Voice> voices=tts.getVoices();
                    if(voices!=null)for(android.speech.tts.Voice voice:voices)
                        if("fr".equals(voice.getLocale().getLanguage())&&!voice.isNetworkConnectionRequired()){chosen=voice;break;}
                    if(chosen==null||tts.setVoice(chosen)!=TextToSpeech.SUCCESS){finishHome(result,cycle);return;}
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                        @Override public void onStart(String id){}
                        @Override public void onDone(String id){h.post(()->finishHome(result,cycle));}
                        @Override public void onError(String id){h.post(()->finishHome(result,cycle));}
                    });
                    if(tts.speak(VoiceHomePolicy.spokenFeedback(result),TextToSpeech.QUEUE_FLUSH,null,"local-result")!=TextToSpeech.SUCCESS)finishHome(result,cycle);
                }catch(RuntimeException refused){finishHome(result,cycle);}
            }));
            h.postDelayed(()->finishHome(result,cycle),8000L);
        }catch(RuntimeException refused){finishHome(result,cycle);}
    }
    private void finishHome(String result,long cycle){
        if(done||cycle!=homeCycle)return;
        homeCycle++; // invalidates both the old TTS callback and command timeout.
        closeTts();pendingVoiceResult=null;
        detected=false;homeSession.reset();signalPending=false;busyRetries=0;
        if(!notificationsVisible()){end(result+" Écoute arrêtée.");return;}
        if(callMode(this)||pausedForCall){
            pausedForCall=true;normalSince=0;
            publish(result+" · écoute suspendue jusqu’à la fin de l’appel.");
        }else{
            publish(result+" · dis « OK Dot » pour une autre commande.");
            h.removeCallbacks(listenTask);h.postDelayed(listenTask,750L);
        }
        h.removeCallbacks(callGuard);h.postDelayed(callGuard,500L);
    }
    private void closeTts(){TextToSpeech engine=tts;tts=null;if(engine!=null){try{engine.stop();engine.shutdown();}catch(RuntimeException ignored){}}}
    private void postResult(){
        Intent i=new Intent(this,DotVoicePilotActivity.class).setAction(DotVoicePilotActivity.LAUNCH).putExtra(DotVoicePilotActivity.WHEN,recognizedAt);
        PendingIntent open=PendingIntent.getActivity(this,31570,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action.Builder action=new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,R.drawable.ui_dot_mic),"Ouvrir Dot",open);
        if(Build.VERSION.SDK_INT>=31)action.setAuthenticationRequired(true);
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ui_dot_mic).setContentTitle("My Atelier · OK Dot détecté").setContentText("Appuie pour ouvrir Dot, après déverrouillage si nécessaire.").setAutoCancel(true).setTimeoutAfter(120000).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(action.build()).build();
        NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.notify(RESULT_ID,n);
    }
    private void publish(String text){status=text;DotVoicePilotActivity.report(text);if(homeMode&&running){NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)try{nm.notify(ACTIVE_ID,activeNotification());}catch(RuntimeException ignored){}}}
    private void closeRecognizer(){
        generation++;
        SpeechRecognizer r=recognizer;recognizer=null;
        if(r!=null){try{r.cancel();}catch(RuntimeException ignored){}try{r.destroy();}catch(RuntimeException ignored){}}
    }
    private void end(String text){
        if(done)return;done=true;running=false;h.removeCallbacksAndMessages(null);if(metrics!=null)metrics.stop(this);stopWake();closeRecognizer();closeTts();
        publish(text);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){if(!done){done=true;running=false;h.removeCallbacksAndMessages(null);if(metrics!=null)metrics.stop(this);stopWake();closeRecognizer();closeTts();publish("Écoute arrêtée.");stopForeground(STOP_FOREGROUND_REMOVE);}super.onDestroy();}
}
