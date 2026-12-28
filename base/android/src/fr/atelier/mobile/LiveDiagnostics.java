package fr.atelier.mobile;
import android.app.ActivityManager;import android.content.*;import android.os.*;import org.json.*;import java.nio.file.*;import java.util.*;
/** Read-only snapshot, no secrets, no raw process output, no expensive hashing. */
final class LiveDiagnostics {
 static JSONObject snapshot(Context c)throws Exception{
  JSONObject out=new JSONObject().put("observed_at_ms",System.currentTimeMillis());
  ActivityManager am=c.getSystemService(ActivityManager.class);PowerManager pm=c.getSystemService(PowerManager.class);
  if(am!=null){ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();am.getMemoryInfo(m);out.put("memory_available_mib",m.availMem/(1024*1024)).put("memory_total_mib",m.totalMem/(1024*1024)).put("low_memory",m.lowMemory);if(pm!=null&&Build.VERSION.SDK_INT>=29){int thermal=pm.getCurrentThermalStatus();out.put("thermal_level",thermal).put("engine_can_start",HeapPolicy.canStart(m.lowMemory,m.availMem,thermal));}}
  Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(battery!=null){int temperature=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE),level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1);if(temperature>=-200&&temperature<=1000)out.put("battery_temperature_c",temperature/10.0);if(level>=0&&scale>0&&level<=scale)out.put("battery_percent",level*100/scale);out.put("charging",battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0);}
  StatFs disk=new StatFs(c.getFilesDir().getAbsolutePath());out.put("storage_available_mib",disk.getAvailableBytes()/(1024*1024));
  String[] active=BuildControl.snapshot();out.put("active_compile_ticket",active[0]).put("active_compile_project",active[1]).put("stop_requested",Boolean.parseBoolean(active[2]));
  SharedPreferences p=DrivePullJob.settings(c);String id=p.getString("build_ticket","");if(DriveStatusTicket.ID.matcher(id).matches()){out.put("last_build_ticket",id);String log=p.getString("build_console:"+id,"");if(log.length()<=ConsoleLines.MAX_CHARS){String[] lines=log.split("\n");JSONArray recent=new JSONArray();for(int i=Math.max(0,lines.length-12);i<lines.length;i++)if(lines[i].matches("[0-9]{2}:[0-9]{2}:[0-9]{2}  (INFO|OK|ATTENTION|ATTENTE|ERREUR|EN COURS) \\| [^\\r\\n]{1,160}"))recent.put(lines[i]);out.put("recent_console",recent);}}
  JSONArray catalogue=new JSONArray();for(DriveProjectCatalog.Entry e:DriveProjectCatalog.list(c)){if(catalogue.length()>=60)break;catalogue.put(new JSONObject().put("id",e.id).put("name",e.name).put("recipe_ready",DriveProjectCatalog.ready(e.id)).put("authorized",DriveProjectCatalog.authorized(c,e.id)).put("source_referenced",!e.source.isEmpty()));}out.put("catalogue",catalogue);
  JSONArray pending=new JSONArray();try{PendingApkStore store=new PendingApkStore(c.getFilesDir().toPath().resolve("pending-apks"));for(PendingApkStore.Entry e:store.list()){if(pending.length()>=20)break;pending.put(new JSONObject().put("project",e.project).put("version_code",e.code).put("certificate_sha256",e.cert).put("apk_sha256",e.sha).put("local_present",Files.isRegularFile(store.apk(e),LinkOption.NOFOLLOW_LINKS)).put("backup_id",e.backup));}}catch(Exception ignored){}out.put("pending_apks",pending);
  try{out.put("install_diagnostic",InstallDiagnostic.snapshot(c));}catch(Exception ignored){}
  try{out.put("phone_controls",PhoneCommands.snapshot(c));}catch(Exception ignored){}
  try{out.put("delivery_drive",DriveDelivery.snapshot(c));}catch(Exception ignored){}
  try{out.put("whatsapp_navigation",WhatsAppCommands.snapshot(c));}catch(Exception ignored){}
  try{out.put("home_sdk",HomeSdkInstall.snapshot(c));}catch(Exception ignored){}
  try{out.put("engine_candidates",NextEngineStore.snapshot(c));}catch(Exception ignored){}
  android.app.KeyguardManager keyguard=c.getSystemService(android.app.KeyguardManager.class);
  if(keyguard!=null)out.put("device_locked",keyguard.isKeyguardLocked()).put("authentication_required",keyguard.isDeviceLocked());
  android.os.PowerManager powerState=c.getSystemService(android.os.PowerManager.class);
  if(powerState!=null)out.put("interactive",powerState.isInteractive());
  android.hardware.display.DisplayManager displays=c.getSystemService(android.hardware.display.DisplayManager.class);
  android.view.Display screen=displays==null?null:displays.getDisplay(android.view.Display.DEFAULT_DISPLAY);
  if(screen!=null)out.put("display_state",screen.getState());
  SharedPreferences update=RemoteUpdate.prefs(c);out.put("update_transfer",new JSONObject().put("state",update.getString("last_state","")).put("bytes",update.getLong("transfer_bytes",0)).put("total",update.getLong("transfer_total",0)).put("bytes_per_second",update.getLong("transfer_bps",0)).put("background",RemoteUpdateStage.active()).put("last_https_ticket",update.getString("https_id","")).put("last_https_elapsed_ms",update.getLong("https_elapsed_ms",-1)).put("last_https_network_bytes",update.getLong("https_network_bytes",0)));
  out.put("firebase_allowed",PushRelay.allowed(c)).put("status_relay_enabled",DriveStatusJob.enabled(c)).put("remote_update_enabled",RemoteUpdate.enabled(c));return out;
 }
 private LiveDiagnostics(){}
}
