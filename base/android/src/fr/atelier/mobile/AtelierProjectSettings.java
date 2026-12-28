package fr.atelier.mobile;
import android.content.*;import java.nio.charset.StandardCharsets;import org.json.*;
/** Only the verified task-output cache may be switched; DEX integrity and safe memory limits stay mandatory. */
final class AtelierProjectSettings {
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("project_controls_156",Context.MODE_PRIVATE);}
 private static String key(Context c,String project){
  try{return DriveMailbox.sha256(RemoteUpdate.account(c).getBytes(StandardCharsets.UTF_8))+":"+project;}
  catch(Exception e){throw new IllegalStateException("Identité locale indisponible",e);}
 }
 static boolean taskCache(Context c,String project){return prefs(c).getBoolean(key(c,project)+":cache",true);}
 static boolean setTaskCache(Context c,String p,boolean enabled){
  if(!AtelierControlTicket.projectAllowed(p)||!DriveProjectCatalog.ready(p))return false;
  DriveProjectCatalog.entry(c,p);return prefs(c).edit().putBoolean(key(c,p)+":cache",enabled).commit();
 }
 static JSONObject info(Context c,String p)throws JSONException{
  EngineSelector.Decision d=EngineSelector.preview(c,p);
  return new JSONObject().put("mode",d.mode).put("engine",d.engine).put("reason",d.reason)
   .put("candidate_available",d.eligible).put("legacy_ms",d.oldMs).put("candidate_ms",d.newMs)
   .put("task_cache_preference",taskCache(c,p)?"verified":"off")
   .put("legacy_task_cache_eligible",taskCache(c,p)&&TaskCachePolicy.releaseAllowed(p,false))
   .put("candidate_task_cache_eligible",taskCache(c,p)&&d.eligible)
   .put("profile",EngineSelectorPolicy.OLD.equals(d.mode)&&!taskCache(c,p)?"prudent":EngineSelectorPolicy.AUTO.equals(d.mode)&&taskCache(c,p)?"optimise":"personnalise")
   .put("heap_reservation_mib",2048).put("production_workers",1).put("preserve_verified_dex",true);
 }
 private AtelierProjectSettings(){}
}
