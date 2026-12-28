package fr.atelier.mobile;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Stable storage / relay IDs. Hints authorize read-only discovery, never dispatch. */
final class ProjectCatalog {
    static final String[] IDS={"babyphone","weather","auto","mirror","opel","atelier",
        "aa-suite","aa-suite-usb","companion","aashare","atelier-windows"};
    static final String[] NAMES={"My Babyphone","My Weather","My Auto","My Mirror","My Opel Plus",
        "Android Atelier Mobile","AA Suite","AA Suite USB","Companion","AAShare","Android Atelier Windows"};
    static final List<String> ENGINES=Collections.unmodifiableList(Arrays.asList(
        "GitHub Actions","CircleCI","Android Atelier Mobile","Android Atelier Windows"));
    static boolean contains(String id){return Arrays.asList(IDS).contains(id);}
    static String repoHint(String id){
        if(id==null)return "";
        switch(id){
            case "babyphone":return "example-owner/my-babyphone";
            case "weather":return "example-owner/meteo.1.2.0";
            case "auto":case "mirror":case "aa-suite":return "example-owner/my-auto";
            case "opel":return "example-owner/my-opel-plus";
            case "atelier-windows":return "example-owner/my-babyphone";
            default:return "";
        }
    }
    static String branchHint(String id) {
        if(id==null)return "";
        switch(id){
            case "babyphone":return "atelier/0.9.44-reseau-visible";
            case "weather":return "draft/fiabilisation-1.2.182";
            case "auto":return "main";
            case "mirror":return "reference/my-mirror-0.3.25";
            case "opel":return "publication/0.1.13";
            case "aa-suite":return "ci/gha-aa-suite-018-original";
            case "atelier-windows":return "atelier/windows-local-0941";
            default:return "";
        }
    }
    static String workflowHint(String id){
        if(id==null)return "";
        switch(id){
            case "babyphone":case "weather":case "opel":return "android.yml";
            case "auto":case "mirror":return "build.yml";
            case "aa-suite":return "aa-suite-original-check.yml";
            default:return "";
        }
    }
    static boolean canInfer(String id,String saved){
        return saved!=null&&saved.isEmpty()&&!repoHint(id).isEmpty();
    }
    private ProjectCatalog(){}
}
