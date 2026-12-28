package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.util.stream.Stream;
/** Integrity seal for one private, disposable Gradle candidate cache, never a signing key or source archive. */
final class CandidateCacheProof {
 private static final String SEAL="atelier-candidate-cache.sha256",PART=SEAL+".part";
 private static final long MAX_BYTES=760L*1024*1024,MAX_MANIFEST=4L*1024*1024;
 private static final int MAX_FILES=20000;
 private static final LinkOption NOFOLLOW=LinkOption.NOFOLLOW_LINKS;
 private static Map<String,String> inventory(Path root)throws IOException{
  if(!Files.isDirectory(root,NOFOLLOW))throw new IOException("Cache candidat absent");
  Map<String,String> result=new TreeMap<>();long bytes=0;
  try(Stream<Path> s=Files.walk(root)){Iterator<Path> i=s.iterator();while(i.hasNext()){
   Path p=i.next();if(p.equals(root))continue;String n=root.relativize(p).toString().replace(File.separatorChar,'/');
   if(Files.isSymbolicLink(p)||!n.matches("[A-Za-z0-9_./+$\\-]{1,512}"))throw new IOException("Cache candidat non sûr");
   if(Files.isDirectory(p,NOFOLLOW)){if(n.equals("init.d"))throw new IOException("Script cache interdit");continue;}
   if(!Files.isRegularFile(p,NOFOLLOW)||n.equals("gradle.properties")||n.equals("init.gradle")||n.equals("init.gradle.kts")||n.equals(PART))throw new IOException("Cache candidat non sûr");
   if(n.equals(SEAL))continue;
   if(result.size()>=MAX_FILES||(bytes+=Files.size(p))>MAX_BYTES)throw new IOException("Cache candidat trop volumineux");
   result.put(n,ModuleCache.hash(p));
  }}if(result.isEmpty())throw new IOException("Cache candidat vide");return result;
 }
 static boolean present(Path root){return Files.isRegularFile(root.resolve(SEAL),NOFOLLOW);}
 static boolean verify(Path root){try{
  Path proof=root.resolve(SEAL);if(!Files.isRegularFile(proof,NOFOLLOW)||Files.size(proof)>MAX_MANIFEST)return false;
  Map<String,String> expected=new TreeMap<>();try(BufferedReader r=Files.newBufferedReader(proof,StandardCharsets.UTF_8)){for(String line;(line=r.readLine())!=null;){if(expected.size()>=MAX_FILES||!line.matches("[a-f0-9]{64}  [A-Za-z0-9_./+$\\-]{1,512}")||expected.put(line.substring(66),line.substring(0,64))!=null)return false;}}
  return !expected.isEmpty()&&expected.equals(inventory(root));
 }catch(Exception e){return false;}}
 static void seal(Path root)throws IOException{
  Path proof=root.resolve(SEAL),part=root.resolve(PART);Map<String,String> map=inventory(root);
  try(BufferedWriter w=Files.newBufferedWriter(part,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){for(Map.Entry<String,String> x:map.entrySet()){w.write(x.getValue()+"  "+x.getKey());w.newLine();}}
  try{if(Files.size(part)>MAX_MANIFEST)throw new IOException("Manifeste cache trop volumineux");Files.move(part,proof,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(part);}
 }
 private CandidateCacheProof(){}
}
