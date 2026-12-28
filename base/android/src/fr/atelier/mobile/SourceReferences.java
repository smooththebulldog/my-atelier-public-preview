package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Private per-account reference overlay. The original recipe and signing identity remain immutable. */
final class SourceReferences {
 private static Context app;
 static synchronized void init(Context c){app=c.getApplicationContext();}
 private static String account(){return app==null?"":RemoteUpdate.account(app);}
 static String scope(String a)throws Exception{return DriveMailbox.sha256(a.getBytes(StandardCharsets.UTF_8));}
 private static SharedPreferences prefs(){return app.getSharedPreferences("source_references_v1",Context.MODE_PRIVATE);}
 private static String slot(String a,String project)throws Exception{return "reference:"+scope(a)+":"+project;}
 static boolean supported(String p){
  return PortableRecipes.selected(p)||BabyRelease.PROJECT.equals(p)||MeteoRecipe.selected(p)||GptTvRecipe.selected(p)||ChromeRecipe.selected(p)||MirrorRecipe.selected(p)||OpelRecipe.selected(p);
 }
 private static String baseSha(String p){
  if(PortableRecipes.selected(p))return PortableRecipes.get(p).sha;
  if(BabyRelease.PROJECT.equals(p))return OfflineProject.BABY_HASH;
  if(MeteoRecipe.selected(p))return MeteoRecipe.SOURCE;
  if(GptTvRecipe.selected(p))return GptTvRecipe.SOURCE;
  if(ChromeRecipe.selected(p))return ChromeRecipe.SOURCE;
  if(MirrorRecipe.selected(p))return MirrorRecipe.SOURCE;
  if(OpelRecipe.selected(p))return OpelRecipe.RELEASE_SOURCE;
  return "";
 }
 private static long baseFloor(String p){
  if(PortableRecipes.selected(p))return PortableRecipes.get(p).baseCode;
  if(BabyRelease.PROJECT.equals(p))return BabyRelease.CODE;
  if(MeteoRecipe.selected(p))return 10382;
  if(GptTvRecipe.selected(p))return 37;
  if(ChromeRecipe.selected(p))return 5;
  if(MirrorRecipe.selected(p))return 125;
  if(OpelRecipe.selected(p))return OpelRecipe.CODE;
  return 0;
 }
 static synchronized SourceReference get(String p){
  if(!supported(p))return null;
  String a=account();if(a.isEmpty())return null;
  try{
   String stored=prefs().getString(slot(a,p),"");if(stored.isEmpty())return null;
   JSONObject o=new JSONObject(stored);
   SourceReference r=SourceReference.verify(PushRelay.commandKey(app),o.getString("id"),PushRelay.device(app),scope(a),o.getString("payload"),o.getString("sig"),System.currentTimeMillis()/1000,false);
   if(!p.equals(r.project)||!DriveProjectCatalog.pkg(p).equals(r.pkg)||!DriveProjectCatalog.cert(p).equals(r.cert)||r.floor<=baseFloor(p))throw new SecurityException();
   return r;
  }catch(Exception invalid){throw new IllegalStateException("Référence locale refusée",invalid);}
 }
 static String sha(String p){SourceReference r=get(p);return r==null?baseSha(p):r.sha;}
 static long floor(String p){SourceReference r=get(p);return r==null?baseFloor(p):r.floor;}
 static String sourceId(String p,String fallback){SourceReference r=get(p);return r==null?fallback:r.sourceId;}
 static boolean matches(String p,String digest){
  if(!supported(p))return true;
  // Babyphone already accepted compatible validated ZIPs; enforce the overlay only once opted in.
  if(BabyRelease.PROJECT.equals(p)&&get(p)==null)return true;
  return sha(p).equals(digest);
 }
 static PortableRecipe portable(String p){
  PortableRecipe base=PortableRecipes.get(p);if(base==null)throw new IllegalArgumentException();
  SourceReference r=get(p);
  return r==null?base:new PortableRecipe(base.project,base.name,base.pkg,r.sourceId,r.sha,base.cert,base.alias,base.keyFile,base.minSdk,base.targetSdk,base.baseCode);
 }
 static long localMax(Context c,String p){
  long saved=DrivePullJob.settings(c).getLong("last_release_code:"+p,0);
  saved=Math.max(saved,Workshop.state(c).getLong(p+".code",0));
  if(BabyRelease.PROJECT.equals(p))saved=Math.max(saved,c.getSharedPreferences("baby_local",0).getInt("code",0));
  try{saved=Math.max(saved,c.getPackageManager().getPackageInfo(DriveProjectCatalog.pkg(p),0).getLongVersionCode());}
  catch(PackageManager.NameNotFoundException absent){}
  return saved;
 }
 static boolean enabled(Context c,String a){
  return !Thread.currentThread().isInterrupted()&&!a.isEmpty()&&a.equals(account())&&a.equals(RemoteUpdate.account(c))&&DriveProjectCatalog.remoteEnabled(c)&&DriveStatusJob.enabled(c)&&DrivePullJob.settings(c).getBoolean("active",false)&&DrivePullJob.settings(c).getBoolean("ack_consent",false);
 }
 static boolean permitted(Context c,SourceReference r){
  if(!supported(r.project))return false;
  try{DriveProjectCatalog.entry(c,r.project);}catch(Exception unavailable){return false;}
  return ProjectGrant.allowed(c,r.project,r.cert)&&r.authorizes(r.project,DriveProjectCatalog.pkg(r.project),DriveProjectCatalog.cert(r.project),sha(r.project),floor(r.project),localMax(c,r.project));
 }
 static int archiveLimit(String p){return BabyRelease.PROJECT.equals(p)?24*1024*1024:MeteoRecipe.selected(p)?MeteoRecipe.SOURCE_MAX:4*1024*1024;}
 static void validateArchive(Context c,SourceReference r,byte[] archive)throws Exception{
  if(!r.sha.equals(DriveMailbox.sha256(archive))||archive.length<1||archive.length>archiveLimit(r.project))throw new IOException("Sources différentes");
  String p=r.project;
  if(BabyRelease.PROJECT.equals(p)){BabySources.validate(archive,c.getAssets().open("baby-files.txt"));return;}
  if(!supported(p))throw new IOException("Recette non actualisable");
  Path root=Files.createTempDirectory(c.getCacheDir().toPath(),"source-reference-");
  try{
   if(PortableRecipes.selected(p)){
    PortableRecipe b=PortableRecipes.get(p);
    new PortableRecipe(b.project,b.name,b.pkg,r.sourceId,r.sha,b.cert,b.alias,b.keyFile,b.minSdk,b.targetSdk,b.baseCode).extract(archive,root);
   }else if(MeteoRecipe.selected(p))MeteoRecipe.extract(archive,root,r.sha);
   else if(GptTvRecipe.selected(p))GptTvRecipe.extract(archive,root,r.sha);
   else if(ChromeRecipe.selected(p))ChromeRecipe.extract(archive,root,r.sha);
   else if(MirrorRecipe.selected(p))MirrorRecipe.extract(archive,root,r.sha);
   else if(OpelRecipe.selected(p))OpelRecipe.preparePinned(archive,root,n->c.getAssets().open("opel-test/"+n),r.sha);
   else throw new IOException("Recette non actualisable");
  }finally{try(java.util.stream.Stream<Path> walk=Files.walk(root)){for(Path child:walk.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(child);}}
 }
 static synchronized JSONObject receipt(String a,String id)throws Exception{
  String raw=prefs().getString("receipt:"+scope(a)+":"+id,"");return raw.isEmpty()?null:new JSONObject(raw);
 }
 static synchronized JSONObject commit(Context c,String a,SourceReference r,String payload,String sig,String requestSha,String receiptFile,String reason)throws Exception{
  if(!enabled(c,a))throw new InterruptedException();
  JSONObject existing=receipt(a,r.id);if(existing!=null)return existing;
  if(reason.isEmpty()&&!permitted(c,r))reason="reference_ou_version_en_conflit";
  boolean apply=reason.isEmpty();
  JSONObject report=new JSONObject().put("schema",1).put("id",r.id).put("project",r.project).put("state",apply?"applied":"refused").put("reason",reason).put("source_sha256",r.sha).put("previous_sha256",r.previous).put("source_id",r.sourceId).put("version_floor",r.floor).put("observed_at",System.currentTimeMillis()/1000).put("grant_created",false);
  JSONObject record=new JSONObject().put("request_sha",requestSha).put("file",receiptFile).put("expires",r.expires).put("report",report.toString()).put("done",false);
  SharedPreferences.Editor ed=prefs().edit().putString("receipt:"+scope(a)+":"+r.id,record.toString());
  if(apply)ed.putString(slot(a,r.project),new JSONObject().put("id",r.id).put("payload",payload).put("sig",sig).toString());
  if(!enabled(c,a)||!ed.commit())throw new IOException("Référence non enregistrée");
  return record;
 }
 static synchronized void done(Context c,String a,String id,JSONObject receipt)throws Exception{
  if(!enabled(c,a))throw new InterruptedException();
  if(!prefs().edit().putString("receipt:"+scope(a)+":"+id,receipt.put("done",true).toString()).commit())throw new IOException();
 }
 static synchronized void tidy(String a,long now)throws Exception{
  String prefix="receipt:"+scope(a)+":";SharedPreferences.Editor ed=prefs().edit();
  for(Map.Entry<String,?> entry:prefs().getAll().entrySet())if(entry.getKey().startsWith(prefix)&&entry.getValue() instanceof String){
   try{JSONObject record=new JSONObject((String)entry.getValue());if(record.getLong("expires")<now-7*86400L&&record.optBoolean("done"))ed.remove(entry.getKey());}catch(Exception malformed){}
  }
  ed.apply();
 }
}
