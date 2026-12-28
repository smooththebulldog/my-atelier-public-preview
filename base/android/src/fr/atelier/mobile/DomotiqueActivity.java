package fr.atelier.mobile;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.net.Uri;
import android.text.InputType;
import android.view.WindowManager;
import android.view.View;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
/** Two independent provider authorizations. Read-only scan, explicit consent and commands. */
public final class DomotiqueActivity extends Activity {
 private static final int BG=0xff0b111c,CARD=0xff182331,TEXT=0xfff4f7fb,MUTED=0xffb3c1d1,ACCENT=0xff38a8ff,SURFACE=0xff263648;
 private TextView diagnostic;
 private int visibleCount;
 private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 private void add(LinearLayout parent,View child,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);parent.addView(child,lp);}
 private LinearLayout card(LinearLayout parent){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(13),dp(10),dp(13),dp(10));v.setBackground(shape(CARD,16));add(parent,v,10);return v;}
 private LinearLayout listRow(LinearLayout parent){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(9),dp(5),dp(9),dp(5));v.setBackground(shape(CARD,9));add(parent,v,3);return v;}
 private void inlineAction(LinearLayout row,String title,Runnable run){Button b=styledButton(title,run);b.setTextSize(12);b.setMinHeight(dp(44));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(3),0,dp(3),0);b.setCompoundDrawablesRelative(null,null,null,null);b.setGravity(Gravity.CENTER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(title.length()==1?44:62),dp(44));lp.leftMargin=dp(3);row.addView(b,lp);}
 private ImageView icon(int res){ImageView v=new ImageView(this);v.setImageResource(res);v.setColorFilter(ACCENT);v.setContentDescription(null);return v;}
 private int deviceIcon(String name,Set<String> caps,boolean tv){String n=name.toLowerCase(Locale.ROOT);if(tv)return R.drawable.ui_dom_tv;if(n.contains("enceinte"))return R.drawable.ui_dom_speaker;if(caps.contains("temperature"))return R.drawable.ui_dom_temperature;if(caps.contains("on"))return R.drawable.ui_dom_light;return R.drawable.ui_dom_device;}
 private void sectionTitle(LinearLayout parent,String name,int res){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(icon(res),new LinearLayout.LayoutParams(dp(24),dp(24)));TextView title=new TextView(this);title.setText(name);title.setTextColor(TEXT);title.setTextSize(17);title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(10),0,0,0);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));add(parent,row,12);}

 private void showTrace(){
  diagnostic.setText("Google Home · consentement "+HomeTrace.read(this,"consent")+" · inventaire "+HomeTrace.read(this,"scan")+" · SDK "+HomeTrace.read(this,"sdk")+"\nTuya · "+HomeTrace.read(this,"tuya"));
 }
 @Override protected void onResume(){super.onResume();if(diagnostic!=null)showTrace();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==159){cachedInventory=null;if(!busy)scan();}
 }
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private LinearLayout box,list;private TextView status;private Button refresh;private JSONArray raw=new JSONArray();private boolean busy=false;
 // Process-local inventory only: no credentials or device catalogue are written to disk.
 private static final long CACHE_MS=120_000L;
 private static final class InventorySnapshot {
  final String json;final long at;
  InventorySnapshot(JSONObject report){json=report.toString();at=SystemClock.elapsedRealtime();}
 }
 private static volatile InventorySnapshot cachedInventory;
 private void showInventory(JSONObject report)throws JSONException{
  raw=report.getJSONArray("devices");showTrace();render();
  status.setText("Google Home : "+translate(report.optString("google"))+"\nTuya : "+translate(report.optString("tuya"))+"\n"+visibleCount+" appareils · "+Math.max(0,raw.length()-visibleCount)+" doublons masqués"+(report.optLong("temperature_read_at_ms",0)>0?" · Relevé Tuya "+android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(report.optLong("temperature_read_at_ms"))):""));
 }
 private void restoreInventory(){
  InventorySnapshot snapshot=cachedInventory;
  if(snapshot!=null)try{
   JSONObject report=new JSONObject(snapshot.json);
   long age=SystemClock.elapsedRealtime()-snapshot.at;
   if(age>=0&&"connected".equals(report.optString("google"))&&"connected".equals(report.optString("tuya"))){showInventory(report);if(age<CACHE_MS)return;}
  }catch(Exception ignored){}
  scan();
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
  LinearLayout screen=new LinearLayout(this);screen.setOrientation(1);screen.setBackgroundColor(BG);setContentView(screen);
  LinearLayout fixedHeader=new LinearLayout(this);fixedHeader.setOrientation(1);fixedHeader.setPadding(dp(16),dp(4),dp(16),dp(4));add(screen,fixedHeader,0);
  sectionTitle(fixedHeader,"Domotique",R.drawable.ui_home);
  LinearLayout overview=card(fixedHeader);status=note(overview,"Connexions à vérifier · aucune commande automatique.",15);
  refresh=button(overview,"Actualiser les appareils",this::scan);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),0,dp(16),dp(24));scroll.addView(box);screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout config=card(box);Button toggle=button(config,"Connexions et autorisations ▾",()->{});
  LinearLayout options=new LinearLayout(this);options.setOrientation(1);add(config,options,0);
  toggle.setOnClickListener(v->{boolean open=options.getVisibility()!=View.VISIBLE;options.setVisibility(open?View.VISIBLE:View.GONE);toggle.setText(open?"Connexions et autorisations ▴":"Connexions et autorisations ▾");});
  diagnostic=note(options,"",13);
  button(options,"Autoriser Google Home",()->{
   if(busy)return;
   HomeTrace.set(this,"consent","launch_pending");
   try{startActivityForResult(new Intent(this,DomotiqueConsentActivity.class),159);}
   catch(RuntimeException|LinkageError e){HomeTrace.set(this,"consent",HomeTrace.error(e));showTrace();}
  });
  button(options,"Enceintes du salon",()->{if(!busy)startActivity(new Intent(this,SalonActivity.class));});
  button(options,"Configurer Tuya · compte existant",this::tuyaDialog);
  button(options,"Rapprocher deux appareils identiques",this::pair);
  button(options,"Autoriser tous les appareils compatibles",()->{
   if(busy||raw.length()==0){status.setText("Actualise les appareils d'abord.");return;}
   new AlertDialog.Builder(this).setTitle("Autoriser les commandes Firebase")
    .setMessage("Autoriser l'inventaire et les commandes compatibles des appareils actuellement détectés. Les serrures, alarmes et fonctions sensibles sont exclues. Vérifie que les prises ne pilotent pas un appareil critique. Tu peux exclure un appareil ensuite. Les nouveaux appareils devront être autorisés lors d'un prochain lot.")
    .setNegativeButton("Annuler",null).setPositiveButton("Autoriser le lot",(d,w)->{try{DomotiqueGrant.approve(this,raw);status.setText("Lot enregistré · commandes autorisées pour les appareils compatibles présents.");render();}catch(Exception e){status.setText("Autorisation non enregistrée");}}).show();
  });
  button(options,"Désactiver les commandes Firebase Domotique",()->{DomotiqueGrant.revoke(this);status.setText("Accès distant Domotique révoqué.");render();});
  button(options,"Déconnecter Tuya",()->{if(busy)return;new AlertDialog.Builder(this).setMessage("Effacer la clé Tuya locale et les associations. Tuya ne sera plus pilotable par My Atelier. Les appareils dans Tuya restent intacts.").setNegativeButton("Annuler",null).setPositiveButton("Déconnecter",(d,w)->{try{TuyaAccess.revoke(this);cachedInventory=null;raw=new JSONArray();render();status.setText("Tuya déconnecté localement");}catch(Exception e){status.setText("Révocation non confirmée");}}).show();});
  options.setVisibility(View.GONE);sectionTitle(box,"Mes appareils",R.drawable.ui_projects);list=new LinearLayout(this);list.setOrientation(1);add(box,list,0);restoreInventory();
 }
 private TextView note(LinearLayout parent,String text,float size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(size>=17?TEXT:MUTED);if(size>=17)v.setTypeface(null,Typeface.BOLD);v.setPadding(dp(3),dp(5),dp(3),dp(5));add(parent,v,0);return v;}
 private Button styledButton(String title,Runnable run){
  Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(TEXT);b.setMinHeight(dp(46));b.setMinimumWidth(0);b.setPadding(dp(9),dp(8),dp(9),dp(8));
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(title.startsWith("Actualiser")?0xff17466a:SURFACE,12),shape(Color.WHITE,12)));
  int res=title.startsWith("Allumer")?R.drawable.ui_play:title.startsWith("Éteindre")?R.drawable.ui_close:title.startsWith("Actualiser")?R.drawable.ui_refresh:title.startsWith("Autoriser")?R.drawable.ui_check:title.startsWith("Configurer")?R.drawable.ui_settings:R.drawable.ui_arrow;
  Drawable d=getDrawable(res).mutate();d.setTint(ACCENT);d.setBounds(0,0,dp(19),dp(19));b.setCompoundDrawablePadding(dp(6));b.setCompoundDrawablesRelative(d,null,null,null);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
  b.setOnClickListener(v->run.run());return b;
 }
 private Button button(LinearLayout parent,String title,Runnable run){Button b=styledButton(title,run);add(parent,b,7);return b;}
 private void twoActions(LinearLayout parent,String one,Runnable doOne,String two,Runnable doTwo){
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1),b=new LinearLayout.LayoutParams(0,-2,1);a.rightMargin=dp(4);b.leftMargin=dp(4);row.addView(styledButton(one,doOne),a);row.addView(styledButton(two,doTwo),b);add(parent,row,6);
 }
 private void tuyaDialog(){
  if(busy)return;
  LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(25,12,25,12);
  note(fields,"Associe ton compte habituel dans un projet Smart Home sur la plateforme Tuya. Accès gratuit d'essai seulement ; aucun achat. Utilise ses clés projet, jamais ton mot de passe Tuya.",15);
  button(fields,"Ouvrir le guide officiel Tuya",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://developer.tuya.com/en/docs/developer/apply-cloud-api-key?id=Kff30z8sv62ah"))));
  EditText id=new EditText(this),key=new EditText(this),uid=new EditText(this);id.setHint("Access ID");key.setHint("Access Secret");uid.setHint("UID du compte associé");key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);fields.addView(id);fields.addView(key);fields.addView(uid);
  Spinner region=new Spinner(this);region.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Europe centrale","Europe de l'Ouest"}));fields.addView(region);
  new AlertDialog.Builder(this).setTitle("Connexion Tuya").setView(fields).setNegativeButton("Annuler",null).setPositiveButton("Enregistrer localement",(d,w)->{
   try{TuyaAccess.save(this,new TuyaAccess(id.getText().toString().trim(),key.getText().toString().trim(),uid.getText().toString().trim(),region.getSelectedItemPosition()==0?"central-eu":"west-eu"));key.setText("");cachedInventory=null;raw=new JSONArray();render();scan();}
   catch(Exception e){key.setText("");status.setText("Configuration refusée · vérifie les identifiants projet et UID.");}
  }).show();
 }
 private void scan(){
  if(busy)return;busy=true;refresh.setEnabled(false);status.setText(raw.length()>0?"Actualisation en cours · dernier inventaire affiché, commandes en attente…":"Inventaire en cours, aucune commande…");
  worker.submit(()->{try{JSONObject report=DomotiqueService.scan(getApplicationContext(),true);report.getJSONArray("devices");runOnUiThread(()->{
   if(isFinishing()||isDestroyed())return;busy=false;refresh.setEnabled(true);
   try{showInventory(report);cachedInventory=new InventorySnapshot(report);}catch(JSONException e){cachedInventory=null;status.setText("Inventaire non confirmé");}
  });}catch(Exception|LinkageError e){runOnUiThread(()->{if(isDestroyed()||isFinishing())return;busy=false;refresh.setEnabled(true);cachedInventory=null;raw=new JSONArray();render();showTrace();status.setText("Inventaire non confirmé");});}});
 }
 private String translate(String s){return s.equals("connected")?"connecté":s.equals("authorization_required")?"autorisation nécessaire":"non confirmé";}
 private void render(){
  if(list==null)return;list.removeAllViews();
  try{
   JSONArray cat=DomotiqueService.catalogue(this,raw,false);visibleCount=cat.length();
   List<JSONObject> ordered=new ArrayList<>();for(int i=0;i<cat.length();i++)ordered.add(cat.getJSONObject(i));
   ordered.sort(Comparator.comparing((JSONObject j)->j.optJSONArray("providers").optJSONObject(0).optString("provider").equals("tuya")?0:1).thenComparing(j->j.optString("room")).thenComparing(j->j.optString("name")));
   String previous=null;
   for(JSONObject row:ordered){
    JSONArray members=row.getJSONArray("providers");JSONObject primary=members.getJSONObject(0);boolean tuya="tuya".equals(primary.getString("provider"));String provider=tuya?"Tuya":"Google Home";
    if(!provider.equals(previous)){sectionTitle(list,provider,tuya?R.drawable.ui_dom_light:R.drawable.ui_home);previous=provider;}
    String name=row.getString("name"),room=row.optString("room");boolean tv=primary.optBoolean("tv");
    String target=row.getString("target");Set<String> caps=DomotiqueGrant.caps(row.getJSONArray("caps"));LinearLayout item=listRow(list);
    LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.addView(icon(deviceIcon(name,caps,tv)),new LinearLayout.LayoutParams(dp(28),dp(28)));LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);labels.setPadding(dp(9),0,0,0);labels.setMinimumWidth(dp(100));header.addView(labels,new LinearLayout.LayoutParams(0,-2,1));TextView label=new TextView(this);label.setText(name);if(tuya&&caps.contains("temperature"))label.append(" · "+primary.optString("temperature_label","— °C"));label.setTextSize(15);label.setTextColor(TEXT);label.setTypeface(null,Typeface.BOLD);label.setPadding(0,dp(4),0,dp(4));add(labels,label,0);if(!room.isBlank()&&!room.equalsIgnoreCase(name))note(labels,room,12);add(item,header,0);
    int actionsWidth=(caps.contains("on")?65:0)+(caps.contains("off")?65:0)+(!caps.isEmpty()||!tuya?47:0)+(caps.contains("media-play")?47:0);
    boolean compact=getResources().getConfiguration().screenWidthDp<32+18+28+100+actionsWidth||getResources().getConfiguration().fontScale>1.15f;
    LinearLayout actions=header;if(compact){actions=new LinearLayout(this);actions.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);add(item,actions,0);}
    if(caps.contains("on"))inlineAction(actions,tv?"Allumer":"Marche",()->control(target,"on",0));if(caps.contains("off"))inlineAction(actions,tv?"Éteindre":"Arrêt",()->control(target,"off",0));
    LinearLayout details=new LinearLayout(this);details.setOrientation(1);add(item,details,0);details.setVisibility(View.GONE);
    if(!caps.isEmpty()||!tuya){inlineAction(actions,"⋯",()->details.setVisibility(details.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));}
    if(caps.contains("brightness"))button(details,"Luminosité",()->{SeekBar seek=new SeekBar(this);seek.setMax(100);seek.setProgress(50);new AlertDialog.Builder(this).setTitle("Luminosité en %").setView(seek).setNegativeButton("Annuler",null).setPositiveButton("Appliquer",(d,w)->control(target,"brightness",seek.getProgress())).show();});
    if(caps.contains("temperature-set"))button(details,"Régler la température",()->{NumberPicker n=new NumberPicker(this);n.setMinValue(10);n.setMaxValue(28);n.setValue(20);new AlertDialog.Builder(this).setTitle("Consigne en °C").setView(n).setNegativeButton("Annuler",null).setPositiveButton("Appliquer",(d,w)->control(target,"temperature-set",n.getValue())).show();});
    if(caps.contains("state"))button(details,"Consulter l’état",()->control(target,"state",0));
    if(!tuya&&!tv&&name.toLowerCase(Locale.ROOT).contains("enceinte"))button(details,"Commandes des enceintes",()->{if(!busy)startActivity(new Intent(this,SalonActivity.class));});
    if(caps.contains("media-play"))inlineAction(actions,"▶",()->control(target,"media-play",0));
    if(caps.contains("media-pause"))button(details,"Pause",()->control(target,"media-pause",0));
    if(caps.contains("media-stop"))button(details,"Arrêt lecture",()->control(target,"media-stop",0));
    if(caps.contains("volume-up")&&caps.contains("volume-down"))twoActions(details,"Volume +",()->control(target,"volume-up",0),"Volume –",()->control(target,"volume-down",0));
    if(tv&&!caps.contains("media-play")&&!caps.contains("volume-up"))note(details,"Téléviseur détecté · seules les capacités exposées par Google sont disponibles",13);
    if(!Collections.disjoint(caps,DomotiqueGrantPolicy.WRITES)){
      boolean missingGrant=false;
      for(String capability:caps)if(DomotiqueGrantPolicy.WRITES.contains(capability)&&!DomotiqueGrant.allowed(this,primary.optString("provider"),primary.optString("id"),capability))missingGrant=true;
      if(missingGrant)button(details,"Autoriser cet appareil pour Firebase",()->new AlertDialog.Builder(this).setTitle("Autoriser "+name+" ?")
       .setMessage("Autoriser uniquement les commandes compatibles de cet appareil détecté. Les autres appareils et autorisations restent inchangés.")
       .setNegativeButton("Annuler",null).setPositiveButton("Autoriser",(d,w)->{try{DomotiqueGrant.approveDevice(this,primary);status.setText("Commandes autorisées pour cet appareil.");render();}catch(Exception e){status.setText("Autorisation non enregistrée");}}).show());
      TextView exclude=note(details,"Exclure cet appareil des commandes Firebase",13);exclude.setTextColor(ACCENT);exclude.setMinHeight(dp(44));exclude.setGravity(Gravity.CENTER_VERTICAL);exclude.setClickable(true);exclude.setOnClickListener(v->{try{DomotiqueGrant.exclude(this,primary.getString("provider"),primary.getString("id"));status.setText("Appareil exclu du lot.");}catch(Exception e){status.setText("Exclusion non confirmée");}});
    }
   }
   if(ordered.isEmpty())note(list,"Autorise les connexions puis actualise.",15);
  }catch(Exception e){note(list,"Catalogue non confirmé. Aucune commande automatique.",15);}
 }
 private void pair(){
  if(busy)return;List<JSONObject> g=new ArrayList<>(),t=new ArrayList<>();
  for(int i=0;i<raw.length();i++){JSONObject j=raw.optJSONObject(i);if(j==null)continue;if("google".equals(j.optString("provider")))g.add(j);else if("tuya".equals(j.optString("provider")))t.add(j);}
  if(g.isEmpty()||t.isEmpty()){status.setText("Les deux inventaires doivent être disponibles.");return;}
  LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);Spinner a=new Spinner(this),b=new Spinner(this);fields.addView(a);fields.addView(b);
  a.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels(g)));b.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels(t)));
  new AlertDialog.Builder(this).setTitle("Même appareil physique ?").setMessage("Ne rapproche que deux entrées dont tu es certain. Un nom identique ne suffit pas.").setView(fields).setNegativeButton("Annuler",null).setNeutralButton("Effacer les rapprochements",(d,w)->{DomotiqueGrant.prefs(this).edit().remove("pairs").remove("automatic_pairs").commit();DomotiqueGrant.revoke(this);render();}).setPositiveButton("Confirmer",(d,w)->{
   try{JSONObject p=DomotiqueGrant.object(this,"pairs");String gi=g.get(a.getSelectedItemPosition()).getString("id"),ti=t.get(b.getSelectedItemPosition()).getString("id");
    Iterator<String> keys=p.keys();while(keys.hasNext()){String k=keys.next();if(!k.equals(gi)&&ti.equals(p.optString(k)))throw new IllegalArgumentException();}
    p.put(gi,ti);DomotiqueGrant.prefs(this).edit().putString("pairs",p.toString()).commit();DomotiqueGrant.revoke(this);render();status.setText("Rapprochement confirmé. Réautorise le lot après modification.");
   }catch(Exception e){status.setText("Rapprochement refusé · ambigu ou indisponible");}
  }).show();
 }
 private List<String> labels(List<JSONObject> items){List<String> l=new ArrayList<>();for(JSONObject j:items){String id=j.optString("id");l.add(j.optString("name")+" · "+j.optString("room")+" · …"+id.substring(Math.max(0,id.length()-8)));}return l;}
 private void control(String target,String op,int value){
  if(busy)return;busy=true;status.setText("Commande demandée · "+op);
  worker.submit(()->{try{JSONObject response=DomotiqueService.command(this,target,op,value);runOnUiThread(()->{busy=false;status.setText(friendly(response));});}catch(Exception e){runOnUiThread(()->{busy=false;status.setText("Résultat non confirmé · ne pas relancer au hasard");});}});
 }
 private String friendly(JSONObject r){
  String state=r.optString("state"),provider=r.optString("provider"),detail=r.optString("stage");
  if(r.optBoolean("observed_effect",false)&&r.has("on"))return (r.optBoolean("on")?"Allumé":"Éteint")+" · confirmé par "+provider;
  if(state.endsWith("_accepted"))return "Commande acceptée · "+provider+" · état à confirmer";
  if("observed".equals(state))return "État consulté · "+provider+"\n"+r.optJSONArray("status");
  return "Commande : "+state+(detail.isBlank()?"":" · "+detail)+(r.optString("reason").isBlank()?"":" · "+r.optString("reason"));
 }
 @Override public void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
