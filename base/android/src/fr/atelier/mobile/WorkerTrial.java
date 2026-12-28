package fr.atelier.mobile;
import java.io.*;
/** Two-worker trial is isolated to the AGP witness, not production apps. */
final class WorkerTrial {
 static int choose(String project,boolean low,long total,long available,int thermal){
    long gib=1024L*1024*1024;
    if(!"agptest".equals(project)||low||total<4*gib||available<1536L*1024*1024||thermal<0||thermal>=2)return 1;
    return 2; // Validated maximum; four did not improve the witness.
 }
 static boolean fallback(Throwable failure,boolean interrupted){
    if(interrupted||!(failure instanceof IOException)||failure instanceof InterruptedIOException)return false;
    String m=failure.getMessage();if(m!=null&&m.contains("configuration mémoire/parallèle incorrecte"))return false;return m!=null&&(m.startsWith("Moteur · AGP ")||m.startsWith("Moteur · délai dépassé"));
 }
 static boolean continueFour(boolean low,long available,int thermal){
    return !low&&available>=1280L*1024*1024&&thermal>=0&&thermal<2;
 }
 static int next(int current,int eligible){return current==4&&eligible>=2?2:1;}
 private WorkerTrial(){}
}
