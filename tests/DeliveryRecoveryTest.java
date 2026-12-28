package fr.atelier.mobile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
public class DeliveryRecoveryTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static void bad(Runnable fn){try{fn.run();throw new AssertionError();}catch(IllegalArgumentException expected){}}
 static void transfer(Path root,byte[] bytes)throws Exception{
  String hash=PairingPolicy.hex(MessageDigest.getInstance("SHA-256").digest(bytes));
  try(DeliverySink sink=new DeliverySink(root,bytes.length,hash)){
   int[] attempts={0}; long[] count={0};
   DeliveryRecovery.run(bytes.length,()->count[0],()->true,offset->{
    check(offset==count[0]);
    if(++attempts[0]==2)check(offset==131072);
    for(int p=(int)offset;p<bytes.length;){
     int k=Math.min(65536,bytes.length-p);count[0]=sink.push(bytes,p,k);p+=k;
     if(p==131072&&attempts[0]==1)throw new EOFException();
    }
   },ms->{});
   check(attempts[0]==2);
   Path f=sink.finish();
   try(InputStream in=Files.newInputStream(f)){DeliveryRecovery.verify(in,bytes.length,hash,()->true);}
   bytes[0]^=1;
   try{DeliveryRecovery.verify(new ByteArrayInputStream(bytes),bytes.length,hash,()->true);throw new AssertionError();}catch(IOException expected){}
  }
  try(var paths=Files.list(root)){check(paths.findAny().isEmpty());}
 }
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("delivery-check");
  try{
   transfer(root,new byte[1048576]);
   byte[] apk=Files.readAllBytes(Path.of(args[0]));
   check(apk.length==86343283&&PairingPolicy.hex(MessageDigest.getInstance("SHA-256").digest(apk)).equals("5d9f52d6aade55c6f2c6eae16c581a300a17e4946ad450739118b54b10b0576e"));
   transfer(root,apk);
   check(DeliveryRecovery.response(0,42,200,null,42));
   check(DeliveryRecovery.response(20,42,206,"bytes 20-41/42",22));
   check(!DeliveryRecovery.response(20,42,200,null,42));
   check(!DeliveryRecovery.response(20,42,206,"bytes 21-41/42",22));
   check(!DeliveryRecovery.response(20,42,206,"bytes 20-41/43",22));
   check(!DeliveryRecovery.response(20,42,206,"bytes 20-41/42",21));
   int[] tries={0};
   try{DeliveryRecovery.run(5,()->0,()->true,n->{tries[0]++;throw new EOFException();},ms->{});throw new AssertionError();}catch(EOFException expected){check(tries[0]==3);}
   try{DeliveryRecovery.run(5,()->0,()->false,n->{throw new AssertionError();},ms->{});throw new AssertionError();}catch(IOException expected){}
   for(String n:List.of("../abc",".hidden","bad/name","bad\\name","x\u202ey","a\n"))bad(()->DeliveryFilePolicy.safeName(n));
   for(String mime:List.of("text/plain","application/pdf","application/zip","application/vnd.android.package-archive","image/jpeg","image/png"))check(DriveDeliveryTicket.binaryMime(mime));
   for(String mime:List.of("folder","document","shortcut"))check(!DriveDeliveryTicket.binaryMime("application/vnd.google-apps."+mime));
   check(!DeliveryRecovery.space(10,20)&&DeliveryRecovery.space(0,16777216));
   System.out.println("OK reprise 1 Mio / APK 180 intégral, plages, révocation, échecs, stockage, noms et MIME");
  }finally{Files.delete(root);}
 }
}
