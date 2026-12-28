package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.util.*;
import java.util.regex.*;
/** Strict private relay protocol. No user-supplied scripts, URLs or authority fields. */
final class RemoteCatalogueTicket {
 static final Pattern FIELD=Pattern.compile("\\\"([a-z0-9_]+)\\\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\\\"[A-Za-z0-9_-]*\\\"|0|[1-9][0-9]{0,11})");
 final String id,action,project,name,source;final long issued,expires;
 RemoteCatalogueTicket(String i,String a,String p,String n,String s,long t,long e){id=i;action=a;project=p;name=n;source=s;issued=t;expires=e;}
 private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Commande catalogue refusée");}
 private static String quoted(Map<String,String> p,String key){String v=p.get(key);require(v!=null&&v.startsWith("\"")&&v.endsWith("\""));return v.substring(1,v.length()-1);}
 static RemoteCatalogueTicket parse(byte[] raw,String expected,long now){
  require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&DriveStatusTicket.ID.matcher(expected).matches());
  String str=new String(raw,StandardCharsets.UTF_8).trim();require(str.startsWith("{")&&str.endsWith("}")&&!Pattern.compile("[^ -~\\t\\r\\n]").matcher(str).find());
  Map<String,String> p=new HashMap<>();for(String part:str.substring(1,str.length()-1).split(",",-1)){Matcher m=FIELD.matcher(part.trim());require(m.matches()&&p.put(m.group(1),m.group(2))==null);}
  require("1".equals(p.get("schema"))&&expected.equals(quoted(p,"id")));
  String action=quoted(p,"action"),project=quoted(p,"project");require(project.matches("[a-z][a-z0-9-]{0,62}"));
  boolean add=action.equals("catalogue-add");require(add||action.equals("catalogue-select")||action.equals("catalogue-remove")||action.equals("catalogue-restore"));require(p.size()==(add?8:6));
  String name="",source="";if(add){try{String enc=quoted(p,"name_b64");require(enc.length()>0&&enc.length()<=350);name=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Base64.getUrlDecoder().decode(enc))).toString();}catch(Exception invalid){throw new IllegalArgumentException("Nom invalide");}source=quoted(p,"source_id");require(!name.trim().isEmpty()&&name.length()<=64&&!name.matches("(?s).*[\\p{Cc}\\p{Cf}].*")&&(source.isEmpty()||source.matches("[A-Za-z0-9_-]{1,160}")));}
  for(String key:new String[]{"issued","expires"})require(p.containsKey(key)&&p.get(key).matches("[0-9]+"));
  long issued=Long.parseLong(p.get("issued")),expires=Long.parseLong(p.get("expires"));require(issued<=now+60&&expires>now&&expires>issued&&expires-issued<=1800);
  return new RemoteCatalogueTicket(expected,action,project,name,source,issued,expires);
 }
}
