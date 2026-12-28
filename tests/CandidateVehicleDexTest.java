package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.util.*;
public class CandidateVehicleDexTest{
 public static void main(String[] args)throws Exception{Path root=Files.createTempDirectory("vehicle-dex-proof");Path assets=Path.of(args[0]);try{
  Path clean=Files.createDirectory(root.resolve("clean"));CandidateVehicleDex.extract(clean,n->Files.newInputStream(assets.resolve(n)));try(var s=Files.list(clean.resolve("candidate-bc-dex"))){if(s.count()!=4)throw new AssertionError("4 archives attendues");}
  Path tampered=Files.createDirectory(root.resolve("tampered"));try{CandidateVehicleDex.extract(tampered,n->{byte[] a=Files.readAllBytes(assets.resolve(n));a[a.length-1]^=1;return new ByteArrayInputStream(a);});throw new AssertionError("archive altérée acceptée");}catch(IOException expected){}
  Path truncated=Files.createDirectory(root.resolve("truncated"));try{CandidateVehicleDex.extract(truncated,n->new ByteArrayInputStream(new byte[0]));throw new AssertionError("archive partielle acceptée");}catch(IOException expected){}
  String[] sha={"0000000000000000000000000000000000000000000000000000000000000000","0000000000000000000000000000000000000000000000000000000000000000"};for(int i=0;i<2;i++){Path dir=Files.createDirectory(root.resolve("project"+i));CandidateArchive.extract(Path.of(args[i+1]),sha[i],dir,n->n.startsWith("app/src/main/"),4L*1024*1024);if(!Files.isRegularFile(dir.resolve("app/src/main/AndroidManifest.xml")))throw new AssertionError("manifest missing");if(Files.exists(dir.resolve("app/build.gradle")))throw new AssertionError("source script executed/extracted");}
  System.out.println("Deux archives sources, quatre DEX AGP9 vérifiés ; altération et troncature refusées, scripts exclus");
 }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
