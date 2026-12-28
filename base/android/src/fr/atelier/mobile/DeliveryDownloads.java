package fr.atelier.mobile;
import android.content.*;import android.net.Uri;import android.os.*;import android.provider.MediaStore;
import java.io.*;import java.nio.file.*;import java.security.*;
/** Publish only a verified temp file, no broad storage grant, no auto-open. */
final class DeliveryDownloads{
 static String publish(Context c,String name,long total,String hash,Path file,java.util.function.BooleanSupplier valid)throws Exception{
  DeliveryFilePolicy.safeName(name);DeliveryFilePolicy.safeSize(total);
  if(hash==null||!hash.matches(DeliveryFilePolicy.HEX))throw new IOException("Empreinte invalide");
  if(Build.VERSION.SDK_INT<29||!valid.getAsBoolean()||Files.size(file)!=total)throw new IOException("Réception indisponible");
  ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);String ext=android.webkit.MimeTypeMap.getFileExtensionFromUrl(name.replace(" ","%20"));String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(java.util.Locale.ROOT));v.put(MediaStore.Downloads.MIME_TYPE,mime==null?"application/octet-stream":mime);v.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/My Atelier/");v.put(MediaStore.Downloads.IS_PENDING,1);
  ContentResolver cr=c.getContentResolver();Uri uri=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(uri==null)throw new IOException("Téléchargements indisponibles");
  boolean done=false;
  try{
   long size=0;try(InputStream in=Files.newInputStream(file);OutputStream out=cr.openOutputStream(uri,"w")){if(out==null)throw new IOException();byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(!valid.getAsBoolean())throw new IOException("Session fermée");out.write(b,0,n);size+=n;}}
   if(size!=total)throw new IOException("integrity");
   // Re-read the still hidden MediaStore object, not just the input buffer.
   try(InputStream stored=cr.openInputStream(uri)){DeliveryRecovery.verify(stored,total,hash,valid);}
   if(!valid.getAsBoolean())throw new IOException("session");
   ContentValues ready=new ContentValues();ready.put(MediaStore.Downloads.IS_PENDING,0);if(cr.update(uri,ready,null,null)!=1)throw new IOException("Publication refusée");done=true;
   try(android.database.Cursor row=cr.query(uri,new String[]{MediaStore.Downloads.DISPLAY_NAME},null,null,null)){if(row!=null&&row.moveToFirst())name=row.getString(0);}catch(Exception ignored){}
   return name;
  }finally{if(!done)try{cr.delete(uri,null,null);}catch(Exception ignored){}}
 }
}
