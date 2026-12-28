package fr.atelier.mobile;
import android.content.*;import android.content.pm.*;import android.net.Uri;import android.os.Build;import java.io.*;import java.nio.file.*;import java.security.cert.*;import java.util.zip.ZipFile;
/** A user-selected local share; never downloads a URL or runs an imported archive. */
final class SharedPackage {
 static Uri uri(Intent i){
  if(i==null||!Intent.ACTION_SEND.equals(i.getAction()))return null;
  String type=i.getType();if(!AtelierUpdate.APK.equals(type)&&!"application/zip".equals(type)&&!"application/x-zip-compressed".equals(type)&&!"application/octet-stream".equals(type))return null;
  try{Uri uri=Build.VERSION.SDK_INT>=33?i.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class):i.getParcelableExtra(Intent.EXTRA_STREAM);
   ClipData clip=i.getClipData();if(clip!=null&&clip.getItemCount()!=1)return null;if(uri==null&&clip!=null)uri=clip.getItemAt(0).getUri();
   return uri!=null&&"content".equals(uri.getScheme())?uri:null;
  }catch(RuntimeException refused){return null;}
 }
 static final class Result {final boolean apk;final String label;Result(boolean a,String l){apk=a;label=l;}}
 static Result accept(Context c,Uri uri)throws Exception{
  if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("Fichier partagé refusé");
  if(!RemoteUpdate.idle(c)||RemoteUpdateStage.active())throw new IOException("Atelier occupé");
  File tmp=File.createTempFile("atelier-share-",".apk",c.getCacheDir());
  try{
   try(InputStream in=c.getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(tmp)){
    if(in==null)throw new IOException("Fichier inaccessible");byte[] b=new byte[65536];long n=0;int x;while((x=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();n+=x;if(n>DriveRelease.MAX)throw new IOException("Fichier trop volumineux");out.write(b,0,x);}out.getFD().sync();
   }
   boolean apk,source;try(ZipFile zip=new ZipFile(tmp)){apk=zip.getEntry("AndroidManifest.xml")!=null;source=zip.getEntry("SELF-SOURCES.sha256")!=null&&zip.getEntry("SELF-SOURCES.sig")!=null;}
   if(apk==source)throw new IOException("Paquet Atelier non reconnu");
   if(apk){
    synchronized(AtelierUpdate.class){if(!RemoteUpdate.idle(c))throw new IOException("Atelier occupé");AtelierUpdate.validate(c,tmp);LocalApk.Info info=LocalApk.inspect(c,tmp,false);Files.createDirectories(AtelierUpdate.directory(c).toPath());Files.move(tmp.toPath(),AtelierUpdate.ready(c).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);return new Result(true,"APK Atelier "+info.version+" vérifié");}
   }
   if(tmp.length()>AtelierRecipe.SOURCE_MAX)throw new IOException("Sources trop volumineuses");
   PackageInfo pi=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);android.content.pm.Signature[] signatures=pi.signingInfo.getApkContentsSigners();if(signatures.length!=1)throw new IOException("Signature installée non conforme");
   Certificate cert=CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(signatures[0].toByteArray()));
   byte[] bytes=Files.readAllBytes(tmp.toPath());long code=AtelierRecipe.extract(bytes,null,cert,pi.getLongVersionCode(),999999999L);String sha=LocalRelease.digest(tmp);File cache=new File(c.getCacheDir(),"rtc-v2");Files.createDirectories(cache.toPath());File target=new File(cache,"source-"+sha);Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);return new Result(false,"Sources Atelier "+AtelierRecipe.version(code)+" vérifiées et mises en cache. Aucune compilation lancée.");
  }finally{tmp.delete();}
 }
 private SharedPackage(){}
}
