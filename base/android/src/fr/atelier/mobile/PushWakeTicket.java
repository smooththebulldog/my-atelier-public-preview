package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;import java.util.*;import java.util.regex.Matcher;
/** Signed signal to expedite an existing private Drive ticket; conveys no executable payload. */
final class PushWakeTicket {
 final String id,action,target;final long issued,expires;
 private PushWakeTicket(String id,String a,String target,long i,long e){this.id=id;action=a;this.target=target;issued=i;expires=e;}
 private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Signal relais refusé");}
 static PushWakeTicket parse(byte[] raw,String expected,long now){
  require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&DriveStatusTicket.ID.matcher(expected).matches());String json=new String(raw,StandardCharsets.UTF_8).trim();require(json.startsWith("{")&&json.endsWith("}")&&!json.matches("(?s).*[^ -~\\t\\r\\n].*"));Map<String,String> p=new HashMap<>();for(String part:json.substring(1,json.length()-1).split(",",-1)){Matcher m=RemoteCatalogueTicket.FIELD.matcher(part.trim());require(m.matches()&&p.put(m.group(1),m.group(2))==null);}
  require("1".equals(p.get("schema"))&&("\""+expected+"\"").equals(p.get("id")));String value=p.get("action"); require(Set.of("\"diagnostic-local\"","\"relay-status\"","\"relay-catalogue\"","\"relay-update\"","\"relay-build\"","\"relay-stop\"").contains(value==null?"":value));boolean cancel="\"relay-stop\"".equals(value);require(p.size()==(cancel?6:5));String target="";if(cancel){String q=p.get("target");require(q!=null&&q.startsWith("\"")&&q.endsWith("\""));target=q.substring(1,q.length()-1);require(DriveStatusTicket.ID.matcher(target).matches());}String issue=p.get("issued"),expiry=p.get("expires");require(issue!=null&&expiry!=null&&issue.matches("[0-9]{1,12}")&&expiry.matches("[0-9]{1,12}"));long i=Long.parseLong(issue),e=Long.parseLong(expiry);require(i>0&&i<=now+60&&e>now&&e>i&&e-i<=120);return new PushWakeTicket(expected,value.substring(1,value.length()-1),target,i,e);
 }
}
