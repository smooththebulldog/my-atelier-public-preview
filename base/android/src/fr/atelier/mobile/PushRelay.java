package fr.atelier.mobile;
import android.content.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.security.spec.X509EncodedKeySpec;import java.util.*;import java.util.concurrent.*;import com.google.firebase.messaging.FirebaseMessaging;import org.json.JSONObject;
/** FCM is an optional faster UI transport. Drive remains authoritative for builds and receipts. */
final class PushRelay {
 private static final ExecutorService INIT=Executors.newSingleThreadExecutor();
 private static final java.util.concurrent.atomic.AtomicBoolean REFRESHING=new java.util.concurrent.atomic.AtomicBoolean();
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("push_relay_v1",Context.MODE_PRIVATE);}
 static boolean receiving(Context c){return VoiceSign.enabled(c)||allowed(c)||OfflineDiagnostic.enabled(c)||Handoff.enabled(c);}
 static boolean allowed(Context c){String account=RemoteUpdate.account(c);return !account.isEmpty()&&RemoteConsole.enabled(c)&&DriveStatusJob.enabled(c)&&DrivePullJob.settings(c).getBoolean("active",false);}
 static synchronized String device(Context c){SharedPreferences p=prefs(c);String id=p.getString("device","");if(DriveStatusTicket.ID.matcher(id).matches())return id;id=UUID.randomUUID().toString();if(!p.edit().putString("device",id).commit())throw new IllegalStateException();return id;}
 private static PublicKey publicKey(Context c,int res)throws Exception{try(InputStream in=c.getResources().openRawResource(res)){byte[] bytes=in.readAllBytes();if(bytes.length>4096)throw new IOException();return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));}}
 static PublicKey commandKey(Context c)throws Exception{return publicKey(c,R.raw.atelier_push_command);}
 static String label(Context c){if(!allowed(c))return "Relais Firebase · non autorisé";String status=prefs(c).getString("status","enregistrement en attente");return "Relais Firebase · "+status;}
 static void refresh(Context input){Context c=input.getApplicationContext();if(!REFRESHING.compareAndSet(false,true))return;INIT.execute(()->{try{
  SharedPreferences p=prefs(c);FirebaseMessaging f=FirebaseMessaging.getInstance();if(!receiving(c)){if(f.isAutoInitEnabled())f.setAutoInitEnabled(false);p.edit().remove("token").remove("pending").remove("file").remove("published").remove("account").putString("status","non autorisé").apply();return;}
  if(!f.isAutoInitEnabled())f.setAutoInitEnabled(true);long now=System.currentTimeMillis();String account=RemoteUpdate.account(c);boolean changed=!account.equals(p.getString("account",""));if(changed)p.edit().remove("token").remove("pending").remove("file").remove("published").putString("account",account).remove("last_attempt").commit();
  long previous=p.getLong("last_attempt",0);String token=p.getString("token","");long interval=token.isEmpty()?120000L:21600000L;if(now>=previous&&now-previous<interval)return;p.edit().putLong("last_attempt",now).putString("status","enregistrement en cours").apply();
  f.getToken().addOnSuccessListener(t->{if(account.equals(RemoteUpdate.account(c)))recordToken(c,t);}).addOnFailureListener(e->{if(account.equals(RemoteUpdate.account(c))&&allowed(c))p.edit().putString("status","enregistrement différé · Drive disponible").apply();});
 }catch(RuntimeException e){prefs(c).edit().putString("status","indisponible · Drive disponible").apply();}finally{REFRESHING.set(false);}});}
 static synchronized void recordToken(Context c,String token){if(!receiving(c)||token==null||!token.matches("[A-Za-z0-9_:.\\-]{16,512}"))return;SharedPreferences p=prefs(c);String account=RemoteUpdate.account(c);if(account.equals(p.getString("account",""))&&token.equals(p.getString("token",""))&&p.getBoolean("published",false)){p.edit().putString("status","enregistré · test en attente").apply();return;}
  if(!account.equals(p.getString("account",""))||!token.equals(p.getString("token","")))p.edit().putString("account",account).putString("token",token).remove("pending").remove("file").putBoolean("published",false).putString("status","enregistrement prêt à sauvegarder").commit();
  if(allowed(c))try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
 }
 /** Called only by the authenticated private-Drive status job. No token is written in plain text to Drive. */
 static void publish(Context c,String account,DriveAck.Writer api)throws Exception{
  if(!allowed(c)||!account.equals(RemoteUpdate.account(c)))return;SharedPreferences p=prefs(c);String token=p.getString("token","");if(token.isEmpty()||!account.equals(p.getString("account",""))||p.getBoolean("published",false))return;
  String registration=p.getString("pending","");if(registration.isEmpty()){long code=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();JSONObject sealed=PushTokenSeal.seal(publicKey(c,R.raw.atelier_push_token),token,device(c),code).put("registration",UUID.randomUUID().toString()).put("created",System.currentTimeMillis()/1000);registration=sealed.toString();synchronized(PushRelay.class){if(!token.equals(p.getString("token",""))||!account.equals(p.getString("account","")))return;if(!p.edit().putString("pending",registration).commit())throw new IOException();}}
  JSONObject row=new JSONObject(registration);String id=row.getString("registration");if(!DriveStatusTicket.ID.matcher(id).matches())throw new IOException();String file=p.getString("file","");if(file.isEmpty()){file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new IOException();synchronized(PushRelay.class){if(!registration.equals(p.getString("pending","")))return;if(!p.edit().putString("file",file).commit())throw new IOException();}}
  if(!allowed(c)||!account.equals(RemoteUpdate.account(c)))return;DriveRelease.publish(api,file,"FCM-REG-"+id+".json",registration.getBytes(StandardCharsets.UTF_8));synchronized(PushRelay.class){if(registration.equals(p.getString("pending",""))&&account.equals(p.getString("account","")))p.edit().putBoolean("published",true).putString("status","enregistré · test en attente").commit();}
 }
}
