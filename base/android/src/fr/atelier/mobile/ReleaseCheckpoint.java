package fr.atelier.mobile;

import java.io.*;
import java.nio.file.*;

/** Only complete artifacts may be published. A bounded local marker permits retry before signing. */
final class ReleaseCheckpoint {
    enum Next { COMPILE, SIGN, PUBLISH, RECONCILE }
    static Next next(Path dir,boolean queued){
        if(Files.isRegularFile(dir.resolve("signed.apk"),LinkOption.NOFOLLOW_LINKS))return Next.PUBLISH;
        if(Files.isRegularFile(dir.resolve("ready.apk"),LinkOption.NOFOLLOW_LINKS))return Next.SIGN;
        return queued||retryable(dir)?Next.COMPILE:Next.RECONCILE;
    }
    static final int MAX_ATTEMPTS=3;
    static int attempts(Path dir) {
        try {
            Path marker=dir.resolve("compile-attempts");
            if(!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||Files.size(marker)!=1)return -1;
            int n=Files.readAllBytes(marker)[0]&255;
            return n>=1&&n<=MAX_ATTEMPTS?n:-1;
        }catch(IOException invalid){return -1;}
    }
    static boolean retryable(Path dir){int n=attempts(dir);return n>=1&&n<MAX_ATTEMPTS;}
    static boolean mayRetry(Path dir,boolean durable,long expires,long now,boolean outputReserved){
        return durable&&expires>now&&!outputReserved&&retryable(dir);
    }
    static int begin(Path dir,boolean queued)throws IOException{
        int previous=attempts(dir);
        if(!queued&&!retryable(dir))throw new IOException("Reprise refusée");
        int n=queued?1:previous+1;
        Path temp=dir.resolve("compile-attempts.tmp");
        Files.write(temp,new byte[]{(byte)n},StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
        commit(dir,"compile-attempts.tmp","compile-attempts");
        Files.deleteIfExists(dir.resolve("building.apk"));
        return n;
    }
    static void commit(Path dir,String temporary,String complete)throws IOException{
        Path from=dir.resolve(temporary);
        try(java.nio.channels.FileChannel channel=java.nio.channels.FileChannel.open(from,StandardOpenOption.WRITE)){channel.force(true);}
        Files.move(from,dir.resolve(complete),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
}
