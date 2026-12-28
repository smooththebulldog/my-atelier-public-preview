package fr.atelier.mobile;
import java.nio.file.*;import java.util.*;
public class DeliverySinkTest{
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
 Path dir=Files.createTempDirectory("atelier-delivery-test");byte[] p=new byte[70000];new java.security.SecureRandom().nextBytes(p);String hash=PairingPolicy.hex(PairingPolicy.hash(p));Path file;
 try(DeliverySink s=new DeliverySink(dir,p.length,hash)){s.push(Arrays.copyOfRange(p,0,65536));s.push(Arrays.copyOfRange(p,65536,p.length));file=s.finish();ok(Arrays.equals(p,Files.readAllBytes(file)));}ok(!Files.exists(file));
 try(DeliverySink s=new DeliverySink(dir,p.length,hash)){s.push(new byte[10]);try{s.finish();throw new AssertionError();}catch(java.io.IOException e){}}
 try(DeliverySink s=new DeliverySink(dir,1,hash)){try{s.push(new byte[2]);throw new AssertionError();}catch(java.io.IOException e){}}
 try(DeliverySink s=new DeliverySink(dir,1,hash)){s.push(new byte[1]);try{s.finish();throw new AssertionError();}catch(java.io.IOException e){}}
 try(DeliverySink s=new DeliverySink(dir,70000,hash)){try{s.push(p);throw new AssertionError();}catch(java.io.IOException e){}}
 ok(Files.list(dir).count()==0);Files.delete(dir);System.out.println("DeliverySink checks passed");
 }
}
