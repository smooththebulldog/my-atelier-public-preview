package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Optional official SDK; never executes its content. Archive identity is pinned in app sources. */
final class HomeSdkCache {
 static final int SIZE=32318797;
 static final String SHA="239d1f20434a777b407be130e218043829654bf930edcf9cc6cb132079d3f275";
 static final String DRIVE_ID="REDACTED_REFERENCE_0007";
 static final String NAME="Google-Home-SDK-1.12.0-cache.zip";
 static final Map<String,String> FILES=Map.ofEntries(
  Map.entry("com/google/android/gms/play-services-home-types/17.12.0/play-services-home-types-17.12.0.aar","d7c4ae36b5b4b22f7ae1b6472f442475d4f48819e6ee276978d4b4f42de799b7"),
  Map.entry("com/google/android/gms/play-services-home-types/17.12.0/play-services-home-types-17.12.0.pom","ee0a028efb357d727938761597fb93c277d466d2f9d71ebfabab74e2d00b2a75"),
  Map.entry("com/google/android/gms/play-services-home-types/maven-metadata.xml","229e93661a2843796ed5a6a6c1adca01b52926368c2d006ff9cecca09a281509"),
  Map.entry("com/google/android/gms/play-services-home/17.12.0/play-services-home-17.12.0.aar","ab238519e7655d16b08ce4228750a0d3e09ab300c00b63c65d7a88711bdb22d5"),
  Map.entry("com/google/android/gms/play-services-home/17.12.0/play-services-home-17.12.0.pom","244c60d7e7947f908d71a4c47d66b06d2d057e889b740986501a9682b9edd2d2"),
  Map.entry("com/google/android/gms/play-services-home/maven-metadata.xml","a240ba5881656441cebe4f793153e426c78f76fcd47cecd2e86d3db2758ba4f8")
 );
 static boolean ready(Path base){
  try{
   Path tree=base.resolve("maven");
   if(!Files.isDirectory(tree,LinkOption.NOFOLLOW_LINKS))return false;
   int count=0;
   try(var paths=Files.walk(tree)){
    for(Path p:paths.toArray(Path[]::new)){
     if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))continue;
     String name=tree.relativize(p).toString();
     if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!FILES.containsKey(name)||!FILES.get(name).equals(ModuleCache.hash(p)))return false;
     count++;
    }
   }
   return count==FILES.size();
  }catch(Exception e){return false;}
 }
 private static void remove(Path p)throws IOException{
  if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))return;
  try(var paths=Files.walk(p)){for(Path child:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.delete(child);}
 }
 static synchronized void install(Path zip,Path base)throws IOException{
  if(!Files.isRegularFile(zip,LinkOption.NOFOLLOW_LINKS)||Files.size(zip)!=SIZE||!SHA.equals(ModuleCache.hash(zip)))throw new IOException("Empreinte SDK Home incorrecte");
  if(ready(base))return;
  Files.createDirectories(base);
  if(!Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS))throw new IOException("Cache SDK invalide");
  Path stage=Files.createTempDirectory(base,"home-sdk-");
  try{
   Set<String> seen=new HashSet<>();long bytes=0;
   try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip)))){
    for(ZipEntry e;(e=in.getNextEntry())!=null;){
     if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
     String name=e.getName();
     if(e.isDirectory()||!seen.add(name)||(!FILES.containsKey(name)&&!"SDK-MANIFEST.json".equals(name)))throw new IOException("Entrée SDK Home inattendue");
     if("SDK-MANIFEST.json".equals(name)){int total=0;byte[] b=new byte[4096];for(int n;(n=in.read(b))!=-1;)if((total+=n)>65536)throw new IOException("Manifeste trop grand");continue;}
     Path p=stage.resolve(name);Files.createDirectories(p.getParent());
     try(OutputStream out=Files.newOutputStream(p,StandardOpenOption.CREATE_NEW)){
      byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if((bytes+=n)>34000000)throw new IOException("SDK trop grand");out.write(b,0,n);}
     }
     if(!FILES.get(name).equals(ModuleCache.hash(p)))throw new IOException("Fichier SDK modifié");
    }
   }
   if(!seen.containsAll(FILES.keySet())||!seen.contains("SDK-MANIFEST.json"))throw new IOException("SDK incomplet");
   Path target=base.resolve("maven");
   remove(target);Files.move(stage,target,StandardCopyOption.ATOMIC_MOVE);
   if(!ready(base))throw new IOException("SDK extrait non vérifié");
  }finally{remove(stage);}
 }
 private HomeSdkCache(){}
}
