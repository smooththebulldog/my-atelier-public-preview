package fr.atelier.mobile;
import java.util.*;
public final class DomotiqueGrantPolicyTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(DomotiqueGrantPolicy.allows(Set.of("on","off"),"on",true,false));
  check(!DomotiqueGrantPolicy.allows(Set.of("on"),"on",false,false));
  check(!DomotiqueGrantPolicy.allows(Set.of("on"),"on",true,true));
  check(!DomotiqueGrantPolicy.allows(Set.of("unlock"),"unlock",true,false));
  check(!DomotiqueGrantPolicy.allows(Set.of("state"),"on",true,false));
  check(DomotiqueGrantPolicy.allows(Set.of("media-pause"),"media-pause",true,false));
  check(!DomotiqueGrantPolicy.allows(Set.of("media-pause"),"media-play",true,false));
  check(!DomotiqueGrantPolicy.allows(Set.of("volume-up"),"volume-up",false,false));
  System.out.println("DomotiqueGrantPolicyTest OK");
 }
}
