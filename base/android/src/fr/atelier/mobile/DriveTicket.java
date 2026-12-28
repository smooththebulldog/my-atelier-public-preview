package fr.atelier.mobile;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Strict, flat subset of the bench JSON format. No escaped strings or extra fields. */
final class DriveTicket {
    static final String FOLDER="REDACTED_REFERENCE_0013";
    private static final Pattern FIELD=Pattern.compile(
        "\"([a-z0-9_]+)\"[ \\t\\r\\n]*:[ \\t\\r\\n]*(\"[a-z0-9-]+\"|0|[1-9][0-9]{0,11})");
    final String id, project, sha, request;
    final long issued, expires;

    static boolean validProfile(String project,String sha){
        return project.matches("[a-z0-9][a-z0-9-]{0,62}") && sha.matches("[a-f0-9]{64}");
    }
    private static void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("Ticket refusé");
    }
    DriveTicket(byte[] bytes,String expected,String project,String sha,long now){
        require(bytes.length<=1024 && (validProfile(project,sha)||(sha.isEmpty()&&project.matches("[a-z][a-z0-9-]{0,62}"))));
        request=new String(bytes,StandardCharsets.UTF_8);
        require(!Pattern.compile("[^ -~\\t\\r\\n]").matcher(request).find());
        String json=request.trim();
        require(json.startsWith("{") && json.endsWith("}"));
        Map<String,String> values=new HashMap<>();
        for(String part:json.substring(1,json.length()-1).split(",",-1)){
            Matcher m=FIELD.matcher(part.trim());
            require(m.matches() && values.put(m.group(1),m.group(2))==null);
        }
        require(values.size()==6 && "1".equals(values.get("schema"))
            && DriveInbox.NAME.matcher("REQ-"+expected+".json").matches()
            && ("\""+expected+"\"").equals(values.get("id"))
            && ("\""+project+"\"").equals(values.get("project"))
            && values.getOrDefault("source_sha256","").matches("\"[a-f0-9]{64}\"")
            && (sha.isEmpty()||("\""+sha+"\"").equals(values.get("source_sha256")))
            && values.containsKey("issued") && values.containsKey("expires"));
        issued=Long.parseLong(values.get("issued"));
        expires=Long.parseLong(values.get("expires"));
        require(issued<=now+60 && expires>now && expires>issued && expires-issued<=86400);
        this.project=project;
        this.sha=values.get("source_sha256").substring(1,65);
        require(SourceReferences.matches(project,this.sha));
        require(!AutoRecipe.selected(project)||AutoRecipe.SOURCE.equals(this.sha));
        id=expected;
    }
}
