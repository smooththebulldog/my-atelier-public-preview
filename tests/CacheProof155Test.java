package fr.atelier.mobile;
import java.nio.file.*;
import java.util.*;
public final class CacheProof155Test {
 public static void main(String[] args)throws Exception{
  Path base=Files.createTempDirectory("cache-proof-155");
  Path root=Files.createDirectory(base.resolve("project"));
  Files.writeString(root.resolve("build.gradle"),"test recipe");
  Map<String,String> env=new HashMap<>();
  try(VerifiedTasks a=VerifiedTasks.open(base,root,"auto","8.13",env,System.out::println,0)){
   assert a!=null;
   Path entries=Path.of(env.get("ATELIER_TASK_DIR"));
   Files.writeString(entries.resolve("abcdef"),"untampered");
   assert VerifiedTasks.open(base,root,"auto","8.13",new HashMap<>(),null,0)==null;
   a.commit(); assert CandidateCacheProof.verify(entries);
  }
  Path e=Path.of(env.get("ATELIER_TASK_DIR"));
  try(VerifiedTasks b=VerifiedTasks.open(base,root,"auto","8.13",env,System.out::println,0)){
   assert Files.readString(e.resolve("abcdef")).equals("untampered");
   b.commit();
  }
  Files.writeString(e.resolve("abcdef"),"altered");
  try(VerifiedTasks c=VerifiedTasks.open(base,root,"auto","8.13",env,System.out::println,0)){
   assert !Files.exists(e.resolve("abcdef"));
   Files.writeString(e.resolve("abcdef"),"new");
   // no commit: simulate interruption
  }
  try(VerifiedTasks d=VerifiedTasks.open(base,root,"auto","8.13",env,System.out::println,0)){
   assert !Files.exists(e.resolve("abcdef"));
   Files.writeString(e.resolve("abcdef"),"new verified");
   d.commit();
  }
  assert CandidateCacheProof.verify(e);
  assert !VerifiedTasks.namespace(root,"auto","8.13").equals(VerifiedTasks.namespace(root,"auto","9.9.4"));
  assert !VerifiedTasks.namespace(root,"auto","8.13").equals(VerifiedTasks.namespace(root,"mirror","8.13"));
  try (var files=Files.walk(base)) {for (Path f:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);}
  System.out.println("PASS: seal, restart, exclusive lease, corruption and interruption rejection, namespace isolation");
 }
}
