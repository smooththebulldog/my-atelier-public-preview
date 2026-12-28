package fr.atelier.mobile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class DriveRelease {
    static final String APK="application/vnd.android.package-archive";
    static final int MAX=48*1024*1024;
    private static String base(String id)throws Exception{
        if(!DriveInbox.FILE.matcher(id).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
        return "/drive/v3/files/"+id+"?";
    }
    private static JSONObject json(byte[] data)throws Exception{
        return new JSONObject(new String(data,StandardCharsets.UTF_8));
    }
    static void validate(JSONObject file,String id,String name,String sha,String mime)throws Exception{
        validate(file,id,name,sha,mime,DriveVault.parent(name));
    }
    static void validate(JSONObject file,String id,String name,String sha,String mime,String folder)throws Exception{
        JSONArray parents=file.getJSONArray("parents");
        if(!id.equals(file.getString("id"))||!name.equals(file.getString("name"))
            ||parents.length()!=1||!folder.equals(parents.getString(0))
            ||!Boolean.FALSE.equals(file.opt("shared"))||!Boolean.FALSE.equals(file.opt("trashed"))
            ||!sha.equals(file.optString("sha256Checksum"))||!mime.equals(file.optString("mimeType")))
            throw new DriveMailbox.Blocked("empreinte_differente");
    }
    private static JSONObject info(DriveMailbox.NativeGet api,String id)throws Exception{
        return json(api.get(base(id)+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192));
    }
    static byte[] referenceSource(DriveAck.Writer api,String id,String sha,int max)throws Exception{
        DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
        if(!id.equals(sourceId(api,sha)))throw new DriveMailbox.Blocked("source_absente");
        JSONObject m=info(api,id);validate(m,id,"SRC-"+sha+".zip",sha,"application/zip",DriveTicket.FOLDER);
        long size=m.optLong("size",-1);if(size<1||size>max)throw new DriveMailbox.Blocked("reponse_trop_volumineuse");
        byte[] zip=api.get(base(id)+"alt=media",max);
        if(zip.length!=size||!sha.equals(DriveMailbox.sha256(zip)))throw new DriveMailbox.Blocked("empreinte_differente");
        return zip;
    }
    static byte[] source(DriveMailbox.NativeGet api,String sha)throws Exception{
        return source(api,sha,4*1024*1024);
    }
    static byte[] source(DriveMailbox.NativeGet api,String sha,int max)throws Exception{
        return source(api,sha,max,new TransferMetrics("Sources",x->{}));
    }
    static byte[] source(DriveMailbox.NativeGet api,String sha,int max,TransferMetrics metric)throws Exception{
        if(!sha.matches("[0-9a-f]{64}")||max<1||max>24*1024*1024)throw new IllegalArgumentException();
        String name="SRC-"+sha+".zip";
        String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+name+"'";
        JSONObject listing=json(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
            "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536));
        JSONArray files=listing.getJSONArray("files");
        if(files.length()!=1||listing.has("nextPageToken"))throw new DriveMailbox.Blocked("source_absente");
        String id=files.getJSONObject(0).getString("id");
        JSONObject metadata=info(api,id);validate(metadata,id,name,sha,"application/zip");
        metric.total(metadata.optLong("size",0));long start=System.nanoTime();
        byte[] zip=api.get(base(id)+"alt=media",max);metric.record(zip.length,System.nanoTime()-start);
        if(!DriveMailbox.sha256(zip).equals(sha))throw new DriveMailbox.Blocked("empreinte_differente");
        return zip;
    }

    // Source metadata is rechecked even when verified local ranges have survived a network interruption.
    static byte[] sourceDurable(DriveAck.Writer api,String sha,int max,java.nio.file.Path cache)throws Exception{
        return sourceDurable(api,sha,max,cache,new TransferMetrics("Sources",x->{}));
    }
    static byte[] sourceDurable(DriveAck.Writer api,String sha,int max,java.nio.file.Path cache,TransferMetrics metric)throws Exception{
        if(!sha.matches("[0-9a-f]{64}")||max<1||max>24*1024*1024)throw new IllegalArgumentException();
        String name="SRC-"+sha+".zip";
        String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+name+"'";
        JSONObject listing=json(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
            "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536));
        JSONArray files=listing.getJSONArray("files");
        if(files.length()!=1||listing.has("nextPageToken"))throw new DriveMailbox.Blocked("source_absente");
        String id=files.getJSONObject(0).getString("id");
        JSONObject m=info(api,id);validate(m,id,name,sha,"application/zip");
        long size=m.optLong("size",-1);
        if(size<1||size>max)throw new DriveMailbox.Blocked("reponse_trop_volumineuse");
        metric.total(size);return DurableTransfer.read(cache,(int)size,sha,(offset,n)->{long start=System.nanoTime();byte[] part=api.fileRange(id,offset,n,(int)size);metric.record(part.length,System.nanoTime()-start);return part;});
    }
    /** New optional map is read only from the same private relay, never a URL supplied by a ticket. */
    private static byte[] sourceMap(DriveAck.Writer api,String sha)throws Exception{
        String name="MAP-"+sha+".json";
        String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+name+"'";
        try{
            JSONObject listing=json(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
                "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536));
            JSONArray files=listing.getJSONArray("files");
            if(files.length()!=1||listing.has("nextPageToken"))return null;
            String id=files.getJSONObject(0).getString("id");JSONObject m=info(api,id);
            String digest=m.optString("sha256Checksum");long size=m.optLong("size",-1);
            if(!digest.matches("[0-9a-f]{64}")||size<1||size>SourceDelta.MAP_MAX)return null;
            validate(m,id,name,digest,"application/json",DriveTicket.FOLDER);
            byte[] data=api.get(base(id)+"alt=media",(int)size);
            return data.length==size&&digest.equals(DriveMailbox.sha256(data))?data:null;
        }catch(InterruptedException stopped){throw stopped;}
         catch(Exception bad){if(Thread.currentThread().isInterrupted())throw new InterruptedException();return null;}
    }
    static byte[] sourceDurable(DriveAck.Writer api,String sha,int max,java.nio.file.Path cache,java.nio.file.Path persistent,String project,java.util.function.LongConsumer downloaded)throws Exception{
        return sourceDurable(api,sha,max,cache,persistent,project,new TransferMetrics("Sources",x->{},downloaded));
    }
    static byte[] sourceDurable(DriveAck.Writer api,String sha,int max,java.nio.file.Path cache,java.nio.file.Path persistent,String project,TransferMetrics metric)throws Exception{
        if(!sha.matches("[0-9a-f]{64}")||max<1||max>24*1024*1024)throw new IllegalArgumentException();
        DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
        String id=sourceId(api,sha),name="SRC-"+sha+".zip";
        JSONObject m=info(api,id);validate(m,id,name,sha,"application/zip",DriveTicket.FOLDER);
        long size=m.optLong("size",-1);if(size<1||size>max)throw new DriveMailbox.Blocked("reponse_trop_volumineuse");
        metric.total(size);byte[] manifest=size>=2*1024*1024?sourceMap(api,sha):null;
        return SourceDelta.read(persistent,project,cache,(int)size,sha,manifest,(offset,n)->{
            long start=System.nanoTime();byte[] data=api.fileRange(id,offset,n,(int)size);metric.record(data.length,System.nanoTime()-start);return data;
        });
    }
    static void publish(DriveAck.Writer api,String id,String name,byte[] content)throws Exception{
        publish(api,id,name,content,null);
    }
    static void publish(DriveAck.Writer api,String id,String name,byte[] content,java.nio.file.Path cache)throws Exception{

        if(content.length>MAX)throw new IllegalArgumentException();
        String mime=DriveVault.mime(name);
        String sha=DriveMailbox.sha256(content);
        DriveMailbox.confirmPrivateFolder(api,DriveVault.parent(name));
        JSONObject m;
        try{m=info(api,id);}
        catch(DriveMailbox.Blocked missing){
            if(!"dossier_ou_fichier_introuvable".equals(missing.code))throw missing;
            api.create(id,name,content);
            m=info(api,id);
        }
        // The Drive API supplies the server-computed SHA-256 for binary APKs. Compare the
        // exact length, SHA-256, MIME type, ID, name and private parent before accepting it.
        // The caller already verified the signed APK locally; no second 35 MiB transfer.
        if(APK.equals(mime)){
            if(content.length<1)throw new DriveMailbox.Blocked("empreinte_differente");
            validateSized(m,id,name,sha,mime,DriveVault.parent(name),content.length);
            return;
        }
        validate(m,id,name,sha,mime);
        if(cache!=null&&content.length>=4*1024*1024){
            DurableTransfer.read(cache,content.length,sha,(offset,n)->api.fileRange(id,offset,n,content.length));
        }else if(!sha.equals(api.readDigest(id,content.length)))
            throw new DriveMailbox.Blocked("empreinte_differente");
    }
    private static String sourceId(DriveAck.Writer api,String sha)throws Exception{
        if(!sha.matches("[0-9a-f]{64}"))throw new IllegalArgumentException();
        String name="SRC-"+sha+".zip";
        String q="'"+DriveTicket.FOLDER+"' in parents and trashed = false and name = '"+name+"'";
        JSONObject listing=json(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
            "&pageSize=50&fields=nextPageToken%2Cfiles%28id%29",65536));
        JSONArray files=listing.getJSONArray("files");
        if(files.length()!=1||listing.has("nextPageToken"))throw new DriveMailbox.Blocked("source_absente");
        return files.getJSONObject(0).getString("id");
    }
    private static JSONObject maybeInfo(DriveAck.Writer api,String id)throws Exception{
        try{return info(api,id);}catch(DriveMailbox.Blocked e){if("dossier_ou_fichier_introuvable".equals(e.code))return null;throw e;}
    }
    private static void validateSized(JSONObject meta,String id,String name,String sha,String mime,String folder,int size)throws Exception{
        validate(meta,id,name,sha,mime,folder);
        if(meta.optLong("size",-1)!=size)throw new DriveMailbox.Blocked("empreinte_differente");
    }
    static boolean backupSource(DriveAck.Writer api,String id,String name,String sha,byte[] data,java.nio.file.Path cache)throws Exception{
        if(!sha.matches("[0-9a-f]{64}")||!name.matches("Projet-[a-z][a-z0-9-]{0,62}-"+sha+"[.]zip")||!sha.equals(DriveMailbox.sha256(data)))throw new DriveMailbox.Blocked("empreinte_differente");
        return backup(api,sourceId(api,sha),"SRC-"+sha+".zip",id,name,data,cache);
    }
    static boolean backupApk(DriveAck.Writer api,String source,String original,String id,String name,byte[] data,java.nio.file.Path cache)throws Exception{
        if(!original.matches("APK-"+DriveStatusTicket.ID.pattern()+"[.]apk")||
            !name.matches("Projet-[a-z][a-z0-9-]{0,62}-"+java.util.regex.Pattern.quote(original.substring(4))))throw new DriveMailbox.Blocked("identifiant_invalide");
        return backup(api,source,original,id,name,data,cache);
    }
    // Local bytes and the original remote object have already been checked, including the APK signature.
    // The independently re-read destination metadata proves equality to those bytes, without downloading twice.
    private static boolean backup(DriveAck.Writer api,String source,String original,String id,String name,byte[] data,java.nio.file.Path cache)throws Exception{
        if(source.equals(id)||data.length<1||data.length>MAX)throw new DriveMailbox.Blocked("identifiant_invalide");
        String sha=DriveMailbox.sha256(data),mime=DriveVault.mime(name);
        DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
        DriveMailbox.confirmPrivateFolder(api,DriveVault.PROJECTS);
        validateSized(info(api,source),source,original,sha,mime,DriveTicket.FOLDER,data.length);
        JSONObject dest=maybeInfo(api,id);
        if(dest!=null){validateSized(dest,id,name,sha,mime,DriveVault.PROJECTS,data.length);return true;}
        try{api.copyFile(source,id,name);}
        catch(Exception e){
            if(e instanceof InterruptedException||Thread.currentThread().isInterrupted())throw e;
            if(e instanceof DriveMailbox.Blocked&&"empreinte_differente".equals(((DriveMailbox.Blocked)e).code))throw e;
            // Reconcile an uncertain response using the SAME reserved ID before considering fallback.
            dest=maybeInfo(api,id);
            if(dest!=null){validateSized(dest,id,name,sha,mime,DriveVault.PROJECTS,data.length);return true;}
            boolean fallback=e instanceof UnsupportedOperationException;
            if(e instanceof DriveMailbox.Blocked){String code=((DriveMailbox.Blocked)e).code;
                fallback="reponse_refusee".equals(code)||"droits_insuffisants".equals(code)||"application_non_autorisee".equals(code);
            }
            if(!fallback)throw e;
            publish(api,id,name,data,cache);return false;
        }
        dest=info(api,id);
        validateSized(dest,id,name,sha,mime,DriveVault.PROJECTS,data.length);
        return true;
    }
    static byte[] result(String id,String project,String source,String file,String sha)throws Exception{
        return result(id,project,source,file,sha,BabyRelease.selected(project,source)?BabyRelease.CERT:ReleaseSigner.CERT);
    }
    static byte[] result(String id,String project,String source,String file,String sha,String cert)throws Exception{
        if(!cert.matches("[A-F0-9]{64}"))throw new IllegalArgumentException();
        // Fixed ordering keeps retries byte-identical across process restarts.
        return ("{\"schema\":1,\"id\":\""+id+"\",\"project\":\""+project+"\",\"source_sha256\":\""+source+
            "\",\"state\":\"published\",\"apk_id\":\""+file+"\",\"apk_sha256\":\""+sha+
            "\",\"certificate_sha256\":\""+cert+"\"}").getBytes(StandardCharsets.UTF_8);
    }
}
