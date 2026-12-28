package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
/** Import data-only, device-bound signed recipes through the existing private Drive relay. */
final class RecipeRelay {
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("recipe_relay_v1",0);}
 private static boolean allowed(Context c,String account){return !Thread.currentThread().isInterrupted()&&!account.isEmpty()&&account.equals(RemoteUpdate.account(c))&&DriveStatusJob.enabled(c)&&DriveProjectCatalog.remoteEnabled(c)&&DrivePullJob.settings(c).getBoolean("active",false);}
 static void process(Context c,String account,DriveAck.Writer api)throws Exception{
  if(!allowed(c,account))return;
  DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
  String scope="receipt:"+DriveMailbox.sha256(account.getBytes(StandardCharsets.UTF_8))+":";
  int count=0;
  for(DriveInbox.TicketRef ref:DriveInbox.discoverRecipe(api,DriveTicket.FOLDER)){
   if(!allowed(c,account)||count>=2)return;
   String key=scope+ref.ticket;String previous=prefs(c).getString(key,"");
   if(!previous.isEmpty()&&new JSONObject(previous).optBoolean("done"))continue;
   try{
    byte[] bytes=DriveMailbox.readRecipeTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
    String hash=DriveMailbox.sha256(bytes);JSONObject envelope=new JSONObject(new String(bytes,StandardCharsets.US_ASCII));
    if(envelope.length()!=4||!ref.ticket.equals(envelope.getString("id"))||!PushRelay.device(c).equals(envelope.getString("device")))continue;
    String payload=envelope.getString("payload"),sig=envelope.getString("sig");
    PortableRecipe r=PortableRecipe.verify(PushRelay.commandKey(c),ref.ticket,PushRelay.device(c),payload,sig,System.currentTimeMillis()/1000,true);
    JSONObject record;
    if(previous.isEmpty()){
     if(!allowed(c,account))return;
     String file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new IllegalArgumentException();
     // Reserve the receipt before import; retries reuse the same result file and signed ticket.
     record=new JSONObject().put("request_sha",hash).put("file",file).put("done",false);
     if(!prefs(c).edit().putString(key,record.toString()).commit())throw new IllegalStateException();
    }else{record=new JSONObject(previous);if(!hash.equals(record.optString("request_sha")))continue;}
    if(!record.has("report")){
     if(!allowed(c,account))return;
     String state="imported",reason="local_project_authorization_required";
     try{PortableRecipes.add(c,r,ref.ticket,payload,sig);}catch(IllegalArgumentException|SecurityException refused){state="refused";reason="project_or_identity_protected";}
     JSONObject report=new JSONObject().put("schema",1).put("id",ref.ticket).put("project",r.project).put("state",state).put("reason",reason).put("grant_created",false).put("template","java-native-v1").put("observed_at",System.currentTimeMillis()/1000);
     record.put("report",report.toString());if(!prefs(c).edit().putString(key,record.toString()).commit())throw new IllegalStateException();
    }
    if(!allowed(c,account))return;
    DriveRelease.publish(api,record.getString("file"),"RECIPE-RESULT-"+ref.ticket+".json",record.getString("report").getBytes(StandardCharsets.UTF_8));
    record.put("done",true);prefs(c).edit().putString(key,record.toString()).commit();count++;
   }catch(IllegalArgumentException invalid){}catch(org.json.JSONException invalid){}catch(DriveMailbox.Blocked denied){if(!java.util.Arrays.asList("fichier_non_autorise","metadonnees_invalides","empreinte_differente","reponse_trop_volumineuse").contains(denied.code))throw denied;}
  }
 }
}
