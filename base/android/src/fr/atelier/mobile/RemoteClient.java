package fr.atelier.mobile;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
final class RemoteClient {
    static final class HttpFailure extends IOException {
        final int status; final boolean rateLimited;
        HttpFailure(int status,boolean limited){super("HTTP "+status+" — vérifier droits, configuration et quota. Aucun basculement automatique.");this.status=status;this.rateLimited=limited;}
    }
    static final class ResponseTooLarge extends IOException {ResponseTooLarge(){super("Réponse trop volumineuse");}}

    static String call(String host,String path,String token,String method,JSONObject body)throws Exception{
        if(!host.equals("api.github.com")&&!host.equals("circleci.com"))throw new IllegalArgumentException("Serveur non autorisé");
        if(token.isEmpty())throw new IllegalArgumentException("Renseigne ton jeton dans l'application (jamais dans le chat)");
        if(token.contains("\n")||token.contains("\r"))throw new IllegalArgumentException("Jeton invalide");
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://"+host+path).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestMethod(method);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","Android-Atelier-Mobile/0.3.7");
        if(host.equals("api.github.com")){c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}else c.setRequestProperty("Circle-Token",token);
        try{
            if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
            int code=c.getResponseCode();if(code<200||code>=300)throw new HttpFailure(code,"0".equals(c.getHeaderField("X-RateLimit-Remaining"))||c.getHeaderField("Retry-After")!=null);
            if(code==204)return "{}";
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new ResponseTooLarge();out.write(b,0,n);}return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    private RemoteClient(){}
}
