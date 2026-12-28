package fr.atelier.mobile;
final class NativeJobState{
 static boolean mayStart(String state,String pending,String received){
  return "queued".equals(state)&&received!=null&&!received.isEmpty()&&received.equals(pending);
 }
 static boolean mayFinish(String state,String pending,String received){
  return "running".equals(state)&&received!=null&&!received.isEmpty()&&received.equals(pending);
 }
}
