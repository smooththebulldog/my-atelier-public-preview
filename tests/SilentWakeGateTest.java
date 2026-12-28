package fr.atelier.mobile;
import java.util.*;
final class SilentWakeGateTest {
 public static void main(String[] args) {
  SilentWakeGate gate=new SilentWakeGate(1);
  List<Short> received=new ArrayList<>();
  SilentWakeGate.Sink sink=(p,n)->{received.add(p[0]);return false;};
  for(int i=1;i<=12;i++) gate.process(frame((short)i),1600,sink);
  eq(0,received.size());
  gate.process(frame((short)300),1600,sink);
  eq(5,received.size()); eq(9,received.get(0)); eq(300,received.get(4));
  for(int i=0;i<20;i++) gate.process(frame((short)0),1600,sink);
  eq(25,received.size());
  gate.process(frame((short)0),1600,sink);eq(25,received.size());
  eq(25,gate.fedFrames());eq(34,gate.totalFrames());
  gate.clear();
  SilentWakeGate sensitive=new SilentWakeGate(0),strict=new SilentWakeGate(2);
  eq(1,sensitive.process(frame((short)90),1600,(p,n)->true)?1:0);
  eq(0,strict.process(frame((short)90),1600,(p,n)->true)?1:0);
  if(!SilentWakePolicy.matches("ok dot",.35,.35,0)||SilentWakePolicy.matches("ok dot",.35,.35,2)||SilentWakePolicy.matches("ok doc",1,1,0))throw new AssertionError("confidence or exclusion");
  System.out.println("Silent gate / sensitivity passed");
 }
 static short[] frame(short amplitude){short[] p=new short[1600];for(int i=0;i<p.length;i++)p[i]=(short)(i%2==0?amplitude:-amplitude);return p;}
 static void eq(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
}
