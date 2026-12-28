package fr.atelier.mobile;

import android.accounts.Account;
import android.content.Context;
import org.json.*;
import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Versioned, pinned candidate cache. No changes to the active build recipes.
 * Compiling on Android still requires a validated ARM64 JDK/native toolchain. */
final class NextEngineStore {
 private static final String FULL_GRADLE_SHA="b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b";
 private static final long FREE=650L*1024*1024;
 private static final AtomicBoolean RUNNING=new AtomicBoolean();
 private static final AtomicBoolean PAUSE=new AtomicBoolean();
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 static final class Item {
  final String id,name,sha,mime;final int size;
  Item(String i,String n,int s,String h,String m){id=i;name=n;size=s;sha=h;mime=m;}
 }
 private static final Item[] ITEMS={
  new Item("REDACTED_REFERENCE_0024","My-Atelier-Candidats-dependances-140.zip",82964137,"4a71854bbd0c954f88c153c4e5e611f0c834fad8d64dbced829ef55713e19500","application/zip"),
  new Item("REDACTED_REFERENCE_0035","platform-37.0_r02.zip",67281901,"840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d","application/zip"),
  new Item("REDACTED_REFERENCE_0012","platform-37.2_r02.zip",68094624,"17af98ec1427a1fed9ea278184aba71e53b87eca103655602f9fc64ef11ea4d3","application/zip"),
  new Item("REDACTED_REFERENCE_0032","gradle-9.9.4-bin.zip.part-00",73400320,"44f6a670cf3505cff379b180154f65368191bd5fa959671ebd6ebb7fe6b28b35","application/x-zip"),
  new Item("REDACTED_REFERENCE_0046","gradle-9.9.4-bin.zip.part-01",61670717,"2b9c62e19ae2e33450fa91da5736a53fdf9dc59b580166ca28e15a312d7d41e9","application/octet-stream")
 };
 static boolean allowed(String id,int total){for(Item x:ITEMS)if(x.id.equals(id)&&x.size==total)return true;return CandidatePilot.allowed(id,total);}
 static boolean importRunning(){return RUNNING.get();}
 static Path base(Context c){return c.getNoBackupFilesDir().toPath().resolve("engines-140-candidates");}
 private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("engines_140_cache",Context.MODE_PRIVATE);}
 private static String account(Context c){return c.getSharedPreferences("native_settings_v2",Context.MODE_PRIVATE).getString("verified_google","");}
 private static boolean present(Context c){
  Path root=base(c);
  try{
   for(Item x:ITEMS){Path f=root.resolve(x.name);if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)||Files.size(f)!=x.size)return false;}
   Path gradle=root.resolve("gradle-9.9.4-bin.zip");
   return Files.isRegularFile(gradle,LinkOption.NOFOLLOW_LINKS)&&Files.size(gradle)==135071037;
  }catch(IOException e){return false;}
 }
 static String status(Context c){String s=prefs(c).getString("state","non_installe");return "cache_verifie".equals(s)&&!present(c)?"incomplet":s;}
 private static long total(){long n=0;for(Item x:ITEMS)n+=x.size;return n;}
 private static long received(Context c){
  long n=0;
  try{for(Item x:ITEMS){
   Path f=base(c).resolve(x.name),p=f.resolveSibling(f.getFileName()+".partial");
   if(Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)&&Files.size(f)==x.size)n+=x.size;
   else if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))n+=Math.min(x.size,Files.size(p));
  }}catch(IOException ignored){}
  return n;
 }
 static JSONObject snapshot(Context c)throws JSONException {
  return new JSONObject().put("candidate_state",status(c)).put("archives_present",present(c)).put("last_verified_at_ms",prefs(c).getLong("verified_at",0)).put("active_gradle","8.13").put("engine_selector",EngineSelector.snapshot(c)).put("candidate_gradle","9.9.4").put("candidate_sdk","37.0/37.2").put("activation_validated",false).put("bytes_received",received(c)).put("bytes_total",total()).put("percent",received(c)*100/total()).put("bytes_per_second","telechargement".equals(status(c))?prefs(c).getLong("bps",0):0).put("eta_seconds","telechargement".equals(status(c))?prefs(c).getLong("eta",-1):-1).put("mode","flux_https_continu").put("pilot",CandidatePilot.snapshot(c));
 }
 private static void state(Context c,String s){prefs(c).edit().putString("state",s).apply();ActivityConsole.engine(c,s);}
 static String progressLabel(Context c){
  long n=received(c),all=total(),bps=prefs(c).getLong("bps",0),eta=prefs(c).getLong("eta",-1);
  String label=String.format(java.util.Locale.FRANCE,"Moteurs · %d %% · %.1f / %.1f Mio",n*100/all,n/1048576d,all/1048576d);
  if("telechargement".equals(status(c))&&bps>0)label+=String.format(java.util.Locale.FRANCE," · %.1f Mio/s",bps/1048576d)+(eta>=0?" · reste "+(eta/60)+" min "+(eta%60)+" s":"");
  return label+" · "+status(c);
 }
 static void pause(Context c){PAUSE.set(true);prefs(c).edit().putBoolean("paused",true).apply();state(c,RUNNING.get()?"pause_demandee":"pause");}
 static String label(Context c){return "Gradle 9.9.4 / SDK 37.0 et 37.2 / dépendances candidates · "+status(c)+" · moteur 8.13 conservé · sélection par application";}
 private static void metadata(DriveAck.Writer api,Item x)throws Exception{
  JSONObject m=new JSONObject(new String(api.get("/drive/v3/files/"+x.id+"?fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),StandardCharsets.UTF_8));
  JSONArray parents=m.getJSONArray("parents");
  if(!x.id.equals(m.optString("id"))||!x.name.equals(m.optString("name"))||!Boolean.FALSE.equals(m.opt("shared"))||!Boolean.FALSE.equals(m.opt("trashed"))||
    parents.length()!=1||!DriveVault.PROJECTS.equals(parents.getString(0))||!x.mime.equals(m.optString("mimeType"))||x.size!=m.optLong("size")||!x.sha.equals(m.optString("sha256Checksum")))throw new DriveMailbox.Blocked("empreinte_differente");
 }
 private static void perform(Context c,java.util.function.Consumer<String> progress)throws Exception{
  if(!HomeSdkInstall.wifi(c)){state(c,"wifi_requis");return;}
  if(AgpTrial.active()){state(c,"compilation_en_cours");return;}
  if(c.getNoBackupFilesDir().getFreeSpace()<FREE){state(c,"stockage_insuffisant");return;}
  String a=account(c);if(a.isEmpty()){state(c,"connexion_requise");return;}
  Path root=base(c);Files.createDirectories(root);if(Files.isSymbolicLink(root))throw new IOException("Cache non conforme");
  DriveGoogleAuth.EngineSession session=new DriveGoogleAuth(c).engineSession(new Account(a,"com.google"));
  final DriveAck.Writer[] api={session.open(false)};
  EngineAuthRetry.Action refresh=()->{
   if(PAUSE.get()||!HomeSdkInstall.wifi(c)||!a.equals(account(c))||AgpTrial.active())throw new java.io.InterruptedIOException("Import interrompu");
   state(c,"renouvellement_drive");if(progress!=null)progress.accept("Renouvellement de l’accès Drive · reprise au dernier octet");
   api[0]=session.open(true);
   DriveMailbox.confirmPrivateFolder(api[0],DriveVault.PROJECTS);state(c,"telechargement");
  };
  java.util.function.Predicate<Exception> refreshable=e->e instanceof DriveMailbox.Blocked&&"connexion_requise".equals(((DriveMailbox.Blocked)e).code);
  EngineAuthRetry.run(()->DriveMailbox.confirmPrivateFolder(api[0],DriveVault.PROJECTS),refreshable,refresh);
  final long all=total();long finished=0,begin=android.os.SystemClock.elapsedRealtime();
  final long[] network={0},lastPublish={0};
  prefs(c).edit().putLong("bps",0).putLong("eta",-1).apply();
  state(c,"telechargement");
  for(Item x:ITEMS){
   if(PAUSE.get())throw new java.io.InterruptedIOException("Import en pause");
   Path output=root.resolve(x.name);final long before=finished;final long[] previous={-1};
   EngineAuthRetry.run(()->{
   metadata(api[0],x);
   NextEngineArchive.readDirect(output,x.size,x.sha,(start,n,sink)->{
    if(PAUSE.get()||!HomeSdkInstall.wifi(c)||!a.equals(account(c))||AgpTrial.active())throw new java.io.InterruptedIOException("Import interrompu");
    api[0].engineStream(x.id,start,n,x.size,sink);
   },done->{
    if(PAUSE.get()||!HomeSdkInstall.wifi(c)||!a.equals(account(c))||AgpTrial.active())throw new java.io.InterruptedIOException("Import interrompu");
    if(previous[0]>=0)network[0]+=Math.max(0,done-previous[0]);previous[0]=done;
    long now=android.os.SystemClock.elapsedRealtime(),ms=Math.max(1,now-begin);
    if(now-lastPublish[0]>=1000||done==x.size){
     lastPublish[0]=now;long got=before+done,bps=Math.min(1073741824L,network[0]*1000/ms),eta=bps>0?(all-got+bps-1)/bps:-1;
     prefs(c).edit().putLong("bps",bps).putLong("eta",eta).apply();
     ActivityConsole.progress(c,"engine",got,all,bps,ms/1000);
     if(progress!=null)progress.accept(progressLabel(c));
    }
   });},refreshable,refresh);finished+=x.size;
  }
  if(PAUSE.get())throw new java.io.InterruptedIOException("Import en pause");
  state(c,"verification");if(progress!=null)progress.accept(progressLabel(c));
  NextEngineArchive.join(root.resolve("gradle-9.9.4-bin.zip"),135071037,FULL_GRADLE_SHA,List.of(root.resolve(ITEMS[3].name),root.resolve(ITEMS[4].name)));
  prefs(c).edit().putLong("verified_at",System.currentTimeMillis()).apply();state(c,"cache_verifie");
  try{if(DriveStatusJob.enabled(c))DriveStatusJob.now(c);}catch(RuntimeException ignored){}
 }
 private static void failure(Context c,Exception e){String s=PAUSE.get()?"pause":e instanceof DriveMailbox.Blocked?((DriveMailbox.Blocked)e).code:"import_interrompu";state(c,s);}
 static String run(Context c,java.util.function.Consumer<String> progress)throws Exception{
  if(!RUNNING.compareAndSet(false,true))return "Import des nouveaux moteurs déjà en cours.";
  PAUSE.set(false);prefs(c).edit().putBoolean("paused",false).apply();
  try{perform(c,progress);return label(c);}catch(Exception e){failure(c,e);if(PAUSE.get())return label(c);throw e;}finally{RUNNING.set(false);}
 }
 static void maybeStart(Context context){
  Context c=context.getApplicationContext();
  if(!prefs(c).getBoolean("direct_auto_resume",false)||prefs(c).getBoolean("paused",false)||"cache_verifie".equals(status(c))||!HomeSdkInstall.wifi(c)||account(c).isEmpty()||AgpTrial.active()||!"verifie".equals(HomeSdkInstall.dependencies(c)))return;
  if(System.currentTimeMillis()-prefs(c).getLong("attempt",0)<600000L||!RUNNING.compareAndSet(false,true))return;
  prefs(c).edit().putLong("attempt",System.currentTimeMillis()).apply();
  WORK.execute(()->{try{perform(c,null);}catch(Exception e){failure(c,e);}finally{RUNNING.set(false);}});
 }
 private NextEngineStore(){}
}
