package fr.atelier.mobile;
import android.content.*;import android.database.*;import android.database.sqlite.*;
final class RelayLedger extends SQLiteOpenHelper {
 RelayLedger(Context c){super(c,"relay-ledger-v1.db",null,1);}
 public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE command (id TEXT PRIMARY KEY, comment_id INTEGER UNIQUE NOT NULL, action TEXT NOT NULL, state TEXT NOT NULL, result TEXT NOT NULL DEFAULT '', sent INTEGER NOT NULL DEFAULT 0, timestamp INTEGER NOT NULL)");}
 public void onUpgrade(SQLiteDatabase d,int old,int next){throw new IllegalStateException("Migration inconnue");}
 boolean claim(RelayPolicy.Command cmd){ContentValues v=new ContentValues();v.put("id",cmd.id);v.put("comment_id",cmd.comment);v.put("action",cmd.action);v.put("state","CLAIMED");v.put("timestamp",System.currentTimeMillis());return getWritableDatabase().insertWithOnConflict("command",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;}
 void finish(String id,String state,String result){ContentValues v=new ContentValues();v.put("state",state);v.put("result",result);getWritableDatabase().update("command",v,"id=?",new String[]{id});}
 void recover(){getWritableDatabase().execSQL("UPDATE command SET state='INDETERMINATE', result='Interruption après réservation : vérifier le fournisseur avant toute nouvelle demande; aucune relance automatique.' WHERE state='CLAIMED'");}
 Cursor pending(){return getReadableDatabase().query("command",new String[]{"id","action","state","result"},"sent=0 AND state!='CLAIMED'",null,null,null,"timestamp ASC","20");}
 void sent(String id){ContentValues v=new ContentValues();v.put("sent",1);getWritableDatabase().update("command",v,"id=?",new String[]{id});}
 int count(){try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM command",null)){c.moveToFirst();return c.getInt(0);}}
}
