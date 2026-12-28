package fr.atelier.mobile;
import java.nio.file.*;import java.io.*;import java.util.*;import java.util.zip.*;
public class CandidateSdkArchiveTest {
 public static void main(String[] args)throws Exception{
  Path archive=Paths.get(args[0]),out=Files.createTempDirectory("candidate-sdk-test");
  String hash="840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d";
  try{
   CandidateArchive.extract(archive,hash,out,n->n.startsWith("android-37.0/"),200L*1024*1024);
   if(!Files.isRegularFile(out.resolve("android-37.0/android.jar")))throw new AssertionError("SDK absent");
   try(ZipFile z=new ZipFile(archive.toFile())){long files=z.stream().filter(e->!e.isDirectory()&&e.getName().startsWith("android-37.0/")).count();try(var s=Files.walk(out)){if(s.filter(Files::isRegularFile).count()!=files)throw new AssertionError("SDK incomplet");}System.out.println("SDK officiel extrait : "+z.size()+" entrées, "+files+" fichiers");}
   Path synthetic=out.resolve("archive-test.zip");try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(synthetic))){for(int i=0;i<8193;i++){z.putNextEntry(new ZipEntry("f"+i));z.closeEntry();}}
   try{CandidateArchive.extract(synthetic,ModuleCache.hash(synthetic),Files.createDirectory(out.resolve("refus")),n->true,100000);throw new AssertionError("Limite standard affaiblie");}catch(IOException expected){if(!"Trop d’entrées".equals(expected.getMessage()))throw expected;}
   System.out.println("Limite standard intacte : 8193 entrées refusées");
  }finally{try(var s=Files.walk(out)){for(Path p:s.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
