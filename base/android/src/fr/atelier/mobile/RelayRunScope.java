package fr.atelier.mobile;
import java.util.concurrent.FutureTask;

/** A poll/build may share an executor but never another run's cancellation or ticket. */
final class RelayRunScope {
    private static final ThreadLocal<RelayRunScope> OWNER=new ThreadLocal<>();
    final boolean local;
    volatile String ticket="";
    volatile FutureTask<Void> task;
    RelayRunScope(boolean local){this.local=local;}
    void enter(){OWNER.set(this);}
    static void leave(){OWNER.remove();}
    static void ownTicket(String id){RelayRunScope r=OWNER.get();if(r!=null)r.ticket=id;}
    static String ticket(){RelayRunScope r=OWNER.get();return r==null?"":r.ticket;}
    void cancel(){FutureTask<Void> f=task;if(f!=null)f.cancel(true);}
}
