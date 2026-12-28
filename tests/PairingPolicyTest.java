package fr.atelier.mobile;
import java.security.*;
import java.util.*;
public class PairingPolicyTest{
 static int n;
 static void ok(boolean v){if(!v)throw new AssertionError("case "+n);n++;}
 static void fail(Runnable r){try{r.run();throw new AssertionError("invalid accepted");}catch(IllegalArgumentException ex){n++;}}
 public static void main(String[] args)throws Exception{
 KeyPairGenerator g=KeyPairGenerator.getInstance("EC");g.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
 KeyPair a=g.generateKeyPair(),b=g.generateKeyPair(),c=g.generateKeyPair();
 String x=PairingPolicy.descriptor(a.getPublic(),new byte[16]);byte[] nonce=new byte[16];nonce[0]=1;String y=PairingPolicy.descriptor(b.getPublic(),nonce);
 ok(PairingPolicy.code(x,y).equals(PairingPolicy.code(y,x)));ok(PairingPolicy.code(x,y).matches("[0-9]{6}"));ok(PairingPolicy.fingerprint(PairingPolicy.parse(x)).equals(PairingPolicy.fingerprint(a.getPublic())));
 fail(()->PairingPolicy.code(x,x));fail(()->PairingPolicy.parse("ATPAIR1.bad.bad"));fail(()->PairingPolicy.parse(x+" "));fail(()->PairingPolicy.descriptor(a.getPublic(),new byte[2]));
 byte[] message="offer".getBytes(java.nio.charset.StandardCharsets.US_ASCII);String sig=PairingPolicy.sign(a.getPrivate(),message);
 ok(PairingPolicy.verify(a.getPublic(),message,sig));ok(!PairingPolicy.verify(b.getPublic(),message,sig));ok(!PairingPolicy.verify(a.getPublic(),"other".getBytes(),sig));
 ok(!PairingPolicy.verify(c.getPublic(),message,"abc"));System.out.println(n+" pairing assertions");
 }
}
