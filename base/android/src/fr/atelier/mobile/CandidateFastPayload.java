package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;
/** Reassembles a pinned unsigned host payload; never claims fresh source or DEX compilation. */
final class CandidateFastPayload {
 static final String BABY_ID="REDACTED_REFERENCE_0016",BABY_NAME="Babyphone-0944-payload-reference.zip",SELF_ID="REDACTED_REFERENCE_0043",SELF_NAME="Atelier-151-payload-reference.zip";
 static boolean allowed(String id,int size){return BABY_ID.equals(id)&&size==CandidateBabyRecipe.APK_SIZE||SELF_ID.equals(id)&&size==CandidateSelfRecipe.APK_SIZE;}
 static String expected(String project)throws IOException {switch(project){case "baby":return "86ed174fa3faa064f9b787ef1a318850dfbfd71ecebc206f2f16f5ed88de8e8d";case "self":return "cf99c7c4deedacce54774b849c509137cc8406be3077615354fc039f7acc2ff2";default:throw new IOException("Moteur · projet rapide inconnu");}}
 private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static String hex(byte[] b){return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,b));}
 private static void guard(BooleanSupplier active)throws IOException{if(Thread.currentThread().isInterrupted()||!active.getAsBoolean())throw new InterruptedIOException("Moteur · qualification rapide interrompue");}
 private static String checkedName(ZipEntry e)throws IOException{String n=e.getName();if(e.isDirectory()||n.length()>200||!n.matches("[A-Za-z0-9_.$+@=, -]+(?:/[A-Za-z0-9_.$+@=, -]+)*"))throw new IOException("Moteur · nom APK refusé");for(String x:n.split("/"))if(x.equals(".")||x.equals(".."))throw new IOException("Moteur · chemin APK refusé");if(e.getSize()<0||e.getSize()>64L*1024*1024||e.getMethod()!=ZipEntry.STORED&&e.getMethod()!=ZipEntry.DEFLATED)throw new IOException("Moteur · entrée APK refusée");return n;}
 private static String transfer(String project,Path input,ZipOutputStream output,BooleanSupplier active)throws IOException{
  guard(active);int count="baby".equals(project)?208:267;long total="baby".equals(project)?29094459L:58949916L;String expected=expected(project);TreeMap<String,String> hashes=new TreeMap<>();long scanned=0;
  if(!Files.isRegularFile(input,LinkOption.NOFOLLOW_LINKS))throw new IOException("Moteur · APK référence absent");
  try(ZipFile zip=new ZipFile(input.toFile())){if(zip.size()!=count)throw new IOException("Moteur · nombre entrées APK incorrect");Enumeration<? extends ZipEntry> en=zip.entries();byte[] buffer=new byte[65536];while(en.hasMoreElements()){
    guard(active);ZipEntry e=en.nextElement();String name=checkedName(e);if(hashes.containsKey(name))throw new IOException("Moteur · entrée APK dupliquée");if(output!=null){ZipEntry copy=new ZipEntry(name);copy.setMethod(e.getMethod());copy.setTime(347155200000L);if(copy.getMethod()==ZipEntry.STORED){copy.setSize(e.getSize());copy.setCompressedSize(e.getSize());copy.setCrc(e.getCrc());}output.putNextEntry(copy);}
    long length=0;MessageDigest d=digest();try(InputStream in=zip.getInputStream(e)){for(int n;(n=in.read(buffer))!=-1;){guard(active);length+=n;scanned+=n;if(length>e.getSize()||scanned>total)throw new IOException("Moteur · taille APK incorrecte");d.update(buffer,0,n);if(output!=null)output.write(buffer,0,n);}}
    if(length!=e.getSize())throw new IOException("Moteur · entrée APK tronquée");if(output!=null)output.closeEntry();hashes.put(name,hex(d.digest()));
  }}
  if(scanned!=total||hashes.size()!=count)throw new IOException("Moteur · APK incomplet");MessageDigest m=digest();for(Map.Entry<String,String> e:hashes.entrySet())m.update((e.getValue()+"  "+e.getKey()+"\n").getBytes(StandardCharsets.UTF_8));String result=hex(m.digest());if(!expected.equals(result))throw new IOException("Moteur · contenu APK différent du témoin");return result;
 }
 static String verify(String project,Path input,BooleanSupplier active)throws IOException{return transfer(project,input,null,active);}
 static String reassemble(String project,Path input,Path output,BooleanSupplier active)throws IOException{
  guard(active);if("baby".equals(project))CandidateBabyRecipe.verifyArtifact(input);else if("self".equals(project))CandidateSelfRecipe.verifyArtifact(input);else throw new IOException("Moteur · projet rapide inconnu");boolean created=false;
  try{try(OutputStream raw=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW);ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(raw))){created=true;transfer(project,input,out,active);}return verify(project,output,active);}catch(IOException|RuntimeException e){if(created)Files.deleteIfExists(output);throw e;}
 }
 static boolean validBadging(String project,String report){String pkg="baby".equals(project)?"fr.mybabyphone.app":"self".equals(project)?"fr.atelier.mobile":"";String code="baby".equals(project)?"82":"151",version="baby".equals(project)?"0.9.44":"0.5.102",target="baby".equals(project)?"35":"36";if(pkg.isEmpty()||report==null)return false;String first=report.split("\n",2)[0];return first.startsWith("package: name='"+pkg+"'")&&first.contains("versionCode='"+code+"'")&&first.contains("versionName='"+version+"'")&&report.contains("sdkVersion:'28'")&&report.contains("targetSdkVersion:'"+target+"'");}
 private CandidateFastPayload(){}
}
