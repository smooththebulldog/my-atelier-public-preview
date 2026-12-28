package fr.atelier.mobile;
final class SilentWakePolicyTest {
 public static void main(String[] args){
  check(SilentWakePolicy.matches("ok dot",0.8,0.8),"exact");
  check(SilentWakePolicy.matches("ok dote",0.62,0.34),"French model spelling");
  check(!SilentWakePolicy.matches("ok doc",0.95,0.95),"near miss");
  check(!SilentWakePolicy.matches("ok google",0.95,0.95),"other assistant");
  check(!SilentWakePolicy.matches("ok dot allume",0.95,0.95),"only bare wake");
  check(!SilentWakePolicy.matches("ok",0.95,0.95),"incomplete");
  check(!SilentWakePolicy.matches("ok dot",0.95,0.15),"low confidence");
  check(!SilentWakePolicy.matches("ok dot",Double.NaN,0.9),"invalid confidence");
  System.out.println("Silent wake policy: 8 checks OK");
 }
 static void check(boolean b,String t){if(!b)throw new AssertionError(t);}
}
