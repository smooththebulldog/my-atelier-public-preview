package fr.atelier.mobile;
public final class DotVoicePilotPolicyTest {
 static void check(boolean b,String title){if(!b)throw new AssertionError(title);}
 public static void main(String[] args) {
  check(DotVoicePilotPolicy.matches("OK Dot"),"exact");
  check(DotVoicePilotPolicy.matches("  Okay, dot! "),"punctuation");
  check(DotVoicePilotPolicy.matches("O.K. Dot"),"spelling");
  check(!DotVoicePilotPolicy.matches("OK Google"),"not Google");
  check(!DotVoicePilotPolicy.matches("tu as dit OK Dot"),"not embedded");
  check(!DotVoicePilotPolicy.matches("ok dote aujourd’hui"),"not extra words");
  check(!DotVoicePilotPolicy.matches("ok document"),"not similar");
  check(!DotVoicePilotPolicy.matches(null),"null");
  check(DotVoicePilotPolicy.retry(1,100,60000),"retry before bound");
  check(!DotVoicePilotPolicy.retry(3,100,60000),"bounded sessions");
  check(!DotVoicePilotPolicy.retry(1,60000,60000),"deadline");
  check(DotVoicePilotPolicy.launch(true,true,false,false,true),"foreground selected");
  check(!DotVoicePilotPolicy.launch(true,true,true,false,true),"keyguard");
  check(!DotVoicePilotPolicy.launch(true,true,false,true,true),"device locked");
  check(!DotVoicePilotPolicy.launch(false,true,false,false,true),"background");
  check(!DotVoicePilotPolicy.launch(true,false,false,false,true),"no focus");
  check(!DotVoicePilotPolicy.launch(true,true,false,false,false),"wrong package");
  System.out.println("17 contrôles du prototype vocal OK");
 }
}
