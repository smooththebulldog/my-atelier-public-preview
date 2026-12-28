package fr.atelier.mobile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/** Stable, bounded diagnostics from Android's PackageInstaller, not raw system logs. */
final class InstallOutcome {
 private static final Pattern CODE=Pattern.compile("\\bINSTALL_(?:FAILED|PARSE_FAILED)_[A-Z0-9_]{1,70}\\b");
 static boolean identified(long code,long size,String hash){
  return code>0 && size>0 && hash!=null && hash.matches("[A-Fa-f0-9]{64}");
 }
 static String evidence(String state,int status,long code,long size,String hash,String detail){
  if("idle".equals(state))return "Aucun diagnostic enregistré";
  if(!identified(code,size,hash)){
   if(status==Integer.MIN_VALUE&&(detail==null||detail.isEmpty()))
    return "Diagnostic incomplet · aucun APK identifié, aucun résultat Android";
   return "APK non identifié · "+(status==Integer.MIN_VALUE?"contrôle local interrompu":label(state));
  }
  if(status==Integer.MIN_VALUE){
   if("local_rejected".equals(state))return "Contrôle local interrompu avant réponse Android";
   return "Aucune réponse Android enregistrée";
  }
  return label(category(status));
 }
 static String category(int status){return switch(status){
  case -1->"confirmation_required";case 0->"success";case 1->"failure";case 2->"blocked";case 3->"aborted";case 4->"invalid_apk";case 5->"conflict";case 6->"storage";case 7->"incompatible";case 8->"timeout";default->"unknown";
 };}
 static String detail(String message){if(message==null)return "";Matcher m=CODE.matcher(message.substring(0,Math.min(message.length(),4096)));return m.find()?m.group():"";}
 static String label(String state){return switch(state){
 case "confirmation_required"->"Confirmation Android requise";case "success"->"Installation réussie";case "blocked"->"Installation bloquée par Android";case "aborted"->"Installation annulée";case "invalid_apk"->"APK invalide";case "conflict"->"Conflit de package ou de signature";case "storage"->"Stockage insuffisant";case "incompatible"->"APK incompatible";case "timeout"->"Délai dépassé";case "submitted"->"Demande transmise à Android";case "local_rejected"->"APK refusé avant installation";case "failure"->"Échec Android";default->"Aucun résultat détaillé";
 };}
 private InstallOutcome(){}
}
