package fr.atelier.mobile;
import java.text.Normalizer;
import java.util.Locale;
/** Search is local display-only; it can never grant a compilation or change its identity. */
final class ProjectSearch {
 static String normal(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();}
 static boolean matches(String name,String id,String query){String hay=normal(name+" "+id);for(String token:normal(query).split("\\s+"))if(!hay.contains(token))return false;return true;}
}
