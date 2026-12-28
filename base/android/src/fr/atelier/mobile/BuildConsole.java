package fr.atelier.mobile;
import android.content.SharedPreferences;
import java.time.ZoneId;
import java.util.*;
/** Last eight remote tickets; local trial kept separately, all on the device. */
final class BuildConsole {
    private static final String P="build_console:",INDEX="build_console_index",LOCAL="build_console_local";
    private static synchronized void add(SharedPreferences p,String id,String event){
        if(event==null)return;
        try{
            SharedPreferences.Editor edit=p.edit();String key;
            if("local".equals(id))key=LOCAL;
            else {
                if(!DriveStatusTicket.ID.matcher(id).matches())return;key=P+id;
                List<String> ids=new ArrayList<>(Arrays.asList(p.getString(INDEX,"").split(",")));ids.removeIf(x->!DriveStatusTicket.ID.matcher(x).matches()||x.equals(id));ids.add(id);
                while(ids.size()>8)edit.remove(P+ids.remove(0));edit.putString(INDEX,String.join(",",ids));
            }
            String old=p.getString(key,"");String next=ConsoleLines.append(old,event,System.currentTimeMillis(),ZoneId.systemDefault());
            if(!next.equals(old))edit.putString(key,next).apply();
        }catch(RuntimeException ignored){/* A display-only journal never changes build or signing outcome. */}
    }
    static void received(SharedPreferences p,String id,String project){if(project!=null&&project.matches("[a-z][a-z0-9-]{0,62}"))add(p,id,"INFO | Demande reçue : "+project);}
    static void checkpoint(SharedPreferences p,String id,String phase){add(p,id,ConsoleLines.checkpoint(phase));}
    static void stage(SharedPreferences p,String id,String phase){add(p,id,ConsoleLines.stage(phase));}
    static void duration(SharedPreferences p,String id,String phase,long ms){add(p,id,ConsoleLines.duration(phase,ms));}
    /** Display-only summary of the immutable, successfully published receipt. */
    static void publishedSummary(SharedPreferences p,String id,byte[] receipt){
        try{
            org.json.JSONObject r=new org.json.JSONObject(new String(receipt,java.nio.charset.StandardCharsets.UTF_8));
            if(!id.equals(r.optString("id"))||!"published".equals(r.optString("state")))return;
            org.json.JSONObject t=r.optJSONObject("timings_ms");if(t==null)return;
            add(p,id,ConsoleLines.startupSummary(t.optLong("gradle_startup",-1)));
            add(p,id,ConsoleLines.summary(t.optLong("compile",-1),r.optInt("gradle_workers",0),r.optBoolean("task_cache_enabled",false)?r.optInt("task_cache_hits",-1):-1,r.optInt("heap_max_mib",0)));
        }catch(Exception ignored){/* Never affect publication or signing. */}
    }
    static void attempt(SharedPreferences p,String id,int attempt){if(attempt>=1&&attempt<=3)add(p,id,"INFO | Tentative "+attempt);}
    static void engineFailure(SharedPreferences p,String id,String category){add(p,id,"ERREUR | "+BuildFailure.label(category));}
    static void failure(SharedPreferences p,String id){add(p,id,"ATTENTION | Interruption détectée ; vérifier le diagnostic");}
    static void localBegin(SharedPreferences p){try{p.edit().remove(LOCAL).apply();}catch(RuntimeException ignored){}add(p,"local","INFO | Compilation locale demandée");}
    static void localEnd(SharedPreferences p){add(p,"local","INFO | Fin du travail local ; résultat disponible");}
    /** Latest event only; the full journal is kept separately. */
    static String headerText(SharedPreferences p,String id){
        if(id==null||!DriveStatusTicket.ID.matcher(id).matches())return "";
        return ConsoleLines.latest(p.getString(P+id,""));
    }
    static String remoteText(SharedPreferences p){
        String index=p.getString(INDEX,"");String[] ids=index.split(",");String id=ids.length==0?"":ids[ids.length-1];
        if(!DriveStatusTicket.ID.matcher(id).matches())return "En attente d'une nouvelle compilation Drive.";
        String history=p.getString(P+id,"");return "Ticket "+id.substring(0,8)+"\n\n"+(history.isEmpty()?"En attente de progression.":ConsoleLines.alignColumns(ConsoleLines.newestFirst(history)));
    }
    static String localText(SharedPreferences p){String log=p.getString(LOCAL,"");return log.isEmpty()?"Aucune compilation locale enregistrée par la nouvelle console.":ConsoleLines.alignColumns(ConsoleLines.newestFirst(log));}
}
