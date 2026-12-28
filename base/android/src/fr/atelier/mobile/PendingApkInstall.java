package fr.atelier.mobile;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Foreground install prompt only. Drive backup recording and installed signature/version guard deletion. */
final class PendingApkInstall {
 private static final String CHANNEL="atelier_signed_apk";
 private static final int NOTICE=31066;
 private static PendingApkStore store(Context c){return new PendingApkStore(c.getFilesDir().toPath().resolve("pending-apks"));}
 static synchronized PendingApkStore.Entry retain(Context c,String ticket,String project,File apk,String digest,String drive,String backup)throws Exception{
  LocalApk.Info info=LocalApk.inspect(c,apk,true);
  PendingApkStore.Entry e=new PendingApkStore.Entry(ticket,project,info.pkg,info.code,info.cert,digest,drive,backup,System.currentTimeMillis()/1000);
  store(c).stage(e,apk.toPath(),true);return e;
 }
 private static PendingApkStore.Installed installed(Context c,String pkg)throws Exception{
  final PackageInfo p;try{p=c.getPackageManager().getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES);}catch(PackageManager.NameNotFoundException missing){return null;}
  if(p.signingInfo==null||p.signingInfo.hasMultipleSigners())return null;
  android.content.pm.Signature[] cert=p.signingInfo.getApkContentsSigners();if(cert==null||cert.length!=1)return null;
  byte[] digest=MessageDigest.getInstance("SHA-256").digest(cert[0].toByteArray());return new PendingApkStore.Installed(p.getLongVersionCode(),String.format(Locale.ROOT,"%064X",new java.math.BigInteger(1,digest)));
 }
 static synchronized int sweep(Context c){
  int count=0;try{PendingApkStore s=store(c);count=s.sweep(pkg->installed(c,pkg));if(s.list().isEmpty())c.getSystemService(NotificationManager.class).cancel(NOTICE);}catch(Exception ignored){}
  return count;
 }
 /** A downloaded self-update is already a verified Drive copy. Remove only after the installed version and cert match. */
 static synchronized boolean cleanupDownloadedUpdate(Context c){
  try{File apk=AtelierUpdate.ready(c);if(!apk.isFile())return false;
   LocalApk.Info candidate=LocalApk.inspect(c,apk,false);PendingApkStore.Installed current=installed(c,c.getPackageName());
   if(!c.getPackageName().equals(candidate.pkg)||current==null||current.code<candidate.code||!ReleaseSigner.CERT.equals(current.cert))return false;
   LocalApk.Info checked=LocalApk.inspect(c,apk,true);
   return checked.cert.equals(current.cert)&&checked.code==candidate.code&&Files.deleteIfExists(apk.toPath());
  }catch(Exception ignored){return false;}
 }
 static synchronized List<PendingApkStore.Entry> list(Context c)throws Exception{sweep(c);return store(c).list();}
 static synchronized PendingApkStore.Entry automatic(Context c)throws Exception{
  PendingApkStore s=store(c);List<PendingApkStore.Entry> entries=list(c);
  for(PendingApkStore.Entry e:entries)if(!s.offered(e))return e;return null;
 }
 static synchronized File localForUpdate(Context c,RemoteUpdateTicket ticket)throws Exception{
  PendingApkStore s=store(c);sweep(c);PendingApkStore.Entry match=null;
  for(PendingApkStore.Entry e:s.list())if(e.matchesUpdate(c.getPackageName(),ReleaseSigner.CERT,ticket)){
   if(match!=null&&!match.same(e))throw new IOException("Plusieurs APK locaux correspondants");match=e;
  }
  if(match==null)return null;
  if(!s.valid(match))throw new IOException("APK local altéré ou absent");
  File file=s.apk(match).toFile();LocalApk.Info info=LocalApk.inspect(c,file,true);
  if(!info.pkg.equals(match.pkg)||info.code!=match.code||!info.cert.equals(match.cert))throw new IOException("Identité locale différente");
  return file;
 }
 static synchronized Uri prepare(Context c,PendingApkStore.Entry requested)throws Exception{
  PendingApkStore s=store(c);sweep(c);PendingApkStore.Entry e=null;for(PendingApkStore.Entry found:s.list())if(found.same(requested)){e=found;break;}
  if(e==null||!s.valid(e))throw new IOException("APK local absent ou empreinte différente");
  LocalApk.Info info=LocalApk.inspect(c,s.apk(e).toFile(),true);
  if(!info.pkg.equals(e.pkg)||info.code!=e.code||!info.cert.equals(e.cert))throw new IOException("Identité de l’APK différente");
  PendingApkStore.Installed installed=installed(c,e.pkg);
  if(installed!=null&&!installed.cert.equals(e.cert))throw new IOException("Certificat installé différent : APK conservé, aucune désinstallation automatique");
  if(installed!=null&&installed.code>=e.code){sweep(c);throw new IOException("Version déjà installée");}
  return androidx.core.content.FileProvider.getUriForFile(c,c.getPackageName()+".updates",s.apk(e).toFile());
 }
 static synchronized void offered(Context c,PendingApkStore.Entry e){try{store(c).markOffered(e);}catch(IOException ignored){}}
 /** Notification never launches the installer; the visible activity validates and prompts. */
 static void notifyReady(Context c,PendingApkStore.Entry e){
  try{if(MainActivity.isUpdateVisible())return;NotificationManager manager=c.getSystemService(NotificationManager.class);if(!manager.areNotificationsEnabled())return;
   NotificationChannel channel=new NotificationChannel(CHANNEL,"APK signés prêts",NotificationManager.IMPORTANCE_DEFAULT);channel.setSound(null,null);channel.enableVibration(false);manager.createNotificationChannel(channel);
   Intent launch=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
   PendingIntent open=PendingIntent.getActivity(c,NOTICE,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   manager.notify(NOTICE,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("APK signé et sauvegardé · "+e.project).setContentText("Ouvre Atelier pour confirmer l’installation Android.").setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build());
  }catch(RuntimeException ignored){}
 }
 private PendingApkInstall(){}
}
