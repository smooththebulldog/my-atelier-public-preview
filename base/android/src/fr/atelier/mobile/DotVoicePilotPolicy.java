package fr.atelier.mobile;
import java.text.Normalizer;
import java.util.Locale;
final class DotVoicePilotPolicy {
 static boolean matches(String input){
   if(input==null)return false;
   String s=Normalizer.normalize(input,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
       .replaceAll("\\bo\\s*\\.\\s*k\\s*\\.","ok")
       .replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");
   return s.equals("ok dot")||s.equals("okay dot");
 }
 static boolean retry(int sessions,long now,long deadline){return sessions<3&&now<deadline;}
 static boolean launch(boolean resumed,boolean focus,boolean keyguard,boolean deviceLocked,boolean chatgptHandler){
   return resumed&&focus&&!keyguard&&!deviceLocked&&chatgptHandler;
 }
}
