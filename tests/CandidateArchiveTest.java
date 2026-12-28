package fr.atelier.mobile;
import java.nio.file.*;import java.io.*;import java.util.*;import java.util.zip.*;
public class CandidateArchiveTest {
 static void zip(Path p,String n,String text)throws Exception{try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(p))){z.putNextEntry(new ZipEntry(n));z.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();}}
 static void reject(Throwing action)throws Exception{try{action.run();throw new AssertionError("unsafe archive accepted");}catch(IOException expected){}}
 interface Throwing{void run()throws Exception;}
 public static void main(String[] args)throws Exception{
  Path r=Files.createTempDirectory("candidate-stage-test"),z=r.resolve("a.zip"),out=Files.createDirectory(r.resolve("out"));
  zip(z,"jdk/lib/modules","checked");String sha=ModuleCache.hash(z);CandidateArchive.extract(z,sha,out,n->n.startsWith("jdk/"),1024);if(!Files.readString(out.resolve("jdk/lib/modules")).equals("checked"))throw new AssertionError();
  reject(()->CandidateArchive.extract(z,"0".repeat(64),Files.createDirectory(r.resolve("badsha")),n->true,1024));
  reject(()->CandidateArchive.extract(z,sha,Files.createDirectory(r.resolve("small")),n->true,1));
  Path b=r.resolve("bad.zip");zip(b,"../escaped","malicious");reject(()->CandidateArchive.extract(b,ModuleCache.hash(b),Files.createDirectory(r.resolve("trav")),n->true,1024));if(Files.exists(r.resolve("escaped")))throw new AssertionError();
  Path sy=Files.createDirectory(r.resolve("sy"));Files.createSymbolicLink(sy.resolve("jdk"),out.resolve("jdk"));reject(()->CandidateArchive.extract(z,sha,sy,n->true,1024));
  String rel="g/a/1/a-1.jar";Path good=r.resolve("good.zip"),wrong=r.resolve("wrong.zip"),repo=Files.createDirectory(r.resolve("repo")),ref=r.resolve("ref");Files.writeString(ref,"OK");zip(good,"maven/"+rel,"OK");zip(wrong,"repo/"+rel,"BAD");Map<String,String> wanted=Map.of(rel,ModuleCache.hash(ref));
  CandidateArchive.extractMaven(wrong,ModuleCache.hash(wrong),"repo/",repo,wanted,1024);reject(()->CandidateArchive.requireMaven(repo,wanted));CandidateArchive.extractMaven(good,ModuleCache.hash(good),"maven/",repo,wanted,1024);CandidateArchive.requireMaven(repo,wanted);CandidateArchive.extractMaven(good,ModuleCache.hash(good),"maven/",repo,wanted,1024);if(!Files.readString(repo.resolve(rel)).equals("OK"))throw new AssertionError();
  System.out.println("7 contrôles : extraction, empreinte, taille, traversée, lien, Maven exact et reprise");
 }
}
