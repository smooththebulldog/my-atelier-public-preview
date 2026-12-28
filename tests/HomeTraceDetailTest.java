package fr.atelier.mobile;
public class HomeTraceDetailTest {
 public static void main(String[] args) {
  check("No static method getParcelableExtra(Landroid/content/Intent;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object; in class Landroidx/core/content/IntentCompat; or its super classes (secret=not_exported)", "missing_method_intentcompat_getparcelableextra");
  check("No virtual method something()V in class Lcom/google/android/gms/home/internal/PermissionsUiManager; private message", "missing_method_permissionsuimanager_something");
  check("No virtual method privateMethod()V in class Lcom/user/SecretAccount;", "missing_method");
  check("private user info", "missing_method");
  System.out.println("HomeTraceDetailTest OK");
 }
 static void check(String msg,String expected) {String code=HomeTrace.error(new NoSuchMethodError(msg));if(!expected.equals(code))throw new AssertionError("Unexpected diagnostic code: "+code);}
}
