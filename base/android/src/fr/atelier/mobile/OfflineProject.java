package fr.atelier.mobile;

import java.io.*;
import java.util.zip.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

final class OfflineProject {
    boolean agp;
    boolean babyTrial;
    OpelRecipe.Assets opelTrialAssets,opelReleaseAssets;
    java.security.cert.Certificate selfCertificate;long selfInstalled;InputStream selfLock;Path selfDependencyCache;
    int localVersion;
    int workers=1,actualWorkers=0;
    boolean taskCacheEnabled=false;int taskCacheHits=0;
    boolean taskCacheAllowed=true,parallelEnabled=false;int heapMaxMiB=0;
    java.util.function.BooleanSupplier workerGuard;
    static final String BABY_HASH="a0c12c61aaed61e686f8509af97bc57de284ed67ab60365463897a42f5af943e";
    static void verifyBaby(byte[] data)throws IOException{
        try{
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(data);
            if(!BABY_HASH.equals(String.format(java.util.Locale.ROOT,"%064x",new java.math.BigInteger(1,hash))))
                throw new IOException("Moteur · archive My Babyphone incorrecte");
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    java.util.function.Consumer<String> progress;
    java.util.function.BiConsumer<String,Long> timing;
    void timed(String phase,long start){if(timing!=null)timing.accept(phase,StageTiming.elapsed(start));}
    InputStream plugin,recipe,dexCacheScript;
    Path taskBase;
    Path dexCacheDir,dexSeedPath;
    MirrorRecipe.Assets mirrorAssets;
    Path engineArchive,pluginArchive;
    final byte[] zip;
    final InputStream script,platform;
    final String project;
    final long version;
    final Path output;
    OfflineProject(String project,long version,byte[] zip,InputStream script,InputStream platform,Path output){
        if(!project.matches("[a-z][a-z0-9-]{0,62}")||version<1||version>2100000000L)throw new IllegalArgumentException();
        this.project=project;this.version=version;this.zip=zip;this.script=script;this.platform=platform;this.output=output;
    }
    static String pkg(String project){return "fr.atelier.labs.p_"+project.replace('-','_');}
    static boolean extract(Path root,byte[] bytes)throws IOException{
        Boolean module=null;
        int budget=4*1024*1024,count=0;
        try(ZipInputStream input=new ZipInputStream(new ByteArrayInputStream(bytes))){
            byte[] buf=new byte[16384];
            for(ZipEntry e;(e=input.getNextEntry())!=null;){
                String name=e.getName();
                if(++count>300||name.length()>200)throw new IOException();
                if(e.isDirectory()&&name.matches("app/(src/(main/([A-Za-z0-9_-]+/)*)?)?"))continue;
                boolean lock=name.equals("app/atelier.lock");
                boolean modern=lock||name.startsWith("app/src/main/");
                if(module!=null&&module!=modern)throw new IOException("Formats incompatibles");
                module=modern;
                if(lock)name="atelier.lock";
                else if(modern){
                    name=name.substring(13);
                    if(name.startsWith("java/")||name.startsWith("kotlin/"))name="src/"+name.substring(name.indexOf('/')+1);
                    else if(!name.startsWith("res/"))throw new IOException("Fichier de module refusé");
                }
                if(e.isDirectory()&&name.matches("(src|res)/([A-Za-z0-9_-]+/)*"))continue;
                if(!lock&&!name.matches("src/([A-Za-z0-9_]+/)*[A-Za-z0-9_]+[.](java|kt)|res/(values|layout|drawable)/[a-z0-9_]+[.](xml|png)"))
                    throw new IOException("Entrée de projet refusée");
                Path path=root.resolve(name);
                Files.createDirectories(path.getParent());
                try(OutputStream out=Files.newOutputStream(path,StandardOpenOption.CREATE_NEW)){
                    for(int n;(n=input.read(buf))!=-1;){
                        if((budget-=n)<0)throw new IOException();
                        out.write(buf,0,n);
                    }
                }
            }
        }
        if(!Files.isDirectory(root.resolve("src")))throw new IOException();
        return Boolean.TRUE.equals(module);
    }
    void prepare(Path root)throws IOException{
        if(AtelierRecipe.selected(project)){
            if(selfCertificate==null||selfLock==null||recipe==null)throw new IOException("Recette Atelier indisponible");
            agp=true;
            try{Path local=Files.createDirectory(root.resolve("selfsrc"));AtelierRecipe.extract(zip,local,selfCertificate,selfInstalled,version);}
            catch(IOException e){throw e;}catch(Exception invalid){throw new IOException("Sources Atelier refusées",invalid);}
            try(InputStream lock=selfLock){Files.copy(lock,root.resolve("atelier.lock"));}
            Files.copy(platform,root.resolve("platform.jar"));Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+AtelierRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));
            if(progress!=null)progress.accept("Atelier · sources signées et contrôlées");return;
        }
        if(opelReleaseAssets!=null){
            if(!OpelRecipe.selected(project)||version<=OpelRecipe.CODE||recipe==null)throw new IOException("Recette Opel non valide");
            agp=true;
            OpelRecipe.preparePinned(zip,root,opelReleaseAssets,SourceReferences.sha(project));
            Files.copy(platform,root.resolve("platform.jar"));
            Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+OpelRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));
            if(progress!=null)progress.accept("My Opel Plus · sources et deux bibliothèques vérifiées");
            return;
        }
        if(opelTrialAssets!=null){
            if(!"opel".equals(project)||version!=OpelRecipe.CODE||recipe==null)throw new IOException("Recette Opel non valide");
            agp=true;
            OpelRecipe.prepare(zip,root,opelTrialAssets);
            Files.copy(platform,root.resolve("platform.jar"));
            Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            if(progress!=null)progress.accept("My Opel Plus · sources et deux bibliothèques vérifiées");
            return;
        }
        if(PortableRecipes.selected(project)){
            PortableRecipe descriptor=SourceReferences.portable(project);
            if(recipe==null||descriptor==null)throw new IOException("Recette Java indisponible");
            agp=true;descriptor.extract(zip,root);
            Files.copy(platform,root.resolve("platform.jar"));
            Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+descriptor.version(version)+"\npkg="+descriptor.pkg+"\nmin="+descriptor.minSdk+"\ntarget="+descriptor.targetSdk+"\n").getBytes(StandardCharsets.US_ASCII));
            if(progress!=null)progress.accept(descriptor.name+" · sources et recette Java vérifiées");return;
        }
        if(MeteoRecipe.selected(project)){
            if(recipe==null)throw new IOException("Recette Météo indisponible");agp=true;MeteoRecipe.extract(zip,root,SourceReferences.sha(project));Files.copy(platform,root.resolve("platform.jar"));Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+MeteoRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));if(progress!=null)progress.accept("My Météo · sources vérifiées");return;
        }
        if(GptTvRecipe.selected(project)){
            if(recipe==null)throw new IOException("Recette GPT TV indisponible");agp=true;GptTvRecipe.extract(zip,root,SourceReferences.sha(project));Files.copy(platform,root.resolve("platform.jar"));Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+GptTvRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));if(progress!=null)progress.accept("My GPT TV · sources vérifiées");return;
        }
        if(ChromeRecipe.selected(project)){
            if(recipe==null)throw new IOException("Recette Chrome TV indisponible");agp=true;ChromeRecipe.extract(zip,root,SourceReferences.sha(project));Files.copy(platform,root.resolve("platform.jar"));Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+ChromeRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));if(progress!=null)progress.accept("My Chrome TV · sources vérifiées");return;
        }
        if(AutoRecipe.selected(project)){
            if(mirrorAssets==null||recipe==null)throw new IOException("Recette My Auto indisponible");
            agp=true;AutoRecipe.extract(zip,root);MirrorRecipe.libraries(root,mirrorAssets);MirrorRecipe.preconverted(root,mirrorAssets);
            Files.copy(platform,root.resolve("platform.jar"));Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+AutoRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));
            if(progress!=null)progress.accept("My Auto · sources et 4 bibliothèques vérifiées");return;
        }
        if(MirrorRecipe.selected(project)){
            if(mirrorAssets==null||recipe==null)throw new IOException("Recette Mirror indisponible");
            agp=true;
            MirrorRecipe.extract(zip,root,SourceReferences.sha(project));
            MirrorRecipe.libraries(root,mirrorAssets);
            MirrorRecipe.preconverted(root,mirrorAssets);
            if(MirrorRecipe.SOURCE.equals(SourceReferences.sha(project)))MirrorRecipe.codeCache(root,mirrorAssets);
            Files.copy(platform,root.resolve("platform.jar"));
            Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            Files.write(root.resolve("atelier.properties"),("code="+version+"\nversion="+MirrorRecipe.version(version)+"\n").getBytes(StandardCharsets.US_ASCII));
            if(progress!=null)progress.accept("My Mirror · 4 bibliothèques et 4 archives DEX vérifiées");
            return;
        }
        if(babyTrial){
            if(localVersion==0)verifyBaby(zip);
            agp=true;
            EmbeddedGradle.unpack(new ByteArrayInputStream(zip),root);
            Files.copy(platform,root.resolve("platform.jar"));
            Files.copy(recipe,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
            if(localVersion!=0){
                Path build=root.resolve("build.gradle");
                String scriptText=new String(Files.readAllBytes(build),StandardCharsets.UTF_8);
                Files.write(build,scriptText.replace("versionCode 82","versionCode "+localVersion).replace("0.9.44",BabySources.version(localVersion)).getBytes(StandardCharsets.UTF_8));
            }
            return;
        }
        agp=extract(root,zip);
        if(!agp&&script==null)throw new IOException("Moteur · structure Android requise");
        if(agp&&(plugin==null||recipe==null))throw new IOException("Plugin absent");
        Files.copy(platform,root.resolve("platform.jar"));
        Files.copy(agp?recipe:script,root.resolve("build.gradle"),StandardCopyOption.REPLACE_EXISTING);
        Path values=Files.createDirectories(root.resolve("res/values"));
        Files.write(values.resolve("atelier_generated.xml"),("<resources><string name=\"atelier_app_name\">"+project+"</string></resources>").getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
        String mf="<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\""+pkg(project)
            +"\" android:versionCode=\""+version+"\" android:versionName=\"1."+version+"\">"
            +"<uses-sdk android:minSdkVersion=\"28\" android:targetSdkVersion=\"36\"/>"
            +"<application android:allowBackup=\"false\" android:label=\"@string/atelier_app_name\">"
            +"<activity android:name=\"fr.atelier.client.MainActivity\" android:exported=\"true\"><intent-filter>"
            +"<action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/>"
            +"</intent-filter></activity></application></manifest>";
        if(agp){
            mf=mf.substring(0,mf.indexOf(" package="))+">"+mf.substring(mf.indexOf("<application"));
            Files.write(root.resolve("atelier.properties"),("pkg="+pkg(project)+"\ncode="+version+"\n").getBytes(StandardCharsets.US_ASCII));
        }
        Files.write(root.resolve("AndroidManifest.xml"),mf.getBytes(StandardCharsets.UTF_8));
    }
}
