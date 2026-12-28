package fr.atelier.mobile;
import java.util.Arrays;
/** Conservative PCM activity gate. Four 100 ms frames of pre-roll, two seconds of tail.
 * This is a level gate, not a speaker or speech classifier. No persistent audio. */
final class SilentWakeGate {
 interface Sink { boolean feed(short[] pcm,int n); default void begin(){} }
 private final short[][] ring=new short[4][1600];
 private final int[] lengths=new int[4];
 private int next,count,tail;
 private final int floor,cap; private double noise;
 private long totalFrames,fedFrames,totalSamples,fedSamples;
 SilentWakeGate(int sensitivity){floor=sensitivity==0?55:sensitivity==2?170:100;cap=floor*2;}
 boolean process(short[] pcm,int n,Sink sink){
  if(n<=0||n>1600||n>pcm.length)return false;
  totalFrames++;totalSamples+=n;
  long sum=0,squares=0;for(int i=0;i<n;i++){int v=pcm[i];sum+=v;squares+=(long)v*v;}
  double mean=(double)sum/n,rms=Math.sqrt(Math.max(0,(double)squares/n-mean*mean));
  boolean loud=rms>=Math.max(floor,Math.min(cap,noise*2.5));
  if(!loud&&tail==0)noise=noise*.95+rms*.05;
  if(loud&&tail==0){
   sink.begin();
   for(int i=0;i<count;i++){int idx=(next-count+i+ring.length)%ring.length;if(feed(ring[idx],lengths[idx],sink)){clear();return true;}}
   clear();
  }
  if(loud)tail=20;
  else if(tail==0){System.arraycopy(pcm,0,ring[next],0,n);lengths[next]=n;next=(next+1)%ring.length;count=Math.min(count+1,ring.length);return false;}
  else tail--;
  return feed(pcm,n,sink);
 }
 private boolean feed(short[] pcm,int n,Sink sink){fedFrames++;fedSamples+=n;return sink.feed(pcm,n);}
 void clear(){for(short[] p:ring)Arrays.fill(p,(short)0);Arrays.fill(lengths,0);count=next=tail=0;}
 long fedFrames(){return fedFrames;} long totalFrames(){return totalFrames;}
 long capturedSamples(){return totalSamples;} long fedSamples(){return fedSamples;}
}
