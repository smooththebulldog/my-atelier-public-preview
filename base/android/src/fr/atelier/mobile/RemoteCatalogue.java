package fr.atelier.mobile;
import android.content.Context;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.*;
import org.json.*;
/** Display/catalogue administration only, under the same private relay and explicit local toggle. */
final class RemoteCatalogue {
 private static boolean allowed(Context c,String account){return !Thread.currentThread().isInterrupted()&&!account.isEmpty()&&account.equals(RemoteUpdate.account(c))&&DriveStatusJob.enabled(c)&&DriveProjectCatalog.remoteEnabled(c)&&DrivePullJob.settings(c).getBoolean("active",false);}
 static void process(Context c,String account,DriveAck.Writer api)throws Exception{
  if(!allowed(c,account))return;
  DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
  long now=System.currentTimeMillis()/1000;DriveProjectCatalog.tidyRemote(c,now);
  List<Pending> pending=new ArrayList<>();
  for(DriveInbox.TicketRef ref:DriveInbox.discoverCatalogue(api,DriveTicket.FOLDER)){
   if(!allowed(c,account))return;
   String saved=DriveProjectCatalog.remoteReceipt(c,ref.ticket);if(!saved.isEmpty()&&new JSONObject(saved).optBoolean("done"))continue;
   try{byte[] raw=DriveMailbox.readCatalogueTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);RemoteCatalogueTicket t=RemoteCatalogueTicket.parse(raw,ref.ticket,System.currentTimeMillis()/1000);pending.add(new Pending(t,DriveMailbox.sha256(raw)));}
   catch(IllegalArgumentException invalid){}catch(DriveMailbox.Blocked denied){if(!Arrays.asList("fichier_non_autorise","metadonnees_invalides","empreinte_differente","reponse_trop_volumineuse").contains(denied.code))throw denied;}
  }
  pending.sort(Comparator.comparingLong((Pending p)->p.ticket.issued).thenComparing(p->p.ticket.id));
  int count=0;for(Pending entry:pending){
   if(count>=4||!allowed(c,account))return;
   RemoteCatalogueTicket t=entry.ticket;String name="CATALOGUE-RESULT-"+t.id+".json";String saved=DriveProjectCatalog.remoteReceipt(c,t.id);JSONObject record;
   if(saved.isEmpty()){
    String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+name+"'";
    JSONObject response=new JSONObject(new String(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+"&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536),StandardCharsets.UTF_8));
    if(response.getJSONArray("files").length()>0||response.has("nextPageToken"))continue;
    if(!allowed(c,account)||System.currentTimeMillis()/1000>=t.expires)return;
    String file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
    record=DriveProjectCatalog.remoteApply(c,t,entry.sha,file,account);
   }else record=new JSONObject(saved);
   if(!entry.sha.equals(record.optString("request_sha"))||record.optBoolean("done"))continue;
   if(!allowed(c,account)||System.currentTimeMillis()/1000>=t.expires)return;
   DriveRelease.publish(api,record.getString("file"),name,record.getString("report").getBytes(StandardCharsets.UTF_8));
   DriveProjectCatalog.remoteDone(c,t.id,record);count++;
  }
 }
 private static final class Pending{final RemoteCatalogueTicket ticket;final String sha;Pending(RemoteCatalogueTicket t,String s){ticket=t;sha=s;}}
}
