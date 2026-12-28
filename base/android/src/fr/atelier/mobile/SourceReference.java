package fr.atelier.mobile;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** A signed transition of source digest and version floor; no recipe, key or SDK changes. */
final class SourceReference {
 static final int MAX=4096;
 private static final String UUID4="[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}";
 final String id,device,account,project,pkg,cert,previous,sha,sourceId;
 final long issued,expires,floor;
 private SourceReference(String[] p){
  id=p[1];device=p[2];account=p[3];issued=Long.parseLong(p[4]);expires=Long.parseLong(p[5]);
  project=p[6];pkg=p[7];cert=p[8];previous=p[9];sha=p[10];sourceId=p[11];floor=Long.parseLong(p[12]);
 }
 static SourceReference verify(PublicKey key,String id,String device,String account,String payload,String signed,long now,boolean fresh){
  try{
   if(key==null||id==null||device==null||account==null||!id.matches(UUID4)||!device.matches(UUID4)||!account.matches("[0-9a-f]{64}")
       ||payload==null||signed==null||payload.length()>2200||signed.length()>800)throw new IllegalArgumentException();
   byte[] raw=Base64.getUrlDecoder().decode(payload),sig=Base64.getUrlDecoder().decode(signed);
   Signature v=Signature.getInstance("SHA256withRSA");v.initVerify(key);v.update(raw);if(!v.verify(sig))throw new IllegalArgumentException();
   String data=new String(raw,StandardCharsets.US_ASCII);if(!Arrays.equals(data.getBytes(StandardCharsets.US_ASCII),raw)||!data.matches("[ -~\\n]+"))throw new IllegalArgumentException();
   String[] p=data.split("\\n",-1);
   if(p.length!=13||!"atelier-source-reference-v1".equals(p[0])||!id.equals(p[1])||!device.equals(p[2])||!account.equals(p[3])
       ||!p[4].matches("[1-9][0-9]{0,11}")||!p[5].matches("[1-9][0-9]{0,11}")
       ||!p[6].matches("[a-z][a-z0-9-]{0,62}")||!p[7].matches("fr[.][a-z][a-z0-9_]*(?:[.][a-z][a-z0-9_]*){1,5}")||p[7].length()>120
       ||!p[8].matches("[A-F0-9]{64}")||!p[9].matches("[0-9a-f]{64}")||!p[10].matches("[0-9a-f]{64}")||!p[11].matches("[A-Za-z0-9_-]{1,160}")
       ||!p[12].matches("[1-9][0-9]{0,9}"))throw new IllegalArgumentException();
   SourceReference r=new SourceReference(p);
   if(r.expires<=r.issued||r.expires-r.issued>1800||(fresh&&(r.issued>now+60||r.expires<=now))||r.floor>=2100000000L)throw new IllegalArgumentException();
   return r;
  }catch(Exception invalid){throw new IllegalArgumentException("Référence de sources signée refusée");}
 }
 boolean authorizes(String project,String pkg,String cert,String current,long currentFloor,long localMax){
  return this.project.equals(project)&&this.pkg.equals(pkg)&&this.cert.equals(cert)&&previous.equals(current)&&floor>currentFloor&&floor>localMax;
 }
 static long nextFloor(long external,long reserved,long installed){return Math.max(external,Math.max(reserved,installed));}
}
