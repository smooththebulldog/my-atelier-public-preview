package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.JSONObject;

/** Metadata only. A handoff never changes the selected project, permissions or code. */
final class Handoff {
    private static SharedPreferences prefs(Context c){
        return c.getSharedPreferences("project_continuity_v1",0);
    }
    static boolean enabled(Context c){return prefs(c).getBoolean("allow",false);}
    static synchronized boolean enable(Context c,boolean on){
        return prefs(c).edit().putBoolean("allow",on).commit();
    }
    private static String scope(Context c,String project)throws Exception{
        return DriveMailbox.sha256(RemoteUpdate.account(c).getBytes(StandardCharsets.UTF_8))+":"+project;
    }
    static String describe(Context c,String project){
        try{
            String prefix=scope(c,project);
            SharedPreferences p=prefs(c);
            String current=p.getString(prefix,"");
            if(current.isEmpty())return "Aucun point reçu pour ce projet.";
            JSONObject item=new JSONObject(current);
            String previous=p.getString(prefix+":previous","");
            return item.getString("origin")+" · "+item.getString("version")+" · "+
                new java.util.Date(item.getLong("issued")*1000L)+"\n"+
                item.getString("summary")+"\nSHA-256 · "+item.getString("sha")+
                (previous.isEmpty()?"":"\nPrécédent · "+new JSONObject(previous).getString("sha"))+
                (p.contains(prefix+":conflict")?"\nConflit · proposition écartée, version courante conservée.":"");
        }catch(Exception e){return "Point de reprise illisible.";}
    }
    static JSONObject parse(byte[] raw,String id,long now)throws Exception{
        if(raw.length>1024||!DriveStatusTicket.ID.matcher(id).matches())throw new IllegalArgumentException();
        String json=new String(raw,StandardCharsets.US_ASCII);
        JSONObject t=new JSONObject(json);
        String project=t.getString("project"),origin=t.getString("origin"),version=t.getString("version");
        String parent=t.getString("parent"),sha=t.getString("sha"),note=t.getString("note");
        long issued=t.getLong("issued"),expires=t.getLong("expires");
        if(!project.matches("[a-z][a-z0-9-]{0,62}")||!origin.matches("dot|chatgpt|codex|docker")||
           !version.matches("[0-9]+([.][0-9]+){1,3}")||version.length()>32||
           !parent.matches("[0-9a-f]{64}")||!sha.matches("[0-9a-f]{64}")||parent.equals(sha)||
           !note.matches("[a-zA-Z0-9_-]{1,480}")||issued<=0||issued>now+60||expires<=now||
           expires<=issued||expires-issued>120)throw new IllegalArgumentException();
        String canonical="{\"schema\":1,\"id\":\""+id+"\",\"action\":\"handoff\",\"issued\":"+issued+
            ",\"expires\":"+expires+",\"project\":\""+project+"\",\"origin\":\""+origin+
            "\",\"version\":\""+version+"\",\"parent\":\""+parent+"\",\"sha\":\""+sha+
            "\",\"note\":\""+note+"\"}";
        if(!json.equals(canonical))throw new IllegalArgumentException();
        String summary=new String(Base64.getUrlDecoder().decode(note),StandardCharsets.UTF_8);
        if(summary.trim().isEmpty()||summary.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))throw new IllegalArgumentException();
        return t.put("summary",summary);
    }
    static synchronized void accept(Context c,byte[] raw,String id)throws Exception{
        if(!enabled(c))return;
        long now=System.currentTimeMillis()/1000;
        JSONObject t=parse(raw,id,now);
        String project=t.getString("project");
        boolean found=false;
        for(DriveProjectCatalog.Entry e:DriveProjectCatalog.list(c))if(e.id.equals(project))found=true;
        if(!found)return;
        String prefix=scope(c,project);
        SharedPreferences p=prefs(c);
        if(p.contains("seen:"+id))return;
        String current=p.getString(prefix,"");
        SharedPreferences.Editor edit=p.edit();
        for(String k:p.getAll().keySet())if(k.startsWith("seen:")&&p.getLong(k,0)<=now)edit.remove(k);
        edit.putLong("seen:"+id,t.getLong("expires"));
        if(!current.isEmpty()){
            JSONObject old=new JSONObject(current);
            if(old.getString("sha").equals(t.getString("sha"))){edit.commit();return;}
            if(!old.getString("sha").equals(t.getString("parent"))||
               old.getLong("issued")>t.getLong("issued")){
                edit.putString(prefix+":conflict",t.toString()).commit();
                return;
            }
            edit.putString(prefix+":previous",current);
        }
        edit.putString(prefix,t.toString()).remove(prefix+":conflict").commit();
    }
}
