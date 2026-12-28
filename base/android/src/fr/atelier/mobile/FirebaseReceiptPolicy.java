package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
/** Scoped return credentials are signed separately and bound to the exact command bytes. */
final class FirebaseReceiptPolicy {
 static boolean verify(PublicKey key,String device,String id,byte[] raw,String token,String proof){
  if(key==null||!uuid(device)||!uuid(id)||raw==null||raw.length>1024||token==null||token.length()>2300||!token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")||proof==null||proof.length()>800)return false;
  try{Signature s=Signature.getInstance("SHA256withRSA");s.initVerify(key);s.update(message(device,id,raw,token));return s.verify(Base64.getUrlDecoder().decode(proof));}catch(Exception e){return false;}
 }
 static byte[] message(String device,String id,byte[] raw,String token)throws GeneralSecurityException{
  byte[] digest=MessageDigest.getInstance("SHA-256").digest(raw);StringBuilder h=new StringBuilder();for(byte b:digest)h.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
  return ("atelier-firebase-receipt-v1\n"+device+"\n"+id+"\n"+h+"\n"+token).getBytes(StandardCharsets.US_ASCII);
 }
 static boolean uuid(String value){return value!=null&&value.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");}
 private FirebaseReceiptPolicy(){}
}
