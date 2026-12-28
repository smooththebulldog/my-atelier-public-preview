package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.file.*;
import java.security.*;
import java.util.zip.*;

final class Libraries {
    interface Source {InputStream open(String url)throws Exception;}
    static InputStream fetch(String url)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);
        c.setRequestProperty("Accept-Encoding","identity");
        if(c.getResponseCode()!=200){c.disconnect();throw new IOException("Moteur · bibliothèque indisponible");}
        return new FilterInputStream(c.getInputStream()){
            public void close()throws IOException{try{super.close();}finally{c.disconnect();}}
        };
    }
    static String url(String spec)throws IOException{
        if(!spec.matches("(central|google):[A-Za-z0-9_][A-Za-z0-9_.-]*:[A-Za-z0-9_][A-Za-z0-9_.-]*:[0-9][A-Za-z0-9_.-]*:(jar|aar)")||spec.contains("..")||spec.contains("SNAPSHOT")||spec.length()>320)
            throw new IOException("Moteur · dépendance invalide");
        String[] parts=spec.split(":");
        String prefix=parts[0].equals("google")?"https://dl.google.com/dl/android/maven2/":"https://repo.maven.apache.org/maven2/";
        return prefix+parts[1].replace('.','/')+"/"+parts[2]+"/"+parts[3]+"/"+parts[2]+"-"+parts[3]+"."+parts[4];
    }
    static void check(Path file)throws IOException{
        try(ZipFile jar=new ZipFile(file.toFile())){
            long budget=128L<<20;
            if(jar.size()>30000||jar.size()==0)throw new IOException();
            Enumeration<? extends ZipEntry> it=jar.entries();
            while(it.hasMoreElements()){
                ZipEntry e=it.nextElement();String n=e.getName();
                if(e.getSize()<0||(budget-=e.getSize())<0||n.startsWith("/")||n.contains("../")||n.contains("\\")||n.equals("META-INF/services/javax.annotation.processing.Processor"))
                    throw new IOException("Moteur · bibliothèque refusée");
            }
        }
    }
    static synchronized long clear(Path dir)throws IOException{
        long n=0;if(!Files.isDirectory(dir))return 0;
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(dir)){
            for(Path path:entries)if(path.getFileName().toString().matches("[a-f0-9]{64}")){
                n+=Files.size(path);Files.delete(path);
            }
        }
        return n;
    }
    static synchronized void resolve(Path root,Path cache,Source source,Consumer<String> report)throws Exception{
        Path lock=root.resolve("atelier.lock");
        if(!Files.exists(lock))return;
        if(Files.size(lock)>65536)throw new IOException("Moteur · liste trop longue");
        Files.createDirectories(cache);
        Path dest=Files.createDirectory(root.resolve("atelier-libs"));
        Set<String> seen=new HashSet<>();
        long remaining=192L<<20;
        for(String line:Files.readAllLines(lock)){
            if(line.trim().isEmpty()||line.startsWith("#"))continue;
            String[] row=line.split(" ",-1);
            if(row.length!=2||!row[1].matches("[a-f0-9]{64}")||!seen.add(row[0].replaceFirst("^[^:]+:","").replaceFirst(":[^:]+:[^:]+$",""))||seen.size()>96)
                throw new IOException("Moteur · vérifie la liste de dépendances");
            String url=url(row[0]),sha=row[1];
            Path target=cache.resolve(sha);
            if(report!=null)report.accept("Dépendance "+seen.size()+" · "+row[0].split(":")[2]);
            if(Files.isRegularFile(target)){
                try(InputStream in=Files.newInputStream(target)){if(!sha.equals(BabySources.hash(in)))Files.delete(target);}
            }
            if(!Files.exists(target)){
                Path tmp=Files.createTempFile(cache,"dependency-",".tmp");
                try{
                    try(InputStream in=source.open(url);OutputStream out=Files.newOutputStream(tmp)){
                        byte[] bytes=new byte[65536];long budget=Math.min(remaining,48L<<20);
                        for(int n;(n=in.read(bytes))!=-1;){
                            if(Thread.interrupted())throw new InterruptedException();
                            if((budget-=n)<0)throw new IOException("Moteur · bibliothèque trop grande");
                            out.write(bytes,0,n);
                        }
                    }
                    try(InputStream in=Files.newInputStream(tmp)){
                        if(!sha.equals(BabySources.hash(in)))throw new IOException("Moteur · empreinte incorrecte");
                    }
                    check(tmp);Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE);
                }finally{Files.deleteIfExists(tmp);}
            }
            if((remaining-=Files.size(target))<0)throw new IOException("Moteur · trop de dépendances");
            Files.copy(target,dest.resolve(sha+url.substring(url.length()-4)));
        }
    }
}
