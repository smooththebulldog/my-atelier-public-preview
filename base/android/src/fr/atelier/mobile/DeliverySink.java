package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.security.*;
/** Strict streaming into a unique app-private temp; no pathname controlled by a peer. */
final class DeliverySink implements AutoCloseable{
 final Path file;private final long total;private final String hash;private final MessageDigest digest;private OutputStream out;private long received;private boolean finished;
 DeliverySink(Path folder,long size,String expected)throws Exception{
  total=DeliveryFilePolicy.safeSize(size);if(expected==null||!expected.matches(DeliveryFilePolicy.HEX))throw new IllegalArgumentException();hash=expected;digest=MessageDigest.getInstance("SHA-256");Files.createDirectories(folder);file=Files.createTempFile(folder,"receive-",".part");out=Files.newOutputStream(file);
 }
 synchronized long push(byte[] b)throws IOException{
  return push(b,0,b==null?0:b.length);
 }
 synchronized long push(byte[] b,int offset,int len)throws IOException{
  if(finished||out==null||b==null||offset<0||len<=0||len>65536||offset>b.length-len||received+len>total)throw new IOException("Taille refusée");
  out.write(b,offset,len);digest.update(b,offset,len);received+=len;return received;
 }
 synchronized Path finish()throws IOException{
  if(finished||out==null||received!=total)throw new IOException("Transfert incomplet");
  out.close();out=null;if(!hash.equals(PairingPolicy.hex(digest.digest())))throw new IOException("Empreinte invalide");finished=true;return file;
 }
 public synchronized void close()throws IOException{try{if(out!=null){out.close();out=null;}}finally{Files.deleteIfExists(file);}}
}
