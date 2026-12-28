package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
/** Qualification of the fixed, signed 151 source archive; no self-installation. */
final class CandidateSelfRecipe {
 static final String SOURCE_ID="REDACTED_REFERENCE_0022",SOURCE_NAME="My-Atelier-0.5.102-151-sources.zip",SOURCE_SHA="862482de7e5e4b7f3e923f78dbdf331e74b91601fcc235125cff1b8cd4481f80";
 static final int SOURCE_SIZE=28051121;
 static final String LIB_ID="REDACTED_REFERENCE_0037",LIB_NAME="Atelier-151-runtime-verifie.zip",LIB_SHA="fda8cefcb926ab771f9df54e850be809d02df14b227f7276a7c66494ef1f9198";
 static final int LIB_SIZE=53519787;
 // Set from the complete, successful host reference before release.
 static final String APK_SHA="5c061d4f82e93ae050a4535ad732a176eedf299bdbc9933b6b01e95433246360";
 static final long APK_SIZE=39210580L;
 static boolean allowed(String id,int total){return SOURCE_ID.equals(id)&&total==SOURCE_SIZE||LIB_ID.equals(id)&&total==LIB_SIZE;}
 static void extract(Path source,Path libraries,Path dir)throws IOException{
  if(Files.size(source)!=SOURCE_SIZE||Files.size(libraries)!=LIB_SIZE)throw new IOException("Moteur · archive Atelier incorrecte");
  CandidateArchive.extract(source,SOURCE_SHA,dir,n->n.startsWith("base/android/")||n.startsWith("base/native/")||n.startsWith("base/salon/")||n.equals("base/salon.pro")||n.equals("base/runtime.sha256"),64L*1024*1024);
  List<String> lines=Files.readAllLines(dir.resolve("base/runtime.sha256"),StandardCharsets.UTF_8);if(lines.size()!=87)throw new IOException("Moteur · inventaire Atelier incorrect");
  Map<String,String> wanted=new TreeMap<>();for(String line:lines){if(!line.matches("[0-9a-f]{64}  [A-Za-z0-9_./-]+\\.(jar|aar)"))throw new IOException("Moteur · dépendance Atelier incorrecte");String rel=line.substring(66),sha=line.substring(0,64);if(rel.contains("..")||rel.startsWith("/"))throw new IOException("Moteur · chemin Atelier refusé");String old=wanted.put(rel,sha);if(old!=null&&!old.equals(sha))throw new IOException("Moteur · dépendances Atelier incohérentes");}
  if(wanted.size()!=84)throw new IOException("Moteur · inventaire Atelier incomplet");Path libDir=Files.createDirectory(dir.resolve("atelier-libs"));CandidateArchive.extractMaven(libraries,LIB_SHA,"atelier-libs/",libDir,wanted,64L*1024*1024);CandidateArchive.requireMaven(libDir,wanted);
 }
 static String verifyArtifact(Path apk)throws IOException{
  if(!APK_SHA.matches("[0-9a-f]{64}")||!Files.isRegularFile(apk,LinkOption.NOFOLLOW_LINKS)||Files.size(apk)!=APK_SIZE||!APK_SHA.equals(ModuleCache.hash(apk)))throw new IOException("Moteur · APK Atelier différent du témoin");
  try(ZipFile zip=new ZipFile(apk.toFile())){for(String n:new String[]{"AndroidManifest.xml","resources.arsc","classes.dex","lib/arm64-v8a/libatelier_vm.so"}){ZipEntry e=zip.getEntry(n);if(e==null||e.getSize()<=0)throw new IOException("Moteur · APK Atelier incomplet");}}
  return APK_SHA;
 }
 private CandidateSelfRecipe(){}
}
