package fr.atelier.mobile;
public class DotUnlockPolicyTest {
 static void eq(int actual,int expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
 public static void main(String[] args){
  eq(DotUnlockPolicy.decide(true,true,true,true,100,6000),DotUnlockPolicy.WAIT);
  eq(DotUnlockPolicy.decide(true,true,true,false,1000,6000),DotUnlockPolicy.WAIT);
  eq(DotUnlockPolicy.decide(true,true,false,false,2000,6000),DotUnlockPolicy.OPEN);
  eq(DotUnlockPolicy.decide(true,false,false,false,2000,6000),DotUnlockPolicy.WAIT);
  eq(DotUnlockPolicy.decide(false,true,false,false,2000,6000),DotUnlockPolicy.WAIT);
  eq(DotUnlockPolicy.decide(true,true,true,true,6000,6000),DotUnlockPolicy.EXPIRE);
  eq(DotUnlockPolicy.decide(true,true,false,false,6001,6000),DotUnlockPolicy.EXPIRE);
  System.out.println("7 scénarios de déverrouillage OK");
 }
}
