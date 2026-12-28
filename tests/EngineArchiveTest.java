package fr.atelier.mobile;
import java.nio.file.*;
import java.util.*;
import java.io.*;
public class EngineArchiveTest {
 public static void main(String[] args)throws Exception {
  Path root=Files.createTempDirectory("engine-archive-test");
  byte[] bytes=new byte[2*1024*1024+151];new Random(140).nextBytes(bytes);
  Path reference=root.resolve("reference");Files.write(reference,bytes);
  String hash=ModuleCache.hash(reference);Path output=root.resolve("engine.zip");
  try{NextEngineArchive.read(output,bytes.length,hash,(s,n)->{if(s>0)throw new IOException("coupure");return Arrays.copyOfRange(bytes,s,s+n);});throw new AssertionError("coupure non détectée");}catch(IOException expected){}
  if(Files.exists(output))throw new AssertionError("archive partielle publiée");
  NextEngineArchive.read(output,bytes.length,hash,(s,n)->{if(s==0)throw new AssertionError("reprise perdue");return Arrays.copyOfRange(bytes,s,s+n);});
  if(!ModuleCache.hash(output).equals(hash))throw new AssertionError("empreinte");
  NextEngineArchive.read(output,bytes.length,hash,(s,n)->{throw new AssertionError("téléchargement répété");});
  Path bad=root.resolve("bad.zip");try{NextEngineArchive.read(bad,bytes.length,hash,(s,n)->new byte[n]);throw new AssertionError("mauvaise empreinte acceptée");}catch(IOException expected){}
  if(Files.exists(bad))throw new AssertionError("archive altérée publiée");
  Path joined=root.resolve("joined.zip");Path a=root.resolve("a"),b=root.resolve("b");Files.write(a,Arrays.copyOfRange(bytes,0,100));Files.write(b,Arrays.copyOfRange(bytes,100,bytes.length));
  NextEngineArchive.join(joined,bytes.length,hash,List.of(a,b));
  if(!ModuleCache.hash(joined).equals(hash))throw new AssertionError("assemblage altéré");
  System.out.println("6 contrôles archive moteur réussis");
 }
}
