package fr.atelier.mobile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Fixed toolchain policy. No input from Drive can change versions or repositories. */
final class BuildToolPolicy {
    static final String SUMMARY="Java 17 · Gradle 8.13 · Kotlin 2.0.21 · AGP 8.13.2 · SDK 36 · Build Tools 36.0.0";
    static final String MEMORY="Gradle : plafond JVM 2 Go sur ordinateur et Android ; parallèle, 2 workers maximum.";
    static final String REPOSITORIES="Google et Maven Central uniquement ; dépôts projet interdits. Moteur hors ligne, dépendances locales vérifiées.";
    static final String SETTINGS="\n// Atelier: politique fixe, aucun depot du projet.\ndependencyResolutionManagement {\n  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n  repositories { google(); mavenCentral() }\n}\n";
    static final String[][] CORE={
        {"gradle-8.13/lib/gradle-launcher-8.13.jar","56a30262647231bf3ab30b2bf090f5ecacff9329d3f1af1a1de73fd1ab4c64b4"},
        {"gradle-8.13/lib/gradle-core-8.13.jar","0a69dc9e20abce45bbe11135351dca180dd6b98b77274fd2b347655d0cd6fa41"},
        {"gradle-8.13/lib/kotlin-compiler-embeddable-2.0.21.jar","9fa8cdd1de0dccffe154c997d423ec6b5f53cd6d9177e3a77a9b0de03fb1bc81"},
        {"gradle-8.13/lib/kotlin-stdlib-2.0.21.jar","f31cc53f105a7e48c093683bbd5437561d1233920513774b470805641bedbc09"}
    };
    static final String[][] AGP={{"agp/gradle-8.13.2.jar","e494f7ce75ca6c1abff301d4a70b18fdd3d6af855875f4f85082bb7608f041de"}};
    static void verify(Path root,String[][] items)throws IOException{
        for(String[] item:items){
            Path p=root.resolve(item[0]);
            if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!item[1].equals(ModuleCache.hash(p)))
                throw new IOException("Moteur · empreinte incorrecte · "+p.getFileName());
        }
    }
    static void lockRepositories(Path settings)throws IOException{lockRepositories(settings,false);}
    static void lockRepositories(Path settings,boolean meteo)throws IOException{
        if(!Files.isRegularFile(settings,LinkOption.NOFOLLOW_LINKS)||Files.size(settings)>65536)
            throw new IOException("Moteur · configuration Gradle absente");
        String s=new String(Files.readAllBytes(settings),StandardCharsets.UTF_8);
        if(s.contains("dependencyResolutionManagement"))throw new IOException("Moteur · configuration des dépôts inattendue");
        String policy=SETTINGS;
        if(meteo)policy=SETTINGS.replace("repositories { google(); mavenCentral() }","repositories { exclusiveContent { forRepository { maven { url = uri('atelier-maven'); metadataSources { mavenPom(); artifact() } } }; filter { includeVersion('com.android.tools','desugar_jdk_libs','2.1.5'); includeVersion('com.android.tools','desugar_jdk_libs_configuration','2.1.5') } }; google(); mavenCentral() }");
        Files.write(settings,policy.getBytes(StandardCharsets.UTF_8),StandardOpenOption.APPEND);
    }
}
