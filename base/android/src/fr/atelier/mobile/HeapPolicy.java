package fr.atelier.mobile;
/** The actual HotSpot heap is smaller than the 2 GiB reservation with SerialGC. */
final class HeapPolicy {
 static boolean validHeap(int mib){return mib>=1800&&mib<=2048;}
 static boolean canStart(boolean low,long available,int thermal){return !low&&available>=2560L*1024*1024&&thermal>=0&&thermal<3;}
 static boolean canContinue(boolean low,long available,int thermal){return !low&&available>=768L*1024*1024&&thermal>=0&&thermal<3;}
 static String script(){return "\nprintln 'ATELIER_HEAP_MIB='+((Runtime.runtime.maxMemory()).intdiv(1048576L))\nprintln 'ATELIER_PARALLEL='+gradle.startParameter.parallelProjectExecutionEnabled\n";}
 private HeapPolicy(){}
}
