package fr.atelier.mobile;

import java.io.*;
import java.nio.file.*;
import java.util.List;

/** Separate, staged and bounded engine archives. Never executes archive content. */
final class NextEngineArchive {
 static final int CHUNK=2*1024*1024;
 static final int MAX=192*1024*1024;
 interface Range { byte[] read(int start,int length)throws Exception; }
 static boolean ready(Path p,int size,String hash)throws IOException {
  return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)==size&&hash.equals(ModuleCache.hash(p));
 }
 private static void validate(Path p,int size,String hash)throws IOException{
  if(size<1||size>MAX||!hash.matches("[0-9a-f]{64}")||Files.isSymbolicLink(p))throw new IOException("Archive moteur refusée");
 }
 static void read(Path complete,int size,String sha,Range remote)throws Exception{
  validate(complete,size,sha);
  if(ready(complete,size,sha))return;
  Path partial=complete.resolveSibling(complete.getFileName()+".partial");
  if(Files.isSymbolicLink(partial))throw new IOException("Cache non conforme");
  try(RandomAccessFile out=new RandomAccessFile(partial.toFile(),"rw")){
   long len=out.length();if(len>size)out.setLength(0);else if(len<size)out.setLength(len/CHUNK*CHUNK);
   while(out.length()<size){
    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    int from=(int)out.length(),n=Math.min(CHUNK,size-from);byte[] bytes=remote.read(from,n);
    if(bytes==null||bytes.length!=n)throw new EOFException("Plage incomplète");
    out.seek(from);out.write(bytes);out.getFD().sync();
   }
  }
  if(!ready(partial,size,sha)){Files.deleteIfExists(partial);throw new IOException("SHA-256 moteur incorrect");}
  Files.move(partial,complete,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
 }
 interface Progress { void accept(long received)throws IOException; }
 interface StreamRange { void read(int start,int length,OutputStream sink)throws Exception; }
 static void readDirect(Path complete,int size,String sha,StreamRange remote,Progress progress)throws Exception{
  validate(complete,size,sha);
  if(ready(complete,size,sha)){progress.accept(size);return;}
  Path partial=complete.resolveSibling(complete.getFileName()+".partial");
  if(Files.isSymbolicLink(partial))throw new IOException("Cache non conforme");
  try(RandomAccessFile out=new RandomAccessFile(partial.toFile(),"rw")){
   if(out.length()>size)out.setLength(0);
   final long start=out.length();out.seek(start);progress.accept(start);
   if(start<size){
    OutputStream sink=new OutputStream(){
     long written=start,lastSync=start;
     @Override public void write(int v)throws IOException{write(new byte[]{(byte)v},0,1);}
     @Override public void write(byte[] bytes,int off,int n)throws IOException{
      if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
      if(off<0||n<0||off>bytes.length-n||written+n>size)throw new IOException("Flux moteur trop volumineux");
      out.write(bytes,off,n);written+=n;
      if(written-lastSync>=8L*1024*1024){out.getFD().sync();lastSync=written;}
      progress.accept(written);
     }
    };
    try{remote.read((int)start,size-(int)start,sink);}
    finally{out.getFD().sync();}
   }
  }
  if(Files.size(partial)!=size)throw new EOFException("Flux moteur incomplet · reprise possible");
  if(!ready(partial,size,sha)){Files.deleteIfExists(partial);throw new IOException("SHA-256 moteur incorrect");}
  Files.move(partial,complete,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);progress.accept(size);
 }
 static void join(Path complete,int size,String sha,List<Path> parts)throws IOException{
  validate(complete,size,sha);if(ready(complete,size,sha))return;
  Path temp=Files.createTempFile(complete.getParent(),"join-engine-",".tmp");
  try{
   long total=0;byte[] buf=new byte[65536];
   try(OutputStream out=Files.newOutputStream(temp)){
    for(Path p:parts){
     if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))throw new IOException("Partie moteur absente");
     try(InputStream in=Files.newInputStream(p)){for(int n;(n=in.read(buf))!=-1;){
      if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
      if((total+=n)>size)throw new IOException("Taille moteur incorrecte");out.write(buf,0,n);
     }}
    }
   }
   if(!ready(temp,size,sha))throw new IOException("SHA-256 moteur assemblé incorrect");
   Files.move(temp,complete,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{Files.deleteIfExists(temp);}
 }
 private NextEngineArchive(){}
}
