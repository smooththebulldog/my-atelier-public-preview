package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.security.*;

/** Repack real locked references, and prove that only the new exact digest can be selected. */
public final class SourceReferenceArchiveTest {
 interface Extract {void run(byte[] zip,Path p,String sha)throws Exception;}
 static String sha(byte[] b)throws Exception{return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(b)));}
 static void check(boolean yes){if(!yes)throw new AssertionError();}
 static byte[] repack(byte[] b,String altered)throws Exception{
  var buffer=new ByteArrayOutputStream();
  try(var in=new ZipInputStream(new ByteArrayInputStream(b));var out=new ZipOutputStream(buffer)){
   out.setComment("source-reference-test");
   for(ZipEntry e;(e=in.getNextEntry())!=null;){
    out.putNextEntry(new ZipEntry(e.getName()));byte[] data=in.readAllBytes();
    if(e.getName().equals(altered)&&data.length>0)data[0]^=1;
    out.write(data);out.closeEntry();
   }
  }
  return buffer.toByteArray();
 }
 static void run(Path root,String name,String archive,String old,Extract extractor)throws Exception{
  byte[] original=Files.readAllBytes(Path.of(archive));check(sha(original).equals(old));
  byte[] revised=repack(original,"");String next=sha(revised);check(!next.equals(old));
  Path a=Files.createDirectory(root.resolve(name+"-actual"));extractor.run(revised,a,next);check(Files.isRegularFile(a.resolve("src/main/AndroidManifest.xml")));
  try{extractor.run(revised,Files.createDirectory(root.resolve(name+"-bad")),old);throw new AssertionError("old digest accepted");}catch(IOException expected){}
 }
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("source-reference-proof");
  try{
   run(root,"gpt",args[0],GptTvRecipe.SOURCE,GptTvRecipe::extract);
   run(root,"chrome",args[1],ChromeRecipe.SOURCE,ChromeRecipe::extract);
   run(root,"mirror",args[2],MirrorRecipe.SOURCE,MirrorRecipe::extract);
   run(root,"meteo",args[3],MeteoRecipe.SOURCE,MeteoRecipe::extract);
   Path libs=Path.of(args[6],"opel-test");
   run(root,"opel",args[4],OpelRecipe.RELEASE_SOURCE,(z,r,h)->OpelRecipe.preparePinned(z,r,n->Files.newInputStream(libs.resolve(n)),h));
   PortableRecipe p=PortableRecipe.callProtect();
   run(root,"call",args[5],p.sha,(z,r,h)->new PortableRecipe(p.project,p.name,p.pkg,p.sourceId,h,p.cert,p.alias,p.keyFile,p.minSdk,p.targetSdk,p.baseCode).extract(z,r));
   byte[] meteo=repack(Files.readAllBytes(Path.of(args[3])),MeteoRecipe.DEPENDENCIES[0][0]);
   try{MeteoRecipe.extract(meteo,Files.createDirectory(root.resolve("meteo-bad-library")),sha(meteo));throw new AssertionError("changed dependency accepted");}catch(IOException expected){}
   byte[] baby=repack(Files.readAllBytes(Path.of(args[7])),"");
   try(var list=Files.newInputStream(Path.of(args[6],"baby-files.txt"))){BabySources.validate(baby,list);}
   byte[] badBaby=repack(Files.readAllBytes(Path.of(args[7])),"src/main/AndroidManifest.xml");
   try(var list=Files.newInputStream(Path.of(args[6],"baby-files.txt"))){BabySources.validate(badBaby,list);throw new AssertionError("changed baby manifest accepted");}catch(IOException expected){}
   System.out.println("SourceReferenceArchiveTest: six actual compatible archives repacked, old hashes rejected, locked Météo dependency and Babyphone manifest remain protected");
  }finally{try(var tree=Files.walk(root)){for(Path p:tree.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
