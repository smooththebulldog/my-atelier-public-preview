package fr.atelier.mobile;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;

/** Isolated Gradle home reuse (compiled scripts and tool transforms, not project build outputs).
 * No shared initialization scripts. A failed build discards its cache; a contended cache falls back. */
final class GradleHomeCache {
    static final long FREE_MIN=3_200_000_000L,MAX_BYTES=768L*1024*1024;
    private static final int SLOTS=3;
    private static final LinkOption NOFOLLOW=LinkOption.NOFOLLOW_LINKS;
    static final class Lease implements AutoCloseable{
        final Path home;final boolean reused;
        private final FileChannel channel;private final FileLock lock;private boolean finished;
        Lease(Path h,boolean r,FileChannel ch,FileLock l){home=h;reused=r;channel=ch;lock=l;}
        void success(){finished=true;}
        @Override public void close(){
            try{
                if(!finished||!validTree(home)||size(home)>MAX_BYTES)remove(home);
                else Files.setLastModifiedTime(home,java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            }catch(Exception ignored){/* never change compilation outcome */}
            finally{try{lock.release();}catch(Exception ignored){}try{channel.close();}catch(Exception ignored){}}
        }
    }
    private static boolean validTree(Path home)throws IOException{
        if(!Files.isDirectory(home,NOFOLLOW))return false;
        for(String forbidden:new String[]{"init.gradle","init.gradle.kts","init.d","gradle.properties"})
            if(Files.exists(home.resolve(forbidden),NOFOLLOW))return false;
        try(Stream<Path> entries=Files.walk(home)){return entries.noneMatch(Files::isSymbolicLink);}
    }
    private static long size(Path path)throws IOException{
        long n=0;try(Stream<Path> entries=Files.walk(path)){Iterator<Path> i=entries.iterator();
            while(i.hasNext()){Path p=i.next();BasicFileAttributes a=Files.readAttributes(p,BasicFileAttributes.class,NOFOLLOW);if(a.isRegularFile()){n+=a.size();if(n>MAX_BYTES)return n;}}}
        return n;
    }
    private static void remove(Path path)throws IOException{
        if(!Files.exists(path,NOFOLLOW))return;
        try(Stream<Path> entries=Files.walk(path)){for(Path p:entries.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}
    }
    static Lease acquire(Path parent,String project,String tools,Path recipe,long free){
        if(free<FREE_MIN||project==null||!project.matches("[a-z][a-z0-9-]{0,62}")||tools==null||!tools.matches("[a-f0-9]{64,256}"))return null;
        FileChannel channel=null;FileLock lock=null;
        try{
            Path base=parent.toRealPath().resolve("gradle-home-v1");
            if(Files.exists(base,NOFOLLOW)&&!Files.isDirectory(base,NOFOLLOW))return null;
            Files.createDirectories(base);
            channel=FileChannel.open(base.resolve("lease.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE,NOFOLLOW);
            lock=channel.tryLock();if(lock==null)return null;
            if(Files.size(recipe)>1024*1024)return null;
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            digest.update(("v1:"+project+":"+tools+":").getBytes(StandardCharsets.UTF_8));digest.update(Files.readAllBytes(recipe));
            StringBuilder id=new StringBuilder();for(byte b:digest.digest())id.append(String.format(Locale.ROOT,"%02x",b&255));
            Path home=base.resolve(id.toString());
            boolean reused=Files.exists(home,NOFOLLOW)&&validTree(home)&&size(home)<=MAX_BYTES;
            if(!reused){
                remove(home);
                List<Path> old=new ArrayList<>();
                try(Stream<Path> paths=Files.list(base)){paths.filter(p->p.getFileName().toString().matches("[a-f0-9]{64}")).forEach(old::add);}
                old.sort(Comparator.comparingLong(p->{try{return Files.getLastModifiedTime(p,NOFOLLOW).toMillis();}catch(IOException e){return 0L;}}));
                while(old.size()>=SLOTS)remove(old.remove(0));
                Files.createDirectory(home);
            }
            Lease result=new Lease(home,reused,channel,lock);channel=null;lock=null;return result;
        }catch(Exception unavailable){return null;}
        finally{if(lock!=null)try{lock.release();}catch(Exception ignored){}if(channel!=null)try{channel.close();}catch(Exception ignored){}}
    }
}
