package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
/** Signed, short-lived, fixed schema. No arbitrary Android intents, scripts, URLs or secrets. */
final class AtelierControlTicket {
 private static final Set<String> PROJECTS=Set.of("atelier","babyphone-0944","chatgpt-tv","chrome-tv","meteo","mirror","opel","my-call-protect");
 private static final Set<String> GLOBAL=Set.of("status","catalogue","performance","installed","cache-status","build-status");
 private static final Set<String> HOME_TARGET=Set.of("home-state","home-on","home-off","home-media-play","home-media-pause","home-media-stop","home-volume-up","home-volume-down");
 private static final Set<String> HOME_VALUE=Set.of("home-brightness","home-temperature-set");
 private static final Set<String> GET=Set.of("engine-get","profile-get","cache-get");
 private static final Set<String> SET=Set.of("engine-set","profile-set","cache-set");
 private static final Pattern FIELD=Pattern.compile("\\\"([a-z0-9_]+)\\\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\\\"[A-Za-z0-9_-]+\\\"|0|[1-9][0-9]{0,11})");
 final String id,op,project,value;final long issued,expires;
 private AtelierControlTicket(String i,String o,String p,String v,long t,long e){id=i;op=o;project=p;value=v;issued=t;expires=e;}
 static boolean projectAllowed(String p){return p!=null&&PROJECTS.contains(p);}
 static boolean writeAllowed(boolean authorized,boolean visible,boolean idle,String p,boolean projectGrant){return authorized&&visible&&idle&&projectAllowed(p)&&projectGrant;}
 static boolean home(String op){return "home-list".equals(op)||HOME_TARGET.contains(op)||HOME_VALUE.contains(op);}
 boolean mutates(){return SET.contains(op)||"project-select".equals(op);}
 private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Commande Atelier refusée");}
 private static String quoted(Map<String,String> p,String key){String v=p.get(key);require(v!=null&&v.startsWith("\"")&&v.endsWith("\""));return v.substring(1,v.length()-1);}
 static AtelierControlTicket parse(byte[] raw,String expected,long now){
  require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&DriveStatusTicket.ID.matcher(expected).matches());
  String json=new String(raw,StandardCharsets.UTF_8).trim();require(json.startsWith("{")&&json.endsWith("}")&&!json.matches("(?s).*[^ -~\\t\\r\\n].*"));
  Map<String,String> p=new HashMap<>();for(String part:json.substring(1,json.length()-1).split(",",-1)){Matcher m=FIELD.matcher(part.trim());require(m.matches()&&p.put(m.group(1),m.group(2))==null);}
  require("1".equals(p.get("schema"))&&expected.equals(quoted(p,"id"))&&"atelier-control".equals(quoted(p,"action")));
  String op=quoted(p,"op");boolean global=GLOBAL.contains(op)||SalonControlPolicy.allowed(op)||"home-list".equals(op),set=SET.contains(op)||HOME_VALUE.contains(op),select="project-select".equals(op);
  require(global||set||select||GET.contains(op)||HOME_TARGET.contains(op));require(p.size()==(global?6:set?8:7));
  String project=global?"":quoted(p,"project"),value=set?quoted(p,"value"):"";if(!global)require(home(op)?project.matches("d[0-9a-f]{32}"):projectAllowed(project));
  if(HOME_VALUE.contains(op)){require(value.matches("0|[1-9][0-9]{0,2}"));int v=Integer.parseInt(value);require("home-brightness".equals(op)?v<=100:v>=10&&v<=28);}
  else if(set)require("engine-set".equals(op)?Set.of("auto","legacy","candidate").contains(value):"profile-set".equals(op)?Set.of("optimise","prudent").contains(value):Set.of("verified","off").contains(value));
  String i=p.get("issued"),e=p.get("expires");require(i!=null&&e!=null&&i.matches("[0-9]+")&&e.matches("[0-9]+"));
  long issued=Long.parseLong(i),expires=Long.parseLong(e);require(now>0&&issued>0&&issued<=now+15&&expires>now&&expires>issued&&expires-issued<=120);
  return new AtelierControlTicket(expected,op,project,value,issued,expires);
 }
}
