package fr.atelier.mobile;
import java.util.*;
import java.util.regex.Pattern;
final class DriveConsentPolicy {
 static final List<String> SCOPES=Collections.unmodifiableList(Arrays.asList(
    "https://www.googleapis.com/auth/drive.readonly","https://www.googleapis.com/auth/drive.file"));
 private static final Pattern BEARER=Pattern.compile("[A-Za-z0-9_.~+/=-]{1,4096}");
 static String state(boolean ui, String access, Collection<String> grants){
    if(ui)return "consentement_google";
    if(grants==null||!grants.containsAll(SCOPES))return "portee_manquante";
    if(access==null||!BEARER.matcher(access).matches())return "jeton_invalide";
    return "pret";
 }
}
