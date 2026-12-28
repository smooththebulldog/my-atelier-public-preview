package fr.atelier.mobile;
import java.io.*;
import java.util.regex.*;
/** Pure selection rule. Fast assembly never means full source compatibility. */
final class EngineSelectorPolicy {
 static final String AUTO="auto", OLD="8.13", NEW="9.9.4";
 static boolean mode(String value){return AUTO.equals(value)||OLD.equals(value)||NEW.equals(value);}
 static boolean measured(long ms){return ms>=1000&&ms<=24L*60*60*1000;}
 static String choose(String mode,boolean full,boolean ready,boolean blocked,long old,long candidate){
  if(OLD.equals(mode)||!full||!ready||blocked)return OLD;
  if(NEW.equals(mode))return NEW;
  // Require a useful 10% margin and two comparable measurements; unknown is conservative.
  return measured(old)&&measured(candidate)&&candidate*100<=old*90?NEW:OLD;
 }
 static boolean fallbackAllowed(String category){return "processus_moteur".equals(category)||"java".equals(category)||"dex".equals(category)||"kotlin".equals(category)||"erreur_moteur".equals(category);}
 private static String once(String input,Pattern p,String value)throws IOException{Matcher m=p.matcher(input);if(!m.find())throw new IOException("Moteur · version recette absente");int a=m.start(),b=m.end();if(m.find())throw new IOException("Moteur · version recette ambigue");return input.substring(0,a)+value+input.substring(b);}
 static String releaseRecipe(String source,long code,String version)throws IOException{
  if(source==null||source.length()>65536||code<1||code>2100000000L||version==null||!version.matches("[A-Za-z0-9._-]{1,60}"))throw new IOException("Moteur · version recette invalide");
  String result=once(source,Pattern.compile("\\bversionCode\\s+[0-9]+\\b"),"versionCode "+code);return once(result,Pattern.compile("\\bversionName\\s+'[A-Za-z0-9._-]+'"),"versionName '"+version+"'");
 }
 private EngineSelectorPolicy(){}
}
