package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;
public class CandidateProjectDexTest {
 public static void main(String[] args)throws Exception{Path root=Files.createTempDirectory("project-dex-proof");Path assets=Path.of(args[0]);try{
  for(String n:new String[]{"auto","mirror"}){Path d=Files.createDirectory(root.resolve(n));CandidateProjectDex.extract(d,n,x->Files.newInputStream(assets.resolve(x)));try(ZipFile zip=new ZipFile(d.resolve("candidate-project-dex.zip").toFile())){long count=zip.stream().filter(e->e.getName().startsWith("out/")&&!e.isDirectory()).count();if(count!=(n.equals("auto")?39:56)||zip.getEntry("classes.sha256")==null)throw new AssertionError("empreintes/classes attendues");}}
  try{CandidateProjectDex.extract(Files.createDirectory(root.resolve("bad")),"auto",n->{byte[] a=Files.readAllBytes(assets.resolve(n));a[a.length-1]^=1;return new ByteArrayInputStream(a);});throw new AssertionError("archive altérée acceptée");}catch(IOException expected){}
  try{CandidateProjectDex.extract(Files.createDirectory(root.resolve("short")),"mirror",n->new ByteArrayInputStream(new byte[0]));throw new AssertionError("archive incomplète acceptée");}catch(IOException expected){}
  try{CandidateProjectDex.extract(Files.createDirectory(root.resolve("other")),"other",n->new ByteArrayInputStream(new byte[0]));throw new AssertionError("projet non autorisé");}catch(IOException expected){}
  System.out.println("Auto et Mirror : archives de preuve exactes, altération/troncature/autre projet refusés");
 }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
