package fr.atelier.mobile;
import android.content.*;
import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
/** Grants are snapshots of approved provider identities and capabilities, not wildcards. */
public final class DomotiqueGrant {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences(TuyaAccess.PREF,0);}
 static String alias(String provider,String id){
  try{byte[] hash=MessageDigest.getInstance("SHA-256").digest((provider+":"+id).getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder("d");for(int i=0;i<16;i++)s.append(String.format(Locale.ROOT,"%02x",hash[i]&255));return s.toString();}catch(Exception e){throw new IllegalStateException();}
 }
 static Set<String> caps(JSONArray a){Set<String> out=new HashSet<>();if(a!=null)for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;}
 static JSONObject object(Context c,String key){try{return new JSONObject(prefs(c).getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
 static boolean inventoryRemote(Context c){return prefs(c).getBoolean("inventory_remote",false);}
 public static boolean allowed(Context c,String provider,String id,String op){
  if(!inventoryRemote(c))return false;
  JSONObject former=object(c,"grants");JSONArray list=former.optJSONArray(alias(provider,id));return DomotiqueGrantPolicy.allows(caps(list),op,list!=null,false);
 }
 static void approve(Context c,JSONArray devices)throws JSONException{
  JSONObject grant=new JSONObject();
  for(int i=0;i<devices.length();i++){
   JSONObject d=devices.getJSONObject(i);Set<String> safe=caps(d.optJSONArray("caps"));safe.retainAll(DomotiqueGrantPolicy.WRITES);
   if(!safe.isEmpty())grant.put(alias(d.getString("provider"),d.getString("id")),new JSONArray(safe));
  }
  if(!prefs(c).edit().putString("grants",grant.toString()).putBoolean("inventory_remote",true).commit())throw new IllegalStateException();
 }
 static void approveDevice(Context c,JSONObject d)throws JSONException{
  Set<String> safe=caps(d.optJSONArray("caps"));safe.retainAll(DomotiqueGrantPolicy.WRITES);
  if(safe.isEmpty())throw new IllegalArgumentException("Aucune commande compatible");
  JSONObject grant=object(c,"grants");grant.put(alias(d.getString("provider"),d.getString("id")),new JSONArray(safe));
  if(!prefs(c).edit().putString("grants",grant.toString()).putBoolean("inventory_remote",true).commit())throw new IllegalStateException();
 }
 static void exclude(Context c,String provider,String id)throws JSONException{
  JSONObject g=object(c,"grants");g.remove(alias(provider,id));if(!prefs(c).edit().putString("grants",g.toString()).commit())throw new IllegalStateException();
 }
 static void revoke(Context c){if(!prefs(c).edit().remove("grants").putBoolean("inventory_remote",false).commit())throw new IllegalStateException();}
}
