package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
/** My Auto has its own immutable source, package and version; only the audited BC dependency artifacts are shared. */
final class AutoRecipe {
 static final String PROJECT="auto", PKG="fr.myauto.app", ALIAS=MirrorRecipe.ALIAS, CERT=MirrorRecipe.CERT;
 static final String SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
 static boolean selected(String p){return PROJECT.equals(p);}
 static long next(long installed,long last)throws IOException{long max=Math.max(34,Math.max(installed,last));if(max>=2100000000L)throw new IOException("Version My Auto incorrecte");return max+1;}
 static String version(long code){return "0.1."+(code-1)+"-auto-personal";}
 static void extract(byte[] archive,Path root)throws IOException{
  try{String digest=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(archive)));if(!SOURCE.equals(digest))throw new IOException("Sources My Auto : référence non reconnue");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){long remaining=4L*1024*1024;int count=0;byte[] buf=new byte[16384];for(ZipEntry e;(e=zip.getNextEntry())!=null;){String n=e.getName();if(++count>20||e.isDirectory()||!n.matches("app/src/main/(AndroidManifest[.]xml|java/([a-zA-Z0-9_]+/)*[a-zA-Z0-9_]+[.]java|res/([a-zA-Z0-9_-]+/)*[a-zA-Z0-9_]+[.]xml)"))throw new IOException("Entrée My Auto refusée");Path dest=root.resolve(n.substring(4)).normalize();if(!dest.startsWith(root))throw new IOException();Files.createDirectories(dest.getParent());try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){for(int k;(k=zip.read(buf))!=-1;){if((remaining-=k)<0||Thread.currentThread().isInterrupted())throw new IOException();out.write(buf,0,k);}}}if(count!=20)throw new IOException("Inventaire incomplet");}
  if(!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml")))throw new IOException();
 }
 private AutoRecipe(){}
}
