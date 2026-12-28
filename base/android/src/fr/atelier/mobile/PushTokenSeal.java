package fr.atelier.mobile;
import java.security.*;import java.security.spec.MGF1ParameterSpec;import java.nio.charset.StandardCharsets;import java.util.Base64;import javax.crypto.*;import javax.crypto.spec.*;import org.json.JSONObject;
/** Encrypt routing tokens before saving them in the private Drive mailbox. */
final class PushTokenSeal {
 static JSONObject seal(PublicKey publicKey,String token,String device,long code)throws Exception{
  if(publicKey==null||token==null||!token.matches("[A-Za-z0-9_:.\\-]{16,512}")||device==null||!DriveStatusTicket.ID.matcher(device).matches()||code<95)throw new IllegalArgumentException();
  SecureRandom rng=new SecureRandom();byte[] raw=new byte[32],nonce=new byte[12];rng.nextBytes(raw);rng.nextBytes(nonce);try{
   Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");aes.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(raw,"AES"),new GCMParameterSpec(128,nonce));aes.updateAAD(("atelier-fcm-registration-v1\n"+device+"\n"+code).getBytes(StandardCharsets.UTF_8));byte[] cipher=aes.doFinal(token.getBytes(StandardCharsets.UTF_8));
   Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");rsa.init(Cipher.ENCRYPT_MODE,publicKey,new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT));Base64.Encoder b=Base64.getEncoder();return new JSONObject().put("schema",1).put("device",device).put("code",code).put("key",b.encodeToString(rsa.doFinal(raw))).put("nonce",b.encodeToString(nonce)).put("ciphertext",b.encodeToString(cipher));
  }finally{java.util.Arrays.fill(raw,(byte)0);}
 }
}
