package fr.atelier.mobile;
final class DotUnlockPolicy {
    static final int WAIT=0,OPEN=1,EXPIRE=2;
    static int decide(boolean resumed,boolean focused,boolean keyguardLocked,boolean deviceLocked,long now,long deadline){
        if(now>=deadline)return EXPIRE;
        return resumed&&focused&&!keyguardLocked&&!deviceLocked?OPEN:WAIT;
    }
}
