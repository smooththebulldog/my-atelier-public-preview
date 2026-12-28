package fr.atelier.mobile;
import android.content.Context;import android.database.Cursor;import android.os.*;import java.time.Instant;import java.net.URLEncoder;import java.util.*;import java.util.concurrent.locks.ReentrantLock;import org.json.*;
final class RelayEngine {
 static final String BASE="/repos/"+RelayPolicy.MAILBOX,COMMENTS=BASE+"/issues/"+RelayPolicy.ISSUE+"/comments";
 static final ReentrantLock LOCK=new ReentrantLock();
 final Context c;RelayEngine(Context c){this.c=c.getApplicationContext();}
 String gh(String path,String token,String method,JSONObject body)throws Exception{return RemoteClient.call("api.github.com",path,token,method,body);}
 void confirmMailbox(String token)throws Exception{RelayPolicy.requireMailbox(new JSONObject(gh(BASE,token,"GET",null)),new JSONObject(gh(BASE+"/issues/"+RelayPolicy.ISSUE,token,"GET",null)),new JSONObject(gh("/user",token,"GET",null)));}
 JSONObject comment(String token,String body)throws Exception{return new JSONObject(gh(COMMENTS,token,"POST",new JSONObject().put("body",body)));}
 void verifyConnection(String token)throws Exception{confirmMailbox(token);comment(token,"AAM-INFO/1\nAssociation vérifiée depuis Android Atelier Mobile 0.3.7. Aucun lancement.");}
 static String profileKey(String id){return "profile_"+id;}
 static Map<String,String> custom(Context c){return ProfileDirectory.decode(RelayStore.get(c,ProfileDirectory.KEY));}
 static boolean known(Context c,String id){return ProjectCatalog.contains(id)||custom(c).containsKey(id);}
 void requireKnown(String id)throws ProviderDiagnostics.Failure{
    if(!known(c,id))throw ProviderDiagnostics.fail("Profil","PROJECT_NOT_REGISTERED","projet non inscrit localement ; aucun accès fournisseur.");
 }
 JSONObject profile(String project)throws Exception{
    requireKnown(project);
    String data=RelayStore.get(c,profileKey(project));
    if(data.isEmpty())throw ProviderDiagnostics.fail("Profil "+project,"PROFILE_MISSING","aucun profil enregistré ; choisir le projet et enregistrer le profil dans Relais autonome.");
    try{return new JSONObject(data);}catch(JSONException e){throw ProviderDiagnostics.fail("Profil "+project,"PROFILE_INVALID","profil enregistré illisible ; le réenregistrer.");}
 }
 static String tokenState(Context c,String field){return RelayStore.get(c,field).isEmpty()?"absent":"enregistré";}
 static String diagnostic(Context c){PowerManager p=(PowerManager)c.getSystemService(Context.POWER_SERVICE);int profiles=0;List<String> ids=new ArrayList<>(Arrays.asList(ProjectCatalog.IDS));ids.addAll(custom(c).keySet());for(String id:ids)if(!RelayStore.get(c,profileKey(id)).isEmpty())profiles++;return "Android Atelier 0.3.7 | API "+Build.VERSION.SDK_INT+" | relais activé : "+RelayStore.enabled(c)+" | écran interactif : "+p.isInteractive()+" | exemption batterie : "+p.isIgnoringBatteryOptimizations(c.getPackageName())+" | jeton relais : "+tokenState(c,"relay_secret")+" | jeton Actions : "+tokenState(c,"github_secret")+" | jeton CircleCI : "+tokenState(c,"circle_secret")+" | profils enregistrés : "+profiles+"/"+ids.size()+" | déclenchements autorisés : "+RelayStore.prefs(c).getBoolean("dispatch_enabled",false)+" | Gradle autonome : non disponible";}
 static final ProviderDiagnostics.Transport TRANSPORT=(host,path,token)->RemoteClient.call(host,path,token,"GET",null);
 String providerToken(String field,String provider)throws Exception{
    String tok;try{tok=RelayStore.secret(c,field);}catch(Exception e){throw ProviderDiagnostics.fail(provider,"TOKEN_STORAGE","jeton enregistré mais déchiffrement impossible ; réassocier uniquement ce jeton.");}
    return ProviderDiagnostics.requireToken(tok,provider);
 }
 String inspectProvider(String action,String project)throws Exception{
    requireKnown(project);
    if("route_status".equals(action))return routeStatus(project);
    String saved=RelayStore.get(c,profileKey(project));
    if("github_status".equals(action)&&ProjectCatalog.canInfer(project,saved)) {
        List<ProviderDiagnostics.Workflow> candidates=ProviderDiagnostics.githubWorkflowsAtRef(TRANSPORT,
            ProjectCatalog.repoHint(project),ProjectCatalog.branchHint(project),providerToken("github_secret","GitHub Actions"));
        StringBuilder message=new StringBuilder("Profil absent : GitHub accessible en lecture, workflows de la branche repérés. Aucun profil autorisé ni lancement.");
        for(int i=0;i<Math.min(5,candidates.size());i++)message.append("\n").append(candidates.get(i).file);
        return message.toString();
    }
    JSONObject p=profile(project);
    if("github_status".equals(action))return ProviderDiagnostics.githubStatus(TRANSPORT,p.optString("repo",""),p.optString("workflow",""),p.optString("ref",""),providerToken("github_secret","GitHub Actions"));
    if("circle_status".equals(action))return ProviderDiagnostics.circleStatus(TRANSPORT,p.optString("slug",""),p.optString("ref",""),providerToken("circle_secret","CircleCI"));
    throw ProviderDiagnostics.fail("Diagnostic","ACTION_INVALID","action de diagnostic inconnue.");
 }
 String routeStatus(String project){
    StringBuilder s=new StringBuilder("Moteurs dans l’ordre demandé. Aucun lancement ; ni quota, ni signature, ni publication confirmés.");
    String[] read={"github_status","circle_status"};
    for(int i=0;i<read.length;i++){
      s.append("\n").append(i+1).append(". ").append(ProjectCatalog.ENGINES.get(i)).append(" : ");
      try{s.append(inspectProvider(read[i],project));}catch(Exception e){s.append(ProviderDiagnostics.classify("Accès",e).getMessage());}
    }
    return s.append("\n3. ").append(ProjectCatalog.ENGINES.get(2)).append(" : signature locale disponible sur fichiers importés ; Gradle autonome non attesté.")
        .append("\n4. ").append(ProjectCatalog.ENGINES.get(3)).append(" : relais Windows distinct ; pas de transfert automatique dans cette version.").toString();
 }
 String execute(RelayPolicy.Command cmd)throws Exception{
    if(!RelayStore.enabled(c)||Thread.currentThread().isInterrupted())throw new IllegalStateException("Relais arrêté");
    if(cmd.action.equals("diagnostic")||cmd.action.equals("status"))return diagnostic(c);
    if(cmd.action.endsWith("_status"))return inspectProvider(cmd.action,cmd.project);
    JSONObject p=profile(cmd.project);
    if(!cmd.quota||!RelayStore.prefs(c).getBoolean("dispatch_enabled",false))throw ProviderDiagnostics.fail("Déclenchement","DISPATCH_DISABLED","déclenchement distant ou quota gratuit non autorisé.");
    String ref=ProviderDiagnostics.branch(p.optString("ref",""));
    if(cmd.action.equals("github_dispatch")){
      String repo=ProviderDiagnostics.repo(p.optString("repo","")),workflow=ProviderDiagnostics.workflow(p.optString("workflow","")),token=providerToken("github_secret","GitHub Actions");
      ProviderDiagnostics.Workflow w=ProviderDiagnostics.githubWorkflow(TRANSPORT,repo,workflow,token);
      if(!"active".equals(w.state))throw ProviderDiagnostics.fail("GitHub / workflow","WORKFLOW_INACTIVE","workflow non actif ; aucun lancement.");
      String path="/repos/"+repo+"/actions/workflows/"+w.id+"/dispatches";
      try{gh(path,token,"POST",new JSONObject().put("ref",ref));}catch(Exception e){throw new DispatchUncertain("GitHub / déclenchement",e);}
      return "Demande acceptée par GitHub ; vérifier les runs avant de conclure à une compilation ou publication réussie.";
    }
    String target=ProviderDiagnostics.slug(p.optString("slug","")),definition=p.optString("definition",""),token=providerToken("circle_secret","CircleCI"),path="/api/v2/project/"+target+"/pipeline";
    JSONObject data;if(definition.isEmpty()){if(target.startsWith("circleci/"))throw ProviderDiagnostics.fail("CircleCI / profil","DEFINITION_MISSING","identifiant de définition nécessaire ; aucun lancement.");data=new JSONObject().put("branch",ref);}else{ProviderDiagnostics.definition(definition);path+="/run";data=new JSONObject().put("definition_id",definition).put("config",new JSONObject().put("branch",ref)).put("checkout",new JSONObject().put("branch",ref));}
    JSONObject reply;try{reply=new JSONObject(RemoteClient.call("circleci.com",path,token,"POST",data));if(reply.optString("id","").isEmpty())throw new JSONException("pipeline absent");}catch(Exception e){throw new DispatchUncertain("CircleCI / déclenchement",e);}
    return "Demande CircleCI acceptée ; vérifier l'état du pipeline avant de conclure à un succès.";
 }
 static final class DispatchUncertain extends Exception {
    DispatchUncertain(String stage,Exception cause){super(ProviderDiagnostics.classify(stage,cause).getMessage()+" Déclenchement non confirmé ; vérifier le fournisseur avant toute nouvelle demande. Aucune relance automatique.");}
 }
 boolean poll()throws Exception{
    if(!RelayStore.enabled(c))return false;if(!LOCK.tryLock())return false;
    PowerManager power=(PowerManager)c.getSystemService(Context.POWER_SERVICE);PowerManager.WakeLock wake=power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"AndroidAtelier:relay-poll");
    try{wake.acquire(90_000L);String token=RelayStore.secret(c,"relay_secret");if(token.isEmpty())throw new IllegalStateException("Association manquante");confirmMailbox(token);
      long now=System.currentTimeMillis();String since=URLEncoder.encode(Instant.ofEpochMilli(now-RelayPolicy.MAX_AGE-120_000L).toString(),"UTF-8");ArrayList<JSONObject> all=new ArrayList<>();
      for(int page=1;page<=4;page++){JSONArray a=new JSONArray(gh(COMMENTS+"?since="+since+"&per_page=100&page="+page,token,"GET",null));for(int i=0;i<a.length();i++)all.add(a.getJSONObject(i));if(a.length()<100)break;if(page==4)throw new IllegalStateException("Trop de messages : limiter la file du relais");}
      HashSet<String> posted=new HashSet<>();for(JSONObject item:all){String body=item.optString("body","");JSONObject u=item.optJSONObject("user");if(body.startsWith("AAM-RESULT/1\n")&&u!=null&&u.optLong("id")==RelayPolicy.OWNER_ID){try{JSONObject result=new JSONObject(body.substring("AAM-RESULT/1\n".length()));if(RelayStore.device(c).equals(result.optString("device")))posted.add(result.getString("id"));}catch(Exception ignored){}}}
      try(RelayLedger db=new RelayLedger(c)){db.recover();int executed=0;for(JSONObject item:all){if(!RelayStore.enabled(c)||Thread.currentThread().isInterrupted())break;RelayPolicy.Command cmd;try{cmd=RelayPolicy.parse(item,RelayStore.device(c),RelayStore.number(c,"enabled_since"),System.currentTimeMillis());}catch(Exception rejected){continue;}if(cmd==null||executed>=5||!db.claim(cmd))continue;executed++;
        try{comment(token,"AAM-ACK/1\n"+new JSONObject().put("id",cmd.id).put("device",cmd.device).put("state","RESERVED").toString());
           String result=execute(cmd);if(cmd.action.startsWith("github_")||cmd.action.startsWith("circle_")||"route_status".equals(cmd.action))RelayStore.prefs(c).edit().putString("last_provider_result",result).apply();db.finish(cmd.id,"DONE",result);
        }catch(Exception e){boolean uncertain=e instanceof DispatchUncertain || (cmd.action.endsWith("_dispatch")&&!(e instanceof ProviderDiagnostics.Failure));String msg=e instanceof DispatchUncertain?e.getMessage():ProviderDiagnostics.classify("Relais / "+cmd.action,e).getMessage();if(uncertain&&!(e instanceof DispatchUncertain))msg+=" Déclenchement non confirmé ; vérifier le fournisseur avant toute nouvelle demande.";if(cmd.action.startsWith("github_")||cmd.action.startsWith("circle_")||"route_status".equals(cmd.action))RelayStore.prefs(c).edit().putString("last_provider_result",msg).apply();db.finish(cmd.id,uncertain?"INDETERMINATE":"ERROR",msg);}
      }
      try(Cursor rows=db.pending()){while(rows.moveToNext()&&RelayStore.enabled(c)&&!Thread.currentThread().isInterrupted()){String id=rows.getString(0);if(!posted.contains(id)){comment(token,"AAM-RESULT/1\n"+new JSONObject().put("id",id).put("device",RelayStore.device(c)).put("action",rows.getString(1)).put("state",rows.getString(2)).put("result",rows.getString(3)).toString());}db.sent(id);}}
      RelayStore.number(c,"last_contact",System.currentTimeMillis());RelayStore.status(c,"Connecté · "+db.count()+" commande(s) enregistrée(s)");}
      if(RelayStore.enabled(c)&&now-RelayStore.number(c,"last_heartbeat")>20*60_000L){JSONObject ready=new JSONObject().put("device",RelayStore.device(c)).put("version","0.3.7").put("state","ONLINE").put("at",Instant.now().toString()).put("dispatch_enabled",RelayStore.prefs(c).getBoolean("dispatch_enabled",false));String body="AAM-READY/1\n"+ready.toString();long id=RelayStore.number(c,"ready_comment");if(id<=0){JSONObject created=comment(token,body);RelayStore.number(c,"ready_comment",created.getLong("id"));}else{try{gh(BASE+"/issues/comments/"+id,token,"PATCH",new JSONObject().put("body",body));}catch(Exception e){JSONObject created=comment(token,body);RelayStore.number(c,"ready_comment",created.getLong("id"));}}RelayStore.number(c,"last_heartbeat",now);}
      return true;
    }finally{if(wake.isHeld())wake.release();LOCK.unlock();}
 }
}
