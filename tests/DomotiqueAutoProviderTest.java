package fr.atelier.mobile;
import java.util.*;
public final class DomotiqueAutoProviderTest {
 static void check(boolean b,String note){if(!b)throw new AssertionError(note);}
 static DomotiqueCatalog.Device d(String p,String id,String name,Set<String> caps){return new DomotiqueCatalog.Device(p,id,name,caps);}
 public static void main(String[] args){
  Set<String> light=Set.of("on","off","brightness","state"),temp=Set.of("temperature","temperature-set","state");
  List<DomotiqueCatalog.Device> all=new ArrayList<>();
  String[] names={"Cuisine","Entrée","Température salon","Toilettes","Chambre 2","Salon","Chambre 1","Couloir","Température chambre 2","Température salle de bain","Température chambre 1","Salle de bain"};
  for(int i=0;i<names.length;i++){Set<String> caps=names[i].startsWith("Température")?temp:light;all.add(d("google","g"+i,names[i],caps));all.add(d("tuya","t"+i,names[i],caps));}
  for(String name:List.of("Détecteur de fumée","Zigbee Passerelle","Détecteur de mouvement"))all.add(d("tuya","other-"+all.size(),name,Set.of()));
  for(String name:List.of("Téléviseur du salon","Enceintes salon"))all.add(d("google","other-"+all.size(),name,Set.of()));
  var merged=DomotiqueCatalog.combine(all,Map.of());
  check(merged.size()==17,"29 entrées doivent donner 17 appareils");
  check(merged.stream().filter(e->e.members.get(0).provider.equals("tuya")).count()==15,"15 appareils Tuya");
  check(merged.stream().filter(e->e.members.get(0).provider.equals("google")).count()==2,"2 appareils Google");
  var cuisine=merged.stream().filter(e->e.members.get(0).name.equals("Cuisine")).findFirst().orElseThrow();
  check(cuisine.members.size()==1 && cuisine.route("off").provider.equals("tuya"),"Cuisine Tuya uniquement");
  var g=d("google","ga","Cuisine",light);var t=d("tuya","ta","Cuisine",light);var dup=d("tuya","tb","Cuisine",light);
  check(DomotiqueCatalog.combine(List.of(g,t,dup),Map.of()).size()==3,"ambiguous names retained");
  check(DomotiqueCatalog.combine(List.of(g,d("tuya","ta","Cuisine",temp)),Map.of()).size()==2,"incompatible capabilities retained");
  check(DomotiqueCatalog.combine(List.of(g,t,dup),Map.of("ga","ta")).size()==2,"explicit pair uses Tuya");
  Set<String> mediaCaps=Set.of("state","media-play","media-pause","media-stop","volume-up","volume-down");
  var television=d("google","chromecast","Téléviseur du salon",mediaCaps);
  check(television.caps.equals(mediaCaps),"Google catalogue must preserve actual media capability names");
  var tv=DomotiqueCatalog.combine(List.of(television),Map.of()).get(0);
  check(tv.route("media-pause")==television && tv.route("volume-down")==television,"media routes remain on Chromecast");
  check(tv.route("unlock")==null,"unknown writes rejected");
  System.out.println("DomotiqueAutoProviderTest OK");
 }
}
