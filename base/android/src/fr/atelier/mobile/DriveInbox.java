package fr.atelier.mobile;

import org.json.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Only enumerate structured tickets from the preconfigured private folder. */
final class DriveInbox {
    static final Pattern FILE=Pattern.compile("[A-Za-z0-9_-]{1,160}");
    static final Pattern NAME=Pattern.compile("REQ-[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}\\.json");
    static final Pattern STATUS_NAME=Pattern.compile("STATUS-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json");
    private static final String FIELDS="nextPageToken,files(id,name,parents,shared,trashed)";
    static final int MAX_RESPONSE=65536, MAX_PAGES=8, PAGE_SIZE=50;
    static final class TicketRef {
        final String id,ticket;
        TicketRef(String id,String ticket){this.id=id;this.ticket=ticket;}
    }
    private DriveInbox(){}
    static List<TicketRef> discover(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"REQ-",NAME);
    }
    static List<TicketRef> discoverStatus(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"STATUS-REQ-",STATUS_NAME);
    }
    static List<TicketRef> discoverUpdate(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"UPDATE-REQ-",Pattern.compile("UPDATE-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json"));
    }
    static List<TicketRef> discoverCatalogue(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"CATALOGUE-REQ-",Pattern.compile("CATALOGUE-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json"));
    }
    static List<TicketRef> discoverRecipe(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"RECIPE-REQ-",Pattern.compile("RECIPE-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json"));
    }
    static List<TicketRef> discoverSourceReference(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"SOURCE-REF-REQ-",Pattern.compile("SOURCE-REF-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json"));
    }
    static List<TicketRef> discoverConsole(DriveMailbox.NativeGet remote,String folder)throws Exception{
        return discover(remote,folder,"CONSOLE-REQ-",Pattern.compile("CONSOLE-REQ-"+DriveStatusTicket.ID.pattern()+"\\.json"));
    }
    private static List<TicketRef> discover(DriveMailbox.NativeGet remote,String folder,String prefix,Pattern pattern)throws Exception{
        if(folder==null||!FILE.matcher(folder).matches())throw new DriveMailbox.Blocked("identifiant_invalide");
        String base="/drive/v3/files?q="+enc("'"+folder+"' in parents and trashed = false and name contains '" + prefix + "'")
              +"&pageSize="+PAGE_SIZE+"&fields="+enc(FIELDS);
        String token="";
        Set<String> pageTokens=new HashSet<>(), repeated=new HashSet<>();
        Map<String,TicketRef> found=new LinkedHashMap<>();
        for(int p=0;p<MAX_PAGES;p++){
            byte[] raw=remote.get(base+(token.isEmpty()?"":"&pageToken="+enc(token)),MAX_RESPONSE);
            try{
                if(raw==null||raw.length>MAX_RESPONSE)throw new DriveMailbox.Blocked("metadonnees_invalides");
                JSONObject data=new JSONObject(new String(raw,StandardCharsets.UTF_8));
                JSONArray entries=data.getJSONArray("files");
                if(entries.length()>PAGE_SIZE)throw new DriveMailbox.Blocked("metadonnees_invalides");
                for(int i=0;i<entries.length();i++){
                    JSONObject file=entries.getJSONObject(i);
                    String name=file.optString("name");
                    if(!pattern.matcher(name).matches())continue;
                    String id=file.optString("id"), request=name.substring(prefix.length(),name.length()-5);
                    JSONArray parent=file.optJSONArray("parents");
                    if(!Boolean.FALSE.equals(file.opt("shared"))||!Boolean.FALSE.equals(file.opt("trashed"))
                        ||parent==null||parent.length()!=1||!folder.equals(parent.optString(0))
                        ||!FILE.matcher(id).matches()){
                        repeated.add(request);found.remove(request);continue;
                    }
                    if(found.containsKey(request)){found.remove(request);repeated.add(request);}
                    else if(!repeated.contains(request))found.put(request,new TicketRef(id,request));
                }
                token=data.optString("nextPageToken","");
                if(token.isEmpty())return new ArrayList<>(found.values());
                if(token.length()>1024||!pageTokens.add(token))throw new DriveMailbox.Blocked("pagination_invalide");
            }catch(JSONException bad){throw new DriveMailbox.Blocked("metadonnees_invalides");}
        }
        throw new DriveMailbox.Blocked("trop_de_pages");
    }
    private static String enc(String s)throws java.io.UnsupportedEncodingException{return URLEncoder.encode(s,"UTF-8");}
}
