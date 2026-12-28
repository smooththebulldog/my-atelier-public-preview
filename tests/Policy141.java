package fr.atelier.mobile;
public class Policy141{
 public static void main(String[] args){
  String sha="a".repeat(64);LocalReleasePolicy.check("fr.atelier.mobile",140,141,"0.5.92",sha,sha);
  try{LocalReleasePolicy.check("fr.atelier.mobile",141,141,"0.5.92",sha,sha);throw new AssertionError("réinstallation");}catch(IllegalArgumentException expected){}
  if(ActivityConsoleLines.engine("pause")==null||ActivityConsoleLines.engine("pause_demandee")==null||ActivityConsoleLines.progress("engine",1,100,1,1)==null)throw new AssertionError("console");
  System.out.println("Version 141, pause et console validées");
 }
}
