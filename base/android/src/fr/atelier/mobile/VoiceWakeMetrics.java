package fr.atelier.mobile;
import android.content.Context;
import android.os.BatteryManager;
import android.os.SystemClock;
import java.util.Locale;
/** In-memory counters only, never raw sound, transcript or network telemetry. */
final class VoiceWakeMetrics {
 private final long start=SystemClock.elapsedRealtime();
 private final int batteryStart,chargeStart; private final int sensitivity;
 private long captured,fed,cpuNanos,readySum,readyCount,wakeAt;
 private int wakes,commands,misses;private long stoppedAt;private int batteryEnd,chargeEnd;
 VoiceWakeMetrics(Context c,int mode){sensitivity=mode;batteryStart=capacity(c);chargeStart=charge(c);}
 synchronized void frame(long samples,long forwarded,long cpu){if(stoppedAt!=0)return;captured+=samples;fed+=forwarded;cpuNanos+=Math.max(0,cpu);}
 synchronized void wake(){wakes++;wakeAt=SystemClock.elapsedRealtime();}
 synchronized void ready(){if(wakeAt>0){readySum+=Math.max(0,SystemClock.elapsedRealtime()-wakeAt);readyCount++;wakeAt=0;}}
 synchronized void command(boolean understood){if(understood)commands++;else misses++;wakeAt=0;}
 synchronized void stop(Context c){if(stoppedAt==0){stoppedAt=SystemClock.elapsedRealtime();batteryEnd=capacity(c);chargeEnd=charge(c);}}
 synchronized String report(Context c){
  int now=stoppedAt==0?capacity(c):batteryEnd,q=stoppedAt==0?charge(c):chargeEnd;
  String battery=batteryStart>=0&&now>=0?batteryStart+" % → "+now+" %":"mesure indisponible";
  String chargeText=chargeStart>0&&q>0?String.format(Locale.FRANCE,"%.1f mAh (variation totale du téléphone)",(chargeStart-q)/1000d):"indisponible";
  return "Mode : "+(sensitivity<0?"sans filtre":sensitivity==0?"sensible":sensitivity==2?"strict":"équilibré")+
   "\nDurée de session : "+(((stoppedAt==0?SystemClock.elapsedRealtime():stoppedAt)-start)/1000)+" s"+
   "\nAudio analysé : "+String.format(Locale.FRANCE,"%.1f / %.1f s",fed/16000d,captured/16000d)+
   "\nTemps CPU du traitement : "+String.format(Locale.FRANCE,"%.2f s",cpuNanos/1e9)+
   "\nRéveils : "+wakes+" · ordres reconnus : "+commands+" · non reconnus : "+misses+
   "\nDélai moyen réveil → écoute de l’ordre : "+(readyCount==0?"non mesuré":readySum/readyCount+" ms")+
   "\nBatterie : "+battery+"\nVariation charge : "+chargeText+
   "\nMesures indicatives, hors CPU modèle/commande ; aucun son conservé. Pour comparer, même durée et conditions, téléphone non branché.";
 }
 private static int capacity(Context c){BatteryManager b=c.getSystemService(BatteryManager.class);if(b==null)return -1;int n=b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);return n>=0&&n<=100?n:-1;}
 private static int charge(Context c){BatteryManager b=c.getSystemService(BatteryManager.class);return b==null?Integer.MIN_VALUE:b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);}
}
