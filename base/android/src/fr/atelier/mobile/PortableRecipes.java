package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.*;
/** Signed recipe metadata persisted by account; importing never enables a project or imports a key. */
final class PortableRecipes {
 private static Context app;
 private static String cachedAccount="";
 private static Map<String,PortableRecipe> cached=Collections.emptyMap();
 static synchronized void init(Context c){app=c.getApplicationContext();cachedAccount="";cached=Collections.emptyMap();}
 private static String account(){return app==null?"":RemoteUpdate.account(app);}
 private static SharedPreferences prefs(){return app.getSharedPreferences("portable_recipes_v1",Context.MODE_PRIVATE);}
 private static String scope(String account){try{return "recipe:"+DriveMailbox.sha256(account.getBytes(java.nio.charset.StandardCharsets.UTF_8))+":";}catch(Exception invalid){throw new IllegalArgumentException();}}
 static synchronized List<PortableRecipe> imported(){
  String a=account();if(a.isEmpty())return Collections.emptyList();
  if(!a.equals(cachedAccount)){
   Map<String,PortableRecipe> next=new LinkedHashMap<>();
   String prefix=scope(a);
   for(Map.Entry<String,?> entry:prefs().getAll().entrySet())if(entry.getKey().startsWith(prefix)&&entry.getValue() instanceof String&&next.size()<16)try{
    JSONObject o=new JSONObject((String)entry.getValue());
    PortableRecipe r=PortableRecipe.verify(PushRelay.commandKey(app),o.getString("id"),PushRelay.device(app),o.getString("payload"),o.getString("sig"),System.currentTimeMillis()/1000,false);
    if(entry.getKey().equals(prefix+r.project))next.put(r.project,r);
   }catch(Exception invalid){}
   cached=Collections.unmodifiableMap(next);cachedAccount=a;
  }
  return new ArrayList<>(cached.values());
 }
 static PortableRecipe get(String p){PortableRecipe seed=PortableRecipe.callProtect();if(seed.project.equals(p))return seed;for(PortableRecipe r:imported())if(r.project.equals(p))return r;return null;}
 static boolean selected(String p){return get(p)!=null;}
 static synchronized void add(Context c,PortableRecipe r,String id,String payload,String sig)throws Exception{
  if(!DriveProjectCatalog.remoteEnabled(c)||!DriveStatusJob.enabled(c)||!DrivePullJob.settings(c).getBoolean("active",false))throw new SecurityException();
  String a=account();if(a.isEmpty()||!a.equals(RemoteUpdate.account(c)))throw new SecurityException();
  PortableRecipe verified=PortableRecipe.verify(PushRelay.commandKey(c),id,PushRelay.device(c),payload,sig,System.currentTimeMillis()/1000,true);
  if(!r.same(verified))throw new SecurityException();
  PortableRecipe existing=get(r.project);
  if(existing!=null){if(existing.same(r))return;throw new IllegalArgumentException("Recette existante protégée");}
  if(DriveProjectCatalog.ready(r.project)||KnownKeyPolicy.requiresRecipe(r.project)||"hey-chat".equals(r.project)||"heychat".equals(r.project)||imported().size()>=16)throw new IllegalArgumentException("Projet réservé ou limite atteinte");
  if(Arrays.asList("fr.atelier.mobile","fr.mybabyphone.app","fr.mymirror.app","fr.myauto.app","fr.meteo.app","fr.opelplus","fr.chrometv.raccourci","fr.chatgpttv.browser").contains(r.pkg))throw new IllegalArgumentException("Paquet réservé");
  List<PortableRecipe> others=imported();others.add(PortableRecipe.callProtect());
  for(PortableRecipe o:others)if(o.pkg.equals(r.pkg)||o.alias.equals(r.alias)||o.cert.equals(r.cert)||o.keyFile.equals(r.keyFile))throw new IllegalArgumentException("Identité déjà attribuée");
  for(KnownKeyPolicy.Spec s:KnownKeyPolicy.SPECS)if(s.alias.equals(r.alias)||s.fingerprint.equals(r.cert)||s.filename.equals(r.keyFile))throw new IllegalArgumentException("Clé réservée");
  // A local draft may be promoted; existing grants never become an imported recipe grant.
  if(!ProjectGrant.cert(c,r.project).isEmpty())throw new IllegalArgumentException("Autorisation existante : révocation locale requise");
  JSONObject stored=new JSONObject().put("id",id).put("payload",payload).put("sig",sig);
  if(!a.equals(account())||!prefs().edit().putString(scope(a)+r.project,stored.toString()).commit())throw new IllegalStateException("Recette non enregistrée");
  cachedAccount="";
 }
}
