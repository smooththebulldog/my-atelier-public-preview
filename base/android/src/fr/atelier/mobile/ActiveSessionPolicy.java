package fr.atelier.mobile;
/** The visible session is optional; it never creates project authority. */
final class ActiveSessionPolicy {
    static boolean canRun(boolean enabled,boolean relay,boolean approved,boolean notifications){
        return enabled&&relay&&approved&&notifications;
    }
    static long nextDelay(long now,long notBefore){
        return Math.max(60_000L,notBefore>now?notBefore-now:0);
    }
}
