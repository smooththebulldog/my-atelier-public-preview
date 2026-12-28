package fr.atelier.mobile;
public class Policy140{
 public static void main(String[] args){
  String sha="a".repeat(64);
  LocalReleasePolicy.check("fr.atelier.mobile",139,140,"0.5.91",sha,sha);
  try{LocalReleasePolicy.check("fr.atelier.mobile",140,140,"0.5.91",sha,sha);throw new AssertionError("réinstallation");}catch(IllegalArgumentException expected){}
  if(ActivityConsoleLines.engine("cache_verifie")==null||ActivityConsoleLines.progress("engine",1,100,1,1)==null||ActivityConsoleLines.engine("secret arbitraire")!=null)throw new AssertionError("console");
  if(ActivityConsoleLines.progress("engine",101,100,1,1)!=null)throw new AssertionError("progression invalide");
  System.out.println("4 contrôles version et console 140 réussis");
 }
}
