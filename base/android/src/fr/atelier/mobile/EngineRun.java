package fr.atelier.mobile;

import java.io.*;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;

/** Drain both streams; only constant labels can reach the UI. */
final class EngineRun {
    volatile String stage="chargement",reason="";
    final int code;
    volatile int reportedWorkers=0,reportedHeapMiB=0;
    volatile boolean reportedParallel=false;
    volatile boolean candidateGradle=false,candidateJava=false,candidateJavac=false,candidateBootstrap=false,candidateHash=false,vehicleCodeCache=false,fastKotlinDone=false;
    private final java.util.Set<String> taskHits=java.util.concurrent.ConcurrentHashMap.newKeySet();
    int taskCacheHits(){return taskHits.size();}
    private volatile String cause="",lastTask="";
    private final java.util.function.Consumer<String> progress;
    private final java.util.function.BiConsumer<String,Long> timing;
    private volatile long lastChange;
    // Timings between fixed, trusted recipe markers; no arbitrary process text.
    private final long[] gradleMarks=new long[5];
    private int gradleMarkCount=0;
    private boolean gradleOrderInvalid=false;
    private long processStart;
    private void gradleMarker(String line){
        int index;
        switch(line.trim()){
            case "ATELIER_AGP_APPLY":index=0;break;
            case "ATELIER_AGP_READY":index=1;break;
            case "ATELIER_AGP_GRAPH":index=2;break;
            case "ATELIER_AGP_EXEC":index=3;break;
            default:return;
        }
        if(index!=gradleMarkCount){gradleOrderInvalid=true;return;}
        gradleMarks[gradleMarkCount++]=clock();
    }
    private void reportGradlePhases(long finished){
        if(timing==null||gradleOrderInvalid||gradleMarkCount!=4)return;
        gradleMarks[4]=finished;
        String[] names={"gradle_startup","gradle_plugin","gradle_config","gradle_graph","gradle_tasks"};
        long before=processStart;
        for(int i=0;i<names.length;i++){
            long elapsed=gradleMarks[i]-before;
            if(StageTiming.valid(names[i],elapsed))timing.accept(names[i],elapsed);
            before=gradleMarks[i];
        }
    }
    private final java.util.Set<String> seen=new java.util.HashSet<>();
    private void mark(String message){
        if(progress!=null && seen.add(message)){
            lastChange=clock();
            progress.accept(message);
        }
    }
    EngineRun(ProcessBuilder builder)throws Exception{this(builder,null);}
    EngineRun(ProcessBuilder builder,java.util.function.Consumer<String> report)throws Exception{
        this(builder,report,480000L);
    }
    EngineRun(ProcessBuilder builder,java.util.function.Consumer<String> report,long timeoutMs)throws Exception{
        this(builder,report,timeoutMs,timeoutMs);
    }
    EngineRun(ProcessBuilder builder,java.util.function.Consumer<String> report,long idleMs,long totalMs)throws Exception{
        this(builder,report,idleMs,totalMs,null);
    }
    EngineRun(ProcessBuilder builder,java.util.function.Consumer<String> report,long idleMs,long totalMs,java.util.function.BiConsumer<String,Long> timing)throws Exception{
        this(builder,report,idleMs,totalMs,timing,null);
    }
    EngineRun(ProcessBuilder builder,java.util.function.Consumer<String> report,long idleMs,long totalMs,java.util.function.BiConsumer<String,Long> timing,java.util.function.BooleanSupplier guard)throws Exception{
        progress=report;this.timing=timing;
        if(guard!=null&&!guard.getAsBoolean())throw new IOException("Moteur · AGP protection thermique/mémoire");
        lastChange=clock();processStart=lastChange;
        Process process=builder.redirectErrorStream(true).start();
        Thread drain=new Thread(()->{
            try(InputStream in=new BufferedInputStream(process.getInputStream())){
                byte[] line=new byte[2048];
                int n=0;
                for(int c;(c=in.read())!=-1;){
                    if(c==10||n==line.length){
                        classify(new String(line,0,n,StandardCharsets.UTF_8));n=0;
                    }
                    if(c!=10)line[n++]=(byte)c;
                }
                if(n>0)classify(new String(line,0,n,StandardCharsets.UTF_8));
            }catch(IOException ignored){}
        },"atelier-diagnostic");
        drain.setDaemon(true);drain.start();
        try{
            long begin=clock();
            while(!process.waitFor(1,TimeUnit.SECONDS)){
                if(guard!=null&&!guard.getAsBoolean())throw new IOException("Moteur · AGP protection thermique/mémoire");
                long now=clock();
                if(now-begin>=totalMs)throw new IOException("Moteur · délai dépassé");
                if(now-lastChange>=idleMs)throw new IOException("Moteur · délai dépassé sans nouvelle étape"+(candidateHash&&!lastTask.isEmpty()?" · "+lastTask:""));
            }
            drain.join(2000);long finished=clock();code=process.exitValue();
            if(code==0&&!drain.isAlive())reportGradlePhases(finished);
        }finally{
            if(process.isAlive()){process.destroyForcibly();if(!process.waitFor(5,TimeUnit.SECONDS))throw new IOException("Moteur · arrêt non confirmé");}
        }
    }
    private static long clock(){
        if("Dalvik".equals(System.getProperty("java.vm.name")))return android.os.SystemClock.elapsedRealtime();
        return System.nanoTime()/1000000L;
    }
    private final java.util.Set<String> candidateTransforms=new java.util.HashSet<>();
    private void classify(String line){
        gradleMarker(line);
        String clean=line.trim();
        if("ATELIER_CANDIDATE_HASH_OK".equals(clean)){candidateHash=true;mark("Candidat · empreintes natives vérifiées");return;}
        if(candidateHash&&clean.startsWith("Caching disabled for ExternalDependencyInstrumentingArtifactTransform:")&&candidateTransforms.size()<400&&candidateTransforms.add(clean)){mark("Candidat · transformations Gradle "+candidateTransforms.size());return;}
        if(candidateHash&&clean.startsWith("Resolved plugin [id: 'com.android.application'")){mark("Candidat · plugin Android résolu");return;}
        if(candidateHash&&clean.startsWith("Settings evaluated using settings file")){mark("Candidat · paramètres Gradle chargés");return;}
        if(candidateHash&&clean.startsWith("Resolve mutations for :")){String task=clean.substring("Resolve mutations for :".length()).split(" ",2)[0];if(task.matches("[A-Za-z][A-Za-z0-9]{0,62}")){lastTask=task;mark("Candidat · tâche "+task);}}

        if("ATELIER_FAST_KOTLIN_BEGIN".equals(clean)){mark("Candidat · petit témoin Kotlin en cours");return;}
        if("ATELIER_FAST_KOTLIN_DONE".equals(clean)){fastKotlinDone=true;mark("Candidat · témoin Kotlin exécuté");return;}
        if("ATELIER_CANDIDATE_ACTUAL_GRADLE=9.9.4".equals(clean)){candidateGradle=true;mark("Candidat · Gradle 9.9.4 confirmé");return;}
        if("ATELIER_CANDIDATE_ACTUAL_JAVA=17".equals(clean)){candidateJava=true;mark("Candidat · Java 17 confirmé");return;}
        if(clean.matches("javac 17\\.[0-9.]+")){candidateJavac=true;mark("Candidat · javac ARM64 confirmé");return;}
        if("ATELIER_CANDIDATE_BOOTSTRAP_OK".equals(clean)){candidateBootstrap=true;mark("Candidat · compilateur Java confirmé");return;}
        if(clean.startsWith("> Task :")){String[] parts=clean.split(" +");if(parts.length>=3&&parts[2].matches(":[A-Za-z][A-Za-z0-9]{0,62}"))lastTask=parts[2].substring(1);}
        if(clean.matches("ATELIER_HEAP_MIB=[0-9]{1,5}")){
            reportedHeapMiB=Integer.parseInt(clean.substring("ATELIER_HEAP_MIB=".length()));return;
        }
        if("ATELIER_PARALLEL=true".equals(clean)){reportedParallel=true;return;}
        if(line.startsWith("> Task :")&&line.trim().endsWith(" FROM-CACHE")){
            String[] fields=line.trim().split(" +");
            if(fields.length==4&&fields[2].startsWith(":")&&TaskCachePolicy.allowed(fields[2].substring(1)))
                taskHits.add(fields[2].substring(1));
        }
        if("ATELIER_WORKERS=1".equals(line.trim())||"ATELIER_WORKERS=2".equals(line.trim())||"ATELIER_WORKERS=4".equals(line.trim())){reportedWorkers=line.trim().charAt(line.trim().length()-1)-'0';mark("Gradle · workers confirmés : "+reportedWorkers);return;}
        if(clean.matches("ATELIER_DEX_CACHE_HIT=[0-9]{1,3}")){mark("Cache DEX commun · "+clean.substring("ATELIER_DEX_CACHE_HIT=".length())+" archives vérifiées réutilisées");return;}
        if("ATELIER_DEX_CACHE_MISS".equals(clean)){mark("Cache DEX commun · conversion nécessaire");return;}
        if("ATELIER_DEX_CACHE_SAVED".equals(clean)){mark("Cache DEX commun · dépendances conservées");return;}
        if("ATELIER_VEHICLE_CODE_CACHE_HIT".equals(clean)){vehicleCodeCache=true;mark("Candidat · classes identiques DEX réutilisé");return;}
        if("ATELIER_VEHICLE_CODE_CACHE_MISS".equals(clean)){mark("Candidat · classes différentes DEX normal");return;}
        if("ATELIER_BC_DEX_REUSED=4".equals(clean)){mark("Bouncy Castle · 4 archives DEX réutilisées");return;}
        if("ATELIER_MIRROR_CODE_CACHE_HIT".equals(clean)){mark("My Mirror · classes compilées identiques, DEX réutilisé");return;}
        if("ATELIER_MIRROR_CODE_CACHE_MISS".equals(clean)){mark("My Mirror · classes modifiées, conversion DEX normale");return;}
        if(StageTiming.marker(line,timing))return;
        if(progress!=null && line.startsWith("> Task :")){
            String task=line.trim().split(" +")[2];
            switch(task){
                case ":mergeReleaseNativeLibs":mark("Bibliothèques natives du projet");break;
                case ":checkReleaseDuplicateClasses":mark("Contrôle des classes en double");break;
                case ":checkReleaseAarMetadata":mark("Contrôle des bibliothèques Android");break;
                case ":preBuild":mark("Préparation du module");break;
                case ":preReleaseBuild":mark("Configuration Android Release");break;
                case ":mergeReleaseResources":mark("Fusion des ressources");break;
                case ":packageReleaseResources":mark("Préparation des ressources");break;
                case ":parseReleaseLocalResources":mark("Analyse des ressources");break;
                case ":processReleaseMainManifest":mark("Manifeste Android");break;
                case ":dexBuilderRelease":mark("Conversion DEX");break;
                case ":desugarReleaseFileDependencies":mark("Adaptation des dépendances");break;
                case ":processReleaseResources":mark("Ressources Android");break;
                case ":compileBabyKotlin":mark("Compilation Kotlin My Babyphone");break;
                case ":compileAtelierKotlin":mark("Compilation Kotlin");break;
                case ":mergeExtDexRelease":mark("Fusion DEX des dépendances");break;
                case ":mergeDexRelease":mark("Assemblage DEX");break;
                case ":packageRelease":mark("Assemblage APK Release");break;
            }
        }
        switch(line.trim()){
            case "ATELIER_BABY_LIBS":mark("Vérification des 78 bibliothèques");return;
            case "ATELIER_BABY_AARS":mark("Extraction des bibliothèques Android");return;
            case "ATELIER_BABY_KOTLIN":mark("Compilation des 104 fichiers Kotlin");return;
            case "ATELIER_BABY_CLASSES":mark("Classes Kotlin produites");return;
            case "ATELIER_JAVAC_BEGIN":mark("Compilation Java intégrée");return;
            case "ATELIER_JAVAC_DONE":mark("Classes Java produites");return;
            case "ATELIER_AGP_APPLY":mark("Chargement du plugin Android");return;
            case "ATELIER_AGP_READY":mark("Plugin chargé · préparation du SDK");return;
            case "ATELIER_AGP_GRAPH":mark("Préparation des tâches Release");return;
            case "ATELIER_AGP_EXEC":mark("Exécution des tâches Release");return;
            case "ATELIER_STAGE_VM":mark("Initialisation de la JVM");stage="JVM";return;
            case "ATELIER_STAGE_HOME":stage="JVM chemin JDK";return;
            case "ATELIER_STAGE_LOGICAL":stage="JVM chemin fourni";return;
            case "ATELIER_BAD_MODULES":reason="modules illisibles";return;
            case "ATELIER_STAGE_READY":stage="classes JVM";return;
            case "ATELIER_STAGE_MAIN":mark("Initialisation de Gradle");stage="Gradle";return;
            case "ATELIER_STAGE_KOTLIN":stage="Kotlin";return;
            case "ATELIER_STAGE_JAVA":stage="Java";return;
            case "ATELIER_STAGE_D8":stage="D8";return;
        }
        if(line.startsWith("ATELIER_CAUSE_")){
            switch(line.substring(14)){
                case "FileNotFoundException":
                case "AccessDeniedException":
                case "NoSuchFileException":
                case "ZipException":
                case "IllegalArgumentException":
                case "NullPointerException":
                case "UnsupportedOperationException":
                case "NoSuchMethodError":
                case "NoClassDefFoundError":
                case "OutOfMemoryError":
                case "IOException":
                case "ExecException":
                case "TransformException":
                case "ClassNotFoundException":
                case "InvalidUserDataException":
                case "MissingPropertyException":
                case "MissingMethodException":
                case "UnknownHostException":
                case "ProcessException":
                case "LinkageError":
                case "GradleException":
                case "IllegalStateException":
                case "ExceptionInInitializerError":
                    cause=line.substring(14);break;
            }
            return;
        }
        if(line.contains("ATELIER_BAD_LIBS"))reason="bibliothèques absentes";
        else if(line.contains("ATELIER_KOTLIN_FAILED"))reason="compilation Kotlin";
        else if(line.contains("Could not determine the dependencies"))reason="dépendances des tâches";
        else if(line.contains("Could not resolve all files"))reason="résolution des fichiers";
        else if(line.contains("JdkImageTransform")||line.contains("core-for-system-modules"))reason="image JDK";
        else if(line.contains("No space left"))reason="stockage plein";
        else if(line.contains("Failed to apply plugin"))reason="chargement du plugin";
        else if(line.contains("A problem occurred evaluating"))reason="configuration du module";
        else if(line.contains("cannot find symbol"))reason="symbole Java absent";
        else if(line.contains("does not exist") && line.contains("package "))reason="package Java absent";
        else if(line.contains("is defined multiple times"))reason="classe DEX en double";
        else if(reason.isEmpty()){
            if(line.contains("ATELIER_JAVAC_FAILED")||line.contains("ATELIER_MIRROR_JAVAC")||line.contains("ATELIER_SELF_JAVAC"))reason="compilation Java";
            else if(line.contains("Execution failed for task")){
                if(line.contains(":compileReleaseJavaWithJavac"))reason="javac AGP";
                else if(line.contains("Dex")||line.contains(":dex"))reason="conversion DEX";
                else if(line.contains(":compileAtelierKotlin"))reason="compilation intégrée";
                else if(line.contains(":packageRelease"))reason="assemblage APK";
            }
        }
        if(line.contains("Failed to run Gradle Worker Daemon")||line.contains("Gradle Worker Daemon 1' finished with non-zero exit value 19")){reason="processus Java secondaire";return;}
        if(line.contains("SIGSEGV")){reason="SIGSEGV";return;}
        if(line.contains("SIGILL")){reason="SIGILL";return;}
        if(line.contains("SIGBUS")){reason="SIGBUS";return;}
        if(line.contains("SIGABRT")){reason="SIGABRT";return;}
        if(line.contains("SIGSYS")){reason="SIGSYS";return;}
        if(line.contains("StackOverflowError")||line.contains("stack overflow")){reason="pile JVM";return;}
        if(line.contains("FORTIFY")||line.contains("Scudo ERROR")){reason="mémoire native";return;}
        if(line.contains("Internal Error")||line.contains("fatal error has been detected")){if(reason.isEmpty())reason="erreur JVM";return;}
        if(line.contains("Failed setting boot class path")){reason="chemin des modules";return;}
        if(line.contains("Unable to load java library")||line.contains("Unable to load zip library")){reason="bibliothèque JDK";return;}
        if(line.contains("java.base not found")||line.contains("lib/modules")||line.contains("libjimage"))reason="modules JDK";
        else if(line.contains("UnsatisfiedLinkError")||line.contains("dlopen failed")||line.contains("libjava.so"))reason="bibliothèque native";
        else if(line.contains("OutOfMemory")||line.contains("reserve enough space")||line.contains("allocate memory"))reason="mémoire";
        else if(line.contains("wildcard IP")||line.contains("SocketException")||line.contains("FileLockContentionHandler"))reason="réseau local";
        else if(line.contains("Permission denied")||line.contains("Operation not permitted"))reason="accès système";
        else if(line.contains("single-use Daemon")||line.contains("start the daemon"))reason="processus Gradle";
        else if(line.contains("NoClassDefFoundError")||line.contains("ClassNotFoundException"))reason="classe absente";
    }
    int markerCount(){return gradleMarkCount;}
    String lastTask(){return lastTask;}
    String label(){return stage+" "+code+(reason.isEmpty()?"":" · "+reason)+(cause.isEmpty()?"":" · "+cause);}
}
