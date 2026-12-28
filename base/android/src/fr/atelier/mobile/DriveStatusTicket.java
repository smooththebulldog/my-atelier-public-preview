package fr.atelier.mobile;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Strict, read-only status protocol; never accepts a project or a command. */
final class DriveStatusTicket {
    static final Pattern ID=Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");
    private static final Pattern FIELD=Pattern.compile("\"([a-z]+)\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\"[a-z0-9-]+\"|0|[1-9][0-9]{0,11})");
    final String id;
    final long issued,expires;
    private DriveStatusTicket(String id,long issue,long expiry){this.id=id;issued=issue;expires=expiry;}
    private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("Diagnostic refusé");}
    static DriveStatusTicket parse(byte[] raw,String expected,long now){
        require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&ID.matcher(expected).matches());
        String json=new String(raw,StandardCharsets.UTF_8).trim();
        require(json.startsWith("{")&&json.endsWith("}")&&!Pattern.compile("[^ -~\\t\\r\\n]").matcher(json).find());
        Map<String,String> p=new HashMap<>();
        for(String part:json.substring(1,json.length()-1).split(",",-1)){
            Matcher m=FIELD.matcher(part.trim());
            require(m.matches()&&p.put(m.group(1),m.group(2))==null);
        }
        require(p.size()==5&&"1".equals(p.get("schema"))&&("\""+expected+"\"").equals(p.get("id"))
            &&"\"status\"".equals(p.get("action"))&&p.containsKey("issued")&&p.containsKey("expires"));
        require(p.get("issued").matches("[0-9]+")&&p.get("expires").matches("[0-9]+"));
        long issue=Long.parseLong(p.get("issued")),expiry=Long.parseLong(p.get("expires"));
        require(now>=0&&issue<=now+60&&expiry>now&&expiry>issue&&expiry-issue<=86400);
        return new DriveStatusTicket(expected,issue,expiry);
    }
    static String report(DriveStatusTicket ticket,String version,long code,int api,int modules,boolean buildRelay,long now){
        require(ticket!=null&&version!=null&&version.matches("[0-9]+[.][0-9]+[.][0-9]+")&&code>0&&api>=28&&api<100
            &&modules>=0&&modules<=3&&now>=ticket.issued-60&&now<ticket.expires);
        return "{\"schema\":1,\"id\":\""+ticket.id+"\",\"action\":\"status\",\"state\":\"observed\",\"observed_at\":"+now+
            ",\"version\":\""+version+"\",\"version_code\":"+code+",\"android_api\":"+api+
            ",\"modules_present\":"+modules+",\"modules_total\":3,\"build_relay_enabled\":"+buildRelay+"}";
    }
}
