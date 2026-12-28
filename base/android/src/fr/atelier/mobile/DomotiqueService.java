package fr.atelier.mobile;
import android.content.Context;
import org.json.*;
import java.util.*;
import java.math.BigDecimal;
/** Private inventory and per-capability dispatch. Only strict typed controls are accepted. */
final class DomotiqueService {
 static final Set<String> LIGHT=Set.of("dj","dd","fwd","dc","fsd","xdd");
 static final Set<String> SWITCH=Set.of("cz","kg","pc");
 static final Set<String> THERMOSTAT=Set.of("wk","wkf");
 static JSONArray tuyaRows(TuyaApi api)throws Exception{return tuyaRows(api,false);}
 static JSONArray tuyaRows(TuyaApi api,boolean localTemperatures)throws Exception{
  JSONArray arr=new JSONArray();
  for(TuyaApi.Row r:api.inventory()){
   JSONArray caps=new JSONArray();
   if(LIGHT.contains(r.category)||SWITCH.contains(r.category)||THERMOSTAT.contains(r.category))caps.put("state");
   Set<String> codes=new HashSet<>();if(r.status!=null)for(int j=0;j<r.status.length();j++)codes.add(r.status.getJSONObject(j).optString("code"));
   if(LIGHT.contains(r.category)&&codes.contains("switch_led")||SWITCH.contains(r.category)&&(codes.contains("switch")||codes.contains("switch_1")))caps.put("on").put("off");
   if(LIGHT.contains(r.category)&&(codes.contains("bright_value")||codes.contains("bright_value_v2")))caps.put("brightness");
   if(THERMOSTAT.contains(r.category)){caps.put("temperature");if(codes.contains("temp_set"))caps.put("temperature-set");} // Setpoint control waits for confirmed unit and advertised range.
   JSONObject row=new JSONObject().put("provider","tuya").put("id",r.id).put("name",r.name).put("room","").put("online",r.online).put("caps",caps);
   if(localTemperatures&&THERMOSTAT.contains(r.category)){
    String reading=null;
    if(r.online&&codes.contains("temp_current"))try{
     Object actual=null;int count=0;for(int k=0;k<r.status.length();k++){JSONObject x=r.status.optJSONObject(k);if(x!=null&&"temp_current".equals(x.optString("code"))){actual=x.opt("value");count++;}}
     if(count==1&&actual instanceof Number){
      JSONObject spec=api.specification(r.id);JSONArray definitions=spec.optJSONArray("status");JSONObject limits=null;
      if(definitions!=null)for(int k=0;k<definitions.length();k++){JSONObject d=definitions.optJSONObject(k);if(d!=null&&"temp_current".equals(d.optString("code"))&&"Integer".equalsIgnoreCase(d.optString("type"))){if(limits!=null){limits=null;break;}limits=new JSONObject(d.getString("values"));}}
      if(limits!=null)reading=DomotiqueTemperature.reading(actual,limits.optString("unit"),limits.getInt("scale"),limits.getInt("min"),limits.getInt("max"));
     }
    }catch(Exception ignored){}
    row.put("temperature_label",reading!=null?reading:r.online?"— °C":"hors ligne");
   }
   arr.put(row);
  }
  return arr;
 }
 static synchronized JSONObject scan(Context c)throws Exception{return scan(c,false);}
 static synchronized JSONObject scan(Context c,boolean localTemperatures)throws Exception{
  JSONObject info=new JSONObject();JSONArray all=new JSONArray();
  try{JSONArray google=DomotiqueHome.inventory(c);copy(all,google);info.put("google","connected");}catch(Exception|LinkageError e){
   String last=HomeTrace.read(c,"scan");String stage=last.endsWith("_pending")?last.replace("_pending",""):"client";
   String reason=e instanceof kotlinx.coroutines.TimeoutCancellationException?"timeout":HomeTrace.error(e);
   HomeTrace.set(c,"scan",stage+"_"+reason);
   info.put("google",e instanceof SecurityException?"authorization_required":"not_confirmed");
  }
  try{TuyaAccess cfg=TuyaAccess.load(c);if(cfg==null)info.put("tuya","authorization_required");else{JSONArray tuya=tuyaRows(new TuyaApi(cfg),localTemperatures);copy(all,tuya);info.put("tuya","connected");}}catch(Exception e){info.put("tuya","not_confirmed");}
  HomeTrace.set(c,"tuya",info.getString("tuya"));
  if(localTemperatures)info.put("temperature_read_at_ms",System.currentTimeMillis());
  return info.put("devices",all);
 }
 private static void copy(JSONArray dst,JSONArray src)throws JSONException{for(int i=0;i<src.length();i++)dst.put(src.getJSONObject(i));}
 static Map<String,String> pairs(Context c){
  Map<String,String> map=new HashMap<>();JSONObject j=DomotiqueGrant.object(c,"pairs");Iterator<String> it=j.keys();while(it.hasNext()){String k=it.next();map.put(k,j.optString(k));}return map;
 }
 static Map<String,String> automaticBindings(Context c,List<DomotiqueCatalog.Device> devices)throws JSONException{
  Map<String,String> manual=pairs(c),known=new LinkedHashMap<>(manual);
  Set<String> used=new HashSet<>(manual.values());JSONObject saved=DomotiqueGrant.object(c,"automatic_pairs");
  for(Iterator<String> it=saved.keys();it.hasNext();){String g=it.next(),t=saved.optString(g);if(!known.containsKey(g)&&!used.contains(t)&&!t.isBlank()){known.put(g,t);used.add(t);}}
  Map<String,String> detected=DomotiqueCatalog.inferPairs(devices,known);
  JSONObject next=new JSONObject();for(var p:detected.entrySet())if(!manual.containsKey(p.getKey()))next.put(p.getKey(),p.getValue());
  if(!next.toString().equals(saved.toString()))DomotiqueGrant.prefs(c).edit().putString("automatic_pairs",next.toString()).apply();
  return detected;
 }
 static JSONArray catalogue(Context c,JSONArray raw,boolean remote)throws JSONException{
  List<DomotiqueCatalog.Device> devices=new ArrayList<>();Map<String,JSONObject> by=new HashMap<>();
  for(int i=0;i<raw.length();i++){JSONObject j=raw.getJSONObject(i);var d=new DomotiqueCatalog.Device(j.getString("provider"),j.getString("id"),j.getString("name"),DomotiqueGrant.caps(j.optJSONArray("caps")));devices.add(d);by.put(d.key(),j);}
  JSONArray out=new JSONArray();JSONObject providerIndex=new JSONObject();
  for(var entry:DomotiqueCatalog.combine(devices,automaticBindings(c,devices))){
   JSONArray members=new JSONArray();Set<String> union=new TreeSet<>();
   for(var d:entry.members){
    JSONObject j=by.get(d.key());union.addAll(d.caps);
    JSONObject item=new JSONObject().put("tv",j.optBoolean("tv")).put("provider",d.provider).put("target",DomotiqueGrant.alias(d.provider,d.id)).put("name",d.name).put("room",j.optString("room","")).put("caps",new JSONArray(d.caps));
    if(!remote)item.put("id",d.id);
    if(!remote&&j.has("temperature_label"))item.put("temperature_label",j.getString("temperature_label"));
    members.put(item);
   }
   JSONObject f=members.getJSONObject(0);
   providerIndex.put(f.getString("target"),f.getString("provider"));
   String room=f.optString("room");
   if(room.isBlank()&&members.length()>1)room=members.getJSONObject(1).optString("room");
   out.put(new JSONObject().put("target",f.getString("target")).put("name",f.getString("name")).put("room",room).put("providers",members).put("caps",new JSONArray(union)));
  }
  DomotiqueGrant.prefs(c).edit().putString("provider_index",providerIndex.toString()).apply();
  return out;
 }
 static JSONObject command(Context c,String target,String op,int value)throws Exception{return command(c,target,op,value,System.currentTimeMillis()/1000L+120);}
 static JSONObject command(Context c,String target,String op,int value,long expires)throws Exception{
  JSONObject out=new JSONObject().put("target",target).put("operation",op);
  if(!DomotiqueGrant.inventoryRemote(c)||System.currentTimeMillis()/1000L>=expires)return out.put("state","requires_local_grant");
  if(op.equals("list")){
   JSONObject scan=scan(c);return out.put("state","observed").put("diagnostic",HomeTrace.snapshot(c)).put("google",scan.getString("google")).put("tuya",scan.getString("tuya")).put("devices",catalogue(c,scan.getJSONArray("devices"),true));
  }
  // Optimized native Tuya path: full provider inventory remains fresh, but do not query Google Home.
  // The target is a hash of the provider identity, not a name or a caller-provided identifier.
  String step="tuya_inventory";JSONArray tuya=new JSONArray();TuyaApi api=null;String knownProvider=DomotiqueGrant.object(c,"provider_index").optString(target);
  try{
   TuyaAccess cfg=TuyaAccess.load(c);
   if(cfg!=null&&!"google".equals(knownProvider)){
    api=new TuyaApi(cfg);tuya=tuyaRows(api);JSONObject device=null;
    for(int i=0;i<tuya.length();i++){JSONObject row=tuya.getJSONObject(i);if(target.equals(DomotiqueGrant.alias("tuya",row.getString("id")))){if(device!=null)return out.put("state","ambiguous");device=row;}}
    if(device!=null){
     String id=device.getString("id");if(!DomotiqueGrant.caps(device.optJSONArray("caps")).contains(op))return out.put("state","unsupported");
     if(!op.equals("state")&&!DomotiqueGrant.allowed(c,"tuya",id,op))return out.put("state","unsupported_or_not_granted");
     return tuyaCommand(c,api,out,id,op,value,expires);
    }
   }
  }catch(Exception e){return out.put("state","not_confirmed").put("stage",step).put("reason",safeReason(e));}
  if("tuya".equals(knownProvider))return out.put("state","tuya_unavailable_or_not_found");
  // A Google alias is resolved only against a fresh Google inventory and the duplicate policy.
  try{
   JSONArray all=DomotiqueHome.inventory(c);copy(all,tuya);JSONArray cat=catalogue(c,all,false);JSONObject row=null;
   for(int i=0;i<cat.length();i++){JSONObject q=cat.getJSONObject(i);if(target.equals(q.optString("target"))){if(row!=null)return out.put("state","ambiguous");row=q;}}
   if(row==null)return out.put("state","not_found");JSONObject d=row.getJSONArray("providers").getJSONObject(0);
   String id=d.getString("id");
   if(!"google".equals(d.getString("provider"))||!DomotiqueGrant.caps(d.optJSONArray("caps")).contains(op)||(!op.equals("state")&&!DomotiqueGrant.allowed(c,"google",id,op)))return out.put("state","unsupported_or_not_granted");
   return DomotiqueHome.execute(c,id,op,value,expires).put("target",target);
  }catch(Exception|LinkageError e){return out.put("state","not_confirmed").put("stage","google_control").put("reason",safeReason(e));}
 }
 static JSONObject voiceCommand(Context c,VoiceHomePolicy.Command cmd,java.util.function.BooleanSupplier active)throws JSONException{
  JSONObject out=new JSONObject().put("operation",cmd.op);
  long expires=System.currentTimeMillis()/1000L+30;
  if(!active.getAsBoolean()||!DomotiqueGrant.inventoryRemote(c))return out.put("state","requires_local_grant");
  try{
   if("tuya".equals(cmd.provider)&&Set.of("on","off").contains(cmd.op)){
    TuyaAccess cfg=TuyaAccess.load(c);if(cfg==null)return out.put("state","authorization_required");
    TuyaApi api=new TuyaApi(cfg);String id=null;
    for(TuyaApi.Row r:api.inventory()){
     if(!VoiceHomePolicy.sameName(r.name,cmd.target))continue;
     // A same-name device of another category is also ambiguous. Never operate a plug.
     if(id!=null||!LIGHT.contains(r.category))return out.put("state","ambiguous");
     id=r.id;
    }
    if(id==null||!active.getAsBoolean()||!DomotiqueGrant.allowed(c,"tuya",id,cmd.op))return out.put("state","unsupported_or_not_granted");
    return tuyaCommand(c,api,out,id,cmd.op,0,expires,true,active);
   }
   if("google".equals(cmd.provider)){
    JSONArray rows=DomotiqueHome.inventory(c);JSONObject found=null;
    for(int i=0;i<rows.length();i++){
     JSONObject row=rows.getJSONObject(i);
     if(!VoiceHomePolicy.sameName(row.optString("name"),cmd.target))continue;
     if(found!=null||!row.optBoolean("tv"))return out.put("state","ambiguous");
     found=row;
    }
    if(found==null||!active.getAsBoolean())return out.put("state","not_found");
    String id=found.getString("id");
    if(!DomotiqueGrant.caps(found.optJSONArray("caps")).contains(cmd.op)||!DomotiqueGrant.allowed(c,"google",id,cmd.op))return out.put("state","unsupported_or_not_granted");
    return DomotiqueHome.execute(c,id,cmd.op,0,expires);
   }
  }catch(Exception|LinkageError failure){return out.put("state","not_confirmed");}
  return out.put("state","unsupported");
 }
 private static String safeReason(Throwable e){
  if(e instanceof java.net.SocketTimeoutException)return "timeout";
  if(e instanceof java.io.IOException){String m=e.getMessage();if(m!=null&&m.matches("Tuya (?:HTTP|code) -?[0-9]{1,6}"))return m.toLowerCase(Locale.ROOT).replace(' ','_');return "network_or_io";}
  if(e instanceof JSONException)return "invalid_response";
  if(e instanceof SecurityException)return "security_denied";
  return HomeTrace.error(e);
 }
 private static JSONObject tuyaCommand(Context c,TuyaApi api,JSONObject out,String id,String op,int value,long expires)throws JSONException{return tuyaCommand(c,api,out,id,op,value,expires,false,()->true);}
 private static JSONObject tuyaCommand(Context c,TuyaApi api,JSONObject out,String id,String op,int value,long expires,boolean lightOnly,java.util.function.BooleanSupplier active)throws JSONException{
  String step="tuya_validate";
  try{
   if(op.equals("state")){
    step="tuya_state";JSONArray status=api.state(id),safe=new JSONArray();for(int k=0;k<status.length();k++){JSONObject x=status.getJSONObject(k);String code=x.optString("code");Object val=x.opt("value");if(Set.of("switch_led","switch","switch_1","bright_value","bright_value_v2","temp_current","temp_set","humidity_value").contains(code)&&(val instanceof Number||val instanceof Boolean))safe.put(new JSONObject().put("code",code).put("value",val));}
    return out.put("state","observed").put("provider","tuya").put("status",safe);
   }
   step="tuya_specification";JSONObject spec=api.specification(id);String category=spec.optString("category");if(lightOnly&&!LIGHT.contains(category))return out.put("state","unsupported");JSONArray funcs=spec.optJSONArray("functions");if(funcs==null)return out.put("state","unsupported");
   String code=null;Object setting=null;
   for(int k=0;k<funcs.length();k++){
    JSONObject f=funcs.getJSONObject(k);String x=f.optString("code"),type=f.optString("type");
    if((op.equals("on")||op.equals("off"))&&type.equalsIgnoreCase("Boolean")&&(LIGHT.contains(category)&&x.equals("switch_led")||SWITCH.contains(category)&&Set.of("switch","switch_1").contains(x))){if(code!=null)return out.put("state","ambiguous_function");code=x;setting=op.equals("on");}
    if(op.equals("brightness")&&LIGHT.contains(category)&&value>=0&&value<=100&&type.equalsIgnoreCase("Integer")&&Set.of("bright_value","bright_value_v2").contains(x)){
     JSONObject limits=new JSONObject(f.getString("values"));int min=limits.getInt("min"),max=limits.getInt("max"),increment=limits.optInt("step",1);
     if(min<0||max<min||max>10000||increment<1||increment>max-min+1||code!=null)return out.put("state","unknown_range");
     code=x;setting=min+Math.min((max-min)/increment,Math.round((max-min)*(value/100.0f)/increment))*increment;
    }
    if(op.equals("temperature-set")&&THERMOSTAT.contains(category)&&type.equalsIgnoreCase("Integer")&&x.equals("temp_set")){JSONObject limits=new JSONObject(f.getString("values"));if(code!=null)return out.put("state","ambiguous_function");code=x;setting=DomotiqueTemperature.target(value,limits.getString("unit"),limits.getInt("scale"),limits.getInt("min"),limits.getInt("max"),limits.getInt("step"));}
   }
   if(code==null||!active.getAsBoolean()||System.currentTimeMillis()/1000L>=expires||!DomotiqueGrant.allowed(c,"tuya",id,op))return out.put("state","refused");
   step="tuya_dispatch";boolean accepted=api.command(id,code,setting);
   out.put("provider","tuya").put("state",accepted?"tuya_accepted":"refused").put("observed_effect",false);
   if(accepted&&(op.equals("on")||op.equals("off"))){
    try{JSONArray states=api.state(id);for(int k=0;k<states.length();k++){JSONObject x=states.optJSONObject(k);if(x!=null&&code.equals(x.optString("code"))&&x.opt("value") instanceof Boolean){boolean actual=(Boolean)x.opt("value");out.put("observed_effect",actual==(Boolean)setting).put("on",actual);break;}}}
    catch(Exception ignored){out.put("readback","not_confirmed");}
   }
   return out;
  }catch(Exception e){return out.put("provider","tuya").put("state","not_confirmed").put("stage",step).put("reason",safeReason(e));}
 }
}
