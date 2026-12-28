package fr.atelier.mobile;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.database.Cursor;
import java.io.*;
import java.util.*;
import java.security.KeyStore;
import org.json.JSONObject;
import java.nio.file.Files;

final class VaultSync {
    static DriveAck.Writer api(Context c)throws Exception{
        String account=c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");
        if(account.isEmpty())throw new DriveMailbox.Blocked("connexion_requise");
        return new DriveGoogleAuth(c).workerClient(new android.accounts.Account(account,"com.google"));
    }
    static void send(DriveAck.Writer api,String name,byte[] encrypted)throws Exception{
        DriveRelease.publish(api,api.allocate(),name,encrypted);
    }
    static String backup(Context c,KeyStore.PrivateKeyEntry entry,char[] pass,boolean baby)throws Exception{
        byte[] sealed=DriveVault.seal(entry,pass);
        DriveVault.open(sealed,pass,baby);
        DriveAck.Writer drive=api(c);
        send(drive,DriveVault.name(baby),sealed);
        String msg="Clé "+(baby?"My Babyphone":"Atelier")+" chiffrée et vérifiée sur Drive.";
        try{settings(c,drive,pass);return msg+" Réglages sauvegardés.";}
        catch(Exception e){return msg+" Réglages à sauvegarder séparément.";}
    }
    static void settings(Context c,DriveAck.Writer api,char[] pass)throws Exception{
        JSONObject data=LocalBackup.snapshot(c);
        LocalBackup.validate(data);
        byte[] plain=data.toString().getBytes("UTF-8");
        try{send(api,DriveVault.SETTINGS,BackupCipher.seal(plain,pass));}
        finally{Arrays.fill(plain,(byte)0);}
    }
    static String restore(Context c,String name,char[] pass)throws Exception{
        DriveAck.Writer drive=api(c);
        boolean migrate=false;
        byte[] data;
        try{data=DriveVault.fetch(drive,name,DriveVault.parent(name));}
        catch(DriveVault.Missing e){data=DriveVault.fetch(drive,name,DriveTicket.FOLDER);migrate=true;}
        if(name.equals(DriveVault.SETTINGS)){
            byte[] plain=BackupCipher.open(new ByteArrayInputStream(data),pass);
            try{LocalBackup.restore(c,new JSONObject(new String(plain,"UTF-8")));}
            finally{Arrays.fill(plain,(byte)0);}
            if(migrate)send(drive,name,data);
            return "Réglages fusionnés. Aucun relais activé.";
        }
        boolean baby=name.equals(DriveVault.name(true));
        KeyStore.PrivateKeyEntry entry=DriveVault.open(data,pass,baby);
        if(migrate)send(drive,name,data);
        ReleaseSigner.install(entry,baby);
        return "Clé "+(baby?"My Babyphone":"Atelier")+" restaurée et vérifiée dans Android Keystore.";
    }
    static byte[] read(Context c,Uri file,int max)throws Exception{
        try(InputStream in=c.getContentResolver().openInputStream(file)){
            if(in==null)throw new IOException();
            byte[] buf=new byte[max+1];
            try{
                int pos=0,n;
                while((n=in.read(buf,pos,buf.length-pos))!=-1){
                    if(n==0||(pos+=n)>max)throw new IOException();
                }
                return Arrays.copyOf(buf,pos);
            }finally{Arrays.fill(buf,(byte)0);}
        }
    }
    static char[] password(Context c,Uri uri)throws Exception{
        if(uri==null)return new char[0];
        byte[] raw=read(c,uri,1024);
        try{
            int n=raw.length;
            while(n>0&&(raw[n-1]==10||raw[n-1]==13))n--;
            java.nio.CharBuffer b=java.nio.charset.StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(raw,0,n));
            char[] chars=new char[b.remaining()];b.get(chars);
            if(b.hasArray())Arrays.fill(b.array(),(char)0);
            return chars;
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static String folder(Context c,Uri tree,char[] pass)throws Exception{
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Map<String,Uri> files=new HashMap<>();
        try(Cursor cur=c.getContentResolver().query(children,new String[]{"document_id","_display_name"},null,null,null)){
            if(cur==null)throw new IOException();
            while(cur.moveToNext()){
                String n=cur.getString(1);
                if("mybabyphone.p12".equals(n)||"MBP_STORE_PASSWORD.txt".equals(n)||"MBP_KEY_PASSWORD.txt".equals(n)){
                    if(files.put(n,DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0)))!=null)throw new IOException();
                }
            }
        }
        if(!files.containsKey("mybabyphone.p12")||!files.containsKey("MBP_STORE_PASSWORD.txt"))
            return "Dossier incomplet. Choisis le dossier extrait contenant mybabyphone.p12 et MBP_STORE_PASSWORD.txt.";
        byte[] p12=read(c,files.get("mybabyphone.p12"),262144);
        char[] store=null,key=null;
        try{
            store=password(c,files.get("MBP_STORE_PASSWORD.txt"));
            key=password(c,files.get("MBP_KEY_PASSWORD.txt"));
            KeyStore.PrivateKeyEntry entry=KeyImport.read(new ByteArrayInputStream(p12),store,key,true);
            KeyImport.prove(entry.getPrivateKey(),entry.getCertificate());
            String result=backup(c,entry,pass,true);
            try{ReleaseSigner.install(entry,true);return result+" Clé prête sur ce téléphone.";}
            catch(Exception e){return result+" Import Android à reprendre avec Restaurer.";}
        }finally{
            Arrays.fill(p12,(byte)0);
            if(store!=null)Arrays.fill(store,(char)0);
            if(key!=null)Arrays.fill(key,(char)0);
        }
    }
    static void remember(Context c,byte[] source,String key)throws Exception{
        File dir=LocalRelease.dir(c);
        File tmp=new File(dir,"source.tmp");
        Files.write(tmp.toPath(),source);
        ReleaseCheckpoint.commit(dir.toPath(),"source.tmp","source.zip");
        c.getSharedPreferences("baby_local",0).edit().putString("zip_key",key).putString("zip_sha",DriveMailbox.sha256(source)).commit();
    }
    static String archive(Context c)throws Exception{
        File apk=LocalRelease.last(c);
        LocalApk.Info info=LocalRelease.verify(c,apk);
        DriveAck.Writer drive=api(c);
        String digest=LocalRelease.digest(apk);
        SharedPreferences p=c.getSharedPreferences("baby_local",0);
        String id=p.getString("archive34_"+digest,"");
        if(id.isEmpty()){
            id=drive.allocate();
            if(!p.edit().putString("archive34_"+digest,id).commit())throw new IOException();
        }
        DriveRelease.publish(drive,id,"My-Babyphone-"+info.version+"-"+info.code+".apk",Files.readAllBytes(apk.toPath()));
        String result="APK "+info.version+" vérifié dans Drive · Projets";
        File file=new File(LocalRelease.dir(c),"source.zip");
        if(!file.isFile()||!p.getString("source","").equals(p.getString("zip_key","-"))||
           !digest.equals(p.getString("apk","")))return result+" · sources locales indisponibles";
        try{
            byte[] zip=Files.readAllBytes(file.toPath());
            String sha=DriveMailbox.sha256(zip);
            if(!sha.equals(p.getString("zip_sha","")))throw new IOException();
            String zid=p.getString("archive34_"+sha,"");
            if(zid.isEmpty()){
                zid=drive.allocate();
                if(!p.edit().putString("archive34_"+sha,zid).commit())throw new IOException();
            }
            DriveRelease.publish(drive,zid,"My-Babyphone-sources-"+sha+".zip",zip);
            return result+" · ZIP vérifié";
        }catch(Exception e){return result+" · synchronisation du ZIP à reprendre";}

    }
}
