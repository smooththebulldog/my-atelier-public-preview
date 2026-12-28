package fr.atelier.mobile;
import java.security.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
/** A specific file from the private delivery folder, authorized by the paired sender and signed relay. */
final class DriveDeliveryTicket{
 static final String FOLDER="REDACTED_REFERENCE_0020";
 static final long MAX=256L*1024*1024;
 final String id,peer,file,name,hash,proof;final long issued,expires,size;
 private DriveDeliveryTicket(String i,long at,long end,String p,String f,long n,String title,String h,String sig){id=i;issued=at;expires=end;peer=p;file=f;size=n;name=title;hash=h;proof=sig;}
 private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("Livraison Drive refusée");}
 private byte[] message(){return ("atelier-drive-delivery-v1\n"+id+"\n"+issued+"\n"+expires+"\n"+peer+"\n"+file+"\n"+size+"\n"+DeliveryFilePolicy.name64(name)+"\n"+hash).getBytes(StandardCharsets.US_ASCII);}
 private String json(){return "{\"schema\":1,\"id\":\""+id+"\",\"action\":\"drive-delivery\",\"issued\":"+issued+",\"expires\":"+expires+",\"peer\":\""+peer+"\",\"file\":\""+file+"\",\"size\":"+size+",\"name\":\""+DeliveryFilePolicy.name64(name)+"\",\"hash\":\""+hash+"\",\"proof\":\""+proof+"\"}";}
 static String create(String id,long at,long end,String peer,String file,long size,String name,String hash,PrivateKey key)throws GeneralSecurityException{
  DriveDeliveryTicket t=new DriveDeliveryTicket(id,at,end,peer,file,size,DeliveryFilePolicy.safeName(name),hash,"");
  require(id.matches(DeliveryFilePolicy.UUID)&&peer.matches(DeliveryFilePolicy.HEX)&&file.matches("[A-Za-z0-9_-]{1,160}")&&size>=0&&size<=MAX&&hash.matches(DeliveryFilePolicy.HEX)&&at>0&&end>at&&end-at<=120);
  return new DriveDeliveryTicket(id,at,end,peer,file,size,name,hash,PairingPolicy.sign(key,t.message())).json();
 }
 private static final Pattern FORM=Pattern.compile("\\{\"schema\":1,\"id\":\"("+DeliveryFilePolicy.UUID+")\",\"action\":\"drive-delivery\",\"issued\":([1-9][0-9]{0,11}),\"expires\":([1-9][0-9]{0,11}),\"peer\":\"("+DeliveryFilePolicy.HEX+")\",\"file\":\"([A-Za-z0-9_-]{1,160})\",\"size\":(0|[1-9][0-9]{0,8}),\"name\":\"([A-Za-z0-9_-]{1,160})\",\"hash\":\"("+DeliveryFilePolicy.HEX+")\",\"proof\":\"([A-Za-z0-9_-]{1,110})\"\\}");
 static String sender(byte[] raw){return match(raw).group(4);}
 private static Matcher match(byte[] raw){require(raw!=null&&raw.length<=1024);Matcher m=FORM.matcher(new String(raw,StandardCharsets.US_ASCII));require(m.matches());return m;}
 static DriveDeliveryTicket parse(byte[] raw,String id,long now,PublicKey key){
  Matcher m=match(raw);require(key!=null&&m.group(1).equals(id));
  try{
   String n=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(PairingPolicy.decode(m.group(7),120))).toString();
   DriveDeliveryTicket t=new DriveDeliveryTicket(id,Long.parseLong(m.group(2)),Long.parseLong(m.group(3)),m.group(4),m.group(5),Long.parseLong(m.group(6)),DeliveryFilePolicy.safeName(n),m.group(8),m.group(9));
   require(t.size>=0&&t.size<=MAX&&t.issued<=now+15&&t.issued>=now-120&&t.expires>now&&t.expires>t.issued&&t.expires-t.issued<=120&&t.peer.equals(PairingPolicy.fingerprint(key))&&PairingPolicy.verify(key,t.message(),t.proof));return t;
  }catch(Exception e){throw new IllegalArgumentException("Livraison Drive refusée",e);}
 }
 static boolean binaryMime(String mime){return mime!=null&&mime.matches("[A-Za-z0-9!#$&^_.+-]{1,80}/[A-Za-z0-9!#$&^_.+-]{1,100}")&&!mime.toLowerCase(java.util.Locale.ROOT).startsWith("application/vnd.google-apps.");}
 String expectedDriveName(){return "Livraison-"+id+".bin";}
 boolean matchesMetadata(String name,long size,String sha,String parent,boolean shared,boolean trashed,String mime){
  return expectedDriveName().equals(name)&&this.size==size&&hash.equals(sha)&&FOLDER.equals(parent)&&!shared&&!trashed&&binaryMime(mime);
 }
}
