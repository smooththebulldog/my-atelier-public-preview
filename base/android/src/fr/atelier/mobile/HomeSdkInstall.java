package fr.atelier.mobile;
import android.accounts.Account;
import android.content.*;
import android.net.*;
import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Scoped optional SDK cache; existing Drive grant only, no Home/device permissions. */
final class HomeSdkInstall {
 private static final AtomicBoolean RUNNING=new AtomicBoolean();
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 private static final long FREE=160L*1024*1024;
 static Path base(Context c){return c.getFilesDir().toPath().resolve("home-sdk-1.12.0");}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("home_sdk_cache_v1",Context.MODE_PRIVATE);}
 private static String account(Context c){return c.getSharedPreferences("native_settings_v2",Context.MODE_PRIVATE).getString("verified_google","");}
 private static void state(Context c,String status){prefs(c).edit().putString("status",status).putLong("updated",System.currentTimeMillis()).apply();ActivityConsole.sdk(c,status);}
 static String label(Context c){return prefs(c).getString("status","non_installe");}
 static JSONObject snapshot(Context c)throws JSONException{
  return new JSONObject().put("version","1.12.0").put("state",label(c)).put("verified",label(c).equals("verifie")).put("package_sha256",HomeSdkCache.SHA).put("updated_at_ms",prefs(c).getLong("updated",0));
 }
 static boolean wifi(Context c){ConnectivityManager m=c.getSystemService(ConnectivityManager.class);Network n=m==null?null:m.getActiveNetwork();NetworkCapabilities cap=n==null?null:m.getNetworkCapabilities(n);return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);}
 static void maybeStart(Context context){
  Context c=context.getApplicationContext();
  ActivityConsole.sdk(c,label(c));
  if(!wifi(c)||account(c).isEmpty()||!RUNNING.compareAndSet(false,true))return;
  if((label(c).equals("verifie")&&dependencies(c).equals("verifie")&&Files.exists(base(c).resolve("deps-139.zip")))||System.currentTimeMillis()-prefs(c).getLong("attempt",0)<60000L){RUNNING.set(false);return;}
  WORK.execute(()->{try{perform(c);}catch(Exception e){if(!label(c).equals("verifie"))failure(c,e);}finally{RUNNING.set(false);}});
 }
 static String run(Context c)throws Exception{
  if(!RUNNING.compareAndSet(false,true))return "Import SDK Google Home déjà en cours.";
  try{perform(c);return label(c).equals("verifie")?"SDK Home 1.12.0 : cache vérifié. Dépendances · "+dependencies(c):"SDK Home : "+label(c);}
  catch(Exception e){if(!label(c).equals("verifie"))failure(c,e);throw e;}finally{RUNNING.set(false);}
 }
 private static void failure(Context c,Exception e){String s=e instanceof DriveMailbox.Blocked?((DriveMailbox.Blocked)e).code:"import_interrompu";state(c,s);}
 private static void dependencyState(Context c,String status){
  prefs(c).edit().putString("deps139",status).apply();
 }
 static String dependencies(Context c){return prefs(c).getString("deps139","en attente");}
 private static void cacheDependencies(Context c)throws Exception{
  Path base=base(c);
  Path existing=base.resolve("deps-139.zip");
  if(Files.isRegularFile(existing,LinkOption.NOFOLLOW_LINKS)&&Files.size(existing)==22683592&&"c362269eac06a79d2e463ba374fb520237b7dd099536d12b379bfe080ba86cb5".equals(ModuleCache.hash(existing))){
    dependencyState(c,"verifie");return;
  }
  if(!wifi(c)){dependencyState(c,"wifi_requis");return;}
  if(c.getFilesDir().getFreeSpace()<FREE){dependencyState(c,"stockage_insuffisant");return;}
  String a=account(c);if(a.isEmpty()){dependencyState(c,"connexion_requise");return;}
  DriveAck.Writer api=new DriveGoogleAuth(c).workerClient(new Account(a,"com.google"));
  DriveMailbox.confirmPrivateFolder(api,DriveVault.PROJECTS);
  String id="REDACTED_REFERENCE_0045";
  String path="/drive/v3/files/"+id+"?";
  JSONObject meta=new JSONObject(new String(api.get(path+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),StandardCharsets.UTF_8));
  JSONArray parents=meta.getJSONArray("parents");
  if(!id.equals(meta.optString("id"))||!"Home-139-deps.zip".equals(meta.optString("name"))||
     !Boolean.FALSE.equals(meta.opt("shared"))||!Boolean.FALSE.equals(meta.opt("trashed"))||
     parents.length()!=1||!DriveVault.PROJECTS.equals(parents.getString(0))||
     !"application/zip".equals(meta.optString("mimeType"))||meta.optLong("size")!=22683592||
     !"c362269eac06a79d2e463ba374fb520237b7dd099536d12b379bfe080ba86cb5".equals(meta.optString("sha256Checksum")))throw new DriveMailbox.Blocked("empreinte_differente");
  Files.createDirectories(base);
  dependencyState(c,"telechargement");
  Path pack=base.resolve("deps-139.zip");
  final long begin=android.os.SystemClock.elapsedRealtime();
  final long[] received={0};
  DurableTransfer.read(pack,22683592,"c362269eac06a79d2e463ba374fb520237b7dd099536d12b379bfe080ba86cb5",(start,length)->{
    if(!wifi(c)||!a.equals(account(c)))throw new DriveMailbox.Blocked("connexion_temporaire");
    byte[] data=api.fileRange(id,start,length,22683592);
    received[0]+=data.length;
    long ms=Math.max(1,android.os.SystemClock.elapsedRealtime()-begin);
    ActivityConsole.progress(c,"sdk",(long)start+data.length,22683592,Math.min(1073741824L,received[0]*1000/ms),ms/1000);
    return data;
  });
  dependencyState(c,"verifie");
 }
 private static void perform(Context c)throws Exception{
  sdkOnly(c);
  if(label(c).equals("verifie")){
   try{cacheDependencies(c);}catch(Exception e){dependencyState(c,"interrompu");throw e;}
  }
 }
 private static void sdkOnly(Context c)throws Exception{
  prefs(c).edit().putLong("attempt",System.currentTimeMillis()).apply();
  Path base=base(c);if(HomeSdkCache.ready(base)){state(c,"verifie");return;}
  if(!wifi(c)){state(c,"wifi_requis");return;}
  if(c.getFilesDir().getFreeSpace()<FREE){state(c,"stockage_insuffisant");return;}
  String a=account(c);if(a.isEmpty()){state(c,"connexion_requise");return;}
  DriveAck.Writer api=new DriveGoogleAuth(c).workerClient(new Account(a,"com.google"));
  DriveMailbox.confirmPrivateFolder(api,DriveVault.PROJECTS);
  String id=HomeSdkCache.DRIVE_ID;
  String path="/drive/v3/files/"+id+"?";
  JSONObject meta=new JSONObject(new String(api.get(path+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),StandardCharsets.UTF_8));
  JSONArray parents=meta.getJSONArray("parents");
  if(!id.equals(meta.optString("id"))||!HomeSdkCache.NAME.equals(meta.optString("name"))||
     !Boolean.FALSE.equals(meta.opt("shared"))||!Boolean.FALSE.equals(meta.opt("trashed"))||
     parents.length()!=1||!DriveVault.PROJECTS.equals(parents.getString(0))||
     !"application/zip".equals(meta.optString("mimeType"))||meta.optLong("size")!=HomeSdkCache.SIZE||
     !HomeSdkCache.SHA.equals(meta.optString("sha256Checksum")))throw new DriveMailbox.Blocked("empreinte_differente");
  Files.createDirectories(base);
  state(c,"telechargement");
  Path pack=base.resolve("sdk-cache.zip");
  final long begin=android.os.SystemClock.elapsedRealtime();
  final long[] received={0};
  DurableTransfer.read(pack,HomeSdkCache.SIZE,HomeSdkCache.SHA,(start,length)->{
    if(!wifi(c)||!a.equals(account(c)))throw new DriveMailbox.Blocked("connexion_temporaire");
    byte[] data=api.fileRange(id,start,length,HomeSdkCache.SIZE);
    received[0]+=data.length;
    long ms=Math.max(1,android.os.SystemClock.elapsedRealtime()-begin);
    ActivityConsole.progress(c,"sdk",(long)start+data.length,HomeSdkCache.SIZE,Math.min(1073741824L,received[0]*1000/ms),ms/1000);
    return data;
  });
  state(c,"verification");
  HomeSdkCache.install(pack,base);
  if(!HomeSdkCache.ready(base))throw new java.io.IOException("SDK non vérifié");
  // Keep the unpacked authenticated local Maven repository. Original ZIP stays on Drive.
  Files.deleteIfExists(pack);state(c,"verifie");
  try{if(DriveStatusJob.enabled(c))DriveStatusJob.now(c);}catch(RuntimeException ignored){}
 }
 private HomeSdkInstall(){}
}
