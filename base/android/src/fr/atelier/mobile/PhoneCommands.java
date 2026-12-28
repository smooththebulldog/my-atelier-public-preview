package fr.atelier.mobile;
import android.app.Activity;import android.app.AlertDialog;import android.content.*;import android.os.*;import android.media.*;import android.net.*;import android.provider.Settings;import android.content.pm.PackageManager;import org.json.*;import java.util.*;
/** Small opt-in phone controls. Never requests audio focus, changes mode, hangs up, or changes Bluetooth pairing. */
final class PhoneCommands {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("phone_controls_v1",0);}
 static boolean enabled(Context c,String key){return prefs(c).getBoolean(key,false);}
 static void enable(Context c,String key,boolean yes){prefs(c).edit().putBoolean(key,yes).putLong("since_"+key,System.currentTimeMillis()/1000).commit();if(!yes&&"audio".equals(key)&&Build.VERSION.SDK_INT>=31)try{c.getSystemService(AudioManager.class).clearCommunicationDevice();}catch(RuntimeException ignored){}}
 static void record(Context c,String id,String action,String status){prefs(c).edit().putString("last_id",id).putString("last_action",action).putString("last_state",status).putLong("last_at",System.currentTimeMillis()).apply();ActivityConsole.command(c,action,status,"local");}
 static String audioRoute(Context c){
  if(!enabled(c,"audio"))return "permission_local_required";
  if(Build.VERSION.SDK_INT<31||c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)return "bluetooth_permission_required";
  AudioManager am=c.getSystemService(AudioManager.class);if(am==null||am.getMode()!=AudioManager.MODE_IN_COMMUNICATION)return "no_compatible_communication";
  List<AudioDeviceInfo> d=am.getAvailableCommunicationDevices();String[] n=new String[d.size()];int[] t=new int[d.size()];for(int i=0;i<d.size();i++){n[i]=String.valueOf(d.get(i).getProductName());t[i]=d.get(i).getType();}
  int i=PhonePolicy.choose(n,t);if(i<0)return "no_eligible_output";AudioDeviceInfo target=d.get(i);
  if(!am.setCommunicationDevice(target))return "android_refused";
  AudioDeviceInfo actual=am.getCommunicationDevice();return actual!=null&&actual.getId()==target.getId()?(PhonePolicy.sony(n[i],t[i])?"sony_selected":"phone_speaker_selected"):"requested_unconfirmed";
 }
 static String mediaVolume(Context c,String action){if(!enabled(c,"volume"))return "permission_local_required";AudioManager am=c.getSystemService(AudioManager.class);if(am==null||am.isVolumeFixed())return "android_refused";am.adjustStreamVolume(AudioManager.STREAM_MUSIC,"phone-media-up".equals(action)?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,0);return "media_volume_adjusted";}
 /** Bound auth and replay protection before any system action, including locked-screen audio/volume. */
 static synchronized void receive(Context c,RemoteConsoleTicket ticket){
  if(!PushRelay.allowed(c)||!PhonePolicy.background(ticket.action))return;long now=System.currentTimeMillis()/1000;
  SharedPreferences p=prefs(c);String account=RemoteUpdate.account(c),key="seen:"+ticket.id;int count=0;SharedPreferences.Editor clean=p.edit();for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith("seen:")&&entry.getValue() instanceof Long){if((Long)entry.getValue()<now-3600)clean.remove(entry.getKey());else count++;}if(!clean.commit()||p.contains(key)||count>=64||now>=ticket.expires||account.isEmpty()||!p.edit().putLong(key,ticket.expires).commit())return;
  if(MusicBrowserPolicy.command(ticket.action)){MusicBrowserCommands.request(c,ticket);return;}
  String result;try{result="phone-route-sony".equals(ticket.action)?audioRoute(c):mediaVolume(c,ticket.action);}catch(RuntimeException e){result="android_refused";}record(c,ticket.id,ticket.action,result);try{FirebaseReceipt.finalAsync(c,ticket.id,new JSONObject().put("id",ticket.id).put("action",ticket.action).put("state",result).put("observed_at_ms",System.currentTimeMillis()));}catch(JSONException ignored){}try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
 }
 static boolean display(Activity a,String action,String query,String requestId,long expiry){if(!PhonePolicy.allowed(action)||PhonePolicy.background(action))return false;
  if("phone-open-whatsapp".equals(action)){
    if(!enabled(a,"launch_whatsapp")){record(a,requestId,action,"launch_permission_required");return false;}
    try{
     Intent i=a.getPackageManager().getLaunchIntentForPackage("com.whatsapp");
     if(i==null){record(a,requestId,action,"whatsapp_unavailable");return false;}
     a.startActivity(i);
     record(a,requestId,action,"launch_requested_unconfirmed");return true;
    }catch(RuntimeException refused){record(a,requestId,action,"android_refused");return false;}
  }
  if("phone-update-browser".equals(action)){
    if(!enabled(a,"browser_update")||!RemoteUpdate.enabled(a)||query==null)return false;
    String[] vals=query.split("\\|",3);if(vals.length!=3||!vals[0].matches("[1-9][0-9]{0,8}")||!vals[1].matches("[a-f0-9]{64}")||!vals[2].matches("[A-Za-z0-9_-]{10,100}"))return false;
    final long code=Long.parseLong(vals[0]);try{if(code<=RemoteUpdate.current(a)||!RemoteUpdate.idle(a))return false;}catch(Exception invalid){return false;}
    final String account=RemoteUpdate.account(a);
    record(a,requestId,action,"metadata_check_requested");
    new Thread(()->{try{long n=System.currentTimeMillis()/1000;String id=requestId;String raw=new JSONObject().put("schema",1).put("id",id).put("action","update").put("issued",n).put("expires",expiry).put("code",code).put("sha256",vals[1]).toString();RemoteUpdateTicket ticket=RemoteUpdateTicket.parse(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8),id,n,RemoteUpdate.current(a));JSONObject verified=AtelierUpdate.exact(VaultSync.api(a),ticket);if(!vals[2].equals(verified.getString("id")))throw new IllegalArgumentException();a.runOnUiThread(()->{try{if(!requestId.equals(prefs(a).getString("last_id","")))return;android.app.KeyguardManager lock=a.getSystemService(android.app.KeyguardManager.class);if(lock==null||lock.isKeyguardLocked()||!MainActivity.isUpdateVisible()||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus()||!enabled(a,"browser_update")||!RemoteUpdate.enabled(a)||code<=RemoteUpdate.current(a)||!RemoteUpdate.idle(a)||!PushRelay.allowed(a)||!account.equals(RemoteUpdate.account(a))||System.currentTimeMillis()/1000>=expiry){record(a,requestId,action,"link_context_lost");return;}Uri url=new Uri.Builder().scheme("https").authority("drive.google.com").appendPath("uc").appendQueryParameter("export","download").appendQueryParameter("id",vals[2]).build();a.startActivity(new Intent(Intent.ACTION_VIEW,url));record(a,requestId,action,"browser_requested_unconfirmed");}catch(Exception refused){record(a,requestId,action,"browser_refused");}try{DriveStatusJob.now(a);}catch(RuntimeException ignored){}});}catch(Exception refused){if(!requestId.equals(prefs(a).getString("last_id","")))return;record(a,requestId,action,"link_verification_refused");try{DriveStatusJob.now(a);}catch(RuntimeException ignored){}}},"verified-update-link").start();return true;
  }
  try{String fixed=PhonePolicy.openPackage(action);if(!fixed.isEmpty()){
    if(!enabled(a,PhonePolicy.grant(action)))return false;
    Intent launch=a.getPackageManager().getLaunchIntentForPackage(fixed);if(launch==null)return false;
    if("phone-cast-salon".equals(action)){
      if(!enabled(a,"launch_youtube_music"))return false;
      ConnectivityManager cm=a.getSystemService(ConnectivityManager.class);Network net=cm==null?null:cm.getActiveNetwork();NetworkCapabilities cap=net==null?null:cm.getNetworkCapabilities(net);
      if(cap==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return false;
      new AlertDialog.Builder(a).setTitle("Diffuser sur Enceinte Salon").setMessage("Dans YouTube Music, touche l’icône Cast et sélectionne Enceinte Salon. La lecture et la sélection de l’enceinte restent sous ton contrôle.").setPositiveButton("Choisir dans YouTube Music",(dialog,which)->{if(enabled(a,"cast_salon")&&enabled(a,"launch_youtube_music"))try{a.startActivity(launch);}catch(RuntimeException unavailable){android.widget.Toast.makeText(a,"YouTube Music indisponible",android.widget.Toast.LENGTH_SHORT).show();}}).setNegativeButton("Annuler",null).show();
      return true; // guide visible; no Cast session or playback claimed
    }
    if("phone-waze-search".equals(action)){
      if(query==null||query.trim().isEmpty())return false;
      Uri destination=new Uri.Builder().scheme("https").authority("waze.com").appendPath("ul").appendQueryParameter("q",query).build();
      Intent search=new Intent(Intent.ACTION_VIEW,destination).setPackage(fixed);if(search.resolveActivity(a.getPackageManager())==null)return false;
      a.startActivity(search);return true; // Waze shows results; never chooses an ambiguous first result
    }
    if("phone-open-youtube-music".equals(action)||"phone-music-search".equals(action)||"phone-music-background".equals(action)||"phone-music-background-search".equals(action)){
      boolean search="phone-music-search".equals(action)||"phone-music-background-search".equals(action);if(search&&(query==null||query.trim().isEmpty()))return false;
      AudioManager manager=a.getSystemService(AudioManager.class);boolean protect=action.startsWith("phone-music-background")||manager==null||manager.getMode()!=AudioManager.MODE_NORMAL;
      ConnectivityManager cm=a.getSystemService(ConnectivityManager.class);Network net=cm==null?null:cm.getActiveNetwork();NetworkCapabilities cap=net==null?null:cm.getNetworkCapabilities(net);boolean wifi=cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
      boolean bt=false;if(manager!=null)for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){int type=d.getType();if(type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP||type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||type==AudioDeviceInfo.TYPE_BLE_HEADSET||type==AudioDeviceInfo.TYPE_BLE_SPEAKER)bt=true;}
      String plan=MusicRoutePolicy.plan(protect,wifi&&enabled(a,"cast_salon"),bt);
      if(!"play_request".equals(plan)){
        String guidance="cast_guide".equals(plan)?"Si Enceinte Salon est disponible, sélectionne-la dans Cast de YouTube Music. La présence de l’enceinte n’est pas encore vérifiée.":"bluetooth_guide".equals(plan)?"Une sortie Bluetooth est connectée. Conserve la sortie Android déjà choisie (voiture, écouteurs ou enceinte).":"Aucune sortie Bluetooth détectée ; garde l’appel prioritaire.";
        new AlertDialog.Builder(a).setTitle("Conversation prioritaire").setMessage((search?"Recherche : "+query+"\n\n":"")+guidance+"\n\nMy Atelier ne démarre pas la lecture pendant l’appel et ne modifie pas sa sortie. Lecture simultanée à vérifier. Si tu poursuis dans YouTube Music, commence à faible volume.").setPositiveButton("Ouvrir YouTube Music",(dialog,which)->{if(enabled(a,"launch_youtube_music"))try{a.startActivity(launch);}catch(RuntimeException unavailable){android.widget.Toast.makeText(a,"YouTube Music indisponible",android.widget.Toast.LENGTH_SHORT).show();}}).setNegativeButton("Rester dans l’appel",null).show();
        record(a,requestId,action,plan);return true; // guide visible, not playback
      }
      Intent play=new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(fixed).putExtra(android.app.SearchManager.QUERY,search?query:"").putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS,"vnd.android.cursor.item/*");
      if(play.resolveActivity(a.getPackageManager())!=null){a.startActivity(play);record(a,requestId,action,"play_requested_unconfirmed");return true;}
      if(search){Intent find=new Intent(Intent.ACTION_SEARCH).setPackage(fixed).putExtra(android.app.SearchManager.QUERY,query);if(find.resolveActivity(a.getPackageManager())!=null){a.startActivity(find);record(a,requestId,"phone-music-search","search_requested_unconfirmed");return true;}return false;}
      a.startActivity(launch);record(a,requestId,action,"opened_playback_unsupported");return true;
    }
    a.startActivity(launch);return true;
  }
  Intent intent;switch(action){case "phone-settings-bluetooth":if(!enabled(a,"settings"))return false;intent=new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);break;case "phone-settings-internet":if(!enabled(a,"settings"))return false;intent=new Intent(Build.VERSION.SDK_INT>=29?Settings.Panel.ACTION_INTERNET_CONNECTIVITY:Settings.ACTION_WIFI_SETTINGS);break;case "phone-settings-volume":if(!enabled(a,"settings"))return false;intent=new Intent(Build.VERSION.SDK_INT>=29?Settings.Panel.ACTION_VOLUME:Settings.ACTION_SOUND_SETTINGS);break;case "phone-open-selected":case "phone-open-favorite":if(!enabled(a,"launch"))return false;String pkg="phone-open-selected".equals(action)?DriveProjectCatalog.pkg(DriveProjectCatalog.selected(a)):prefs(a).getString("favorite","");if(pkg==null||pkg.isEmpty()||pkg.equals(a.getPackageName()))return false;intent=a.getPackageManager().getLaunchIntentForPackage(pkg);if(intent==null)return false;break;default:return false;}a.startActivity(intent);return true;}catch(RuntimeException unavailable){return false;}}
 static JSONObject snapshot(Context c)throws JSONException{SharedPreferences p=prefs(c);JSONObject j=new JSONObject().put("audio_allowed",enabled(c,"audio")).put("media_volume_allowed",enabled(c,"volume")).put("launch_allowed",enabled(c,"launch")).put("youtube_music_allowed",enabled(c,"launch_youtube_music")).put("music_browser_allowed",enabled(c,MusicBrowserCommands.GRANT)).put("waze_allowed",enabled(c,"launch_waze")).put("whatsapp_launch_allowed",enabled(c,"launch_whatsapp")).put("cast_salon_allowed",enabled(c,"cast_salon")).put("browser_update_allowed",enabled(c,"browser_update")).put("settings_allowed",enabled(c,"settings")).put("last_id",p.getString("last_id","")).put("last_action",p.getString("last_action","")).put("last_state",p.getString("last_state","")).put("last_at_ms",p.getLong("last_at",0));ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);if(cm!=null){Network net=cm.getActiveNetwork();NetworkCapabilities cap=net==null?null:cm.getNetworkCapabilities(net);j.put("network",cap==null?"none":cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"wifi":cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"mobile":"other");}AudioManager am=c.getSystemService(AudioManager.class);if(am!=null&&enabled(c,"volume"))j.put("media_volume",am.getStreamVolume(AudioManager.STREAM_MUSIC)).put("media_volume_max",am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));if(am!=null&&enabled(c,"audio")&&Build.VERSION.SDK_INT>=31&&c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED){boolean sony=false;for(AudioDeviceInfo d:am.getAvailableCommunicationDevices())if(PhonePolicy.sony(String.valueOf(d.getProductName()),d.getType()))sony=true;AudioDeviceInfo d=am.getCommunicationDevice();j.put("sony_available",sony).put("communication_route_type",d==null?-1:d.getType()).put("communication_route_is_sony",d!=null&&PhonePolicy.sony(String.valueOf(d.getProductName()),d.getType()));}return j;}
 private PhoneCommands(){}
}
