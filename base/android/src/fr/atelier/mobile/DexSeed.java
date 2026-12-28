package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Locale;
/** Only a hash pinned by the signed APK may seed a cache from Drive. */
final class DexSeed {
 static final String ATELIER_SHA="d591829ea2fe707669aae6c25c4e8b7483eb8ec97e23f20b03010e0283b25a84";
 static final int MAX=16*1024*1024;
 static String hash(InputStream in)throws IOException{
  try(InputStream s=in){MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];for(int n;(n=s.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();d.update(b,0,n);}return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,d.digest()));}
  catch(NoSuchAlgorithmException e){throw new IOException(e);}
 }
 static String toolchain(String javaHash,String agp,String sdk)throws IOException{return hash(new ByteArrayInputStream((javaHash+agp+sdk).getBytes(StandardCharsets.US_ASCII)));}
 static boolean ready(Path file,String expected)throws IOException{return expected.matches("[0-9a-f]{64}")&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&Files.size(file)>0&&Files.size(file)<=MAX&&expected.equals(hash(Files.newInputStream(file)));}
 static void install(Path file,String expected,byte[] data)throws IOException{
  if(data.length<1||data.length>MAX||!expected.equals(hash(new ByteArrayInputStream(data))))throw new IOException("Cache DEX · empreinte incorrecte");
  Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),"seed-",".part");
  try{Files.write(tmp,data);Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}
  if(!ready(file,expected))throw new IOException("Cache DEX · contrôle local refusé");
 }
 static Path path(Path dir){return dir.resolve("seed-"+ATELIER_SHA+".zip");}
 private DexSeed(){}
}
