package fr.atelier.mobile;
import java.util.*;
import java.text.Normalizer;
/** Native Tuya takes precedence only for unambiguous duplicate identities. Never route a hidden Google alias. */
final class DomotiqueCatalog {
 private static final Set<String> OPS=Set.of("on","off","brightness","temperature","temperature-set","state","play","pause","stop","volume","color","color-temperature","media-play","media-pause","media-stop","volume-up","volume-down");
 private static boolean validId(String id){return id!=null&&!id.isBlank()&&id.length()<=512&&!id.chars().anyMatch(Character::isISOControl);}
 static final class Device {
  final String provider,id,name;final Set<String> caps;
  Device(String provider,String id,String name,Set<String> caps){
   if(!Set.of("google","tuya").contains(provider)||!validId(id)||name==null||name.length()>512||caps==null)throw new IllegalArgumentException("Invalid device");
   this.provider=provider;this.id=id;this.name=name;Set<String> safe=new HashSet<>(caps);safe.retainAll(OPS);this.caps=Collections.unmodifiableSet(safe);
  }
  String key(){return provider+":"+id;}
 }
 static final class Entry {
  final List<Device> members;
  Entry(Device first,Device second){members=second==null?List.of(first):List.of(first,second);}
  Device route(String op){if(!OPS.contains(op))return null;for(Device d:members)if(d.caps.contains(op))return d;return null;}
  String key(){return members.get(0).key();}
 }
 static String normalized(String name){return Normalizer.normalize(name.trim(),Normalizer.Form.NFC).toLowerCase(Locale.ROOT);}
 private static boolean eligible(Device d){
  return !normalized(d.name).isEmpty()&&(d.caps.containsAll(Set.of("on","off","brightness"))||d.caps.containsAll(Set.of("temperature","temperature-set")));
 }
 static Map<String,String> inferPairs(List<Device> devices,Map<String,String> confirmed){
  if(devices==null||confirmed==null||devices.size()>1000||confirmed.size()>1000)throw new IllegalArgumentException();
  Map<String,String> out=new LinkedHashMap<>(confirmed);Set<String> occupied=new HashSet<>();
  for(var p:confirmed.entrySet())if(!validId(p.getKey())||!validId(p.getValue())||!occupied.add(p.getValue()))throw new IllegalArgumentException("Ambiguous binding");
  Map<String,List<Device>> google=new HashMap<>(),tuya=new HashMap<>();Set<String> keys=new HashSet<>();
  for(Device d:devices){if(!keys.add(d.key()))throw new IllegalArgumentException("Duplicate provider ID");Map<String,List<Device>> m=d.provider.equals("google")?google:tuya;m.computeIfAbsent(normalized(d.name),k->new ArrayList<>()).add(d);}
  for(var row:google.entrySet()){
   List<Device> left=row.getValue(),right=tuya.get(row.getKey());if(left.size()!=1||right==null||right.size()!=1)continue;
   Device g=left.get(0),t=right.get(0);
   if(out.containsKey(g.id)||occupied.contains(t.id)||!eligible(g)||!eligible(t)||!g.caps.equals(t.caps))continue;
   out.put(g.id,t.id);occupied.add(t.id);
  }
  return Collections.unmodifiableMap(out);
 }
 static List<Entry> combine(List<Device> devices,Map<String,String> approvedGoogleToTuya){
  Map<String,String> pairs=inferPairs(devices,approvedGoogleToTuya);
  List<Entry> out=new ArrayList<>();
  // Tuya identities are stable and retain their original per-device grants.
  for(Device d:devices)if(d.provider.equals("tuya"))out.add(new Entry(d,null));
  for(Device d:devices)if(d.provider.equals("google")&&!pairs.containsKey(d.id))out.add(new Entry(d,null));
  return Collections.unmodifiableList(out);
 }
 private DomotiqueCatalog(){}
}
