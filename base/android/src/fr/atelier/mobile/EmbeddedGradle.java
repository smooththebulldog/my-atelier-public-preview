package fr.atelier.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.*;

/** Only APK-owned Gradle scripts. Project classes are never loaded by the external build task. */
final class EmbeddedGradle {
    static void unpack(InputStream asset, Path root) throws IOException {
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(asset))){
            long remaining=400L*1024*1024;
            byte[] buf=new byte[65536];
            int count=0;
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                Path dest=root.resolve(e.getName()).normalize();
                if(!dest.startsWith(root)||++count>1000||e.isDirectory())
                    throw new IOException("Archive moteur refusée");
                Files.createDirectories(dest.getParent());
                try(OutputStream out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){
                    int n;
                    while((n=zip.read(buf))!=-1){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        if((remaining-=n)<0)throw new IOException("Moteur trop volumineux");
                        out.write(buf,0,n);
                    }
                }
            }
        }
    }

    static String test(InputStream asset,Path nativeDir,Path parent)throws Exception{
        return run(asset,nativeDir,parent,null);
    }

    static String testFast(InputStream asset,Path nativeDir,Path parent)throws Exception{
        return build(asset,nativeDir,parent,null,null,true);
    }
    // Package-private test seam for the Linux harness only.
    static String run(InputStream asset,Path nativeDir,Path parent,Path hostJdk)throws Exception{
        return build(asset,nativeDir,parent,hostJdk,null);
    }

    static String build(InputStream asset,Path nativeDir,Path parent,Path hostJdk,OfflineProject source)throws Exception{
        return build(asset,nativeDir,parent,hostJdk,source,false);
    }
    private static boolean cached(Path archive,String hash,Path parent,Path root,OfflineProject source,String label)throws IOException{
        if(archive==null||root.toFile().getUsableSpace()<3_200_000_000L)return false;
        long start=System.nanoTime();
        try{
            boolean hit=ModuleCache.materialize(archive,hash,parent.resolve("module-cache-v1"),root);
            if(source.progress!=null)source.progress.accept(label+" · "+(hit?"cache vérifié":"cache préparé")+" · "+((System.nanoTime()-start)/1000000L)+" ms");
            return true;
        }catch(InterruptedIOException|ModuleCache.UnsafeFallback stop){throw stop;}
        catch(IOException cacheFailed){
            if(!ModuleCache.hash(archive).equals(hash))throw new IOException("Empreinte du module incorrecte",cacheFailed);
            if(source.progress!=null)source.progress.accept(label+" · extraction sûre de secours");
            return false;
        }
    }
    private static String build(InputStream asset,Path nativeDir,Path parent,Path hostJdk,OfflineProject source,boolean fast)throws Exception{
        if(fast&&source!=null)throw new IllegalArgumentException("Java expérimental réservé au témoin");
        long preparing=StageTiming.now();
        Path root=Files.createTempDirectory(parent.toRealPath(),"gradle-");
        GradleHomeCache.Lease gradleHome=null;
        VerifiedTasks verified=null;
        try{
            if(root.toFile().getUsableSpace()<700L*1024*1024)throw new IOException("Espace insuffisant");
            if(source==null||hostJdk!=null||!cached(source.engineArchive,ToolPacks.JAVA.hash,parent,root,source,"Java et Gradle"))unpack(asset,root);
            BuildToolPolicy.verify(root,BuildToolPolicy.CORE);
            if(source!=null){
                source.prepare(root);
                if(source.agp&&!source.babyTrial)Libraries.resolve(root,AtelierRecipe.selected(source.project)&&source.selfDependencyCache!=null?source.selfDependencyCache:parent.resolve("maven-v1"),AtelierRecipe.selected(source.project)?url->{throw new IOException("Atelier · bibliothèque locale manquante");}:Libraries::fetch,source.progress);
            }
            boolean trial=source!=null&&source.agp&&!source.babyTrial&&"agptest".equals(source.project);
            int workers=trial&&hostJdk==null&&source.workers==2?2:1;
            Path launcher=nativeDir.resolve(fast?"libatelier_fast.so":"libatelier_vm.so");
            if(workers==2)launcher=nativeDir.resolve("libatelier_vm2.so");
            Path home=hostJdk==null?root.resolve("jdk"):hostJdk;
            if(hostJdk==null){
                for(String rel:Files.readAllLines(root.resolve("links.txt"),StandardCharsets.UTF_8)){
                    if(!rel.matches("lib/(server/)?lib[a-z_]+\\.so"))throw new IOException("Bibliothèque invalide");
                    Path link=home.resolve(rel);
                    Files.createDirectories(link.getParent());
                    Files.createSymbolicLink(link,nativeDir.resolve(link.getFileName()));
                }
                Files.createDirectories(home.resolve("bin"));
                Files.createSymbolicLink(home.resolve("bin/java"),launcher);
            }
            ProcessBuilder pb=new ProcessBuilder(launcher.toString()).directory(root.toFile());
            Map<String,String> env=pb.environment();
            env.clear();
            env.put("JAVA_HOME",home.toString());
            env.put("TMPDIR",Files.createDirectory(root.resolve("tmp")).toString());
            env.put("HOME",root.toString());
            env.put("GRADLE_USER_HOME",root.resolve("cache").toString());
            env.put("LD_LIBRARY_PATH",nativeDir.toString());
            env.put("LANG","C.UTF-8");
            boolean plugin=source!=null&&source.agp;
            if(plugin&&source.babyTrial&&hostJdk==null)env.put("GRADLE_USER_HOME",Files.createDirectories(parent.resolve("baby-gradle-813-v1")).toAbsolutePath().toString());
            if(plugin&&!source.babyTrial&&!AutoRecipe.selected(source.project)&&!MirrorRecipe.selected(source.project)&&hostJdk==null){
                gradleHome=GradleHomeCache.acquire(parent,source.project,ToolPacks.JAVA.hash+ToolPacks.AGP.hash+ToolPacks.SDK.hash,root.resolve("build.gradle"),root.toFile().getUsableSpace());
                if(gradleHome!=null)env.put("GRADLE_USER_HOME",gradleHome.home.toString());
                if(source.progress!=null)source.progress.accept(gradleHome==null?"Cache Gradle du projet indisponible · mode temporaire":gradleHome.reused?"Cache Gradle du projet réutilisé":"Cache Gradle du projet initialisé");
            }
            boolean taskCache=source!=null&&source.taskCacheAllowed&&plugin&&hostJdk==null&&
                    (source.babyTrial||AutoRecipe.selected(source.project)||MirrorRecipe.selected(source.project)||
                     TaskCachePolicy.enabled(source.project,true,false,gradleHome!=null));
            if(plugin){
                if(root.toFile().getUsableSpace()<1100L*1024*1024)throw new IOException("Espace AGP insuffisant");
                if(source.progress!=null)source.progress.accept("Extraction du plugin Android");
                Files.delete(root.resolve("settings.gradle"));
                if(hostJdk!=null||!cached(source.pluginArchive,ToolPacks.AGP.hash,parent,root,source,"Plugin Android"))unpack(source.plugin,root);
                BuildToolPolicy.verify(root,BuildToolPolicy.AGP);
                Path sdk=root.resolve("sdk"),tools=sdk.resolve("build-tools/36.0.0");
                // AGP checks this SDK path even for a universal APK. Split selection is deliberately unavailable.
                Files.write(tools.resolve("split-select"),Arrays.asList("Atelier: split delivery unsupported"),StandardCharsets.UTF_8);
                Files.createSymbolicLink(sdk.resolve("platforms/android-36/android.jar"),root.resolve("platform.jar"));
                for(String name:new String[]{"aapt","aapt2","aidl","dexdump","zipalign"}){
                    String bin=name.equals("aapt")?"aapt2":name;
                    Files.createSymbolicLink(tools.resolve(name),nativeDir.resolve("lib"+bin+".so"));
                }
                Files.write(root.resolve("local.properties"),Arrays.asList("sdk.dir="+sdk),StandardCharsets.UTF_8);
                Files.write(root.resolve("gradle.properties"),Arrays.asList("android.aapt2FromMavenOverride="+tools.resolve("aapt2"),
                        "android.useAndroidX=true","android.builder.sdkDownload=false","org.gradle.workers.max="+workers,"org.gradle.parallel=true","org.gradle.jvmargs=-Xmx2048m -Xss2m -Xint -XX:-UseContainerSupport -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData -XX:ErrorFile=/dev/null -XX:-CreateCoredumpOnCrash","org.gradle.caching=false"),StandardCharsets.UTF_8);
                env.put("JAVA_TOOL_OPTIONS","-Djdk.lang.Process.launchMechanism=FORK");
            }
            if(!plugin)Files.write(root.resolve("gradle.properties"),Arrays.asList("org.gradle.parallel=true","org.gradle.jvmargs=-Xmx2048m -Xss2m -Xint -XX:-UseContainerSupport -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -XX:-UsePerfData -XX:ErrorFile=/dev/null -XX:-CreateCoredumpOnCrash"),StandardCharsets.UTF_8);
            BuildToolPolicy.lockRepositories(root.resolve("settings.gradle"),source!=null&&MeteoRecipe.selected(source.project));
            if(plugin&&source.dexCacheScript!=null&&source.dexCacheDir!=null){
                Files.createDirectories(source.dexCacheDir);
                try(InputStream dexScript=source.dexCacheScript){Files.copy(dexScript,root.resolve("atelier-dex-cache.gradle"));}
                Files.write(root.resolve("build.gradle"),"\napply from: 'atelier-dex-cache.gradle'\n".getBytes(StandardCharsets.UTF_8),StandardOpenOption.APPEND);
                env.put("ATELIER_DEX_CACHE",source.dexCacheDir.toAbsolutePath().toString());
                env.put("ATELIER_DEX_TOOLCHAIN",DexSeed.toolchain(ToolPacks.JAVA.hash,ToolPacks.AGP.hash,ToolPacks.SDK.hash));
                if(source.dexSeedPath!=null)env.put("ATELIER_DEX_SEED",source.dexSeedPath.toAbsolutePath().toString());
            }
            if(source!=null)Files.write(root.resolve("build.gradle"),HeapPolicy.script().getBytes(StandardCharsets.UTF_8),StandardOpenOption.APPEND);
            if(taskCache){
                verified=VerifiedTasks.start(source.taskBase,root,source.project,"8.13/"+ToolPacks.JAVA.hash+ToolPacks.AGP.hash+ToolPacks.SDK.hash,env,source.progress);
                taskCache=verified!=null;
                if(taskCache)VerifiedTasks.configure(root);
                if(source.progress!=null)source.progress.accept(taskCache?"8.13 · cache sélectif SHA-256":"8.13 · sans cache de tâches");
            }
            if(trial){
                Files.write(root.resolve("build.gradle"),("\nprintln 'ATELIER_WORKERS='+gradle.startParameter.maxWorkerCount\n").getBytes(StandardCharsets.UTF_8),StandardOpenOption.APPEND);
                if(source.progress!=null)source.progress.accept(workers==4?"Essai Gradle · quatre workers":workers==2?"Essai Gradle · deux workers":"Gradle · un worker (mode stable)");
            }
            if(plugin&&source.progress!=null)source.progress.accept("Moteur vérifié · Gradle 8.13 · Kotlin 2.0.21");
            if(plugin&&source.progress!=null)source.progress.accept("Démarrage Gradle");
            if(source!=null)source.timed("engine_prepare",preparing);
            long gradleStart=StageTiming.now();
            EngineRun gradle=plugin?new EngineRun(pb,source.progress,20*60000L,60*60000L,source.timing,hostJdk==null?source.workerGuard:null):
                source!=null?new EngineRun(pb,source.progress,480000L,480000L,source.timing,hostJdk==null?source.workerGuard:null):new EngineRun(pb);
            if(source!=null)source.timed("gradle",gradleStart);
            if(plugin){
                if(gradle.code!=0){
                    if(AtelierRecipe.selected(source.project))throw new MirrorDiagnostic(gradle,true);
                    if(MirrorRecipe.selected(source.project))throw new MirrorDiagnostic(gradle);
                    throw new IOException("Moteur · AGP "+gradle.label());
                }
                if(hostJdk==null&&(!HeapPolicy.validHeap(gradle.reportedHeapMiB)||!gradle.reportedParallel))throw new IOException("Moteur · AGP configuration mémoire/parallèle incorrecte");
                source.heapMaxMiB=gradle.reportedHeapMiB;source.parallelEnabled=gradle.reportedParallel;
                if(source.progress!=null&&hostJdk==null)source.progress.accept("JVM 2 Go et parallèle vérifiés");
                if(trial&&gradle.reportedWorkers!=workers)throw new IOException("Moteur · AGP nombre de workers incorrect");
                {source.actualWorkers=workers;source.taskCacheEnabled=taskCache;source.taskCacheHits=taskCache?gradle.taskCacheHits():0;
                    if(source.progress!=null&&taskCache)source.progress.accept("Cache des tâches Gradle · "+source.taskCacheHits+" réutilisées");}
                Path apk=root.resolve("build/outputs/apk/release/atelier-probe-release-unsigned.apk");
                if(!Files.isRegularFile(apk)||Files.size(apk)>(source.babyTrial?64:48)*1024*1024)throw new IOException("APK AGP absent");
                try(ZipFile file=new ZipFile(apk.toFile())){
                    if(source.babyTrial && (file.getEntry("lib/arm64-v8a/libjingle_peerconnection_so.so")==null ||
                            file.getEntry("lib/armeabi-v7a/libjingle_peerconnection_so.so")==null))
                        throw new IOException("Moteur · WebRTC absent");
                    for(String name:new String[]{"AndroidManifest.xml","resources.arsc","classes.dex"})
                        if(file.getEntry(name)==null||file.getEntry(name).getSize()<=0)throw new IOException("APK AGP incomplet");
                }
                Files.copy(apk,source.output);
                if(verified!=null)verified.commit();
                if(gradleHome!=null)gradleHome.success();
                return "Android Gradle Plugin 8.13.2 · Release";
            }
            String mode=fast?"Gradle C1 expérimental":"Gradle en mode interprété";
            if(source!=null&&gradle.code==0){
                if(hostJdk==null&&(!HeapPolicy.validHeap(gradle.reportedHeapMiB)||!gradle.reportedParallel))throw new IOException("Moteur · configuration mémoire/parallèle incorrecte");
                source.heapMaxMiB=gradle.reportedHeapMiB;source.parallelEnabled=gradle.reportedParallel;
            }
            if(gradle.code!=0){
                if(fast)throw new IOException("Moteur · C1 "+gradle.label());
                // No retry after any task output. A failed initialization may use
                // the fixed offline compiler path in the same private workspace.
                if(!"Gradle".equals(gradle.stage)||Files.exists(root.resolve("classes"))||
                        Files.exists(root.resolve("out"))||Thread.currentThread().isInterrupted())
                    throw new IOException("Moteur · "+gradle.label());
                env.put("ATELIER_DIRECT","1");
                EngineRun direct=new EngineRun(pb);
                if(direct.code!=0)throw new IOException("Moteur · "+gradle.label()+" · secours "+direct.label());
                mode="Compilateurs directs après échec "+gradle.label();
            }
            Path dex=root.resolve("out/classes.dex");
            if(source!=null){
                if(Files.exists(root.resolve("out/classes2.dex"))||Files.size(dex)>8*1024*1024)throw new IOException();
                Path result=root.resolve("unsigned.apk");
                EmbeddedResourceBuild.assemble(nativeDir.resolve("libaapt2.so"),root.resolve("platform.jar"),
                    root.resolve("AndroidManifest.xml"),root.resolve("res"),dex,root,result);
                Files.copy(result,source.output);
                return mode;
            }
            if(!Files.isRegularFile(dex)||Files.size(dex)>1024*1024)throw new IOException("DEX absent ou invalide");
            String data=new String(Files.readAllBytes(dex),StandardCharsets.ISO_8859_1);
            for(String type:new String[]{"Check","Proof"})
                if(!data.contains("Lfr/atelier/probe/"+type+";"))throw new IOException("Classe absente du DEX");
            Path values=Files.createDirectories(root.resolve("res/values"));
            Files.write(values.resolve("strings.xml"),"<resources><string name=\"probe\">Atelier</string></resources>".getBytes(StandardCharsets.UTF_8));
            Path mf=root.resolve("AndroidManifest.xml");
            Files.write(mf,"<manifest package=\"fr.atelier.probe\"><application/></manifest>".getBytes(StandardCharsets.UTF_8));
            Path apk=root.resolve("probe.apk");
            EmbeddedResourceBuild.assemble(nativeDir.resolve("libaapt2.so"),null,mf,root.resolve("res"),dex,root,apk);
            try(ZipFile file=new ZipFile(apk.toFile())){
                ZipEntry entry=file.getEntry("classes.dex");
                if(entry==null||entry.getSize()!=Files.size(dex)||file.getEntry("resources.arsc")==null||
                   file.getEntry("AndroidManifest.xml")==null)throw new IOException("APK incomplet");
                byte[] copy=new byte[(int)entry.getSize()];
                try(DataInputStream in=new DataInputStream(file.getInputStream(entry))){
                    in.readFully(copy);
                    if(in.read()!=-1||!Arrays.equals(copy,Files.readAllBytes(dex)))throw new IOException("DEX différent");
                }
            }
            return mode+" · Projet témoin compilé avec Kotlin et Java. DEX Release relu dans l’APK non signé. Aucun envoi.";
        }finally{
            if(verified!=null)verified.close();
            if(gradleHome!=null)gradleHome.close();
            try(Stream<Path> files=Files.walk(root)){
                for(Path f:files.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(f);
            }
        }
    }
}
