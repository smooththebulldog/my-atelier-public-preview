package fr.atelier.mobile;
import java.security.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public final class SourceReferenceTest {
 static final String ID="REDACTED_REFERENCE_0003", DEV="22222222-2222-4222-8222-222222222222";
 static final String ACCOUNT="a".repeat(64), OLD="b".repeat(64), NEW="c".repeat(64), CERT="D".repeat(64);
 static final long NOW=1770000000L;
 static final String PROJECT="my-call-protect", PKG="fr.mycallprotect.lite", SOURCE="drive_source123";
 static KeyPair key;
 static void check(boolean yes){if(!yes)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expected){}}
 static String[] sign(String... values)throws Exception{
  String data=String.join("\n",values);byte[] raw=data.getBytes(StandardCharsets.US_ASCII);
  Signature s=Signature.getInstance("SHA256withRSA");s.initSign(key.getPrivate());s.update(raw);
  return new String[]{Base64.getUrlEncoder().withoutPadding().encodeToString(raw),Base64.getUrlEncoder().withoutPadding().encodeToString(s.sign())};
 }
 static String[] ticket(String old,String next,String cert,String pkg,String account,String version)throws Exception{
  return sign("atelier-source-reference-v1",ID,DEV,account,""+NOW,""+(NOW+900),PROJECT,pkg,cert,old,next,SOURCE,version);
 }
 static SourceReference read(String[] a,long now,boolean fresh){return SourceReference.verify(key.getPublic(),ID,DEV,ACCOUNT,a[0],a[1],now,fresh);}
 public static void main(String[] args)throws Exception{
  key=KeyPairGenerator.getInstance("RSA").generateKeyPair();
  String[] good=ticket(OLD,NEW,CERT,PKG,ACCOUNT,"165");
  SourceReference r=read(good,NOW,true);
  check(r.project.equals(PROJECT)&&r.sourceId.equals(SOURCE)&&r.floor==165);
  check(r.authorizes(PROJECT,PKG,CERT,OLD,163,164));
  check(!r.authorizes(PROJECT,PKG,CERT,NEW,163,164)); // stale predecessor
  check(!r.authorizes(PROJECT,PKG,CERT,OLD,165,164)); // replay
  check(!r.authorizes(PROJECT,PKG,CERT,OLD,163,165)); // version collision
  check(!r.authorizes(PROJECT,"fr.other.app",CERT,OLD,163,164));
  check(!r.authorizes(PROJECT,PKG,"E".repeat(64),OLD,163,164));
  reject(()->read(good,NOW+901,true));
  check(read(good,NOW+901,false).floor==165); // persisted signed receipt remains valid
  reject(()->read(new String[]{good[0]+"A",good[1]},NOW,true));
  String[] wrong=ticket(OLD,NEW,CERT,PKG,"e".repeat(64),"166");
  reject(()->read(wrong,NOW,true));
  String[] huge=ticket(OLD,NEW,CERT,PKG,ACCOUNT,"2100000000");reject(()->read(huge,NOW,true));
  String[] floorOnly=ticket(OLD,OLD,CERT,PKG,ACCOUNT,"166");check(read(floorOnly,NOW,true).authorizes(PROJECT,PKG,CERT,OLD,163,165));
  check(SourceReference.nextFloor(165,164,162)==165);
  check(SourceReference.nextFloor(165,170,162)==170);
  System.out.println("SourceReferenceTest: RSA signature, identity, account, expiry, predecessor, version collision and strict monotonicity OK");
 }
}
