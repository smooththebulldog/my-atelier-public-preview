package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.*;
import org.json.JSONObject;

/** Stores a request before the UI consumes it; never starts an Activity or a build. */
final class RemoteConsole {
    static final String PENDING="pending_signal";
    private static final String KEY_PREFIX="request_";
    private static final int LIMIT=4, RECEIPT_RETENTION=7*86400;
    private static final String[] BAD={"fichier_non_autorise","metadonnees_invalides","empreinte_differente","reponse_trop_volumineuse"};
    interface Display { boolean apply(String action,String query,String id,long expires); }
    private RemoteConsole(){}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("remote_console_v1",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",true)&&DriveProjectCatalog.remoteEnabled(c);}
    static synchronized void setEnabled(Context c,boolean on){
        if(!prefs(c).edit().putBoolean("enabled",on).putLong("enabled_at",seconds()).commit())
            throw new IllegalStateException("Réglage de console non enregistré.");
    }
    private static long seconds(){return System.currentTimeMillis()/1000L;}
    private static boolean allowed(Context c,String account){
        return !Thread.currentThread().isInterrupted()&&!account.isEmpty()&&account.equals(RemoteUpdate.account(c))&&
            enabled(c)&&DriveStatusJob.enabled(c)&&DrivePullJob.settings(c).getBoolean("active",false);
    }
    private static String key(String id){return KEY_PREFIX+id;}
    private static JSONObject read(SharedPreferences p,String k)throws Exception{
        String raw=p.getString(k,"");return raw.isEmpty()?null:new JSONObject(raw);
    }
    private static void save(Context c,SharedPreferences p,String id,JSONObject r,boolean signal)throws Exception{
        String previous=p.getString(key(id),"");
        SharedPreferences.Editor e=p.edit().putString(key(id),r.toString());
        if(signal)e.putString(PENDING,id);
        if(!e.commit())throw new IOException("Demande de console non enregistrée.");
        try{JSONObject prior=previous.isEmpty()?null:new JSONObject(previous);if(prior==null||!r.optString("state").equals(prior.optString("state")))ActivityConsole.command(c,r.optString("action"),r.optString("state"),r.optString("transport","drive"));}catch(Exception displayOnly){}
    }
    private static void outcome(JSONObject r,String state,String reason,long now)throws Exception{
        r.put("state",state).put("reason",reason).put("observed_at",now);
        if(!"executing".equals(state)&&!"pending".equals(state))r.remove("query");
    }
    private static synchronized void enqueue(Context c,String account,RemoteConsoleTicket t,String hash,String file,String transport)throws Exception{
        SharedPreferences p=prefs(c);
        long now=seconds();
        if(!allowed(c,account)||!RemoteConsoleTicket.eligible(t.issued,t.expires,now,true,true,p.getLong("enabled_at",0))||read(p,key(t.id))!=null)return;
        JSONObject r=new JSONObject().put("id",t.id).put("action",t.action).put("issued",t.issued).put("expires",t.expires)
            .put("account",account).put("query",t.query).put("sha",hash).put("file",file).put("state","pending").put("published",false).put("transport",transport);
        if(t.issued<p.getLong("last_executed_"+account,0))outcome(r,"refused","out_of_order",now);
        save(c,p,t.id,r,"pending".equals(r.getString("state")));
    }
    static synchronized void acceptPush(Context c,RemoteConsoleTicket ticket,String hash,long receivedMs)throws Exception{
        String account=RemoteUpdate.account(c);if(!allowed(c,account)||!hash.matches("[0-9a-f]{64}"))return;
        SharedPreferences p=prefs(c);if(read(p,key(ticket.id))!=null)return;
        if(!RemoteConsoleTicket.eligible(ticket.issued,ticket.expires,seconds(),true,true,p.getLong("enabled_at",0)))return;
        JSONObject r=new JSONObject().put("id",ticket.id).put("action",ticket.action).put("issued",ticket.issued).put("expires",ticket.expires)
           .put("account",account).put("query",ticket.query).put("sha",hash).put("file","").put("state","pending").put("published",false).put("transport","fcm").put("push_received_at_ms",receivedMs);
        if(ticket.issued<p.getLong("last_executed_"+account,0))outcome(r,"refused","out_of_order",seconds());
        boolean pending="pending".equals(r.getString("state"));
        boolean wa="phone-open-whatsapp".equals(ticket.action), browser="phone-update-browser".equals(ticket.action);
        if(pending&&(wa||browser)){
            String grant=wa?"launch_whatsapp":"browser_update";
            if(!PhoneCommands.enabled(c,grant)||ticket.issued<PhoneCommands.prefs(c).getLong("since_"+grant,0)||(browser&&!RemoteUpdate.enabled(c))){
                outcome(r,"refused","local_permission_required",seconds());pending=false;
            }
        }
        save(c,p,ticket.id,r,pending);
        if(wa||browser){
            String state=pending?prompt(c,ticket.id,ticket.action,ticket.expires):r.optString("reason");
            PhoneCommands.record(c,ticket.id,ticket.action,state);
            if(!pending)try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
        }
    }
    /** A user tap returns to Atelier. The signed queue still checks account, expiry and permissions. */
    private static String prompt(Context c,String id,String action,long expires){
        if(MainActivity.isUpdateVisible())return "waiting_foreground";
        try{
            android.app.NotificationManager nm=c.getSystemService(android.app.NotificationManager.class);
            if(nm==null||!nm.areNotificationsEnabled())return "notifications_unavailable";
            String channel="atelier_navigation";
            android.app.NotificationChannel ch=new android.app.NotificationChannel(channel,"Demandes de navigation",android.app.NotificationManager.IMPORTANCE_DEFAULT);
            ch.setSound(null,null);ch.enableVibration(false);
            ch.setLockscreenVisibility(android.app.Notification.VISIBILITY_SECRET);
            nm.createNotificationChannel(ch);
            if(nm.getNotificationChannel(channel).getImportance()==0)return "channel_disabled";
            android.content.Intent intent=new android.content.Intent(c,MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP|android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
            android.app.PendingIntent tap=android.app.PendingIntent.getActivity(c,7119,intent,android.app.PendingIntent.FLAG_IMMUTABLE);
            String what="phone-open-whatsapp".equals(action)?"WhatsApp":"le lien de mise à jour";
            nm.notify(id,7119,new android.app.Notification.Builder(c,channel)
                .setContentTitle("My Atelier").setContentText("Ouvrir Atelier pour demander "+what)
                .setContentIntent(tap).setVisibility(android.app.Notification.VISIBILITY_SECRET)
                .setSmallIcon(android.R.drawable.ic_menu_view).setAutoCancel(true)
                .setTimeoutAfter(Math.max(1000,(expires-seconds())*1000)).build());
            return "notification_requested";
        }catch(RuntimeException refused){return "notification_unavailable";}
    }
    /** Called only by a resumed MainActivity; a crash after the claim never replays the UI command. */
    static synchronized boolean drain(Context c,boolean foreground,Display display){
        String account=RemoteUpdate.account(c);
        if(!foreground||!allowed(c,account))return false;
        SharedPreferences p=prefs(c);boolean finished=false;
        List<JSONObject> pending=new ArrayList<>();
        for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(KEY_PREFIX)&&entry.getValue() instanceof String){
            try{JSONObject r=new JSONObject((String)entry.getValue());if(account.equals(r.optString("account"))&&"pending".equals(r.optString("state")))pending.add(r);}catch(Exception ignored){}
        }
        pending.sort(Comparator.comparingLong((JSONObject r)->r.optLong("issued")).thenComparing(r->r.optString("id")));
        for(JSONObject r:pending)try{
            String id=r.getString("id"),action=r.getString("action");
            long now=seconds(),issued=r.getLong("issued"),expires=r.getLong("expires");
            if(!DriveStatusTicket.ID.matcher(id).matches()||!RemoteConsoleTicket.actionAllowed(action))continue;
            if(!allowed(c,account))break;
            String grant="phone-open-whatsapp".equals(action)?"launch_whatsapp":"phone-update-browser".equals(action)?"browser_update":"";
            if(!grant.isEmpty()&&(!PhoneCommands.enabled(c,grant)||issued<PhoneCommands.prefs(c).getLong("since_"+grant,0))){
                outcome(r,"refused","local_permission_required",now);
            }else if(!RemoteConsoleTicket.eligible(issued,expires,now,true,foreground,p.getLong("enabled_at",0))||issued<p.getLong("last_executed_"+account,0)){
                outcome(r,"refused",now>=expires?"expired":"out_of_order",now);
            }else{
                outcome(r,"executing","",now);
                if(!p.edit().putString(key(id),r.toString()).putLong("last_executed_"+account,issued).commit())continue;
                ActivityConsole.command(c,action,"executing",r.optString("transport","drive"));
                long start=android.os.SystemClock.elapsedRealtime();
                r.put("dispatch_at_ms",System.currentTimeMillis());
                boolean applied=false;
                try{applied=display.apply(action,r.optString("query",""),id,expires);}catch(RuntimeException refused){/* The receipt cannot claim success when UI failed. */}
                boolean wa="phone-open-whatsapp".equals(action), browser="phone-update-browser".equals(action);
                String reason=applied?"":"display_unavailable";
                if(applied&&wa)reason="launch_requested_unconfirmed";
                if(applied&&browser)reason="metadata_check_requested";
                if(!applied&&wa){
                    SharedPreferences phone=PhoneCommands.prefs(c);
                    if(id.equals(phone.getString("last_id",""))){
                        String detail=phone.getString("last_state","");
                        if(Arrays.asList("whatsapp_unavailable","android_refused","launch_permission_required").contains(detail))reason=detail;
                    }
                }
                outcome(r,!applied?"refused":wa||browser?"requested":"applied",reason,seconds());
                r.put("dispatch_ms",android.os.SystemClock.elapsedRealtime()-start);
                r.put("applied_at_ms",System.currentTimeMillis());
            }
            if("phone-open-whatsapp".equals(action)||"phone-update-browser".equals(action)){
                if("refused".equals(r.optString("state")))PhoneCommands.record(c,id,action,r.optString("reason"));
                try{c.getSystemService(android.app.NotificationManager.class).cancel(id,7119);}catch(RuntimeException ignored){}
            }
            save(c,p,id,r,false);finished=true;
        }catch(Exception ignored){}
        return finished;
    }
    private static synchronized List<JSONObject> ready(Context c,String account,long now)throws Exception{
        SharedPreferences p=prefs(c);List<JSONObject> result=new ArrayList<>();
        for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(KEY_PREFIX)&&entry.getValue() instanceof String){
            JSONObject r=new JSONObject((String)entry.getValue());long expiry=r.optLong("expires");
            if(expiry<now-RECEIPT_RETENTION){p.edit().remove(entry.getKey()).commit();continue;}
            if(!account.equals(r.optString("account"))||r.optBoolean("published"))continue;
            String id=r.getString("id"),state=r.getString("state");if(!DriveStatusTicket.ID.matcher(id).matches()||!entry.getKey().equals(key(id)))continue;
            if("pending".equals(state)&&expiry<=now){outcome(r,"refused","expired",now);save(c,p,id,r,false);}
            else if("executing".equals(state)){outcome(r,"refused","interrupted",now);save(c,p,id,r,false);}
            else if("pending".equals(state))continue;
            result.add(r);
        }
        result.sort(Comparator.comparingLong(r->r.optLong("issued")));
        return result;
    }
    static void process(Context c,String account,DriveAck.Writer api)throws Exception{
        if(!allowed(c,account))return;
        // The enclosing status job already verified the sole private folder for this poll.
        int handled=0;SharedPreferences p=prefs(c);
        for(DriveInbox.TicketRef ref:DriveInbox.discoverConsole(api,DriveTicket.FOLDER)){
            if(!allowed(c,account)||handled>=LIMIT)break;
            if(read(p,key(ref.ticket))!=null)continue; // persisted UUID cannot reopen/close twice
            try{
                byte[] raw=DriveMailbox.readConsoleTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
                RemoteConsoleTicket t;String transport="drive";byte[] verifiedRaw=raw;
                try{
                    t=RemoteConsoleTicket.parse(raw,ref.ticket,seconds());
                    if("phone-update-browser".equals(t.action))continue; // unsigned Drive is still forbidden
                }catch(IllegalArgumentException notPlain){
                    if(!PushRelay.allowed(c))continue;
                    SignedConsoleEnvelope.Verified signed=SignedConsoleEnvelope.checked(raw,PushRelay.commandKey(c),PushRelay.device(c),ref.ticket,seconds());
                    t=signed.ticket;verifiedRaw=signed.raw;transport="drive_signed";
                }
                String output="CONSOLE-RESULT-"+t.id+".json";
                String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+output+"'";
                JSONObject existing=new JSONObject(new String(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
                    "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536),StandardCharsets.UTF_8));
                if(existing.getJSONArray("files").length()>0||existing.has("nextPageToken"))continue; // also handles reinstall
                if(!allowed(c,account)||t.expires<=seconds())continue;
                String file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
                enqueue(c,account,t,DriveMailbox.sha256(verifiedRaw),file,transport);handled++;
            }catch(IllegalArgumentException invalid){}
            catch(DriveMailbox.Blocked denied){if(!Arrays.asList(BAD).contains(denied.code))throw denied;}
        }
        handled=0;
        for(JSONObject r:ready(c,account,seconds())){
            if(!allowed(c,account)||handled>=LIMIT)return;
            String id=r.getString("id"),file=r.optString("file");
            JSONObject report=new JSONObject().put("schema",1).put("id",id).put("action",r.getString("action"))
                .put("state",r.getString("state")).put("reason",r.optString("reason")).put("observed_at",r.getLong("observed_at"))
                .put("request_sha",r.getString("sha")).put("compilation_stopped",false).put("app_closed",false).put("transport",r.optString("transport","drive"));
            if(r.has("push_received_at_ms"))report.put("push_received_at_ms",r.getLong("push_received_at_ms"));
            if(r.has("applied_at_ms"))report.put("applied".equals(r.optString("state"))?"applied_at_ms":"dispatch_end_ms",r.getLong("applied_at_ms"));
            if(r.has("dispatch_ms"))report.put("dispatch_ms",r.getLong("dispatch_ms")).put("dispatch_at_ms",r.getLong("dispatch_at_ms"));
            if(!FirebaseReceipt.finish(c,id,report)){
                if(file.isEmpty()){file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new DriveMailbox.Blocked("identifiant_invalide");r.put("file",file);save(c,p,id,r,false);}
                if(!DriveInbox.FILE.matcher(file).matches())continue;
                DriveRelease.publish(api,file,"CONSOLE-RESULT-"+id+".json",report.toString().getBytes(StandardCharsets.UTF_8));
            }
            r.put("published",true);save(c,p,id,r,false);handled++;
        }
    }
}
