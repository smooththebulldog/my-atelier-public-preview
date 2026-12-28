package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import org.json.*;
/** Per-project preference, qualified source gating and successful compile-time feedback. */
final class EngineSelector {
 static final String[] PROJECTS={"babyphone-0944","mirror","opel","meteo","chrome-tv","chatgpt-tv","atelier","my-call-protect"};
 static final class Decision {final String mode,engine,reason;final boolean eligible;final long oldMs,newMs;Decision(String m,String e,String r,boolean q,long o,long n){mode=m;engine=e;reason=r;eligible=q;oldMs=o;newMs=n;}}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("engine_selector_154",Context.MODE_PRIVATE);}
 private static String key(Context c,String project){String account=c.getSharedPreferences("native_settings_v2",0).getString("verified_google","");try{return DriveMailbox.sha256(account.getBytes(StandardCharsets.UTF_8))+":"+project;}catch(Exception e){throw new IllegalStateException("Identité locale indisponible",e); }}
 static String mode(Context c,String project){String m=prefs(c).getString(key(c,project)+":mode",EngineSelectorPolicy.AUTO);return EngineSelectorPolicy.mode(m)?m:EngineSelectorPolicy.AUTO;}
 static void setMode(Context c,String project,String mode){if(!DriveProjectCatalog.ready(project)||!EngineSelectorPolicy.mode(mode))throw new IllegalArgumentException();SharedPreferences.Editor e=prefs(c).edit().putString(key(c,project)+":mode",mode);if(EngineSelectorPolicy.NEW.equals(mode))e.remove(key(c,project)+":blocked");e.apply();}
 // Verified historical compile times from 153 status, fixed-source release tickets.
 private static long legacySeed(String p){switch(p){case "auto":return 1242514;case "meteo":return 1226837;case "chrome-tv":return 268699;case "chatgpt-tv":return 270957;default:return 0;}}
 private static long measured(Context c,String project,String sha,String engine){String base=key(c,project)+":"+engine;SharedPreferences p=prefs(c);return sha!=null&&!sha.isEmpty()&&sha.equals(p.getString(base+":source",""))?p.getLong(base+":ms",0):0;}
 static Decision choose(Context c,String project,String sha){String mode=mode(c,project),pinned=CandidatePilot.productionSource(project);boolean exact=sha!=null&&!sha.isEmpty()&&sha.equals(pinned),full=exact&&CandidatePilot.productionQualified(c,project,sha),ready=full&&CandidatePilot.productionReady(c),blocked=sha!=null&&!sha.isEmpty()&&sha.equals(prefs(c).getString(key(c,project)+":blocked",""));
  long old=measured(c,project,sha,EngineSelectorPolicy.OLD);boolean seeded=old<=0;if(seeded&&exact)old=legacySeed(project);long next=measured(c,project,sha,EngineSelectorPolicy.NEW);boolean estimated=next<=0;if(estimated&&full)next=CandidatePilot.productionEstimate(c,project);
  String selected=EngineSelectorPolicy.choose(mode,full,ready,blocked,old,next);String reason;
  if(!full)reason=("babyphone-0944".equals(project)||"atelier".equals(project))?"Qualification rapide seulement ; compilation intégrale historique":"Sources ou qualification complète non confirmées";
  else if(!ready)reason="Cache candidat indisponible ; moteur historique";else if(blocked)reason="Dernier essai candidat interrompu ; moteur historique";else if(EngineSelectorPolicy.OLD.equals(mode))reason="Choix manuel du moteur historique";else if(EngineSelectorPolicy.NEW.equals(mode))reason="Choix manuel du candidat qualifié";else if(EngineSelectorPolicy.NEW.equals(selected))reason=estimated||seeded?"Candidat qualifié · estimation historique":"Candidat qualifié · marge mesurée";else if(!EngineSelectorPolicy.measured(old)||!EngineSelectorPolicy.measured(next))reason="Comparaison insuffisante ; moteur historique";else reason="Marge de 10 % non atteinte";
  return new Decision(mode,selected,reason,full&&ready,old,next);
 }
 static Decision preview(Context c,String project){return choose(c,project,SourceReferences.supported(project)?SourceReferences.sha(project):CandidatePilot.productionSource(project));}
 static void record(Context c,String project,String sha,String engine,long elapsed){if(sha==null||!sha.matches("[0-9a-f]{64}")||!EngineSelectorPolicy.measured(elapsed)||!EngineSelectorPolicy.mode(engine)||EngineSelectorPolicy.AUTO.equals(engine))return;String base=key(c,project)+":"+engine;SharedPreferences.Editor e=prefs(c).edit().putString(base+":source",sha).putLong(base+":ms",elapsed).putString(key(c,project)+":last",engine);if(EngineSelectorPolicy.NEW.equals(engine))e.remove(key(c,project)+":blocked");e.apply();}
 static void block(Context c,String project,String sha){if(sha!=null&&sha.matches("[0-9a-f]{64}"))prefs(c).edit().putString(key(c,project)+":blocked",sha).apply();}
 static JSONObject snapshot(Context c)throws JSONException{JSONObject result=new JSONObject();for(String p:PROJECTS){Decision d=preview(c,p);result.put(p,new JSONObject().put("mode",d.mode).put("engine",d.engine).put("reason",d.reason).put("candidate_available",d.eligible).put("legacy_ms",d.oldMs).put("candidate_ms",d.newMs));}return result;}
 private EngineSelector(){}
}
