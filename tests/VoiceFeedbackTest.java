package fr.atelier.mobile;
final class VoiceFeedbackTest {
 public static void main(String[] args){
  check("OK".equals(VoiceHomePolicy.spokenFeedback(VoiceHomePolicy.feedback("home_accepted",true))));
  check("OK".equals(VoiceHomePolicy.spokenFeedback(VoiceHomePolicy.feedback("tuya_accepted",false))));
  String failure=VoiceHomePolicy.feedback("not_confirmed",false);
  check(failure.equals(VoiceHomePolicy.spokenFeedback(failure)));
  String denied=VoiceHomePolicy.feedback("denied",false);
  check(denied.equals(VoiceHomePolicy.spokenFeedback(denied)));
  check("Commande annulée.".equals(VoiceHomePolicy.spokenFeedback("Commande annulée.")));
  check(VoiceHomePolicy.feedback("home_accepted",false).contains("Effet à vérifier"));
  System.out.println("Six spoken feedback assertions passed.");
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
}
