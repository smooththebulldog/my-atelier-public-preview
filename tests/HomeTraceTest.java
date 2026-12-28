package fr.atelier.mobile;
public class HomeTraceTest {
 public static void main(String[] args){
  check(new NoClassDefFoundError("sensitive"),"missing_class");
  check(new NoSuchMethodError("sensitive"),"missing_method");
  check(new ExceptionInInitializerError("sensitive"),"sdk_linkage");
  check(new RuntimeException(new SecurityException("sensitive")),"security_denied");
  check(new IllegalStateException("sensitive"),"invalid_state");
  check(new Exception("sensitive"),"unconfirmed");
  System.out.println("HomeTraceTest OK");
 }
 static void check(Throwable t,String expected){if(!expected.equals(HomeTrace.error(t)))throw new AssertionError();}
}
