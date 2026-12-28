package fr.atelier.mobile;
public final class SalonControlPolicyTest {
 public static void main(String[] args){
  assert SalonControlPolicy.allowed("salon-status");
  assert SalonControlPolicy.allowed("salon-volume-up");
  assert SalonControlPolicy.allowed("salon-volume-down");
  assert SalonControlPolicy.allowed("salon-play");
  assert SalonControlPolicy.allowed("salon-stop");
  assert !SalonControlPolicy.allowed("salon-shell");
  assert SalonControlPolicy.target("Enceintes salon","pair","pair",true,true);
  assert !SalonControlPolicy.target("Autres enceintes","pair","pair",true,true);
  assert !SalonControlPolicy.target("Enceintes salon","other","pair",true,true);
  assert !SalonControlPolicy.target("Enceintes salon","pair","pair",false,true);
  assert !SalonControlPolicy.target("Enceintes salon","pair","pair",true,false);
  // Volume endpoints can legitimately expose zero as the minimum.
  assert SalonControlPolicy.next(30,0,100,true)==35 : "zero-based volume increase";
  assert SalonControlPolicy.next(30,0,100,false)==25 : "zero-based volume decrease";
  assert SalonControlPolicy.next(2,0,100,false)==0;
  assert SalonControlPolicy.next(0,0,100,true)==5;
  assert SalonControlPolicy.next(30,0,255,true)==-1;
  assert SalonControlPolicy.next(100,0,100,true)==100;
  assert SalonControlPolicy.next(100,1,254,true)==105;
  assert SalonControlPolicy.next(100,1,254,false)==95;
  assert SalonControlPolicy.next(252,1,254,true)==254;
  assert SalonControlPolicy.next(1,1,254,false)==1;
  assert SalonControlPolicy.next(100,150,20,true)==-1;
  assert SalonControlPolicy.next(0,1,254,true)==-1;
  assert SalonControlPolicy.next(99,1,70,true)==-1;
  System.out.println("PASS: fixed salon target, explicit binding and remote grant, bounded volume steps, reject invalid commands");
 }
}
