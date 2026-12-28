package fr.atelier.mobile;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
/** Fixed, bounded local console. Never pass arbitrary source, tokens or process stdout to it. */
final class ConsoleLines {
    static final int LIMIT=80,MAX_CHARS=16000;
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss",Locale.ROOT);
    private static final Map<String,String> CHECKPOINTS=pairs(
        "verification_cle","EN COURS | Contrôle de la clé et de la version","cle_ou_version_refusee","ERREUR | Clé ou version refusée",
        "essai_local_ou_espace_insuffisant","ATTENTE | Essai local ou espace disque insuffisant","modules","EN COURS | Contrôle des modules",
        "telechargement_source","EN COURS | Récupération des sources Drive","sauvegarde_source","EN COURS | Sauvegarde des sources",
        "source_sauvegardee","OK | Sources vérifiées et sauvegardées","compilation","EN COURS | Compilation Release",
        "apk_compile","OK | APK compilé","signature","EN COURS | Alignement et signature",
        "signature_refusee","ERREUR | Signature refusée · APK compilé conservé",
        "apk_signee_locale","OK | APK signé localement ; attente publication","publication","EN COURS | Dépôt APK sur Drive",
        "sauvegarde_apk","EN COURS | Sauvegarde de l'APK","publication_resultat","EN COURS | Dépôt du rapport",
        "publie","OK | APK signé, sources et rapport publiés","reconciliation","ATTENTION | Travail interrompu, rapport à vérifier",
        "refuse","ERREUR | Demande refusée");
    private static final Map<String,String> DURATIONS=pairs(
        "key","Clé et version","modules","Modules","source","Source Drive","backup_source","Sauvegarde source",
        "local_modules","Modules et source locaux","engine_prepare","Préparation moteur","gradle","Gradle (inclut Kotlin/Java)",
        "gradle_startup","Démarrage JVM/Gradle","gradle_plugin","Chargement plugin","gradle_config","Configuration Gradle","gradle_graph","Graphe des tâches","gradle_tasks","Tâches Gradle (inclut Kotlin/Java)",
        "kotlin","Kotlin","java","Java","compile","Compilation totale","alignment","Alignement","signature","Signature",
        "verify_apk","Vérification certificat","publish_apk","Dépôt APK","backup_apk","Sauvegarde APK");
    private static final Set<String> STAGES=new HashSet<>(Arrays.asList(
        "Bibliothèques natives du projet","Contrôle des classes en double","Contrôle des bibliothèques Android","Préparation du module","Configuration Android Release",
        "Fusion des ressources","Préparation des ressources","Analyse des ressources","Manifeste Android","Conversion DEX","Adaptation des dépendances","Ressources Android",
        "Compilation Kotlin My Babyphone","Compilation Kotlin","Fusion DEX des dépendances","Assemblage DEX","Assemblage APK Release",
        "Vérification des 78 bibliothèques","Extraction des bibliothèques Android","Compilation des 104 fichiers Kotlin","Classes Kotlin produites","Compilation Java intégrée",
        "Classes Java produites","Chargement du plugin Android","Plugin chargé · préparation du SDK","Préparation des tâches Release","Exécution des tâches Release",
        "Initialisation de la JVM","Initialisation de Gradle","Extraction du plugin Android","Moteur vérifié · Gradle 8.13 · Kotlin 2.0.21","Démarrage Gradle","Essai Gradle · deux workers","Essai Gradle · quatre workers","Protection thermique/mémoire · pause du palier quatre","Gradle · workers confirmés : 4","Essai quatre workers interrompu · retour à deux workers","Essai parallèle interrompu · retour à un worker","Gradle · un worker (mode stable)","Gradle · workers confirmés : 1","Gradle · workers confirmés : 2","Essai deux workers interrompu · retour à un worker","JVM 2 Go et parallèle vérifiés","Cache des tâches Gradle · mode sélectif","Cache Gradle du projet indisponible · mode temporaire","Cache Gradle du projet réutilisé","Cache Gradle du projet initialisé",
        "Préparation du module Android","Préparation de la mise à jour","Contrôle de la clé et de la version installée","Connexion à Relais-OPPO","ZIP vérifié · préparation My Babyphone",
        "Moteur local installé · modules vérifiés","Sources identiques · APK vérifié","Drive · sources puis APK","Contrôle des sources et du dernier APK","Vérification du paquet","Signature et vérification de My Babyphone","Sauvegarde de l’APK sur Drive","Sauvegarde source · copie Drive vérifiée","Sauvegarde source · transfert vérifié","Sauvegarde APK · copie Drive vérifiée","Sauvegarde APK · transfert vérifié","Source · cache différentiel vérifié","Atelier · 40 bibliothèques locales vérifiées","Atelier · archive DEX vérifiée et conservée","Cache DEX commun · conversion nécessaire","Cache DEX commun · dépendances conservées","APK signé local · prêt à installer","APK local conservé dans la zone de reprise · installation différée","APK · taille et SHA-256 Drive vérifiés · sans retéléchargement"));
    private static Map<String,String> pairs(String... values){Map<String,String> m=new HashMap<>();for(int i=0;i<values.length;i+=2)m.put(values[i],values[i+1]);return Collections.unmodifiableMap(m);}
    static String checkpoint(String phase){return CHECKPOINTS.get(phase);}
    static String stage(String message){
        if(STAGES.contains(message))return "INFO | "+message;
        if(message!=null&&(message.matches("Candidat · tâche [A-Za-z][A-Za-z0-9]{0,62}")||message.equals("Candidat · classes identiques DEX réutilisé")||message.equals("Candidat · classes différentes DEX normal")||message.equals("Bouncy Castle · 4 archives DEX réutilisées")))return "INFO | "+message;
        if(message!=null&&message.matches("(Sources|Bibliothèques|DEX|Gradle et Java|Android 36|Plugin Android|Outils Termux) · réseau [0-9,]+ / [0-9,]+ Mio · (évités [0-9,]+ Mio · )?[0-9,—]+/[0-9,—]+/[0-9,—]+ Mio/s \\(bloc/moy/max\\)"))return "INFO | "+message;
        if(message!=null&&message.matches("Cache DEX commun · ([1-9]|[1-9][0-9]|1[01][0-9]|12[0-8]) archives vérifiées réutilisées"))return "INFO | "+message;
        if(message!=null&&message.matches("Cache des tâches Gradle · [0-8] réutilisées"))return "INFO | "+message;
        if(message!=null&&message.matches("(Lecture des sources|Alignement et signature) · [a-z][a-z0-9-]{0,62}"))return "INFO | "+message;
        if(message!=null&&message.matches("(Java et Gradle|Plugin Android) · (cache vérifié|cache préparé) · [0-9]{1,8} ms|(Java et Gradle|Plugin Android) · extraction sûre de secours"))return "INFO | "+message;
        return null;
    }
    static String duration(String phase,long ms){String label=DURATIONS.get(phase);return label!=null&&ms>=0&&ms<=86400000L?"OK | "+label+" : "+String.format(Locale.FRANCE,"%.2f s",ms/1000.0):null;}
    private static String shortDuration(long ms){long sec=(ms+500)/1000;return sec>=60?sec/60+" min "+sec%60+" s":sec+" s";}
    static String summary(long compile,int workers,int hits,int heap){
        if(compile<0||compile>86400000L)return null;
        String result="OK | Bilan : "+shortDuration(compile);
        if(heap>=1800&&heap<=2048)result+=" · JVM "+(heap/1000)+" "+String.format(Locale.ROOT,"%03d",heap%1000)+" Mio";
        if(workers==1||workers==2)result+=" · "+workers+" worker"+(workers==2?"s":"");
        if(hits>=0&&hits<=8)result+=" · cache "+hits;
        return result;
    }
    static String startupSummary(long startup){return startup>=0&&startup<=86400000L?"INFO | Démarrage Gradle : "+shortDuration(startup):null;}
    static String append(String previous,String event,long wall,ZoneId zone){
        if(event==null||event.isEmpty()||event.length()>160||event.contains("\n")||event.contains("\r"))return previous;
        if(previous==null||previous.length()>MAX_CHARS)previous="";
        String[] old=previous.isEmpty()?new String[0]:previous.split("\n");
        if(old.length>0&&old[old.length-1].endsWith(" "+event))return previous; // no repeating poll messages
        String line=CLOCK.format(Instant.ofEpochMilli(wall).atZone(zone))+"  "+event;
        StringBuilder next=new StringBuilder();for(int i=Math.max(0,old.length-LIMIT+1);i<old.length;i++)next.append(old[i]).append('\n');
        return next.append(line).toString();
    }
    /** Display only the latest non-empty event without altering the journal. */
    static String latest(String history){
        if(history==null||history.isEmpty())return "";
        int end=history.length();
        while(end>0&&history.charAt(end-1)=='\n')end--;
        if(end==0)return "";
        int start=history.lastIndexOf('\n',end-1)+1;
        return alignColumns(history.substring(start,end));
    }
    /** Reverse presentation only; keep persisted insertion order and timestamps unchanged. */
    static String newestFirst(String history){
        if(history==null||history.isEmpty())return "";
        List<String> lines=Arrays.asList(history.split("\n"));Collections.reverse(lines);
        return String.join("\n",lines);
    }
    /** Format only known event rows. The persisted journal stays unchanged. */
    private static final java.util.regex.Pattern EVENT_ROW=java.util.regex.Pattern.compile(
        "^([0-9]{2}:[0-9]{2}:[0-9]{2})  (INFO|OK|EN COURS|ATTENTION|ATTENTE|ERREUR) \\| (.*)$");
    static String alignColumns(String history){
        if(history==null||history.isEmpty())return "";
        String[] lines=history.split("\n",-1);
        for(int i=0;i<lines.length;i++){
            java.util.regex.Matcher m=EVENT_ROW.matcher(lines[i]);
            if(m.matches()){
                String status=m.group(2);
                switch(status){
                    case "INFO":status="i";break;
                    case "EN COURS":status="...";break;
                    case "ATTENTION":status="!";break;
                    case "ATTENTE":status="◷";break;
                    case "ERREUR":status="x";break;
                    case "OK":status="✓";break;
                }
                String cell=status.length()==1?" "+status+" ":status;
                lines[i]=m.group(1)+" "+cell+" "+m.group(3);
            }
        }
        return String.join("\n",lines);
    }
    private ConsoleLines(){}
}
