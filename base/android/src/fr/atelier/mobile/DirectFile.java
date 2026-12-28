package fr.atelier.mobile;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import javax.net.ssl.HttpsURLConnection;
import java.util.regex.Pattern;

/** Device-authenticated, expiring HTTPS file offer. No redirects, no secrets in errors. */
final class DirectFile {
    final String sha,url,bearer;final int size;final long expires;
    DirectFile(String sha,String url,String bearer,long size,long expires){this.expires=expires;
        if(sha==null||!sha.matches("[a-f0-9]{64}")||bearer==null||!bearer.matches("[a-f0-9]{64}")||size<1||size>48L*1024*1024)throw new IllegalArgumentException();
        URI uri;try{uri=URI.create(url);}catch(Exception e){throw new IllegalArgumentException();}
        String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||host==null||host.length()>253||!host.matches("(?i)[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:[.][a-z0-9](?:[a-z0-9-]*[a-z0-9])?)*[.][a-z]{2,63}")||
           host.toLowerCase(java.util.Locale.ROOT).endsWith(".local")||uri.getRawUserInfo()!=null||uri.getPort()!=-1&&uri.getPort()!=443||uri.getRawQuery()!=null||uri.getRawFragment()!=null||
           !("/atelier/"+sha).equals(uri.getRawPath()))throw new IllegalArgumentException();
        this.sha=sha;this.url=url;this.bearer=bearer;this.size=(int)size;
    }
    static boolean rangeValid(int status,String range,long contentLength,int start,int n,int total){
        return status==206&&n>0&&start>=0&&start<=total-n&&contentLength==n&&("bytes "+start+"-"+(start+n-1)+"/"+total).equals(range);
    }
    byte[] range(int start,int n)throws Exception{
        if(start<0||n<1||n>DurableTransfer.CHUNK||start>size-n)throw new IllegalArgumentException();
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(30000);
        c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("Accept-Encoding","identity");
        c.setRequestProperty("Range","bytes="+start+"-"+(start+n-1));
        try{
            if(!rangeValid(c.getResponseCode(),c.getHeaderField("Content-Range"),c.getContentLengthLong(),start,n,size))throw new IOException("Réponse HTTPS non conforme");
            try(InputStream in=c.getInputStream()){
                byte[] result=new byte[n];int pos=0;
                while(pos<n){int got=in.read(result,pos,n-pos);if(got<0)throw new EOFException("Plage incomplète");pos+=got;}
                if(in.read()!=-1)throw new IOException("Plage trop longue");
                return result;
            }
        }finally{c.disconnect();}
    }
    void checkTime(long now)throws IOException {
        if(now>=expires)throw new IOException("Offre expirée");
    }
    static String failure(Exception e){
        if(e instanceof InterruptedException)return "interrupted";
        if(e instanceof UnknownHostException)return "dns";
        if(e instanceof javax.net.ssl.SSLException)return "tls";
        if(e instanceof SocketTimeoutException)return "timeout";
        if(e instanceof ConnectException)return "connect";
        if(e instanceof EOFException)return "truncated";
        return "transfer_or_integrity";
    }
    private static String network(android.content.Context c){
        try{
            android.net.ConnectivityManager cm=c.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());
            if(n==null)return "offline";
            if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return "vpn";
            if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))return "wifi";
            if(n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR))return "cellular";
        }catch(RuntimeException ignored){}
        return "unknown";
    }
    byte[] read(android.content.Context c,Path dest,TransferMetrics metric,String kind)throws Exception{
        Files.createDirectories(dest.getParent());metric.total(size);
        String initial=network(c),result="failed";
        long startTime=System.nanoTime();
        long[] stats={0,0,-1};
        try{
            checkTime(System.currentTimeMillis()/1000);
            byte[] data=DurableTransfer.read(dest,size,sha,(start,n)->{
                checkTime(System.currentTimeMillis()/1000);
                long began=System.nanoTime();
                byte[] part=range(start,n);
                long elapsed=System.nanoTime()-began;
                if(stats[2]<0)stats[2]=elapsed;
                stats[0]+=part.length;
                stats[1]+=elapsed;
                metric.record(part.length,elapsed);
                checkTime(System.currentTimeMillis()/1000);
                return part;
            });
            checkTime(System.currentTimeMillis()/1000);
            result=stats[0]==0?"cache_verified":"sha256_verified";
            return data;
        }catch(Exception e){
            result=System.currentTimeMillis()/1000>=expires?"expired":failure(e);
            throw e;
        }finally{
            try{
                org.json.JSONObject report=new org.json.JSONObject()
                    .put("kind",kind).put("result",result).put("at",System.currentTimeMillis())
                    .put("network_start",initial).put("network_end",network(c))
                    .put("elapsed_ms",(System.nanoTime()-startTime)/1000000)
                    .put("first_range_ms",stats[2]<0?-1:stats[2]/1000000)
                    .put("received_bytes",stats[0]).put("expected_bytes",size)
                    .put("bytes_per_second",stats[1]>0?stats[0]*1000000000L/stats[1]:0);
                c.getSharedPreferences("direct_metrics_v1",0).edit().putString("last",report.toString()).apply();
            }catch(Exception ignored){}
        }
    }
}
