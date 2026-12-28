package fr.atelier.mobile;
import java.util.*;
public final class DomotiqueCatalogTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var g=new DomotiqueCatalog.Device("google","g1","Salon",Set.of("on","off"));
  var t=new DomotiqueCatalog.Device("tuya","t1","Salon",Set.of("on","brightness"));
  var t2=new DomotiqueCatalog.Device("tuya","t2","Salon",Set.of("on"));
  check(DomotiqueCatalog.combine(List.of(g,t,t2),Map.of()).size()==3);
  var combined=DomotiqueCatalog.combine(List.of(g,t,t2),Map.of("g1","t1"));
  check(combined.size()==2);
  var linked=combined.stream().filter(x->x.members.get(0).id.equals("t1")).findFirst().orElseThrow();
  check(linked.route("on").provider.equals("tuya"));
  check(linked.route("brightness").provider.equals("tuya"));
  check(linked.route("unlock")==null);
  var g2=new DomotiqueCatalog.Device("google","g2","Autre",Set.of("on"));
  try{DomotiqueCatalog.combine(List.of(g,g2,t),Map.of("g1","t1","g2","t1"));throw new AssertionError("ambiguous pairing");}
  catch(IllegalArgumentException expected){}
  check(DomotiqueCatalog.combine(List.of(g,t),Map.of("g1","unavailable")).size()==1);
  System.out.println("DomotiqueCatalogTest OK");
 }
}
