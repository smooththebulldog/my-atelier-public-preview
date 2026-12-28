package fr.atelier.mobile;
import java.util.Locale;
final class DeliveryProgress{
 static int percent(long received,long total,boolean verified){if(verified)return 100;if(total<=0)return 0;return (int)Math.min(99,Math.max(0,100.0*Math.max(0,received)/total));}
 static long rate(long received,long elapsedMs){return received<0||elapsedMs<=0?0:(long)(received*1000.0/elapsedMs);}
 static String amount(long n){return String.format(Locale.FRANCE,"%.2f Mio",Math.max(0,n)/1048576.0);}
 static String reason(String stage){
  switch(stage){
   case "storage":return "Espace libre insuffisant";
   case "session":return "Session expirée ou autorisation retirée";
   case "metadata":return "Fichier ou dossier Drive non confirmé";
   case "transfer":case "connexion_temporaire":return "Téléchargement interrompu";
   case "reponse_refusee":return "Réponse Drive inattendue";
   case "integrity":return "Taille ou empreinte incorrecte";
   case "publication":return "Écriture dans Téléchargements impossible";
   case "connexion_requise":return "Reconnecte ton compte Drive";
   case "quota_temporaire":return "Quota Drive atteint";
   case "interrupted":return "Réception interrompue au redémarrage";
   default:return "Réception refusée ou interrompue";
  }
 }
 static String describe(String stage,String name,long received,long total,long ms){
  if(stage==null||stage.isEmpty()||"idle".equals(stage))return "Aucun fichier reçu";
  boolean verified="verified_download".equals(stage);
  boolean running="running".equals(stage)||"checking".equals(stage);
  String head=verified?"Reçu et vérifié":running?("checking".equals(stage)?"Vérification":"Réception"):reason(stage);
  String title=name==null||name.isEmpty()?"": " · "+name;
  if(!running&&!verified)return head+title+" · "+received+" / "+total+" octets";
  return head+title+" · "+percent(received,total,verified)+" % · "+received+" / "+total+" octets"+" · "+amount(rate(received,ms))+"/s · "+String.format(Locale.FRANCE,"%.1f s",Math.max(0,ms)/1000.0);
 }
}
