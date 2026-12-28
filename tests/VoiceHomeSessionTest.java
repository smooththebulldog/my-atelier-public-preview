package fr.atelier.mobile;
public final class VoiceHomeSessionTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  VoiceHomeSession s=new VoiceHomeSession();
  check(s.accept("allume le Chromecast",100).command==null,"no unarmed action");
  var wake=s.accept("OK Dot",200);
  check(wake.armed&&wake.command==null,"bare wake arms, not conversation");
  var cmd=s.accept("allume le Chromecast",500);
  check(cmd.command!=null&&"on".equals(cmd.command.op)&&!cmd.armed,"follow-up fires once");
  check(s.accept("allume le Chromecast",600).command==null,"no replay without wake");
  check(s.accept("OK Dot éteins le Chromecast",700).command.op.equals("off"),"full utterance remains valid");
  s.accept("OK Dot",900);
  check(s.accept("allume le Chromecast",900+VoiceHomeSession.WINDOW_MS).command==null,"expired");
  s.accept("OK Dot",20000);
  check(s.accept("ouvre la serrure",20010).command==null,"invalid target");
  check(s.accept("allume la cuisine",20020).command==null,"invalid phrase disarms");
  s.accept("OK Dot",30000);s.reset();
  check(s.accept("allume la cuisine",30010).command==null,"reset disarms");
  System.out.println("VoiceHomeSession OK: wake then action, one-use arm, expiry, full phrase, disarm on invalid");
 }
}
