package fr.atelier.mobile;
/** The wake word grants exactly one recognized command for a short time. No speech stored. */
final class VoiceHomeSession {
 static final long WINDOW_MS=12000L;
 private long armedUntil;
 static final class Result {
  final boolean armed;final VoiceHomePolicy.Command command;
  Result(boolean a,VoiceHomePolicy.Command c){armed=a;command=c;}
 }
 boolean armed(long now){return armedUntil>0&&now>=0&&now<armedUntil;}
 void reset(){armedUntil=0;}
 Result accept(String phrase,long now){
  if(now<0){reset();return new Result(false,null);}
  if(DotVoicePilotPolicy.matches(phrase)){armedUntil=now+WINDOW_MS;return new Result(true,null);}
  VoiceHomePolicy.Command command=VoiceHomePolicy.parse(phrase);
  if(command==null&&armed(now)&&phrase!=null)command=VoiceHomePolicy.parse("OK Dot "+phrase);
  // Whether valid or not, a finalized utterance consumes any preceding wake.
  reset();return new Result(false,command);
 }
}
