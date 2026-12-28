package fr.atelier.mobile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import java.util.zip.*;
/** Self-builds use the current trusted recipe, the original cert and a signed manifest of source bytes. */
final class AtelierRecipe {
 static final String PROJECT="atelier", PKG="fr.atelier.mobile", CERT="BC75BCFDDAA4B86499B02BED98103A77E03A1BCCDCBB0DC03C2F47F2669B44BC";
 static final String DEPENDENCIES="0000000000000000000000000000000000000000000000000000000000000000";
 static final int LIBRARY_COUNT=61, DELTA_COUNT=41;
 static final String DEPENDENCIES_DELTA="0000000000000000000000000000000000000000000000000000000000000000";
 static final int BASE=87, SOURCE_MAX=24*1024*1024;
 static boolean selected(String project){return PROJECT.equals(project);}
 static long next(long installed,long last)throws IOException{long n=Math.max(BASE,Math.max(installed,last))+1;if(n>2100000000L)throw new IOException("Version Atelier invalide");return n;}
 static String version(long code){return "0.5."+(code-49);}
 static String hash(byte[] bytes)throws GeneralSecurityException{return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(bytes)));}
 static boolean sourceName(String n){return n.length()<=220&&!n.contains("..")&&!n.contains("\\")&&(n.equals("android/AndroidManifest.xml")||n.matches("android/src/fr/atelier/mobile/[A-Za-z0-9_]+[.]java")||n.matches("android/res/([A-Za-z0-9_.-]+/)*[A-Za-z0-9_.-]+")||n.matches("android/assets/([A-Za-z0-9_.-]+/)*[A-Za-z0-9_.-]+")||n.matches("native/arm64-v8a/lib[A-Za-z0-9_-]+[.]so"));}
 private static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[32768];for(int n;(n=in.read(buf))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(b.size()+n>max)throw new IOException("Archive Atelier trop grande");b.write(buf,0,n);}return b.toByteArray();}
 /** Read manifest and signature before accepting any source; verify every source entry exactly once. */
 static long extract(byte[] archive,Path root,Certificate cert,long installed,long reserved)throws Exception{
  if(archive.length> SOURCE_MAX||cert==null||!CERT.equalsIgnoreCase(hash(cert.getEncoded())))throw new GeneralSecurityException("Identité Atelier incorrecte");
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){
   ZipEntry first=zip.getNextEntry();if(first==null||first.isDirectory()||!first.getName().equals("SELF-SOURCES.sha256"))throw new IOException("Manifeste source absent");byte[] manifest=read(zip,65536);
   ZipEntry second=zip.getNextEntry();if(second==null||second.isDirectory()||!second.getName().equals("SELF-SOURCES.sig"))throw new IOException("Signature source absente");byte[] signed=read(zip,1024);
   Signature sig=Signature.getInstance("SHA256withRSA");sig.initVerify(cert);sig.update(manifest);if(!sig.verify(signed))throw new GeneralSecurityException("Signature des sources refusée");
   String[] lines=new String(manifest,StandardCharsets.US_ASCII).split("\n");if(lines.length<20||lines.length>401||!lines[0].matches("atelier-source-v1 [1-9][0-9]{0,9}"))throw new IOException("Manifeste source invalide");
   long code=Long.parseLong(lines[0].substring("atelier-source-v1 ".length()));if(code<BASE||code<installed||code>=reserved)throw new IOException("Sources trop anciennes ou version non réservée");
   Map<String,String> names=new LinkedHashMap<>();for(int i=1;i<lines.length;i++){String[] row=lines[i].split(" ",2);if(row.length!=2||!row[0].matches("[0-9a-f]{64}")||!sourceName(row[1])||names.put(row[1],row[0])!=null)throw new IOException("Entrée source invalide");}
   if(!names.containsKey("android/AndroidManifest.xml")||!names.containsKey("android/src/fr/atelier/mobile/MainActivity.java")||!names.containsKey("android/assets/atelier-self.lock")||names.keySet().stream().filter(n->n.startsWith("native/")).count()!=23)throw new IOException("Sources Atelier incomplètes");
   long budget=64L*1024*1024;for(ZipEntry e;(e=zip.getNextEntry())!=null;){String n=e.getName();String expected=names.remove(n);if(e.isDirectory()||expected==null)throw new IOException("Fichier inattendu");byte[] bytes=read(zip,(int)Math.min(budget,32L*1024*1024));budget-=bytes.length;if(!expected.equals(hash(bytes)))throw new IOException("Empreinte source différente");if(root!=null){Path target=root.resolve(n).normalize();if(!target.startsWith(root))throw new IOException();Files.createDirectories(target.getParent());Files.write(target,bytes,StandardOpenOption.CREATE_NEW);}}
   if(!names.isEmpty())throw new IOException("Sources manquantes");return code;
  }
 }
 static Set<String> lock(InputStream in)throws IOException{return parseLock(in,LIBRARY_COUNT);}
 static Set<String> deltaLock(InputStream in)throws IOException{return parseLock(in,DELTA_COUNT);}
 private static Set<String> parseLock(InputStream in,int count)throws IOException{Set<String> out=new HashSet<>();try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.US_ASCII))){for(String l;(l=r.readLine())!=null;){String[] row=l.split(" ");if(row.length!=2||!row[1].matches("[0-9a-f]{64}")||!out.add(row[1]))throw new IOException("Bibliothèques Atelier invalides");}}if(out.size()!=count)throw new IOException(count+" bibliothèques requises");return out;}
 static boolean cacheReady(Path cache,Set<String> expected)throws Exception{for(String sha:expected){Path p=cache.resolve(sha);if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!sha.equals(ModuleCache.hash(p)))return false;}return true;}
 static void seed(byte[] pack,Path cache,Set<String> wanted)throws Exception{
  seedVerified(pack,cache,wanted,DEPENDENCIES);
 }
 static boolean deltaEligible(Path cache,Set<String> all,Set<String> delta)throws Exception{if(all.size()!=LIBRARY_COUNT||delta.size()!=DELTA_COUNT||!all.containsAll(delta))return false;Set<String> base=new HashSet<>(all);base.removeAll(delta);return cacheReady(cache,base);}
 static void seedDelta(byte[] pack,Path cache,Set<String> all,Set<String> delta)throws Exception{if(!deltaEligible(cache,all,delta))throw new IOException("Cache de base incomplet");seedVerified(pack,cache,delta,DEPENDENCIES_DELTA);if(!cacheReady(cache,all))throw new IOException("Bibliothèques Atelier manquantes");}
 private static void seedVerified(byte[] pack,Path cache,Set<String> wanted,String expectedHash)throws Exception{
  if(!expectedHash.equals(hash(pack)))throw new IOException("Paquet de bibliothèques incorrect");Files.createDirectories(cache);
  Set<String> remaining=new HashSet<>(wanted);long budget=24L*1024*1024;
  try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(pack))){for(ZipEntry e;(e=in.getNextEntry())!=null;){String name=e.getName();if(e.isDirectory()||!remaining.remove(name))throw new IOException("Bibliothèque inattendue");byte[] bytes=read(in,(int)budget);budget-=bytes.length;if(!name.equals(hash(bytes)))throw new IOException("Bibliothèque modifiée");Path dst=cache.resolve(name);if(!Files.isRegularFile(dst,LinkOption.NOFOLLOW_LINKS)||!name.equals(ModuleCache.hash(dst))){Path tmp=Files.createTempFile(cache,"atelier-lib-",".tmp");try{Files.write(tmp,bytes);Libraries.check(tmp);Files.move(tmp,dst,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}}}}
  if(!remaining.isEmpty()||!cacheReady(cache,wanted))throw new IOException("Bibliothèques manquantes");
 }
}
