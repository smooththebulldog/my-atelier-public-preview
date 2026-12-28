package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import java.nio.file.Path;
/** A signed source offer is only used for an independently authorized build with matching digest. */
final class DirectSource{
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("direct_source_v1",0);}
    static synchronized void accept(Context c,RemoteUpdateTicket t,byte[] raw){
        if(!PushRelay.allowed(c))return;
        SharedPreferences p=prefs(c);
        long now=System.currentTimeMillis()/1000;
        String key="seen:"+t.id;
        if(p.contains(key)||t.issued<p.getLong("issued",0)||t.expires<=now)return;
        SharedPreferences.Editor edit=p.edit();
        for(String k:p.getAll().keySet())if(k.startsWith("seen:")&&p.getLong(k,0)<=now)edit.remove(k);
        edit.putLong(key,t.expires).putLong("issued",t.issued).putString("id",t.id).putString("raw",java.util.Base64.getEncoder().encodeToString(raw)).apply();
    }
    static byte[] read(Context c,String hash,int max,Path path,TransferMetrics metric)throws Exception{
        if(!PushRelay.allowed(c))return null;
        SharedPreferences p=prefs(c);String raw=p.getString("raw",""),id=p.getString("id","");
        if(raw.isEmpty())return null;
        try{
            RemoteUpdateTicket t=RemoteUpdateTicket.parseSource(java.util.Base64.getDecoder().decode(raw),id,System.currentTimeMillis()/1000,false);
            if(!hash.equals(t.sha)||t.transfer.size>max)return null;
            byte[] data=t.transfer.read(c,path,metric,"source");
            // Retain completed range cache. The existing recipe validates source signatures and contents.
            return data;
        }catch(InterruptedException stopped){throw stopped;}
         catch(Exception unavailable){if(Thread.currentThread().isInterrupted())throw new InterruptedException();return null;}
    }
}
