package fr.atelier.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Inventory only: entries cannot grant signing permissions or supply build scripts. */
final class DriveProjectCatalog {
    static final String FILE="CATALOGUE-PROJETS.json";
    static final int LIMIT=32768, MAX=80;
    static final class Entry {
        final String id,name,source,note;
        Entry(String id,String name,String source,String note){this.id=id;this.name=name;this.source=source;this.note=note;}
    }
    static List<Entry> parse(String json)throws Exception {
        if(json.getBytes(StandardCharsets.UTF_8).length>LIMIT)throw new IOException("Catalogue trop volumineux");
        JSONObject o=new JSONObject(json);
        if(o.length()!=2||o.getInt("schema")!=1)throw new IOException("Format catalogue inconnu");
        JSONArray a=o.getJSONArray("projects");
        if(a.length()<1||a.length()>MAX)throw new IOException("Nombre de projets invalide");
        List<Entry> rows=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<a.length();i++){
            JSONObject row=a.getJSONObject(i);
            if(row.length()!=4)throw new IOException("Champ de catalogue inconnu");
            String id=row.getString("id"),name=row.getString("name"),source=row.getString("source"),note=row.getString("note");
            if(!id.matches("[a-z][a-z0-9-]{0,62}")||!ids.add(id)||!display(name,64)||!display(note,240)
                ||(!source.isEmpty()&&!DriveInbox.FILE.matcher(source).matches()))throw new IOException("Entrée de catalogue invalide");
            // Deprecated/removed projects are not revived by changing display data.
            if(id.equals("hey-chat")||id.equals("heychat")||id.equals("auto"))continue;
            rows.add(new Entry(id,name,source,note));
        }
        if(rows.isEmpty())throw new IOException("Catalogue vide");
        return Collections.unmodifiableList(rows);
    }
    private static boolean display(String x,int max){return !x.trim().isEmpty()&&x.length()<=max&&!x.matches("(?s).*[\\p{Cc}\\p{Cf}].*");}
    static boolean ready(String id){return PortableRecipes.selected(id)||BabyRelease.PROJECT.equals(id)||MeteoRecipe.selected(id)||GptTvRecipe.selected(id)||ChromeRecipe.selected(id)||AutoRecipe.selected(id)||MirrorRecipe.selected(id)||OpelRecipe.selected(id)||AtelierRecipe.selected(id);}
    static String cert(String id){
        if(PortableRecipes.selected(id))return PortableRecipes.get(id).cert;
        if(BabyRelease.PROJECT.equals(id))return BabyRelease.CERT;
        if(MeteoRecipe.selected(id))return MeteoRecipe.CERT;
        if(GptTvRecipe.selected(id))return GptTvRecipe.CERT;
        if(ChromeRecipe.selected(id))return ChromeRecipe.CERT;
        if(AutoRecipe.selected(id))return AutoRecipe.CERT;
        if(MirrorRecipe.selected(id))return MirrorRecipe.CERT;
        if(OpelRecipe.selected(id))return OpelRecipe.CERT;
        if(AtelierRecipe.selected(id))return AtelierRecipe.CERT;
        return "";
    }
    static String pkg(String id){
        if(PortableRecipes.selected(id))return PortableRecipes.get(id).pkg;
        if(BabyRelease.PROJECT.equals(id))return BabyRelease.PKG;
        if(MeteoRecipe.selected(id))return MeteoRecipe.PKG;
        if(GptTvRecipe.selected(id))return GptTvRecipe.PKG;
        if(ChromeRecipe.selected(id))return ChromeRecipe.PKG;
        if(AutoRecipe.selected(id))return AutoRecipe.PKG;
        if(MirrorRecipe.selected(id))return MirrorRecipe.PKG;
        if(OpelRecipe.selected(id))return OpelRecipe.PKG;
        if(AtelierRecipe.selected(id))return AtelierRecipe.PKG;
        return "";
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("project_catalogue_v1",0);}
    private static String account(Context c){return c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");}
    private static List<Entry> seed(Context c)throws Exception{
        try(InputStream in=c.getAssets().open("project-catalogue.json")){
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[4096];
            for(int n;(n=in.read(b))!=-1;){if(bytes.size()+n>LIMIT)throw new IOException();bytes.write(b,0,n);}
            return parse(bytes.toString("UTF-8"));
        }
    }
    private static String scoped(Context c,String key){try{return key+":"+DriveMailbox.sha256(account(c).getBytes(StandardCharsets.UTF_8));}catch(Exception e){throw new IllegalStateException("Identité locale indisponible");}}
    private static Set<String> hidden(Context c){return new HashSet<>(prefs(c).getStringSet(scoped(c,"hidden"),Collections.emptySet()));}
    private static JSONArray custom(Context c)throws Exception{return new JSONArray(prefs(c).getString(scoped(c,"custom"),"[]"));}
    private static List<Entry> all(Context c){
        try{
            LinkedHashMap<String,Entry> merged=new LinkedHashMap<>();
            for(Entry e:seed(c))merged.put(e.id,e);
            for(PortableRecipe r:PortableRecipes.imported())merged.put(r.project,new Entry(r.project,r.name,r.sourceId,"Recette Java signée importée · autorisation locale et essai OPPO requis."));
            if(!account(c).isEmpty()&&account(c).equals(prefs(c).getString("account",""))){
                String cached=prefs(c).getString("catalogue","");
                if(!cached.isEmpty())for(Entry e:parse(cached))if(!ready(e.id))merged.put(e.id,e);
            }
            JSONArray local=custom(c);
            if(local.length()>0){
                JSONObject object=new JSONObject().put("schema",1).put("projects",local);
                for(Entry e:parse(object.toString()))if(!merged.containsKey(e.id)&&!ready(e.id))merged.put(e.id,e);
            }
            List<Entry> result=new ArrayList<>();
            for(Entry e:merged.values()){
                SourceReference ref=SourceReferences.get(e.id);
                result.add(ref==null?e:new Entry(e.id,e.name,ref.sourceId,"Sources synchronisées et vérifiées · version minimale publiée "+ref.floor+"."));
            }
            return Collections.unmodifiableList(result);
        }catch(Exception e){try{return seed(c);}catch(Exception bad){return Collections.emptyList();}}
    }
    static List<Entry> list(Context c){
        Set<String> hidden=hidden(c);List<Entry> rows=new ArrayList<>();
        for(Entry e:all(c))if(!hidden.contains(e.id))rows.add(e);
        return Collections.unmodifiableList(rows);
    }
    static List<Entry> removed(Context c){
        Set<String> hidden=hidden(c);List<Entry> rows=new ArrayList<>();
        for(Entry e:all(c))if(hidden.contains(e.id))rows.add(e);
        return rows;
    }
    static String sourceId(String value){
        value=value.trim();
        if(value.isEmpty()||DriveInbox.FILE.matcher(value).matches())return value;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("https://drive[.]google[.]com/file/d/([A-Za-z0-9_-]{1,160})/view(?:[?][A-Za-z0-9_=&.-]{0,200})?").matcher(value);
        if(!m.matches())throw new IllegalArgumentException("Choisis un lien de fichier Drive");
        return m.group(1);
    }
    static String add(Context c,String name,String link)throws Exception{
        name=name.trim();
        if(!display(name,64))throw new IllegalArgumentException("Nom invalide");
        String id=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFD).replaceAll("[\\p{M}]","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
        if(!id.matches("[a-z][a-z0-9-]{0,62}")||KnownKeyPolicy.requiresRecipe(id)||ready(id)||"hey-chat".equals(id)||"heychat".equals(id))throw new IllegalArgumentException("Identifiant réservé ou invalide");
        for(Entry e:all(c))if(e.id.equals(id)){throw new IllegalArgumentException("Projet déjà présent. Réaffiche-le si nécessaire.");}
        String source=sourceId(link);JSONArray a=custom(c);
        if(a.length()>=40)throw new IOException("Limite des projets ajoutés");
        a.put(new JSONObject().put("id",id).put("name",name).put("source",source).put("note","Projet ajouté · recette et signature à préparer."));
        parse(new JSONObject().put("schema",1).put("projects",a).toString());
        if(!prefs(c).edit().putString(scoped(c,"custom"),a.toString()).commit())throw new IOException("Ajout non enregistré");
        select(c,id);return id;
    }
    static void restore(Context c,String id)throws Exception{
        if("auto".equals(id))throw new IOException("Projet retiré définitivement");
        Set<String> h=hidden(c);
        if(!h.remove(id))throw new IOException("Projet non masqué");
        if(!prefs(c).edit().putStringSet(scoped(c,"hidden"),h).commit())throw new IOException();
        select(c,id);
    }
    static void ensureRemovable(Context c,String id)throws Exception{
        if("atelier".equals(id))throw new IOException("Le projet Atelier et sa clé doivent rester protégés.");
        entry(c,id);
        if(AgpTrial.active())throw new IOException("Attends la fin de la compilation");
        try(DriveQueue q=new DriveQueue(c)){if(q.hasPendingUpdateConflict())throw new IOException("Attends la fin des demandes de compilation");}
    }
    static void remove(Context c,String id)throws Exception{
        ensureRemovable(c,id);
        if(!ProjectGrant.cert(c,id).isEmpty())DrivePullJob.revokePermanent(c,id);
        Set<String> h=hidden(c);h.add(id);
        if(!prefs(c).edit().putStringSet(scoped(c,"hidden"),h).remove("selected").commit())throw new IOException("Retrait non enregistré");
    }
    // A user-initiated request for a reviewed cleanup, not a deletion command.
    // The existing Drive scopes cannot modify all legacy archives; never expand them here.
    static String requestCleanup(Context c,String id)throws Exception{
        ensureRemovable(c,id);
        if(account(c).isEmpty())throw new IOException("Connecte Drive");
        Entry selected=entry(c,id);
        String key=scoped(c,"cleanup:"+id);
        SharedPreferences p=prefs(c);
        String existing=p.getString(key,"");
        if(!existing.isEmpty())return existing;
        DriveAck.Writer api=VaultSync.api(c);
        String request=p.getString(key+":request",""),file=p.getString(key+":file","");long issued=p.getLong(key+":issued",0);
        if(request.isEmpty()){
            request=UUID.randomUUID().toString();file=api.allocate();issued=System.currentTimeMillis()/1000;
            if(!DriveInbox.FILE.matcher(file).matches()||!p.edit().putString(key+":request",request).putString(key+":file",file).putLong(key+":issued",issued).commit())throw new IOException("Demande non enregistrée");
        }
        if(!DriveStatusTicket.ID.matcher(request).matches()||!DriveInbox.FILE.matcher(file).matches()||issued<=0)throw new IOException("Demande locale invalide");
        JSONObject body=new JSONObject().put("schema",1).put("id",request).put("project",id)
            .put("action","review_project_cleanup").put("issued",issued).put("display_name",selected.name).put("source_id",selected.source);
        DriveRelease.publish(api,file,"PROJECT-CLEANUP-REQ-"+request+".json",body.toString().getBytes(StandardCharsets.UTF_8));
        if(!p.edit().putString(key,request).commit())throw new IOException("Demande Drive déposée, état local à vérifier");
        // Keep the project visible until reviewed; do not remove shared keys or any content silently.
        return request;
    }
    static String cleanup(Context c,String id){return prefs(c).getString(scoped(c,"cleanup:"+id),"");}
    static String selected(Context c){
        String id=prefs(c).getString("selected","");
        List<Entry> rows=list(c);for(Entry e:rows)if(e.id.equals(id))return id;
        return rows.isEmpty()?"":rows.get(0).id;
    }
    static void select(Context c,String id){
        for(Entry e:list(c))if(e.id.equals(id)){prefs(c).edit().putString("selected",id).apply();return;}
        throw new IllegalArgumentException("Projet absent");
    }
    static SharedPreferences changes(Context c){return prefs(c);}
    static String remoteReceipt(Context c,String id){return prefs(c).getString(scoped(c,"remote_receipt:"+id),"");}
    static boolean remoteEnabled(Context c){return prefs(c).getBoolean("remote_enabled",true);}
    static void enableRemote(Context c,boolean enabled){prefs(c).edit().putBoolean("remote_enabled",enabled).commit();}
    // The local inventory change and the pending receipt share a single preferences transaction.
    // A replay can resend the receipt, never reapply the selection or remove a re-added project.
    static synchronized JSONObject remoteApply(Context c,RemoteCatalogueTicket t,String hash,String file,String expectedAccount)throws Exception{
        if(!expectedAccount.equals(account(c))||expectedAccount.isEmpty()||!remoteEnabled(c)||!DriveStatusJob.enabled(c)||!DrivePullJob.settings(c).getBoolean("active",false))throw new InterruptedException();
        SharedPreferences p=prefs(c);String key=scoped(c,"remote_receipt:"+t.id);String prior=p.getString(key,"");
        if(!prior.isEmpty())return new JSONObject(prior);
        SharedPreferences.Editor change=p.edit();String result="applied",reason="",selectedId=selected(c);
        try{
            if(t.issued<=p.getLong(scoped(c,"remote_latest"),0))throw new IllegalArgumentException("Commande ancienne");
            switch(t.action){
                case "catalogue-select": entry(c,t.project);selectedId=t.project;change.putString("selected",selectedId);break;
                case "catalogue-add": {
                    String name=t.name.trim();String id=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFD).replaceAll("[\\p{M}]","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
                    if(!id.equals(t.project)||KnownKeyPolicy.requiresRecipe(id)||ready(id)||"hey-chat".equals(id)||"heychat".equals(id))throw new IllegalArgumentException("Identifiant réservé");
                    for(Entry e:all(c))if(e.id.equals(id))throw new IllegalArgumentException("Projet déjà présent");
                    JSONArray a=custom(c);if(a.length()>=40)throw new IOException("Limite des projets ajoutés");
                    a.put(new JSONObject().put("id",id).put("name",name).put("source",sourceId(t.source)).put("note","Projet ajouté · recette et signature à préparer."));
                    parse(new JSONObject().put("schema",1).put("projects",a).toString());
                    selectedId=id;change.putString(scoped(c,"custom"),a.toString()).putString("selected",id);break;
                }
                case "catalogue-restore": {if("auto".equals(t.project))throw new IOException("Projet retiré définitivement");Set<String> h=hidden(c);if(!h.remove(t.project))throw new IOException("Projet non masqué");selectedId=t.project;change.putStringSet(scoped(c,"hidden"),h).putString("selected",selectedId);break;}
                case "catalogue-remove": {
                    ensureRemovable(c,t.project);Set<String> h=hidden(c);h.add(t.project);
                    // Removal is local and reversible. This never deletes a Drive object or a signing key.
                    if(!ProjectGrant.cert(c,t.project).isEmpty()){
                        ProjectGrant.revoke(c,t.project);
                        if(!ProjectGrant.cert(c,t.project).isEmpty())throw new IOException("Révocation non enregistrée");
                    }
                    SharedPreferences relay=DrivePullJob.settings(c);
                    if(t.project.equals(relay.getString("project",""))&&!relay.edit().remove("project").remove("sha").remove("baby_grant").remove("pause_grant").remove("release_grant").commit())throw new IOException("Révocation non enregistrée");
                    change.putStringSet(scoped(c,"hidden"),h);
                    if(t.project.equals(selectedId)){selectedId="";for(Entry e:list(c))if(!e.id.equals(t.project)){selectedId=e.id;break;}change.putString("selected",selectedId);}
                    break;
                }
                default:throw new IllegalArgumentException("Action inconnue");
            }
        }catch(IllegalArgumentException|IOException refused){result="refused";reason="project_unavailable_or_protected";selectedId=selected(c);change=p.edit();}
        long now=System.currentTimeMillis()/1000;
        JSONObject report=new JSONObject().put("schema",1).put("id",t.id).put("action",t.action).put("state",result).put("project",t.project).put("selected_project",selectedId).put("observed_at",now).put("reason",reason).put("drive_deleted",false);
        JSONObject record=new JSONObject().put("request_sha",hash).put("expires",t.expires).put("file",file).put("report",report.toString()).put("done",false);
        change.putString(key,record.toString()).putLong(scoped(c,"remote_latest"),Math.max(t.issued,p.getLong(scoped(c,"remote_latest"),0)));
        if("applied".equals(result))change.putString("remote_revision",t.id);
        if(!change.commit())throw new IOException("Enregistrement catalogue impossible");return record;
    }
    static void remoteDone(Context c,String id,JSONObject receipt)throws Exception{receipt.put("done",true);if(!prefs(c).edit().putString(scoped(c,"remote_receipt:"+id),receipt.toString()).commit())throw new IOException();}
    static void tidyRemote(Context c,long now){SharedPreferences p=prefs(c);SharedPreferences.Editor ed=p.edit();for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith("remote_receipt:")&&entry.getValue() instanceof String)try{if(new JSONObject((String)entry.getValue()).getLong("expires")<now-7*86400)ed.remove(entry.getKey());}catch(Exception ignored){}ed.apply();}
    static Entry entry(Context c,String id){for(Entry e:list(c))if(e.id.equals(id))return e;throw new IllegalArgumentException("Projet absent");}
    static boolean authorized(Context c,String id){return ready(id)&&ProjectGrant.allowed(c,id,cert(id));}
    static String refresh(Context c)throws Exception{
        String account=account(c);
        if(account.isEmpty())throw new IOException("Connecte Drive");
        byte[] raw=DriveVault.fetch(VaultSync.api(c),FILE,DriveVault.PROJECTS);
        if(raw.length>LIMIT)throw new IOException("Catalogue trop volumineux");
        String json=new String(raw,StandardCharsets.UTF_8);
        parse(json);
        if(!account.equals(account(c)))throw new IOException("Compte Drive modifié");
        if(!prefs(c).edit().putString("account",account).putString("catalogue",json).commit())throw new IOException("Catalogue non enregistré");
        return list(c).size()+" projets référencés · aucun droit de signature modifié.";
    }
}
