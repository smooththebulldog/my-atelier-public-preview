package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.security.*;import java.util.*;import java.util.zip.*;
import android.content.Context;import android.content.pm.PackageInfo;import android.content.pm.PackageManager;import org.json.JSONObject;
/** Complete weather app: original source contents, exact verified offline dependencies, historical key. */
final class MeteoRecipe {
 static final String PROJECT="meteo",PKG="fr.meteo.app",ALIAS="weather-historical",CERT="784F016FE059BAA4F4D0462E983E47A93C197137C5DA398B930E590F5450AB7C";
 static final int SOURCE_MAX=8*1024*1024;
 static final String KEY_FILE="Atelier-MyWeather-historique.aam";
 static final String SOURCE="0000000000000000000000000000000000000000000000000000000000000000";
 static final String[][] DEPENDENCIES={
        {"atelier-deps/commons-lang3-3.17.0.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/compress-lzf-1.1.2.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/jhdf-0.8.6.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/lz4-java-1.8.0.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/proj4j-1.2.3.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/slf4j-api-1.7.36.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-deps/tiff-3.0.0.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-maven/com/android/tools/desugar_jdk_libs/2.1.5/desugar_jdk_libs-2.1.5.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-maven/com/android/tools/desugar_jdk_libs/2.1.5/desugar_jdk_libs-2.1.5.pom","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-maven/com/android/tools/desugar_jdk_libs_configuration/2.1.5/desugar_jdk_libs_configuration-2.1.5.jar","0000000000000000000000000000000000000000000000000000000000000000"},
        {"atelier-maven/com/android/tools/desugar_jdk_libs_configuration/2.1.5/desugar_jdk_libs_configuration-2.1.5.pom","0000000000000000000000000000000000000000000000000000000000000000"}
 };
 static boolean selected(String p){return PROJECT.equals(p);}
 static boolean sameCert(String actual){return actual!=null&&CERT.equalsIgnoreCase(actual);}
 static long next(long installed,long last)throws IOException{long max=Math.max(10382,Math.max(installed,last));if(max>=2100000000L)throw new IOException("Version My Météo incorrecte");return max+1;}
 static String version(long code){return "1.2."+(code-10200);}
 static class CertificateMismatch extends GeneralSecurityException {CertificateMismatch(String message){super(message);}}
 static JSONObject installedInfo(Context c)throws Exception {
  JSONObject r=new JSONObject().put("package",PKG);
  try{
   PackageInfo info=c.getPackageManager().getPackageInfo(PKG,PackageManager.GET_SIGNING_CERTIFICATES);
   r.put("version",info.versionName).put("version_code",info.getLongVersionCode());
   android.content.pm.Signature[] certs=info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
   if(certs==null||certs.length!=1)return r.put("state","certificate_unavailable");
   String fp=DriveMailbox.sha256(certs[0].toByteArray());
   return r.put("certificate_sha256",fp).put("state",sameCert(fp)?"matched":"different");
  }catch(PackageManager.NameNotFoundException absent){return r.put("state","not_installed");}
 }
 static void requireInstalledCertificate(Context c)throws Exception {
  String state=installedInfo(c).optString("state");
  if(!"matched".equals(state))throw new CertificateMismatch("My Météo : certificat de la version installée non confirmé. Aucune clé remplacée ni autorisation accordée.");
 }
 static String hash(byte[] bytes)throws IOException{try{return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(bytes)));}catch(NoSuchAlgorithmException e){throw new IOException(e);}}
 static void extract(byte[] archive,Path root)throws IOException{extract(archive,root,SOURCE);}
 static void extract(byte[] archive,Path root,String expectedSha)throws IOException{
  if(!expectedSha.equals(hash(archive)))throw new IOException("Sources My Météo : référence non reconnue");
  Map<String,String> deps=new HashMap<>();for(String[] row:DEPENDENCIES)deps.put(row[0],row[1]);
  int sourceCount=0,count=0;long budget=16L*1024*1024;
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){
   byte[] buf=new byte[16384];
   for(ZipEntry e;(e=zip.getNextEntry())!=null;){
    String n=e.getName();boolean dependency=deps.containsKey(n);
    if(++count>123||e.isDirectory()||(!dependency&&!n.matches("src/main/(AndroidManifest[.]xml|java/([a-zA-Z0-9_]+/)*[a-zA-Z0-9_]+[.]java|res/([a-zA-Z0-9_-]+/)*[a-zA-Z0-9_]+[.]xml)")))throw new IOException("Entrée My Météo refusée");
    Path dest=root.resolve(n).normalize();if(!dest.startsWith(root))throw new IOException();Files.createDirectories(dest.getParent());
    try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){for(int k;(k=zip.read(buf))!=-1;){if((budget-=k)<0||Thread.currentThread().isInterrupted())throw new IOException();out.write(buf,0,k);}}
    if(dependency){String expected=deps.remove(n);if(!expected.equals(hash(Files.readAllBytes(dest))))throw new IOException("Bibliothèque My Météo modifiée");}else sourceCount++;
   }
  }
  if(count!=123||sourceCount!=112||!deps.isEmpty()||!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml")))throw new IOException("Inventaire My Météo incomplet");
 }
 private MeteoRecipe(){}
}
