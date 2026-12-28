package fr.atelier.mobile;
public final class VoiceHomePolicyTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static void expect(String phrase,String provider,String target,String op){
  var c=VoiceHomePolicy.parse(phrase);
  check(c!=null&&c.provider.equals(provider)&&c.target.equals(target)&&c.op.equals(op),phrase);
 }
 public static void main(String[] args){
  expect("OK Dot, éteins la cuisine","tuya","Cuisine","off");
  expect("Okay Dot, allume la lumière de la chambre 1","tuya","Chambre 1","on");
  expect("OK Dot allume la lumière de la salle de bain","tuya","Salle de bain","on");
  expect("O.K. Dot éteins le Chromecast","google","Téléviseur du salon","off");
  expect("OK Dot allume le téléviseur du salon","google","Téléviseur du salon","on");
  expect("OK Dot mets la vidéo en pause","google","Téléviseur du salon","media-pause");
  expect("OK Dot reprends la vidéo","google","Téléviseur du salon","media-play");
  expect("OK Dot mets la musique en pause","salon","Enceintes salon","salon-pause");
  expect("OK Dot reprends la musique","salon","Enceintes salon","salon-play");
  expect("OK Dot arrête la musique","salon","Enceintes salon","salon-stop");
  expect("OK Dot baisse le volume des enceintes","salon","Enceintes salon","salon-volume-down");
  for(String p:new String[]{"OK Dot","éteins le Chromecast","tu as dit OK Dot, éteins la cuisine",
   "OK Dot n'éteins pas la cuisine","OK Dot éteins la cuisine et le salon","OK Dot allume la prise",
   "OK Dot ouvre la serrure","OK Dot règle le chauffage","OK Dot lance de la musique",
   "OK Google éteins la cuisine","OK Dot éteins la cuisine maintenant","OK Dot éteins toutes les lumières"})
   check(VoiceHomePolicy.parse(p)==null,"reject "+p);
  check(VoiceHomePolicy.sameName("Téléviseur du salon","Televiseur du salon"),"accent");
  check(!VoiceHomePolicy.sameName("Chambre 1","Chambre 10"),"exact target");
  check(VoiceHomePolicy.feedback("home_accepted",false).contains("acceptée"),"not physical proof");
  check(VoiceHomePolicy.feedback("tuya_accepted",true).contains("confirmé"),"readback");
  System.out.println("VoiceHomePolicy: exact French commands, no sensitive target, truthful feedback");
 }
}
