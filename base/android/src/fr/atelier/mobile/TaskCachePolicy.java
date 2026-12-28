package fr.atelier.mobile;
import java.util.*;
/** Explicit AGP and fixed compiler tasks only. Never cache final packaging or signing. */
final class TaskCachePolicy {
 private static final Set<String> ALLOWED=new LinkedHashSet<>(Arrays.asList(
    "processReleaseNavigationResources","compileReleaseNavigationResources","packageReleaseResources",
    "parseReleaseLocalResources","mergeReleaseResources","mergeReleaseJavaResource",
    "desugarReleaseFileDependencies","mergeExtDexRelease","compileReleaseJavaWithJavac","compileReleaseKotlin","dexBuilderRelease",
    "compileAutoJava","compileMirrorJava","compileMeteoJava","compileChromeJava",
    "compileGptTvJava","compileAtelierJava","compileBabyKotlin"));
 static boolean enabled(String project,boolean agp,boolean baby,boolean lease){
    return project!=null&&project.matches("[a-z][a-z0-9-]{0,62}")&&agp&&!baby&&lease;
 }
 /** Per-project isolated Gradle task cache; never enable after a safety fallback. */
 static boolean releaseAllowed(String project,boolean fallback){return project!=null&&!"opel".equals(project)&&!fallback;}
 static boolean allowed(String name){return ALLOWED.contains(name);}
 static String script(){
    String names="'"+String.join("','",ALLOWED)+"'";
    return "\n// Atelier: explicit task-output cache allow-list\n"+
      "allprojects { p -> p.tasks.configureEach { t -> if (!["+names+"].contains(t.name)) { t.outputs.doNotCacheIf('Atelier: fresh task required') { true } } } }\n";
 }
 private TaskCachePolicy(){}
}
