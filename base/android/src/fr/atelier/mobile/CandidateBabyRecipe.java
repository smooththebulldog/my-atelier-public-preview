package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
/** Exact, private source and unsigned reference evidence. Never installs the test APK. */
final class CandidateBabyRecipe {
 static final String SOURCE_ID="REDACTED_REFERENCE_0023",SOURCE_NAME="Projet-babyphone-0944-c036d769a245db7083b56c8e2f25eee8f7788a9e072d485dbd1036a78803491b.zip",SOURCE_SHA="c036d769a245db7083b56c8e2f25eee8f7788a9e072d485dbd1036a78803491b";
 static final int SOURCE_SIZE=22198972;
 static final long APK_SIZE=29063343L;
 static final String APK_SHA="3188566da3dcc4ba5f4f4fb6fcd2d97d7eff80da6f421ebc3c8af26b90c2b31f";
 static boolean allowed(String id,int total){return SOURCE_ID.equals(id)&&total==SOURCE_SIZE;}
 static void extract(Path archive,Path dir)throws IOException{
  if(Files.size(archive)!=SOURCE_SIZE)throw new IOException("Moteur · archive Babyphone incorrecte");
  CandidateArchive.extract(archive,SOURCE_SHA,dir,n->n.startsWith("src/main/")||n.matches("libs/[A-Za-z0-9._-]+\\.(jar|aar)"),32L*1024*1024);
  try(var libs=Files.list(dir.resolve("libs"))){if(libs.count()!=78)throw new IOException("Moteur · bibliothèques Babyphone incomplètes");}
 }
 static String verifyArtifact(Path apk)throws IOException{
  if(!Files.isRegularFile(apk,LinkOption.NOFOLLOW_LINKS)||Files.size(apk)!=APK_SIZE||!APK_SHA.equals(ModuleCache.hash(apk)))throw new IOException("Moteur · APK Babyphone différent du témoin");
  try(ZipFile zip=new ZipFile(apk.toFile())){for(String n:new String[]{"AndroidManifest.xml","resources.arsc","classes.dex","classes2.dex","lib/arm64-v8a/libjingle_peerconnection_so.so","lib/armeabi-v7a/libjingle_peerconnection_so.so"}){ZipEntry e=zip.getEntry(n);if(e==null||e.getSize()<=0)throw new IOException("Moteur · APK Babyphone incomplet");}}
  return APK_SHA;
 }
 private CandidateBabyRecipe(){}
}
