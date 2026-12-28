package fr.atelier.mobile;
import java.io.*;
import java.util.regex.*;
import java.net.URLEncoder;
import java.nio.file.Files;
import android.content.Context;
import android.net.Uri;
import org.json.*;

final class AtelierUpdate {
    static final Pattern NAME=Pattern.compile("Atelier-Mobile-([1-9][0-9]{0,8})-signe[.]apk");
    static final String APK="application/vnd.android.package-archive";
    static final class DirectRequired extends IOException { DirectRequired(){super("Transfert direct requis");} }
    static JSONObject latest(DriveAck.Writer api,long current)throws Exception{
        DriveMailbox.confirmPrivateFolder(api,DriveVault.PROJECTS);
        String q="'"+DriveVault.PROJECTS+"' in parents and trashed = false and name contains 'Atelier-Mobile-'";
        String base="/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+
            "&pageSize=50&fields=nextPageToken%2Cfiles%28id%2Cname%29";
        long best=current;String id="",token="";boolean duplicate=false;
        for(int page=0;page<20;page++){
            JSONObject listing=new JSONObject(new String(api.get(base+token,65536),"UTF-8"));
            JSONArray files=listing.getJSONArray("files");
            for(int i=0;i<files.length();i++){
                JSONObject f=files.getJSONObject(i);
                Matcher m=NAME.matcher(f.getString("name"));
                if(m.matches()){
                    long candidate=Long.parseLong(m.group(1));String candidateId=f.getString("id");
                    if(candidate>best){best=candidate;id=candidateId;duplicate=false;}
                    else if(candidate==best&&best>current&&!id.equals(candidateId))duplicate=true;
                }
            }
            if(!listing.has("nextPageToken"))break;
            if(page==19)throw new IOException("Liste incomplète");
            token="&pageToken="+URLEncoder.encode(listing.getString("nextPageToken"),"UTF-8");
        }
        if(best==current)return null;
        if(duplicate)throw new IOException("Plusieurs APK pour la même version");
        if(!DriveInbox.FILE.matcher(id).matches())throw new IOException();
        JSONObject meta=new JSONObject(new String(api.get("/drive/v3/files/"+id+"?fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),"UTF-8"));
        String sha=meta.getString("sha256Checksum");
        if(!sha.matches("[a-f0-9]{64}")||meta.getLong("size")<1||meta.getLong("size")>DriveRelease.MAX)throw new IOException("Mise à jour invalide");
        DriveRelease.validate(meta,id,"Atelier-Mobile-"+best+"-signe.apk",sha,APK,DriveVault.PROJECTS);
        return meta.put("code",best);
    }
    static JSONObject exact(DriveAck.Writer api,RemoteUpdateTicket t)throws Exception{
        DriveMailbox.confirmPrivateFolder(api,DriveVault.PROJECTS);
        String name="Atelier-Mobile-"+t.code+"-signe.apk";
        String q="'"+DriveVault.PROJECTS+"' in parents and trashed = false and name = '"+name+"'";
        JSONObject listing=new JSONObject(new String(api.get("/drive/v3/files?q="+URLEncoder.encode(q,"UTF-8")+"&pageSize=50&fields=nextPageToken%2Cfiles%28id%2Cname%29",65536),"UTF-8"));
        JSONArray files=listing.getJSONArray("files");if(files.length()!=1||listing.has("nextPageToken"))throw new IOException("Version distante absente ou ambiguë");
        String id=files.getJSONObject(0).getString("id");if(!DriveInbox.FILE.matcher(id).matches())throw new IOException();
        JSONObject meta=new JSONObject(new String(api.get("/drive/v3/files/"+id+"?fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),"UTF-8"));
        if(!t.sha.equals(meta.getString("sha256Checksum"))||meta.getLong("size")<1||meta.getLong("size")>DriveRelease.MAX)throw new IOException("Empreinte distante différente");
        DriveRelease.validate(meta,id,name,t.sha,APK,DriveVault.PROJECTS);return meta.put("code",t.code);
    }
    static void validate(Context c,File file)throws Exception{
        LocalApk.Info candidate=LocalApk.inspect(c,file,true);
        long current=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
        JobPolicy.verifyUpdate(c.getPackageName(),current,ReleaseSigner.CERT,candidate.pkg,candidate.code,candidate.cert);
    }
    static File directory(Context c){return new File(c.getCacheDir(),"atelier-updates");}
    static File ready(Context c){return new File(directory(c),"verified.apk");}
    static LocalApk.Info prepare(Context c)throws Exception{return prepare(c,null);}
    static synchronized LocalApk.Info prepare(Context c,RemoteUpdateTicket expected)throws Exception{
        long current=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
        if(expected!=null){
            if(!expected.valid(System.currentTimeMillis()/1000,current))throw new IOException("Mise à jour expirée");
            File cached=ready(c);
            if(cached.isFile())try{LocalApk.Info info=LocalApk.inspect(c,cached,false);if(expected.matches(info.code,LocalRelease.digest(cached))){validate(c,cached);return info;}}catch(Exception invalid){/* try authorized sources */}
            File local=PendingApkInstall.localForUpdate(c,expected);
            if(local!=null){
                File dir=directory(c);Files.createDirectories(dir.toPath());File pending=new File(dir,"pending.apk");
                try{Files.copy(local.toPath(),pending.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    if(!expected.matches(LocalApk.inspect(c,pending,false).code,LocalRelease.digest(pending)))throw new IOException("APK local différent");
                    validate(c,pending);LocalApk.Info info=LocalApk.inspect(c,pending,false);
                    ReleaseCheckpoint.commit(dir.toPath(),pending.getName(),ready(c).getName());return info;
                }finally{pending.delete();}
            }
        }
        if(expected!=null&&expected.transfer!=null){
            try{
                File dir=directory(c);Files.createDirectories(dir.toPath());
                File direct=new File(dir,"direct-"+expected.sha+".apk");
                RemoteUpdate.state(c,"download_https");
                TransferMetrics metric=new TransferMetrics("APK HTTPS",x->RemoteUpdate.state(c,"download_https"));
                long started=android.os.SystemClock.elapsedRealtime();
                try{
                    expected.transfer.read(c,direct.toPath(),metric,"apk");metric.finish();
                    RemoteUpdate.progress(c,expected.transfer.size,expected.transfer.size,metric.averageRate());
                }finally{
                    RemoteUpdate.prefs(c).edit().putLong("https_elapsed_ms",android.os.SystemClock.elapsedRealtime()-started)
                        .putLong("https_network_bytes",metric.bytes()).putString("https_id",expected.id).apply();
                }
                RemoteUpdate.state(c,"verify_https");
                validate(c,direct);
                LocalApk.Info info=LocalApk.inspect(c,direct,false);
                if(!expected.matches(info.code,LocalRelease.digest(direct)))throw new IOException("APK direct différent");
                ReleaseCheckpoint.commit(dir.toPath(),direct.getName(),ready(c).getName());
                return info;
            }catch(InterruptedException stopped){throw stopped;}
             catch(Exception unavailable){RemoteUpdate.state(c,RemoteUpdate.driveFallback(c)?"https_failed_drive":"https_failed_no_fallback");}
        }
        if(expected!=null&&!RemoteUpdate.driveFallback(c))throw new DirectRequired();
        DriveAck.Writer api=VaultSync.api(c);
        JSONObject m=expected==null?latest(api,current):exact(api,expected);
        if(m==null){if(expected==null)ready(c).delete();return null;}
        if(expected!=null&&(!expected.valid(System.currentTimeMillis()/1000,current)||!expected.matches(m.getLong("code"),m.getString("sha256Checksum"))))throw new IOException("Version distante différente");
        File dir=directory(c);Files.createDirectories(dir.toPath());
        File existing=ready(c);
        if(existing.isFile()){
            try{
                if(existing.length()==m.getLong("size")&&LocalRelease.digest(existing).equals(m.getString("sha256Checksum"))){
                    validate(c,existing);LocalApk.Info cached=LocalApk.inspect(c,existing,false);
                    if(cached.code==m.getLong("code"))return cached;
                }
            }catch(Exception invalid){ /* download the verified replacement */ }
            existing.delete();
        }
        File pending=new File(dir,"pending.apk");
        try{
            int total=m.getInt("size");
            String sha=m.getString("sha256Checksum");
            File durable=new File(dir,"drive-"+sha+".apk");
            if(expected!=null)RemoteUpdate.state(c,"download_drive");
            final String transferAccount=RemoteUpdate.account(c);long begin=System.nanoTime();long[] network={0};
            DurableTransfer.read(durable.toPath(),total,sha,(offset,n)->{
                if(expected!=null&&(!RemoteUpdate.allowed(c,transferAccount)||!expected.valid(System.currentTimeMillis()/1000,current)))throw new IOException("Transfert annulé ou expiré");
                byte[] bytes=api.fileRange(m.getString("id"),offset,n,total);network[0]+=bytes.length;
                if(expected!=null)RemoteUpdate.progress(c,offset+bytes.length,total,(long)(network[0]*1e9/Math.max(1,System.nanoTime()-begin)));return bytes;
            });
            if(expected!=null)RemoteUpdate.progress(c,total,total,(long)(network[0]*1e9/Math.max(1,System.nanoTime()-begin)));
            Files.move(durable.toPath(),pending.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            if(expected!=null)RemoteUpdate.state(c,"verify_drive");
            validate(c,pending);
            LocalApk.Info info=LocalApk.inspect(c,pending,false);
            if(info.code!=m.getLong("code"))throw new IOException("Version incohérente");
            ReleaseCheckpoint.commit(dir.toPath(),pending.getName(),ready(c).getName());
            return info;
        }finally{pending.delete();}
    }
    static String check(Context c)throws Exception{
        LocalApk.Info info=prepare(c);return info==null?"Aucune version plus récente dans le dossier Projets.":"Version "+info.version+" signée et vérifiée.";
    }
    static String export(Context c,Uri uri)throws Exception{
        File file=ready(c);
        validate(c,file);
        try(OutputStream out=c.getContentResolver().openOutputStream(uri,"wt")){Files.copy(file.toPath(),out);}
        try(InputStream in=c.getContentResolver().openInputStream(uri)){
            if(!LocalRelease.digest(file).equals(BabySources.hash(in)))throw new IOException("Copie incomplète");
        }
        return "Mise à jour vérifiée. Ouvre l’APK dans Fichiers et confirme l’installation.";
    }
}
