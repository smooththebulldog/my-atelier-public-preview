package fr.atelier.mobile;
import java.io.*;
public class EngineAuthRetryTest{
 static class Invalid extends IOException{}
 public static void main(String[] args)throws Exception{
  int[] calls={0},refresh={0};
  EngineAuthRetry.run(()->{if(calls[0]++==0)throw new Invalid();},e->e instanceof Invalid,()->refresh[0]++);
  if(calls[0]!=2||refresh[0]!=1)throw new AssertionError("renouvellement");
  calls[0]=0;refresh[0]=0;
  try{EngineAuthRetry.run(()->{calls[0]++;throw new Invalid();},e->e instanceof Invalid,()->refresh[0]++);throw new AssertionError("échec masqué");}catch(Invalid expected){}
  if(calls[0]!=2||refresh[0]!=1)throw new AssertionError("boucle");
  try{EngineAuthRetry.run(()->{throw new IOException("empreinte");},e->e instanceof Invalid,()->{throw new AssertionError("renouvellement à tort");});throw new AssertionError();}catch(IOException expected){}
  System.out.println("3 contrôles : renouvellement unique, arrêt sur refus répété, intégrité non contournée");
 }
}
