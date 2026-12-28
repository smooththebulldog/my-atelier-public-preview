package fr.atelier.mobile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;

/** Private relay ticket: explicitly allowed UI actions, no scripts or arbitrary intents; only two explicitly bounded search actions. */
final class RemoteConsoleTicket {
    final String id, action, query;
    final long issued, expires;

    private RemoteConsoleTicket(String id,String action,long issued,long expires,String query){
        this.id=id;this.action=action;this.issued=issued;this.expires=expires;this.query=query;
    }
    private static void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("Commande de console refusée.");
    }
    static RemoteConsoleTicket parse(byte[] raw,String expected,long now){
        require(raw!=null&&raw.length>0&&raw.length<=1024&&expected!=null&&DriveStatusTicket.ID.matcher(expected).matches());
        String json=new String(raw,StandardCharsets.UTF_8).trim();
        require(json.startsWith("{")&&json.endsWith("}")&&!json.matches("(?s).*[^ -~\\t\\r\\n].*"));
        Map<String,String> p=new HashMap<>();
        for(String part:json.substring(1,json.length()-1).split(",",-1)){
            Matcher m=RemoteCatalogueTicket.FIELD.matcher(part.trim());
            require(m.matches()&&p.put(m.group(1),m.group(2))==null);
        }
        require("1".equals(p.get("schema"))&&("\""+expected+"\"").equals(p.get("id")));
        String value=p.get("action");
        require(value!=null&&value.length()>=2&&actionAllowed(value.substring(1,value.length()-1)));
        String action=value.substring(1,value.length()-1);boolean queryAction=PhonePolicy.queryAction(action);require(p.size()==(queryAction?6:5));String query="";
        if(queryAction){String encoded=p.get("query_b64");require(encoded!=null&&encoded.matches("\"[A-Za-z0-9_-]{2,342}\""));try{
            String payload=encoded.substring(1,encoded.length()-1);byte[] decoded=java.util.Base64.getUrlDecoder().decode(payload);
            require(decoded.length>0&&decoded.length<=256&&java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(payload));
            query=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(decoded)).toString().trim();
            require(!query.isEmpty()&&query.codePoints().noneMatch(n->Character.isISOControl(n)||Character.getType(n)==Character.FORMAT));
        }catch(java.nio.charset.CharacterCodingException bad){throw new IllegalArgumentException("Recherche invalide.");}}
        String issue=p.get("issued"),expiry=p.get("expires");
        require(issue!=null&&expiry!=null&&issue.matches("[0-9]+")&&expiry.matches("[0-9]+"));
        long start=Long.parseLong(issue),end=Long.parseLong(expiry);
        require(start>0&&eligible(start,end,now,true,true,0)&&end>start&&end-start<=1800);
        return new RemoteConsoleTicket(expected,action,start,end,query);
    }
    static boolean actionAllowed(String action){return PhonePolicy.allowed(action)||java.util.Set.of("console-open","console-close","ui-projects","ui-apk","ui-console","ui-settings","ui-selector","ui-selector-close").contains(action==null?"":action);}
    static boolean eligible(long issued,long expires,long now,boolean enabled,boolean foreground,long enabledAt){
        return enabled&&foreground&&now>=0&&issued>=enabledAt&&issued<=now+60&&now<expires;
    }
}
