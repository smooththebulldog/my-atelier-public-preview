package fr.atelier.mobile;
import java.nio.file.*;import java.io.*;import java.util.*;
public class CandidateGradleHomeTest {
 static Path androidCreateDirectories(Path dir)throws IOException {try{return Files.createDirectory(dir);}catch(FileAlreadyExistsException e){if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw e;return dir;}}
 public static void main(String[] args)throws Exception{Path root=Files.createTempDirectory("candidate-home-test");try{
  Path work=Files.createDirectory(root.resolve("work")),lease=Files.createDirectory(root.resolve("lease")),alias=Files.createSymbolicLink(work.resolve("gradle-cache"),lease);
  try{androidCreateDirectories(alias);throw new AssertionError("Android refused link reproduction missing");}catch(FileAlreadyExistsException expected){}
  Files.delete(alias);
  String code=Files.readString(Path.of(args[0]));if(code.contains("Files.createSymbolicLink(work.resolve(\"gradle-cache\")"))throw new AssertionError("Production passes symbolic Gradle home to Android createDirectories");
  if(!androidCreateDirectories(lease).equals(lease))throw new AssertionError("Direct lease path not accepted");
  Path fallback=work.resolve("gradle-cache");if(!androidCreateDirectories(fallback).equals(fallback))throw new AssertionError("Fallback failed");
  System.out.println("Reproduction Android : lien refusé, dossiers cache directs et temporaires acceptés");
 }finally{try(var dirs=Files.walk(root)){for(Path p:dirs.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}}
}
