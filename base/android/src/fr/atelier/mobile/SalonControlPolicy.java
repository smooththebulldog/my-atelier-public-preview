package fr.atelier.mobile;
import java.util.Set;
/** A fixed set of commands for the explicitly confirmed living-room speaker pair. */
final class SalonControlPolicy {
 private static final Set<String> OPS=Set.of("salon-status","salon-play","salon-pause","salon-stop","salon-volume-up","salon-volume-down");
 static boolean allowed(String op){return op!=null&&OPS.contains(op);}
 static boolean target(String name,String actual,String bound,boolean grant,boolean permission){
  return grant&&permission&&name!=null&&name.trim().equalsIgnoreCase("Enceintes salon")&&actual!=null&&!actual.isEmpty()&&actual.equals(bound);
 }
 static int next(int current,int min,int max,boolean up){
  if(min<0||max>254||min>max||current<min||current>max)return -1;
  return Math.max(min,Math.min(max,current+(up?5:-5)));
 }
 private SalonControlPolicy(){}
}
