package fr.atelier.mobile;
import java.util.Locale;
/** Bounded categories, no raw process output, paths, account or source data. */
final class BuildFailure {
 static String category(Exception failure, boolean guard){
  if(guard)return "protection_systeme";
  if(failure instanceof InterruptedException||failure instanceof java.io.InterruptedIOException)return "interruption";
  String m=String.valueOf(failure.getMessage()).toLowerCase(Locale.ROOT);
  if(m.contains("mémoire insuffisante pour jvm"))return "memoire_depart";
  if(m.contains("mémoire non vérifiable"))return "memoire_non_verifiee";
  if(m.contains("configuration mémoire/parallèle"))return "configuration_jvm";
  if(m.contains("espace insuffisant")||m.contains("espace agp insuffisant")||m.contains("stockage plein"))return "stockage";
  if(m.contains("délai dépassé"))return "delai_moteur";
  if(m.contains("compilation kotlin"))return "kotlin";
  if(m.contains("conversion dex")||m.contains("classe dex en double"))return "dex";
  if(m.contains("javac agp")||m.contains("compilation java"))return "java";
  if(m.contains("mémoire")||m.contains("outofmemory"))return "memoire_moteur";
  if(m.contains("empreinte")||m.contains("incomplet")||m.contains("webrtc absent"))return "integrite_moteur";
  if(m.startsWith("moteur · agp")||m.startsWith("moteur · gradle"))return "processus_moteur";
  return "erreur_moteur";
 }
 static String label(String code){switch(code){
  case "arret_demande":return "Arrêt de la compilation demandé";
  case "protection_systeme":return "Protection mémoire ou thermique Android";
  case "interruption":return "Exécution interrompue";
  case "memoire_depart":return "Mémoire disponible insuffisante pour JVM 2 Go";
  case "memoire_non_verifiee":return "Mémoire non vérifiable";
  case "configuration_jvm":return "Configuration JVM non conforme";
  case "stockage":return "Stockage disponible insuffisant";
  case "delai_moteur":return "Délai du moteur dépassé";
  case "kotlin":return "Compilation Kotlin refusée";
  case "dex":return "Conversion DEX refusée";
  case "java":return "Compilation Java refusée";
  case "memoire_moteur":return "Mémoire du moteur insuffisante";
  case "integrite_moteur":return "Intégrité du moteur ou de l’APK refusée";
  case "processus_moteur":return "Gradle a quitté avec une erreur";
  default:return "Erreur moteur non classée";
 }}
 private BuildFailure(){}
}
