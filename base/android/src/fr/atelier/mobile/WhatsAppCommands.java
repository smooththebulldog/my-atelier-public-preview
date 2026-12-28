package fr.atelier.mobile;
import android.app.*;import android.content.*;import android.net.Uri;import android.os.*;import org.json.JSONObject;
/** Opt-in navigation and draft preparation only. A background command posts a local notification; never starts an Activity remotely. */
final class WhatsAppCommands {
 private static final String CHANNEL="atelier_whatsapp_navigation";private static final int NOTICE=31071;
 private static String draftId="",draftText=""; // only memory; never in notification, Drive, or persistent preferences
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("whatsapp_navigation_v1",0);}
 static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
 static boolean draftEnabled(Context c){return prefs(c).getBoolean("draft_enabled",false);}
 static synchronized void enableDraft(Context c,boolean on){prefs(c).edit().putBoolean("draft_enabled",on).putLong("draft_enabled_at",System.currentTimeMillis()/1000).commit();if(!on&&prefs(c).getBoolean("pending_draft",false))clear(c,"refused");}
 static synchronized void enable(Context c,boolean on){draftId="";draftText="";prefs(c).edit().putBoolean("enabled",on).putLong("enabled_at",System.currentTimeMillis()/1000).remove("number").remove("pending_draft").remove("pending_id").remove("pending_account").remove("expires").putString("state",on?"idle":"disabled").commit();cancel(c);}
 private static void cancel(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm!=null)nm.cancel(NOTICE);}
 private static void clear(Context c,String status){draftId="";draftText="";prefs(c).edit().remove("number").remove("pending_draft").remove("pending_id").remove("pending_account").remove("expires").putString("state",status).apply();cancel(c);}
 private static void expire(Context c){if(prefs(c).contains("pending_id")&&prefs(c).getLong("expires",0)<=System.currentTimeMillis()/1000)clear(c,"expired");}
 static synchronized void receive(Context c,byte[] raw,String id){
  if(!enabled(c)||!PushRelay.allowed(c))return;long now=System.currentTimeMillis()/1000;WhatsAppTicket t;try{t=WhatsAppTicket.parse(raw,id,now);}catch(IllegalArgumentException ex){return;}
  SharedPreferences p=prefs(c);expire(c);boolean draft=!t.text.isEmpty();if(draft&&(!draftEnabled(c)||t.issued<p.getLong("draft_enabled_at",0)))return;if(t.issued<p.getLong("enabled_at",0)||p.contains("seen:"+id)||p.contains("pending_id"))return;
  SharedPreferences.Editor e=p.edit();for(String old:p.getAll().keySet())if(old.startsWith("seen:")&&p.getLong(old,0)<=now)e.remove(old);
  if(!e.putLong("seen:"+id,t.expires).putString("pending_id",id).putString("pending_account",RemoteUpdate.account(c)).putString("number",t.number).putBoolean("pending_draft",draft).putLong("expires",t.expires).putString("last_id",id).putString("state","pending").commit())return;
  if(draft){draftId=id;draftText=t.text;}
  if(!MainActivity.isUpdateVisible())try{NotificationManager manager=c.getSystemService(NotificationManager.class);if(manager!=null&&manager.areNotificationsEnabled()){
    NotificationChannel channel=new NotificationChannel(CHANNEL,"Ouvrir WhatsApp",NotificationManager.IMPORTANCE_DEFAULT);channel.setSound(null,null);channel.enableVibration(false);channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);manager.createNotificationChannel(channel);
    PendingIntent open=PendingIntent.getActivity(c,NOTICE,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    manager.notify(NOTICE,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_send).setContentTitle("My Atelier · WhatsApp").setContentText(draft?"Préparer le brouillon demandé":"Ouvrir la conversation demandée").setContentIntent(open).setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true).setTimeoutAfter(Math.max(1000,(t.expires-now)*1000)).build());
  }}catch(RuntimeException ignored){}
  PushWake.prefs(c).edit().putString(PushWake.SIGNAL,id).apply();new Handler(Looper.getMainLooper()).postDelayed(()->{synchronized(WhatsAppCommands.class){expire(c);}},Math.max(1000,(t.expires-now)*1000));
 }
 static synchronized boolean open(Activity a){
  expire(a);SharedPreferences p=prefs(a);if(!p.contains("pending_id"))return false;
  if(!enabled(a)||!PushRelay.allowed(a)||!RemoteUpdate.account(a).equals(p.getString("pending_account",""))){clear(a,"refused");return false;}
  KeyguardManager k=a.getSystemService(KeyguardManager.class);if(!MainActivity.isUpdateVisible()||!a.hasWindowFocus()||k==null||k.isKeyguardLocked())return false;
  String n=p.getString("number","");if(!WhatsAppTicket.NUMBER.matcher(n).matches()){clear(a,"refused");return false;}
  boolean draft=p.getBoolean("pending_draft",false);String text="";if(draft){if(!draftEnabled(a)){clear(a,"refused");return false;}if(!draftId.equals(p.getString("pending_id",""))||draftText.isEmpty()){clear(a,"draft_lost");return false;}text=draftText;}
  clear(a,"opening");try{Uri uri=Uri.parse("https://wa.me/"+n);if(draft)uri=uri.buildUpon().appendQueryParameter("text",text).build();Intent i=new Intent(Intent.ACTION_VIEW,uri).setPackage("com.whatsapp");if(i.resolveActivity(a.getPackageManager())==null){clear(a,"unavailable");return false;}a.startActivity(i);clear(a,draft?"draft_requested_unconfirmed":"chat_requested_unconfirmed");try{DriveStatusJob.now(a);}catch(RuntimeException ignored){}return true;}catch(RuntimeException failure){clear(a,"unavailable");return false;}
 }
 static synchronized JSONObject snapshot(Context c)throws Exception{expire(c);return new JSONObject().put("enabled",enabled(c)).put("draft_allowed",draftEnabled(c)).put("state",prefs(c).getString("state","idle")).put("last_id",prefs(c).getString("last_id",""));}
 private WhatsAppCommands(){}
}
