package fr.atelier.mobile;
import java.io.*;
import java.util.function.Consumer;
import org.json.*;

final class BabyDownload {
    static final int SIZE=22198805, CHUNK=1048576;
    static final String ID="REDACTED_REFERENCE_0014", BASE="/drive/v3/files/"+ID+"?";
    static byte[] read(File file,DriveAck.Writer api,Consumer<String> report)throws Exception {
        return read(file,api,report,new TransferMetrics("Sources",report));
    }
    static byte[] read(File file,DriveAck.Writer api,Consumer<String> report,TransferMetrics metric)throws Exception {
        DriveMailbox.confirmPrivateFolder(api,DriveTicket.FOLDER);
        JSONObject m=new JSONObject(new String(api.get(BASE+"fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),"UTF-8"));
        JSONArray parents=m.optJSONArray("parents");
        if(!ID.equals(m.optString("id"))||!Boolean.FALSE.equals(m.opt("shared"))||!Boolean.FALSE.equals(m.opt("trashed"))
            ||parents==null||parents.length()!=1||!DriveTicket.FOLDER.equals(parents.optString(0))
            ||m.optLong("size")!=SIZE||!OfflineProject.BABY_HASH.equals(m.optString("sha256Checksum")))
            throw new IOException("Moteur · ZIP Drive non conforme");
        return transfer(file,api,report,metric);
    }
    static byte[] transfer(File file,DriveAck.Writer api,Consumer<String> report)throws Exception{
        return transfer(file,api,report,new TransferMetrics("Sources",report));
    }
    static byte[] transfer(File file,DriveAck.Writer api,Consumer<String> report,TransferMetrics metric)throws Exception{
        metric.total(SIZE);
        try(RandomAccessFile out=new RandomAccessFile(file,"rw")){
            if(out.length()>SIZE)out.setLength(0);
            if(out.length()<SIZE)out.setLength(out.length()/CHUNK*CHUNK);
            out.seek(out.length());
            int failures=0;
            while(out.length()<SIZE){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                int offset=(int)out.length(), n=Math.min(CHUNK,SIZE-offset);
                report.accept("ZIP Drive · "+(offset*100L/SIZE)+" % · partie "+(offset/CHUNK+1)+" sur "+((SIZE+CHUNK-1)/CHUNK));
                byte[] part;
                try{
                    long start=System.nanoTime();part=api.babyRange(offset,n);metric.record(part.length,System.nanoTime()-start);
                    if(part.length!=n)throw new EOFException();
                }catch(IOException e){
                    if(e instanceof DriveMailbox.Blocked && !"connexion_temporaire".equals(((DriveMailbox.Blocked)e).code))throw e;
                    if(++failures>3)throw new IOException("Moteur · relancer le téléchargement pour reprendre");
                    report.accept("Réseau interrompu · reprise "+failures+" sur 3");
                    Thread.sleep(1000L<<failures);continue;
                }
                out.write(part);failures=0;
            }
            report.accept("ZIP Drive · 100 % · contrôle SHA-256");
            byte[] data=new byte[SIZE];out.seek(0);out.readFully(data);
            try{OfflineProject.verifyBaby(data);}catch(IOException bad){out.setLength(0);throw bad;}
            return data;
        }
    }
}
