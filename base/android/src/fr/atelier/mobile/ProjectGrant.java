package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

/** One explicit, revocable local authorization per project and signing certificate.
 * Drive tickets supply only sources, never a project grant, commands or keys. */
final class ProjectGrant {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("project_grants_v1",0);}
    private static String account(Context c){return c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");}
    static String cert(Context c,String project){
        String a=account(c);
        if(a.isEmpty()||!a.equals(prefs(c).getString("account","")))return "";
        String value=prefs(c).getString("cert:"+project,"");
        return value.matches("[A-F0-9]{64}")?value:"";
    }
    static List<String> projects(Context c){
        List<String> result=new ArrayList<>();
        for(String key:prefs(c).getAll().keySet())if(key.startsWith("cert:")&&key.substring(5).matches("[a-z][a-z0-9-]{0,62}")&&!cert(c,key.substring(5)).isEmpty())result.add(key.substring(5));
        Collections.sort(result);return result;
    }
    static boolean allowed(Context c,String project,String certificate){
        return !certificate.isEmpty()&&certificate.equals(cert(c,project));
    }
    static void enable(Context c,String project,String certificate){
        String a=account(c);
        if(a.isEmpty()||!project.matches("[a-z][a-z0-9-]{0,62}")||!certificate.matches("[A-F0-9]{64}"))throw new IllegalArgumentException("Projet ou certificat invalide.");
        SharedPreferences p=prefs(c);
        if(!a.equals(p.getString("account","")))p.edit().clear().commit();
        String existing=cert(c,project);
        if(!existing.isEmpty()&&!existing.equals(certificate))throw new IllegalStateException("Certificat différent. Révocation locale requise.");
        if(projects(c).size()>=32&&existing.isEmpty())throw new IllegalStateException("Limite de 32 projets.");
        if(!p.edit().putString("account",a).putString("cert:"+project,certificate).commit())throw new IllegalStateException("Enregistrement impossible.");
    }
    static void revoke(Context c,String project){prefs(c).edit().remove("cert:"+project).commit();}
    static void clear(Context c){prefs(c).edit().clear().commit();}
}
