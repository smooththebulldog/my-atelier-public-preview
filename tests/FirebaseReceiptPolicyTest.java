package fr.atelier.mobile;
import java.security.*;import java.util.Base64;
public class FirebaseReceiptPolicyTest {
 public static void main(String[] args)throws Exception{
  KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);KeyPair k=gen.generateKeyPair();String d="9fcd0211-8c85-4eaf-99d1-1ab6cd273729",i="9d7725d4-638f-42e5-b477-e0ff2da80fc2",token="a.b.c";byte[] raw="test".getBytes(java.nio.charset.StandardCharsets.UTF_8);
  Signature s=Signature.getInstance("SHA256withRSA");s.initSign(k.getPrivate());s.update(FirebaseReceiptPolicy.message(d,i,raw,token));String proof=Base64.getUrlEncoder().withoutPadding().encodeToString(s.sign());
  if(!FirebaseReceiptPolicy.verify(k.getPublic(),d,i,raw,token,proof)||FirebaseReceiptPolicy.verify(k.getPublic(),i,d,raw,token,proof)||FirebaseReceiptPolicy.verify(k.getPublic(),d,i,raw,"a.b.d",proof)||FirebaseReceiptPolicy.verify(k.getPublic(),d,i,new byte[]{0},token,proof))throw new AssertionError();
  System.out.println("FirebaseReceiptPolicyTest OK");
 }
}
