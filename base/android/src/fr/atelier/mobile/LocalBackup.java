package fr.atelier.mobile;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import org.json.*;

final class LocalBackup {
    static final String[] FIELDS={"repo","workflow","ref","slug","definition"};
    static JSONObject settings(JSONObject src)throws JSONException{
        JSONObject out=new JSONObject();
        for(String key:FIELDS)if(src.has(key)){
            String v=src.getString(key);
            if(v.length()>512)throw new IllegalArgumentException();
            if(!v.isEmpty())switch(key){
                case "repo":JobPolicy.repo(v);break;
                case "workflow":JobPolicy.workflow(v);break;
                case "ref":JobPolicy.ref(v);break;
                case "slug":JobPolicy.slug(v);break;
                case "definition":JobPolicy.definition(v);break;
            }
            out.put(key,v);
        }
        return out;
    }
    private static JSONArray rows(SQLiteDatabase db,String sql)throws Exception{
        JSONArray list=new JSONArray();
        try(Cursor c=db.rawQuery(sql,null)){
            long size=0;
            while(c.moveToNext()){
                JSONArray row=new JSONArray();
                for(int i=0;i<c.getColumnCount();i++)row.put(c.getString(i));
                size+=row.toString().length();
                if(size>8000000 || list.length()>=10000)throw new IllegalArgumentException();
                list.put(row);
            }
        }
        return list;
    }
    private static SharedPreferences main(Context c){return c.getSharedPreferences("native_settings_v2",0);}
    static JSONObject snapshot(Context c)throws Exception{
        JSONObject general=new JSONObject(),profiles=new JSONObject();
        for(String k:FIELDS)if(main(c).contains(k))general.put(k,main(c).getString(k,""));
        String custom=ProfileDirectory.encode(ProfileDirectory.decode(RelayStore.get(c,ProfileDirectory.KEY)));
        List<String> ids=new ArrayList<>(Arrays.asList(ProjectCatalog.IDS));
        ids.addAll(ProfileDirectory.decode(custom).keySet());
        for(String id:ids){
            String data=RelayStore.get(c,RelayEngine.profileKey(id));
            if(data.isEmpty())data=RelayStore.get(c,"draft_"+id);
            if(!data.isEmpty())profiles.put(id,settings(new JSONObject(data)));
        }
        if(main(c).contains("alias"))general.put("alias",main(c).getString("alias",""));
        SharedPreferences pull=DrivePullJob.settings(c);
        JSONObject root=new JSONObject().put("alias",general.optString("alias","")).put("general",settings(general)).put("profiles",profiles)
            .put("custom",custom).put("project",pull.getString("project","")).put("sha",pull.getString("sha",""))
            .put("until",pull.getLong("until",0));
        try(DriveQueue q=new DriveQueue(c);RelayLedger l=new RelayLedger(c)){
            root.put("jobs",rows(q.getReadableDatabase(),
                "SELECT j.id,j.project,j.sha,j.issued,j.expires,j.request,j.state,ifnull(e.engine_id,''),a.id IS NOT NULL,ifnull(f.file,'') FROM jobs j LEFT JOIN ack_ids f ON j.id=f.ticket LEFT JOIN engine_jobs e ON j.id=e.id LEFT JOIN pending_ack a ON j.id=a.id"));
            root.put("history",rows(l.getReadableDatabase(),"SELECT id,comment_id,action,state,timestamp FROM command"));
        }
        return root;
    }
    static String safeState(String state){
        switch(state){
            case "queued":case "held":return "held";
            case "running":case "reconcile":return "reconcile";
            case "published":case "failed":case "expired":return state;
            default:throw new IllegalArgumentException();
        }
    }
    static void validate(JSONObject root)throws Exception{
        settings(root.getJSONObject("general"));
        String project=root.getString("project"),sha=root.getString("sha");
        if(!(project.isEmpty()&&sha.isEmpty())&&!DriveTicket.validProfile(project,sha))throw new IllegalArgumentException();
        String custom=root.getString("custom");
        Map<String,String> names=ProfileDirectory.decode(custom);
        if(new JSONArray(custom).length()!=names.size())throw new IllegalArgumentException();
        JSONObject profiles=root.getJSONObject("profiles");
        for(Iterator<String> it=profiles.keys();it.hasNext();){
            String id=it.next();
            if(!names.containsKey(id)&&!Arrays.asList(ProjectCatalog.IDS).contains(id))throw new IllegalArgumentException();
            settings(profiles.getJSONObject(id));
        }
        JSONArray jobs=root.getJSONArray("jobs"),history=root.getJSONArray("history");
        if(jobs.length()>10000||history.length()>10000)throw new IllegalArgumentException();
        for(int i=0;i<jobs.length();i++){
            JSONArray row=jobs.getJSONArray(i);
            long issued=row.getLong(3);
            DriveTicket ticket=new DriveTicket(row.getString(5).getBytes("UTF-8"),row.getString(0),
                row.getString(1),row.getString(2),issued);
            if(ticket.issued!=issued||ticket.expires!=row.getLong(4)||
               !row.getString(7).matches("([0-9]{8}-[0-9]{6}-[a-f0-9]{8})?"))throw new IllegalArgumentException();
            safeState(row.getString(6));row.getInt(8);
            if(!row.getString(9).isEmpty()&&!DriveInbox.FILE.matcher(row.getString(9)).matches())throw new IllegalArgumentException();
        }
        for(int i=0;i<history.length();i++){
            JSONArray row=history.getJSONArray(i);
            row.getLong(1);row.getLong(4);
            for(int j:new int[]{0,2,3})if(row.getString(j).length()>256)throw new IllegalArgumentException();
        }
    }
    static void restore(Context c,JSONObject root)throws Exception{
        validate(root);
        SharedPreferences pull=DrivePullJob.settings(c),relay=RelayStore.prefs(c);
        if(RelayStore.enabled(c)||pull.getBoolean("active",false))throw new IllegalStateException();
        Map<String,String> names=ProfileDirectory.decode(root.getString("custom"));
        names.putAll(ProfileDirectory.decode(RelayStore.get(c,ProfileDirectory.KEY)));
        SharedPreferences.Editor drafts=relay.edit().putString(ProfileDirectory.KEY,ProfileDirectory.encode(names))
            .putBoolean("dispatch_enabled",false);
        JSONObject profiles=root.getJSONObject("profiles");
        for(Iterator<String> it=profiles.keys();it.hasNext();){
            String id=it.next();
            if(!relay.contains(RelayEngine.profileKey(id))&&!relay.contains("draft_"+id))
                drafts.putString("draft_"+id,settings(profiles.getJSONObject(id)).toString());
        }
        SharedPreferences.Editor prefs=main(c).edit();
        JSONObject general=settings(root.getJSONObject("general"));
        for(String k:FIELDS)if(general.has(k)&&!main(c).contains(k))prefs.putString(k,general.getString(k));
        String alias=root.optString("alias","");
        if(!main(c).contains("alias")&&alias.matches("[a-zA-Z0-9._-]{1,120}"))prefs.putString("alias",alias);
        JSONArray jobs=root.getJSONArray("jobs"),history=root.getJSONArray("history");
        try(DriveQueue q=new DriveQueue(c);RelayLedger l=new RelayLedger(c)){
            SQLiteDatabase db=q.getWritableDatabase(),ledger=l.getWritableDatabase();
            db.beginTransaction();
            try{
                ledger.beginTransaction();
                try{
                    for(int i=0;i<jobs.length();i++){
                        JSONArray r=jobs.getJSONArray(i);
                        String id=r.getString(0);
                        if(q.known(id))continue;
                        db.execSQL("INSERT INTO jobs VALUES(?,?,?,?,?,?,?)",new Object[]{id,r.getString(1),r.getString(2),
                            r.getLong(3),r.getLong(4),r.getString(5),safeState(r.getString(6))});
                        if(!r.getString(7).isEmpty())db.execSQL("INSERT INTO engine_jobs VALUES(?,?)",new Object[]{id,r.getString(7)});
                        if(!r.getString(9).isEmpty())q.reserve(id,r.getString(9));
                        if(r.getInt(8)==1)db.execSQL("INSERT INTO pending_ack VALUES(?)",new Object[]{id});
                    }
                    for(int i=0;i<history.length();i++){
                        JSONArray r=history.getJSONArray(i);
                        ledger.execSQL("INSERT OR IGNORE INTO command(id,comment_id,action,state,timestamp,sent) VALUES(?,?,?,?,?,1)",
                            new Object[]{r.getString(0),r.getLong(1),r.getString(2),r.getString(3),r.getLong(4)});
                    }
                    SharedPreferences.Editor p=pull.edit().putBoolean("active",false)
                        .putLong("until",Math.max(pull.getLong("until",0),root.optLong("until",0)))
                        .putString("status","Réception arrêtée après import. Vérifie le profil avant activation.");
                    if(!pull.contains("project"))p.putString("project",root.getString("project")).putString("sha",root.getString("sha"));
                    if(!drafts.commit()||!prefs.commit()||!p.commit())throw new java.io.IOException();
                    ledger.setTransactionSuccessful();db.setTransactionSuccessful();
                }finally{ledger.endTransaction();}
            }finally{db.endTransaction();}
        }
    }
}
