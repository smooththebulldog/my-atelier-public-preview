package fr.atelier.mobile;
import java.util.Map;
import org.json.*;
/** Export only bounded fields belonging to the selected ticket, never a global previous build. */
final class TicketStatus {
    private static String text(Map<String,?> p,String key,String fallback){
        Object v=p.get(key);return v instanceof String&&( (String)v).matches("[a-z0-9_]{0,60}")?(String)v:fallback;
    }
    private static long number(Map<String,?> p,String key){
        Object v=p.get(key);return v instanceof Number?Math.max(0,((Number)v).longValue()):0;
    }
    private static long metric(Map<String,?> p,String key){Object v=p.get(key);return v instanceof Number?((Number)v).longValue():-1;}
    static JSONObject snapshot(String id,String project,String state,long issued,long expires,Map<String,?> prefs)throws JSONException{
        if(!DriveStatusTicket.ID.matcher(id).matches()||!project.matches("[a-z][a-z0-9-]{0,62}"))throw new IllegalArgumentException();
        return new JSONObject().put("id",id).put("project",project).put("state",state)
            .put("issued",issued).put("expires",expires)
            .put("phase",text(prefs,"phase:"+id,"non_mesuree"))
            .put("phase_at",number(prefs,"phase_at:"+id))
            .put("attempt",number(prefs,"attempt:"+id))
            .put("error",text(prefs,"error:"+id,""))
            .put("error_at",number(prefs,"error_at:"+id))
            .put("engine_failure",text(prefs,"engine_failure:"+id,""))
            .put("engine_detail",(MirrorRecipe.selected(project)||AtelierRecipe.selected(project))?MirrorDiagnostic.safe(prefs.get("mirror_detail:"+id)):"")
            .put("memory_available_before_mib",metric(prefs,"worker_mem_before:"+id))
            .put("memory_available_min_mib",metric(prefs,"worker_mem_min:"+id))
            .put("thermal_before",metric(prefs,"worker_thermal_before:"+id))
            .put("thermal_peak",metric(prefs,"worker_thermal_peak:"+id))
            .put("dex_archives_reused",Math.min(128,metric(prefs,"dex_archives_reused:"+id)))
            .put("timings_ms",StageTiming.snapshot(id,prefs));
    }
}
