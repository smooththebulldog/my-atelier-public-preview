package fr.atelier.mobile;
import android.content.Context;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.JSONObject;
/** Optional short-lived Firebase return channel. No service-account key on device, no persistent bearer, no command replay. */
final class FirebaseReceipt {
 private static final String ROOT="https://firestore.googleapis.com/v1/projects/my-atelier-example-placeholder/databases/(default)/documents/atelierResults";
 private static final ConcurrentHashMap<String,Grant> grants=new ConcurrentHashMap<>();
 private static final ConcurrentHashMap<String,Long> delivered=new ConcurrentHashMap<>();
 private static final ExecutorService worker=Executors.newSingleThreadExecutor();
 private static final class Grant {final String device,account,token;final long expires;Grant(String d,String a,String t,long e){device=d;account=a;token=t;expires=e;}}
 static void register(Context c,String device,String id,byte[] raw,String token,String proof){
  try{if(!PushRelay.allowed(c)||!FirebaseReceiptPolicy.verify(PushRelay.commandKey(c),device,id,raw,token,proof))return;}catch(Exception invalid){return;}
  String account=RemoteUpdate.account(c);if(account.isEmpty())return;long now=System.currentTimeMillis();grants.entrySet().removeIf(x->x.getValue().expires<=now);if(grants.size()>=64)return;
  try{JSONObject cmd=new JSONObject(new String(raw,StandardCharsets.US_ASCII));if(!id.equals(cmd.optString("id"))||cmd.getLong("expires")*1000L<=now)return;
   long lifetime="drive-delivery".equals(cmd.optString("action"))?720000L:180000L;
   if(grants.putIfAbsent(id,new Grant(device,account,token,now+lifetime))!=null)return;
   Context app=c.getApplicationContext();JSONObject got=new JSONObject().put("id",id).put("state","received").put("observed_at_ms",now);
   worker.execute(()->write(app,id,"received",got));
  }catch(Exception ignored){}
 }
 static void deliveryResult(Context c,String id,JSONObject json){
  Context app=c.getApplicationContext();
  if(!grants.containsKey(id)){DriveDelivery.receipt(app,id,"unavailable");return;}
  worker.execute(()->DriveDelivery.receipt(app,id,finish(app,id,json)?"stored":"unknown"));
 }
 static void finalAsync(Context c,String id,JSONObject json){if(grants.containsKey(id)){Context app=c.getApplicationContext();worker.execute(()->finish(app,id,json));}}
 static boolean finish(Context c,String id,JSONObject json){long now=System.currentTimeMillis();delivered.entrySet().removeIf(x->x.getValue()<=now);if(delivered.containsKey(id))return true;boolean ok=write(c,id,"final",json);if(ok){delivered.put(id,now+180000L);grants.remove(id);}return ok;}
 private static boolean write(Context c,String id,String phase,JSONObject report){
  Grant g=grants.get(id);if(g==null||g.expires<=System.currentTimeMillis()||!PushRelay.allowed(c)||!g.account.equals(RemoteUpdate.account(c))||!id.equals(report.optString("id"))||!FirebaseReceiptPolicy.uuid(id))return false;
  try{String payload=report.toString();if(payload.getBytes(StandardCharsets.UTF_8).length>65536)return false;
   JSONObject fields=new JSONObject().put("command",new JSONObject().put("stringValue",id)).put("device",new JSONObject().put("stringValue",g.device)).put("phase",new JSONObject().put("stringValue",phase)).put("payload",new JSONObject().put("stringValue",payload));
   byte[] body=new JSONObject().put("fields",fields).toString().getBytes(StandardCharsets.UTF_8);
   HttpsURLConnection http=(HttpsURLConnection)new URL(ROOT+"?documentId="+id+"-"+phase).openConnection();http.setConnectTimeout(2500);http.setReadTimeout(3500);http.setInstanceFollowRedirects(false);http.setUseCaches(false);
   try{http.setRequestMethod("POST");http.setDoOutput(true);http.setRequestProperty("Authorization","Bearer "+g.token);http.setRequestProperty("Content-Type","application/json");http.setFixedLengthStreamingMode(body.length);try(OutputStream out=http.getOutputStream()){out.write(body);}return http.getResponseCode()==200;}finally{http.disconnect();}
  }catch(Exception ignored){return false;}
 }
 private FirebaseReceipt(){}
}
