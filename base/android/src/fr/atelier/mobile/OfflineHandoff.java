package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** A ticket-local handoff is committed only after the Drive source and backup are verified. */
final class OfflineHandoff {
    private static Path marker(Path dir){return dir.resolve("local-prepared");}
    static boolean ready(Path dir,String sha){
        try{return sha.matches("[0-9a-f]{64}")&&Files.isRegularFile(marker(dir),LinkOption.NOFOLLOW_LINKS)
            &&Files.size(marker(dir))==64&&sha.equals(new String(Files.readAllBytes(marker(dir)),StandardCharsets.US_ASCII));}
        catch(IOException e){return false;}
    }
    private static byte[] checked(Path dir,String sha,int max)throws IOException{
        Path source=dir.resolve("source.zip");
        if(max<1||max>24*1024*1024||!sha.matches("[0-9a-f]{64}")||!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)
            ||Files.size(source)<1||Files.size(source)>max)throw new IOException("Source locale invalide");
        byte[] zip=Files.readAllBytes(source);
        try{
            String actual=String.format("%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(zip)));
            if(zip.length>max||!sha.equals(actual))throw new IOException("Empreinte source locale différente");
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
        return zip;
    }
    static void stage(Path dir,String sha,int max)throws IOException{
        checked(dir,sha,max);
        Files.write(dir.resolve("local-prepared.tmp"),sha.getBytes(StandardCharsets.US_ASCII));
        ReleaseCheckpoint.commit(dir,"local-prepared.tmp","local-prepared");
    }
    static byte[] read(Path dir,String sha,int max)throws IOException{
        if(!ready(dir,sha))throw new IOException("Source non remise");
        return checked(dir,sha,max);
    }
    static void fail(Path dir,String reason)throws IOException{
        if(!reason.matches("[a-z_]{1,40}"))throw new IOException("Phase invalide");
        Files.write(dir.resolve("local-failure.tmp"),reason.getBytes(StandardCharsets.US_ASCII));
        ReleaseCheckpoint.commit(dir,"local-failure.tmp","local-failure");
    }
    static String failure(Path dir){
        Path p=dir.resolve("local-failure");
        try{if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)<=40){
            String reason=new String(Files.readAllBytes(p),StandardCharsets.US_ASCII);
            if(reason.matches("[a-z_]{1,40}"))return reason;
        }}catch(IOException ignored){}
        return "";
    }
}
