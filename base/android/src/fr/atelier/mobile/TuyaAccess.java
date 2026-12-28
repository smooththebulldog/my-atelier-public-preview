package fr.atelier.mobile;
import android.content.Context;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
/** A separate, revocable local authorization. No passwords, no tokens in diagnostics. */
final class TuyaAccess {
 private static final String ALIAS="atelier-domotique-tuya-aes-158";
 static final String PREF="domotique_158";
 private static final Pattern ID=Pattern.compile("[A-Za-z0-9_-]{1,128}");
 final String id,secret,uid,region;
 TuyaAccess(String id,String secret,String uid,String region){
  if(!ID.matcher(id).matches()||!ID.matcher(uid).matches()||!ID.matcher(secret).matches())throw new IllegalArgumentException("Clé ou identifiant invalide");
  TuyaSign.endpoint(region);this.id=id;this.secret=secret;this.uid=uid;this.region=region;
 }
 private static KeyStore store()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;}
 private static SecretKey key(boolean create)throws Exception{KeyStore ks=store();if(ks.containsAlias(ALIAS))return(SecretKey)ks.getKey(ALIAS,null);if(!create)throw new SecurityException();KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());return g.generateKey();}
 static void save(Context c,TuyaAccess a)throws Exception{
  JSONObject o=new JSONObject().put("id",a.id).put("secret",a.secret).put("uid",a.uid).put("region",a.region);
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(ALIAS.getBytes(StandardCharsets.UTF_8));
  String enc=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+"."+Base64.encodeToString(cipher.doFinal(o.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
  if(!c.getSharedPreferences(PREF,0).edit().putString("tuya",enc).remove("grants").remove("pairs").remove("automatic_pairs").remove("provider_index").putBoolean("inventory_remote",false).commit())throw new IllegalStateException("Stockage impossible");
 }
 static TuyaAccess load(Context c)throws Exception{
  String e=c.getSharedPreferences(PREF,0).getString("tuya","");if(e.isEmpty())return null;
  String[] p=e.split("\\.",2);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(p[0],Base64.NO_WRAP)));cipher.updateAAD(ALIAS.getBytes(StandardCharsets.UTF_8));
  JSONObject o=new JSONObject(new String(cipher.doFinal(Base64.decode(p[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
  return new TuyaAccess(o.getString("id"),o.getString("secret"),o.getString("uid"),o.getString("region"));
 }
 static void revoke(Context c)throws Exception{
  if(!c.getSharedPreferences(PREF,0).edit().remove("tuya").remove("grants").remove("pairs").remove("automatic_pairs").remove("provider_index").putBoolean("inventory_remote",false).commit())throw new IllegalStateException("Révocation non enregistrée");
  store().deleteEntry(ALIAS);
 }
}
