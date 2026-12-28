package fr.atelier.mobile;

import java.io.IOException;
import java.net.*;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.SSLException;
import org.json.*;

/** Read-only, testable provider diagnostics. Never forward raw exceptions or HTTP response bodies. */
final class ProviderDiagnostics {
    interface Transport { String get(String host,String path,String token)throws Exception; }
    static final class Failure extends Exception {
        final String stage,code;
        Failure(String stage,String code,String explanation){super(stage+" ["+code+"] : "+explanation);this.stage=stage;this.code=code;}
    }
    static Failure fail(String stage,String code,String explanation){return new Failure(stage,code,explanation);}
    static Failure classify(String stage,Exception e) {
        if(e instanceof Failure)return (Failure)e;
        if(e instanceof RemoteClient.HttpFailure){
            RemoteClient.HttpFailure h=(RemoteClient.HttpFailure)e;
            switch(h.status){
                case 400:return fail(stage,"HTTP_400","paramètres refusés par le fournisseur.");
                case 401:return fail(stage,"HTTP_401","jeton non reconnu, expiré ou révoqué ; vérifier le jeton du fournisseur.");
                case 403:return fail(stage,h.rateLimited?"HTTP_403_RATE_LIMIT":"HTTP_403",h.rateLimited?"limite de requêtes atteinte ; attendre avant de réessayer.":"accès interdit ; vérifier les permissions et restrictions du fournisseur.");
                case 404:return fail(stage,"HTTP_404","ressource introuvable ou inaccessible avec ce jeton ; vérifier le dépôt, le workflow ou le slug.");
                case 409:return fail(stage,"HTTP_409","ressource en conflit ; vérifier son état.");
                case 422:return fail(stage,"HTTP_422","paramètres ou référence de pipeline non valides.");
                case 429:return fail(stage,"HTTP_429","limite de requêtes atteinte ; attendre avant de réessayer.");
                default:return fail(stage,"HTTP_"+h.status,h.status>=500?"service distant indisponible ; réessayer plus tard.":"réponse HTTP inattendue ; vérifier la configuration.");
            }
        }
        if(e instanceof SocketTimeoutException)return fail(stage,"TIMEOUT","délai réseau dépassé.");
        if(e instanceof UnknownHostException)return fail(stage,"DNS","résolution du serveur impossible ; vérifier Internet.");
        if(e instanceof SSLException)return fail(stage,"TLS","connexion HTTPS non validée ; vérifier réseau et heure système.");
        if(e instanceof ConnectException || e instanceof NoRouteToHostException)return fail(stage,"NETWORK","connexion au serveur impossible.");
        if(e instanceof RemoteClient.ResponseTooLarge)return fail(stage,"RESPONSE_LIMIT","réponse du fournisseur trop volumineuse ; réduire la page.");
        if(e instanceof JSONException)return fail(stage,"RESPONSE_FORMAT","réponse JSON inattendue ; vérifier la compatibilité du fournisseur.");
        if(e instanceof IOException)return fail(stage,"IO","communication interrompue ; vérifier le réseau.");
        return fail(stage,"UNEXPECTED","erreur interne non détaillée ; vérifier les paramètres locaux.");
    }
    static String requireToken(String token,String provider)throws Failure{
        if(token==null||token.trim().isEmpty())throw fail(provider,"TOKEN_MISSING","aucun jeton enregistré pour ce service ; utiliser Association unique.");
        if(token.length()>2048 || token.indexOf('\r')>=0 || token.indexOf('\n')>=0 || !token.equals(token.trim()))throw fail(provider,"TOKEN_FORMAT","format de jeton invalide.");
        return token;
    }
    static String repo(String value)throws Failure{try{return JobPolicy.repo(value);}catch(Exception e){throw fail("GitHub / profil","REPO_INVALID","renseigner propriétaire/dépôt.");}}
    static String workflow(String value)throws Failure{try{return JobPolicy.workflow(value);}catch(Exception e){throw fail("GitHub / profil","WORKFLOW_INVALID","renseigner le nom du fichier .yml ou l'identifiant du workflow.");}}
    static String branch(String value)throws Failure{try{return JobPolicy.ref(value);}catch(Exception e){throw fail("Profil","BRANCH_INVALID","renseigner une branche ou référence valide.");}}
    static String slug(String value)throws Failure{try{return JobPolicy.slug(value);}catch(Exception e){throw fail("CircleCI / profil","SLUG_INVALID","renseigner le slug exact figurant dans les paramètres CircleCI.");}}
    static String definition(String value)throws Failure{try{return JobPolicy.definition(value);}catch(Exception e){throw fail("CircleCI / profil","DEFINITION_INVALID","identifiant de définition invalide.");}}
    static JSONObject get(Transport t,String host,String path,String token,String stage)throws Failure{
        try{return new JSONObject(t.get(host,path,token));}catch(Exception e){throw classify(stage,e);}
    }
    static JSONArray array(JSONObject object,String key,String stage)throws Failure{try{return object.getJSONArray(key);}catch(Exception e){throw classify(stage,e);}}
    static void confirmRepo(Transport t,String repo,String token)throws Failure{
        JSONObject meta=get(t,"api.github.com","/repos/"+repo,token,"GitHub / accès dépôt");
        if(!repo.equalsIgnoreCase(meta.optString("full_name","")))throw fail("GitHub / accès dépôt","REPO_MISMATCH","identité du dépôt non confirmée.");
    }
    static final class Workflow {
        final String name,file,id,state;
        Workflow(String name,String file,String id,String state){this.name=name;this.file=file;this.id=id;this.state=state;}
        String label(){return name+" — "+file+" ("+state+")";}
    }
    static String safeName(String value,int limit){String s=value.replaceAll("[\\p{Cntrl}]", " ").replaceAll("(?i)(github_pat_|ghp_|gho_|ghu_|ghs_|ghr_)[A-Za-z0-9_]+","[masqué]");return s.substring(0,Math.min(s.length(),limit));}
    static Workflow fromWorkflow(JSONObject w)throws Failure{
        String path=w.optString("path",""),id=w.optString("id","");
        if(!path.startsWith(".github/workflows/")||!id.matches("[0-9]{1,20}"))throw fail("GitHub / workflow","WORKFLOW_RESPONSE","identité du workflow non confirmée.");
        String file=workflow(path.substring(".github/workflows/".length()));
        return new Workflow(safeName(w.optString("name",file),120),file,id,safeName(w.optString("state","unknown"),40));
    }
    static List<Workflow> githubWorkflows(Transport t,String r,String tok)throws Failure{
        String repo=repo(r),token=requireToken(tok,"GitHub Actions");confirmRepo(t,repo,token);
        JSONArray a=array(get(t,"api.github.com","/repos/"+repo+"/actions/workflows?per_page=100",token,"GitHub / liste workflows"),"workflows","GitHub / liste workflows");
        List<Workflow> out=new ArrayList<>();for(int i=0;i<Math.min(100,a.length());i++){JSONObject w=a.optJSONObject(i);if(w!=null){try{out.add(fromWorkflow(w));}catch(Failure ignored){}}}
        if(out.isEmpty())throw fail("GitHub / liste workflows","NO_WORKFLOW","aucun workflow identifiable retourné.");
        return out;
    }
    /** Cross-check workflow identity against files present in the selected Git ref, by GET only. */
    static List<Workflow> githubWorkflowsAtRef(Transport t,String r,String ref,String tok)throws Failure {
        String repo=repo(r), branch=branch(ref), token=requireToken(tok,"GitHub Actions");
        List<Workflow> candidates=githubWorkflows(t,repo,token);
        JSONArray directory;
        try {
            String path="/repos/"+repo+"/contents/.github/workflows?ref="+URLEncoder.encode(branch,"UTF-8");
            directory=new JSONArray(t.get("api.github.com",path,token));
        } catch(Exception e) { throw classify("GitHub / fichiers de la branche",e); }
        java.util.Set<String> files=new java.util.HashSet<>();
        for(int i=0;i<directory.length();i++){
            JSONObject row=directory.optJSONObject(i);
            if(row!=null&&"file".equals(row.optString("type"))){
                String file=row.optString("name","");
                if(row.optString("path","").equals(".github/workflows/"+file))files.add(file);
            }
        }
        List<Workflow> filtered=new ArrayList<>();
        for(Workflow w:candidates)if("active".equals(w.state)&&files.contains(w.file))filtered.add(w);
        if(filtered.isEmpty())throw fail("GitHub / fichiers de la branche","NO_ACTIVE_WORKFLOW_ON_REF","aucun workflow actif identifié dans cette branche.");
        return filtered;
    }
    static Workflow githubWorkflow(Transport t,String r,String wf,String token)throws Failure{
        String repo=repo(r),workflow=workflow(wf);requireToken(token,"GitHub Actions");confirmRepo(t,repo,token);
        Workflow w=fromWorkflow(get(t,"api.github.com","/repos/"+repo+"/actions/workflows/"+workflow,token,"GitHub / workflow"));
        if(!workflow.equals(w.file)&&!workflow.equals(w.id))throw fail("GitHub / workflow","WORKFLOW_MISMATCH","le workflow retourné ne correspond pas au profil.");
        return w;
    }
    static String githubStatus(Transport t,String r,String wf,String ref,String tok)throws Failure{
        String repo=repo(r),workflow=workflow(wf),token=requireToken(tok,"GitHub Actions");branch(ref);
        Workflow w=githubWorkflow(t,repo,workflow,token);
        JSONObject data=get(t,"api.github.com","/repos/"+repo+"/actions/workflows/"+w.id+"/runs?per_page=5",token,"GitHub / historiques");
        JSONArray runs=array(data,"workflow_runs","GitHub / historiques");
        return "GitHub Actions : jeton et accès validés · workflow "+w.file+" · état "+w.state+" · "+runs.length()+" exécution(s) lue(s)."+summarize(runs,"id","status","conclusion");
    }
    static String circleStatus(Transport t,String s,String ref,String tok)throws Failure{
        String target=slug(s),token=requireToken(tok,"CircleCI");branch(ref);
        JSONArray pipelines=array(get(t,"circleci.com","/api/v2/project/"+target+"/pipeline",token,"CircleCI / pipelines"),"items","CircleCI / pipelines");
        return "CircleCI : jeton et accès validés · "+pipelines.length()+" pipeline(s) lu(s)."+summarize(pipelines,"id","number","state");
    }
    // Output only short identifier/state-like fields, never arbitrary provider error content or branch names.
    private static String summarize(JSONArray a,String... fields){
        StringBuilder s=new StringBuilder();for(int i=0;i<Math.min(5,a.length());i++){JSONObject j=a.optJSONObject(i);if(j==null)continue;s.append('\n');for(String k:fields){String v=j.optString(k,"");if(v.matches("[A-Za-z0-9_.-]{1,80}")&&!v.equals("null"))s.append(k).append('=').append(v).append(' ');}}
        return s.toString();
    }
    private ProviderDiagnostics(){}
}
