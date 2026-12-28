package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import android.accounts.Account;
import android.os.Build;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
/** Opt-in public delivery. Accepted only for an explicitly associated sender and the fixed private Drive folder. */
final class DriveDelivery{
 private static final AtomicBoolean BUSY=new AtomicBoolean();
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("drive_delivery_v1",Context.MODE_PRIVATE);}
 static boolean enabled(Context c){String a=PairedDevices.account(c);return !a.isEmpty()&&a.equals(prefs(c).getString("grant",""));}
 static boolean enable(Context c,boolean on){
  if(!on)return prefs(c).edit().remove("grant").commit();
  String a=PairedDevices.account(c);return !a.isEmpty()&&!PairedDevices.list(c).isEmpty()&&prefs(c).edit().putString("grant",a).commit();
 }
 private static String stage(SharedPreferences p){
  String value=p.getString("stage","");
  if(!BUSY.get()&&("running".equals(value)||"checking".equals(value)))return "interrupted";
  return value;
 }
 static String state(Context c){
  SharedPreferences p=prefs(c);String stage=stage(p);
  if(stage.isEmpty())return p.getString("state","Aucun fichier reçu");
  String line=DeliveryProgress.describe(stage,p.getString("filename",""),p.getLong("bytes",0),p.getLong("total",0),p.getLong("ms",0));
  String previous=p.getString("last_verified","");
  if("verified_download".equals(stage))line+="\n"+("stored".equals(receiptState(p))?"Reçu enregistré sur Firebase":"Retour Firebase non confirmé");
  return line+("verified_download".equals(stage)||previous.isEmpty()?"":"\nDernier fichier vérifié · "+previous);
 }
 static int percent(Context c){SharedPreferences p=prefs(c);return DeliveryProgress.percent(p.getLong("bytes",0),p.getLong("total",0),"verified_download".equals(p.getString("stage","")));}
 static void receipt(Context c,String id,String result){
  SharedPreferences p=prefs(c);
  if(id.equals(p.getString("ticket","")))p.edit().putString("ack_id",id).putString("ack",result).apply();
 }
 private static String receiptState(SharedPreferences p){
  if(!p.contains("ticket"))return "unknown";
  return p.getString("ticket","").equals(p.getString("ack_id",""))?p.getString("ack","unknown"):"unconfirmed";
 }
 static JSONObject snapshot(Context c)throws JSONException{SharedPreferences p=prefs(c);long bytes=p.getLong("bytes",0),ms=p.getLong("ms",0);return new JSONObject().put("stage",stage(p).isEmpty()?"idle":stage(p)).put("ticket",p.getString("ticket","")).put("receipt",receiptState(p)).put("resumes",p.getInt("resumes",0)).put("preparation_ms",p.getLong("preparation_ms",0)).put("transfer_ms",p.getLong("transfer_ms",0)).put("verification_ms",p.getLong("verification_ms",0)).put("percent",percent(c)).put("bytes",bytes).put("total",p.getLong("total",0)).put("duration_ms",ms).put("bytes_per_second",DeliveryProgress.rate(bytes,ms));}
 private static void progress(Context c,String stage,String name,long bytes,long total,long ms){
  prefs(c).edit().putString("stage",stage).putString("filename",name).putLong("bytes",bytes).putLong("total",total).putLong("ms",Math.max(0,ms)).apply();
 }
 private static boolean live(Context c,String account,PairedDevices.Peer peer,long deadline){
  return android.os.SystemClock.elapsedRealtime()<deadline&&account.equals(RemoteUpdate.account(c))&&enabled(c)&&PushRelay.allowed(c)&&BabyTransferService.activeRunning(c)&&PairedDevices.stillAuthorized(c,peer)&&!Thread.currentThread().isInterrupted();
 }
 private static synchronized boolean claim(Context c,String id,long expires){
  SharedPreferences p=prefs(c);if(p.contains("seen:"+id))return false;
  SharedPreferences.Editor e=p.edit();long now=System.currentTimeMillis()/1000;
  for(String key:p.getAll().keySet())if(key.startsWith("seen:")&&p.getLong(key,0)<now)e.remove(key);
  return e.putLong("seen:"+id,Math.max(expires,now+86400)).commit();
 }
 static void accept(Context input,byte[] raw,String id){
  Context c=input.getApplicationContext();
  try{
   if(Build.VERSION.SDK_INT<29||!PushRelay.allowed(c))return;
   PairedDevices.Peer peer=PairedDevices.get(c,DriveDeliveryTicket.sender(raw));if(peer==null)return;
   DriveDeliveryTicket t=DriveDeliveryTicket.parse(raw,id,System.currentTimeMillis()/1000,peer.publicKey());
   if(!claim(c,t.id,t.expires))return;
   if(!enabled(c)){report(c,t,"non_autorise","",0);return;}
   String account=RemoteUpdate.account(c);if(!BabyTransferService.activeRunning(c)){report(c,t,"service_inactif","",0);return;}
   if(!BUSY.compareAndSet(false,true)){report(c,t,"occupation","",0);return;}
   long begin=android.os.SystemClock.elapsedRealtime(),deadline=begin+600000L;
   try{WORK.execute(()->{try{receive(c,t,account,peer,begin,deadline);}finally{BUSY.set(false);}});}
   catch(RejectedExecutionException rejected){BUSY.set(false);report(c,t,"occupation","",0);}
  }catch(Exception ignored){}
 }
 private static void receive(Context c,DriveDeliveryTicket t,String account,PairedDevices.Peer peer,long begin,long deadline){
  String phase="session";long transfer=0,checking=0;int[] attempts={0};
  boolean verified=false;String result="reception_refusee",name="";final long[] count={0},last={0};
  try{
   SharedPreferences previous=prefs(c);
   SharedPreferences.Editor start=previous.edit().putString("ticket",t.id).putInt("resumes",0).putLong("preparation_ms",0).putLong("transfer_ms",0).putLong("verification_ms",0);
   if("verified_download".equals(previous.getString("stage","")))start.putString("last_verified",previous.getString("filename",""));
   start.apply();
   if(!live(c,account,peer,deadline))throw new IOException("session");
   progress(c,"running",t.name,0,t.size,0);
   if(!DeliveryRecovery.space(t.size,new android.os.StatFs(c.getCacheDir().getAbsolutePath()).getAvailableBytes()))throw new IOException("stockage");
   phase="metadata";
   DriveAck.Writer api=new DriveGoogleAuth(c).workerClient(new Account(account,"com.google"));
   JSONObject meta=new JSONObject(new String(api.get("/drive/v3/files/"+t.file+"?fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",16384),java.nio.charset.StandardCharsets.UTF_8));
   JSONArray parents=meta.optJSONArray("parents");if(parents==null||parents.length()!=1||!t.file.equals(meta.optString("id"))||!meta.has("shared")||!meta.has("trashed")||!t.matchesMetadata(meta.optString("name"),meta.getLong("size"),meta.optString("sha256Checksum"),parents.getString(0),meta.optBoolean("shared",true),meta.optBoolean("trashed",true),meta.optString("mimeType")))throw new IOException("metadata");
   phase="transfer";transfer=android.os.SystemClock.elapsedRealtime();
   Path folder=c.getCacheDir().toPath();
   try(DeliverySink sink=new DeliverySink(folder,t.size,t.hash)){
    OutputStream guarded=new OutputStream(){
      @Override public void write(int one)throws IOException{write(new byte[]{(byte)one},0,1);}
      @Override public void write(byte[] b,int off,int n)throws IOException{while(n>0){if(!live(c,account,peer,deadline))throw new IOException("session");int k=Math.min(65536,n);count[0]=sink.push(b,off,k);off+=k;n-=k;long now=android.os.SystemClock.elapsedRealtime();if(now-last[0]>=350){last[0]=now;progress(c,"running",t.name,count[0],t.size,now-begin);}}}
    };
    DeliveryRecovery.run(t.size,()->count[0],()->live(c,account,peer,deadline),offset->{
     attempts[0]++;api.deliveryStream(t,offset,guarded);
    },Thread::sleep);
    checking=android.os.SystemClock.elapsedRealtime();phase="integrity";
    progress(c,"checking",t.name,count[0],t.size,android.os.SystemClock.elapsedRealtime()-begin);
    Path file=sink.finish();phase="publication";name=DeliveryDownloads.publish(c,t.name,t.size,t.hash,file,()->live(c,account,peer,deadline));
    verified=true;result="verified_download";
   }
  }catch(Exception e){
   if(e instanceof InterruptedException)Thread.currentThread().interrupt();
   if(!verified){
    if("stockage".equals(e.getMessage()))phase="storage";
    if("session".equals(e.getMessage())||!live(c,account,peer,deadline))phase="session";
    if("integrity".equals(e.getMessage()))phase="integrity";
    if(e instanceof DriveMailbox.Blocked)phase=((DriveMailbox.Blocked)e).code;
   }
  }
  finally{
   long end=android.os.SystemClock.elapsedRealtime();
   SharedPreferences.Editor finish=prefs(c).edit().putInt("resumes",Math.max(0,attempts[0]-1))
     .putLong("preparation_ms",(transfer==0?end:transfer)-begin)
     .putLong("transfer_ms",transfer==0?0:(checking==0?end:checking)-transfer)
     .putLong("verification_ms",checking==0?0:end-checking);
   if(verified)finish.putString("last_verified",name);
   finish.apply();
   progress(c,verified?result:phase,verified?name:t.name,count[0],t.size,end-begin);
   report(c,t,result,name,end-begin);
  }
 }
 private static void report(Context c,DriveDeliveryTicket t,String state,String filename,long ms){
  try{
   JSONObject r=new JSONObject().put("id",t.id).put("state",state).put("transport","drive").put("duration_ms",ms).put("size",t.size).put("sha256",t.hash).put("filename",filename);
   String message="atelier-drive-delivery-result-v1\n"+t.id+"\n"+state+"\n"+t.hash+"\n"+t.size+"\n"+PairingPolicy.b64(filename.getBytes(java.nio.charset.StandardCharsets.UTF_8));
   r.put("proof",PairingPolicy.sign(PairedDevices.identity().getPrivate(),message.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));FirebaseReceipt.deliveryResult(c,t.id,r);
  }catch(Exception ignored){}
 }
}
