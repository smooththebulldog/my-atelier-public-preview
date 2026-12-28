package fr.atelier.mobile;

import android.content.Context;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

/** Run ONLY in the serialized DrivePullJob worker, before its build-ticket intake. */
final class SourceReferenceRelay {
 static void process(Context c,String account,DriveAck.Writer api,DriveQueue queue)throws Exception{
  if(!SourceReferences.enabled(c,account))return;
  SourceReferences.tidy(account,System.currentTimeMillis()/1000);
  int processed=0;
  for(DriveInbox.TicketRef ref:DriveInbox.discoverSourceReference(api,DriveTicket.FOLDER)){
   if(processed>=2||!SourceReferences.enabled(c,account))return;
   try{
    JSONObject previous=SourceReferences.receipt(account,ref.ticket);
    if(previous!=null&&previous.optBoolean("done"))continue;
    byte[] bytes=DriveMailbox.readSourceReferenceTicket(api,DriveTicket.FOLDER,ref.id,ref.ticket);
    String hash=DriveMailbox.sha256(bytes);JSONObject envelope=new JSONObject(new String(bytes,StandardCharsets.US_ASCII));
    if(envelope.length()!=4||!ref.ticket.equals(envelope.getString("id"))||!PushRelay.device(c).equals(envelope.getString("device")))continue;
    String payload=envelope.getString("payload"),sig=envelope.getString("sig");
    SourceReference r=SourceReference.verify(PushRelay.commandKey(c),ref.ticket,PushRelay.device(c),SourceReferences.scope(account),payload,sig,System.currentTimeMillis()/1000,previous==null);
    JSONObject record;
    if(previous!=null){
     if(!hash.equals(previous.optString("request_sha")))continue;
     record=previous;
    }else{
     // Do not change the pinned digest or version while any older ticket for
     // this project is queued, held, running or awaiting publication.
     if(queue.hasPendingSourceConflict(r.project)||!BuildControl.snapshot()[0].isEmpty()||AgpTrial.active())continue;
     String reason="";
     if(!SourceReferences.supported(r.project))reason="recette_non_actualisable";
     else if(!SourceReferences.permitted(c,r))reason="reference_ou_version_en_conflit";
     else{
      try{
       byte[] archive=DriveRelease.referenceSource(api,r.sourceId,r.sha,SourceReferences.archiveLimit(r.project));
       SourceReferences.validateArchive(c,r,archive);
      }catch(DriveMailbox.Blocked denied){
       if(!java.util.Arrays.asList("source_absente","empreinte_differente","reponse_trop_volumineuse","fichier_non_autorise","metadonnees_invalides").contains(denied.code))throw denied;
       reason="source_non_verifiee";
      }catch(IOException invalid){if(Thread.currentThread().isInterrupted())throw new InterruptedException();reason="source_incompatible";}
     }
     if(!SourceReferences.enabled(c,account))return;
     if(queue.hasPendingSourceConflict(r.project)||!BuildControl.snapshot()[0].isEmpty()||AgpTrial.active())continue;
     String file=api.allocate();if(!DriveInbox.FILE.matcher(file).matches())throw new IOException();
     // The new pinned reference and the reserved result share one atomic
     // private preferences commit, so continuation cannot reapply a ticket.
     synchronized(AgpTrial.class){
      if(queue.hasPendingSourceConflict(r.project)||!BuildControl.snapshot()[0].isEmpty()||AgpTrial.active())continue;
      record=SourceReferences.commit(c,account,r,payload,sig,hash,file,reason);
     }
    }
    if(!SourceReferences.enabled(c,account))return;
    DriveRelease.publish(api,record.getString("file"),"SOURCE-REF-RESULT-"+ref.ticket+".json",record.getString("report").getBytes(StandardCharsets.UTF_8));
    SourceReferences.done(c,account,ref.ticket,record);processed++;
   }catch(IllegalArgumentException|org.json.JSONException invalid){}
   catch(DriveMailbox.Blocked denied){if(!java.util.Arrays.asList("fichier_non_autorise","metadonnees_invalides","empreinte_differente","reponse_trop_volumineuse").contains(denied.code))throw denied;}
  }
 }
}
