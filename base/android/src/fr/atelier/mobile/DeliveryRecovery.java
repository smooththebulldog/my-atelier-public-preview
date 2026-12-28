package fr.atelier.mobile;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.function.*;

/** Resume a read only inside its original live session. Never replay a command or a publication. */
final class DeliveryRecovery {
 interface Fetch { void read(long offset)throws Exception; }
 interface Pause { void sleep(long millis)throws InterruptedException; }
 static boolean space(long total,long available){
  return total>=0&&total<=DeliveryFilePolicy.MAX&&available>=2*total+16L*1024*1024;
 }
 static boolean response(long offset,long total,int status,String range,long length){
  if(offset<0||offset>total||total>DeliveryFilePolicy.MAX||length < -1||length>=0&&length!=total-offset)return false;
  if(offset==0)return status==200&&range==null;
  return offset<total&&status==206&&("bytes "+offset+"-"+(total-1)+"/"+total).equals(range);
 }
 static void run(long total,LongSupplier consumed,BooleanSupplier live,Fetch read,Pause pause)throws Exception{
  for(int attempt=0;;attempt++){
   if(!live.getAsBoolean())throw new IOException("session");
   try{
    read.read(consumed.getAsLong());
    if(consumed.getAsLong()!=total)throw new EOFException();
    return;
   }catch(EOFException|SocketTimeoutException|SocketException|UnknownHostException transientRead){
    if(attempt>=2||consumed.getAsLong()>=total||!live.getAsBoolean())throw transientRead;
    pause.sleep(attempt==0?700:2000);
   }
  }
 }
 static void verify(InputStream in,long total,String hash,BooleanSupplier live)throws Exception{
  if(in==null)throw new IOException("publication");
  MessageDigest digest=MessageDigest.getInstance("SHA-256");
  byte[] buf=new byte[65536];long size=0;
  for(int n;(n=in.read(buf))!=-1;){
   if(!live.getAsBoolean())throw new IOException("session");
   if(n==0||(size+=n)>total)throw new IOException("integrity");
   digest.update(buf,0,n);
  }
  if(size!=total||!hash.equals(PairingPolicy.hex(digest.digest())))throw new IOException("integrity");
 }
 private DeliveryRecovery(){}
}
