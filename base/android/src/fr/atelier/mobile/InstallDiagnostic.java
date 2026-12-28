package fr.atelier.mobile;
import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.content.pm.ResolveInfo;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;
import java.io.*;
/** Optional, user-initiated test. Android retains its own confirmation and all verification. */
final class InstallDiagnostic {
 static final String ACTION="fr.atelier.mobile.INSTALL_DIAGNOSTIC_RESULT";
 private static volatile Intent pendingConfirm;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("install_diagnostic_v1",0);}
 static String inspectOnly(Context c,Uri uri)throws Exception{
  File tmp=File.createTempFile("inspect-",".apk",c.getCacheDir());
  try{
   try(InputStream in=c.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){
    if(in==null)throw new IOException("Lecture impossible");
    byte[] buf=new byte[65536];long size=0;int n;
    while((n=in.read(buf))!=-1){size+=n;if(size>DriveRelease.MAX)throw new IOException("APK trop volumineux");out.write(buf,0,n);}
   }
   String info=tmp.length()+" octets\nSHA-256 "+LocalRelease.digest(tmp);
   String stage="LOCAL_MANIFEST_UNREADABLE";
   try{
    LocalApk.Info a=LocalApk.inspect(c,tmp,false);
    info+="\n"+a.pkg+" · "+a.version+" ("+a.code+")";
    stage="LOCAL_SIGNATURE_INVALID";
    LocalApk.Info v=LocalApk.inspect(c,tmp,true);
    stage="LOCAL_IDENTITY_MISMATCH";
    JobPolicy.verifyUpdate(c.getPackageName(),RemoteUpdate.current(c),ReleaseSigner.CERT,v.pkg,v.code,v.cert);
    if(!AtelierRecipe.version(v.code).equals(v.version))return info+"\nLOCAL_VERSION_MISMATCH";
    return info+"\nIdentité et signature conformes. Aucune soumission à Android.";
   }catch(Exception invalid){return info+"\n"+stage;}
  }finally{tmp.delete();}
 }
 static String summary(Context c){SharedPreferences p=prefs(c);String detail=p.getString("detail","");long version=p.getLong("code",0);int status=p.getInt("status",Integer.MIN_VALUE);
 String extra=(status==Integer.MIN_VALUE?"":" · statut Android "+status);
 if(p.contains("file_sha256"))extra+="\n"+p.getLong("file_bytes",0)+" octets · SHA-256 "+p.getString("file_sha256","");
 if(p.contains("blocker"))extra+="\nComposant indiqué par Android · "+p.getString("blocker","");
 long at=p.getLong("at",0);
 if(at>0)extra+="\nDernier relevé · "+java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(at));
 return InstallOutcome.evidence(p.getString("state","idle"),status,version,p.getLong("file_bytes",0),p.getString("file_sha256",""),detail)+(version>0?" · v"+version:"")+(detail.isEmpty()?"":" · "+detail)+extra;}
 static JSONObject snapshot(Context c)throws Exception{SharedPreferences p=prefs(c);return new JSONObject().put("state",p.getString("state","idle")).put("android_status",p.getInt("status",Integer.MIN_VALUE))
  .put("has_android_result",p.getInt("status",Integer.MIN_VALUE)!=Integer.MIN_VALUE)
  .put("file_identified",InstallOutcome.identified(p.getLong("code",0),p.getLong("file_bytes",0),p.getString("file_sha256",""))).put("code",p.getLong("code",0)).put("detail",p.getString("detail","")).put("observed_at_ms",p.getLong("at",0)).put("file_bytes",p.getLong("file_bytes",0)).put("file_sha256",p.getString("file_sha256",""));}
 private static boolean eligible(Context c){KeyguardManager k=c.getSystemService(KeyguardManager.class);return MainActivity.isUpdateVisible()&&k!=null&&!k.isKeyguardLocked()&&c.getPackageManager().canRequestPackageInstalls();}
 static synchronized void begin(Context c,Uri uri)throws Exception{
  PackageInstaller installer=c.getPackageManager().getPackageInstaller();SharedPreferences p=prefs(c);int old=p.getInt("session",-1);
  if(old>=0&&installer.getSessionInfo(old)!=null)throw new IOException("Diagnostic Android déjà en cours");
  p.edit().putLong("code",0).putLong("file_bytes",0).remove("file_sha256").remove("blocker").putInt("status",Integer.MIN_VALUE).putString("state","checking").remove("detail").putLong("at",System.currentTimeMillis()).commit();
  File f=null;int sid=-1;boolean committed=false;String stage="LOCAL_FOREGROUND_NOT_READY";
  try{
   long until=android.os.SystemClock.elapsedRealtime()+2000;while(!eligible(c)&&android.os.SystemClock.elapsedRealtime()<until)Thread.sleep(100);
   if(!eligible(c))throw new IOException("Confirmation locale nécessaire");
   stage="LOCAL_READ_APK";f=File.createTempFile("install-diagnostic-",".apk",c.getCacheDir());
   try(InputStream in=c.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(f)){if(in==null)throw new IOException();byte[] b=new byte[65536];long n=0;int x;while((x=in.read(b))!=-1){n+=x;if(n>DriveRelease.MAX)throw new IOException("APK trop volumineux");out.write(b,0,x);}}
   p.edit().putLong("file_bytes",f.length()).putString("file_sha256",LocalRelease.digest(f)).apply();
   stage="LOCAL_MANIFEST_UNREADABLE";LocalApk.Info info=LocalApk.inspect(c,f,false);p.edit().putLong("code",info.code).apply();
   stage="LOCAL_SIGNATURE_INVALID";LocalApk.Info checked=LocalApk.inspect(c,f,true);
   stage="LOCAL_IDENTITY_MISMATCH";JobPolicy.verifyUpdate(c.getPackageName(),RemoteUpdate.current(c),ReleaseSigner.CERT,checked.pkg,checked.code,checked.cert);
   stage="LOCAL_VERSION_MISMATCH";
   if(!AtelierRecipe.version(checked.code).equals(checked.version))throw new IOException("Version incohérente");
   stage="LOCAL_FOREGROUND_NOT_READY";if(!eligible(c))throw new IOException("Atelier doit rester affiché");
   stage="LOCAL_ANDROID_SESSION_CREATE";PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
   params.setAppPackageName(c.getPackageName());params.setSize(f.length());if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);if(Build.VERSION.SDK_INT>=33)params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE);
   sid=installer.createSession(params);stage="LOCAL_ANDROID_SESSION_WRITE";
   try(PackageInstaller.Session session=installer.openSession(sid)){
    try(InputStream in=new FileInputStream(f);OutputStream out=session.openWrite("base.apk",0,f.length())){byte[] b=new byte[65536];int x;while((x=in.read(b))!=-1)out.write(b,0,x);session.fsync(out);}
    stage="LOCAL_FOREGROUND_NOT_READY";if(!eligible(c))throw new IOException("Atelier doit rester affiché");
    if(!p.edit().putInt("session",sid).putLong("code",info.code).putString("state","submitted").putInt("status",Integer.MIN_VALUE).putString("detail","").putLong("at",System.currentTimeMillis()).commit())throw new IOException("Journal indisponible");
    stage="LOCAL_ANDROID_SESSION_COMMIT";Intent callback=new Intent(c,InstallDiagnosticReceiver.class).setAction(ACTION).setData(Uri.parse("atelier-install-diagnostic:"+sid)).putExtra("expected_session",sid);
    int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);PendingIntent pi=PendingIntent.getBroadcast(c,sid,callback,flags);session.commit(pi.getIntentSender());committed=true;
   }
  }catch(Exception e){if(!committed){p.edit().putInt("session",-1).putString("state","local_rejected").putString("detail",stage).putLong("at",System.currentTimeMillis()).commit();if(sid>=0)try{installer.abandonSession(sid);}catch(RuntimeException ignored){}try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}}throw e;}
  finally{if(f!=null)f.delete();}
 }
 static synchronized void receive(Context c,Intent i){
  if(i==null||!ACTION.equals(i.getAction()))return;SharedPreferences p=prefs(c);
  int sid=p.getInt("session",-1);
  if(sid<0||i.getIntExtra("expected_session",-1)!=sid||i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1)!=sid||i.getData()==null||!i.getData().toString().equals("atelier-install-diagnostic:"+sid))return;
  int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,Integer.MIN_VALUE);if(status==Integer.MIN_VALUE)return;
  String state=InstallOutcome.category(status),detail=InstallOutcome.detail(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
  SharedPreferences.Editor ed=p.edit().putString("state",state).putInt("status",status).putString("detail",detail).putLong("at",System.currentTimeMillis());
  if(status==PackageInstaller.STATUS_FAILURE_BLOCKED){
   String other=i.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME);
   if(other!=null&&other.matches("[a-zA-Z0-9_.]{1,200}"))ed.putString("blocker",other);
  }
  if(status!=PackageInstaller.STATUS_PENDING_USER_ACTION)ed.putInt("session",-1);
  ed.commit();
  if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
   Intent confirmation=Build.VERSION.SDK_INT>=33?i.getParcelableExtra(Intent.EXTRA_INTENT,Intent.class):i.getParcelableExtra(Intent.EXTRA_INTENT);
   pendingConfirm=confirmation;
   if(eligible(c))confirm(c);
  }else pendingConfirm=null;
  try{DriveStatusJob.now(c);}catch(RuntimeException ignored){}
 }
 static synchronized boolean confirm(Context c){
  Intent i=pendingConfirm;if(i==null||!eligible(c))return false;
  try{
   ResolveInfo r=c.getPackageManager().resolveActivity(i,0);
   if(r==null||r.activityInfo==null||r.activityInfo.applicationInfo==null||(r.activityInfo.applicationInfo.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0)return false;
   c.startActivity(new Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));pendingConfirm=null;return true;
  }catch(RuntimeException ex){return false;}
 }
 private InstallDiagnostic(){}
}
