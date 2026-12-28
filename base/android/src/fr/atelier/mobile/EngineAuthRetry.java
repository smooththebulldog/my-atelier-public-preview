package fr.atelier.mobile;
import java.util.function.Predicate;
/** Successful operations never repeat. One narrowly scoped renewal on an authentication refusal. */
final class EngineAuthRetry{
 interface Action{void run()throws Exception;}
 static void run(Action work,Predicate<Exception> refreshable,Action refresh)throws Exception{
  try{work.run();}catch(Exception e){if(!refreshable.test(e))throw e;refresh.run();work.run();}
 }
 private EngineAuthRetry(){}
}
