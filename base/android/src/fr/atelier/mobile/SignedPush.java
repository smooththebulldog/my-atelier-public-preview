package fr.atelier.mobile;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
/** Proof of direct push authentication, using a distinct command key, never the APK key. */
final class SignedPush {
 static byte[] verifyRaw(PublicKey publicKey,String device,String payload,String signed){
  try{
   if(publicKey==null||device==null||!DriveStatusTicket.ID.matcher(device).matches()||payload==null||signed==null||payload.length()>1400||signed.length()>800)throw new IllegalArgumentException();
   byte[] raw=Base64.getUrlDecoder().decode(payload),sig=Base64.getUrlDecoder().decode(signed);
   Signature v=Signature.getInstance("SHA256withRSA");v.initVerify(publicKey);v.update(("atelier-console-push-v1\n"+device+"\n").getBytes(StandardCharsets.UTF_8));v.update(raw);
   if(!v.verify(sig))throw new IllegalArgumentException();
   return raw;
  }catch(Exception e){throw new IllegalArgumentException("Commande push refusée");}
 }
 static RemoteConsoleTicket verify(PublicKey publicKey,String device,String id,String payload,String signed,long now){
  RemoteConsoleTicket t=RemoteConsoleTicket.parse(verifyRaw(publicKey,device,payload,signed),id,now);if(t.expires-t.issued>120)throw new IllegalArgumentException();return t;
 }
}
