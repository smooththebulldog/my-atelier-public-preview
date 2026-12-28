package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Audited reference, isolated from other profiles. Never run source-supplied scripts. */
final class MirrorRecipe {
    static final String PROJECT="mirror", PKG="fr.mymirror.app", ALIAS="my-auto-mirror-production";
    static final String CERT="C7811E5BFD891B33CCED9863E8EC901FAFCFAFB224DF25FCEC269B33DDFA95DF";
    static final String SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
    static final String[][] LIBS={
        {"bcpkix-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"bcprov-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"bctls-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"bcutil-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000"}
    };
    // Exact AGP 8.13.2 Release dex archives, minSdk 26, platform 36, BC 1.87.
    static final String[][] DEX={
        {"0_bcprov-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000","2208400"},
        {"1_bcpkix-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000","382159"},
        {"2_bctls-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000","312559"},
        {"3_bcutil-jdk18on-1.87.jar","0000000000000000000000000000000000000000000000000000000000000000","217597"}
    };
    // Freshly compiled Java class SHA-256 manifest + exact AGP project DEX outputs.
    static final String[][] CODE={
        {"code-17.zip","0000000000000000000000000000000000000000000000000000000000000000","218813"},
        {"code-21.zip","0000000000000000000000000000000000000000000000000000000000000000","219419"}
    };
    interface Assets { InputStream open(String name)throws IOException; }
    static boolean selected(String p){return PROJECT.equals(p);}
    static long next(long installed,long last) throws IOException {
        long code=Math.max(125,Math.max(installed,last))+1;
        if(code<126||code>2100000000L)throw new IOException("Version Mirror incorrecte");
        return code;
    }
    static String version(long code){return "0.3."+(code-100)+"-mirror-personal";}
    static void extract(byte[] archive,Path root)throws IOException{extract(archive,root,SOURCE);}
 static void extract(byte[] archive,Path root,String expectedSha)throws IOException{
        try{
            String digest=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(archive)));
            if(!expectedSha.equals(digest))throw new IOException("Sources My Mirror : référence non reconnue");
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){
            long remaining=4L*1024*1024;int count=0;
            byte[] buf=new byte[16384];
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                String name=e.getName();
                if(!name.startsWith("app/src/main/"))continue;
                if(++count>100||e.isDirectory()||!name.matches("app/src/main/(AndroidManifest[.]xml|java/([a-zA-Z0-9_]+/)*[a-zA-Z0-9_]+[.]java|res/([a-zA-Z0-9_-]+/)*[a-zA-Z0-9_]+[.]xml)"))throw new IOException("Entrée Mirror refusée");
                Path dest=root.resolve(name.substring(4)).normalize();
                if(!dest.startsWith(root))throw new IOException();
                Files.createDirectories(dest.getParent());
                try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){
                    for(int n;(n=zip.read(buf))!=-1;){if((remaining-=n)<0||Thread.currentThread().isInterrupted())throw new IOException();out.write(buf,0,n);}
                }
            }
        }
        if(!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml")))throw new IOException();
    }
    static void libraries(Path root,Assets assets)throws IOException{
        Path dest=Files.createDirectory(root.resolve("mirror-libs"));
        for(String[] lib:LIBS){
            Path target=dest.resolve(lib[0]);
            try(InputStream in=assets.open("mirror-libs/"+lib[0])){Files.copy(in,target);}
            if(!lib[1].equals(ModuleCache.hash(target)))throw new IOException("Bibliothèque Mirror incorrecte : "+lib[0]);
        }
    }
    static void preconverted(Path root,Assets assets)throws IOException{
        verifiedArchives(root,assets,"mirror-dex",DEX);
    }
    static void codeCache(Path root,Assets assets)throws IOException{
        verifiedArchives(root,assets,"mirror-code",CODE);
    }
    private static void verifiedArchives(Path root,Assets assets,String folder,String[][] archives)throws IOException{
        Path staging=Files.createTempDirectory(root,folder+"-");
        try{
            for(String[] dex:archives){
                Path target=staging.resolve(dex[0]);
                long remaining=Long.parseLong(dex[2]);
                try(InputStream in=assets.open(folder+"/"+dex[0]);OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)){
                    byte[] buf=new byte[65536];
                    for(int n;(n=in.read(buf))!=-1;){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        if((remaining-=n)<0)throw new IOException("Archive DEX Mirror trop grande");
                        out.write(buf,0,n);
                    }
                }
                if(remaining!=0||!dex[1].equals(ModuleCache.hash(target)))throw new IOException("Archive DEX Mirror incorrecte : "+dex[0]);
            }
            Files.move(staging,root.resolve(folder),StandardCopyOption.ATOMIC_MOVE);
        }finally{
            if(Files.exists(staging)){
                try(java.util.stream.Stream<Path> paths=Files.list(staging)){
                    for(Path path:paths.toArray(Path[]::new))Files.deleteIfExists(path);
                }
                Files.deleteIfExists(staging);
            }
        }
    }
    private MirrorRecipe(){}
}
