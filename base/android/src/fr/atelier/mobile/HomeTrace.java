package fr.atelier.mobile;
import android.content.*;
import android.app.*;
import android.os.Build;
import org.json.*;
import java.util.UUID;
import java.util.Locale;
import java.util.regex.*;

/** Fixed codes only. No account, device, exception text or stack is persisted. */
public final class HomeTrace {
 private static final String RUN=UUID.randomUUID().toString();
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("home_steps_161",0);}
 public static synchronized void set(Context c,String key,String step){
  if(!step.matches("[a-z0-9_-]{1,90}"))return;
  prefs(c).edit().putString(key,step).putString(key+"_run",RUN).putLong(key+"_ms",System.currentTimeMillis()).commit();
 }
 public static String error(Throwable t){
  for(int i=0;t!=null&&i<6;i++,t=t.getCause()){
   if(t instanceof NoClassDefFoundError)return "missing_class";
   if(t instanceof NoSuchMethodError)return missingMethod((NoSuchMethodError)t);
   if(t instanceof LinkageError)return "sdk_linkage";
   if(t instanceof com.google.home.HomeException)return "home_"+((com.google.home.HomeException)t).getError().getCode();
   if(t instanceof com.google.android.gms.common.api.ApiException)return "gms_"+((com.google.android.gms.common.api.ApiException)t).getStatusCode();
   if(t instanceof SecurityException)return "security_denied";
   if(t instanceof IllegalStateException)return "invalid_state";
  }
  return "unconfirmed";
 }

 /** Capture only the library class and method, never the full exception, account, token or path. */
 private static final Pattern MISSING_METHOD=Pattern.compile("No (?:static|virtual|direct|interface) method ([A-Za-z0-9_$]{1,60})\\([^\\r\\n]{0,300}\\)\\S+ in class L((?:androidx/|com/google/android/gms/|com/google/home/|kotlin/|kotlinx/coroutines/)[A-Za-z0-9_/$]{1,150});");
 private static String missingMethod(NoSuchMethodError e){
  String message=e.getMessage();
  if(message==null||message.length()>1024)return "missing_method";
  Matcher m=MISSING_METHOD.matcher(message);
  if(!m.find())return "missing_method";
  String cls=m.group(2);cls=cls.substring(cls.lastIndexOf('/')+1);
  String code=("missing_method_"+cls+"_"+m.group(1)).toLowerCase(Locale.ROOT).replace('$','_');
  return code.length()<=90&&code.matches("[a-z0-9_]+")?code:"missing_method";
 }
 public static String read(Context c,String key){
  SharedPreferences p=prefs(c);String s=p.getString(key,"none");
  if(s.endsWith("_pending")&&!RUN.equals(p.getString(key+"_run","")))return s+"_interrupted";
  return s;
 }
 static JSONObject snapshot(Context c)throws JSONException{
  JSONObject o=new JSONObject();
  for(String k:new String[]{"consent","scan","tuya","sdk"}){
   o.put(k,read(c,k)).put(k+"_ms",prefs(c).getLong(k+"_ms",0));
  }
  if(Build.VERSION.SDK_INT>=30)try{
   for(ApplicationExitInfo x:c.getSystemService(ActivityManager.class).getHistoricalProcessExitReasons(c.getPackageName(),0,5)){
    if(c.getPackageName().equals(x.getProcessName())){
     o.put("last_process_exit_reason",x.getReason()).put("last_process_exit_ms",x.getTimestamp());break;
    }
   }
  }catch(RuntimeException ignored){}
  return o;
 }
 private HomeTrace(){}
}
