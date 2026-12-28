package fr.atelier.mobile;
import java.util.regex.Pattern;
/** Pure validations shared by the native UI and host tests. */
public final class JobPolicy {
    private static final Pattern REPO=Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");
    private static final Pattern SEG=Pattern.compile("[A-Za-z0-9_.-]+");
    public static String repo(String s){if(!REPO.matcher(s).matches()||s.contains("..")||s.startsWith("-")||s.contains("/-"))throw new IllegalArgumentException("Dépôt attendu : propriétaire/nom");return s;}
    public static String workflow(String s){if(!SEG.matcher(s).matches()||s.startsWith("-")||s.contains(".."))throw new IllegalArgumentException("Nom du workflow ou ID invalide");return s;}
    public static String ref(String s){if(!s.matches("[A-Za-z0-9][A-Za-z0-9._/-]{0,199}")||s.contains("..")||s.contains("//")||s.endsWith("/"))throw new IllegalArgumentException("Branche ou tag invalide");return s;}
    public static String slug(String s){if(!s.matches("(gh|github|circleci|bb|bitbucket)/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")||s.contains(".."))throw new IllegalArgumentException("Slug CircleCI invalide");return s;}
    public static String definition(String s){if(!s.matches("[A-Za-z0-9-]{8,80}"))throw new IllegalArgumentException("ID de définition CircleCI invalide");return s;}
    public static void verifyUpdate(String oldPackage,long oldCode,String oldCert,String newPackage,long newCode,String newCert){if(oldCert==null||!oldCert.matches("[0-9A-F]{64}"))throw new IllegalArgumentException("Référence de signature invalide");if(!oldPackage.equals(newPackage))throw new IllegalArgumentException("Package différent");if(newCode<=oldCode)throw new IllegalArgumentException("versionCode non supérieur à la référence");if(!oldCert.equals(newCert))throw new IllegalArgumentException("Certificat différent");}
    private JobPolicy(){}
}
