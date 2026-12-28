package fr.atelier.mobile;
import android.content.*;import java.nio.charset.StandardCharsets;import java.util.*;import org.json.JSONObject;
/** Authenticated push only wakes existing permission-checked Drive handlers. */
final class PushWake {
 static final String SIGNAL="wake_update_signal";private static final String PREFIX="wake:";private static final int LIMIT=32;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("push_wake_v1",Context.MODE_PRIVATE);}
 static synchronized void accept(Context c,PushWakeTicket t,long received)throws Exception{
  if("diagnostic-local".equals(t.action))return;
  if(!PushRelay.allowed(c))return;String account=RemoteUpdate.account(c);if(account.isEmpty())return;
  if("relay-catalogue".equals(t.action)&&!DriveProjectCatalog.remoteEnabled(c))return;
  if("relay-update".equals(t.action)&&!RemoteUpdate.allowed(c,account))return;
  if("relay-build".equals(t.action)&&ProjectGrant.projects(c).isEmpty())return;
  SharedPreferences p=prefs(c);String k=PREFIX+t.id;long now=System.currentTimeMillis()/1000;int count=0;SharedPreferences.Editor clean=p.edit();
  for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith(PREFIX)&&entry.getValue() instanceof String){try{JSONObject row=new JSONObject((String)entry.getValue());if(row.getLong("expires")<now-3600)clean.remove(entry.getKey());else count++;}catch(Exception malformed){clean.remove(entry.getKey());}}
  if(!clean.commit()||p.contains(k)||count>=LIMIT||now>=t.expires)return;
  JSONObject row=new JSONObject().put("schema",1).put("id",t.id).put("action",t.action).put("transport","fcm").put("state","received").put("push_received_at_ms",received).put("expires",t.expires).put("account",account).put("done",false);
  SharedPreferences.Editor change=p.edit().putString(k,row.toString());if("relay-update".equals(t.action))change.putString(SIGNAL,t.id);if(!change.commit())return;
  if("relay-stop".equals(t.action)){String project=BuildControl.project(t.target);boolean requested=!project.isEmpty()&&!ProjectGrant.cert(c,project).isEmpty()&&BuildControl.requestStop(t.target);row.put("target",t.target).put("state",requested?"stop_requested":"refused_no_matching_build");p.edit().putString(k,row.toString()).commit();}
  boolean build="relay-build".equals(t.action);
  if(!BabyTransferService.kick(c,build)){
   if(build)try{DrivePullJob.scheduleDelivery(c);}catch(RuntimeException ignored){}
   try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
  }
  JSONObject receipt=new JSONObject(row.toString());receipt.remove("account");receipt.remove("done");receipt.remove("file");
  if(FirebaseReceipt.finish(c,t.id,receipt)){row.put("done",true);p.edit().putString(k,row.toString()).commit();}
 }
 /** Called by existing status worker, after its private mailbox verification. */
 static void publish(Context c,String account,DriveAck.Writer api)throws Exception{
  if(!PushRelay.allowed(c)||!account.equals(RemoteUpdate.account(c)))return;SharedPreferences p=prefs(c);int count=0;
  for(Map.Entry<String,?> entry:p.getAll().entrySet()){
   if(count>=4||!PushRelay.allowed(c)||!account.equals(RemoteUpdate.account(c)))return;
   if(!entry.getKey().startsWith(PREFIX)||!(entry.getValue() instanceof String))continue;
   JSONObject row;try{row=new JSONObject((String)entry.getValue());}catch(Exception bad){continue;}
   if(row.optBoolean("done")||!account.equals(row.optString("account")))continue;String id=row.getString("id");if(!DriveStatusTicket.ID.matcher(id).matches())continue;
   String file=row.optString("file");if(file.isEmpty()){file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new DriveMailbox.Blocked("identifiant_invalide");row.put("file",file);if(!p.edit().putString(entry.getKey(),row.toString()).commit())return;}
   JSONObject report=new JSONObject(row.toString());report.remove("account");report.remove("done");report.remove("file");report.put("published_at_ms",System.currentTimeMillis());
   DriveRelease.publish(api,file,"FCM-WAKE-RESULT-"+id+".json",report.toString().getBytes(StandardCharsets.UTF_8));row.put("done",true);if(!p.edit().putString(entry.getKey(),row.toString()).commit())return;count++;
  }
 }
}
