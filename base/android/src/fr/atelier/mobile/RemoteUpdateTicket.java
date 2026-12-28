package fr.atelier.mobile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Strict expiring request for a specific signed version of Atelier itself, never a URL or command. */
final class RemoteUpdateTicket {
    private static final Pattern FIELD=Pattern.compile("\"([a-z0-9]+)\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\"[A-Za-z0-9:/.-]+\"|0|[1-9][0-9]{0,11})");
    final String id,sha;final long issued,expires,code;final DirectFile transfer;
    private RemoteUpdateTicket(String i,String s,long a,long b,long v,DirectFile f){id=i;sha=s;issued=a;expires=b;code=v;transfer=f;}
    private static String unquote(String s){require(s.startsWith("\"")&&s.endsWith("\""));return s.substring(1,s.length()-1);}
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Ordre de mise à jour refusé");}
    boolean valid(long now,long current){return now>=0&&issued<=now+60&&expires>now&&expires>issued&&expires-issued<=7200&&code>current&&code<=999999999L;}
    boolean matches(long version,String hash){return code==version&&sha.equals(hash);}
    static RemoteUpdateTicket parsePush(byte[] raw,String id,long now,long installed){
        RemoteUpdateTicket t=parseInternal(raw,id,now,installed,true,"update");
        require(t.issued>=now-120&&t.expires-t.issued<=1800);
        return t;
    }
    static RemoteUpdateTicket parse(byte[] raw,String expected,long now,long installed){
        return parseInternal(raw,expected,now,installed,false,"update");
    }
    static RemoteUpdateTicket parsePersistedPush(byte[] raw,String expected,long now,long installed){return parseInternal(raw,expected,now,installed,true,"update");}
    static RemoteUpdateTicket parseSource(byte[] raw,String id,long now,boolean fresh){
        RemoteUpdateTicket t=parseInternal(raw,id,now,0,true,"source-transfer");
        require(t.code==1&&t.transfer!=null&&t.transfer.size<=24*1024*1024&&t.expires-t.issued<=1800&&(!fresh||t.issued>=now-120));
        return t;
    }
    private static RemoteUpdateTicket parseInternal(byte[] raw,String expected,long now,long installed,boolean signed,String action){
        require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&DriveStatusTicket.ID.matcher(expected).matches());
        String json=new String(raw,StandardCharsets.UTF_8).trim();
        require(json.startsWith("{")&&json.endsWith("}")&&!Pattern.compile("[^ -~\\t\\r\\n]").matcher(json).find());
        Map<String,String> p=new HashMap<>();
        for(String part:json.substring(1,json.length()-1).split(",",-1)){
            Matcher m=FIELD.matcher(part.trim());require(m.matches()&&p.put(m.group(1),m.group(2))==null);
        }
        boolean direct=p.size()==10&&signed;
        require((p.size()==7||direct)&&"1".equals(p.get("schema"))&&("\""+expected+"\"").equals(p.get("id"))&&("\""+action+"\"").equals(p.get("action")));
        for(String n:new String[]{"issued","expires","code"})require(p.containsKey(n)&&p.get(n).matches("[0-9]+"));
        String sha=p.get("sha256");require(sha!=null&&sha.matches("\"[a-f0-9]{64}\""));
        DirectFile f=null;
        if(direct){require(p.containsKey("url")&&p.containsKey("bearer")&&p.containsKey("size")&&p.get("size").matches("[0-9]+"));
            f=new DirectFile(sha.substring(1,65),unquote(p.get("url")),unquote(p.get("bearer")),Long.parseLong(p.get("size")),Long.parseLong(p.get("expires")));
        }
        RemoteUpdateTicket t=new RemoteUpdateTicket(expected,sha.substring(1,65),Long.parseLong(p.get("issued")),Long.parseLong(p.get("expires")),Long.parseLong(p.get("code")),f);
        require(t.valid(now,installed));return t;
    }
}
