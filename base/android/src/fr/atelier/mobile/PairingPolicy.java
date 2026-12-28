package fr.atelier.mobile;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Strong device identity, short authentication string is a visual comparison only. */
final class PairingPolicy{
 static byte[] hash(byte[] b){try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(GeneralSecurityException x){throw new AssertionError(x);}}
 static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
 static String b64(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 static byte[] decode(String s,int max){if(s==null||s.length()>max*2||!s.matches("[A-Za-z0-9_-]+"))throw new IllegalArgumentException();byte[] b=Base64.getUrlDecoder().decode(s);if(b.length>max||!b64(b).equals(s))throw new IllegalArgumentException();return b;}
 static PublicKey publicKey(String s){
  try{byte[] raw=decode(s,256);PublicKey p=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(raw));ECPublicKey e=(ECPublicKey)p;AlgorithmParameters ap=AlgorithmParameters.getInstance("EC");ap.init(new ECGenParameterSpec("secp256r1"));ECParameterSpec wanted=ap.getParameterSpec(ECParameterSpec.class),actual=e.getParams();if(!wanted.getCurve().equals(actual.getCurve())||!wanted.getGenerator().equals(actual.getGenerator())||!wanted.getOrder().equals(actual.getOrder())||wanted.getCofactor()!=actual.getCofactor()||!Arrays.equals(raw,p.getEncoded()))throw new IllegalArgumentException();return p;}catch(Exception ex){throw new IllegalArgumentException("Clé refusée",ex);}
 }
 static String fingerprint(PublicKey p){return hex(hash(p.getEncoded()));}
 static String descriptor(PublicKey p,byte[] nonce){if(nonce==null||nonce.length!=16)throw new IllegalArgumentException();String pub=b64(p.getEncoded());publicKey(pub);return "ATPAIR1."+pub+"."+b64(nonce);}
 static PublicKey parse(String s){if(s==null||s.length()>450)throw new IllegalArgumentException();String[] a=s.split("\\.",-1);if(a.length!=3||!a[0].equals("ATPAIR1")||decode(a[2],16).length!=16)throw new IllegalArgumentException();return publicKey(a[1]);}
 static String code(String local,String remote){
  PublicKey a=parse(local),b=parse(remote);if(fingerprint(a).equals(fingerprint(b)))throw new IllegalArgumentException("Même appareil");String first=local.compareTo(remote)<0?local:remote,second=first.equals(local)?remote:local;
  byte[] h=hash(("atelier-pair-sas-v1\n"+first+"\n"+second).getBytes(StandardCharsets.US_ASCII));
  int x=((h[0]&255)<<24)|((h[1]&255)<<16)|((h[2]&255)<<8)|(h[3]&255);
  return String.format(Locale.ROOT,"%06d",Integer.toUnsignedLong(x)%1000000);
 }
 static String sign(PrivateKey k,byte[] message)throws GeneralSecurityException{Signature s=Signature.getInstance("SHA256withECDSA");s.initSign(k);s.update(message);return b64(s.sign());}
 static boolean verify(PublicKey k,byte[] message,String proof){try{Signature s=Signature.getInstance("SHA256withECDSA");s.initVerify(k);s.update(message);return s.verify(decode(proof,80));}catch(Exception e){return false;}}
}
