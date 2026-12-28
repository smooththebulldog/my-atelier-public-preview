package fr.atelier.mobile;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.regex.*;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
/** Bounded durations, per ticket, measured using monotonic clocks in the active process. */
final class StageTiming {
    static final long MAX=24L*60*60*1000;
    static final String[] PHASES={"key","modules","source","backup_source","local_modules","engine_prepare","gradle","gradle_startup","gradle_plugin","gradle_config","gradle_graph","gradle_tasks","kotlin","java","compile","alignment","signature","verify_apk","publish_apk","backup_apk"};
    static final String[] ATTEMPT={"engine_prepare","gradle","gradle_startup","gradle_plugin","gradle_config","gradle_graph","gradle_tasks","kotlin","java","compile","alignment","signature","verify_apk","publish_apk","backup_apk"};
    private static final Pattern MARKER=Pattern.compile("ATELIER_TIME_(KOTLIN|JAVA)_MS=([0-9]{1,8})");
    private static final Pattern ID=Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    static long now(){return System.nanoTime();}
    static long elapsed(long start){return Math.max(0,(System.nanoTime()-start)/1000000L);}
    static boolean valid(String phase,long ms){return Arrays.asList(PHASES).contains(phase)&&ms>=0&&ms<=MAX;}
    static String key(String ticket,String phase){if(!ID.matcher(ticket).matches()||!Arrays.asList(PHASES).contains(phase))throw new IllegalArgumentException();return "timing_ms:"+ticket+":"+phase;}
    static JSONObject snapshot(String id,Map<String,?> p)throws JSONException{
        JSONObject out=new JSONObject();
        for(String phase:PHASES){Object v=p.get(key(id,phase));if(v instanceof Long&&valid(phase,(Long)v))out.put(phase,v);}
        return out;
    }
    static boolean marker(String line,BiConsumer<String,Long> emit){
        if(emit==null)return false;
        Matcher m=MARKER.matcher(line.trim());if(!m.matches())return false;
        String phase=m.group(1).toLowerCase(Locale.ROOT);long ms=Long.parseLong(m.group(2));
        if(!valid(phase,ms))return false;emit.accept(phase,ms);return true;
    }
    // Persist the immutable receipt BEFORE upload. A dropped connection must not
    // regenerate a different SHA just because the next phase took a different time.
    static byte[] freezeReceipt(Path dir,byte[] base,JSONObject times,int attempt,boolean legacyReserved)throws Exception{
        Path complete=dir.resolve("timed-receipt.json");
        JSONObject expected=new JSONObject(new String(base,StandardCharsets.UTF_8));
        if(Files.exists(complete)){
            if(!Files.isRegularFile(complete,LinkOption.NOFOLLOW_LINKS)||Files.size(complete)>16384)throw new IOException("Reçu local invalide");
            byte[] data=Files.readAllBytes(complete);JSONObject saved=new JSONObject(new String(data,StandardCharsets.UTF_8));
            Iterator<String> keys=expected.keys();while(keys.hasNext()){String k=keys.next();if(!Objects.equals(expected.get(k),saved.opt(k)))throw new IOException("Reçu local différent");}
            return data;
        }
        // Pre-0.5.3 work can already have an uploaded legacy receipt. Preserve its bytes.
        if(legacyReserved)return base;
        byte[] receipt=expected.put("timings_ms",times).put("timing_attempt",attempt).toString().getBytes(StandardCharsets.UTF_8);
        Files.write(dir.resolve("timed-receipt.tmp"),receipt,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
        ReleaseCheckpoint.commit(dir,"timed-receipt.tmp","timed-receipt.json");return receipt;
    }
    private StageTiming(){}
}
