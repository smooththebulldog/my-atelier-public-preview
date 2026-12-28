package fr.atelier.mobile;
public class Policy139 {
 static String sha="a".repeat(64);
 static void deny(String pkg,int code,String version,String digest) {
  try {LocalReleasePolicy.check(pkg,138,code,version,sha,digest);throw new AssertionError();}
  catch(IllegalArgumentException ok){}
 }
 public static void main(String[] args) {
  String id="fr.atelier.mobile";
  LocalReleasePolicy.check(id,138,139,"0.5.90",sha,sha);
  deny(id,138,"0.5.89",sha);
  deny("fr.atelier.other",139,"0.5.90",sha);
  deny(id,139,"0.5.91",sha);
  deny(id,139,"0.5.90","b".repeat(64));
  for(String action:new String[]{"salon-play","salon-pause","salon-level"})
   for(String state:new String[]{"pending","executing","home_accepted","home_heard","home_not_heard","home_unknown","refused"})
    if(ActivityConsoleLines.command(action,state,"local")==null)throw new AssertionError(state);
  System.out.println("Version, package, digest and salon labels OK");
 }
}
