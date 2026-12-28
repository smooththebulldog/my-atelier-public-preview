package fr.atelier.mobile;
import java.io.*;
import java.net.URLEncoder;
import java.security.*;
import java.util.*;
import org.json.*;

final class DriveVault {
    static final String ROOT="REDACTED_REFERENCE_0042",KEYS="REDACTED_REFERENCE_0027",PROJECTS="REDACTED_REFERENCE_0033";
    static String parent(String name){
        if(name.equals(SETTINGS))return ROOT;
        if(name.endsWith(".aam"))return KEYS;
        if(name.startsWith("My-Babyphone-")||name.startsWith("Projet-"))return PROJECTS;
        return DriveTicket.FOLDER;
    }
    static final String SETTINGS="Atelier-reglages.aam";
    static String name(boolean baby){return baby?"Atelier-MyBabyphone.aam":"Atelier-signature.aam";}
    static String mime(String name){
        if(name.endsWith(".aam"))return "application/octet-stream";
        if(name.endsWith(".zip"))return "application/zip";
        return name.endsWith(".apk")?DriveRelease.APK:"application/json";
    }
    static byte[] seal(KeyStore.PrivateKeyEntry entry,char[] pass)throws Exception{
        KeyImport.prove(entry.getPrivateKey(),entry.getCertificate());
        KeyStore portable=KeyStore.getInstance("PKCS12");
        portable.load(null,pass);
        portable.setKeyEntry("signature",entry.getPrivateKey(),pass,entry.getCertificateChain());
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        portable.store(buf,pass);
        byte[] raw=buf.toByteArray();
        try{return BackupCipher.seal(raw,pass);}
        finally{Arrays.fill(raw,(byte)0);}
    }
    static KeyStore.PrivateKeyEntry open(byte[] data,char[] pass,boolean baby)throws Exception{
        byte[] raw=BackupCipher.open(new ByteArrayInputStream(data),pass);
        try{
            KeyStore.PrivateKeyEntry entry=KeyImport.read(new ByteArrayInputStream(raw),pass,pass,baby);
            KeyImport.prove(entry.getPrivateKey(),entry.getCertificate());
            return entry;
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static final class Missing extends FileNotFoundException {}
    static byte[] latest(DriveAck.Writer api,String name)throws Exception{
        if(!name.matches("Cle-fr[.]atelier[.]labs[.]p_[a-z][a-z0-9_]{0,62}[.]aam")&&!name.equals(SETTINGS)&&!name.equals(name(true))&&!name.equals(name(false)))throw new IOException();
        try{return fetch(api,name,parent(name));}
        catch(Missing missing){
            if(name.startsWith("Cle-"))throw missing;
            byte[] old=fetch(api,name,DriveTicket.FOLDER);
            return old;
        }
    }
    static byte[] fetch(DriveAck.Writer api,String name,String folder)throws Exception{
        DriveMailbox.confirmPrivateFolder(api,folder);
        String q="'"+folder+"' in parents and trashed = false and name = '"+name+"'";
        String path="/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
            "&pageSize=50&fields=files%28id%29&orderBy=createdTime%20desc";
        JSONArray files=new JSONObject(new String(api.get(path,65536),"UTF-8")).getJSONArray("files");
        if(files.length()==0)throw new Missing();
        if(name.startsWith("Cle-")&&files.length()!=1)throw new IOException("Clés en double");
        String id=files.getJSONObject(0).getString("id");
        if(!DriveInbox.FILE.matcher(id).matches())throw new IOException();
        String base="/drive/v3/files/"+id+"?";
        JSONObject file=new JSONObject(new String(api.get(base+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),"UTF-8"));
        String hash=file.getString("sha256Checksum");
        DriveRelease.validate(file,id,name,hash,mime(name),folder);
        int max=name.equals(SETTINGS)?8500000:524288;
        if(file.getLong("size")>max)throw new IOException();
        byte[] bytes=api.get(base+"alt=media",max);
        if(!hash.equals(DriveMailbox.sha256(bytes)))throw new IOException();
        return bytes;
    }
}
