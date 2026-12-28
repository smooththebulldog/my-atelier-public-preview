package fr.atelier.mobile;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Consumer;

/** Private local Gradle cache. A missing or invalid seal is never accepted. */
final class VerifiedTasks implements AutoCloseable {
 private final FileChannel channel;
 private final Path entries;
 private final Consumer<String> log;
 private VerifiedTasks(FileChannel ch,Path p,Consumer<String> report){channel=ch;entries=p;log=report;}
 static String namespace(Path root,String project,String tools)throws IOException{
  try {
   MessageDigest md=MessageDigest.getInstance("SHA-256");
   md.update(("v155/"+project+"/"+tools).getBytes(StandardCharsets.UTF_8));
   for(String name:new String[]{"settings.gradle","build.gradle","atelier-dex-cache.gradle","gradle.properties"}){
    Path p=root.resolve(name);
    if(!Files.exists(p))continue;
    String text=Files.readString(p,StandardCharsets.UTF_8);
    if(name.equals("gradle.properties"))text=text.replaceAll("(?m)^android\\.aapt2FromMavenOverride=.*$","aapt2-bundled");
    md.update((name+"="+text+"\0").getBytes(StandardCharsets.UTF_8));
   }
   return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,md.digest()));
  }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 static VerifiedTasks start(Path base,Path root,String project,String tools,Map<String,String> env,Consumer<String> report)throws IOException{
  return open(base,root,project,tools,env,report,3200L*1024*1024);
 }
 static VerifiedTasks open(Path base,Path root,String project,String tools,Map<String,String> env,Consumer<String> report,long reserve)throws IOException{
  if(base==null)return null;
  long before=System.nanoTime();
  Consumer<String> log=report==null?s->{}:report;
  FileChannel channel=null;
  try {
   Path dir=Files.createDirectories(base.resolve("tasks155").resolve(namespace(root,project,tools)));
   if(dir.toFile().getUsableSpace()<reserve)return null;
   channel=FileChannel.open(dir.resolve("lease"),StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
   if(channel.tryLock()==null)return null;
   Path entries=dir.resolve("entries");
   if(Files.exists(entries,LinkOption.NOFOLLOW_LINKS)&&!CandidateCacheProof.verify(entries)){
    Files.move(entries,dir.resolve("invalid-"+UUID.randomUUID()),StandardCopyOption.ATOMIC_MOVE);
    log.accept("Cache non vérifié · recalcul");
   }
   Files.createDirectories(entries);
   Files.deleteIfExists(entries.resolve("atelier-candidate-cache.sha256"));
   env.put("ATELIER_TASK_DIR",entries.toAbsolutePath().toString());
   log.accept("Contrôle du cache · "+(System.nanoTime()-before)/1000000+" ms");
   VerifiedTasks result=new VerifiedTasks(channel,entries,log);channel=null;
   return result;
  }catch(IOException|OverlappingFileLockException unavailable){return null;}
  finally{if(channel!=null)channel.close();}
 }
 static void configure(Path root)throws IOException{
  Files.writeString(root.resolve("settings.gradle"),"\nbuildCache { local { directory = new File(System.getenv('ATELIER_TASK_DIR')) } }\n",StandardOpenOption.APPEND);
  Files.writeString(root.resolve("build.gradle"),TaskCachePolicy.script(),StandardOpenOption.APPEND);
  Files.writeString(root.resolve("gradle.properties"),"\norg.gradle.caching=true\n",StandardOpenOption.APPEND);
 }
 void commit(){
  long before=System.nanoTime();
  try{CandidateCacheProof.seal(entries);log.accept("Empreintes du cache · "+(System.nanoTime()-before)/1000000+" ms");}catch(IOException e){log.accept("Cache non conservé · recalcul au prochain lancement");}
 }
 public void close(){try{channel.close();}catch(IOException ignored){}}
}
