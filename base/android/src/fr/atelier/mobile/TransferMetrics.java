package fr.atelier.mobile;
import java.util.Locale;
import java.util.function.Consumer;
/** Data body sizes received by the transfer code, not transport overhead or speedtest. */
final class TransferMetrics {
 private final String label;private final Consumer<String> report;private final java.util.function.LongConsumer count;
 private long total,bytes,timedBytes,nanos,last,max;
 TransferMetrics(String label,Consumer<String> report){this(label,report,n->{});}
 TransferMetrics(String label,Consumer<String> report,java.util.function.LongConsumer count){this.label=label;this.report=report;this.count=count;}
 void total(long total){this.total=Math.max(0,total);}
 long bytes(){return bytes;}
 long lastRate(){return last;}
 long maxRate(){return max;}
 long averageRate(){return rate(timedBytes,nanos);}
 long saved(){return Math.max(0,total-bytes);}
 private static long rate(long n,long ns){return ns<=0?0:(long)Math.min(Long.MAX_VALUE,n*1e9/ns);}
 void record(long n,long elapsed){if(n<=0)return;bytes+=n;count.accept(n);last=rate(n,elapsed);if(elapsed>0){timedBytes+=n;nanos+=elapsed;max=Math.max(max,last);}emit(false);}
 void finish(){emit(true);}
 private String size(long n){return String.format(Locale.FRANCE,"%.2f",n/1048576.0);}
 private String speed(long n){return n<=0?"—":size(n);}
 private void emit(boolean finished){
  String message=label+" · réseau "+size(bytes)+" / "+size(total)+" Mio · "+speed(last)+"/"+speed(averageRate())+"/"+speed(max)+" Mio/s (bloc/moy/max)";
  if(finished)message=label+" · réseau "+size(bytes)+" / "+size(total)+" Mio · évités "+size(saved())+" Mio · "+speed(last)+"/"+speed(averageRate())+"/"+speed(max)+" Mio/s (bloc/moy/max)";
  try{report.accept(message);}catch(RuntimeException ignored){/* instrumentation never fails a transfer */}
 }
}
