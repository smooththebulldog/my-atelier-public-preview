package fr.atelier.mobile;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends Activity {
    private static final int CHOOSE_GOOGLE=204, PICK_BABY=205;
    private static final int UPDATE_PERMISSION=645, PENDING_APK_INSTALL=647, REMOTE_UPDATE_INSTALL=648, INSTALL_DIAG_PICK=649, APK_READ_ONLY=731;
    private final Handler pendingApkHandler=new Handler(Looper.getMainLooper());
    private final Runnable pendingApkTick=new Runnable(){public void run(){if(!updateVisible||isDestroyed())return;pollPendingApk();pendingApkHandler.postDelayed(this,12000L);}};
    private volatile boolean updateVisible=false;
    private static volatile boolean foregroundVisible;
    static boolean isUpdateVisible(){return foregroundVisible;}
    private boolean updatePermissionFlow=false,resumeUpdateInstall=false;
    private RemoteUpdateTicket remoteRequest;private String remoteAccount="";private long remoteRetryAt;
    private final Handler remoteUpdateHandler=new Handler(Looper.getMainLooper());
    private final Runnable remoteUpdateTick=new Runnable(){public void run(){if(!updateVisible||isDestroyed())return;pollRemoteUpdate();remoteUpdateHandler.postDelayed(this,60000L);}};
    private static final int PICK_REFERENCE=101,PICK_CANDIDATE=102,PICK_KEY=103,EXPORT=104,DRIVE_CONSENT=105;
    private static final int BG=0xff0b111c,CARD=0xff182331,TEXT=0xfff4f7fb,MUTED=0xffb3c1d1,ACCENT=0xff38a8ff;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout root,body;private TextView logView,status,selection,driveStatusView;private boolean driveChecking=false;private StringBuilder journal=new StringBuilder();
    private EditText repo,workflow,branch,slug,def,ghToken,ciToken,alias,pass,keypass,command;private Button signButton;
    private File reference,candidate,keystore,result,jobDir;private String sessionGh="",sessionCi="";private boolean busy=false;private int tab=0;private android.content.SharedPreferences prefs;
    private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private TextView text(String value,int sp,int color,boolean bold){TextView v=new TextView(this);v.setText(value);v.setTextSize(sp);v.setTextColor(color);if(bold)v.setTypeface(null,Typeface.BOLD);return v;}
    private GradientDrawable bg(int color,int radius){GradientDrawable value=new GradientDrawable();value.setColor(color);value.setCornerRadius(dp(radius));return value;}
    private void add(LinearLayout parent,View child,int margin){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(margin);parent.addView(child,lp);}
    private LinearLayout panel(String title){
        LinearLayout shell=new LinearLayout(this);shell.setOrientation(1);shell.setPadding(dp(14),dp(9),dp(14),dp(9));shell.setBackground(bg(CARD,16));add(body,shell,10);
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);heading.setMinimumHeight(dp(44));add(shell,heading,0);
        TextView name=text(title,17,TEXT,true);heading.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=text("",20,ACCENT,true);arrow.setGravity(Gravity.CENTER);heading.addView(arrow,new LinearLayout.LayoutParams(dp(40),dp(44)));
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);add(shell,box,0);
        android.content.SharedPreferences layout=getSharedPreferences("atelier_sections_v1",MODE_PRIVATE);String key="open:"+tab+":"+title;
        boolean initial=title.startsWith("Mes applications")||title.startsWith("APK signés en attente")||title.startsWith("Actions rapides")||title.startsWith("État du téléphone");
        boolean open=layout.getBoolean(key,initial);box.setVisibility(open?View.VISIBLE:View.GONE);arrow.setText(open?"▴":"▾");heading.setContentDescription(title+(open?", réduire":", développer"));heading.setClickable(true);heading.setFocusable(true);
        heading.setOnClickListener(v->{boolean next=box.getVisibility()!=View.VISIBLE;box.setVisibility(next?View.VISIBLE:View.GONE);arrow.setText(next?"▴":"▾");heading.setContentDescription(title+(next?", réduire":", développer"));layout.edit().putBoolean(key,next).apply();});
        return box;
    }
    private void note(LinearLayout parent,String value){add(parent,text(value,14,MUTED,false),9);}
    private android.graphics.drawable.Drawable modernIcon(int res,int tint,int size){
        android.graphics.drawable.Drawable d=getDrawable(res).mutate();d.setTint(tint);d.setBounds(0,0,dp(size),dp(size));return d;
    }
    private void styleButton(Button b,boolean primary,int radius){
        int foreground=primary?BG:TEXT;int surface=primary?ACCENT:0xff263648;
        android.content.res.ColorStateList colors=new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,foreground});
        b.setTextColor(colors);
        android.graphics.drawable.StateListDrawable background=new android.graphics.drawable.StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},bg(0xff303a45,radius));background.addState(new int[]{},bg(surface,radius));
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x260b111c:0x32ffffff),background,bg(Color.WHITE,radius)));
        b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }
    private int actionIcon(String label){
        String n=label.toLowerCase(java.util.Locale.ROOT);
        if(n.contains("console")||n.contains("commande"))return R.drawable.ui_console;
        if(n.contains("arrêter")||n.contains("annuler")||n.contains("révoquer")||n.contains("oublier")||n.contains("effacer"))return R.drawable.ui_close;
        if(n.contains("mettre à jour")||n.contains("reprendre")||n.contains("synchroniser"))return R.drawable.ui_refresh;
        if(n.contains("compiler")||n.contains("lancer")||n.contains("activer"))return R.drawable.ui_play;
        if(n.contains("clé")||n.contains("signer")||n.contains("déverrouiller"))return R.drawable.ui_key;
        if(n.contains("enregistrer")||n.contains("télécharger")||n.contains("importer"))return R.drawable.ui_download;
        if(n.contains("publier")||n.contains("sauvegarder"))return R.drawable.ui_upload;
        if(n.contains("vérifier")||n.contains("contrôler")||n.contains("autoriser"))return R.drawable.ui_check;
        if(n.contains("diagnostic")||n.contains("inspecter"))return R.drawable.ui_info;
        if(n.contains("ouvrir")||n.contains("choisir"))return R.drawable.ui_folder;
        return R.drawable.ui_arrow;
    }
    private Button btn(LinearLayout parent,String label,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(label);b.setTextSize(15);styleButton(b,primary,14);b.setMinHeight(dp(50));b.setPadding(dp(13),dp(10),dp(13),dp(10));
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setCompoundDrawablePadding(dp(10));b.setCompoundDrawablesRelative(modernIcon(actionIcon(label),primary?BG:ACCENT,20),null,null,null);
        b.setOnClickListener(v->{try{action.run();}catch(Exception e){notifyStatus(e.getMessage());}});add(parent,b,9);return b;
    }
    private EditText field(LinearLayout parent,String label,String value,boolean secret){note(parent,label);EditText v=new EditText(this);v.setText(value);v.setTextColor(TEXT);v.setHintTextColor(MUTED);v.setSingleLine();v.setTextSize(16);v.setPadding(dp(12),dp(10),dp(12),dp(10));v.setBackground(bg(BG,8));v.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));v.setSaveEnabled(false);if(secret&&Build.VERSION.SDK_INT>=26)v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);add(parent,v,5);return v;}
    private String val(EditText e){return e.getText().toString().trim();}
    private String installedVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException e){return "?";}}
    private void notifyStatus(String s){status.setText(s==null?"Erreur":s);}
    private void writeLog(String line){if(line==null)return;int budget=35000;int take=Math.min(line.length(),budget-1);int overflow=journal.length()+take+1-budget;if(overflow>0)journal.delete(0,overflow);journal.append(line,line.length()-take,line.length()).append('\n');if(logView!=null)logView.setText(journal.toString());}
    private void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){notifyStatus("Navigateur indisponible");}}
    private Uri pendingSharedPackage;
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);pendingSharedPackage=SharedPackage.uri(intent);if(updateVisible)pendingApkHandler.post(this::offerSharedPackage);}
    private void offerSharedPackage(){
        Uri uri=pendingSharedPackage;pendingSharedPackage=null;if(uri==null||isDestroyed()||isFinishing()||!updateVisible)return;
        if(busy||RemoteUpdateStage.active()||!RemoteUpdate.idle(this)){notifyStatus("Atelier occupé · partage à refaire après l’opération");return;}
        new AlertDialog.Builder(this).setTitle("Fichier partagé avec Atelier").setMessage("Vérifier uniquement un APK Atelier signé ou ses sources ZIP signées, sans accès Drive ? Android demandera sa confirmation pour un APK.").setNegativeButton("Annuler",null).setPositiveButton("Vérifier",(d,w)->{
            if(busy||!updateVisible||RemoteUpdateStage.active()||!RemoteUpdate.idle(this)){notifyStatus("Atelier occupé");return;}
            busy=true;remoteRequest=null;remoteAccount="";notifyStatus("Vérification du fichier partagé…");
            worker.execute(()->{try{SharedPackage.Result result=SharedPackage.accept(this,uri);runOnUiThread(()->{busy=false;if(isDestroyed()||isFinishing())return;notifyStatus(result.label);if(result.apk&&updateVisible)requestUpdateInstall();});}catch(Exception refused){runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus("Fichier partagé refusé ou incompatible");});}});
        }).show();
    }
    @Override public void onCreate(Bundle state){long uiStart=SystemClock.elapsedRealtime();super.onCreate(state);prefs=getSharedPreferences("native_settings_v2",MODE_PRIVATE);purgeExpired();jobDir=new File(getCacheDir(),"atelier-native-"+UUID.randomUUID());jobDir.mkdirs();getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);show(0);measureFirstDraw(uiStart);if(state==null)pendingSharedPackage=SharedPackage.uri(getIntent());}
    private void measureFirstDraw(long start){
        final View first=root;
        first.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){
                if(first.getViewTreeObserver().isAlive())first.getViewTreeObserver().removeOnPreDrawListener(this);
                long elapsed=Math.max(0,SystemClock.elapsedRealtime()-start);
                if(!isDestroyed()&&!worker.isShutdown())worker.execute(()->{
                    long pss=android.os.Debug.getPss();
                    getSharedPreferences("ui_perf_v1",MODE_PRIVATE).edit().putLong("startup_predraw_ms",elapsed).putLong("pss_kib",pss).putLong("measured_at",System.currentTimeMillis()/1000).apply();
                });
                return true;
            }
        });
    }
    @Override protected void onResume(){super.onResume();updateVisible=true;voiceShortcutHandler.removeCallbacks(voiceShortcutTick);voiceShortcutHandler.post(voiceShortcutTick);pendingApkHandler.post(this::voiceRequest);pendingApkHandler.post(this::offerSharedPackage);foregroundVisible=true;PushRelay.refresh(this);HomeSdkInstall.maybeStart(this);if(!busy)NextEngineStore.maybeStart(this);if(resumeUpdateInstall){resumeUpdateInstall=false;requestUpdateInstall();}remoteUpdateHandler.removeCallbacks(remoteUpdateTick);remoteUpdateHandler.postDelayed(remoteUpdateTick,1200L);pendingApkHandler.removeCallbacks(pendingApkTick);pendingApkHandler.postDelayed(pendingApkTick,1800L);}
    @Override protected void onPause(){updateVisible=false;voiceShortcutHandler.removeCallbacks(voiceShortcutTick);foregroundVisible=false;try{RemoteUpdateStage.schedule(this);}catch(RuntimeException ignored){}remoteUpdateHandler.removeCallbacks(remoteUpdateTick);pendingApkHandler.removeCallbacks(pendingApkTick);super.onPause();}
    private TextView relaySummary,relayDetail,activeLine;
    private Button voiceShortcutButton;
    private long voiceStartPending;
    private final Handler voiceShortcutHandler=new Handler(Looper.getMainLooper());
    private final Runnable voiceShortcutTick=new Runnable(){public void run(){if(!updateVisible||isDestroyed())return;refreshVoiceShortcut();voiceShortcutHandler.postDelayed(this,500L);}};
    private TextView inlineConsole;
    private android.app.Dialog buildConsoleDialog;
    private android.app.Dialog projectChooserDialog;
    private final SharedPreferences.OnSharedPreferenceChangeListener pushWakeChanges=(p,key)->{if(PushWake.SIGNAL.equals(key))runOnUiThread(()->{if(updateVisible&&!isFinishing()&&!isDestroyed()){applyWhatsApp();pollRemoteUpdate();}});};
    private final SharedPreferences.OnSharedPreferenceChangeListener consoleChanges=(p,key)->{
        if(RemoteConsole.PENDING.equals(key))runOnUiThread(this::applyRemoteConsole);
    };
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused){applyRemoteConsole();applyWhatsApp();}
    }
    private void applyWhatsApp(){if(!busy&&foregroundVisible&&!isFinishing()&&!isDestroyed()&&hasWindowFocus()&&!(getCurrentFocus() instanceof EditText))WhatsAppCommands.open(this);}
    private void applyRemoteConsole(){
        if(!foregroundVisible||isFinishing()||isDestroyed())return;
        android.app.KeyguardManager lock=getSystemService(android.app.KeyguardManager.class);
        if(lock!=null&&lock.isKeyguardLocked())return;
        android.app.Dialog active=buildConsoleDialog;
        boolean focused=hasWindowFocus()||
            (active!=null&&active.isShowing()&&active.getWindow()!=null&&active.getWindow().getDecorView().hasWindowFocus())||
            (projectChooserDialog!=null&&projectChooserDialog.isShowing()&&projectChooserDialog.getWindow()!=null&&projectChooserDialog.getWindow().getDecorView().hasWindowFocus());
        if(!focused)return;
        if(RemoteConsole.drain(this,true,(action,query,requestId,expiry)->{
            if("ui-selector-close".equals(action)){
                if(projectChooserDialog!=null&&projectChooserDialog.isShowing()){projectChooserDialog.dismiss();return true;}
                return hasWindowFocus(); // idempotent, never dismiss any other dialog or Activity
            }
            if("console-open".equals(action)){
                openBuildConsole();
                return buildConsoleDialog!=null&&buildConsoleDialog.isShowing();
            }
            if("console-close".equals(action)){
                if(buildConsoleDialog!=null)buildConsoleDialog.dismiss();
                if(tab==2)show(3);
                return true; // no service, motor, task or Activity is stopped
            }
            if(action.startsWith("phone-")&&hasWindowFocus()&&!busy&&(projectChooserDialog==null||!projectChooserDialog.isShowing())&&(active==null||!active.isShowing()))return PhoneCommands.display(this,action,query,requestId,expiry);
            if(action.startsWith("ui-")&&(projectChooserDialog==null||!projectChooserDialog.isShowing())&&!busy&&(active==null||!active.isShowing())&&hasWindowFocus()&&!(getCurrentFocus() instanceof EditText)){
                switch(action){case "ui-projects":show(0);return true;case "ui-apk":show(1);return true;case "ui-console":show(3);openBuildConsole();return true;case "ui-settings":show(3);return true;case "ui-selector":showProjectChooser(DriveProjectCatalog.list(this),DriveProjectCatalog.selected(this));return true;default:return false;}
            }
            return false;
        }))try{DriveStatusJob.now(this);}catch(RuntimeException deferred){}
    }
    private final Handler relayUiHandler=new Handler(Looper.getMainLooper());
    private final Runnable relayRefresh=()->{if(!isDestroyed())refreshRelay();};
    private final SharedPreferences.OnSharedPreferenceChangeListener relayChanges=(prefs,key)->{
        if(ConsoleRefreshPolicy.relayKey(key)||ConsoleRefreshPolicy.remoteKey(key)||"active_ticket".equals(key)||"build_checkpoint".equals(key)||"build_ticket".equals(key)){relayUiHandler.removeCallbacks(relayRefresh);relayUiHandler.postDelayed(relayRefresh,120L);}
    };
    private void refreshRelay(){
        if(activeLine!=null)activeLine.setText(BabyTransferService.label(this));
        SharedPreferences p=DrivePullJob.settings(this);
        String msg=p.getString("status","Réception désactivée.");
        String id=p.getString("current_ticket","");
        String engine=p.getString("last_engine","");
        if(relaySummary!=null){relaySummary.setText((PushRelay.allowed(this)?"Firebase autorisé":OfflineDiagnostic.enabled(this)?"Firebase · diagnostic local":"Firebase désactivé")+"  ·  "+(BabyTransferService.activeRunning(this)?"Relais actif":"Relais en pause"));String[] a=BuildControl.snapshot();if(!a[0].isEmpty())status.setText("Compilation en cours");else if(!busy)status.setText("Prêt");}
        if(inlineConsole!=null){
            String active=BuildControl.snapshot()[0];
            String ticket=active.isEmpty()?p.getString("active_ticket",id):active;
            if(ticket.isEmpty())ticket=id;
            String step=BuildConsole.headerText(p,ticket);
            inlineConsole.setVisibility(step.isEmpty()?View.GONE:View.VISIBLE);
            if(!step.contentEquals(inlineConsole.getText()))inlineConsole.setText(step);
        }
        if(relayDetail!=null)relayDetail.setText(msg+(engine.isEmpty()?"":"\nDernier moteur · "+engine));
    }
    private static final int LOCAL_ZIP=621,LOCAL_SAVE=622;
    private void withSigningKey(String project,Runnable next){
        if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}
        busy=true;
        notifyStatus("Recherche de la clé de "+project);
        worker.execute(()->{
            try{
                if(MeteoRecipe.selected(project))MeteoRecipe.requireInstalledCertificate(this);
                if(ReleaseSigner.androidStore().containsAlias(ProjectSigning.alias(project))){
                    ProjectSigning.ready(project);
                    runOnUiThread(()->{busy=false;if(!isDestroyed())next.run();});
                    return;
                }
                boolean fixed=ProjectSigning.fixed(project);
                String name=PortableRecipes.selected(project)?PortableRecipes.get(project).keyFile:MeteoRecipe.selected(project)?MeteoRecipe.KEY_FILE:GptTvRecipe.selected(project)?GptTvRecipe.KEY_FILE:ChromeRecipe.selected(project)?ChromeRecipe.KEY_FILE:OpelRecipe.selected(project)?OpelRecipe.KEY_FILE:(AutoRecipe.selected(project)||MirrorRecipe.selected(project))?KnownKeyPolicy.SPECS[2].filename:fixed?DriveVault.name(BabyRelease.PROJECT.equals(project)):ProjectKey.name(project);
                boolean missing=false;
                try{if(PortableRecipes.selected(project)||MeteoRecipe.selected(project)||GptTvRecipe.selected(project)||ChromeRecipe.selected(project)||AutoRecipe.selected(project)||MirrorRecipe.selected(project)||OpelRecipe.selected(project))DriveVault.fetch(VaultSync.api(this),name,DriveVault.KEYS);else DriveVault.latest(VaultSync.api(this),name);}
                catch(DriveVault.Missing e){missing=true;}
                final boolean create=missing;
                runOnUiThread(()->{
                    busy=false;if(isDestroyed())return;
                    if(create&&fixed){
                        notifyStatus("Clé d’origine absente. Sauvegarde-la une fois dans APK.");
                        show(1);notifyStatus("Clé d’origine absente de Drive. Sauvegarde-la une fois ci-dessous.");return;
                    }
                    projectPrompt(project,create,next);
                });
            }catch(Exception e){
                String msg=e instanceof MeteoRecipe.CertificateMismatch?e.getMessage():e instanceof DriveMailbox.Blocked?DriveFeedback.describe(((DriveMailbox.Blocked)e).code):
                    "Contrôle impossible · vérifie la connexion Drive, la clé locale ou les doublons. Aucune nouvelle clé créée.";
                runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus(msg);});
            }
        });
    }
    private void projectPrompt(String project,boolean create,Runnable next){
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setBackgroundColor(CARD);form.setPadding(dp(18),dp(10),dp(18),dp(12));
        note(form,create?"Aucune clé trouvée pour "+ProjectKey.pkg(project)+". Confirme uniquement si cette application n’a jamais été publiée. Conserve la phrase hors de Drive.":"Sauvegarde trouvée pour "+project+". Déverrouille-la une fois sur ce téléphone.");
        EditText first=field(form,"Phrase de récupération","",true);
        EditText again=create?field(form,"Confirmer la phrase","",true):null;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(create?"Nouvelle application":"Clé trouvée sur Drive")
            .setView(form).setNegativeButton("Annuler",null).setPositiveButton(create?"Créer et sauvegarder":"Déverrouiller",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{first.setText("");if(again!=null)again.setText("");});
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(busy||AgpTrial.active())return;
            if(first.length()<12||first.length()>256||(create&&!android.text.TextUtils.equals(first.getText(),again.getText()))){
                first.setError("12 à 256 caractères, confirmation identique");return;
            }
            char[] pass=new char[first.length()];first.getText().getChars(0,pass.length,pass,0);dialog.dismiss();
            busy=true;notifyStatus("Vérification de la clé de "+project);
            worker.execute(()->{
                try{
                    String message=ProjectSigning.unlock(this,project,pass,create);
                    try{ProjectSigning.ready(project);}
                    catch(Exception absent){runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus(message);});return;}
                    runOnUiThread(()->{busy=false;if(!isDestroyed())next.run();});
                }catch(Exception e){
                    runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus("Clé non confirmée. Vérifie la phrase et Drive. Aucune compilation lancée.");});
                }finally{Arrays.fill(pass,(char)0);}
            });
        });
    }
    private static final int IMPORT_TOOLS=640,NEW_ZIP=641,SAVE_PROJECT=642,CI_FILE=643;
    private void toolsProgress(String msg){runOnUiThread(()->{if(!isDestroyed()){notifyStatus(msg);if(toolLine!=null)toolLine.setText(msg);}});}
    private TextView toolLine;
    private void googlePanel(){
        LinearLayout google=panel("Connexion Google Drive");
        note(google,"Vérifie l’accès au dossier privé Relais-OPPO. Ne lance aucune compilation et ne transmet aucun jeton au chat.");
        driveStatusView=text(prefs.getString("drive_check_15","Drive à vérifier avec le compte propriétaire."),14,TEXT,true);
        add(google,driveStatusView,10);
        btn(google,"Ouvrir Relais-OPPO dans Drive",false,()->open("https://example.invalid/configure-own-drive"+DriveTicket.FOLDER));
        note(google,"Choisis le compte qui voit les fichiers du dossier. Après vérification, son adresse est conservée uniquement dans les réglages privés de cette installation pour le relais.");
        btn(google,"Choisir le compte Google et vérifier",true,()->{
            if(driveChecking)return;
            driveChecking=true;
            rememberDrive("Sélection du compte Google…");
            try{
                Intent chooser=com.google.android.gms.common.AccountPicker.newChooseAccountIntent(
                    null,null,new String[]{"com.google"},true,"Compte propriétaire de Relais-OPPO",null,null,null);
                startActivityForResult(chooser,CHOOSE_GOOGLE);
            }catch(RuntimeException e){driveStatus("ecran_google_indisponible",null);}
        });
        btn(google,"Oublier le compte et arrêter le relais",false,()->{
            if(driveChecking)return;
            DriveStatusJob.disable(this);
            DrivePullJob.disable(this);
            prefs.edit().remove("verified_google").remove("pending_google").remove("drive_check_15").apply();
            show(0);
        });
    }
    private void statusPanel(){
        LinearLayout box=panel("Diagnostic distant via Drive");
        note(box,"Permet à Dot, ChatGPT ou Codex de lire la version installée, Android, les modules présents et l’état du relais de compilation. Aucun accès aux clés, fichiers personnels ou commandes. Fonctionne indépendamment des compilations ; Android programme les vérifications environ toutes les 15 minutes.");
        add(box,text(DriveStatusJob.label(this),14,ACCENT,true),8);
        btn(box,"Activer / reprendre le diagnostic",true,()->{DriveStatusJob.enable(this);show(tab);});
        btn(box,"Vérifier le diagnostic maintenant",false,()->{DriveStatusJob.now(this);notifyStatus("Vérification demandée à Android.");});
        btn(box,"Arrêter le diagnostic",false,()->{DriveStatusJob.disable(this);show(tab);});
    }
    // A verified, bounded Drive request may open Android's installer in a visible activity only.
    private boolean remoteEligible(RemoteUpdateTicket ticket,String account){
        if(!updateVisible||getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()||isDestroyed()||isFinishing()||!RemoteUpdate.allowed(this,account)||!RemoteUpdate.idle(this))return false;
        try{return ticket.valid(System.currentTimeMillis()/1000,RemoteUpdate.current(this));}catch(Exception e){return false;}
    }
    private void pollRemoteUpdate(){
        if(!updateVisible||busy||RemoteUpdateStage.active()||updatePermissionFlow||resumeUpdateInstall||AgpTrial.active()||System.currentTimeMillis()<remoteRetryAt)return;
        final String account=RemoteUpdate.account(this);
        if(!RemoteUpdate.allowed(this,account))return;
        busy=true;
        worker.execute(()->{
            try{
                RemoteUpdateTicket ticket=RemoteUpdate.find(this,account);
                if(ticket==null||!updateVisible||!RemoteUpdate.allowed(this,account)||!RemoteUpdate.idle(this)){
                    runOnUiThread(()->busy=false);return;
                }
                RemoteUpdate.preparing(this,ticket);runOnUiThread(()->notifyStatus("Mise à jour : téléchargement et vérification de l’APK…"));
                LocalApk.Info info=AtelierUpdate.prepare(this,ticket);
                runOnUiThread(()->{
                    busy=false;if(info==null||!remoteEligible(ticket,account)||!RemoteUpdate.consume(this,ticket))return;
                    remoteRequest=ticket;remoteAccount=account;notifyStatus("Mise à jour distante "+info.version+" signée et vérifiée");
                    requestUpdateInstall();
                });
            }catch(AtelierUpdate.DirectRequired waiting){RemoteUpdate.state(this,"waiting_direct_file");runOnUiThread(()->{busy=false;notifyStatus("Mise à jour : en attente du fichier direct");remoteRetryAt=System.currentTimeMillis()+30000L;});
            }catch(DriveMailbox.Blocked blocked){
                RemoteUpdate.state(this,"blocked_"+blocked.code);runOnUiThread(()->{busy=false;notifyStatus("Mise à jour en attente : accès Drive indisponible");remoteRetryAt=System.currentTimeMillis()+1000L*Math.max(60,Math.min(3600,blocked.retryAfter));});
            }catch(Exception e){RemoteUpdate.state(this,"prepare_failed_"+e.getClass().getSimpleName());runOnUiThread(()->{busy=false;notifyStatus("Mise à jour non préparée ; nouvel essai prévu");remoteRetryAt=System.currentTimeMillis()+60000L;});}
        });
    }
    // Explicit, foreground-only one-tap manual self-update.
    private void beginUpdate(){
        if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}
        remoteRequest=null;remoteAccount="";busy=true;notifyStatus("Recherche et téléchargement de la mise à jour…");
        worker.execute(()->{
            try{
                LocalApk.Info ready=AtelierUpdate.prepare(this);
                runOnUiThread(()->{
                    busy=false;if(isDestroyed()||isFinishing())return;
                    if(ready==null){notifyStatus("Android Atelier est à jour");return;}
                    notifyStatus("Version "+ready.version+" signée et vérifiée");
                    if(updateVisible)requestUpdateInstall();
                    else notifyStatus("APK prêt. Rouvre Atelier puis appuie sur Mettre à jour.");
                });
            }catch(Exception e){String msg=e instanceof DriveMailbox.Blocked?DriveFeedback.describe(((DriveMailbox.Blocked)e).code):"Mise à jour refusée ou indisponible : "+e.getClass().getSimpleName();
                runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus(msg);});}
        });
    }
    private void requestUpdateInstall(){
        if(!updateVisible||isDestroyed()||isFinishing())return;
        final RemoteUpdateTicket ticket=remoteRequest;final String account=remoteAccount;
        if(ticket!=null&&!remoteEligible(ticket,account)){RemoteUpdate.state(this,"deferred");remoteRequest=null;return;}
        if(!getPackageManager().canRequestPackageInstalls()){
            updatePermissionFlow=true;
            try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())),UPDATE_PERMISSION);}
            catch(Exception unavailable){updatePermissionFlow=false;notifyStatus("Autorisation Android indisponible. Utilise l’export manuel de secours.");}
            return;
        }
        // Recheck identity/signature just before the operating system receives the APK.
        if(busy)return;busy=true;
        worker.execute(()->{
            try{
                AtelierUpdate.validate(this,AtelierUpdate.ready(this));
                if(ticket!=null&&!ticket.matches(LocalApk.inspect(this,AtelierUpdate.ready(this),false).code,LocalRelease.digest(AtelierUpdate.ready(this))))throw new IOException("APK distant différent");
                Uri apk=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".updates",AtelierUpdate.ready(this));
                runOnUiThread(()->{
                    busy=false;if(!updateVisible||isDestroyed()||isFinishing())return;
                    if(ticket!=null&&!remoteEligible(ticket,account)){RemoteUpdate.state(this,"deferred");remoteRequest=null;return;}
                    if(!getPackageManager().canRequestPackageInstalls()){notifyStatus("Autorisation Android retirée ; relance Mettre à jour.");return;}
                    try{
                        Intent install=new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(apk);
                        android.content.pm.ResolveInfo system=systemInstaller(install);
                        if(system==null){install=new Intent(Intent.ACTION_VIEW).setDataAndType(apk,AtelierUpdate.APK);system=systemInstaller(install);}
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        install.setClipData(ClipData.newRawUri("Mise à jour Android Atelier",apk));
                        if(system==null){notifyStatus("Installateur Android introuvable. Utilise l’export manuel de secours.");return;}
                        install.setComponent(new ComponentName(system.activityInfo.packageName,system.activityInfo.name));
                        if(ticket!=null){startActivityForResult(install,REMOTE_UPDATE_INSTALL);RemoteUpdate.state(this,"installer_requested");remoteRequest=null;remoteAccount="";}
                    else startActivity(install);notifyStatus("Confirme Installer dans Android.");
                    }catch(Exception e){notifyStatus("Installateur Android indisponible. Utilise l’export manuel de secours.");}
                });
            }catch(Exception invalid){runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus("APK non vérifié. Relance Mettre à jour.");});}
        });
    }
    // Every successful Drive-backed release can supply its verified local APK. Never start an installer in background.
    private void pollPendingApk(){
        if(!updateVisible||busy||updatePermissionFlow||resumeUpdateInstall||AgpTrial.active()||isFinishing())return;
        busy=true;
        worker.execute(()->{
            try{
                int cleaned=PendingApkInstall.sweep(this);if(PendingApkInstall.cleanupDownloadedUpdate(this))cleaned++;
                final int removed=cleaned;
                PendingApkStore.Entry entry=RemoteUpdate.idle(this)&&getPackageManager().canRequestPackageInstalls()?PendingApkInstall.automatic(this):null;
                runOnUiThread(()->{busy=false;if(isDestroyed()||!updateVisible)return;if(removed>0)notifyStatus("Installation vérifiée · copie APK locale supprimée · Drive conservé");if(entry!=null)requestPendingInstall(entry,false);});
            }catch(Exception ignored){runOnUiThread(()->busy=false);}
        });
    }
    private void choosePendingApk(){
        if(busy||!updateVisible||AgpTrial.active()){notifyStatus("Attends la fin de l’opération");return;}
        busy=true;worker.execute(()->{
            try{List<PendingApkStore.Entry> entries=PendingApkInstall.list(this);runOnUiThread(()->{
                busy=false;if(isDestroyed()||!updateVisible)return;if(entries.isEmpty()){notifyStatus("Aucun APK signé en attente d’installation");return;}
                String[] choices=new String[entries.size()];for(int i=0;i<choices.length;i++){PendingApkStore.Entry e=entries.get(i);choices[i]=e.project+" · version "+e.code;}
                new AlertDialog.Builder(this).setTitle("APK signés sauvegardés sur Drive").setItems(choices,(d,n)->requestPendingInstall(entries.get(n),true)).setNegativeButton("Annuler",null).show();
            });}catch(Exception e){runOnUiThread(()->{busy=false;notifyStatus("Liste des APK indisponible");});}
        });
    }
    private void requestPendingInstall(PendingApkStore.Entry entry,boolean manual){
        if(!updateVisible||isDestroyed()||isFinishing()||busy||updatePermissionFlow||resumeUpdateInstall||AgpTrial.active())return;
        if(!getPackageManager().canRequestPackageInstalls()){
            if(manual)try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception unavailable){notifyStatus("Autorisation Android indisponible");}
            notifyStatus("Autorise l’installation depuis Atelier puis sélectionne l’APK");return;
        }
        busy=true;worker.execute(()->{
            try{
                if(!RemoteUpdate.idle(this)){runOnUiThread(()->{busy=false;if(manual)notifyStatus("Compilation en cours · installation différée");});return;}
                Uri apk=PendingApkInstall.prepare(this,entry);
                runOnUiThread(()->{
                    busy=false;if(!updateVisible||isDestroyed()||isFinishing()||!RemoteUpdate.idle(this)||!getPackageManager().canRequestPackageInstalls())return;
                    try{
                        Intent install=new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(apk);android.content.pm.ResolveInfo system=systemInstaller(install);
                        if(system==null){install=new Intent(Intent.ACTION_VIEW).setDataAndType(apk,AtelierUpdate.APK);system=systemInstaller(install);}
                        if(system==null){notifyStatus("Installateur Android introuvable · APK conservé");PendingApkInstall.offered(this,entry);return;}
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);install.setClipData(ClipData.newRawUri("APK signé et sauvegardé",apk));
                        install.setComponent(new ComponentName(system.activityInfo.packageName,system.activityInfo.name));
                        PendingApkInstall.offered(this,entry);startActivityForResult(install,PENDING_APK_INSTALL);notifyStatus("Confirme Installer dans Android · "+entry.project);
                    }catch(Exception unavailable){notifyStatus("Installateur Android indisponible · APK conservé");}
                });
            }catch(Exception invalid){PendingApkInstall.offered(this,entry);runOnUiThread(()->{busy=false;if(updateVisible&&!isDestroyed())notifyStatus("Installation différée · APK conservé : "+invalid.getMessage());});}
        });
    }
    private android.content.pm.ResolveInfo systemInstaller(Intent install){
        for(android.content.pm.ResolveInfo h:getPackageManager().queryIntentActivities(install,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY))
            if(h.activityInfo!=null&&h.activityInfo.applicationInfo!=null&&(h.activityInfo.applicationInfo.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)return h;
        return null;
    }
    private void openBuildConsole(){
        if(buildConsoleDialog!=null&&buildConsoleDialog.isShowing())return;
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(12),dp(8),dp(12),dp(8));form.setBackgroundColor(0xff080808);
        TextView header=text("ATELIER > CONSOLE D’ACTIVITÉ",14,0xffffffff,true);header.setTypeface(Typeface.MONOSPACE);add(form,header,5);
        final boolean[] local={AgpTrial.active()};final boolean[] activity={!AgpTrial.active()&&BuildControl.snapshot()[0].isEmpty()};
        LinearLayout buttons=new LinearLayout(this);Button events=new Button(this),drive=new Button(this),manual=new Button(this),close=new Button(this);
        events.setText("Activité");drive.setText("Relais Drive");manual.setText("Compilation locale");close.setText("Fermer");
        int buttonHeight=dp(56);
        for(Button control:new Button[]{events,drive,manual,close}){control.setAllCaps(false);control.setTextColor(Color.WHITE);control.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),bg(0xff232323,10),bg(Color.WHITE,10)));control.setTextSize(12);control.setMinWidth(0);control.setMinimumWidth(0);control.setPadding(dp(4),0,dp(4),0);}
        buttons.addView(events,new LinearLayout.LayoutParams(0,buttonHeight,1));
        buttons.addView(drive,new LinearLayout.LayoutParams(0,buttonHeight,1));
        buttons.addView(manual,new LinearLayout.LayoutParams(0,buttonHeight,1));
        buttons.addView(close,new LinearLayout.LayoutParams(0,buttonHeight,1));
        add(form,buttons,4);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xff000000);
        HorizontalScrollView wide=new HorizontalScrollView(this);wide.setFillViewport(true);wide.setHorizontalScrollBarEnabled(true);
        TextView output=text("",11,0xffffffff,false);output.setTypeface(Typeface.MONOSPACE);output.setTextIsSelectable(true);
        output.setTextColor(0xffffffff);if(android.os.Build.VERSION.SDK_INT>=29){form.setForceDarkAllowed(false);output.setForceDarkAllowed(false);}
        output.setHorizontallyScrolling(true);output.setMaxLines(Integer.MAX_VALUE);output.setPadding(dp(10),dp(10),dp(10),dp(10));
        wide.addView(output,new android.widget.FrameLayout.LayoutParams(-2,-2));
        scroll.addView(wide,new android.widget.FrameLayout.LayoutParams(-1,-2));
        form.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        android.app.Dialog dialog=new android.app.Dialog(this);buildConsoleDialog=dialog;
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialog.setContentView(form);dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(false);close.setOnClickListener(v->dialog.dismiss());
        Handler handler=new Handler(Looper.getMainLooper());
        SharedPreferences p=DrivePullJob.settings(this),localPrefs=getSharedPreferences("local_agp",0),activityPrefs=ActivityConsole.prefs(this);
        final String[] last={null};
        Runnable refresh=new Runnable(){public void run(){
            if(!dialog.isShowing()||isDestroyed())return;
            String content=activity[0]?ActivityConsole.text(MainActivity.this):local[0]?BuildConsole.localText(localPrefs)+"\n\nÉtat local : "+AgpTrial.label(MainActivity.this):BuildConsole.remoteText(p);
            boolean follow=output.length()==0||scroll.getScrollY()<dp(32);
            if(ConsoleRefreshPolicy.changed(last[0],content)){
                last[0]=content;int x=wide.getScrollX(),y=scroll.getScrollY();output.setText(ConsoleStatusSpan.render(content));
                scroll.post(()->{if(dialog.isShowing()){scroll.scrollTo(0,follow?0:y);wide.scrollTo(x,0);}});
            }
            // Only a running LOCAL build has a wall-clock label. Remote history
            // changes via preferences; the idle console performs no periodic work.
            if(!activity[0]&&ConsoleRefreshPolicy.tick(local[0],AgpTrial.active()))handler.postDelayed(this,1000L);
        }};
        SharedPreferences.OnSharedPreferenceChangeListener changed=(prefs,key)->{
            if(!dialog.isShowing()||isDestroyed())return;
            if((prefs==activityPrefs&&activity[0]&&"history".equals(key))||(!activity[0]&&((prefs==p&&!local[0]&&ConsoleRefreshPolicy.remoteKey(key))||(prefs==localPrefs&&local[0]&&ConsoleRefreshPolicy.localKey(key))))){
                handler.removeCallbacks(refresh);handler.postDelayed(refresh,120L);
            }
        };
        Runnable switched=()->{last[0]=null;output.setText("");header.setText(activity[0]?"ATELIER > ACTIVITÉ":local[0]?"ATELIER > LOCAL":"ATELIER > RELAIS DRIVE");handler.removeCallbacks(refresh);refresh.run();};
        events.setOnClickListener(v->{activity[0]=true;switched.run();});
        drive.setOnClickListener(v->{activity[0]=false;local[0]=false;switched.run();});
        manual.setOnClickListener(v->{activity[0]=false;local[0]=true;switched.run();});
        dialog.setOnDismissListener(d->{handler.removeCallbacks(refresh);p.unregisterOnSharedPreferenceChangeListener(changed);localPrefs.unregisterOnSharedPreferenceChangeListener(changed);activityPrefs.unregisterOnSharedPreferenceChangeListener(changed);if(buildConsoleDialog==dialog)buildConsoleDialog=null;});
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout(-1,-1);}
        p.registerOnSharedPreferenceChangeListener(changed);localPrefs.registerOnSharedPreferenceChangeListener(changed);activityPrefs.registerOnSharedPreferenceChangeListener(changed);switched.run();
    }
    private void toolsPanel(){
        statusPanel();
        LinearLayout update=panel("Android Atelier · "+installedVersion());
        note(update,"Les mises à jour sont vérifiées dans Drive → Projets. Android te demandera de confirmer l’installation.");
        note(update,"Priorité : environnement Dot / Studio et Drive. Atelier Mobile compile en secours. GitHub et CircleCI uniquement sur demande explicite.");
        btn(update,"Mettre à jour",true,this::beginUpdate);
        btn(update,"Installer l’APK local vérifié",false,()->{if(!RemoteUpdate.idle(this)||busy||RemoteUpdateStage.active())return;remoteRequest=null;remoteAccount="";requestUpdateInstall();});
        CheckBox remote=new CheckBox(this);remote.setText("Autoriser les mises à jour demandées à distance");remote.setTextColor(TEXT);remote.setChecked(RemoteUpdate.enabled(this));remote.setSaveEnabled(false);
        remote.setOnCheckedChangeListener((button,checked)->{RemoteUpdate.prefs(this).edit().putBoolean("enabled",checked).commit();if(!checked)RemoteUpdate.cancelNotice(this);});add(update,remote,8);
        CheckBox driveFallback=new CheckBox(this);driveFallback.setText("Autoriser le secours Drive pour les mises à jour distantes");driveFallback.setTextColor(TEXT);driveFallback.setChecked(RemoteUpdate.driveFallback(this));driveFallback.setSaveEnabled(false);
        driveFallback.setOnCheckedChangeListener((button,checked)->RemoteUpdate.prefs(this).edit().putBoolean("drive_fallback",checked).commit());add(update,driveFallback,8);
        note(update,"Direct en priorité ; secours Drive uniquement si activé ci-dessus. La mise à jour manuelle sur Drive reste disponible. Android demande une confirmation.");
        note(update,"Un bouton suffit : recherche, téléchargement, signature vérifiée, puis installateur Android. Une autorisation système peut être nécessaire la première fois.");
        btn(update,"Enregistrer manuellement l’APK (secours)",false,()->{
            if(!AtelierUpdate.ready(this).isFile())throw new IllegalArgumentException("Aucune mise à jour prête");
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE,"Android-Atelier.apk"),644);
        });
        LinearLayout box=panel("Moteur à la demande");
        TextView summary=text(ToolStore.status(this),15,ACCENT,true);add(box,summary,8);toolLine=summary;
        note(box,"Atelier installe les outils nécessaires à la première compilation. Les mises à jour conservent les modules. Prévois 2,3 Go libres et une connexion Wi-Fi pour le premier téléchargement.");
        btn(box,"Installer ou reprendre depuis Drive",true,()->doTask("Moteur local",()->{
            try{
                ToolStore.ensure(this,this::toolsProgress,ToolPacks.ANDROID);
                return "Les trois modules sont vérifiés. Compilation disponible hors ligne pour les dépendances en cache.";
            }catch(DriveMailbox.Blocked e){return DriveFeedback.describe(e.code);}
            finally{summary.post(()->summary.setText(ToolStore.status(this)));}
        }));
        btn(box,"Importer les outils depuis un ancien APK",false,()->pick(IMPORT_TOOLS));
        note(box,"Choisis par exemple Atelier 0.3.34 dans Téléchargements. Seuls les modules dont l’empreinte est reconnue sont importés.");
        note(box,"SDK Google Home 1.12.0 · cache facultatif et séparé. État : "+HomeSdkInstall.label(this)+" · Dépendances 139 · "+HomeSdkInstall.dependencies(this));
        btn(box,"Vérifier ou importer le SDK Google Home",false,()->doTask("SDK Google Home",()->HomeSdkInstall.run(this)));
        note(box,NextEngineStore.label(this));
        TextView engineProgress=text(NextEngineStore.progressLabel(this),14,ACCENT,true);add(box,engineProgress,8);
        btn(box,"Importer / reprendre les moteurs en flux direct",true,()->doTask("Import moteurs",()->NextEngineStore.run(this,msg->runOnUiThread(()->{engineProgress.setText(msg);notifyStatus(msg);}))));
        btn(box,"Pause import moteurs",false,()->{NextEngineStore.pause(this);engineProgress.setText(NextEngineStore.progressLabel(this));notifyStatus("Pause import moteurs demandée");});
        note(box,CandidatePilot.label(this));
        btn(box,"Tester le candidat · APK témoin puis My Opel Plus",false,()->{AgpTrial.beginCandidate(this);show(5);});
        note(box,CandidatePilot.tvLabel(this));
        btn(box,"Qualifier le moteur · My Chrome TV puis My GPT TV",false,()->{AgpTrial.beginCandidateTv(this);show(5);});
        note(box,CandidatePilot.meteoLabel(this));
        btn(box,"Qualifier le moteur · My Météo",false,()->{AgpTrial.beginCandidateMeteo(this);show(5);});
        note(box,CandidatePilot.vehicleLabel(this));
        btn(box,"Qualifier le moteur · My Auto puis My Mirror",false,()->{AgpTrial.beginCandidateVehicles(this);show(5);});
        note(box,CandidatePilot.babyLabel(this));
        btn(box,"Qualification rapide · My Babyphone",false,()->{AgpTrial.beginCandidateBaby(this);show(5);});
        note(box,CandidatePilot.selfLabel(this));
        btn(box,"Qualification rapide · My Atelier",false,()->{AgpTrial.beginCandidateSelf(this);show(5);});
        btn(box,"Diagnostics du moteur",false,()->show(5));
        btn(box,"Libérer le cache Maven",false,()->doTask("Cache des dépendances",()->{
            long bytes=Libraries.clear(new File(getCacheDir(),"maven-v1").toPath());
            return (bytes/1024)+" Kio libérés. Les bibliothèques nécessaires seront téléchargées au prochain besoin.";
        }));
    }
    private static final int ACTIVE_NOTIFICATIONS=779;
    private void activePanel(){
        LinearLayout box=panel("Mode Atelier actif");
        activeLine=text(BabyTransferService.label(this),14,ACCENT,true);add(box,activeLine,8);
        note(box,"Contrôles Drive toutes les 60 secondes pendant la session visible. Les projets déjà autorisés sont traités automatiquement. Android peut suspendre le service ; sa permission reste enregistrée et il reprend à la prochaine ouverture.");
        btn(box,"Activer le mode Atelier actif",true,()->{
            if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},ACTIVE_NOTIFICATIONS);
                return;
            }
            BabyTransferService.enable(this);show(tab);
        });
        btn(box,"Arrêter le mode Atelier actif",false,()->{BabyTransferService.disable(this);show(tab);});
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] results){
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if(requestCode==780||requestCode==781){
            quickMessage(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED?"Autorisation accordée. Retouche Écoute locale pour démarrer.":"Autorisation refusée ; le micro reste désactivé.");return;
        }
        if(requestCode==ACTIVE_NOTIFICATIONS){
            if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){
                try{BabyTransferService.enable(this);show(tab);}catch(Exception e){notifyStatus(e.getMessage());}
            }else notifyStatus("Mode actif non lancé : les notifications sont nécessaires.");
        }
    }
    private void cataloguePanel(){
        LinearLayout box=panel("Détails et gestion du projet");
        java.util.List<DriveProjectCatalog.Entry> entries=DriveProjectCatalog.list(this);
        if(entries.isEmpty()){note(box,"Aucun projet affiché.");btn(box,"Ajouter une application",true,this::addCatalogueProject);btn(box,"Réafficher une application",false,this::restoreCatalogueProject);return;}
        int available=0,experimental=0;for(DriveProjectCatalog.Entry e:entries)if(AtelierRecipe.selected(e.id))experimental++;else if(DriveProjectCatalog.ready(e.id))available++;
        note(box,entries.size()+" projets · "+available+" recettes validées · "+experimental+" expérimentale · "+(entries.size()-available-experimental)+" à préparer");
        String selected=DriveProjectCatalog.selected(this);
        DriveProjectCatalog.Entry entry=DriveProjectCatalog.entry(this,selected);
        Button dropdown=btn(box,entry.name+"  ▾",true,()->showProjectChooser(entries,selected));
        dropdown.setContentDescription("Sélection d’application : "+entry.name);
        CheckBox remoteCatalogue=new CheckBox(this);remoteCatalogue.setText("Autoriser le catalogue, les recettes et références signées depuis le chat");remoteCatalogue.setTextColor(TEXT);remoteCatalogue.setChecked(DriveProjectCatalog.remoteEnabled(this));remoteCatalogue.setSaveEnabled(false);remoteCatalogue.setOnCheckedChangeListener((b,enabled)->DriveProjectCatalog.enableRemote(this,enabled));add(box,remoteCatalogue,3);
        boolean ready=DriveProjectCatalog.ready(entry.id),allowed=DriveProjectCatalog.authorized(this,entry.id);
        int color=allowed?0xff7be0ad:0xffffc66b;
        add(box,text(allowed?"● Autorisation permanente active":ready?(AtelierRecipe.selected(entry.id)?"● Recette expérimentale · clé à autoriser":"● Recette validée · clé à autoriser"):"● Recette à préparer",14,color,true),10);
        note(box,entry.note);
        if(PortableRecipes.selected(entry.id))note(box,"Recette Java sans dépendance · moteur historique 8.13. Autorisation individuelle obligatoire ; qualification OPPO à effectuer.");
        if(SourceReferences.supported(entry.id))note(box,"Référence de sources : "+SourceReferences.sha(entry.id).substring(0,12)+" · code minimal connu "+Math.max(SourceReferences.floor(entry.id),SourceReferences.localMax(this,entry.id))+".");
        note(box,entry.source.isEmpty()?"Archive Drive : à sauvegarder":"Archive référencée sur Drive");
        if(ready){
            if(!allowed)btn(box,"Autoriser le projet sélectionné",true,()->{
                new AlertDialog.Builder(this).setTitle("Autoriser "+entry.name+" ?")
                    .setMessage("Paquet : "+DriveProjectCatalog.pkg(entry.id)+". Seules ses sources prévues et sa clé contrôlée pourront être compilées, signées et publiées sur ton Drive. Aucune installation automatique.")
                    .setNegativeButton("Annuler",null).setPositiveButton("Autoriser",(d,w)->withSigningKey(entry.id,()->doTask("Autorisation permanente",()->{
                        DrivePullJob.enablePermanent(this,entry.id);
                        runOnUiThread(()->{if(!isDestroyed()){show(0);try{DrivePullJob.now(this);}catch(Exception deferred){notifyStatus("Vérification périodique prévue.");}}});
                        return "Projet autorisé · "+entry.name;
                    }))).show();
            });
            else btn(box,"Vérifier les demandes Drive",false,()->{DrivePullJob.now(this);notifyStatus("Sélection enregistrée · vérification des demandes autorisées.");});
            note(box,"Projet sélectionné : "+entry.name+". Demande sa compilation à Dot ; aucun lancement par la seule sélection.");
        }else note(box,"Tu peux demander à Dot de préparer ce projet. Aucun APK de substitution, aucune clé créée automatiquement.");
        if(!entry.source.isEmpty())btn(box,"Ouvrir les sources référencées",false,()->open("https://example.invalid/configure-own-drive"+entry.source+"/view"));
        btn(box,"Ajouter une application",true,this::addCatalogueProject);
        if(!DriveProjectCatalog.removed(this).isEmpty())btn(box,"Réafficher une application",false,this::restoreCatalogueProject);
        if(!"atelier".equals(entry.id)){
            btn(box,"Retirer / supprimer le projet",false,()->removeCatalogueProject(entry));
            if(!DriveProjectCatalog.cleanup(this,entry.id).isEmpty())note(box,"Nettoyage Drive demandé · inventaire à valider avec Dot.");
        }
        btn(box,"Actualiser le catalogue Drive",false,()->doTask("Catalogue Drive",()->{
            String result=DriveProjectCatalog.refresh(this);
            runOnUiThread(()->{if(!isDestroyed()&&tab==0)show(0);});
            return result;
        }));
    }
    private void showProjectChooser(java.util.List<DriveProjectCatalog.Entry> entries,String selected){
        if(projectChooserDialog!=null&&projectChooserDialog.isShowing())return;
        Dialog dialog=new Dialog(this);projectChooserDialog=dialog;dialog.setOnDismissListener(d->{if(projectChooserDialog==dialog)projectChooserDialog=null;});dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet=new LinearLayout(this);sheet.setOrientation(1);sheet.setPadding(dp(20),dp(10),dp(20),dp(18));
        sheet.setBackground(bg(CARD,26));sheet.setFocusableInTouchMode(true);
        View handle=new View(this);handle.setBackground(bg(0xff506070,3));LinearLayout.LayoutParams grip=new LinearLayout.LayoutParams(dp(42),dp(4));grip.gravity=Gravity.CENTER_HORIZONTAL;sheet.addView(handle,grip);
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);add(sheet,heading,12);
        TextView title=text("Choisir une application",21,TEXT,true);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button close=new Button(this);close.setText("×");close.setTextSize(25);close.setContentDescription("Fermer le sélecteur");styleButton(close,false,14);close.setOnClickListener(v->dialog.dismiss());heading.addView(close,new LinearLayout.LayoutParams(dp(46),dp(46)));
        TextView count=text("",13,MUTED,false);add(sheet,count,4);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Rechercher une application…");search.setHintTextColor(MUTED);search.setTextColor(TEXT);search.setTextSize(16);search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);search.setPadding(dp(14),dp(12),dp(14),dp(12));search.setBackground(bg(BG,14));search.setContentDescription("Rechercher une application");add(sheet,search,12);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);scroll.addView(rows);LinearLayout.LayoutParams listParams=new LinearLayout.LayoutParams(-1,0,1);listParams.topMargin=dp(10);sheet.addView(scroll,listParams);
        Runnable render=()->{
            rows.removeAllViews();int found=0;String query=search.getText().toString();
            java.util.List<DriveProjectCatalog.Entry> sorted=new java.util.ArrayList<>(entries);sorted.sort(java.util.Comparator.comparing(e->e.name.toLowerCase(java.util.Locale.ROOT)));for(DriveProjectCatalog.Entry e:sorted){
                if(!ProjectSearch.matches(e.name,e.id,query))continue;found++;
                boolean current=e.id.equals(selected),ready=DriveProjectCatalog.ready(e.id),allowed=DriveProjectCatalog.authorized(this,e.id);
                int surface=current?0xff183c5b:CARD;int indicator=allowed?0xff7be0ad:ready?ACCENT:0xffffc66b;
                LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(6),dp(8),dp(6));row.setMinimumHeight(dp(64));row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3038a8ff),bg(surface,3),bg(Color.WHITE,3)));
                View stripe=new View(this);stripe.setBackgroundColor(indicator);row.addView(stripe,new LinearLayout.LayoutParams(dp(4),dp(48)));android.widget.ImageView icon=new android.widget.ImageView(this);icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);String pkg=DriveProjectCatalog.pkg(e.id);try{icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));}catch(Exception absent){icon.setImageDrawable(modernIcon(R.drawable.ui_projects,indicator,36));}LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(42),dp(42));iconParams.leftMargin=dp(10);row.addView(icon,iconParams);
                LinearLayout details=new LinearLayout(this);details.setOrientation(1);LinearLayout.LayoutParams middle=new LinearLayout.LayoutParams(0,-2,1);middle.leftMargin=dp(12);row.addView(details,middle);
                add(details,text(e.name,16,TEXT,true),0);String label=allowed?"Autorisé":ready?(AtelierRecipe.selected(e.id)?"Recette expérimentale":"Recette prête · à autoriser"):"Recette à préparer";
                if(pkg!=null&&!pkg.isEmpty())add(details,text(pkg,11,MUTED,false),1);add(details,text(label,12,indicator,false),2);
                TextView end=text(current?"Sélectionné":"›",current?11:22,current?ACCENT:MUTED,current);row.addView(end,new LinearLayout.LayoutParams(-2,-2));
                row.setContentDescription(e.name+", "+label+(current?", sélectionné":""));row.setFocusable(true);row.setClickable(true);
                row.setOnClickListener(v->{DriveProjectCatalog.select(this,e.id);dialog.dismiss();show(0);});add(rows,row,1);View divider=new View(this);divider.setBackgroundColor(0xff304154);rows.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
            }
            count.setText(found+" / "+entries.size()+" applications");if(found==0)add(rows,text("Aucune application trouvée",15,MUTED,false),18);
        };
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){render.run();}public void afterTextChanged(android.text.Editable e){}});
        render.run();dialog.setContentView(sheet);dialog.setCanceledOnTouchOutside(true);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.BOTTOM);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.55f);int height=Math.min(dp(690),(int)(getResources().getDisplayMetrics().heightPixels*.83f));w.setLayout(-1,height);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
        sheet.requestFocus();sheet.setTranslationY(dp(40));sheet.setAlpha(.75f);sheet.animate().translationY(0).alpha(1f).setDuration(180).start();
    }
    private void addCatalogueProject(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(18),dp(10),dp(18),dp(10));form.setBackgroundColor(CARD);
        EditText name=field(form,"Nom de l’application","",false);
        EditText link=field(form,"Lien Drive du ZIP de sources (facultatif)","",false);
        new AlertDialog.Builder(this).setTitle("Ajouter une application").setView(form).setNegativeButton("Annuler",null)
            .setPositiveButton("Ajouter",(d,w)->{
                try{DriveProjectCatalog.add(this,val(name),val(link));show(0);notifyStatus("Projet ajouté · recette à préparer.");}
                catch(Exception e){notifyStatus(e.getMessage());}
            }).show();
    }
    private void restoreCatalogueProject(){
        java.util.List<DriveProjectCatalog.Entry> removed=DriveProjectCatalog.removed(this);
        if(removed.isEmpty()){notifyStatus("Aucun projet masqué.");return;}
        String[] names=new String[removed.size()];for(int i=0;i<names.length;i++)names[i]=removed.get(i).name;
        new AlertDialog.Builder(this).setTitle("Réafficher un projet").setItems(names,(d,w)->{
            try{DriveProjectCatalog.restore(this,removed.get(w).id);show(0);}
            catch(Exception e){notifyStatus(e.getMessage());}
        }).setNegativeButton("Annuler",null).show();
    }
    private void removeCatalogueProject(DriveProjectCatalog.Entry entry){
        new AlertDialog.Builder(this).setTitle("Retirer "+entry.name+" ?")
            .setMessage("Retrait local : le projet est masqué et son autorisation de compilation est révoquée.\n\nNettoyage Drive : Dot prépare un inventaire des sources, APK, sauvegardes et clés exclusifs. Aucun fichier n’est effacé à ce stade. Une clé partagée reste protégée.")
            .setNegativeButton("Annuler",null)
            .setNeutralButton("Retirer du catalogue",(d,w)->doTask("Retrait local",()->{
                DriveProjectCatalog.remove(this,entry.id);
                runOnUiThread(()->{if(!isDestroyed()){show(0);}});
                return "Projet masqué. Sources, APK et clés conservés sur Drive.";
            }))
            .setPositiveButton("Nettoyage Drive",(d,w)->new AlertDialog.Builder(this)
                .setTitle("Demander le nettoyage de "+entry.name+" ?")
                .setMessage("Demande privée pour les fichiers exclusifs de ce projet. Aucun effacement automatique ni suppression de clé partagée. Dot présentera la liste exacte avant toute mise à la corbeille.")
                .setNegativeButton("Annuler",null).setPositiveButton("Demander",(x,y)->doTask("Nettoyage Drive",()->{
                    DriveProjectCatalog.requestCleanup(this,entry.id);
                    runOnUiThread(()->{if(!isDestroyed()){show(0);}});
                    return "Demande déposée. Aucun fichier effacé ; inventaire à confirmer avec Dot.";
                })).show()).show();
    }
    private void projectPanel(){
        LinearLayout box=panel("Mes projets Android");
        note(box,ToolStore.status(this));
        String last=Workshop.state(this).getString("last","");
        EditText project=field(box,"Identifiant du projet",last,false);
        project.setHint("ex. carnet-de-route");
        btn(box,"Choisir un ZIP et compiler",true,()->{
            String p=val(project);
            if(!p.matches("[a-z][a-z0-9-]{0,62}")||ProjectSigning.fixed(p))throw new IllegalArgumentException("Utilise un nouvel identifiant en minuscules sans espace. Pour My Babyphone, utilise sa section dédiée.");
            new AlertDialog.Builder(this).setTitle("Compiler "+p+" ?")
                .setMessage("Paquet "+ProjectKey.pkg(p)+". Sélectionne uniquement tes sources de confiance. La clé sera recherchée automatiquement. L’APK signé et son ZIP seront enregistrés sur Drive.")
                .setNegativeButton("Annuler",null).setPositiveButton("Choisir le ZIP",(d,w)->{
                    prefs.edit().putString("picker_project",p).apply();pick(NEW_ZIP);
                }).show();
        });
        btn(box,"Enregistrer l’APK signé",false,()->{
            String p=val(project);
            if(!p.matches("[a-z][a-z0-9-]{0,62}")||ProjectSigning.fixed(p)||!Workshop.last(this,p).isFile())throw new IllegalArgumentException("Aucune compilation locale enregistrée pour ce projet.");
            prefs.edit().putString("export_project",p).apply();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE,p+"-"+Workshop.state(this).getLong(p+".code",0)+".apk"),SAVE_PROJECT);
        });
        btn(box,"Synchroniser avec Drive",false,()->{
            String p=val(project);
            if(!p.matches("[a-z][a-z0-9-]{0,62}")||ProjectSigning.fixed(p)||!Workshop.last(this,p).isFile())throw new IllegalArgumentException("Aucun APK pour ce projet.");
            doTask("Sauvegarde du projet",()->Workshop.archive(this,p,this::toolsProgress));
        });
        note(box,"Module simple · app/src/main/java ou kotlin, activité fr.atelier.client.MainActivity, ressources et bibliothèques listées dans app/atelier.lock. ZIP de 4 Mio maximum.");
        btn(box,"Ouvrir les projets sur Drive",false,()->open("https://example.invalid/configure-own-drive"+DriveVault.PROJECTS));
        btn(box,"Projets avancés · GitHub et CircleCI",false,()->show(4));
    }
    private void cloudPanel(){
        LinearLayout box=panel("Projets avancés");
        note(box,"Compose, Room, Hilt et KSP utilisent le projet Gradle du dépôt. React Native exige package-lock.json et Flutter pubspec.yaml. La compilation distante consomme le quota du service.");
        note(box,"Dans un dépôt de confiance, place le modèle dans .github/workflows/atelier-android.yml. Il compile la version Release et conserve le résultat dans Actions pendant 7 jours. Aucune clé locale n’est envoyée. La signature dépend du projet.");
        btn(box,"Enregistrer le modèle GitHub Actions",true,()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"atelier-android.yml"),CI_FILE));
        btn(box,"Ouvrir les résultats GitHub",false,()->open("https://github.com/"+JobPolicy.repo(val(repo))+"/actions"));
    }
    private void diagnostics(){
        agpStatus=text("",14,ACCENT,true);add(body,agpStatus,8);
        agpCancel=btn(body,"Arrêter",false,()->AgpTrial.cancel());
        LinearLayout trial=panel("Diagnostics du moteur");
        note(trial,"Ces essais facultatifs ne produisent pas de mise à jour.");
        note(trial,BuildToolPolicy.SUMMARY);
        note(trial,BuildToolPolicy.MEMORY);
        note(trial,BuildToolPolicy.REPOSITORIES);
        btn(trial,"Durées de la dernière compilation",false,()->doTask("Mesures de compilation",()->{
            SharedPreferences p=DrivePullJob.settings(this);String id=p.getString("build_ticket","");
            if(!DriveStatusTicket.ID.matcher(id).matches())return "Aucune mesure disponible.";
            org.json.JSONObject m=StageTiming.snapshot(id,p.getAll());if(m.length()==0)return "Aucune mesure disponible pour cette demande.";
            StringBuilder sb=new StringBuilder("Dernier ticket · tentative ").append(p.getInt("attempt:"+id,0));
            for(String phase:StageTiming.PHASES)if(m.has(phase)){long ms=m.getLong(phase);sb.append("\n").append(phase).append(" : ").append(String.format(java.util.Locale.FRANCE,"%.2f s",ms/1000.0));}
            return sb.append("\nMesures inclusives : Kotlin/Java font partie de Gradle ; Gradle fait partie de compilation. Intervalles d'attente et phases inachevées exclus.").toString();
        }));
        btn(trial,"Vérifier la configuration et les empreintes",true,()->doTask("Contrôle des modules",()->ToolStore.verifyInstalled(this,this::toolsProgress)));
        TextView last=text(prefs.getString("engine_status","Témoin local non testé sur cette installation."),14,MUTED,false);add(trial,last,9);
        note(trial,"Teste AAPT2 et l’assemblage d’un APK de démonstration sans Termux. Le fichier d’essai n’est pas installé. Le second essai compile un projet fixe hors ligne. Prévoir 700 Mo libres. Gradle et le secours fonctionnent en mode interprété. Prévoir quelques minutes.");
        btn(trial,"Tester le moteur intégré",true,()->doTask("Test moteur intégré",()->{
            File tool=new File(getApplicationInfo().nativeLibraryDir,"libaapt2.so");
            try(InputStream dex=getAssets().open("native-probe.dex")){
                String proof=NativeEngineProbe.test(tool.toPath(),jobDir.toPath(),dex);
                return "Android "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+") · "+Build.SUPPORTED_ABIS[0]+"\n"+proof;
            }
        }));
        note(trial,"Banc Java accéléré expérimental : comparaison C1/interprété sur le même témoin hors ligne. Aucun projet, aucune signature ou publication. Le moteur Release stable reste inchangé.");
        note(trial,FastJavaBench.label(this));
        btn(trial,"Comparer Java accéléré et stable",true,()->doTask("Banc Java isolé",()->FastJavaBench.compare(this)));
        btn(trial,"Tester Java + Kotlin · Gradle puis secours",true,()->doTask("Compilation locale du témoin",()->{
            ToolStore.ensure(this,this::toolsProgress,ToolPacks.JAVA);
            try(InputStream asset=ToolStore.open(this,ToolPacks.JAVA)){
                prefs.edit().putString("engine_status","Dernier essai Gradle commencé, résultat non confirmé.").apply();last.post(()->last.setText(prefs.getString("engine_status","")));
                String proof=EmbeddedGradle.test(asset,new File(getApplicationInfo().nativeLibraryDir).toPath(),jobDir.toPath());
                prefs.edit().putString("engine_status",proof).apply();last.post(()->last.setText(prefs.getString("engine_status","")));
                return proof;
            }catch(IOException e){
                prefs.edit().putString("engine_status","Dernier essai du moteur en échec.").apply();last.post(()->last.setText(prefs.getString("engine_status","")));
                String code=e.getMessage();
                if(code!=null&&code.matches("Moteur · [A-Za-z0-9éèô ·-]{1,160}")){
                    prefs.edit().putString("engine_status",code).apply();last.post(()->last.setText(prefs.getString("engine_status","")));
                    throw new IOException(code);
                }
                throw new IOException("Essai local incomplet. Vérifie le stockage et le moteur ARM64.");
            }
        }));
        agpStart=btn(trial,"Tester le plugin Android Gradle hors ligne",false,()->{
            if(busy){notifyStatus("Une opération est déjà en cours");return;}
            AgpTrial.begin(this);renderTrial();
        });
        btn(trial,"Télécharger depuis Drive et tester My Babyphone",true,()->{
            if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}
            AgpTrial.begin(this,null,true);renderTrial();
        });
        note(trial,"22 Mo · progression et reprise dans Atelier. En cas de coupure, réappuie sur le même bouton. Après vérification, la compilation démarre sans signature ni envoi.");
        btn(trial,"Tester My Babyphone 0.9.44 hors ligne",false,()->{
            if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}
            pick(PICK_BABY);
        });
        note(trial,"Sélectionne Babyphone-0.9.44-test.zip. Seul le fichier vérifié est accepté. APK temporaire sans signature, installation ni envoi.");


        renderTrial();
        note(trial,"Essai AGP · 2 Go libres. Écran maintenu allumé pendant le test local. Arrêt après 20 min sans nouvelle étape ou 60 min de moteur. Module Java/Kotlin avec ressources Android. Aucun script du ZIP n’est exécuté.");
        btn(trial,"Tester en arrière-plan",false,()->notifyStatus(BackgroundNativeProbe.schedule(this)));
        btn(trial,"Lire le résultat du test",false,()->new AlertDialog.Builder(this).setTitle("Essai en arrière-plan")
            .setMessage(BackgroundNativeProbe.status(this)).setPositiveButton("OK",null).show());
        btn(trial,"Annuler l’essai en arrière-plan",false,()->{BackgroundNativeProbe.cancel(this);notifyStatus("Essai annulé.");});
    }
    private void localPanel(){
        LinearLayout box=panel("My Babyphone · mise à jour");
        note(box,"Atelier retrouve automatiquement la clé My Babyphone sur ce téléphone ou dans Drive. Compilation et signature sur le téléphone. Garde Atelier ouvert et prévois 2 Go libres.");

        CheckBox sync=new CheckBox(this);
        sync.setText("Enregistrer automatiquement APK signé et ZIP des sources sur Drive privé");
        sync.setTextColor(TEXT);sync.setChecked(prefs.getBoolean("apk_sync",true));
        sync.setOnCheckedChangeListener((b,on)->prefs.edit().putBoolean("apk_sync",on).apply());add(box,sync,8);
        btn(box,"Compiler et signer depuis Drive",true,()->{
            if(busy||AgpTrial.active()){notifyStatus("Opération en cours");return;}
            new AlertDialog.Builder(this).setTitle("Compiler la base 0.9.44 ?")
                .setMessage("Les sources de référence remplaceront les éventuelles corrections locales dans le nouvel APK. Android te demandera de confirmer son installation.")
                .setNegativeButton("Annuler",null).setPositiveButton("Compiler",(d,w)->withSigningKey(BabyRelease.PROJECT,()->{AgpTrial.begin(this,null,true,true);renderTrial();})).show();
        });
        btn(box,"Compiler et signer un ZIP local",false,()->{
            if(busy||AgpTrial.active()){notifyStatus("Opération en cours");return;}
            new AlertDialog.Builder(this).setTitle("Autoriser la signature du ZIP choisi ?")
                .setMessage("Choisis uniquement tes propres sources My Babyphone. Le code Kotlin peut changer et aura accès aux données de l’application installée. Les scripts et bibliothèques modifiés sont refusés.")
                .setNegativeButton("Annuler",null).setPositiveButton("Choisir mon ZIP",(d,w)->pick(LOCAL_ZIP)).show();
        });
        btn(box,"Enregistrer le dernier APK signé",false,()->{
            if(busy||AgpTrial.active()){notifyStatus("Opération en cours");return;}
            if(!LocalRelease.last(this).isFile()){notifyStatus("Aucun APK signé local disponible");return;}
            Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE,"My-Babyphone-"+getSharedPreferences("baby_local",0).getInt("code",0)+".apk");
            startActivityForResult(save,LOCAL_SAVE);
        });
        btn(box,"Synchroniser le dernier APK et ses sources",false,()->doTask("Sauvegarde APK",()->{
            if(!LocalRelease.last(this).isFile())return "Aucun APK signé local.";
            try{return VaultSync.archive(this);}catch(DriveMailbox.Blocked e){return DriveFeedback.describe(e.code);}
            catch(Exception e){return "Copie Drive non confirmée. APK conservé localement.";}
        }));

        note(box,"Pour installer, ouvre l’APK enregistré dans Fichiers. Le dernier APK réussi reste disponible après une interruption.");
    }
    private Button agpStart,agpCancel;
    private TextView agpStatus;
    private boolean watching,hadTrial;
    private final Handler trialHandler=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::renderTrial;
    private void renderTrial(){
        trialHandler.removeCallbacks(tick);
        boolean active=AgpTrial.active();
        getWindow().getDecorView().setKeepScreenOn(active&&watching);
        String value=AgpTrial.label(this);
        if(agpStatus!=null){
            agpStatus.setVisibility(active?View.GONE:View.VISIBLE);agpStatus.setText(value);
            if(agpStart!=null)agpStart.setEnabled(!active);
            agpCancel.setVisibility(active?View.VISIBLE:View.GONE);
        }
        if(!busy&&(active||hadTrial)&&status!=null)notifyStatus(value);
        hadTrial=active;
        if(active&&watching)trialHandler.postDelayed(tick,1000);
    }
    private String seenCatalogueRevision="";
    private void refreshCatalogueSelection(){String revision=DriveProjectCatalog.changes(this).getString("remote_revision","");if(!revision.equals(seenCatalogueRevision)){seenCatalogueRevision=revision;if(tab==0&&!isDestroyed()&&root!=null)show(0);}}
    private final SharedPreferences.OnSharedPreferenceChangeListener catalogueChanges=(p,key)->{if("remote_revision".equals(key))runOnUiThread(this::refreshCatalogueSelection);};
    @Override protected void onStart(){
        super.onStart();DriveDelivery.prefs(this).registerOnSharedPreferenceChangeListener(deliveryChanges);refreshDelivery();VoiceSign.prefs(this).registerOnSharedPreferenceChangeListener(voiceChanges);PushWake.prefs(this).registerOnSharedPreferenceChangeListener(pushWakeChanges);RemoteConsole.prefs(this).registerOnSharedPreferenceChangeListener(consoleChanges);DriveProjectCatalog.changes(this).registerOnSharedPreferenceChangeListener(catalogueChanges);refreshCatalogueSelection();DriveStatusJob.restore(this);DrivePullJob.resumeOnLaunch(this);watching=true;renderTrial();DrivePullJob.settings(this).registerOnSharedPreferenceChangeListener(relayChanges);refreshRelay();
    }
    @Override protected void onStop(){
        DriveDelivery.prefs(this).unregisterOnSharedPreferenceChangeListener(deliveryChanges);pendingApkHandler.removeCallbacks(deliveryRefresh);
        DriveProjectCatalog.changes(this).unregisterOnSharedPreferenceChangeListener(catalogueChanges);
        PushWake.prefs(this).unregisterOnSharedPreferenceChangeListener(pushWakeChanges);RemoteConsole.prefs(this).unregisterOnSharedPreferenceChangeListener(consoleChanges);
        watching=false;getWindow().getDecorView().setKeepScreenOn(false);trialHandler.removeCallbacks(tick);
        DrivePullJob.settings(this).unregisterOnSharedPreferenceChangeListener(relayChanges);relayUiHandler.removeCallbacks(relayRefresh);VoiceSign.prefs(this).unregisterOnSharedPreferenceChangeListener(voiceChanges);super.onStop();
    }
    private TextView engineChip(DriveProjectCatalog.Entry e){
        EngineSelector.Decision choice=EngineSelector.preview(this,e.id);String engine=EngineSelectorPolicy.NEW.equals(choice.engine)?"9.9":"8.13";String title=EngineSelectorPolicy.AUTO.equals(choice.mode)?"A·"+engine:engine;
        TextView chip=text(title+" ▾",11,ACCENT,true);chip.setGravity(Gravity.CENTER);chip.setSingleLine(true);chip.setBackground(bg(0xff20394c,6));chip.setPadding(dp(4),0,dp(4),0);chip.setContentDescription("Moteur "+e.name+" : "+choice.mode+", "+choice.engine+". "+choice.reason);chip.setClickable(true);chip.setFocusable(true);
        chip.setOnClickListener(v->showEngineMenu(chip,e));return chip;
    }
    private void showEngineMenu(View anchor,DriveProjectCatalog.Entry e){
        if(!DriveProjectCatalog.ready(e.id)){notifyStatus("Recette à préparer pour "+e.name);return;}
        EngineSelector.Decision d=EngineSelector.preview(this,e.id);PopupMenu menu=new PopupMenu(this,anchor);
        menu.getMenu().add(0,1,0,"Automatique · "+d.engine+" ("+d.reason+")");menu.getMenu().add(0,2,1,"Gradle 8.13 · historique");menu.getMenu().add(0,3,2,d.eligible?"Gradle 9.9.4 · nouveau":"Gradle 9.9.4 · compilation intégrale non disponible").setEnabled(d.eligible);
        menu.getMenu().setGroupCheckable(0,true,true);menu.getMenu().findItem(EngineSelectorPolicy.OLD.equals(d.mode)?2:EngineSelectorPolicy.NEW.equals(d.mode)?3:1).setChecked(true);
        menu.setOnMenuItemClickListener(item->{int n=item.getItemId();if(n==3&&!EngineSelector.preview(this,e.id).eligible)return false;EngineSelector.setMode(this,e.id,n==1?EngineSelectorPolicy.AUTO:n==2?EngineSelectorPolicy.OLD:EngineSelectorPolicy.NEW);notifyStatus("Moteur "+e.name+" · "+EngineSelector.preview(this,e.id).engine+" · prochaine compilation");show(0);return true;});menu.show();
    }
    private void fixedProjectsHeader(){
        LinearLayout fixed=new LinearLayout(this);fixed.setOrientation(1);fixed.setPadding(dp(8),dp(5),dp(8),dp(5));fixed.setBackground(bg(CARD,12));add(root,fixed,6);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);add(fixed,actions,0);
        status=text(busy||!BuildControl.snapshot()[0].isEmpty()?"Opération en cours":"Prêt",14,ACCENT,true);actions.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        inlineConsole=text("",12,TEXT,false);inlineConsole.setTypeface(android.graphics.Typeface.MONOSPACE);
        inlineConsole.setPadding(dp(6),dp(4),dp(6),dp(4));inlineConsole.setBackground(bg(BG,6));
        inlineConsole.setSingleLine(true);inlineConsole.setMaxLines(1);inlineConsole.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams inlineSize=new LinearLayout.LayoutParams(-1,-2);inlineSize.topMargin=dp(3);fixed.addView(inlineConsole,inlineSize);inlineConsole.setVisibility(View.GONE);
        relaySummary=text("",12,MUTED,false);add(fixed,relaySummary,3);
        java.util.List<DriveProjectCatalog.Entry> entries=new java.util.ArrayList<>(DriveProjectCatalog.list(this));entries.sort(java.util.Comparator.comparing(e->e.name.toLowerCase(java.util.Locale.ROOT)));String selected=DriveProjectCatalog.selected(this);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);scroll.addView(rows);LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(4*40));size.topMargin=dp(4);fixed.addView(scroll,size);
        int selectedIndex=-1,i=0;for(DriveProjectCatalog.Entry e:entries){boolean current=e.id.equals(selected);if(current)selectedIndex=i;boolean authorized=DriveProjectCatalog.authorized(this,e.id),ready=DriveProjectCatalog.ready(e.id);int color=ready&&authorized?0xff7be0ad:ACCENT;
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(bg(current?0xff183c5b:BG,6));row.setPadding(dp(4),0,dp(6),0);View strip=new View(this);strip.setBackgroundColor(ready?color:0xffffc66b);row.addView(strip,new LinearLayout.LayoutParams(dp(4),dp(30)));android.widget.ImageView icon=new android.widget.ImageView(this);try{icon.setImageDrawable(getPackageManager().getApplicationIcon(DriveProjectCatalog.pkg(e.id)));}catch(Exception missing){icon.setImageDrawable(modernIcon(R.drawable.ui_projects,color,25));}if(!ready)icon.setColorFilter(ACCENT);LinearLayout.LayoutParams il=new LinearLayout.LayoutParams(dp(27),dp(27));il.leftMargin=dp(6);row.addView(icon,il);
            TextView label=text(e.name,14,ready?TEXT:ACCENT,current);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams ll=new LinearLayout.LayoutParams(0,-2,1);ll.leftMargin=dp(6);row.addView(label,ll);LinearLayout.LayoutParams chipSize=new LinearLayout.LayoutParams(dp(62),dp(34));chipSize.leftMargin=dp(3);chipSize.rightMargin=dp(5);row.addView(engineChip(e),chipSize);row.addView(text(current?"✓":authorized?"●":ready?"Prêt":"À préparer",11,color,true),new LinearLayout.LayoutParams(-2,-2));
            row.setContentDescription(e.name+(current?", sélectionné":""));row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->{DriveProjectCatalog.select(this,e.id);show(0);});LinearLayout.LayoutParams rl=new LinearLayout.LayoutParams(-1,dp(38));rl.bottomMargin=dp(2);rows.addView(row,rl);i++;}
        if(entries.isEmpty())add(rows,text("Aucun projet affiché",14,MUTED,false),5);else if(selectedIndex>=0){final int y=dp(40)*Math.max(0,selectedIndex-1);scroll.post(()->scroll.scrollTo(0,y));}
        refreshRelay();
    }
    private TextView deliveryView;private ProgressBar deliveryProgress;
    private final Runnable deliveryRefresh=this::refreshDelivery;
    private final SharedPreferences.OnSharedPreferenceChangeListener deliveryChanges=(p,key)->{if("ack_id".equals(key)||"ack".equals(key)||"stage".equals(key)||"bytes".equals(key)||"ms".equals(key)||"state".equals(key)){pendingApkHandler.removeCallbacks(deliveryRefresh);pendingApkHandler.post(deliveryRefresh);}};
    private void refreshDelivery(){if(deliveryView==null||deliveryProgress==null)return;deliveryView.setText(DriveDelivery.state(this));deliveryProgress.setProgress(DriveDelivery.percent(this));}
    private void openReceivedFiles(){
        android.net.Uri dir=android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download/My Atelier");
        try{android.content.Intent view=new android.content.Intent(android.content.Intent.ACTION_VIEW);view.setDataAndType(dir,android.provider.DocumentsContract.Document.MIME_TYPE_DIR);startActivity(view);return;}catch(RuntimeException ignored){}
        try{android.content.Intent picker=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);picker.addCategory(android.content.Intent.CATEGORY_OPENABLE);picker.setType("*/*");picker.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,dir);startActivity(picker);}catch(RuntimeException unavailable){notifyStatus("Ouvre Mes fichiers > Téléchargements > My Atelier");}
    }
    private void continuityPanel(){
        LinearLayout box=panel("Continuité et synchronisation");
        note(box,"Livraison de fichiers par Drive privé, commande Firebase signée, appareil associé et SHA-256. Aucune installation automatique.");
        btn(box,"Associer un appareil (code sécurisé)",false,()->PairedDevices.pairing(this));
        btn(box,"Gérer les appareils associés",false,()->PairedDevices.manage(this));
        CheckBox receiveDrive=new CheckBox(this);receiveDrive.setText("Autoriser les livraisons par Drive depuis Dot associé");receiveDrive.setTextColor(TEXT);receiveDrive.setSaveEnabled(false);receiveDrive.setChecked(DriveDelivery.enabled(this));
        receiveDrive.setOnCheckedChangeListener((v,on)->{if(!DriveDelivery.enable(this,on)){receiveDrive.setChecked(false);notifyStatus("Associe Dot et connecte Drive d’abord.");}});add(box,receiveDrive,4);
        note(box,"Dépôt vérifié dans Téléchargements/My Atelier, uniquement sur demande. Aucun lancement automatique.");
        deliveryView=text(DriveDelivery.state(this),14,TEXT,false);add(box,deliveryView,6);
        deliveryProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);deliveryProgress.setMax(100);add(box,deliveryProgress,4);refreshDelivery();
        btn(box,"Mes fichiers reçus",false,this::openReceivedFiles);
        CheckBox allow=new CheckBox(this);allow.setText("Recevoir les points de reprise signés par Firebase");allow.setTextColor(TEXT);allow.setSaveEnabled(false);allow.setChecked(Handoff.enabled(this));
        allow.setOnCheckedChangeListener((v,on)->{if(!Handoff.enable(this,on))notifyStatus("Enregistrement impossible");PushRelay.refresh(this);});add(box,allow,4);
        note(box,"Projet · "+DriveProjectCatalog.selected(this));
        note(box,Handoff.describe(this,DriveProjectCatalog.selected(this)));
        note(box,"Ce point décrit la version annoncée. Il ne télécharge aucun fichier et ne lance aucune installation.");
    }
    private void phonePanel(){LinearLayout box=panel("Pilotage du téléphone");note(box,"Commandes Firebase explicitement autorisées. Aucun accès général, aucune capture audio, téléphone non rooté.");
        CheckBox local=new CheckBox(this);local.setText("Diagnostic local par Firebase, même sans Drive");local.setTextColor(TEXT);local.setSaveEnabled(false);local.setChecked(OfflineDiagnostic.enabled(this));
        local.setOnCheckedChangeListener((v,on)->{if(!OfflineDiagnostic.enable(this,on))notifyStatus("Enregistrement impossible");PushRelay.refresh(this);});add(box,local,4);
        note(box,"Commandes signées uniquement. Sauvegarde différée sur le compte associé si le diagnostic Drive est autorisé. Aucun envoi direct du bilan.");
        note(box,OfflineDiagnostic.summary(this));
        for(String[] cfg:new String[][]{{"audio","Autoriser le changement de sortie de l’appel (expérimental)"},{"volume","Autoriser le volume multimédia"},{"settings","Autoriser l’ouverture des réglages Android"},{"launch","Autoriser l’ouverture d’une application choisie"}}){CheckBox cb=new CheckBox(this);cb.setText(cfg[1]);cb.setTextColor(TEXT);cb.setChecked(PhoneCommands.enabled(this,cfg[0]));cb.setSaveEnabled(false);cb.setOnCheckedChangeListener((v,on)->PhoneCommands.enable(this,cfg[0],on));add(box,cb,4);}
        for(String[] cfg:new String[][]{{"launch_youtube_music","Autoriser l’ouverture directe de YouTube Music"},{"launch_waze","Autoriser l’ouverture directe de Waze"},{"launch_whatsapp","Autoriser l’ouverture directe de WhatsApp"},{"cast_salon","Autoriser le guide Cast vers Enceinte Salon"}}){CheckBox cb=new CheckBox(this);cb.setText(cfg[1]);cb.setTextColor(TEXT);cb.setChecked(PhoneCommands.enabled(this,cfg[0]));cb.setSaveEnabled(false);cb.setOnCheckedChangeListener((v,on)->PhoneCommands.enable(this,cfg[0],on));add(box,cb,4);}
        note(box,"Autorisations permanentes individuelles et révocables. Pour Enceinte Salon, active aussi YouTube Music ; la sélection Cast se fait dans l’application officielle, en Wi-Fi. Une ouverture ne déclenche pas automatiquement de lecture.");
        for(String[] cfg:new String[][]{{"browser_update","Autoriser l’ouverture du lien APK vérifié"},{"music_browser_control","Autoriser lecture et pause YouTube Music via sa session publique"}}){CheckBox cb=new CheckBox(this);cb.setText(cfg[1]);cb.setTextColor(TEXT);cb.setChecked(PhoneCommands.enabled(this,cfg[0]));cb.setSaveEnabled(false);cb.setOnCheckedChangeListener((v,on)->PhoneCommands.enable(this,cfg[0],on));add(box,cb,4);}
        CheckBox whats=new CheckBox(this);whats.setText("Autoriser l’ouverture ciblée de WhatsApp");whats.setChecked(WhatsAppCommands.enabled(this));whats.setTextColor(TEXT);whats.setSaveEnabled(false);whats.setOnCheckedChangeListener((v,on)->WhatsAppCommands.enable(this,on));add(box,whats,4);
        note(box,"WhatsApp ouvre un brouillon. Relis le contact et le texte, puis envoie dans WhatsApp. Atelier ne lit pas tes conversations.");
        note(box,"Musique en appel : commandes dédiées à la session publique YouTube Music uniquement, si elle accepte My Atelier. Aucun accès aux notifications, ni touche multimédia globale. Sortie et volume restent sous ton contrôle.");
        note(box,"Dernière commande téléphone · "+PhoneCommands.prefs(this).getString("last_state","aucune"));
        CheckBox draft=new CheckBox(this);draft.setText("Autoriser les brouillons WhatsApp dictés");draft.setChecked(WhatsAppCommands.draftEnabled(this));draft.setTextColor(TEXT);draft.setSaveEnabled(false);draft.setOnCheckedChangeListener((v,on)->WhatsAppCommands.enableDraft(this,on));add(box,draft,4);
        note(box,"Le brouillon est inséré dans la conversation choisie ; relis-le puis envoie-le toi-même. Aucun accès aux messages reçus ni envoi automatique. Voice Access (option Android) peut permettre de toucher Envoyer avec la voix ; à tester pendant un appel.");
        note(box,"Ouvre uniquement une discussion demandée, sans lire ni envoyer de message. Si Atelier est en arrière-plan, touche la notification Android.");
        btn(box,"Autoriser les appareils Bluetooth",false,()->{if(Build.VERSION.SDK_INT>=31)requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},781);});
        note(box,"Sortie de voiture : Sony WF-C510 si disponibles, sinon haut-parleur du téléphone. Android peut refuser le changement de l’appel d’une autre application. Aucun changement de mode audio ni coupure Bluetooth.");
        btn(box,"Choisir une application favorite",false,()->{java.util.List<android.content.pm.ResolveInfo> apps=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);apps.sort(java.util.Comparator.comparing(v->v.loadLabel(getPackageManager()).toString().toLowerCase(java.util.Locale.ROOT)));java.util.List<String> titles=new java.util.ArrayList<>(),pkgs=new java.util.ArrayList<>();for(android.content.pm.ResolveInfo a:apps)if(!a.activityInfo.packageName.equals(getPackageName())&&!pkgs.contains(a.activityInfo.packageName)){pkgs.add(a.activityInfo.packageName);titles.add(a.loadLabel(getPackageManager()).toString());}new AlertDialog.Builder(this).setTitle("Application pouvant être ouverte à distance").setItems(titles.toArray(new String[0]),(d,n)->{PhoneCommands.prefs(this).edit().putString("favorite",pkgs.get(n)).apply();notifyStatus("Application favorite : "+titles.get(n));}).setNegativeButton("Annuler",null).show();});
        btn(box,"Tester la sortie Sony / téléphone",false,()->{String value=PhoneCommands.audioRoute(this);PhoneCommands.record(this,"local","phone-route-sony",value);notifyStatus("Résultat audio : "+value);});
        note(box,"Les commandes qui affichent des écrans nécessitent Atelier au premier plan. Le diagnostic peut signaler si l’écran est verrouillé.");
    }
    private Button quickVoiceButton(LinearLayout row,String title,Runnable action){
        Button b=new Button(this);styleButton(b,false,12);b.setText(title);b.setTextSize(12);b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);b.setPadding(dp(3),dp(3),dp(3),dp(3));b.setMaxLines(2);b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(2),0,dp(2),0);row.addView(b,lp);b.setOnClickListener(v->action.run());return b;
    }
    private void quickMessage(String value){Toast.makeText(this,value,Toast.LENGTH_SHORT).show();}
    private void refreshVoiceShortcut(){
        if(voiceShortcutButton==null)return;
        boolean active=DotVoicePilotService.listening();if(active)voiceStartPending=0;
        boolean pending=!active&&SystemClock.elapsedRealtime()<voiceStartPending;
        String label=active?(DotVoicePilotService.callMode(this)?"Écoute locale\nON · pause":"Écoute locale\nON"):pending?"Écoute locale\nDémarrage…":"Écoute locale\nOFF";
        if(!label.contentEquals(voiceShortcutButton.getText()))voiceShortcutButton.setText(label);
        voiceShortcutButton.setEnabled(!pending);voiceShortcutButton.setContentDescription(active?"Arrêter l’écoute vocale locale":pending?"Démarrage de l’écoute vocale locale":"Activer l’écoute vocale locale silencieuse");
    }
    private void toggleVoiceShortcut(){
        if(DotVoicePilotService.listening()){
            voiceStartPending=0;stopService(new Intent(this,DotVoicePilotService.class));
            NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)nm.cancel(DotVoicePilotService.RESULT_ID);
            quickMessage("Arrêt de l’écoute demandé.");refreshVoiceShortcut();return;
        }
        if(SystemClock.elapsedRealtime()<voiceStartPending)return;
        if(DotVoicePilotActivity.startSilentShortcut(this,updateVisible,780,781,this::quickMessage))voiceStartPending=SystemClock.elapsedRealtime()+2500;
        refreshVoiceShortcut();
    }
    private void openChatGptLive(){
        KeyguardManager km=getSystemService(KeyguardManager.class);
        if(!updateVisible||!hasWindowFocus()||km==null||km.isKeyguardLocked()||km.isDeviceLocked()){quickMessage("Déverrouille le téléphone pour ouvrir ChatGPT.");return;}
        Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/voice")).setPackage("com.openai.chatgpt");
        try{
            android.content.pm.ResolveInfo info=getPackageManager().resolveActivity(intent,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if(info==null||info.activityInfo==null||!"com.openai.chatgpt".equals(info.activityInfo.packageName)||!info.activityInfo.exported||!info.activityInfo.enabled||
                (info.activityInfo.permission!=null&&checkSelfPermission(info.activityInfo.permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED)){quickMessage("Lien vocal ChatGPT indisponible.");return;}
            if(!hasWindowFocus()||km.isKeyguardLocked()||km.isDeviceLocked())return;
            startActivity(intent);quickMessage("ChatGPT ouvert : touche Voix si nécessaire.");
        }catch(RuntimeException refused){quickMessage("Impossible d’ouvrir ChatGPT Live.");}
    }
    private void show(int selected){
        if(selected==2)selected=3;deliveryView=null;deliveryProgress=null;
        activeLine=null;toolLine=null;agpStart=null;agpStatus=null;relaySummary=null;relayDetail=null;inlineConsole=null;tab=selected;logView=null;driveStatusView=null;
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);
        root.setPadding(dp(12),dp(8),dp(12),dp(6));
        root.setOnApplyWindowInsetsListener((v,i)->{root.setPadding(dp(12)+i.getSystemWindowInsetLeft(),dp(8)+i.getSystemWindowInsetTop(),dp(12)+i.getSystemWindowInsetRight(),dp(6)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
        setContentView(root);
        LinearLayout appHeader=new LinearLayout(this);appHeader.setGravity(Gravity.CENTER_VERTICAL);
        appHeader.addView(text("My Atelier",23,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        appHeader.addView(text(installedVersion()+" · ARM64",12,MUTED,false));add(root,appHeader,0);
        LinearLayout quickVoiceRow=new LinearLayout(this);quickVoiceRow.setGravity(Gravity.CENTER_VERTICAL);
        quickVoiceButton(quickVoiceRow,"Ouvrir Dot",()->startActivity(new Intent(this,DotCallActivity.class)));
        voiceShortcutButton=quickVoiceButton(quickVoiceRow,"Écoute locale\nOFF",this::toggleVoiceShortcut);
        quickVoiceButton(quickVoiceRow,"ChatGPT Live\nVoix manuelle",this::openChatGptLive);
        add(root,quickVoiceRow,3);refreshVoiceShortcut();
        add(root,text(prefs.getString("verified_google","").isEmpty()?"Drive à connecter":"Drive configuré",12,MUTED,false),2);
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(0);
        String[] titles={"Projets","APK et clés","Réglages","Domotique"};int[] indices={0,1,3,-1};
        int[] icons={R.drawable.ui_projects,R.drawable.ui_key,R.drawable.ui_settings,R.drawable.ui_home};
        for(int i=0;i<titles.length;i++){
            final int index=indices[i];Button b=new Button(this);b.setText(titles[i]);b.setTextSize(12);b.setSelected(index==selected);
            styleButton(b,index==selected,12);b.setGravity(Gravity.CENTER);b.setPadding(dp(2),dp(6),dp(2),dp(6));b.setMaxLines(2);
            b.setCompoundDrawables(null,modernIcon(icons[i],index==selected?BG:ACCENT,22),null,null);b.setCompoundDrawablePadding(dp(3));
            LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(72),1);l.setMargins(dp(2),0,dp(2),0);nav.addView(b,l);
            b.setOnClickListener(v->{if(tab==4)saveRemote();if(index==-1)startActivity(new Intent(this,DomotiqueActivity.class));else show(index);});
        }
        add(root,nav,10);
        if(tab==0)fixedProjectsHeader();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setPadding(dp(4),dp(4),dp(4),dp(12));
        body=new LinearLayout(this);body.setOrientation(1);scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(tab!=0){status=text(busy?"Opération en cours — voir Console":"Prêt",14,ACCENT,true);add(body,status,8);}
        if(tab==0){
        cataloguePanel();
        LinearLayout quick=panel("Actions rapides");
        btn(quick,"Installer un APK signé sauvegardé",false,this::choosePendingApk);
        agpStatus=text("",14,ACCENT,true);add(quick,agpStatus,6);
        agpCancel=btn(quick,"Arrêter l’essai local",false,()->{AgpTrial.cancel();renderTrial();});
        if(prefs.getString("verified_google","").isEmpty())googlePanel();
        projectPanel();
        localPanel();
        renderTrial();
        if(!prefs.getString("verified_google","").isEmpty())googlePanel();
        LinearLayout pull=panel("Relais-OPPO · compilation Release");
        note(pull,"Place REQ-<uuid>.json directement dans Relais-OPPO. Android programme la lecture toutes les 15 minutes environ. Un accusé est déposé pour chaque ticket accepté. Autorise le ZIP Java/Kotlin. La clé est recherchée automatiquement par application. Les scripts distants sont refusés. La progression apparaît aussi en haut de cet onglet.");
        android.content.SharedPreferences local=DrivePullJob.settings(this);
        if(local.getLong("until",0)>System.currentTimeMillis())note(pull,"Quota Drive · reprise au plus tôt le "+java.text.DateFormat.getDateTimeInstance().format(new Date(local.getLong("until",0))));
        relayDetail=text("",15,ACCENT,true);add(pull,relayDetail,8);refreshRelay();
        
        EditText projectName=field(pull,"Projet autorisé",local.getString("project",""),false);
        java.util.List<String> permanent=ProjectGrant.projects(this);
        note(pull,"Projets autorisés en permanence : "+(permanent.isEmpty()?"aucun":android.text.TextUtils.join(", ",permanent)));
        note(pull,"Autorisation permanente = même projet, même clé, nouvelles sources vérifiées sur Drive sans saisir leur empreinte. Compatible avec les modules Java/Kotlin simples, My Babyphone et la référence My Mirror 0.3.25. Les scripts distants restent refusés. Les autres projets avancés nécessitent une recette dédiée.");
        btn(pull,"Autoriser ce projet une seule fois",true,()->{
            String project=val(projectName);
            if(KnownKeyPolicy.requiresRecipe(project))throw new IllegalArgumentException("Application connue : recette dédiée requise. My Babyphone : utilise Préremplir My Babyphone.");
            if(!project.matches("[a-z][a-z0-9-]{0,62}"))throw new IllegalArgumentException("Choisis un identifiant de projet valide.");
            String pkg=PortableRecipes.selected(project)?PortableRecipes.get(project).pkg:MeteoRecipe.selected(project)?MeteoRecipe.PKG:GptTvRecipe.selected(project)?GptTvRecipe.PKG:ChromeRecipe.selected(project)?ChromeRecipe.PKG:AutoRecipe.selected(project)?AutoRecipe.PKG:MirrorRecipe.selected(project)?MirrorRecipe.PKG:OpelRecipe.selected(project)?OpelRecipe.PKG:BabyRelease.PROJECT.equals(project)?BabyRelease.PKG:OfflineProject.pkg(project);
            new AlertDialog.Builder(this).setTitle("Autoriser durablement "+project+" ?")
                .setMessage("Paquet : "+pkg+". Les prochaines sources contrôlées de ce projet seront compilées et signées automatiquement depuis le dossier Drive privé. Même certificat. Diagnostic distant en lecture seule activé. Révocation possible ici. Aucun script distant, installation automatique ni envoi de clé.")
                .setNegativeButton("Annuler",null).setPositiveButton("Autoriser",(d,w)->withSigningKey(project,()->doTask("Autorisation permanente",()->{
                    DrivePullJob.enablePermanent(this,project);
                    runOnUiThread(()->{if(!isDestroyed()){show(0);try{DrivePullJob.now(this);}catch(Exception deferred){notifyStatus("Vérification périodique prévue.");}}});
                    return "Projet autorisé sur Drive · "+project+" · les prochaines sources ne nécessitent plus de confirmation.";
                }))).show();
        });
        btn(pull,"Autoriser My Opel Plus · nouvelle clé",true,()->{
            new AlertDialog.Builder(this).setTitle("Autoriser My Opel Plus ?")
                .setMessage("Nouvelle clé dédiée approuvée · sources de référence vérifiées. La phrase de récupération reste sur le téléphone. Aucune installation automatique. Les autres projets restent inchangés.")
                .setNegativeButton("Annuler",null).setPositiveButton("Autoriser",(d,w)->withSigningKey(OpelRecipe.PROJECT,()->doTask("Autorisation My Opel Plus",()->{
                    DrivePullJob.enablePermanent(this,OpelRecipe.PROJECT);
                    runOnUiThread(()->{if(!isDestroyed()){show(0);try{DrivePullJob.now(this);}catch(Exception deferred){notifyStatus("Vérification périodique prévue.");}}});
                    return "My Opel Plus autorisé avec sa nouvelle signature.";
                }))).show();
        });
        btn(pull,"Préremplir My Mirror",false,()->{
            projectName.setText(MirrorRecipe.PROJECT);
            notifyStatus("My Mirror · Bouncy Castle 1.87 intégré · autorise le projet une seule fois.");
        });
        btn(pull,"Révoquer ce projet permanent",false,()->{
            String project=val(projectName);
            if(ProjectGrant.cert(this,project).isEmpty())throw new IllegalArgumentException("Projet permanent non enregistré.");
            new AlertDialog.Builder(this).setMessage("Retirer l’autorisation permanente de "+project+" ? La clé reste protégée.")
                .setNegativeButton("Annuler",null).setPositiveButton("Retirer",(d,w)->{DrivePullJob.revokePermanent(this,project);show(0);}).show();
        });
        EditText approvedSha=field(pull,"SHA-256 des sources · mode ponctuel uniquement",local.getString("sha",""),false);
        note(pull,!permanent.isEmpty()?"Compilation automatique permanente active.":(local.getString("release_grant","").isEmpty()?"Compilation automatique désactivée.":"Compilation et signature ponctuelles autorisées pour le profil enregistré."));
        btn(pull,"Préremplir le test Java + Kotlin",false,()->{
            projectName.setText("demo");
            approvedSha.setText("346dc5eb49d742dcf795de7791149ab66a6fc1388e519d2105b7eacab39d6f5b");
        });
        CheckBox pause=new CheckBox(this);
        pause.setText("Essai de reprise · interrompre une fois après envoi et relecture de l’APK");
        pause.setTextColor(TEXT);pause.setSaveEnabled(false);add(pull,pause,6);
        note(pull,"Si coché, le prochain contrôle reprend le dépôt du résultat sans relancer le build.");
        btn(pull,"Préremplir le test AGP et reprise",false,()->{
            projectName.setText("agptest");
            approvedSha.setText("a008068ea717c3f5ec229e116dfa8d9474a4dc72127fd667655b2a140a834458");
            pause.setChecked(true);
            notifyStatus("Test prêt · vérifie et autorise ce profil pour le lancer.");
        });
        btn(pull,"Préremplir My Babyphone 0.9.44",false,()->{
            projectName.setText(BabyRelease.PROJECT);
            approvedSha.setText(OfflineProject.BABY_HASH);
            pause.setChecked(false);
            notifyStatus("My Babyphone · clé d’origine requise dans APK");
        });
        note(pull,"My Babyphone · version 82. Après autorisation, Atelier vérifie la file et signe uniquement avec le certificat historique. Aucun remplacement sur le téléphone.");
        btn(pull,"Autoriser la compilation Release",true,()->{
            boolean testPause=pause.isChecked();
            String project=val(projectName),digest=val(approvedSha);
            if(prefs.getString("verified_google","").isEmpty())throw new IllegalArgumentException("Choisis et vérifie le compte Google avant la compilation.");
            if(!DriveTicket.validProfile(project,digest)||!project.matches("[a-z][a-z0-9-]{0,62}"))
                throw new IllegalArgumentException("Projet ou empreinte invalide");
            boolean baby=BabyRelease.selected(project,digest);
            if(BabyRelease.PROJECT.equals(project)&&!baby)throw new IllegalArgumentException("Utilise le profil My Babyphone prérempli.");
            new AlertDialog.Builder(this).setTitle("Compiler, signer et publier ?")
                .setMessage("Seulement le ZIP approuvé pour "+project+" dans Relais-OPPO. Vérifie son SHA-256 avant de confirmer.\n"+digest+
                    "\nPaquet "+(baby?BabyRelease.PKG+" · 82 · certificat "+BabyRelease.CERT:OfflineProject.pkg(project))+" · la signature sera automatique sans autre confirmation.")
                .setNegativeButton("Annuler",null).setPositiveButton("Autoriser",(d,w)->withSigningKey(project,()->doTask("Compilation Drive",()->{
                    try{ProjectSigning.ready(project);}catch(Exception e){return "Clé non vérifiée."; }
                    if(baby)try{BabyRelease.installedCode(this);}catch(Exception e){return "Signature installée différente ou version plus récente. Aucun lancement.";}
                    DrivePullJob.enable(this,project,digest,true,testPause);
                    runOnUiThread(()->{
                        if(isDestroyed())return;
                        show(0);
                        if(baby)try{DrivePullJob.now(this);}catch(Exception e){notifyStatus("Utilise Vérifier la file maintenant.");}
                    });
                    if(baby)return "Profil My Babyphone autorisé · suivi dans Relais-OPPO";
                    return "Relais activé. Android planifie le travail selon le réseau et la batterie.";
                }))).show();
        });
        btn(pull,"Réception et accusés uniquement",false,()->{
            if(val(projectName).isEmpty()||val(approvedSha).isEmpty()){
                new AlertDialog.Builder(this).setMessage("Appuie sur Préremplir le test Java + Kotlin ou renseigne le projet et le SHA-256 du ZIP.").setPositiveButton("OK",null).show();return;
            }
            DrivePullJob.enable(this,val(projectName),val(approvedSha));
            show(0);
        });
        btn(pull,"Revalider la file importée",false,()->{
            String project=projectName.getText().toString().trim(),sha=approvedSha.getText().toString().trim();
            if(!local.getString("release_grant","").isEmpty())throw new IllegalArgumentException("Passe en réception seule avant de réintégrer les demandes.");
            if(!DriveTicket.validProfile(project,sha)||!local.getBoolean("ack_consent",false)
                ||!project.equals(local.getString("project",""))||!sha.equals(local.getString("sha","")))
                throw new IllegalArgumentException("Active d’abord la réception avec le profil vérifié.");
            new AlertDialog.Builder(this).setTitle("Autoriser les accusés de réception ?")
                .setMessage(project+" · "+sha+"\nSeules les demandes importées encore valides seront remises en file. Les compilations incertaines restent bloquées.")
                .setNegativeButton("Annuler",null).setPositiveButton("Revalider",(d,w)->doTask("File importée",()->{
                    try(DriveQueue q=new DriveQueue(this)){return "Demandes revalidées : "+q.releaseHeld(project,sha);}
                })).show();
        });
        btn(pull,"Vérifier la file maintenant",false,()->{
            DrivePullJob.now(this);
            notifyStatus("Suivi automatique du relais actif.");
        });
        btn(pull,"Désactiver la réception",false,()->{DrivePullJob.disable(this);show(0);});
        }else if(tab==1)apkPage();else if(tab==3){consolePage();continuityPanel();phonePanel();dotNativePanel();activePanel();toolsPanel();backupPage();}else if(tab==5)diagnostics();else{cloudPanel();remotePage();settingsPage();}}
    private static final int BACKUP_SAVE=201,BACKUP_LOAD=202;
    private void backupPage(){
        LinearLayout box=panel("Sauvegarde et restauration");
        note(box,"Fichier local chiffré sur cet appareil. Conserve son mot de passe séparément. Les jetons, les clés, les comptes et les journaux sont exclus.");
        note(box,"L’import conserve les réglages existants, ajoute les profils en brouillon et bloque les travaux importés. Les deux relais doivent être arrêtés. Les demandes distantes de l’ancien relais seront désactivées.");
        btn(box,"Créer une sauvegarde",true,()->chooseBackup(true));
        btn(box,"Importer une sauvegarde",false,()->chooseBackup(false));
        btn(box,"Voir la file et l’historique",false,()->doTask("Données locales",()->{
            try(DriveQueue q=new DriveQueue(this);RelayLedger l=new RelayLedger(this)){
                StringBuilder info=new StringBuilder("Historique du relais : "+l.count()+" commandes");
                try(android.database.Cursor rows=q.getReadableDatabase().rawQuery("SELECT state,count(*) FROM jobs GROUP BY state",null)){
                    while(rows.moveToNext())info.append("\n").append(rows.getString(0)).append(" : ").append(rows.getInt(1));
                }
                return info+"\nheld = en attente de validation · reconcile = interruption à vérifier. Aucune relance automatique.";
            }
        }));
        LinearLayout old=panel("Services de compilation");
        note(old,"Accès facultatif, indépendant du relais Drive.");
        btn(old,"GitHub Actions et CircleCI",false,()->show(4));
    }
    private void chooseBackup(boolean save){
        if(busy)return;
        if(!save&&(RelayStore.enabled(this)||DrivePullJob.settings(this).getBoolean("active",false))){
            notifyStatus("Arrête les relais Drive et GitHub avant l’import.");return;
        }
        Intent i=new Intent(save?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(save?"application/octet-stream":"*/*");
        i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        if(save)i.putExtra(Intent.EXTRA_TITLE,"Atelier-"+System.currentTimeMillis()+".aam");
        startActivityForResult(i,save?BACKUP_SAVE:BACKUP_LOAD);
    }
    private void backupPassword(Uri uri,boolean save){
        if(!"content".equals(uri.getScheme())||!"com.android.externalstorage.documents".equals(uri.getAuthority())){
            notifyStatus("Choisis un dossier du stockage interne dans Fichiers.");return;
        }
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(BG);
        box.setPadding(dp(16),dp(10),dp(16),dp(16));
        EditText first=field(box,"Mot de passe de sauvegarde (12 à 256 caractères)","",true);
        EditText again=save?field(box,"Confirmer le mot de passe","",true):null;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(save?"Chiffrer la sauvegarde":"Importer sans activer les profils")
            .setView(box).setNegativeButton("Annuler",null).setPositiveButton(save?"Enregistrer":"Fusionner",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(busy)return;
            if(first.length()<12||first.length()>256||(save&&!android.text.TextUtils.equals(first.getText(),again.getText()))){
                first.setError("Vérifie la longueur et la confirmation.");return;
            }
            char[] password=new char[first.length()];
            first.getText().getChars(0,password.length,password,0);
            first.setText("");if(save)again.setText("");
            dialog.dismiss();
            doTask("Sauvegarde locale",()->{
                try{
                    if(save){
                        JSONObject data=LocalBackup.snapshot(this);
                        LocalBackup.validate(data);
                        byte[] plain=data.toString().getBytes("UTF-8");
                        byte[] sealed=BackupCipher.seal(plain,password);
                        try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){out.write(sealed);}
                        try(InputStream in=getContentResolver().openInputStream(uri)){
                            if(!Arrays.equals(plain,BackupCipher.open(in,password)))throw new IOException();
                        }
                        return "Sauvegarde chiffrée, relue et vérifiée.";
                    }
                    JSONObject data;
                    try(InputStream in=getContentResolver().openInputStream(uri)){
                        data=new JSONObject(new String(BackupCipher.open(in,password),"UTF-8"));
                    }
                    LocalBackup.restore(this,data);
                    runOnUiThread(()->{if(!isDestroyed()){repo=null;slug=null;show(3);}});
                    return "Import terminé. Les travaux importés restent bloqués. Vérifie les profils et reconnecte Google si nécessaire.";
                }catch(Exception e){
                    throw new IOException(save?"Sauvegarde non vérifiée. Vérifie les réglages et le stockage.":"Import non terminé. Vérifie le fichier, le mot de passe et l’arrêt des relais.");
                }finally{Arrays.fill(password,'\0');}
            });
        });
    }
    private void remotePage(){LinearLayout box=panel("1 · GitHub Actions");note(box,"Exécute un workflow déjà configuré dans ton dépôt. Vérifie ton quota avant chaque déclenchement.");
        repo=field(box,"Dépôt GitHub",prefs.getString("repo","example-owner/my-babyphone"),false);workflow=field(box,"Workflow (.yml) ou ID",prefs.getString("workflow","atelier-android.yml"),false);branch=field(box,"Branche / référence",prefs.getString("ref","main"),false);ghToken=field(box,"Jeton GitHub (session uniquement)",sessionGh,true);
        btn(box,"Vérifier connexion et workflows",false,()->github("list"));btn(box,"Suivre les compilations",false,()->github("status"));btn(box,"Déclencher le workflow",true,()->github("run"));btn(box,"Ouvrir les Releases",false,()->open("https://github.com/"+JobPolicy.repo(val(repo))+"/releases"));
        LinearLayout c=panel("2 · CircleCI");note(c,"Facultatif, uniquement sur demande explicite. Aucun lancement automatique.");slug=field(c,"Slug projet CircleCI",prefs.getString("slug","gh/example-owner/my-babyphone"),false);def=field(c,"ID de définition (pour GitHub App / nouveau pipeline)",prefs.getString("definition",""),false);ciToken=field(c,"Jeton CircleCI (session uniquement)",sessionCi,true);btn(c,"Suivre les pipelines",false,()->circle(false));btn(c,"Déclencher un pipeline",true,()->circle(true));
        LinearLayout local=panel("3 · Compilation sur le téléphone");note(local,"Les outils natifs et la signature sont intégrés. Le moteur principal fonctionne sans Termux. GitHub et CircleCI restent facultatifs.");btn(local,"Ouvrir les outils locaux",false,()->show(2));btn(local,"Outils historiques Termux",false,()->doTask("Module historique",()->{
            ToolStore.ensure(this,this::toolsProgress,ToolPacks.LEGACY);
            runOnUiThread(()->startActivity(new Intent(this,LegacyActivity.class)));return "Module historique installé.";
        }));
    }
    private void rememberDrive(String message){
        prefs.edit().putString("drive_check_15",message).apply();
        if(driveStatusView!=null)driveStatusView.setText(message);
        writeLog("Drive : "+message);
    }
    private void finishDrive(String message){
        if(isFinishing()||isDestroyed())return;
        driveChecking=false;
        prefs.edit().remove("pending_google").apply();
        rememberDrive(message);
        new AlertDialog.Builder(this).setTitle("Connexion Google Drive")
            .setMessage(message).setPositiveButton("OK",null).show();
    }
    private void driveStatus(String state,DriveMailbox.NativeGet access){
        if(isFinishing()||isDestroyed())return;
        if(access==null){finishDrive(DriveFeedback.describe(state));return;}
        driveChecking=true;
        rememberDrive("Compte autorisé. Vérification du dossier Atelier…");
        worker.execute(()->{
            String result;
            try{
                DriveMailbox.confirmPrivateFolder(access,DriveTicket.FOLDER);
                String account=prefs.getString("pending_google","");
                if(account.isEmpty())throw new DriveMailbox.Blocked("connexion_requise");
                prefs.edit().putString("verified_google",account).apply();
                result="Relais-OPPO privé vérifié en lecture. Écriture à confirmer par un accusé.";
            }catch(DriveMailbox.Blocked e){result=DriveFeedback.describe(e.code);}
            catch(Exception e){result="Impossible de vérifier le dossier Atelier. Réessaie quand le réseau est disponible.";}
            final String message=result;
            runOnUiThread(()->finishDrive(message));
        });
    }
    private void saveRemote(){if(repo==null||slug==null)return;sessionGh=val(ghToken);sessionCi=val(ciToken);prefs.edit().putString("repo",val(repo)).putString("workflow",val(workflow)).putString("ref",val(branch)).putString("slug",val(slug)).putString("definition",val(def)).apply();}
    private void confirmQuota(String target,Runnable action){new AlertDialog.Builder(this).setTitle("Confirmer la compilation").setMessage("Cible : "+target+"\n\nJe confirme avoir vérifié le quota inclus et que ce lancement n'entraîne aucun coût supplémentaire. Aucun basculement automatique.").setNegativeButton("Annuler",null).setPositiveButton("Quota vérifié, lancer",(d,w)->action.run()).show();}
    private interface Task{String run()throws Exception;}
    private void doTask(String title,Task action){if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}busy=true;notifyStatus(title);writeLog("▶ "+title);worker.execute(()->{try{String r=action.run();runOnUiThread(()->{busy=false;notifyStatus("Opération terminée");writeLog(r);if(tab!=2)new AlertDialog.Builder(this).setTitle(title).setMessage(r.length()>12000?r.substring(0,12000)+"\n… Voir Console":r).setPositiveButton("OK",null).show();});}catch(Exception e){String m=e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage());runOnUiThread(()->{busy=false;notifyStatus("Échec : "+m);writeLog("ERREUR : "+m);});}});}
    private void github(String kind){if(busy){notifyStatus("Une opération est déjà en cours");return;}saveRemote();String project=JobPolicy.repo(val(repo)),token=val(ghToken),ref=JobPolicy.ref(val(branch));String wf=kind.equals("list")?"":JobPolicy.workflow(val(workflow));if(token.isEmpty())throw new IllegalArgumentException("Jeton GitHub requis");String base="/repos/"+project+"/actions/workflows";
        Task task=()->{if(kind.equals("run")){String s=RemoteClient.call("api.github.com",base+"/"+wf+"/dispatches",token,"POST",new JSONObject().put("ref",ref));return "Demande acceptée par GitHub. Consulte le statut pour vérifier le démarrage effectif.";}
            String raw=RemoteClient.call("api.github.com",base+(kind.equals("status")?"/"+wf+"/runs?per_page=5":"?per_page=30"),token,"GET",null);JSONArray a=new JSONObject(raw).optJSONArray(kind.equals("list")?"workflows":"workflow_runs");return summarize(a,kind.equals("list")?new String[]{"name","path","state"}:new String[]{"name","head_branch","status","conclusion","html_url"});};
        if(kind.equals("run"))confirmQuota(project+" / "+wf+" / "+ref,()->doTask("GitHub Actions",task));else doTask("GitHub Actions",task);}
    private String summarize(JSONArray items,String[] fields)throws JSONException{if(items==null||items.length()==0)return "Aucun résultat retourné.";StringBuilder out=new StringBuilder();for(int i=0;i<Math.min(items.length(),30);i++){JSONObject obj=items.getJSONObject(i);out.append("• ");for(String f:fields){String x=obj.optString(f,"");if(!x.isEmpty()&&!x.equals("null"))out.append(x).append(" · ");}out.append('\n');}return out.toString();}
    private void circle(boolean run){if(busy){notifyStatus("Une opération est déjà en cours");return;}saveRemote();String target=JobPolicy.slug(val(slug)),ref=JobPolicy.ref(val(branch)),token=val(ciToken),definition=val(def);if(token.isEmpty())throw new IllegalArgumentException("Jeton CircleCI requis");if(target.startsWith("circleci/")&&run&&definition.isEmpty())throw new IllegalArgumentException("ID de définition obligatoire pour ce type de projet");
        if(run&&!definition.isEmpty())JobPolicy.definition(definition);Task task=()->{String path="/api/v2/project/"+target+"/pipeline";if(run){JSONObject data;if(definition.isEmpty())data=new JSONObject().put("branch",ref);else{path+="/run";data=new JSONObject().put("definition_id",definition).put("config",new JSONObject().put("branch",ref)).put("checkout",new JSONObject().put("branch",ref));}JSONObject response=new JSONObject(RemoteClient.call("circleci.com",path,token,"POST",data));String id=response.optString("id","");return id.isEmpty()?"Réponse CircleCI : "+response.optString("message","aucun pipeline confirmé"):"Pipeline accepté : "+id+" · "+response.optString("state","état à confirmer");}JSONObject data=new JSONObject(RemoteClient.call("circleci.com",path,token,"GET",null));return summarize(data.optJSONArray("items"),new String[]{"number","state","id","created_at"});};
        if(run)confirmQuota(target+" / "+ref,()->doTask("CircleCI",task));else doTask("CircleCI",task);}
    private static final int IMPORT_RELEASE=203, IMPORT_BABY=206;
    private static final int VAULT_FOLDER=623;
    private static final String ALL_ORIGINAL_KEYS="all-original-keys";
    private void vaultPanel(){
        LinearLayout box=panel("Sauvegarde Android Atelier · Drive");
        note(box,"Le dossier Clés contient les clés chiffrées. Projets reçoit les ZIP et les APK. Atelier choisit la clé par application. Utilise une phrase de récupération unique, à conserver hors de Drive. Seules les clés chiffrées et les réglages chiffrés sont sauvegardés ici. Chaque sauvegarde crée une nouvelle copie. La restauration utilise la plus récente.");
        btn(box,"Sauvegarder le dossier My Babyphone",true,()->{
            if(busy||AgpTrial.active())return;
            new AlertDialog.Builder(this).setTitle("Choisir le dossier extrait")
                .setMessage("Atelier lira uniquement mybabyphone.p12, MBP_STORE_PASSWORD.txt et MBP_KEY_PASSWORD.txt si présent. Les mots de passe restent sur le téléphone. La clé sera vérifiée, chiffrée pour Drive et importée dans Android Keystore.")
                .setNegativeButton("Annuler",null).setPositiveButton("Choisir le dossier",(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true),VAULT_FOLDER)).show();
        });
        btn(box,"Récupérer toutes les clés et autoriser My Babyphone",true,()->vaultPrompt(null,ALL_ORIGINAL_KEYS,false));
        note(box,"Une seule phrase de récupération, même que pour Atelier. Les clés existantes ne sont jamais remplacées. My Auto et My Mirror sont préparés sans activer de compilation ; la clé historique Météo reste inactive.");
        btn(box,"Restaurer la clé My Babyphone",false,()->vaultPrompt(null,DriveVault.name(true),false));
        btn(box,"Restaurer la clé Atelier",false,()->vaultPrompt(null,DriveVault.name(false),false));
        btn(box,"Sauvegarder les réglages",false,()->vaultPrompt(null,DriveVault.SETTINGS,true));
        btn(box,"Restaurer les réglages",false,()->vaultPrompt(null,DriveVault.SETTINGS,false));
        note(box,"Pour sauvegarder une clé seule, utilise son import ci-dessous avec la phrase de récupération. Les jetons Google ne sont pas sauvegardés.");
    }
    private void vaultPrompt(Uri folder,String name,boolean save){
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(20),dp(10),dp(20),dp(10));form.setBackgroundColor(CARD);
        if(ALL_ORIGINAL_KEYS.equals(name))note(form,"Autorise la restauration des clés originales vérifiées depuis ton coffre privé et les prochaines compilations My Babyphone pour ce certificat. Aucun autre projet prêt n’est activé. La phrase reste sur le téléphone.");
        EditText first=field(form,"Phrase de récupération · 12 caractères minimum","",true);
        EditText confirm=save?field(form,"Confirmer la phrase","",true):null;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(save?"Chiffrer et sauvegarder":"Restaurer depuis Drive").setView(form)
            .setNegativeButton("Annuler",null).setPositiveButton(save?"Sauvegarder":"Restaurer",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{first.setText("");if(confirm!=null)confirm.setText("");});
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(busy||AgpTrial.active())return;
            if(first.length()<12||first.length()>256||(save&&!android.text.TextUtils.equals(first.getText(),confirm.getText()))){
                first.setError("12 à 256 caractères, confirmation identique");return;
            }
            char[] pass=new char[first.length()];first.getText().getChars(0,pass.length,pass,0);dialog.dismiss();
            doTask("Coffre Drive",()->{
                try{
                    if(folder!=null)return VaultSync.folder(this,folder,pass);
                    if(!save&&ALL_ORIGINAL_KEYS.equals(name)){
                        String result=KnownKeyRecovery.restoreAll(this,pass,true);
                        runOnUiThread(()->{
                            if(!isDestroyed()){show(1);try{DrivePullJob.now(this);}catch(Exception deferred){notifyStatus("Vérification périodique prévue.");}}
                        });
                        return result;
                    }
                    if(!save)return VaultSync.restore(this,name,pass);
                    VaultSync.settings(this,VaultSync.api(this),pass);return "Réglages chiffrés et vérifiés sur Drive.";
                }catch(KeyImport.Problem e){return e.getMessage();}
                catch(DriveMailbox.Blocked e){return DriveFeedback.describe(e.code);}
                catch(FileNotFoundException e){return "Fichier ou sauvegarde introuvable.";}
                catch(Exception e){return save?"Sauvegarde non confirmée. Conserve les originaux et vérifie la connexion Drive.":"Restauration impossible. Vérifie la phrase de récupération et le compte Drive.";}
                finally{Arrays.fill(pass,(char)0);}
            });
        });
    }
    private void signingPanel(){
        vaultPanel();
        LinearLayout box=panel("Signature automatique locale");
        note(box,"My Babyphone · clé d’origine .p12 ou .pfx uniquement. La clé Atelier reste séparée. Ne partage jamais le fichier ni son mot de passe.");
        btn(box,"Tester ou importer la clé My Babyphone",true,()->{
            if(busy)return;
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            startActivityForResult(i,IMPORT_BABY);
        });
        btn(box,"Contrôler la clé My Babyphone",false,()->doTask("My Babyphone",()->{
            try{ReleaseSigner.ready(true);}catch(KeyImport.Problem e){return e.getMessage();}catch(Exception e){return "P19 · Contrôle de signature impossible dans Android Keystore."; }
            try{BabyRelease.installedCode(this);}catch(Exception e){return "Version installée plus récente ou certificat différent.";}
            return "Certificat My Babyphone confirmé · "+BabyRelease.CERT;
        }));
        btn(box,"Retirer la clé My Babyphone",false,()->new AlertDialog.Builder(this)
            .setMessage("Arrêter la réception et retirer la clé My Babyphone du Keystore ?")
            .setNegativeButton("Annuler",null).setPositiveButton("Retirer",(d,w)->doTask("My Babyphone",()->{
                DrivePullJob.disable(this);ReleaseSigner.forgetBaby();return "Copie My Babyphone retirée.";
            })).show());
        note(box,"Pour les profils historiques demo, reprise et agptest, importer uniquement le .p12 atelier-mobile depuis le stockage interne. La clé sera utilisable par Atelier dans Android Keystore sans ressaisir le mot de passe. Conserve ta sauvegarde hors ligne.");
        btn(box,"Importer dans Android Keystore",true,()->{
            if(busy)return;
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            startActivityForResult(i,IMPORT_RELEASE);
        });
        btn(box,"Contrôler la clé locale",false,()->doTask("Clé locale",()->{
            try{ReleaseSigner.ready();return "Certificat Atelier confirmé.";}
            catch(Exception e){return "Clé absente ou certificat incompatible.";}
        }));
        btn(box,"Retirer la clé du relais",false,()->new AlertDialog.Builder(this)
            .setMessage("Arrêter la réception et supprimer la copie Android Keystore ? Le fichier .p12 d’origine reste intact.")
            .setNegativeButton("Annuler",null).setPositiveButton("Retirer",(d,w)->doTask("Clé locale",()->{
                DrivePullJob.disable(this);
                try{ReleaseSigner.forget();return "Copie locale retirée.";}
                catch(Exception e){return "Retrait non confirmé.";}
            })).show());
    }
    private void importSigningKey(Uri uri,boolean baby){
        if(!KeySelection.accepts(uri.getScheme(),uri.getAuthority())){
            notifyStatus("P19 · Sélection invalide. Choisis un fichier .p12 ou .pfx dans Fichiers.");return;
        }
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setBackgroundColor(CARD);
        form.setPadding(dp(18),dp(10),dp(18),dp(12));
        EditText password=field(form,"Mot de passe du fichier .p12 ou .pfx","",true);
        EditText keyPassword=field(form,"Mot de passe de la clé si différent (sinon laisser vide)","",true);
        EditText rescue=field(form,"Phrase Drive · facultative, 12 caractères minimum","",true);
        EditText again=field(form,"Confirmer la phrase Drive","",true);
        note(form,"Sur Importer, renseigne ces deux champs pour sauvegarder aussi la clé et les réglages chiffrés dans Relais-OPPO.");
        note(form,"Tester vérifie le certificat et une signature locale sans enregistrer la clé. Importer ajoute la clé vérifiée à Android Keystore.");
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        DialogInterface.OnClickListener action=(d,w)->{
            if(busy||AgpTrial.active()){notifyStatus("Termine l’opération en cours.");return;}
            boolean install=w==DialogInterface.BUTTON_POSITIVE;
            if(install&&(rescue.length()!=0||again.length()!=0)&&(rescue.length()<12||rescue.length()>256||!android.text.TextUtils.equals(rescue.getText(),again.getText()))){
                notifyStatus("Phrase Drive invalide ou différente. Import annulé.");return;
            }
            char[] recovery=new char[rescue.length()];rescue.getText().getChars(0,recovery.length,recovery,0);
            char[] secret=new char[password.length()],keySecret=new char[keyPassword.length()];
            password.getText().getChars(0,password.length(),secret,0);
            keyPassword.getText().getChars(0,keyPassword.length(),keySecret,0);
            password.setText("");keyPassword.setText("");
            doTask(install?"Import local":"Contrôle local",()->{
                byte[] bytes=new byte[262145];
                try{
                    int count=0;
                    try(InputStream in=getContentResolver().openInputStream(uri)){
                        if(in==null)throw new IOException();
                        while(count<bytes.length){
                            int n=in.read(bytes,count,bytes.length-count);
                            if(n<0)break;
                            if(n==0)throw new IOException();
                            count+=n;
                        }
                    }catch(Exception e){return "P20 · Fichier illisible. Sélectionne une copie dans le stockage interne.";}
                    if(count==bytes.length)return "P21 · Fichier supérieur à 256 Kio. Vérifie le fichier choisi.";
                    java.security.KeyStore.PrivateKeyEntry entry=KeyImport.read(new ByteArrayInputStream(bytes,0,count),secret,keySecret,baby);
                    try{KeyImport.prove(entry.getPrivateKey(),entry.getCertificate());}
                    catch(Exception e){return "P14 · Certificat conforme, mais la signature locale a échoué.";}
                    if(!install)return "Certificat "+(baby?"My Babyphone":"Atelier")+" et signature vérifiés. Aucune clé enregistrée par ce test. Sélectionne à nouveau le fichier puis Importer.";
                    String saved="";
                    if(recovery.length>0){
                        try{saved=VaultSync.backup(this,entry,recovery,baby);}
                        catch(Exception ex){saved="Sauvegarde Drive non confirmée · conserve le fichier original.";}
                    }
                    try{ReleaseSigner.install(entry,baby);}
                    catch(KeyImport.Problem e){return e.getMessage();}
                    catch(Exception e){return "P15 · Fichier et signature vérifiés. Android Keystore a refusé l’import.";}
                    return (baby?"Clé My Babyphone":"Clé Atelier")+" vérifiée dans Android Keystore. "+saved;
                }catch(KeyImport.Problem e){return e.getMessage();}
                catch(Exception e){return "P22 · Échec du contrôle local.";}
                finally{Arrays.fill(recovery,(char)0);Arrays.fill(bytes,(byte)0);Arrays.fill(secret,(char)0);Arrays.fill(keySecret,(char)0);}
            });
        };
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(baby?"Clé My Babyphone":"Clé Atelier")
            .setView(scroll).setNegativeButton("Annuler",null).setNeutralButton("Tester",action)
            .setPositiveButton("Importer",action).create();
        dialog.setOnDismissListener(d->{rescue.setText("");again.setText("");password.setText("");keyPassword.setText("");});
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    private void exportButton(LinearLayout panel){
        btn(panel,"Enregistrer l’APK vérifié (Drive / fichiers)",false,()->{if(result==null||!result.isFile())throw new IllegalArgumentException("Aucun APK signé et vérifié dans cette session");Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/vnd.android.package-archive");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"atelier-release-verifie.apk");startActivityForResult(i,EXPORT);});
    }
    private void localReleasePanel(){
        LinearLayout local=panel("Signer une mise à jour Atelier");
        note(local,"Sans compilation ni IA. Utilise la clé Atelier déjà autorisée dans Android Keystore. Vérifie le code et copie le SHA-256 depuis un rapport de compilation de confiance.");
        CheckBox voice=new CheckBox(this);
        voice.setText("Autoriser les demandes de signature Firebase");
        voice.setTextColor(TEXT);voice.setChecked(VoiceSign.enabled(this));add(local,voice,8);
        voice.setOnCheckedChangeListener((v,on)->{VoiceSign.allow(this,on);PushRelay.refresh(this);});
        note(local,"« Signe la mise à jour Atelier » depuis un émetteur associé. Ouvre Atelier dans les deux minutes. Confirmation sur ce téléphone obligatoire.");
        btn(local,"Choisir un APK candidat",false,()->pick(PICK_CANDIDATE));
        EditText code=field(local,"Code de version attendu","",false);
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText digest=field(local,"SHA-256 attendu de l’APK non signé","",false);
        btn(local,"Signer avec la clé locale",true,()->{
            File input=candidate;
            if(input==null)throw new IllegalArgumentException("Choisis un APK candidat.");
            String hash=val(digest).trim(), number=val(code).trim();
            if(!number.matches("[1-9][0-9]{0,9}")||!hash.matches("[a-fA-F0-9]{64}"))
                throw new IllegalArgumentException("Indique le code et les 64 caractères du SHA-256.");
            long next=Long.parseLong(number);
            confirmLocalRelease(input,hash,next,null);
        });
        exportButton(local);
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener voiceChanges=(p,key)->{
        if("pending".equals(key))pendingApkHandler.post(this::voiceRequest);
    };
    private boolean voiceVisible(){
        KeyguardManager km=getSystemService(KeyguardManager.class);
        return updateVisible&&!isFinishing()&&!isDestroyed()&&km!=null&&!km.isKeyguardLocked();
    }
    private AlertDialog signingDialog;
    private void voiceRequest(){
        if(!voiceVisible()||busy||AgpTrial.active()||(signingDialog!=null&&signingDialog.isShowing()))return;
        VoiceSignTicket t=VoiceSign.take(this);
        if(t==null)return;
        File input=candidate;
        if(input==null||!input.isFile()){
            show(1);notifyStatus("Choisis l’APK candidat puis renouvelle la demande.");return;
        }
        show(1);
        confirmLocalRelease(input,t.sha,t.code,t);
    }
    private void confirmLocalRelease(File input,String hash,long next,VoiceSignTicket ticket){
            signingDialog=new AlertDialog.Builder(this).setTitle(ticket==null?"Autoriser cette signature ?":"Firebase · Confirmer la signature ?")
                .setMessage("fr.atelier.mobile · "+AtelierRecipe.version(next)+" ("+next+")\n"+hash+"\nAucune publication automatique.")
                .setNegativeButton("Annuler",null).setPositiveButton("Signer",(d,w)->{
                    if(busy||!voiceVisible()||(ticket==null?candidate!=input:!VoiceSign.current(this,ticket))){
                        notifyStatus("Demande expirée ou indisponible.");return;
                    }
                    doTask("Signature Atelier",()->{
                        File out=new File(jobDir,"atelier-"+UUID.randomUUID()+".apk");
                        try{
                            File copy=new File(jobDir,"review-"+UUID.randomUUID()+".apk");
                            String message;
                            try{
                                try(InputStream in=new FileInputStream(input);OutputStream os=new FileOutputStream(copy)){
                                    transfer(in,os,PendingApkStore.MAX);
                                }
                                if(ticket!=null&&!VoiceSign.current(this,ticket))throw new IOException("Demande expirée.");
                                message=AtelierLocalSign.sign(this,copy,out,hash,next);
                            }finally{delete(copy);}
                            runOnUiThread(()->{delete(result);result=out;if(tab==1)selection.setText(selectionText());});
                            return message;
                        }catch(Exception e){delete(out);throw e;}
                    });
                }).show();
    }
    private void installDiagnosticPanel(){
        LinearLayout box=panel("Diagnostic installation Android");
        note(box,InstallDiagnostic.summary(this));
        note(box,"Le dernier résultat concerne uniquement le fichier indiqué. La vérification locale ne lance aucune installation. Le test d’installation transmet le fichier à Android.");
        btn(box,"Vérifier un APK sans installer",true,()->pick(APK_READ_ONLY));
        btn(box,"Tester l’installation avec confirmation Android",false,()->{
            if(busy||AgpTrial.active()){notifyStatus("Une opération est déjà en cours");return;}
            if(!getPackageManager().canRequestPackageInstalls()){
                try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(RuntimeException ignored){notifyStatus("Autorisation Android indisponible");}
                return;
            }
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(pick,INSTALL_DIAG_PICK);
        });
        btn(box,"Reprendre la confirmation Android",false,()->{if(!InstallDiagnostic.confirm(this))notifyStatus(InstallDiagnostic.summary(this));});
        btn(box,"Actualiser le diagnostic",false,()->show(1));
    }
    private void dotNativePanel(){
        LinearLayout box=panel("Appels Dot · Bluetooth");
        note(box,"Écouteurs WF-C510, enceinte SRS-XB100 et autoradio Navi 2 : utilise les commandes d'appel natives. Le raccrochage Dot dépend de ChatGPT et du périphérique.");
        btn(box,"Ouvrir Dot",true,()->startActivity(new Intent(this,DotCallActivity.class)));
        note(box,"Ouvre la conversation Dot puis touche le téléphone pour appeler. Aucun service d’accessibilité, aucun lancement distant.");
        btn(box,"OK Dot · essai vocal local",true,()->startActivity(new Intent(this,DotVoicePilotActivity.class)));
    }
    private void apkPage(){installDiagnosticPanel();LinearLayout ready=panel("APK signés en attente");note(ready,"Le fichier local est conservé jusqu’à confirmation de l’installation et sauvegarde Drive. Cette copie est ensuite supprimée automatiquement.");btn(ready,"Installer un APK signé sauvegardé",true,this::choosePendingApk);localReleasePanel();signingPanel();LinearLayout box=panel("Signature manuelle d’un APK");note(box,"Sans Termux. Choisis l'APK stable officiel, le nouvel APK et la clé PKCS#12 originale. Les mots de passe et les copies de clé ne sont pas sauvegardés comme paramètres.");selection=text(selectionText(),14,MUTED,false);add(box,selection,10);btn(box,"Importer l’APK de référence",false,()->pick(PICK_REFERENCE));btn(box,"Importer l’APK à vérifier / signer",false,()->pick(PICK_CANDIDATE));btn(box,"Inspecter le certificat du candidat",false,()->{File f=candidate;if(f==null)throw new IllegalArgumentException("Choisis un APK candidat");doTask("Vérification cryptographique",()->LocalApk.inspect(this,f,true).toString());});btn(box,"Importer la clé d'origine (.p12)",false,()->pick(PICK_KEY));alias=field(box,"Alias de signature",prefs.getString("alias",""),false);pass=field(box,"Mot de passe du keystore","",true);keypass=field(box,"Mot de passe de la clé (facultatif)","",true);signButton=btn(box,"Aligner, signer et vérifier",true,this::sign);exportButton(box);}
    private String selectionText(){return "Référence : "+(reference==null?"absente":"importée")+"\nCandidat : "+(candidate==null?"absent":"importé")+"\nClé : "+(keystore==null?"absente":"importée")+"\nRésultat : "+(result==null?"non disponible":"APK vérifié");}
    private void pick(int code){if(busy){notifyStatus("Attends la fin de l'opération");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,code);}
    private static void transfer(InputStream in,OutputStream out,long max)throws IOException{byte[] buffer=new byte[32768];long count=0;int n;while((n=in.read(buffer))!=-1){count+=n;if(count>max)throw new IOException("Fichier trop volumineux");out.write(buffer,0,n);}}
    @Override protected void onActivityResult(int request,int code,Intent data){super.onActivityResult(request,code,data);
        if(request==APK_READ_ONLY){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null&&!busy){
                Uri file=data.getData();
                doTask("Contrôle local sans installation",()->InstallDiagnostic.inspectOnly(this,file));
            }
            return;
        }
        if(request==INSTALL_DIAG_PICK){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null&&!busy){
                Uri file=data.getData();busy=true;notifyStatus("Vérification de l’APK sélectionné");
                worker.execute(()->{try{InstallDiagnostic.begin(this,file);runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus(InstallDiagnostic.summary(this));});}catch(Exception ex){runOnUiThread(()->{busy=false;if(!isDestroyed())notifyStatus(InstallDiagnostic.summary(this));});}});
            }
            return;
        }
        if(request==REMOTE_UPDATE_INSTALL){RemoteUpdate.state(this,"installer_returned");if(!isDestroyed()){pendingApkHandler.removeCallbacks(pendingApkTick);pendingApkHandler.postDelayed(pendingApkTick,1200L);}return;}
        if(request==PENDING_APK_INSTALL){if(!isDestroyed()){pendingApkHandler.removeCallbacks(pendingApkTick);pendingApkHandler.postDelayed(pendingApkTick,1200L);}return;}
        if(request==UPDATE_PERMISSION){
            boolean requested=updatePermissionFlow;updatePermissionFlow=false;
            if(requested&&getPackageManager().canRequestPackageInstalls()){
                // Android sends the activity result before onResume on some devices.
                if(updateVisible)requestUpdateInstall();else resumeUpdateInstall=true;
            }else{if(remoteRequest!=null){RemoteUpdate.state(this,"permission_refused");remoteRequest=null;remoteAccount="";}notifyStatus("Installation non autorisée. Aucune mise à jour lancée.");}
            return;
        }
        if(request==644){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null)doTask("Mise à jour",()->AtelierUpdate.export(this,data.getData()));
            return;
        }
        if(request>=IMPORT_TOOLS&&request<=CI_FILE){
            if(code!=RESULT_OK||data==null||data.getData()==null||busy||AgpTrial.active())return;
            Uri file=data.getData();
            if(request==IMPORT_TOOLS)doTask("Installation des modules",()->{
                try(InputStream in=getContentResolver().openInputStream(file)){
                    int count=ToolPacks.importApk(ToolStore.dir(this),in,this::toolsProgress);
                    runOnUiThread(()->{if(tab==3)show(3);});
                    return count==0?"Aucun module compatible dans ce fichier.":ToolStore.status(this);
                }
            });
            if(request==NEW_ZIP){
                String p=prefs.getString("picker_project","");
                if(p.matches("[a-z][a-z0-9-]{0,62}")&&!ProjectSigning.fixed(p))
                    withSigningKey(p,()->{AgpTrial.begin(this,file,false,true,p);renderTrial();});
            }
            if(request==SAVE_PROJECT)doTask("Export APK",()->Workshop.export(this,prefs.getString("export_project",""),file));
            if(request==CI_FILE)doTask("Modèle GitHub",()->{
                try(InputStream in=getAssets().open("atelier-android.yml");OutputStream out=getContentResolver().openOutputStream(file,"wt")){transfer(in,out,65536);}
                return "Modèle enregistré. Ajoute-le dans .github/workflows/atelier-android.yml du dépôt.";
            });
            return;
        }
        if(request==LOCAL_ZIP||request==LOCAL_SAVE){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null&&!busy&&!AgpTrial.active()){
                Uri uri=data.getData();
                if(request==LOCAL_SAVE)doTask("Export local",()->LocalRelease.export(this,uri));
                else withSigningKey(BabyRelease.PROJECT,()->{AgpTrial.begin(this,uri,false,true);renderTrial();});
            }
            return;
        }
        if(request==PICK_BABY){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null&&!busy&&!AgpTrial.active()){
                AgpTrial.begin(this,data.getData());renderTrial();
            }
            return;
        }
        if(request==CHOOSE_GOOGLE){
            String name=data==null?null:data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME);
            String type=data==null?null:data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_TYPE);
            if(code!=RESULT_OK||name==null||name.isEmpty()||!"com.google".equals(type)){
                driveStatus("consentement_annule",null);return;
            }
            if(!name.equals(prefs.getString("verified_google",""))){
                DrivePullJob.disable(this);
                prefs.edit().remove("verified_google").apply();
            }
            prefs.edit().putString("pending_google",name).apply();
            driveChecking=true;
            rememberDrive("Vérification des autorisations Google…");
            try{new DriveGoogleAuth(this).connect(this,new android.accounts.Account(name,type),DRIVE_CONSENT,this::driveStatus);}
            catch(RuntimeException e){driveStatus("connexion_google_indisponible",null);}
            return;
        }
        if(request==VAULT_FOLDER){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null)vaultPrompt(data.getData(),DriveVault.name(true),true);
            return;
        }
        if(request==IMPORT_RELEASE||request==IMPORT_BABY){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null&&!busy)importSigningKey(data.getData(),request==IMPORT_BABY);
            return;
        }
        if(request==BACKUP_LOAD||request==BACKUP_SAVE){
            if(code==RESULT_OK&&data!=null&&data.getData()!=null)backupPassword(data.getData(),request==BACKUP_SAVE);
            return;
        }
        if(request==DRIVE_CONSENT){new DriveGoogleAuth(this).consentResult(code,data,this::driveStatus);return;}if(code!=RESULT_OK||data==null||data.getData()==null||busy)return;Uri uri=data.getData();if(request==EXPORT){File f=result;if(f==null)return;doTask("Export APK",()->{try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("Destination indisponible");transfer(in,out,536870912);}return "APK exporté vers la destination sélectionnée.";});return;}
        if(request!=PICK_REFERENCE&&request!=PICK_CANDIDATE&&request!=PICK_KEY)return;File file=new File(jobDir,UUID.randomUUID()+(request==PICK_KEY?".p12":".apk"));doTask("Import local",()->{try{try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(file)){if(in==null)throw new IOException("Fichier inaccessible");transfer(in,out,request==PICK_KEY?8388608:536870912);}String info=request==PICK_REFERENCE?LocalApk.inspect(this,file,true).toString():"Fichier importé dans l’espace privé de cette session";runOnUiThread(()->{if(request==PICK_REFERENCE){delete(reference);reference=file;}else if(request==PICK_CANDIDATE){delete(candidate);candidate=file;}else{delete(keystore);keystore=file;}delete(result);result=null;if(tab==1)selection.setText(selectionText());});return info;}catch(Exception e){delete(file);throw e;}});}
    private void sign(){if(busy){notifyStatus("Une opération est déjà en cours");return;}if(reference==null||candidate==null||keystore==null)throw new IllegalArgumentException("Choisis les trois fichiers");String a=val(alias);if(a.isEmpty()||pass.length()==0)throw new IllegalArgumentException("Alias et mot de passe requis");char[] p=pass.getText().toString().toCharArray(),kp=keypass.getText().toString().toCharArray();pass.setText("");keypass.setText("");prefs.edit().putString("alias",a).apply();File r=reference,c=candidate,k=keystore,out=new File(jobDir,"signed-"+UUID.randomUUID()+".apk"),aligned=new File(jobDir,"aligned-"+UUID.randomUUID()+".apk");new AlertDialog.Builder(this).setTitle("Signature de mise à jour").setMessage("Confirme que l’APK de référence est officiel et que cette clé lui appartient. L’APK signé sera livré seulement si le certificat et le package correspondent et que la version est supérieure.").setNegativeButton("Annuler",(d,w)->{Arrays.fill(p,'\0');Arrays.fill(kp,'\0');}).setOnCancelListener(d->{Arrays.fill(p,'\0');Arrays.fill(kp,'\0');}).setPositiveButton("Signer",(d,w)->doTask("Signature locale",()->{try{LocalApk.Info info=LocalApk.sign(this,c,r,k,a,p,kp,aligned,out);runOnUiThread(()->{delete(result);result=out;if(tab==1)selection.setText(selectionText());});return "APK signé et vérifié\n"+info;}catch(Exception e){delete(out);throw e;}finally{Arrays.fill(p,'\0');Arrays.fill(kp,'\0');delete(aligned);delete(k);runOnUiThread(()->{if(keystore==k)keystore=null;if(tab==1)selection.setText(selectionText());});}})).show();}
    private void consolePage(){LinearLayout box=panel("Console intégrée");
        CheckBox remoteConsole=new CheckBox(this);
        remoteConsole.setText("Autoriser l’ouverture et la fermeture de la console depuis le chat");
        remoteConsole.setTextColor(TEXT);remoteConsole.setChecked(RemoteConsole.enabled(this));remoteConsole.setSaveEnabled(false);
        remoteConsole.setEnabled(DriveProjectCatalog.remoteEnabled(this));
        remoteConsole.setOnCheckedChangeListener((v,on)->{
            try{RemoteConsole.setEnabled(this,on);PushRelay.refresh(this);}catch(RuntimeException failed){notifyStatus("Réglage de console non enregistré.");}
        });
        add(box,remoteConsole,4);note(box,PushRelay.label(this));
        note(box,"Atelier doit être ouvert au premier plan. Fermer la console ne ferme pas Atelier et n’arrête aucune compilation.");
        btn(box,"Suivre une compilation en direct",true,this::openBuildConsole);note(box,"Commandes locales Android et outils ARM64 fournis. JDK 17 et Gradle 8.13 sont réservés au moteur embarqué.");btn(box,"Diagnostic du téléphone",true,()->doTask("Diagnostic",()->"Android "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\nABI : "+Arrays.toString(Build.SUPPORTED_ABIS)+"\nStockage privé libre : "+(getFilesDir().getFreeSpace()/1024/1024)+" Mo\n"+toolProbe("aapt2","version")+"\n"+toolProbe("zipalign","-h")+"\nJDK 17 et Gradle 8.13 intégrés"));command=field(box,"Commande shell locale (sans root)","uname -m",false);btn(box,"Exécuter la commande locale",false,()->{String cmd=val(command);if(cmd.isEmpty())return;new AlertDialog.Builder(this).setTitle("Exécuter dans le stockage privé de l’application ?").setMessage(cmd).setNegativeButton("Annuler",null).setPositiveButton("Exécuter",(d,w)->doTask("Console Android",()->process(Arrays.asList("/system/bin/sh","-c",cmd),30))).show();});btn(box,"Effacer la console",false,()->{journal.setLength(0);logView.setText("");});note(box,"Dernier essai AGP · "+AgpTrial.label(this));logView=text(journal.length()==0?"Aucune sortie pour le moment.":journal.toString(),13,TEXT,false);logView.setTypeface(Typeface.MONOSPACE);logView.setTextIsSelectable(true);logView.setPadding(dp(10),dp(10),dp(10),dp(10));logView.setBackground(bg(BG,8));add(box,logView,12);}
    private String toolProbe(String tool,String arg){try{File lib=new File(getApplicationInfo().nativeLibraryDir,"lib"+tool+".so");if(!lib.isFile())return tool+" : absent";return tool+" : "+process(Arrays.asList(lib.getAbsolutePath(),arg),10);}catch(Exception e){return tool+" : exécution non confirmée ("+e.getClass().getSimpleName()+")";}}
    private String process(List<String> cmd,int seconds)throws Exception{java.lang.Process p=new ProcessBuilder(cmd).directory(getFilesDir()).redirectErrorStream(true).start();ByteArrayOutputStream out=new ByteArrayOutputStream();Thread reader=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()<24000)out.write(b,0,Math.min(n,24000-out.size()));}}catch(IOException ignored){}});reader.start();boolean ended=p.waitFor(seconds,TimeUnit.SECONDS);if(!ended)p.destroyForcibly();reader.join(1500);if(!ended)throw new IOException("Délai dépassé (processus principal arrêté)");return "Code "+p.exitValue()+"\n"+out.toString("UTF-8");}
    private void settingsPage(){LinearLayout box=panel("Relais et services historiques");btn(box,"Configurer le relais ChatGPT / Dot / Codex",true,()->startActivity(new Intent(this,RelayActivity.class)));note(box,"Les URL et références sont conservées. Les jetons restent uniquement dans les champs masqués de la session.");btn(box,"Effacer les jetons de session",false,()->{sessionGh="";sessionCi="";if(ghToken!=null)ghToken.setText("");if(ciToken!=null)ciToken.setText("");notifyStatus("Jetons effacés de l’interface");});btn(box,"Ouvrir GitHub (jetons)",false,()->open("https://github.com/settings/tokens"));btn(box,"Ouvrir CircleCI",false,()->open("https://app.circleci.com/"));btn(box,"Ouvrir Google Drive",false,()->open("https://drive.google.com/"));btn(box,"Moteur local + Drive (Termux)",false,()->startActivity(new Intent(this,LegacyActivity.class)));note(box,"Pas de permission root. Le relais distant offre des actions limitées après association. Aucun basculement automatique. Les choix APK sont temporaires ; utiliser Enregistrer pour conserver le résultat dans Drive.");}
    private void purgeExpired(){
        File cache=getCacheDir();
        worker.execute(()->{
            File[] dirs=cache.listFiles();
            if(dirs==null)return;
            long cutoff=System.currentTimeMillis()-24L*60*60*1000;
            for(File d:dirs){
                if(!d.getName().startsWith("atelier-native-")||d.lastModified()>cutoff)continue;
                // Files.walk does not follow the JDK links into nativeLibraryDir.
                try(java.util.stream.Stream<java.nio.file.Path> paths=java.nio.file.Files.walk(d.toPath())){
                    for(java.nio.file.Path f:paths.sorted(Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))
                        java.nio.file.Files.deleteIfExists(f);
                }catch(IOException|UncheckedIOException ignored){}
            }
        });
    }
    private static void delete(File f){if(f!=null)f.delete();}
    @Override protected void onDestroy(){voiceShortcutHandler.removeCallbacks(voiceShortcutTick);pendingApkHandler.removeCallbacks(pendingApkTick);remoteUpdateHandler.removeCallbacks(remoteUpdateTick);relayUiHandler.removeCallbacks(relayRefresh);if(projectChooserDialog!=null)projectChooserDialog.dismiss();if(buildConsoleDialog!=null)buildConsoleDialog.dismiss();super.onDestroy();sessionGh="";sessionCi="";worker.shutdown();if(!busy){delete(reference);delete(candidate);delete(keystore);delete(result);if(jobDir!=null)jobDir.delete();}}
}
