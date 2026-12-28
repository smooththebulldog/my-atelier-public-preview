package fr.atelier.mobile;
import java.nio.file.*;import java.io.*;import java.util.*;import java.util.zip.*;
public class CandidateSeedTest {
 public static void main(String[] args)throws Exception{
  Path r=Files.createTempDirectory("seed-check"),out=Files.createDirectory(r.resolve("restored"));
  try(InputStream files=Files.newInputStream(Paths.get(args[1]));InputStream originals=Files.newInputStream(Paths.get(args[2]))){
   CandidateSeed.restore(Paths.get(args[0]),"8293ef158b2c641459fa94e05af539468036f43de225733a775ba09a21e07c82",out,Paths.get(args[3]),files,originals);
   try(var s=Files.walk(out)){long n=s.filter(Files::isRegularFile).count();if(n!=1962)throw new AssertionError("seed incomplete "+n);System.out.println("Seed exact : "+n+" fichiers, dont 109 originaux reconstruits");}
  }finally{try(var s=Files.walk(r)){for(Path p:s.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
  Path x=Files.createTempDirectory("seed-reject");try{Path m=Files.createDirectory(x.resolve("maven"));Path z=x.resolve("s.zip");try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(z))){zip.putNextEntry(new ZipEntry("f"));zip.write(42);zip.closeEntry();}String h=ModuleCache.hash(z);try{CandidateSeed.restore(z,h,Files.createDirectory(x.resolve("bad")),m,new ByteArrayInputStream(("0".repeat(64)+"  f\n").getBytes()),new ByteArrayInputStream("".getBytes()));throw new AssertionError("Tampered seed accepted");}catch(IOException expected){}System.out.println("Altération refusée");}finally{try(var s=Files.walk(x)){for(Path p:s.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
