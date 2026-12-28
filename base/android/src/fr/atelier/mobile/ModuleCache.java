package fr.atelier.mobile;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.*;

/** Disposable, content-addressed unpacked modules. Projects only see independent copies. */
final class ModuleCache {
    private static final long LIMIT=400L*1024*1024;
    private static final int COUNT=1000;
    private static MessageDigest digest() {
        try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static String hex(byte[] b) {
        return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,b));
    }
    private static void interrupted()throws IOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static String hash(Path p)throws IOException{
        MessageDigest md=digest();
        try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;){interrupted();md.update(b,0,n);}}
        return hex(md.digest());
    }
    private static Path file(Path root,String name)throws IOException {
        if(name.isEmpty()||name.length()>512||name.contains("\\")||name.contains("\n")||name.contains("\r")||name.contains("\t"))
            throw new IOException("Entrée de module invalide");
        Path raw=Paths.get(name);
        if(raw.isAbsolute()||!raw.normalize().equals(raw)||raw.startsWith(".."))
            throw new IOException("Chemin de module refusé");
        Path p=root.resolve(raw).normalize();
        if(p.equals(root)||!p.startsWith(root))throw new IOException("Chemin de module refusé");
        return p;
    }
    private static void delete(Path dir)throws IOException{
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return;
        try(Stream<Path> s=Files.walk(dir)){
            for(Path p:s.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);
        }
    }
    private static String copy(InputStream in,Path out,long[] remaining)throws IOException{
        MessageDigest md=digest();
        Files.createDirectories(out.getParent());
        try(OutputStream dst=Files.newOutputStream(out,StandardOpenOption.CREATE_NEW)){
            byte[] b=new byte[65536];
            for(int n;(n=in.read(b))!=-1;){
                interrupted();
                if((remaining[0]-=n)<0)throw new IOException("Module trop volumineux");
                md.update(b,0,n);dst.write(b,0,n);
            }
        }
        return hex(md.digest());
    }
    private static void create(Path archive,String expected,Path cache,Path entry)throws IOException{
        if(!Files.isRegularFile(archive,LinkOption.NOFOLLOW_LINKS)||!hash(archive).equals(expected))
            throw new IOException("Empreinte du module incorrecte");
        Path tmp=Files.createTempDirectory(cache,"prepare-");
        try{
            Path tree=Files.createDirectory(tmp.resolve("files"));
            Properties manifest=new Properties();
            long[] budget={LIMIT};
            try(ZipInputStream zin=new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)))){
                for(ZipEntry e;(e=zin.getNextEntry())!=null;){
                    interrupted();
                    if(e.isDirectory()||manifest.size()>=COUNT)throw new IOException("Archive moteur refusée");
                    String n=e.getName();
                    if(manifest.containsKey(n))throw new IOException("Entrée en double");
                    manifest.setProperty(n,copy(zin,file(tree,n),budget));
                }
            }
            if(manifest.isEmpty())throw new IOException("Module vide");
            try(OutputStream out=Files.newOutputStream(tmp.resolve("manifest.properties"),StandardOpenOption.CREATE_NEW)){
                manifest.store(out,"SHA-256 des fichiers extraits");
            }
            Files.move(tmp,entry,StandardCopyOption.ATOMIC_MOVE);
        }finally{delete(tmp);}
    }
    private static void checkedCopy(Path entry,Path stage)throws IOException{
        Path tree=entry.resolve("files"), manifestFile=entry.resolve("manifest.properties");
        if(!Files.isDirectory(entry,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(tree,LinkOption.NOFOLLOW_LINKS)||
            !Files.isRegularFile(manifestFile,LinkOption.NOFOLLOW_LINKS)||Files.size(manifestFile)>1024*1024)throw new IOException("Cache incomplet");
        Properties manifest=new Properties();
        try(InputStream in=Files.newInputStream(manifestFile)){manifest.load(in);}catch(IllegalArgumentException ex){throw new IOException("Cache illisible",ex);}
        if(manifest.isEmpty()||manifest.size()>COUNT)throw new IOException("Cache incomplet");
        long count=0;
        try(Stream<Path> walk=Files.walk(tree)){
            for(Path p:walk.toArray(Path[]::new)){
                interrupted();
                if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))continue;
                if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!manifest.containsKey(tree.relativize(p).toString()))
                    throw new IOException("Cache inattendu");
                count++;
            }
        }
        if(count!=manifest.size())throw new IOException("Cache incomplet");
        long[] budget={LIMIT};
        for(String name:manifest.stringPropertyNames()){
            Path src=file(tree,name),dst=file(stage,name);
            if(!Files.isRegularFile(src,LinkOption.NOFOLLOW_LINKS))throw new IOException("Cache incomplet");
            try(InputStream in=new BufferedInputStream(Files.newInputStream(src))){
                if(!copy(in,dst,budget).equals(manifest.getProperty(name)))throw new IOException("Cache altéré");
            }
        }
    }
    private static void install(Path stage,Path target)throws IOException {
        // Preflight every destination: no overwrite or existing symlink.
        Path[] paths;
        try(Stream<Path> walk=Files.walk(stage)){paths=walk.toArray(Path[]::new);}
        for(Path p:paths){
            if(p.equals(stage))continue;
            Path dst=target.resolve(stage.relativize(p));
            if(Files.exists(dst,LinkOption.NOFOLLOW_LINKS)&&
                (!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(dst,LinkOption.NOFOLLOW_LINKS)))
                throw new IOException("Collision dans le projet");
        }
        List<Path> created=new ArrayList<>();
        try{
            for(Path p:paths)if(!p.equals(stage)&&Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)){
                interrupted();Path dst=target.resolve(stage.relativize(p));
                if(!Files.exists(dst,LinkOption.NOFOLLOW_LINKS)){Files.createDirectory(dst);created.add(dst);}
            }
            for(Path p:paths)if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)){
                interrupted();Path dst=target.resolve(stage.relativize(p));Files.move(p,dst);created.add(dst);
            }
        }catch(IOException failure){
            try{for(int i=created.size()-1;i>=0;i--)Files.deleteIfExists(created.get(i));}
            catch(IOException cleanup){throw new UnsafeFallback(cleanup);}
            throw failure;
        }
    }
    static final class UnsafeFallback extends IOException { UnsafeFallback(IOException e){super(e);} }
    static synchronized boolean materialize(Path archive,String expected,Path cache,Path target)throws IOException{
        if(!expected.matches("[0-9a-f]{64}"))throw new IOException("Empreinte invalide");
        Files.createDirectories(cache);
        if(!Files.isDirectory(cache,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(target,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Dossier invalide");
        Path entry=cache.resolve(expected);
        // Interrupted process: drop only our private incomplete staging directories.
        try(DirectoryStream<Path> old=Files.newDirectoryStream(cache,p->p.getFileName().toString().startsWith("prepare-")||p.getFileName().toString().startsWith("copy-"))){
            for(Path p:old){interrupted();delete(p);}
        }
        boolean hit=Files.exists(entry,LinkOption.NOFOLLOW_LINKS);
        if(!hit)create(archive,expected,cache,entry);
        Path stage=Files.createTempDirectory(cache,"copy-");
        try{
            try{checkedCopy(entry,stage);}
            catch(InterruptedIOException interrupted){throw interrupted;}
            catch(IOException corrupt){
                if(!hit)throw corrupt;
                delete(stage);Files.createDirectory(stage);delete(entry);
                create(archive,expected,cache,entry);checkedCopy(entry,stage);hit=false;
            }
            install(stage,target);
            return hit;
        }finally{try{delete(stage);}catch(IOException e){throw new UnsafeFallback(e);}}
    }
}
