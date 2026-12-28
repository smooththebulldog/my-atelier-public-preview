package fr.atelier.mobile;
import android.app.*;import android.content.*;import android.os.*;import android.security.keystore.*;import android.widget.*;
import java.security.*;import java.security.spec.ECGenParameterSpec;import java.util.*;import org.json.*;
/** Separate app/device identity; never reuses APK or Firebase signing keys. */
final class PairedDevices{
 static final String ALIAS="atelier-peer-identity-v1";static final int MAX=16;
 static synchronized KeyPair identity()throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(!ks.containsAlias(ALIAS)){KeyPairGenerator g=KeyPairGenerator.getInstance("EC","AndroidKeyStore");g.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY).setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build());g.generateKeyPair();}
  return new KeyPair(ks.getCertificate(ALIAS).getPublicKey(),(PrivateKey)ks.getKey(ALIAS,null));
 }
 static String account(Context c){String a=RemoteUpdate.account(c);if(a.isEmpty())return "";return PairingPolicy.hex(PairingPolicy.hash(a.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("paired_devices_v1",Context.MODE_PRIVATE);}
 static final class Peer{
  final String id,label,key;Peer(String i,String l,String k){id=i;label=l;key=k;}
  PublicKey publicKey(){return PairingPolicy.publicKey(key);}
  String title(){return label+" · "+id.substring(0,12);}
 }
 static java.util.List<Peer> list(Context c){
  String a=account(c);ArrayList<Peer> peers=new ArrayList<>();if(a.isEmpty())return peers;
  for(Map.Entry<String,?> entry:prefs(c).getAll().entrySet())if(entry.getKey().startsWith(a+":")&&entry.getValue() instanceof String)try{JSONObject j=new JSONObject((String)entry.getValue());String key=j.getString("key"),id=PairingPolicy.fingerprint(PairingPolicy.publicKey(key));if(entry.getKey().equals(a+":"+id))peers.add(new Peer(id,j.getString("label"),key));}catch(Exception ignored){}
  peers.sort(Comparator.comparing(p->p.label));return peers;
 }
 static boolean stillAuthorized(Context c,Peer peer){String a=account(c);if(a.isEmpty()||peer==null)return false;try{return peer.key.equals(new JSONObject(prefs(c).getString(a+":"+peer.id,"")).getString("key"));}catch(Exception e){return false;}}
 static Peer get(Context c,String id){for(Peer p:list(c))if(p.id.equals(id))return p;return null;}
 static synchronized boolean add(Context c,String account,String label,PublicKey p)throws Exception{
  if(account.isEmpty()||!account.equals(account(c)))return false;String id=PairingPolicy.fingerprint(p);
  if(id.equals(PairingPolicy.fingerprint(identity().getPublic()))||get(c,id)!=null||list(c).size()>=MAX)return false;
  label=label.trim();if(label.isEmpty()||label.length()>64||label.chars().anyMatch(Character::isISOControl))return false;
  return prefs(c).edit().putString(account+":"+id,new JSONObject().put("label",label).put("key",PairingPolicy.b64(p.getEncoded())).toString()).commit();
 }
 static boolean revoke(Context c,String id){String a=account(c);return !a.isEmpty()&&prefs(c).edit().remove(a+":"+id).commit();}
 static boolean unlocked(Activity a){android.app.KeyguardManager k=a.getSystemService(android.app.KeyguardManager.class);return k!=null&&!k.isKeyguardLocked()&&!a.isFinishing()&&!a.isDestroyed();}
 static void pairing(Activity a){
  String aKey=account(a);if(aKey.isEmpty()||!unlocked(a)){Toast.makeText(a,"Connecte Atelier et déverrouille le téléphone.",Toast.LENGTH_LONG).show();return;}
  if(list(a).size()>=MAX){Toast.makeText(a,"Limite de 16 appareils.",Toast.LENGTH_LONG).show();return;}
  try{
   byte[] n=new byte[16];new SecureRandom().nextBytes(n);String local=PairingPolicy.descriptor(identity().getPublic(),n);
   long end=SystemClock.elapsedRealtime()+300000;
   LinearLayout box=new LinearLayout(a);box.setOrientation(1);box.setPadding(24,16,24,16);
   TextView intro=new TextView(a);intro.setText("Échange les descripteurs publics de session avec l'autre appareil (5 min). Compare ensuite le code sur les deux écrans.");box.addView(intro);
   TextView token=new TextView(a);token.setText(local);token.setTextIsSelectable(true);box.addView(token);
   Button copy=new Button(a);copy.setText("Copier mon descripteur");box.addView(copy);copy.setOnClickListener(v->{if(SystemClock.elapsedRealtime()<end&&unlocked(a)){android.content.ClipboardManager cm=(android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Appairage public Atelier",local));}});
   EditText input=new EditText(a);input.setHint("Descripteur de l'autre appareil");input.setSingleLine(false);box.addView(input);EditText label=new EditText(a);label.setHint("Nom de l'appareil");box.addView(label);
   AlertDialog d=new AlertDialog.Builder(a).setTitle("Associer un appareil · code").setView(box).setNegativeButton("Annuler",null).setPositiveButton("Comparer",null).create();d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    try{if(SystemClock.elapsedRealtime()>=end||!unlocked(a)||!aKey.equals(account(a)))throw new IllegalArgumentException();
     String remote=input.getText().toString().trim(),name=label.getText().toString();PublicKey peer=PairingPolicy.parse(remote);String code=PairingPolicy.code(local,remote);String fp=PairingPolicy.fingerprint(peer);d.dismiss();
     new AlertDialog.Builder(a).setTitle("Comparer ce code").setMessage(code+"\nConfirme seulement si l'autre appareil affiche le même code.\nEmpreinte : "+fp).setNegativeButton("Refuser",null).setPositiveButton("Le code correspond",(dialog,w)->{
      try{if(SystemClock.elapsedRealtime()>=end||!unlocked(a)||!add(a,aKey,name,peer))throw new IllegalArgumentException();Toast.makeText(a,"Appareil associé.",Toast.LENGTH_LONG).show();}
      catch(Exception ex){Toast.makeText(a,"Association refusée.",Toast.LENGTH_LONG).show();}
     }).show();
    }catch(Exception ex){input.setError("Descripteur invalide ou expiré");}
   });
  }catch(Exception unavailable){Toast.makeText(a,"Identité sécurisée indisponible.",Toast.LENGTH_LONG).show();}
 }
 static void manage(Activity a){
  java.util.List<Peer> peers=list(a);if(peers.isEmpty()){Toast.makeText(a,"Aucun appareil associé.",Toast.LENGTH_SHORT).show();return;}
  String[] rows=peers.stream().map(Peer::title).toArray(String[]::new);new AlertDialog.Builder(a).setTitle("Appareils associés · révocation").setItems(rows,(d,i)->{Peer p=peers.get(i);new AlertDialog.Builder(a).setTitle("Retirer "+p.label+" ?").setMessage("Les prochaines offres de cet appareil seront refusées.").setNegativeButton("Annuler",null).setPositiveButton("Retirer",(e,w)->{if(unlocked(a))revoke(a,p.id);}).show();}).setNegativeButton("Fermer",null).show();
 }
}
