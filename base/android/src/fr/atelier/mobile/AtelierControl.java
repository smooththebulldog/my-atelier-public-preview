package fr.atelier.mobile;
import android.app.ActivityManager;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
/** All operations enter through the existing device-bound signed FCM receiver. No new Android permissions. */
final class AtelierControl {
 private static final String PREFIX="command:";private static final int LIMIT=128;
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("atelier_control_156",Context.MODE_PRIVATE);}
 private static boolean authorized(Context c,String account){return account!=null&&!account.isEmpty()&&account.equals(RemoteUpdate.account(c))&&PushRelay.allowed(c);}
 static synchronized void receive(Context c,AtelierControlTicket t)throws Exception{
  String account=RemoteUpdate.account(c);if(!authorized(c,account))return;
  SharedPreferences p=prefs(c);String accountKey=DriveMailbox.sha256(account.getBytes(StandardCharsets.UTF_8)),key=PREFIX+accountKey+":"+t.id;
  long now=System.currentTimeMillis()/1000L;int count=0;SharedPreferences.Editor clean=p.edit();
  for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(PREFIX)&&entry.getValue() instanceof String){
   try{JSONObject record=new JSONObject((String)entry.getValue());if(record.getLong("expires")<now-(record.optBoolean("done")?3600L:86400L*7))clean.remove(entry.getKey());else count++;}
   catch(Exception malformed){clean.remove(entry.getKey());}
  }
  if(!clean.commit()||p.contains(key)||count>=LIMIT||now>=t.expires)return;
  String latest="latest:"+accountKey+":"+t.project;
  JSONObject report=new JSONObject().put("schema",1).put("id",t.id).put("action","atelier-control").put("operation",t.op).put("project",t.project).put("state","interrupted").put("observed_at_ms",System.currentTimeMillis());
  JSONObject record=new JSONObject().put("account",account).put("expires",t.expires).put("done",false).put("report",report.toString());
  // An interruption before the result is committed never permits the same command to execute twice.
  if(!p.edit().putString(key,record.toString()).commit())return;
  try{
   if(!authorized(c,account))throw new SecurityException();
   if(SalonControlPolicy.allowed(t.op)){JSONObject salon=SalonRemote.execute(c,t.op);report.put("state",salon.optString("state","not_confirmed")).put("result",salon);}
   else if(AtelierControlTicket.home(t.op)){JSONObject home=DomotiqueService.command(c,t.project,t.op.substring(5),t.value.isEmpty()?0:Integer.parseInt(t.value),t.expires);report.put("state",home.optString("state","not_confirmed")).put("result",home);}
   else if(t.mutates()){
    boolean visible=false;for(DriveProjectCatalog.Entry e:DriveProjectCatalog.list(c))if(e.id.equals(t.project))visible=true;
    boolean idle=BuildControl.snapshot()[0].isEmpty()&&!AgpTrial.active();
    boolean grant=!ProjectGrant.cert(c,t.project).isEmpty();
    if(!AtelierControlTicket.writeAllowed(DriveProjectCatalog.remoteEnabled(c),visible,idle,t.project,grant)||t.issued<=p.getLong(latest,0))throw new SecurityException();
    try(DriveQueue q=new DriveQueue(c)){if(q.hasPendingUpdateConflict())throw new SecurityException();}
    if(!p.edit().putLong(latest,t.issued).commit())throw new SecurityException();
    if(!authorized(c,account)||!BuildControl.snapshot()[0].isEmpty())throw new SecurityException();
    JSONObject result=change(c,t);
    DriveProjectCatalog.changes(c).edit().putString("remote_revision",t.id).apply();
    report.put("state","applied").put("result",result);
   }else report.put("state","observed").put("result",read(c,t));
  }catch(SecurityException|IllegalArgumentException refused){report.put("state","refused").put("reason","not_authorized_busy_or_project_unavailable");}
  catch(Exception unavailable){report.put("state","not_confirmed").put("reason","local_check_unavailable");}
  record.put("report",report.toString());p.edit().putString(key,record.toString()).commit();
  if(FirebaseReceipt.finish(c,t.id,report)){record.put("done",true);p.edit().putString(key,record.toString()).commit();return;}
  try{DriveStatusJob.now(c);}catch(RuntimeException deferred){}
 }
 private static JSONObject change(Context c,AtelierControlTicket t)throws Exception{
  DriveProjectCatalog.entry(c,t.project);
  switch(t.op){
   case "project-select":DriveProjectCatalog.select(c,t.project);if(!t.project.equals(DriveProjectCatalog.selected(c)))throw new IllegalStateException();break;
   case "engine-set":
    String engine="legacy".equals(t.value)?EngineSelectorPolicy.OLD:"candidate".equals(t.value)?EngineSelectorPolicy.NEW:EngineSelectorPolicy.AUTO;
    if(EngineSelectorPolicy.NEW.equals(engine)&&!EngineSelector.preview(c,t.project).eligible)throw new SecurityException();
    EngineSelector.setMode(c,t.project,engine);if(!engine.equals(EngineSelector.mode(c,t.project)))throw new IllegalStateException();break;
   case "cache-set":
    if(!AtelierProjectSettings.setTaskCache(c,t.project,"verified".equals(t.value)))throw new IllegalStateException();break;
   case "profile-set":
    boolean best="optimise".equals(t.value);
    if(!AtelierProjectSettings.setTaskCache(c,t.project,best))throw new IllegalStateException();
    EngineSelector.setMode(c,t.project,best?EngineSelectorPolicy.AUTO:EngineSelectorPolicy.OLD);
    if(!(best?EngineSelectorPolicy.AUTO:EngineSelectorPolicy.OLD).equals(EngineSelector.mode(c,t.project)))throw new IllegalStateException();
    break;
   default:throw new SecurityException();
  }
  JSONObject result=AtelierProjectSettings.info(c,t.project);result.put("selected_project",DriveProjectCatalog.selected(c));return result;
 }
 private static JSONObject installed(Context c,String pkg)throws JSONException{
  JSONObject o=new JSONObject();
  try{PackageInfo i=c.getPackageManager().getPackageInfo(pkg,0);o.put("installed",true).put("version_code",i.getLongVersionCode()).put("version",i.versionName==null?"":i.versionName);}
  catch(PackageManager.NameNotFoundException missing){o.put("installed",false);}
  catch(RuntimeException denied){o.put("installed","non_verifie");}
  return o;
 }
 private static JSONObject read(Context c,AtelierControlTicket t)throws Exception{
  if(!t.project.isEmpty()){DriveProjectCatalog.entry(c,t.project);return AtelierProjectSettings.info(c,t.project);}
  JSONObject result=new JSONObject();JSONArray projects=new JSONArray();
  if(Set.of("status","catalogue","performance","installed","cache-status").contains(t.op)){
   for(DriveProjectCatalog.Entry e:DriveProjectCatalog.list(c)){
    if(projects.length()>=40)break;
    JSONObject row=new JSONObject().put("id",e.id).put("name",e.name).put("ready",DriveProjectCatalog.ready(e.id)).put("authorized",!ProjectGrant.cert(c,e.id).isEmpty());
    if(SourceReferences.supported(e.id)){
     long floor=SourceReferences.floor(e.id),local=SourceReferences.localMax(c,e.id);
     boolean queueBusy;
     try(DriveQueue q=new DriveQueue(c)){queueBusy=q.hasPendingSourceConflict(e.id);}
     row.put("source_reference",new JSONObject().put("sha256",SourceReferences.sha(e.id)).put("source_id",e.source).put("package",DriveProjectCatalog.pkg(e.id)).put("certificate_sha256",DriveProjectCatalog.cert(e.id)).put("version_floor",floor).put("last_local_code",local).put("next_code",Math.max(floor,local)+1).put("queue_busy",queueBusy));
    }
    if(DriveProjectCatalog.ready(e.id)&&AtelierControlTicket.projectAllowed(e.id)){
     if("installed".equals(t.op))row.put("apk",installed(c,DriveProjectCatalog.pkg(e.id)));
     else if(!"catalogue".equals(t.op))row.put("configuration",AtelierProjectSettings.info(c,e.id));
    }
    projects.put(row);
   }
   result.put("projects",projects).put("selected_project",DriveProjectCatalog.selected(c));
  }
  if("installed".equals(t.op))result.put("retired_my_auto",installed(c,"fr.myauto.app"));
  if(Set.of("status","performance","cache-status","build-status").contains(t.op)){
   StatFs disk=new StatFs(c.getFilesDir().getAbsolutePath());result.put("storage_available_mib",disk.getAvailableBytes()/1048576L);
   ActivityManager am=c.getSystemService(ActivityManager.class);if(am!=null){ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();am.getMemoryInfo(m);result.put("available_memory_mib",m.availMem/1048576L).put("low_memory",m.lowMemory);}
   PowerManager power=c.getSystemService(PowerManager.class);if(power!=null&&Build.VERSION.SDK_INT>=29)result.put("thermal_status",power.getCurrentThermalStatus());
   String[] active=BuildControl.snapshot();result.put("active_project",active[1]).put("current_ticket",active[0]).put("stop_requested",Boolean.parseBoolean(active[2])).put("local_build_running",AgpTrial.active());
   SharedPreferences p=DrivePullJob.settings(c);String id=p.getString("build_ticket","");
   if(DriveStatusTicket.ID.matcher(id).matches()){
    result.put("last_build_ticket",id).put("timings_ms",StageTiming.snapshot(id,p.getAll())).put("task_cache_hits",p.getInt("task_cache_hits:"+id,0)).put("task_cache_enabled",p.getBoolean("task_cache_enabled:"+id,false)).put("dex_archives_reused",p.getInt("dex_archives_reused:"+id,0)).put("worker_count",p.getInt("gradle_workers:"+id,0));
   }
   result.put("safe_heap_mib",2048).put("production_workers",1).put("verified_dex_preserved",true);
  }
  if("status".equals(t.op)){Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(battery!=null){int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1),temp=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);result.put("charging",battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0);if(level>=0&&scale>0&&level<=scale)result.put("battery_percent",level*100/scale);if(temp>=-200&&temp<=1000)result.put("battery_temperature_c",temp/10.0);}result.put("home_diagnostic",HomeTrace.snapshot(c));int modules=0;for(ToolPacks pack:ToolPacks.ANDROID)if(pack.complete(ToolStore.dir(c)))modules++;result.put("modules_present",modules).put("remote_catalogue_enabled",DriveProjectCatalog.remoteEnabled(c)).put("app_version",c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName);}
  return result;
 }
 static synchronized void publish(Context c,String account,DriveAck.Writer api)throws Exception{
  if(!authorized(c,account))return;SharedPreferences p=prefs(c);int count=0;
  for(Map.Entry<String,?> entry:p.getAll().entrySet()){
   if(count>=4||!authorized(c,account))return;
   if(!entry.getKey().startsWith(PREFIX)||!(entry.getValue() instanceof String))continue;
   JSONObject row;try{row=new JSONObject((String)entry.getValue());}catch(Exception bad){continue;}
   if(row.optBoolean("done")||!account.equals(row.optString("account")))continue;
   JSONObject report=new JSONObject(row.getString("report"));String id=report.getString("id");if(!DriveStatusTicket.ID.matcher(id).matches())continue;
   String file=row.optString("file");if(file.isEmpty()){file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new java.io.IOException("Id de résultat invalide");row.put("file",file);if(!p.edit().putString(entry.getKey(),row.toString()).commit())return;}
   if(!authorized(c,account))return;
   DriveRelease.publish(api,file,"FCM-ATELIER-RESULT-"+id+".json",report.toString().getBytes(StandardCharsets.UTF_8));row.put("done",true);if(!p.edit().putString(entry.getKey(),row.toString()).commit())return;count++;
  }
 }
 private AtelierControl(){}
}
