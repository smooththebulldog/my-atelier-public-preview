package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

final class VoiceSignTicket {
    final String id,sha;
    final long issued,expires,code;
    private VoiceSignTicket(Matcher m){
        id=m.group(1);issued=Long.parseLong(m.group(2));expires=Long.parseLong(m.group(3));
        code=Long.parseLong(m.group(4));sha=m.group(5);
    }
    private static final Pattern FORM=Pattern.compile(
        "\\{\"schema\":1,\"id\":\"("+DriveStatusTicket.ID.pattern()+")\",\"action\":\"sign-request\","+
        "\"issued\":([1-9][0-9]{0,11}),\"expires\":([1-9][0-9]{0,11}),\"code\":([1-9][0-9]{0,9}),\"sha256\":\"([a-f0-9]{64})\"\\}");
    static VoiceSignTicket parse(String text,String expected,long now,long last){
        if(text.length()>400)throw new IllegalArgumentException();
        Matcher m=FORM.matcher(text);
        if(!m.matches())throw new IllegalArgumentException();
        VoiceSignTicket t=new VoiceSignTicket(m);
        if(!t.id.equals(expected)||t.issued<=last||t.issued>now+5||t.expires<=now||
           t.expires<=t.issued||t.expires-t.issued>120||t.code>2100000000L)
            throw new IllegalArgumentException();
        return t;
    }
}
