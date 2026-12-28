package fr.atelier.mobile;

import java.io.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

/** APK assembly stage for one module and one already compiled DEX. No shell is used. */
final class EmbeddedResourceBuild {
    private static final long MAX_ENTRY=128L*1024*1024, MAX_TOTAL=256L*1024*1024;
    private static final int MAX_FILES=10000;
    private EmbeddedResourceBuild() {}

    static void assemble(Path aapt2, Path framework, Path manifest, Path resources,
                         Path dex, Path privateDir, Path output) throws IOException,InterruptedException {
        privateDir=privateDir.toRealPath();
        output=output.toAbsolutePath().normalize();
        if(!privateDir.equals(output.getParent())||Files.exists(output,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Destination APK privée et neuve requise");
        requireFile(aapt2);if(framework!=null)requireFile(framework);requireFile(manifest);requireFile(dex);
        if(!Files.isExecutable(aapt2)||!Files.isDirectory(resources,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("AAPT2 embarqué ou ressources indisponibles");
        checkDex(dex);
        try(java.util.stream.Stream<Path> files=Files.walk(resources)) {
            long sum=0;int count=0;
            Iterator<Path> it=files.iterator();
            while(it.hasNext()) {
                Path p=it.next();
                if(++count>MAX_FILES||Files.isSymbolicLink(p)) throw new IOException("Arbre de ressources non pris en charge");
                if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)) sum+=Files.size(p);
                else if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Ressource spéciale refusée");
                if(sum>MAX_TOTAL) throw new IOException("Ressources trop volumineuses");
            }
        }
        Path staging=Files.createTempDirectory(privateDir,"assemble-");
        try{
            Path compiled=staging.resolve("resources.zip"), linked=staging.resolve("linked.apk"), result=staging.resolve("result.apk");
            String tool=aapt2.toAbsolutePath().toString();
            run(staging, tool,"compile","--dir",resources.toAbsolutePath().toString(),"-o",compiled.toString());
            List<String> link=new ArrayList<>(Arrays.asList(tool,"link"));
            if(framework!=null)link.addAll(Arrays.asList("-I",framework.toAbsolutePath().toString()));
            link.addAll(Arrays.asList("--manifest",manifest.toAbsolutePath().toString(),"-o",linked.toString(),compiled.toString()));
            run(staging,link.toArray(new String[0]));
            pack(linked,dex,result);
            Files.move(result,output); // Never replace an existing APK.
        }finally{
            try(java.util.stream.Stream<Path> files=Files.walk(staging)){
                for(Path p:files.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);
            }
        }
    }

    private static void requireFile(Path p)throws IOException{
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)<=0||Files.size(p)>MAX_ENTRY)
            throw new IOException("Entrée de compilation invalide");
    }

    private static void checkDex(Path p)throws IOException{
        byte[] head=new byte[8];
        if(Files.size(p)<112)throw new IOException("DEX trop court");
        try(DataInputStream d=new DataInputStream(Files.newInputStream(p))){d.readFully(head);}
        if(head[0]!='d'||head[1]!='e'||head[2]!='x'||head[3]!='\n'||head[7]!=0)
            throw new IOException("DEX invalide");
        for(int i=4;i<7;i++)if(head[i]<'0'||head[i]>'9')throw new IOException("En-tête DEX invalide");
    }

    private static void run(Path dir,String... argv)throws IOException,InterruptedException{
        Process p=new ProcessBuilder(argv).directory(dir.toFile()).redirectErrorStream(true).start();
        ByteArrayOutputStream brief=new ByteArrayOutputStream();
        Thread drain=new Thread(()->{
            try(InputStream in=p.getInputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1)if(brief.size()<16384)brief.write(b,0,Math.min(n,16384-brief.size()));
            }catch(IOException ignored){}
        },"atelier-aapt2-output");drain.setDaemon(true);drain.start();
        try{
            if(!p.waitFor(Duration.ofMinutes(2).toMillis(),TimeUnit.MILLISECONDS))
                throw new IOException("Délai AAPT2 dépassé");
            drain.join(1000);
            if(p.exitValue()!=0) throw new IOException("AAPT2 a refusé la compilation (code "+p.exitValue()+")");
        }finally{if(p.isAlive())p.destroyForcibly();}
    }

    private static void pack(Path linked,Path dex,Path result)throws IOException{
        requireFile(linked);
        Set<String> names=new HashSet<>();
        long size=0;
        try(ZipFile a=new ZipFile(linked.toFile());ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(result,StandardOpenOption.CREATE_NEW))){
            for(Enumeration<? extends ZipEntry> it=a.entries();it.hasMoreElements();){
                ZipEntry src=it.nextElement();
                if(!names.add(src.getName())||names.size()>MAX_FILES||"classes.dex".equals(src.getName())
                    ||src.getSize()<0||src.getSize()>MAX_ENTRY||(size+=src.getSize())>MAX_TOTAL)
                    throw new IOException("APK de ressources invalide");
                ZipEntry dst=new ZipEntry(src.getName());
                if(src.getMethod()==ZipEntry.STORED){
                    dst.setMethod(ZipEntry.STORED);dst.setSize(src.getSize());dst.setCrc(src.getCrc());
                }
                z.putNextEntry(dst);
                try(InputStream in=a.getInputStream(src)){copy(in,z,src.getSize());}
                z.closeEntry();
            }
            if(!names.contains("AndroidManifest.xml"))throw new IOException("Manifeste absent");
            z.putNextEntry(new ZipEntry("classes.dex"));
            try(InputStream in=Files.newInputStream(dex)){copy(in,z,Files.size(dex));}
            z.closeEntry();
        }
    }

    private static void copy(InputStream in,OutputStream out,long expected)throws IOException{
        byte[] b=new byte[8192];long n=0;int r;
        while((r=in.read(b))!=-1){
            if((n+=r)>expected)throw new IOException("Taille de contenu incohérente");
            out.write(b,0,r);
        }
        if(n!=expected)throw new IOException("Contenu incomplet");
    }
}
