package fr.atelier.mobile;
import org.json.*;
import java.util.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
/** Fixed regional hosts, official app-linked user inventory. Never returns raw local_key fields. */
final class TuyaApi {
 private final TuyaAccess cfg;private String token="";
 TuyaApi(TuyaAccess cfg){this.cfg=Objects.requireNonNull(cfg);}
 private Object request(String method,String path,JSONObject body,boolean auth)throws Exception{
  if(auth&&token.isEmpty())authenticate();
  byte[] bytes=body==null?new byte[0]:body.toString().getBytes(StandardCharsets.UTF_8);
  String time=Long.toString(System.currentTimeMillis()),nonce=UUID.randomUUID().toString();
  HttpsURLConnection cn=(HttpsURLConnection)new URL(TuyaSign.endpoint(cfg.region)+path).openConnection();
  cn.setInstanceFollowRedirects(false);cn.setConnectTimeout(6000);cn.setReadTimeout(6000);cn.setRequestMethod(method);
  cn.setRequestProperty("client_id",cfg.id);cn.setRequestProperty("t",time);cn.setRequestProperty("nonce",nonce);cn.setRequestProperty("sign_method","HMAC-SHA256");
  cn.setRequestProperty("sign",TuyaSign.sign(cfg.id,cfg.secret,auth?token:"",time,nonce,method,path,bytes));
  if(auth)cn.setRequestProperty("access_token",token);
  try{
   if(body!=null){cn.setDoOutput(true);cn.setRequestProperty("Content-Type","application/json");cn.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=cn.getOutputStream()){out.write(bytes);}}
   if(cn.getResponseCode()!=200)throw new IOException("Tuya HTTP "+cn.getResponseCode());
   ByteArrayOutputStream data=new ByteArrayOutputStream();
   try(InputStream in=cn.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(data.size()+n>1000000)throw new IOException("Réponse trop grande");data.write(b,0,n);}}
   JSONObject res=new JSONObject(data.toString("UTF-8"));if(!res.optBoolean("success",false))throw new IOException("Tuya code "+res.optInt("code",-1));
   return res.get("result");
  }finally{cn.disconnect();}
 }
 private void authenticate()throws Exception{
  JSONObject r=(JSONObject)request("GET","/v1.0/token?grant_type=1",null,false);token=r.getString("access_token");if(token.isEmpty())throw new SecurityException();
 }
 private static String deviceId(String id){if(id==null||!id.matches("[A-Za-z0-9_-]{1,128}"))throw new IllegalArgumentException();return id;}
 static final class Row {
  final String id,name,category;final boolean online;final JSONArray status;
  Row(JSONObject j)throws JSONException{id=deviceId(j.getString("id"));name=j.optString("name","Appareil Tuya");category=j.optString("category","");online=j.optBoolean("online");status=j.optJSONArray("status");}
 }
 List<Row> inventory()throws Exception{
  Map<String,Row> rows=new LinkedHashMap<>();
  for(int p=1;p<=20;p++){
   JSONArray a=(JSONArray)request("GET","/v1.0/users/"+cfg.uid+"/devices?page_no="+p+"&page_size=50",null,true);
   int added=0;for(int i=0;i<a.length();i++){Row row=new Row(a.getJSONObject(i));if(rows.putIfAbsent(row.id,row)==null)added++;}
   if(a.length()<50)return new ArrayList<>(rows.values());
   if(added==0)throw new IOException("Pagination Tuya répétée");
  }
  throw new IOException("Inventaire Tuya supérieur à la limite");
 }
 JSONObject specification(String id)throws Exception{return(JSONObject)request("GET","/v1.0/devices/"+deviceId(id)+"/specifications",null,true);}
 JSONArray state(String id)throws Exception{return(JSONArray)request("GET","/v1.0/devices/"+deviceId(id)+"/status",null,true);}
 // Writes must be preceded by fresh inventory, category, specification and local grant validation.
 boolean command(String id,String code,Object value)throws Exception{
  if(!Set.of("switch_led","switch","switch_1","bright_value","bright_value_v2","temp_set").contains(code))throw new SecurityException();
  JSONObject body=new JSONObject().put("commands",new JSONArray().put(new JSONObject().put("code",code).put("value",value)));
  return Boolean.TRUE.equals(request("POST","/v1.0/devices/"+deviceId(id)+"/commands",body,true));
 }
}
