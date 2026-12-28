package fr.atelier.mobile;
import android.content.Context;
import org.json.JSONObject;
import java.util.function.BooleanSupplier;
/** Existing approved device routes, invoked on a worker only by locally armed speech. */
final class VoiceHomeExecutor {
 static String execute(Context context,VoiceHomePolicy.Command command,BooleanSupplier active){
  if(command==null||!active.getAsBoolean())return "Commande annulée.";
  try {
   JSONObject r;
   if("salon".equals(command.provider))r=SalonRemote.execute(context,command.op);
   else r=DomotiqueService.voiceCommand(context,command,active);
   return VoiceHomePolicy.feedback(r.optString("state"),r.optBoolean("observed_effect",false));
  }catch(Exception|LinkageError failure){return "Commande non confirmée.";}
 }
 private VoiceHomeExecutor(){}
}
