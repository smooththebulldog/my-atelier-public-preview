package fr.atelier.mobile;
/** Only the currently executing compilation can receive an explicit stop request. */
final class BuildControl {
 private static String active="",project="";private static boolean stop=false;
 static synchronized void begin(String id,String p){if(!active.isEmpty())throw new IllegalStateException("Compilation déjà active");active=id;project=p;stop=false;}
 static synchronized void end(String id){if(active.equals(id)){active="";project="";stop=false;}}
 static synchronized boolean requestStop(String id){if(active.isEmpty()||!active.equals(id)||stop)return false;stop=true;return true;}
 static synchronized boolean stopped(String id){return !active.isEmpty()&&active.equals(id)&&stop;}
 static synchronized String project(String id){return active.equals(id)?project:"";}
 static synchronized String[] snapshot(){return new String[]{active,project,Boolean.toString(stop)};}
 private BuildControl(){}
}
