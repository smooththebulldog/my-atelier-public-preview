package fr.atelier.mobile;
import android.content.*;
import java.time.ZoneId;

/** Persistent, bounded and display-only activity history. No arbitrary text or credentials. */
final class ActivityConsole {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("activity_console_v1",Context.MODE_PRIVATE);}
 private static synchronized void add(Context c,String event){
  if(event==null)return;
  try{
   SharedPreferences p=prefs(c);String old=p.getString("history","");
   String next=ConsoleLines.append(old,event,System.currentTimeMillis(),ZoneId.systemDefault());
   if(!next.equals(old))p.edit().putString("history",next).apply();
  }catch(RuntimeException ignored){}
 }
 static void command(Context c,String action,String stage,String transport){add(c,ActivityConsoleLines.command(action,stage,transport));}
 static void engine(Context c,String state){add(c,ActivityConsoleLines.engine(state));}
 static void sdk(Context c,String state){add(c,ActivityConsoleLines.sdk(state));}
 static void update(Context c,String state){add(c,ActivityConsoleLines.update(state));}
 static void progress(Context c,String kind,long bytes,long total,long bps,long elapsed){add(c,ActivityConsoleLines.progress(kind,bytes,total,bps,elapsed));}
 static String text(Context c){String journal=prefs(c).getString("history","");return journal.isEmpty()?"Aucune interaction enregistrée.":ConsoleLines.alignColumns(ConsoleLines.newestFirst(journal));}
 private ActivityConsole(){}
}
