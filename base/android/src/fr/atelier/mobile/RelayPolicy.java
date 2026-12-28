package fr.atelier.mobile;
import java.time.Instant;
import java.util.UUID;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import org.json.JSONObject;
final class RelayPolicy {
 static final String MAILBOX="REDACTED_REFERENCE_0002", REPO_ID="REDACTED_REFERENCE_0081", ISSUE_ID="REDACTED_REFERENCE_0082", OWNER="example-owner", PREFIX="AAM-CMD/1\n";
 static final long OWNER_ID=0L, MAX_AGE=20*60_000L;
 static final int ISSUE=0;
 static final Set<String> ACTIONS=new HashSet<>(Arrays.asList("diagnostic","status","github_status","github_dispatch","circle_status","circle_dispatch","route_status"));
 static final class Command {final String id,action,device,project;final long comment;final boolean quota;Command(String i,String a,String d,long c,boolean q,String p){id=i;action=a;device=d;comment=c;quota=q;project=p;}}
 static void requireMailbox(JSONObject repo,JSONObject issue,JSONObject me)throws Exception{
    if(!REPO_ID.equals(repo.optString("id"))||!MAILBOX.equalsIgnoreCase(repo.optString("full_name"))||!repo.optBoolean("private",false)||repo.optBoolean("archived",false)||repo.getJSONObject("owner").getLong("id")!=OWNER_ID)throw new SecurityException("Dépôt privé de relais non confirmé");
    if(!ISSUE_ID.equals(issue.optString("id"))||issue.optInt("number")!=ISSUE||!"open".equals(issue.optString("state"))||issue.has("pull_request"))throw new SecurityException("Canal de relais inaccessible ou fermé");
    if(me.getLong("id")!=OWNER_ID||!OWNER.equalsIgnoreCase(me.optString("login")))throw new SecurityException("Compte GitHub non autorisé");
 }
 static Command parse(JSONObject comment,String device,long enabledSince,long now)throws Exception{
   String body=comment.optString("body","");if(!body.startsWith(PREFIX))return null;
   if(body.length()>2500)throw new IllegalArgumentException("Commande trop longue");
   JSONObject user=comment.getJSONObject("user");if(user.getLong("id")!=OWNER_ID||!OWNER.equalsIgnoreCase(user.optString("login"))||!"User".equals(user.optString("type","User")))throw new SecurityException("Auteur non autorisé");
   if(comment.has("author_association")&&!"OWNER".equals(comment.optString("author_association")))throw new SecurityException("Auteur non propriétaire");
   String created=comment.getString("created_at"),updated=comment.getString("updated_at");if(!created.equals(updated))throw new SecurityException("Commande éditée — refus");
   long stamp=Instant.parse(created).toEpochMilli();if(stamp<enabledSince-1000||stamp>now+90_000||now-stamp>MAX_AGE)throw new SecurityException("Commande périmée ou antérieure à l’activation");
   JSONObject j=new JSONObject(body.substring(PREFIX.length()));Set<String> keys=new HashSet<>(Arrays.asList("id","device","action","expires","quota_confirmed","project"));for(Iterator<String> it=j.keys();it.hasNext();)if(!keys.contains(it.next()))throw new SecurityException("Paramètre interdit");
   String id=j.getString("id"),target=j.getString("device"),action=j.getString("action");if(!UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("ID invalide");if(!target.equals(device))return null;if(!ACTIONS.contains(action))throw new SecurityException("Action interdite");
   long expiry=Instant.parse(j.getString("expires")).toEpochMilli();if(expiry<now||expiry<stamp||expiry-stamp>MAX_AGE)throw new SecurityException("Expiration invalide");boolean q=Boolean.TRUE.equals(j.opt("quota_confirmed"));
   if(action.endsWith("_dispatch")&&!q)throw new SecurityException("Quota inclus non confirmé");
   String project=j.optString("project","");if(action.startsWith("github_")||action.startsWith("circle_")||"route_status".equals(action)){if(!ProjectCatalog.contains(project)&&!ProfileDirectory.validCustomId(project))throw new SecurityException("Projet non autorisé");}else if(!project.isEmpty())throw new SecurityException("Projet inattendu");
   long cid=comment.getLong("id");if(cid<=0)throw new IllegalArgumentException("Commentaire invalide");return new Command(id,action,target,cid,q,project);
 }
 private RelayPolicy(){}
}
