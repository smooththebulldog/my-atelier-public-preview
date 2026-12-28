package fr.atelier.mobile;
/** UI-only rules: no polling of remote history, coalesce relevant preference updates. */
final class ConsoleRefreshPolicy {
 static boolean remoteKey(String k){return k==null||k.equals("build_console_index")||k.startsWith("build_console:");}
 static boolean localKey(String k){return k==null||k.equals("build_console_local")||k.equals("last")||k.equals("unfinished");}
 static boolean relayKey(String k){return k==null||k.equals("status")||k.equals("current_ticket")||k.equals("last_engine")||k.equals("active_mode_running")||k.equals("active_mode_enabled")||k.equals("active")||k.equals("project");}
 static boolean changed(String previous,String next){return previous==null||!previous.equals(next);}
 static boolean tick(boolean local,boolean active){return local&&active;}
 private ConsoleRefreshPolicy(){}
}
