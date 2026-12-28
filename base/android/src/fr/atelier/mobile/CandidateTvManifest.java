package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.util.regex.*;
/** AGP 9 requires SDK versions in the fixed recipe. Remove only the two pinned manifests' exact legacy declaration. */
final class CandidateTvManifest {
 private static final Pattern SDK=Pattern.compile("<uses-sdk android:minSdkVersion=\"23\" android:targetSdkVersion=\"34\" ?/>");
 static void normalize(Path manifest,boolean gpt)throws IOException{
  if(!Files.isRegularFile(manifest,LinkOption.NOFOLLOW_LINKS)||Files.size(manifest)>64*1024)throw new IOException("Manifeste TV non vérifié");
  String s=new String(Files.readAllBytes(manifest),StandardCharsets.UTF_8);Matcher m=SDK.matcher(s);if(!m.find())throw new IOException("Déclaration SDK TV inattendue");String next=s.substring(0,m.start())+s.substring(m.end());if(next.contains("<uses-sdk"))throw new IOException("Déclaration SDK TV supplémentaire");if(gpt){String attr=" android:debuggable=\"false\"";int pos=next.indexOf(attr);if(pos<0||next.indexOf(attr,pos+attr.length())>=0)throw new IOException("Mode debug TV inattendu");next=next.substring(0,pos)+next.substring(pos+attr.length());if(next.contains("android:debuggable="))throw new IOException("Mode debug TV inattendu");}Files.write(manifest,next.getBytes(StandardCharsets.UTF_8),StandardOpenOption.TRUNCATE_EXISTING);
 }
 private CandidateTvManifest(){}
}
