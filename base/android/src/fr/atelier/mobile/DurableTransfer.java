package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;

/** Local completed ranges survive an interrupted network request or worker. */
final class DurableTransfer {
    static final int CHUNK=2*1024*1024,MAX=48*1024*1024;
    interface Part { byte[] read(int start,int length)throws Exception; }
    static byte[] read(Path complete,int size,String sha,Part remote)throws Exception{
        if(size<1||size>MAX||!sha.matches("[0-9a-f]{64}"))throw new IllegalArgumentException();
        Path part=complete.resolveSibling(complete.getFileName()+".part");
        if(Files.isSymbolicLink(complete)||Files.isSymbolicLink(part))throw new IOException("Cache non conforme");
        if(Files.isRegularFile(complete,LinkOption.NOFOLLOW_LINKS)){
            if(Files.size(complete)==size){
                byte[] result=Files.readAllBytes(complete);
                if(hash(result).equals(sha))return result;
            }
            Files.delete(complete);
            Files.deleteIfExists(part);
        }
        try(RandomAccessFile out=new RandomAccessFile(part.toFile(),"rw")){
            long len=out.length();
            if(len>size)out.setLength(0);
            else if(len<size)out.setLength(len/CHUNK*CHUNK);
            while(out.length()<size){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                int start=(int)out.length(),n=Math.min(CHUNK,size-start);
                byte[] data=remote.read(start,n);
                if(data.length!=n)throw new EOFException("Plage incomplète");
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                out.seek(start);out.write(data);out.getFD().sync();
            }
        }
        byte[] result=Files.readAllBytes(part);
        if(result.length!=size||!hash(result).equals(sha)){
            Files.deleteIfExists(part);throw new IOException("SHA-256 de l’archive différent");
        }
        Files.move(part,complete,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        return result;
    }
    private static String hash(byte[] bytes)throws Exception{
        StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
}
