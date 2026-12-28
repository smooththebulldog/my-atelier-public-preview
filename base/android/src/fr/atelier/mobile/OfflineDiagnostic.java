package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Local capture never attempts network access. Only the existing backup worker drains records. */
final class OfflineDiagnostic {
    private static SharedPreferences prefs(Context c){
        return c.getSharedPreferences("offline_diagnostic_v1",Context.MODE_PRIVATE);
    }
    static boolean enabled(Context c){
        return prefs(c).getBoolean("allow",false);
    }
    static synchronized boolean enable(Context c,boolean value){
        return prefs(c).edit().putBoolean("allow",value).commit();
    }
    static int pending(Context c){
        int count=0;
        for(String k:prefs(c).getAll().keySet())if(k.startsWith("pending:"))count++;
        return count;
    }
    static synchronized void capture(Context c,PushWakeTicket t)throws Exception{
        long now=System.currentTimeMillis()/1000;
        SharedPreferences p=prefs(c);
        String key="pending:"+t.id;
        if(!enabled(c)||!"diagnostic-local".equals(t.action)||now>=t.expires||
           p.contains(key)||p.contains("seen:"+t.id))return;
        if(pending(c)>=128){
            p.edit().putString("summary","File pleine · 128 diagnostics conservés").commit();
            return;
        }
        long code=RemoteUpdate.current(c);
        long free=c.getFilesDir().getUsableSpace()/1048576;
        JSONObject report=new JSONObject().put("schema",1).put("id",t.id)
            .put("observed_at",now).put("version_code",code)
            .put("android_api",Build.VERSION.SDK_INT).put("free_mib",free)
            .put("build_running",!BuildControl.snapshot()[0].isEmpty())
            .put("transport","fcm");
        String account=RemoteUpdate.account(c);
        JSONObject item=new JSONObject().put("owner",account).put("report",report.toString());
        SharedPreferences.Editor edit=p.edit();
        for(String k:p.getAll().keySet())
            if(k.startsWith("seen:")&&p.getLong(k,0)<=now)edit.remove(k);
        if(!edit.putString(key,item.toString()).putLong("seen:"+t.id,t.expires)
            .putString("summary","Dernier diagnostic FCM · version "+code+" · "+free+" Mio libres")
            .putString("last",report.toString()).commit())
            throw new java.io.IOException("Échec du journal local");
        if(FirebaseReceipt.finish(c,t.id,report))p.edit().remove(key).commit();
    }
    static String summary(Context c){
        return prefs(c).getString("summary","Aucun diagnostic FCM local")+" · "+pending(c)+" en attente";
    }
    static void backup(Context c,String account,DriveAck.Writer api)throws Exception{
        SharedPreferences p=prefs(c);
        int budget=4;
        for(String key:p.getAll().keySet()){
            if(!key.startsWith("pending:"))continue;
            if(!enabled(c)||account.isEmpty()||!account.equals(RemoteUpdate.account(c))||
               !DriveStatusJob.enabled(c)||Thread.currentThread().isInterrupted())return;
            String id=key.substring(8);
            if(!DriveStatusTicket.ID.matcher(id).matches())continue;
            JSONObject item=new JSONObject(p.getString(key,"{}"));
            if(!account.equals(item.optString("owner")))continue;
            String file=item.optString("file","");
            if(file.isEmpty()){
                file=api.allocate();
                if(!DriveInbox.FILE.matcher(file).matches())return;
                item.put("file",file);
                if(!p.edit().putString(key,item.toString()).commit())return;
            }
            if(!enabled(c)||!DriveStatusJob.enabled(c)||!account.equals(RemoteUpdate.account(c)))return;
            DriveRelease.publish(api,file,"BACKUP-DIAGNOSTIC-"+id+".json",
                item.getString("report").getBytes(StandardCharsets.UTF_8));
            if(!p.edit().remove(key).commit()||--budget==0)return;
        }
    }
}
