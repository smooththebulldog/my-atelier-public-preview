package fr.atelier.mobile;
import android.content.Context;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import org.json.JSONObject;
import android.content.SharedPreferences;
import java.util.Map;

/** Private, visible-session-only retrieval. Installation is always delegated to Android's confirmation. */
final class RemoteUpdate {
    private static final String CONSUMED="consumed:",CHANNEL="atelier_remote_updates";
    private static final int NOTICE=31061;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("remote_update_v1",0);}
    static String account(Context c){return c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",true);}
    static boolean driveFallback(Context c){return prefs(c).getBoolean("drive_fallback",false);}
    static boolean allowed(Context c,String account){return enabled(c)&&!account.isEmpty()&&account.equals(account(c))&&DrivePullJob.settings(c).getBoolean("active",false)&&BabyTransferService.enabled(c);}
    static long current(Context c)throws Exception{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();}
    static boolean idle(Context c){try(DriveQueue q=new DriveQueue(c)){return !q.hasPendingUpdateConflict()&&!AgpTrial.active();}catch(Exception fail){return false;}}
    private static final String DIRECT="direct_pending",DIRECT_ID="direct_id",DIRECT_ACCOUNT="direct_account";
    static synchronized void acceptPush(Context c,RemoteUpdateTicket t,byte[] raw)throws Exception{
        String account=account(c);if(!PushRelay.allowed(c)||!allowed(c,account)||!t.valid(System.currentTimeMillis()/1000,current(c)))return;
        SharedPreferences p=prefs(c);if(p.contains(CONSUMED+t.id))return;RemoteUpdateTicket old=direct(c,account);
        if(old!=null)return; // do not replace an unexpired authenticated request, including replay
        if(!p.edit().putString(DIRECT,java.util.Base64.getEncoder().encodeToString(raw)).putString(DIRECT_ID,t.id).putString(DIRECT_ACCOUNT,account)
            .putString("last_id",t.id).putLong("last_code",t.code).putString("last_state","direct_received").commit())return;
        PushWake.prefs(c).edit().putString(PushWake.SIGNAL,t.id).apply();
        if(!MainActivity.isUpdateVisible())try{notifyTicket(c,account,t);RemoteUpdateStage.schedule(c);}catch(RuntimeException ignored){}
        try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
    }
    static synchronized RemoteUpdateTicket direct(Context c,String account){
        SharedPreferences p=prefs(c);String id=p.getString(DIRECT_ID,""),raw=p.getString(DIRECT,"");if(raw.isEmpty())return null;
        try{if(!account.equals(p.getString(DIRECT_ACCOUNT,""))||p.contains(CONSUMED+id))throw new IllegalArgumentException();
            return RemoteUpdateTicket.parsePersistedPush(java.util.Base64.getDecoder().decode(raw),id,System.currentTimeMillis()/1000,current(c));
        }catch(Exception invalid){p.edit().remove(DIRECT).remove(DIRECT_ID).remove(DIRECT_ACCOUNT).apply();return null;}
    }
    static void preparing(Context c,RemoteUpdateTicket t){ActivityConsole.update(c,"preparing");prefs(c).edit().putString("last_id",t.id).putLong("last_code",t.code).putString("last_state","preparing").putLong("transfer_started_ms",android.os.SystemClock.elapsedRealtime()).putLong("transfer_bytes",0).putLong("transfer_total",0).putLong("transfer_bps",0).apply();}
    static void progress(Context c,long bytes,long total,long bps){long old=prefs(c).getLong("transfer_bytes",-1);if(total>0&&bytes>=0&&(old<0||bytes==total||bytes*20/total!=old*20/total))ActivityConsole.progress(c,"update",bytes,total,Math.max(0,bps),Math.max(0,(android.os.SystemClock.elapsedRealtime()-prefs(c).getLong("transfer_started_ms",android.os.SystemClock.elapsedRealtime()))/1000));prefs(c).edit().putLong("transfer_bytes",bytes).putLong("transfer_total",total).putLong("transfer_bps",bps).apply();
        if(total<=0||MainActivity.isUpdateVisible())return;
        try{NotificationManager manager=c.getSystemService(NotificationManager.class);if(!manager.areNotificationsEnabled())return;
            NotificationChannel ch=new NotificationChannel(CHANNEL,"Mises à jour Atelier",NotificationManager.IMPORTANCE_DEFAULT);ch.setSound(null,null);ch.enableVibration(false);manager.createNotificationChannel(ch);
            PendingIntent open=PendingIntent.getActivity(c,NOTICE,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            manager.notify(NOTICE,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("My Atelier · mise à jour").setContentText(String.format(java.util.Locale.FRANCE,"%.1f / %.1f Mio · %.1f Mio/s",bytes/1048576.0,total/1048576.0,bps/1048576.0)).setProgress(100,(int)Math.min(100,bytes*100/total),false).setContentIntent(open).setOnlyAlertOnce(true).build());
        }catch(RuntimeException ignored){}
    }
    static void staged(Context c,String account,RemoteUpdateTicket t){
        if(!allowed(c,account))return;
        prefs(c).edit().putString("last_state","ready_to_install").apply();ActivityConsole.update(c,"ready_to_install");
        if(!MainActivity.isUpdateVisible())notifyTicket(c,account,t);
        PushWake.prefs(c).edit().putString(PushWake.SIGNAL,t.id+":ready").apply();
    }
    static boolean consume(Context c,RemoteUpdateTicket t){
        SharedPreferences p=prefs(c);if(p.contains(CONSUMED+t.id))return false;
        boolean saved=p.edit().putLong(CONSUMED+t.id,t.expires).putString("last_id",t.id).putLong("last_code",t.code).putString("last_state","accepted").commit();
        if(saved){if(t.id.equals(p.getString(DIRECT_ID,"")))p.edit().remove(DIRECT).remove(DIRECT_ID).remove(DIRECT_ACCOUNT).apply();cancelNotice(c);}return saved;
    }
    static void state(Context c,String s){prefs(c).edit().putString("last_state",s).apply();ActivityConsole.update(c,s);}
    static RemoteUpdateTicket find(Context c,String account)throws Exception{
        if(!allowed(c,account)||!idle(c))return null;
        RemoteUpdateTicket push=direct(c,account);if(push!=null)return push;
        if(!driveFallback(c))return null;
        return find(c,account,VaultSync.api(c));
    }
    private static RemoteUpdateTicket find(Context c,String account,DriveAck.Writer api)throws Exception{
        if(!allowed(c,account)||!idle(c))return null;
        RemoteUpdateTicket push=direct(c,account);if(push!=null)return push;
        if(!driveFallback(c))return null;
        long now=System.currentTimeMillis()/1000,current=current(c);SharedPreferences p=prefs(c);
        SharedPreferences.Editor cleanup=p.edit();
        for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(CONSUMED)&&entry.getValue() instanceof Long&&(Long)entry.getValue()<now-86400)cleanup.remove(entry.getKey());
        cleanup.apply();
        DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
        RemoteUpdateTicket result=null;
        for(DriveInbox.TicketRef ref:DriveInbox.discoverUpdate(api,DriveTicket.FOLDER)){
            if(!allowed(c,account)||Thread.currentThread().isInterrupted())return null;
            if(p.contains(CONSUMED+ref.ticket))continue;
            try{
                byte[] raw=DriveMailbox.readUpdateTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
                RemoteUpdateTicket ticket=RemoteUpdateTicket.parse(raw,ref.ticket,System.currentTimeMillis()/1000,current);
                if(result!=null)return null; // ambiguous live requests: no installation
                result=ticket;
            }catch(IllegalArgumentException refused){/* expired, wrong target, invalid schema */}
            catch(DriveMailbox.Blocked refused){
                if(!"fichier_non_autorise".equals(refused.code)&&!"metadonnees_invalides".equals(refused.code)&&!"empreinte_differente".equals(refused.code))throw refused;
            }
        }
        return result;
    }
    static void cancelNotice(Context c){c.getSystemService(NotificationManager.class).cancel(NOTICE);}
    /** A notification only brings Atelier into the foreground. It can never start the installer itself. */
    static void backgroundNotice(Context c,String account,DriveAck.Writer api)throws Exception{
        SharedPreferences p=prefs(c);long now=System.currentTimeMillis()/1000,current=current(c);
        if(!allowed(c,account)||p.getLong("notified_expiry",0)<=now||p.getLong("notified_code",0)<=current)cancelNotice(c);
        if(MainActivity.isUpdateVisible()||!allowed(c,account)||!idle(c))return;
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(!manager.areNotificationsEnabled())return;
        RemoteUpdateTicket push=direct(c,account);if(push!=null){notifyTicket(c,account,push);if(!"ready_to_install".equals(p.getString("last_state","")))RemoteUpdateStage.schedule(c);return;}
        RemoteUpdateTicket ticket=find(c,account,api);
        if(ticket==null||p.getString("notified_id","").equals(ticket.id)||!allowed(c,account)||!idle(c))return;
        JSONObject candidate=AtelierUpdate.latest(api,current);
        if(candidate==null||!ticket.valid(System.currentTimeMillis()/1000,current)||!ticket.matches(candidate.getLong("code"),candidate.getString("sha256Checksum")))return;
        notifyTicket(c,account,ticket);
    }
    private static void notifyTicket(Context c,String account,RemoteUpdateTicket ticket){
        SharedPreferences p=prefs(c);NotificationManager manager=c.getSystemService(NotificationManager.class);
        boolean prepared="ready_to_install".equals(p.getString("last_state",""))&&ticket.id.equals(p.getString("last_id",""));
        String noticeKey=ticket.id+(prepared?":ready":":pending");
        if(MainActivity.isUpdateVisible()||!allowed(c,account)||p.contains(CONSUMED+ticket.id)||p.getString("notified_stage","").equals(noticeKey)||!manager.areNotificationsEnabled())return;
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Mises à jour Atelier",NotificationManager.IMPORTANCE_DEFAULT);
        channel.setSound(null,null);channel.enableVibration(false);manager.createNotificationChannel(channel);
        if(manager.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        Intent launch=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open=PendingIntent.getActivity(c,NOTICE,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("My Atelier · mise à jour demandée")
            .setContentText(prepared?"APK signé vérifié. Ouvre Atelier pour confirmer dans Android.":"Préparation de la mise à jour demandée.").setContentIntent(open)
            .addAction(0,"Ouvrir Atelier",open).setAutoCancel(true).setOnlyAlertOnce(true).build();
        manager.notify(NOTICE,notification);
        p.edit().putString("notified_id",ticket.id).putString("notified_stage",noticeKey).putLong("notified_code",ticket.code).putLong("notified_expiry",ticket.expires).commit();
    }
}
