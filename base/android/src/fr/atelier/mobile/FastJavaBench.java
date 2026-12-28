package fr.atelier.mobile;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Isolated, fixed Java/Kotlin/DEX witness; never builds or signs a user project. */
final class FastJavaBench {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("java_bench_v1",0);}
    static String label(Context c){return prefs(c).getString("summary","Aucun essai Java accéléré.");}
    static JSONObject status(Context c)throws Exception{
        SharedPreferences p=prefs(c);
        return new JSONObject().put("state",p.getString("state","non_teste"))
            .put("started_at",p.getLong("started_at",0)).put("finished_at",p.getLong("finished_at",0))
            .put("c1_ms",p.getLong("c1_ms",0)).put("interpreted_ms",p.getLong("interpreted_ms",0))
            .put("error",p.getString("error",""));
    }
    static String compare(Context context)throws Exception{
        Context c=context.getApplicationContext();
        Future<String> f=DrivePullJob.runBench(()->{
            String state=prefs(c).getString("state","non_teste");
            if(state.equals("compare")||state.equals("c1_en_cours")||state.equals("interprete_en_cours"))return label(c);
            return run(c);
        });
        try{return f.get();}
        catch(InterruptedException stopped){f.cancel(true);Thread.currentThread().interrupt();throw stopped;}
        catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;throw new IOException("Banc Java interrompu");}
    }
    /** First-use test authorized by the explicit choice to install this experiment; only in the visible active service, never in a background JobScheduler task. */
    static void automatic(Context c){
        if(!BabyTransferService.activeRunning(c)||!prefs(c).getString("state","non_teste").equals("non_teste"))return;
        try(DriveQueue q=new DriveQueue(c)){if(!q.pendingTargets().isEmpty())return;}
        catch(Exception unavailable){return;}
        SharedPreferences p=prefs(c);
        if(!p.edit().putString("state","programme").putString("summary","Banc Java programmé").commit())return;
        try{run(c);}
        catch(Exception failed){p.edit().putString("state","non_valide").putString("error","Préparation du banc indisponible")
            .putLong("finished_at",System.currentTimeMillis()/1000).putString("summary","Banc non validé, moteur stable conservé").commit();}
    }
    private static String run(Context c)throws Exception{
        try(DriveQueue q=new DriveQueue(c)){if(!q.pendingTargets().isEmpty())throw new IOException("Termine la compilation distante avant le banc Java.");}
        if(AgpTrial.active())throw new IOException("Un essai local est déjà actif.");
        File pack=ToolPacks.JAVA.file(ToolStore.dir(c));
        if(!ToolPacks.JAVA.valid(pack))throw new IOException("Module Java incomplet ; installe les modules avant le banc.");
        Path dir=Files.createTempDirectory(c.getCacheDir().toPath(),"java-bench-");
        Path nativeDir=Paths.get(c.getApplicationInfo().nativeLibraryDir);
        SharedPreferences p=prefs(c);
        p.edit().clear().putString("state","c1_en_cours").putString("summary","Test Java C1 en cours")
            .putLong("started_at",System.currentTimeMillis()/1000).commit();
        try{
            long start=SystemClock.elapsedRealtime();
            try(InputStream asset=ToolStore.open(c,ToolPacks.JAVA)){
                String proof=EmbeddedGradle.testFast(asset,nativeDir,dir);
                if(!proof.startsWith("Gradle C1 expérimental"))throw new IOException("Moteur · preuve C1 absente");
            }
            long fast=SystemClock.elapsedRealtime()-start;
            p.edit().putString("state","interprete_en_cours").putLong("c1_ms",fast)
                .putString("summary","C1 réussi ; comparaison interprétée en cours").commit();
            start=SystemClock.elapsedRealtime();
            try(InputStream asset=ToolStore.open(c,ToolPacks.JAVA)){
                String proof=EmbeddedGradle.test(asset,nativeDir,dir);
                if(!proof.startsWith("Gradle en mode interprété"))throw new IOException("Moteur · mesure interprétée non comparable");
            }
            long base=SystemClock.elapsedRealtime()-start;
            String result=String.format(java.util.Locale.FRANCE,"Banc Java/Kotlin réussi · C1 %.1f s · interprété %.1f s · facteur %.2f. Aucun changement du moteur Release.",fast/1000.,base/1000.,(double)base/Math.max(1,fast));
            p.edit().putString("state","compare").putLong("interpreted_ms",base).putLong("finished_at",System.currentTimeMillis()/1000).putString("summary",result).commit();
            return result;
        }catch(Exception e){
            String reason=e.getMessage();
            if(reason==null||!reason.matches("Moteur · [A-Za-z0-9éèôâêà ·-]{1,160}"))reason="Essai interrompu ou non comparable";
            String result="Java expérimental non validé · "+reason+" · moteur stable conservé";
            p.edit().putString("state","non_valide").putString("error",reason).putLong("finished_at",System.currentTimeMillis()/1000).putString("summary",result).commit();
            return result;
        }finally{try{Files.deleteIfExists(dir);}catch(IOException ignored){}}
    }
}
