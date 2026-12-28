package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
public final class TuyaSignTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String a=TuyaSign.sign("test-client","test-secret","","1700000000000","test-nonce","GET","/v1.0/token?grant_type=1",new byte[0]);
  check(a.equals("894CBEED6BBC4D49857296FAE67F8F58E26A11FA43446B2C2943CEADD40A6D97"));
  String b=TuyaSign.sign("test-client","test-secret","dummy-token","1700000000000","test-nonce","POST","/v1.0/devices/dev1/commands","{\"commands\":[{\"code\":\"switch_led\",\"value\":true}]}".getBytes(StandardCharsets.UTF_8));
  check(b.equals("965D07D58924DFFFEE1965E52D306BABB379E29D0F18B144DA96E8250613058B"));
  try{TuyaSign.endpoint("https://example.com");throw new AssertionError();}catch(IllegalArgumentException expected){}
  check(TuyaSign.endpoint("west-eu").equals("https://openapi-weaz.tuyaeu.com"));
  System.out.println("TuyaSignTest OK");
 }
}
