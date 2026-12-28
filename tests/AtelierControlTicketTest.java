package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
public final class AtelierControlTicketTest {
 static final String ID="REDACTED_REFERENCE_0004";
 static final long NOW=1800000000L;
 static String raw(String op,String extra,String issue,String expires){return "{\"schema\":1,\"id\":\""+ID+"\",\"action\":\"atelier-control\",\"op\":\""+op+"\",\"issued\":"+issue+",\"expires\":"+expires+extra+"}";}
 static String valid(String op,String extra){return raw(op,extra,"1800000000","1800000090");}
 static AtelierControlTicket parse(String s){return AtelierControlTicket.parse(s.getBytes(StandardCharsets.UTF_8),ID,NOW);}
 static void refuses(String s){try{parse(s);throw new AssertionError("accepted: "+s);}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  assert parse(valid("home-list","")).op.equals("home-list");
  assert parse(valid("home-on",",\"project\":\"d0123456789abcdef0123456789abcdef\"")).project.startsWith("d");
  assert parse(valid("home-brightness",",\"project\":\"d0123456789abcdef0123456789abcdef\",\"value\":\"65\"")).value.equals("65");
  refuses(valid("home-brightness",",\"project\":\"d0123456789abcdef0123456789abcdef\",\"value\":\"101\""));
  refuses(valid("home-temperature-set",",\"project\":\"d0123456789abcdef0123456789abcdef\",\"value\":\"35\""));
  refuses(valid("home-on",",\"project\":\"mirror\""));
  refuses(valid("home-unlock",",\"project\":\"d0123456789abcdef0123456789abcdef\""));
  assert parse(valid("status","")).op.equals("status");
  assert parse(valid("installed","")).project.isEmpty();
  assert parse(valid("salon-volume-up","")).project.isEmpty();
  refuses(valid("salon-volume-up",",\"project\":\"mirror\""));
  assert parse(valid("engine-set",",\"project\":\"mirror\",\"value\":\"candidate\"")).project.equals("mirror");
  assert parse(valid("profile-set",",\"project\":\"meteo\",\"value\":\"prudent\"")).value.equals("prudent");
  assert parse(valid("cache-set",",\"project\":\"atelier\",\"value\":\"off\"")).value.equals("off");
  assert parse(valid("project-select",",\"project\":\"babyphone-0944\"")).mutates();
  refuses(valid("engine-set",",\"project\":\"auto\",\"value\":\"candidate\""));
  refuses(valid("engine-set",",\"project\":\"mirror\",\"value\":\"shell\""));
  refuses(valid("delete-key",",\"project\":\"mirror\""));
  refuses(valid("status",",\"project\":\"mirror\""));
  refuses(valid("profile-set",",\"project\":\"mirror\""));
  refuses(valid("cache-set",",\"project\":\"mirror\",\"value\":\"unsafe\""));
  refuses(raw("status","","1799999800","1800000090"));
  refuses(raw("status","","1800000090","1800000100"));
  refuses(raw("status","","1799999999","1800000000"));
  refuses(valid("status",",\"op\":\"installed\""));
  assert !AtelierControlTicket.projectAllowed("auto");
  assert AtelierControlTicket.projectAllowed("mirror");
  assert !AtelierControlTicket.writeAllowed(false,true,true,"mirror",true);
  assert !AtelierControlTicket.writeAllowed(true,false,true,"mirror",true);
  assert !AtelierControlTicket.writeAllowed(true,true,false,"mirror",true);
  assert !AtelierControlTicket.writeAllowed(true,true,true,"auto",true);
  assert !AtelierControlTicket.writeAllowed(true,true,true,"mirror",false);
  assert AtelierControlTicket.writeAllowed(true,true,true,"mirror",true);
  System.out.println("PASS: ticket strict, expiry, project allowlist, writes guarded");
 }
}
