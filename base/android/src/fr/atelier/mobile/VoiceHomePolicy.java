package fr.atelier.mobile;
import java.text.Normalizer;
import java.util.*;
/** Exact, bounded French phrases; no arbitrary commands, names, or sensitive devices. */
final class VoiceHomePolicy {
 static final class Command {
  final String provider,target,op;
  Command(String p,String t,String o){provider=p;target=t;op=o;}
 }
 static String normalized(String input){
  if(input==null||input.length()>160)return "";
  return Normalizer.normalize(input,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
   .toLowerCase(Locale.ROOT).replaceAll("\\bo\\s*\\.\\s*k\\s*\\.","ok")
   .replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");
 }
 static boolean sameName(String a,String b){String x=normalized(a);return !x.isEmpty()&&x.equals(normalized(b));}
 private static final Map<String,String> LIGHTS=Map.of("cuisine","Cuisine","entree","Entrée","toilettes","Toilettes","chambre 1","Chambre 1","chambre 2","Chambre 2","salon","Salon","couloir","Couloir","salle de bain","Salle de bain");
 private static final String TV="Téléviseur du salon",SALON="Enceintes salon";
 static Command parse(String raw){
  String s=normalized(raw);
  if(s.startsWith("ok dot "))s=s.substring(7);else if(s.startsWith("okay dot "))s=s.substring(9);else return null;
  switch(s){
   case "allume le chromecast":case "allume le televiseur du salon":case "allume la tele":return new Command("google",TV,"on");
   case "eteins le chromecast":case "eteins le televiseur du salon":case "eteins la tele":return new Command("google",TV,"off");
   case "mets la video en pause":case "mets en pause le chromecast":return new Command("google",TV,"media-pause");
   case "reprends la video":case "reprends le chromecast":return new Command("google",TV,"media-play");
   case "arrete la video":return new Command("google",TV,"media-stop");
   case "augmente le volume du chromecast":return new Command("google",TV,"volume-up");
   case "baisse le volume du chromecast":return new Command("google",TV,"volume-down");
   case "mets la musique en pause":case "mets en pause la musique":return new Command("salon",SALON,"salon-pause");
   case "reprends la musique":return new Command("salon",SALON,"salon-play");
   case "arrete la musique":return new Command("salon",SALON,"salon-stop");
   case "augmente le volume des enceintes":return new Command("salon",SALON,"salon-volume-up");
   case "baisse le volume des enceintes":return new Command("salon",SALON,"salon-volume-down");
  }
  String op=s.startsWith("allume ")?"on":s.startsWith("eteins ")?"off":null;
  if(op==null)return null;
  String tail=s.substring(s.indexOf(' ')+1);
  tail=tail.replaceFirst("^la lumiere (de la |du |des |de l |de |d |dans la |dans le |dans les |dans l )","");
  tail=tail.replaceFirst("^(la |le |les |l )","");
  tail=tail.replaceFirst("^chambre (un|une)$","chambre 1").replaceFirst("^chambre deux$","chambre 2");
  String target=LIGHTS.get(tail);
  return target==null?null:new Command("tuya",target,op);
 }
 static String feedback(String state,boolean observed){
  if(("tuya_accepted".equals(state)||"home_accepted".equals(state))&&observed)return "Effet confirmé.";
  if("tuya_accepted".equals(state)||"home_accepted".equals(state))return "Commande acceptée. Effet à vérifier.";
  if("observed".equals(state))return "État consulté.";
  if("not_confirmed".equals(state))return "Commande non confirmée.";
  return "Commande indisponible ou non autorisée.";
 }
 static String spokenFeedback(String result){
  return "Effet confirmé.".equals(result)||"Commande acceptée. Effet à vérifier.".equals(result)||"État consulté.".equals(result)?"OK":result;
 }
 private VoiceHomePolicy(){}
}
