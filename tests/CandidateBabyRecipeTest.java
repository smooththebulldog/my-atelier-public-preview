package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.util.*;
public class CandidateBabyRecipeTest {
 public static void main(String[] args)throws Exception {
  Path root=Files.createTempDirectory("baby-recipe-proof");
  try{
   if(!CandidateBabyRecipe.allowed("REDACTED_REFERENCE_0023",22198972))throw new AssertionError("pinned source rejected");
   if(CandidateBabyRecipe.allowed("REDACTED_REFERENCE_0023",22198971)||CandidateBabyRecipe.allowed("other",22198972))throw new AssertionError("wrong input accepted");
   CandidateBabyRecipe.extract(Path.of(args[0]),root);
   try(var libs=Files.list(root.resolve("libs"))){if(libs.count()!=78)throw new AssertionError("78 libraries required");}
   if(!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml"))||Files.exists(root.resolve("build.gradle")))throw new AssertionError("source layout invalid");
   CandidateBabyRecipe.verifyArtifact(Path.of(args[1]));
   Path tampered=root.resolve("tampered.apk");Files.copy(Path.of(args[1]),tampered);try(RandomAccessFile f=new RandomAccessFile(tampered.toFile(),"rw")){f.seek(100);f.write(f.readByte()^1);}
   try{CandidateBabyRecipe.verifyArtifact(tampered);throw new AssertionError("modified APK accepted");}catch(IOException expected){}
   System.out.println("78 bibliothèques et APK Babyphone exacts ; archive altérée, mauvais ID et taille refusés");
  }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
