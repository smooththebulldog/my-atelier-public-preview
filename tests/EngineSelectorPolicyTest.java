package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;
public class EngineSelectorPolicyTest {
 static void expect(String engine,String mode,boolean full,boolean ready,boolean blocked,long old,long candidate){if(!engine.equals(EngineSelectorPolicy.choose(mode,full,ready,blocked,old,candidate)))throw new AssertionError(mode+" "+old+"/"+candidate);}
 public static void main(String[] args)throws Exception {
  expect("9.9.4","auto",true,true,false,1242514,866227); // real Auto measurements
  expect("8.13","auto",true,true,false,268699,520541); // old Chrome faster
  expect("8.13","auto",true,true,false,270957,268961); // marginal difference
  expect("8.13","auto",true,true,false,0,500000); // no comparable prior
  expect("8.13","auto",false,true,false,900000,1000); // fast proof alone insufficient
  expect("8.13","9.9.4",false,true,false,900000,1000);
  expect("8.13","9.9.4",true,false,false,900000,1000);
  expect("8.13","auto",true,true,true,900000,1000);
  expect("8.13","8.13",true,true,false,900000,1000);
  expect("9.9.4","9.9.4",true,true,false,0,0);
  String orig=Files.readString(Path.of(args[0]));String out=EngineSelectorPolicy.releaseRecipe(orig,35,"0.1.34-auto-personal");if(!out.contains("versionCode 35")||!out.contains("versionName '0.1.34-auto-personal'")||out.contains("versionCode 34"))throw new AssertionError("version not replaced");
  for(String bad:new String[]{"x'; evil()", "1\n2", ""})try{EngineSelectorPolicy.releaseRecipe(orig,35,bad);throw new AssertionError("bad version accepted");}catch(IOException expected){}
  try{EngineSelectorPolicy.releaseRecipe(orig+"\nversionCode 99",35,"0.1.34");throw new AssertionError("duplicate code accepted");}catch(IOException expected){}
  if(EngineSelectorPolicy.fallbackAllowed("protection_systeme")||EngineSelectorPolicy.fallbackAllowed("arret_demande")||EngineSelectorPolicy.fallbackAllowed("integrite_moteur"))throw new AssertionError("unsafe fallback");
  if(!EngineSelectorPolicy.fallbackAllowed("processus_moteur"))throw new AssertionError("compatibility fallback missing");
  System.out.println("Sélecteur : mesures, compatibilité, modes, limites et versions contrôlés");
 }
}
