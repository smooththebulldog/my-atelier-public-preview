package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
/** My Chrome TV has its own immutable source, package and version; no dependency artifacts are imported. */
final class ChromeRecipe {
 static final String PROJECT="chrome-tv", PKG="fr.chrometv.raccourci", ALIAS="my-chrome-tv-production", CERT="53067305748F5A835326963B1EFBB9029976ECEE6B0B371CE8AAD4136E56233C";
 static final String KEY_FILE="Atelier-MyChromeTV-2026-12-26.aam";
 static final String SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
 static boolean selected(String p){return PROJECT.equals(p);}
 static long next(long installed,long last)throws IOException{long max=Math.max(5,Math.max(installed,last));if(max>=2100000000L)throw new IOException("Version My Chrome TV incorrecte");return max+1;}
 static String version(long code){return "1.2."+(code-3)+"-chrome-personal";}
 static void extract(byte[] archive,Path root)throws IOException{extract(archive,root,SOURCE);}
 static void extract(byte[] archive,Path root,String expectedSha)throws IOException{
  try{String digest=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(archive)));if(!expectedSha.equals(digest))throw new IOException("Sources My Chrome TV : référence non reconnue");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){long remaining=4L*1024*1024;int count=0;byte[] buf=new byte[16384];for(ZipEntry e;(e=zip.getNextEntry())!=null;){String n=e.getName();if(++count>8||e.isDirectory()||!n.matches("src/main/(AndroidManifest[.]xml|java/([a-zA-Z0-9_]+/)*[a-zA-Z0-9_]+[.]java|res/([a-zA-Z0-9_-]+/)*[a-zA-Z0-9_]+[.]png)"))throw new IOException("Entrée My Chrome TV refusée");Path dest=root.resolve(n).normalize();if(!dest.startsWith(root))throw new IOException();Files.createDirectories(dest.getParent());try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){for(int k;(k=zip.read(buf))!=-1;){if((remaining-=k)<0||Thread.currentThread().isInterrupted())throw new IOException();out.write(buf,0,k);}}}if(count!=8)throw new IOException("Inventaire incomplet");}
  if(!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml")))throw new IOException();
 }
 private ChromeRecipe(){}
}
