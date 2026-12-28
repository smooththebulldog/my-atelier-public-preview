package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import android.app.ActivityManager;
import android.os.PowerManager;
import android.os.Build;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import org.json.JSONObject;

/** One compile-only trial of the pinned Opel sources. No signing, installer or APK release path. */
final class OpelTrial {
 private static volatile boolean running;
 static boolean active(){return running;}
 private static SharedPreferences state(Context c){return c.getSharedPreferences("opel_compile_trial_013",0);}
 static JSONObject status(Context c)throws Exception{
  SharedPreferences p=state(c);
  JSONObject times=new JSONObject();
  for(java.util.Map.Entry<String,?> e:p.getAll().entrySet())
   if(e.getKey().startsWith("time:")&&e.getValue() instanceof Long)times.put(e.getKey().substring(5),e.getValue());
  String status=p.getString("state","non_teste");
  return new JSONObject().put("state",!running&&"running".equals(status)?"interrupted":status).put("project","opel").put("source_sha256",OpelRecipe.SOURCE)
   .put("version",OpelRecipe.VERSION).put("signed",false).put("published",false)
   .put("started_at",p.getLong("started_at",0)).put("finished_at",p.getLong("finished_at",0))
   .put("apk_sha256",p.getString("apk_sha256","")).put("apk_size",p.getLong("apk_size",0))
   .put("phase",p.getString("phase","")).put("error",p.getString("error","")).put("heap_max_mib",p.getInt("heap",0))
   .put("memory_available_min_mib",p.getLong("min_mem",-1)).put("thermal_peak",p.getInt("thermal_peak",-1)).put("timings_ms",times);
 }
 private static boolean safe(Context c,boolean start){
  try{
   if(Thread.currentThread().isInterrupted()||!BabyTransferService.activeRunning(c)||!DrivePullJob.settings(c).getBoolean("ack_consent",false))return false;
   ActivityManager am=c.getSystemService(ActivityManager.class);PowerManager pm=c.getSystemService(PowerManager.class);
   if(am==null||pm==null||Build.VERSION.SDK_INT<29)return false;
   ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();am.getMemoryInfo(info);
   int thermal=pm.getCurrentThermalStatus();long mem=info.availMem/(1024*1024);
   SharedPreferences p=state(c);
   if(!start&&(mem<p.getLong("min_mem",Long.MAX_VALUE)||thermal>p.getInt("thermal_peak",-1)))p.edit().putLong("min_mem",Math.min(mem,p.getLong("min_mem",Long.MAX_VALUE))).putInt("thermal_peak",Math.max(thermal,p.getInt("thermal_peak",-1))).apply();
   return start?HeapPolicy.canStart(info.lowMemory,info.availMem,thermal):HeapPolicy.canContinue(info.lowMemory,info.availMem,thermal);
  }catch(RuntimeException e){return false;}
 }
 static void automatic(Context c){
  if(!"non_teste".equals(state(c).getString("state","non_teste"))||!safe(c,true))return;
  try(DriveQueue q=new DriveQueue(c)){if(!q.pendingTargets().isEmpty())return;}catch(Exception e){return;}
  for(ToolPacks pack:ToolPacks.ANDROID)if(!pack.complete(ToolStore.dir(c)))return;
  if(c.getCacheDir().getUsableSpace()<2L*1024*1024*1024)return;
  synchronized(AgpTrial.class){
   if(running||AgpTrial.active()||!"non_teste".equals(state(c).getString("state","non_teste")))return;
   if(!state(c).edit().clear().putString("state","running").putLong("started_at",System.currentTimeMillis()/1000).commit())return;
   running=true;
  }
  SharedPreferences p=state(c),journal=DrivePullJob.settings(c);
  String id=UUID.randomUUID().toString();
  BuildConsole.received(journal,id,"opel-test");
  Path apk=null;
  try{
   long start=StageTiming.now();
   for(ToolPacks pack:ToolPacks.ANDROID)if(!pack.valid(pack.file(ToolStore.dir(c))))throw new IOException("Moteur · module Opel non vérifié");
   apk=Files.createTempFile(c.getCacheDir().toPath(),"opel-trial-", ".apk");Files.delete(apk);
   byte[] zip;
   try(InputStream in=c.getAssets().open("opel-test/sources.zip")){
    ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buf=new byte[8192];
    for(int n;(n=in.read(buf))!=-1;){if(data.size()+n>128*1024||Thread.currentThread().isInterrupted())throw new InterruptedIOException();data.write(buf,0,n);}zip=data.toByteArray();
   }
   try(InputStream engine=ToolStore.open(c,ToolPacks.JAVA);InputStream sdk=ToolStore.open(c,ToolPacks.SDK);
       InputStream plugin=ToolStore.open(c,ToolPacks.AGP);InputStream recipe=c.getAssets().open("opel-test.gradle")){
    OfflineProject source=new OfflineProject("opel",OpelRecipe.CODE,zip,null,sdk,apk);
    source.opelTrialAssets=name->c.getAssets().open("opel-test/"+name);
    source.plugin=plugin;source.recipe=recipe;source.workers=1;source.taskCacheAllowed=false;
    source.engineArchive=ToolPacks.JAVA.file(ToolStore.dir(c)).toPath();source.pluginArchive=ToolPacks.AGP.file(ToolStore.dir(c)).toPath();
    source.progress=label->{p.edit().putString("phase",label).apply();BuildConsole.stage(journal,id,label);};
    source.timing=(key,ms)->{p.edit().putLong("time:"+key,ms).apply();BuildConsole.duration(journal,id,key,ms);};
    source.workerGuard=()->safe(c,false);
    EmbeddedGradle.build(engine,Paths.get(c.getApplicationInfo().nativeLibraryDir),c.getCacheDir().toPath(),null,source);
    LocalApk.Info info=LocalApk.inspect(c,apk.toFile(),false);
    if(!OpelRecipe.PKG.equals(info.pkg)||info.code!=OpelRecipe.CODE||!OpelRecipe.VERSION.equals(info.version))throw new IOException("Paquet Opel inattendu");
    long elapsed=StageTiming.elapsed(start);
    if(!p.edit().putString("state","compiled_unsigned").putLong("time:compile",elapsed).putInt("heap",source.heapMaxMiB)
        .putString("apk_sha256",ModuleCache.hash(apk)).putLong("apk_size",Files.size(apk)).putString("phase","APK non signé vérifié").commit())throw new IOException("Rapport non sauvegardé");
    BuildConsole.duration(journal,id,"compile",elapsed);BuildConsole.stage(journal,id,"My Opel Plus · APK non signé contrôlé · aucune installation");
   }
  }catch(Exception e){
   String reason=e.getMessage();if(reason==null||!reason.matches("Moteur · [A-Za-z0-9éèôâêà /·-]{1,160}"))reason="Compilation Opel non validée";
   p.edit().putString("state","failed").putString("error",reason).commit();BuildConsole.stage(journal,id,reason);
   if(e instanceof InterruptedException||e instanceof InterruptedIOException)Thread.currentThread().interrupt();
  }finally{
   if(apk!=null)try{Files.deleteIfExists(apk);}catch(IOException ignored){}
   p.edit().putLong("finished_at",System.currentTimeMillis()/1000).commit();running=false;
  }
 }
}
