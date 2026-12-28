package fr.atelier.mobile;
import java.util.*;
final class DomotiqueGrantPolicy{
 static final Set<String> WRITES=Set.of("on","off","brightness","temperature-set","media-play","media-pause","media-stop","volume-up","volume-down");
 static boolean allows(Set<String> caps,String op,boolean granted,boolean excluded){return granted&&!excluded&&WRITES.contains(op)&&caps.contains(op);}
 private DomotiqueGrantPolicy(){}
}
