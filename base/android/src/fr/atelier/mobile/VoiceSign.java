package fr.atelier.mobile;
import android.content.*;
import java.nio.charset.StandardCharsets;

final class VoiceSign {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("sign_requests_v1",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean("allow",false);}
    static long now(){return System.currentTimeMillis()/1000;}
    static synchronized void allow(Context c,boolean on){
        prefs(c).edit().putBoolean("allow",on).remove("pending").putLong("since",now()).apply();
    }
    static synchronized void accept(Context c,byte[] raw,String id){
        if(!enabled(c))return;
        SharedPreferences p=prefs(c);
        String text=new String(raw,StandardCharsets.US_ASCII);
        VoiceSignTicket t=VoiceSignTicket.parse(text,id,now(),p.getLong("last",0));
        if(t.issued<p.getLong("since",0)||t.id.equals(p.getString("id","")))return;
        p.edit().putString("pending",text).putLong("last",t.issued).putString("id",id).commit();
    }
    static synchronized VoiceSignTicket take(Context c){
        SharedPreferences p=prefs(c);
        String raw=p.getString("pending","");
        if(raw.isEmpty()||!enabled(c)||!p.edit().remove("pending").commit())return null;
        try{return VoiceSignTicket.parse(raw,p.getString("id",""),now(),0);}
        catch(IllegalArgumentException expired){return null;}
    }
    static boolean current(Context c,VoiceSignTicket t){
        return enabled(c)&&now()<t.expires&&t.id.equals(prefs(c).getString("id",""));
    }
}
