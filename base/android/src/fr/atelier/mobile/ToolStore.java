package fr.atelier.mobile;
import android.content.Context;
import java.io.*;
import java.util.function.Consumer;
final class ToolStore {
    static File dir(Context c){return new File(c.getNoBackupFilesDir(),"tools");}
    static String status(Context c){
        int count=0;long remaining=0;
        for(ToolPacks p:ToolPacks.ANDROID){
            if(p.complete(dir(c)))count++;
            else remaining+=Math.max(0,p.length-new File(dir(c),p.hash+".part").length());
        }
        return count==3?"Moteur local installé · 3 modules":count+"/3 modules · "+(remaining+999999)/1000000+" Mo à récupérer";
    }
    private static final String[] PART_HASHES={
        "9404114161af981f3a0a3fa038c6aeda7f0438f37fb42f2db9026ee056ec93cb",
        "d90071638a4226ccb0d3b561afbddd5b1a69551c3fd543a4cd8eff75b4788e6a",
        "9c7b3ffe3ab1e8f21c5ecbaad7ea8c4d5193076d6ae11161388c4e5914376846",
        "0ffa4668850f5439e3fc29097a40e662654e0a7a27cd18e4ab15147eb5dcdc95"};
    private static DriveAck.Writer verifiedRemote(Context c)throws Exception{
        DriveAck.Writer remote=VaultSync.api(c);
        DriveMailbox.confirmPrivateFolder(remote,DriveTicket.FOLDER);
        for(int i=0;i<ToolPacks.IDS.length;i++){
            String id=ToolPacks.IDS[i];
            org.json.JSONObject m=new org.json.JSONObject(new String(remote.get("/drive/v3/files/"+id+"?fields=id,name,parents,shared,trashed,mimeType,size,sha256Checksum",8192),"UTF-8"));
            DriveRelease.validate(m,id,"Atelier-0.3.29-sources.zip.part0"+(i+1),PART_HASHES[i],i==0?"application/x-zip":"application/octet-stream",DriveTicket.FOLDER);
            if(m.getLong("size")!=ToolPacks.size(i))throw new DriveMailbox.Blocked("empreinte_differente");
        }
        return remote;
    }
    static synchronized void ensure(Context c,Consumer<String> report,ToolPacks... packs)throws Exception{
        File dir=dir(c);dir.mkdirs();
        final DriveAck.Writer[] remote={null};
        long remaining=0;for(ToolPacks p:packs)if(!p.complete(dir))remaining+=Math.max(0,p.length-new File(dir,p.hash+".part").length());
        if(dir.getUsableSpace()<remaining+32L*1024*1024)throw new IOException("Moteur · espace local insuffisant");
        for(ToolPacks p:packs){
            if(p.valid(p.file(dir))){TransferMetrics metric=new TransferMetrics(p.label,report);metric.total(p.length);metric.finish();continue;}
            p.downloadStreaming(dir,(index,start,n,sink)->{
                if(remote[0]==null){
                    report.accept("Connexion Drive · vérification des modules");
                    remote[0]=verifiedRemote(c);
                }
                try{remote[0].toolStream(index,start,n,sink);}
                catch(DriveMailbox.Blocked interrupted){
                    if(!"connexion_requise".equals(interrupted.code))throw interrupted;
                    // 401 occurs before any range body is received; refresh only once.
                    remote[0]=verifiedRemote(c);
                    remote[0].toolStream(index,start,n,sink);
                }
            },report);
        }
        report.accept("Moteur local installé · modules vérifiés");
    }
    static String verifyInstalled(Context c,Consumer<String> report)throws Exception{
        StringBuilder result=new StringBuilder(BuildToolPolicy.SUMMARY).append("\n").append(BuildToolPolicy.MEMORY).append("\n").append(BuildToolPolicy.REPOSITORIES);
        int ok=0;
        for(ToolPacks pack:ToolPacks.ANDROID){
            report.accept("Contrôle SHA-256 · "+pack.label);
            File f=pack.file(dir(c)); boolean valid=pack.valid(f);
            if(valid)ok++;
            result.append("\n").append(pack.label).append(" : ").append(valid?"SHA-256 vérifié":f.exists()?"module incomplet ou modifié":"absent");
        }
        return result.append("\n").append(ok).append("/3 modules vérifiés. Aucun téléchargement ni compilation.").toString();
    }
    static org.json.JSONArray progress(Context c)throws org.json.JSONException{
        org.json.JSONArray modules=new org.json.JSONArray();File dir=dir(c);
        for(ToolPacks pack:ToolPacks.ANDROID){
            long bytes=pack.complete(dir)?pack.length:Math.min(pack.length,new File(dir,pack.hash+".part").length());
            modules.put(new org.json.JSONObject().put("module",pack.name).put("bytes_present",bytes).put("bytes_total",pack.length));
        }
        return modules;
    }
    static InputStream open(Context c,ToolPacks p)throws IOException{
        return new FileInputStream(p.file(dir(c)));
    }
}
