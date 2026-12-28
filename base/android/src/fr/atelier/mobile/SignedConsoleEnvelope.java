package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.util.*;
import java.util.regex.Matcher;
/** Same device-bound command signature and expiration as FCM; only a verified browser update can fall back. */
final class SignedConsoleEnvelope {
 static final int MAX=4096;
 static final class Verified { final RemoteConsoleTicket ticket; final byte[] raw; Verified(RemoteConsoleTicket t,byte[] r){ticket=t;raw=r;} }
 static RemoteConsoleTicket verify(byte[] bytes,PublicKey key,String device,String id,long now){return checked(bytes,key,device,id,now).ticket;}
 static Verified checked(byte[] bytes,PublicKey key,String device,String id,long now){
   if(bytes==null||bytes.length<1||bytes.length>MAX)throw new IllegalArgumentException("Enveloppe refusée");
   String json=new String(bytes,StandardCharsets.US_ASCII).trim();
   if(!json.startsWith("{")||!json.endsWith("}")||json.matches("(?s).*[^ -~\\t\\r\\n].*"))throw new IllegalArgumentException();
   Map<String,String> p=new HashMap<>();
   for(String part:json.substring(1,json.length()-1).split(",",-1)){
     Matcher m=RemoteCatalogueTicket.FIELD.matcher(part.trim());
     if(!m.matches()||!m.group(2).startsWith("\"")||p.put(m.group(1),m.group(2).substring(1,m.group(2).length()-1))!=null)throw new IllegalArgumentException();
   }
   if(p.size()!=4||!device.equals(p.get("device"))||!id.equals(p.get("id"))||!p.containsKey("payload")||!p.containsKey("sig"))throw new IllegalArgumentException();
   byte[] raw=SignedPush.verifyRaw(key,device,p.get("payload"),p.get("sig"));
   RemoteConsoleTicket t=RemoteConsoleTicket.parse(raw,id,now);if(t.expires-t.issued>120)throw new IllegalArgumentException();
   if(!"phone-update-browser".equals(t.action))throw new IllegalArgumentException("Action hors périmètre");
   return new Verified(t,raw);
 }
 private SignedConsoleEnvelope(){}
}
