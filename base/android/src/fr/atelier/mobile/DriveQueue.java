package fr.atelier.mobile;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.*;

/** Same tables and acknowledgement transaction as queue_drive.py. */
final class DriveQueue extends SQLiteOpenHelper implements DriveAck.Store {
    DriveQueue(Context c){super(c,"drive-queue.db",null,2);}
    public void onCreate(SQLiteDatabase db){
        reservations(db);
        db.execSQL("CREATE TABLE jobs(id TEXT PRIMARY KEY, project TEXT NOT NULL, sha TEXT NOT NULL, issued INTEGER NOT NULL, expires INTEGER NOT NULL, request TEXT NOT NULL, state TEXT NOT NULL)");
        db.execSQL("CREATE INDEX jobs_project_sha ON jobs(project,sha,state)");
        db.execSQL("CREATE TABLE pending_ack(id TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE engine_jobs(id TEXT PRIMARY KEY, engine_id TEXT NOT NULL UNIQUE)");
    }
    private void reservations(SQLiteDatabase db){
        db.execSQL("CREATE TABLE ack_ids(ticket TEXT PRIMARY KEY,file TEXT NOT NULL UNIQUE)");
    }
    public void onUpgrade(SQLiteDatabase d,int old,int next){
        if(old!=1||next!=2)throw new IllegalStateException();
        reservations(d);
    }
    public String reserved(String ticket){
        try(android.database.Cursor c=getReadableDatabase().rawQuery("SELECT file FROM ack_ids WHERE ticket=?",new String[]{ticket})){
            return c.moveToFirst()?c.getString(0):null;
        }
    }
    public void reserve(String ticket,String file){
        getWritableDatabase().execSQL("INSERT INTO ack_ids VALUES(?,?)",new Object[]{ticket,file});
    }
    public void done(String ticket){
        getWritableDatabase().delete("pending_ack","id=?",new String[]{ticket});
    }
    void flush(DriveAck.Writer api,String project,String sha)throws Exception{
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT j.id FROM jobs j JOIN pending_ack a ON j.id=a.id WHERE j.project=? AND j.sha=? AND j.state='queued' AND j.expires>? ORDER BY j.rowid LIMIT 20",
            new String[]{project,sha,Long.toString(System.currentTimeMillis()/1000)})){
            while(c.moveToNext()){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                DriveAck.send(this,api,c.getString(0));
            }
        }
    }
    int releaseHeld(String project,String sha){
        long now=System.currentTimeMillis()/1000;
        waiting(now);
        android.content.ContentValues values=new android.content.ContentValues();
        values.put("state","queued");
        return getWritableDatabase().update("jobs",values,
            "state='held' AND project=? AND sha=? AND expires>? AND NOT EXISTS (SELECT 1 FROM jobs other WHERE other.project=jobs.project AND other.sha=jobs.sha AND other.state IN ('queued','running','reconcile','published'))",
            new String[]{project,sha,Long.toString(now)});
    }
    void markDuplicate(DriveTicket t){
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO jobs VALUES (?,?,?,?,?,?,'duplicate')",
            new Object[]{t.id,t.project,t.sha,t.issued,t.expires,t.request});
    }
    String publishedDuplicate(String project,String sha){
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT id FROM jobs WHERE project=? AND sha=? AND state='published' ORDER BY issued DESC LIMIT 1",new String[]{project,sha})){
            return c.moveToFirst()?c.getString(0):"";
        }
    }
    java.util.List<String[]> pendingTargets(){
        java.util.List<String[]> result=new java.util.ArrayList<>();
        long now=System.currentTimeMillis()/1000;
        waiting(now);
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT project,sha,MIN(issued) FROM jobs WHERE state IN ('running','queued') GROUP BY project,sha ORDER BY MAX(state='running') DESC,MIN(issued)",null)){
            while(c.moveToNext())result.add(new String[]{c.getString(0),c.getString(1)});
        }
        return result;
    }
    java.util.List<String[]> localTargets(Context context){
        java.util.List<String[]> result=new java.util.ArrayList<>();
        waiting(System.currentTimeMillis()/1000);
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT id,project,sha FROM jobs WHERE state IN ('running','queued') AND NOT EXISTS (SELECT 1 FROM pending_ack WHERE pending_ack.id=jobs.id) ORDER BY state DESC,issued",null)){
            while(c.moveToNext()){
                String id=c.getString(0),project=c.getString(1),sha=c.getString(2);
                if(!DriveStatusTicket.ID.matcher(id).matches()||ProjectGrant.cert(context,project).isEmpty())continue;
                java.nio.file.Path dir=context.getNoBackupFilesDir().toPath().resolve("release-"+id);
                if(OfflineHandoff.ready(dir,sha)&&OfflineHandoff.failure(dir).isEmpty()&&!java.nio.file.Files.isRegularFile(dir.resolve("signed.apk")))
                    result.add(new String[]{project,sha});
            }
        }
        return result;
    }
    boolean hasLocalHandoff(Context context){
        return !localTargets(context).isEmpty();
    }
    boolean localOutcome(Context context){
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT id,project,sha FROM jobs WHERE state IN ('running','queued')",null)){
            while(c.moveToNext()){
                String id=c.getString(0);
                if(!DriveStatusTicket.ID.matcher(id).matches()||ProjectGrant.cert(context,c.getString(1)).isEmpty())continue;
                java.nio.file.Path dir=context.getNoBackupFilesDir().toPath().resolve("release-"+id);
                if(OfflineHandoff.ready(dir,c.getString(2))&&(!OfflineHandoff.failure(dir).isEmpty()||java.nio.file.Files.isRegularFile(dir.resolve("signed.apk"))))return true;
            }
        }
        return false;
    }
    org.json.JSONArray statusSnapshot(android.content.SharedPreferences prefs)throws org.json.JSONException{
        org.json.JSONArray result=new org.json.JSONArray();
        try(android.database.Cursor c=getReadableDatabase().rawQuery(
            "SELECT id,project,state,issued,expires FROM jobs ORDER BY CASE WHEN state IN ('running','queued') THEN 0 ELSE 1 END, issued DESC LIMIT 12",null)){
            while(c.moveToNext()){
                String id=c.getString(0);if(!DriveStatusTicket.ID.matcher(id).matches())continue;
                result.put(TicketStatus.snapshot(id,c.getString(1),c.getString(2),c.getLong(3),c.getLong(4),prefs.getAll()));
            }
        }
        return result;
    }
    boolean hasPendingSourceConflict(String project){
        return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM jobs WHERE project=? AND (state IN ('running','reconcile') OR (state IN ('queued','held') AND expires>?))",new String[]{project,Long.toString(System.currentTimeMillis()/1000)})!=0;
    }
    boolean hasPendingUpdateConflict(){
        return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM jobs WHERE state='running' OR (state='queued' AND expires>?)",new String[]{Long.toString(System.currentTimeMillis()/1000)})>0;
    }
    boolean known(String id){
        return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT count(*) FROM jobs WHERE id=?",new String[]{id})!=0;
    }
    long waiting(long now){
        SQLiteDatabase db=getWritableDatabase();
        db.execSQL("UPDATE jobs SET state='expired' WHERE state IN ('queued','held') AND expires<=?",new Object[]{now});
        db.execSQL("DELETE FROM pending_ack WHERE id IN (SELECT id FROM jobs WHERE state='expired')");
        return DatabaseUtils.longForQuery(db,"SELECT count(*) FROM jobs WHERE state='queued'",null);
    }
    boolean enqueue(DriveTicket t){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            if(!known(t.id) && DatabaseUtils.longForQuery(db,
                MirrorRecipe.selected(t.project)?MirrorRetry.SQL:
                "SELECT count(*) FROM jobs WHERE project=? AND sha=? AND state IN ('queued','held','running','reconcile','published')",
                new String[]{t.project,t.sha})==0){
                db.execSQL("INSERT INTO jobs VALUES (?,?,?,?,?,?,'queued')",
                    new Object[]{t.id,t.project,t.sha,t.issued,t.expires,t.request});
                db.execSQL("INSERT INTO pending_ack VALUES (?)",new Object[]{t.id});
            }
            db.setTransactionSuccessful();
            return known(t.id);
        }finally{db.endTransaction();}
    }
}
