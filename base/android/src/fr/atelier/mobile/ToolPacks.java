package fr.atelier.mobile;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import java.nio.file.*;

final class ToolPacks {
    static final int PART=92000000,CHUNK=2097152;
    static final String[] IDS={"REDACTED_REFERENCE_0017","REDACTED_REFERENCE_0038","REDACTED_REFERENCE_0006","REDACTED_REFERENCE_0028"};
    static int size(int index){return index==3?85037850:PART;}
    static final ToolPacks JAVA=new ToolPacks("engine.zip","Gradle et Java",129777359,206300585,"f980b355ed9baf9d28208eec6b9f102ad9f1af97cf2a30283b82e9cfc4fc42bf");
    static final ToolPacks SDK=new ToolPacks("platform36.jar","Android 36",260942,27768026,"d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a");
    static final ToolPacks AGP=new ToolPacks("agp.zip","Plugin Android",28033261,94008291,"fdf76273e3051b42ff38b637a01070c7a303bf3aa6e139cc68fa77b8a66445fa");
    static final ToolPacks LEGACY=new ToolPacks("Android-Atelier-Mobile-moteur.zip","Outils Termux",122046183,6631284,"c0ca8f05c5aa050dac074a293e8e8e685146d5b1136dd0781eacd798b27e3af4");
    static final ToolPacks[] ANDROID={JAVA,SDK,AGP};
    final int offset,length;
    final String name,label,hash;
    ToolPacks(String n,String l,int o,int len,String h){name=n;label=l;offset=o;length=len;hash=h;}
    File file(File dir){return new File(dir,hash);}
    boolean complete(File dir){return file(dir).length()==length;}
    boolean valid(File f)throws Exception{
        if(f.length()!=length)return false;
        try(InputStream in=new FileInputStream(f)){return hash.equals(BabySources.hash(in));}
    }
    void commit(File dir,File tmp)throws Exception{
        if(!valid(tmp)){Files.deleteIfExists(tmp.toPath());throw new IOException("Moteur · contrôle du module refusé");}
        ReleaseCheckpoint.commit(dir.toPath(),tmp.getName(),hash);
    }
    interface Range {byte[] read(int index,int start,int length)throws Exception;}
    void download(File dir,Range range,Consumer<String> report)throws Exception{
        Files.createDirectories(dir.toPath());
        if(valid(file(dir)))return;
        File tmp=new File(dir,hash+".part");
        try(RandomAccessFile out=new RandomAccessFile(tmp,"rw")){
            if(out.length()>length)out.setLength(0);
            out.seek(out.length());
            int retries=0;
            while(out.length()<length){
                if(Thread.interrupted())throw new InterruptedException();
                int done=(int)out.length(), pos=offset+done, i=pos/PART, start=pos%PART;
                int n=Math.min(Math.min(CHUNK,length-done),size(i)-start);
                report.accept(label+" · "+(100L*done/length)+" %");
                byte[] data;
                try{
                    data=range.read(i,start,n);
                    if(data.length!=n)throw new EOFException();
                }catch(IOException ex){
                    if(ex instanceof DriveMailbox.Blocked&&!"connexion_temporaire".equals(ex.getMessage()))throw ex;
                    if(++retries>3)throw new IOException("Moteur · connexion interrompue · relancer pour reprendre");
                    Thread.sleep(500L<<retries);continue;
                }
                out.write(data);retries=0;
            }
        }
        report.accept(label+" · vérification");
        commit(dir,tmp);
    }
    // Stream bounded ranges directly to disk. Large ranges reduce requests;
    // a disconnect never discards the bytes received in a validated range.
    static final int STREAM_CHUNK=16*1024*1024, STREAM_MIN=1024*1024;
    interface StreamRange {void read(int index,int start,int length,OutputStream sink)throws Exception;}
    interface RetryWait {void waitMs(long ms)throws InterruptedException;}
    void downloadStreaming(File dir,StreamRange range,Consumer<String> report)throws Exception{
        downloadStreaming(dir,range,report,Thread::sleep);
    }
    void downloadStreaming(File dir,StreamRange range,Consumer<String> report,RetryWait wait)throws Exception{
        Files.createDirectories(dir.toPath());
        TransferMetrics metric=new TransferMetrics(label,report);metric.total(length);
        if(valid(file(dir))){metric.finish();return;}
        File tmp=new File(dir,hash+".part");
        try(RandomAccessFile out=new RandomAccessFile(tmp,"rw")){
            if(out.length()>length)out.setLength(0);
            out.seek(out.length());
            int chunk=STREAM_CHUNK,failures=0,totalFailures=0;
            final long initial=out.length(),started=System.nanoTime();
            while(out.length()<length){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                int done=(int)out.length(),pos=offset+done,i=pos/PART,start=pos%PART;
                int n=Math.min(Math.min(chunk,length-done),size(i)-start);
                if(n<=0)throw new IOException("Moteur · plage invalide");
                out.seek(done);
                report.accept(progress(done,initial,started));
                final long stop=(long)done+n;
                OutputStream sink=new OutputStream(){
                    private long lastReported=done,lastAt=System.nanoTime();
                    public void write(int v)throws IOException{write(new byte[]{(byte)v},0,1);}
                    public void write(byte[] b,int at,int len)throws IOException{
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        if(b==null||at<0||len<0||at>b.length-len||out.getFilePointer()>stop-len)throw new IOException("Moteur · plage trop longue");
                        out.write(b,at,len);
                        long atByte=out.getFilePointer(),now=System.nanoTime();
                        if(atByte-lastReported>=1024*1024||now-lastAt>=1000000000L){
                            lastReported=atByte;lastAt=now;report.accept(progress(atByte,initial,started));
                        }
                    }
                };
                long measuredAt=System.nanoTime();
                try{
                    try{range.read(i,start,n,sink);}finally{metric.record(out.length()-done,System.nanoTime()-measuredAt);}
                    if(out.length()!=stop)throw new EOFException("Moteur · plage incomplète");
                    out.getFD().sync();
                    failures=0;chunk=Math.min(STREAM_CHUNK,chunk*2);
                }catch(InterruptedException stopped){out.getFD().sync();throw stopped;}
                catch(IOException ex){
                    out.getFD().sync();
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    if(ex instanceof DriveMailbox.Blocked&&!"connexion_temporaire".equals(((DriveMailbox.Blocked)ex).code))throw ex;
                    boolean advanced=out.length()>done;
                    failures=advanced?0:failures+1;
                    chunk=Math.max(STREAM_MIN,chunk/2);
                    if(failures>=8||++totalFailures>=32)throw new DriveMailbox.Blocked("connexion_temporaire");
                    report.accept(progress(out.length(),initial,started)+" · reprise automatique");
                    long server=ex instanceof DriveMailbox.Blocked?((DriveMailbox.Blocked)ex).retryAfter:0;
                    if(server>60)throw ex;
                    wait.waitMs(Math.max(server*1000L,Math.min(15000L,500L<<Math.min(5,failures))));
                }
            }
        }
        report.accept(label+" · vérification SHA-256");
        commit(dir,tmp);metric.finish();
    }
    private String progress(long done,long initial,long started){
        long ms=Math.max(1,(System.nanoTime()-started)/1000000L);
        long bytesPerSec=(done-initial)*1000/ms;
        return label+" · "+(100L*done/length)+" % · "+done/1000000+"/"+((length+999999)/1000000)+" Mo"
          +(bytesPerSec>1000&&ms>1000?" · "+(bytesPerSec/1000)+" Ko/s":"");
    }
    static synchronized int importApk(File dir,InputStream input,Consumer<String> report)throws Exception{
        Files.createDirectories(dir.toPath());
        int count=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(input))){
            byte[] buf=new byte[65536];
            int entries=0;long budget=500000000;
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                if(++entries>2500)throw new IOException();
                ToolPacks pack=null;
                for(ToolPacks p:new ToolPacks[]{JAVA,SDK,AGP,LEGACY})if(("assets/"+p.name).equals(e.getName()))pack=p;
                if(pack!=null)report.accept("Import · "+pack.label);
                File tmp=pack==null?null:new File(dir,pack.hash+".import");
                try{
                    try(OutputStream out=tmp==null?null:new FileOutputStream(tmp)){
                        long total=0;
                        for(int n;(n=zip.read(buf))!=-1;){
                            if((budget-=n)<0)throw new IOException();
                            if(out!=null){if((total+=n)>pack.length)throw new IOException();out.write(buf,0,n);}
                        }
                    }
                    if(tmp!=null){pack.commit(dir,tmp);count++;}
                }finally{if(tmp!=null)tmp.delete();}
            }
        }
        return count;
    }
}
