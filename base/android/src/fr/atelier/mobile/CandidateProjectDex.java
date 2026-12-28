package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;
/** Engine-specific project DEX proof; the recipe checks every freshly compiled class and resource class before reuse. */
final class CandidateProjectDex {
 interface Assets { InputStream open(String name)throws IOException; }
 static void extract(Path root,String project,Assets assets)throws IOException{
  final long size;final String hash;
  if("auto".equals(project)){size=146697;hash="1492ac3aef9d0ac8a84ae5877c20acd530f8ec3fb668620239bcb48b511361e8";}
  else if("mirror".equals(project)){size=209227;hash="6bede266282723252c6bba31064d2b58eb0ce444fa12d66136e17c0b89d9c738";}
  else throw new IOException("Moteur · projet DEX non autorisé");
  Path output=root.resolve("candidate-project-dex.zip");long remaining=size;try(InputStream in=assets.open("candidate-pilot/vehicle-project-dex/"+project+"-project-dex.zip");OutputStream out=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if((remaining-=n)<0)throw new IOException("Moteur · archive code trop grande");out.write(b,0,n);}}if(remaining!=0||!hash.equals(ModuleCache.hash(output)))throw new IOException("Moteur · archive code altérée");
 }
 private CandidateProjectDex(){}
}
