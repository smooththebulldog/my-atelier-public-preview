package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;import java.util.*;import java.util.regex.*;
/** Strict targeted WhatsApp navigation; optional bounded draft text, no arbitrary URL, group, or send action. */
final class WhatsAppTicket {
 static final String ACTION="whatsapp-open",DRAFT="whatsapp-draft";
 static final Pattern ID=Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");
 static final Pattern NUMBER=Pattern.compile("[1-9][0-9]{6,14}");
 private static final Pattern FIELD=Pattern.compile("\\\"([a-z0-9_]+)\\\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\\\"[A-Za-z0-9_-]+\\\"|0|[1-9][0-9]{0,11})");
 final String id,number,text;final long issued,expires;
 private WhatsAppTicket(String id,String number,long start,long end,String text){this.id=id;this.number=number;this.issued=start;this.expires=end;this.text=text;}
 private static void require(boolean b){if(!b)throw new IllegalArgumentException("Commande WhatsApp refusée");}
 static WhatsAppTicket parse(byte[] raw,String id,long now){
  require(raw!=null&&raw.length>0&&raw.length<=1024&&id!=null&&ID.matcher(id).matches());String json=new String(raw,StandardCharsets.US_ASCII).trim();require(json.startsWith("{")&&json.endsWith("}"));Map<String,String> p=new HashMap<>();
  for(String part:json.substring(1,json.length()-1).split(",",-1)){Matcher m=FIELD.matcher(part.trim());require(m.matches()&&p.put(m.group(1),m.group(2))==null);}
  boolean draft=("\""+DRAFT+"\"").equals(p.get("action"));require(((!draft&&p.size()==6&&( "\""+ACTION+"\"").equals(p.get("action")))||(draft&&p.size()==7))&&"1".equals(p.get("schema"))&&("\""+id+"\"").equals(p.get("id")));
  String text="";if(draft){String value=p.get("text_b64");require(value!=null&&value.matches("\"[A-Za-z0-9_-]{2,512}\""));try{String encoded=value.substring(1,value.length()-1);byte[] decoded=Base64.getUrlDecoder().decode(encoded);require(decoded.length>0&&decoded.length<=384&&Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(encoded));text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(decoded)).toString();require(!text.trim().isEmpty()&&text.codePoints().noneMatch(n->Character.isISOControl(n)&&n!=10));}catch(java.nio.charset.CharacterCodingException bad){throw new IllegalArgumentException("Brouillon invalide");}}
  String n=p.getOrDefault("number","");require(n.startsWith("\"")&&n.endsWith("\"")&&NUMBER.matcher(n.substring(1,n.length()-1)).matches());String issue=p.getOrDefault("issued",""),expiry=p.getOrDefault("expires","");require(issue.matches("[0-9]+")&&expiry.matches("[0-9]+"));long start=Long.parseLong(issue),end=Long.parseLong(expiry);require(now>=0&&start>=now-120&&start<=now+60&&end>now&&end>start&&end-start<=120);return new WhatsAppTicket(id,n.substring(1,n.length()-1),start,end,text);
 }
}
