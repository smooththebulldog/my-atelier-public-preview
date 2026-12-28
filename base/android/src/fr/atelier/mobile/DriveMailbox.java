package fr.atelier.mobile;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Fixed Google Drive endpoint and bounded, private release-ticket retrieval. */
final class DriveMailbox {
    private static final Pattern FILE=Pattern.compile("[A-Za-z0-9_-]{1,160}");
    private static final Pattern UUID=Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");
    private static final Pattern SHA=Pattern.compile("[a-f0-9]{64}");
    private static final Pattern TOKEN=Pattern.compile("[A-Za-z0-9_.~+/=-]{1,4096}");
    private static final int MAX_TICKET=1024, MAX_META=8192;

    interface NativeGet { byte[] get(String path,int maxSize) throws Exception; }
    static final class Blocked extends IOException {
        final String code;final long retryAfter;
        Blocked(String reason){this(reason,0);}
        Blocked(String reason,long delay){super(reason);code=reason;retryAfter=delay;}
    }
    private DriveMailbox(){}

    static String classify(int status,String reason){
        if(status==401)return "connexion_requise";
        if(status==429 || status==403 && ("rateLimitExceeded".equals(reason)||"userRateLimitExceeded".equals(reason)||"dailyLimitExceeded".equals(reason)||"quotaExceeded".equals(reason)||"downloadQuotaExceeded".equals(reason)))return "quota_temporaire";
        if(status==403 && "storageQuotaExceeded".equals(reason))return "stockage_plein";
        if(status==403 && ("accessNotConfigured".equals(reason)||"SERVICE_DISABLED".equals(reason)))return "api_desactivee";
        if(status==403 && "appNotAuthorizedToFile".equals(reason))return "application_non_autorisee";
        if(status==403 && ("insufficientPermissions".equals(reason)||"ACCESS_TOKEN_SCOPE_INSUFFICIENT".equals(reason)))return "portee_insuffisante";
        if(status==403 && "domainPolicy".equals(reason))return "politique_domaine";
        if(status==403)return "droits_insuffisants";
        if(status==404)return "dossier_ou_fichier_introuvable";
        if(status==408||status>=500&&status<=599)return "connexion_temporaire";
        return "reponse_refusee";
    }
    static long retrySeconds(int failures,String retryAfter){
        long base = Math.min(21600L,60L<<(Math.min(10,Math.max(0,failures))));
        if(retryAfter!=null&&retryAfter.matches("[0-9]{1,12}"))
            return Math.max(base,Long.parseLong(retryAfter));
        return base;
    }

    static DriveAck.Writer google(String bearer) throws Blocked{
        if(bearer==null||!TOKEN.matcher(bearer).matches())throw new Blocked("connexion_requise");
        return new DriveAck.Writer(){
        public String allocate()throws Exception{
            byte[] data=request("/drive/v3/files/generateIds?count=1&space=drive&type=files",8192,null);
            return new JSONObject(new String(data,StandardCharsets.UTF_8)).getJSONArray("ids").getString(0);
        }
        public void create(String id,String name,byte[] data)throws Exception{
            String mime=DriveVault.mime(name);
            String boundary="atelier_"+java.util.UUID.randomUUID();
            JSONObject meta=new JSONObject().put("id",id).put("name",name)
                .put("parents",new JSONArray().put(DriveVault.parent(name))).put("mimeType",mime);
            String part="--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n";
            String header=part+meta+"\r\n--"+boundary+"\r\nContent-Type: "+mime+"\r\n\r\n";
            request("/upload/drive/v3/files?uploadType=multipart&fields=id",8192,
                new byte[][]{boundary.getBytes(StandardCharsets.UTF_8),header.getBytes(StandardCharsets.UTF_8),data,
                ("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8)});
        }
        public void copyFile(String source,String id,String name)throws Exception{
            if(!DriveInbox.FILE.matcher(source).matches()||!DriveInbox.FILE.matcher(id).matches()||source.equals(id)
                ||!name.matches("Projet-[a-z][a-z0-9-]{0,62}-(?:[0-9a-f]{64}[.]zip|"+DriveStatusTicket.ID.pattern()+"[.]apk)"))
                throw new Blocked("identifiant_invalide");
            JSONObject meta=new JSONObject().put("id",id).put("name",name)
                .put("parents",new JSONArray().put(DriveVault.PROJECTS)).put("mimeType",DriveVault.mime(name));
            byte[] data=meta.toString().getBytes(StandardCharsets.UTF_8);
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://www.googleapis.com/drive/v3/files/"+source+"/copy?ignoreDefaultVisibility=true&fields=id").openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(60000);
            c.setRequestMethod("POST");c.setRequestProperty("Authorization","Bearer "+bearer);
            c.setRequestProperty("Content-Type","application/json; charset=UTF-8");c.setDoOutput(true);c.setFixedLengthStreamingMode(data.length);
            try{
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                try(OutputStream out=c.getOutputStream()){out.write(data);}
                int status=c.getResponseCode();
                if(status==409)return; // reserved ID: caller rechecks metadata, not success by status alone
                if(status!=200&&status!=201)throw new Blocked(classify(status,errorReason(c)),retrySeconds(0,c.getHeaderField("Retry-After")));
                JSONObject result=new JSONObject(new String(bounded(c.getInputStream(),MAX_META),StandardCharsets.UTF_8));
                if(!id.equals(result.optString("id")))throw new Blocked("empreinte_differente");
            }catch(SocketTimeoutException|UnknownHostException|SocketException e){throw new Blocked("connexion_temporaire");}
            finally{c.disconnect();}
        }
        public byte[] get(String path,int limit)throws Exception{
            boolean list=path.matches("/drive/v3/files\\?q=[A-Za-z0-9_%+.-]{1,1400}&pageSize=50&fields=[A-Za-z0-9_%+.-]{1,220}(&pageToken=[A-Za-z0-9_%+.-]{1,3200})?");
            if(!list&&!path.matches("/drive/v3/files[?]q=[A-Za-z0-9_%+.-]{1,1400}&pageSize=50&fields=files%28id%29&orderBy=createdTime%20desc")&&!path.matches("/drive/v3/files/[A-Za-z0-9_-]{1,160}\\?(alt=media|fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum|fields=id,shared,trashed,mimeType)"))
                throw new Blocked("identifiant_invalide");
            return request(path,limit,null);
        }
        private byte[] request(String path,int limit,byte[][] upload)throws Exception{
            return request(path,limit,upload,-1,0);
        }
        public byte[] toolRange(int index,int start,int length)throws Exception{
            if(index<0||index>=ToolPacks.IDS.length||start<0||length<1||length>ToolPacks.CHUNK||start>ToolPacks.size(index)-length)throw new IllegalArgumentException();
            return request("/drive/v3/files/"+ToolPacks.IDS[index]+"?alt=media",length,null,start,ToolPacks.size(index));
        }
        public void toolStream(int index,int start,int length,OutputStream sink)throws Exception{
            if(index<0||index>=ToolPacks.IDS.length||start<0||length<1||length>ToolPacks.STREAM_CHUNK||start>ToolPacks.size(index)-length)throw new IllegalArgumentException();
            String span=start+"-"+(start+length-1);
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://www.googleapis.com/drive/v3/files/"+ToolPacks.IDS[index]+"?alt=media").openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(25000);
            c.setReadTimeout(60000);
            c.setRequestMethod("GET");
            c.setRequestProperty("Authorization","Bearer "+bearer);
            c.setRequestProperty("Range","bytes="+span);
            c.setRequestProperty("Accept-Encoding","identity");
            try{
                int status=c.getResponseCode();
                if(status!=206){
                    if(status==200)throw new Blocked("reponse_refusee");
                    String reason=errorReason(c);
                    String delay=c.getHeaderField("Retry-After");
                    long wait=delay!=null&&delay.matches("[0-9]{1,9}")?Long.parseLong(delay):0;
                    throw new Blocked(classify(status,reason),wait);
                }
                String encoding=c.getContentEncoding();
                if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))throw new Blocked("reponse_refusee");
                long contentLength=c.getContentLengthLong();
                validateToolRange(c.getHeaderField("Content-Range"),contentLength,start,length,ToolPacks.size(index));
                try(InputStream in=new BufferedInputStream(c.getInputStream(),65536)){
                    copyToolRange(in,sink,length);
                }
            }catch(SocketTimeoutException|UnknownHostException|SocketException e){throw new Blocked("connexion_temporaire");}
            finally{c.disconnect();}
        }
        public void deliveryStream(DriveDeliveryTicket ticket,long offset,OutputStream sink)throws Exception{
            if(ticket==null||!DriveInbox.FILE.matcher(ticket.file).matches()||ticket.size<0||ticket.size>DriveDeliveryTicket.MAX||offset<0||offset>ticket.size)throw new Blocked("identifiant_invalide");
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://www.googleapis.com/drive/v3/files/"+ticket.file+"?alt=media").openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(30000);
            c.setRequestMethod("GET");c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("Accept-Encoding","identity");
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-"+(ticket.size-1));
            try{
                int status=c.getResponseCode();
                if(status!=200&&status!=206)throw new Blocked(classify(status,errorReason(c)),retrySeconds(0,c.getHeaderField("Retry-After")));
                if(!DeliveryRecovery.response(offset,ticket.size,status,c.getHeaderField("Content-Range"),c.getContentLengthLong()))throw new Blocked("reponse_refusee");
                String encoding=c.getContentEncoding();
                if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))throw new Blocked("reponse_refusee");
                try(InputStream in=new BufferedInputStream(c.getInputStream(),65536)){copyToolRange(in,sink,(int)(ticket.size-offset));}
            }finally{c.disconnect();}
        }
        public void engineStream(String id,int start,int length,int total,OutputStream sink)throws Exception{
            if(!NextEngineStore.allowed(id,total)||start<0||length<1||start>total-length||start+length!=total)throw new Blocked("identifiant_invalide");
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://www.googleapis.com/drive/v3/files/"+id+"?alt=media").openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(25000);c.setReadTimeout(30000);
            c.setRequestMethod("GET");c.setRequestProperty("Authorization","Bearer "+bearer);
            c.setRequestProperty("Range","bytes="+start+"-"+(total-1));c.setRequestProperty("Accept-Encoding","identity");
            try{
                int status=c.getResponseCode();
                if(status==206){validateToolRange(c.getHeaderField("Content-Range"),c.getContentLengthLong(),start,length,total);}
                else if(status==200&&start==0&&c.getContentLengthLong()==total){ /* exact whole archive */ }
                else{
                    if(status==200)throw new Blocked("reponse_refusee");
                    throw new Blocked(classify(status,errorReason(c)),retrySeconds(0,c.getHeaderField("Retry-After")));
                }
                String encoding=c.getContentEncoding();
                if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))throw new Blocked("reponse_refusee");
                try(InputStream in=new BufferedInputStream(c.getInputStream(),65536)){copyToolRange(in,sink,length);}
            }catch(SocketTimeoutException|UnknownHostException|SocketException e){throw new Blocked("connexion_temporaire");}
            finally{c.disconnect();}
        }
        public byte[] engineRange(String id,int start,int length,int total)throws Exception{
            if(!NextEngineStore.allowed(id,total)||start<0||length<1||length>NextEngineArchive.CHUNK||start>total-length)throw new Blocked("identifiant_invalide");
            return request("/drive/v3/files/"+id+"?alt=media",length,null,start,total);
        }
        public byte[] fileRange(String id,int start,int length,int total)throws Exception{
            if(!DriveInbox.FILE.matcher(id).matches()||total<1||total>DurableTransfer.MAX||start<0||length<1||length>DurableTransfer.CHUNK||start>total-length)throw new Blocked("identifiant_invalide");
            return request("/drive/v3/files/"+id+"?alt=media",length,null,start,total);
        }
        public byte[] babyRange(int start,int length)throws Exception{
            if(start<0||length<=0||length>BabyDownload.CHUNK||start>BabyDownload.SIZE-length)throw new IllegalArgumentException();
            return request(BabyDownload.BASE+"alt=media",length,null,start,BabyDownload.SIZE);
        }
        public String readDigest(String id,int length)throws Exception{
            if(!DriveInbox.FILE.matcher(id).matches()||length<1||length>DriveRelease.MAX)throw new Blocked("identifiant_invalide");
            if(length<4*1024*1024)return DriveAck.Writer.super.readDigest(id,length);
            return digestParts(length,(offset,n)->request("/drive/v3/files/"+id+"?alt=media",n,null,offset,length));
        }
        private byte[] request(String path,int limit,byte[][] upload,int start,int total)throws Exception{
            String span=start+"-"+(start+limit-1);
            HttpsURLConnection c=(HttpsURLConnection)new URL("https://www.googleapis.com"+path).openConnection();
            if(start>=0)c.setRequestProperty("Range","bytes="+span);
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout((start>=0||upload!=null)?60000:12000);
            c.setRequestMethod(upload==null?"GET":"POST");
            c.setRequestProperty("Authorization","Bearer "+bearer);
            c.setRequestProperty("Accept-Encoding","identity");
            try{
                if(upload!=null){
                    int length=upload[1].length+upload[2].length+upload[3].length;
                    c.setRequestProperty("Content-Type","multipart/related; boundary="+new String(upload[0],StandardCharsets.UTF_8));
                    c.setDoOutput(true);c.setFixedLengthStreamingMode(length);
                    try(OutputStream out=c.getOutputStream()){for(int i=1;i<=3;i++)out.write(upload[i]);}
                }
                int status=c.getResponseCode();
                if(upload!=null&&(status==409||status==201))return new byte[0];
                if(start>=0&&status==206){
                    if(!("bytes "+span+"/"+total).equals(c.getHeaderField("Content-Range")))throw new Blocked("reponse_refusee");
                }else if(status!=200||start>=0){
                    String reason="";
                    try(InputStream rejected=c.getErrorStream()){
                        if(rejected!=null) {
                            JSONObject root=new JSONObject(new String(bounded(rejected,MAX_META),StandardCharsets.UTF_8));
                            JSONObject error=root.getJSONObject("error");
                            JSONArray errors=error.optJSONArray("errors");
                            if(errors!=null&&errors.length()>0)reason=errors.getJSONObject(0).optString("reason");
                            JSONArray details=error.optJSONArray("details");
                            if(details!=null)for(int i=0;i<details.length();i++){
                                JSONObject detail=details.optJSONObject(i);
                                if(detail==null)continue;
                                String r=detail.optString("reason");
                                if("SERVICE_DISABLED".equals(r)||"ACCESS_TOKEN_SCOPE_INSUFFICIENT".equals(r))reason=r;
                            }
                        }
                    }catch(IOException|JSONException ignored){}
                    throw new Blocked(classify(status,reason),retrySeconds(0,c.getHeaderField("Retry-After")));
                }
                try(InputStream in=c.getInputStream()){return bounded(in,limit);}
            }catch(SocketTimeoutException|UnknownHostException e){throw new Blocked("connexion_temporaire");}
            finally{c.disconnect();}
        }
        };
    }

    static void validateToolRange(String header,long contentLength,int start,int length,int total)throws Blocked{
        if(start<0||length<1||start>total-length||!("bytes "+start+"-"+(start+length-1)+"/"+total).equals(header)
            ||(contentLength>=0&&contentLength!=length))throw new Blocked("reponse_refusee");
    }
    static void copyToolRange(InputStream in,OutputStream sink,int expected)throws IOException,InterruptedException{
        byte[] buffer=new byte[65536];int left=expected;
        while(left>0){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            int n=in.read(buffer,0,Math.min(buffer.length,left));
            if(n<0)throw new EOFException("Moteur · plage incomplète");
            if(n==0)throw new IOException("Moteur · lecture interrompue");
            sink.write(buffer,0,n);left-=n;
        }
        if(in.read()!=-1)throw new Blocked("reponse_refusee");
    }
    private static String errorReason(HttpsURLConnection c){
        try(InputStream rejected=c.getErrorStream()){
            if(rejected==null)return "";
            JSONObject root=new JSONObject(new String(bounded(rejected,MAX_META),StandardCharsets.UTF_8));
            JSONObject error=root.getJSONObject("error");
            JSONArray errors=error.optJSONArray("errors");
            String reason=errors!=null&&errors.length()>0?errors.getJSONObject(0).optString("reason"):"";
            JSONArray details=error.optJSONArray("details");
            if(details!=null)for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);if(d==null)continue;
                String code=d.optString("reason");if("SERVICE_DISABLED".equals(code)||"ACCESS_TOKEN_SCOPE_INSUFFICIENT".equals(code))reason=code;
            }
            return reason;
        }catch(IOException|JSONException e){return "";}
    }

    static void confirmPrivateFolder(NativeGet remote,String id)throws Exception{
        if(id==null||!FILE.matcher(id).matches())throw new Blocked("identifiant_invalide");
        byte[] raw=remote.get("/drive/v3/files/"+id+"?fields=id,shared,trashed,mimeType",MAX_META);
        if(raw==null||raw.length>MAX_META)throw new Blocked("metadonnees_invalides");
        try{
            JSONObject m=new JSONObject(new String(raw,StandardCharsets.UTF_8));
            if(!id.equals(m.optString("id"))||!"application/vnd.google-apps.folder".equals(m.optString("mimeType"))
                ||!Boolean.FALSE.equals(m.opt("shared"))||!Boolean.FALSE.equals(m.opt("trashed")))
                throw new Blocked("dossier_non_prive");
        }catch(JSONException bad){throw new Blocked("metadonnees_invalides");}
    }

    static byte[] readTicket(NativeGet remote,String parent,String id,String ticket) throws Exception {
        return readNamedTicket(remote,parent,id,ticket,"REQ-");
    }
    static byte[] readStatusTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"STATUS-REQ-");
    }
    static byte[] readUpdateTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"UPDATE-REQ-");
    }
    static byte[] readCatalogueTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"CATALOGUE-REQ-");
    }
    static byte[] readRecipeTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"RECIPE-REQ-",PortableRecipe.MAX);
    }
    static byte[] readSourceReferenceTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"SOURCE-REF-REQ-",SourceReference.MAX);
    }
    static byte[] readConsoleTicket(NativeGet remote,String parent,String id,String ticket)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,"CONSOLE-REQ-",SignedConsoleEnvelope.MAX);
    }
    private static byte[] readNamedTicket(NativeGet remote,String parent,String id,String ticket,String prefix)throws Exception{
        return readNamedTicket(remote,parent,id,ticket,prefix,MAX_TICKET);
    }
    private static byte[] readNamedTicket(NativeGet remote,String parent,String id,String ticket,String prefix,int limit)throws Exception{
        if(parent==null||id==null||ticket==null||!FILE.matcher(parent).matches()||
              !FILE.matcher(id).matches()||!UUID.matcher(ticket).matches())
            throw new Blocked("identifiant_invalide");
        String base="/drive/v3/files/"+id+"?";
        byte[] raw=remote.get(base+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",MAX_META);
        if(raw==null||raw.length>MAX_META)throw new Blocked("metadonnees_invalides");
        int size; String sha;
        try{
            JSONObject data=new JSONObject(new String(raw,StandardCharsets.UTF_8));
            JSONArray parents=data.optJSONArray("parents");
            String mime=data.optString("mimeType");
            if(!id.equals(data.optString("id"))||!(prefix+ticket+".json").equals(data.optString("name"))
                  ||!Boolean.FALSE.equals(data.opt("shared"))||!Boolean.FALSE.equals(data.opt("trashed"))
                  ||parents==null||parents.length()!=1||!parent.equals(parents.optString(0))
                  ||!("application/json".equals(mime)||"text/plain".equals(mime)))
                throw new Blocked("fichier_non_autorise");
            sha=data.optString("sha256Checksum");
            size=Integer.parseInt(data.optString("size"));
            if(size<1||size>limit||!SHA.matcher(sha).matches())
                throw new Blocked("metadonnees_invalides");
        }catch(JSONException|NumberFormatException e){throw new Blocked("metadonnees_invalides");}
        byte[] result=remote.get(base+"alt=media",limit);
        if(result==null||result.length!=size||!sha.equals(sha256(result)))throw new Blocked("empreinte_differente");
        return result;
    }

    interface Part { byte[] read(int start,int length)throws Exception; }
    static String digestParts(int total,Part source)throws Exception{
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        for(int start=0;start<total;){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            int n=Math.min(2*1024*1024,total-start);
            byte[] data=source.read(start,n);
            if(data.length!=n)throw new Blocked("empreinte_differente");
            hash.update(data);start+=n;
        }
        StringBuilder s=new StringBuilder();
        for(byte v:hash.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));
        return s.toString();
    }
    static String sha256(byte[] b)throws Exception{
        StringBuilder s=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
    }

    private static byte[] bounded(InputStream in,int max)throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] chunk=new byte[4096];int n;
        while((n=in.read(chunk))!=-1){if(data.size()+n>max)throw new Blocked("reponse_trop_volumineuse");data.write(chunk,0,n);}
        return data.toByteArray();
    }
}
