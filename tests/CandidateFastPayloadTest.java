package fr.atelier.mobile;
import java.io.*;import java.nio.file.*;import java.util.*;
public class CandidateFastPayloadTest {
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory(Path.of(args[2]),"fast-payload-test-");try{
   for(int i=0;i<2;i++){String project=i==0?"baby":"self";Path input=Path.of(args[i]);Path out=root.resolve(project+".apk");String actual=CandidateFastPayload.reassemble(project,input,out,()->true);if(!CandidateFastPayload.expected(project).equals(actual))throw new AssertionError("payload mismatch");CandidateFastPayload.verify(project,out,()->true);
    try{CandidateFastPayload.reassemble(project,input,out,()->true);throw new AssertionError("overwrote output");}catch(IOException expected){}
    try{CandidateFastPayload.reassemble(project,input,root.resolve(project+".cancel"),()->false);throw new AssertionError("cancel ignored");}catch(IOException expected){}
    Process p=new ProcessBuilder(args[3],"-f","-P","16","4",out.toString(),root.resolve(project+"-aligned.apk").toString()).inheritIO().start();if(p.waitFor()!=0)throw new AssertionError("align failed");CandidateFastPayload.verify(project,root.resolve(project+"-aligned.apk"),()->true);
    Process v=new ProcessBuilder(args[3],"-c","-P","16","4",root.resolve(project+"-aligned.apk").toString()).inheritIO().start();if(v.waitFor()!=0)throw new AssertionError("alignment invalid");
    String badging=new String(new ProcessBuilder(args[4],"dump","badging",root.resolve(project+"-aligned.apk").toString()).start().getInputStream().readAllBytes());if(!CandidateFastPayload.validBadging(project,badging))throw new AssertionError("badging invalid");if(CandidateFastPayload.validBadging(project,badging.replace("versionCode='"+(i==0?82:151)+"'","versionCode='1'")))throw new AssertionError("version mismatch accepted");
    try{CandidateFastPayload.verify(i==0?"self":"baby",out,()->true);throw new AssertionError("wrong project accepted");}catch(IOException expected){}
    System.out.println(project+" : payload exact, alignement natif host et badging OK");
   }
  }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
 }
}
