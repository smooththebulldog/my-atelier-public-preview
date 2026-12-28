package fr.atelier.mobile;
import java.text.Normalizer;
import java.nio.charset.StandardCharsets;
final class DeliveryFilePolicy{
 static final long MAX=256L*1024*1024;
 static final String HEX="[a-f0-9]{64}",UUID="[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}";
 static void require(boolean b){if(!b)throw new IllegalArgumentException("Livraison refusée");}
 static long safeSize(long z){require(z>=0&&z<=MAX);return z;}
 static String safeName(String s){
  require(s!=null&&!s.isEmpty()&&s.equals(s.trim())&&!s.startsWith(".")&&Normalizer.isNormalized(s,Normalizer.Form.NFC)&&s.getBytes(StandardCharsets.UTF_8).length<=120);
  require(s.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||c=='/'||c=='\\'||c==':'||c=='*'||c=='?'||c=='"'||c=='<'||c=='>'||c=='|'));
  return s;
 }
 static String name64(String s){return PairingPolicy.b64(safeName(s).getBytes(StandardCharsets.UTF_8));}
}
