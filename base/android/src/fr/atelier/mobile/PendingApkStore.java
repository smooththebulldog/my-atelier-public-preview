package fr.atelier.mobile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Persist only APKs already verified on Drive, until verified installed. Never deletes Drive files. */
final class PendingApkStore {
 static final long MAX=48L*1024*1024;
 private static final String UUID4="[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}";
 final Path root;
 PendingApkStore(Path root){this.root=root;}
 static final class Entry {
  final String id,project,pkg,cert,sha,drive,backup;final long code,created;
  Entry(String id,String project,String pkg,long code,String cert,String sha,String drive,String backup,long created){
   if(!id.matches(UUID4)||!project.matches("[a-z][a-z0-9-]{0,62}")||!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")||pkg.length()>200||code<1||code>2100000000L||!cert.matches("[A-F0-9]{64}")||!sha.matches("[a-f0-9]{64}")||!drive.matches("[A-Za-z0-9_-]{10,180}")||!backup.matches("[A-Za-z0-9_-]{10,180}")||drive.equals(backup)||created<1)throw new IllegalArgumentException("Identité APK invalide");
   this.id=id;this.project=project;this.pkg=pkg;this.code=code;this.cert=cert;this.sha=sha;this.drive=drive;this.backup=backup;this.created=created;
  }
  String encode(){return String.join("\n","atelier-apk-v1",id,project,pkg,Long.toString(code),cert,sha,drive,backup,Long.toString(created))+"\n";}
  static Entry parse(String s){String[] a=s.split("\n");if(a.length!=10||!a[0].equals("atelier-apk-v1"))throw new IllegalArgumentException();return new Entry(a[1],a[2],a[3],Long.parseLong(a[4]),a[5],a[6],a[7],a[8],Long.parseLong(a[9]));}
  boolean matchesUpdate(String expectedPackage,String expectedCert,RemoteUpdateTicket ticket){
   return "atelier".equals(project)&&pkg.equals(expectedPackage)&&cert.equals(expectedCert)&&ticket.matches(code,sha);
  }
  boolean same(Entry e){return e!=null&&id.equals(e.id)&&project.equals(e.project)&&pkg.equals(e.pkg)&&code==e.code&&cert.equals(e.cert)&&sha.equals(e.sha)&&drive.equals(e.drive)&&backup.equals(e.backup);}
 }
 static final class Installed {final long code;final String cert;Installed(long n,String c){code=n;cert=c;}}
 interface Lookup{Installed get(String pkg)throws Exception;}
 Path apk(Entry e){return root.resolve(e.id+".apk");}
 private Path meta(Entry e){return root.resolve(e.id+".meta");}
 private Path offer(Entry e){return root.resolve(e.id+".offered");}
 static String hash(Path p)throws IOException{
  try(InputStream in=Files.newInputStream(p)){MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();d.update(b,0,n);}return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,d.digest()));}
  catch(NoSuchAlgorithmException e){throw new IOException(e);}
 }
 private Entry read(Path p)throws IOException{
  if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>4096)return null;
  try{Entry e=Entry.parse(new String(Files.readAllBytes(p),StandardCharsets.US_ASCII));return p.getFileName().toString().equals(e.id+".meta")?e:null;}catch(RuntimeException invalid){return null;}
 }
 synchronized List<Entry> list()throws IOException{
  List<Entry> entries=new ArrayList<>();if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))return entries;
  try(DirectoryStream<Path> paths=Files.newDirectoryStream(root,"*.meta")){for(Path p:paths){Entry e=read(p);if(e!=null)entries.add(e);}}
  entries.sort(Comparator.comparingLong((Entry e)->e.created).thenComparing(e->e.id));return entries;
 }
 synchronized boolean valid(Entry e)throws IOException{
  Path p=apk(e);return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)>0&&Files.size(p)<=MAX&&e.sha.equals(hash(p));
 }
 synchronized void stage(Entry e,Path source,boolean backupVerified)throws IOException{
  if(!backupVerified||!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)||Files.size(source)<1||Files.size(source)>MAX||!e.sha.equals(hash(source)))throw new IOException("APK ou sauvegarde Drive non vérifiés");
  Files.createDirectories(root);if(Files.isSymbolicLink(root))throw new IOException("Dossier APK invalide");
  Entry old=read(meta(e));if(old!=null&&!old.same(e))throw new IOException("Ticket APK différent");
  if(old!=null&&valid(old))return;
  Path copy=Files.createTempFile(root,"apk-",".part"),info=Files.createTempFile(root,"info-",".part");
  try{Files.copy(source,copy,StandardCopyOption.REPLACE_EXISTING);if(!e.sha.equals(hash(copy)))throw new IOException("Copie APK incorrecte");Files.write(info,e.encode().getBytes(StandardCharsets.US_ASCII));
   Files.move(copy,apk(e),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);Files.move(info,meta(e),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{Files.deleteIfExists(copy);Files.deleteIfExists(info);}
 }
 synchronized boolean offered(Entry e){return Files.isRegularFile(offer(e),LinkOption.NOFOLLOW_LINKS);}
 synchronized void markOffered(Entry e)throws IOException{if(read(meta(e))==null)throw new IOException("APK absent");try{Files.createFile(offer(e));}catch(FileAlreadyExistsException ignored){}}
 synchronized int sweep(Lookup lookup)throws IOException{
  int count=0;for(Entry e:list()){
   final Installed installed;try{installed=lookup.get(e.pkg);}catch(Exception unknown){continue;}
   if(installed==null||installed.code<e.code||!e.cert.equals(installed.cert))continue;
   // Metadata exists only after a checked Drive backup; installation identity is also checked.
   Files.deleteIfExists(apk(e));Files.deleteIfExists(offer(e));Files.deleteIfExists(meta(e));count++;
  }return count;
 }
}
