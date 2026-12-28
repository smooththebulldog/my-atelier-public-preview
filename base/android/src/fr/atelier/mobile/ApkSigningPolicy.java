package fr.atelier.mobile;
import java.io.*;
import com.android.apksig.apk.ApkUtils;
import com.android.apksig.util.DataSources;
/** Signing compatibility follows the APK manifest, not the host Android version. */
final class ApkSigningPolicy {
 static int minSdk(File apk)throws Exception{
  try(RandomAccessFile r=new RandomAccessFile(apk,"r")){
   int sdk=ApkUtils.getMinSdkVersionFromBinaryAndroidManifest(ApkUtils.getAndroidManifest(DataSources.asDataSource(r)));
   if(sdk<1||sdk>1000)throw new IOException("minSdk APK invalide");
   return sdk;
  }
 }
 static boolean needsV1(int minSdk){return minSdk<24;}
 private ApkSigningPolicy(){}
}
