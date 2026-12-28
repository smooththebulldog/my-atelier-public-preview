package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
/** Pinned Opel evidence and separate signed reference, never runs source-supplied scripts. */
final class OpelRecipe {
 static final String SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
 static final String PKG="fr.opelplus", VERSION="0.1.13";
 static final int CODE=13;
 static final String PROJECT="opel", ALIAS="opel-new-production", KEY_FILE="Atelier-MyOpelPlus-2026-12-25.aam";
 static final String CERT="804ECBE0D141018D71C8A75C3EF640A74A0AC63642B53A119C50CE92593A3071";
 static final String OLD_CERT="86020F8FCC327CEFC6D40E8B85625529AA416CAD2CF654372100DFA4D8F33164";
 static final String RELEASE_SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
 static boolean selected(String p){return PROJECT.equals(p);}
 static boolean migrationFingerprint(String fp){return OLD_CERT.equalsIgnoreCase(fp);}
 static long next(long installed,long last)throws IOException{
  long code=Math.max(CODE,Math.max(installed,last))+1;
  if(code<=CODE||code>2100000000L)throw new IOException("Version Opel incorrecte");
  return code;
 }
 static String version(long code){return "0.1."+code;}
 static final String[][] LIBS={
   {"gson-2.11.0.jar","0000000000000000000000000000000000000000000000000000000000000000"},
   {"error_prone_annotations-2.30.0.jar","0000000000000000000000000000000000000000000000000000000000000000"}};
 interface Assets { InputStream open(String name)throws IOException; }
 static void prepare(byte[] data,Path root,Assets assets)throws IOException{preparePinned(data,root,assets,SOURCE);}
 static void prepareRelease(byte[] data,Path root,Assets assets)throws IOException{preparePinned(data,root,assets,RELEASE_SOURCE);}
 static void preparePinned(byte[] data,Path root,Assets assets,String expected)throws IOException{
  try {
   String hash=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(data)));
   if(!expected.equals(hash))throw new IOException("Sources Opel non reconnues");
  }catch(NoSuchAlgorithmException e){throw new IOException(e);}
  try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(data))){
   int count=0; long remain=1024*1024; byte[] b=new byte[8192];
   for(ZipEntry e;(e=in.getNextEntry())!=null;){
    String n=e.getName();if(!n.startsWith("app/src/main/"))continue;
    if(e.isDirectory()||++count>40||!n.matches("app/src/main/(AndroidManifest[.]xml|java/fr/opelplus/[A-Za-z0-9_]+[.]java|res/(drawable|layout|xml)/[a-z0-9_]+[.]xml)"))throw new IOException("Entrée Opel refusée");
    Path target=root.resolve(n.substring(4)).normalize();
    if(!target.startsWith(root))throw new IOException();
    Files.createDirectories(target.getParent());
    try(OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)){
     for(int read;(read=in.read(b))!=-1;){ if((remain-=read)<0||Thread.currentThread().isInterrupted())throw new InterruptedIOException();out.write(b,0,read); }
    }
   }
   if(count!=22||!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml")))throw new IOException("Sources Opel incomplètes");
  }
  Path libs=Files.createDirectory(root.resolve("opel-libs"));
  for(String[] l:LIBS){
   Path file=libs.resolve(l[0]);try(InputStream in=assets.open(l[0])){Files.copy(in,file);}
   if(!l[1].equals(ModuleCache.hash(file)))throw new IOException("Bibliothèque Opel non conforme");
  }
 }
}
