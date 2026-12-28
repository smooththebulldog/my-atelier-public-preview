package fr.atelier.mobile;
import java.nio.file.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
public final class PortableRecipeTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();throw new AssertionError("accepted invalid");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  var seed=PortableRecipe.callProtect();
  check(seed.pkg.equals("fr.mycallprotect.lite"));check(seed.next(0,0)==164);check(seed.version(164).equals("1.6.4"));
  var root=Files.createTempDirectory("recipe-test");seed.extract(Files.readAllBytes(Paths.get(args[0])),root);check(Files.isRegularFile(root.resolve("src/main/java/fr/mycallprotect/lite/MainActivity.java")));
  check(!Files.exists(root.resolve("build.gradle")));check(!Files.exists(root.resolve("gradle/wrapper/gradle-wrapper.jar")));
  byte[] changed=Files.readAllBytes(Paths.get(args[0]));changed[changed.length-1]^=1;try{seed.extract(changed,root);throw new AssertionError();}catch(java.io.IOException expected){}
  var pair=KeyPairGenerator.getInstance("RSA").generateKeyPair();String id="REDACTED_REFERENCE_0003",device="22222222-2222-4222-8222-222222222222";
  long now=1770000000L;String data=String.join("\n","atelier-java-recipe-v1",id,device,""+now,""+(now+300),"my-test","TXkgVGVzdA","fr.mytest.app","source_123","a".repeat(64),"B".repeat(64),"29","35","123");
  Signature s=Signature.getInstance("SHA256withRSA");s.initSign(pair.getPrivate());s.update(data.getBytes(StandardCharsets.UTF_8));String signed=Base64.getUrlEncoder().withoutPadding().encodeToString(s.sign());
  String payload=Base64.getUrlEncoder().withoutPadding().encodeToString(data.getBytes(StandardCharsets.UTF_8));
  var r=PortableRecipe.verify(pair.getPublic(),id,device,payload,signed,now,true);check(r.pkg.equals("fr.mytest.app"));check(r.alias.equals("my-test-production"));check(r.keyFile.equals("Atelier-my-test.aam"));check(r.version(r.next(129,0)).equals("1.3.0"));
  reject(()->PortableRecipe.verify(pair.getPublic(),id,device,payload,signed,now+301,true));reject(()->PortableRecipe.verify(pair.getPublic(),id,"wrong",payload,signed,now,true));reject(()->PortableRecipe.verify(pair.getPublic(),id,device,payload+"A",signed,now,true));
  check(PortableRecipe.verify(pair.getPublic(),id,device,payload,signed,now+500,true==false).project.equals("my-test"));
  System.out.println("PortableRecipeTest: pinned source, identity, signature, device, expiry and restricted extraction OK");
 }
}
