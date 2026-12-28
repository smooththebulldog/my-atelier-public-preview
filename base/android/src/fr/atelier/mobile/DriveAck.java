package fr.atelier.mobile;

import java.nio.charset.StandardCharsets;
import org.json.*;

final class DriveAck {
    interface Store {
        String reserved(String ticket);
        void reserve(String ticket,String file);
        void done(String ticket);
    }
    interface Writer extends DriveMailbox.NativeGet {
        default void deliveryStream(DriveDeliveryTicket ticket,long offset,java.io.OutputStream out)throws Exception{throw new UnsupportedOperationException();}
        default byte[] toolRange(int index,int start,int length)throws Exception{throw new UnsupportedOperationException();}
        default void toolStream(int index,int start,int length,java.io.OutputStream out)throws Exception{
            for(int offset=0;offset<length;){
                int n=Math.min(ToolPacks.CHUNK,length-offset);
                byte[] data=toolRange(index,start+offset,n);
                if(data.length!=n)throw new java.io.EOFException();
                out.write(data);offset+=n;
            }
        }
        default void engineStream(String id,int start,int length,int total,java.io.OutputStream sink)throws Exception{throw new UnsupportedOperationException();}
        default byte[] engineRange(String id,int start,int length,int total)throws Exception{throw new UnsupportedOperationException();}
        default byte[] fileRange(String id,int start,int length,int total)throws Exception{throw new UnsupportedOperationException();}
        default byte[] babyRange(int start,int length)throws Exception{throw new UnsupportedOperationException();}
        default String readDigest(String id,int length)throws Exception{
            return DriveMailbox.sha256(get("/drive/v3/files/"+id+"?alt=media",length));
        }
        String allocate()throws Exception;
        void create(String file,String name,byte[] content)throws Exception;
        default void copyFile(String source,String id,String name)throws Exception{throw new UnsupportedOperationException();}
    }
    static void send(Store db,Writer api,String ticket)throws Exception{
        if(!DriveInbox.NAME.matcher("REQ-"+ticket+".json").matches())throw new IllegalArgumentException();
        String id=db.reserved(ticket);
        if(id==null){
            id=api.allocate();
            if(!DriveInbox.FILE.matcher(id).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
            db.reserve(ticket,id);
        }
        String name="ACK-"+ticket+".json";
        byte[] content=("{\"id\":\""+ticket+"\",\"state\":\"accepted\"}").getBytes(StandardCharsets.UTF_8);
        String url="/drive/v3/files/"+id+"?";
        String meta=url+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum";
        byte[] response;
        try{response=api.get(meta,8192);}
        catch(DriveMailbox.Blocked missing){
            if(!"dossier_ou_fichier_introuvable".equals(missing.code))throw missing;
            DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
            api.create(id,name,content);
            response=api.get(meta,8192);
        }
        JSONObject info=new JSONObject(new String(response,StandardCharsets.UTF_8));
        JSONArray parents=info.getJSONArray("parents");
        if(!id.equals(info.optString("id"))||!name.equals(info.optString("name"))
           ||!Boolean.FALSE.equals(info.opt("shared"))||!Boolean.FALSE.equals(info.opt("trashed"))
           ||parents.length()!=1||!DriveTicket.FOLDER.equals(parents.getString(0))
           ||!"application/json".equals(info.optString("mimeType"))
           ||!DriveMailbox.sha256(content).equals(info.optString("sha256Checksum"))
           ||!java.util.Arrays.equals(content,api.get(url+"alt=media",1024)))
            throw new DriveMailbox.Blocked("empreinte_differente");
        db.done(ticket);
    }
}
