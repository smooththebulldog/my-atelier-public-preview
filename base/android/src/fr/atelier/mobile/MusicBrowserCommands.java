package fr.atelier.mobile;
import android.content.*;import android.content.pm.*;import android.media.browse.MediaBrowser;import android.media.session.*;import android.os.*;import android.service.media.MediaBrowserService;import java.util.*;
/** Only connect as My Atelier to a service explicitly exported by the target app.
 * A refusing service is terminal. No identity spoofing, new permissions, metadata,
 * notification access, browsing, audio focus, global media buttons, or routing changes. */
final class MusicBrowserCommands {
 static final String GRANT="music_browser_control";
 static void request(Context c,RemoteConsoleTicket ticket){
  Context app=c.getApplicationContext();
  PhoneCommands.record(app,ticket.id,ticket.action,"music_browser_connecting");
  new Handler(Looper.getMainLooper()).post(()->new Attempt(app,ticket).start());
 }
 private static final class Attempt extends MediaBrowser.ConnectionCallback{
  final Context c;final RemoteConsoleTicket t;final Handler handler=new Handler(Looper.getMainLooper());final String account;MediaBrowser browser;boolean done;
  Attempt(Context context,RemoteConsoleTicket ticket){c=context;t=ticket;account=RemoteUpdate.account(c);}
  boolean current(){return !done&&PushRelay.allowed(c)&&PhoneCommands.enabled(c,GRANT)&&PhoneCommands.enabled(c,"launch_youtube_music")&&t.issued>=PhoneCommands.prefs(c).getLong("since_"+GRANT,0)&&t.issued>=PhoneCommands.prefs(c).getLong("since_launch_youtube_music",0)&&!account.isEmpty()&&account.equals(RemoteUpdate.account(c))&&System.currentTimeMillis()/1000<t.expires&&t.id.equals(PhoneCommands.prefs(c).getString("last_id",""));}
  void finish(String state){
   if(done)return;boolean latest=t.id.equals(PhoneCommands.prefs(c).getString("last_id",""));done=true;
   if(browser!=null)try{browser.disconnect();}catch(RuntimeException ignored){}
   if(latest){PhoneCommands.record(c,t.id,t.action,state);try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}}
  }
  void start(){
   if(!current()){finish("music_browser_permission_or_context_required");return;}
   try{
    PackageManager pm=c.getPackageManager();
    List<ComponentName> targets=new ArrayList<>();
    Intent query=new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(MusicBrowserPolicy.PACKAGE);
    for(ResolveInfo info:pm.queryIntentServices(query,0)){
     ServiceInfo s=info.serviceInfo;if(s==null||!s.enabled)continue;
     boolean permitted=s.permission==null||s.permission.isEmpty()||c.checkSelfPermission(s.permission)==PackageManager.PERMISSION_GRANTED;
     if(MusicBrowserPolicy.target(s.packageName,s.exported,permitted)){ComponentName n=new ComponentName(s.packageName,s.name);if(!targets.contains(n))targets.add(n);}
    }
    if(targets.size()!=1){finish(targets.isEmpty()?"music_browser_unavailable":"music_browser_ambiguous");return;}
    browser=new MediaBrowser(c,targets.get(0),this,null);handler.postDelayed(()->finish("music_browser_timeout"),10000);browser.connect();
   }catch(RuntimeException refused){finish("music_browser_refused");}
  }
  @Override public void onConnected(){
   if(!current()){finish("music_browser_context_lost");return;}
   try{
    MediaController controller=new MediaController(c,browser.getSessionToken());
    if(!MusicBrowserPolicy.PACKAGE.equals(controller.getPackageName())){finish("music_browser_wrong_session");return;}
    PlaybackState before=controller.getPlaybackState();if(before==null||!MusicBrowserPolicy.action(t.action,before.getActions())){finish("music_browser_action_unsupported");return;}
    if(MusicBrowserPolicy.confirmed(t.action,before.getState())){finish("phone-music-browser-pause".equals(t.action)?"music_paused":"music_playing");return;}
    MediaController.TransportControls controls=controller.getTransportControls();
    switch(t.action){case "phone-music-browser-play":controls.play();break;case "phone-music-browser-pause":controls.pause();break;case "phone-music-browser-search":if(t.query==null||t.query.trim().isEmpty()){finish("music_browser_action_unsupported");return;}controls.playFromSearch(t.query,null);break;default:finish("music_browser_action_unsupported");return;}
    handler.postDelayed(()->{if(!current()){finish("music_requested_unconfirmed");return;}try{PlaybackState after=controller.getPlaybackState();String state=after!=null&&MusicBrowserPolicy.confirmed(t.action,after.getState())?("phone-music-browser-pause".equals(t.action)?"music_paused":"music_playing"):"music_requested_unconfirmed";finish(state);}catch(RuntimeException failed){finish("music_requested_unconfirmed");}},1800);
   }catch(RuntimeException refused){finish("music_browser_refused");}
  }
  @Override public void onConnectionFailed(){finish("music_browser_refused");}
  @Override public void onConnectionSuspended(){finish("music_browser_disconnected");}
 }
 private MusicBrowserCommands(){}
}
