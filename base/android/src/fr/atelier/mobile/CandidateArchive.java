package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.zip.*;
/** Verified archives, isolated extraction. Never overwrites existing data. */
final class CandidateArchive {
 private static final int MAX_ENTRIES=8192;
 // Only the pinned official SDK 37.0 archive has 11384 entries; other archives retain the original limit.
 private static final String SDK37_SHA="840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d";
 private static final int SDK37_MAX_ENTRIES=12000;
 private static void verified(Path z,String sha)throws IOException{
  if(!sha.matches("[0-9a-f]{64}")||!Files.isRegularFile(z,LinkOption.NOFOLLOW_LINKS)||!sha.equals(ModuleCache.hash(z)))throw new IOException("Archive candidat non vérifiée");
 }
 private static String safeName(String name)throws IOException{
  String n=name.endsWith("/")?name.substring(0,name.length()-1):name;
  if(n.isEmpty()||n.startsWith("/")||n.contains("\\")||n.indexOf(':')>=0||n.indexOf('\0')>=0)throw new IOException("Chemin archive refusé");
  for(String x:n.split("/",-1))if(x.isEmpty()||x.equals(".")||x.equals(".."))throw new IOException("Chemin archive refusé");return n;
 }
 static Path target(Path root,String n)throws IOException{
  Path r=root.toAbsolutePath().normalize();if(!Files.isDirectory(r,LinkOption.NOFOLLOW_LINKS))throw new IOException("Racine invalide");
  Path path=r.resolve(safeName(n)).normalize();if(!path.startsWith(r))throw new IOException("Sortie du cache");
  Path current=r;Path rel=r.relativize(path);for(int i=0;i<rel.getNameCount()-1;i++){
   current=current.resolve(rel.getName(i));if(Files.exists(current,LinkOption.NOFOLLOW_LINKS)){if(!Files.isDirectory(current,LinkOption.NOFOLLOW_LINKS))throw new IOException("Lien ou fichier dans le chemin");}else Files.createDirectory(current);
  }
  if(Files.isSymbolicLink(path))throw new IOException("Lien refusé");return path;
 }
 private static void copy(ZipFile zip,ZipEntry e,Path dst,long[] remaining)throws IOException{
  if(e.getSize()<0||e.getSize()>remaining[0])throw new IOException("Archive trop volumineuse");
  boolean created=false;try(InputStream in=zip.getInputStream(e)){
   try(OutputStream out=Files.newOutputStream(dst,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
    created=true;byte[] b=new byte[65536];long count=0;
    for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Essai interrompu");if(n>remaining[0])throw new IOException("Archive trop volumineuse");remaining[0]-=n;count+=n;out.write(b,0,n);}if(count!=e.getSize())throw new IOException("Entrée incomplète");
   }
  }catch(IOException e1){if(created)Files.deleteIfExists(dst);throw e1;}
 }
 static void extract(Path archive,String sha,Path root,Predicate<String> selected,long max)throws IOException{
  verified(archive,sha);long[] remaining={max};try(ZipFile zip=new ZipFile(archive.toFile())){
   if(zip.size()>(SDK37_SHA.equals(sha)?SDK37_MAX_ENTRIES:MAX_ENTRIES))throw new IOException("Trop d’entrées");Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> en=zip.entries();
   while(en.hasMoreElements()){ZipEntry e=en.nextElement();String n=safeName(e.getName());if(!seen.add(n))throw new IOException("Entrée dupliquée");if(!e.isDirectory()&&selected.test(n))copy(zip,e,target(root,n),remaining);}
  }
 }
 static Map<String,String> manifest(InputStream input)throws IOException{
  Map<String,String> result=new TreeMap<>();try(BufferedReader r=new BufferedReader(new InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8))){for(String l;(l=r.readLine())!=null;){if(l.length()>512||result.size()>=2048||!l.matches("[0-9a-f]{64}  [A-Za-z0-9_./+\\-]+"))throw new IOException("Manifeste candidat invalide");String n=safeName(l.substring(66));if(result.put(n,l.substring(0,64))!=null)throw new IOException("Manifeste dupliqué");}}if(result.isEmpty())throw new IOException("Manifeste vide");return result;
 }
 static void extractMaven(Path archive,String sha,String prefix,Path root,Map<String,String> wanted,long max)throws IOException{
  verified(archive,sha);long[] remaining={max};try(ZipFile zip=new ZipFile(archive.toFile())){
   if(zip.size()>MAX_ENTRIES)throw new IOException("Trop d’entrées");Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> en=zip.entries();
   while(en.hasMoreElements()){ZipEntry e=en.nextElement();String raw=safeName(e.getName());if(!seen.add(raw))throw new IOException("Entrée dupliquée");if(e.isDirectory()||!raw.startsWith(prefix))continue;String rel=raw.substring(prefix.length()),hash=wanted.get(rel);if(hash==null)continue;Path dest=target(root,rel);if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS)){if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS)||!hash.equals(ModuleCache.hash(dest)))throw new IOException("Cache Maven altéré");continue;}
    Path temp=Files.createTempFile(dest.getParent(),"pilot-",".part");Files.delete(temp);try{copy(zip,e,temp,remaining);if(hash.equals(ModuleCache.hash(temp)))Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
   }
  }
 }
 static void requireMaven(Path root,Map<String,String> wanted)throws IOException{for(Map.Entry<String,String> e:wanted.entrySet()){Path f=target(root,e.getKey());if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)||!e.getValue().equals(ModuleCache.hash(f)))throw new IOException("Dépendance candidat manquante ou altérée");}}
 private CandidateArchive(){}
}
