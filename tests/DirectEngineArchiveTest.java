package fr.atelier.mobile;
import java.nio.file.*;
import java.util.*;
import java.io.*;
public class DirectEngineArchiveTest {
 public static void main(String[] args)throws Exception {
  Path root=Files.createTempDirectory("engine-direct-test");
  byte[] bytes=new byte[3*1024*1024+151];new Random(141).nextBytes(bytes);
  Path reference=root.resolve("reference");Files.write(reference,bytes);
  String hash=ModuleCache.hash(reference);Path output=root.resolve("engine.zip");
  int split=1234567;
  try{NextEngineArchive.readDirect(output,bytes.length,hash,(s,n,out)->{out.write(bytes,0,split);throw new IOException("coupure");},done->{});throw new AssertionError("coupure non détectée");}catch(IOException expected){}
  if(Files.exists(output)||Files.size(root.resolve("engine.zip.partial"))!=split)throw new AssertionError("reprise perdue");
  int[] calls={0};long[] last={0};
  NextEngineArchive.readDirect(output,bytes.length,hash,(s,n,out)->{calls[0]++;if(s!=split||n!=bytes.length-s)throw new AssertionError("reprise non exacte");out.write(bytes,s,n);},done->last[0]=done);
  if(calls[0]!=1||last[0]!=bytes.length||!ModuleCache.hash(output).equals(hash))throw new AssertionError("flux non vérifié");
  NextEngineArchive.readDirect(output,bytes.length,hash,(s,n,out)->{throw new AssertionError("re-téléchargement");},done->{});
  Path bad=root.resolve("bad.zip");try{NextEngineArchive.readDirect(bad,bytes.length,hash,(s,n,out)->out.write(new byte[n]),done->{});throw new AssertionError("mauvaise empreinte acceptée");}catch(IOException expected){}
  if(Files.exists(bad))throw new AssertionError("archive altérée publiée");
  Path shortFile=root.resolve("short.zip");try{NextEngineArchive.readDirect(shortFile,bytes.length,hash,(s,n,out)->out.write(bytes,0,123),done->{});throw new AssertionError("flux incomplet accepté");}catch(IOException expected){}
  if(Files.exists(shortFile))throw new AssertionError("flux incomplet publié");
  Path overflow=root.resolve("overflow.zip");try{NextEngineArchive.readDirect(overflow,bytes.length,hash,(s,n,out)->out.write(new byte[n+1]),done->{});throw new AssertionError("flux trop grand accepté");}catch(IOException expected){}
  if(Files.exists(overflow))throw new AssertionError("flux trop grand publié");
  System.out.println("7 tests flux direct, reprise exacte et sécurité réussis");
 }
}
