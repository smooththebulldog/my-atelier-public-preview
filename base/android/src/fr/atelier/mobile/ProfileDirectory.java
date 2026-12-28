package fr.atelier.mobile;
import java.util.*;
import org.json.*;

/** IDs and non-secret display names registered locally, not by relay comments. */
final class ProfileDirectory {
    static final String KEY="custom_projects_v1";
    static final int LIMIT=50;
    static boolean validCustomId(String id){return id!=null&&id.matches("custom-[a-f0-9]{12}");}
    static String validName(String name){
        if(name==null||name.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Nom de projet invalide");
        String v=name.trim();
        if(v.isEmpty()||v.length()>80)throw new IllegalArgumentException("Nom de projet attendu (1 à 80 caractères)");
        return v;
    }
    static LinkedHashMap<String,String> decode(String source){
        LinkedHashMap<String,String> result=new LinkedHashMap<>();
        java.util.Set<String> duplicates=new HashSet<>();
        if(source==null||source.isEmpty())return result;
        try{
            JSONArray a=new JSONArray(source);
            if(a.length()>LIMIT)return result;
            for(int i=0;i<a.length();i++){
                JSONObject p=a.optJSONObject(i);if(p==null) continue;
                String id=p.optString("id","");
                if(!validCustomId(id)||duplicates.contains(id))continue;
                if(result.containsKey(id)){result.remove(id);duplicates.add(id);continue;}
                try{result.put(id,validName(p.optString("name","")));}catch(IllegalArgumentException ignored){}
            }
        }catch(JSONException ignored){}
        return result;
    }
    static String encode(Map<String,String> profiles)throws JSONException{
        JSONArray a=new JSONArray();
        for(Map.Entry<String,String> p:profiles.entrySet()){
            if(!validCustomId(p.getKey()))throw new IllegalArgumentException("Identifiant de projet invalide");
            a.put(new JSONObject().put("id",p.getKey()).put("name",validName(p.getValue())));
        }
        if(a.length()>LIMIT)throw new IllegalArgumentException("Limite de projets supplémentaires atteinte");
        return a.toString();
    }
    private ProfileDirectory(){}
}
