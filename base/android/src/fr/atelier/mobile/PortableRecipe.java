package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.ByteBuffer;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Declarative java-native-v1 recipe: data only, no Gradle supplied by the source or ticket. */
final class PortableRecipe {
 static final int MAX=4096, ZIP_MAX=4*1024*1024, MAX_ENTRIES=300;
 private static final String UUID4="[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}";
 final String project,name,pkg,sourceId,sha,cert,alias,keyFile;
 final int minSdk,targetSdk,baseCode;
 PortableRecipe(String project,String name,String pkg,String sourceId,String sha,String cert,String alias,String keyFile,int minSdk,int targetSdk,int baseCode){
  this.project=project;this.name=name;this.pkg=pkg;this.sourceId=sourceId;this.sha=sha;this.cert=cert;this.alias=alias;this.keyFile=keyFile;this.minSdk=minSdk;this.targetSdk=targetSdk;this.baseCode=baseCode;
 }
 static PortableRecipe callProtect(){return new PortableRecipe("my-call-protect","My Call Protect","fr.mycallprotect.lite","REDACTED_REFERENCE_0036","0000000000000000000000000000000000000000000000000000000000000000","8CD0BEDB41C3390E8F35E5018A41AB88485054F10627571D67004BE10EA282AB","my-call-protect-production","Atelier-MyCallProtect-2026-12-28.aam",29,35,163);}
 static PortableRecipe verify(PublicKey key,String id,String device,String payload,String signed,long now,boolean fresh){
  try{
   if(key==null||id==null||device==null||!id.matches(UUID4)||!device.matches(UUID4)||payload==null||signed==null||payload.length()>2200||signed.length()>800)throw new IllegalArgumentException();
   byte[] raw=Base64.getUrlDecoder().decode(payload),sig=Base64.getUrlDecoder().decode(signed);
   Signature v=Signature.getInstance("SHA256withRSA");v.initVerify(key);v.update(raw);if(!v.verify(sig))throw new IllegalArgumentException();
   String data=new String(raw,StandardCharsets.US_ASCII);if(!Arrays.equals(data.getBytes(StandardCharsets.US_ASCII),raw)||!data.matches("[ -~\\n]+"))throw new IllegalArgumentException();
   String[] p=data.split("\\n",-1);
   if(p.length!=14||!"atelier-java-recipe-v1".equals(p[0])||!id.equals(p[1])||!device.equals(p[2])||!p[3].matches("[1-9][0-9]{0,11}")||!p[4].matches("[1-9][0-9]{0,11}"))throw new IllegalArgumentException();
   long issued=Long.parseLong(p[3]),expires=Long.parseLong(p[4]);
   if(expires<=issued||expires-issued>1800||(fresh&&(issued>now+60||expires<=now)))throw new IllegalArgumentException();
   String project=p[5],name=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Base64.getUrlDecoder().decode(p[6]))).toString();
   String pkg=p[7],source=p[8],sha=p[9],cert=p[10];
   if(!project.matches("[a-z][a-z0-9-]{0,50}")||name.trim().isEmpty()||name.length()>64||name.matches("(?s).*[\\p{Cc}\\p{Cf}].*")||
      !pkg.matches("fr[.][a-z][a-z0-9_]*(?:[.][a-z][a-z0-9_]*){1,5}")||pkg.length()>120||pkg.startsWith("fr.atelier.")||
      !source.matches("[A-Za-z0-9_-]{1,160}")||!sha.matches("[0-9a-f]{64}")||!cert.matches("[A-F0-9]{64}"))throw new IllegalArgumentException();
   if(!p[11].matches("[0-9]{2}")||!p[12].matches("[0-9]{2}")||!p[13].matches("[1-9][0-9]{0,9}"))throw new IllegalArgumentException();
   int min=Integer.parseInt(p[11]),target=Integer.parseInt(p[12]),base=Integer.parseInt(p[13]);
   if(min<29||target<34||target>36||min>target||base>=2100000000)throw new IllegalArgumentException();
   return new PortableRecipe(project,name,pkg,source,sha,cert,project+"-production","Atelier-"+project+".aam",min,target,base);
  }catch(Exception invalid){throw new IllegalArgumentException("Recette signée refusée");}
 }
 long next(long installed,long last)throws IOException{long max=Math.max(baseCode,Math.max(installed,last));if(max>=2100000000L)throw new IOException("Version invalide");return max+1;}
 String version(long code){return (code/100)+"."+((code/10)%10)+"."+(code%10);}
 boolean same(PortableRecipe r){return r!=null&&project.equals(r.project)&&name.equals(r.name)&&pkg.equals(r.pkg)&&sourceId.equals(r.sourceId)&&sha.equals(r.sha)&&cert.equals(r.cert)&&alias.equals(r.alias)&&keyFile.equals(r.keyFile)&&minSdk==r.minSdk&&targetSdk==r.targetSdk&&baseCode==r.baseCode;}
 void extract(byte[] archive,Path root)throws IOException{
  if(archive.length==0||archive.length>ZIP_MAX)throw new IOException("Archive trop grande");
  try{String actual=String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(archive)));if(!sha.equals(actual))throw new IOException("Empreinte de sources refusée");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
  String prefix="app/src/main/",javaPrefix="java/"+pkg.replace('.','/')+"/";
  Set<String> names=new HashSet<>();int count=0;long budget=16L*1024*1024,mainBudget=4L*1024*1024;byte[] b=new byte[8192];
  try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(archive))){
   for(ZipEntry e;(e=in.getNextEntry())!=null;){
    String n=e.getName();
    if(++count>MAX_ENTRIES||n.length()>220||n.startsWith("/")||n.contains("..")||n.contains("\\")||!n.matches("[A-Za-z0-9_./-]+")||!names.add(n))throw new IOException("Entrée de ZIP refusée");
    boolean take=!e.isDirectory()&&n.startsWith(prefix);
    Path path=null;
    if(take){
     String rel=n.substring(prefix.length());
     boolean java=rel.startsWith(javaPrefix)&&rel.substring(javaPrefix.length()).matches("([A-Za-z0-9_]+/)*[A-Za-z0-9_]+[.]java");
     boolean res=rel.matches("res/(values|layout|drawable|mipmap)(-[A-Za-z0-9_-]+)?/[a-z0-9_]+[.](xml|png|jpg|webp)");
     if(!rel.equals("AndroidManifest.xml")&&!java&&!res)throw new IOException("Fichier de module non autorisé");
     path=root.resolve("src/main/"+rel).normalize();if(!path.startsWith(root.normalize()))throw new IOException();Files.createDirectories(path.getParent());
    }
    try(OutputStream out=path==null?new OutputStream(){public void write(int v){}public void write(byte[] x,int o,int l){}}:Files.newOutputStream(path,StandardOpenOption.CREATE_NEW)){
     for(int read;(read=in.read(b))!=-1;){if((budget-=read)<0||take&&(mainBudget-=read)<0||Thread.currentThread().isInterrupted())throw new IOException("Archive trop grande ou interrompue");if(take)out.write(b,0,read);}
    }
   }
  }
  if(!Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml"))||!Files.isDirectory(root.resolve("src/main/"+javaPrefix)))throw new IOException("Sources Java incomplètes");
 }
}
