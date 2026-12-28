package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
/** Tuya official cloud API HMAC request signing, no credentials bundled. */
final class TuyaSign {
 static String endpoint(String region){
  switch(region){case "west-eu":return "https://openapi-weaz.tuyaeu.com";case "central-eu":return "https://openapi.tuyaeu.com";default:throw new IllegalArgumentException("Centre de données non autorisé");}
 }
 static String sign(String id,String secret,String token,String timestamp,String nonce,String method,String canonicalPath,byte[] body)throws GeneralSecurityException{
  if(id==null||secret==null||id.isEmpty()||secret.isEmpty()||!Set.of("GET","POST").contains(method)||!canonicalPath.startsWith("/v1.0/")||canonicalPath.contains("\n")||canonicalPath.contains("\r")||canonicalPath.contains("#")||!timestamp.matches("[0-9]{13}"))throw new IllegalArgumentException("Requête Tuya non valide");
  String data=id+token+timestamp+nonce+method+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(body))+"\n\n"+canonicalPath;
  Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
  return hex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
 }
 private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
 private TuyaSign(){}
}
