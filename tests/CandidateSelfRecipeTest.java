package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.util.*;
public class CandidateSelfRecipeTest {
 public static void main(String[] args)throws Exception {
  if(!CandidateSelfRecipe.allowed("REDACTED_REFERENCE_0022",28051121)||!CandidateSelfRecipe.allowed("REDACTED_REFERENCE_0037",53519787))throw new AssertionError("pinned inputs rejected");
  if(CandidateSelfRecipe.allowed("other",53519787)||CandidateSelfRecipe.allowed("REDACTED_REFERENCE_0037",53519786))throw new AssertionError("bad input accepted");
  Path root=Files.createTempDirectory(Path.of(args[2]),"self-recipe-proof");
  try {CandidateSelfRecipe.extract(Path.of(args[0]),Path.of(args[1]),root);
   if(!Files.isRegularFile(root.resolve("base/android/AndroidManifest.xml"))||!Files.isRegularFile(root.resolve("base/runtime.sha256"))||Files.exists(root.resolve("base/build.gradle")))throw new AssertionError("invalid layout or untrusted build script extracted");
   try(var libs=Files.walk(root.resolve("atelier-libs"))){if(libs.filter(Files::isRegularFile).count()!=84)throw new AssertionError("84 distinct artefacts required");}
   if(args.length>3)CandidateSelfRecipe.verifyArtifact(Path.of(args[3]));
   System.out.println("Sources 151 et 87 références (84 chemins) vérifiées; autres entrées non autorisées refusées");
  }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
