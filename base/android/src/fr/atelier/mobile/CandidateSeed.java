package fr.atelier.mobile;
import java.nio.file.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** Recreate only the pinned, precomputed Gradle classpath transformations in the isolated candidate cache. */
final class CandidateSeed {
 static void restore(Path zip,String sha,Path out,Path maven,InputStream entries,InputStream originals)throws IOException{
  Map<String,String> wanted=CandidateArchive.manifest(entries);
  CandidateArchive.extract(zip,sha,out,wanted::containsKey,320L*1024*1024);
  CandidateArchive.requireMaven(out,wanted);
  long remaining=150L*1024*1024;Set<String> seen=new HashSet<>();
  try(BufferedReader r=new BufferedReader(new InputStreamReader(originals,StandardCharsets.UTF_8))){for(String line;(line=r.readLine())!=null;){
   String[] p=line.split("\t",-1);if(line.length()>600||p.length!=3||!p[0].matches("[a-f0-9]{64}")||!p[1].matches("[a-f0-9]{32}/transformed/original/[A-Za-z0-9_.+\\-]+\\.jar")||!p[2].matches("[A-Za-z0-9_./+\\-]+\\.jar")||seen.size()>=200||!seen.add(p[1])||wanted.containsKey(p[1]))throw new IOException("Manifeste transformations invalide");
   for(String segment:p[2].split("/",-1))if(segment.isEmpty()||segment.equals(".")||segment.equals(".."))throw new IOException("Chemin Maven refusé");
   Path origin=maven.resolve(p[2]),dest=CandidateArchive.target(out,p[1]);
   if(!Files.isRegularFile(origin,LinkOption.NOFOLLOW_LINKS)||!p[0].equals(ModuleCache.hash(origin))||(remaining-=Files.size(origin))<0)throw new IOException("Original transformation non vérifié");
   Files.copy(origin,dest);if(!p[0].equals(ModuleCache.hash(dest)))throw new IOException("Copie transformation altérée");
  }}
  if(seen.isEmpty())throw new IOException("Originaux transformations absents");
 }
 private CandidateSeed(){}
}
